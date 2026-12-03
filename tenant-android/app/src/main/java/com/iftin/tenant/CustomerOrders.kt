package com.iftin.tenant

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

@Composable
internal fun CustomerOrders(tenant: String, tenantName: String? = null) {
    val prefs = LocalContext.current.getSharedPreferences("storefront-phone", Context.MODE_PRIVATE)
    var registered by remember(tenant) { mutableStateOf(prefs.getString(tenant, null)) }
    var phone by remember(tenant) { mutableStateOf("") }
    var input by remember(tenant) { mutableStateOf("") }
    var challenge by remember(tenant) { mutableStateOf("") }
    var issuedAt by remember(tenant) { mutableLongStateOf(0L) }
    var error by remember(tenant) { mutableStateOf("") }

    fun newCode() {
        challenge = Random.nextInt(1000, 10000).toString()
        issuedAt = SystemClock.elapsedRealtime()
        input = ""
        error = ""
    }

    val context = LocalContext.current
    var orders by remember(tenant) { mutableStateOf(emptyList<JSONObject>()) }
    var statuses by remember(tenant) { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(registered, tenant) {
        val sender = registered ?: return@LaunchedEffect
        while (true) {
            orders = nativePurchases(context, tenant).rows().filter { it.optString("sender_phone") == sender }
            val ids = orders.filterNot { it.optBoolean("queued") }.mapNotNull { row ->
                runCatching { UUID.fromString(row.optString("id")).toString() }.getOrNull()
            }.take(50)
            if (ids.isNotEmpty()) {
                val fresh = withContext(Dispatchers.IO) {
                    try { fetchNativeOrderStatuses(context, tenant, sender, ids) }
                    catch (_: java.io.IOException) { emptyMap() }
                    catch (_: org.json.JSONException) { emptyMap() }
                }
                statuses = statuses + fresh
            }
            delay(15_000)
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (registered != null) {
            Text("+252 " + registered, style = MaterialTheme.typography.titleLarge)
            if (orders.isEmpty()) Text("Weli dalab qalabkan lagama samayn.")
            orders.forEach { order ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(order.optString("package_name"), style = MaterialTheme.typography.titleMedium)
                        Text("+252 " + order.optString("receiver_phone"))
                        Text(statuses[order.optString("id")] ?: order.optString("note"))
                    }
                }
            }
            TextButton(onClick = {
                prefs.edit().remove(tenant).apply()
                registered = null
                challenge = ""
                phone = ""
                input = ""
                error = ""
            }) { Text("Ka bax") }
        } else if (challenge.isEmpty()) {
            tenantName?.let { Text(it, style = MaterialTheme.typography.headlineSmall) }
            Text("Geli lambarkaaga", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                phone, { phone = it.filter { digit -> digit in '0'..'9' }.take(9) },
                label = { Text("Lambarkaaga") }, prefix = { Text("+252") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
            )
            Button(enabled = phone.length == 9, onClick = ::newCode) { Text("Login") }
        } else {
            Text("Xaqiiji lambarkaaga", style = MaterialTheme.typography.titleLarge)
            Text("Geli koodhka shaashadda ka muuqda.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                challenge.forEach { digit ->
                    Card { Text(digit.toString(), Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge) }
                }
            }
            OutlinedTextField(
                input, { input = it.filter { digit -> digit in '0'..'9' }.take(4) },
                label = { Text("Koodhka xaqiijinta") }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            Button(enabled = input.length == 4, onClick = {
                when {
                    SystemClock.elapsedRealtime() - issuedAt > 120_000 -> error = "Koodhku wuu dhacay. Codso mid cusub."
                    input != challenge -> error = "Koodhku waa khaldan yahay."
                    else -> {
                        prefs.edit().putString(tenant, phone).apply()
                        registered = phone
                        challenge = ""
                        input = ""
                        error = ""
                    }
                }
            }) { Text("Xaqiiji") }
            TextButton(onClick = ::newCode) { Text("Koodh cusub") }
            TextButton(onClick = { challenge = ""; input = ""; error = "" }) { Text("Beddel lambarka") }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
internal fun OfflineNumbers(tenant: String, onContinue: () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("offline-numbers", Context.MODE_PRIVATE)
    var sender by remember(tenant) { mutableStateOf(prefs.getString("$tenant:sender", "").orEmpty()) }
    var receiver by remember(tenant) { mutableStateOf(prefs.getString("$tenant:receiver", "").orEmpty()) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Diiwaangeli lambaradaada", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(sender, { sender = it.filter { digit -> digit in '0'..'9' }.take(9) },
            label = { Text("Lambarka lacagta diraayo") }, prefix = { Text("+252") },
            modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        OutlinedTextField(receiver, { receiver = it.filter { digit -> digit in '0'..'9' }.take(9) },
            label = { Text("Lambarka xirmada helaayo") }, prefix = { Text("+252") },
            modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        Button(enabled = sender.length == 9 && receiver.length == 9, onClick = {
            prefs.edit().putString("$tenant:sender", sender).putString("$tenant:receiver", receiver).apply()
            onContinue()
        }, modifier = Modifier.fillMaxWidth()) { Text("Sii wad") }
    }
}

private fun fetchNativeOrderStatuses(context: Context, tenant: String, sender: String, ids: List<String>): Map<String, String> {
    val settings = context.assets.open("catalog-api.json").bufferedReader().use { JSONObject(it.readText()) }
    val endpoint = settings.getString("url").trimEnd('/')
    val connection = URL("$endpoint/rest/v1/rpc/get_native_order_status").openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "POST"
        connection.connectTimeout = 4000
        connection.readTimeout = 4000
        connection.doOutput = true
        val key = settings.getString("publicKey")
        connection.setRequestProperty("apikey", key)
        if (!key.startsWith("sb_publishable_")) connection.setRequestProperty("Authorization", "Bearer $key")
        connection.setRequestProperty("x-tenant-id", tenant)
        connection.setRequestProperty("Content-Type", "application/json")
        val body = JSONObject().put("p_ids", JSONArray(ids)).put("p_sender", sender)
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        return connection.inputStream.bufferedReader().use { JSONArray(it.readText()) }.rows()
            .associate { it.getString("id") to it.getString("delivery_status") }
    } finally {
        connection.disconnect()
    }
}
