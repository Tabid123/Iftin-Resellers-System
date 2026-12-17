package com.iftin.resellers.service

import org.junit.Assert.assertEquals
import org.junit.Test

class DeliveryPollPolicyTest {
    @Test fun busyAlwaysDrainsFast() {
        for (connected in listOf(true, false)) {
            assertEquals(2000L, DeliveryPollPolicy.delayMs(true, connected, 999999L, 500L))
        }
    }

    @Test fun disconnectedBackoffAndReset() {
        for ((idle, target) in listOf(59999L to 4000L, 60000L to 8000L,
            299999L to 8000L, 300000L to 12000L, 599999L to 12000L,
            600000L to 15000L, 0L to 4000L)) {
            assertEquals(target, DeliveryPollPolicy.delayMs(false, false, idle, 0L))
            assertEquals(target - 500L, DeliveryPollPolicy.delayMs(false, false, idle, 999L))
        }
    }

    @Test fun healthySocketKeepsSlowSafetyCheck() {
        assertEquals(120000L, DeliveryPollPolicy.delayMs(false, true, 0L, 0L))
    }
}
