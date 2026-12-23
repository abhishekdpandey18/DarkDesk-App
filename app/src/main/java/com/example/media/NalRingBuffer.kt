package com.example.media

/**
 * Bounded single-producer / single-consumer ring buffer for raw Annex-B NAL video frames.
 * Drops the oldest frame automatically under backpressure to prioritize sub-30ms glass latency.
 */
class NalRingBuffer(private val capacity: Int = 8) {
    private val lock = Any()
    private val slots = arrayOfNulls<ByteArray>(capacity)
    private var head: Int = 0
    private var count: Int = 0
    private var droppedCount: Int = 0

    fun offer(frame: ByteArray) {
        synchronized(lock) {
            if (count == capacity) {
                slots[head] = null
                head = (head + 1) % capacity
                count--
                droppedCount++
            }
            val tail = (head + count) % capacity
            slots[tail] = frame
            count++
        }
    }

    fun poll(): ByteArray? {
        synchronized(lock) {
            if (count == 0) return null
            val frame = slots[head]
            slots[head] = null
            head = (head + 1) % capacity
            count--
            return frame
        }
    }

    fun drainDroppedCount(): Int {
        synchronized(lock) {
            val d = droppedCount
            droppedCount = 0
            return d
        }
    }

    fun clear() {
        synchronized(lock) {
            slots.fill(null)
            head = 0
            count = 0
            droppedCount = 0
        }
    }
}
