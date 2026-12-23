package com.example

import com.example.core.perf.ControlBatcher
import com.example.core.perf.FixedFloatRingBuffer
import com.example.core.perf.PowerStatusHelper
import com.example.core.perf.ReconnectBackoff
import com.example.core.ui.DarkDeskMotion
import com.example.core.ui.MotionPolicy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PerformanceUtilsTest {

    @Test
    fun appVersion_isV172WithProtocolV17() {
        assertEquals("v1.7.2", AppVersion.APP_VERSION)
        assertEquals("DarkDesk v1.7.2", AppVersion.APP_FULL_TITLE)
        assertEquals("1.7.2", AppVersion.CLIENT_VERSION_NUMBER)
        assertEquals("1.7", AppVersion.PROTOCOL_VERSION)
    }

    @Test
    fun reconnectBackoff_growsExponentiallyCapsAndResets() {
        // Sample = 0.5 produces zero jitter offset
        val backoff = ReconnectBackoff(
            initialDelayMs = 1_000L,
            maxDelayMs = 30_000L,
            jitterFraction = 0.15,
            randomDouble = { 0.5 }
        )
        assertEquals(1_000L, backoff.nextDelayMs())
        assertEquals(2_000L, backoff.nextDelayMs())
        assertEquals(4_000L, backoff.nextDelayMs())
        assertEquals(8_000L, backoff.nextDelayMs())
        assertEquals(16_000L, backoff.nextDelayMs())
        assertEquals(30_000L, backoff.nextDelayMs())
        assertEquals(30_000L, backoff.nextDelayMs())

        backoff.reset()
        assertEquals(0, backoff.currentAttempt)
        assertEquals(1_000L, backoff.nextDelayMs())
    }

    @Test
    fun reconnectBackoff_jitterStaysWithinBounds() {
        val low = ReconnectBackoff(1_000L, 30_000L, jitterFraction = 0.2, randomDouble = { 0.0 })
        val high = ReconnectBackoff(1_000L, 30_000L, jitterFraction = 0.2, randomDouble = { 1.0 })
        // First delay is clamped >= initialDelayMs
        assertEquals(1_000L, low.nextDelayMs())
        assertEquals(1_200L, high.nextDelayMs())
        // Second delay base = 2000ms -> [1600, 2400]
        assertEquals(1_600L, low.nextDelayMs())
        assertEquals(2_400L, high.nextDelayMs())
    }

    @Test
    fun fixedFloatRingBuffer_wrapsAndPreservesOrder() {
        val buf = FixedFloatRingBuffer(capacity = 4)
        assertEquals(emptyList<Float>(), buf.snapshot())

        buf.add(1f)
        buf.add(2f)
        buf.add(3f)
        assertEquals(3, buf.size())
        assertEquals(listOf(1f, 2f, 3f), buf.snapshot())

        buf.add(4f)
        buf.add(5f)
        buf.add(6f)
        assertEquals(4, buf.size())
        assertEquals(listOf(3f, 4f, 5f, 6f), buf.snapshot())

        buf.clear()
        assertEquals(0, buf.size())
        assertTrue(buf.snapshot().isEmpty())
    }

    @Test
    fun controlBatcher_coalescesRapidUpdatesAndEmitsLatest() = runTest {
        val emitted = mutableListOf<Float>()
        val batcher = ControlBatcher<Float>(this, windowMs = 50L) { emitted.add(it) }

        batcher.submit(0.1f)
        batcher.submit(0.4f)
        batcher.submit(0.8f)

        advanceTimeBy(49L)
        runCurrent()
        assertTrue(emitted.isEmpty())

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(listOf(0.8f), emitted)
    }

    @Test
    fun powerStatusHelper_slowsPollingInEcoConditions() {
        assertEquals(
            PowerStatusHelper.NORMAL_STATS_INTERVAL_MS,
            PowerStatusHelper.computeStatsIntervalMs(
                isPowerSaveMode = false,
                isLowRamDevice = false,
                batteryPercent = 80,
                isCharging = false
            )
        )
        assertEquals(
            PowerStatusHelper.ECO_STATS_INTERVAL_MS,
            PowerStatusHelper.computeStatsIntervalMs(
                isPowerSaveMode = true,
                isLowRamDevice = false,
                batteryPercent = 80,
                isCharging = false
            )
        )
        assertEquals(
            PowerStatusHelper.ECO_STATS_INTERVAL_MS,
            PowerStatusHelper.computeStatsIntervalMs(
                isPowerSaveMode = false,
                isLowRamDevice = true,
                batteryPercent = 80,
                isCharging = false
            )
        )
        assertEquals(
            PowerStatusHelper.ECO_STATS_INTERVAL_MS,
            PowerStatusHelper.computeStatsIntervalMs(
                isPowerSaveMode = false,
                isLowRamDevice = false,
                batteryPercent = 15,
                isCharging = false
            )
        )
        assertEquals(
            PowerStatusHelper.NORMAL_STATS_INTERVAL_MS,
            PowerStatusHelper.computeStatsIntervalMs(
                isPowerSaveMode = false,
                isLowRamDevice = false,
                batteryPercent = 15,
                isCharging = true
            )
        )
    }

    @Test
    fun motionPolicy_respectsAccessibilityAndPowerState() {
        val defaultPolicy = MotionPolicy()
        assertTrue(defaultPolicy.allowDecorativeMotion)
        assertTrue(defaultPolicy.allowContinuousPulse)
        assertEquals(200, defaultPolicy.effectiveDurationMs(200))
        assertEquals(DarkDeskMotion.MAX_DECORATIVE_MS, defaultPolicy.effectiveDurationMs(900))

        val reduced = MotionPolicy(reduceMotion = true)
        assertFalse(reduced.allowDecorativeMotion)
        assertFalse(reduced.allowContinuousPulse)
        assertEquals(0, reduced.effectiveDurationMs(250))

        val eco = MotionPolicy(powerSave = true)
        assertFalse(eco.allowDecorativeMotion)
        assertFalse(eco.allowContinuousPulse)

        val lowRam = MotionPolicy(lowRam = true)
        assertFalse(lowRam.allowDecorativeMotion)
        assertFalse(lowRam.allowContinuousPulse)
    }
}
