package com.example

import com.example.data.MacroActionType
import com.example.data.MacroOutputMode
import com.example.data.MacroSyncRepository
import com.example.data.UnifiedMacro
import com.example.data.UnifiedMacroSerializer
import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolV19Test {

    @Test
    fun `v19 macro sync packets 0x50 to 0x54 round trip cleanly`() {
        val packets: List<ControlPacket> = listOf(
            ControlPacket.MacroCatalogSync(
                revisionHash = "0123456789abcdef",
                updatedAtMs = 1_750_000_000_000L,
                macrosJson = """[{"id":"m1","label":"Git"}]"""
            ),
            ControlPacket.MacroUpsert(
                macroId = "macro_deploy",
                macroJson = """{"id":"macro_deploy","label":"Deploy"}""",
                requiresHostApproval = true,
                updatedAtMs = 1_750_000_000_555L
            ),
            ControlPacket.MacroDelete("macro_old"),
            ControlPacket.MacroCommandExecute(
                macroId = "macro_deploy",
                confirmed = true,
                sourceSurface = "qs_tile"
            ),
            ControlPacket.MacroCommandOutput(
                macroId = "macro_deploy",
                status = "done",
                exitCode = 0,
                stdoutChunk = "deployed ok\n",
                stderrChunk = "",
                durationMs = 142L
            )
        )

        packets.forEach { original ->
            val encoded = DarkDeskProtocol.encodeControlPacket(original)
            val decoded = DarkDeskProtocol.decodeControlFrame(encoded)
            assertEquals(original, decoded)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `0x52 MacroDelete rejects unsafe macro IDs`() {
        DarkDeskProtocol.encodeControlPacket(ControlPacket.MacroDelete("../evil;rm -rf"))
    }

    @Test
    fun `revision hash is deterministic and sensitive to changes`() {
        val m1 = UnifiedMacro(id = "a", label = "Build", type = MacroActionType.HOST_COMMAND, command = "gradle test", updatedAtMs = 100L)
        val m2 = UnifiedMacro(id = "b", label = "Lock", type = MacroActionType.KEY_CHORD, keyChord = "SUPER+L", updatedAtMs = 200L)

        val h1 = UnifiedMacroSerializer.computeRevisionHash(listOf(m1, m2))
        val h2 = UnifiedMacroSerializer.computeRevisionHash(listOf(m2, m1))
        val h3 = UnifiedMacroSerializer.computeRevisionHash(listOf(m1.copy(command = "gradle check"), m2))

        assertEquals(h1, h2)
        assertNotEquals(h1, h3)
    }

    @Test
    fun `mergeCatalogsLww keeps newer updates across local and remote catalogs`() {
        val localOld = UnifiedMacro(id = "m1", label = "Old", updatedAtMs = 100L, order = 0)
        val localNew = UnifiedMacro(id = "m2", label = "LocalNew", updatedAtMs = 500L, order = 1)
        val remoteNew = UnifiedMacro(id = "m1", label = "RemoteNew", updatedAtMs = 300L, order = 0)
        val remoteOld = UnifiedMacro(id = "m2", label = "RemoteOld", updatedAtMs = 200L, order = 1)
        val remoteAdded = UnifiedMacro(id = "m3", label = "Added", updatedAtMs = 400L, order = 2, outputMode = MacroOutputMode.LIVE_SHEET)

        val merged = MacroSyncRepository.mergeCatalogsLww(
            local = listOf(localOld, localNew),
            remote = listOf(remoteNew, remoteOld, remoteAdded)
        )

        assertEquals(3, merged.size)
        assertEquals("RemoteNew", merged.first { it.id == "m1" }.label)
        assertEquals("LocalNew", merged.first { it.id == "m2" }.label)
        assertEquals("Added", merged.first { it.id == "m3" }.label)
        assertFalse(merged.first { it.id == "m1" }.pendingHostApproval)
        assertTrue(AppVersion.PROTOCOL_VERSION == "2.1")
    }
}
