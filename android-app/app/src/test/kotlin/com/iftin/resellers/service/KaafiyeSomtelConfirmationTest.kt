package com.iftin.resellers.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KaafiyeSomtelConfirmationTest {
    @Test fun confirmsEachCategoryAtItsExpectedPrice() {
        val phone = "650000000"
        val cases = listOf(Triple("Casri Bundle", "134", "CASRI BUNDLE"),
            Triple("Muraad", "137", "Muraad"), Triple("VIP bundle", "135", "CASRI BUNDLE"))
        for ((category, prefix, label) in cases) {
            for ((field, price) in listOf("50" to "0.50", "100" to "1.00")) {
                val request = requireNotNull(KaafiyeSomtelConfirmation.request(
                    "*$prefix*$phone*$field*0000#|kaafiye:$category", phone))
                assertEquals(price, request.amount.toPlainString())
                val prompt = "Ma hubtaa inaad Adeegga $label \$$price u furto Numberka $phone Taabo 1 si aad u xaqiijiso ama taabo 2 si aad uga noqoto."
                assertEquals("1", KaafiyeSomtelConfirmation.reply(category, request.prefix, phone, request.amount, prompt))
            }
        }
    }

    @Test fun acceptsMissingOrChangedServiceName() {
        val phone = "650000000"
        for (label in listOf("", "Adeegga ", "Adeegga Xirmo Cusub ")) {
            val prompt = "Ma hubtaa inaad ${label}\$0.50 u furto Numberka $phone Taabo 1 si aad u xaqiijiso ama taabo 2 si aad uga noqoto."
            val amount = java.math.BigDecimal("0.50")
            assertEquals("1", KaafiyeSomtelConfirmation.reply("Muraad", "*137*", phone, amount, prompt))
            assertNull(KaafiyeSomtelConfirmation.reply("Muraad", "*137*", "651111111", amount, prompt))
        }
    }

    @Test fun oneDollarUsesOneHundredCents() {
        val request = requireNotNull(KaafiyeSomtelConfirmation.request(
            "*137*650000000*100*0000#|kaafiye:Unlimited Data & Voice", "650000000"))
        assertEquals("1.00", request.amount.toPlainString())
    }

    @Test fun confirmsFiftyCentsOnly() {
        val phone = "650000000"
        val request = requireNotNull(KaafiyeSomtelConfirmation.request(
            "*137*$phone*50*0000#|kaafiye:Unlimited Data & Voice", phone))
        fun reply(price: String) = KaafiyeSomtelConfirmation.reply(
            request.category, request.prefix, phone, request.amount,
            "Ma hubtaa inaad Adeegga Dhamays \$$price u furto Numberka $phone Taabo 1 si aad u xaqiijiso ama taabo 2 si aad uga noqoto.")
        assertEquals("1", reply("0.50"))
        assertNull(reply("50"))
    }
}
