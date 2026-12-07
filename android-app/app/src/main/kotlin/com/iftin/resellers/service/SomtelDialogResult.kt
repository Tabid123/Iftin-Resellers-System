package com.iftin.resellers.service

/** A direct carrier result, not a menu, Android MMI acknowledgement or a product name. */
object SomtelDialogResult {
    fun isKaafiyeInteractiveCode(code: String): Boolean =
        code.substringBefore("|").trim().let { it.startsWith("*134*") || it.startsWith("*135*") || it.startsWith("*137*") }

    fun isMmiFailure(text: String): Boolean =
        text.contains("invalid MMI code", ignoreCase = true) ||
            text.contains("connection problem", ignoreCase = true)

    private val somaliConfirmation = Regex(
        """\btaabo\s+1\s+si\s+aad\s+u\s+xaqiijiso\s+ama\s+taabo\s+2\s+si\s+aad\s+uga\s+noqoto\b"""
    )

    fun isExplicitConfirmOne(text: String): Boolean {
        val t = text.lowercase()
        if (t.contains("pin") || t.contains("password") || t.contains("furaha") || isMmiFailure(t)) return false
        return somaliConfirmation.containsMatchIn(t) || Regex("""\b1\s*[.):=-]?\s*(?:confirm|yes|haa|xaqiiji|ogolow|sii\s+wad)\b""").containsMatchIn(t)
    }

    fun isCarrierResult(text: String): Boolean {
        val t = text.lowercase().trim()
        if (t.isBlank() || t.contains("notification:") || t.contains("using your microphone") ||
            t.contains("using your camera") || t.contains("play store")) return false
        val success = Regex("""\b(?:ku\s+guul[ae]ysatay|ugu\s+shubtay|u\s+shubtay|loo\s+diray|lagu\s+shubay|successfully\s+(?:sent|transferred|activated)|transfer\s+successful|transaction\s+successful)\b""").containsMatchIn(t)
        val failure = Regex("""\b(?:khalad|fashil(?:may)?|insufficient|invalid\s+(?:number|pin)|unrecognized\s+mobile\s+number|failed|denied|rejected|waxba\s+kama\s+dhicin|already\s+(?:active|subscribed))\b""").containsMatchIn(t) ||
            (Regex("""\b(?:horey|horay|hore)\b""").containsMatchIn(t) &&
             Regex("""\b(?:haystaa|furtay|furatay|leeyahay)\b""").containsMatchIn(t))
        return success || failure
    }
}
