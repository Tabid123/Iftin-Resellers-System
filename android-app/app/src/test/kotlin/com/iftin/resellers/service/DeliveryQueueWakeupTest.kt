package com.iftin.resellers.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryQueueWakeupTest {
    @Test fun wakesForUnassignedAndOwnPendingOrders() {
        assertTrue(DeliveryQueueWakeup.shouldWake("tenant", "device", "tenant", "", "pending"))
        assertTrue(DeliveryQueueWakeup.shouldWake("tenant", "device", "tenant", "null", "pending"))
        assertTrue(DeliveryQueueWakeup.shouldWake("tenant", "device", "tenant", "device", "pending"))
    }
    @Test fun ignoresOtherTenantsDevicesAndCompletedOrders() {
        assertFalse(DeliveryQueueWakeup.shouldWake("tenant", "device", "other", "", "pending"))
        assertFalse(DeliveryQueueWakeup.shouldWake("tenant", "device", "tenant", "other", "pending"))
        assertFalse(DeliveryQueueWakeup.shouldWake("tenant", "device", "tenant", "", "completed"))
        assertFalse(DeliveryQueueWakeup.shouldWake("tenant", "device", "tenant", "", "processing"))
    }
}
