package com.example

import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import com.example.network.ProtocolV17Ext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolV17Test {

    @Test
    fun `all 45 v17 packets round trip accurately`() {
        val samples = ProtocolV17Ext.selfTestSamples()
        assertEquals(45, samples.size)
        for (sample in samples) {
            val encoded = DarkDeskProtocol.encodeControlPacket(sample)
            val decoded = DarkDeskProtocol.decodeControlFrame(encoded)
            assertEquals("Mismatch on ${sample::class.simpleName}", sample, decoded)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `docker control rejects unsafe container ID`() {
        DarkDeskProtocol.encodeControlPacket(
            ControlPacket.DockerControl("restart", "web; rm -rf /")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `systemd control rejects unsafe unit name`() {
        DarkDeskProtocol.encodeControlPacket(
            ControlPacket.SystemdControl("restart", "nginx && reboot")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `wol rejects invalid MAC address`() {
        DarkDeskProtocol.encodeControlPacket(
            ControlPacket.WolRequest("not-a-mac")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `folder sync blocks path traversal`() {
        DarkDeskProtocol.encodeControlPacket(
            ControlPacket.FolderSync("delta", "../../etc/passwd")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `access profile rejects unknown role`() {
        DarkDeskProtocol.encodeControlPacket(
            ControlPacket.AccessProfileSync("root_superadmin", "dev_1")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `guest drop url rejects javascript scheme`() {
        DarkDeskProtocol.encodeControlPacket(
            ControlPacket.GuestDropUrl(true, "javascript:alert(1)", 60)
        )
    }

    @Test
    fun `handshake negotiates v17 capabilities cleanly`() {
        val v16 = DarkDeskProtocol.parseHandshakeResponse(
            """{"host_version":"1.6","protocol_version":"1.6","capabilities":["tls","notifications"]}"""
        )
        assertNotNull(v16)
        assertTrue(v16!!.supportsCompanion)
        assertTrue(v16.supportsEcosystem)
        assertFalse(v16.supportsV17)

        val v17 = DarkDeskProtocol.parseHandshakeResponse(
            DarkDeskProtocol.buildHandshakeResponseJson(
                hostVersion = "1.7",
                protocolVersion = "1.7",
                capabilities = listOf("tls", "notifications", "terminal", "panic_lock")
            )
        )
        assertNotNull(v17)
        assertTrue(v17!!.supportsV17)
    }

    @Test
    fun `runSelfTest verifies all 85 packets`() {
        val res = DarkDeskProtocol.runSelfTest()
        assertTrue(res.detail, res.passed)
        assertEquals(85, res.packetCount)
    }
}
