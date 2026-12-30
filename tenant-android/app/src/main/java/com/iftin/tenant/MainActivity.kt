package com.iftin.tenant

import android.os.Bundle
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onStop() {
        NativeVoicePrompts.stop()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TestTelemetry.onCreate(this)
        if (com.google.firebase.FirebaseApp.getApps(this).isNotEmpty()) {
            ensureTenantPushChannel(this)
            val prefs = getSharedPreferences("tenant-push-permissions", MODE_PRIVATE)
            if (android.os.Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
                !prefs.getBoolean("requested", false)) {
                prefs.edit().putBoolean("requested", true).apply()
                window.decorView.postDelayed({ requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 723) }, 2500)
            }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        AppUi.load(this)
        // Only Android system splash; no in-app splash.
        val splash = android.graphics.Color.WHITE
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(splash))
        window.statusBarColor = splash
        window.navigationBarColor = splash
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize(), color = P.header) {
                    // Parse before first frame: Android splash goes straight to
                    // home/login, no white screen after it. Total launch time
                    // is unchanged (parse previously happened behind white).
                    var catalog by remember { mutableStateOf<JSONObject?>(readCatalog()) }

                    var activeProvider by rememberSaveable { mutableStateOf<String?>(null) }

                    LaunchedEffect(Unit) {
                        while (catalog == null) {
                            delay(1500)
                            catalog = withContext(Dispatchers.IO) { readCatalog() }
                        }
                    }

                    val catalogReady = catalog != null
                    LaunchedEffect(catalogReady) {
                        if (catalogReady) TestTelemetry.onCatalogReady(this@MainActivity, catalog?.optJSONObject("tenant")?.optString("slug") ?: "")
                    }
                    var catalogRevision by remember { mutableIntStateOf(0) }
                    LaunchedEffect(catalogReady) {
                        if (!catalogReady) return@LaunchedEffect
                        delay(150) // flags first, fast
                        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                            coroutineScope {
                                val tenantId = catalog?.getJSONObject("tenant")?.getString("id") ?: return@coroutineScope
                                val realtime = NativeCatalogRealtime(apiSettings, tenantId)
                                var lastRevision: String? = null
                                var force = true
                                var lastFullRefresh = 0L
                                val heart = launch {
                                    while (isActive) { delay(20_000); realtime.heartbeat() }
                                }
                                try {
                                    if (connectedNow(this@MainActivity)) realtime.start()
                                    while (isActive) {
                                        if (!connectedNow(this@MainActivity)) {
                                            force = true
                                            delay(2000)
                                            continue
                                        }
                                        if (force) {
                                            val current = catalog ?: break
                                            val selectedProvider = activeProvider
                                            // SIM/Rewards/Shop flags FIRST (parallel), assign immediately:
                                            // home cards appear early, not after full sequential refresh.
                                            val flagged = withContext(Dispatchers.IO) { refreshFlags(current) }
                                            if (flagged != null) catalog = flagged
                                                                                        // Iftin banner toggle first, on its own: the full
                                            // refresh is many sequential RPCs, so an ON banner
                                            // appeared late and an OFF one could linger from
                                            // cache. Apply this one small RPC as soon as it
                                            // returns; refresh() re-confirms the same value.
                                            val flagJob = launch {
                                                val show = withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        rpcText(apiSettings, current.getJSONObject("tenant"),
                                                            "iftin_banner_is_enabled", JSONObject().put("p_tenant_id", current.getJSONObject("tenant").getString("id"))).trim() == "true"
                                                    }.getOrDefault(false)
                                                }
                                                catalog?.let { catalog = JSONObject(it.toString()).put("showIftinBanner", show) }
                                            }
                                                                                        val next = withContext(Dispatchers.IO) { refresh(flagged ?: current, selectedProvider) }
                                            flagJob.cancel()
                                            lastFullRefresh = android.os.SystemClock.elapsedRealtime()
                                            if (next != null) {
                                                catalog = next
                                                withContext(Dispatchers.IO) {
                                                    getPreferences(MODE_PRIVATE).edit()
                                                        .putString("catalog-offline-v1", next.toString()).apply()
                                                }
                                            }
                                            if (next != null) catalogRevision++ // unchanged: no image re-decode
                                            force = false
                                        }
                                        val event = withTimeoutOrNull(if (realtime.connected) 60_000L else 10_000L) {
                                            realtime.changes.receive()
                                        }
                                        if (event != null) {
                                            delay(300)
                                            while (realtime.changes.tryReceive().isSuccess) {}
                                            force = true
                                        } else {
                                            val revision = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    loadTenantRows(tenantId, "catalog-revision", "native_catalog_revisions?select=revision&tenant_id=eq.$tenantId&limit=1")
                                                        .optJSONObject(0)?.optString("revision")
                                                }.getOrNull()
                                            }
                                            if (revision == null || lastRevision != revision || android.os.SystemClock.elapsedRealtime() - lastFullRefresh >= 300_000L) force = true
                                            lastRevision = revision
                                            if (!realtime.connected) realtime.start()
                                        }
                                    }
                                } finally {
                                    heart.cancel()
                                    realtime.close()
                                }
                            }
                        }
                    }
                    catalog?.let { data ->
                        val tenant = data.getJSONObject("tenant")
                        val barColor = themeColor(tenant.optString("primary_color"), Color(0xFF344252))
                        val darkBars = AppUi.dark
                        val classicBars = usesClassicStorefront(data)
                        LaunchedEffect(classicBars) { AppUi.applyDesign(this@MainActivity, classicBars) }
                        val systemBarColor = if (classicBars) barColor else if (darkBars) Color(0xFF101A15) else Color.White
                        SideEffect {
                            // On Android 15+ the bars are transparent: the root
                            // draws the tenant color behind the system insets.
                            window.statusBarColor = systemBarColor.toArgb()
                            window.navigationBarColor = systemBarColor.toArgb()
                            WindowCompat.getInsetsController(window, window.decorView).apply {
                                val lightIconsBackground = systemBarColor.luminance() > .45f
                                isAppearanceLightStatusBars = lightIconsBackground
                                isAppearanceLightNavigationBars = lightIconsBackground
                            }
                        }
                        val tenantId = tenant.getString("id")
                        // The topic carries public announcements only, never customer order data.
                        LaunchedEffect(tenantId) {
                            if (com.google.firebase.FirebaseApp.getApps(this@MainActivity).isNotEmpty() &&
                                runCatching { java.util.UUID.fromString(tenantId).toString() == tenantId.lowercase(java.util.Locale.ROOT) }.getOrDefault(false)) {
                                com.google.firebase.messaging.FirebaseMessaging.getInstance()
                                    .subscribeToTopic("public_announcements_" + tenantId.lowercase(java.util.Locale.ROOT))
                            }
                        }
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
                        Box(Modifier.fillMaxSize().background(if (classicBars) barColor else P.header)) {
                            Box(Modifier.fillMaxSize().safeDrawingPadding().background(P.header)) {
                        val config = data.optJSONObject("nativeConfig") ?: JSONObject()
                        val installedVersion = remember {
                            val info = packageManager.getPackageInfo(packageName, 0)
                            @Suppress("DEPRECATION")
                            if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
                        }
                        val minimumVersion = config.optLong("min_version_code", 0)
                        val latestVersion = config.optLong("latest_version_code", 0)
                        val maintenance = config.optBoolean("maintenance", false)
                        val tenantStatus = tenant.optString("status", "active").lowercase(java.util.Locale.ROOT)
                        val tenantBlocked = tenantStatus == "suspended" || tenantStatus == "cancelled"
                        val suspensionKind = tenant.optString("suspension_kind").takeUnless { it == "null" }.orEmpty()
                        val suspensionReason = tenant.optString("suspension_reason").takeUnless { it == "null" }.orEmpty()
                        fun openStore() {
                            val link = android.net.Uri.parse("https://play.google.com/store/apps/details?id=" + packageName)
                            runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, link)) }
                        }
                        if (tenantBlocked) {
                            androidx.compose.foundation.layout.Column(
                                Modifier.fillMaxSize().background(Color.White).padding(24.dp),
                                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                androidx.compose.material3.Text(
                                    when (suspensionKind) {
                                        "trial_expired" -> "Tijaabada app-ka way dhammaatay"
                                        "expired" -> "Subscription-ka app-ka wuu dhacay"
                                        else -> "Adeegga app-kan waa la hakiyey"
                                    },
                                    style = MaterialTheme.typography.titleLarge
                                )
                                androidx.compose.material3.Text(
                                    suspensionReason.ifBlank {
                                        when (suspensionKind) {
                                            "trial_expired" -> "Fadlan la xiriir maamulka si adeegga loo hawlgeliyo."
                                            "expired" -> "Fadlan cusboonaysii subscription-ka si adeegga loo hawlgeliyo."
                                            else -> "Fadlan la xiriir maamulka si aad faahfaahin u hesho."
                                        }
                                    }
                                )
                            }
                        } else if (maintenance || (minimumVersion > installedVersion)) {
                            androidx.compose.foundation.layout.Column(
                                Modifier.fillMaxSize().background(Color.White).padding(24.dp),
                                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                androidx.compose.material3.Text(if (maintenance) "Adeegga waa la dayactirayaa" else "Update cusub ayaa loo baahan yahay",
                                    style = MaterialTheme.typography.titleLarge)
                                androidx.compose.material3.Text(if (maintenance) "Fadlan mar kale isku day." else "Fadlan app-ka cusboonaysii.")
                                if (!maintenance) androidx.compose.material3.Button(onClick = ::openStore) { androidx.compose.material3.Text("Update") }
                            }
                        } else if (signedInPhone == null) {
                            val isHargeisa = usesHargeisaMarket(tenant)
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CustomerOrders(tenantId, tenant.getString("name"), tenant.optString("logo_url"), primary = barColor, ayaanLogin = true, kaafiye = isHargeisa,
                                    phoneExample = if (usesHargeisaMarket(tenant)) "65 xxx xxxx" else "61 xxx xxxx",
                                    supportPhone = tenant.optString("support_phone").takeUnless { tenant.isNull("support_phone") }.orEmpty(),
                                    privacyUrl = config.optString("privacy_url").takeUnless { it == "null" }.orEmpty())
                            }
                        } else {
                            Storefront(data, activeProvider, { id -> activeProvider = id }, ::loadNotifications,
                                { workspace -> rpc(apiSettings, workspace, "get_active_payment_providers", JSONObject()) },
                                signedInPhone, { id -> loadSupportContacts(id, tenant) }, catalogRevision)
                        }
                        var dismissedVersion by remember { mutableLongStateOf(0L) }
                        if (!tenantBlocked && !maintenance && minimumVersion <= installedVersion && latestVersion > installedVersion && dismissedVersion != latestVersion) {
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { dismissedVersion = latestVersion },
                                title = { androidx.compose.material3.Text("Update cusub") },
                                text = { androidx.compose.material3.Text("Version cusub ayaa diyaar ah.") },
                                confirmButton = { androidx.compose.material3.TextButton(onClick = { dismissedVersion = latestVersion; openStore() }) { androidx.compose.material3.Text("Update") } },
                                dismissButton = { androidx.compose.material3.TextButton(onClick = { dismissedVersion = latestVersion }) { androidx.compose.material3.Text("Mar dambe") } }
                            )
                        }
                            }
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
        } ?: return packaged?.apply {
            put("bundledBanners", optJSONArray("banners") ?: JSONArray())
            put("bundledCategories", optJSONArray("categories") ?: JSONArray())
        }
        // Keep bundled artwork separately from the live banner list; never restore a deleted live banner.
        packaged?.optJSONArray("banners")?.let { saved.put("bundledBanners", it) }
        // Payment methods are tenant settings, not permanent APK defaults. If the
        // app has never completed a live refresh, do not silently re-enable a
        // payment method that the tenant may have disabled after this APK build.
        if (!saved.optBoolean("paymentProvidersLive", false)) saved.put("paymentProviders", JSONArray())
        // Retain only the packaged asset index, not a stale list of live categories.
        packaged?.optJSONArray("categories")?.let { saved.put("bundledCategories", it) }
        // Upgrade legacy offline caches that predate the price visibility fields.
        // Never overwrite cached visibility from a successful server refresh.
        if (packaged != null && packaged.optJSONObject("tenant")?.optString("id") == saved.optJSONObject("tenant")?.optString("id")) {
            // An upgrade from a pre-classic APK can already have a cached
            // catalog. Seed only the missing design preference from this
            // tenant's new APK; never overwrite a live ON/OFF decision.
            val savedFeatures = saved.optJSONObject("nativeFeatures") ?: JSONObject()
            if (!savedFeatures.has(CLASSIC_STOREFRONT_FLAG)) {
                savedFeatures.put(CLASSIC_STOREFRONT_FLAG, usesClassicStorefront(packaged))
                saved.put("nativeFeatures", savedFeatures)
            }
            val bundledPackages = packaged.optJSONObject("packages")
            val cachedPackages = saved.optJSONObject("packages")
            if (bundledPackages != null && cachedPackages != null) {
                cachedPackages.keys().asSequence().forEach { providerId ->
                    val bundled = bundledPackages.optJSONArray(providerId).rows().associateBy { it.optString("id") }
                    cachedPackages.optJSONArray(providerId).rows().forEach { row ->
                        if (!row.has("hide_cost_price")) {
                            val source = bundled[row.optString("id")]
                            val hidden = source?.opt("hide_cost_price") != false
                            val cost = source?.optDouble("cost_price")?.takeIf { !hidden && it.isFinite() && it >= 0.0 }
                            row.put("hide_cost_price", hidden).put("cost_price", cost ?: JSONObject.NULL)
                        }
                    }
                }
            }
        }
        // Never trust a cached Iftin-banner flag: it may predate the Super
        // Admin switching it OFF. Hidden until this session's RPC confirms ON.
        saved.put("showIftinBanner", false)
        if (!saved.has("banners")) packaged?.optJSONArray("banners")?.let { saved.put("banners", it) }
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

    private fun refreshFlags(current: JSONObject): JSONObject? {
        val tenant = current.getJSONObject("tenant"); val tid = tenant.getString("id")
        val out = JSONObject(current.toString()); var changed = false
        val jobs = listOf<() -> Unit>(
            { runCatching { val v = rpcText(apiSettings, tenant, "rewards_is_enabled", JSONObject()).trim() == "true"
                synchronized(out) { if (out.optBoolean("rewardsEnabled", false) != v) { out.put("rewardsEnabled", v); changed = true } } } },
            { runCatching { val v = rpcText(apiSettings, tenant, "shop_is_enabled", JSONObject()).trim() == "true"
                synchronized(out) { if (out.optBoolean("shopEnabled", false) != v) { out.put("shopEnabled", v); changed = true } } } },
            { runCatching { val sim = loadTenantRows(tid, "sim-feature",
                    "tenant_sim_features?select=enabled,waafipay_enabled,whatsapp_number&tenant_id=eq.$tid&limit=1").optJSONObject(0)
                if (sim != null) synchronized(out) {
                    if (out.optBoolean("simEnabled", false) != sim.optBoolean("enabled", false)) changed = true
                    out.put("simEnabled", sim.optBoolean("enabled", false))
                    out.put("simWaafiEnabled", sim.optBoolean("waafipay_enabled", false))
                    out.put("simWhatsapp", sim.optString("whatsapp_number")) } } }
        ).map { Thread(it) }
        jobs.forEach { it.start() }; jobs.forEach { it.join() }
        return if (changed) out else null
    }

    private fun refresh(current: JSONObject, activeProvider: String?): JSONObject? {
        val tenant = current.getJSONObject("tenant")
        val tid = tenant.getString("id")
        val updated = JSONObject(current.toString())
        fun safely(block: () -> Unit) {
            try { block() } catch (_: IOException) { } catch (_: org.json.JSONException) { }
        }
        safely {
            val fresh = rpc(apiSettings, tenant, "get_tenant_by_slug", JSONObject().put("p_slug", tenant.getString("slug"))).optJSONObject(0)
            if (fresh != null && fresh.optString("id") == tid) {
                val merged = JSONObject(tenant.toString())
                for (key in listOf("name", "logo_url", "primary_color", "accent_color", "support_phone", "status", "plan_id", "trial_ends_at", "current_period_end", "suspension_reason", "suspended_at", "suspension_kind")) {
                    if (fresh.has(key)) merged.put(key, fresh.opt(key))
                }
                updated.put("tenant", merged)
            }
        }
        safely {
            val payments = rpc(apiSettings, tenant, "get_active_payment_providers", JSONObject())
            // Logo may be stored as logo_url/logo/image_url: normalize to
            // provider_logo so every screen reads the database logo.
            payments.rows().forEach { row ->
                val logo = paymentLogoUrl(row)
                if (logo.isNotBlank()) row.put("provider_logo", logo)
            }
            updated.put("paymentProviders", payments)
            updated.put("paymentProvidersLive", true)
        }
        safely {
            val featured = rpc(apiSettings, tenant, "get_featured_packages", JSONObject())
            updated.put("featuredPackages", featured)
        }
        safely {
            val banners = rpc(apiSettings, tenant, "get_tenant_banners", JSONObject())
            updated.put("banners", banners)
        }
        safely {
            val flags = loadTenantRows(tid, "native-feature-flags",
                "tenant_native_app_features?select=feature_key,enabled&tenant_id=eq.$tid")
            updated.put("nativeFeatures", JSONObject().apply {
                // Missing override means modern. Store explicit false so
                // a stale packaged classic preference cannot resurrect it.
                put(CLASSIC_STOREFRONT_FLAG, false)
                flags.rows().forEach { put(it.getString("feature_key"), it.getBoolean("enabled")) }
            })
        }
        safely {
            val config = loadTenantRows(tid, "native-app-config",
                "tenant_native_app_config?select=promotion_text,privacy_url,maintenance,min_version_code,latest_version_code,currency_code,receiver_prefixes&tenant_id=eq.$tid&limit=1")
            updated.put("nativeConfig", config.optJSONObject(0) ?: JSONObject())
        }
        safely {
            val market = if (usesHargeisaMarket(tenant)) "hargeisa" else "muqdisho"
            val profile = loadTenantRows(tid, "native-payment-profile-$market",
                "native_market_payment_profiles?select=currency_code,receiver_routes&market=eq.$market&limit=1").optJSONObject(0)
            if (profile != null) updated.put("nativePaymentProfile", profile)
        }
        // These add-ons are server-controlled. The APK never decides eligibility:
        // Super Admin can enable/disable them without shipping another build.
        updated.put("rewardsEnabled", false)
        updated.put("rewardPackagePoints", JSONObject())
        safely {
            updated.put("rewardsEnabled", rpcText(apiSettings, tenant, "rewards_is_enabled", JSONObject()).trim() == "true")
        }
        if (updated.optBoolean("rewardsEnabled", false)) safely {
            val rewards = loadTenantRows(tid, "reward-package-badges",
                "tenant_reward_packages?select=package_id,points&tenant_id=eq.$tid&points=gt.0")
            updated.put("rewardPackagePoints", JSONObject().apply {
                rewards.rows().forEach { row ->
                    val points = row.optDouble("points")
                    if (points.isFinite() && points > 0) put(row.getString("package_id"), points)
                }
            })
        }
safely {
            val sim = loadTenantRows(tid, "sim-feature",
                "tenant_sim_features?select=enabled,waafipay_enabled,whatsapp_number&tenant_id=eq.$tid&limit=1")
                .optJSONObject(0)
            if (sim != null) {
                updated.put("simEnabled", sim.optBoolean("enabled", false))
                updated.put("simWaafiEnabled", sim.optBoolean("waafipay_enabled", false))
                updated.put("simWhatsapp", sim.optString("whatsapp_number"))
            }
        }
        // Iftin logo banner: Super Admin per-tenant toggle, default ON in DB.
        // Start from false every refresh and only turn true on a confirmed
        // RPC `true`: a cached/previous true must never flash the banner for
        // a tenant whose toggle was switched OFF.
        updated.put("showIftinBanner", false)
        safely {
            updated.put("showIftinBanner", rpcText(apiSettings, tenant, "iftin_banner_is_enabled", JSONObject().put("p_tenant_id", tenant.getString("id"))).trim() == "true")
        }
        updated.put("shopEnabled", false)
        safely {
            updated.put("shopEnabled", rpcText(apiSettings, tenant, "shop_is_enabled", JSONObject()).trim() == "true")
        }
        safely {
            val fresh = rpc(apiSettings, tenant, "get_active_providers", JSONObject())
            updated.put("providers", JSONArray(fresh.rows().map { provider ->
                JSONObject().put("id", provider.getString("id"))
                    .put("provider_name", provider.optString("provider_name"))
                    .put("provider_logo", provider.optString("provider_logo"))
                    .put("promotional_text", provider.optString("promotional_text"))
            }))
        }
        var labels = emptyMap<String, JSONObject>()
        safely {
            labels = rpc(apiSettings, tenant, "get_public_package_labels", JSONObject()).rows().associateBy { it.getString("package_id") }
        }
        val freshProviders = updated.getJSONArray("providers").rows()
        val ids = freshProviders.map { it.getString("id") }.toSet()
        val packages = JSONObject(current.optJSONObject("packages")?.toString() ?: "{}")
        val keys = packages.keys().asSequence().toList()
        keys.filterNot { it in ids }.forEach { packages.remove(it) }
        var categories = current.optJSONArray("categories").rows().filter { it.optString("provider_id") in ids }
        val providerThreads = ids.sortedBy { if (it == activeProvider) 0 else 1 }.map { id -> Thread {
            val input = JSONObject().put("p_provider_id", id)
            safely {
                val packageRpc = if (usesHargeisaMarket(tenant)) "get_kaafiye_preview_packages" else "get_public_packages"
                val fresh = rpc(apiSettings, tenant, packageRpc, input)
                synchronized(packages) { packages.put(id, JSONArray(fresh.rows().filter { pack ->
                    pack.opt("is_discovery_root") != true && (pack.optString("selling_price").toBigDecimalOrNull()?.signum() ?: 0) > 0
                }.map { pack ->
                    // Respect the same visibility flag as the web storefront. A
                    // missing flag (including Hargeisa) must not expose a cost.
                    val hideCost = pack.opt("hide_cost_price") != false
                    val visibleCost = pack.optDouble("cost_price").takeIf { !hideCost && it.isFinite() && it >= 0.0 }
                    JSONObject().put("id", pack.getString("id"))
                        .put("card_left", labels[pack.getString("id")]?.opt("card_left") ?: JSONObject.NULL)
                        .put("card_right", labels[pack.getString("id")]?.opt("card_right") ?: JSONObject.NULL)
                        .put("package_name", pack.optString("package_name"))
                        .put("data_amount", pack.optString("data_amount"))
                        .put("validity_days", pack.optString("validity_days"))
                        .put("original_price_sh", pack.opt("original_price_sh") ?: JSONObject.NULL)
                        .put("selling_price", pack.optDouble("selling_price").takeIf { it.isFinite() } ?: JSONObject.NULL)
                        .put("hide_cost_price", hideCost)
                        .put("cost_price", visibleCost ?: JSONObject.NULL)
                        .put("category_id", pack.optString("category_id"))
                        .put("connection_type_label", pack.optString("connection_type_label"))
                })) }
            }
            safely {
                val fresh = rpc(apiSettings, tenant, "get_active_categories", input)
                synchronized(packages) { categories = categories.filter { it.optString("provider_id") != id } + fresh.rows().map { category ->
                    JSONObject().put("id", category.getString("id"))
                        .put("provider_id", id)
                        .put("category_name", category.optString("category_name"))
                        .put("category_image", category.optString("category_image"))
                } }
            }
        } }
        providerThreads.forEach { it.start() }; providerThreads.forEach { it.join() }
        updated.put("packages", packages)
        updated.put("categories", JSONArray(categories))
        return if (updated.toString() == current.toString()) null else updated
    }

    private fun loadSupportContacts(tenantId: String, tenant: JSONObject): JSONObject {
        require(tenant.getString("id") == tenantId)
        val contacts = try {
            loadTenantRows(tenantId, "support-contacts",
                "tenant_fab_contacts?select=support_whatsapp,support_call&tenant_id=eq.$tenantId&limit=1")
                .optJSONObject(0) ?: JSONObject()
        } catch (_: IOException) { JSONObject() }
        val fresh = if (connectedNow(this)) {
            try {
                rpc(apiSettings, tenant, "get_tenant_by_slug",
                    JSONObject().put("p_slug", tenant.getString("slug"))).optJSONObject(0)
                    ?.takeIf { it.optString("id") == tenantId }
            } catch (_: IOException) { null } catch (_: org.json.JSONException) { null }
        } else null
        val fallback = (fresh ?: tenant).optString("support_phone").takeUnless { it == "null" }.orEmpty()
        return JSONObject(contacts.toString()).put("support_phone", fallback)
    }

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
            if (resource == "shop" || resource == "catalog-revision") throw error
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


// Currency is a presentation of the verified market payment contract, never an exchange-rate conversion.
internal fun nativeUsesShillings(catalog: JSONObject): Boolean {
    val marketUsesShillings = usesHargeisaMarket(catalog.getJSONObject("tenant"))
    val expected = if (marketUsesShillings) "SHS" else "USD"
    val profile = catalog.optJSONObject("nativePaymentProfile")?.optString("currency_code")
    val configured = catalog.optJSONObject("nativeConfig")?.optString("currency_code")
    // Ignore incompatible or stale configuration rather than reinterpret an amount.
    val currency = configured?.takeIf { it == expected && it == profile }
        ?: profile?.takeIf { it == expected } ?: expected
    return currency == "SHS"
}

internal fun nativeReceiverRoutes(catalog: JSONObject): Map<String, String> {
    val hargeisa = usesHargeisaMarket(catalog.getJSONObject("tenant"))
    val defaults = if (hargeisa) mapOf("65" to "Somtel")
        else mapOf("61" to "Hormuud", "77" to "Hormuud", "62" to "Somtel", "68" to "Somnet", "71" to "Amtel", "64" to "Somlink")
    val profile = catalog.optJSONObject("nativePaymentProfile")
    val remote = profile?.takeIf { it.optString("currency_code") == if (hargeisa) "SHS" else "USD" }?.optJSONObject("receiver_routes")
    val routes = remote?.keys()?.asSequence()?.mapNotNull { key ->
        val name = remote.optString(key).trim()
        if (key.matches(Regex("[0-9]{2}")) && name.isNotBlank() && name != "null") key to name else null
    }?.toMap() ?: defaults
    val selected = catalog.optJSONObject("nativeConfig")?.optJSONArray("receiver_prefixes")
    val allowed = selected?.let { arr -> (0 until arr.length()).map { arr.optString(it) }.toSet() }
    return if (allowed == null) routes else routes.filterKeys { it in allowed }
}
