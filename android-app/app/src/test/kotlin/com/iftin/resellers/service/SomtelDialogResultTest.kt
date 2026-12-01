package com.iftin.resellers.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SomtelDialogResultTest {
    @Test fun recognizesCarrierResultsAcrossProducts() {
        assertTrue(SomtelDialogResult.isCarrierResult("Waxaad ku guulaysatay inaad lambarkan 629000001 u wareejiso 0.10 oo Abaal ah. | OK"))
        assertTrue(SomtelDialogResult.isCarrierResult("Waxaad ku guuleysatay inaad Daily ugu shubto 629000001. | Haye"))
        assertTrue(SomtelDialogResult.isCarrierResult("Transfer successful | OK"))
        assertTrue(SomtelDialogResult.isCarrierResult("Insufficient balance | OK"))
        assertTrue(SomtelDialogResult.isCarrierResult("Lambarkani horey ayuu u haystaa adeegga Unlimited | OK"))
    }
    @Test fun ignoresMenusAndGenericAndroidNoise() {
        for (text in listOf("", "MMI complete | OK", "Connection problem or invalid MMI code", "Geli PIN | Send | Cancel", "Abaal | Dhammays | 1. Data | Send", "Haraagaagu waa 20.00", "notification: Transfer successful")) {
            assertFalse(text, SomtelDialogResult.isCarrierResult(text))
        }
    }
}
