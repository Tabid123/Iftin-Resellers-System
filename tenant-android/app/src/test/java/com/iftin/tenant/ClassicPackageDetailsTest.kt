package com.iftin.tenant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassicPackageDetailsTest {
    @Test fun legacyHurdaayeFieldsSupplyRealCallAndSmsValues() {
        assertEquals(
            listOf(ClassicPackageDetail("4 Daqiiqo Kuhadal", ClassicDetailKind.CALL),
                ClassicPackageDetail("4 SMS", ClassicDetailKind.SMS)),
            classicPackageDetails(null, null, "4 Daqiiqo Kuhadal", "4 SMS")
        )
        assertEquals(
            listOf(ClassicPackageDetail("14 Daqiiqo Kuhadal", ClassicDetailKind.CALL),
                ClassicPackageDetail("0 SMS", ClassicDetailKind.SMS)),
            classicPackageDetails("null", "", "14 Daqiiqo Kuhadal", "0 SMS")
        )
    }

    @Test fun explicitAdminLabelsOverrideLegacyFields() {
        assertEquals(listOf("30 Mins", "100 SMS"),
            classicPackageDetails("30 Mins", "100 SMS", "14 Daqiiqo Kuhadal", "0 SMS").map { it.text })
    }

    @Test fun excludedPromotionAndUnknownAllowanceAreNotReplacedWithInventedValues() {
        for (promo in listOf("App-ka ugu raqiisan", "Appka ugu raqiisan", "App ka ugu raqiisisan", "Data raqiis ah")) {
            assertEquals(listOf("Unlimited Internet"),
                classicPackageDetails(null, null, "Unlimited Internet", promo).map { it.text })
        }
        assertTrue(classicPackageDetails(null, null, "", "null").isEmpty())
    }

    @Test fun preservesLongAndNonNumericDatabaseValuesWithoutDuplicates() {
        val long = "1,840 daqiiqo ku hadal iyo 5 daqiiqo ku hadal dibada"
        assertEquals(long, classicPackageDetails(null, null, long, "500 SMS").first().text)
        assertEquals(listOf("Data"), classicPackageDetails(null, null, "Data", "data").map { it.text })
        assertEquals(ClassicDetailKind.CALL, classicPackageDetails(null, null, "Unlimited Voice", null).single().kind)
        assertEquals(ClassicDetailKind.SMS, classicPackageDetails(null, null, "Unlimited Internet & Kuhadal", "IP TV & SMS").last().kind)
    }
}
