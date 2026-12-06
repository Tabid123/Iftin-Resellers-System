package com.iftin.resellers.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KaafiyeSomtelConfirmationTest {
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
