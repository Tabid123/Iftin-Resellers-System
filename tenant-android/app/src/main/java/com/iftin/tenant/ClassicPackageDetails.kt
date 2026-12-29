package com.iftin.tenant

internal enum class ClassicDetailKind { CALL, SMS, DATA, OTHER }
internal data class ClassicPackageDetail(val text: String, val kind: ClassicDetailKind)

private val promotionalClassicLabel = Regex(
    """(?i)^(?:app[\s-]*ka\s+ugu\s+raqiis(?:is)?an|data\s+raqiis\s+ah)[.!\s]*$"""
)
private val callDetail = Regex("""(?i)\b(?:daqiiqo|mins?|minutes?|calls?|voice|ku\s*hadal|hadal)\b""")
private val smsDetail = Regex("""(?i)\bsms\b""")
private val dataDetail = Regex("""(?i)(?:\b(?:data|internet|unlimited|wi-?fi|saac|maalin)\b|\d\s*(?:mb|gb|saac|maalin))""")

private fun publicClassicLabel(value: String?): String? {
    val text = value.orEmpty().trim()
    return text.takeUnless {
        it.isBlank() || it.equals("null", true) || it == "-" || it == "—" ||
            promotionalClassicLabel.matches(it)
    }
}

/**
 * The legacy tenant catalog stores the actual two display fields in
 * data_amount and connection_type_label. Explicit footer overrides take
 * precedence, but do not invent numeric allowances when the DB has none.
 */
internal fun classicPackageDetails(
    cardLeft: String?, cardRight: String?, dataAmount: String?, connectionTypeLabel: String?
): List<ClassicPackageDetail> {
    val left = publicClassicLabel(cardLeft) ?: publicClassicLabel(dataAmount)
    val right = publicClassicLabel(cardRight) ?: publicClassicLabel(connectionTypeLabel)
    return listOfNotNull(left, right)
        .distinctBy { it.lowercase(java.util.Locale.ROOT) }
        .map { text ->
            ClassicPackageDetail(text, when {
                smsDetail.containsMatchIn(text) -> ClassicDetailKind.SMS
                callDetail.containsMatchIn(text) -> ClassicDetailKind.CALL
                dataDetail.containsMatchIn(text) -> ClassicDetailKind.DATA
                else -> ClassicDetailKind.OTHER
            })
        }
}
