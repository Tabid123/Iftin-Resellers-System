package com.iftin.tenant

import android.os.Bundle
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val splash = getColor(R.color.tenant_splash_background)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(splash))
        window.statusBarColor = splash
        window.navigationBarColor = splash
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize(), color = Color(splash)) {
                    var catalog by remember { mutableStateOf<JSONObject?>(null) }

                    var activeProvider by rememberSaveable { mutableStateOf<String?>(null) }

                    LaunchedEffect(Unit) {
                        catalog = withContext(Dispatchers.IO) { readCatalog() }
                    }

                    if (catalog == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.tenant_splash_logo), null, Modifier.then(Modifier.size(220.dp)))
                    }
                    val catalogReady = catalog != null
                    LaunchedEffect(catalogReady, activeProvider) {
                        if (!catalogReady) return@LaunchedEffect
                        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                            while (isActive) {
                                val current = catalog ?: break
                                if (!connectedNow(this@MainActivity)) { delay(2000); continue }
                                val updated = withContext(Dispatchers.IO) {
                                    try {
                                        refresh(current, activeProvider)
                                    } catch (_: IOException) {
                                        null
                                    } catch (_: org.json.JSONException) {
                                        null
                                    }
                                }
                                if (updated != null) {
                                    catalog = updated
                                    withContext(Dispatchers.IO) {
                                        getPreferences(MODE_PRIVATE).edit()
                                            .putString("catalog-offline-v1", updated.toString()).apply()
                                    }
                                }
                                delay(15_000)
                            }
                        }
                    }
                    catalog?.let { data ->
                        val tenant = data.getJSONObject("tenant")
                        val barColor = themeColor(tenant.optString("primary_color"), Color(0xFF344252))
                        SideEffect {
                            window.statusBarColor = barColor.toArgb()
                            val whiteNavigation = tenant.optString("slug") == "kaafiye-market"
                                window.navigationBarColor = if (whiteNavigation) Color.White.toArgb() else barColor.toArgb()
                            val darkIcons = barColor.luminance() > .179f
                            WindowCompat.getInsetsController(window, window.decorView).apply {
                                isAppearanceLightStatusBars = darkIcons
                                isAppearanceLightNavigationBars = whiteNavigation || darkIcons
                            }
                        }
                        val tenantId = tenant.getString("id")
                        val session = remember { getSharedPreferences("storefront-phone", MODE_PRIVATE) }
                        var phone by remember(tenantId) { mutableStateOf(session.getString(tenantId, null)) }
                        DisposableEffect(tenantId) {
                            val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
                                if (key == tenantId) {
                                    phone = prefs.getString(tenantId, null)
                                    if (phone == null) activeProvider = null
                                }
                            }
                            session.registerOnSharedPreferenceChangeListener(listener)
                            onDispose { session.unregisterOnSharedPreferenceChangeListener(listener) }
                        }
                        val signedInPhone = phone
                        if (signedInPhone == null) {
                            val isHargeisa = usesHargeisaMarket(tenant)
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CustomerOrders(tenantId, tenant.getString("name"), tenant.optString("logo_url"), primary = barColor, ayaanLogin = true, kaafiye = isHargeisa,
                                    phoneExample = if (usesHargeisaMarket(tenant)) "65 xxx xxxx" else "61 xxx xxxx",
                                    supportPhone = tenant.optString("support_phone").takeUnless { tenant.isNull("support_phone") }.orEmpty())
                            }
                        } else {
                            Storefront(data, activeProvider, { id -> activeProvider = id }, ::loadNotifications,
                                { workspace -> rpc(apiSettings, workspace, "get_active_payment_providers", JSONObject()) },
                                signedInPhone, ::loadSupportContacts)
                        }
                    }
                }
            }
        }
    }

    private fun readCatalog(): JSONObject? {
        val cached = getPreferences(MODE_PRIVATE).getString("catalog-offline-v1", null)
        val packaged = try {
            assets.open("catalog.json").bufferedReader().use { JSONObject(it.readText()) }
        } catch (_: IOException) {
            null
        }
        val saved = cached?.let {
            try { JSONObject(it) } catch (_: org.json.JSONException) { null }
        } ?: return packaged
        if (!saved.has("featuredPackages")) {
            packaged?.optJSONArray("featuredPackages")?.let { saved.put("featuredPackages", it) }
        }
        packaged?.optJSONObject("tenant")?.optString("delivery_mode")?.let { saved.optJSONObject("tenant")?.put("delivery_mode",it) }
        val market = packaged?.optJSONObject("tenant")?.optString("market").orEmpty()
        if (market.isNotEmpty()) saved.optJSONObject("tenant")?.put("market", market)
        packaged?.optJSONObject("tenant")?.optString("play_package_id")?.let {
            saved.optJSONObject("tenant")?.put("play_package_id", it)
        }
        return saved
    }

    private val apiSettings by lazy {
        assets.open("catalog-api.json").bufferedReader().use { JSONObject(it.readText()) }
    }

    private fun refresh(current: JSONObject, activeProvider: String?): JSONObject? {
        val tenant = current.getJSONObject("tenant")
        val providers = current.getJSONArray("providers")
        val previousPackages = current.getJSONObject("packages")
        val previousCategories = current.optJSONArray("categories").rows()
        val updated = JSONObject(current.toString())
        // Keep the last successful tenant snapshot, including an empty response after deactivation.
        try {
            val payments = rpc(apiSettings, tenant, "get_active_payment_providers", JSONObject())
            val previous = current.optJSONArray("paymentProviders").rows().associateBy { it.optString("id") }
            val snapshot = JSONArray()
            for (method in payments.rows()) {
                val oldLogo = previous[method.getString("id")]?.optString("provider_logo").orEmpty()
                if (oldLogo.startsWith("/offline-assets/")) method.put("provider_logo", oldLogo)
                snapshot.put(method)
            }
            updated.put("paymentProviders",snapshot)
        } catch (_: IOException) { /* Use cached methods until the next refresh. */ }
          catch (_: org.json.JSONException) { /* Never replace the cache with a partial response. */ }

        if (activeProvider == null) {
            val tid = tenant.getString("id")
            val shop = runCatching {
                loadTenantRows(tid, "shop", "tenant_shop_features?select=enabled&tenant_id=eq.$tid&limit=1")
                    .optJSONObject(0)?.optBoolean("enabled") == true
            }.getOrDefault(false)
            updated.put("shopEnabled", shop)
            run {
                val featured = try {
                    rpc(apiSettings, tenant, "get_featured_packages", JSONObject())
                } catch (_: IOException) {
                    null
                } catch (_: org.json.JSONException) {
                    null
                }
                if (featured != null && featured.length() > 0) updated.put("featuredPackages", featured)
            }
            val oldProviders = providers.rows().associateBy { it.getString("id") }
            val fresh = rpc(apiSettings, tenant, "get_active_providers", JSONObject())
            updated.put("providers", JSONArray(fresh.rows().map { provider ->
                val id = provider.getString("id")
                JSONObject().put("id", id)
                    .put("provider_name", provider.optString("provider_name"))
                    .put("provider_logo", oldProviders[id]?.optString("provider_logo") ?: provider.optString("provider_logo"))
                    .put("promotional_text", provider.optString("promotional_text"))
            }))
        } else {
            val input = JSONObject().put("p_provider_id", activeProvider)
            val packageRpc = if (usesHargeisaMarket(tenant)) "get_kaafiye_preview_packages" else "get_public_packages"
            val freshPackages = rpc(apiSettings, tenant, packageRpc, input)
            val sanitized = JSONArray(freshPackages.rows().map { pack ->
                JSONObject().put("id", pack.getString("id"))
                    .put("package_name", pack.optString("package_name"))
                    .put("data_amount", pack.optString("data_amount"))
                    .put("validity_days", pack.optString("validity_days"))
                    .put("original_price_sh", pack.opt("original_price_sh") ?: JSONObject.NULL)
                    .put("selling_price", pack.optDouble("selling_price").takeIf { it.isFinite() } ?: JSONObject.NULL)
                    .put("category_id", pack.optString("category_id"))
                    .put("connection_type_label", pack.optString("connection_type_label"))
            })
            updated.put("packages", JSONObject(previousPackages.toString()).put(activeProvider, sanitized))
            val oldImages = previousCategories.associateBy { it.getString("id") }
            val freshCategories = rpc(apiSettings, tenant, "get_active_categories", input)
            val refreshed = freshCategories.rows().map { category ->
                val oldImage = oldImages[category.getString("id")]?.optString("category_image").orEmpty()
                JSONObject().put("id", category.getString("id"))
                    .put("provider_id", activeProvider)
                    .put("category_name", category.optString("category_name"))
                    .put("category_image", oldImage.takeIf { it.startsWith("/offline-assets/") } ?: category.optString("category_image"))
            }
            updated.put("categories", JSONArray(previousCategories.filter { it.optString("provider_id") != activeProvider } + refreshed))
        }

        if (updated.toString() == current.toString()) return null
        return updated
    }

    private fun loadSupportContacts(tenantId: String): JSONObject =
        loadTenantRows(tenantId, "support-contacts",
            "tenant_fab_contacts?select=support_whatsapp,support_call&tenant_id=eq.$tenantId&limit=1")
            .optJSONObject(0) ?: JSONObject()

    private fun loadNotifications(tenantId: String): JSONArray =
        loadTenantRows(tenantId, "notifications",
            "notifications?select=id,title,message,created_at&tenant_id=eq.$tenantId&is_active=eq.true&order=created_at.desc")

    private fun loadTenantRows(tenantId: String, resource: String, path: String): JSONArray {
        val cache = getPreferences(MODE_PRIVATE)
        val key = "$resource:$tenantId"
        if (!connectedNow(this)) return JSONArray(cache.getString(key,"[]") ?: "[]")
        val endpoint = apiSettings.getString("url").trimEnd('/')
        val connection = URL("$endpoint/rest/v1/$path")
            .openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            val publicKey = apiSettings.getString("publicKey")
            connection.setRequestProperty("apikey", publicKey)
            if (!publicKey.startsWith("sb_publishable_")) {
                connection.setRequestProperty("Authorization", "Bearer $publicKey")
            }
            connection.setRequestProperty("x-tenant-id", tenantId)
            val rows = connection.inputStream.bufferedReader().use { JSONArray(it.readText()) }
            cache.edit().putString(key, rows.toString()).apply()
            return rows
        } catch (error: IOException) {
            if (resource == "shop") throw error
            return JSONArray(cache.getString(key, null) ?: throw error)
        } finally {
            connection.disconnect()
        }
    }

    private fun rpc(settings: JSONObject, tenant: JSONObject, name: String, body: JSONObject): JSONArray = JSONArray(rpcText(settings, tenant, name, body))

    private fun rpcText(settings: JSONObject, tenant: JSONObject, name: String, body: JSONObject): String {
        val endpoint = settings.getString("url").trimEnd('/')
        val connection = URL("$endpoint/rest/v1/rpc/$name").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            connection.setRequestProperty("Content-Type", "application/json")
            val publicKey = settings.getString("publicKey")
            connection.setRequestProperty("apikey", publicKey)
            if (!publicKey.startsWith("sb_publishable_")) {
                connection.setRequestProperty("Authorization", "Bearer $publicKey")
            }
            connection.setRequestProperty("x-tenant-id", tenant.getString("id"))
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

internal fun JSONArray?.rows(): List<JSONObject> =
    if (this == null) emptyList() else List(length()) { getJSONObject(it) }

// Prefer the tenant market; the legacy slug is only a compatibility fallback.
internal fun usesHargeisaMarket(tenant: JSONObject): Boolean {
    val market = tenant.optString("market").trim()
    return if (market.isBlank() || market == "null") tenant.optString("slug") == "kaafiye-market"
    else market.equals("hargeisa", ignoreCase = true)
}
