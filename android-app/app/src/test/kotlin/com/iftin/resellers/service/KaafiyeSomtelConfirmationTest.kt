package com.iftin.resellers.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KaafiyeSomtelConfirmationTest {
    private val instruction = "Taabo 1 si aad u xaqiijiso ama taabo 2 si aad uga noqoto"

    @Test fun detectsInstructionAnywhereInCarrierDialog() {
        assertEquals("1", KaafiyeSomtelConfirmation.reply(instruction))
        assertEquals("1", KaafiyeSomtelConfirmation.reply("Adeegga Dhamays | " +
            instruction.replace("xaqiijiso ama", "xaqiijiso\n | ama") + ". | Cancel | Send"))
        assertNull(KaafiyeSomtelConfirmation.reply(instruction.replace("Taabo 1", "Taabo 2")))
        assertNull(KaafiyeSomtelConfirmation.reply("Send"))
    }

    @Test fun decodesSomtelAmountsForActiveOrders() {
        for ((category, prefix) in mapOf("Unlimited Data & Voice" to "137", "Muraad" to "137",
            "Casri Bundle" to "134", "VIP bundle" to "135")) {
            for ((field, price) in mapOf("50" to "0.50", "100" to "1.00")) {
                val req = requireNotNull(KaafiyeSomtelConfirmation.request(
                    "*$prefix*650000000*$field*0000#|kaafiye:$category", "650000000"))
                assertEquals(price, req.amount.toPlainString())
            }
        }
    }
}
