package com.example.core.perf

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.random.Random

/**
 * Exponential reconnect backoff with bounded jitter:
 * 1 s → 2 s → 4 s → 8 s → 16 s → 30 s (cap).
 *
 * Accepts an injectable jitter source (`0.0..1.0`) for deterministic unit tests.
 */
class ReconnectBackoff(
    private val initialDelayMs: Long = 1_000L,
    private val maxDelayMs: Long = 30_000L,
    private val multiplier: Double = 2.0,
    private val jitterFraction: Double = 0.15,
    private val randomDouble: () -> Double = { Random.nextDouble() }
) {
    private var attempt: Int = 0

    val currentAttempt: Int
        get() = attempt

    @Synchronized
    fun nextDelayMs(): Long {
        val base = (initialDelayMs.toDouble() * Math.pow(multiplier, attempt.toDouble()))
            .toLong()
            .coerceAtMost(maxDelayMs)
        attempt += 1
        if (jitterFraction <= 0.0) return base
        val sample = randomDouble().coerceIn(0.0, 1.0)
        // Spread uniformly in [-jitterFraction, +jitterFraction] around base, clamped to [initial, max]
        val delta = ((sample * 2.0) - 1.0) * jitterFraction * base
        return (base + delta.toLong()).coerceIn(initialDelayMs, maxDelayMs)
    }

    @Synchronized
    fun reset() {
        attempt = 0
    }
}

/**
 * Coalesces rapid control updates (e.g., audio volume slider drags) into at most
 * one emission per [windowMs], always delivering the latest value.
 */
class ControlBatcher<T>(
    private val scope: CoroutineScope,
    private val windowMs: Long = 50L,
    private val onFlush: suspend (T) -> Unit
) {
    private val lock = Any()
    private var pendingValue: T? = null
    private var hasPending: Boolean = false
    private var flushJob: Job? = null

    fun submit(value: T) {
        val shouldLaunch: Boolean
        synchronized(lock) {
            pendingValue = value
            hasPending = true
            shouldLaunch = flushJob?.isActive != true
            if (shouldLaunch) {
                flushJob = scope.launch {
                    delay(windowMs)
                    val toEmit = synchronized(lock) {
                        if (!hasPending) return@launch
                        val v = pendingValue
                        pendingValue = null
                        hasPending = false
                        v
                    }
                    @Suppress("UNCHECKED_CAST")
                    onFlush(toEmit as T)
                }
            }
        }
    }

    suspend fun flushNow() {
        val toEmit: Any?
        val emit: Boolean
        synchronized(lock) {
            flushJob?.cancel()
            flushJob = null
            emit = hasPending
            toEmit = pendingValue
            pendingValue = null
            hasPending = false
        }
        if (emit) {
            @Suppress("UNCHECKED_CAST")
            onFlush(toEmit as T)
        }
    }

    fun cancel() {
        synchronized(lock) {
            flushJob?.cancel()
            flushJob = null
            pendingValue = null
            hasPending = false
        }
    }
}

/**
 * Fixed-capacity float ring buffer for rolling sparkline telemetry.
 * Avoids repeated List copy allocations during high-frequency stats ticks.
 */
class FixedFloatRingBuffer(val capacity: Int = 60) {
    init {
        require(capacity > 0) { "capacity must be positive" }
    }

    private val storage = FloatArray(capacity)
    private var head: Int = 0
    private var count: Int = 0

    @Synchronized
    fun add(value: Float) {
        storage[head] = value
        head = (head + 1) % capacity
        count = min(count + 1, capacity)
    }

    @Synchronized
    fun size(): Int = count

    @Synchronized
    fun snapshot(): List<Float> {
        if (count == 0) return emptyList()
        val out = ArrayList<Float>(count)
        val start = (head - count + capacity) % capacity
        for (i in 0 until count) {
            out.add(storage[(start + i) % capacity])
        }
        return out
    }

    @Synchronized
    fun clear() {
        head = 0
        count = 0
        storage.fill(0f)
    }
}

/**
 * Power- and memory-aware polling cadence selector.
 */
object PowerStatusHelper {
    const val NORMAL_STATS_INTERVAL_MS: Long = 1_000L
    const val ECO_STATS_INTERVAL_MS: Long = 2_000L
    const val LOW_BATTERY_THRESHOLD_PERCENT: Int = 20

    fun computeStatsIntervalMs(
        isPowerSaveMode: Boolean,
        isLowRamDevice: Boolean,
        batteryPercent: Int,
        isCharging: Boolean
    ): Long {
        val lowBattery = !isCharging && batteryPercent in 1..LOW_BATTERY_THRESHOLD_PERCENT
        return if (isPowerSaveMode || isLowRamDevice || lowBattery) {
            ECO_STATS_INTERVAL_MS
        } else {
            NORMAL_STATS_INTERVAL_MS
        }
    }

    fun recommendedStatsIntervalMs(context: Context): Long {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
        val charging = bm?.isCharging == true
        return computeStatsIntervalMs(
            isPowerSaveMode = pm?.isPowerSaveMode == true,
            isLowRamDevice = am?.isLowRamDevice == true,
            batteryPercent = level,
            isCharging = charging
        )
    }
}
