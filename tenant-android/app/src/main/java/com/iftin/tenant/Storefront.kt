package com.iftin.tenant

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.res.AssetManager
import android.util.LruCache
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.HeadsetMic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Storefront(catalog: JSONObject, providerId: String?, selectProvider: (String?) -> Unit, loadNotifications: (String) -> org.json.JSONArray, loadPayments: (JSONObject) -> org.json.JSONArray, signedInPhone: String, loadSupportContacts: (String) -> JSONObject, catalogRevision: Int = 0) {
    val tenant = catalog.getJSONObject("tenant")

    val primary = themeColor(tenant.optString("primary_color"), Color(0xFF344252))
    val headerContent = tenantBarContentColor(primary)
    val name = tenant.getString("name")
    val context = LocalContext.current
    var online by remember { mutableStateOf(connectedNow(context)) }
    LaunchedEffect(context) {
        while (true) {
            online = connectedNow(context)
            delay(1500)
        }
    }
    val tenantId = tenant.getString("id")
    var contacts by remember(tenantId) { mutableStateOf(JSONObject()) }
    LaunchedEffect(tenantId, online, catalogRevision) {
        val refreshed = withContext(Dispatchers.IO) {
            try { loadSupportContacts(tenantId) }
            catch (_: java.io.IOException) { null }
            catch (_: org.json.JSONException) { null }
        }
        if (refreshed != null) contacts = refreshed
    }
    val supportScope = rememberCoroutineScope()
    var supportBusy by remember { mutableStateOf(false) }
    fun supportDigits(data: JSONObject, whatsapp: Boolean): String? {
        val key = if (whatsapp) "support_whatsapp" else "support_call"
        return listOf(data.optString(key), data.optString("support_phone"), tenant.optString("support_phone"))
            .map { it.filter(Char::isDigit).removePrefix("252").removePrefix("0") }
            .firstOrNull { it.length in 7..10 }
    }
    fun launchSupport(digits: String, whatsapp: Boolean) {
        val intent = if (whatsapp) android.content.Intent(android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("https://wa.me/252" + digits))
        else android.content.Intent(android.content.Intent.ACTION_DIAL,
            android.net.Uri.fromParts("tel", "+252" + digits, null))
        if (!openExternal(context, intent)) {
            android.widget.Toast.makeText(context, "Adeegga lama furi karo. +252$digits", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    fun openSupport(whatsapp: Boolean) {
        // Never make a working support button wait for a network request.
        supportDigits(contacts, whatsapp)?.let { launchSupport(it, whatsapp); return }
        if (supportBusy) return
        supportBusy = true
        android.widget.Toast.makeText(context, "Lambarka taageerada waa la soo raadinayaa.", android.widget.Toast.LENGTH_SHORT).show()
        supportScope.launch {
            try {
                val latest = withContext(Dispatchers.IO) {
                    try { loadSupportContacts(tenantId) }
                    catch (_: java.io.IOException) { null }
                    catch (_: org.json.JSONException) { null }
                }
                if (latest != null) contacts = latest
                val digits = supportDigits(contacts, whatsapp)
                if (digits != null) launchSupport(digits, whatsapp)
                else android.widget.Toast.makeText(context, "Lambarka taageerada lama helin.", android.widget.Toast.LENGTH_SHORT).show()
            } finally { supportBusy = false }
        }
    }
    var supportSheet by remember { mutableStateOf(false) }
    var profileSheet by remember { mutableStateOf(false) }
    val flags = catalog.optJSONObject("nativeFeatures")
    val offlineEnabled = flags?.optBoolean("offline_mode", true) ?: true
    val nativeConfig = catalog.optJSONObject("nativeConfig") ?: JSONObject()
    val isHargeisa = usesHargeisaMarket(tenant)
    var shopError by rememberSaveable { mutableStateOf(false) }
    val usesShillings = nativeUsesShillings(catalog)
    val receiverRoutes = remember(catalog) { nativeReceiverRoutes(catalog) }
    fun rewardPoints(pack: JSONObject): Double =
        if (online && catalog.optBoolean("rewardsEnabled", false))
            catalog.optJSONObject("rewardPackagePoints")?.optDouble(pack.optString("id"), 0.0) ?: 0.0
        else 0.0
    val providers = remember(catalog) { catalog.optJSONArray("providers").rows() }
    fun visiblePackages(id: String): List<JSONObject> {
        val activeCategories = catalog.optJSONArray("categories").rows()
            .filter { it.optString("provider_id") == id }.map { it.optString("id") }.toSet()
        return catalog.optJSONObject("packages")?.optJSONArray(id).rows().filter { pack ->
            val category = pack.optString("category_id")
            !pack.optBoolean("is_discovery_root") && (pack.optString("selling_price").toBigDecimalOrNull()?.signum() ?: 0) > 0 &&
                (category.isBlank() || category == "null" || category in activeCategories)
        }
    }
    val featured = remember(catalog) {
        catalog.optJSONArray("featuredPackages").rows().mapNotNull { entry ->
            val id = entry.optString("provider_id")
            if (providers.none { it.optString("id") == id }) return@mapNotNull null
            val pack = visiblePackages(id).firstOrNull { it.optString("id") == entry.optString("package_id") }
                ?: return@mapNotNull null
            JSONObject(entry.toString()).put("selling_price", pack.opt("selling_price") ?: JSONObject.NULL)
                .put("is_discovery_root", pack.optBoolean("is_discovery_root"))
                .put("cost_price", pack.opt("cost_price") ?: JSONObject.NULL)
                .put("hide_cost_price", pack.opt("hide_cost_price") ?: JSONObject.NULL)
                .put("package_name", entry.optString("package_name").ifBlank { pack.optString("package_name") })
                .put("data_amount", entry.optString("data_amount").ifBlank { pack.optString("data_amount") })
                .put("validity_days", entry.optString("validity_days").ifBlank { pack.optString("validity_days") })
        }
    }
    // Saabir: only admin-marked featured packages, maximum 5, no fallback.
    val popular = remember(featured) { featured.take(5) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var offline by rememberSaveable { mutableStateOf(false) }
    var offlineSetup by rememberSaveable(tenantId,signedInPhone) {
        mutableStateOf(context.getSharedPreferences("storefront-phone", android.content.Context.MODE_PRIVATE)
            .getBoolean("$tenantId:offline-onboarding",false))
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // Xirmo design: notification read-state is kept on this device only; the
    // notifications table has no per-customer read flag to write back to.
    val notificationPrefs = remember(tenantId) { context.getSharedPreferences("xirmo-notifications", android.content.Context.MODE_PRIVATE) }
    var notificationRows by remember(tenantId) { mutableStateOf<List<JSONObject>?>(null) }
    var notificationsFailed by remember(tenantId) { mutableStateOf(false) }
    var notificationsAttempt by remember(tenantId) { mutableIntStateOf(0) }
    var seenNotifications by remember(tenantId) {
        mutableStateOf(notificationPrefs.getString("$tenantId:seen", "").orEmpty().split(",").filter { it.isNotBlank() }.toSet())
    }
    LaunchedEffect(tenantId, notificationsAttempt, catalogRevision) {
        notificationsFailed = false
        try {
            notificationRows = withContext(Dispatchers.IO) { loadNotifications(tenantId).rows() }
        } catch (_: java.io.IOException) {
            notificationsFailed = true
        } catch (_: org.json.JSONException) {
            notificationsFailed = true
        }
    }
    fun notificationKey(row: JSONObject): String =
        row.optString("id").ifBlank { row.optString("title") + "|" + row.optString("created_at") }
    fun markNotificationsSeen(keys: Collection<String>) {
        if (keys.isEmpty()) return
        seenNotifications = seenNotifications + keys
        notificationPrefs.edit().putString("$tenantId:seen", seenNotifications.joinToString(",")).apply()
    }
    val unreadNotifications = notificationRows?.count { notificationKey(it) !in seenNotifications } ?: 0
    val settingsPrefs = remember(tenantId) { context.getSharedPreferences("xirmo-settings", android.content.Context.MODE_PRIVATE) }
    var bigText by remember(tenantId) { mutableStateOf(settingsPrefs.getBoolean("$tenantId:big_text", false)) }
    var purchaseId by rememberSaveable { mutableStateOf<String?>(null) }
    var purchaseFromPopular by rememberSaveable { mutableStateOf(false) }
    var offlinePurchaseId by remember { mutableStateOf<String?>(null) }
    val provider = providers.firstOrNull { it.optString("id") == providerId }
    val providerName = provider?.optString("provider_name").orEmpty()
    val brand = providerColor(providerName)
    val categories = remember(catalog, providerId) {
        catalog.optJSONArray("categories").rows().filter { it.optString("provider_id") == providerId }
    }
    val category = categories.firstOrNull { it.optString("id") == categoryId }
    val showPackages = category != null || (provider != null && categories.isEmpty())
    val allProviderPackages = remember(catalog, providerId) { visiblePackages(providerId.orEmpty()) }
    val packages = remember(allProviderPackages, categoryId, category) {
        allProviderPackages.filter { category == null || it.optString("category_id") == categoryId }
    }
    var featuredId by rememberSaveable { mutableStateOf<String?>(null) }
    val featuredPackage = remember(catalog, providerId, featuredId) {
        visiblePackages(providerId.orEmpty())
            .firstOrNull { it.optString("id") == featuredId }
    }
    LaunchedEffect(featuredPackage) {
        if (featuredPackage != null) categoryId = featuredPackage.optString("category_id").takeUnless { it.isBlank() || featuredPackage.isNull("category_id") }
    }
    LaunchedEffect(catalog, providerId, categoryId) {
        if (providerId != null && provider == null) {
            selectProvider(null); categoryId = null; purchaseId = null; offlinePurchaseId = null; featuredId = null; offline = false
        } else if (categoryId != null && category == null) {
            categoryId = null; purchaseId = null; offlinePurchaseId = null; featuredId = null
        }
    }
    val purchase = if (offline) null else allProviderPackages.firstOrNull { it.optString("id") == purchaseId && !it.optBoolean("is_discovery_root") && (it.optString("selling_price").toBigDecimalOrNull()?.signum() ?: 0) > 0 }
    val offlinePurchase = if (offline) allProviderPackages.firstOrNull { it.optString("id") == offlinePurchaseId && !it.optBoolean("is_discovery_root") && (it.optString("selling_price").toBigDecimalOrNull()?.signum() ?: 0) > 0 } else null
    LaunchedEffect(catalog, purchaseId, offlinePurchaseId) {
        if (purchaseId != null && purchase == null) purchaseId = null
        if (offlinePurchaseId != null && offlinePurchase == null) offlinePurchaseId = null
    }
    fun closePurchase() {
        purchaseId = null
        if (purchaseFromPopular) {
            purchaseFromPopular = false
            featuredId = null
            categoryId = null
            selectProvider(null)
        }
    }
    // Xirmo design: a popular package opens the payment page directly.
    fun quickPay(entry: JSONObject) {
        if (!online) return
        val entryProviderId = entry.optString("provider_id")
        val packId = entry.optString("package_id").ifBlank { entry.optString("id") }
        val pack = visiblePackages(entryProviderId).firstOrNull { it.optString("id") == packId } ?: return
        val price = pack.optString("selling_price").toBigDecimalOrNull()
        if (pack.optBoolean("is_discovery_root") || price == null || price.signum() <= 0) return
        offline = false
        offlinePurchaseId = null
        featuredId = packId
        categoryId = pack.optString("category_id").takeUnless { it.isBlank() || it == "null" }
        purchaseFromPopular = true
        selectProvider(entryProviderId)
        purchaseId = packId
    }
    fun choosePackage(pack: JSONObject) {
        // Legacy cached packages must still have a valid fixed price.
        val price = pack.optString("selling_price").toBigDecimalOrNull()
        if (pack.optBoolean("is_discovery_root") || price == null || price.signum() <= 0) return
        if (offline) {
            purchaseId = null
            offlinePurchaseId = pack.getString("id")
        } else {
            offlinePurchaseId = null
            purchaseFromPopular = false
            purchaseId = pack.getString("id")
        }
    }

    fun back() {
        when {
            offlinePurchaseId != null -> offlinePurchaseId = null
            purchaseId != null -> closePurchase()
            offlineSetup -> offlineSetup = false
            tab != 0 -> tab = 0
            categoryId != null -> { featuredId = null; categoryId = null }
            providerId != null -> {
                featuredId = null
                selectProvider(null)
                offline = false
            }
            else -> offline = false
        }
    }

    BackHandler(offlinePurchaseId != null || purchaseId != null || providerId != null || offline || offlineSetup || tab != 0) { back() }
    fun selectTab(next: Int) {
        offlinePurchaseId = null
        tab = next
        offlineSetup = false
        if (next == 0) {
            selectProvider(null)
            featuredId = null
            categoryId = null
            offline = false
        }
    }
    val allowedSenders = catalog.optJSONArray("paymentProviders").rows()
        .filterNot { it.optBoolean("is_waafipay") }
        .flatMap { paymentSenderPrefixes(it) }.distinct()
    val destinations = remember(catalog, receiverRoutes) {
        receiverRoutes.entries.mapNotNull { (prefix, network) ->
            val id = providers.firstOrNull { it.optString("provider_name").trim().equals(network,true) }
                ?.optString("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            prefix to id
        }.toMap()
    }
    fun openSavedOffline() {
        if (!offlineEnabled) return
        val sender = offlineNumber(context, tenantId, "sender")
        val receiver = offlineNumber(context, tenantId, "receiver")
        val id = destinations[receiver.take(2)]
        if (!context.getSharedPreferences("offline-numbers", android.content.Context.MODE_PRIVATE)
                .getBoolean("$tenantId:registered", false) || id == null || !validOfflinePhone(sender,allowedSenders) || !validOfflinePhone(receiver,destinations.keys)) {
            offlineSetup = true
            return
        }
        tab = 0
        featuredId = null
        categoryId = null
        purchaseId = null
        offlinePurchaseId = null
        offline = true
        NativeVoicePrompts.play(context, "offline")
        selectProvider(id)
        offlineSetup = false
    }
    LaunchedEffect(offlineEnabled) {
        if (!offlineEnabled && (offline || offlineSetup)) {
            selectTab(0)
            context.getSharedPreferences("storefront-phone", android.content.Context.MODE_PRIVATE)
                .edit().remove("$tenantId:offline-onboarding").apply()
        }
    }
    if (offlineSetup && offlineEnabled) {
        OfflineNumbers(tenant, providers, primary, headerContent, isHargeisa, allowedSenders, receiverRoutes) {
            context.getSharedPreferences("storefront-phone", android.content.Context.MODE_PRIVATE)
                .edit().remove("$tenantId:offline-onboarding").apply()
            selectTab(0)
        }
        return
    }
    // Prototype header is white including the top area: force a white
    // status bar with dark icons instead of the tenant splash colour.
    val statusView = androidx.compose.ui.platform.LocalView.current
    SideEffect {
        val window = (statusView.context as? android.app.Activity)?.window
        if (window != null) {
            @Suppress("DEPRECATION")
            window.statusBarColor = android.graphics.Color.WHITE
            androidx.core.view.WindowCompat.getInsetsController(window, statusView)
                .isAppearanceLightStatusBars = true
        }
    }
    val home = providerId == null && tab == 0 && !offline && !offlineSetup && purchase == null
    val grid = showPackages && purchase == null && tab == 0
    // Native voice prompts (Al-Islaam recordings, Kotlin template only)
    LaunchedEffect(home, providerId, categoryId, grid, purchase?.optString("id"), offline) {
        when {
            offline -> Unit // offline voice already played by openSavedOffline
            purchase != null -> NativeVoicePrompts.play(context, "payment-method")
            grid -> NativeVoicePrompts.play(context,
                if (providerName.contains("hormuud", true)) "packages-hormuud" else "packages")
            providerId != null && tab == 0 -> NativeVoicePrompts.play(context, "categories")
            home -> NativeVoicePrompts.play(context, "provider-selection")
        }
    }
    val screenStates = rememberSaveableStateHolder()
    val screenKey = listOf(providerId, categoryId, offline, tab, purchase != null).joinToString("|")
    if (offlinePurchase != null && offlineEnabled) {
        key(offlinePurchaseId) {
            OfflinePurchaseDialog(catalog, offlinePurchase, providerId.orEmpty(), brand, usesShillings) { offlinePurchaseId = null }
        }
    }
    Column(Modifier.fillMaxSize().background(when { purchase != null -> Color.White; grid -> Color(0xFFF5F8F7); tab != 0 -> Color(0xFFF4F7F6); else -> Color.White })) {
        // Xirmo header (prototype: 70px white, 44px buttons, 22px icons).
        // Tab screens keep profile/logo/support/bell; only provider,
        // category, package and payment sub-screens show a back arrow.
        val subScreen = purchase != null || (tab == 0 && provider != null)
        Row(
            Modifier.fillMaxWidth().background(Color.White)
                .height(70.dp).padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (subScreen) {
                IconButton(onClick = { back() },
                    modifier = if (grid) Modifier.size(40.dp).background(Color.White, RoundedCornerShape(12.dp))
                        .border(1.dp, Color(0xFFE2E9E5), RoundedCornerShape(12.dp))
                    else Modifier.size(44.dp).background(Color(0xFFF2F7F5), RoundedCornerShape(14.dp))) {
                    Icon(Icons.Outlined.ArrowBack, "Dib u noqo", tint = Color(0xFF076449), modifier = Modifier.size(22.dp))
                }
            } else {
                IconButton(onClick = { profileSheet = true },
                    modifier = Modifier.size(44.dp).background(Color(0xFFE2F6ED), RoundedCornerShape(16.dp))) {
                    Icon(Icons.Outlined.Person, "Akoonkayga", tint = Color(0xFF006943), modifier = Modifier.size(22.dp))
                }
            }
            Box(Modifier.weight(1f).padding(horizontal = 8.dp).offset(x = if (subScreen) 0.dp else 51.dp), contentAlignment = Alignment.Center) {
                if (subScreen) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            when {
                                purchase != null -> "Lacag bixinta"
                                showPackages -> category?.optString("category_name")?.takeIf { it.isNotBlank() } ?: providerName
                                else -> providerName
                            },
                            color = Color(0xFF122922), fontSize = if (grid) 21.sp else if (purchase != null) 16.sp else 17.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold,
                            textAlign = if (grid) TextAlign.Start else TextAlign.Center
                        )
                        val subtitle = when {
                            purchase != null -> providerName
                            showPackages && category != null -> providerName
                            provider != null -> name
                            else -> ""
                        }
                        if (subtitle.isNotBlank()) Text(subtitle, color = Color(0xFF62766E), fontSize = 12.sp, maxLines = 1)
                    }
                } else if (tenant.optString("logo_url").isNotBlank()) {
                    // Prototype centre is the tenant logo only (56px).
                    StorefrontImage(tenant.optString("logo_url"), Modifier.width(56.dp).height(58.dp),
                        fallback = "tenant-login-logo.png", placeholderText = name)
                } else {
                    Text(name, color = Color(0xFF122922), fontSize = 17.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            }
            if (purchase != null) {
                IconButton(onClick = { supportSheet = true },
                    modifier = Modifier.size(44.dp).background(Color(0xFFF2F7F5), RoundedCornerShape(14.dp))) {
                    Icon(Icons.Outlined.Info, "Faahfaahin", tint = Color(0xFF076449), modifier = Modifier.size(22.dp))
                }
            } else if (subScreen) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    StorefrontImage(provider?.optString("provider_logo").orEmpty(), Modifier.size(44.dp),
                        providerLogo(providerName))
                }
            } else {
                var voiceMuted by remember { mutableStateOf(NativeVoicePrompts.isMuted(context)) }
                IconButton(onClick = {
                    voiceMuted = !voiceMuted
                    NativeVoicePrompts.setMuted(context, voiceMuted)
                    if (!voiceMuted) NativeVoicePrompts.replay(context)
                }, modifier = Modifier.size(44.dp).background(Color(0xFFF2F7F5), RoundedCornerShape(14.dp))) {
                    Icon(if (voiceMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                        if (voiceMuted) "Codka shid" else "Codka demi", tint = Color(0xFF076449), modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(7.dp))
                IconButton(onClick = { supportSheet = true },
                    modifier = Modifier.size(44.dp).background(Color(0xFFF2F7F5), RoundedCornerShape(14.dp))) {
                    Icon(Icons.Outlined.HeadsetMic, "Taageero", tint = Color(0xFF076449), modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(7.dp))
                Box {
                    IconButton(onClick = { selectTab(2) },
                        modifier = Modifier.size(44.dp).background(Color(0xFFF2F7F5), RoundedCornerShape(14.dp))) {
                        Icon(Icons.Outlined.Notifications, "Ogeysiis", tint = Color(0xFF076449), modifier = Modifier.size(22.dp))
                    }
                    if (unreadNotifications > 0) Box(
                        Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-3).dp)
                            .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                            .background(Color(0xFF08734D), RoundedCornerShape(20.dp))
                            .border(2.dp, Color.White, RoundedCornerShape(20.dp))
                            .padding(horizontal = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (unreadNotifications > 9) "9+" else unreadNotifications.toString(),
                            color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE8EEEB)))
        Box(Modifier.weight(1f).fillMaxWidth()) {
        screenStates.SaveableStateProvider(screenKey) {
            val listState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
            val featuredIndex = packages.indexOfFirst { it.optString("id") == featuredId }
            LaunchedEffect(featuredId, featuredIndex, showPackages, purchase, tab) {
                if (showPackages && featuredIndex >= 0 && purchase == null && tab == 0) {
                    listState.scrollToItem((if (grid) featuredIndex / 2 else featuredIndex) + 1)
                }
            }
            // Dejinta renders its own LazyColumn (below): as one giant item
            // in this list the whole page was measured/composed at once,
            // which made its scroll heavy unlike the subdivided home page.
            if (tab == 3 && purchase == null) {
                TenantSettings(tenant, primary, signedInPhone, ::openSupport, bigText) { value -> bigText = value; settingsPrefs.edit().putBoolean("$tenantId:big_text", value).apply() }
            } else LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = when { purchase != null -> PaddingValues(0.dp); grid -> PaddingValues(top = 18.dp, bottom = 24.dp); home -> PaddingValues(start=17.dp,end=17.dp,top=14.dp,bottom=24.dp); else -> PaddingValues(start=17.dp,end=17.dp,top=0.dp,bottom=24.dp) },
                verticalArrangement = Arrangement.spacedBy(if (grid) 12.dp else if (tab == 0 && provider == null) 0.dp else 12.dp)
            ) {
                if (purchase != null) {
                    item { key(purchaseId) { PurchasePreview(catalog, purchase, providerId.orEmpty(), brand, loadPayments, false, signedInPhone, usesShillings) { closePurchase() } } }
                } else if (tab == 2) {
                    item { NotificationsPage(notificationRows, notificationsFailed, primary, seenNotifications, ::notificationKey, { markNotificationsSeen(it) }, { notificationsAttempt++ }, bigText) }
                } else if (tab == 1) {
                    item { CustomerOrders(tenant.getString("id"), primary = primary, providers = providers, usesShillings = usesShillings, onBrowse = { selectTab(0) }) }
                } else if (!showPackages) {
                    item { StorefrontBanners(catalog, primary) }
                    item {
                        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (provider == null) "Dooro shirkadda" else providerName,
                                Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Color(0xFF122922))
                            if (provider != null) TextButton(onClick = { back() }) {
                                Icon(Icons.Outlined.ArrowBack, null, Modifier.size(17.dp), tint = primary)
                                Spacer(Modifier.width(4.dp))
                                Text("Shirkadaha", color = primary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    val labels = if (provider == null) providers else categories
                    val count = labels.size + if (provider == null && !offline && offlineEnabled) 1 else 0
                    items((count + 2) / 3) { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            repeat(3) { column ->
                                val index = row * 3 + column
                                val item = labels.getOrNull(index)
                                if (item == null && index >= count) {
                                    Spacer(Modifier.weight(1f))
                                } else {
                                    val label = item?.optString(if (provider == null) "provider_name" else "category_name") ?: "Offline Mode"
                                    val shape = RoundedCornerShape(19.dp)
                                    val color = if (provider == null) providerColor(label, border = true) else brand
                                    Column(
                                        Modifier.weight(1f).offlineEffect(home && !online && item != null, home && !online && item == null).height(if (provider == null) 106.dp else 114.dp)
                                            .shadow(2.dp, shape)
                                            .clip(shape).background(if (item == null) Color(0xFFEFFAF4) else Color.White)
                                            .border(1.dp, if (item == null) Color(0xFFCEEBDC) else Color(0xFFE4EBE7), shape)
                                            .clickable(enabled = !home || online || item == null) {
                                                when {
                                                    item == null -> openSavedOffline()
                                                    provider == null -> selectProvider(item.getString("id"))
                                                    else -> categoryId = item.getString("id")
                                                }
                                            }.padding(8.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        if (item == null) Icon(Icons.Outlined.WifiOff, null, tint = Color(0xFF00683A), modifier = Modifier.size(32.dp))
                                        else StorefrontImage(
                                            item.optString(if (provider == null) "provider_logo" else "category_image"),
                                            Modifier.size(if (provider == null) 64.dp else 46.dp, if (provider == null) 48.dp else 46.dp),
                                            if (provider == null) providerLogo(label) else null,
                                            bundledPath = if (provider != null) bundledCategoryPath(catalog, item) else null,
                                            networkAvailable = online,
                                            imageRevision = catalogRevision,
                                            emptyIcon = if (provider == null) Icons.Outlined.Smartphone else when (label.lowercase(Locale.ROOT)) {
                                                "casri bundle" -> Icons.Outlined.Bolt
                                                "muraad" -> Icons.Outlined.Smartphone
                                                "vip bundle" -> Icons.Outlined.Star
                                                else -> Icons.Outlined.Wifi
                                            },
                                            iconTint = color,
                                            placeholderText = if (provider == null) label else null
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(label, modifier = if (provider != null) Modifier.fillMaxWidth() else Modifier,
                                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                            textAlign = TextAlign.Center, color = if (item == null) Color(0xFF00683A) else Color(0xFF19362B), maxLines = if (provider != null) 1 else 2)
                                    }
                                }
                            }
                        }
                    }
                    if (provider == null && !offline) {
                        if (online && catalog.optBoolean("rewardsEnabled",false)) item {
                            HomeLink(Icons.Outlined.Star, "Points & Rewards", "Eeg abaalmarintaada", "Booqo →", primary) {
                                val uri = android.net.Uri.parse("https://iftinagents.com/t/${tenant.optString("slug")}/rewards")
                                shopError = !openExternal(context, android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
                            }
                        }
                        if (online && catalog.optBoolean("shopEnabled",false)) item {
                            HomeLink(Icons.Outlined.ShoppingBag, "Dukaanka", "Alaab tayo leh ka iibso halkan", "Booqo →", primary) {
                                val uri = android.net.Uri.parse("https://iftinagents.com/t/${tenant.optString("slug")}/shop")
                                shopError = !openExternal(context, android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
                            }
                            if (shopError) Text("Dukaanka lama furi karin.")
                        }
                        if (popular.isNotEmpty()) item {
                            Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Xirmooyinka caanka ah", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Color(0xFF122922))
                                TextButton(onClick = {
                                    popular.firstOrNull()?.optString("provider_id")?.takeIf { it.isNotBlank() }?.let { selectProvider(it) }
                                }) { Text("Dhammaan", color = Color(0xFF008748), fontWeight = FontWeight.SemiBold) }
                            }
                            Column(Modifier.offlineEffect(!online,false)) {
                                popular.forEach { featured ->
                                    PopularPackageRow(featured, providers, primary, usesShillings) { quickPay(featured) }
                                }
                            }
                        }
                    }
                } else {
                    if (packages.isEmpty()) item {
                        Box(Modifier.fillMaxWidth().padding(if (grid) 16.dp else 0.dp)) {
                            TenantFeedback(Icons.Outlined.ShoppingBag, "Weli xirmo lama heli karo", "Qaybtan hadda xirmo kuma jirto.", primary, "Dib u noqo", ::back)
                        }
                    }
                    if (grid) {
                        packages.chunked(2).forEach { pair ->
                            item(key = pair.first().getString("id")) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 17.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    pair.forEach { pack ->
                                        Box(Modifier.weight(1f)) { TenantOffer(pack, brand, providerName, provider?.optString("provider_logo").orEmpty(), usesShillings, rewardPoints = rewardPoints(pack), featured = pack.optString("id") == featuredId) { choosePackage(pack) } }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        item { Spacer(Modifier.height(10.dp)) }
                    } else {
                    items(packages, key = { it.getString("id") }) { pack -> Box(Modifier.then(if (pack.optString("id") == featuredId) Modifier.border(2.dp, primary, RoundedCornerShape(12.dp)) else Modifier)) {
                            PackageCard(pack, brand, usesShillings, rewardPoints = rewardPoints(pack)) { choosePackage(pack) }
                        } }
                    }
                }
            }
        } 
        }
        if (offline && tab == 0 && provider != null && category == null && purchase == null) {
            val editShape = RoundedCornerShape(12.dp)
            OutlinedButton(
                onClick = { offlineSetup = true },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                    .heightIn(min = 48.dp).shadow(5.dp, editShape),
                shape = editShape,
                border = androidx.compose.foundation.BorderStroke(2.dp, primary),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = primary)
            ) {
                Icon(Icons.Outlined.Edit, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Badal Lambarka", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }
        if (purchase == null && !grid) StorefrontNavigation(tab, primary, unreadNotifications, ::selectTab)
        if (profileSheet) ProfileSheet(tenant, primary, signedInPhone, unreadNotifications,
            onClose = { profileSheet = false },
            onOrders = { profileSheet = false; selectTab(1) },
            onNotifications = { profileSheet = false; selectTab(2) },
            onSettings = { profileSheet = false; selectTab(3) },
            onSupport = { profileSheet = false; supportSheet = true })
        if (supportSheet) SupportSheet(tenant, primary, onClose = { supportSheet = false }) { whatsapp ->
            supportSheet = false
            openSupport(whatsapp)
        }
    }
}

private data class StorefrontTab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val StorefrontTabs = listOf(
    StorefrontTab("Hoyga", Icons.Outlined.Home, Icons.Outlined.Home),
    StorefrontTab("Dalabyada", Icons.Outlined.ReceiptLong, Icons.Outlined.ReceiptLong),
    StorefrontTab("Ogeysiis", Icons.Outlined.Notifications, Icons.Outlined.Notifications),
    StorefrontTab("Dejinta", Icons.Outlined.Tune, Icons.Outlined.Tune)
)

private fun packageLabel(value: String): String =
    value.trim().takeUnless { it.equals("null", true) || it.matches(Regex("""(?i)0\s*(sms|mins?|minutes?)""")) }.orEmpty()

private fun tenantBarContentColor(primary: Color): Color =
    if (primary.luminance() > .76f) Color(0xFF122922) else Color.White

// Provider brand gradient pairs from the Xirmo prototype; other providers fall
// back to their existing provider colour darkened toward the tenant accent.
private fun providerGradient(name: String, fallback: Color): Pair<Color, Color> = when (name.trim().lowercase(Locale.ROOT)) {
    "hormuud" -> Color(0xFF006442) to Color(0xFF079953)
    "somnet" -> Color(0xFF084C98) to Color(0xFF1674C4)
    "somtel" -> Color(0xFFFFC208) to Color(0xFFFFDE55)
    "amtel" -> Color(0xFFA8172B) to Color(0xFFDA3234)
    "somlink" -> Color(0xFF522580) to Color(0xFF8843B8)
    else -> fallback to providerColor(name)
}

@Composable
private fun StorefrontNavigation(tab: Int, primary: Color, unreadNotifications: Int, onSelect: (Int) -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().shadow(3.dp, RoundedCornerShape(25.dp)).clip(RoundedCornerShape(25.dp))
                .background(Color.White).border(1.dp, Color(0xFFE8EFEC), RoundedCornerShape(25.dp))
                .selectableGroup().padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            StorefrontTabs.forEachIndexed { index, item ->
                val active = tab == index
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(19.dp))
                        .background(if (active) Color(0xFF007B49) else Color.Transparent)
                        .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) })
                        .height(62.dp).padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(if (active) item.selectedIcon else item.icon, contentDescription = null,
                            tint = if (active) Color.White else Color(0xFF2F4A41), modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(item.label, color = if (active) Color.White else Color(0xFF2F4A41),
                        fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SheetRoute(icon: ImageVector, title: String, subtitle: String, primary: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 2.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(Color(0xFFE5F7ED)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color(0xFF008748), modifier = Modifier.size(21.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Color(0xFF122922))
            if (subtitle.isNotBlank()) Text(subtitle, fontSize = 12.sp, color = Color(0xFF62766E))
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = Color(0xFF62766E), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun XirmoSheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(14.dp), contentAlignment = Alignment.Center) {
            Surface(
                Modifier.widthIn(max = 405.dp).fillMaxWidth(0.92f).heightIn(max = maxHeight * .92f),
                shape = RoundedCornerShape(24.dp), color = Color.White
            ) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color(0xFF122922))
                        IconButton(onClick = onClose, modifier = Modifier.size(44.dp).background(Color(0xFFF2F7F5), RoundedCornerShape(14.dp))) {
                            Icon(Icons.Outlined.Close, "Xir", tint = Color(0xFF122922))
                        }
                    }
                    content()
                }
            }
        }
    }
}

@Composable
private fun ProfileSheet(tenant: JSONObject, primary: Color, signedInPhone: String, unreadNotifications: Int,
    onClose: () -> Unit, onOrders: () -> Unit, onNotifications: () -> Unit, onSettings: () -> Unit, onSupport: () -> Unit) {
    XirmoSheet("Akoonkayga", onClose) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(Color(0xFFEDF8F2)).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Color.White), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Person, null, tint = Color(0xFF00764C), modifier = Modifier.size(25.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(tenant.optString("name"), color = Color(0xFF104731), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(if (signedInPhone.isNotBlank()) "+252 $signedInPhone" else "Macmiilka ${tenant.optString("name")}",
                    color = Color(0xFF62766E), fontSize = 12.sp)
            }
        }
        SheetRoute(Icons.Outlined.ReceiptLong, "Dalabyadayda", "Eeg rasiidyada", primary, onOrders)
        SheetRoute(Icons.Outlined.Notifications, "Ogeysiisyada",
            if (unreadNotifications > 0) "$unreadNotifications aan la akhrin" else "Dhammaan waad akhriday", primary, onNotifications)
        SheetRoute(Icons.Outlined.Settings, "Dejinta", "Ogeysiisyada iyo muuqaalka", primary, onSettings)
        SheetRoute(Icons.Outlined.HeadsetMic, "Taageero", "La xiriir maamulka", primary, onSupport)
    }
}

@Composable
private fun SupportSheet(tenant: JSONObject, primary: Color, onClose: () -> Unit, openSupport: (Boolean) -> Unit) {
    XirmoSheet("Taageero", onClose) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(Color(0xFFEDF8F2)).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Color.White), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.HeadsetMic, null, tint = Color(0xFF00764C), modifier = Modifier.size(25.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(tenant.optString("name"), color = Color(0xFF104731), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Dooro sida aad rabto inaad nala soo xiriirto.", color = Color(0xFF62766E), fontSize = 12.sp)
            }
        }
        SheetRoute(Icons.Outlined.Call, "Wac maamulka", "Wicitaan toos ah", primary) { openSupport(false) }
        SheetRoute(Icons.Outlined.ChatBubbleOutline, "WhatsApp", "Farriin WhatsApp ah", primary) { openSupport(true) }
    }
}

@Composable
private fun OfflinePurchaseDialog(catalog: JSONObject, pack: JSONObject, providerId: String, brand: Color, usesShillings: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val tenant = catalog.getJSONObject("tenant")
    val tenantId = tenant.getString("id")
    val isHargeisa = usesHargeisaMarket(tenant)
    val sender = offlineNumber(context, tenantId, "sender")
    val receiver = offlineNumber(context, tenantId, "receiver")
    val method = catalog.optJSONArray("paymentProviders").rows().firstOrNull {
        !it.optBoolean("is_waafipay") && paymentSenderPrefixes(it).any { prefix -> sender.startsWith(prefix) }
    }
    val network = catalog.optJSONArray("providers").rows().firstOrNull { it.optString("id") == providerId }?.optString("provider_name")?.trim()
    val isAdsl = pack.optString("connection_type_label").contains("ADSL", ignoreCase = true)
    val validReceiver = if (isAdsl) receiver.length == 7 && receiver.startsWith("1") else
        receiver.length == 9 && receiver.all { it in '0'..'9' } && nativeReceiverRoutes(catalog)[receiver.take(2)]?.equals(network,true) == true
    val price = pack.optString("selling_price").toBigDecimalOrNull()
    val error = when {
        sender.length != 9 || sender.any { it !in '0'..'9' } || !validReceiver -> "Hubi lambarrada kaydsan. Isticmaal Badal Lambarka."
        method == null -> "Habka lacag-bixinta ee lambarka kaydsan lama helin. Isticmaal Badal Lambarka."
        price == null || price.signum() <= 0 || (isHargeisa && price.stripTrailingZeros().scale() > 0) -> "Hubi qiimaha xirmada."
        else -> null
    }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { if (!busy) onClose() }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.widthIn(max = 448.dp).fillMaxWidth().heightIn(max = maxHeight * .9f),
                shape = RoundedCornerShape(24.dp), color = Color.White
            ) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("XAQIIJIN IIBSI", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    PackageCard(pack, brand, usesShillings, checkoutSummary = true)
                    CheckoutNumber("LAMBARKA LACAGTA DIRAAYO", sender, brand, payment = method)
                    CheckoutNumber("LAMBARKA XIRMADA HELAAYO", receiver, brand, receiverProvider = catalog.optJSONArray("providers").rows().firstOrNull { it.optString("id") == providerId })
                    val amount = pack.optDouble("selling_price")
                    val displayPrice = if (usesShillings) String.format(Locale.US, "SHS %,.0f", amount)
                        else String.format(Locale.US, if (amount > 0 && amount < .10) "$%.4f" else "$%.2f", amount).trimEnd('0').trimEnd('.')
                    Text("Ma hubtaa inaad $displayPrice ka dirtid $sender?",
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Color(0xFFDC2626)).padding(12.dp),
                        color = Color.White, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    if (error != null) TenantNotice(error, Color(0xFFB91C1C))
                    if (message.isNotBlank()) TenantNotice(message, Color(0xFFB91C1C))
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val shape = RoundedCornerShape(6.dp)
                        OutlinedButton(onClick = close, enabled = !busy, shape = shape, contentPadding = PaddingValues(0.dp), modifier = Modifier.weight(1f).height(42.dp)) {
                            Text("MAYA", fontWeight = FontWeight.Bold)
                        }
                        Button(enabled = error == null && !busy, shape = shape, contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.weight(1f).height(42.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A), contentColor = Color.White),
                            onClick = {
                                if (!busy && method != null && price != null && error == null) {
                                    busy = true
                                    message = ""
                                    scope.launch {
                                        try {
                                            if (sender != offlineNumber(context, tenantId, "sender") || receiver != offlineNumber(context, tenantId, "receiver"))
                                                throw java.io.IOException("Hubi lambarrada kaydsan. Isticmaal Badal Lambarka.")
                                            val dial = buildNativeDial(method, price)
                                            context.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", dial, null)))
                                            onClose()
                                        } catch (_: android.content.ActivityNotFoundException) {
                                            message = "Dialer-ka telefoonka lama helin."
                                        } catch (e: java.io.IOException) {
                                            message = e.message ?: "Habka lacag-bixinta lama helin."
                                        } catch (_: org.json.JSONException) {
                                            message = "Hubi xogta lacag-bixinta."
                                        } finally { busy = false }
                                    }
                                }
                            }) {
                            Text(if (busy) "Sug…" else "HAA IIBSO", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun paymentTone(name: String, fallback: Color): Color = when {
    name.contains("EVC", ignoreCase = true) || name.contains("Hormuud", ignoreCase = true) -> Color(0xFF008B50)
    name.contains("Jeeb", ignoreCase = true) || name.contains("Somnet", ignoreCase = true) -> Color(0xFF1468CF)
    name.contains("eDahab", ignoreCase = true) || name.contains("Somtel", ignoreCase = true) -> Color(0xFFD9A400)
    name.contains("Zaad", ignoreCase = true) -> Color(0xFF008B50)
    name.contains("Waafi", ignoreCase = true) -> Color(0xFF1468CF)
    else -> fallback
}

@Composable
private fun PurchasePreview(catalog: JSONObject, pack: JSONObject, providerId: String, brand: Color, loadPayments: (JSONObject) -> org.json.JSONArray, offline: Boolean, signedInPhone: String, usesShillings: Boolean, onClose: () -> Unit) {
    val tenant = catalog.getJSONObject("tenant")
    val isHargeisa = usesHargeisaMarket(tenant)
    val context = LocalContext.current
    val cachedPayments = catalog.optJSONArray("paymentProviders")
    val offlineSender = if (offline) offlineNumber(context, tenant.getString("id"), "sender") else ""
    val cachedOfflineMethods = remember(cachedPayments?.toString(), offline) {
        if (offline) catalog.optJSONArray("paymentProviders").rows().filter { !it.optBoolean("is_waafipay") } else emptyList()
    }
    var methods by remember(tenant, offline, cachedPayments?.toString()) { mutableStateOf(if (offline) cachedOfflineMethods else cachedPayments.rows()) }
    var loading by remember(tenant, offline) { mutableStateOf(!offline && cachedPayments.rows().isEmpty()) }
    var failed by remember(tenant, offline) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(tenant.getString("id"), offline, retry, cachedPayments?.toString()) {
        if (offline) {
            methods = cachedOfflineMethods
            loading = false
            failed = false
            return@LaunchedEffect
        }
        if (methods.isEmpty()) loading = true
        failed = false
        try {
            methods = withContext(Dispatchers.IO) { loadPayments(tenant).rows() }
        } catch (_: java.io.IOException) {
            failed = true
        } catch (_: org.json.JSONException) {
            failed = true
        } finally {
            loading = false
        }
    }
    var methodId by rememberSaveable { mutableStateOf<String?>(null) }
    var dialogOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(methods) { if (!offline && methodId == null) methodId = methods.firstOrNull()?.optString("id") }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf("") }
    val selected = if (offline) {
        methods.firstOrNull { method -> paymentSenderPrefixes(method).any { prefix -> offlineSender.startsWith(prefix) } }
    } else {
        methods.firstOrNull { it.optString("id") == methodId }
    }
    if (!offline) Column {
        // Xirmo bill header: carrier, big price, package details.
        val billProvider = catalog.optJSONArray("providers").rows().firstOrNull { it.optString("id") == providerId }
        val billAmount = pack.optDouble("selling_price")
        val billPrice = if (usesShillings) String.format(Locale.US, "Sh%,.0f", billAmount)
            else String.format(Locale.US, if (billAmount > 0 && billAmount < .10) "$%.4f" else "$%.2f", billAmount).trimEnd('0').trimEnd('.')
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 10.dp, bottom = 23.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                StorefrontImage(billProvider?.optString("provider_logo").orEmpty(), Modifier.size(29.dp),
                    providerLogo(billProvider?.optString("provider_name").orEmpty()))
                Text(billProvider?.optString("provider_name").orEmpty(), fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, color = Color(0xFF152E2B))
            }
            Text(billPrice, fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold,
                color = Color(0xFF006E4B), textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 10.dp))
            Text(pack.optString("package_name"), fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                color = Color(0xFF152E2B), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            val billDetails = listOf(pack.optString("data_amount"), pack.optString("validity_days"),
                packageLabel(pack.optString("connection_type_label")))
                .map { it.trim() }.filter { it.isNotEmpty() && it != "null" }.distinct().joinToString(" · ")
            if (billDetails.isNotBlank()) Text(billDetails, fontSize = 13.sp, color = Color(0xFF4A5D57), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(Color(0xFFE5EEEB)))
        Column(Modifier.fillMaxWidth().padding(horizontal = 19.dp, vertical = 19.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Dooro habka lacag bixinta", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF152E2B), modifier = Modifier.padding(bottom = 5.dp))
        if (loading && methods.isEmpty()) PaymentSkeleton(catalog.optJSONArray("paymentProviders")?.length()?.coerceIn(1, 5) ?: 2)
        if (failed) TenantFeedback(Icons.Outlined.WifiOff, "Hababka lacag-bixinta lama helin", "Hubi internet-kaaga oo mar kale isku day.", brand, "Dib u isku day") { retry++ }
        if (!failed) methods.forEach { method ->
            val id = method.optString("id")
            val name = method.optString("provider_name")
            val tone = paymentTone(name, brand)
            val picked = id == methodId
            val shape = RoundedCornerShape(17.dp)
            Row(
                Modifier.fillMaxWidth().clip(shape).background(Color.White)
                    .border(1.dp, if (picked) Color(0xFF007952) else Color(0xFFE2EAE7), shape)
                    .clickable { message = ""; methodId = id; dialogOpen = true }.padding(horizontal = 15.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(13.dp)).background(Color.White)
                    .border(1.dp, tone.copy(alpha = .45f), RoundedCornerShape(13.dp)).padding(3.dp),
                    contentAlignment = Alignment.Center) {
                    StorefrontImage(method.optString("provider_logo"), Modifier.fillMaxSize(), paymentLogo(name),
                        crop = false, decodeWidthDp = 128,
                        emptyIcon = Icons.Outlined.Smartphone, iconTint = tone)
                }
                Text(name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Color(0xFF122922))
                Box(Modifier.size(20.dp).background(if (picked) Color(0xFF007952) else Color.Transparent, CircleShape)
                    .border(1.6.dp, if (picked) Color(0xFF007952) else Color(0xFFCBD9D4), CircleShape), contentAlignment = Alignment.Center) {
                    if (picked) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }
        if (!loading && !failed && methods.isEmpty()) TenantFeedback(Icons.Outlined.Smartphone, "Hab lacag-bixin lama heli karo", "Weli tenant-kan hab lacag-bixin oo shidan ma leh.", brand, "Ku laabo xirmooyinka", onClose)
        if (message.isNotBlank()) TenantNotice(message, brand)
        if (methods.isNotEmpty()) Text("Habka lacag bixinta taabo, kadib geli labada lambar.",
            Modifier.fillMaxWidth().padding(top = 11.dp), textAlign = TextAlign.Center,
            fontSize = 12.sp, color = Color(0xFF61716F))
        }
    }
    if (offline && selected == null) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Habka lacag-bixinta ee lambarka kaydsan lama helin. Isticmaal Badal Lambarka.", color = Color(0xFFDC2626), fontSize = 14.sp)
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Ku laabo xirmooyinka") }
        }
    }
    if (selected != null && (offline || dialogOpen)) {
        var sender by rememberSaveable(methodId) { mutableStateOf(if (offline) offlineSender else if (isHargeisa) paymentSenderPrefixes(selected).firstOrNull().orEmpty() else "") }
        val receiverRoutes = nativeReceiverRoutes(catalog)
        val selectedNetwork = catalog.optJSONArray("providers").rows().firstOrNull { it.optString("id") == providerId }?.optString("provider_name")?.trim()
        val allowedReceiverPrefixes = receiverRoutes.filterValues { it.equals(selectedNetwork, true) }.keys
        val configuredReceiverRules = catalog.optJSONObject("nativeConfig")?.optJSONArray("receiver_prefixes") != null
        var receiver by rememberSaveable(methodId, providerId) { mutableStateOf(if (offline) offlineNumber(context, tenant.getString("id"), "receiver") else if (isHargeisa) allowedReceiverPrefixes.firstOrNull().orEmpty() else "") }
        var review by rememberSaveable(methodId, offline) { mutableStateOf(offline) }
        LaunchedEffect(review, methodId) {
            if (review) NativeVoicePrompts.play(context, "confirmation")
            else NativeVoicePrompts.playSequence(context, listOf("payer-number",
                NativeVoicePrompts.receiverKind(
                    catalog.optJSONArray("providers").rows().firstOrNull { it.optString("id") == providerId }
                        ?.optString("provider_name").orEmpty(),
                    pack.optString("category_name"), pack.optString("package_name").ifBlank { pack.optString("name") },
                    pack.optString("connection_type_label"))))
        }
        val isAdsl = pack.optString("connection_type_label").contains("ADSL", ignoreCase = true)
        val senderPrefixes = if (selected.optBoolean("is_waafipay")) emptyList() else paymentSenderPrefixes(selected)
        val senderPrefix = senderPrefixes.firstOrNull().orEmpty()
        val validSender = sender.length == 9 && (!offline || senderPrefixes.isNotEmpty()) && (senderPrefixes.isEmpty() || senderPrefixes.any { sender.startsWith(it) }) &&
            (!isHargeisa || sender.startsWith("6"))
        // A mobile receiver must always belong to the selected network. Do not
        // relax validation merely because checkout is online; the same shared
        // routing rules protect every tenant and both online/offline flows.
        val enforceReceiverRoutes = !isAdsl
        val wrongNetwork = enforceReceiverRoutes && receiver.length >= 2 &&
            receiver.take(2) !in allowedReceiverPrefixes
        val validReceiver = if (isAdsl) receiver.length == 7 && receiver.startsWith("1")
            else receiver.length == 9 && !wrongNetwork && allowedReceiverPrefixes.isNotEmpty()
        val canContinue = validSender && validReceiver 
        val receiverFocus = remember { FocusRequester() }
        val close: () -> Unit = {
            if (!busy) {
                message = ""
                if (offline) onClose()
                else if (review) review = false
                else dialogOpen = false
            }
        }
        val proceed: () -> Unit = {
                if (!review) {
                    review = true
                } else if (!busy) {
                    busy = true
                    message = ""
                    scope.launch {
                        try {
                            val receipt = if (selected.optBoolean("is_waafipay")) withContext(Dispatchers.IO) {
                                submitWaafi(context, catalog.getJSONObject("tenant").getString("id"), pack, selected.getString("id"), sender, receiver, providerId)
                            }
                            else {
                                val dial = withContext(Dispatchers.IO) {
                                    if (offline) {
                                        if (sender != offlineNumber(context,tenant.getString("id"),"sender") ||
                                            receiver != offlineNumber(context,tenant.getString("id"),"receiver"))
                                            throw java.io.IOException("Hubi lambarrada kaydsan. Isticmaal Badal Lambarka.")
                                        val price = pack.optString("selling_price").toBigDecimalOrNull()
                                            ?.takeIf { it.signum() > 0 } ?: throw java.io.IOException("Hubi qiimaha xirmada.")
                                        if (isHargeisa && price.stripTrailingZeros().scale() > 0)
                                            throw java.io.IOException("Qiimaha xirmada hubi.")
                                        buildNativeDial(selected,price)
                                    }
                                    else prepareUssd(context, tenant.getString("id"), providerId, pack, selected, sender, receiver, if (isHargeisa) signedInPhone else null)
                                }
                                context.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", dial, null)))
                                if (offline) "Lacagta ka xaqiiji dialer-ka." else "Dalabka waa la diiwaangeliyey. Lacagta ka xaqiiji dialer-ka."
                            }
                            if (!isHargeisa && !offline && !selected.optBoolean("is_waafipay")) recordNativePurchase(context, tenant.getString("id"), pack, sender, receiver, receipt, provider = providerId)
                            message = receipt
                            if (offline) onClose() else dialogOpen = false
                        } catch (_: android.content.ActivityNotFoundException) {
                            message = "Dialer-ka telefoonka lama helin."
                        } catch (e: java.io.IOException) {
                                message = if (!isHargeisa) e.message ?: "Xaaladda lacagta lama xaqiijin."
                                    else when (e) {
                                        is java.net.SocketTimeoutException -> "Adeeggu wuu daahay. Hubi xaaladda lacagta."
                                        is java.net.UnknownHostException -> "Hubi internet-kaaga."
                                        else -> e.message?.takeIf { msg -> listOf("Hubi ", "Adeegga ", "Qiimaha ", "Koodhka ", "Internet-ka ", "Habka ").any { msg.startsWith(it) } }
                                            ?: "Xiriirka adeegga lacag-bixinta wuu go’ay."
                                    }
                        } catch (_: org.json.JSONException) {
                            message = "Xaaladda lacagta lama xaqiijin."
                        } finally { busy = false }
                    }
                }
        }
        Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(if (review) 16.dp else 0.dp), contentAlignment = if (review) Alignment.Center else Alignment.BottomCenter) {
                val maxDialogHeight = if (review) maxHeight * .9f else maxHeight
                Surface(
                    modifier = Modifier.widthIn(max = 448.dp).fillMaxWidth().heightIn(max = maxDialogHeight),
                    shape = if (review) RoundedCornerShape(26.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = Color.White
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 21.dp, vertical = if (review) 23.dp else 10.dp),
                        verticalArrangement = Arrangement.spacedBy(if (review) 16.dp else if (maxDialogHeight < 380.dp) 12.dp else 20.dp)) {
                        if (!review) Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp)
                            .background(Color(0xFFD9E2DF), RoundedCornerShape(9.dp)))
                        if (review) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFFE3F7EE)),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.ReceiptLong, null, tint = Color(0xFF00704C), modifier = Modifier.size(28.dp))
                            }
                            Spacer(Modifier.height(12.dp))
                            Text("Xaqiiji dalabka", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF102E28))
                            Text("Hubi labada lambar iyo qiimaha xirmada.", fontSize = 13.sp, color = Color(0xFF556E65),
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp))
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            // Payment logo fully inside popup: wide white stamp,
                            // Fit (never Crop) + padding, so wide/tall tenant
                            // logos show cleanly without clipping.
                            Box(Modifier.size(if (review) 43.dp else 62.dp, 43.dp).clip(RoundedCornerShape(13.dp))
                                .background(if (review) Color.Transparent else Color.White)
                                .then(if (review) Modifier else Modifier.border(1.dp,
                                    paymentTone(selected.optString("provider_name"), brand).copy(alpha = .45f),
                                    RoundedCornerShape(13.dp)))
                                .padding(if (review) 0.dp else 4.dp),
                                contentAlignment = Alignment.Center) {
                                if (review) Icon(Icons.Outlined.ReceiptLong, null, tint = Color(0xFF006C4B), modifier = Modifier.size(26.dp))
                                else StorefrontImage(selected.optString("provider_logo"), Modifier.fillMaxSize(),
                                    paymentLogo(selected.optString("provider_name")), crop = false, decodeWidthDp = 160,
                                    emptyIcon = Icons.Outlined.Smartphone,
                                    iconTint = paymentTone(selected.optString("provider_name"), brand))
                            }
                            Column(Modifier.weight(1f)) {
                                if (!review) {
                                    Text(selected.optString("provider_name"),
                                        fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Color(0xFF102D29))
                                    Text("Geli labada lambar", fontSize = 13.sp, color = Color(0xFF62766E))
                                }
                            }
                            IconButton(onClick = { if (!busy) { message = ""; if (offline) onClose() else dialogOpen = false } },
                                modifier = Modifier.size(36.dp).background(Color(0xFFF2F5F4), CircleShape)) {
                                Icon(Icons.Outlined.Close, "Xir", tint = Color(0xFF465954), modifier = Modifier.size(18.dp))
                            }
                        }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Color(0xFFF4F7F6)).padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(listOf(selectedNetwork.orEmpty(), pack.optString("package_name")).filter { it.isNotBlank() }.joinToString(" · "),
                                    fontWeight = FontWeight.SemiBold, color = Color(0xFF122922))
                                val orderDetails = listOf(pack.optString("data_amount"), pack.optString("validity_days"))
                                    .map { it.trim() }.filter { it.isNotEmpty() && it != "null" }.distinct().joinToString(" · ")
                                if (orderDetails.isNotBlank()) Text(orderDetails, fontSize = 12.sp, color = Color(0xFF62766E))
                            }
                            val orderAmount = pack.optDouble("selling_price")
                            Text(if (usesShillings) String.format(Locale.US, "Sh%,.0f", orderAmount)
                                else String.format(Locale.US, if (orderAmount > 0 && orderAmount < .10) "$%.4f" else "$%.2f", orderAmount).trimEnd('0').trimEnd('.'),
                                fontWeight = FontWeight.Bold, fontSize = 21.sp, color = Color(0xFF006C4B))
                        }
                        if (review) {
                            CheckoutNumber("Habka bixinta · laga jarayo", sender, brand, payment = selected)
                            CheckoutNumber("Loo dirayo", receiver, brand, receiverProvider = catalog.optJSONArray("providers").rows().firstOrNull { it.optString("id") == providerId })
                            val amount = pack.optDouble("selling_price")
                            val price = if (usesShillings) String.format(Locale.US, "SHS %,.0f", amount)
                                else String.format(Locale.US, if (amount > 0 && amount < .10) "$%.4f" else "$%.2f", amount).trimEnd('0').trimEnd('.')
                            val previewDial = if (isHargeisa || selected.optBoolean("is_waafipay")) null else
                                pack.optString("selling_price").toBigDecimalOrNull()?.let { runCatching { buildNativeDial(selected, it) }.getOrNull() }
                            if (previewDial != null) Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFFF4F2F6)).padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(previewDial, Modifier.weight(1f), color = brand, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                TextButton(onClick = {
                                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("USSD", previewDial))
                                }) { Text("Copy") }
                            }
                        } else {
                            CheckoutPhoneField("Lambarka lacagta laga jarayo", sender, senderPrefix.padEnd(9, 'X'),
                                { sender = it.filter { digit -> digit in '0'..'9' }.take(9) }, ImeAction.Next,
                                KeyboardActions(onNext = { receiverFocus.requestFocus() }), primary = themeColor(tenant.optString("primary_color"), brand))
                            if (sender.length >= 2 && senderPrefixes.isNotEmpty() && senderPrefixes.none { sender.startsWith(it) }) {
                                Text("Fadlan geli lambar ku bilaabma " + senderPrefixes.joinToString(" ama "), color = Color(0xFFDC2626), fontSize = 12.sp)
                            }
                            val receiverExample = if (isAdsl) "1XXXXXX" else if (enforceReceiverRoutes) allowedReceiverPrefixes.firstOrNull().orEmpty().padEnd(9,'X') else "XXXXXXXXX"
                            CheckoutPhoneField(if (isAdsl) "Lambarka ADSL-ka (7 lambar bilaabanaya 1)" else "Lambarka xirmada loo dirayo",
                                receiver, receiverExample, { receiver = it.filter { digit -> digit in '0'..'9' }.take(if (isAdsl) 7 else 9) },
                                ImeAction.Done, KeyboardActions(onDone = { if (canContinue && !busy) proceed() }),
                                Modifier.focusRequester(receiverFocus), primary = themeColor(tenant.optString("primary_color"), brand))
                            if (!isAdsl && enforceReceiverRoutes && allowedReceiverPrefixes.isEmpty()) {
                                Text("Shirkaddan hadda receiver uma furna.", color = Color(0xFFDC2626), fontSize = 12.sp)
                            } else if (wrongNetwork) {
                                Text("Fadlan geli lambar ku bilaabma " + allowedReceiverPrefixes.joinToString(" ama "), color = Color(0xFFDC2626), fontSize = 12.sp)
                            }
                        }
                        if (message.isNotBlank()) TenantNotice(message, Color(0xFFB91C1C))
                        if (review) {
                            val confirmAmount = pack.optDouble("selling_price")
                            val confirmPrice = if (usesShillings) String.format(Locale.US, "Sh%,.0f", confirmAmount)
                                else String.format(Locale.US, if (confirmAmount > 0 && confirmAmount < .10) "$%.4f" else "$%.2f", confirmAmount).trimEnd('0').trimEnd('.')
                            Button(onClick = proceed, enabled = canContinue && !busy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 51.dp), shape = RoundedCornerShape(15.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00734F),
                                    disabledContainerColor = Color(0xFF9DB8AD), disabledContentColor = Color.White, contentColor = Color.White)) {
                                Text(if (busy) "Sug…" else "Xaqiiji oo bixi $confirmPrice", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            }
                            TextButton(onClick = close, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text("Wax ka beddel", color = Color(0xFF006B49), fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Button(onClick = proceed, enabled = canContinue && !busy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 55.dp), shape = RoundedCornerShape(15.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006C4B),
                                    disabledContainerColor = Color(0xFF9DB8AD), disabledContentColor = Color.White, contentColor = Color.White)) {
                                Text(if (busy) "Sug…" else "Hubi dalabka", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Spacer(Modifier.width(10.dp))
                                Icon(Icons.Outlined.ChevronRight, null, tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckoutPhoneField(label: String, phone: String, example: String, onChange: (String) -> Unit,
    imeAction: ImeAction, actions: KeyboardActions, modifier: Modifier = Modifier, primary: Color) {
    var focused by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF102D29))
        val shape = RoundedCornerShape(13.dp)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(Color.White)
                .border(if (focused) 2.dp else 1.dp, if (focused) Color(0xFF008758) else Color(0xFFDFE8E4), shape)
                .padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("🇸🇴 +252", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF122922))
            Box(Modifier.width(1.dp).height(24.dp).background(Color(0xFFDAE6E1)))
            androidx.compose.foundation.text.BasicTextField(phone, onChange,
                modifier = Modifier.weight(1f).then(modifier).onFocusChanged { focused = it.isFocused }
                    .padding(vertical = 14.dp),
                singleLine = true, cursorBrush = androidx.compose.ui.graphics.SolidColor(primary),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF122922)),
                decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) {
                    if (phone.isEmpty()) Text(example, fontSize = 15.sp, color = Color(0xFF91A29E))
                    field()
                } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = imeAction),
                keyboardActions = actions)
        }
    }
}

@Composable
private fun CheckoutNumber(label: String, phone: String, primary: Color, payment: JSONObject? = null, receiverProvider: JSONObject? = null) {
    val paymentName = payment?.optString("provider_name").orEmpty()
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(if (paymentName.isNotBlank()) "$label ($paymentName)" else label,
            Modifier.weight(1f), color = Color(0xFF546D64), fontSize = 13.sp)
        Text("+252 " + phone.chunked(3).joinToString(" "), fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            color = Color(0xFF102E28), textAlign = TextAlign.End)
    }
}

private fun paymentLogo(name: String): String? = when {
    name.trim().equals("eDahab", true) -> "payment-logos/edahab-native.png"
    name.contains("EVC", ignoreCase = true) -> "payment-logos/evc.png"
    name.contains("Jeeb", ignoreCase = true) -> "payment-logos/jeeb.jpg"
    name.contains("Zaad", ignoreCase = true) -> "payment-logos/zaad.webp"
    else -> null
}

@Composable
private fun PackageDetail(icon: ImageVector, value: String, brand: Color, detailColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = brand, modifier = Modifier.size(18.dp))
        Text(value, color = detailColor, fontSize = 14.sp)
    }
}

@Composable
private fun PackageCard(pack: JSONObject, brand: Color, usesShillings: Boolean = false, checkoutSummary: Boolean = false, rewardPoints: Double = 0.0, onBuy: (() -> Unit)? = null) {
    val detailColor = Color(0xFF625E6B)
    Column(
        Modifier.fillMaxWidth().border(1.dp, Color(0xFFE7E2EC), RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp)).background(Color.White).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(pack.optString("package_name"), Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            val price = pack.optDouble("selling_price")
            val displayPrice = remember(price) {
                if (price.isFinite()) String.format(Locale.US, if (price > 0 && price < .10) "$%.4f" else "$%.2f", price)
                    .trimEnd('0').trimEnd('.') else ""
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                val cost = pack.optDouble("cost_price").takeIf {
                    !usesShillings && !checkoutSummary && pack.opt("hide_cost_price") == false && it.isFinite() && it >= 0.0
                }
                if (cost != null) {
                    val displayCost = String.format(Locale.US, if (cost > 0 && cost < .10) "$%.4f" else "$%.2f", cost)
                        .trimEnd('0').trimEnd('.')
                    Text(displayCost, color = Color(0xFFB91C1C), fontSize = 13.sp,
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
                }
                Text(if (usesShillings) String.format(Locale.US, "SHS %,.0f", price) else displayPrice,
                    color = brand, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(brand))
        if (rewardPoints.isFinite() && rewardPoints > 0 && !checkoutSummary) Text("+${java.math.BigDecimal.valueOf(rewardPoints).stripTrailingZeros().toPlainString()} Points", color = Color(0xFFB45309), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        PackageDetail(Icons.Outlined.Bolt, pack.optString("data_amount"), brand, detailColor)
        PackageDetail(Icons.Outlined.Smartphone, packageLabel(pack.optString("connection_type_label")).takeUnless { checkoutSummary }.takeUnless { it == "null" }.orEmpty().ifBlank { "Mobile Internet" }, brand, detailColor)
        PackageDetail(Icons.Outlined.Schedule, pack.optString("validity_days"), brand, detailColor)
        if (onBuy != null) Button(
            onClick = onBuy,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = brand, contentColor = Color.White)
        ) { Text("IIBSO", fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun StorefrontBanners(catalog: JSONObject, primary: Color) {
    val context = LocalContext.current
    var online by remember { mutableStateOf(connectedNow(context)) }
    LaunchedEffect(Unit) { while (true) { online = connectedNow(context); delay(10000) } }
    val banners = remember(catalog, online) {
        catalog.optJSONArray("banners").rows().filter { banner ->
            val path = banner.optString("banner_image")
            path.isNotBlank() && path != "null" &&
                (!banner.optString("media_type").equals("video", true) || (online && path.startsWith("https://")))
        }
    }
    if (banners.isEmpty()) return
    var index by remember(banners) { mutableStateOf(0) }
    val banner = banners[index]
    val video = banner.optString("media_type").equals("video", true)
    LaunchedEffect(banners, index) {
        if (banners.size > 1) {
            val seconds = if (video) banner.optInt("video_duration", 15) else banner.optInt("rotation_interval", 5)
            delay(seconds.coerceIn(3, 60) * 1000L)
            index = (index + 1) % banners.size
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(19.dp))
        val path = banner.optString("banner_image")
        if (video) key(path) {
            val view = remember(path) { android.widget.VideoView(context) }
            DisposableEffect(view) { onDispose { view.stopPlayback() } }
            androidx.compose.ui.viewinterop.AndroidView(factory = {
                view.apply {
                    setOnPreparedListener { player -> player.isLooping = banners.size == 1; player.setVolume(0f,0f); start() }
                    setOnErrorListener { _, _, _ -> if (banners.size > 1) index = (index + 1) % banners.size; true }
                    setVideoURI(android.net.Uri.parse(path))
                }
            }, modifier = modifier.background(Color.Black))
        } else NativeBannerImage(catalog, path, online, primary)
        if (banners.size > 1) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            banners.indices.forEach { dot ->
                Box(Modifier.width(if (dot == index) 24.dp else 8.dp).height(6.dp)
                    .clip(RoundedCornerShape(6.dp)).background(primary.copy(alpha = if (dot == index) 1f else .3f))
                    .clickable { index = dot })
            }
        }
    }
}

@Composable
internal fun StorefrontImage(path: String, modifier: Modifier, fallback: String? = null, crop: Boolean = false, decodeWidthDp: Int = 64,
    emptyIcon: androidx.compose.ui.graphics.vector.ImageVector? = null, iconTint: Color = Color.Unspecified,
    bundledPath: String? = null, networkAvailable: Boolean = true, imageRevision: Int = 0,
    placeholderText: String? = null) {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val limit = (decodeWidthDp * density).toInt().coerceAtLeast(1)
    val cacheKey = remember(path, fallback, limit, bundledPath, imageRevision) { "$path|$fallback|$limit|$bundledPath|$imageRevision" }
    // Logos (small decode) are pinned in a never-evicted map: the shared
    // 6MB LruCache evicts them while browsing categories/packages, so on
    // returning home the header/provider logo fell back to a placeholder.
    val pinned = decodeWidthDp <= 160 && fallback != null
    fun cached(): ImageBitmap? = (if (pinned) pinnedStorefrontImages[cacheKey] else null)
        ?: storefrontImages.get(cacheKey)
        ?: fallback?.let { storefrontImages.get("$it:$limit") }
    val bitmap by produceState<ImageBitmap?>(cached(), cacheKey, networkAvailable) {
        var attempt = 0
        while (value == null && attempt < 3) {
            if (attempt > 0) delay(1200L * attempt)
            attempt++
            value = withContext(Dispatchers.IO) {
            val local = path.takeIf { it.startsWith("/offline-assets/tenant-bootstrap/") }?.removePrefix("/")
            local?.let { decodeAsset(context.assets, it, limit) }
                ?: bundledPath?.removePrefix("/")?.let { decodeAsset(context.assets, it, limit) }
                ?: path.takeIf { it.startsWith("/storage/") }?.removePrefix("/storage/")?.let { decodeAsset(context.assets, it, limit) }
                ?: path.takeIf { it.startsWith("/storage/") || it.startsWith("/images/") }?.let { decodeRemoteImage(context, "https://iftinagents.com" + it, limit) }
                ?: path.takeIf { it.startsWith("https://") }?.let { decodeRemoteImage(context, it, limit) }
                ?: (if (path.startsWith("data:image/") && path.substringBefore(',').endsWith(";base64")) {
                    runCatching {
                        val bytes = android.util.Base64.decode(path.substringAfter(','), android.util.Base64.DEFAULT)
                        if (bytes.size > 4 * 1024 * 1024) null else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                            ?: decodeSvgImage(bytes, limit)
                    }.getOrNull()
                } else null)
                ?: fallback?.let { decodeAsset(context.assets, it, limit) }
            }.also { decoded ->
                if (decoded != null) {
                    storefrontImages.put(cacheKey, decoded)
                    if (pinned) pinnedStorefrontImages[cacheKey] = decoded
                }
            }
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = if (crop) ContentScale.Crop else ContentScale.Fit)
        else if (!placeholderText.isNullOrBlank()) Text(placeholderText.trim().take(1).uppercase(Locale.ROOT),
            color = Color(0xFF006943), fontWeight = FontWeight.Bold, fontSize = 20.sp, textAlign = TextAlign.Center)
        else if (emptyIcon != null || fallback != null || path.isNotBlank()) Icon(emptyIcon ?: Icons.Outlined.Smartphone, contentDescription = null, tint = if (iconTint == Color.Unspecified) Color(0xFF94A3B8) else iconTint, modifier = Modifier.size(28.dp))
    }
}

// Reuse only the exact database image of this category, never a stale or unrelated icon.
private fun bundledCategoryPath(catalog: JSONObject, category: JSONObject): String? {
    val source = category.optString("category_image").trim()
    if (source.isBlank() || source == "null") return null
    val key = bannerSourceKey(source)
    return catalog.optJSONArray("bundledCategories").rows().firstOrNull {
        it.optString("id") == category.optString("id") && it.optString("native_source_key") == key
    }?.optString("category_image")?.takeIf { it.startsWith("/offline-assets/tenant-bootstrap/") }
}

// Match live artwork to the exact asset bundled at build time, not merely its position.
private fun bannerSourceKey(path: String): String =
    java.security.MessageDigest.getInstance("SHA-256").digest(path.trim().toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

private fun bundledBannerPath(catalog: JSONObject, path: String): String? {
    if (path.startsWith("/offline-assets/tenant-bootstrap/")) return path
    val key = bannerSourceKey(path)
    return catalog.optJSONArray("bundledBanners").rows().firstOrNull { it.optString("source_key") == key }
        ?.optString("banner_image")?.takeIf { it.startsWith("/offline-assets/tenant-bootstrap/") }
}

private val bannerBitmaps = object : LruCache<String, ImageBitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}
private fun bannerCacheKey(path: String, bundled: String?, limit: Int): String =
    bannerSourceKey(path) + ":" + bundled.orEmpty() + ":" + limit

private fun loadBannerBitmap(context: android.content.Context, path: String, bundled: String?, limit: Int, network: Boolean): ImageBitmap? {
    val key = bannerCacheKey(path, bundled, limit)
    bannerBitmaps.get(key)?.let { return it }
    val bitmap = bundled?.removePrefix("/")?.let { decodeAsset(context.assets, it, limit) }
        ?: when {
            path.startsWith("https://") -> decodeRemoteImage(context, path, limit, network)
            path.startsWith("/storage/") -> decodeRemoteImage(context, "https://iftinagents.com" + path, limit, network)
            path.startsWith("data:image/") && path.substringBefore(',').endsWith(";base64") && path.length <= 6 * 1024 * 1024 -> runCatching {
                val bytes = android.util.Base64.decode(path.substringAfter(','), android.util.Base64.DEFAULT)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > limit * 2 && sample < 1024) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
            else -> null
        }
    if (bitmap != null) bannerBitmaps.put(key, bitmap)
    return bitmap
}

internal fun warmStorefrontBanner(context: android.content.Context, catalog: JSONObject) {
    val first = catalog.optJSONArray("banners").rows().firstOrNull {
        !it.optString("media_type").equals("video", true) && it.optString("banner_image").isNotBlank()
    } ?: return
    val path = first.optString("banner_image")
    val limit = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
    loadBannerBitmap(context, path, bundledBannerPath(catalog, path), limit, false)
}

@Composable
private fun NativeBannerImage(catalog: JSONObject, path: String, online: Boolean, primary: Color) {
    val context = LocalContext.current
    val limit = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
    val bundled = remember(catalog, path) { bundledBannerPath(catalog, path) }
    val cacheKey = remember(path, bundled, limit) { bannerCacheKey(path, bundled, limit) }
    var bitmap by remember(cacheKey) { mutableStateOf(bannerBitmaps.get(cacheKey)) }
    LaunchedEffect(cacheKey, online) {
        if (bitmap == null) {
            repeat(if (online) 3 else 1) { attempt ->
                if (bitmap != null) return@LaunchedEffect
                if (attempt > 0) delay(1500L * attempt)
                bitmap = withContext(Dispatchers.IO) { loadBannerBitmap(context, path, bundled, limit, online) }
            }
        }
    }
    val image = bitmap
    // Match the tenant storefront RotatingBanner: fixed 2.5:1, max height 320dp, object-cover.
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val bannerHeight = (maxWidth / 2.5f).coerceAtMost(320.dp)
        Box(Modifier.fillMaxWidth().height(bannerHeight).clip(RoundedCornerShape(19.dp))
            .background(primary.copy(alpha = .06f)), contentAlignment = Alignment.Center) {
            if (image != null) Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else if (online) CircularProgressIndicator(Modifier.size(22.dp), color = primary, strokeWidth = 2.dp)
        }
    }
}

// Public image assets are cached by URL with a bounded on-device cache.
private fun decodeRemoteImage(context: android.content.Context, url: String, limit: Int, allowNetwork: Boolean = true): ImageBitmap? = runCatching {
    val parsed = android.net.Uri.parse(url)
    if (parsed.scheme != "https" || parsed.host.isNullOrBlank() || parsed.userInfo != null) return@runCatching null
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
    val folder = java.io.File(context.cacheDir, "storefront-media").apply { mkdirs() }
    val file = java.io.File(folder, digest)
    if (!file.exists() && allowNetwork && connectedNow(context)) {
        val temp = java.io.File.createTempFile("asset-", ".tmp", folder)
        val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        try {
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.instanceFollowRedirects = false
            if (conn.responseCode != 200 || conn.contentType?.startsWith("image/") != true) return@runCatching null
            conn.inputStream.use { input -> temp.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > 8 * 1024 * 1024) throw java.io.IOException("Image too large")
                    output.write(buffer, 0, count)
                }
            } }
            temp.renameTo(file)
        } finally { conn.disconnect(); temp.delete() }
    }
    if (!file.exists()) return@runCatching null
    file.setLastModified(System.currentTimeMillis())
    var size = folder.listFiles()?.sumOf { it.length() } ?: 0L
    folder.listFiles()?.sortedBy { it.lastModified() }?.forEach {
        if (size > 32L * 1024 * 1024 && it != file && !it.name.endsWith(".tmp")) {
            val bytes = it.length()
            if (it.delete()) size -= bytes
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        val svg = if (file.length() <= 4 * 1024 * 1024) decodeSvgImage(file.readBytes(), limit) else null
        if (svg == null) file.delete()
        return@runCatching svg
    }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > limit * 2 && sample < 1024) sample *= 2
    BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

// Android BitmapFactory cannot decode SVG; category artwork may legitimately be SVG.
private fun decodeSvgImage(bytes: ByteArray, limit: Int): ImageBitmap? = runCatching {
    if (bytes.isEmpty() || bytes.size > 4 * 1024 * 1024) return@runCatching null
    val source = bytes.toString(Charsets.UTF_8)
    if (!source.take(4096).contains("<svg", ignoreCase = true) ||
        source.contains("<!DOCTYPE", ignoreCase = true) || source.contains("<!ENTITY", ignoreCase = true)) return@runCatching null
    val svg = com.caverock.androidsvg.SVG.getFromString(source)
    val size = limit.coerceIn(1, 1024)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(bitmap).drawPicture(svg.renderToPicture(size, size))
    bitmap.asImageBitmap()
}.getOrNull()

// Never-evicted cache for small logos only (header, provider, payment):
// a handful of tiny bitmaps, so the logo always shows after navigation.
private val pinnedStorefrontImages = java.util.concurrent.ConcurrentHashMap<String, ImageBitmap>()

private val storefrontImages = object : LruCache<String, ImageBitmap>(6 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}

private fun decodeAsset(assets: AssetManager, path: String, limit: Int): ImageBitmap? {
    val key = "$path:$limit"
    storefrontImages.get(key)?.let { return it }
    val bitmap = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        assets.open(path).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return@runCatching assets.open(path).use { input ->
                val bytes = input.readBytes()
                decodeSvgImage(bytes, limit)
            }
        }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= limit) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        assets.open(path).use { BitmapFactory.decodeStream(it, null, options)?.asImageBitmap() }
    }.getOrNull() ?: return null
    storefrontImages.put(key, bitmap)
    return bitmap
}

internal fun providerLogo(name: String): String? = when (name.lowercase()) {
    "somtel", "amtel" -> "logos/${name.lowercase()}.png"
    "hormuud", "somnet", "somlink" -> "logos/${name.lowercase()}.jpg"
    else -> null
}

private fun providerColor(name: String, border: Boolean = false): Color = when (name.lowercase()) {
    "hormuud" -> if (border) Color(0xFF1DAF50) else Color(0xFF00C742)
    "somnet" -> if (border) Color(0xFF3A94D4) else Color(0xFF208FFA)
    "somtel" -> if (border) Color(0xFFF9C814) else Color(0xFFFFCC33)
    "amtel" -> if (border) Color(0xFFE63232) else Color(0xFFEF4444)
    "somlink" -> if (border) Color(0xFF8035B9) else Color(0xFF9826B0)
    else -> Color(0xFF450066)
}

internal fun themeColor(value: String, fallback: Color): Color {
    if (value.startsWith("#")) return runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(fallback)
    val normalized = value.removePrefix("hsl(").removeSuffix(")").replace(",", " ").trim()
    val parts = normalized.split(Regex("\\s+")).map { it.removeSuffix("%").toFloatOrNull() }
    if (parts.size != 3) return fallback
    val hue = parts[0] ?: return fallback
    val saturation = parts[1] ?: return fallback
    val lightness = parts[2] ?: return fallback
    if (hue !in 0f..360f || saturation !in 0f..100f || lightness !in 0f..100f) return fallback
    return Color.hsl(hue, saturation / 100f, lightness / 100f)
}

@Composable
internal fun TenantNotice(message: String, color: Color) {
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(color.copy(alpha = .07f))
        .border(1.dp, color.copy(alpha = .18f), shape).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = color)
        Text(message, Modifier.weight(1f), color = color, fontSize = 13.sp, lineHeight = 20.sp)
    }
}

@Composable
internal fun TenantFeedback(icon: ImageVector, title: String, description: String, primary: Color,
    actionLabel: String? = null, action: (() -> Unit)? = null) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Color.White,
        border = BorderStroke(1.dp, Color(0xFFE5E7EB))) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(56.dp).background(primary.copy(alpha = .10f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(28.dp), tint = primary)
            }
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(description, fontSize = 13.sp, lineHeight = 20.sp, color = Color(0xFF64748B), textAlign = TextAlign.Center)
            if (actionLabel != null && action != null) Button(onClick = action, shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = Color.White)) {
                Text(actionLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun NotificationsPage(rows: List<JSONObject>?, failed: Boolean, primary: Color,
    seen: Set<String>, keyOf: (JSONObject) -> String, onSeen: (Collection<String>) -> Unit,
    onRetry: () -> Unit, bigText: Boolean) {
    val scale = if (bigText) 1.18f else 1f
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var detailKey by rememberSaveable { mutableStateOf<String?>(null) }
    val unread = rows?.count { keyOf(it) !in seen } ?: 0
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Ogeysiisyada", fontSize = (24 * scale).sp, fontWeight = FontWeight.Bold, color = Color(0xFF122922))
                Text(if (unread > 0) "$unread aan la akhrin" else "Dhammaan waad akhriday",
                    fontSize = (13 * scale).sp, color = Color(0xFF62766E))
            }
            TextButton(onClick = { rows?.let { onSeen(it.map(keyOf)) } }, enabled = unread > 0) {
                Icon(Icons.Outlined.DoneAll, null, Modifier.size(17.dp),
                    tint = if (unread > 0) Color(0xFF006C4B) else Color(0xFF9DB8AD))
                Spacer(Modifier.width(5.dp))
                Text("Dhammaan akhri", color = if (unread > 0) Color(0xFF006C4B) else Color(0xFF9DB8AD),
                    fontWeight = FontWeight.SemiBold, fontSize = (13 * scale).sp)
            }
        }
        // The notifications table carries no type field, so the prototype's
        // "Dalabyada" tab has no honest data behind it and is not shown.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Dhammaan", "Aan la akhrin").forEachIndexed { index, label ->
                val active = tab == index
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .background(if (active) Color(0xFF006D4A) else Color.White)
                        .clickable { tab = index }.padding(vertical = 9.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, fontSize = (13 * scale).sp, fontWeight = FontWeight.SemiBold,
                        color = if (active) Color.White else Color(0xFF61736D))
                }
            }
        }
        when {
            failed -> TenantFeedback(Icons.Outlined.WifiOff, "Fariimaha lama soo qaadi karin", "Hubi internet-kaaga oo mar kale isku day.", primary, "Dib u isku day", onRetry)
            rows == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(top = 48.dp).size(32.dp), color = primary)
            else -> {
                val visible = rows.filter { tab == 0 || keyOf(it) !in seen }
                if (visible.isEmpty()) Column(
                    Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Outlined.Notifications, null, tint = Color(0xFF62766E), modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(if (tab == 1) "Ma jiraan ogeysiisyo aan la akhrin." else "Weli fariin kuma jirto",
                        fontSize = (17 * scale).sp, color = Color(0xFF62766E), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text("Waxaad halkan ka arki doontaa fariimaha cusub", fontSize = (14 * scale).sp,
                        color = Color(0xFF62766E), textAlign = TextAlign.Center)
                }
                var lastGroup = ""
                visible.forEach { notification ->
                    val group = notificationGroup(notification.optString("created_at"))
                    if (group != lastGroup) {
                        lastGroup = group
                        Text(group, fontSize = (13 * scale).sp, fontWeight = FontWeight.Bold, color = Color(0xFF62766E),
                            modifier = Modifier.padding(top = 6.dp))
                    }
                    val isUnread = keyOf(notification) !in seen
                    Surface(
                        onClick = { onSeen(listOf(keyOf(notification))); detailKey = keyOf(notification) },
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White, shadowElevation = 1.dp,
                        border = BorderStroke(1.dp, if (isUnread) Color(0xFFBCE5D3) else Color(0xFFE6EEEA))
                    ) {
                        Row(Modifier.fillMaxWidth().padding(15.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(41.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFE5F7EE)),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Notifications, null, tint = Color(0xFF00764E), modifier = Modifier.size(21.dp))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    if (isUnread) Box(Modifier.size(7.dp).background(Color(0xFF009962), CircleShape))
                                    Text(notification.optString("title"), Modifier.weight(1f),
                                        fontWeight = if (isUnread) FontWeight.Bold else FontWeight.SemiBold,
                                        fontSize = (14 * scale).sp, color = Color(0xFF122922))
                                    Text(notificationTime(notification.optString("created_at")),
                                        fontSize = (12 * scale).sp, color = Color(0xFF62766E))
                                }
                                Text(notification.optString("message"), fontSize = (12 * scale).sp,
                                    lineHeight = (18 * scale).sp, color = Color(0xFF61736D))
                                Text(if (isUnread) "Aan la akhrin" else "Ogeysiis", fontSize = (11 * scale).sp,
                                    fontWeight = FontWeight.SemiBold, color = Color(0xFF00764E),
                                    modifier = Modifier.padding(top = 7.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    val detail = rows?.firstOrNull { keyOf(it) == detailKey }
    if (detail != null) XirmoSheet(detail.optString("title").ifBlank { "Ogeysiis" }, { detailKey = null }) {
        Text(notificationDate(detail.optString("created_at")), fontSize = (13 * scale).sp, color = Color(0xFF62766E))
        Text(detail.optString("message"), fontSize = (15 * scale).sp, lineHeight = (22 * scale).sp, color = Color(0xFF122922))
        Button(onClick = { detailKey = null }, modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006C4B), contentColor = Color.White)) {
            Text("Xir", fontWeight = FontWeight.Bold)
        }
    }
}

private fun notificationGroup(raw: String): String {
    val day = raw.take(10)
    val today = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
    val yesterday = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
        .format(java.util.Date(System.currentTimeMillis() - 24L * 60 * 60 * 1000))
    return when (day) {
        today -> "Maanta"
        yesterday -> "Shalay"
        else -> day.split("-").takeIf { it.size == 3 }?.reversed()?.joinToString("/") ?: day
    }
}

private fun notificationTime(raw: String): String =
    raw.replace('T', ' ').substringAfter(" ", "").take(5)

private fun notificationDate(raw: String): String {
    val normalized = raw.replace(' ', 'T')
    val date = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
        timeZone = java.util.TimeZone.getTimeZone("UTC")
        isLenient = false
    }.parse(normalized.take(19), java.text.ParsePosition(0)) ?: return raw
    return java.text.SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.US).format(date)
}

private fun openExternal(context: android.content.Context, intent: android.content.Intent): Boolean = try {
    context.startActivity(intent)
    true
} catch (_: android.content.ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

@Composable
private fun HomeLink(icon: ImageVector, title: String, subtitle: String, trailing: String, primary: Color, tinted: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().shadow(2.dp, shape).clip(shape).background(Color.White)
        .border(1.dp, Color(0xFFE4EBE7), shape).clickable(onClick = onClick).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(primary.copy(alpha = .10f)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = primary, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, color = Color(0xFF122922))
            Text(subtitle, fontSize = 12.sp, color = Color(0xFF62766E))
        }
        Text(trailing, color = primary, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TenantSettings(tenant: JSONObject, primary: Color, signedInPhone: String,
    openSupport: (Boolean) -> Unit, bigText: Boolean, onBigTextChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val name = tenant.optString("name")
    val tenantId = tenant.getString("id")
    val scale = if (bigText) 1.18f else 1f
    var error by remember { mutableStateOf(false) }
    var aboutOpen by rememberSaveable { mutableStateOf(false) }
    fun launch(intent: android.content.Intent) {
        try {
            context.startActivity(intent)
            error = false
        } catch (_: android.content.ActivityNotFoundException) {
            error = true
        }
    }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    fun logout() {
        context.getSharedPreferences("offline-numbers", android.content.Context.MODE_PRIVATE).edit()
            .remove("$tenantId:sender").remove("$tenantId:receiver").remove("$tenantId:registered").apply()
        context.getSharedPreferences("storefront-phone", android.content.Context.MODE_PRIVATE)
            .edit().remove(tenantId).apply()
    }
    // Demo Dejinta toggles, persisted on this device. Qoraal weyn scales the
    // Dejinta and Ogeysiisyada text; the notification toggles are stored
    // preferences only and do not yet gate push delivery.
    val prefs = remember(tenantId) { context.getSharedPreferences("xirmo-settings", android.content.Context.MODE_PRIVATE) }
    var ordersPref by remember(tenantId) { mutableStateOf(prefs.getBoolean("$tenantId:pref_orders", true)) }
    var offersPref by remember(tenantId) { mutableStateOf(prefs.getBoolean("$tenantId:pref_offers", true)) }
    var soundPref by remember(tenantId) { mutableStateOf(prefs.getBoolean("$tenantId:pref_sound", false)) }
    fun savePref(key: String, value: Boolean) { prefs.edit().putBoolean("$tenantId:$key", value).apply() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 17.dp, end = 17.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "title") { Text("Dejinta", fontSize = (24 * scale).sp, fontWeight = FontWeight.Bold, color = Color(0xFF122922)) }
        // Identity: what the demo Dejinta was missing from Profile.
        item(key = "identity") { Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp))
                .background(remember { Brush.linearGradient(listOf(Color(0xFF054637), Color(0xFF00895A))) }).padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(55.dp).clip(RoundedCornerShape(13.dp)).background(Color.White).padding(5.dp), contentAlignment = Alignment.Center) {
                StorefrontImage(tenant.optString("logo_url"), Modifier.fillMaxSize(),
                    fallback = "tenant-login-logo.png", crop = true, decodeWidthDp = 64)
            }
            Column(Modifier.weight(1f)) {
                Text(name, fontWeight = FontWeight.Bold, fontSize = (17 * scale).sp, color = Color.White)
                Text("Adeegga Xirmo", fontSize = (13 * scale).sp, color = Color(0xFFDAF5E7))
                if (signedInPhone.isNotBlank()) Row(
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("+252 $signedInPhone", fontSize = (13 * scale).sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    Icon(Icons.Outlined.VerifiedUser, "Verified Account", tint = Color(0xFFBAF9CB), modifier = Modifier.size(16.dp))
                    Text("Verified Account", fontSize = (12 * scale).sp, color = Color(0xFFDAF5E7))
                }
            }
        } }
        item(key = "notif") { Column { SettingsGroupTitle("Ogeysiisyada", scale)
        SettingsBlock {
            SettingsToggle(Icons.Outlined.ReceiptLong, "Dalabyada", "La soco dalabkaaga", Color(0xFF007550), ordersPref, scale) {
                ordersPref = it; savePref("pref_orders", it)
            }
            SettingsDivider()
            SettingsToggle(Icons.Outlined.Campaign, "Dalacsiinta", "Qiimo-dhimis iyo xirmooyin cusub", Color(0xFF6840AC), offersPref, scale) {
                offersPref = it; savePref("pref_offers", it)
            }
            SettingsDivider()
            SettingsToggle(Icons.Outlined.VolumeUp, "Codka", "Codka ogeysiisyada", Color(0xFF996009), soundPref, scale) {
                soundPref = it; savePref("pref_sound", it)
            }
        } } }
        item(key = "look") { Column { SettingsGroupTitle("Muuqaalka", scale)
        SettingsBlock {
            SettingsToggle(Icons.Outlined.TextFields, "Qoraal weyn", "Ogeysiisyada iyo dejinta", Color(0xFF236BAC), bigText, scale, onBigTextChange)
        } } }
        item(key = "help") { Column { SettingsGroupTitle("Caawinta iyo xogta", scale)
        SettingsBlock {
        ProfileOption("Taageero — WhatsApp", Icons.Outlined.ChatBubbleOutline, primary) { openSupport(true) }
        SettingsDivider()
        ProfileOption("Taageero — Wac maamulka", Icons.Outlined.Call, primary) { openSupport(false) }
        SettingsDivider()
        ProfileOption("Ku saabsan app-ka", Icons.Outlined.Info, primary) { aboutOpen = true }
        SettingsDivider()
        ProfileOption("Qiimey $name App", Icons.Outlined.Star, primary) {
            val packageId = tenant.optString("play_package_id")
            if (packageId.isBlank()) error = true
            else launch(android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("https://play.google.com/store/apps/details?id=$packageId")))
        }
        SettingsDivider()
        ProfileOption("Lawadaag Asxaabtaada", Icons.Outlined.Share, primary) {
            val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, name)
                putExtra(android.content.Intent.EXTRA_TEXT, "Soo degso $name App - Internet bundles iibso si fudud!\nhttps://iftinagents.com/t/${tenant.optString("slug", "ayaan")}")
            }
            launch(android.content.Intent.createChooser(share, null))
        }
        val danger = MaterialTheme.colorScheme.error
        SettingsDivider()
        ProfileOption("Log Out", Icons.Outlined.Logout, danger, destructive = true, action = ::logout)
        SettingsDivider()
        ProfileOption("Delete Account", Icons.Outlined.DeleteOutline, danger, destructive = true) { confirmDelete = true }
        } } }
        item(key = "iftin") { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        StorefrontImage("", Modifier.padding(top = 10.dp).width(150.dp).height(52.dp)
            .clickable { launch(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://iftindigital.com/"))) },
            fallback = "iftin-digital-solutions-logo.png", decodeWidthDp = 150)
        } }
        item(key = "note") { Text("Dejintani qalabkan ayay ku kaydsan tahay.", Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center, fontSize = (12 * scale).sp, color = Color(0xFF62766E)) }
        if (error) item(key = "error") { TenantNotice("Ficilka lama furi karin. Mar kale isku day.", Color(0xFFB91C1C)) }
    }
    if (aboutOpen) XirmoSheet(name, { aboutOpen = false }) {
        Text("Xirmo · Iftin Digital Solutions", fontSize = (15 * scale).sp, color = Color(0xFF122922))
        Text("Adeegga Xirmo ee $name.", fontSize = (13 * scale).sp, color = Color(0xFF62766E))
        Button(onClick = { aboutOpen = false }, modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006C4B), contentColor = Color.White)) {
            Text("Xir", fontWeight = FontWeight.Bold)
        }
    }
    if (confirmDelete) Dialog(onDismissRequest = { confirmDelete = false }) {
        Surface(Modifier.fillMaxWidth().widthIn(max = 384.dp), shape = RoundedCornerShape(24.dp), color = Color.White) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Ma hubtaa in aad tirtirayso account-ka?", fontSize = 20.sp, lineHeight = 27.sp,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Color(0xFF202124))
                Text("Ma hubtaa inaad ka tirtirto xogta account-ka qalabkan?", fontSize = 14.sp,
                    lineHeight = 21.sp, textAlign = TextAlign.Center, color = Color(0xFF64748B))
                Button(onClick = {
                    val offline = context.getSharedPreferences("offline-numbers", android.content.Context.MODE_PRIVATE)
                    val edit = offline.edit()
                    offline.all.keys.filter { it.startsWith("$tenantId:") }.forEach { edit.remove(it) }
                    edit.apply()
                    confirmDelete = false
                    logout()
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626), contentColor = Color.White)) {
                    Text("Delete Account", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(onClick = { confirmDelete = false }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp)) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun SettingsGroupTitle(title: String, scale: Float) {
    Text(title, fontSize = (13 * scale).sp, fontWeight = FontWeight.Bold, color = Color(0xFF62766E),
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
}

// Prototype .block: one white grouped block, rows divided by hairlines.
@Composable
private fun SettingsBlock(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White)
        .padding(horizontal = 14.dp)) { content() }
}

@Composable
private fun SettingsDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFEAF0ED)))
}

@Composable
private fun SettingsToggle(icon: ImageVector, title: String, subtitle: String, tone: Color,
    checked: Boolean, scale: Float, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(41.dp).clip(RoundedCornerShape(14.dp)).background(tone.copy(alpha = .12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tone, modifier = Modifier.size(21.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = (14 * scale).sp, color = Color(0xFF122922))
            Text(subtitle, fontSize = (12 * scale).sp, color = Color(0xFF61736D))
        }
        // Prototype .control: 41x24 pill, 18px knob.
        Box(Modifier.size(41.dp, 24.dp).clip(RoundedCornerShape(20.dp))
            .background(if (checked) Color(0xFF008957) else Color(0xFFC4CFCB)).padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(18.dp).background(Color.White, CircleShape))
        }
    }
}

@Composable
private fun ProfileOption(label: String, icon: ImageVector, primary: Color, destructive: Boolean = false, action: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = action).padding(vertical = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(41.dp)
            .clip(RoundedCornerShape(14.dp)).background(if (destructive) Color(0xFFFFEAED) else Color(0xFFE5F7EE)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (destructive) Color(0xFFB52D3F) else Color(0xFF00764E), modifier = Modifier.size(21.dp))
        }
        Text(label, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            color = if (destructive) Color(0xFFB52D3F) else Color(0xFF122922))
        Icon(Icons.Outlined.ChevronRight, null, tint = Color(0xFF81948D), modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun PopularPackageRow(featured: JSONObject, providers: List<JSONObject>, primary: Color, usesShillings: Boolean, onClick: () -> Unit) {
    val provider = providers.firstOrNull { it.optString("id") == featured.optString("provider_id") }
    val network = featured.optString("provider_name")
    val name = featured.optString("package_name")
    val price = featured.optDouble("selling_price")
    val cost = featured.optDouble("cost_price").takeIf {
        !usesShillings && featured.opt("hide_cost_price") == false && it.isFinite() && it >= 0.0
    }
    // Prototype .line: flat row, bottom divider, no card.
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(43.dp).clip(RoundedCornerShape(14.dp)).background(Color.White)
            .border(1.dp, Color(0xFFEDF2EF), RoundedCornerShape(14.dp)).padding(4.dp),
            contentAlignment = Alignment.Center) {
            StorefrontImage(provider?.optString("provider_logo") ?: featured.optString("provider_logo"),
                Modifier.fillMaxSize(), providerLogo(network))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name.ifBlank { featured.optString("data_amount") }, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = Color(0xFF122922), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val details = listOf(network, featured.optString("validity_days").ifBlank { featured.optString("data_amount") })
                .map { it.trim() }.filter { it.isNotEmpty() && it != "null" }.distinct().joinToString(" · ")
            if (details.isNotBlank()) Text(details, fontSize = 12.sp, color = Color(0xFF62766E),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (cost != null) Text(
            String.format(Locale.US, if (cost > 0 && cost < .10) "$%.4f" else "$%.2f", cost).trimEnd('0').trimEnd('.'),
            color = Color(0xFFB91C31), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
        if (price.isFinite() && price > 0) Text(
            String.format(Locale.US, if (usesShillings) "Sh%,.0f" else if (price < .10) "$%.4f" else "$%.2f", price)
                .let { if (usesShillings) it else it.trimEnd('0').trimEnd('.') },
            fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF006B43))
        Icon(Icons.Outlined.ChevronRight, null, tint = Color(0xFF62766E), modifier = Modifier.size(18.dp))
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFEAF0ED)))
}
internal fun paymentSenderPrefixes(payment: JSONObject): List<String> {
    val raw = payment.optString("prefix_code").trim()
    if (Regex("""[0-9]{2}(?:[\s,]+[0-9]{2})*""").matches(raw)) {
        return raw.split(Regex("""[\s,]+""")).distinct()
    }
    val name = payment.optString("provider_name").lowercase(Locale.ROOT)
    return when {
        name.contains("hormuud") || name.contains("evc") -> listOf("61", "77")
        name.contains("somtel") || name.contains("edahab") || name.contains("e-dahab") || name.contains("e dahab") -> listOf("62")
        name.contains("somnet") || name.contains("jeeb") -> listOf("68")
        name.contains("somlink") -> listOf("64")
        name.contains("amtel") -> listOf("71")
        name.contains("telesom") || name.contains("zaad") -> listOf("63")
        name.contains("golis") || name.contains("sahal") -> listOf("90", "85")
        name.contains("nationlink") || name.contains("nation link") -> listOf("67", "69")
        else -> emptyList()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TenantOffer(pack: JSONObject, primary: Color, providerName: String, providerLogoPath: String,
    usesShillings: Boolean, rewardPoints: Double, featured: Boolean, buy: () -> Unit) {
    val price = pack.optDouble("selling_price")
    val old = when {
        usesShillings -> pack.optDouble("original_price_sh")
        pack.opt("hide_cost_price") == false -> pack.optDouble("cost_price")
        else -> Double.NaN
    }
    val discounted = old.isFinite() && old > price && price > 0
    fun money(n: Double) = if (usesShillings) String.format(Locale.US, "Sh%,.0f", n)
        else "$" + java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()
    val shape = RoundedCornerShape(19.dp)
    val (deep, brand) = providerGradient(providerName, primary)
    val ink = tenantBarContentColor(brand)
    val validity = pack.optString("validity_days").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
    val packageName = pack.optString("package_name").trim()
    Column(Modifier.fillMaxWidth().shadow(2.dp, shape).clip(shape).background(Color.White)
        .border(if (featured) 2.dp else 1.dp, if (featured) primary else Color(0xFFE1EBE5), shape).clickable(onClick = buy)) {
        // Xirmo gradient face with the provider's own colours.
        Column(
            Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(deep, brand)))
                .heightIn(min = 104.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).padding(3.dp),
                    contentAlignment = Alignment.Center) {
                    StorefrontImage(providerLogoPath, Modifier.fillMaxSize(), providerLogo(providerName))
                }
                Text(providerName, Modifier.weight(1f), color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Outlined.ChevronRight, null, tint = ink, modifier = Modifier.size(16.dp))
            }
            // Saabir: big title = package name, subtitle = duration.
            // Long names never wrap to 2 lines: single line, marquee-scrolls
            // only when it overflows (basicMarquee is static when it fits).
            val faceTitle = packageName.ifBlank { validity }
            Text(faceTitle, color = ink, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 22.sp,
                maxLines = 1, softWrap = false,
                modifier = Modifier.fillMaxWidth().basicMarquee(
                    iterations = Int.MAX_VALUE, initialDelayMillis = 1000,
                    velocity = 35.dp))
            val faceSub = listOf(validity, pack.optString("data_amount"))
                .map { it.trim() }.filter { it.isNotEmpty() && it != "null" && it != faceTitle }
                .distinct().joinToString(" · ")
            if (faceSub.isNotBlank()) Text(faceSub, color = ink.copy(alpha = .92f), fontSize = 12.sp, lineHeight = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(money(price), color = Color(0xFF122922), fontWeight = FontWeight.Bold, fontSize = 23.sp)
                if (discounted || (!usesShillings && old.isFinite() && old >= 0))
                    Text(money(old), color = Color(0xFFB91C31), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
            }
            if (rewardPoints.isFinite() && rewardPoints > 0)
                Text("+${java.math.BigDecimal.valueOf(rewardPoints).stripTrailingZeros().toPlainString()} Points",
                    color = Color(0xFF935300), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PaymentSkeleton(count: Int) {
    val pulse = remember { androidx.compose.animation.core.Animatable(.45f) }
    LaunchedEffect(pulse) {
        pulse.animateTo(1f, androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween<Float>(750),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse))
    }
    val fill = Color(0xFFE3DFEA).copy(alpha = pulse.value)
    repeat(count) {
        Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp, 48.dp).background(fill, RoundedCornerShape(9.dp)))
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(if (it % 2 == 0) 78.dp else 54.dp, 15.dp).background(fill, RoundedCornerShape(6.dp)))
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(24.dp).border(2.dp, fill, androidx.compose.foundation.shape.CircleShape))
        }
    }
}

internal fun offlineReceiverNetwork(receiver: String, hargeisa: Boolean): String? {
    if (receiver.length != 9 || receiver.any { it !in '0'..'9' }) return null
    val prefix = receiver.take(2)
    if (hargeisa) return when (prefix) { "65" -> "Somtel"; "63" -> "Telesom"; else -> null }
    return when (prefix) {
        "61", "77" -> "Hormuud"
        "68" -> "Somnet"
        "62" -> "Somtel"
        "71" -> "Amtel"
        "64" -> "Somlink"
        else -> null
    }
}
