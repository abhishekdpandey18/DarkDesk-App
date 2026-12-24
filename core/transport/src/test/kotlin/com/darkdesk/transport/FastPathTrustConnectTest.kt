package com.darkdesk.transport

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FastPathTrustConnectTest {

    @Test
    fun trustedHostCachePersistsAtomicallyAndSmoothsRtt() {
        val tempFile = File.createTempFile("dd_l1_cache_", ".tsv")
        tempFile.deleteOnExit()
        try {
            val writer = TrustedHostCache(tempFile)
            writer.upsert(
                CachedTrustedHost(
                    deviceId = "pc-alpha",
                    hostName = "Arch Box",
                    spkiPin = "pin_abc",
                    lastIp = "192.168.1.50",
                    lastPort = 5901,
                    lastSeenMs = 1_000L,
                    avgRttMs = 20
                )
            )
            writer.upsert(
                CachedTrustedHost(
                    deviceId = "pc-alpha",
                    hostName = "Arch Box",
                    spkiPin = "pin_abc",
                    lastIp = "192.168.1.50",
                    lastPort = 5901,
                    lastSeenMs = 2_000L,
                    avgRttMs = 4
                )
            )
            val reader = TrustedHostCache(tempFile)
            val loaded = reader.get("pc-alpha")
            assertNotNull(loaded)
            assertEquals("192.168.1.50", loaded?.lastIp)
            assertEquals("Arch Box", loaded?.hostName)
            assertEquals(16, loaded?.avgRttMs) // (20*3 + 4)/4 = 16
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun happyEyeballsRaceSelectsFastestWinnerAndFiresUdpWake() = runTest {
        var udpWakeFired = false
        val cached = listOf(
            CachedTrustedHost("pc-1", "Workstation", "pin1", "192.168.1.42", 5901, lastSeenMs = 999L)
        )
        val candidates = FastPathTrustConnect.buildCandidates(cached, includeUsbLoopback = true)
        assertEquals(2, candidates.size)
        assertEquals(FastPathLane.USB_LOOPBACK, candidates[0].lane)
        assertEquals(FastPathLane.CACHED_LAN_IP, candidates[1].lane)

        val winner = FastPathTrustConnect.raceHappyEyeballs(
            candidates = candidates,
            timeoutMs = 1_000L,
            onFireUdpWake = { udpWakeFired = true },
            probe = { cand ->
                if (cand.lane == FastPathLane.CACHED_LAN_IP) {
                    delay(10L)
                    10
                } else {
                    delay(200L)
                    200
                }
            }
        )
        assertNotNull(winner)
        assertEquals(FastPathLane.CACHED_LAN_IP, winner?.candidate?.lane)
        assertEquals(10, winner?.rttMs)
        assertTrue(udpWakeFired)
    }

    @Test
    fun usbUpgradeRuleOnlyUpgradesFromLanOrNull() {
        assertTrue(FastPathTrustConnect.shouldUpgradeLink(null, FastPathLane.CACHED_LAN_IP))
        assertTrue(FastPathTrustConnect.shouldUpgradeLink(FastPathLane.CACHED_LAN_IP, FastPathLane.USB_LOOPBACK))
        assertTrue(FastPathTrustConnect.shouldUpgradeLink(FastPathLane.UDP_WAKE, FastPathLane.USB_LOOPBACK))
        assertFalse(FastPathTrustConnect.shouldUpgradeLink(FastPathLane.USB_LOOPBACK, FastPathLane.CACHED_LAN_IP))
        assertFalse(FastPathTrustConnect.shouldUpgradeLink(FastPathLane.CACHED_LAN_IP, FastPathLane.UDP_WAKE))
    }
}
