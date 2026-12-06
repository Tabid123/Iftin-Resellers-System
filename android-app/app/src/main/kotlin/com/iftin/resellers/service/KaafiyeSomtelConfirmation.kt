package com.iftin.resellers.service

import java.math.BigDecimal

/** Matches the initial confirmation screen for Kaafiye's Somtel bundle orders. */
internal object KaafiyeSomtelConfirmation {
    const val CATEGORY_KEY = "kaafiye_somtel_category"
    const val PREFIX_KEY = "kaafiye_somtel_prefix"
    const val AMOUNT_KEY = "kaafiye_somtel_amount"

    data class Request(val category: String, val prefix: String, val amount: BigDecimal)

    fun request(code: String, receiver: String): Request? {
        val category = code.substringAfter("|kaafiye:", "").trim()
        val (prefix, _) = categories[category] ?: return null
        val parts = code.substringBefore('|').removeSuffix("#").split('*')
        if (parts.size !in 5..6 || parts[1] != prefix || localPhone(parts[2]) != localPhone(receiver)) return null
        if (parts.last().isEmpty() || !parts.last().all(Char::isDigit)) return null
        val money = parts[3]
        val amount = when {
            parts.size == 6 -> (money + "." + parts[4].padStart(2, '0')).toBigDecimalOrNull()
            category == "Unlimited Data & Voice" && money.all(Char::isDigit) -> money.toBigDecimalOrNull()?.movePointLeft(2)
            money.length == 3 && money.startsWith('0') -> money.toBigDecimalOrNull()?.movePointLeft(2)
            else -> money.toBigDecimalOrNull()
        } ?: return null
        if (amount.signum() <= 0) return null
        return Request(category, "*$prefix*", amount)
    }

    private val categories = mapOf(
        "Unlimited Data & Voice" to ("137" to "Dhamays"),
        "Casri Bundle" to ("134" to "CASRI BUNDLE"),
        "Muraad" to ("137" to "Muraad"),
        "VIP bundle" to ("135" to "CASRI BUNDLE")
    )
    private val confirmation = Regex(
        """Ma hubtaa inaad Adeegga (.+?) \$([0-9]+(?:\.[0-9]{1,2})?) u furto Numberka (\+?\d+) Taabo 1 si aad u xaqiijiso ama taabo 2 si aad uga noqoto\.?""",
        RegexOption.IGNORE_CASE
    )

    fun reply(category: String, dialCode: String, receiver: String, amount: BigDecimal, text: String): String? {
        val (prefix, label) = categories[category] ?: return null
        if (!dialCode.startsWith("*$prefix*") || amount.signum() <= 0) return null
        val normalized = text.trim().replace(Regex("""\s+"""), " ")
        val match = confirmation.matchEntire(normalized) ?: return null
        val (actualLabel, actualAmount, actualReceiver) = match.destructured
        if (!label.equals(actualLabel, ignoreCase = true)) return null
        if (actualAmount.toBigDecimalOrNull()?.compareTo(amount) != 0) return null
        val expected = localPhone(receiver)
        if (expected.length != 9 || localPhone(actualReceiver) != expected) return null
        return "1"
    }

    private fun localPhone(phone: String): String =
        phone.trim().removePrefix("+").let { value ->
            if (value.length == 12 && value.startsWith("252")) value.drop(3) else value
        }
}
