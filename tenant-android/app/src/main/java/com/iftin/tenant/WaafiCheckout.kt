package com.iftin.tenant

import android.content.Context
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

internal fun submitWaafi(context: Context, tenant: String, pack: JSONObject, method: String, sender: String, receiver: String, provider: String): String {
    val settings = context.assets.open("catalog-api.json").bufferedReader().use { JSONObject(it.readText()) }
    val prefs = context.getSharedPreferences("waafi-attempts", Context.MODE_PRIVATE)
    val signature = listOf(tenant, pack, method, sender, receiver).joinToString("|")
    val ref = synchronized(WaafiLock) {
        prefs.getString(signature, null) ?: UUID.randomUUID().toString().also {
            if (!prefs.edit().putString(signature, it).commit()) throw IOException("Dalabka lama keydin.")
        }
    }
    val body = JSONObject().put("tenant_id", tenant).put("package_id", pack.getString("id")).put("payment_provider_id", method)
        .put("payer_phone", sender).put("receiver_phone", receiver).put("client_reference", ref)
    val connection = URL(settings.getString("url").trimEnd('/') + "/functions/v1/waafipay-purchase").openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "POST"
        connection.connectTimeout = 8000
        connection.readTimeout = 65000
        connection.doOutput = true
        val key = settings.getString("publicKey")
        connection.setRequestProperty("apikey", key)
        if (!key.startsWith("sb_publishable_")) connection.setRequestProperty("Authorization", "Bearer $key")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val ok = connection.responseCode in 200..299
        val stream = (if (ok) connection.inputStream else connection.errorStream) ?: throw IOException("Xaaladda lacagta lama xaqiijin.")
        val result = stream.bufferedReader().use { JSONObject(it.readText()) }
        if (!ok || !result.optBoolean("payment_approved")) {
            if (result.optString("error") in setOf("payment_declined", "payment_cancelled", "insufficient_balance", "payment_failed")) prefs.edit().remove(signature).commit()
            throw IOException(result.optString("message", "Xaaladda lacagta lama xaqiijin."))
        }
        val receipt = "Lacagta waa la xaqiijiyey. " + result.optString("reference_id", ref)
        recordNativePurchase(context, tenant, pack, sender, receiver, receipt, result.optString("order_id"), provider)
        prefs.edit().remove(signature).commit()
        return receipt
    } finally { connection.disconnect() }
}

private object WaafiLock
