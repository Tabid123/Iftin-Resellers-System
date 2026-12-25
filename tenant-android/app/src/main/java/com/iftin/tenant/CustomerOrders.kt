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
    AppUiRoot { CustomerOrdersInner(tenant, tenantName, logo, primary, providers, usesShillings, ayaanLogin, supportPhone, onBrowse, phoneExample, kaafiye, privacyUrl) }
}

@Composable
private fun CustomerOrdersInner(tenant: String, tenantName: String? = null, logo: String = "", primary: Color = Color(0xFF1748DD),
    providers: List<JSONObject> = emptyList(), usesShillings: Boolean = false, ayaanLogin: Boolean = false, supportPhone: String = "", onBrowse: (() -> Unit)? = null, phoneExample: String = "61 xxx xxxx", kaafiye: Boolean = false, privacyUrl: String = "") {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("storefront-phone", Context.MODE_PRIVATE) }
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
            SystemClock.elapsedRealtime() - issuedAt > 120_000 -> error = tr("Koodhku wuu dhacay. Codso mid cusub.")
            input != challenge -> error = tr("Koodhku waa khaldan yahay.")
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
    // never a guessed tr("Sugaya") while the status request is in flight.
    var statuses by remember(tenant, registered) {
        mutableStateOf(statusesCache["$tenant:${registered.orEmpty()}"] ?: emptyMap())
    }
    var ordersSignature by remember(tenant, registered) { mutableStateOf<String?>(null) }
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
            // Final statuses (delivered/failed) never change: don't re-ask
            // the server for them every 15s poll.
            val ids = merged.filterNot { row ->
                row.optBoolean("queued") ||
                    (statuses[row.optString("id")] ?: row.optString("delivery_status"))
                        .lowercase(Locale.ROOT) in setOf("delivered", "failed")
            }.mapNotNull { row ->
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
            // Publish only on real change: identical 15s polls used to
            // recompose the whole orders list for nothing.
            val signature = merged.joinToString("|") {
                it.optString("id") + ":" + (mergedStatuses[it.optString("id")] ?: "") +
                    ":" + it.optString("created_at")
            }
            if (signature != ordersSignature) {
                ordersSignature = signature
                statuses = mergedStatuses
                statusesCache["$tenant:$sender"] = mergedStatuses
                orders = merged
                ordersCache["$tenant:$sender"] = merged
            }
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
            AyaanLogin(tenantName.orEmpty(), authLogo, authColor, phoneExample, kaafiye, phone, { phone = it.filter { digit -> digit in '0'..'9' }.take(9) }, ::newCode) { showPrivacy = true }
        } else {
            AyaanVerification(tenantName.orEmpty(), authLogo, authColor, phone, challenge, input, error, {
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
            TenantAuthBrand(tenantName, logo, tr("Internet aad ku kalsoon tahay"))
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
            val providerById = remember(providers) { providers.associateBy { it.optString("id") } }
            val visibleOrders = remember(orders, orderQuery, statusFilter, providerById, statuses) {
                val term = orderQuery.lowercase(Locale.ROOT).replace(" ", "").replace("+", "").replace("-", "")
                orders.filter { order ->
                val providerName = providerById[order.optString("provider_id")]
                    ?.optString("provider_name").orEmpty()
                val matchesQuery = term.isBlank() || listOf(
                    order.optString("package_name"), providerName, order.optString("receiver_phone"),
                    order.optString("sender_phone"), order.optString("id"), order.optString("created_at"),
                    order.optString("payment_provider")
                ).any { it.lowercase(Locale.ROOT).replace(" ", "").replace("+", "").replace("-", "").contains(term) }
                matchesQuery && (statusFilter < 0 || orderStatusGroup(order) == statusFilter)
            } }
            if (onBrowse != null && (orders.isNotEmpty() || !ordersLoaded)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Dalabyada"), Modifier.weight(1f), fontSize = 25.sp, fontWeight = FontWeight.Bold, color = P.ink)
                    IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) orderQuery = "" },
                        modifier = Modifier.size(40.dp).background(P.tint, RoundedCornerShape(14.dp))) {
                        Icon(Icons.Outlined.Search, tr("Raadi dalab"), tint = P.accent, modifier = Modifier.size(21.dp))
                    }
                }
                if (searchOpen) OutlinedTextField(
                    orderQuery, { orderQuery = it },
                    placeholder = { Text(tr("Lambar, shirkad ama xirmo")) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, tint = P.muted) },
                    shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(P.tint).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf(tr("Dhammaan"), tr("Guulaystay"), tr("Sugaya"), tr("Fashilmay")).forEachIndexed { index, label ->
                        val value = index - 1
                        val active = statusFilter == value
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                .background(if (active) P.card else Color.Transparent)
                                .clickable { statusFilter = value }.padding(vertical = 9.dp, horizontal = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                color = if (active) P.accent else P.muted)
                        }
                    }
                }
            }
            if (!ordersLoaded && orders.isEmpty()) {
                repeat(3) {
                    Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(19.dp))
                        .background(P.tint))
                }
            } else if (orders.isEmpty() && onBrowse != null) {
                TenantFeedback(Icons.Outlined.History, tr("Wali dalabo ma samayn lambarkaan"),
                    tr("Lambarka") + ": +252 $registered", primary, tr("Bilow Iibsashada"), onBrowse)
            } else if (orders.isEmpty()) TenantFeedback(Icons.Outlined.History, tr("Weli dalab ma jiro"),
                tr("Waxaad halkan ka arki doontaa dalabyadaada."), primary)
            if (orders.isNotEmpty() && visibleOrders.isEmpty()) TenantFeedback(
                Icons.Outlined.History, tr("Wax dalab ah lama helin"),
                tr("Isku day lambar, shirkad ama xirmo kale."), primary)
            var lastOrderGroup = ""
            visibleOrders.forEach { order ->
                val day = order.optString("created_at").take(10)
                val today = dayString(0)
                val yesterday = dayString(-1)
                val group = when (day) {
                    today -> tr("Maanta")
                    yesterday -> tr("Shalay")
                    else -> day.split("-").takeIf { it.size == 3 }?.reversed()?.joinToString("/") ?: day
                }
                if (group.isNotBlank() && group != lastOrderGroup) {
                    lastOrderGroup = group
                    Text(group, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = P.muted,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                }
                val provider = providerById[order.optString("provider_id")]
                NativeOrderCard(order, provider, orderStatusOf(order, statuses), primary, usesShillings)
            }
            if (onBrowse == null) TextButton(onClick = {
                prefs.edit().remove(tenant).apply()
                registered = null
                challenge = ""
                phone = ""
                input = ""
                error = ""
            }) { Text(tr("Ka bax")) }
        } else if (challenge.isEmpty()) {
            Text(tr("Geli lambarka telefoonkaaga"), fontWeight = FontWeight.Medium)
            OutlinedTextField(
                phone, { phone = it.filter { digit -> digit in '0'..'9' }.take(9) },
                placeholder = { Text(phoneExample) }, prefix = { Text("🇸🇴 +252  ") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
            )
            Button(enabled = phone.length == 9, onClick = ::newCode, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) { Text(tr("Login")) }
        } else {
            Text(tr("Xaqiijinta lambarka") + " +252 $phone", Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Text(tr("Koodkaagu waa"), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                challenge.forEach { digit ->
                    Card { Text(digit.toString(), Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge) }
                }
            }
            OutlinedTextField(
                input, { input = it.filter { digit -> digit in '0'..'9' }.take(4) },
                label = { Text(tr("Koodhka xaqiijinta")) }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            Button(enabled = input.length == 4, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), onClick = {
                verifyCode()
            }) { Text(tr("Verify")) }
            TextButton(onClick = ::newCode) { Text(tr("Koodh cusub")) }
            TextButton(onClick = { challenge = ""; input = ""; error = "" }) { Text(tr("Bedel Lambarka Telefoonka")) }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        }
        if (tenantName != null) Text(tr("Powered by Iftin Digital Solutions"), Modifier.fillMaxWidth().padding(top = 12.dp), textAlign = TextAlign.Center)
    }
}

@Composable
internal fun OfflineNumbers(tenantData: JSONObject, providers: List<JSONObject>, primary: Color, accent: Color,
    kaafiye: Boolean, senders: List<String>, receiverRoutes: Map<String, String>, onExit: () -> Unit) {
    AppUiRoot { OfflineNumbersInner(tenantData, providers, primary, accent, kaafiye, senders, receiverRoutes, onExit) }
}

@Composable
private fun OfflineNumbersInner(tenantData: JSONObject, providers: List<JSONObject>, primary: Color, accent: Color,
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
            error = tr("Waxaad u baahan tahay internet si aad u diiwaangeliso lambarrada.")
            return
        }
        val name = network(receiver) ?: return
        val provider = providers.firstOrNull { it.optString("provider_name").trim().equals(name,true) }
        if (provider == null) {
            error = "$name " + tr("hadda kama furna app-kan.")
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
                    android.widget.Toast.makeText(context,tr("Lambarrada waa la diiwaangeliyey."),android.widget.Toast.LENGTH_SHORT).show()
                    onExit()
                } else error = tr("Lambarrada telefoonka laguma kaydin. Mar kale isku day.")
            } catch (_: java.io.IOException) { error = tr("Lama diiwaangelin. Hubi internet-ka oo mar kale isku day.") }
            catch (_: org.json.JSONException) { error = tr("Xogta shirkadda lama helin.") }
            finally { busy = false }
        }
    }
    BackHandler { if (!busy) onExit() }
    AyaanOfflineForm(tenantData.optString("logo_url"),primary,kaafiye,sender,receiver,
        { if (!busy && it.length <= 9 && it.all { digit -> digit in '0'..'9' }) { sender = it; error = "" } },
        { if (!busy && it.length <= 9 && it.all { digit -> digit in '0'..'9' }) { receiver = it; error = "" } },
        onExit,::saveNumbers,senders,receivers,accent,busy,error,network(sender),network(receiver),providers)
}

@Volatile private var cachedApiSettings: JSONObject? = null
private fun catalogApiSettings(context: Context): JSONObject =
    cachedApiSettings ?: synchronized(CustomerOrdersLock) {
        cachedApiSettings ?: context.assets.open("catalog-api.json").bufferedReader()
            .use { JSONObject(it.readText()) }.also { cachedApiSettings = it }
    }
private object CustomerOrdersLock

private fun fetchCustomerOrderHistory(context: Context, tenant: String, sender: String): List<JSONObject> {
    val settings = catalogApiSettings(context)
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
    val settings = catalogApiSettings(context)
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
        if (logo.isNotBlank() && logo != "null") StorefrontImage(logo, Modifier.size(100.dp), stripBackground = true)
        Text(title, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(subtitle, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
    }
}

// Real status only: fetched/cached status, else the order's own field,
// else "pending" only for a genuinely queued offline order. Unknown stays
// unknown (tr("Hubinaya…")) instead of being guessed as Sugaya.
private fun orderStatusOf(order: JSONObject, statuses: Map<String, String>): String? =
    statuses[order.optString("id")]
        ?: order.optString("delivery_status").takeIf { it.isNotBlank() && it != "null" }
        ?: if (order.optBoolean("queued")) "pending" else null

private fun nativeOrderStatusLabel(status: String?): String = when (status?.lowercase(Locale.ROOT)) {
    "delivered" -> tr("Guulaystay")
    "failed" -> tr("Fashilmay")
    "pending", "queued" -> tr("Sugaya")
    null, "" -> tr("Hubinaya…")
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
        "delivered" -> if (AppUi.dark) Color(0xFF3ED598) else Color(0xFF008754)
        "failed" -> if (AppUi.dark) Color(0xFFFF7A8A) else Color(0xFFD54053)
        else -> if (AppUi.dark) Color(0xFFFFC24D) else Color(0xFFE49916)
    }
    // Xirmo ticket-stub row: package + status on top, receiver/price stub below.
    Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp)).clickable { details = true },
        shape = RoundedCornerShape(19.dp), color = P.card,
        shadowElevation = 1.dp, border = BorderStroke(1.dp, P.border)) {
        Column(Modifier.padding(15.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(37.dp).padding(2.dp),
                    contentAlignment = Alignment.Center) {
                    if (provider != null) StorefrontImage(provider.optString("provider_logo"), Modifier.fillMaxSize(), providerLogo(network), stripBackground = true)
                    else Icon(Icons.Outlined.Smartphone, null, tint = primary, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(order.optString("package_name"), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = P.ink)
                    val subtitle = listOf(network, order.optString("validity_days").ifBlank { order.optString("data_amount") })
                        .map { it.trim() }.filter { it.isNotBlank() && it != "null" }.distinct().joinToString(" · ")
                        .ifBlank { listOf(network, displayDate).filter { it.isNotBlank() }.joinToString(" · ") }
                    if (subtitle.isNotBlank()) Text(subtitle, fontSize = 12.sp, color = P.muted)
                    if (source.isNotBlank()) Text(sourceLabel, fontSize = 11.sp, color = primary, fontWeight = FontWeight.SemiBold)
                }
                Surface(color = if (AppUi.dark) P.tint else when (status?.lowercase(Locale.ROOT)) { "delivered" -> Color(0xFFE2F8EC); "failed" -> Color(0xFFFFEAED); else -> Color(0xFFFFF1D5) }, shape = RoundedCornerShape(18.dp)) {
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
                        Box(Modifier.weight(1f).height(1.dp).background(P.border))
                        Spacer(Modifier.width(3.dp))
                    }
                }
                Box(Modifier.align(Alignment.CenterStart).offset(x = (-23).dp).size(15.dp).background(P.bg, CircleShape))
                Box(Modifier.align(Alignment.CenterEnd).offset(x = 23.dp).size(15.dp).background(P.bg, CircleShape))
            }
            Spacer(Modifier.height(11.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val receiver = order.optString("receiver_phone")
                Text(listOf(receiver, time).filter { it.isNotBlank() }.joinToString(" · "),
                    Modifier.weight(1f), fontSize = 12.sp, color = P.muted)
                if (price.isFinite()) Text(
                    if (usesShillings) String.format(Locale.US, "Sh%,.0f", price)
                    else String.format(Locale.US, "$%.2f", price).trimEnd('0').trimEnd('.'),
                    color = P.ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Icon(Icons.Outlined.ChevronRight, null, tint = P.muted, modifier = Modifier.size(16.dp))
            }
        }
    }
    if (details) NativeOrderDetails(order, provider, status, primary, usesShillings) { details = false }
}

private fun nativeOrderSource(source: String): String = when (source.lowercase(Locale.ROOT)) {
    "ussd_online" -> tr("Online")
    "sms_offline" -> tr("Offline Mode")
    "auto_topup" -> tr("Auto Top-Up")
    "manual" -> tr("Manual")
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
        tr("Xirmada") to value("package_name"), tr("Shirkadda") to network,
        tr("Lambarka lacagta laga diray") to value("sender_phone"),
        tr("Habka lacag bixinta") to value("payment_provider"),
        tr("Lambarka xirmada loo rabay") to value("receiver_phone"),
        tr("Qiimaha xirmada") to displayPrice, tr("Tariikhda dalabka") to value("created_at").replace('T', ' ').take(19),
        tr("Nooca dalabka") to nativeOrderSource(value("source")), tr("Xaaladda dalabka") to statusText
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
                    exportMessage = tr("Faahfaahinta dalabka waa la kaydiyey.")
                } catch (_: Exception) { exportMessage = tr("Sawirka dalabka lama kaydin. Mar kale isku day.") }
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
                    clipData = android.content.ClipData.newRawUri(tr("Faahfaahinta Dalabka"), uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, tr("Lawadaag")))
            } catch (_: Exception) { exportMessage = tr("Sawirka dalabka lama wadaagi karin. Mar kale isku day.") }
            finally { exportBusy = false }
        }
    }
    // Prototype orderDetails: bottom-sheet dialog, title + X, ticketHead, odrows.
    Dialog(onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().padding(14.dp), contentAlignment = Alignment.Center) {
        Surface(Modifier.fillMaxWidth(0.92f).widthIn(max = 405.dp), color = P.card,
            shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val ref = value("id").takeLast(6).uppercase(Locale.ROOT)
                    Text(if (ref.isNotBlank()) tr("Dalabka #") + ref else tr("Dalabka"), Modifier.weight(1f),
                        fontWeight = FontWeight.Bold, fontSize = 19.sp, color = P.ink)
                    IconButton(onClick = onClose, modifier = Modifier.size(44.dp).background(P.tint, CircleShape)) {
                        Icon(Icons.Outlined.Close, tr("Xir"), tint = P.accent, modifier = Modifier.size(22.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(P.tint).padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        if (provider != null) StorefrontImage(provider.optString("provider_logo"), Modifier.fillMaxSize(), providerLogo(network), stripBackground = true)
                        else Icon(Icons.Outlined.Smartphone, null, tint = primary, modifier = Modifier.size(24.dp))
                    }
                    Text(network.ifBlank { value("package_name") }, Modifier.weight(1f),
                        fontWeight = FontWeight.Bold, fontSize = 15.sp, color = P.ink)
                    Surface(color = if (AppUi.dark) P.tint else when (status?.lowercase(Locale.ROOT)) { "delivered" -> Color(0xFFE2F8EC); "failed" -> Color(0xFFFFEAED); else -> Color(0xFFFFF1D5) }, shape = RoundedCornerShape(18.dp)) {
                        Text(statusText, Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            color = statusColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(6.dp))
                NativeDetailRow(tr("Taariikhda"), value("created_at").replace('T', ' ').take(19))
                NativeDetailRow(tr("Xirmada"), listOf(value("package_name"),
                    value("validity_days").ifBlank { value("data_amount") })
                    .filter { it.isNotBlank() }.joinToString(" · "))
                NativeDetailRow(tr("Loo dirayo"), value("receiver_phone"))
                NativeDetailRow(tr("Laga diray"), value("sender_phone"))
                NativeDetailRow(tr("Habka bixinta"), value("payment_provider"))
                NativeDetailRow(tr("Nooca dalabka"), nativeOrderSource(value("source")))
                // Prototype last odrow: dashed top border, price big green.
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(28) {
                        Box(Modifier.weight(1f).height(1.dp).background(P.border))
                        Spacer(Modifier.width(3.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Qiimaha"), Modifier.weight(1f), color = P.muted, fontSize = 13.sp)
                    Text(displayPrice, color = P.accent, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                }
                if (exportMessage.isNotBlank()) TenantNotice(exportMessage, primary)
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006C4B), contentColor = Color.White)) {
                    Text(tr("Xir"), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { saveInvoice.launch("Faahfaahinta-Dalabka.png") }, enabled = !exportBusy,
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp), shape = RoundedCornerShape(14.dp)) {
                        Text(tr("Download"), color = P.accent, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(onClick = ::shareInvoice, enabled = !exportBusy,
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp), shape = RoundedCornerShape(14.dp)) {
                        Text(tr("Share"), color = P.accent, fontWeight = FontWeight.SemiBold)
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
            Text(label, Modifier.weight(1f), fontSize = 13.sp, color = P.muted)
            Text(value, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                color = P.ink, textAlign = TextAlign.End)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(P.border))
    }
}

@Composable
private fun AyaanAuthPage(name: String, logo: String, blue: Color, onPrivacy: () -> Unit, showControls: Boolean = false, content: @Composable () -> Unit) {
    val ink = P.ink
    val border = P.border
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

    BoxWithConstraints(
        Modifier.fillMaxSize().background(P.header).imePadding(),
        contentAlignment = Alignment.Center
    ) {
        val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 430
        val screenHeight = maxHeight
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = screenHeight)
                .padding(horizontal = 20.dp, vertical = if (compact) 6.dp else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (compact) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StorefrontImage(logo, Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)), fallback = "tenant-login-logo.png", stripBackground = true)
                    Text(name.uppercase(Locale.ROOT), color = blue, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Text(tr("Internet aad ku kalsoon tahay"), color = ink, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
            } else {
                val logoShape = RoundedCornerShape(30.dp)
                Box(Modifier.size(if (showControls) 92.dp else 132.dp).shadow(3.dp, logoShape).clip(logoShape).background(Color.White)) {
                    StorefrontImage(logo, Modifier.fillMaxSize().padding(8.dp), fallback = "tenant-login-logo.png", decodeWidthDp = 160, stripBackground = true)
                }
                Spacer(Modifier.height(if (showControls) 10.dp else 16.dp))
                Text(name.uppercase(Locale.ROOT), color = blue, fontFamily = FontFamily.SansSerif, fontSize = if (showControls) 30.sp else 36.sp,
                    lineHeight = if (showControls) 30.sp else 36.sp, letterSpacing = (-0.9).sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                Spacer(Modifier.height(if (showControls) 8.dp else 14.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.width(28.dp).height(1.dp).background(border))
                    Text(tr("Internet aad ku kalsoon tahay"), color = ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Box(Modifier.width(28.dp).height(1.dp).background(border))
                }
                Spacer(Modifier.height(if (showControls) 12.dp else 22.dp))
            }
            content()
            run {
                Spacer(Modifier.height(if (compact) 4.dp else if (showControls) 10.dp else 28.dp))
                TextButton(onClick = { openLink("https://iftindigital.com") }) {
                    Text(tr("Powered by Iftin Digital Solutions"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = blue)
                }
                TextButton(onClick = onPrivacy) {
                    Text(tr("Secure privacy policy"), color = blue, fontSize = 12.sp, textDecoration = TextDecoration.Underline)
                }
                if (linkError) Text(tr("Bogga lama furi karin."), color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            }
        }
        // Mockup v4: language + dark buttons top-right, lowered ~32dp.
        if (showControls) Box(Modifier.align(Alignment.TopEnd).padding(top = 32.dp, end = 14.dp)) {
            LanguageDarkButtons(blue)
        }
    }
}

private val AyaanBlue = Color(0xFF143DD8)

@Composable
private fun AyaanLogin(name: String, logo: String, blue: Color, phoneExample: String, kaafiye: Boolean, phone: String, changePhone: (String) -> Unit, onLogin: () -> Unit, onPrivacy: () -> Unit) {
    val ink = P.ink
    val border = P.border
    var showPhoneError by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var phoneFocused by remember { mutableStateOf(false) }
    AyaanAuthPage(name, logo, blue, onPrivacy, showControls = true) {
        Surface(
            modifier = Modifier.widthIn(max = 448.dp).fillMaxWidth(),
            shape = RoundedCornerShape(16.dp), color = P.card,
            border = BorderStroke(1.dp, border), shadowElevation = 2.dp
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Geli lambarka telefoonkaaga"), color = ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val shape = RoundedCornerShape(12.dp)
                    Row(
                        Modifier.height(52.dp).border(1.dp, border, shape).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StorefrontImage("", Modifier.size(26.dp, 18.dp).clip(RoundedCornerShape(3.dp)),
                            fallback = "somalia-flag-hq.png")
                        Text("+252", fontSize = 16.sp, color = ink, fontWeight = FontWeight.Medium)
                    }
                    OutlinedTextField(
                        value = phone, onValueChange = { changePhone(it); showPhoneError = false },
                        modifier = Modifier.weight(1f).onFocusChanged { state ->
                            if (state.isFocused && !phoneFocused) NativeVoicePrompts.play(context, "phone")
                            phoneFocused = state.isFocused
                        }, shape = shape, singleLine = true,
                        placeholder = { Text(phoneExample, color = P.muted) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = blue, unfocusedBorderColor = border),
                        isError = showPhoneError
                    )
                }
                if (showPhoneError) TenantNotice(if (kaafiye) tr("Geli 9 tiro oo ku bilaabma 63 ama 65.") else tr("Geli lambar 9-god ah."), Color(0xFFB91C1C))
                Button(
                    onClick = { if (validPilotPhone(phone, kaafiye)) onLogin() else showPhoneError = true },
                    modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = blue, contentColor = Color.White)
                ) { Text(tr("Login"), fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun AyaanVerification(
    name: String, logo: String, blue: Color, phone: String, challenge: String, input: String, error: String,
    onInput: (String) -> Unit, verify: () -> Unit, newCode: () -> Unit, onPrivacy: () -> Unit, changePhone: () -> Unit
) {
    val border = P.border
    val shape = RoundedCornerShape(12.dp)
    var codeFocused by remember { mutableStateOf(false) }
    AyaanAuthPage(name, logo, blue, onPrivacy) {
        Surface(Modifier.widthIn(max = 448.dp).fillMaxWidth(), shape = RoundedCornerShape(16.dp),
            color = P.card, border = BorderStroke(1.dp, border), shadowElevation = 2.dp) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(tr("Xaqiijinta lambarka") + " +252 $phone", Modifier.fillMaxWidth(),
                    fontSize = 13.sp, textAlign = TextAlign.Center, color = P.ink)
                Spacer(Modifier.height(10.dp))
                Column(Modifier.fillMaxWidth().clip(shape).background(blue.copy(alpha = .05f))
                    .border(1.dp, blue.copy(alpha = .12f), shape).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.VerifiedUser, null, tint = blue, modifier = Modifier.size(15.dp))
                        Text(tr("Koodkaagu waa"), color = blue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        challenge.forEach { digit ->
                            Box(Modifier.size(42.dp).clip(RoundedCornerShape(9.dp)).background(blue.copy(alpha = .10f)),
                                contentAlignment = Alignment.Center) {
                                Text(digit.toString(), color = blue, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Text(tr("Geli koodkan hoosta"), fontSize = 12.sp, color = P.ink)
                }
                Spacer(Modifier.height(12.dp))
                Text(tr("Koodka Xaqiijinta"), color = P.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                BasicTextField(input, onInput, modifier = Modifier.fillMaxWidth()
                    .onFocusChanged { codeFocused = it.isFocused }
                    .semantics { contentDescription = tr("Koodka Xaqiijinta") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    cursorBrush = SolidColor(Color.Transparent),
                    decorationBox = { innerTextField ->
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                repeat(4) { index ->
                                    val digit = input.getOrNull(index)?.toString().orEmpty()
                                    val active = codeFocused && index == input.length.coerceAtMost(3)
                                    Box(Modifier.size(44.dp).clip(shape)
                                        .background(if (active) blue.copy(alpha = .08f) else Color.Transparent)
                                        .border(if (active) 2.dp else 1.dp, if (active) blue else border, shape),
                                        contentAlignment = Alignment.Center) {
                                        if (active && digit.isEmpty()) Box(Modifier.width(2.dp).height(21.dp).background(blue))
                                        else Text(digit, color = blue, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) { innerTextField() }
                        }
                    },
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.Transparent, fontSize = 1.sp))
                if (error.isNotEmpty()) TenantNotice(error, Color(0xFFB91C1C))
                TextButton(onClick = newCode, modifier = Modifier.align(Alignment.End)) { Text(tr("Code cusub"), color = blue) }
                Button(onClick = verify, enabled = input.length == 4, modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(10.dp), colors = ButtonDefaults.buttonColors(containerColor = blue,
                        disabledContainerColor = blue.copy(alpha = .72f), disabledContentColor = Color.White)) {
                    Text(tr("Verify"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = changePhone, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(tr("Bedel Lambarka Telefoonka"), color = P.ink)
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
    Column(Modifier.fillMaxSize().background(P.bg)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, tr("Dib u noqo"), tint = primary) }
            Text(tr("Privacy Policy"), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = P.ink)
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
                        Text(tr("Your data is secure"), fontSize = 14.sp)
                        Text(brand + tr(", operated by Iftin Digital Solutions, is committed to protecting your privacy. This Privacy Policy explains what information the app processes, why it is used, when it may be shared, how long it may be retained, and how you can contact us about your data."), color = P.ink)
                    }
                }
            }
            items(count = tenantPrivacySections.size, key = { it }) { index ->
                val (title, description) = tenantPrivacySections[index]
                Surface(shape = RoundedCornerShape(12.dp), color = P.card, border = BorderStroke(1.dp, P.border)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr(title), color = P.ink, fontWeight = FontWeight.SemiBold)
                        Text(tr(description), fontSize = 14.sp, color = P.ink)
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Iftin Digital Solutions", fontWeight = FontWeight.SemiBold)
                    Text(tr("Privacy questions, access requests, corrections, and deletion requests"), textAlign = TextAlign.Center)
                    if (supportPhone.isNotBlank()) Text(tr("Support") + ": $supportPhone", color = P.ink)
                    Text(tr("Website") + ": iftinagents.com", color = P.ink)
                    if (remotePolicy != null) androidx.compose.material3.TextButton(onClick = {
                        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(remotePolicy))) }
                    }) { Text(tr("Privacy Policy — Website")) }
                    Text(tr("Last updated: October 4, 2026"), fontSize = 12.sp)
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
    logo: String, blue: Color, kaafiye: Boolean, sender: String, receiver: String, changeSender: (String) -> Unit, changeReceiver: (String) -> Unit,
    onSkip: () -> Unit, onContinue: () -> Unit, senderPrefixes: List<String>, receiverPrefixes: List<String>,
    accent: Color, busy: Boolean, error: String, senderName: String?, receiverName: String?, providers: List<JSONObject>
) {
    Column(Modifier.fillMaxSize().background(P.header).imePadding()
        .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 384.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            OfflineStep("✓", tr("Login"), true, blue)
            Box(Modifier.weight(1f).height(1.dp).background(blue))
            OfflineStep("2", tr("Lambarada"), true, blue)
            Box(Modifier.weight(1f).height(1.dp).background(P.border))
            OfflineStep("3", tr("Iibso"), false, blue)
        }
        Spacer(Modifier.height(24.dp))
        StorefrontImage(logo, Modifier.size(112.dp).clip(RoundedCornerShape(16.dp)), fallback = "tenant-login-logo.png", decodeWidthDp = 160, stripBackground = true)
        Spacer(Modifier.height(16.dp))
        Text(tr("Iibso Internet adigoo Offline ah!"), Modifier.widthIn(max = 384.dp),
            style = androidx.compose.ui.text.TextStyle(brush = Brush.linearGradient(listOf(blue, accent)),
                textAlign = TextAlign.Center, fontSize = 27.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(16.dp))
        val noticeShape = RoundedCornerShape(12.dp)
        Column(Modifier.widthIn(max = 384.dp).fillMaxWidth().clip(noticeShape).background(blue.copy(alpha = .05f))
            .border(1.dp, blue.copy(alpha = .15f), noticeShape).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val emphasis = SpanStyle(color = blue, fontWeight = FontWeight.SemiBold)
        Text(tr("Diiwaangeli lambarka aad lacagta ka direysid iyo lambarka aad internet-ka u rabtid, si aad ugu shubtid adigoo offline ah."),
                textAlign = TextAlign.Center, color = P.ink, fontSize = 14.sp, lineHeight = 21.sp)
            Text(tr("🎉 Mahadsanid!"), fontSize = 17.sp, color = P.ink)
        }
        Spacer(Modifier.height(16.dp))
        Column(Modifier.widthIn(max = 384.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OfflinePhoneField(tr("📤 Lambarka lacagta laga dirayo"), sender, changeSender, if (kaafiye) "63 xxx xxxx" else "61 xxx xxxx", blue, senderName, providers, true)
            OfflinePrefixError(sender,senderPrefixes)
            OfflinePhoneField(tr("📥 Lambarka internet-ka loo rabo"), receiver, changeReceiver, if (kaafiye) "65 xxx xxxx" else "61 xxx xxxx", blue, receiverName, providers, false)
            OfflinePrefixError(receiver,receiverPrefixes)
            if (receiverName != null) Text("●  " + tr("Shirkadda") + ": $receiverName", color=blue, fontSize=14.sp)
            if (error.isNotBlank()) TenantNotice(error, Color(0xFFB91C1C))
            val ready = !busy && validOfflinePhone(sender,senderPrefixes) && validOfflinePhone(receiver,receiverPrefixes)
            val buttonShape = RoundedCornerShape(12.dp)
            Button(onClick = onContinue, enabled = ready, shape = buttonShape,
                modifier = Modifier.fillMaxWidth().height(50.dp).clip(buttonShape)
                    .background(blue.copy(alpha = if (ready) 1f else .50f)),
                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Color.White,
                    disabledContainerColor = Color.Transparent, disabledContentColor = Color.White)) {
                Text(if (busy) tr("Sugayso...") else tr("Sii wad →"), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            }
            OutlinedButton(onClick = onSkip, enabled = !busy, shape=buttonShape, modifier = Modifier.fillMaxWidth().height(46.dp)) {
                Text(tr("Skip →"), color = P.muted)
            }
        }
    }
}

@Composable
private fun OfflineStep(number: String, title: String, active: Boolean, blue: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(27.dp).clip(CircleShape).background(if (active) blue else P.border),
            contentAlignment = Alignment.Center) {
            Text(number, fontSize = 13.sp, color = if (active) Color.White else P.ink, fontWeight = FontWeight.Bold)
        }
        Text(title, fontSize = 12.sp, color = if (active) blue else P.ink, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun OfflinePhoneField(label: String, value: String, onChange: (String) -> Unit, example: String, blue: Color, network: String?, providers: List<JSONObject>, next: Boolean) {
    val shape = RoundedCornerShape(12.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = P.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        OutlinedTextField(value, onChange, modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            singleLine = true, shape = shape, placeholder = { Text(example, color = P.ink.copy(alpha = .65f)) },
            leadingIcon = {
                Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StorefrontImage("", Modifier.size(22.dp, 15.dp).clip(RoundedCornerShape(3.dp)), fallback = "somalia-flag-hq.png")
                    Text("+252", color = P.ink, fontWeight = FontWeight.Medium)
                    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(22.dp).background(P.border))
                }
            },
            trailingIcon = { if (network != null) StorefrontImage(providers.firstOrNull { it.optString("provider_name").equals(network,true) }?.optString("provider_logo").orEmpty(), Modifier.size(32.dp), providerLogo(network), stripBackground = true) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = if(next) androidx.compose.ui.text.input.ImeAction.Next else androidx.compose.ui.text.input.ImeAction.Done),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = blue, unfocusedBorderColor = P.border))
    }
}

private fun validPilotPhone(phone: String, kaafiye: Boolean): Boolean =
    phone.length == 9 && (!kaafiye || phone.startsWith("63") || phone.startsWith("65"))

internal fun validOfflinePhone(phone: String, prefixes: Collection<String>): Boolean =
    phone.length == 9 && phone.all { it in '0'..'9' } && phone.take(2) in prefixes

@Composable
private fun OfflinePrefixError(phone: String, prefixes: List<String>) {
    if (prefixes.isEmpty()) Text(tr("Hadda adeeggan ma furna."), color=Color(0xFFB91C1C), fontSize=13.sp)
    else if (phone.length >= 2 && phone.take(2) !in prefixes)
        Text(tr("Fadlan geli lambar ku bilaabma") + " " + prefixes.joinToString(" " + tr("ama") + " "),color=Color(0xFFB91C1C),fontSize=13.sp)
}

private val ordersCache = mutableMapOf<String, List<JSONObject>>()
private val statusesCache = mutableMapOf<String, Map<String, String>>()
