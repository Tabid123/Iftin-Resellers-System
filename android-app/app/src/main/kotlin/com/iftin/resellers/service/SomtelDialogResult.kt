package com.iftin.resellers.service

/** A direct carrier result, not a menu, Android MMI acknowledgement or a product name. */
object SomtelDialogResult {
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
