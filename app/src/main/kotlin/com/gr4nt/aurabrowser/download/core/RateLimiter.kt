package com.gr4nt.aurabrowser.download.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Token bucket shared by every connection of every download. [bytesPerSecond] = 0 means no limit.
 * [nanoTime] and [sleep] are injectable so tests can run on virtual time.
 */
class RateLimiter(
    bytesPerSecond: Long = 0,
    private val nanoTime: () -> Long = System::nanoTime,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    private val mutex = Mutex()
    @Volatile var bytesPerSecond: Long = bytesPerSecond
        set(value) {
            field = value.coerceAtLeast(0)
        }

    private var tokens = 0.0
    private var last = Long.MIN_VALUE

    suspend fun acquire(bytes: Int) {
        if (bytesPerSecond <= 0 || bytes <= 0) return
        val wait = mutex.withLock {
            val rate = bytesPerSecond.toDouble()
            val now = nanoTime()
            if (last == Long.MIN_VALUE) {
                last = now
                tokens = rate / 10 // small initial burst
            }
            tokens = (tokens + (now - last) / 1e9 * rate).coerceAtMost(rate / 4)
            last = now
            tokens -= bytes
            if (tokens >= 0) 0L else (-tokens / rate * 1000).toLong()
        }
        if (wait > 0) sleep(wait)
    }
}

/** Smoothed transfer speed and time left. */
class SpeedMeter(private val nanoTime: () -> Long = System::nanoTime) {
    private var lastBytes = -1L
    private var lastTime = 0L
    var bytesPerSecond = 0.0
        private set

    /** Feed the running total; returns the smoothed speed in bytes per second. */
    fun update(totalBytes: Long): Double {
        val now = nanoTime()
        if (lastBytes < 0) {
            lastBytes = totalBytes
            lastTime = now
            return 0.0
        }
        val dt = (now - lastTime) / 1e9
        if (dt < 0.25) return bytesPerSecond
        val instant = (totalBytes - lastBytes).coerceAtLeast(0) / dt
        bytesPerSecond = if (bytesPerSecond == 0.0) instant else bytesPerSecond * 0.7 + instant * 0.3
        lastBytes = totalBytes
        lastTime = now
        return bytesPerSecond
    }

    fun reset() {
        lastBytes = -1
        bytesPerSecond = 0.0
    }

    companion object {
        /** Seconds left, or null when unknown. */
        fun eta(downloaded: Long, total: Long, bytesPerSecond: Double): Long? =
            if (total <= 0 || bytesPerSecond < 1) null else ((total - downloaded).coerceAtLeast(0) / bytesPerSecond).toLong()
    }
}
