package com.iftin.resellers.worker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZaadSmsLogWorkerTest {
    @Test fun routesExtraKaafiyeReceiptsOnlyForKaafiye() {
        val tenant = "25b025f2-f07c-4e61-b991-9ddfc6bfc57b"
        val soltelco = "[-ZAAD SERVICES-] SLSH1,500 ayaad kaheshay Example (252670000123) via Soltelco , Hadhaagaagu waa SLSH371,295.6"
        val edahab = "5,199 Shilling You received from Example (650000123). Txn Id : PP12345.2312.12345. Your new balance is : 6,878 Shilling. [eDahab Service-Shilling]"
        assertTrue(ZaadSmsLogWorker.supports(tenant, "222", soltelco))
        assertTrue(ZaadSmsLogWorker.supports(tenant, "eDahab-SHL", edahab))
        assertFalse(ZaadSmsLogWorker.supports("other-tenant", "222", soltelco))
        assertFalse(ZaadSmsLogWorker.supports(tenant, "9999", soltelco))
        assertFalse(ZaadSmsLogWorker.supports(tenant, "eDahab-SHL", edahab.replace("You received from", "You have sent to")))
        assertFalse(ZaadSmsLogWorker.supports(tenant, "eDahab-SHL", "Transaction Failed [eDahab Service-Shilling]"))
    }

    @Test fun acceptsEnglishAndSomaliShillingNotifications() {
        assertTrue(ZaadSmsLogWorker.isZaadShilling("[-[--ZAAD SHILLING--]-] Ref:16423175309 confirmed. SLSH12,000 Received from Customer (634000000), Your New A/C Balance is SLSH162,374.9"))
        assertTrue(ZaadSmsLogWorker.isZaadShilling("[-[--ZAAD SHILLING--]-] Tix: 123456, Waxaad SLSH4,000 ka heshay Customer (634000000) Hadhaagaaga:SLSH6,440.76"))
        assertFalse(ZaadSmsLogWorker.isZaadShilling("ZAAD SERVICES \$5 received"))
    }
    @Test fun somtelUsesNewBalanceRatherThanDeduction() {
        val body = "Xadiga \$0.50 ayaa laaga jaray.Hadhaagaga cusubi waa \$0.31 aqoonsiga tixraacu waa 04270500000156724665."
        val refund = "Dib u celinta tixraacan waa lagu guulaystay, xadiga laga jaray xisaabtadu waa \$1.00 , hadhaagaga cusubi waa \$1.81."
        org.junit.Assert.assertEquals("0.31", ZaadSmsLogWorker.extractSomtelBalance("+9999", body))
        org.junit.Assert.assertEquals("1.81", ZaadSmsLogWorker.extractSomtelBalance("9999", refund))
        org.junit.Assert.assertNull(ZaadSmsLogWorker.extractSomtelBalance("222", body))
        assertTrue(ZaadSmsLogWorker.supports("25b025f2-f07c-4e61-b991-9ddfc6bfc57b", "+9999", body))
        assertFalse(ZaadSmsLogWorker.supports("other-tenant", "+9999", body))
    }
}
