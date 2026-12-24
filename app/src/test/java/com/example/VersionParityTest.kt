package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Automated zero-drift guard enforcing single-source versioning across the Android app.
 *
 * Verifies:
 * 1. `AppVersion.SEMVER == BuildConfig.VERSION_NAME == "2.5.0"` and all derived branding constants.
 * 2. Zero hardcoded `v1.x` / `v2.x` version strings in Kotlin string literals or XML layouts/values
 *    outside `AppVersion.kt`, comments, SVG path data, and TLS protocol identifiers (`TLSv1.2`/`TLSv1.3`).
 */
class VersionParityTest {

    private val versionRegex = Regex("""\bv[12]\.[0-9]+(\.[0-9]+)?\b""")
    private val stringLiteralRegex = Regex(""""([^"\\]|\\.)*"""")
    private val xmlAttrRegex = Regex("""\bandroid:(text|hint|contentDescription|label|summary|title)\s*=\s*"([^"]*)"""")

    @Test
    fun appVersionMatchesBuildConfigAndExpectedRelease() {
        assertEquals("2.7.0", BuildConfig.VERSION_NAME)
        assertEquals(270, BuildConfig.VERSION_CODE)
        assertEquals(BuildConfig.VERSION_NAME, AppVersion.SEMVER)
        assertEquals("v2.7", AppVersion.APP_SERIES_VERSION)
        assertEquals("v2.7.0", AppVersion.APP_VERSION)
        assertEquals("2.7.0", AppVersion.CLIENT_VERSION_NUMBER)
        assertEquals("DarkDesk v2.7.0", AppVersion.DISPLAY_TITLE)
        assertEquals("DarkDesk v2.7.0", AppVersion.APP_FULL_TITLE)
        assertEquals("Companion · v2.7.0", AppVersion.COMPANION_TITLE)
        assertEquals("DarkDesk v2.7.0 (Android App)", AppVersion.APP_ABOUT_TITLE)
        assertEquals("2.7", AppVersion.PROTOCOL_VERSION)
        assertEquals("Protocol v2.7", AppVersion.PROTOCOL_LABEL)
    }

    @Test
    fun zeroHardcodedVersionStringsInKotlinAndXml() {
        val projectRoot = resolveProjectRoot()
        val moduleDirs = listOf(
            "app/src/main",
            "core/protocol/src/main",
            "core/transport/src/main",
            "feature/command-deck/src/main"
        ).map { File(projectRoot, it) }.filter { it.isDirectory }
        assertTrue("Expected at least app/src/main under ${projectRoot.absolutePath}", moduleDirs.isNotEmpty())

        val violations = mutableListOf<String>()

        moduleDirs.forEach { srcDir ->
            srcDir.walkTopDown()
                .filter { it.isFile }
                .forEach { file ->
                    if (file.name == "AppVersion.kt") return@forEach
                    when (file.extension.lowercase()) {
                        "kt" -> scanKotlinFile(projectRoot, file, violations)
                        "xml" -> scanXmlFile(projectRoot, file, violations)
                    }
                }
        }

        assertTrue(
            "Hardcoded v1.x/v2.x version string(s) detected outside AppVersion.kt:\n" +
                violations.joinToString("\n"),
            violations.isEmpty()
        )
    }

    private fun scanKotlinFile(root: File, file: File, violations: MutableList<String>) {
        val stripped = stripKotlinComments(file.readText())
        val relPath = file.relativeTo(root).path
        stripped.lineSequence().forEachIndexed { idx, line ->
            stringLiteralRegex.findAll(line).forEach { match ->
                val literal = match.value
                    .replace("TLSv1.2", "")
                    .replace("TLSv1.3", "")
                if (versionRegex.containsMatchIn(literal)) {
                    violations.add("$relPath:${idx + 1}: $literal")
                }
            }
        }
    }

    private fun scanXmlFile(root: File, file: File, violations: MutableList<String>) {
        val stripped = stripXmlComments(file.readText())
        val relPath = file.relativeTo(root).path
        stripped.lineSequence().forEachIndexed { idx, line ->
            if (line.contains("android:pathData")) return@forEachIndexed
            xmlAttrRegex.findAll(line).forEach { match ->
                val attrValue = match.groupValues[2]
                if (versionRegex.containsMatchIn(attrValue)) {
                    violations.add("$relPath:${idx + 1}: ${match.value}")
                }
            }
            if (relPath.contains("/values")) {
                Regex(""">([^<]*)</""").findAll(line).forEach { match ->
                    val textValue = match.groupValues[1]
                    if (versionRegex.containsMatchIn(textValue)) {
                        violations.add("$relPath:${idx + 1}: \"$textValue\"")
                    }
                }
            }
        }
    }

    private fun stripKotlinComments(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        var inString = false
        var inLineComment = false
        var inBlockComment = false
        while (i < source.length) {
            val c = source[i]
            val next = if (i + 1 < source.length) source[i + 1] else '\u0000'
            when {
                inLineComment -> {
                    if (c == '\n') {
                        inLineComment = false
                        out.append(c)
                    }
                }
                inBlockComment -> {
                    if (c == '*' && next == '/') {
                        inBlockComment = false
                        i++
                    } else if (c == '\n') {
                        out.append(c)
                    }
                }
                inString -> {
                    out.append(c)
                    if (c == '\\' && i + 1 < source.length) {
                        out.append(next)
                        i++
                    } else if (c == '"') {
                        inString = false
                    }
                }
                c == '/' && next == '/' -> {
                    inLineComment = true
                    i++
                }
                c == '/' && next == '*' -> {
                    inBlockComment = true
                    i++
                }
                c == '"' -> {
                    inString = true
                    out.append(c)
                }
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }

    private fun stripXmlComments(source: String): String {
        return Regex("""<!--[\s\S]*?-->""").replace(source) { match ->
            "\n".repeat(match.value.count { it == '\n' })
        }
    }

    private fun resolveProjectRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(4) {
            if (dir != null && File(dir, "app/src/main").isDirectory) return dir
            dir = dir?.parentFile
        }
        return File(".")
    }
}
