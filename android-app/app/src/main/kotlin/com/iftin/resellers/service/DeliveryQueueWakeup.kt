package com.iftin.resellers.service

/** Realtime is only a wakeup signal. Actual delivery stays behind the existing server claim. */
internal object DeliveryQueueWakeup {
    fun shouldWake(tenant: String, device: String, rowTenant: String, rowDevice: String, status: String): Boolean =
        tenant.isNotBlank() && tenant == rowTenant && status == "pending" &&
            (rowDevice.isBlank() || rowDevice == "null" || rowDevice == device)
}
