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
import androidx.compose.material.icons.outlined.SmartToy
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
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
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
    var assistant by remember { mutableStateOf(false) }
    var support by remember { mutableStateOf(false) }
    val flags = catalog.optJSONObject("nativeFeatures")
    val aiEnabled = flags?.optBoolean("ai_chatbot", true) ?: true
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
        }
    }
    val useAvailablePackages = featured.isEmpty()
    val popular = if (useAvailablePackages) remember(catalog) {
        providers.flatMap { provider ->
            val id = provider.getString("id")
            visiblePackages(id).map { pack ->
                JSONObject(pack.toString())
                    .put("package_id", pack.getString("id"))
                    .put("provider_id", id)
                    .put("provider_name", provider.optString("provider_name"))
            }
        }.take(6)
    } else featured
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var offline by rememberSaveable { mutableStateOf(false) }
    var offlineSetup by rememberSaveable(tenantId,signedInPhone) {
        mutableStateOf(context.getSharedPreferences("storefront-phone", android.content.Context.MODE_PRIVATE)
            .getBoolean("$tenantId:offline-onboarding",false))
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var purchaseId by rememberSaveable { mutableStateOf<String?>(null) }
    var offlinePurchaseId by remember { mutableStateOf<String?>(null) }
    val provider = providers.firstOrNull { it.optString("id") == providerId }
    val providerName = provider?.optString("provider_name").orEmpty()
    val brand = providerColor(providerName)
    val categories = remember(catalog, providerId) {
        catalog.optJSONArray("categories").rows().filter { it.optString("provider_id") == providerId }
    }
    val category = categories.firstOrNull { it.optString("id") == categoryId }
    val showPackages = category != null || (provider != null && categories.isEmpty())
    val packages = remember(catalog, providerId, categoryId, category) {
        visiblePackages(providerId.orEmpty())
            .filter { category == null || it.optString("category_id") == categoryId }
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
    val purchase = if (offline) null else packages.firstOrNull { it.optString("id") == purchaseId && !it.optBoolean("is_discovery_root") && (it.optString("selling_price").toBigDecimalOrNull()?.signum() ?: 0) > 0 }
    val offlinePurchase = if (offline) packages.firstOrNull { it.optString("id") == offlinePurchaseId && !it.optBoolean("is_discovery_root") && (it.optString("selling_price").toBigDecimalOrNull()?.signum() ?: 0) > 0 } else null
    LaunchedEffect(catalog, purchaseId, offlinePurchaseId) {
        if (purchaseId != null && purchase == null) purchaseId = null
        if (offlinePurchaseId != null && offlinePurchase == null) offlinePurchaseId = null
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
            purchaseId = pack.getString("id")
        }
    }

    fun back() {
        when {
            offlinePurchaseId != null -> offlinePurchaseId = null
            purchaseId != null -> purchaseId = null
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
    LaunchedEffect(offlineEnabled, aiEnabled) {
        if (!aiEnabled) assistant = false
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
    val home = providerId == null && tab == 0 && !offline && !offlineSetup && purchase == null
    if (home && assistant && aiEnabled) AssistantBox(tenant, online, primary, ::openSupport) { assistant=false }
    LaunchedEffect(home) { if (!home) { support=false; assistant=false } }
    BackHandler(home && support) { support=false }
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
    val titleTint = headerContent
    val screenStates = rememberSaveableStateHolder()
    val screenKey = listOf(providerId, categoryId, offline, tab, purchase != null).joinToString("|")
    if (offlinePurchase != null && offlineEnabled) {
        key(offlinePurchaseId) {
            OfflinePurchaseDialog(catalog, offlinePurchase, providerId.orEmpty(), brand, usesShillings) { offlinePurchaseId = null }
        }
    }
    Column(Modifier.fillMaxSize().background(if (purchase != null) Color(0xFFEFEFEF) else Color(0xFFFAF9FB))) {
        Row(
            Modifier.fillMaxWidth().background(primary)
                .heightIn(min = if (showPackages) 76.dp else 56.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (providerId != null || offline || offlineSetup || tab != 0) {
                TextButton(onClick = { back() }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(40.dp)) {
                    Icon(Icons.Outlined.ArrowBack, "Dib u noqo", tint = titleTint)
                }
            }
            Column(Modifier.weight(1f), horizontalAlignment = if (tab == 3 || providerId == null) Alignment.Start else Alignment.CenterHorizontally) {
                Text(
                    when {
                        purchase != null -> "Dooro habka lacag bixinta"
                        tab == 1 -> "Dhaq dhaqaaqaaga"
                        tab == 2 -> "Notifications"
                        tab == 3 -> "+252$signedInPhone"
                        showPackages -> category?.optString("category_name") ?: providerName
                        provider != null -> "$name - $providerName"
                        offline || offlineSetup -> "Offline Mode"
                        else -> name
                    },
                    color = titleTint,
                    fontSize = if (tab in 1..3) 18.sp else if (providerId == null) 20.sp else 16.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (tab in 1..3) FontWeight.Medium else FontWeight.ExtraBold
                )
                if (tab == 3) Text("Verified Account", color = headerContent.copy(alpha = .70f), fontSize = 14.sp)
                if (showPackages && category != null) Text(providerName, color = titleTint.copy(alpha = .8f), fontSize = 14.sp)
            }
            if (providerId != null || offline || offlineSetup || tab != 0) Spacer(Modifier.width(40.dp)) 
                if (home) {
                    var voiceMuted by remember { mutableStateOf(NativeVoicePrompts.isMuted(context)) }
                    IconButton(onClick = {
                        voiceMuted = !voiceMuted
                        NativeVoicePrompts.setMuted(context, voiceMuted)
                        if (!voiceMuted) NativeVoicePrompts.replay(context)
                    }, modifier = Modifier.size(40.dp).background(Color.White.copy(.16f), CircleShape)) {
                        Icon(if (voiceMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                            if (voiceMuted) "Codka shid" else "Codka demi", tint = Color.White)
                    }
                    Spacer(Modifier.width(10.dp))
                    HelpButton(tenant,primary,::openSupport,false,{},callOnly=true)
                    if (aiEnabled) {
                        Spacer(Modifier.width(10.dp))
                        IconButton(onClick = { assistant=true },modifier=Modifier.size(40.dp).background(Color.White.copy(.16f),CircleShape)) {
                            Icon(androidx.compose.material.icons.Icons.Outlined.SmartToy,"Kaaliyaha AI",tint=Color.White)
                        }
                    }
                }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        screenStates.SaveableStateProvider(screenKey) {
            val listState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
            val featuredIndex = packages.indexOfFirst { it.optString("id") == featuredId }
            LaunchedEffect(featuredId, featuredIndex, showPackages, purchase, tab) {
                if (showPackages && featuredIndex >= 0 && purchase == null && tab == 0) {
                    listState.scrollToItem((if (grid) featuredIndex / 2 else featuredIndex) + 1)
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(if (grid) 0.dp else 16.dp).let { if (home) PaddingValues(start=16.dp,end=16.dp,top=16.dp,bottom=90.dp) else it },
                verticalArrangement = Arrangement.spacedBy(if (grid) 10.dp else 16.dp)
            ) {
                if (purchase != null) {
                    item { key(purchaseId) { PurchasePreview(catalog, purchase, providerId.orEmpty(), brand, loadPayments, false, signedInPhone, usesShillings) { purchaseId = null } } }
                } else if (tab == 2) {
                    item { NotificationsPage(tenant.getString("id"), primary, loadNotifications, catalogRevision) }
                } else if (tab == 3) {
                    item { TenantProfile(tenant, primary, ::openSupport) }
                } else if (tab == 1) {
                    item { CustomerOrders(tenant.getString("id"), primary = primary, providers = providers, usesShillings = usesShillings, onBrowse = { selectTab(0) }) }
                } else if (!showPackages) {
                    item { StorefrontBanners(catalog, primary) }
                    item {
                        Text(if (provider == null) "Dooro shirkada aa rabtid" else "Dooro Nooca Internet-ka", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    val labels = if (provider == null) providers else categories
                    val count = labels.size + if (provider == null && !offline && offlineEnabled) 1 else 0
                    items((count + 2) / 3) { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            repeat(3) { column ->
                                val index = row * 3 + column
                                val item = labels.getOrNull(index)
                                if (item == null && index >= count) {
                                    Spacer(Modifier.weight(1f))
                                } else {
                                    val label = item?.optString(if (provider == null) "provider_name" else "category_name") ?: "Offline Mode"
                                    val shape = RoundedCornerShape(if (provider == null) 16.dp else 8.dp)
                                    val color = if (provider == null) providerColor(label, border = true) else brand
                                    Column(
                                        Modifier.weight(1f).offlineEffect(home && !online && item != null, home && !online && item == null).height(if (provider == null) 100.dp else 112.dp)
                                            .clip(shape).background(if (item == null) primary else Color.White)
                                            .border(if (provider == null) 2.dp else 1.dp, if (item == null) primary else color, shape)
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
                                        if (item == null) Box(
                                            Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = .30f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Outlined.WifiOff, null, tint = Color.White, modifier = Modifier.size(24.dp))
                                        }
                                        else StorefrontImage(
                                            item.optString(if (provider == null) "provider_logo" else "category_image"),
                                            Modifier.size(if (provider == null) 56.dp else 48.dp),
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
                                            iconTint = color
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(label, modifier = if (provider != null) Modifier.fillMaxWidth().basicMarquee() else Modifier,
                                            fontSize = if (provider == null) 12.sp else 11.sp, fontWeight = FontWeight.SemiBold,
                                            textAlign = TextAlign.Center, color = if (item == null) Color.White else Color(0xFF16131C), maxLines = if (provider != null) 1 else 2)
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
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.TrendingUp, null, tint = primary, modifier = Modifier.size(20.dp))
                                Text(if (useAvailablePackages) "Xirmooyinka la heli karo" else "Xirmooyinka ugu Caansan", fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(12.dp))
                            Column(Modifier.offlineEffect(!online,false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (popular.isEmpty()) {
                                    Surface(shape = RoundedCornerShape(12.dp), color = Color.White,
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE7E2EC))) {
                                        Text("Weli xirmo caan ah lama dejin.", Modifier.fillMaxWidth().padding(16.dp), fontSize = 14.sp)
                                    }
                                }
                                popular.forEach { featured ->
                                    PopularPackageRow(featured, providers, primary, usesShillings) {
                                    if (!online) return@PopularPackageRow
                                        featuredId = featured.optString("package_id")
                                        categoryId = null
                                        selectProvider(featured.optString("provider_id"))
                                    }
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
                    val promotion = nativeConfig.optString("promotion_text").takeUnless { it == "null" || it.isBlank() }
                        ?: if (offlineEnabled) "$name ka iibso Internet adigoona qof wicin, waqti kasta, xitaa offline!" else "$name ka iibso Internet adigoona qof wicin, waqti kasta!"
                    if (grid) {
                        item { Text(promotion, Modifier.fillMaxWidth().background(primary.copy(alpha = .05f)).padding(14.dp),
                            color = Color(0xFF322B39), textAlign = TextAlign.Center, fontSize = 12.sp, lineHeight = 18.sp) }
                        packages.chunked(2).forEach { pair ->
                            item(key = pair.first().getString("id")) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    pair.forEach { pack ->
                                        Box(Modifier.weight(1f)) { TenantOffer(pack, primary, usesShillings, rewardPoints = rewardPoints(pack), featured = pack.optString("id") == featuredId) { choosePackage(pack) } }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        item { Spacer(Modifier.height(10.dp)) }
                    } else {
                    if (promotion.isNotBlank() && promotion != "null") item {
                        Text(promotion, Modifier.fillMaxWidth().background(primary.copy(alpha = .05f)).padding(12.dp).basicMarquee(),
                            maxLines = 1,
                            textAlign = TextAlign.Center, fontSize = 14.sp)
                    }
                    items(packages, key = { it.getString("id") }) { pack -> Box(Modifier.then(if (pack.optString("id") == featuredId) Modifier.border(2.dp, primary, RoundedCornerShape(12.dp)) else Modifier)) {
                            PackageCard(pack, brand, usesShillings, rewardPoints = rewardPoints(pack)) { choosePackage(pack) }
                        } }
                    }
                }
            }
        } 
            if (home) Box(Modifier.align(Alignment.BottomEnd).zIndex(10f).padding(16.dp)) {
                HelpButton(tenant,primary,::openSupport,support,{support=!support})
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
        if (purchase == null && !grid) StorefrontNavigation(tab, primary, ::selectTab)
    }
}

private data class StorefrontTab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val StorefrontTabs = listOf(
    StorefrontTab("Hoyga", Icons.Outlined.Home, Icons.Filled.Home),
    StorefrontTab("Dalabyada", Icons.Outlined.History, Icons.Filled.History),
    StorefrontTab("Ogeysiis", Icons.Outlined.Notifications, Icons.Filled.Notifications),
    StorefrontTab("Profile", Icons.Outlined.Person, Icons.Filled.Person)
)

private fun packageLabel(value: String): String =
    value.trim().takeUnless { it.equals("null", true) || it.matches(Regex("""(?i)0\s*(sms|mins?|minutes?)""")) }.orEmpty()

private fun tenantBarContentColor(primary: Color): Color =
    if (primary.luminance() > .76f) Color.Black else Color.White

@Composable
private fun StorefrontNavigation(tab: Int, primary: Color, onSelect: (Int) -> Unit) {
    val onBackground = tenantBarContentColor(primary)
    val capsule = onBackground
    val selectedIconTint = tenantBarContentColor(capsule)
    val inactiveTint = onBackground
    val selectedLabelTint = onBackground
    val bar = Modifier.background(primary)
    Row(Modifier.fillMaxWidth().then(bar).selectableGroup()
        .padding(horizontal = 6.dp, vertical = 6.dp)) {
        StorefrontTabs.forEachIndexed { index, item ->
            val active = tab == index
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) })
                    .padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    Modifier.size(56.dp, 32.dp).background(if (active) capsule else Color.Transparent,
                        RoundedCornerShape(50)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (active) item.selectedIcon else item.icon, contentDescription = null,
                        tint = if (active) selectedIconTint else inactiveTint, modifier = Modifier.size(23.dp))
                }
                Text(item.label, color = if (active) selectedLabelTint else inactiveTint,
                    fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
            }
        }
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
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFFDC2626)).padding(12.dp),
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
    if (!offline) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (loading && methods.isEmpty()) PaymentSkeleton(catalog.optJSONArray("paymentProviders")?.length()?.coerceIn(1, 5) ?: 2)
        if (failed) TenantFeedback(Icons.Outlined.WifiOff, "Hababka lacag-bixinta lama helin", "Hubi internet-kaaga oo mar kale isku day.", brand, "Dib u isku day") { retry++ }
        if (!failed) methods.forEach { method ->
            val id = method.optString("id")
            val name = method.optString("provider_name")
            val shape = RoundedCornerShape(16.dp)
            Row(
                Modifier.fillMaxWidth().clip(shape).background(Color.White)
                    .border(if (id == methodId) 2.dp else 1.dp, if (id == methodId) Color(0xFF2563EB) else Color(0xFFE5E7EB), shape)
                    .clickable(enabled = !offline || !method.optBoolean("is_waafipay")) { message = ""; methodId = id }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StorefrontImage(method.optString("provider_logo"), Modifier.size(64.dp, 48.dp), paymentLogo(name))
                Text(name, Modifier.weight(1f).padding(horizontal = 16.dp), fontWeight = FontWeight.SemiBold)
                Box(Modifier.size(28.dp).background(if (id == methodId) Color(0xFF2563EB) else Color.Transparent, CircleShape).border(2.dp, if (id == methodId) Color(0xFF2563EB) else Color(0xFF9CA3AF), CircleShape), contentAlignment = Alignment.Center) {
                    if (id == methodId) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (!loading && !failed && methods.isEmpty()) TenantFeedback(Icons.Outlined.Smartphone, "Hab lacag-bixin lama heli karo", "Weli tenant-kan hab lacag-bixin oo shidan ma leh.", brand, "Ku laabo xirmooyinka", onClose)
        if (message.isNotBlank()) TenantNotice(message, brand)
        if (methods.isNotEmpty()) {
            val amount = pack.optDouble("selling_price")
            val price = if (usesShillings) String.format(Locale.US, "Sh%,.0f", amount) else String.format(Locale.US, "$%.2f", amount)
            Button(onClick = { dialogOpen = true }, enabled = selected != null, modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(50), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB), contentColor = Color.White)) {
                Text("Bixi Hadda $price", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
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
            BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(if (review) 16.dp else 12.dp), contentAlignment = Alignment.Center) {
                val maxDialogHeight = if (review) maxHeight * .9f else maxHeight
                Surface(
                    modifier = Modifier.widthIn(max = 448.dp).fillMaxWidth().heightIn(max = maxDialogHeight),
                    shape = RoundedCornerShape(16.dp), color = Color.White
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = if (review) 24.dp else 21.dp, vertical = if (review || maxDialogHeight >= 380.dp) 24.dp else 12.dp),
                        verticalArrangement = Arrangement.spacedBy(if (review) 16.dp else if (maxDialogHeight < 380.dp) 12.dp else 20.dp)) {
                        Text(if (review) "XAQIIJIN IIBSI" else selected.optString("provider_name"),
                            Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                            fontWeight = if (review) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = if (review) 20.sp else 16.sp)
                        if (review) {
                            PackageCard(pack, brand, usesShillings, checkoutSummary = true)
                            CheckoutNumber("LAMBARKA LACAGTA DIRAAYO", sender, brand, payment = selected)
                            CheckoutNumber("LAMBARKA XIRMADA HELAAYO", receiver, brand, receiverProvider = catalog.optJSONArray("providers").rows().firstOrNull { it.optString("id") == providerId })
                            val amount = pack.optDouble("selling_price")
                            val price = if (usesShillings) String.format(Locale.US, "SHS %,.0f", amount)
                                else String.format(Locale.US, if (amount > 0 && amount < .10) "$%.4f" else "$%.2f", amount).trimEnd('0').trimEnd('.')
                            Text("Ma hubtaa inaad $price ka dirtid $sender?",
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFFDC2626)).padding(12.dp),
                                color = Color.White, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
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
                            CheckoutPhoneField("Gali Lambarka aad lacagta ka direyso", sender, senderPrefix.padEnd(9, 'X'),
                                { sender = it.filter { digit -> digit in '0'..'9' }.take(9) }, ImeAction.Next,
                                KeyboardActions(onNext = { receiverFocus.requestFocus() }), primary = themeColor(tenant.optString("primary_color"), brand))
                            if (sender.length >= 2 && senderPrefixes.isNotEmpty() && senderPrefixes.none { sender.startsWith(it) }) {
                                Text("Fadlan geli lambar ku bilaabma " + senderPrefixes.joinToString(" ama "), color = Color(0xFFDC2626), fontSize = 12.sp)
                            }
                            val receiverExample = if (isAdsl) "1XXXXXX" else if (enforceReceiverRoutes) allowedReceiverPrefixes.firstOrNull().orEmpty().padEnd(9,'X') else "XXXXXXXXX"
                            CheckoutPhoneField(if (isAdsl) "Gali Lambarka ADSL-ka (7 lambar bilaabanaya 1)" else "Gali Lambarka xirmada lagu shubaayo",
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
                        Row(Modifier.fillMaxWidth().padding(top = if (review) 8.dp else 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(if (review) 12.dp else 8.dp)) {
                            val shape = RoundedCornerShape(if (review) 6.dp else 9.dp)
                            OutlinedButton(onClick = close, enabled = !busy, shape = shape, contentPadding = PaddingValues(0.dp), modifier = Modifier.weight(1f).height(if (review) 42.dp else 46.dp)) {
                                Text(if (review) "MAYA" else "Cancel", fontWeight = if (review) FontWeight.Bold else FontWeight.Medium)
                            }
                            Button(onClick = proceed, enabled = canContinue && !busy, shape = shape, contentPadding = PaddingValues(0.dp), modifier = Modifier.weight(1f).height(if (review) 42.dp else 46.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = if (review) Color(0xFF16A34A) else Color(0xFF2563EB),
                                    disabledContainerColor = themeColor(tenant.optString("primary_color"), brand), disabledContentColor = Color.White, contentColor = Color.White)) {
                                Text(if (busy) "Sug…" else if (review) "HAA IIBSO" else "Pay Now",
                                    fontWeight = if (review) FontWeight.Bold else FontWeight.Medium)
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
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val shape = RoundedCornerShape(8.dp)
            Row(Modifier.height(46.dp).clip(shape).background(Color(0xFFF4F2F6)).border(1.dp, Color(0xFFE5E7EB), shape)
                .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StorefrontImage("", Modifier.size(21.dp, 14.dp), fallback = "somalia-flag-hq.png")
                Text("+252", fontSize = 14.sp)
            }
            androidx.compose.foundation.text.BasicTextField(phone, onChange, modifier = Modifier.weight(1f).then(modifier).onFocusChanged { focused = it.isFocused }
                .heightIn(min = 48.dp).clip(shape).background(Color.White).border(if (focused) 2.dp else 1.dp, if (focused) primary else Color(0xFFE5E2E8), shape).padding(horizontal = 12.dp, vertical = 12.dp),
                singleLine = true, cursorBrush = androidx.compose.ui.graphics.SolidColor(primary), textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, color = Color(0xFF332A3F)),
                decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) {
                    if (phone.isEmpty()) Text(example, fontSize = 13.sp, color = Color.Gray)
                    field()
                } },
keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = imeAction),
                keyboardActions = actions)
        }
    }
}

@Composable
private fun CheckoutNumber(label: String, phone: String, primary: Color, payment: JSONObject? = null, receiverProvider: JSONObject? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Color(0xFF625E6B), fontSize = 12.sp)
        val network = when (phone.take(2)) {
            "61", "77" -> "Hormuud"
            "62", "65" -> "Somtel"
            "63" -> "Zaad"
            "64" -> "Somlink"
            "68" -> "Somnet"
            "71" -> "Amtel"
            else -> ""
        }
        val shape = RoundedCornerShape(8.dp)
        Row(Modifier.fillMaxWidth().clip(shape).background(Color(0xFFF4F2F6)).border(1.dp, Color(0xFFE5E7EB), shape)
            .padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val paymentName = payment?.optString("provider_name").orEmpty()
            val providerName = receiverProvider?.optString("provider_name").orEmpty().ifBlank { network }
            StorefrontImage(payment?.optString("provider_logo") ?: receiverProvider?.optString("provider_logo").orEmpty(), Modifier.size(40.dp),
                fallback = if (payment != null) paymentLogo(paymentName) else providerLogo(providerName),
                emptyIcon = Icons.Outlined.Smartphone, iconTint = primary)
            Column(Modifier.weight(1f)) {
                Text("+252-$phone", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                val caption = if (payment != null) paymentName else providerName
                if (caption.isNotBlank()) Text(caption, color = Color(0xFF64748B), fontSize = 12.sp)
            }
        }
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
    LaunchedEffect(Unit) { while (true) { online = connectedNow(context); delay(2000) } }
    val banners = remember(catalog, online) {
        val tenantBanners = catalog.optJSONArray("banners").rows().filter { banner ->
            val path = banner.optString("banner_image")
            path.isNotBlank() && path != "null" &&
                (!banner.optString("media_type").equals("video", true) || (online && path.startsWith("https://")))
        }
        // Every reseller gets the Iftin Digital Solutions logo as one banner,
        // injected here rather than stored per tenant. Tapping it opens
        // https://iftindigital.com/ (see NativeBannerImage).
        // Default is false (not true): until this session's RPC confirms the
        // Super Admin toggle is ON, the banner must not render at all, so a
        // tenant with it OFF never sees it flash from the cached catalog.
        if (catalog.optBoolean("showIftinBanner", false)) tenantBanners + JSONObject()
            .put("id", "iftin-digital-logo-banner")
            .put("banner_image", "iftin-logo-banner")
            .put("media_type", "image")
            .put("rotation_interval", 5) else tenantBanners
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
        val modifier = Modifier.fillMaxWidth().aspectRatio(2.5f).clip(RoundedCornerShape(12.dp))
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
    bundledPath: String? = null, networkAvailable: Boolean = true, imageRevision: Int = 0) {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val limit = if (crop) context.resources.displayMetrics.widthPixels else (decodeWidthDp * density).toInt().coerceAtLeast(1)
    val bitmap by produceState<ImageBitmap?>(null, path, fallback, limit, bundledPath, networkAvailable, imageRevision) {
        value = null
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
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = if (crop) ContentScale.Crop else ContentScale.Fit)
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
    val bitmap = if (path == "iftin-logo-banner") runCatching {
            val text = context.assets.open("iftin-logo-banner.jpg.b64").bufferedReader().use { it.readText() }
            val bytes = android.util.Base64.decode(text, android.util.Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull() else null
        ?: bundled?.removePrefix("/")?.let { decodeAsset(context.assets, it, limit) }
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
        val isIftinBanner = path == "iftin-logo-banner"
        Box(Modifier.fillMaxWidth().height(bannerHeight).clip(RoundedCornerShape(12.dp))
            .background(if (isIftinBanner) Color.White else primary.copy(alpha = .06f))
            .then(if (isIftinBanner) Modifier.clickable {
                openExternal(context, android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://iftindigital.com/")))
            } else Modifier), contentAlignment = Alignment.Center) {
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
private fun NotificationsPage(tenantId: String, primary: Color, load: (String) -> org.json.JSONArray, revision: Int) {
    var rows by remember(tenantId) { mutableStateOf<List<JSONObject>?>(null) }
    var failed by remember(tenantId) { mutableStateOf(false) }
    var attempt by remember(tenantId) { mutableIntStateOf(0) }
    LaunchedEffect(tenantId, attempt, revision) {
        failed = false
        try {
            rows = withContext(Dispatchers.IO) { load(tenantId).rows() }
        } catch (_: java.io.IOException) {
            failed = true
        } catch (_: org.json.JSONException) {
            failed = true
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val notifications = rows
        when {
            failed -> TenantFeedback(Icons.Outlined.WifiOff, "Fariimaha lama soo qaadi karin", "Hubi internet-kaaga oo mar kale isku day.", primary, "Dib u isku day") { attempt++ }
            notifications == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(top = 48.dp).size(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            notifications.isEmpty() -> Column(
                Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                Icon(Icons.Outlined.Notifications, null, tint = muted, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(16.dp))
                Text("Weli fariin kuma jirto", fontSize = 18.sp, color = muted)
                Spacer(Modifier.height(8.dp))
                Text("Waxaad halkan ka arki doontaa fariimaha cusub", fontSize = 14.sp, color = muted, textAlign = TextAlign.Center)
            }
            else -> notifications.forEach { notification ->
                Surface(shape = RoundedCornerShape(8.dp), color = Color.White, shadowElevation = 1.dp,
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE5E7EB))) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.Notifications, null, tint = primary, modifier = Modifier.padding(top = 4.dp).size(20.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(notification.optString("title"), fontWeight = FontWeight.Medium)
                            Text(notification.optString("message"), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Text(notificationDate(notification.optString("created_at")), fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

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
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(if (tinted) primary.copy(alpha = .10f) else Color.White)
        .border(1.dp, primary.copy(alpha = .12f), shape).clickable(onClick = onClick).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = primary)
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, color = if (tinted) primary else Color.Unspecified)
            Text(subtitle, fontSize = 12.sp)
        }
        Text(trailing, color = primary, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TenantProfile(tenant: JSONObject, primary: Color, openSupport: (Boolean) -> Unit) {
    val context = LocalContext.current
    val name = tenant.optString("name")
    val tenantId = tenant.getString("id")
    var error by remember { mutableStateOf(false) }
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
    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ProfileOption("Chat on Whatsapp", Icons.Outlined.ChatBubbleOutline, primary) {
            openSupport(true)
        }
        ProfileOption("Customer support call", Icons.Outlined.Call, primary) {
            openSupport(false)
        }

        ProfileOption("Qiimey $name App", Icons.Outlined.Star, primary) {
            val packageId = tenant.optString("play_package_id")
            if (packageId.isBlank()) error = true
            else launch(android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("https://play.google.com/store/apps/details?id=$packageId")))
        }
        ProfileOption("Lawadaag Asxaabtaada", Icons.Outlined.Share, primary) {
            val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, name)
                putExtra(android.content.Intent.EXTRA_TEXT, "Soo degso $name App - Internet bundles iibso si fudud!\nhttps://iftinagents.com/t/${tenant.optString("slug", "ayaan")}")
            }
            launch(android.content.Intent.createChooser(share, null))
        }
        val danger = MaterialTheme.colorScheme.error
        ProfileOption("Log Out", Icons.Outlined.Logout, danger, destructive = true, action = ::logout)
        ProfileOption("Delete Account", Icons.Outlined.DeleteOutline, danger, destructive = true) { confirmDelete = true }
            StorefrontImage("", Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp).width(220.dp).height(76.dp)
                .clickable { launch(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://iftindigital.com/"))) },
                fallback = "iftin-digital-solutions-logo.png", decodeWidthDp = 220)
        if (error) TenantNotice("Ficilka lama furi karin. Mar kale isku day.", Color(0xFFB91C1C))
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
private fun ProfileOption(label: String, icon: ImageVector, primary: Color, destructive: Boolean = false, action: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (destructive) primary.copy(alpha = .08f) else Color.White)
            .border(1.dp, if (destructive) primary.copy(alpha = .20f) else Color(0xFFE7E2EC), shape).clickable(onClick = action).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(shape).background(primary.copy(alpha = if (destructive) .20f else .10f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = primary, modifier = Modifier.size(20.dp))
        }
        Text(label, Modifier.weight(1f), fontWeight = FontWeight.Medium, color = if (destructive) primary else Color.Unspecified)
        Icon(Icons.Outlined.ChevronRight, null, tint = if (destructive) primary.copy(alpha = .70f)
            else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun PopularPackageRow(featured: JSONObject, providers: List<JSONObject>, primary: Color, usesShillings: Boolean, onClick: () -> Unit) {
    val provider = providers.firstOrNull { it.optString("id") == featured.optString("provider_id") }
    val network = featured.optString("provider_name")
    val name = featured.optString("package_name")
    val price = featured.optDouble("selling_price")
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = Color.White,
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE7E2EC))) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                StorefrontImage(provider?.optString("provider_logo") ?: featured.optString("provider_logo"),
                    Modifier.size(36.dp), providerLogo(network))
            }
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Wifi, null, Modifier.size(16.dp), tint = primary)
                    Text(featured.optString("data_amount").ifBlank { name }, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("$network - $name", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (price.isFinite() && price > 0) Text(String.format(Locale.US, if (usesShillings) "SHS %,.0f" else if (price < .10) "$%.4f" else "$%.2f", price),
                fontWeight = FontWeight.Bold, color = primary)
        }
    }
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

@Composable
private fun TenantOffer(pack: JSONObject, primary: Color, usesShillings: Boolean, rewardPoints: Double, featured: Boolean, buy: () -> Unit) {
    val price = pack.optDouble("selling_price")
    val old = when {
        usesShillings -> pack.optDouble("original_price_sh")
        pack.opt("hide_cost_price") == false -> pack.optDouble("cost_price")
        else -> Double.NaN
    }
    val discounted = old.isFinite() && old > price && price > 0
    val percent = if (discounted) Math.round((1 - price / old) * 100).coerceAtMost(99L) else 0L
    fun money(n: Double) = if (usesShillings) String.format(Locale.US, "Sh%,.0f", n)
        else "$" + java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()
    val shape = RoundedCornerShape(18.dp)
    val ink = tenantBarContentColor(primary)
    Column(Modifier.fillMaxWidth().shadow(4.dp, shape).clip(shape).background(Color.White)
        .border(if (featured) 2.dp else 1.dp, if (featured) primary else primary.copy(alpha = .25f), shape).clickable(onClick = buy)) {
        Box(Modifier.fillMaxWidth().background(primary).heightIn(min = 76.dp).padding(8.dp)) {
            if (percent > 0) Text("$percent% OFF", Modifier.align(Alignment.TopStart).background(Color.Black, RoundedCornerShape(10.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
                color = Color.White, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
            Text(pack.optString("package_name").trim(), Modifier.align(Alignment.Center).padding(top = 10.dp),
                color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
        }
        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(money(price), color = Color(0xFF182433), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                if (discounted || (!usesShillings && old.isFinite() && old >= 0))
                    Text(money(old), color = Color(0xFFB91C1C), fontSize = 12.sp, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
            }
            if (rewardPoints.isFinite() && rewardPoints > 0) Text("+${java.math.BigDecimal.valueOf(rewardPoints).stripTrailingZeros().toPlainString()} Points", color = Color(0xFF935300), fontSize = 11.sp)
            listOf(pack.optString("data_amount"), pack.optString("validity_days").takeIf { it.isNotBlank() && it != "null" }?.let { "Valid: $it" } ?: "", packageLabel(pack.optString("connection_type_label"))).map { it.trim() }
                .filter { it.isNotEmpty() && it != "null" }.distinct().forEach { value ->
                    Text(value, Modifier.padding(top = 3.dp), textAlign = TextAlign.Center, color = Color.DarkGray, fontSize = 12.sp, lineHeight = 16.sp)
                }
            val left = if (pack.isNull("card_left")) "" else packageLabel(pack.optString("card_left"))
            val right = if (pack.isNull("card_right")) "" else packageLabel(pack.optString("card_right"))
            if (left.isNotBlank() || right.isNotBlank()) {
                Spacer(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(primary.copy(alpha = .22f)))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(left, Modifier.weight(1f), color = Color.DarkGray, fontSize = 11.sp, lineHeight = 14.sp)
                    Text(right, Modifier.weight(1f), color = Color.DarkGray, fontSize = 11.sp, lineHeight = 14.sp, textAlign = TextAlign.End)
                }
            }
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
