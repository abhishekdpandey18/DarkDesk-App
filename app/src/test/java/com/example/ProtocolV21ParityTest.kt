package com.example

import com.example.data.BundleImportMode
import com.example.data.BundleImportOptions
import com.example.data.BundleManager
import com.example.data.DarkDeskSettings
import com.example.data.InMemoryBundleStorage
import com.example.data.MacroActionType
import com.example.data.MacroOutputMode
import com.example.data.NotificationDeckConfig
import com.example.data.ShadeButtonShape
import com.example.data.ShadeGridLayout
import com.example.data.ShadePreset
import com.example.data.ShadeTintMode
import com.example.data.UnifiedMacro
import com.example.network.ControlPacket
import com.example.network.ControlStreamDecoder
import com.example.network.DarkDeskProtocol
import com.example.network.ScriptBundleItem
import com.example.ui.theme.AccentPreset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Batch 1 cross-language parity & bundle verification suite for DarkDesk v2.1 (Android)
 * matching DarkDesk Host v2.1 (Linux `test_protocol_v21_parity.py`) byte-for-byte.
 */
class ProtocolV21ParityTest {

    @Test
    fun `v22 branding single source of truth matches host contract`() {
        assertEquals("DarkDesk", AppVersion.APP_NAME)
        assertEquals("v2.4.0", AppVersion.APP_VERSION)
        assertEquals("DarkDesk v2.4.0", AppVersion.APP_FULL_TITLE)
        assertEquals("DarkDesk v2.4.0 (Android App)", AppVersion.APP_ABOUT_TITLE)
        assertEquals("2.4.0", AppVersion.CLIENT_VERSION_NUMBER)
        assertEquals("2.3", AppVersion.PROTOCOL_VERSION)
        assertEquals("Protocol v2.3", AppVersion.PROTOCOL_LABEL)
        assertEquals("7a4d2b10-5901-4d61-b2c8-000000002100", AppVersion.BLE_PROXIMITY_SERVICE_UUID)
        assertEquals(5904, AppVersion.BEACON_UDP_PORT)
        assertEquals(
            listOf("control_plane", "ble_wake", "on_demand_display", "two_way_macros", "shade_sync", "bundle_transfer"),
            AppVersion.V21_CANONICAL_CAPABILITIES
        )
    }

    @Test
    fun `protocol v21 golden vectors match Linux wire framing byte-for-byte`() {
        assertEquals(0x00.toByte(), DarkDeskProtocol.TYPE_CANONICAL_HANDSHAKE)
        assertEquals(0x55.toByte(), DarkDeskProtocol.TYPE_NOTIFICATION_DECK_CONFIG_SYNC)
        assertEquals(0x56.toByte(), DarkDeskProtocol.TYPE_TELEMETRY_SNAPSHOT_REQUEST)
        assertEquals(0x57.toByte(), DarkDeskProtocol.TYPE_DISPLAY_SESSION_CONTROL)
        assertEquals(0x58.toByte(), DarkDeskProtocol.TYPE_SCRIPT_BUNDLE_PUSH)
        assertEquals(0x59.toByte(), DarkDeskProtocol.TYPE_SYNC_ACK)

        // Golden vector #1: exact Linux Python wire bytes for 0x00 CanonicalHandshake (Android CONTROL_ONLY)
        val expectedJson = """{"version":"2.1","protocol_version":"2.1","platform":"android","session_mode":"CONTROL_ONLY","capabilities":["control_plane","ble_wake","on_demand_display","two_way_macros","shade_sync","bundle_transfer"]}"""
        val expectedBytes = expectedJson.toByteArray(StandardCharsets.UTF_8)
        val expectedWire = ByteBuffer.allocate(3 + expectedBytes.size).order(ByteOrder.BIG_ENDIAN)
            .put(0x00.toByte())
            .putShort(expectedBytes.size.toShort())
            .put(expectedBytes)
            .array()

        val androidHello = DarkDeskProtocol.buildV21Handshake(
            platform = "android",
            sessionMode = DarkDeskProtocol.SESSION_MODE_CONTROL_ONLY
        )
        val encodedHello = DarkDeskProtocol.encodeControlPacket(androidHello)
        assertArrayEquals("0x00 Handshake wire bytes must match Python test_protocol_v21_parity.py", expectedWire, encodedHello)

        val dec = ControlStreamDecoder()
        val decodedHelloList = dec.feed(expectedWire)
        assertEquals(1, decodedHelloList.size)
        val decodedHello = decodedHelloList.first() as ControlPacket.CanonicalHandshake
        assertEquals("android", decodedHello.platform)
        assertEquals("CONTROL_ONLY", decodedHello.sessionMode)
        assertEquals("2.1", decodedHello.protocolVersion)
        assertTrue(decodedHello.capabilities.contains("ble_wake"))

        // Golden vector #2: Host 0x00 Handshake with optional device metadata & legacy 0x10 still supported
        val hostHello = DarkDeskProtocol.buildV21Handshake(
            platform = "linux",
            sessionMode = DarkDeskProtocol.SESSION_MODE_DISPLAY_ACTIVE,
            deviceId = "host_1",
            deviceName = "Workstation"
        )
        val hostDecoded = DarkDeskProtocol.decodeControlFrame(DarkDeskProtocol.encodeControlPacket(hostHello))
        assertEquals(hostHello, hostDecoded)
        val legacyHandshake = ControlPacket.Handshake(DarkDeskProtocol.buildHandshakeResponseJson(hostVersion = "2.1", protocolVersion = "2.1"))
        assertEquals(legacyHandshake, DarkDeskProtocol.decodeControlFrame(DarkDeskProtocol.encodeControlPacket(legacyHandshake)))

        // Golden vectors #3-#5: 0x57 DisplaySessionControl, 0x58 ScriptBundlePush, 0x59 SyncAck in 9-byte chunks
        val scriptBody = "#!/usr/bin/env bash\necho ok\n"
        val scriptSha = BundleManager.sha256Hex(scriptBody.toByteArray(StandardCharsets.UTF_8))
        val frames = listOf(
            ControlPacket.DisplaySessionControl(
                action = DarkDeskProtocol.DISPLAY_ACTION_START_EXTEND,
                width = 2560,
                height = 1440,
                fps = 120,
                windowId = ""
            ),
            ControlPacket.ScriptBundlePush(
                scripts = listOf(ScriptBundleItem("deploy.sh", scriptBody, scriptSha)),
                autoApproveTrusted = true
            ),
            ControlPacket.SyncAck(
                packetType = 0x50,
                revisionHash = "rev_abc123",
                status = "ok",
                message = "synced"
            ),
            ControlPacket.NotificationDeckConfigSync("""{"enabled":true,"collapsed_count":3}"""),
            ControlPacket.TelemetrySnapshotRequest
        )

        val stream = ByteArrayOutputStream().apply {
            frames.forEach { write(DarkDeskProtocol.encodeControlPacket(it)) }
        }.toByteArray()

        val streamDec = ControlStreamDecoder()
        val streamedOut = mutableListOf<ControlPacket>()
        var offset = 0
        while (offset < stream.size) {
            val end = minOf(offset + 9, stream.size)
            streamedOut.addAll(streamDec.feed(stream.copyOfRange(offset, end)))
            offset = end
        }
        assertEquals(frames, streamedOut)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `0x58 ScriptBundlePush rejects unsafe path traversal filenames`() {
        DarkDeskProtocol.encodeControlPacket(
            ControlPacket.ScriptBundlePush(
                scripts = listOf(ScriptBundleItem("../evil.sh", "echo nope", "0".repeat(64))),
                autoApproveTrusted = false
            )
        )
    }

    @Test
    fun `bundle manager export inspect tamper detection and selective merge or replace import`() = runBlocking {
        val tempRoot = Files.createTempDirectory("darkdesk_bundle_test_").toFile()
        try {
            val srcScripts = File(tempRoot, "src_scripts").apply { mkdirs() }
            val dstScripts = File(tempRoot, "dst_scripts").apply { mkdirs() }

            val deployScript = File(srcScripts, "deploy.sh").apply {
                writeText("#!/usr/bin/env bash\necho \"deploy_v21\"\n", StandardCharsets.UTF_8)
            }
            val srcStorage = InMemoryBundleStorage(
                settings = DarkDeskSettings().copy(
                    accentPreset = AccentPreset.BLUE,
                    bitrateMbps = 22,
                    autoConnectOnUsbPlugIn = false,
                    haEndpoint = "https://secret.local/token",
                    safTreeUri = "content://secret/tree",
                    pingToneUri = "content://secret/ring"
                ),
                macros = listOf(
                    UnifiedMacro(
                        id = "m_dep",
                        label = "Deploy App",
                        type = MacroActionType.HOST_COMMAND,
                        iconKey = "rocket",
                        colorHex = "#3E91FF",
                        command = "bash deploy.sh",
                        scriptPath = deployScript.absolutePath,
                        outputMode = MacroOutputMode.LIVE_SHEET,
                        showInCompanion = true,
                        showInEdgeBar = true,
                        showInWidget = true,
                        qsSlot = 1,
                        order = 0,
                        updatedAtMs = 2_000L
                    )
                ),
                shadeConfig = NotificationDeckConfig(
                    gridLayout = ShadeGridLayout.GRID_2X4,
                    buttonShape = ShadeButtonShape.PILL,
                    tintMode = ShadeTintMode.APP_ACCENT,
                    collapsedSlots = ShadePreset.STREAMER.collapsedSlots,
                    expandedSlots = ShadePreset.STREAMER.expandedSlots,
                    activePresetId = ShadePreset.STREAMER.id
                )
            )
            val bmSrc = BundleManager(srcStorage, srcScripts)
            val bundleFile = File(tempRoot, BundleManager.defaultBundleFilename())
            val manifest = bmSrc.exportBundleToFile(bundleFile)

            assertTrue(bundleFile.exists())
            assertTrue(bundleFile.name.endsWith("_v2.4.0.darkdesk"))
            assertEquals("2.1", manifest.schemaVersion)
            assertEquals("android", manifest.sourcePlatform)
            assertEquals(1, manifest.macroCount)
            assertEquals(1, manifest.scriptCount)

            // Ensure secrets were excluded from portable settings.json
            ZipFile(bundleFile).use { zf ->
                val settingsText = zf.getInputStream(zf.getEntry("settings.json")).bufferedReader().readText()
                assertFalse(settingsText.contains("secret.local"))
                assertFalse(settingsText.contains("content://secret"))
                assertTrue(settingsText.contains("\"bitrate_mbps\":22"))
            }

            // Preview inspection succeeds cleanly
            val dstExistingMacro = UnifiedMacro(
                id = "m_keep",
                label = "Keep Existing",
                qsSlot = 2,
                order = 0,
                updatedAtMs = 500L
            )
            val dstStorage = InMemoryBundleStorage(
                settings = DarkDeskSettings().copy(bitrateMbps = 12, haEndpoint = "local-secret"),
                macros = listOf(dstExistingMacro),
                shadeConfig = NotificationDeckConfig()
            )
            val bmDst = BundleManager(dstStorage, dstScripts)

            val preview = bmDst.inspectBundleFile(bundleFile)
            assertTrue(preview.valid)
            assertEquals(1, preview.macroCount)
            assertEquals(1, preview.scriptCount)
            assertEquals(8, preview.shadeButtonCount)
            assertEquals("9 Buttons · 1 Scripts", preview.summaryLabel)

            // Selective Merge preserves m_keep + adds m_dep + restores deploy.sh + produces 0x58 ScriptBundlePush
            val mergeResult = bmDst.importBundleFile(
                bundleFile,
                BundleImportOptions(
                    includeSettings = true,
                    includeMacros = true,
                    includeScripts = true,
                    includeShade = false,
                    mode = BundleImportMode.MERGE,
                    autoApproveTrustedScripts = true
                )
            )
            assertTrue(mergeResult.ok)
            assertTrue(mergeResult.settingsImported)
            assertEquals(1, mergeResult.macrosImported)
            assertEquals(1, mergeResult.scriptsRestored)
            assertFalse(mergeResult.shadeImported)
            assertEquals(22, dstStorage.settings.bitrateMbps)
            assertEquals(AccentPreset.BLUE, dstStorage.settings.accentPreset)
            assertEquals("local-secret", dstStorage.settings.haEndpoint)
            assertEquals(2, dstStorage.macros.size)
            val restoredMacro = dstStorage.macros.first { it.id == "m_dep" }
            assertEquals(File(dstScripts, "deploy.sh").absolutePath, restoredMacro.scriptPath)
            assertTrue(File(restoredMacro.scriptPath).exists())
            val pushed = checkNotNull(mergeResult.scriptBundlePushPacket)
            assertEquals(1, pushed.scripts.size)
            assertEquals("deploy.sh", pushed.scripts.first().filename)

            // Replace mode drops m_keep and imports shade layout
            val replaceResult = bmDst.importBundleFile(
                bundleFile,
                BundleImportOptions(
                    includeSettings = false,
                    includeMacros = true,
                    includeScripts = true,
                    includeShade = true,
                    mode = BundleImportMode.REPLACE
                )
            )
            assertTrue(replaceResult.ok)
            assertEquals(1, dstStorage.macros.size)
            assertEquals("m_dep", dstStorage.macros.first().id)
            assertEquals(ShadeGridLayout.GRID_2X4, dstStorage.shadeConfig.gridLayout)
            assertEquals(ShadeButtonShape.PILL, dstStorage.shadeConfig.buttonShape)

            // Tamper detection fails cleanly when a script is altered
            val tamperedFile = File(tempRoot, "tampered.darkdesk")
            ZipFile(bundleFile).use { zin ->
                ZipOutputStream(FileOutputStream(tamperedFile)).use { zout ->
                    for (e in zin.entries()) {
                        zout.putNextEntry(ZipEntry(e.name))
                        val bytes = if (e.name == "scripts/deploy.sh") {
                            "#!/usr/bin/env bash\necho evil\n".toByteArray(StandardCharsets.UTF_8)
                        } else {
                            zin.getInputStream(e).readBytes()
                        }
                        zout.write(bytes)
                        zout.closeEntry()
                    }
                }
            }
            val tamperedPreview = bmDst.inspectBundleFile(tamperedFile)
            assertFalse(tamperedPreview.valid)
            assertTrue(tamperedPreview.errors.any { it.contains("SHA-256 mismatch") })
            val tamperedImport = bmDst.importBundleFile(tamperedFile)
            assertFalse(tamperedImport.ok)

            // Zip-slip path traversal archive is rejected
            val slipFile = File(tempRoot, "slip.darkdesk")
            ZipOutputStream(FileOutputStream(slipFile)).use { zout ->
                zout.putNextEntry(ZipEntry("../outside.sh"))
                zout.write("bad".toByteArray())
                zout.closeEntry()
            }
            val slipPreview = bmDst.inspectBundleFile(slipFile)
            assertFalse(slipPreview.valid)
            assertTrue(slipPreview.errors.any { it.contains("Unsafe archive path") })
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `android bundle manager imports Linux host v21 exported archive seamlessly`() = runBlocking {
        val tempRoot = Files.createTempDirectory("darkdesk_linux_import_").toFile()
        try {
            val linuxScript = "#!/usr/bin/env python3\nprint('linux_ok')\n"
            val macrosJson = """
                {
                  "revision_hash": "linuxrev1",
                  "updated_at_ms": 1766530000000,
                  "macros": [
                    {
                      "id": "linux_py",
                      "label": "Run Backup",
                      "type": "HOST_COMMAND",
                      "icon": "terminal",
                      "color": "#00D4FF",
                      "script_path": "scripts/backup.py",
                      "output_mode": "LIVE_SHEET",
                      "surfaces": ["companion", "edge_bar", "qs_tile"],
                      "order": 0,
                      "approval_state": "approved",
                      "updated_at_ms": 1766530000000
                    }
                  ]
                }
            """.trimIndent()
            val settingsJson = """
                {
                  "theme_mode": "light",
                  "accent_color": "green",
                  "bitrate_mbps": 28,
                  "touch_mode": "trackpad",
                  "pairing_pin": "0000",
                  "trusted_devices": [{"id":"ignored"}]
                }
            """.trimIndent()
            val shadeJson = """
                {
                  "deck": {
                    "enabled": true,
                    "persistent": true,
                    "auto_show": true,
                    "collapsed_count": 3,
                    "expanded_rows": 2,
                    "expanded_cols": 4,
                    "button_style": "icon_only",
                    "button_shape": "rounded",
                    "tint_mode": "monochrome",
                    "show_stats": true,
                    "stat_metrics": ["cpu", "battery", "ram", "ping"],
                    "refresh_s": 5,
                    "lock_mode": "biometric",
                    "lockscreen_policy": "stats_only",
                    "auto_lock_s": 300,
                    "collapsed_slots": [{"action_id": "LOCK_PC"}, {"action_id": "MUTE_MIC"}],
                    "expanded_slots": [{"action_id": "LOCK_PC"}, {"action_id": "SCREEN_OFF_DPMS"}, {"action_id": "PLAY_PAUSE"}, {"action_id": "MUTE_MIC"}, {"action_id": "PC_SCREENSHOT"}, {"action_id": "EXTEND_DISPLAY"}, {"action_id": "FOCUS_MODE"}, {"action_id": "CLIPBOARD_TO_PC"}]
                  }
                }
            """.trimIndent()

            val payloads = mapOf(
                "settings.json" to settingsJson.toByteArray(StandardCharsets.UTF_8),
                "macros.json" to macrosJson.toByteArray(StandardCharsets.UTF_8),
                "shade_deck.json" to shadeJson.toByteArray(StandardCharsets.UTF_8),
                "scripts/backup.py" to linuxScript.toByteArray(StandardCharsets.UTF_8)
            )
            val checksJson = payloads.entries.sortedBy { it.key }.joinToString(",") { (k, v) ->
                """"$k":"${BundleManager.sha256Hex(v)}""""
            }
            val manifestJson = """{"schema_version":"2.1","exported_at_ms":1766530000000,"source_platform":"linux","app_version":"v2.1","protocol_version":"2.1","counts":{"macros":1,"scripts":1,"shade_buttons":8},"sha256_checksums":{$checksJson}}"""

            val linuxZip = File(tempRoot, "DarkDesk_Backup_20261224_v2.1.darkdesk")
            ZipOutputStream(FileOutputStream(linuxZip)).use { zout ->
                zout.putNextEntry(ZipEntry("manifest.json"))
                zout.write(manifestJson.toByteArray(StandardCharsets.UTF_8))
                zout.closeEntry()
                payloads.toSortedMap().forEach { (k, v) ->
                    zout.putNextEntry(ZipEntry(k))
                    zout.write(v)
                    zout.closeEntry()
                }
            }

            val dstScripts = File(tempRoot, "android_scripts")
            val storage = InMemoryBundleStorage()
            val bm = BundleManager(storage, dstScripts)
            val preview = bm.inspectBundleFile(linuxZip)
            assertTrue(preview.valid)
            assertEquals("linux", preview.sourcePlatform)

            val res = bm.importBundleFile(linuxZip, BundleImportOptions(mode = BundleImportMode.REPLACE))
            assertTrue(res.ok)
            assertEquals(1, res.macrosImported)
            assertEquals(1, res.scriptsRestored)
            assertTrue(res.shadeImported)
            assertEquals(28, storage.settings.bitrateMbps)
            assertEquals(AccentPreset.GREEN, storage.settings.accentPreset)
            assertEquals(MacroActionType.HOST_COMMAND, storage.macros.first().type)
            assertEquals(MacroOutputMode.LIVE_SHEET, storage.macros.first().outputMode)
            assertEquals(1, storage.macros.first().qsSlot)
            assertEquals(File(dstScripts, "backup.py").absolutePath, storage.macros.first().scriptPath)
            assertEquals(ShadeGridLayout.GRID_2X4, storage.shadeConfig.gridLayout)
            assertEquals(ShadeTintMode.MONOCHROME, storage.shadeConfig.tintMode)
            assertEquals("lock_pc", storage.shadeConfig.collapsedSlots.first())
            assertNull(DarkDeskProtocol.parseQrPairingPayload("not-json"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
