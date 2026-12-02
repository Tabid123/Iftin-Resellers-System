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

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (registered != null) {
            Text("+252 " + registered, style = MaterialTheme.typography.titleLarge)
            val sender = registered.orEmpty()
            val orders = nativePurchases(LocalContext.current, tenant).rows().filter { it.optString("sender_phone") == sender }
            if (orders.isEmpty()) Text("Weli dalab qalabkan lagama samayn.")
            orders.forEach { order ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(order.optString("package_name"), style = MaterialTheme.typography.titleMedium)
                        Text("+252 " + order.optString("receiver_phone"))
                        Text(order.optString("note"))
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
