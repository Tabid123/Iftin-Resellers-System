package com.iftin.tenant

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.sp
import java.util.Locale
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Call
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

@Composable
internal fun CustomerOrders(tenant: String, tenantName: String? = null, logo: String = "", primary: Color = Color(0xFF1748DD),
    providers: List<JSONObject> = emptyList(), usesShillings: Boolean = false, ayaanLogin: Boolean = false, supportPhone: String = "", onBrowse: (() -> Unit)? = null, phoneExample: String = "61 xxx xxxx", kaafiye: Boolean = false, privacyUrl: String = "") {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("storefront-phone", Context.MODE_PRIVATE)
    var registered by remember(tenant) { mutableStateOf(prefs.getString(tenant, null)) }
    var phone by remember(tenant) { mutableStateOf("") }
    var input by remember(tenant) { mutableStateOf("") }
    var challenge by remember(tenant) { mutableStateOf("") }
    var issuedAt by remember(tenant) { mutableLongStateOf(0L) }
    var error by remember(tenant) { mutableStateOf("") }

    fun newCode() {
        if (ayaanLogin) NativeVoicePrompts.play(context, "otp")
        challenge = Random.nextInt(1000, 10000).toString()
        issuedAt = SystemClock.elapsedRealtime()
        input = ""
        error = ""
    }

    fun verifyCode() {
        when {
            SystemClock.elapsedRealtime() - issuedAt > 120_000 -> error = "Koodhku wuu dhacay. Codso mid cusub."
            input != challenge -> error = "Koodhku waa khaldan yahay."
            else -> {
                prefs.edit().putString(tenant, phone)
                    .putBoolean("$tenant:offline-onboarding", true).apply()
                registered = phone
                challenge = ""
                input = ""
                error = ""
            }
        }
    }

    // Cache last orders per tenant+phone so revisiting shows instantly,
    // and never flash the empty message before the first load finishes.
    var orders by remember(tenant, registered) {
        mutableStateOf(ordersCache["$tenant:${registered.orEmpty()}"] ?: emptyList())
    }
    var ordersLoaded by remember(tenant, registered) {
        mutableStateOf(ordersCache.containsKey("$tenant:${registered.orEmpty()}"))
    }
    // Statuses cached with orders: first render must show the real status,
    // never a guessed "Sugaya" while the status request is in flight.
    var statuses by remember(tenant, registered) {
        mutableStateOf(statusesCache["$tenant:${registered.orEmpty()}"] ?: emptyMap())
    }
    LaunchedEffect(registered, tenant) {
        val sender = registered ?: return@LaunchedEffect
        while (true) {
            val localOrders = nativePurchases(context, tenant).rows().filter { it.optString("sender_phone") == sender }
            val remoteOrders = if (connectedNow(context)) {
                withContext(Dispatchers.IO) {
                    try { fetchCustomerOrderHistory(context, tenant, sender) }
                    catch (_: java.io.IOException) { emptyList() }
                    catch (_: org.json.JSONException) { emptyList() }
                }
            } else emptyList()
            val merged = (remoteOrders + localOrders)
                .distinctBy { it.optString("id") }
                .sortedByDescending { it.optString("created_at") }
            val ids = merged.filterNot { it.optBoolean("queued") }.mapNotNull { row ->
                runCatching { UUID.fromString(row.optString("id")).toString() }.getOrNull()
            }.take(50)
            // Fetch statuses BEFORE publishing orders, then set both together
            // so no frame ever renders an order with an unknown status.
            val fresh = if (ids.isNotEmpty() && connectedNow(context)) {
                withContext(Dispatchers.IO) {
                    try { fetchNativeOrderStatuses(context, tenant, sender, ids) }
                    catch (_: java.io.IOException) { emptyMap() }
                    catch (_: org.json.JSONException) { emptyMap() }
                }
            } else emptyMap()
            val mergedStatuses = statuses + merged.mapNotNull { row ->
                row.optString("delivery_status").takeIf { it.isNotBlank() && it != "null" }
                    ?.let { row.optString("id") to it }
            }.toMap() + fresh
            statuses = mergedStatuses
            statusesCache["$tenant:$sender"] = mergedStatuses
            orders = merged
            ordersCache["$tenant:$sender"] = merged
            ordersLoaded = true
            delay(15_000)
        }
    }

    var showPrivacy by rememberSaveable(tenant) { mutableStateOf(false) }
    if (ayaanLogin && registered == null) {
        val authColor = primary
        val authLogo = logo
        if (showPrivacy) {
            TenantPrivacyPolicy(tenantName.orEmpty(), supportPhone, primary, privacyUrl) { showPrivacy = false }
            return
        }
        if (challenge.isEmpty()) {
            AyaanLogin(tenantName.orEmpty(), authLogo, authColor, phoneExample, kaafiye, phone, providers, { phone = it.filter { digit -> digit in '0'..'9' }.take(9) }, ::newCode) { showPrivacy = true }
        } else {
            AyaanVerification(tenantName.orEmpty(), authLogo, authColor, phone, challenge, issuedAt, input, error, {
                input = it.filter { digit -> digit in '0'..'9' }.take(4)
                error = ""
            }, ::verifyCode, ::newCode, { showPrivacy = true }) {
                challenge = ""
                input = ""
                error = ""
            }
        }
        return
    }

    Column(
        Modifier.fillMaxWidth().then(if (tenantName != null) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .then(if (ayaanLogin) Modifier.padding(24.dp) else Modifier),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (tenantName != null) {
            TenantAuthBrand(tenantName, logo, "Internet aad ku kalsoon tahay")
        }
        if (registered != null) {
            var orderQuery by rememberSaveable(tenant) { mutableStateOf("") }
            var searchOpen by rememberSaveable(tenant) { mutableStateOf(false) }
            var statusFilter by rememberSaveable(tenant) { mutableIntStateOf(-1) }
            fun orderStatusGroup(order: JSONObject): Int = when (orderStatusOf(order, statuses)?.lowercase(Locale.ROOT)) {
                "delivered" -> 0
                "failed" -> 2
                else -> 1
            }
            val visibleOrders = orders.filter { order ->
                val providerName = providers.firstOrNull { it.optString("id") == order.optString("provider_id") }
                    ?.optString("provider_name").orEmpty()
                val term = orderQuery.lowercase(Locale.ROOT).replace(" ", "").replace("+", "").replace("-", "")
                val matchesQuery = term.isBlank() || listOf(
                    order.optString("package_name"), providerName, order.optString("receiver_phone"),
                    order.optString("sender_phone"), order.optString("id"), order.optString("created_at"),
                    order.optString("payment_provider")
                ).any { it.lowercase(Locale.ROOT).replace(" ", "").replace("+", "").replace("-", "").contains(term) }
                matchesQuery && (statusFilter < 0 || orderStatusGroup(order) == statusFilter)
            }
            if (onBrowse != null && (orders.isNotEmpty() || !ordersLoaded)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Dalabyada", Modifier.weight(1f), fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Color(0xFF122922))
                    IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) orderQuery = "" },
                        modifier = Modifier.size(40.dp).background(Color(0xFFEDF6F1), RoundedCornerShape(14.dp))) {
                        Icon(Icons.Outlined.Search, "Raadi dalab", tint = Color(0xFF006C49), modifier = Modifier.size(21.dp))
                    }
                }
                if (searchOpen) OutlinedTextField(
                    orderQuery, { orderQuery = it },
                    placeholder = { Text("Lambar, shirkad ama xirmo") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Color(0xFF62766E)) },
                    shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFE5EEE9)).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf("Dhammaan", "Guulaystay", "Sugaya", "Fashilmay").forEachIndexed { index, label ->
                        val value = index - 1
                        val active = statusFilter == value
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                .background(if (active) Color.White else Color.Transparent)
                                .clickable { statusFilter = value }.padding(vertical = 9.dp, horizontal = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                color = if (active) Color(0xFF00653E) else Color(0xFF5C6E68))
                        }
                    }
                }
            }
            if (!ordersLoaded && orders.isEmpty()) {
                repeat(3) {
                    Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(19.dp))
                        .background(Color(0xFFE9F0ED)))
                }
            } else if (orders.isEmpty() && onBrowse != null) {
                TenantFeedback(Icons.Outlined.History, "Wali dalabo ma samayn lambarkaan",
                    "Lambarka: +252 $registered", primary, "Bilow Iibsashada", onBrowse)
            } else if (orders.isEmpty()) TenantFeedback(Icons.Outlined.History, "Weli dalab ma jiro",
                "Waxaad halkan ka arki doontaa dalabyadaada.", primary)
            if (orders.isNotEmpty() && visibleOrders.isEmpty()) TenantFeedback(
                Icons.Outlined.History, "Wax dalab ah lama helin",
                "Isku day lambar, shirkad ama xirmo kale.", primary)
            var lastOrderGroup = ""
            visibleOrders.forEach { order ->
                val day = order.optString("created_at").take(10)
                val today = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
                val yesterday = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    .format(java.util.Date(System.currentTimeMillis() - 24L * 60 * 60 * 1000))
                val group = when (day) {
                    today -> "Maanta"
                    yesterday -> "Shalay"
                    else -> day.split("-").takeIf { it.size == 3 }?.reversed()?.joinToString("/") ?: day
                }
                if (group.isNotBlank() && group != lastOrderGroup) {
                    lastOrderGroup = group
                    Text(group, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF5F746D),
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                }
                val provider = providers.firstOrNull { it.optString("id") == order.optString("provider_id") }
                NativeOrderCard(order, provider, orderStatusOf(order, statuses), primary, usesShillings)
            }
            if (onBrowse == null) TextButton(onClick = {
                prefs.edit().remove(tenant).apply()
                registered = null
                challenge = ""
                phone = ""
                input = ""
                error = ""
            }) { Text("Ka bax") }
        } else if (challenge.isEmpty()) {
            Text("Geli lambarka telefoonkaaga", fontWeight = FontWeight.Medium)
            OutlinedTextField(
                phone, { phone = it.filter { digit -> digit in '0'..'9' }.take(9) },
                placeholder = { Text(phoneExample) }, prefix = { Text("🇸🇴 +252  ") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
            )
            Button(enabled = phone.length == 9, onClick = ::newCode, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) { Text("Login") }
        } else {
            Text("Xaqiijinta lambarka +252 $phone", Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Text("Koodkaagu waa", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                challenge.forEach { digit ->
                    Card { Text(digit.toString(), Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge) }
                }
            }
            OutlinedTextField(
                input, { input = it.filter { digit -> digit in '0'..'9' }.take(4) },
                label = { Text("Koodhka xaqiijinta") }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            Button(enabled = input.length == 4, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), onClick = {
                verifyCode()
            }) { Text("Verify") }
            TextButton(onClick = ::newCode) { Text("Code cusub") }
            TextButton(onClick = { challenge = ""; input = ""; error = "" }) { Text("Bedel Lambarka Telefoonka") }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        }
        if (tenantName != null) Text("Powered by Iftin Digital Solutions", Modifier.fillMaxWidth().padding(top = 12.dp), textAlign = TextAlign.Center)
    }
}

@Composable
internal fun OfflineNumbers(tenantData: JSONObject, providers: List<JSONObject>, primary: Color, accent: Color,
    kaafiye: Boolean, senders: List<String>, receiverRoutes: Map<String, String>, onExit: () -> Unit) {
    val tenant = tenantData.getString("id")
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("offline-numbers", Context.MODE_PRIVATE)
    LaunchedEffect(tenant) { NativeVoicePrompts.play(context, "offline") }
    val scope = rememberCoroutineScope()
    var sender by rememberSaveable(tenant) { mutableStateOf(prefs.getString("$tenant:sender", "").orEmpty()) }
    var receiver by rememberSaveable(tenant) { mutableStateOf(prefs.getString("$tenant:receiver", "").orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    val receivers = receiverRoutes.filterValues { name -> providers.any { it.optString("provider_name").trim().equals(name,true) } }.keys.toList()
    fun network(number: String): String? = receiverRoutes[number.take(2)]
    fun saveNumbers() {
        if (busy || !validOfflinePhone(sender,senders) || !validOfflinePhone(receiver,receivers)) return
        if (!connectedNow(context)) {
            error = "Waxaad u baahan tahay internet si aad u diiwaangeliso lambarrada."
            return
        }
        val name = network(receiver) ?: return
        val provider = providers.firstOrNull { it.optString("provider_name").trim().equals(name,true) }
        if (provider == null) {
            error = "$name hadda kama furna app-kan."
            return
        }
        val from = sender
        val to = receiver
        busy = true
        error = ""
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    registerOfflineNumbers(context,tenantData,provider,from,to)
                    prefs.edit().putString("$tenant:sender",from).putString("$tenant:receiver",to)
                        .putBoolean("$tenant:registered", true).commit()
                }
                if (saved) {
                    android.widget.Toast.makeText(context,"Lambarrada waa la diiwaangeliyey.",android.widget.Toast.LENGTH_SHORT).show()
                    onExit()
                } else error = "Lambarrada telefoonka laguma kaydin. Mar kale isku day."
            } catch (_: java.io.IOException) { error = "Lama diiwaangelin. Hubi internet-ka oo mar kale isku day." }
            catch (_: org.json.JSONException) { error = "Xogta shirkadda lama helin." }
            finally { busy = false }
        }
    }
    BackHandler { if (!busy) onExit() }
    AyaanOfflineForm(tenantData.optString("logo_url"),primary,kaafiye,sender,receiver,
        { if (!busy && it.length <= 9 && it.all { digit -> digit in '0'..'9' }) { sender = it; error = "" } },
        { if (!busy && it.length <= 9 && it.all { digit -> digit in '0'..'9' }) { receiver = it; error = "" } },
        onExit,::saveNumbers,senders,receivers,accent,busy,error,network(sender),network(receiver),providers)
}

private fun fetchCustomerOrderHistory(context: Context, tenant: String, sender: String): List<JSONObject> {
    val settings = context.assets.open("catalog-api.json").bufferedReader().use { JSONObject(it.readText()) }
    val endpoint = settings.getString("url").trimEnd('/')
    val connection = URL("$endpoint/rest/v1/rpc/get_customer_order_history").openConnection() as HttpURLConnection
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
        val body = JSONObject().put("customer_phone_number", sender).put("p_tenant_id", tenant)
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        return connection.inputStream.bufferedReader().use { JSONArray(it.readText()) }.rows().map { row ->
            JSONObject(row.toString())
                .put("source", row.optString("payment_source"))
                                .put("sender_phone", row.optString("sender_phone").ifBlank { sender })
        }
    } finally {
        connection.disconnect()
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

@Composable
private fun TenantAuthBrand(title: String, logo: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (logo.isNotBlank() && logo != "null") StorefrontImage(logo, Modifier.size(100.dp))
        Text(title, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(subtitle, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
    }
}

// Real status only: fetched/cached status, else the order's own field,
// else "pending" only for a genuinely queued offline order. Unknown stays
// unknown ("Hubinaya…") instead of being guessed as Sugaya.
private fun orderStatusOf(order: JSONObject, statuses: Map<String, String>): String? =
    statuses[order.optString("id")]
        ?: order.optString("delivery_status").takeIf { it.isNotBlank() && it != "null" }
        ?: if (order.optBoolean("queued")) "pending" else null

private fun nativeOrderStatusLabel(status: String?): String = when (status?.lowercase(Locale.ROOT)) {
    "delivered" -> "Guulaystay"
    "failed" -> "Fashilmay"
    "pending", "queued" -> "Sugaya"
    null, "" -> "Hubinaya…"
    else -> status.replaceFirstChar { it.uppercase() }
}

@Composable
private fun NativeOrderCard(order: JSONObject, provider: JSONObject?, status: String?, primary: Color, usesShillings: Boolean) {
    val network = provider?.optString("provider_name").orEmpty()
    val createdAt = order.optString("created_at")
    val date = createdAt.take(10)
    val time = createdAt.replace('T', ' ').substringAfter(" ", "").take(5)
    val source = order.optString("source")
    var details by remember(order.optString("id")) { mutableStateOf(false) }
    val sourceLabel = nativeOrderSource(source)
    val displayDate = date.split("-").takeIf { it.size == 3 }?.reversed()?.joinToString("/") ?: date
    val price = order.optDouble("selling_price")
    val statusColor = when (status?.lowercase(Locale.ROOT)) {
        "delivered" -> Color(0xFF008754)
        "failed" -> Color(0xFFD54053)
        else -> Color(0xFFE49916)
    }
    // Xirmo ticket-stub row: package + status on top, receiver/price stub below.
    Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp)).clickable { details = true },
        shape = RoundedCornerShape(19.dp), color = Color.White,
        shadowElevation = 1.dp, border = BorderStroke(1.dp, Color(0xFFE7EEEA))) {
        Column(Modifier.padding(15.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(37.dp).padding(2.dp),
                    contentAlignment = Alignment.Center) {
                    if (provider != null) StorefrontImage(provider.optString("provider_logo"), Modifier.fillMaxSize(), providerLogo(network))
                    else Icon(Icons.Outlined.Smartphone, null, tint = primary, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(order.optString("package_name"), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF122922))
                    val subtitle = listOf(network, order.optString("validity_days").ifBlank { order.optString("data_amount") })
                        .map { it.trim() }.filter { it.isNotBlank() && it != "null" }.distinct().joinToString(" · ")
                        .ifBlank { listOf(network, displayDate).filter { it.isNotBlank() }.joinToString(" · ") }
                    if (subtitle.isNotBlank()) Text(subtitle, fontSize = 12.sp, color = Color(0xFF62766E))
                    if (source.isNotBlank()) Text(sourceLabel, fontSize = 11.sp, color = primary, fontWeight = FontWeight.SemiBold)
                }
                Surface(color = when (status?.lowercase(Locale.ROOT)) { "delivered" -> Color(0xFFE2F8EC); "failed" -> Color(0xFFFFEAED); else -> Color(0xFFFFF1D5) }, shape = RoundedCornerShape(18.dp)) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(6.dp).background(statusColor, CircleShape))
                        Text(nativeOrderStatusLabel(status), color = when (status?.lowercase(Locale.ROOT)) { "delivered" -> Color(0xFF00734A); "failed" -> Color(0xFFB52D3F); else -> Color(0xFF995000) }, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(13.dp))
            Box(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(28) {
                        Box(Modifier.weight(1f).height(1.dp).background(Color(0xFFDBE6E1)))
                        Spacer(Modifier.width(3.dp))
                    }
                }
                Box(Modifier.align(Alignment.CenterStart).offset(x = (-23).dp).size(15.dp).background(Color(0xFFF4F7F6), CircleShape))
                Box(Modifier.align(Alignment.CenterEnd).offset(x = 23.dp).size(15.dp).background(Color(0xFFF4F7F6), CircleShape))
            }
            Spacer(Modifier.height(11.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val receiver = order.optString("receiver_phone")
                Text(listOf(receiver, time).filter { it.isNotBlank() }.joinToString(" · "),
                    Modifier.weight(1f), fontSize = 12.sp, color = Color(0xFF526A62))
                if (price.isFinite()) Text(
                    if (usesShillings) String.format(Locale.US, "Sh%,.0f", price)
                    else String.format(Locale.US, "$%.2f", price).trimEnd('0').trimEnd('.'),
                    color = Color(0xFF10362C), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Icon(Icons.Outlined.ChevronRight, null, tint = Color(0xFF62766E), modifier = Modifier.size(16.dp))
            }
        }
    }
    if (details) NativeOrderDetails(order, provider, status, primary, usesShillings) { details = false }
}

private fun nativeOrderSource(source: String): String = when (source.lowercase(Locale.ROOT)) {
    "ussd_online" -> "Online"
    "sms_offline" -> "Offline"
    "auto_topup" -> "Auto Top-Up"
    "manual" -> "Manual"
    else -> source
}

@Composable
private fun NativeOrderDetails(order: JSONObject, provider: JSONObject?, status: String?, primary: Color,
    usesShillings: Boolean, onClose: () -> Unit) {
    val network = provider?.optString("provider_name").orEmpty()
    fun value(key: String): String = order.optString(key).takeUnless { order.isNull(key) || it.isBlank() || it == "null" }.orEmpty()
    val price = order.optDouble("selling_price")
    val displayPrice = if (price.isFinite()) {
        if (usesShillings) String.format(Locale.US, "SHS %,.0f", price) else String.format(Locale.US, "$%.2f", price)
    } else ""
    val statusText = nativeOrderStatusLabel(status)
    val statusColor = when (status?.lowercase(Locale.ROOT)) {
        "delivered" -> Color(0xFF087443)
        "failed" -> Color(0xFFB91C1C)
        else -> Color(0xFF854D0E)
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exportBusy by remember { mutableStateOf(false) }
    var exportMessage by remember { mutableStateOf("") }
    val invoiceRows = listOf(
        "Xirmada" to value("package_name"), "Shirkadda" to network,
        "Lambarka lacagta laga diray" to value("sender_phone"),
        "Habka lacag bixinta" to value("payment_provider"),
        "Lambarka xirmada loo rabay" to value("receiver_phone"),
        "Qiimaha xirmada" to displayPrice, "Tariikhda dalabka" to value("created_at").replace('T', ' ').take(19),
        "Nooca dalabka" to nativeOrderSource(value("source")), "Xaaladda dalabka" to statusText
    ).filter { it.second.isNotBlank() }
    val saveInvoice = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null && !exportBusy) {
            exportBusy = true
            exportMessage = ""
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri) ?: throw java.io.IOException("Unable to save")
                        output.use { writeNativeInvoice(context, it, invoiceRows, primary.toArgb()) }
                    }
                    exportMessage = "Faahfaahinta dalabka waa la kaydiyey."
                } catch (_: Exception) { exportMessage = "Sawirka dalabka lama kaydin. Mar kale isku day." }
                finally { exportBusy = false }
            }
        }
    }
    fun shareInvoice() {
        if (exportBusy) return
        exportBusy = true
        exportMessage = ""
        scope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    val folder = java.io.File(context.cacheDir, "invoices")
                    folder.mkdirs()
                    val file = java.io.File.createTempFile("dalab-", ".png", folder)
                    file.outputStream().use { writeNativeInvoice(context, it, invoiceRows, primary.toArgb()) }
                    FileProvider.getUriForFile(context, context.packageName + ".invoices", file)
                }
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = android.content.ClipData.newRawUri("Faahfaahinta Dalabka", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Lawadaag"))
            } catch (_: Exception) { exportMessage = "Sawirka dalabka lama wadaagi karin. Mar kale isku day." }
            finally { exportBusy = false }
        }
    }
    // Prototype orderDetails: bottom-sheet dialog, title + X, ticketHead, odrows.
    Dialog(onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().padding(14.dp), contentAlignment = Alignment.Center) {
        Surface(Modifier.fillMaxWidth(0.92f).widthIn(max = 405.dp), color = Color.White,
            shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val ref = value("id").takeLast(6).uppercase(Locale.ROOT)
                    Text(if (ref.isNotBlank()) "Dalabka #$ref" else "Dalabka", Modifier.weight(1f),
                        fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Color(0xFF122922))
                    IconButton(onClick = onClose, modifier = Modifier.size(44.dp).background(Color(0xFFF2F7F5), CircleShape)) {
                        Icon(Icons.Outlined.Close, "Xir", tint = Color(0xFF076449), modifier = Modifier.size(22.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFFF3F8F5)).padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        if (provider != null) StorefrontImage(provider.optString("provider_logo"), Modifier.fillMaxSize(), providerLogo(network))
                        else Icon(Icons.Outlined.Smartphone, null, tint = primary, modifier = Modifier.size(24.dp))
                    }
                    Text(network.ifBlank { value("package_name") }, Modifier.weight(1f),
                        fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF122922))
                    Surface(color = when (status?.lowercase(Locale.ROOT)) { "delivered" -> Color(0xFFE2F8EC); "failed" -> Color(0xFFFFEAED); else -> Color(0xFFFFF1D5) }, shape = RoundedCornerShape(18.dp)) {
                        Text(statusText, Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            color = statusColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(6.dp))
                NativeDetailRow("Taariikhda", value("created_at").replace('T', ' ').take(19))
                NativeDetailRow("Xirmada", listOf(value("package_name"),
                    value("validity_days").ifBlank { value("data_amount") })
                    .filter { it.isNotBlank() }.joinToString(" · "))
                NativeDetailRow("Loo dirayo", value("receiver_phone"))
                NativeDetailRow("Laga diray", value("sender_phone"))
                NativeDetailRow("Habka bixinta", value("payment_provider"))
                NativeDetailRow("Nooca dalabka", nativeOrderSource(value("source")))
                // Prototype last odrow: dashed top border, price big green.
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(28) {
                        Box(Modifier.weight(1f).height(1.dp).background(Color(0xFFCBDAD1)))
                        Spacer(Modifier.width(3.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Qiimaha", Modifier.weight(1f), color = Color(0xFF62766E), fontSize = 13.sp)
                    Text(displayPrice, color = Color(0xFF006842), fontSize = 21.sp, fontWeight = FontWeight.Bold)
                }
                if (exportMessage.isNotBlank()) TenantNotice(exportMessage, primary)
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006C4B), contentColor = Color.White)) {
                    Text("Xir", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { saveInvoice.launch("Faahfaahinta-Dalabka.png") }, enabled = !exportBusy,
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp), shape = RoundedCornerShape(14.dp)) {
                        Text("Download", color = Color(0xFF00653D), fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(onClick = ::shareInvoice, enabled = !exportBusy,
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp), shape = RoundedCornerShape(14.dp)) {
                        Text("Share", color = Color(0xFF00653D), fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        }
    }
}

@Composable
private fun NativeDetailRow(label: String, value: String) {
    if (value.isBlank()) return
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 13.sp, color = Color(0xFF62766E))
            Text(value, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                color = Color(0xFF122922), textAlign = TextAlign.End)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFEEF2F0)))
    }
}

@Composable
private fun AyaanAuthPage(name: String, logo: String, primary: Color, logoSize: Dp, logoRadius: Dp,
    showTagline: Boolean, onPrivacy: () -> Unit, content: @Composable () -> Unit) {
    val statusView = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        val window = (statusView.context as? android.app.Activity)?.window
        if (window != null) {
            @Suppress("DEPRECATION")
            window.statusBarColor = android.graphics.Color.rgb((primary.red*255).toInt(), (primary.green*255).toInt(), (primary.blue*255).toInt())
            androidx.core.view.WindowCompat.getInsetsController(window, statusView)
                .isAppearanceLightStatusBars = false
        }
    }
    val ink = Color(0xFF111827)
    val muted = Color(0xFF6B7280)
    val context = LocalContext.current
    var linkError by remember { mutableStateOf(false) }
    fun openLink(url: String) {
        linkError = try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            false
        } catch (_: android.content.ActivityNotFoundException) {
            true
        }
    }
    // Website design: full page (not a dialog), big logo, tenant name in
    // primary, tagline with side lines, card content, Iftin footer.
    Column(
        Modifier.fillMaxSize().background(Color(0xFFF8FAFF)).imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(72.dp))
        val logoShape = RoundedCornerShape(24.dp)
        Box(Modifier.size(113.dp).shadow(6.dp, logoShape).clip(logoShape).background(Color.White)) {
            StorefrontImage(logo, Modifier.fillMaxSize(), fallback = "tenant-login-logo.png", crop = true)
        }
        Spacer(Modifier.height(20.dp))
        if (name.isNotBlank()) Text(name.uppercase(), color = primary,
            fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = 0.5.sp,
            fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f).height(1.dp).background(Color(0xFFE5E7EB)))
            Text("Internet aad ku kalsoon tahay", color = muted, fontSize = 17.sp)
            Box(Modifier.weight(1f).height(1.dp).background(Color(0xFFE5E7EB)))
        }
        Spacer(Modifier.height(24.dp))
        content()
        Spacer(Modifier.height(32.dp))
        TextButton(onClick = { openLink("https://iftindigital.com") },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
            Text("Powered by Iftin Digital Solutions", fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold, color = primary)
        }
        TextButton(onClick = onPrivacy,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
            Text("Secure privacy policy", color = primary, fontSize = 15.sp,
                textDecoration = TextDecoration.Underline)
        }
        if (linkError) Text("Bogga lama furi karin.", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
    }
}

private val AyaanInk = Color(0xFF111827)
private val AyaanMuted = Color(0xFF6B7280)
private val AyaanBorder = Color(0xFFE5E7EB)

@Composable
private fun AyaanLogin(name: String, logo: String, primary: Color, phoneExample: String, kaafiye: Boolean,
    phone: String, providers: List<JSONObject>, changePhone: (String) -> Unit, onLogin: () -> Unit, onPrivacy: () -> Unit) {
    var showPhoneError by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var phoneFocused by remember { mutableStateOf(false) }
    val detected = if (validPilotPhone(phone, kaafiye)) offlineReceiverNetwork(phone, kaafiye) else null
    AyaanAuthPage(name, logo, primary, 130.dp, 28.dp, true, onPrivacy) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp), color = Color.White, shadowElevation = 2.dp,
            border = BorderStroke(1.dp, AyaanBorder)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Geli lambarka telefoonkaaga", color = AyaanMuted, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    val shape = RoundedCornerShape(12.dp)
                    Row(
                        Modifier.height(44.dp).clip(shape).background(Color(0xFFF3F4F6).copy(alpha = .5f))
                            .border(1.dp, AyaanBorder, shape).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StorefrontImage("", Modifier.size(21.dp, 14.dp).clip(RoundedCornerShape(3.dp)),
                            fallback = "somalia-flag-hq.png")
                        Text("+252", fontSize = 18.sp, color = AyaanInk, fontWeight = FontWeight.Bold)
                    }
                    var focused by remember { mutableStateOf(false) }
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(shape).background(Color.White)
                            .border(1.dp, if (focused) primary else AyaanBorder, shape)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (phone.isEmpty()) Text(phoneExample, color = AyaanMuted.copy(alpha = .75f), fontSize = 17.sp)
                        BasicTextField(
                            value = phone,
                            onValueChange = { changePhone(it); showPhoneError = false },
                            modifier = Modifier.fillMaxWidth().onFocusChanged { state ->
                                focused = state.isFocused
                                if (state.isFocused && !phoneFocused) NativeVoicePrompts.play(context, "phone")
                                phoneFocused = state.isFocused
                            }.semantics { contentDescription = "Geli lambarka telefoonkaaga" },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = AyaanInk, fontSize = 17.sp, fontWeight = FontWeight.Medium),
                            cursorBrush = SolidColor(primary)
                        )
                    }
                }
                if (detected != null) {
                    Spacer(Modifier.height(12.dp))
                    val chipShape = RoundedCornerShape(8.dp)
                    Row(
                        Modifier.fillMaxWidth().clip(chipShape).background(primary.copy(alpha = .05f))
                            .border(1.dp, primary.copy(alpha = .1f), chipShape).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.size(32.dp, 24.dp).clip(RoundedCornerShape(4.dp)).background(Color.White)
                            .border(1.dp, Color(0xFFD1FAE5), RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center) {
                            StorefrontImage(
                                providers.firstOrNull { it.optString("provider_name").equals(detected, true) }
                                    ?.optString("provider_logo").orEmpty(),
                                Modifier.fillMaxSize().padding(2.dp), providerLogo(detected))
                        }
                        Text(detected, color = AyaanInk, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                if (showPhoneError) {
                    Spacer(Modifier.height(10.dp))
                    TenantNotice(if (kaafiye) "Geli 9 tiro oo ku bilaabma 63 ama 65." else "Geli lambar 9-god ah.", Color(0xFFB91C1C))
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { if (validPilotPhone(phone, kaafiye)) onLogin() else showPhoneError = true },
                    modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = Color.White),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
                ) { Text("Login", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun AyaanVerification(
    name: String, logo: String, primary: Color, phone: String, challenge: String, issuedAt: Long,
    input: String, error: String,
    onInput: (String) -> Unit, verify: () -> Unit, newCode: () -> Unit, onPrivacy: () -> Unit, changePhone: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    var codeFocused by remember { mutableStateOf(false) }
    var remaining by remember(issuedAt) {
        mutableIntStateOf(((120_000L - (SystemClock.elapsedRealtime() - issuedAt)) / 1000).toInt().coerceIn(0, 120))
    }
    LaunchedEffect(issuedAt) {
        while (true) {
            remaining = ((120_000L - (SystemClock.elapsedRealtime() - issuedAt)) / 1000).toInt().coerceIn(0, 120)
            if (remaining <= 0) break
            delay(500)
        }
    }
    AyaanAuthPage(name, logo, primary, 130.dp, 28.dp, true, onPrivacy) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp,
            color = Color.White, border = BorderStroke(1.dp, AyaanBorder)) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Xaqiijinta lambarka +252 $phone", color = AyaanMuted, fontSize = 15.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(primary.copy(alpha = .06f))
                    .border(1.dp, primary.copy(alpha = .08f), RoundedCornerShape(14.dp)).padding(vertical = 14.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.VerifiedUser, null, tint = primary, modifier = Modifier.size(18.dp))
                        Text("Koodkaagu waa", color = primary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        challenge.forEach { digit ->
                            Box(Modifier.size(37.dp).clip(RoundedCornerShape(10.dp))
                                .background(primary.copy(alpha = .12f)),
                                contentAlignment = Alignment.Center) {
                                Text(digit.toString(), color = primary, fontSize = 24.sp, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Geli koodkan hoosta", fontSize = 13.sp, color = AyaanMuted)
                }
                Spacer(Modifier.height(18.dp))
        Text("Koodka Xaqiijinta", Modifier.fillMaxWidth(), color = AyaanMuted, fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        BasicTextField(input, onInput, modifier = Modifier.fillMaxWidth()
            .onFocusChanged { codeFocused = it.isFocused }
            .semantics { contentDescription = "Koodka Xaqiijinta" }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            cursorBrush = SolidColor(Color.Transparent),
            decorationBox = { innerTextField ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(4) { index ->
                            val digit = input.getOrNull(index)?.toString().orEmpty()
                            val active = codeFocused && index == input.length.coerceAtMost(3)
                            Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                                if (active) Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
                                    .background(primary.copy(alpha = .2f)))
                                Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)
                                    .border(1.dp, if (active) primary else AyaanBorder, RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center) {
                                    if (active && digit.isEmpty())
                                        Box(Modifier.width(2.dp).height(20.dp).background(primary))
                                    else Text(digit, color = AyaanInk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) { innerTextField() }
                }
            },
            textStyle = androidx.compose.ui.text.TextStyle(color = Color.Transparent, fontSize = 1.sp))
        if (error.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            TenantNotice(error, Color(0xFFB91C1C))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = newCode, enabled = remaining <= 0,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)) {
                Text(if (remaining > 0) "Code cusub (${remaining}s)" else "Code cusub",
                    color = primary.copy(alpha = if (remaining > 0) .4f else 1f),
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Button(onClick = verify, enabled = input.length == 4,
            modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = Color.White,
                disabledContainerColor = primary, disabledContentColor = Color.White),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, disabledElevation = 2.dp)) {
            Text("Verify", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = changePhone,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
            Text("Bedel Lambarka Telefoonka", color = AyaanInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
            }
        }
    }
}

@Composable
private fun TenantPrivacyPolicy(brand: String, supportPhone: String, primary: Color, privacyUrl: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val remotePolicy = privacyUrl.takeIf { it.startsWith("https://") }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(Color(0xFFF8FAFF))) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Dib u noqo", tint = primary) }
            Text("Privacy Policy", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = AyaanInk)
        }
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = primary.copy(alpha = .08f)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(brand, color = primary, fontWeight = FontWeight.Bold)
                        Text("Your data is secure", fontSize = 14.sp)
                        Text("$brand, operated by Iftin Digital Solutions, is committed to protecting your privacy. This Privacy Policy explains what information the app processes, why it is used, when it may be shared, how long it may be retained, and how you can contact us about your data.")
                    }
                }
            }
            items(tenantPrivacySections.size) { index ->
                val (title, description) = tenantPrivacySections[index]
                Surface(shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, AyaanBorder)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title, color = AyaanInk, fontWeight = FontWeight.SemiBold)
                        Text(description, fontSize = 14.sp)
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Iftin Digital Solutions", fontWeight = FontWeight.SemiBold)
                    Text("Privacy questions, access requests, corrections, and deletion requests", textAlign = TextAlign.Center)
                    if (supportPhone.isNotBlank()) Text("Support: $supportPhone")
                    Text("Website: iftinagents.com")
                    if (remotePolicy != null) androidx.compose.material3.TextButton(onClick = {
                        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(remotePolicy))) }
                    }) { Text("Privacy Policy — Website") }
                    Text("Last updated: October 4, 2026", fontSize = 12.sp)
                }
            }
        }
    }
}

private val tenantPrivacySections = listOf(
    "Data We Collect" to "To provide internet-package purchasing and delivery, we may process your phone number, receiver number, order and transaction details, payment-provider references, and limited technical information needed for security, troubleshooting, notifications, and service delivery.",
    "How We Use Data" to "We use this information to process purchases, deliver packages, show order history, prevent fraud or duplicate delivery, provide customer support, send service notifications, and improve reliability.",
    "Data Sharing" to "We do not sell personal data. We may share only the information necessary to provide the service with infrastructure/database providers, payment processors, telecom operators, notification providers, and other vendors acting on our behalf, or when required by law.",
    "Security" to "We use access controls, encrypted network connections, tenant isolation, and other reasonable technical and organizational safeguards designed to protect user information from unauthorized access, loss, or misuse.",
    "Retention and Deletion" to "We retain order, transaction, and support records only for as long as reasonably necessary to provide the service, meet legal or accounting obligations, resolve disputes, and prevent fraud. You may request deletion of personal data that we are not legally required to retain.",
    "Notifications" to "If notifications are enabled, we may use a device notification identifier to send order or service updates. You can disable notifications in your device settings.",
    "Your Rights" to "You may request access, correction, or deletion of your personal data, subject to applicable legal and operational requirements. Contact us using the support information below.",
)

@Composable
private fun AyaanOfflineForm(
    logo: String, primary: Color, kaafiye: Boolean, sender: String, receiver: String, changeSender: (String) -> Unit, changeReceiver: (String) -> Unit,
    onSkip: () -> Unit, onContinue: () -> Unit, senderPrefixes: List<String>, receiverPrefixes: List<String>,
    accent: Color, busy: Boolean, error: String, senderName: String?, receiverName: String?, providers: List<JSONObject>
) {
    val statusView = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        val window = (statusView.context as? android.app.Activity)?.window
        if (window != null) {
            @Suppress("DEPRECATION")
            window.statusBarColor = android.graphics.Color.rgb((primary.red*255).toInt(), (primary.green*255).toInt(), (primary.blue*255).toInt())
            androidx.core.view.WindowCompat.getInsetsController(window, statusView)
                .isAppearanceLightStatusBars = false
        }
    }
    Column(Modifier.fillMaxSize().background(Color.White).imePadding()
        .verticalScroll(rememberScrollState()).padding(horizontal = 30.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 384.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            OfflineStep("✓", "Login", true, primary)
            Box(Modifier.weight(1f).height(2.dp).background(primary))
            OfflineStep("2", "Lambarada", true, primary)
            Box(Modifier.weight(1f).height(2.dp).background(Color(0xFFF3F4F6)))
            OfflineStep("3", "Iibso", false, primary)
        }
        Spacer(Modifier.height(20.dp))
        StorefrontImage(logo, Modifier.size(88.dp).clip(RoundedCornerShape(20.dp)), fallback = "tenant-login-logo.png", crop = true)
        Spacer(Modifier.height(18.dp))
        Text("Iibso Internet adigoo\nOffline ah!", Modifier.widthIn(max = 384.dp),
            style = androidx.compose.ui.text.TextStyle(
                brush = Brush.linearGradient(listOf(primary, lerp(primary, Color.White, .30f))),
                textAlign = TextAlign.Center, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(16.dp))
        val noticeShape = RoundedCornerShape(16.dp)
        Column(Modifier.widthIn(max = 384.dp).fillMaxWidth().clip(noticeShape).background(primary.copy(alpha = .05f))
            .border(1.dp, primary.copy(alpha = .12f), noticeShape).padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val emphasis = SpanStyle(color = primary, fontWeight = FontWeight.SemiBold)
            Text(buildAnnotatedString {
                append("Diiwaangeli lambarka aad ")
                withStyle(emphasis) { append("lacagta ka direysid") }
                append(" iyo lambarka aad ")
                withStyle(emphasis) { append("internet-ka u rabtid") }
                append(", si aad ugu shubtid adigoo offline ah.")
            }, textAlign = TextAlign.Center, color = AyaanMuted, fontSize = 16.sp, lineHeight = 24.sp)
            Text("🎉 Mahadsanid!", fontSize = 20.sp, color = AyaanInk)
        }
        Spacer(Modifier.height(28.dp))
        Column(Modifier.widthIn(max = 384.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OfflinePhoneField("📤 Lambarka lacagta laga dirayo", sender, changeSender, if (kaafiye) "63 xxx xxxx" else "61 xxx xxxx", primary, senderName, providers, true)
            OfflinePrefixError(sender, senderPrefixes)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OfflinePhoneField("📥 Lambarka internet-ka loo rabo", receiver, changeReceiver, if (kaafiye) "65 xxx xxxx" else "61 xxx xxxx", primary, receiverName, providers, false)
                if (receiverName != null) Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(primary))
                    Text("Provider: $receiverName", color = primary, fontSize = 14.sp)
                }
            }
            OfflinePrefixError(receiver, receiverPrefixes)
            if (error.isNotBlank()) TenantNotice(error, Color(0xFFB91C1C))
            val ready = !busy && validOfflinePhone(sender, senderPrefixes) && validOfflinePhone(receiver, receiverPrefixes)
            val buttonShape = RoundedCornerShape(12.dp)
            Button(onClick = onContinue, enabled = ready, shape = buttonShape,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = Color.White,
                    disabledContainerColor = primary.copy(alpha = .45f), disabledContentColor = Color.White)) {
                Text(if (busy) "Sugayso..." else "Sii wad →", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            }
            OutlinedButton(onClick = onSkip, enabled = !busy, shape = buttonShape,
                border = BorderStroke(1.dp, AyaanBorder),
                modifier = Modifier.fillMaxWidth().height(38.dp)) {
                Text("Skip →", color = AyaanMuted, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun OfflineStep(number: String, title: String, active: Boolean, primary: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(24.dp).clip(CircleShape)
            .background(if (active) primary else Color(0xFFF3F4F6)),
            contentAlignment = Alignment.Center) {
            Text(number, fontSize = 13.sp, color = if (active) Color.White else AyaanMuted,
                fontWeight = FontWeight.Bold)
        }
        Text(title, fontSize = 16.sp, color = if (active) primary else AyaanMuted, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun OfflinePhoneField(label: String, value: String, onChange: (String) -> Unit, example: String,
    primary: Color, network: String?, providers: List<JSONObject>, next: Boolean) {
    val shape = RoundedCornerShape(12.dp)
    var focused by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = AyaanInk, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Row(
            Modifier.fillMaxWidth().shadow(1.dp, shape).clip(shape).background(Color.White)
                .border(2.dp, if (focused) primary else AyaanBorder, shape),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.background(Color(0xFFF3F4F6).copy(alpha = .3f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StorefrontImage("", Modifier.size(21.dp, 14.dp).clip(RoundedCornerShape(7.dp)),
                    fallback = "somalia-flag-hq.png")
                Text("+252", color = AyaanInk, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            }
            Box(Modifier.width(1.dp).height(44.dp).background(AyaanBorder))
            Icon(Icons.Outlined.Call, null, tint = AyaanMuted,
                modifier = Modifier.padding(start = 12.dp).size(20.dp))
            Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(example, color = Color(0xFF9CA3AF), fontSize = 18.sp)
                BasicTextField(
                    value = value, onValueChange = onChange,
                    modifier = Modifier.fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused }
                        .semantics { contentDescription = label },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone,
                        imeAction = if (next) androidx.compose.ui.text.input.ImeAction.Next
                        else androidx.compose.ui.text.input.ImeAction.Done),
                    textStyle = androidx.compose.ui.text.TextStyle(color = AyaanInk, fontSize = 18.sp),
                    cursorBrush = SolidColor(primary)
                )
            }
        }
    }
}

private fun validPilotPhone(phone: String, kaafiye: Boolean): Boolean =
    phone.length == 9 && (!kaafiye || phone.startsWith("63") || phone.startsWith("65"))

internal fun validOfflinePhone(phone: String, prefixes: Collection<String>): Boolean =
    phone.length == 9 && phone.all { it in '0'..'9' } && phone.take(2) in prefixes

@Composable
private fun OfflinePrefixError(phone: String, prefixes: List<String>) {
    if (prefixes.isEmpty()) Text("Hadda adeeggan ma furna.", color=Color(0xFFB91C1C), fontSize=13.sp)
    else if (phone.length >= 2 && phone.take(2) !in prefixes)
        Text("Fadlan geli lambar ku bilaabma " + prefixes.joinToString(" ama "),color=Color(0xFFB91C1C),fontSize=13.sp)
}

private val ordersCache = mutableMapOf<String, List<JSONObject>>()
private val statusesCache = mutableMapOf<String, Map<String, String>>()
