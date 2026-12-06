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
        val prefix = categories[category] ?: return null
        val parts = code.substringBefore('|').removeSuffix("#").split('*')
        if (parts.size !in 5..6 || parts[1] != prefix || localPhone(parts[2]) != localPhone(receiver)) return null
        if (parts.last().isEmpty() || !parts.last().all(Char::isDigit)) return null
        val money = parts[3]
        if (parts.size != 5 || !money.all(Char::isDigit)) return null
        val amount = money.toBigDecimalOrNull()?.movePointLeft(2) ?: return null
        if (amount.signum() <= 0) return null
        return Request(category, "*$prefix*", amount)
    }

    private val categories = mapOf(
        "Unlimited Data & Voice" to "137",
        "Casri Bundle" to "134",
        "Muraad" to "137",
        "VIP bundle" to "135"
    )
    private val instruction = Regex(
        """\bTaabo 1 si aad u xaqiijiso ama taabo 2 si aad uga noqoto\b""",
        RegexOption.IGNORE_CASE
    )

    fun reply(text: String): String? {
        val normalized = text.replace(Regex("""[\s\p{Z}|]+"""), " ")
        return if (instruction.containsMatchIn(normalized)) "1" else null
    }

    private fun localPhone(phone: String): String =
        phone.trim().removePrefix("+").let { value ->
            if (value.length == 12 && value.startsWith("252")) value.drop(3) else value
        }
}
