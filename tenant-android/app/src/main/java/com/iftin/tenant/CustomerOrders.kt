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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import org.json.JSONException

@Composable
internal fun CustomerOrders(tenant: String, rpc: (String, JSONObject) -> String) {
    val prefs = LocalContext.current.getSharedPreferences("customer-session", Context.MODE_PRIVATE)
    var token by remember(tenant) { mutableStateOf(prefs.getString(tenant, null)) }
    var phone by remember(tenant) { mutableStateOf("") }
    var code by remember(tenant) { mutableStateOf("") }
    var sent by remember(tenant) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var orders by remember { mutableStateOf<List<JSONObject>?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(token, refresh) {
        val session = token ?: return@LaunchedEffect
        orders = null
        try {
            orders = withContext(Dispatchers.IO) {
                JSONArray(rpc("native_customer_orders", JSONObject().put("p_token", session))).rows()
            }
        } catch (_: IOException) {
            message = "Dalabyada lama soo qaadi karin."
        } catch (_: JSONException) {
            message = "Dalabyada lama soo qaadi karin."
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (token != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { message = ""; refresh++ }) { Text("Cusboonaysii") }
                TextButton(onClick = {
                    prefs.edit().remove(tenant).apply()
                    token = null
                    sent = false
                    code = ""
                    phone = ""
                    orders = null
                    message = ""
                }) { Text("Ka bax") }
            }
            val rows = orders
            if (rows == null && message.isBlank()) CircularProgressIndicator()
            if (rows?.isEmpty() == true) Text("Weli dalab ma jiro.")
            rows?.forEach { order ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(order.optString("package_name"), style = MaterialTheme.typography.titleMedium)
                        Text("+252 " + order.optString("receiver_phone").removePrefix("+252"))
                        Text("$" + order.optString("selling_price"))
                        Text(order.optString("delivery_status", order.optString("status")))
                    }
                }
            }
        } else {
            Text(if (sent) "Xaqiiji lambarkaaga" else "Geli lambarkaaga", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = if (sent) code else phone,
                onValueChange = { input ->
                    if (sent) code = input.filter { it in '0'..'9' }.take(6)
                    else phone = input.filter { it in '0'..'9' }.take(9)
                },
                label = { Text(if (sent) "Koodhka SMS-ka" else "+252 Lambarkaaga") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy
            )
            Button(enabled = !busy && (if (sent) code.length == 6 else phone.length == 9), onClick = {
                busy = true
                message = ""
                scope.launch {
                    try {
                        val input = JSONObject().put("p_phone", phone)
                        if (sent) {
                            val result = withContext(Dispatchers.IO) {
                                JSONTokener(rpc("native_customer_verify", input.put("p_code", code))).nextValue()
                            }
                            if (result is String) {
                                prefs.edit().putString(tenant, result).apply()
                                token = result
                            } else message = "Koodhku waa khaldan yahay ama wuu dhacay."
                        } else {
                            sent = withContext(Dispatchers.IO) { rpc("native_customer_otp", input).trim() == "true" }
                            if (!sent) message = "Sug hal daqiiqo ka hor intaadan codsan koodh cusub."
                        }
                    } catch (_: IOException) {
                        message = "Codsiga lama dhammeystirin. Mar kale isku day."
                    } catch (_: JSONException) {
                        message = "Jawaabta server-ka lama akhrin karin."
                    } finally { busy = false }
                }
            }) { Text(if (busy) "Sug…" else if (sent) "Xaqiiji" else "Dir koodhka") }
            if (sent) TextButton(enabled = !busy, onClick = { sent = false; code = ""; message = "" }) {
                Text("Beddel lambarka ama codso koodh cusub")
            }
        }
        if (message.isNotBlank()) Text(message)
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
