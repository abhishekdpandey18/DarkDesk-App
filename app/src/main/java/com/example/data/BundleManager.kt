package com.example.data

import android.content.Context
import android.net.Uri
import com.example.AppVersion
import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import com.example.network.ScriptBundleItem
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.HapticProfile
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.first
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Unified `.darkdesk` bundle exporter & selective importer for DarkDesk v2.1.
 *
 * Packages sanitized `settings.json` (with device-specific secrets excluded), `macros.json`,
 * `shade_deck.json`, embedded `scripts/` files (`.sh` / `.py`), and a SHA-256 verified
 * `manifest.json` compatible with both DarkDesk v2.1 (Android) and DarkDesk Host v2.1 (Linux).
 */
enum class BundleImportMode(val id: String, val label: String) {
    MERGE("merge", "Merge"),
    REPLACE("replace", "Replace")
}

data class BundleImportOptions(
    val includeSettings: Boolean = true,
    val includeMacros: Boolean = true,
    val includeScripts: Boolean = true,
    val includeShade: Boolean = true,
    val mode: BundleImportMode = BundleImportMode.MERGE,
    val autoApproveTrustedScripts: Boolean = false
)

data class BundlePreview(
    val path: String,
    val valid: Boolean,
    val schemaVersion: String = "",
    val sourcePlatform: String = "",
    val appVersion: String = "",
    val exportedAtMs: Long = 0L,
    val macroCount: Int = 0,
    val scriptCount: Int = 0,
    val shadeButtonCount: Int = 0,
    val hasSettings: Boolean = false,
    val hasShade: Boolean = false,
    val errors: List<String> = emptyList()
) {
    val summaryLabel: String
        get() {
            val totalButtons = macroCount + shadeButtonCount
            return "$totalButtons Buttons · $scriptCount Scripts"
        }
}

data class BundleImportResult(
    val ok: Boolean,
    val settingsImported: Boolean = false,
    val macrosImported: Int = 0,
    val scriptsRestored: Int = 0,
    val shadeImported: Boolean = false,
    val restoredScriptPaths: List<String> = emptyList(),
    val scriptBundlePushPacket: ControlPacket.ScriptBundlePush? = null,
    val errors: List<String> = emptyList()
)

data class BundleManifestData(
    val schemaVersion: String,
    val exportedAtMs: Long,
    val sourcePlatform: String,
    val appVersion: String,
    val protocolVersion: String,
    val macroCount: Int,
    val scriptCount: Int,
    val shadeButtonCount: Int,
    val sha256Checksums: Map<String, String>
)

/**
 * Storage contract so [BundleManager] works seamlessly with Android [DarkDeskDataStore]
 * in production and lightweight in-memory stores in fast JVM parity tests.
 */
interface BundleStorage {
    suspend fun readSettings(): DarkDeskSettings
    suspend fun saveSettings(settings: DarkDeskSettings)
    suspend fun readMacros(): List<UnifiedMacro>
    suspend fun saveMacros(macros: List<UnifiedMacro>)
    suspend fun readShadeConfig(): NotificationDeckConfig
    suspend fun saveShadeConfig(config: NotificationDeckConfig)
}

class DataStoreBundleStorage(
    private val dataStore: DarkDeskDataStore,
    private val notificationDeckRepo: NotificationDeckRepository
) : BundleStorage {
    override suspend fun readSettings(): DarkDeskSettings = dataStore.settingsFlow.first()

    override suspend fun saveSettings(settings: DarkDeskSettings) {
        dataStore.updateSettings { settings }
    }

    override suspend fun readMacros(): List<UnifiedMacro> = dataStore.unifiedMacrosFlow.first()

    override suspend fun saveMacros(macros: List<UnifiedMacro>) {
        dataStore.saveUnifiedMacros(macros)
    }

    override suspend fun readShadeConfig(): NotificationDeckConfig = notificationDeckRepo.configFlow.first()

    override suspend fun saveShadeConfig(config: NotificationDeckConfig) {
        notificationDeckRepo.save(config)
    }
}

class InMemoryBundleStorage(
    var settings: DarkDeskSettings = DarkDeskSettings(),
    var macros: List<UnifiedMacro> = emptyList(),
    var shadeConfig: NotificationDeckConfig = NotificationDeckConfig()
) : BundleStorage {
    override suspend fun readSettings(): DarkDeskSettings = settings
    override suspend fun saveSettings(settings: DarkDeskSettings) { this.settings = settings }
    override suspend fun readMacros(): List<UnifiedMacro> = macros
    override suspend fun saveMacros(macros: List<UnifiedMacro>) { this.macros = macros }
    override suspend fun readShadeConfig(): NotificationDeckConfig = shadeConfig
    override suspend fun saveShadeConfig(config: NotificationDeckConfig) { this.shadeConfig = config }
}

class BundleManager(
    private val storage: BundleStorage,
    private val scriptsDir: File
) {
    constructor(
        context: Context,
        dataStore: DarkDeskDataStore,
        notificationDeckRepo: NotificationDeckRepository
    ) : this(
        storage = DataStoreBundleStorage(dataStore, notificationDeckRepo),
        scriptsDir = File(context.filesDir, DEFAULT_SCRIPTS_DIR_NAME)
    )

    suspend fun exportBundleToFile(
        targetFile: File,
        extraScripts: Map<String, ByteArray> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): BundleManifestData {
        targetFile.parentFile?.mkdirs()
        val out = ByteArrayOutputStream()
        val manifest = exportBundleToStream(out, extraScripts = extraScripts, nowMs = nowMs)
        FileOutputStream(targetFile).use { fos ->
            fos.write(out.toByteArray())
            fos.flush()
        }
        return manifest
    }

    suspend fun exportBundleToUri(
        context: Context,
        uri: Uri,
        extraScripts: Map<String, ByteArray> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): BundleManifestData {
        val os = context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("Unable to open destination URI for writing: $uri")
        return os.use { stream ->
            exportBundleToStream(stream, extraScripts = extraScripts, nowMs = nowMs)
        }
    }

    suspend fun exportBundleToStream(
        output: OutputStream,
        extraScripts: Map<String, ByteArray> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): BundleManifestData {
        val settings = storage.readSettings()
        val macros = storage.readMacros()
        val shade = storage.readShadeConfig()

        val scriptFiles = linkedMapOf<String, ByteArray>()
        if (scriptsDir.exists() && scriptsDir.isDirectory) {
            scriptsDir.listFiles()
                ?.filter { it.isFile && (it.name.endsWith(".sh") || it.name.endsWith(".py")) }
                ?.sortedBy { it.name }
                ?.forEach { file ->
                    val arcName = "scripts/${sanitizeScriptFilename(file.name)}"
                    scriptFiles[arcName] = file.readBytes()
                }
        }
        extraScripts.toSortedMap().forEach { (rawName, bytes) ->
            val arcName = "scripts/${sanitizeScriptFilename(rawName)}"
            scriptFiles[arcName] = bytes
        }

        val exportedMacros = macros.sortedBy { it.order }.map { m ->
            val rawSp = m.scriptPath.trim()
            if (rawSp.isNotEmpty()) {
                val localFile = resolveExistingScriptFile(rawSp)
                if (localFile != null) {
                    val arcName = "scripts/${sanitizeScriptFilename(localFile.name)}"
                    if (!scriptFiles.containsKey(arcName)) {
                        scriptFiles[arcName] = localFile.readBytes()
                    }
                    m.copy(scriptPath = arcName)
                } else if (rawSp.startsWith("scripts/")) {
                    val safeName = sanitizeScriptFilename(rawSp)
                    val arcName = "scripts/$safeName"
                    if (!scriptFiles.containsKey(arcName)) {
                        val candidate = File(scriptsDir, safeName)
                        if (candidate.exists() && candidate.isFile) {
                            scriptFiles[arcName] = candidate.readBytes()
                        }
                    }
                    m.copy(scriptPath = arcName)
                } else {
                    m
                }
            } else {
                m
            }
        }

        val entries = linkedMapOf<String, ByteArray>()
        entries["settings.json"] = encodePortableSettingsJson(settings).toByteArray(StandardCharsets.UTF_8)
        entries["macros.json"] = encodePortableMacrosJson(exportedMacros, nowMs).toByteArray(StandardCharsets.UTF_8)
        entries["shade_deck.json"] = encodePortableShadeJson(shade, nowMs).toByteArray(StandardCharsets.UTF_8)
        scriptFiles.toSortedMap().forEach { (name, data) -> entries[name] = data }

        val checksums = sortedMapOf<String, String>()
        entries.toSortedMap().forEach { (name, data) ->
            checksums[name] = sha256Hex(data)
        }

        val manifest = BundleManifestData(
            schemaVersion = BUNDLE_SCHEMA_VERSION,
            exportedAtMs = nowMs,
            sourcePlatform = "android",
            appVersion = AppVersion.APP_VERSION,
            protocolVersion = AppVersion.PROTOCOL_VERSION,
            macroCount = exportedMacros.size,
            scriptCount = scriptFiles.size,
            shadeButtonCount = shade.effectiveExpandedSlots().size,
            sha256Checksums = checksums
        )
        val manifestBytes = encodeManifestJson(manifest).toByteArray(StandardCharsets.UTF_8)

        ZipOutputStream(output).use { zos ->
            writeZipEntry(zos, "manifest.json", manifestBytes)
            entries.toSortedMap().forEach { (name, data) ->
                writeZipEntry(zos, name, data)
            }
            zos.finish()
        }
        return manifest
    }

    fun inspectBundleFile(bundleFile: File): BundlePreview {
        if (!bundleFile.exists() || !bundleFile.isFile) {
            return BundlePreview(path = bundleFile.absolutePath, valid = false, errors = listOf("Bundle file not found."))
        }
        return bundleFile.inputStream().use { inspectBundleStream(it, bundleFile.absolutePath) }
    }

    fun inspectBundleUri(context: Context, uri: Uri): BundlePreview {
        val stream = context.contentResolver.openInputStream(uri)
            ?: return BundlePreview(path = uri.toString(), valid = false, errors = listOf("Unable to open bundle URI."))
        return stream.use { inspectBundleStream(it, uri.toString()) }
    }

    fun inspectBundleBytes(bytes: ByteArray, pathLabel: String = "bundle.darkdesk"): BundlePreview =
        ByteArrayInputStream(bytes).use { inspectBundleStream(it, pathLabel) }

    fun inspectBundleStream(input: InputStream, pathLabel: String): BundlePreview {
        val entries = try {
            readZipEntriesSafely(input)
        } catch (e: Exception) {
            return BundlePreview(path = pathLabel, valid = false, errors = listOf(e.message ?: "Corrupt archive"))
        }
        return validateArchiveMap(entries, pathLabel).first
    }

    suspend fun importBundleFile(
        bundleFile: File,
        options: BundleImportOptions = BundleImportOptions()
    ): BundleImportResult {
        if (!bundleFile.exists() || !bundleFile.isFile) {
            return BundleImportResult(ok = false, errors = listOf("Bundle file not found."))
        }
        return bundleFile.inputStream().use { importBundleStream(it, bundleFile.absolutePath, options) }
    }

    suspend fun importBundleUri(
        context: Context,
        uri: Uri,
        options: BundleImportOptions = BundleImportOptions()
    ): BundleImportResult {
        val stream = context.contentResolver.openInputStream(uri)
            ?: return BundleImportResult(ok = false, errors = listOf("Unable to open bundle URI."))
        return stream.use { importBundleStream(it, uri.toString(), options) }
    }

    suspend fun importBundleBytes(
        bytes: ByteArray,
        options: BundleImportOptions = BundleImportOptions(),
        pathLabel: String = "bundle.darkdesk"
    ): BundleImportResult = ByteArrayInputStream(bytes).use {
        importBundleStream(it, pathLabel, options)
    }

    suspend fun importBundleStream(
        input: InputStream,
        pathLabel: String,
        options: BundleImportOptions = BundleImportOptions()
    ): BundleImportResult {
        val entries = try {
            readZipEntriesSafely(input)
        } catch (e: Exception) {
            return BundleImportResult(ok = false, errors = listOf(e.message ?: "Corrupt archive"))
        }

        val (preview, _) = validateArchiveMap(entries, pathLabel)
        if (!preview.valid) {
            return BundleImportResult(ok = false, errors = preview.errors)
        }

        var settingsImported = false
        var macrosImported = 0
        var scriptsRestored = 0
        var shadeImported = false
        val restoredPaths = mutableListOf<String>()
        val scriptPushItems = mutableListOf<ScriptBundleItem>()
        val restoredScriptMap = mutableMapOf<String, String>()

        // 1. Restore scripts/* into app-scoped scripts directory and stage 0x58 payload
        if (options.includeScripts) {
            if (!scriptsDir.exists()) scriptsDir.mkdirs()
            entries.keys.filter { it.startsWith("scripts/") && !it.endsWith("/") }.sorted().forEach { arcPath ->
                val safeName = sanitizeScriptFilename(arcPath)
                val rawBytes = entries.getValue(arcPath)
                val destFile = File(scriptsDir, safeName)
                FileOutputStream(destFile).use { it.write(rawBytes) }
                runCatching { destFile.setExecutable(true, false) }
                restoredScriptMap[arcPath] = destFile.absolutePath
                restoredScriptMap["scripts/$safeName"] = destFile.absolutePath
                restoredPaths += destFile.absolutePath
                scriptPushItems += ScriptBundleItem(
                    filename = safeName,
                    contentUtf8 = String(rawBytes, StandardCharsets.UTF_8),
                    sha256 = sha256Hex(rawBytes)
                )
                scriptsRestored++
            }
        }

        // 2. Restore settings.json (ignoring sensitive keys)
        if (options.includeSettings && entries.containsKey("settings.json")) {
            val rawJson = String(entries.getValue("settings.json"), StandardCharsets.UTF_8)
            val parsedMap = DarkDeskProtocol.parseJsonObject(rawJson)
            if (parsedMap != null) {
                val current = storage.readSettings()
                val merged = applyPortableSettingsMap(current, parsedMap)
                storage.saveSettings(merged)
                settingsImported = true
            }
        }

        // 3. Restore macros.json (Merge vs Replace) with script_path rewiring
        if (options.includeMacros && entries.containsKey("macros.json")) {
            val rawJson = String(entries.getValue("macros.json"), StandardCharsets.UTF_8)
            val parsedMacros = decodePortableMacrosJson(rawJson).map { macro ->
                val rawSp = macro.scriptPath.trim()
                val rewritten = when {
                    rawSp.isBlank() -> ""
                    restoredScriptMap.containsKey(rawSp) -> restoredScriptMap.getValue(rawSp)
                    rawSp.startsWith("scripts/") -> File(scriptsDir, sanitizeScriptFilename(rawSp)).absolutePath
                    else -> rawSp
                }
                if (rewritten != macro.scriptPath) macro.copy(scriptPath = rewritten) else macro
            }
            val finalCatalog = when (options.mode) {
                BundleImportMode.REPLACE -> normalizeCatalogOrderAndSlots(parsedMacros)
                BundleImportMode.MERGE -> mergeImportedMacros(storage.readMacros(), parsedMacros)
            }
            storage.saveMacros(finalCatalog)
            macrosImported = parsedMacros.size
        }

        // 4. Restore shade_deck.json
        if (options.includeShade && entries.containsKey("shade_deck.json")) {
            val rawJson = String(entries.getValue("shade_deck.json"), StandardCharsets.UTF_8)
            decodePortableShadeJson(rawJson)?.let { decodedShade ->
                storage.saveShadeConfig(decodedShade)
                shadeImported = true
            }
        }

        val pushPacket = if (scriptPushItems.isNotEmpty()) {
            ControlPacket.ScriptBundlePush(
                scripts = scriptPushItems,
                autoApproveTrusted = options.autoApproveTrustedScripts
            )
        } else null

        return BundleImportResult(
            ok = true,
            settingsImported = settingsImported,
            macrosImported = macrosImported,
            scriptsRestored = scriptsRestored,
            shadeImported = shadeImported,
            restoredScriptPaths = restoredPaths,
            scriptBundlePushPacket = pushPacket
        )
    }

    private fun resolveExistingScriptFile(scriptPath: String): File? {
        val candidate = File(scriptPath)
        if (candidate.exists() && candidate.isFile) return candidate
        val base = File(scriptsDir, candidate.name)
        if (base.exists() && base.isFile) return base
        return null
    }

    private fun validateArchiveMap(
        entries: Map<String, ByteArray>,
        pathLabel: String
    ): Pair<BundlePreview, Map<String, Any?>?> {
        val errors = mutableListOf<String>()
        val manifestBytes = entries["manifest.json"]
            ?: return BundlePreview(
                path = pathLabel,
                valid = false,
                errors = listOf("Missing manifest.json.")
            ) to null

        val manifestObj = DarkDeskProtocol.parseJsonObject(String(manifestBytes, StandardCharsets.UTF_8))
            ?: return BundlePreview(
                path = pathLabel,
                valid = false,
                errors = listOf("Invalid manifest.json format.")
            ) to null

        @Suppress("UNCHECKED_CAST")
        val checksums = manifestObj["sha256_checksums"] as? Map<String, Any?>
            ?: return BundlePreview(
                path = pathLabel,
                valid = false,
                errors = listOf("Missing sha256_checksums in manifest.")
            ) to manifestObj

        checksums.forEach { (name, expectedAny) ->
            val data = entries[name]
            if (data == null) {
                errors += "Missing file listed in manifest: $name"
            } else {
                val actualSha = sha256Hex(data)
                val expectedSha = expectedAny?.toString()?.trim()?.lowercase().orEmpty()
                if (actualSha != expectedSha) {
                    errors += "SHA-256 mismatch for $name"
                }
            }
        }

        @Suppress("UNCHECKED_CAST")
        val counts = manifestObj["counts"] as? Map<String, Any?> ?: emptyMap()
        val macroCount = (counts["macros"] as? Number)?.toInt() ?: 0
        val scriptCount = (counts["scripts"] as? Number)?.toInt() ?: 0
        val shadeButtonCount = (counts["shade_buttons"] as? Number)?.toInt() ?: 0

        val preview = BundlePreview(
            path = pathLabel,
            valid = errors.isEmpty(),
            schemaVersion = manifestObj["schema_version"]?.toString().orEmpty(),
            sourcePlatform = manifestObj["source_platform"]?.toString().orEmpty(),
            appVersion = manifestObj["app_version"]?.toString().orEmpty(),
            exportedAtMs = (manifestObj["exported_at_ms"] as? Number)?.toLong() ?: 0L,
            macroCount = macroCount,
            scriptCount = scriptCount,
            shadeButtonCount = shadeButtonCount,
            hasSettings = entries.containsKey("settings.json"),
            hasShade = entries.containsKey("shade_deck.json"),
            errors = errors
        )
        return preview to manifestObj
    }

    private fun readZipEntriesSafely(input: InputStream): Map<String, ByteArray> {
        val out = linkedMapOf<String, ByteArray>()
        var totalBytes = 0L
        var count = 0
        ZipInputStream(input).use { zis ->
            var entry: ZipEntry? = zis.nextEntry
            while (entry != null) {
                count++
                require(count <= MAX_ARCHIVE_ENTRIES) { "Bundle exceeds max entry count ($MAX_ARCHIVE_ENTRIES)" }
                val normalizedName = entry.name.replace('\\', '/')
                require(isSafeZipPath(normalizedName)) { "Unsafe archive path: ${entry.name}" }
                if (!entry.isDirectory) {
                    val buf = ByteArray(4096)
                    val baos = ByteArrayOutputStream()
                    var entryBytes = 0L
                    while (true) {
                        val read = zis.read(buf)
                        if (read <= 0) break
                        entryBytes += read
                        totalBytes += read
                        require(entryBytes <= MAX_ENTRY_BYTES) { "Entry exceeds max size: $normalizedName" }
                        require(totalBytes <= MAX_TOTAL_UNCOMPRESSED_BYTES) { "Bundle exceeds max uncompressed size" }
                        baos.write(buf, 0, read)
                    }
                    out[normalizedName] = baos.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return out
    }

    private fun writeZipEntry(zos: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name)
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun isSafeZipPath(name: String): Boolean {
        if (name.isBlank() || name.startsWith("/") || name.contains("\\")) return false
        val parts = name.split("/")
        return parts.none { it == ".." || it == "." && parts.size > 1 }
    }

    companion object {
        const val BUNDLE_SCHEMA_VERSION = "2.1"
        const val DEFAULT_SCRIPTS_DIR_NAME = "darkdesk_scripts"
        private const val MAX_ARCHIVE_ENTRIES = 256
        private const val MAX_ENTRY_BYTES = 4L * 1024L * 1024L
        private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 32L * 1024L * 1024L

        val SENSITIVE_CONFIG_KEYS: Set<String> = setOf(
            "pairing_pin",
            "trusted_devices",
            "trusted_hosts",
            "smart_plug_webhook",
            "ha_endpoint",
            "saf_tree_uri",
            "ping_tone_uri",
            "ssh_keys",
            "private_key",
            "tls_private_key",
            "tls_cert"
        )

        fun defaultBundleFilename(nowMs: Long = System.currentTimeMillis()): String {
            val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(nowMs))
            return "DarkDesk_Backup_${stamp}_${AppVersion.APP_VERSION}.darkdesk"
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun sanitizeScriptFilename(raw: String): String {
            val base = raw.replace('\\', '/').substringAfterLast('/')
            val cleaned = base.replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('.', '_')
            val nonEmpty = cleaned.ifBlank { "script.sh" }
            return if (nonEmpty.endsWith(".sh") || nonEmpty.endsWith(".py")) nonEmpty else "$nonEmpty.sh"
        }

        fun buildScriptBundlePush(
            scriptFiles: List<File>,
            autoApproveTrusted: Boolean = false
        ): ControlPacket.ScriptBundlePush {
            val items = scriptFiles
                .filter { it.exists() && it.isFile }
                .map { file ->
                    val raw = file.readBytes()
                    ScriptBundleItem(
                        filename = sanitizeScriptFilename(file.name),
                        contentUtf8 = String(raw, StandardCharsets.UTF_8),
                        sha256 = sha256Hex(raw)
                    )
                }
            return ControlPacket.ScriptBundlePush(scripts = items, autoApproveTrusted = autoApproveTrusted)
        }

        internal fun mergeImportedMacros(
            existing: List<UnifiedMacro>,
            imported: List<UnifiedMacro>
        ): List<UnifiedMacro> {
            val byId = linkedMapOf<String, UnifiedMacro>()
            existing.forEach { byId[it.id] = it }
            imported.forEach { incoming ->
                val prev = byId[incoming.id]
                byId[incoming.id] = if (prev == null || incoming.updatedAtMs >= prev.updatedAtMs) {
                    incoming
                } else {
                    prev
                }
            }
            return normalizeCatalogOrderAndSlots(byId.values.toList())
        }

        private fun normalizeCatalogOrderAndSlots(items: List<UnifiedMacro>): List<UnifiedMacro> {
            val usedSlots = mutableSetOf<Int>()
            return items
                .sortedBy { it.order }
                .mapIndexed { idx, m ->
                    val cleanSlot = if (m.qsSlot in 1..4 && usedSlots.add(m.qsSlot)) m.qsSlot else 0
                    m.copy(order = idx, qsSlot = cleanSlot)
                }
        }

        internal fun encodeManifestJson(m: BundleManifestData): String {
            val checks = m.sha256Checksums.entries.joinToString(",") { (k, v) ->
                """"${DarkDeskProtocol.escapeJson(k)}":"${DarkDeskProtocol.escapeJson(v)}""""
            }
            return buildString {
                append('{')
                append(""""schema_version":"${DarkDeskProtocol.escapeJson(m.schemaVersion)}",""")
                append(""""exported_at_ms":${m.exportedAtMs},""")
                append(""""source_platform":"${DarkDeskProtocol.escapeJson(m.sourcePlatform)}",""")
                append(""""app_version":"${DarkDeskProtocol.escapeJson(m.appVersion)}",""")
                append(""""protocol_version":"${DarkDeskProtocol.escapeJson(m.protocolVersion)}",""")
                append(""""counts":{"macros":${m.macroCount},"scripts":${m.scriptCount},"shade_buttons":${m.shadeButtonCount}},""")
                append(""""sha256_checksums":{$checks}""")
                append('}')
            }
        }

        internal fun encodePortableSettingsJson(s: DarkDeskSettings): String = buildString {
            append('{')
            // Cross-platform Linux Host & Android compatible settings keys
            append(""""theme_mode":"${DarkDeskProtocol.escapeJson(s.themeMode.id)}",""")
            append(""""accent_color":"${DarkDeskProtocol.escapeJson(s.accentPreset.id)}",""")
            append(""""accent_preset":"${DarkDeskProtocol.escapeJson(s.accentPreset.id)}",""")
            append(""""custom_accent_hex":"${DarkDeskProtocol.escapeJson(s.customAccentHex)}",""")
            append(""""bitrate_mbps":${s.bitrateMbps},""")
            append(""""adaptive_bitrate":${s.adaptiveBitrate},""")
            append(""""audio_enabled":${s.audioReceiverEnabled},""")
            append(""""audio_volume":${s.audioVolume},""")
            append(""""refresh_rate":${s.refreshRateHz},""")
            append(""""touch_mode":"${if (s.defaultInputMode == InputMode.TRACKPAD) "trackpad" else "direct"}",""")
            append(""""default_input":"${DarkDeskProtocol.escapeJson(s.defaultInputMode.id)}",""")
            append(""""resolution_preset":"${DarkDeskProtocol.escapeJson(s.resolutionPreset.id)}",""")
            append(""""custom_width":${s.customWidth},""")
            append(""""custom_height":${s.customHeight},""")
            append(""""video_codec":"${DarkDeskProtocol.escapeJson(s.videoCodec.id)}",""")
            append(""""pressure_curve":"${DarkDeskProtocol.escapeJson(s.pressureCurve.id)}",""")
            append(""""palm_rejection":${s.palmRejection},""")
            append(""""haptic_feedback":${s.hapticFeedback},""")
            append(""""haptic_profile":"${DarkDeskProtocol.escapeJson(s.hapticProfile.id)}",""")
            append(""""clipboard_sync_enabled":${s.autoSyncClipboard},""")
            append(""""clipboard_paused":${s.clipboardPaused},""")
            append(""""keep_screen_awake":${s.keepScreenAwake},""")
            append(""""oled_burn_in":${s.oledBurnInProtection},""")
            append(""""edge_bar_left":${s.edgeBarOnLeft},""")
            append(""""show_telemetry":${s.showTelemetryOverlay},""")
            append(""""auto_reconnect":${s.autoReconnect},""")
            append(""""auto_connect_usb":${s.autoConnectOnUsbPlugIn},""")
            append(""""auto_usb_tunnel":${s.autoConnectOnUsbPlugIn},""")
            append(""""tls_preferred":${s.tlsPreferred},""")
            append(""""onboarding_completed":${s.onboardingCompleted},""")
            append(""""game_mode":${s.gameModeEnabled},""")
            append(""""night_filter":${s.nightFilterEnabled},""")
            append(""""night_warmth":${s.nightFilterWarmth},""")
            append(""""auto_rotate":${s.autoRotateResolution},""")
            append(""""krita_profile":${s.kritaProfileEnabled},""")
            append(""""inactivity_min":${s.inactivityTimeoutMin},""")
            append(""""key_rotation_days":${s.keyRotationDays},""")
            append(""""require_vpn":${s.requireVpnOnPublicWifi},""")
            append(""""biometric_companion_gate":${s.biometricCompanionGate},""")
            append(""""app_lock":${s.appLockEnabled},""")
            append(""""photo_backup":${s.photoBackupEnabled},""")
            append(""""folder_sync":${s.folderSyncEnabled},""")
            append(""""dnd_sync":${s.dndSyncEnabled},""")
            append(""""dock_order":"${DarkDeskProtocol.escapeJson(s.dockOrder)}",""")
            append(""""alert_cpu_temp":${s.alertThresholds.cpuTempC},""")
            append(""""alert_ram_pct":${s.alertThresholds.ramPercent},""")
            append(""""alert_gpu_temp":${s.alertThresholds.gpuTempC},""")
            append(""""alert_disk_free_pct":${s.alertThresholds.diskFreePercent}""")
            append('}')
        }

        internal fun applyPortableSettingsMap(
            current: DarkDeskSettings,
            rawMap: Map<String, Any?>
        ): DarkDeskSettings {
            val safe = rawMap.filterKeys { it !in SENSITIVE_CONFIG_KEYS }
            val inputMode = when (safe["default_input"]?.toString()?.lowercase()
                ?: safe["touch_mode"]?.toString()?.lowercase()) {
                "trackpad" -> InputMode.TRACKPAD
                "direct", "touch" -> InputMode.TOUCH
                else -> current.defaultInputMode
            }
            val accentRaw = safe["accent_preset"]?.toString() ?: safe["accent_color"]?.toString()
            val accent = if (accentRaw != null) AccentPreset.fromId(accentRaw.lowercase()) else current.accentPreset
            val autoUsb = (safe["auto_connect_usb"] as? Boolean)
                ?: (safe["auto_usb_tunnel"] as? Boolean)
                ?: current.autoConnectOnUsbPlugIn

            return current.copy(
                themeMode = safe["theme_mode"]?.toString()?.let { ThemeMode.fromId(it) } ?: current.themeMode,
                accentPreset = accent,
                customAccentHex = safe["custom_accent_hex"]?.toString() ?: current.customAccentHex,
                bitrateMbps = (safe["bitrate_mbps"] as? Number)?.toInt()?.coerceIn(4, 40) ?: current.bitrateMbps,
                adaptiveBitrate = safe["adaptive_bitrate"] as? Boolean ?: current.adaptiveBitrate,
                audioReceiverEnabled = safe["audio_enabled"] as? Boolean ?: current.audioReceiverEnabled,
                audioVolume = (safe["audio_volume"] as? Number)?.toFloat()?.coerceIn(0f, 1f) ?: current.audioVolume,
                refreshRateHz = (safe["refresh_rate"] as? Number)?.toInt()?.coerceIn(30, 144) ?: current.refreshRateHz,
                defaultInputMode = inputMode,
                resolutionPreset = safe["resolution_preset"]?.toString()?.let { ResolutionPreset.fromId(it) }
                    ?: current.resolutionPreset,
                customWidth = (safe["custom_width"] as? Number)?.toInt()?.coerceIn(640, 3840) ?: current.customWidth,
                customHeight = (safe["custom_height"] as? Number)?.toInt()?.coerceIn(480, 2400) ?: current.customHeight,
                videoCodec = safe["video_codec"]?.toString()?.let { VideoCodecOption.fromId(it) } ?: current.videoCodec,
                pressureCurve = safe["pressure_curve"]?.toString()?.let { PressureCurve.fromId(it) }
                    ?: current.pressureCurve,
                palmRejection = safe["palm_rejection"] as? Boolean ?: current.palmRejection,
                hapticFeedback = safe["haptic_feedback"] as? Boolean ?: current.hapticFeedback,
                hapticProfile = safe["haptic_profile"]?.toString()?.let { HapticProfile.fromId(it) }
                    ?: current.hapticProfile,
                autoSyncClipboard = safe["clipboard_sync_enabled"] as? Boolean ?: current.autoSyncClipboard,
                clipboardPaused = safe["clipboard_paused"] as? Boolean ?: current.clipboardPaused,
                keepScreenAwake = safe["keep_screen_awake"] as? Boolean ?: current.keepScreenAwake,
                oledBurnInProtection = safe["oled_burn_in"] as? Boolean ?: current.oledBurnInProtection,
                edgeBarOnLeft = safe["edge_bar_left"] as? Boolean ?: current.edgeBarOnLeft,
                showTelemetryOverlay = safe["show_telemetry"] as? Boolean ?: current.showTelemetryOverlay,
                autoReconnect = safe["auto_reconnect"] as? Boolean ?: current.autoReconnect,
                autoConnectOnUsbPlugIn = autoUsb,
                tlsPreferred = safe["tls_preferred"] as? Boolean ?: current.tlsPreferred,
                onboardingCompleted = safe["onboarding_completed"] as? Boolean ?: current.onboardingCompleted,
                gameModeEnabled = safe["game_mode"] as? Boolean ?: current.gameModeEnabled,
                nightFilterEnabled = safe["night_filter"] as? Boolean ?: current.nightFilterEnabled,
                nightFilterWarmth = (safe["night_warmth"] as? Number)?.toFloat()?.coerceIn(0f, 0.7f)
                    ?: current.nightFilterWarmth,
                autoRotateResolution = safe["auto_rotate"] as? Boolean ?: current.autoRotateResolution,
                kritaProfileEnabled = safe["krita_profile"] as? Boolean ?: current.kritaProfileEnabled,
                inactivityTimeoutMin = (safe["inactivity_min"] as? Number)?.toInt() ?: current.inactivityTimeoutMin,
                keyRotationDays = (safe["key_rotation_days"] as? Number)?.toInt() ?: current.keyRotationDays,
                requireVpnOnPublicWifi = safe["require_vpn"] as? Boolean ?: current.requireVpnOnPublicWifi,
                biometricCompanionGate = safe["biometric_companion_gate"] as? Boolean ?: current.biometricCompanionGate,
                appLockEnabled = safe["app_lock"] as? Boolean ?: current.appLockEnabled,
                photoBackupEnabled = safe["photo_backup"] as? Boolean ?: current.photoBackupEnabled,
                folderSyncEnabled = safe["folder_sync"] as? Boolean ?: current.folderSyncEnabled,
                dndSyncEnabled = safe["dnd_sync"] as? Boolean ?: current.dndSyncEnabled,
                dockOrder = safe["dock_order"]?.toString()?.takeIf { it.isNotBlank() } ?: current.dockOrder,
                alertThresholds = AlertThresholds(
                    cpuTempC = (safe["alert_cpu_temp"] as? Number)?.toInt() ?: current.alertThresholds.cpuTempC,
                    ramPercent = (safe["alert_ram_pct"] as? Number)?.toInt() ?: current.alertThresholds.ramPercent,
                    gpuTempC = (safe["alert_gpu_temp"] as? Number)?.toInt() ?: current.alertThresholds.gpuTempC,
                    diskFreePercent = (safe["alert_disk_free_pct"] as? Number)?.toInt()
                        ?: current.alertThresholds.diskFreePercent
                )
            )
        }

        internal fun encodePortableMacrosJson(macros: List<UnifiedMacro>, updatedAtMs: Long): String {
            val hash = UnifiedMacroSerializer.computeRevisionHash(macros)
            val itemsJson = macros.sortedBy { it.order }.joinToString(",") { m ->
                val surfacesList = buildList {
                    if (m.showInCompanion) add("companion")
                    if (m.showInEdgeBar) add("edge_bar")
                    if (m.showInWidget) add("widget")
                    if (m.qsSlot in 1..4) add("qs_tile")
                    if (isEmpty()) add("companion")
                }
                val surfacesArr = surfacesList.joinToString(",") { "\"$it\"" }
                val approvalState = if (m.pendingHostApproval) "pending_approval" else "approved"
                buildString {
                    append('{')
                    append(""""id":"${DarkDeskProtocol.escapeJson(m.id)}",""")
                    append(""""label":"${DarkDeskProtocol.escapeJson(m.label)}",""")
                    append(""""type":"${DarkDeskProtocol.escapeJson(m.type.id)}",""")
                    append(""""icon":"${DarkDeskProtocol.escapeJson(m.iconKey)}",""")
                    append(""""monogram":"${DarkDeskProtocol.escapeJson(m.monogram)}",""")
                    append(""""color":"${DarkDeskProtocol.escapeJson(m.colorHex)}",""")
                    append(""""keycode":${m.keycode},""")
                    append(""""modifiers":${m.modifiers.toInt()},""")
                    append(""""key_chord":"${DarkDeskProtocol.escapeJson(m.keyChord)}",""")
                    append(""""step_delay_ms":${m.stepDelayMs.coerceIn(0, 500)},""")
                    append(""""command":"${DarkDeskProtocol.escapeJson(m.command)}",""")
                    append(""""script_path":"${DarkDeskProtocol.escapeJson(m.scriptPath)}",""")
                    append(""""cwd":"${DarkDeskProtocol.escapeJson(m.cwd)}",""")
                    append(""""timeout_s":${m.timeoutSeconds.coerceIn(5, 300)},""")
                    append(""""require_confirm":${m.requireConfirm},""")
                    append(""""output_mode":"${DarkDeskProtocol.escapeJson(m.outputMode.id)}",""")
                    append(""""surfaces":[$surfacesArr],""")
                    append(""""qs_slot":${m.qsSlot.coerceIn(0, 4)},""")
                    append(""""order":${m.order},""")
                    append(""""updated_at_ms":${m.updatedAtMs},""")
                    append(""""approval_state":"$approvalState",""")
                    append(""""pending_approval":${m.pendingHostApproval}""")
                    append('}')
                }
            }
            return """{"revision_hash":"$hash","updated_at_ms":$updatedAtMs,"macros":[$itemsJson]}"""
        }

        internal fun decodePortableMacrosJson(rawJson: String): List<UnifiedMacro> {
            val root = DarkDeskProtocol.parseJsonObject(rawJson) ?: return emptyList()
            val arr = root["macros"] as? List<*> ?: return emptyList()
            return arr.mapIndexedNotNull { idx, elem ->
                val obj = elem as? Map<*, *> ?: return@mapIndexedNotNull null
                val rawSurfaces = obj["surfaces"]
                var showCompanion = true
                var showEdgeBar = true
                var showWidget = false
                var qsSlot = (obj["qs_slot"] as? Number)?.toInt() ?: 0
                when (rawSurfaces) {
                    is List<*> -> {
                        val set = rawSurfaces.mapNotNull { it?.toString()?.lowercase() }.toSet()
                        showCompanion = "companion" in set || "macro_studio" in set || set.isEmpty()
                        showEdgeBar = "edge_bar" in set
                        showWidget = "widget" in set
                        if (qsSlot == 0 && "qs_tile" in set) qsSlot = ((idx % 4) + 1)
                    }
                    is Map<*, *> -> {
                        showCompanion = rawSurfaces["companion"] as? Boolean ?: true
                        showEdgeBar = rawSurfaces["edge_bar"] as? Boolean ?: true
                        showWidget = rawSurfaces["widget"] as? Boolean ?: false
                        qsSlot = (rawSurfaces["qs_slot"] as? Number)?.toInt() ?: qsSlot
                    }
                }
                val approvalState = obj["approval_state"]?.toString()?.lowercase().orEmpty()
                val pending = (obj["pending_approval"] as? Boolean) ?: (approvalState == "pending_approval")
                UnifiedMacro(
                    id = obj["id"]?.toString()?.takeIf { it.isNotBlank() } ?: "mac_${UUID.randomUUID().toString().take(8)}",
                    label = obj["label"]?.toString()?.takeIf { it.isNotBlank() }?.take(28) ?: "Macro",
                    type = MacroActionType.fromId(obj["type"]?.toString()),
                    iconKey = obj["icon"]?.toString()?.takeIf { it.isNotBlank() } ?: "bolt",
                    monogram = obj["monogram"]?.toString().orEmpty().take(2),
                    colorHex = obj["color"]?.toString()?.takeIf { it.isNotBlank() } ?: "#00E5FF",
                    keycode = (obj["keycode"] as? Number)?.toInt() ?: LinuxKeyCodes.KEY_SPACE,
                    modifiers = ((obj["modifiers"] as? Number)?.toInt() ?: 0).toByte(),
                    keyChord = obj["key_chord"]?.toString().orEmpty().ifBlank { "SPACE" },
                    stepDelayMs = ((obj["step_delay_ms"] as? Number)?.toInt() ?: 0).coerceIn(0, 500),
                    command = obj["command"]?.toString().orEmpty(),
                    scriptPath = obj["script_path"]?.toString().orEmpty(),
                    cwd = obj["cwd"]?.toString().orEmpty(),
                    timeoutSeconds = ((obj["timeout_s"] as? Number)?.toInt() ?: 30).coerceIn(5, 300),
                    requireConfirm = obj["require_confirm"] as? Boolean ?: false,
                    outputMode = MacroOutputMode.fromId(obj["output_mode"]?.toString()),
                    showInCompanion = showCompanion,
                    showInEdgeBar = showEdgeBar,
                    showInWidget = showWidget,
                    qsSlot = qsSlot.coerceIn(0, 4),
                    order = (obj["order"] as? Number)?.toInt() ?: idx,
                    updatedAtMs = (obj["updated_at_ms"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                    pendingHostApproval = pending
                )
            }
        }

        internal fun encodePortableShadeJson(config: NotificationDeckConfig, nowMs: Long): String {
            val androidDeckJson = NotificationDeckCodec.encode(config)
            val collapsedSlotsJson = config.collapsedSlots.joinToString(",") { slotId ->
                """{"action_id":"${DarkDeskProtocol.escapeJson(slotId.uppercase())}"}"""
            }
            val expandedSlotsJson = config.effectiveExpandedSlots().joinToString(",") { slotId ->
                """{"action_id":"${DarkDeskProtocol.escapeJson(slotId.uppercase())}"}"""
            }
            val linuxStatMetrics = config.statMetrics.take(4).joinToString(",") { m ->
                val linuxId = if (m == ShadeStatMetric.HOST_BATTERY) "battery" else m.id
                """"$linuxId""""
            }
            val linuxTintMode = when (config.tintMode) {
                ShadeTintMode.APP_ACCENT -> "app_accent"
                ShadeTintMode.PER_BUTTON -> "per_button"
                ShadeTintMode.MONOCHROME -> "monochrome"
            }
            val linuxLockPolicy = when (config.lockScreenPolicy) {
                ShadeLockScreenPolicy.SHOW_FULL -> "full"
                ShadeLockScreenPolicy.HIDE_SENSITIVE, ShadeLockScreenPolicy.STATS_ONLY -> "stats_only"
                ShadeLockScreenPolicy.HIDDEN -> "hidden"
            }
            val linuxDeckJson = buildString {
                append('{')
                append(""""updated_at_ms":$nowMs,""")
                append(""""enabled":${config.enabled},""")
                append(""""persistent":${config.persistent},""")
                append(""""auto_show":${config.autoShowOnConnect},""")
                append(""""collapsed_count":${config.collapsedCount.coerceIn(0, 3)},""")
                append(""""expanded_rows":${config.gridLayout.rows},""")
                append(""""expanded_cols":${config.gridLayout.cols},""")
                append(""""button_style":"${if (config.showLabels) "icon_label" else "icon_only"}",""")
                append(""""button_shape":"${config.buttonShape.id}",""")
                append(""""tint_mode":"$linuxTintMode",""")
                append(""""show_stats":${config.showStatsRow},""")
                append(""""stat_metrics":[$linuxStatMetrics],""")
                append(""""refresh_s":${config.refreshIntervalSec},""")
                append(""""lock_mode":"${config.lockMode.id}",""")
                append(""""lockscreen_policy":"$linuxLockPolicy",""")
                append(""""auto_lock_s":${config.autoLockMinutes * 60},""")
                append(""""collapsed_slots":[$collapsedSlotsJson],""")
                append(""""expanded_slots":[$expandedSlotsJson]""")
                append('}')
            }
            return """{"deck":$linuxDeckJson,"android_deck":$androidDeckJson}"""
        }

        internal fun decodePortableShadeJson(rawJson: String): NotificationDeckConfig? {
            val root = DarkDeskProtocol.parseJsonObject(rawJson) ?: return null
            val androidDeckObj = root["android_deck"] as? Map<*, *>
            if (androidDeckObj != null) {
                val stats = androidDeckObj["stats_csv"]?.toString()
                    ?.split(",")?.mapNotNull { ShadeStatMetric.fromId(it.trim()) }?.distinct()?.take(4)?.ifEmpty { null }
                    ?: NotificationDeckConfig().statMetrics
                val cSlots = androidDeckObj["collapsed_csv"]?.toString()
                    ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(3)?.ifEmpty { null }
                    ?: NotificationDeckConfig().collapsedSlots
                val eSlots = androidDeckObj["expanded_csv"]?.toString()
                    ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(8)?.ifEmpty { null }
                    ?: NotificationDeckConfig().expandedSlots
                return NotificationDeckConfig(
                    enabled = androidDeckObj["enabled"] as? Boolean ?: true,
                    persistent = androidDeckObj["persistent"] as? Boolean ?: true,
                    autoShowOnConnect = androidDeckObj["auto_show"] as? Boolean ?: true,
                    collapsedCount = ((androidDeckObj["collapsed_count"] as? Number)?.toInt() ?: 3).coerceIn(0, 3),
                    gridLayout = ShadeGridLayout.fromId(androidDeckObj["grid_layout"]?.toString()),
                    showLabels = androidDeckObj["show_labels"] as? Boolean ?: true,
                    buttonShape = ShadeButtonShape.fromId(androidDeckObj["button_shape"]?.toString()),
                    tintMode = ShadeTintMode.fromId(androidDeckObj["tint_mode"]?.toString()),
                    showStatsRow = androidDeckObj["show_stats"] as? Boolean ?: true,
                    statMetrics = stats,
                    refreshIntervalSec = ((androidDeckObj["refresh_sec"] as? Number)?.toInt() ?: 2).coerceIn(1, 10),
                    lockMode = ShadeLockMode.fromId(androidDeckObj["lock_mode"]?.toString()),
                    lockScreenPolicy = ShadeLockScreenPolicy.fromId(androidDeckObj["lock_screen_policy"]?.toString()),
                    autoLockMinutes = ((androidDeckObj["auto_lock_min"] as? Number)?.toInt() ?: 0).coerceIn(0, 60),
                    isShadeLocked = androidDeckObj["is_locked"] as? Boolean ?: false,
                    lastUnlockedAtMs = (androidDeckObj["unlocked_at_ms"] as? Number)?.toLong() ?: 0L,
                    collapsedSlots = cSlots,
                    expandedSlots = eSlots,
                    activePresetId = androidDeckObj["preset_id"]?.toString()?.ifBlank { "custom" } ?: "custom"
                )
            }

            // Fallback: import Linux Host `shade_deck.json` -> `deck` object
            val deck = root["deck"] as? Map<*, *> ?: root
            val rows = ((deck["expanded_rows"] as? Number)?.toInt() ?: 2).coerceIn(1, 2)
            val cols = ((deck["expanded_cols"] as? Number)?.toInt() ?: 3).coerceIn(3, 4)
            val grid = ShadeGridLayout.entries.firstOrNull { it.rows == rows && it.cols == cols } ?: ShadeGridLayout.GRID_2X3
            val stats = (deck["stat_metrics"] as? List<*>)?.mapNotNull { entry ->
                val token = entry?.toString()?.trim()?.lowercase()
                val mapped = if (token == "battery") "bat" else token
                ShadeStatMetric.fromId(mapped)
            }?.distinct()?.take(4)?.ifEmpty { null } ?: NotificationDeckConfig().statMetrics

            fun extractSlotIds(raw: Any?): List<String> = (raw as? List<*>)?.mapNotNull { item ->
                when (item) {
                    is Map<*, *> -> item["action_id"]?.toString()?.trim()?.lowercase()
                    is String -> item.trim().lowercase()
                    else -> null
                }?.takeIf { it.isNotEmpty() }
            }.orEmpty()

            val cSlots = extractSlotIds(deck["collapsed_slots"]).take(3).ifEmpty { NotificationDeckConfig().collapsedSlots }
            val eSlots = extractSlotIds(deck["expanded_slots"]).take(8).ifEmpty { NotificationDeckConfig().expandedSlots }
            val tint = when (deck["tint_mode"]?.toString()?.lowercase()) {
                "app_accent", "accent" -> ShadeTintMode.APP_ACCENT
                "monochrome", "mono" -> ShadeTintMode.MONOCHROME
                else -> ShadeTintMode.PER_BUTTON
            }
            val lockPolicy = when (deck["lockscreen_policy"]?.toString()?.lowercase()) {
                "full" -> ShadeLockScreenPolicy.SHOW_FULL
                "hidden" -> ShadeLockScreenPolicy.HIDDEN
                else -> ShadeLockScreenPolicy.STATS_ONLY
            }
            return NotificationDeckConfig(
                enabled = deck["enabled"] as? Boolean ?: true,
                persistent = deck["persistent"] as? Boolean ?: true,
                autoShowOnConnect = deck["auto_show"] as? Boolean ?: true,
                collapsedCount = ((deck["collapsed_count"] as? Number)?.toInt() ?: 3).coerceIn(0, 3),
                gridLayout = grid,
                showLabels = deck["button_style"]?.toString()?.lowercase() != "icon_only",
                buttonShape = ShadeButtonShape.fromId(deck["button_shape"]?.toString()),
                tintMode = tint,
                showStatsRow = deck["show_stats"] as? Boolean ?: true,
                statMetrics = stats,
                refreshIntervalSec = ((deck["refresh_s"] as? Number)?.toInt() ?: 2).coerceIn(1, 10),
                lockMode = ShadeLockMode.fromId(deck["lock_mode"]?.toString()),
                lockScreenPolicy = lockPolicy,
                autoLockMinutes = (((deck["auto_lock_s"] as? Number)?.toInt() ?: 0) / 60).coerceIn(0, 60),
                collapsedSlots = cSlots,
                expandedSlots = eSlots,
                activePresetId = "imported"
            )
        }
    }
}
