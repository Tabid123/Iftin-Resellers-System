package com.iftin.resellers.service

/** Order checks only. Realtime wakeups interrupt any of these waits. */
internal object DeliveryPollPolicy {
    fun delayMs(busy: Boolean, connected: Boolean, idleMs: Long, jitterMs: Long): Long {
        if (busy) return 2_000L
        // Spread fallback calls without exceeding the idle limit.
        val jitter = jitterMs.coerceIn(0L, 500L)
        return when {
            connected -> 120_000L - jitter
            idleMs < 60_000L -> 4_000L - jitter
            idleMs < 300_000L -> 8_000L - jitter
            idleMs < 600_000L -> 12_000L - jitter
            else -> 15_000L - jitter
        }
    }
}
