package com.iftin.resellers.worker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZaadSmsLogWorkerTest {
    @Test fun acceptsEnglishAndSomaliShillingNotifications() {
        assertTrue(ZaadSmsLogWorker.isZaadShilling("[-[--ZAAD SHILLING--]-] Ref:16423175309 confirmed. SLSH12,000 Received from Customer (634000000), Your New A/C Balance is SLSH162,374.9"))
        assertTrue(ZaadSmsLogWorker.isZaadShilling("[-[--ZAAD SHILLING--]-] Tix: 123456, Waxaad SLSH4,000 ka heshay Customer (634000000) Hadhaagaaga:SLSH6,440.76"))
        assertFalse(ZaadSmsLogWorker.isZaadShilling("ZAAD SERVICES \$5 received"))
    }
}
