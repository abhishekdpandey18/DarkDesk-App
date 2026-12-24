package com.example

import com.darkdesk.protocol.CommandExecutionStatus
import com.darkdesk.protocol.ProtocolV27Opcodes
import com.example.core.protocol.ProtocolCapabilities
import com.example.data.UnifiedMacro
import com.example.data.UnifiedMacroSerializer
import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies DarkDesk v2.7.0 strict Protocol v2.7 contract, `0x5A CommandAbort`,
 * extended `0x53`/`0x54` fields (`exec_id`, `biometric_verified`, `requires_root`, `aborted`),
 * and `UnifiedMacro.requiresRoot` JSON round-trip.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProtocolV27ParityTest {

    @Test
    fun strictV27ProtocolGateAcceptsOnlyV27Hosts() {
        assertTrue(ProtocolCapabilities.isProtocolSupported("2.7"))
        assertTrue(ProtocolCapabilities.isProtocolSupported("2.7.0"))
        assertTrue(ProtocolCapabilities.isProtocolSupported("v2.7.1"))

        assertFalse(ProtocolCapabilities.isProtocolSupported("2.6"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("2.5"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("2.4"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("2.3"))
        assertFalse(ProtocolCapabilities.isProtocolSupported("3.0"))
        assertFalse(ProtocolCapabilities.isProtocolSupported(""))
    }

    @Test
    fun commandAbort0x5ARoundTripsCleanly() {
        assertEquals(0x5A.toByte(), ProtocolV27Opcodes.TYPE_COMMAND_ABORT)
        val abort = ControlPacket.CommandAbort(execId = "exec_abc123", signal = "SIGINT")
        val encoded = DarkDeskProtocol.encodeControlPacket(abort)
        val decoded = DarkDeskProtocol.decodeControlFrame(encoded) as ControlPacket.CommandAbort
        assertEquals("exec_abc123", decoded.execId)
        assertEquals("SIGINT", decoded.signal)
    }

    @Test
    fun macroExecuteAndOutputPreserveExecIdBiometricElevationAndAbortedStatus() {
        val exec = ControlPacket.MacroCommandExecute(
            macroId = "sudo_restart_nginx",
            confirmed = true,
            sourceSurface = "command_deck",
            execId = "mac_998877",
            biometricVerified = true,
            requiresRoot = true
        )
        val execDecoded = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(exec)
        ) as ControlPacket.MacroCommandExecute
        assertEquals("mac_998877", execDecoded.execId)
        assertTrue(execDecoded.biometricVerified)
        assertTrue(execDecoded.requiresRoot)
        assertEquals("command_deck", execDecoded.sourceSurface)

        val out = ControlPacket.MacroCommandOutput(
            macroId = "sudo_restart_nginx",
            status = "aborted",
            exitCode = 130,
            stdoutChunk = "terminated",
            durationMs = 450L,
            execId = "mac_998877"
        )
        val outDecoded = DarkDeskProtocol.decodeControlFrame(
            DarkDeskProtocol.encodeControlPacket(out)
        ) as ControlPacket.MacroCommandOutput
        assertEquals("aborted", outDecoded.status)
        assertEquals("mac_998877", outDecoded.execId)
        assertEquals(CommandExecutionStatus.ABORTED, CommandExecutionStatus.fromWire(outDecoded.status, outDecoded.exitCode))
    }

    @Test
    fun unifiedMacroSerializesRequiresRootFlag() {
        val macro = UnifiedMacro(
            id = "mac_root",
            label = "Restart Service",
            requiresRoot = true
        )
        val json = UnifiedMacroSerializer.encodeList(listOf(macro))
        assertTrue(json.contains(""""requires_root":true"""))
        val decoded = UnifiedMacroSerializer.decodeList(json, fallbackToDefaults = false)
        assertEquals(1, decoded.size)
        assertTrue(decoded.first().requiresRoot)
    }
}
