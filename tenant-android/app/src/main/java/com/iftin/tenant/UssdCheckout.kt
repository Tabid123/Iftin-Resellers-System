package com.iftin.tenant

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.math.RoundingMode

internal fun prepareUssd(context: Context, tenant: String, provider: String, pack: JSONObject,
                         payment: JSONObject, sender: String, receiver: String, hargeisaCustomer: String? = null): String {
    val config = context.assets.open("catalog-api.json").bufferedReader().use { JSONObject(it.readText()) }
    fun request(path: String, body: Any? = null): String {
        val conn = URL(config.getString("url").trimEnd('/') + "/rest/v1/" + path).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            val key = config.getString("publicKey")
            conn.setRequestProperty("apikey", key)
            if (!key.startsWith("sb_publishable_")) conn.setRequestProperty("Authorization", "Bearer $key")
            conn.setRequestProperty("x-tenant-id", tenant)
            if (body != null) {
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                if (path.startsWith("pending_online_payments")) conn.setRequestProperty("Prefer", "return=representation")
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            if ((hargeisaCustomer != null || path.startsWith("pending_online_payments")) && conn.responseCode !in 200..299) {
                val reason = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IOException(when {
                    "Package is unavailable in this workspace" in reason -> "Xirmadan hadda lama heli karo. Dib u fur xirmada."
                    "Qiimaha xirmadu" in reason -> "Qiimaha xirmadu wuu is beddelay. Dib u fur xirmada."
                    "Hubi lambarrada" in reason -> "Hubi lambarrada lacagta iyo xirmada."
                    else -> "Adeegga lacag-bixinta ayaa diiday codsiga (${conn.responseCode})."
                })
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally { conn.disconnect() }
    }
    val id = pack.getString("id")
    if (hargeisaCustomer != null) {
        val price = pack.optString("selling_price").toBigDecimalOrNull()
            ?.let { runCatching { it.longValueExact() }.getOrNull() }?.takeIf { it > 0 }
            ?: throw IOException("Qiimaha xirmada lama helin.")
        val body = JSONObject().put("p_package", id).put("p_payment", payment.getString("id"))
            .put("p_sender", sender).put("p_receiver", receiver)
            .put("p_customer", hargeisaCustomer).put("p_price", price)
        val expected = buildNativeDial(payment, price.toBigDecimal())
        // Bind only this new checkout to its initiating installation; never register by phone.
        val pushToken = runCatching {
            if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) null
            else com.google.android.gms.tasks.Tasks.await(
                com.google.firebase.messaging.FirebaseMessaging.getInstance().token,
                2, java.util.concurrent.TimeUnit.SECONDS
            )
        }.getOrNull()
        val rpcName = if (!pushToken.isNullOrBlank()) {
            body.put("p_push_token", pushToken)
            "rpc/start_native_hargeisa_checkout"
        } else "rpc/start_hargeisa_payment_checkout"
        val dial = org.json.JSONTokener(request(rpcName, body)).nextValue()
        if (dial !is String || dial != expected) {
            throw IOException("Hubi habka lacag-bixinta. Dib u fur xirmada.")
        }
        return dial
    }
    val fresh = JSONArray(request("rpc/get_public_packages", JSONObject().put("p_provider_id", provider)))
        .rows().firstOrNull { it.optString("id") == id && it.optString("provider_id") == provider && it.optBoolean("is_active") }
        ?: throw IOException("Xirmadan hadda lama heli karo.")
    val amount = fresh.optString("selling_price").toBigDecimalOrNull()
    val shown = pack.optString("selling_price").toBigDecimalOrNull()
    if (amount == null || shown == null || amount.signum() <= 0 || amount.compareTo(shown) != 0) {
        throw IOException("Qiimaha xirmada ayaa is beddelay. Dib u fur xirmada.")
    }
    val dial = buildNativeDial(payment, amount)
    val paymentName = payment.getString("provider_name")
    val filters = mapOf("tenant_id" to tenant, "provider_id" to provider,
        "sender_phone" to sender, "receiver_phone" to receiver, "package_id" to id,
        "expected_amount" to amount.toPlainString(), "payment_provider" to paymentName, "status" to "pending")
        .entries.joinToString("&") { (key, value) -> "$key=eq." + Uri.encode(value) }
    val since = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
        timeZone = java.util.TimeZone.getTimeZone("UTC")
    }.format(java.util.Date(System.currentTimeMillis() - 600_000))
    if (JSONArray(request("pending_online_payments?select=id&$filters&discovery_id=is.null&created_at=gte.${Uri.encode(since)}&limit=1")).length() == 0) {
        val order = JSONObject().put("tenant_id", tenant).put("sender_phone", sender).put("receiver_phone", receiver)
            .put("verified_phone", "").put("provider_id", provider).put("package_id", id)
            .put("payment_provider", paymentName).put("expected_amount", amount.toDouble()).put("status", "pending")
        val result = JSONArray(request("pending_online_payments?select=tenant_id,provider_id,package_id,expected_amount,status", JSONArray().put(order)))
        val inserted = result.optJSONObject(0)
        if (result.length() != 1 || inserted == null || inserted.optString("tenant_id") != tenant ||
            inserted.optString("provider_id") != provider || inserted.optString("package_id") != id ||
            inserted.optString("status") != "pending" || inserted.optString("expected_amount").toBigDecimalOrNull()?.compareTo(amount) != 0) {
            throw IOException("Qiimaha xirmada ayaa is beddelay. Dib u fur xirmada.")
        }
    }
    return dial
}

internal fun buildNativeDial(payment: JSONObject, amount: java.math.BigDecimal): String {
    val precise = amount.stripTrailingZeros()
    if (precise.scale() > 2) throw IOException("Qiimahan laguma bixin karo USSD.")
    val dialAmount = if (precise.scale() <= 0) precise.toPlainString()
        else precise.setScale(2, RoundingMode.UNNECESSARY).toPlainString().replace('.', '*')
    val number = payment.optString("payment_number").filter { it in '0'..'9' }
    if (number.isEmpty()) throw IOException("Lambarka lacag-bixinta lama helin.")
    val prefixCode = payment.optString("prefix_code")
    val prefix = payment.optString("ussd_prefix").takeIf { it.startsWith("*") }
        ?: when (prefixCode) { "61", "77" -> "*712*"; "68" -> "*812*"; else -> prefixCode }
    val template = payment.optString("ussd_code_template")
        .replace(Regex("""\{\{?\s*(number|payment_number|phone)\s*\}\}?""", RegexOption.IGNORE_CASE), number)
        .replace(Regex("""\{\{?\s*amount\s*\}\}?""", RegexOption.IGNORE_CASE), dialAmount)
        .filterNot { it.isWhitespace() }
    val suffix = "*$number*$dialAmount#"
    val prefixPattern = Regex("""\*\d+(?:\*\d+)*\*?""")
    val dial = when {
        template.endsWith(suffix) && prefixPattern.matches(template.removeSuffix(suffix)) -> template
        prefixPattern.matches(template) -> template.trimEnd('*') + suffix
        prefixCode in setOf("61", "77") || prefix.startsWith("*712*") -> "*712$suffix"
        prefixPattern.matches(prefix) -> prefix.trimEnd('*') + suffix
        else -> throw IOException("USSD-ka habkan lama dejin.")
    }
    return dial
}
