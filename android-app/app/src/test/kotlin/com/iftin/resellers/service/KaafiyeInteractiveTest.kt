package com.iftin.resellers.service
import org.junit.Assert.*
import org.junit.Test
class KaafiyeInteractiveTest {
    @Test fun explicitConfirmationOnly() {
        assertTrue(SomtelDialogResult.isExplicitConfirmOne("Confirm purchase: 1. Haa 2. Maya"))
        assertTrue(SomtelDialogResult.isExplicitConfirmOne("1: Confirm 2: Cancel"))
        assertFalse(SomtelDialogResult.isExplicitConfirmOne("Enter PIN 1"))
        assertFalse(SomtelDialogResult.isExplicitConfirmOne("1. 500MB 2. 1GB"))
        assertTrue(SomtelDialogResult.isMmiFailure("Connection problem or invalid MMI code."))
        assertTrue(SomtelDialogResult.isKaafiyeInteractiveCode("*134*650000000*12*0000#|kaafiye:Casri Bundle"))
        assertFalse(SomtelDialogResult.isKaafiyeInteractiveCode("*831*650000000#"))
    }
}
