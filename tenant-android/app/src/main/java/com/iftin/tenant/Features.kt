package com.iftin.tenant

// Native Points/Rewards, Shop/Dukaanka and SIM Cards screens.
// Design copied from the website (screenshots approved by Saabir); data and
// logic are the real tenant tables/RPCs the website uses. Tenant ON/OFF is
// server-controlled (rewardsEnabled / shopEnabled / simEnabled in catalog).

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HeadsetMic
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID

// ---------- Supabase REST helper (same contract as MainActivity) ----------
private class FeatureApi(context: android.content.Context, private val tenantId: String) {
    private val settings: JSONObject =
        context.assets.open("catalog-api.json").bufferedReader().use { JSONObject(it.readText()) }

    private fun call(path: String, method: String, body: JSONObject?): String {
        val endpoint = settings.getString("url").trimEnd('/')
        val conn = URL("$endpoint$path").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 8_000
            conn.readTimeout = 15_000
            val key = settings.getString("publicKey")
            conn.setRequestProperty("apikey", key)
            if (!key.startsWith("sb_publishable_")) conn.setRequestProperty("Authorization", "Bearer $key")
            conn.setRequestProperty("x-tenant-id", tenantId)
            if (body != null) {
                conn.setRequestProperty("Content-Type", "application/json")
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (conn.responseCode !in 200..299) throw java.io.IOException(text.ifBlank { "HTTP ${conn.responseCode}" })
            return text
        } finally { conn.disconnect() }
    }

    fun rows(path: String): JSONArray = JSONArray(call("/rest/v1/$path", "GET", null))
    fun rpc(name: String, body: JSONObject): String = call("/rest/v1/rpc/$name", "POST", body)
    fun insert(table: String, body: JSONObject) { call("/rest/v1/$table", "POST", body) }
    fun invoke(name: String, body: JSONObject): JSONObject =
        JSONObject(call("/functions/v1/$name", "POST", body).ifBlank { "{}" })
}

private fun money(n: Double): String = "$" + String.format(Locale.US, "%.2f", n)
private fun JSONObject.str(key: String): String = optString(key).takeUnless { it == "null" }.orEmpty()

@Composable
private fun FeatureHeader(primary: Color, title: String, onClose: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(primary).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f))
                .clickable { onClose() }, contentAlignment = Alignment.Center
        ) { Icon(Icons.Outlined.ArrowBack, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(12.dp))
        Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun FeatureBottomNav(primary: Color, selected: Int, labels: List<String>, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(P.card).border(1.dp, P.border).padding(vertical = 6.dp)) {
        labels.forEachIndexed { i, label ->
            val icons = listOf(Icons.Outlined.Storefront, Icons.Outlined.Search,
                Icons.Outlined.ShoppingCart, Icons.Outlined.ShoppingBag)
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(if (i == selected) primary.copy(alpha = 0.10f) else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icons[i % icons.size], null, tint = if (i == selected) primary else P.muted,
                    modifier = Modifier.size(24.dp))
                Text(label, fontSize = 11.sp, color = if (i == selected) primary else P.muted,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun FeatureField(label: String, value: String, placeholder: String, keyboard: KeyboardType = KeyboardType.Text,
                         onChange: (String) -> Unit) {
    Text(label, fontSize = 13.sp, color = P.ink, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(5.dp))
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), placeholder = { Text(placeholder, color = P.muted) },
        singleLine = true, shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = P.tint, unfocusedContainerColor = P.tint,
            focusedBorderColor = P.border, unfocusedBorderColor = P.border,
            focusedTextColor = P.ink, unfocusedTextColor = P.ink)
    )
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun FeatureButton(primary: Color, text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick, Modifier.fillMaxWidth().height(52.dp), enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = Color.White)
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun FeatureCard(border: Color = P.border, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(P.card)
            .border(1.dp, border, RoundedCornerShape(16.dp)).padding(16.dp), content = content
    )
}


// Preload + on-device cache so SIM/Rewards open with data already there.
internal fun preloadFeatures(context: android.content.Context, tenantId: String, phone: String) {
    val prefs = context.getSharedPreferences("feature-cache", android.content.Context.MODE_PRIVATE)
    runCatching {
        val sims = FeatureApi(context, tenantId).rows(
            "sim_cards_catalog?select=id,sim_type,number,features,popular,providers,sort_order,sold_at" +
                "&tenant_id=eq.$tenantId&is_active=eq.true&order=sort_order.asc")
        prefs.edit().putString("sims-$tenantId", sims.toString()).apply()
    }
    if (phone.isNotBlank()) runCatching {
        val rewards = FeatureApi(context, tenantId).rpc("tenant_reward_preview",
            JSONObject().put("p_phone", phone))
        prefs.edit().putString("rewards-$tenantId-$phone", rewards).apply()
    }
}
private fun cachedFeature(context: android.content.Context, key: String): String? =
    context.getSharedPreferences("feature-cache", android.content.Context.MODE_PRIVATE).getString(key, null)
private fun saveFeature(context: android.content.Context, key: String, value: String) =
    context.getSharedPreferences("feature-cache", android.content.Context.MODE_PRIVATE).edit().putString(key, value).apply()

@Composable
private fun FeatureSkeleton(height: Int) {
    Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(16.dp)).background(P.tint))
}

// ---------- Points / Rewards (website CustomerRewards design) ----------
@Composable
internal fun RewardsScreen(tenant: JSONObject, primary: Color, signedInPhone: String,
                           onClose: () -> Unit, onWhatsApp: () -> Unit) {
    val context = LocalContext.current
    val tenantId = tenant.optString("id")
    val name = tenant.str("name").ifBlank { tenant.str("tenant_name") }
    var data by remember(tenantId) { mutableStateOf(cachedFeature(context, "rewards-$tenantId-$signedInPhone")?.let { runCatching { JSONObject(it) }.getOrNull() }) }
    var failed by remember(tenantId) { mutableStateOf(false) }
    var attempt by remember(tenantId) { mutableIntStateOf(0) }
    BackHandler { onClose() }
    LaunchedEffect(tenantId, attempt) {
        failed = false
        try {
            val text = withContext(Dispatchers.IO) {
                FeatureApi(context, tenantId).rpc("tenant_reward_preview",
                    JSONObject().put("p_phone", signedInPhone))
            }
            saveFeature(context, "rewards-$tenantId-$signedInPhone", text)
            data = JSONObject(text)
        } catch (_: Exception) { failed = true }
    }
    fun share(label: String) {
        val text = "🎁 Waxaan $name ka helay abaalmarin: $label! Iibso xirmo, ururso Points, abaalmarin hel! " +
            "https://iftinagents.com/t/${tenant.optString("slug")}"
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, text)
        }
        runCatching { context.startActivity(android.content.Intent.createChooser(intent, null)) }
    }
    Column(Modifier.fillMaxSize().background(P.bg)) {
        Row(Modifier.fillMaxWidth().background(P.card).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ArrowBack, null, tint = primary,
                modifier = Modifier.size(22.dp).clickable { onClose() })
            Text("$name Rewards", color = primary, fontWeight = FontWeight.Bold,
                fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Icon(Icons.Outlined.CardGiftcard, null, tint = primary, modifier = Modifier.size(22.dp))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(P.border))
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(primary).padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CardGiftcard, null, tint = Color(0xFFFFD21F), modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("$name Rewards", color = Color(0xFFFFD21F), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Iibso, ururso, abaalmarin hel!", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    Text("Iibso xirmo oo hel points kuu noqonaayo lacag ama internet.",
                        color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
                }
            }
            when {
                signedInPhone.isBlank() -> item { Text("Fadlan account-kaaga gal.", color = P.ink) }
                failed -> item {
                    Text("Points-ka lama soo heli karin. Mar kale isku day.", color = Color(0xFFC62828),
                        modifier = Modifier.clickable { attempt++ })
                }
                data == null -> { item { FeatureSkeleton(120) }; item { FeatureSkeleton(90) }; item { FeatureSkeleton(64) } }
                else -> {
                    val d = data!!
                    item {
                        FeatureCard(border = Color(0xFFFFE58A)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.CardGiftcard, null, tint = Color(0xFFD97706), modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("My Points", fontWeight = FontWeight.SemiBold, color = P.ink, modifier = Modifier.weight(1f))
                                Icon(Icons.Outlined.Refresh, null, tint = P.ink,
                                    modifier = Modifier.size(18.dp).clickable { attempt++ })
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("${d.optInt("points")} Points", fontSize = 26.sp,
                                fontWeight = FontWeight.Bold, color = Color(0xFFD97706))
                            Spacer(Modifier.height(6.dp))
                            val gb = d.optDouble("gb", 0.0)
                            Text("Qiimaha Points-ka: $" + String.format(Locale.US, "%.4f", d.optDouble("usd", 0.0))
                                .trimEnd('0').trimEnd('.').let { if (it.contains(".")) it else "$it.00" } +
                                if (gb > 0) " · $gb GB" else "",
                                color = Color(0xFF00965E), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Spacer(Modifier.height(6.dp))
                            Text("Abaalmarinta waxaa bixiya maamulka kadib xaqiijinta points-ka.",
                                color = P.muted, fontSize = 12.sp)
                            Spacer(Modifier.height(12.dp))
                            Box(Modifier.fillMaxWidth().height(1.dp).background(P.border))
                            Spacer(Modifier.height(12.dp))
                            Text("Points History", fontWeight = FontWeight.SemiBold, color = P.ink, fontSize = 14.sp)
                            val history = d.optJSONArray("history").rows()
                            if (history.isEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text("Weli points ma aadan helin.", color = P.muted, fontSize = 12.sp)
                            }
                            history.forEach { h ->
                                Spacer(Modifier.height(8.dp))
                                Row {
                                    Column(Modifier.weight(1f)) {
                                        Text(h.str("package_name"), color = P.ink, fontSize = 14.sp)
                                        Text(h.str("created_at").take(10), color = P.muted, fontSize = 12.sp)
                                    }
                                    Text("+${h.optInt("points")}", color = Color(0xFFD97706), fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Box(Modifier.fillMaxWidth().height(1.dp).background(P.border))
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.CardGiftcard, null, tint = Color(0xFFD97706), modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Rewards", fontWeight = FontWeight.SemiBold, color = P.ink)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("La xiriir maamulka si aad u hesho abaalmarinta.", color = P.muted, fontSize = 12.sp)
                        }
                    }
                    item {
                        FeatureCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.CardGiftcard, null, tint = Color(0xFFD97706), modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Rewards History", fontWeight = FontWeight.Bold, color = P.ink, modifier = Modifier.weight(1f))
                                Icon(Icons.Outlined.Refresh, null, tint = P.ink,
                                    modifier = Modifier.size(18.dp).clickable { attempt++ })
                            }
                            val paid = d.optJSONObject("paid") ?: JSONObject()
                            val rewards = d.optJSONArray("rewards").rows()
                            if (paid.optInt("points") > 0) {
                                Spacer(Modifier.height(12.dp))
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFE8F7EE)).padding(12.dp)) {
                                    Text("Points-ka aad abaalmarin ku heshay", fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold, color = Color(0xFF00734D))
                                    Text("${paid.optInt("points")} Points", fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold, color = Color(0xFF00965E))
                                    Text("Qiimihii points-ka: ${money(paid.optDouble("usd", 0.0))}" +
                                        if (paid.optDouble("gb", 0.0) > 0) " · ${paid.optDouble("gb")} GB" else "",
                                        fontSize = 12.sp, color = P.ink)
                                    Spacer(Modifier.height(8.dp))
                                    Button({ share("${paid.optInt("points")} Points") },
                                        Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = primary)) {
                                        Icon(Icons.Outlined.Share, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("La wadaag asxaabta", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            if (rewards.isEmpty() && paid.optInt("points") == 0) {
                                Spacer(Modifier.height(10.dp))
                                Text("Weli abaalmarin ma aadan helin.", color = P.muted, fontSize = 14.sp)
                            }
                            rewards.forEach { r ->
                                Spacer(Modifier.height(12.dp))
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, P.border, RoundedCornerShape(8.dp)).padding(12.dp)) {
                                    Text(r.str("label"), fontWeight = FontWeight.Bold, color = P.ink)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.CheckCircle, null, tint = Color(0xFF00965E), modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Received · ${r.str("finished_at").take(10)}",
                                            color = Color(0xFF00965E), fontSize = 13.sp)
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton({ share(r.str("label")) }, Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(8.dp)) {
                                        Icon(Icons.Outlined.Share, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Share Reward", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Button(onWhatsApp, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF128C4A))) {
                    Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Nala soo xiriir WhatsApp", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ---------- Shop / Dukaanka (website ShopPage + ShopCartView design) ----------
@Composable
internal fun ShopScreen(tenant: JSONObject, primary: Color, onClose: () -> Unit, onSupport: () -> Unit) {
    val context = LocalContext.current
    val tenantId = tenant.optString("id")
    val tenantName = tenant.str("name").ifBlank { tenant.str("tenant_name") }
    val prefs = remember(tenantId) { context.getSharedPreferences("native-shop-$tenantId", android.content.Context.MODE_PRIVATE) }
    var view by remember { mutableStateOf("home") } // home|product|cart|orders|success
    var products by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var categories by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var methods by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf("") }
    var quantity by remember { mutableIntStateOf(1) }
    var cart by remember {
        mutableStateOf(runCatching {
            val o = JSONObject(prefs.getString("cart", "{}") ?: "{}")
            o.keys().asSequence().associateWith { o.optInt(it) }.filterValues { it in 1..99 }
        }.getOrDefault(emptyMap()))
    }
    var tokens by remember {
        mutableStateOf((prefs.getString("tokens", "") ?: "").split(",").filter { it.isNotBlank() })
    }
    var orders by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    BackHandler { if (view == "home") onClose() else view = "home" }

    fun saveCart(next: Map<String, Int>) {
        cart = next
        prefs.edit().putString("cart", JSONObject(next).toString()).apply()
    }
    LaunchedEffect(tenantId) {
        try {
            val api = FeatureApi(context, tenantId)
            val (cats, prods, settings) = withContext(Dispatchers.IO) {
                Triple(
                    api.rows("shop_categories?select=*&tenant_id=eq.$tenantId&active=eq.true&order=name").rows(),
                    api.rows("shop_products?select=*&tenant_id=eq.$tenantId&active=eq.true&order=name").rows(),
                    api.rows("shop_checkout_settings?select=payment_provider,payment_number,payment_methods&tenant_id=eq.$tenantId&limit=1").rows().firstOrNull()
                )
            }
            categories = cats; products = prods
            val raw = settings?.optJSONArray("payment_methods").rows()
                .filter { it.optBoolean("enabled", true) && it.str("provider").isNotBlank() &&
                    it.str("number").matches(Regex("\\+?[0-9]{7,15}")) }
            methods = if (raw.isNotEmpty()) raw.take(8)
                else if (settings != null && settings.str("payment_number").isNotBlank())
                    listOf(JSONObject().put("id", "legacy")
                        .put("provider", settings.str("payment_provider").ifBlank { "EVC Plus" })
                        .put("number", settings.str("payment_number")))
                else emptyList()
        } catch (_: Exception) { failed = true }
        loading = false
    }
    LaunchedEffect(view, tokens) {
        if ((view == "orders" || view == "success") && tokens.isNotEmpty()) {
            runCatching {
                orders = withContext(Dispatchers.IO) {
                    JSONArray(FeatureApi(context, tenantId).rpc("shop_order_history",
                        JSONObject().put("p_tokens", JSONArray(tokens.takeLast(50))))).rows()
                }
            }
        }
    }
    val cartItems = products.filter { (cart[it.optString("id")] ?: 0) > 0 }
    val cartCount = cart.values.sum()
    val total = cartItems.sumOf { it.optDouble("price", 0.0) * (cart[it.optString("id")] ?: 0) }
    fun change(p: JSONObject, delta: Int) {
        val id = p.optString("id")
        val n = ((cart[id] ?: 0) + delta).coerceIn(0, minOf(99, p.optInt("stock", 0)))
        saveCart(if (n == 0) cart - id else cart + (id to n))
    }

    Column(Modifier.fillMaxSize().background(P.bg)) {
        when (view) {
            "cart" -> Row(Modifier.fillMaxWidth().background(P.card).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.ArrowBack, null, tint = P.ink,
                    modifier = Modifier.size(22.dp).clickable { view = "home" })
                Spacer(Modifier.width(8.dp))
                Text("Dukaanka", fontWeight = FontWeight.SemiBold, color = P.ink, modifier = Modifier.weight(1f))
                Text(tenantName, color = primary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
            "product" -> FeatureHeader(primary, tenantName, { view = "home" }) {
                Box {
                    Icon(Icons.Outlined.ShoppingCart, null, tint = Color.White,
                        modifier = Modifier.size(25.dp).clickable { view = "cart" })
                    if (cartCount > 0) Text("$cartCount", color = Color.White, fontSize = 10.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopEnd))
                }
            }
            else -> FeatureHeader(primary, "Dukaanka", onClose) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { view = "cart" }) {
                    Icon(Icons.Outlined.ShoppingCart, null, tint = Color.White, modifier = Modifier.size(25.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("$cartCount", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> Text("Dukaanka waa la soo diyaarinayaa…", color = P.muted,
                    modifier = Modifier.align(Alignment.Center))
                failed -> Column(Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Dukaanku hadda ma furna", fontWeight = FontWeight.Bold, color = P.ink, fontSize = 18.sp)
                    TextButton(onClose) { Text("← Ku noqo app-ka", color = primary) }
                }
                view == "product" -> {
                    val p = products.firstOrNull { it.optString("id") == selectedId }
                    if (p == null) { view = "home" } else {
                        val stock = p.optInt("stock", 0)
                        val available = maxOf(0, minOf(99, stock) - (cart[p.optString("id")] ?: 0))
                        quantity = quantity.coerceIn(1, maxOf(1, available))
                        LazyColumn(contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            item {
                                StorefrontImage(p.str("image_url"),
                                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                                        .background(Color.White),
                                    emptyIcon = Icons.Outlined.ShoppingBag, crop = true, decodeWidthDp = 360)
                            }
                            item {
                                Text(p.str("name"), fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, color = P.ink)
                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(money(p.optDouble("price", 0.0)), fontSize = 24.sp,
                                        fontWeight = FontWeight.ExtraBold, color = primary)
                                    Spacer(Modifier.width(10.dp))
                                    Text(if (stock > 0) "✓ Waa diyaar" else "Waa dhammaatay",
                                        fontSize = 12.sp, fontWeight = FontWeight.Medium,
                                        color = if (stock > 0) Color(0xFF00734D) else Color(0xFFC62828),
                                        modifier = Modifier.clip(RoundedCornerShape(999.dp))
                                            .background(if (stock > 0) Color(0xFFD9F2E3) else Color(0xFFF9DEDC))
                                            .padding(horizontal = 10.dp, vertical = 4.dp))
                                }
                                if (p.str("description").isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(p.str("description"), color = P.muted, fontSize = 14.sp)
                                }
                                Spacer(Modifier.height(16.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Tirada", fontWeight = FontWeight.SemiBold, color = P.ink)
                                    Spacer(Modifier.width(16.dp))
                                    Row(Modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, P.border, RoundedCornerShape(8.dp))
                                        .padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.Remove, null, tint = P.muted,
                                            modifier = Modifier.size(32.dp).clickable { if (quantity > 1) quantity-- }.padding(6.dp))
                                        Text("$quantity", Modifier.width(36.dp), textAlign = TextAlign.Center, color = P.ink)
                                        Icon(Icons.Outlined.Add, null, tint = P.muted,
                                            modifier = Modifier.size(32.dp).clickable { if (quantity < available) quantity++ }.padding(6.dp))
                                    }
                                }
                                Spacer(Modifier.height(16.dp))
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .background(primary.copy(alpha = 0.06f)).padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.LocalShipping, null, tint = primary, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Gaarsiinta dukaanka ayaa kula xaqiijinaya.", fontSize = 13.sp, color = P.ink)
                                }
                                Spacer(Modifier.height(18.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(money(p.optDouble("price", 0.0) * quantity), fontSize = 24.sp,
                                        fontWeight = FontWeight.ExtraBold, color = P.ink)
                                    Spacer(Modifier.width(14.dp))
                                    Button({
                                        val id = p.optString("id")
                                        val n = ((cart[id] ?: 0) + quantity)
                                            .coerceIn(0, minOf(99, p.optInt("stock", 0)))
                                        saveCart(if (n == 0) cart - id else cart + (id to n))
                                        view = "cart"
                                    }, Modifier.weight(1f).height(52.dp), enabled = available > 0,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = primary)) {
                                        Icon(Icons.Outlined.ShoppingCart, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(7.dp))
                                        Text("Ku dar dambiisha", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
                view == "cart" -> ShopCart(
                    primary, cartItems, cart, total, methods, busy, message,
                    onQuantity = { p, d -> change(p, d) },
                    onClear = { saveCart(emptyMap()) },
                    onPlace = { methodKey, name, phone, address ->
                        busy = true; message = ""
                        scope.launch {
                            try {
                                val requestId = prefs.getString("request", null)
                                    ?: UUID.randomUUID().toString().also { prefs.edit().putString("request", it).apply() }
                                val api = FeatureApi(context, tenantId)
                                val data = withContext(Dispatchers.IO) {
                                    JSONObject(api.rpc("shop_place_order_with_method", JSONObject()
                                        .put("p_request_id", requestId)
                                        .put("p_expected_total", String.format(Locale.US, "%.2f", total).toDouble())
                                        .put("p_name", name).put("p_phone", phone).put("p_address", address)
                                        .put("p_items", JSONArray(cart.map { (id, q) ->
                                            JSONObject().put("product_id", id).put("quantity", q) }))
                                        .put("p_method_key", methodKey)))
                                }
                                val token = data.optString("token")
                                if (token.isNotBlank()) {
                                    tokens = (tokens + token).distinct().takeLast(50)
                                    prefs.edit().putString("tokens", tokens.joinToString(","))
                                        .remove("request").apply()
                                }
                                // Server-snapshotted destination before any dial.
                                val stored = withContext(Dispatchers.IO) {
                                    JSONArray(api.rpc("shop_order_history",
                                        JSONObject().put("p_tokens", JSONArray(listOf(token))))).rows()
                                        .firstOrNull { it.optString("id") == data.optString("id") }
                                }
                                saveCart(emptyMap())
                                if (stored != null && stored.str("payment_number").isNotBlank()) {
                                    val code = evcDialCode(stored.str("payment_provider"),
                                        stored.str("payment_number"), stored.optDouble("total", total))
                                    if (code != null) runCatching {
                                        context.startActivity(android.content.Intent(
                                            android.content.Intent.ACTION_DIAL,
                                            android.net.Uri.parse("tel:" + code.replace("#", "%23"))))
                                    }
                                }
                                view = "success"
                            } catch (e: Exception) {
                                message = e.message?.take(180) ?: "Dalabka lama dirin. Isku day mar kale."
                            }
                            busy = false
                        }
                    })
                view == "orders" || view == "success" -> LazyColumn(
                    contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (view == "success") item {
                        FeatureCard {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Outlined.ShoppingBag, null, tint = primary, modifier = Modifier.size(56.dp))
                                Spacer(Modifier.height(10.dp))
                                Text("Dalabka waa la diiwaangeliyay", fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold, color = P.ink)
                                orders.firstOrNull()?.let {
                                    Text(money(it.optDouble("total", 0.0)), fontSize = 24.sp,
                                        fontWeight = FontWeight.ExtraBold, color = primary)
                                }
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton({ view = "orders" }) { Text("Dalabyadayda") }
                            }
                        }
                    }
                    item { Text("Dalabyadayda", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = P.ink) }
                    if (orders.isEmpty()) item {
                        Text("Weli dalab ma lihid.", color = P.muted)
                    }
                    items(orders, key = { it.optString("id") }) { o ->
                        FeatureCard {
                            Text("Dalab #${o.optString("id").take(8)}", fontWeight = FontWeight.Bold, color = P.ink)
                            Text(o.str("status"), color = P.muted, fontSize = 13.sp)
                            Text(money(o.optDouble("total", 0.0)), color = primary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                else -> {
                    val visible = products.filter {
                        (categoryId.isBlank() || it.optString("category_id") == categoryId) &&
                            (search.isBlank() || it.str("name").contains(search, true))
                    }
                    LazyColumn(contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            Text("Maxaad raadineysaa?", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = P.ink)
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
                                placeholder = { Text("Raadi alaab...", color = P.muted) },
                                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = P.muted) },
                                singleLine = true, shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = P.card, unfocusedContainerColor = P.card,
                                    focusedBorderColor = P.border, unfocusedBorderColor = P.border,
                                    focusedTextColor = P.ink, unfocusedTextColor = P.ink))
                            Spacer(Modifier.height(18.dp))
                            Text("Qaybaha Alaabta", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = P.ink)
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                (listOf(JSONObject().put("id", "").put("name", "Dhammaan")) + categories).forEach { c ->
                                    val active = categoryId == c.optString("id")
                                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.clickable { categoryId = c.optString("id") }) {
                                        Box(Modifier.size(76.dp).clip(CircleShape)
                                            .border(if (active) 3.dp else 2.dp,
                                                if (active) primary else P.border, CircleShape)
                                            .background(P.card), contentAlignment = Alignment.Center) {
                                            if (c.str("image_url").isNotBlank())
                                                StorefrontImage(c.str("image_url"), Modifier.fillMaxSize(), crop = true)
                                            else Icon(Icons.Outlined.ShoppingBag, null, tint = primary, modifier = Modifier.size(32.dp))
                                        }
                                        Spacer(Modifier.height(5.dp))
                                        Text(c.str("name"), fontSize = 12.sp, maxLines = 1,
                                            color = if (active) primary else P.ink,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                                    }
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                            Text("Alaabta Dukaanka", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = P.ink)
                        }
                        if (visible.isEmpty()) item {
                            FeatureCard {
                                Text(if (products.isEmpty()) "Alaabta dukaanka dhowaan ayaa la soo gelinayaa."
                                    else "Alaab lama helin.", color = P.muted,
                                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                            }
                        }
                        items(visible.chunked(2), key = { it.first().optString("id") }) { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEach { p ->
                                    Column(Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(P.card)
                                        .border(1.dp, P.border, RoundedCornerShape(11.dp))
                                        .clickable { selectedId = p.optString("id"); quantity = 1; view = "product" }
                                        .padding(12.dp)) {
                                        StorefrontImage(p.str("image_url"),
                                            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp))
                                                .background(Color.White),
                                            emptyIcon = Icons.Outlined.ShoppingBag, crop = true, decodeWidthDp = 200)
                                        Spacer(Modifier.height(8.dp))
                                        Text(p.str("name"), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                            color = P.ink, maxLines = 2)
                                        Text(if (p.optInt("stock", 0) > 0) "✓ Waa diyaar" else "Waa dhammaatay",
                                            fontSize = 11.sp, color = P.muted)
                                        Spacer(Modifier.height(6.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(money(p.optDouble("price", 0.0)), fontSize = 18.sp,
                                                fontWeight = FontWeight.ExtraBold, color = primary,
                                                modifier = Modifier.weight(1f))
                                            Box(Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)).background(primary)
                                                .clickable { change(p, 1) }, contentAlignment = Alignment.Center) {
                                                Icon(Icons.Outlined.Add, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            if (view != "cart") Box(
                Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp)
                    .size(58.dp).clip(CircleShape).background(primary).clickable { onSupport() },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Outlined.HeadsetMic, null, tint = Color.White, modifier = Modifier.size(27.dp)) }
        }
        FeatureBottomNav(primary,
            when (view) { "cart" -> 2; "orders", "success" -> 3; else -> 0 },
            listOf("Dukaan", "Raadi", "Dambiil", "Dalabyadayda")) { i ->
            view = when (i) { 2 -> "cart"; 3 -> "orders"; else -> "home" }
        }
    }
}

private fun evcDialCode(provider: String, phone: String, amount: Double): String? {
    if (!Regex("evc\\s*\\+?|evc\\s*plus|hormuud", RegexOption.IGNORE_CASE).containsMatchIn(provider)) return null
    var digits = phone.replace(Regex("[\\s()+-]"), "")
    if (digits.matches(Regex("252(61|77)\\d{7}"))) digits = digits.drop(3)
    if (digits.matches(Regex("0(61|77)\\d{7}"))) digits = digits.drop(1)
    if (!digits.matches(Regex("(61|77)\\d{7}")) || amount <= 0) return null
    val dollars = String.format(Locale.US, "%.2f", amount).trimEnd('0').trimEnd('.')
    return "*712*$digits*$dollars#"
}

@Composable
private fun ShopCart(primary: Color, items: List<JSONObject>, cart: Map<String, Int>, total: Double,
                     methods: List<JSONObject>, busy: Boolean, message: String,
                     onQuantity: (JSONObject, Int) -> Unit, onClear: () -> Unit,
                     onPlace: (String, String, String, String) -> Unit) {
    var fulfillment by remember { mutableStateOf("delivery") }
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var methodKey by remember { mutableStateOf("") }
    var methodOpen by remember { mutableStateOf(false) }
    var payerOpen by remember { mutableStateOf(false) }
    var payer by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val selected = methods.firstOrNull { it.optString("id") == methodKey }
    val count = cart.values.sum()
    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Dambiisha ($count alaab)", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = P.ink)
                    Text("Hubi alaabta ka hor intaadan bixin.", color = P.muted, fontSize = 13.sp)
                }
                if (items.isNotEmpty()) Row(Modifier.clickable { onClear() },
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.DeleteOutline, null, tint = P.muted, modifier = Modifier.size(18.dp))
                    Text("Nadiifi", color = P.muted, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(P.tint).padding(5.dp)) {
                listOf("delivery" to "Delivery", "pickup" to "Pickup").forEach { (key, label) ->
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                        .background(if (fulfillment == key) P.card else Color.Transparent)
                        .clickable { fulfillment = key }.padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center) {
                        Text(label, fontWeight = FontWeight.Bold,
                            color = if (fulfillment == key) primary else P.muted)
                    }
                }
            }
        }
        if (items.isEmpty()) item { Text("Dambiisha waa madhan tahay.", color = P.muted) }
        items(items, key = { it.optString("id") }) { p ->
            FeatureCard {
                Row {
                    StorefrontImage(p.str("image_url"), Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)),
                        emptyIcon = Icons.Outlined.ShoppingBag, crop = true, decodeWidthDp = 160)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Alaabta dukaanka", color = primary, fontSize = 12.sp)
                        Text(p.str("name"), fontWeight = FontWeight.Bold, color = P.ink)
                        Text(money(p.optDouble("price", 0.0)), fontWeight = FontWeight.Bold, color = P.ink)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(CircleShape).border(1.dp, P.border, CircleShape)
                        .clickable { onQuantity(p, -1) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Remove, null, tint = P.muted, modifier = Modifier.size(18.dp))
                    }
                    Text("${cart[p.optString("id")] ?: 0}", Modifier.width(40.dp),
                        textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, color = P.ink)
                    Box(Modifier.size(36.dp).clip(CircleShape).background(primary)
                        .clickable { onQuantity(p, 1) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        if (items.isNotEmpty()) {
            item {
                Text("DELIVERY DETAILS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = P.muted)
                Spacer(Modifier.height(8.dp))
                FeatureCard {
                    Text("📍 Goobta alaabta lagu keenayo", fontWeight = FontWeight.Bold, color = P.ink)
                    Spacer(Modifier.height(12.dp))
                    FeatureField("Magaca", name, "Magaca macaamilka") { name = it }
                    if (fulfillment == "delivery")
                        FeatureField("Cinwaanka", address, "Xaafadda, jidka iyo faahfaahin") { address = it }
                }
                Spacer(Modifier.height(14.dp))
                Text("BILL DETAILS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = P.muted)
                Spacer(Modifier.height(8.dp))
                FeatureCard {
                    Row { Text("Item total", color = P.muted, modifier = Modifier.weight(1f))
                        Text(money(total), fontWeight = FontWeight.Bold, color = P.ink) }
                    Spacer(Modifier.height(8.dp))
                    Row { Text("Delivery fee", color = P.muted, modifier = Modifier.weight(1f))
                        Text("Waxaa la xaqiijinayaa", color = P.ink, fontSize = 13.sp) }
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(P.border))
                    Spacer(Modifier.height(10.dp))
                    Row { Text("To pay (alaabta)", fontWeight = FontWeight.Bold, color = P.ink, modifier = Modifier.weight(1f))
                        Text(money(total), fontWeight = FontWeight.ExtraBold, color = primary, fontSize = 18.sp) }
                    Text("Khidmad gaarsiin oo aan la xaqiijin kuma jirto wadartan.", color = P.muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(14.dp))
                FeatureCard {
                    Row(Modifier.clickable { methodOpen = true }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CreditCard, null, tint = primary, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(selected?.str("provider") ?: "Select payment method",
                                fontWeight = FontWeight.Bold, color = P.ink)
                            Text("Dooro shirkadda lacag-bixinta", color = P.muted, fontSize = 12.sp)
                        }
                        Text("›", color = P.muted, fontSize = 22.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("PIN-ka lacag-bixinta waligaa ha ku qorin app-kan. Dialer-ka ayaa ku weydiinaya.",
                    color = P.muted, fontSize = 12.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth())
                if (error.isNotBlank() || message.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error.ifBlank { message }, color = Color(0xFFC62828), fontSize = 13.sp)
                }
                Spacer(Modifier.height(14.dp))
                FeatureButton(primary, if (selected == null) "Select payment method →" else "Bixi Hadda →", !busy) {
                    error = when {
                        selected == null -> { methodOpen = true; "" }
                        name.trim().length !in 1..100 -> "Geli magaca qofka dalbanaya."
                        fulfillment == "delivery" && address.trim().length < 5 ->
                            "Geli cinwaan sax ah oo alaabta lagu keenayo."
                        else -> { payerOpen = true; "" }
                    }
                }
            }
        }
    }
    if (methodOpen) Dialog({ methodOpen = false }) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(P.card).padding(18.dp)) {
            Text("Select payment method", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = P.ink)
            Spacer(Modifier.height(12.dp))
            if (methods.isEmpty()) Text("Hab lacag-bixin lama heli karo.", color = P.muted)
            methods.forEach { m ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .border(1.dp, if (methodKey == m.optString("id")) primary else P.border, RoundedCornerShape(12.dp))
                    .clickable { methodKey = m.optString("id"); methodOpen = false }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (m.str("logo_url").isNotBlank())
                        StorefrontImage(m.str("logo_url"), Modifier.size(40.dp), stripBackground = true)
                    else Icon(Icons.Outlined.CreditCard, null, tint = primary, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(paymentDisplayName(m.str("provider")), fontWeight = FontWeight.Bold, color = P.ink)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
    if (payerOpen && selected != null) Dialog({ payerOpen = false }) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(P.card).padding(20.dp)) {
            Row {
                Text("Geli lambarkaaga ${selected.str("provider")}", fontWeight = FontWeight.Bold,
                    fontSize = 17.sp, color = P.ink, modifier = Modifier.weight(1f))
                Icon(Icons.Outlined.Close, null, tint = P.muted,
                    modifier = Modifier.size(20.dp).clickable { payerOpen = false })
            }
            Text("Geli lambarkaaga si loo diiwaangeliyo dalabka.", color = P.muted, fontSize = 13.sp)
            Spacer(Modifier.height(14.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(P.tint).padding(14.dp)) {
                Row { Text("Shirkadda", color = P.ink, modifier = Modifier.weight(1f))
                    Text(paymentDisplayName(selected.str("provider")), fontWeight = FontWeight.Bold, color = P.ink) }
                Spacer(Modifier.height(8.dp))
                Row { Text("Wadarta", color = P.ink, modifier = Modifier.weight(1f))
                    Text(money(total), fontWeight = FontWeight.Bold, color = P.ink) }
            }
            Spacer(Modifier.height(14.dp))
            FeatureField("${selected.str("provider")} number", payer,
                "61xxxxxxx ama 77xxxxxxx", KeyboardType.Phone) {
                payer = it.filter { c -> c.isDigit() }.take(12)
            }
            val digits = payer.removePrefix("252").let { if (it.length == 10 && it.startsWith("0")) it.drop(1) else it }
            FeatureButton(primary, "Confirm — Fur dialer-ka →", !busy && digits.length == 9) {
                payerOpen = false
                onPlace(selected.optString("id"), name.trim(), digits,
                    if (fulfillment == "delivery") address.trim() else "Pickup")
            }
        }
    }
}

// ---------- SIM Cards (website SimCards + Registration + Confirm design) ----------
@Composable
internal fun SimScreen(tenant: JSONObject, primary: Color, waafiEnabled: Boolean,
                       whatsapp: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val tenantId = tenant.optString("id")
    var sims by remember { mutableStateOf(cachedFeature(context, "sims-$tenantId")?.let { runCatching { org.json.JSONArray(it).rows() }.getOrNull() } ?: emptyList()) }
    var loading by remember { mutableStateOf(sims.isEmpty()) }
    var selectedProvider by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var purchase by remember { mutableStateOf<JSONObject?>(null) } // id,type,number,provider,price
    var step by remember { mutableIntStateOf(0) } // 0 catalog, 1 registration, 2 confirm
    BackHandler { if (step > 0) step-- else onClose() }
    LaunchedEffect(tenantId) {
        runCatching {
            val text = withContext(Dispatchers.IO) {
                FeatureApi(context, tenantId).rows(
                    "sim_cards_catalog?select=id,sim_type,number,features,popular,providers,sort_order,sold_at" +
                        "&tenant_id=eq.$tenantId&is_active=eq.true&order=sort_order.asc")
            }
            saveFeature(context, "sims-$tenantId", text.toString())
            sims = text.rows()
        }
        loading = false
    }
    Column(Modifier.fillMaxSize().background(P.bg)) {
        when (step) {
            1 -> SimRegistration(primary, purchase!!, onBack = { step = 0 }) { form ->
                purchase = JSONObject(purchase.toString()).put("form", form); step = 2
            }
            2 -> SimConfirm(tenant, primary, purchase!!, waafiEnabled, whatsapp,
                onBack = { step = 1 }, onDone = onClose)
            else -> {
                Row(Modifier.fillMaxWidth().background(P.card).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.ArrowBack, null, tint = primary,
                        modifier = Modifier.size(22.dp).clickable { onClose() })
                    Text("Dooro SIM Card", color = primary, fontWeight = FontWeight.Bold,
                        fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.Search, null, tint = primary, modifier = Modifier.size(22.dp))
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(P.border))
                LazyColumn(contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(primary).padding(20.dp)) {
                            Text("Dooro Nambarkaaga VIP-ga", color = Color.White,
                                fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                            Spacer(Modifier.height(6.dp))
                            Text("Iibso Sim kaar fudud oo VIP ah watana GB internet",
                                color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("AVAILABLE SIM CARDS", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                color = P.muted, modifier = Modifier.weight(1f))
                            if (!loading) Text("${sims.size} Found", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                color = primary, modifier = Modifier.clip(RoundedCornerShape(999.dp))
                                    .background(primary.copy(alpha = 0.10f))
                                    .padding(horizontal = 12.dp, vertical = 5.dp))
                        }
                    }
                    if (loading) items(3) {
                        Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(16.dp)).background(P.tint))
                    } else if (sims.isEmpty()) item {
                        FeatureCard {
                            Text("Wax SIM card ah oo diyaar ah hadda ma jiraan.", color = P.muted,
                                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        }
                    }
                    items(sims, key = { it.optString("id") }) { sim ->
                        val options = sim.optJSONArray("providers").rows()
                        val idx = selectedProvider[sim.optString("id")] ?: 0
                        val sold = !sim.isNull("sold_at") && sim.str("sold_at").isNotBlank()
                        val type = sim.str("sim_type").ifBlank { "STANDARD" }
                        FeatureCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(P.tint),
                                    contentAlignment = Alignment.Center) {
                                    Icon(if (type == "VIP") Icons.Outlined.Star else Icons.Outlined.CreditCard,
                                        null, tint = primary, modifier = Modifier.size(24.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(options.getOrNull(idx)?.let { it.str("provider").ifBlank { it.str("name") } }
                                        ?: "", color = P.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(sim.str("number"), fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp, color = if (sold) P.muted else P.ink)
                                    if (sim.str("features").isNotBlank())
                                        Text(sim.str("features"), color = P.muted, fontSize = 11.sp)
                                }
                                // GOLD/VIP label beside the price, never above the number.
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(options.getOrNull(idx)?.let { simPriceLabel(it) } ?: "",
                                        color = primary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                    Spacer(Modifier.height(5.dp))
                                    Text(if (sold) "✓ WAA LA IIBSADAY" else type,
                                        fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                        color = when {
                                            sold -> Color(0xFF00965E)
                                            type == "VIP" -> Color.White
                                            type.contains("GOLD") -> Color(0xFF9A6B00)
                                            else -> P.muted
                                        },
                                        modifier = Modifier.clip(RoundedCornerShape(999.dp))
                                            .background(when {
                                                sold -> Color(0xFFD9F2E3)
                                                type == "VIP" -> primary
                                                type.contains("GOLD") -> Color(0xFFFFF3CD)
                                                else -> P.tint
                                            }).padding(horizontal = 9.dp, vertical = 3.dp))
                                }
                            }
                            if (options.size > 1 || options.any { simPriceValue(it) <= 0 }) {
                                Spacer(Modifier.height(12.dp))
                                Box(Modifier.fillMaxWidth().height(1.dp).background(P.border))
                                Spacer(Modifier.height(10.dp))
                                Text("SIM CARDS KA DIYAARKA AH", fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold, color = P.muted)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    options.forEachIndexed { i, opt ->
                                        val free = simPriceValue(opt) <= 0
                                        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                            .border(if (i == idx) 2.dp else 1.dp,
                                                if (i == idx) primary else P.border, RoundedCornerShape(12.dp))
                                            .clickable { selectedProvider =
                                                selectedProvider + (sim.optString("id") to i) }
                                            .padding(vertical = 9.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(opt.str("provider").ifBlank { opt.str("name") },
                                                fontSize = 11.sp, fontWeight = FontWeight.Bold, color = P.ink)
                                            Text(simPriceLabel(opt), fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (free) Color(0xFF00965E) else primary)
                                            if (free) Text("FREE", fontSize = 8.sp, fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                modifier = Modifier.clip(RoundedCornerShape(999.dp))
                                                    .background(Color(0xFF22C55E))
                                                    .padding(horizontal = 6.dp, vertical = 1.dp))
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Button({
                                val opt = options.getOrNull(idx) ?: options.firstOrNull()
                                if (opt != null && !sold) {
                                    purchase = JSONObject()
                                        .put("id", sim.optString("id")).put("type", type)
                                        .put("number", sim.str("number"))
                                        .put("provider", opt.str("provider").ifBlank { opt.str("name") })
                                        .put("price", simPriceValue(opt))
                                    step = 1
                                }
                            }, Modifier.fillMaxWidth().height(48.dp), enabled = !sold && options.isNotEmpty(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primary)) {
                                Text(if (sold) "La iibiyay" else "Iibso",
                                    fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun simPriceValue(opt: JSONObject): Double {
    val raw = opt.opt("price")
    return when (raw) {
        is Number -> raw.toDouble()
        is String -> raw.replace(Regex("[^0-9.]"), "").toDoubleOrNull() ?: 0.0
        else -> 0.0
    }
}
private fun simPriceLabel(opt: JSONObject): String {
    val v = simPriceValue(opt)
    return if (v > 0) if (v % 1.0 == 0.0) "$${v.toInt()}" else money(v) else "Free"
}

@Composable
private fun SimRegistration(primary: Color, sim: JSONObject, onBack: () -> Unit,
                            onSubmit: (JSONObject) -> Unit) {
    var c1 by remember { mutableStateOf("") }; var c2 by remember { mutableStateOf("") }
    var c3 by remember { mutableStateOf("") }; var m1 by remember { mutableStateOf("") }
    var m2 by remember { mutableStateOf("") }; var m3 by remember { mutableStateOf("") }
    var guarantor by remember { mutableStateOf("") }; var dob by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().background(P.card).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.ArrowBack, null, tint = primary,
            modifier = Modifier.size(22.dp).clickable { onBack() })
        Spacer(Modifier.width(14.dp))
        Text("Diiwaangelinta Macmiilka", color = primary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(P.border))
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(primary).padding(20.dp)) {
                Text("Ku soo dhawaaw", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(6.dp))
                Text("Fadlan buuxi macluumaadka hoose si aad u hesho SIM card-kaaga.",
                    color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
            }
            Spacer(Modifier.height(12.dp))
            FeatureCard {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text("SIM LA DOORTAY", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = P.muted)
                        Text(sim.str("number"), fontWeight = FontWeight.Bold, color = P.ink, fontSize = 16.sp)
                        Text("${sim.str("provider")} · ${sim.str("type")}", color = P.muted, fontSize = 12.sp)
                    }
                    Text(if (sim.optDouble("price", 0.0) > 0) "$${sim.optDouble("price").toInt()}" else "Free",
                        color = primary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
            }
        }
        item {
            FeatureCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Person, null, tint = primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Magaca Macaamilka (3 qaybood)", fontWeight = FontWeight.Bold, color = P.ink)
                }
                Spacer(Modifier.height(14.dp))
                FeatureField("Magaca Koowaad", c1, "Tusaale: Axmed") { c1 = it }
                FeatureField("Magaca Aabbaha", c2, "Tusaale: Cali") { c2 = it }
                FeatureField("Magaca Awoowga", c3, "Tusaale: Warsame") { c3 = it }
            }
        }
        item {
            FeatureCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Person, null, tint = primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Magaca Hooyada (3 qaybood)", fontWeight = FontWeight.Bold, color = P.ink)
                }
                Spacer(Modifier.height(14.dp))
                FeatureField("Magaca Koowaad", m1, "Hooyo") { m1 = it }
                FeatureField("Magaca Aabbaha", m2, "Aabbe") { m2 = it }
                FeatureField("Magaca Awoowga", m3, "Awoowe") { m3 = it }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.VerifiedUser, null, tint = primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Macluumaadka Damiinka", fontWeight = FontWeight.Bold, color = P.ink)
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .border(1.dp, P.border, RoundedCornerShape(16.dp)).padding(16.dp)) {
                FeatureField("Lambarka Damiinka", guarantor, "252...", KeyboardType.Phone) {
                    guarantor = it.filter { c -> c.isDigit() }.take(12)
                }
                Text("Hubi in lambarku yahay mid shaqaynaya.", color = P.muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(14.dp))
            FeatureCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Schedule, null, tint = primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Taariikhda Dhalashada", fontWeight = FontWeight.Bold, color = P.ink)
                }
                Spacer(Modifier.height(14.dp))
                FeatureField("Gali Taariikhdaa dhalatay", dob, "YYYY-MM-DD") { dob = it.take(10) }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFE8F7EE)).padding(16.dp)) {
                Icon(Icons.Outlined.VerifiedUser, null, tint = Color(0xFF00965E), modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Xaqiijinta Aqoonsiga", fontWeight = FontWeight.Bold, color = P.ink)
                    Text("Macluumaadkaaga waxaa loo xafidi doonaa si ammaan ah.",
                        color = P.muted, fontSize = 13.sp)
                }
            }
            if (error.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(error, color = Color(0xFFC62828), fontSize = 13.sp)
            }
            Spacer(Modifier.height(16.dp))
            FeatureButton(primary, "Dhammaystir Dalabka  ›") {
                val g = guarantor.removePrefix("252")
                error = when {
                    listOf(c1, c2, c3, m1, m2, m3).any { it.isBlank() } -> "Fadlan buuxi magacyada oo dhan."
                    g.length != 9 -> "Lambarka damiinku waa inuu ahaadaa 9 lambar."
                    dob.isNotBlank() && !dob.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) ->
                        "Taariikhda dhalashada qaabkeedu waa YYYY-MM-DD."
                    else -> ""
                }
                if (error.isBlank()) onSubmit(JSONObject()
                    .put("customer", "$c1 $c2 $c3").put("mother", "$m1 $m2 $m3")
                    .put("guarantor", g).put("dob", dob))
            }
        }
    }
}

@Composable
private fun SimConfirm(tenant: JSONObject, primary: Color, sim: JSONObject, waafiEnabled: Boolean,
                       whatsapp: String, onBack: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val tenantId = tenant.optString("id")
    val form = sim.optJSONObject("form") ?: JSONObject()
    val price = sim.optDouble("price", 0.0)
    val isFree = price <= 0
    var providers by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var payProvider by remember { mutableStateOf("") }
    var payOpen by remember { mutableStateOf(false) }
    var success by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(tenantId) {
        runCatching {
            providers = withContext(Dispatchers.IO) {
                FeatureApi(context, tenantId).rows(
                    "payment_providers_config?select=id,provider_name,provider_logo,prefix_code,display_order," +
                        "is_active,enabled_for_sim_cards,payment_number,ussd_code_template" +
                        "&tenant_id=eq.$tenantId&is_active=eq.true&enabled_for_sim_cards=eq.true&order=display_order.asc").rows()
            }
            if (providers.isNotEmpty()) payProvider = providers.first().str("provider_name")
        }
    }
    fun prefixes(p: JSONObject): List<String> =
        paymentSenderPrefixes(JSONObject().put("provider_name", p.str("provider_name"))
            .put("prefix_code", p.str("prefix_code")))
    fun submit(payNumber: String) {
        busy = true; error = ""
        scope.launch {
            try {
                val api = FeatureApi(context, tenantId)
                val orderId = UUID.randomUUID().toString()
                withContext(Dispatchers.IO) {
                    api.insert("sim_card_orders", JSONObject()
                        .put("id", orderId).put("tenant_id", tenantId)
                        .put("full_name", form.str("customer")).put("mother_name", form.str("mother"))
                        .put("guarantor_phone", form.str("guarantor"))
                        .put("date_of_birth", form.str("dob").ifBlank { JSONObject.NULL })
                        .put("sim_provider", sim.str("provider")).put("sim_number", sim.str("number"))
                        .put("sim_type", sim.str("type")).put("price", price)
                        .put("payment_provider", if (isFree) JSONObject.NULL else payProvider)
                        .put("payment_phone", if (isFree) JSONObject.NULL else payNumber)
                        .put("payment_status", "pending").put("order_status", "new"))
                }
                if (!isFree && waafiEnabled) {
                    val res = withContext(Dispatchers.IO) {
                        api.invoke("waafipay-simcard-payment", JSONObject()
                            .put("orderId", orderId).put("tenantId", tenantId)
                            .put("amount", price).put("paymentPhone", payNumber)
                            .put("paymentProvider", payProvider))
                    }
                    if (!res.optBoolean("success")) {
                        error = res.str("error").ifBlank { "Lacag bixintu way fashilantay" } +
                            ". Fadlan hubi hadhaagaaga & lambarka, kadibna isku day mar kale."
                        busy = false; return@launch
                    }
                }
                payOpen = false; success = true
            } catch (e: Exception) {
                error = "Dalabka lama kaydin. Fadlan hubi xogta ama la xiriir maamulka."
            }
            busy = false
        }
    }
    Row(Modifier.fillMaxWidth().background(P.card).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.ArrowBack, null, tint = primary,
            modifier = Modifier.size(22.dp).clickable { onBack() })
        Spacer(Modifier.width(14.dp))
        Text("Xaqiijinta Dalabka", color = primary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(P.border))
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                listOf("Doorashada", "Xogta", "Xaqiijinta").forEachIndexed { i, label ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(primary),
                            contentAlignment = Alignment.Center) {
                            if (i < 2) Icon(Icons.Outlined.CheckCircle, null, tint = Color.White, modifier = Modifier.size(20.dp))
                            else Text("3", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Text(label, fontSize = 12.sp,
                            color = if (i == 2) primary else P.muted,
                            fontWeight = if (i == 2) FontWeight.Bold else FontWeight.Normal)
                    }
                    if (i < 2) Box(Modifier.weight(1f).height(2.dp).background(primary.copy(alpha = 0.5f)))
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Hubi Xogtaada", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = P.ink)
            Text("Fadlan iska hubi in xogta hoos ku qoran ay sax tahay ka hor inta aadan gudbin dalabkaaga.",
                color = P.muted, fontSize = 14.sp)
        }
        item {
            FeatureCard {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text("LAMBARKA LA DOORTAY", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = P.muted)
                        Text(sim.str("number"), color = primary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(sim.str("type"), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                color = Color(0xFF00734D),
                                modifier = Modifier.clip(RoundedCornerShape(999.dp))
                                    .background(Color(0xFFD9F2E3)).padding(horizontal = 9.dp, vertical = 3.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (isFree) "Free" else "$${price.toInt()}",
                                fontWeight = FontWeight.Bold, color = P.ink)
                        }
                    }
                    Icon(Icons.Outlined.Edit, null, tint = primary,
                        modifier = Modifier.size(18.dp).clickable { onBack() })
                }
            }
        }
        item {
            FeatureCard {
                Text("Xogta Macaamilka", fontWeight = FontWeight.Bold, color = P.ink)
                Spacer(Modifier.height(10.dp))
                Text("Magaca Macaamilka", color = P.muted, fontSize = 12.sp)
                Text(form.str("customer"), fontWeight = FontWeight.Bold, color = P.ink)
                Spacer(Modifier.height(8.dp))
                Text("Magaca Hooyada", color = P.muted, fontSize = 12.sp)
                Text(form.str("mother"), fontWeight = FontWeight.Bold, color = P.ink)
            }
        }
        item {
            FeatureCard {
                Text("Lambarka Damiinka", fontWeight = FontWeight.Bold, color = P.ink)
                Spacer(Modifier.height(8.dp))
                Text(form.str("guarantor"), fontWeight = FontWeight.Bold, color = P.ink)
            }
        }
        if (form.str("dob").isNotBlank()) item {
            FeatureCard {
                Text("Taariikhda Dhalashada", fontWeight = FontWeight.Bold, color = P.ink)
                Spacer(Modifier.height(8.dp))
                Text(form.str("dob"), fontWeight = FontWeight.Bold, color = P.ink)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(primary.copy(alpha = 0.06f)).padding(14.dp)) {
                Text("ℹ", color = primary)
                Spacer(Modifier.width(8.dp))
                Text("Markaad xaqiijiso dalabka, waxaad heli doontaa SMS xaqiijin ah. " +
                    "Fadlan hubi in taleefankaagu uu shidan yahay.", fontSize = 13.sp, color = P.ink)
            }
            if (error.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(error, color = Color(0xFFC62828), fontSize = 13.sp)
            }
            Spacer(Modifier.height(16.dp))
            FeatureButton(primary, "Xaqiiji oo Gudbi  ➤", !busy) {
                if (isFree) submit("") else payOpen = true
            }
            Spacer(Modifier.height(8.dp))
            Text("Markaad rixdo \"Xaqiiji\", waxaad ogolaatay Shuruudaha Adeegga.",
                color = P.muted, fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth())
        }
    }
    if (payOpen) {
        var payNumber by remember { mutableStateOf("") }
        var prefixError by remember { mutableStateOf("") }
        val selected = providers.firstOrNull { it.str("provider_name") == payProvider }
        val activePrefixes = selected?.let { prefixes(it) } ?: emptyList()
        Dialog({ payOpen = false }) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(P.card).padding(18.dp)) {
                Text("DOORO ADEEGGA", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = P.muted)
                Spacer(Modifier.height(12.dp))
                if (providers.isEmpty()) Text("Hab lacag-bixin lama heli karo. Fadlan la xiriir maamulka.", color = P.muted)
                providers.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { p ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                .border(if (payProvider == p.str("provider_name")) 2.dp else 1.dp,
                                    if (payProvider == p.str("provider_name")) primary else P.border,
                                    RoundedCornerShape(12.dp))
                                .clickable { payProvider = p.str("provider_name"); payNumber = "" }
                                .padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                if (paymentLogoUrl(p).isNotBlank())
                                    StorefrontImage(paymentLogoUrl(p), Modifier.size(44.dp), stripBackground = false, emptyIcon = Icons.Outlined.Smartphone, showEmptyIconOnFailure = true)
                                Text(paymentDisplayName(p.str("provider_name")), fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold, color = P.ink, maxLines = 1)
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(primary.copy(alpha = 0.06f)).padding(12.dp)) {
                    Row { Text("Wadarta", color = P.ink, modifier = Modifier.weight(1f))
                        Text(money(price), fontWeight = FontWeight.Bold, color = P.ink) }
                }
                Spacer(Modifier.height(14.dp))
                FeatureField("Lambarka lacagta laga jarayo", payNumber,
                    (activePrefixes.firstOrNull() ?: "61") + "xxxxxxx", KeyboardType.Phone) { raw ->
                    val digits = raw.filter { it.isDigit() }.take(9)
                    if (digits.isEmpty() || activePrefixes.isEmpty() ||
                        activePrefixes.any { digits.startsWith(it.take(minOf(it.length, digits.length))) }) {
                        payNumber = digits; prefixError = ""
                    } else prefixError = "Lambarkani kuma habboona $payProvider. " +
                        "Waa inuu ku bilowdaa: ${activePrefixes.joinToString(" ama ")}"
                }
                if (activePrefixes.isNotEmpty())
                    Text("Prefix: ${activePrefixes.joinToString(" / ")}", color = P.muted, fontSize = 12.sp)
                if (prefixError.isNotBlank())
                    Text(prefixError, color = Color(0xFFC62828), fontSize = 12.sp)
                if (error.isNotBlank())
                    Text(error, color = Color(0xFFC62828), fontSize = 12.sp)
                Spacer(Modifier.height(14.dp))
                FeatureButton(primary, if (waafiEnabled) "Bixi Hadda" else "Xaqiiji Dalabka",
                    !busy && payNumber.length == 9) { submit(payNumber) }
            }
        }
    }
    if (success) Dialog({}) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(P.card).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(Color(0xFFD9F2E3)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.CheckCircle, null, tint = Color(0xFF00965E), modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text("Dalabka waa la diiwaangeliyay", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = P.ink)
            Text("SIM-ka ${sim.str("number")} dalabkiisu waa guulaystay.", color = P.muted,
                fontSize = 13.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            if (!waafiEnabled && !isFree && whatsapp.filter { it.isDigit() }.length >= 9) {
                Button({
                    val digits = whatsapp.filter { it.isDigit() }
                    val full = if (digits.length == 9) "252$digits" else digits
                    runCatching { context.startActivity(android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://wa.me/$full"))) }
                }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF128C4A))) {
                    Text("Nala soo xiriir WhatsApp", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
            }
            FeatureButton(primary, "Dhammaystir") { onDone() }
        }
    }
}
