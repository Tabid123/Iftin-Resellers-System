package com.iftin.tenant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

internal fun offlineNumber(context: Context, tenant: String, field: String): String =
    context.getSharedPreferences("offline-numbers", Context.MODE_PRIVATE).getString("$tenant:$field", "").orEmpty()

internal fun nativePurchases(context: Context, tenant: String): JSONArray =
    JSONArray(context.getSharedPreferences("native-purchases", Context.MODE_PRIVATE).getString(tenant, "[]") ?: "[]")

@Synchronized
private fun savePurchase(context: Context, tenant: String, order: JSONObject) {
    val id = order.optString("id")
    val previous = nativePurchases(context, tenant).rows()
    val rows = JSONArray(listOf(order) + previous.filterNot { id.isNotBlank() && it.optString("id") == id })
    if (!context.getSharedPreferences("native-purchases", Context.MODE_PRIVATE)
        .edit().putString(tenant, rows.toString()).commit()) throw IOException("Dalabka lama kaydin.")
}

internal fun recordNativePurchase(context: Context, tenant: String, pack: JSONObject, sender: String, receiver: String, note: String, orderId: String = "", provider: String = "") {
    savePurchase(context, tenant, JSONObject().put("package_name", pack.optString("package_name"))
        .put("sender_phone", sender).put("receiver_phone", receiver).put("note", note)
        .put("selling_price", pack.opt("selling_price")).put("source", "Online")
        .put("provider_id", provider).put("created_at", nativeOrderDate())
        .apply { if (orderId.isNotBlank()) put("id", orderId) })
}

internal fun queueNativeOffline(context: Context, tenant: String, provider: String, pack: JSONObject,
    payment: JSONObject, sender: String, receiver: String): String {
    val price = pack.optString("selling_price").toBigDecimalOrNull()
        ?: throw IOException("Qiimaha xirmada lama helin.")
    if (price.signum() <= 0) throw IOException("Qiimaha xirmada lama helin.")
    val dial = buildNativeDial(payment, price)
    val last = nativePurchases(context, tenant).rows().firstOrNull { row ->
        row.optBoolean("queued") && row.optString("sender_phone") == sender &&
            row.optString("receiver_phone") == receiver && row.optString("package_id") == pack.optString("id")
    }
    if (last != null) throw IOException("Dalabkan hore ayaa loo kaydiyey. Sug inta internet-ku soo noqonayo.")
    val order = JSONObject().put("id", UUID.randomUUID().toString()).put("tenant_id", tenant)
        .put("provider_id", provider).put("package_id", pack.getString("id"))
        .put("customer_phone", sender).put("sender_phone", sender).put("receiver_phone", receiver)
        .put("package_name", pack.getString("package_name")).put("data_amount", pack.optString("data_amount"))
        .put("selling_price", price.toDouble()).put("cost_price", 0)
        .put("payment_provider_id", payment.getString("id")).put("payment_number", payment.getString("payment_number"))
        .put("status", "pending_payment").put("delivery_status", "pending")
    savePurchase(context, tenant, JSONObject(order.toString()).put("queued", true)
        .put("note", "Dalabka ayaa sugaya internet.").put("source", "Offline").put("created_at", nativeOrderDate()))
    return dial
}

internal fun syncNativeOffline(context: Context, tenant: String) {
    val rows = nativePurchases(context, tenant).rows().filter { it.optBoolean("queued") }
    if (rows.isEmpty()) return
    val settings = context.assets.open("catalog-api.json").bufferedReader().use { JSONObject(it.readText()) }
    for (row in rows) {
        val order = JSONObject(row.toString()).apply { remove("queued"); remove("note") }
        val conn = URL(settings.getString("url").trimEnd('/') + "/rest/v1/orders?on_conflict=id").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 4000
            conn.readTimeout = 4000
            val key = settings.getString("publicKey")
            conn.setRequestProperty("apikey", key)
            if (!key.startsWith("sb_publishable_")) conn.setRequestProperty("Authorization", "Bearer $key")
            conn.setRequestProperty("x-tenant-id", tenant)
            conn.setRequestProperty("Prefer", "resolution=ignore-duplicates")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true
            conn.outputStream.use { it.write(order.toString().toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            if (status >= 500 || status == 429 || status in 401..403) return
            if (status !in 200..299) continue
            markSynced(context, tenant, order.getString("id"))
        } finally { conn.disconnect() }
    }
}

@Synchronized
private fun markSynced(context: Context, tenant: String, id: String) {
    val rows = nativePurchases(context, tenant).rows().map {
        if (it.optString("id") == id) it.put("queued", false).put("note", "Dalabka server-ka ayaa loo gudbiyey.") else it
    }
    context.getSharedPreferences("native-purchases", Context.MODE_PRIVATE).edit().putString(tenant, JSONArray(rows).toString()).commit()
}

private fun nativeOrderDate(): String = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
