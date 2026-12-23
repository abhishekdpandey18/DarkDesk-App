package com.example.media

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReferenceArray

/**
 * Lock-free single-producer / single-consumer ring buffer for raw Annex-B NAL video frames.
 * Drops the oldest frame automatically under backpressure to prioritize sub-30ms glass latency.
 */
class NalRingBuffer(private val capacity: Int = 8) {
    private val slots = AtomicReferenceArray<ByteArray?>(capacity)
    private val writeIdx = AtomicInteger(0)
    private val readIdx = AtomicInteger(0)
    private val droppedCount = AtomicInteger(0)

    fun offer(frame: ByteArray) {
        val w = writeIdx.get()
        val r = readIdx.get()
        if (w - r >= capacity) {
            // Advance reader to drop the oldest stale frame
            readIdx.compareAndSet(r, r + 1)
            droppedCount.incrementAndGet()
        }
        slots.set(Math.floorMod(w, capacity), frame)
        writeIdx.lazySet(w + 1)
    }

    fun poll(): ByteArray? {
        val r = readIdx.get()
        val w = writeIdx.get()
        if (r >= w) return null
        val idx = Math.floorMod(r, capacity)
        val frame = slots.getAndSet(idx, null)
        readIdx.lazySet(r + 1)
        return frame
    }

    fun drainDroppedCount(): Int = droppedCount.getAndSet(0)

    fun clear() {
        for (i in 0 until capacity) {
            slots.set(i, null)
        }
        readIdx.set(0)
        writeIdx.set(0)
        droppedCount.set(0)
    }
}
