package com.example.download

import kotlinx.coroutines.delay

/**
 * Thread-safe token-bucket rate limiter that actually throttles transfer bytes/sec.
 * A limit of <= 0 disables throttling.
 */
class SpeedLimiter(
    @Volatile var maxBytesPerSecond: Long = 0L
) {
    private val lock = Any()
    private var availableTokens: Double = 0.0
    private var lastRefillNanos: Long = System.nanoTime()

    suspend fun acquire(bytes: Int) {
        if (bytes <= 0) return
        while (true) {
            val limit = maxBytesPerSecond
            if (limit <= 0L) return

            val waitMillis: Long = synchronized(lock) {
                val now = System.nanoTime()
                val elapsedSec = ((now - lastRefillNanos).coerceAtLeast(0L)) / 1_000_000_000.0
                lastRefillNanos = now
                val maxBurst = limit.toDouble().coerceAtLeast(16_384.0)
                availableTokens = (availableTokens + elapsedSec * limit).coerceAtMost(maxBurst)

                if (availableTokens >= bytes) {
                    availableTokens -= bytes
                    0L
                } else {
                    val deficit = bytes - availableTokens
                    ((deficit / limit) * 1000.0).toLong().coerceIn(5L, 500L)
                }
            }

            if (waitMillis <= 0L) return
            delay(waitMillis)
        }
    }
}
