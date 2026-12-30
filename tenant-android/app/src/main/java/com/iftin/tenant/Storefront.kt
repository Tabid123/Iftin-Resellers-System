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
import androidx.compose.material.icons.outlined.SimCard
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
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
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


// ---- App-wide language (EN default / SO / AR-RTL) + dark mode + palette ----
// Persisted in "app-ui" prefs. Somali strings in code are the source keys, so
// Soomaali stays exactly as written; English/Arabic come from the maps below.
internal object AppUi {
    var lang by mutableStateOf("en")
    var dark by mutableStateOf(false)
    // Design scope: Classic has no voice/dark/Arabic; Xirmo keeps all three.
    var classic by mutableStateOf(false)
    var tenantColor by mutableStateOf<Color?>(null)
    private var loaded = false
    fun load(context: android.content.Context) {
        if (loaded) return; loaded = true
        val prefs = context.getSharedPreferences("app-ui", android.content.Context.MODE_PRIVATE)
        lang = (prefs.getString("lang_v2", "en") ?: "en").takeIf { it in setOf("en", "so", "ar") } ?: "en"
        dark = prefs.getString("dark_v2", "light") == "dark" // Xirmo: first install LIGHT, dark only after toggle
    }
    // Called once the tenant design is known. Classic forces light + EN/SO
    // and silences voice without erasing the user's Xirmo preferences.
    fun applyDesign(context: android.content.Context, classicDesign: Boolean) {
        load(context)
        classic = classicDesign
        val prefs = context.getSharedPreferences("app-ui", android.content.Context.MODE_PRIVATE)
        if (classicDesign) {
            if (lang == "ar") lang = "en"
            dark = false
            NativeVoicePrompts.stop()
        } else {
            lang = (prefs.getString("lang_v2", "en") ?: "en").takeIf { it in setOf("en", "so", "ar") } ?: "en"
            dark = prefs.getString("dark_v2", "light") == "dark"
        }
    }
    fun setLang(context: android.content.Context, value: String) {
        lang = if (classic && value == "ar") "en" else value
        context.getSharedPreferences("app-ui", android.content.Context.MODE_PRIVATE)
            .edit().putString("lang_v2", lang).apply()
    }
    fun setDark(context: android.content.Context, value: Boolean) {
        if (classic) { dark = false; return } // Classic: no dark mode, keep Xirmo pref
        dark = value
        context.getSharedPreferences("app-ui", android.content.Context.MODE_PRIVATE)
            .edit().putString("dark_v2", if (value) "dark" else "light").apply()
    }
}

// Professional palette: light = white header/nav (Saabir item 1), dark = deep
// green-charcoal surfaces with soft borders, tenant colour stays the accent.
internal object P {
    // Tenant primary_color from the database; set when a tenant catalog
    // loads. All UI accent/tint/chip colours derive from it (no hardcoded
    // green); green remains only for success statuses/provider logos.
    var primary: Color by mutableStateOf(Color(0xFF344252))
    val bg: Color get() = if (AppUi.dark) Color(0xFF0F172A) else Color(0xFFF6F7F9)
    val card: Color get() = if (AppUi.dark) Color(0xFF1E293B) else Color.White
    val header: Color get() = if (AppUi.dark) Color(0xFF111C2E) else Color.White
    val ink: Color get() = if (AppUi.dark) Color(0xFFF1F5F9) else Color(0xFF172033)
    val muted: Color get() = if (AppUi.dark) Color(0xFFA8B3C5) else Color(0xFF667085)
    val border: Color get() = if (AppUi.dark) Color(0xFF334155) else Color(0xFFE4E7EC)
    val tint: Color get() = primary.copy(alpha = if (AppUi.dark) .22f else .08f)
    val chip: Color get() = primary.copy(alpha = if (AppUi.dark) .30f else .14f)
    val accent: Color get() = primary
}

// Payment display label only: internal IDs/keys/logic keep the DB name.
internal fun paymentDisplayName(name: String): String =
    if (name.contains("dahab", ignoreCase = true)) "eDahab" else name

// Database payment logo may arrive under provider_logo (RPC) or logo_url /
// logo / image_url (config rows): read every known field, first non-blank.
internal fun paymentLogoUrl(method: JSONObject?): String {
    if (method == null) return ""
    for (key in listOf("provider_logo", "logo_url", "logo", "image_url", "provider_image")) {
        val value = method.optString(key).trim()
        if (value.isNotBlank() && value != "null") return value
    }
    return ""
}

internal fun tr(source: String): String = when (AppUi.lang) {
    "so" -> source
    "ar" -> if (AppUi.classic) EnStrings[source] ?: source else ArStrings[source] ?: EnStrings[source] ?: source
    else -> EnStrings[source] ?: source
}

private val LocalTenantSystemBar = compositionLocalOf<Color?> { null }

@Composable
internal fun AppUiRoot(systemBarColor: Color? = null, content: @Composable () -> Unit) {
    val context = LocalContext.current
    AppUi.load(context)
    val view = androidx.compose.ui.platform.LocalView.current
    val dark = AppUi.dark
    val inheritedBar = systemBarColor ?: LocalTenantSystemBar.current
    SideEffect {
        var ctx: android.content.Context? = view.context
            while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) ctx = ctx.baseContext
            val window = (ctx as? android.app.Activity)?.window
        if (window != null) {
            val bar = inheritedBar ?: if (dark) Color(0xFF101A15) else Color.White
            @Suppress("DEPRECATION") window.statusBarColor = bar.toArgb()
            @Suppress("DEPRECATION") window.navigationBarColor = bar.toArgb()
            val controller = androidx.core.view.WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = bar.luminance() > .45f
            controller.isAppearanceLightNavigationBars = bar.luminance() > .45f
        }
    }
    val scheme = if (dark) darkColorScheme(
        background = P.bg, surface = P.card, onBackground = P.ink, onSurface = P.ink,
        onSurfaceVariant = P.muted, outline = P.border, surfaceVariant = P.tint
    ) else lightColorScheme(
        background = P.bg, surface = Color.White, onBackground = P.ink, onSurface = P.ink,
        onSurfaceVariant = P.muted, outline = P.border, surfaceVariant = P.tint
    )
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalTenantSystemBar provides inheritedBar,
            androidx.compose.ui.platform.LocalLayoutDirection provides
                if (AppUi.lang == "ar" && !AppUi.classic) androidx.compose.ui.unit.LayoutDirection.Rtl
                else androidx.compose.ui.unit.LayoutDirection.Ltr
        ) { content() }
    }
}

// Language popup (flag + name + check) + dark toggle. Login shows the two
// 44dp buttons top-right (mockup v4); Dejinta reuses the same popup.
@Composable
internal fun LanguageDarkButtons(primary: Color, classic: Boolean = AppUi.classic) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val langs = if (classic) listOf("en" to "🇬🇧 English", "so" to "🇸🇴 Soomaali")
        else listOf("en" to "🇬🇧 English", "so" to "🇸🇴 Soomaali", "ar" to "🇸🇦 العربية")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            IconButton(onClick = { open = true },
                modifier = Modifier.size(44.dp).background(P.tint, RoundedCornerShape(14.dp))
                    .border(1.dp, P.border, RoundedCornerShape(14.dp))) {
                Text("🌐", fontSize = 20.sp)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false },
                modifier = Modifier.background(P.card)) {
                langs.forEach { (code, label) ->
                    val active = AppUi.lang == code
                    DropdownMenuItem(
                        text = { Text(label, color = P.ink, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium) },
                        trailingIcon = if (active) ({ Icon(Icons.Filled.Check, null, tint = P.accent, modifier = Modifier.size(18.dp)) }) else null,
                        onClick = { AppUi.setLang(context, code); open = false })
                }
            }
        }
        if (!classic) IconButton(onClick = { AppUi.setDark(context, !AppUi.dark) },
            modifier = Modifier.size(44.dp).background(P.tint, RoundedCornerShape(14.dp))
                .border(1.dp, P.border, RoundedCornerShape(14.dp))) {
            Icon(if (AppUi.dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                tr("Muuqaalka"), tint = P.ink, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun AppUiControls(primary: Color, compact: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = if (compact) 4.dp else 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text((if (AppUi.classic) listOf("en" to "🇬🇧 English", "so" to "🇸🇴 Soomaali")
            else listOf("en" to "🇬🇧 English", "so" to "🇸🇴 Soomaali", "ar" to "🇸🇦 العربية"))
            .firstOrNull { it.first == AppUi.lang }?.second.orEmpty(),
            color = P.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        LanguageDarkButtons(primary)
    }
}

internal val EnStrings = mapOf(
"hadda kama furna app-kan." to "is not open in this app yet.",
"Xaqiijinta lambarka" to "Verifying number",
"Fadlan geli lambar ku bilaabma" to "Enter a number starting with",
"Wax ka beddel" to "Edit",
"Iibso Internet adigoo Offline ah!" to "Buy internet while offline!",
"Diiwaangeli lambarka aad lacagta ka direysid iyo lambarka aad internet-ka u rabtid, si aad ugu shubtid adigoo offline ah." to "Register the number you pay from and the number receiving internet, to top up while offline.",
"Hoyga" to "Home",
"Dalabyada" to "Orders",
"Ogeysiis" to "Alerts",
"Dejinta" to "Settings",
"Dhammaan" to "All",
"Dib u noqo" to "Go back",
"Akoonkayga" to "My account",
"Taageero" to "Support",
"Faahfaahin" to "Details",
"Codka shid" to "Turn sound on",
"Codka demi" to "Turn sound off",
"Lacag bixinta" to "Payment",
"Dooro shirkadda" to "Choose provider",
"Shirkadaha" to "Providers",
"Xirmooyinka caanka ah" to "Popular packages",
"Dukaanka" to "Shop",
"Eeg abaalmarintaada" to "View your rewards",
"Alaab tayo leh ka iibso halkan" to "Buy quality products here",
"Booqo →" to "Visit →",
"Dukaanka lama furi karin." to "Could not open the shop.",
"Weli xirmo lama heli karo" to "No packages yet",
"Qaybtan hadda xirmo kuma jirto." to "No packages in this category yet.",
"Badal Lambarka" to "Change number",
"Offline Mode" to "Offline Mode",
"Dalabyadayda" to "My orders",
"Ogeysiisyada" to "Notifications",
"Ogeysiisyada iyo dejinta" to "Notifications and settings",
"Muuqaalka" to "Appearance",
"Qoraal weyn" to "Large text",
"Dalacsiinta" to "Promotions",
"Qiimo-dhimis iyo xirmooyin cusub" to "Discounts and new packages",
"Codka" to "Sound",
"Codka ogeysiisyada" to "Notification sound",
"La soco dalabkaaga" to "Track your order",
"Caawinta iyo xogta" to "Help and data",
"Taageero — WhatsApp" to "Support — WhatsApp",
"Taageero — Wac maamulka" to "Support — Call admin",
"Ku saabsan app-ka" to "About the app",
"Lawadaag Asxaabtaada" to "Share with friends",
"Adeegga Xirmo" to "Xirmo service",
"Dejintani qalabkan ayay ku kaydsan tahay." to "These settings are saved on this device.",
"Ficilka lama furi karin. Mar kale isku day." to "Could not open that. Please try again.",
"Ma hubtaa in aad tirtirayso account-ka?" to "Delete your account?",
"Ma hubtaa inaad ka tirtirto xogta account-ka qalabkan?" to "Delete your account data from this device?",
"Xir" to "Close",
"Cancel" to "Cancel",
"Log Out" to "Log Out",
"Delete Account" to "Delete Account",
"Verified Account" to "Verified Account",
"Dooro habka lacag bixinta" to "Choose payment method",
"Bixi Hada" to "Pay Now",
"Habka bixinta · laga jarayo" to "Payment method · charged from",
"Hab lacag-bixin lama heli karo" to "No payment method available",
"Hababka lacag-bixinta lama helin" to "Payment methods not found",
"Weli tenant-kan hab lacag-bixin oo shidan ma leh." to "This store has no active payment method yet.",
"Habka lacag bixinta taabo, kadib geli labada lambar." to "Tap a payment method, then enter both numbers.",
"Geli labada lambar" to "Enter both numbers",
"LAMBARKA LACAGTA DIRAAYO" to "PAYER NUMBER",
"LAMBARKA XIRMADA HELAAYO" to "RECEIVER NUMBER",
"Lambarka lacagta laga jarayo" to "Number to charge",
"Lambarka xirmada loo dirayo" to "Number receiving the package",
"Lambarka ADSL-ka (7 lambar bilaabanaya 1)" to "ADSL number (7 digits starting with 1)",
"Xaqiiji dalabka" to "Confirm order",
"Hubi dalabka" to "Check the order",
"Hubi labada lambar iyo qiimaha xirmada." to "Check both numbers and the package price.",
"MAYA" to "NO",
"HAA IIBSO" to "YES, BUY",
"IIBSO" to "BUY",
"XAQIIJIN IIBSI" to "PURCHASE CONFIRMATION",
"Sug…" to "Wait…",
"Dalabka waa la diiwaangeliyey. Lacagta ka xaqiiji dialer-ka." to "Order registered. Confirm payment in the dialer.",
"Lacagta ka xaqiiji dialer-ka." to "Confirm payment in the dialer.",
"Dialer-ka telefoonka lama helin." to "Phone dialer not found.",
"Adeeggu wuu daahay. Hubi xaaladda lacagta." to "The service timed out. Check the payment status.",
"Xaaladda lacagta lama xaqiijin." to "Payment status not confirmed.",
"Hubi internet-kaaga oo mar kale isku day." to "Check your internet and try again.",
"Hubi internet-kaaga." to "Check your internet.",
"Hubi qiimaha xirmada." to "Check the package price.",
"Qiimaha xirmada hubi." to "Check the package price.",
"Hubi xogta lacag-bixinta." to "Check the payment details.",
"Habka lacag-bixinta lama helin." to "Payment method not found.",
"Habka lacag-bixinta ee lambarka kaydsan lama helin. Isticmaal Badal Lambarka." to "Saved number's payment method not found. Use Change number.",
"Hubi lambarrada kaydsan. Isticmaal Badal Lambarka." to "Check saved numbers. Use Change number.",
"Shirkaddan hadda receiver uma furna." to "This provider is not open for receivers yet.",
"Xiriirka adeegga lacag-bixinta wuu go’ay." to "Payment service connection was lost.",
"Adeegga lama furi karo." to "Could not open the service.",
"Lambarka taageerada lama helin." to "Support number not found.",
"Lambarka taageerada waa la soo raadinayaa." to "Looking up the support number.",
"Dooro sida aad rabto inaad nala soo xiriirto." to "Choose how you'd like to contact us.",
"Farriin WhatsApp ah" to "WhatsApp message",
"Wicitaan toos ah" to "Direct call",
"Wac maamulka" to "Call admin",
"La xiriir maamulka" to "Contact admin",
"Eeg rasiidyada" to "View receipts",
"Aan la akhrin" to "Unread",
"Dhammaan akhri" to "Mark all read",
"Dhammaan waad akhriday" to "All read",
"Ma jiraan ogeysiisyo aan la akhrin." to "No unread notifications.",
"Fariimaha lama soo qaadi karin" to "Could not load messages",
"Dib u isku day" to "Try again",
"Weli fariin kuma jirto" to "No messages yet",
"Waxaad halkan ka arki doontaa fariimaha cusub" to "New messages will appear here",
"Maanta" to "Today",
"Shalay" to "Yesterday",
"Ku laabo xirmooyinka" to "Back to packages",
"Internet aad ku kalsoon tahay" to "Internet you can trust",
"Geli lambarka telefoonkaaga" to "Enter your phone number",
"Login" to "Login",
"Verify" to "Verify",
"Geli lambar 9-god ah." to "Enter a 9-digit number.",
"Geli 9 tiro oo ku bilaabma 63 ama 65." to "Enter 9 digits starting with 63 or 65.",
"Koodkaagu waa" to "Your code is",
"Geli koodkan hoosta" to "Enter this code below",
"Koodka Xaqiijinta" to "Verification code",
"Code cusub" to "New code",
"Koodh cusub" to "New code",
"Bedel Lambarka Telefoonka" to "Change phone number",
"Koodhku waa khaldan yahay." to "The code is incorrect.",
"Koodhku wuu dhacay. Codso mid cusub." to "The code expired. Request a new one.",
"Bogga lama furi karin." to "Could not open the page.",
"Powered by Iftin Digital Solutions" to "Powered by Iftin Digital Solutions",
"Secure privacy policy" to "Secure privacy policy",
"Privacy Policy" to "Privacy Policy",
"Lambarada" to "Numbers",
"Iibso" to "Buy",
"Sii wad →" to "Continue →",
"Skip →" to "Skip →",
"🎉 Mahadsanid!" to "🎉 Thank you!",
"📤 Lambarka lacagta laga dirayo" to "📤 Payer number",
"📥 Lambarka internet-ka loo rabo" to "📥 Receiver number",
"Hadda adeeggan ma furna." to "This service is not open yet.",
"Lambarrada waa la diiwaangeliyey." to "Numbers registered.",
"Lambarrada telefoonka laguma kaydin. Mar kale isku day." to "Phone numbers could not be saved. Try again.",
"Waxaad u baahan tahay internet si aad u diiwaangeliso lambarrada." to "You need internet to register the numbers.",
"Lama diiwaangelin. Hubi internet-ka oo mar kale isku day." to "Not registered. Check internet and try again.",
"Xogta shirkadda lama helin." to "Store data not found.",
"Bilow Iibsashada" to "Start buying",
"Ka bax" to "Exit",
"Raadi dalab" to "Search orders",
"Lambar, shirkad ama xirmo" to "Number, provider or package",
"Guulaystay" to "Successful",
"Sugaya" to "Pending",
"Fashilmay" to "Failed",
"Hubinaya…" to "Checking…",
"Sugayso..." to "Loading...",
"Wali dalabo ma samayn lambarkaan" to "No orders for this number yet",
"Waxaad halkan ka arki doontaa dalabyadaada." to "Your orders will appear here.",
"Wax dalab ah lama helin" to "No orders found",
"Isku day lambar, shirkad ama xirmo kale." to "Try another number, provider or package.",
"Weli dalab ma jiro" to "No orders yet",
"Faahfaahinta Dalabka" to "Order details",
"Faahfaahinta dalabka waa la kaydiyey." to "Order details saved.",
"Sawirka dalabka lama kaydin. Mar kale isku day." to "Could not save order image. Try again.",
"Sawirka dalabka lama wadaagi karin. Mar kale isku day." to "Could not share order image. Try again.",
"Dalabka" to "Order",
"Xirmada" to "Package",
"Qiimaha" to "Price",
"Qiimaha xirmada" to "Package price",
"Shirkadda" to "Provider",
"Habka bixinta" to "Payment method",
"Habka lacag bixinta" to "Payment method",
"Laga diray" to "Sent from",
"Loo dirayo" to "Sent to",
"Lambarka lacagta laga diray" to "Payer number",
"Lambarka xirmada loo rabay" to "Receiver number",
"Taariikhda" to "Date",
"Tariikhda dalabka" to "Order date",
"Xaaladda dalabka" to "Order status",
"Nooca dalabka" to "Order type",
"Koodhka xaqiijinta" to "Verification code",
"Download" to "Download",
"Share" to "Share",
"Lawadaag" to "Share",
"Copy" to "Copy",
"aan la akhrin" to "unread",
"ama" to "or",
"Luqadda" to "Language",
"Dark Mode" to "Dark Mode",
"Points & Rewards" to "Points & Rewards",
"Points" to "Points",
"Mobile Internet" to "Mobile Internet",
"Qiimey" to "Rate",
"Soo degso" to "Download",
"Internet bundles iibso si fudud!" to "Buy internet bundles easily!",
"Online" to "Online",
"Manual" to "Manual",
"Auto Top-Up" to "Auto Top-Up",
"Lambarka" to "Number",
"Dalabka #" to "Order #",
"Your data is secure" to "Your data is secure",
"Privacy questions, access requests, corrections, and deletion requests" to "Privacy questions, access requests, corrections, and deletion requests",
"Privacy Policy — Website" to "Privacy Policy — Website",
"Last updated: October 4, 2026" to "Last updated: October 4, 2026",
"Website" to "Website",
"Support" to "Support",
", operated by Iftin Digital Solutions, is committed to protecting your privacy. This Privacy Policy explains what information the app processes, why it is used, when it may be shared, how long it may be retained, and how you can contact us about your data." to ", operated by Iftin Digital Solutions, is committed to protecting your privacy. This Privacy Policy explains what information the app processes, why it is used, when it may be shared, how long it may be retained, and how you can contact us about your data.",
"Data We Collect" to "Data We Collect",
"To provide internet-package purchasing and delivery, we may process your phone number, receiver number, order and transaction details, payment-provider references, and limited technical information needed for security, troubleshooting, notifications, and service delivery." to "To provide internet-package purchasing and delivery, we may process your phone number, receiver number, order and transaction details, payment-provider references, and limited technical information needed for security, troubleshooting, notifications, and service delivery.",
"How We Use Data" to "How We Use Data",
"We use this information to process purchases, deliver packages, show order history, prevent fraud or duplicate delivery, provide customer support, send service notifications, and improve reliability." to "We use this information to process purchases, deliver packages, show order history, prevent fraud or duplicate delivery, provide customer support, send service notifications, and improve reliability.",
"Data Sharing" to "Data Sharing",
"We do not sell personal data. We may share only the information necessary to provide the service with infrastructure/database providers, payment processors, telecom operators, notification providers, and other vendors acting on our behalf, or when required by law." to "We do not sell personal data. We may share only the information necessary to provide the service with infrastructure/database providers, payment processors, telecom operators, notification providers, and other vendors acting on our behalf, or when required by law.",
"Security" to "Security",
"We use access controls, encrypted network connections, tenant isolation, and other reasonable technical and organizational safeguards designed to protect user information from unauthorized access, loss, or misuse." to "We use access controls, encrypted network connections, tenant isolation, and other reasonable technical and organizational safeguards designed to protect user information from unauthorized access, loss, or misuse.",
"Retention and Deletion" to "Retention and Deletion",
"We retain order, transaction, and support records only for as long as reasonably necessary to provide the service, meet legal or accounting obligations, resolve disputes, and prevent fraud. You may request deletion of personal data that we are not legally required to retain." to "We retain order, transaction, and support records only for as long as reasonably necessary to provide the service, meet legal or accounting obligations, resolve disputes, and prevent fraud. You may request deletion of personal data that we are not legally required to retain.",
"Notifications" to "Notifications",
"If notifications are enabled, we may use a device notification identifier to send order or service updates. You can disable notifications in your device settings." to "If notifications are enabled, we may use a device notification identifier to send order or service updates. You can disable notifications in your device settings.",
"Your Rights" to "Your Rights",
"You may request access, correction, or deletion of your personal data, subject to applicable legal and operational requirements. Contact us using the support information below." to "You may request access, correction, or deletion of your personal data, subject to applicable legal and operational requirements. Contact us using the support information below."
)

internal val ArStrings = mapOf(
"hadda kama furna app-kan." to "غير متاح في هذا التطبيق بعد.",
"Xaqiijinta lambarka" to "التحقق من الرقم",
"Fadlan geli lambar ku bilaabma" to "أدخل رقمًا يبدأ بـ",
"Wax ka beddel" to "تعديل",
"Iibso Internet adigoo Offline ah!" to "اشترِ الإنترنت دون اتصال!",
"Diiwaangeli lambarka aad lacagta ka direysid iyo lambarka aad internet-ka u rabtid, si aad ugu shubtid adigoo offline ah." to "سجّل رقم الدفع ورقم استلام الإنترنت للشحن دون اتصال.",
"Hoyga" to "الرئيسية",
"Dalabyada" to "الطلبات",
"Ogeysiis" to "التنبيهات",
"Dejinta" to "الإعدادات",
"Dhammaan" to "الكل",
"Dib u noqo" to "رجوع",
"Akoonkayga" to "حسابي",
"Taageero" to "الدعم",
"Faahfaahin" to "التفاصيل",
"Codka shid" to "تشغيل الصوت",
"Codka demi" to "إيقاف الصوت",
"Lacag bixinta" to "الدفع",
"Dooro shirkadda" to "اختر الشركة",
"Shirkadaha" to "الشركات",
"Xirmooyinka caanka ah" to "الباقات الشائعة",
"Dukaanka" to "المتجر",
"Eeg abaalmarintaada" to "عرض مكافآتك",
"Alaab tayo leh ka iibso halkan" to "اشترِ منتجات عالية الجودة هنا",
"Booqo →" to "زيارة ←",
"Dukaanka lama furi karin." to "تعذر فتح المتجر.",
"Weli xirmo lama heli karo" to "لا توجد باقات بعد",
"Qaybtan hadda xirmo kuma jirto." to "لا توجد باقات في هذا القسم بعد.",
"Badal Lambarka" to "تغيير الرقم",
"Offline Mode" to "وضع عدم الاتصال",
"Dalabyadayda" to "طلباتي",
"Ogeysiisyada" to "الإشعارات",
"Ogeysiisyada iyo dejinta" to "الإشعارات والإعدادات",
"Muuqaalka" to "المظهر",
"Qoraal weyn" to "نص كبير",
"Dalacsiinta" to "العروض",
"Qiimo-dhimis iyo xirmooyin cusub" to "خصومات وباقات جديدة",
"Codka" to "الصوت",
"Codka ogeysiisyada" to "صوت الإشعارات",
"La soco dalabkaaga" to "تتبع طلبك",
"Caawinta iyo xogta" to "المساعدة والبيانات",
"Taageero — WhatsApp" to "الدعم — واتساب",
"Taageero — Wac maamulka" to "الدعم — اتصال بالإدارة",
"Ku saabsan app-ka" to "حول التطبيق",
"Lawadaag Asxaabtaada" to "شارك مع الأصدقاء",
"Adeegga Xirmo" to "خدمة Xirmo",
"Dejintani qalabkan ayay ku kaydsan tahay." to "تُحفظ هذه الإعدادات على هذا الجهاز.",
"Ficilka lama furi karin. Mar kale isku day." to "تعذر فتح ذلك. حاول مرة أخرى.",
"Ma hubtaa in aad tirtirayso account-ka?" to "هل تريد حذف حسابك؟",
"Ma hubtaa inaad ka tirtirto xogta account-ka qalabkan?" to "هل تريد حذف بيانات حسابك من هذا الجهاز؟",
"Xir" to "إغلاق",
"Cancel" to "إلغاء",
"Log Out" to "تسجيل الخروج",
"Delete Account" to "حذف الحساب",
"Verified Account" to "حساب موثّق",
"Dooro habka lacag bixinta" to "اختر طريقة الدفع",
"Bixi Hada" to "ادفع الآن",
"Habka bixinta · laga jarayo" to "طريقة الدفع · يُخصم من",
"Hab lacag-bixin lama heli karo" to "لا توجد طريقة دفع متاحة",
"Hababka lacag-bixinta lama helin" to "لم يتم العثور على طرق الدفع",
"Weli tenant-kan hab lacag-bixin oo shidan ma leh." to "لا توجد طريقة دفع مفعّلة لهذا المتجر بعد.",
"Habka lacag bixinta taabo, kadib geli labada lambar." to "اضغط طريقة الدفع ثم أدخل الرقمين.",
"Geli labada lambar" to "أدخل الرقمين",
"LAMBARKA LACAGTA DIRAAYO" to "رقم الدافع",
"LAMBARKA XIRMADA HELAAYO" to "رقم المستلم",
"Lambarka lacagta laga jarayo" to "الرقم الذي سيُخصم منه",
"Lambarka xirmada loo dirayo" to "الرقم الذي سيستلم الباقة",
"Lambarka ADSL-ka (7 lambar bilaabanaya 1)" to "رقم ADSL (7 أرقام تبدأ بـ 1)",
"Xaqiiji dalabka" to "تأكيد الطلب",
"Hubi dalabka" to "تحقق من الطلب",
"Hubi labada lambar iyo qiimaha xirmada." to "تحقق من الرقمين وسعر الباقة.",
"MAYA" to "لا",
"HAA IIBSO" to "نعم، اشترِ",
"IIBSO" to "اشترِ",
"XAQIIJIN IIBSI" to "تأكيد الشراء",
"Sug…" to "انتظر…",
"Dalabka waa la diiwaangeliyey. Lacagta ka xaqiiji dialer-ka." to "تم تسجيل الطلب. أكّد الدفع في لوحة الاتصال.",
"Lacagta ka xaqiiji dialer-ka." to "أكّد الدفع في لوحة الاتصال.",
"Dialer-ka telefoonka lama helin." to "لم يتم العثور على لوحة الاتصال.",
"Adeeggu wuu daahay. Hubi xaaladda lacagta." to "انتهت مهلة الخدمة. تحقق من حالة الدفع.",
"Xaaladda lacagta lama xaqiijin." to "لم يتم تأكيد حالة الدفع.",
"Hubi internet-kaaga oo mar kale isku day." to "تحقق من الإنترنت وحاول مرة أخرى.",
"Hubi internet-kaaga." to "تحقق من الإنترنت.",
"Hubi qiimaha xirmada." to "تحقق من سعر الباقة.",
"Qiimaha xirmada hubi." to "تحقق من سعر الباقة.",
"Hubi xogta lacag-bixinta." to "تحقق من بيانات الدفع.",
"Habka lacag-bixinta lama helin." to "لم يتم العثور على طريقة الدفع.",
"Habka lacag-bixinta ee lambarka kaydsan lama helin. Isticmaal Badal Lambarka." to "لم يتم العثور على طريقة دفع الرقم المحفوظ. استخدم تغيير الرقم.",
"Hubi lambarrada kaydsan. Isticmaal Badal Lambarka." to "تحقق من الأرقام المحفوظة. استخدم تغيير الرقم.",
"Shirkaddan hadda receiver uma furna." to "هذه الشركة غير متاحة للمستلمين بعد.",
"Xiriirka adeegga lacag-bixinta wuu go’ay." to "انقطع الاتصال بخدمة الدفع.",
"Adeegga lama furi karo." to "تعذر فتح الخدمة.",
"Lambarka taageerada lama helin." to "لم يتم العثور على رقم الدعم.",
"Lambarka taageerada waa la soo raadinayaa." to "جارٍ البحث عن رقم الدعم.",
"Dooro sida aad rabto inaad nala soo xiriirto." to "اختر طريقة التواصل معنا.",
"Farriin WhatsApp ah" to "رسالة واتساب",
"Wicitaan toos ah" to "مكالمة مباشرة",
"Wac maamulka" to "اتصال بالإدارة",
"La xiriir maamulka" to "تواصل مع الإدارة",
"Eeg rasiidyada" to "عرض الإيصالات",
"Aan la akhrin" to "غير مقروء",
"Dhammaan akhri" to "تعليم الكل كمقروء",
"Dhammaan waad akhriday" to "تمت قراءة الكل",
"Ma jiraan ogeysiisyo aan la akhrin." to "لا توجد إشعارات غير مقروءة.",
"Fariimaha lama soo qaadi karin" to "تعذر تحميل الرسائل",
"Dib u isku day" to "حاول مرة أخرى",
"Weli fariin kuma jirto" to "لا توجد رسائل بعد",
"Waxaad halkan ka arki doontaa fariimaha cusub" to "ستظهر الرسائل الجديدة هنا",
"Maanta" to "اليوم",
"Shalay" to "أمس",
"Ku laabo xirmooyinka" to "عودة إلى الباقات",
"Internet aad ku kalsoon tahay" to "إنترنت تثق به",
"Geli lambarka telefoonkaaga" to "أدخل رقم هاتفك",
"Login" to "تسجيل الدخول",
"Verify" to "تحقق",
"Geli lambar 9-god ah." to "أدخل رقمًا من 9 أرقام.",
"Geli 9 tiro oo ku bilaabma 63 ama 65." to "أدخل 9 أرقام تبدأ بـ 63 أو 65.",
"Koodkaagu waa" to "رمزك هو",
"Geli koodkan hoosta" to "أدخل هذا الرمز بالأسفل",
"Koodka Xaqiijinta" to "رمز التحقق",
"Code cusub" to "رمز جديد",
"Koodh cusub" to "رمز جديد",
"Bedel Lambarka Telefoonka" to "تغيير رقم الهاتف",
"Koodhku waa khaldan yahay." to "الرمز غير صحيح.",
"Koodhku wuu dhacay. Codso mid cusub." to "انتهت صلاحية الرمز. اطلب رمزًا جديدًا.",
"Bogga lama furi karin." to "تعذر فتح الصفحة.",
"Powered by Iftin Digital Solutions" to "بدعم من Iftin Digital Solutions",
"Secure privacy policy" to "سياسة الخصوصية الآمنة",
"Privacy Policy" to "سياسة الخصوصية",
"Lambarada" to "الأرقام",
"Iibso" to "اشترِ",
"Sii wad →" to "متابعة ←",
"Skip →" to "تخطي ←",
"🎉 Mahadsanid!" to "🎉 شكرًا لك!",
"📤 Lambarka lacagta laga dirayo" to "📤 رقم الدافع",
"📥 Lambarka internet-ka loo rabo" to "📥 رقم المستلم",
"Hadda adeeggan ma furna." to "هذه الخدمة غير متاحة بعد.",
"Lambarrada waa la diiwaangeliyey." to "تم تسجيل الأرقام.",
"Lambarrada telefoonka laguma kaydin. Mar kale isku day." to "تعذر حفظ أرقام الهاتف. حاول مرة أخرى.",
"Waxaad u baahan tahay internet si aad u diiwaangeliso lambarrada." to "تحتاج إلى الإنترنت لتسجيل الأرقام.",
"Lama diiwaangelin. Hubi internet-ka oo mar kale isku day." to "لم يتم التسجيل. تحقق من الإنترنت وحاول مرة أخرى.",
"Xogta shirkadda lama helin." to "لم يتم العثور على بيانات المتجر.",
"Bilow Iibsashada" to "ابدأ الشراء",
"Ka bax" to "خروج",
"Raadi dalab" to "بحث في الطلبات",
"Lambar, shirkad ama xirmo" to "رقم أو شركة أو باقة",
"Guulaystay" to "ناجح",
"Sugaya" to "قيد الانتظار",
"Fashilmay" to "فاشل",
"Hubinaya…" to "جارٍ التحقق…",
"Sugayso..." to "جارٍ التحميل...",
"Wali dalabo ma samayn lambarkaan" to "لا توجد طلبات لهذا الرقم بعد",
"Waxaad halkan ka arki doontaa dalabyadaada." to "ستظهر طلباتك هنا.",
"Wax dalab ah lama helin" to "لم يتم العثور على طلبات",
"Isku day lambar, shirkad ama xirmo kale." to "جرّب رقمًا أو شركة أو باقة أخرى.",
"Weli dalab ma jiro" to "لا توجد طلبات بعد",
"Faahfaahinta Dalabka" to "تفاصيل الطلب",
"Faahfaahinta dalabka waa la kaydiyey." to "تم حفظ تفاصيل الطلب.",
"Sawirka dalabka lama kaydin. Mar kale isku day." to "تعذر حفظ صورة الطلب. حاول مرة أخرى.",
"Sawirka dalabka lama wadaagi karin. Mar kale isku day." to "تعذر مشاركة صورة الطلب. حاول مرة أخرى.",
"Dalabka" to "الطلب",
"Xirmada" to "الباقة",
"Qiimaha" to "السعر",
"Qiimaha xirmada" to "سعر الباقة",
"Shirkadda" to "الشركة",
"Habka bixinta" to "طريقة الدفع",
"Habka lacag bixinta" to "طريقة الدفع",
"Laga diray" to "أُرسل من",
"Loo dirayo" to "أُرسل إلى",
"Lambarka lacagta laga diray" to "رقم الدافع",
"Lambarka xirmada loo rabay" to "رقم المستلم",
"Taariikhda" to "التاريخ",
"Tariikhda dalabka" to "تاريخ الطلب",
"Xaaladda dalabka" to "حالة الطلب",
"Nooca dalabka" to "نوع الطلب",
"Koodhka xaqiijinta" to "رمز التحقق",
"Download" to "تنزيل",
"Share" to "مشاركة",
"Lawadaag" to "مشاركة",
"Copy" to "نسخ",
"aan la akhrin" to "غير مقروء",
"ama" to "أو",
"Luqadda" to "اللغة",
"Dark Mode" to "الوضع الليلي",
"Points & Rewards" to "النقاط والمكافآت",
"Points" to "نقطة",
"Mobile Internet" to "إنترنت الهاتف",
"Qiimey" to "قيّم",
"Soo degso" to "حمّل",
"Internet bundles iibso si fudud!" to "اشترِ باقات الإنترنت بسهولة!",
"Online" to "متصل",
"Manual" to "يدوي",
"Auto Top-Up" to "شحن تلقائي",
"Lambarka" to "الرقم",
"Dalabka #" to "الطلب #",
"Your data is secure" to "بياناتك آمنة",
"Privacy questions, access requests, corrections, and deletion requests" to "أسئلة الخصوصية وطلبات الوصول والتصحيح والحذف",
"Privacy Policy — Website" to "سياسة الخصوصية — الموقع",
"Last updated: October 4, 2026" to "آخر تحديث: 4 أكتوبر 2026",
"Website" to "الموقع",
"Support" to "الدعم",
", operated by Iftin Digital Solutions, is committed to protecting your privacy. This Privacy Policy explains what information the app processes, why it is used, when it may be shared, how long it may be retained, and how you can contact us about your data." to "، الذي تديره Iftin Digital Solutions، ملتزم بحماية خصوصيتك. توضح سياسة الخصوصية هذه المعلومات التي يعالجها التطبيق وسبب استخدامها ومتى قد تُشارك ومدة الاحتفاظ بها وكيفية التواصل معنا بشأن بياناتك.",
"Data We Collect" to "البيانات التي نجمعها",
"To provide internet-package purchasing and delivery, we may process your phone number, receiver number, order and transaction details, payment-provider references, and limited technical information needed for security, troubleshooting, notifications, and service delivery." to "لتقديم شراء باقات الإنترنت وتوصيلها، قد نعالج رقم هاتفك ورقم المستلم وتفاصيل الطلب والمعاملة ومراجع مزود الدفع ومعلومات تقنية محدودة لازمة للأمان واستكشاف الأخطاء والإشعارات وتقديم الخدمة.",
"How We Use Data" to "كيف نستخدم البيانات",
"We use this information to process purchases, deliver packages, show order history, prevent fraud or duplicate delivery, provide customer support, send service notifications, and improve reliability." to "نستخدم هذه المعلومات لمعالجة المشتريات وتوصيل الباقات وعرض سجل الطلبات ومنع الاحتيال أو التوصيل المكرر وتقديم الدعم وإرسال إشعارات الخدمة وتحسين الموثوقية.",
"Data Sharing" to "مشاركة البيانات",
"We do not sell personal data. We may share only the information necessary to provide the service with infrastructure/database providers, payment processors, telecom operators, notification providers, and other vendors acting on our behalf, or when required by law." to "لا نبيع البيانات الشخصية. قد نشارك فقط المعلومات اللازمة لتقديم الخدمة مع مزودي البنية التحتية وقواعد البيانات ومعالجي الدفع ومشغلي الاتصالات ومزودي الإشعارات وغيرهم ممن يعملون نيابة عنا، أو عند اشتراط القانون.",
"Security" to "الأمان",
"We use access controls, encrypted network connections, tenant isolation, and other reasonable technical and organizational safeguards designed to protect user information from unauthorized access, loss, or misuse." to "نستخدم ضوابط الوصول واتصالات شبكة مشفرة وعزل المتاجر وضمانات تقنية وتنظيمية معقولة لحماية معلومات المستخدم من الوصول غير المصرح به أو الفقدان أو سوء الاستخدام.",
"Retention and Deletion" to "الاحتفاظ والحذف",
"We retain order, transaction, and support records only for as long as reasonably necessary to provide the service, meet legal or accounting obligations, resolve disputes, and prevent fraud. You may request deletion of personal data that we are not legally required to retain." to "نحتفظ بسجلات الطلبات والمعاملات والدعم فقط للمدة اللازمة بشكل معقول لتقديم الخدمة والوفاء بالالتزامات القانونية أو المحاسبية وحل النزاعات ومنع الاحتيال. يمكنك طلب حذف البيانات الشخصية التي لا يلزمنا القانون بالاحتفاظ بها.",
"Notifications" to "الإشعارات",
"If notifications are enabled, we may use a device notification identifier to send order or service updates. You can disable notifications in your device settings." to "إذا كانت الإشعارات مفعّلة، قد نستخدم معرّف إشعارات الجهاز لإرسال تحديثات الطلب أو الخدمة. يمكنك تعطيل الإشعارات من إعدادات جهازك.",
"Your Rights" to "حقوقك",
"You may request access, correction, or deletion of your personal data, subject to applicable legal and operational requirements. Contact us using the support information below." to "يمكنك طلب الوصول إلى بياناتك الشخصية أو تصحيحها أو حذفها، وفقًا للمتطلبات القانونية والتشغيلية المعمول بها. تواصل معنا عبر معلومات الدعم أدناه."
)

@Composable
internal fun Storefront(catalog: JSONObject, providerId: String?, selectProvider: (String?) -> Unit, loadNotifications: (String) -> org.json.JSONArray, loadPayments: (JSONObject) -> org.json.JSONArray, signedInPhone: String, loadSupportContacts: (String) -> JSONObject, catalogRevision: Int = 0) {
    val classicDesign = usesClassicStorefront(catalog)
    val context = LocalContext.current
    LaunchedEffect(classicDesign) { AppUi.applyDesign(context, classicDesign) }
    val classicBar = if (classicDesign)
        themeColor(catalog.getJSONObject("tenant").optString("primary_color"), Color(0xFF344252)) else null
    AppUiRoot(systemBarColor = classicBar) { StorefrontInner(catalog, providerId, selectProvider, loadNotifications, loadPayments, signedInPhone, loadSupportContacts, catalogRevision) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StorefrontInner(catalog: JSONObject, providerId: String?, selectProvider: (String?) -> Unit, loadNotifications: (String) -> org.json.JSONArray, loadPayments: (JSONObject) -> org.json.JSONArray, signedInPhone: String, loadSupportContacts: (String) -> JSONObject, catalogRevision: Int = 0) {
    val tenant = catalog.getJSONObject("tenant")

    val primary = themeColor(tenant.optString("primary_color"), Color(0xFF344252))
    if (P.primary != primary) P.primary = primary
    val headerContent = P.accent
    val name = tenant.getString("name")
    val context = LocalContext.current
    var online by remember { mutableStateOf(connectedNow(context)) }
    // Event-driven connectivity: no 10s polling wakeups on the main thread.
    DisposableEffect(context) {
        val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
            as? android.net.ConnectivityManager
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) { online = connectedNow(context) }
            override fun onLost(network: android.net.Network) { online = connectedNow(context) }
            override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) {
                online = connectedNow(context)
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(callback) }
        online = connectedNow(context)
        onDispose { runCatching { cm?.unregisterNetworkCallback(callback) } }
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
            android.widget.Toast.makeText(context, tr("Adeegga lama furi karo.") + " +252$digits", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    fun openSupport(whatsapp: Boolean) {
        // Never make a working support button wait for a network request.
        supportDigits(contacts, whatsapp)?.let { launchSupport(it, whatsapp); return }
        if (supportBusy) return
        supportBusy = true
        android.widget.Toast.makeText(context, tr("Lambarka taageerada waa la soo raadinayaa."), android.widget.Toast.LENGTH_SHORT).show()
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
                else android.widget.Toast.makeText(context, tr("Lambarka taageerada lama helin."), android.widget.Toast.LENGTH_SHORT).show()
            } finally { supportBusy = false }
        }
    }
    var supportSheet by remember { mutableStateOf(false) }
    var profileSheet by remember { mutableStateOf(false) }
    val flags = catalog.optJSONObject("nativeFeatures")
    val classic = usesClassicStorefront(catalog)
    var voiceMuted by remember { mutableStateOf(NativeVoicePrompts.isMuted(context)) }
    fun toggleVoice() {
        if (classic) return
        voiceMuted = !voiceMuted
        NativeVoicePrompts.setMuted(context, voiceMuted)
        if (!voiceMuted) NativeVoicePrompts.replay(context)
    }
    val offlineEnabled = flags?.optBoolean("offline_mode", true) ?: true
    val nativeConfig = catalog.optJSONObject("nativeConfig") ?: JSONObject()
    val isHargeisa = usesHargeisaMarket(tenant)
    var shopError by rememberSaveable { mutableStateOf(false) }
    var featureScreen by rememberSaveable { mutableStateOf<String?>(null) }
    val usesShillings = nativeUsesShillings(catalog)
    val receiverRoutes = remember(catalog) { nativeReceiverRoutes(catalog) }
    fun rewardPoints(pack: JSONObject): Double =
        if (online && catalog.optBoolean("rewardsEnabled", false))
            catalog.optJSONObject("rewardPackagePoints")?.optDouble(pack.optString("id"), 0.0) ?: 0.0
        else 0.0
    val providers = remember(catalog) { catalog.optJSONArray("providers").rows() }
    // Parsed once per catalog: category rows + visible packages per provider
    // were re-filtered (with BigDecimal price parses) on every recomposition,
    // featured lookup and popular-package tap.
    val allCategories = remember(catalog) { catalog.optJSONArray("categories").rows() }
    val visibleByProvider = remember(catalog) { mutableMapOf<String, List<JSONObject>>() }
    fun visiblePackages(id: String): List<JSONObject> = visibleByProvider.getOrPut(id) {
        val activeCategories = allCategories
            .filter { it.optString("provider_id") == id }.map { it.optString("id") }.toSet()
        catalog.optJSONObject("packages")?.optJSONArray(id).rows().filter { pack ->
            val category = pack.optString("category_id")
            !pack.optBoolean("is_discovery_root") && (pack.optString("selling_price").toBigDecimalOrNull()?.signum() ?: 0) > 0 &&
                (category.isBlank() || category == "null" || category in activeCategories)
        }
    }
    // Bundled category artwork resolved once per catalog (was SHA-256 +
    // bundledCategories scan per tile per recomposition).
    val bundledCategoryPaths = remember(catalog) {
        val bundled = catalog.optJSONArray("bundledCategories").rows()
        allCategories.mapNotNull { category ->
            val source = category.optString("category_image").trim()
            if (source.isBlank() || source == "null") return@mapNotNull null
            val key = bannerSourceKey(source)
            val path = bundled.firstOrNull {
                it.optString("id") == category.optString("id") && it.optString("native_source_key") == key
            }?.optString("category_image")?.takeIf { it.startsWith("/offline-assets/tenant-bootstrap/") }
            path?.let { category.optString("id") to it }
        }.toMap()
    }
    // Prewarm a small local batch only after selecting a provider.
    // The home screen no longer fetches every category in the catalog.
    val densityForWarm = androidx.compose.ui.platform.LocalDensity.current.density
    val warmCategories = remember(allCategories, providerId) {
        if (providerId == null) emptyList() else allCategories.filter { it.optString("provider_id") == providerId }.take(12)
    }
    LaunchedEffect(warmCategories, catalogRevision) {
        if (warmCategories.isEmpty()) return@LaunchedEffect
        delay(250)
        withContext(Dispatchers.IO) {
            warmCategoryImages(context, warmCategories, bundledCategoryPaths, (48 * densityForWarm).toInt().coerceAtLeast(1), catalogRevision, false)
        }
    }
    // First-open preload (items 2+6): provider logos, payment logos and
    // package/provider artwork decode off-thread as soon as the catalog
    // arrives, before the user reaches those screens.
    LaunchedEffect(catalog, catalogRevision, online) {
        withContext(Dispatchers.IO) {
            val limit = (64 * densityForWarm).toInt().coerceAtLeast(1)
            warmStorefrontImages(context,
                providers.map { it.optString("provider_logo") } +
                catalog.optJSONArray("paymentProviders").rows().map { paymentLogoUrl(it) },
                limit, catalogRevision, online, stripBackground = true)
            warmStorefrontImages(context,
                allCategories.map { it.optString("category_image") },
                (52 * densityForWarm).toInt().coerceAtLeast(1), catalogRevision, online)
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
    // Featured/popular is admin-selected only (tenant admin, max 5).
    // No hardcoded/default fallback: empty selection shows no section.
    val popular = remember(catalog, featured) { featured.take(5) }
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
    val unreadNotifications = remember(notificationRows, seenNotifications) { notificationRows?.count { notificationKey(it) !in seenNotifications } ?: 0 }
    val settingsPrefs = remember(tenantId) { context.getSharedPreferences("xirmo-settings", android.content.Context.MODE_PRIVATE) }
    var bigText by remember(tenantId) { mutableStateOf(settingsPrefs.getBoolean("$tenantId:big_text", false)) }
    var purchaseId by rememberSaveable { mutableStateOf<String?>(null) }
    var purchaseFromPopular by rememberSaveable { mutableStateOf(false) }
    var offlinePurchaseId by remember { mutableStateOf<String?>(null) }
    val provider = providers.firstOrNull { it.optString("id") == providerId }
    val providerName = provider?.optString("provider_name").orEmpty()
    val brand = providerColor(providerName)
    val categories = remember(allCategories, providerId) {
        allCategories.filter { it.optString("provider_id") == providerId }
    }
    val category = categories.firstOrNull { it.optString("id") == categoryId }
    var featuredId by rememberSaveable { mutableStateOf<String?>(null) }
    val showPackages = category != null || (provider != null && (categories.isEmpty() || (classic && featuredId != null && categoryId == null)))
    val allProviderPackages = remember(catalog, providerId) { visiblePackages(providerId.orEmpty()) }
    val packages = remember(allProviderPackages, categoryId, category) {
        allProviderPackages.filter { category == null || it.optString("category_id") == categoryId }
    }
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
    // Classic opens the exact category and highlights the selected bundle.
    // Resolve by stable IDs from the current catalog, not names or demo prices.
    fun openClassicPopular(entry: JSONObject) {
        if (!online) return
        val entryProviderId = entry.optString("provider_id")
        val packId = entry.optString("package_id").ifBlank { entry.optString("id") }
        val pack = visiblePackages(entryProviderId).firstOrNull { it.optString("id") == packId } ?: return
        purchaseId = null
        purchaseFromPopular = false
        offlinePurchaseId = null
        offline = false
        featuredId = packId
        categoryId = pack.optString("category_id").takeUnless { it.isBlank() || it == "null" }
        selectProvider(entryProviderId)
    }
    // Current Xirmo design retains its direct checkout behavior.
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
    val allowedSenders = remember(catalog) {
        catalog.optJSONArray("paymentProviders").rows()
            .filterNot { it.optBoolean("is_waafipay") }
            .flatMap { paymentSenderPrefixes(it) }.distinct()
    }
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
        if (!classic) NativeVoicePrompts.play(context, "offline")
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
    val preloadContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(tenant.optString("id"), signedInPhone) {
        withContext(Dispatchers.IO) { preloadFeatures(preloadContext, tenant.optString("id"), signedInPhone) }
    }
    LaunchedEffect(featureScreen) { if (featureScreen != null) NativeVoicePrompts.stop() }
    when (featureScreen) {
        "rewards" -> { RewardsScreen(tenant, primary, signedInPhone, { featureScreen = null }) { openSupport(true) }; return }
        "shop" -> { ShopScreen(tenant, primary, { featureScreen = null }) { supportSheet = true }; return }
        "sim" -> { SimScreen(tenant, primary, catalog.optBoolean("simWaafiEnabled", false),
            catalog.optString("simWhatsapp")) { featureScreen = null }; return }
    }
    val home = providerId == null && tab == 0 && !offline && !offlineSetup && purchase == null
    val grid = showPackages && purchase == null && tab == 0
    // Xirmo voice prompts only; Classic stays silent.
    LaunchedEffect(classic, home, providerId, categoryId, grid, purchase?.optString("id"), offline, featureScreen) {
        if (classic || featureScreen != null) { NativeVoicePrompts.stop(); return@LaunchedEffect }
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
    Column(Modifier.fillMaxSize().background(when {
        classic && !AppUi.dark -> Color(0xFFF5F7FB)
        grid || tab != 0 -> P.bg
        else -> P.header
    })) {
        // Home/tab header (AFTER): logo left + tenant name, sound right only.
        // No profile/bell buttons; profile stays in Settings, unread badge
        // lives on the Alerts bottom-nav tab. Sub-screens keep back/title.
        val subScreen = purchase != null || (tab == 0 && provider != null)
        if (classic) {
            val title = when {
                purchase != null -> tr("Dooro habka lacag bixinta")
                tab == 1 -> "Dhaq dhaqaaqaaga"
                tab == 2 -> "Notifications"
                tab == 3 -> if (signedInPhone.startsWith("+")) signedInPhone else if (signedInPhone.startsWith("252")) "+$signedInPhone" else "+252$signedInPhone"
                grid -> category?.optString("category_name") ?: providerName
                provider != null -> "$name - $providerName"
                offline -> "Offline Mode"
                else -> name
            }
            ClassicHeader(title, if (tab == 3) tr("Verified Account") else if (grid && category != null) providerName else "",
                if (grid) brand else primary, grid, !home, subScreen && tab != 3, home, ::back,
                onSupport = { openSupport(false) })
        } else {
        Row(
            Modifier.fillMaxWidth().background(P.header)
                .height(70.dp).padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (subScreen) {
                IconButton(onClick = { back() },
                    modifier = if (grid) Modifier.size(40.dp).background(P.card, RoundedCornerShape(12.dp)).border(1.dp, P.border, RoundedCornerShape(12.dp))
                    else Modifier.size(44.dp).background(P.tint, RoundedCornerShape(14.dp))) {
                    Icon(Icons.Outlined.ArrowBack, tr("Dib u noqo"), tint = P.accent, modifier = Modifier.size(22.dp))
                }
                Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            when {
                                purchase != null -> tr("Lacag bixinta")
                                showPackages -> category?.optString("category_name")?.takeIf { it.isNotBlank() } ?: providerName
                                else -> providerName
                            },
                            color = P.ink, fontSize = if (grid) 21.sp else if (purchase != null) 16.sp else 17.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold,
                            textAlign = if (grid) TextAlign.Start else TextAlign.Center
                        )
                        val subtitle = when {
                            purchase != null -> providerName
                            showPackages && category != null -> providerName
                            provider != null -> name
                            else -> ""
                        }
                        if (subtitle.isNotBlank()) Text(subtitle, color = P.muted, fontSize = 12.sp, maxLines = 1)
                    }
                }
                if (purchase != null) {
                    Spacer(Modifier.size(44.dp))
                } else {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        StorefrontImage(provider?.optString("provider_logo").orEmpty(), Modifier.size(44.dp),
                            providerLogo(providerName), stripBackground = true)
                    }
                }
            } else {
                if (tenant.optString("logo_url").isNotBlank()) {
                    StorefrontImage(tenant.optString("logo_url"), Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)),
                        fallback = "tenant-login-logo.png", placeholderText = name, stripBackground = true)
                }
                Spacer(Modifier.width(10.dp))
                // Tenant name from tenant settings (never hardcoded). Auto-shrink
                // 22sp -> 16sp minimum to fit one line; then ellipsis "...".
                BoxWithConstraints(Modifier.weight(1f)) {
                    val measurer = rememberTextMeasurer()
                    val density = LocalDensity.current
                    val maxWidthPx = with(density) { maxWidth.toPx() }
                    val nameSize = remember(name, maxWidthPx) {
                        var size = 22
                        while (size > 16) {
                            val w = measurer.measure(name, TextStyle(fontSize = size.sp, fontWeight = FontWeight.ExtraBold)).size.width
                            if (w <= maxWidthPx) break
                            size--
                        }
                        size
                    }
                    Text(name, color = if (AppUi.dark) Color(0xFF8FB8FF) else Color(0xFF1E3A8A),
                        fontSize = nameSize.sp, maxLines = 1, softWrap = false,
                        overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.width(10.dp))
                IconButton(onClick = ::toggleVoice, modifier = Modifier.size(44.dp)
                    .background(if (AppUi.dark) Color(0xFF16324F) else Color(0xFFE3F0FF), RoundedCornerShape(14.dp))) {
                    Icon(if (voiceMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                        if (voiceMuted) tr("Codka shid") else tr("Codka demi"),
                        tint = if (AppUi.dark) Color(0xFF7FB3FF) else Color(0xFF2563EB),
                        modifier = Modifier.size(22.dp))
                }
            }
        }
        // Subtle header shadow 0 2px 8px rgba(0,0,0,0.08) instead of border.
        Box(Modifier.fillMaxWidth().height(8.dp)
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.08f), Color.Transparent))))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        screenStates.SaveableStateProvider(screenKey) {
            val listState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
            val featuredIndex = remember(packages, featuredId) { packages.indexOfFirst { it.optString("id") == featuredId } }
            LaunchedEffect(featuredId, featuredIndex, showPackages, purchase, tab) {
                if (showPackages && featuredIndex >= 0 && purchase == null && tab == 0) {
                    if (classic) {
                        val target = featuredIndex / 2 + 1
                        val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == target && it.offset + it.size <= listState.layoutInfo.viewportEndOffset && it.offset >= listState.layoutInfo.viewportStartOffset }
                        if (!visible) listState.scrollToItem(if (target == 1) 0 else target)
                    } else listState.scrollToItem((if (grid) featuredIndex / 2 else featuredIndex) + 1)
                }
            }
            // Dejinta renders its own LazyColumn (below): as one giant item
            // in this list the whole page was measured/composed at once,
            // which made its scroll heavy unlike the subdivided home page.
            if (classic && purchase != null) {
                key(purchaseId) { PurchasePreview(catalog, purchase, providerId.orEmpty(), brand, loadPayments, false, signedInPhone, usesShillings, classic = true) { closePurchase() } }
            } else if (tab == 3 && purchase == null) {
                TenantSettings(tenant, primary, signedInPhone, ::openSupport, bigText, classic = classic) { value -> bigText = value; settingsPrefs.edit().putBoolean("$tenantId:big_text", value).apply() }
            } else LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = when {
                    classic && grid -> PaddingValues(bottom = 18.dp)
                    classic && home -> PaddingValues(start=13.dp,end=13.dp,top=17.dp,bottom=75.dp)
                    classic -> PaddingValues(16.dp)
                    purchase != null -> PaddingValues(bottom = 92.dp)
                    grid -> PaddingValues(top = 18.dp, bottom = 92.dp)
                    home -> PaddingValues(start=17.dp,end=17.dp,top=14.dp,bottom=92.dp)
                    else -> PaddingValues(start=17.dp,end=17.dp,top=0.dp,bottom=92.dp)
                },
                verticalArrangement = Arrangement.spacedBy(if (classic) { if (grid) 12.dp else 15.dp } else if (grid) 12.dp else if (tab == 0 && provider == null) 0.dp else 12.dp)
            ) {
                if (purchase != null) {
                    item { key(purchaseId) { PurchasePreview(catalog, purchase, providerId.orEmpty(), brand, loadPayments, false, signedInPhone, usesShillings, classic = classic) { closePurchase() } } }
                } else if (tab == 2) {
                    item { if (classic) ClassicNotifications(notificationRows, notificationsFailed, primary, { notificationsAttempt++ }) { row -> markNotificationsSeen(listOf(notificationKey(row))) } else NotificationsPage(notificationRows, notificationsFailed, primary, seenNotifications, ::notificationKey, { markNotificationsSeen(it) }, { notificationsAttempt++ }, bigText) }
                } else if (tab == 1) {
                    item { CustomerOrders(tenant.getString("id"), primary = primary, providers = providers, usesShillings = usesShillings, onBrowse = { selectTab(0) }) }
                } else if (!showPackages) {
                    item { Box(Modifier.padding(top = if (classic || provider == null) 0.dp else 14.dp)) { StorefrontBanners(catalog, primary, online, classic) } }
                    item {
                        if (classic) Text(if (provider == null) "Dooro shirkada aa rabtid" else "Dooro Nooca Internet-ka",
                            fontWeight = FontWeight.Bold, fontSize = 16.sp, color = P.ink)
                        else Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (provider == null) tr("Dooro shirkadda") else providerName,
                                Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 19.sp, color = P.ink)
                            if (provider != null) TextButton(onClick = { back() }) {
                                Icon(Icons.Outlined.ArrowBack, null, Modifier.size(17.dp), tint = primary)
                                Spacer(Modifier.width(4.dp))
                                Text(tr("Shirkadaha"), color = primary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    val labels = if (provider == null) providers else categories
                    val count = labels.size + if (provider == null && !offline && offlineEnabled) 1 else 0
                    items(count = (count + 2) / 3, key = { row -> labels.getOrNull(row * 3)?.optString("id")?.takeIf { it.isNotBlank() } ?: "row$row" }) { row ->
                        Row(Modifier.fillMaxWidth().padding(bottom = if (classic) 0.dp else 10.dp), horizontalArrangement = Arrangement.spacedBy(if (classic) 9.dp else 10.dp)) {
                            repeat(3) { column ->
                                val index = row * 3 + column
                                val item = labels.getOrNull(index)
                                if (item == null && index >= count) {
                                    Spacer(Modifier.weight(1f))
                                } else {
                                    val label = item?.optString(if (provider == null) "provider_name" else "category_name") ?: tr("Offline Mode")
                                    val shape = RoundedCornerShape(if (classic) 12.dp else 19.dp)
                                    val color = if (provider == null) providerColor(label, border = true) else brand
                                    Column(
                                        Modifier.weight(1f).offlineEffect(home && !online && item != null, home && !online && item == null)
                                            .then(if (classic) Modifier.heightIn(min = if (provider == null) 99.dp else 114.dp) else Modifier.height(if (provider == null) 106.dp else 114.dp))
                                            .clip(shape).background(if (item == null) { if (classic) primary else P.tint } else P.card)
                                            .border(if (classic && provider == null) 1.5.dp else 1.dp,
                                                if (classic) { if (item == null) primary else color } else P.border, shape)
                                            .clickable(enabled = !home || online || item == null) {
                                                when {
                                                    item == null -> openSavedOffline()
                                                    provider == null -> { featuredId = null; selectProvider(item.getString("id")) }
                                                    else -> { featuredId = null; categoryId = item.getString("id") }
                                                }
                                            }.padding(8.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        if (item == null) {
                                            if (classic) Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = .30f)), contentAlignment = Alignment.Center) {
                                                Icon(Icons.Outlined.WifiOff, null, tint = tenantBarContentColor(primary), modifier = Modifier.size(24.dp))
                                            } else Icon(Icons.Outlined.WifiOff, null, tint = P.accent, modifier = Modifier.size(32.dp))
                                        } else StorefrontImage(
                                            item.optString(if (provider == null) "provider_logo" else "category_image"),
                                            if (classic) Modifier.size(if (provider == null) 58.dp else 52.dp, if (provider == null) 43.dp else 52.dp) else Modifier.size(if (provider == null) 64.dp else 46.dp, if (provider == null) 48.dp else 46.dp),
                                            if (provider == null) providerLogo(label) else null,
                                            bundledPath = if (provider != null) bundledCategoryPaths[item.optString("id")] else null,
                                            networkAvailable = online,
                                            imageRevision = catalogRevision,
                                            emptyIcon = if (provider == null) Icons.Outlined.Smartphone else when (label.lowercase(Locale.ROOT)) {
                                                "casri bundle" -> Icons.Outlined.Bolt
                                                "muraad" -> Icons.Outlined.Smartphone
                                                "vip bundle" -> Icons.Outlined.Star
                                                else -> Icons.Outlined.Wifi
                                            },
                                            iconTint = color,
                                            // Xirmo dark: strip white logo background (Classic unchanged)
                                            stripBackground = !classic && provider == null,
                                            placeholderText = null
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(label, modifier = if (provider != null && classic) Modifier.fillMaxWidth().basicMarquee() else if (provider != null) Modifier.fillMaxWidth() else Modifier,
                                            fontSize = if (classic) { if (provider == null) 13.sp else 12.sp } else 13.sp, fontWeight = FontWeight.SemiBold,
                                            textAlign = TextAlign.Center, color = if (item == null) { if (classic) tenantBarContentColor(primary) else P.accent } else P.ink, maxLines = if (provider != null) 1 else 2)
                                    }
                                }
                            }
                        }
                    }
                    if (provider == null && !offline) {
                        if (online && catalog.optBoolean("shopEnabled",false)) item {
                            HomeLink(Icons.Outlined.ShoppingBag, tr("Dukaanka"), tr("Alaab tayo leh ka iibso halkan"), tr("Booqo →"), primary) {
                                featureScreen = "shop"
                            }
                        }
                        if (online && (catalog.optBoolean("simEnabled",false) || catalog.optBoolean("rewardsEnabled",false))) item {
                            Text(tr("Adeegyada Cusub"), fontWeight = FontWeight.Bold, fontSize = if (classic) 16.sp else 15.sp,
                                color = primary, modifier = Modifier.padding(top = 6.dp, bottom = if (classic) 8.dp else 11.dp))
                            if (catalog.optBoolean("simEnabled",false)) {
                                if (classic) ClassicSimCard(providers, primary) { featureScreen = "sim" }
                                else HomeLink(Icons.Outlined.SimCard, tr("Iibso SIM Card VIP"), tr("Dalbo SIM kaaga cusub hadda"), tr("Bilaw →"), primary) {
                                    featureScreen = "sim"
                                }
                            }
                            if (catalog.optBoolean("simEnabled",false) && catalog.optBoolean("rewardsEnabled",false)) Spacer(Modifier.height(10.dp))
                            if (catalog.optBoolean("rewardsEnabled",false)) {
                                HomeLink(Icons.Outlined.Star, tr("Points & Rewards"), tr("Eeg abaalmarintaada"), if (classic && AppUi.lang == "en") "Visit →" else tr("Booqo →"), primary, classic = classic) {
                                    featureScreen = "rewards"
                                }
                            }
                        }
                        if (classic && popular.isNotEmpty()) item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.TrendingUp, null, tint = primary, modifier = Modifier.size(20.dp))
                                Text("Xirmooyinka ugu caansan", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = P.ink)
                            }
                            Spacer(Modifier.height(12.dp))
                            Column(Modifier.offlineEffect(!online, false), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                popular.forEach { entry ->
                                    ClassicPopularRow(entry, providers, primary, usesShillings) {
                                        openClassicPopular(entry)
                                    }
                                }
                            }
                        } else if (popular.isNotEmpty()) item {
                            Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(tr("Xirmooyinka caanka ah"), Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 19.sp, color = P.ink)
                                TextButton(onClick = {
                                    popular.firstOrNull()?.optString("provider_id")?.takeIf { it.isNotBlank() }?.let { selectProvider(it) }
                                }) { Text(tr("Dhammaan"), color = P.accent, fontWeight = FontWeight.SemiBold) }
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
                            TenantFeedback(Icons.Outlined.ShoppingBag, tr("Weli xirmo lama heli karo"), tr("Qaybtan hadda xirmo kuma jirto."), primary, tr("Dib u noqo"), ::back)
                        }
                    }
                    if (grid) {
                        if (classic) item {
                            val promotion = nativeConfig.optString("promotion_text").takeUnless { it.isBlank() || it == "null" }
                                ?: if (offlineEnabled) "$name ka iibso Internet adigoona qof wicin, waqti kasta, xitaa offline!"
                                else "$name ka iibso Internet adigoona qof wicin, waqti kasta!"
                            Box(Modifier.fillMaxWidth().background(primary.copy(alpha = .06f)).padding(horizontal = 13.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                                Text(promotion, color = P.ink, textAlign = TextAlign.Center, fontSize = 13.sp, lineHeight = 18.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth())
                            }
                        }
                        packages.chunked(2).forEach { pair ->
                            item(key = pair.first().getString("id")) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = if (classic) 10.dp else 17.dp), horizontalArrangement = Arrangement.spacedBy(if (classic) 9.dp else 12.dp)) {
                                    pair.forEach { pack ->
                                        Box(Modifier.weight(1f)) {
                                            if (classic) ClassicOffer(pack, brand, usesShillings, rewardPoints(pack), pack.optString("id") == featuredId) { choosePackage(pack) }
                                            else TenantOffer(pack, brand, providerName, provider?.optString("provider_logo").orEmpty(), usesShillings, rewardPoints = rewardPoints(pack), featured = pack.optString("id") == featuredId) { choosePackage(pack) }
                                        }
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
            // Support FAB: circular, bottom-right of the content area,
            // fully above the bottom nav (nav is a sibling below this Box).
            if (!classic || home) Box(
                Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp)
                    .size(if (classic) 54.dp else 58.dp).shadow(6.dp, CircleShape).clip(CircleShape)
                    .background(primary).clickable { supportSheet = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.HeadsetMic, tr("Taageero"),
                    tint = tenantBarContentColor(primary), modifier = Modifier.size(27.dp))
            }
        }
        if (offline && tab == 0 && provider != null && category == null && purchase == null) {
            val editShape = RoundedCornerShape(12.dp)
            OutlinedButton(
                onClick = { offlineSetup = true },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                    .heightIn(min = 48.dp),
                shape = editShape,
                border = androidx.compose.foundation.BorderStroke(2.dp, primary),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = P.card, contentColor = primary)
            ) {
                Icon(Icons.Outlined.Edit, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Badal Lambarka"), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }
        if (purchase == null && !grid) {
            if (classic) ClassicNavigation(tab, primary, ::selectTab)
            else StorefrontNavigation(tab, primary, unreadNotifications, ::selectTab)
        }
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

private val StorefrontTabs get() = listOf(
    StorefrontTab(tr("Hoyga"), Icons.Outlined.Home, Icons.Outlined.Home),
    StorefrontTab(tr("Dalabyada"), Icons.Outlined.ReceiptLong, Icons.Outlined.ReceiptLong),
    StorefrontTab(tr("Ogeysiis"), Icons.Outlined.Notifications, Icons.Outlined.Notifications),
    StorefrontTab(tr("Dejinta"), Icons.Outlined.Tune, Icons.Outlined.Tune)
)

private val zeroUnitRegex = Regex("""(?i)0\s*(sms|mins?|minutes?)""")
private fun packageLabel(value: String): String =
    value.trim().takeUnless { it.equals("null", true) || it.matches(zeroUnitRegex) }.orEmpty()

private fun tenantBarContentColor(primary: Color): Color =
    if (primary.luminance() > .76f) P.ink else Color.White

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
            Modifier.fillMaxWidth().clip(RoundedCornerShape(25.dp))
                .background(P.header).border(1.dp, P.border, RoundedCornerShape(25.dp))
                .selectableGroup().padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            remember(AppUi.lang) { StorefrontTabs }.forEachIndexed { index, item ->
                val active = tab == index
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(19.dp))
                        .background(if (active) primary else Color.Transparent)
                        .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) })
                        .height(62.dp).padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(if (active) item.selectedIcon else item.icon, contentDescription = null,
                            tint = if (active) tenantBarContentColor(primary) else P.ink, modifier = Modifier.size(22.dp))
                        if (index == 2 && unreadNotifications > 0) Box(
                            Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-6).dp)
                                .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                                .background(primary, RoundedCornerShape(20.dp))
                                .border(2.dp, P.header, RoundedCornerShape(20.dp))
                                .padding(horizontal = 3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(if (unreadNotifications > 9) "9+" else unreadNotifications.toString(),
                                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(item.label, color = if (active) tenantBarContentColor(primary) else P.ink,
                        fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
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
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(P.tint),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = P.accent, modifier = Modifier.size(21.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = P.ink)
            if (subtitle.isNotBlank()) Text(subtitle, fontSize = 12.sp, color = P.muted)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = P.muted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun XirmoSheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(14.dp), contentAlignment = Alignment.Center) {
            Surface(
                Modifier.widthIn(max = 405.dp).fillMaxWidth(0.92f).heightIn(max = maxHeight * .92f),
                shape = RoundedCornerShape(24.dp), color = P.card
            ) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = P.ink)
                        IconButton(onClick = onClose, modifier = Modifier.size(44.dp).background(P.tint, RoundedCornerShape(14.dp))) {
                            Icon(Icons.Outlined.Close, tr("Xir"), tint = P.ink)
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
    XirmoSheet(tr("Akoonkayga"), onClose) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(P.tint).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(P.card), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Person, null, tint = P.accent, modifier = Modifier.size(25.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(tenant.optString("name"), color = P.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(if (signedInPhone.isNotBlank()) "+252 $signedInPhone" else "Macmiilka ${tenant.optString("name")}",
                    color = P.muted, fontSize = 12.sp)
            }
        }
        SheetRoute(Icons.Outlined.ReceiptLong, tr("Dalabyadayda"), tr("Eeg rasiidyada"), primary, onOrders)
        SheetRoute(Icons.Outlined.Notifications, tr("Ogeysiisyada"),
            if (unreadNotifications > 0) "$unreadNotifications " + tr("aan la akhrin") else tr("Dhammaan waad akhriday"), primary, onNotifications)
        SheetRoute(Icons.Outlined.Settings, tr("Dejinta"), "Ogeysiisyada iyo muuqaalka", primary, onSettings)
        SheetRoute(Icons.Outlined.HeadsetMic, tr("Taageero"), tr("La xiriir maamulka"), primary, onSupport)
    }
}

@Composable
private fun SupportSheet(tenant: JSONObject, primary: Color, onClose: () -> Unit, openSupport: (Boolean) -> Unit) {
    XirmoSheet(tr("Taageero"), onClose) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(P.tint).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(P.card), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.HeadsetMic, null, tint = P.accent, modifier = Modifier.size(25.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(tenant.optString("name"), color = P.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(tr("Dooro sida aad rabto inaad nala soo xiriirto."), color = P.muted, fontSize = 12.sp)
            }
        }
        SheetRoute(Icons.Outlined.Call, tr("Wac maamulka"), tr("Wicitaan toos ah"), primary) { openSupport(false) }
        SheetRoute(Icons.Outlined.ChatBubbleOutline, "WhatsApp", tr("Farriin WhatsApp ah"), primary) { openSupport(true) }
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
    val catalogProviders = remember(catalog) { catalog.optJSONArray("providers").rows() }
    val method = remember(catalog) { catalog.optJSONArray("paymentProviders").rows() }.firstOrNull {
        !it.optBoolean("is_waafipay") && paymentSenderPrefixes(it).any { prefix -> sender.startsWith(prefix) }
    }
    val network = catalogProviders.firstOrNull { it.optString("id") == providerId }?.optString("provider_name")?.trim()
    val isAdsl = pack.optString("connection_type_label").contains("ADSL", ignoreCase = true)
    val validReceiver = if (isAdsl) receiver.length == 7 && receiver.startsWith("1") else
        receiver.length == 9 && receiver.all { it in '0'..'9' } && nativeReceiverRoutes(catalog)[receiver.take(2)]?.equals(network,true) == true
    val price = pack.optString("selling_price").toBigDecimalOrNull()
    val error = when {
        sender.length != 9 || sender.any { it !in '0'..'9' } || !validReceiver -> tr("Hubi lambarrada kaydsan. Isticmaal Badal Lambarka.")
        method == null -> tr("Habka lacag-bixinta ee lambarka kaydsan lama helin. Isticmaal Badal Lambarka.")
        price == null || price.signum() <= 0 || (isHargeisa && price.stripTrailingZeros().scale() > 0) -> tr("Hubi qiimaha xirmada.")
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
                shape = RoundedCornerShape(24.dp), color = P.card
            ) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(tr("XAQIIJIN IIBSI"), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    PackageCard(pack, brand, usesShillings, checkoutSummary = true)
                    CheckoutNumber(tr("LAMBARKA LACAGTA DIRAAYO"), sender, brand, payment = method)
                    CheckoutNumber(tr("LAMBARKA XIRMADA HELAAYO"), receiver, brand, receiverProvider = catalogProviders.firstOrNull { it.optString("id") == providerId })
                    val amount = pack.optDouble("selling_price")
                    val displayPrice = if (usesShillings) String.format(Locale.US, "SHS %,.0f", amount)
                        else String.format(Locale.US, if (amount > 0 && amount < .10) "$%.4f" else "$%.2f", amount).trimEnd('0').trimEnd('.')
                    Text(when (AppUi.lang) { "ar" -> "هل تريد إرسال $displayPrice من $sender؟"; "so" -> "Ma hubtaa inaad $displayPrice ka dirtid $sender?"; else -> "Send $displayPrice from $sender?" },
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Color(0xFFDC2626)).padding(12.dp),
                        color = Color.White, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    if (error != null) TenantNotice(error, Color(0xFFB91C1C))
                    if (message.isNotBlank()) TenantNotice(message, Color(0xFFB91C1C))
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val shape = RoundedCornerShape(6.dp)
                        OutlinedButton(onClick = close, enabled = !busy, shape = shape, contentPadding = PaddingValues(0.dp), modifier = Modifier.weight(1f).height(42.dp)) {
                            Text(tr("MAYA"), fontWeight = FontWeight.Bold)
                        }
                        Button(enabled = error == null && !busy, shape = shape, contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.weight(1f).height(42.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = P.primary, contentColor = tenantBarContentColor(P.primary)),
                            onClick = {
                                if (!busy && method != null && price != null && error == null) {
                                    busy = true
                                    message = ""
                                    scope.launch {
                                        try {
                                            if (sender != offlineNumber(context, tenantId, "sender") || receiver != offlineNumber(context, tenantId, "receiver"))
                                                throw java.io.IOException(tr("Hubi lambarrada kaydsan. Isticmaal Badal Lambarka."))
                                            val dial = buildNativeDial(method, price)
                                            context.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", dial, null)))
                                            onClose()
                                        } catch (_: android.content.ActivityNotFoundException) {
                                            message = tr("Dialer-ka telefoonka lama helin.")
                                        } catch (e: java.io.IOException) {
                                            message = e.message ?: tr("Habka lacag-bixinta lama helin.")
                                        } catch (_: org.json.JSONException) {
                                            message = tr("Hubi xogta lacag-bixinta.")
                                        } finally { busy = false }
                                    }
                                }
                            }) {
                            Text(if (busy) tr("Sug…") else tr("HAA IIBSO"), fontWeight = FontWeight.Bold)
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
private fun PurchasePreview(catalog: JSONObject, pack: JSONObject, providerId: String, brand: Color, loadPayments: (JSONObject) -> org.json.JSONArray, offline: Boolean, signedInPhone: String, usesShillings: Boolean, classic: Boolean = false, onClose: () -> Unit) {
    val tenant = catalog.getJSONObject("tenant")
    val isHargeisa = usesHargeisaMarket(tenant)
    val context = LocalContext.current
    val cachedPayments = catalog.optJSONArray("paymentProviders")
    val catalogProviders = remember(catalog) { catalog.optJSONArray("providers").rows() }
    val offlineSender = if (offline) offlineNumber(context, tenant.getString("id"), "sender") else ""
    val cachedOfflineMethods = remember(cachedPayments, offline) {
        if (offline) catalog.optJSONArray("paymentProviders").rows().filter { !it.optBoolean("is_waafipay") } else emptyList()
    }
    var methods by remember(tenant, offline, cachedPayments) { mutableStateOf(if (offline) cachedOfflineMethods else cachedPayments.rows()) }
    var loading by remember(tenant, offline) { mutableStateOf(!offline && cachedPayments.rows().isEmpty()) }
    var failed by remember(tenant, offline) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(tenant.getString("id"), offline, retry, cachedPayments) {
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
    LaunchedEffect(methods) { if (!offline && methods.none { it.optString("id") == methodId }) methodId = methods.firstOrNull()?.optString("id") }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf("") }
    val selected = if (offline) {
        methods.firstOrNull { method -> paymentSenderPrefixes(method).any { prefix -> offlineSender.startsWith(prefix) } }
    } else {
        methods.firstOrNull { it.optString("id") == methodId }
    }
    if (!offline) Column(if (classic) Modifier.fillMaxSize() else Modifier) {
        // Xirmo bill header: carrier, big price, package details.
        val billProvider = catalogProviders.firstOrNull { it.optString("id") == providerId }
        val billAmount = pack.optDouble("selling_price")
        val billPrice = if (usesShillings) String.format(Locale.US, "Sh%,.0f", billAmount)
            else String.format(Locale.US, if (billAmount > 0 && billAmount < .10) "$%.4f" else "$%.2f", billAmount).trimEnd('0').trimEnd('.')
        if (!classic) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 10.dp, bottom = 23.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                StorefrontImage(billProvider?.optString("provider_logo").orEmpty(), Modifier.size(29.dp),
                    providerLogo(billProvider?.optString("provider_name").orEmpty()), stripBackground = true)
                Text(billProvider?.optString("provider_name").orEmpty(), fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, color = P.ink)
            }
            Text(billPrice, fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold,
                color = P.primary, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 10.dp))
            Text(pack.optString("package_name"), fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                color = P.ink, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            val billDetails = listOf(pack.optString("data_amount"), pack.optString("validity_days"),
                packageLabel(pack.optString("connection_type_label")))
                .map { it.trim() }.filter { it.isNotEmpty() && it != "null" }.distinct().joinToString(" · ")
            if (billDetails.isNotBlank()) Text(billDetails, fontSize = 13.sp, color = P.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(P.border))
        }
        val selectedTone = P.primary
        Column(
            if (classic) Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 17.dp)
            else Modifier.fillMaxWidth().padding(horizontal = 19.dp, vertical = 19.dp),
            verticalArrangement = Arrangement.spacedBy(if (classic) 14.dp else 10.dp)) {
        if (!classic) Text(tr("Dooro habka lacag bixinta"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = P.ink, modifier = Modifier.padding(bottom = 5.dp))
        if (loading && methods.isEmpty()) PaymentSkeleton(catalog.optJSONArray("paymentProviders")?.length()?.coerceIn(1, 5) ?: 2)
        if (failed) TenantFeedback(Icons.Outlined.WifiOff, tr("Hababka lacag-bixinta lama helin"), tr("Hubi internet-kaaga oo mar kale isku day."), brand, tr("Dib u isku day")) { retry++ }
        if (!failed) methods.forEach { method ->
            val id = method.optString("id")
            val name = method.optString("provider_name")
            val tone = paymentTone(name, brand)
            val picked = id == methodId
            val shape = RoundedCornerShape(if (classic) 13.dp else 17.dp)
            Row(
                Modifier.fillMaxWidth().heightIn(min = if (classic) 80.dp else 0.dp).clip(shape)
                    .background(if (classic && picked) primaryTint(selectedTone, .06f) else P.card)
                    .border(if (classic && picked) 1.7.dp else 1.dp, if (picked) selectedTone else P.border, shape)
                    .clickable { message = ""; methodId = id }.padding(horizontal = if (classic) 12.dp else 15.dp, vertical = if (classic) 14.dp else 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                // Wide stamp, not a square: DB payment logos (EVC Plus,
                // Jeeb, E-Dahab) are wide wordmarks; a square box shrank/
                // cropped them. Fit inside 64x46 shows the whole logo.
                Box(Modifier.size(if (classic) 54.dp else 64.dp, if (classic) 38.dp else 46.dp).clip(RoundedCornerShape(13.dp)).background(P.card)
                    .then(if (classic) Modifier else Modifier.border(1.dp, tone.copy(alpha = .45f), RoundedCornerShape(13.dp)).padding(4.dp)),
                    contentAlignment = Alignment.Center) {
                    // Database payment logo exactly as stored. A bundled
                    // fallback may only show when the DB has no logo at
                    // all: never another provider's artwork (eDahab must
                    // not show the Somtel logo), and never strip/recolour it.
                    StorefrontImage(paymentLogoUrl(method), Modifier.fillMaxSize(),
                        if (paymentLogoUrl(method).isBlank()) paymentLogo(name) else null,
                        crop = false, decodeWidthDp = 128,
                        emptyIcon = Icons.Outlined.Smartphone, iconTint = tone, stripBackground = false, showEmptyIconOnFailure = true)
                }
                Text(paymentDisplayName(name), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = P.ink)
                Box(Modifier.size(if (classic) 26.dp else 20.dp).background(if (picked) selectedTone else Color.Transparent, CircleShape)
                    .border(if (classic) 2.dp else 1.6.dp, if (picked) selectedTone else if (classic) Color(0xFF9CA3AF) else P.border, CircleShape), contentAlignment = Alignment.Center) {
                    if (picked) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(if (classic) 15.dp else 14.dp))
                }
            }
        }
        if (!loading && !failed && methods.isEmpty()) TenantFeedback(Icons.Outlined.Smartphone, tr("Hab lacag-bixin lama heli karo"), tr("Weli tenant-kan hab lacag-bixin oo shidan ma leh."), brand, tr("Ku laabo xirmooyinka"), onClose)
        if (message.isNotBlank()) TenantNotice(message, brand)
        if (!classic && methods.isNotEmpty()) Text(tr("Habka lacag bixinta taabo, kadib geli labada lambar."),
            Modifier.fillMaxWidth().padding(top = 11.dp), textAlign = TextAlign.Center,
            fontSize = 12.sp, color = P.muted)
        // Website-style bottom pay button: opens the phone sheet for the
        // selected payment method.
        if (!classic && selected != null) Button(
            onClick = { message = ""; dialogOpen = true },
            modifier = Modifier.fillMaxWidth().padding(top = if (classic) 0.dp else 14.dp).height(if (classic) 52.dp else 54.dp),
            shape = RoundedCornerShape(if (classic) 50.dp else 27.dp),
            colors = ButtonDefaults.buttonColors(containerColor = if (classic) selectedTone else brand, contentColor = if (classic) Color.White else tenantBarContentColor(brand))
        ) {
            Text(tr("Bixi Hada") + " " + billPrice, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        }
        if (classic) {
            Divider(color = P.border)
            Box(Modifier.fillMaxWidth().background(if (AppUi.dark) P.bg else Color(0xFFF5F7FB)).padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 30.dp)) {
                Button(
                    onClick = { message = ""; dialogOpen = true },
                    enabled = selected != null && !failed,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = RoundedCornerShape(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = selectedTone, contentColor = tenantBarContentColor(selectedTone))
                ) { Text(tr("Bixi Hada") + " " + billPrice, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
    if (offline && selected == null) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Habka lacag-bixinta ee lambarka kaydsan lama helin. Isticmaal Badal Lambarka."), color = Color(0xFFDC2626), fontSize = 14.sp)
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(tr("Ku laabo xirmooyinka")) }
        }
    }
    if (selected != null && (offline || dialogOpen)) {
        var sender by rememberSaveable(methodId) { mutableStateOf(if (offline) offlineSender else if (isHargeisa) paymentSenderPrefixes(selected).firstOrNull().orEmpty() else "") }
        val receiverRoutes = nativeReceiverRoutes(catalog)
        val selectedNetwork = catalogProviders.firstOrNull { it.optString("id") == providerId }?.optString("provider_name")?.trim()
        val allowedReceiverPrefixes = receiverRoutes.filterValues { it.equals(selectedNetwork, true) }.keys
        val configuredReceiverRules = catalog.optJSONObject("nativeConfig")?.optJSONArray("receiver_prefixes") != null
        var receiver by rememberSaveable(methodId, providerId) { mutableStateOf(if (offline) offlineNumber(context, tenant.getString("id"), "receiver") else if (isHargeisa) allowedReceiverPrefixes.firstOrNull().orEmpty() else "") }
        var review by rememberSaveable(methodId, offline) { mutableStateOf(offline) }
        val voiceContext = LocalContext.current
        LaunchedEffect(review, methodId, classic) {
            if (classic) return@LaunchedEffect // Classic: no voice
            if (review) NativeVoicePrompts.play(voiceContext, "confirmation")
            else NativeVoicePrompts.playSequence(voiceContext, listOf("payer-number",
                NativeVoicePrompts.receiverKind(
                    catalogProviders.firstOrNull { it.optString("id") == providerId }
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
                                            throw java.io.IOException(tr("Hubi lambarrada kaydsan. Isticmaal Badal Lambarka."))
                                        val price = pack.optString("selling_price").toBigDecimalOrNull()
                                            ?.takeIf { it.signum() > 0 } ?: throw java.io.IOException(tr("Hubi qiimaha xirmada."))
                                        if (isHargeisa && price.stripTrailingZeros().scale() > 0)
                                            throw java.io.IOException(tr("Qiimaha xirmada hubi."))
                                        buildNativeDial(selected,price)
                                    }
                                    else prepareUssd(context, tenant.getString("id"), providerId, pack, selected, sender, receiver, if (isHargeisa) signedInPhone else null)
                                }
                                context.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", dial, null)))
                                if (offline) tr("Lacagta ka xaqiiji dialer-ka.") else tr("Dalabka waa la diiwaangeliyey. Lacagta ka xaqiiji dialer-ka.")
                            }
                            if (!isHargeisa && !offline && !selected.optBoolean("is_waafipay")) recordNativePurchase(context, tenant.getString("id"), pack, sender, receiver, receipt, provider = providerId)
                            message = receipt
                            if (offline) onClose() else dialogOpen = false
                        } catch (_: android.content.ActivityNotFoundException) {
                            message = tr("Dialer-ka telefoonka lama helin.")
                        } catch (e: java.io.IOException) {
                                message = if (!isHargeisa) e.message ?: tr("Xaaladda lacagta lama xaqiijin.")
                                    else when (e) {
                                        is java.net.SocketTimeoutException -> tr("Adeeggu wuu daahay. Hubi xaaladda lacagta.")
                                        is java.net.UnknownHostException -> tr("Hubi internet-kaaga.")
                                        else -> e.message?.takeIf { msg -> listOf("Hubi ", "Adeegga ", "Qiimaha ", "Koodhka ", "Internet-ka ", "Habka ").any { msg.startsWith(it) } }
                                            ?: tr("Xiriirka adeegga lacag-bixinta wuu go’ay.")
                                    }
                        } catch (_: org.json.JSONException) {
                            message = tr("Xaaladda lacagta lama xaqiijin.")
                        } finally { busy = false }
                    }
                }
        }
        Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            val classicDialog = classic && !review
            BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().imePadding().then(if (review || classicDialog) Modifier.padding(16.dp) else Modifier.padding(bottom = 18.dp)), contentAlignment = if (review || classicDialog) Alignment.Center else Alignment.BottomCenter) {
                val maxDialogHeight = if (review || classicDialog) maxHeight * .9f else maxHeight
                Surface(
                    modifier = Modifier.widthIn(max = 448.dp).fillMaxWidth().heightIn(max = maxDialogHeight),
                    shape = if (review || classicDialog) RoundedCornerShape(24.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = P.card
                ) {
                    // Sticky footer: fields scroll, the action button is
                    // always fully visible above the system navigation bar
                    // (it was cut off at the bottom of the sheet).
                    Column(Modifier.padding(horizontal = 21.dp)
                        .padding(top = if (review || classicDialog) 23.dp else 10.dp)
                        .navigationBarsPadding().padding(bottom = if (review || classicDialog) 16.dp else 34.dp)) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(if (review) 16.dp else if (maxDialogHeight < 380.dp) 12.dp else 20.dp)) {
                        if (!review && !classicDialog) Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp)
                            .background(P.border, RoundedCornerShape(9.dp)))
                        if (classicDialog) Text(paymentDisplayName(selected.optString("provider_name")),
                            Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                            fontWeight = FontWeight.Bold, fontSize = 18.sp, color = P.ink)
                        if (review) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(P.chip),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.ReceiptLong, null, tint = P.accent, modifier = Modifier.size(28.dp))
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(tr("Xaqiiji dalabka"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = P.ink)
                            Text(tr("Hubi labada lambar iyo qiimaha xirmada."), fontSize = 13.sp, color = P.muted,
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp))
                        }
                        if (!classicDialog) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            // Payment logo fully inside popup: wide white stamp,
                            // Fit (never Crop) + padding, so wide/tall tenant
                            // logos show cleanly without clipping.
                            Box(Modifier.size(if (review) 43.dp else 62.dp, 43.dp).clip(RoundedCornerShape(13.dp))
                                .background(if (review) Color.Transparent else P.card)
                                .then(if (review) Modifier else Modifier.border(1.dp,
                                    paymentTone(selected.optString("provider_name"), brand).copy(alpha = .45f),
                                    RoundedCornerShape(13.dp)))
                                .padding(if (review) 0.dp else 4.dp),
                                contentAlignment = Alignment.Center) {
                                if (review) Icon(Icons.Outlined.ReceiptLong, null, tint = P.accent, modifier = Modifier.size(26.dp))
                                else StorefrontImage(paymentLogoUrl(selected), Modifier.fillMaxSize(),
                                    if (paymentLogoUrl(selected).isBlank())
                                        paymentLogo(selected.optString("provider_name")) else null,
                                    crop = false, decodeWidthDp = 160,
                                    emptyIcon = Icons.Outlined.Smartphone,
                                    iconTint = paymentTone(selected.optString("provider_name"), brand), stripBackground = false, showEmptyIconOnFailure = true)
                            }
                            Column(Modifier.weight(1f)) {
                                if (!review) {
                                    Text(paymentDisplayName(selected.optString("provider_name")),
                                        fontWeight = FontWeight.Bold, fontSize = 20.sp, color = P.ink)
                                    Text(tr("Geli labada lambar"), fontSize = 13.sp, color = P.muted)
                                }
                            }
                            IconButton(onClick = { if (!busy) { message = ""; if (offline) onClose() else dialogOpen = false } },
                                modifier = Modifier.size(36.dp).background(P.bg, CircleShape)) {
                                Icon(Icons.Outlined.Close, tr("Xir"), tint = P.muted, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (!classicDialog) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(P.bg).padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(listOf(selectedNetwork.orEmpty(), pack.optString("package_name")).filter { it.isNotBlank() }.joinToString(" · "),
                                    fontWeight = FontWeight.SemiBold, color = P.ink)
                                val orderDetails = listOf(pack.optString("data_amount"), pack.optString("validity_days"))
                                    .map { it.trim() }.filter { it.isNotEmpty() && it != "null" }.distinct().joinToString(" · ")
                                if (orderDetails.isNotBlank()) Text(orderDetails, fontSize = 12.sp, color = P.muted)
                            }
                            val orderAmount = pack.optDouble("selling_price")
                            Text(if (usesShillings) String.format(Locale.US, "Sh%,.0f", orderAmount)
                                else String.format(Locale.US, if (orderAmount > 0 && orderAmount < .10) "$%.4f" else "$%.2f", orderAmount).trimEnd('0').trimEnd('.'),
                                fontWeight = FontWeight.Bold, fontSize = 21.sp, color = P.accent)
                        }
                        if (review) {
                            CheckoutNumber(tr("Habka bixinta · laga jarayo"), sender, brand, payment = selected)
                            CheckoutNumber(tr("Loo dirayo"), receiver, brand, receiverProvider = catalogProviders.firstOrNull { it.optString("id") == providerId })
                            val amount = pack.optDouble("selling_price")
                            val price = if (usesShillings) String.format(Locale.US, "SHS %,.0f", amount)
                                else String.format(Locale.US, if (amount > 0 && amount < .10) "$%.4f" else "$%.2f", amount).trimEnd('0').trimEnd('.')
                            val previewDial = if (isHargeisa || selected.optBoolean("is_waafipay")) null else
                                pack.optString("selling_price").toBigDecimalOrNull()?.let { runCatching { buildNativeDial(selected, it) }.getOrNull() }
                            if (previewDial != null) Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(P.bg).padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(previewDial, Modifier.weight(1f), color = brand, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                TextButton(onClick = {
                                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("USSD", previewDial))
                                }) { Text(tr("Copy")) }
                            }
                        } else {
                            CheckoutPhoneField(if (classicDialog) "Gali Lambarka aad lacagta ka direyso" else tr("Lambarka lacagta laga jarayo"), sender,
                                if (senderPrefixes.size > 1) senderPrefixes.joinToString("/") + "XXXXXXX" else senderPrefix.padEnd(9, 'X'),
                                { sender = it.filter { digit -> digit in '0'..'9' }.take(9) }, ImeAction.Next,
                                KeyboardActions(onNext = { receiverFocus.requestFocus() }), primary = themeColor(tenant.optString("primary_color"), brand), classic = classicDialog)
                            if (sender.length >= 2 && senderPrefixes.isNotEmpty() && senderPrefixes.none { sender.startsWith(it) }) {
                                Text(tr("Fadlan geli lambar ku bilaabma") + " " + senderPrefixes.joinToString(" " + tr("ama") + " "), color = Color(0xFFDC2626), fontSize = 12.sp)
                            }
                            val receiverExample = if (isAdsl) "1XXXXXX" else if (enforceReceiverRoutes) allowedReceiverPrefixes.firstOrNull().orEmpty().padEnd(9,'X') else "XXXXXXXXX"
                            CheckoutPhoneField(if (classicDialog && !isAdsl) "Gali Lambarka xirmada lagu shubaayo" else if (isAdsl) tr("Lambarka ADSL-ka (7 lambar bilaabanaya 1)") else tr("Lambarka xirmada loo dirayo"),
                                receiver, receiverExample, { receiver = it.filter { digit -> digit in '0'..'9' }.take(if (isAdsl) 7 else 9) },
                                ImeAction.Done, KeyboardActions(onDone = { if (canContinue && !busy) proceed() }),
                                Modifier.focusRequester(receiverFocus), primary = themeColor(tenant.optString("primary_color"), brand), classic = classicDialog)
                            if (!isAdsl && enforceReceiverRoutes && allowedReceiverPrefixes.isEmpty()) {
                                Text(tr("Shirkaddan hadda receiver uma furna."), color = Color(0xFFDC2626), fontSize = 12.sp)
                            } else if (wrongNetwork) {
                                Text(tr("Fadlan geli lambar ku bilaabma") + " " + allowedReceiverPrefixes.joinToString(" " + tr("ama") + " "), color = Color(0xFFDC2626), fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (message.isNotBlank()) TenantNotice(message, Color(0xFFB91C1C))
                        if (review) {
                            val confirmAmount = pack.optDouble("selling_price")
                            val confirmPrice = if (usesShillings) String.format(Locale.US, "Sh%,.0f", confirmAmount)
                                else String.format(Locale.US, if (confirmAmount > 0 && confirmAmount < .10) "$%.4f" else "$%.2f", confirmAmount).trimEnd('0').trimEnd('.')
                            Button(onClick = proceed, enabled = canContinue && !busy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 51.dp), shape = RoundedCornerShape(15.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = P.primary,
                                    disabledContainerColor = P.muted, disabledContentColor = Color.White, contentColor = Color.White)) {
                                Text(if (busy) tr("Sug…") else "Xaqiiji oo bixi $confirmPrice", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            }
                            TextButton(onClick = close, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text(tr("Wax ka beddel"), color = P.accent, fontWeight = FontWeight.SemiBold)
                            }
                        } else if (classicDialog) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedButton(onClick = close, enabled = !busy,
                                    modifier = Modifier.weight(1f).heightIn(min = 52.dp), shape = RoundedCornerShape(13.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = P.card, contentColor = P.ink)) {
                                    Text("Cancel", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                }
                                Button(onClick = proceed, enabled = canContinue && !busy,
                                    modifier = Modifier.weight(1f).heightIn(min = 52.dp), shape = RoundedCornerShape(13.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = P.primary,
                                        disabledContainerColor = P.muted, disabledContentColor = Color.White, contentColor = Color.White)) {
                                    Text(if (busy) tr("Sug…") else "Pay Now", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                }
                            }
                        } else {
                            Button(onClick = proceed, enabled = canContinue && !busy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 55.dp), shape = RoundedCornerShape(15.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = P.primary,
                                    disabledContainerColor = P.muted, disabledContentColor = Color.White, contentColor = Color.White)) {
                                Text(if (busy) tr("Sug…") else tr("Hubi dalabka"), fontWeight = FontWeight.Bold, fontSize = 16.sp)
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
}

@Composable
private fun CheckoutPhoneField(label: String, phone: String, example: String, onChange: (String) -> Unit,
    imeAction: ImeAction, actions: KeyboardActions, modifier: Modifier = Modifier, primary: Color, classic: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = P.ink)
        if (classic) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.shadow(2.dp, RoundedCornerShape(13.dp)).clip(RoundedCornerShape(13.dp)).background(Color(0xFFF1F3F6))
                    .padding(horizontal = 12.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.size(28.dp, 20.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF4189DD)), contentAlignment = Alignment.Center) {
                        Text("★", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("+252", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = P.ink)
                }
                Box(Modifier.weight(1f).shadow(2.dp, RoundedCornerShape(13.dp)).clip(RoundedCornerShape(13.dp)).background(P.card)
                    .border(if (focused) 2.dp else 1.dp, if (focused) primary else P.border, RoundedCornerShape(13.dp))
                    .padding(horizontal = 14.dp)) {
                    androidx.compose.foundation.text.BasicTextField(phone, onChange,
                        modifier = Modifier.fillMaxWidth().then(modifier).onFocusChanged { focused = it.isFocused }.padding(vertical = 15.dp),
                        singleLine = true, cursorBrush = androidx.compose.ui.graphics.SolidColor(primary),
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 17.sp, color = P.ink),
                        decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) {
                            if (phone.isEmpty()) Text(example, fontSize = 15.sp, color = P.muted)
                            field()
                        } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = imeAction),
                        keyboardActions = actions)
                }
            }
            return@Column
        }
        val shape = RoundedCornerShape(13.dp)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(P.card)
                .border(if (focused) 2.dp else 1.dp, if (focused) primary else P.border, shape)
                .padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("🇸🇴 +252", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = P.ink)
            Box(Modifier.width(1.dp).height(24.dp).background(P.border))
            androidx.compose.foundation.text.BasicTextField(phone, onChange,
                modifier = Modifier.weight(1f).then(modifier).onFocusChanged { focused = it.isFocused }
                    .padding(vertical = 14.dp),
                singleLine = true, cursorBrush = androidx.compose.ui.graphics.SolidColor(primary),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = P.ink),
                decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) {
                    if (phone.isEmpty()) Text(example, fontSize = 15.sp, color = P.muted)
                    field()
                } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = imeAction),
                keyboardActions = actions)
        }
    }
}

@Composable
private fun CheckoutNumber(label: String, phone: String, primary: Color, payment: JSONObject? = null, receiverProvider: JSONObject? = null) {
    val paymentName = paymentDisplayName(payment?.optString("provider_name").orEmpty())
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(if (paymentName.isNotBlank()) "$label ($paymentName)" else label,
            Modifier.weight(1f), color = P.muted, fontSize = 13.sp)
        Text("+252 " + phone.chunked(3).joinToString(" "), fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            color = P.ink, textAlign = TextAlign.End)
    }
}

private fun paymentLogo(name: String): String? = when {
    name.contains("dahab", ignoreCase = true) -> "payment-logos/edahab-native.png"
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
    val detailColor = P.muted
    Column(
        Modifier.fillMaxWidth().border(1.dp, P.border, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp)).background(P.card).padding(16.dp),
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
        if (rewardPoints.isFinite() && rewardPoints > 0 && !checkoutSummary) Text("+${java.math.BigDecimal.valueOf(rewardPoints).stripTrailingZeros().toPlainString()} " + tr("Points"), color = Color(0xFFB45309), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        PackageDetail(Icons.Outlined.Bolt, pack.optString("data_amount"), brand, detailColor)
        PackageDetail(Icons.Outlined.Smartphone, packageLabel(pack.optString("connection_type_label")).takeUnless { checkoutSummary }.takeUnless { it == "null" }.orEmpty().ifBlank { tr("Mobile Internet") }, brand, detailColor)
        PackageDetail(Icons.Outlined.Schedule, pack.optString("validity_days"), brand, detailColor)
        if (onBuy != null) Button(
            onClick = onBuy,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = brand, contentColor = Color.White)
        ) { Text(tr("IIBSO"), fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun StorefrontBanners(catalog: JSONObject, primary: Color, online: Boolean, classic: Boolean = false) {
    val context = LocalContext.current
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
        val modifier = Modifier.fillMaxWidth().height(if (classic) 132.dp else 150.dp).shadow(if (classic) 14.dp else 10.dp, RoundedCornerShape(if (classic) 18.dp else 22.dp), clip = false, ambientColor = primary.copy(alpha = .35f), spotColor = primary.copy(alpha = .45f)).clip(RoundedCornerShape(if (classic) 18.dp else 22.dp)).border(1.dp, P.border, RoundedCornerShape(if (classic) 18.dp else 22.dp))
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
        } else NativeBannerImage(catalog, path, online, primary, classic)
        if (banners.size > 1) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            banners.indices.forEach { dot ->
                Box(Modifier.width(if (dot == index) 24.dp else 8.dp).height(6.dp)
                    .clip(RoundedCornerShape(6.dp)).background(primary.copy(alpha = if (dot == index) 1f else .3f))
                    .clickable { index = dot })
            }
        }
    }
}


// Remove a solid logo background at runtime (Saabir: all logos, even ones
// shipped with a background, must show without it). Flood-fill from the
// edges: only background connected to the border is cleared, so white
// details inside the logo survive. Already-transparent logos pass through
// (only trimmed). Result is cached by StorefrontImage's cache key.
private val strippedLogoCache = object : LruCache<String, ImageBitmap>(2 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}
internal fun stripLogoBackgroundCached(key: String, source: ImageBitmap): ImageBitmap =
    strippedLogoCache.get(key) ?: stripLogoBackground(source).also { strippedLogoCache.put(key, it) }

internal fun stripLogoBackground(source: ImageBitmap): ImageBitmap = runCatching {
    val w = source.width; val h = source.height
    if (w < 4 || h < 4) return@runCatching source
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawBitmap(source.asAndroidBitmap(), 0f, 0f, null)
    val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
    fun alpha(c: Int) = (c ushr 24) and 0xFF
    // Corner samples: if mostly transparent already, just trim below.
    val corners = listOf(px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1])
    val opaqueCorners = corners.filter { alpha(it) > 200 }
    if (opaqueCorners.isNotEmpty()) {
        val br = opaqueCorners.sumOf { (it shr 16) and 0xFF } / opaqueCorners.size
        val bg = opaqueCorners.sumOf { (it shr 8) and 0xFF } / opaqueCorners.size
        val bb = opaqueCorners.sumOf { it and 0xFF } / opaqueCorners.size
        // Only strip a light/near-solid background; a dark photo-like edge is left alone.
        val light = (br + bg + bb) / 3 >= 200
        val solid = opaqueCorners.all {
            kotlin.math.abs(((it shr 16) and 0xFF) - br) < 28 &&
            kotlin.math.abs(((it shr 8) and 0xFF) - bg) < 28 &&
            kotlin.math.abs((it and 0xFF) - bb) < 28
        }
        if (light && solid) {
            val tol = 42
            fun isBg(c: Int): Boolean {
                if (alpha(c) < 12) return true
                val dr = ((c shr 16) and 0xFF) - br; val dg = ((c shr 8) and 0xFF) - bg; val db = (c and 0xFF) - bb
                return dr * dr + dg * dg + db * db <= tol * tol
            }
            val seen = BooleanArray(w * h)
            val queue = ArrayDeque<Int>()
            fun push(i: Int) { if (!seen[i] && isBg(px[i])) { seen[i] = true; queue.addLast(i) } }
            for (x in 0 until w) { push(x); push((h - 1) * w + x) }
            for (y in 0 until h) { push(y * w); push(y * w + w - 1) }
            while (queue.isNotEmpty()) {
                val i = queue.removeFirst(); px[i] = 0
                val x = i % w; val y = i / w
                if (x > 0) push(i - 1); if (x < w - 1) push(i + 1)
                if (y > 0) push(i - w); if (y < h - 1) push(i + w)
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)
        }
    }
    // Trim fully-transparent borders so the logo fills its box.
    var minX = w; var minY = h; var maxX = -1; var maxY = -1; var opaque = 0
    for (y in 0 until h) for (x in 0 until w) if (alpha(px[y * w + x]) > 12) {
        opaque++
        if (x < minX) minX = x; if (x > maxX) maxX = x
        if (y < minY) minY = y; if (y > maxY) maxY = y
    }
    // Stripping must never erase the logo itself (e.g. a light eDahab
    // wordmark on a light background): keep the original artwork.
    if (maxX < 0 || opaque < w * h / 500) return@runCatching source
    if (minX == 0 && minY == 0 && maxX == w - 1 && maxY == h - 1) bmp.asImageBitmap()
    else Bitmap.createBitmap(bmp, minX, minY, maxX - minX + 1, maxY - minY + 1).asImageBitmap()
}.getOrDefault(source)

// Preload artwork into the same memory cache StorefrontImage reads, so
// provider/payment/package logos are already decoded on first paint
// instead of flashing the letter placeholder / empty box.
internal fun warmStorefrontImages(context: android.content.Context, paths: List<String>,
    limit: Int, revision: Int, online: Boolean, stripBackground: Boolean = false) {
    paths.distinct().forEach { raw ->
        val path = raw.trim().let {
            when {
                it == "null" -> ""
                it.startsWith("http://", ignoreCase = true) -> "https://" + it.substring(7)
                it.startsWith("storage/") || it.startsWith("images/") -> "/" + it
                it.isNotBlank() && !it.startsWith("/") && !it.startsWith("data:") && !it.contains("://") -> "/" + it
                else -> it
            }
        }
        if (path.isBlank() || path.startsWith("data:image/")) return@forEach
        val key = "$path|null|$limit|null|$revision|strip=$stripBackground"
        if (storefrontImages.get(key) != null) return@forEach
        val decoded = when {
            path.startsWith("/offline-assets/tenant-bootstrap/") -> decodeAsset(context.assets, path.removePrefix("/"), limit)
            path.startsWith("/") -> if (online) decodeRemoteImage(context, "https://iftinagents.com" + path, limit) else null
            path.startsWith("https://") -> if (online) decodeRemoteImage(context, path, limit) else null
            else -> null
        } ?: return@forEach
        storefrontImages.put(key, if (stripBackground) stripLogoBackgroundCached(key, decoded) else decoded)
    }
}

internal fun warmCategoryImages(context: android.content.Context, categories: List<JSONObject>,
    bundledPaths: Map<String, String>, limit: Int, revision: Int, online: Boolean) {
    categories.forEach { category ->
        val path = category.optString("category_image").trim()
        if (path.isBlank() || path == "null" || path.startsWith("data:image/")) return@forEach
        val bundled = bundledPaths[category.optString("id")]
        val key = "$path|null|$limit|$bundled|$revision|strip=false"
        if (storefrontImages.get(key) != null) return@forEach
        val decoded = when {
            path.startsWith("/offline-assets/tenant-bootstrap/") -> decodeAsset(context.assets, path.removePrefix("/"), limit)
            path.startsWith("/storage/") || path.startsWith("/images/") ->
                if (online) decodeRemoteImage(context, "https://iftinagents.com" + path, limit) else null
            path.startsWith("https://") -> if (online) decodeRemoteImage(context, path, limit) else null
            else -> null
        } ?: bundled?.removePrefix("/")?.let { decodeAsset(context.assets, it, limit) }
        if (decoded != null) storefrontImages.put(key, decoded)
    }
}

@Composable
internal fun StorefrontImage(path: String, modifier: Modifier, fallback: String? = null, crop: Boolean = false, decodeWidthDp: Int = 64,
    emptyIcon: androidx.compose.ui.graphics.vector.ImageVector? = null, iconTint: Color = Color.Unspecified,
    bundledPath: String? = null, networkAvailable: Boolean = true, imageRevision: Int = 0,
    placeholderText: String? = null, stripBackground: Boolean = false, showEmptyIconOnFailure: Boolean = false) {
    // Database artwork as stored may be http://, a bare storage/ path, or
    // the literal "null": normalize so the exact DB image still loads
    // instead of silently falling back to bundled artwork.
    val path = path.trim().let { raw ->
        when {
            raw == "null" -> ""
            raw.startsWith("http://", ignoreCase = true) -> "https://" + raw.substring(7)
            raw.startsWith("storage/") || raw.startsWith("images/") -> "/" + raw
            // Bare DB storage path (e.g. payment-logos/x.png): same-origin.
            raw.isNotBlank() && !raw.startsWith("/") && !raw.startsWith("data:") &&
                !raw.contains("://") -> "/" + raw
            else -> raw
        }
    }
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val limit = (decodeWidthDp * density).toInt().coerceAtLeast(1)
    val cacheKey = remember(path, fallback, limit, bundledPath, imageRevision, stripBackground) { "$path|$fallback|$limit|$bundledPath|$imageRevision|strip=$stripBackground" }
    // Separate bounded logo cache avoids memory growth across revisions.
    val pinned = decodeWidthDp <= 160 && fallback != null
    fun cached(): ImageBitmap? = (if (pinned) pinnedStorefrontImages.get(cacheKey) else null)
        ?: storefrontImages.get(cacheKey)
        // Warm-preload key (no fallback/bundled segment): first paint hits it
        // instead of flashing a letter/empty tile while remote decodes.
        ?: storefrontImages.get("$path|null|$limit|null|$imageRevision|strip=$stripBackground")
        // Fallback-key cache may hold a different row's DB image: only use
        // it when this row has no database image of its own.
        ?: if (path.isBlank()) fallback?.let { storefrontImages.get("$it:$limit") } else null
    // Keep the last successfully loaded bitmap across recompositions, cache-key
    // changes (bundled path -> remote URL) and retries: the logo must never
    // flicker back to the placeholder icon once it has appeared.
    var lastBitmap by remember(cacheKey) { mutableStateOf<ImageBitmap?>(null) } // per DB image: never show another category/package logo
    var loadFailed by remember(cacheKey) { mutableStateOf(false) }
    // Only a memory-cache lookup during composition. Disk reads, image
    // decoding, and logo processing happen off the UI thread.
    var bitmap by remember(cacheKey) { mutableStateOf(cached()) }
    LaunchedEffect(cacheKey, networkAvailable) {
        cached()?.let {
            bitmap = it
            // An offline fallback must still refresh when connectivity returns.
            if (!networkAvailable || path.isBlank() || path.startsWith("/offline-assets/") || path.startsWith("data:"))
                return@LaunchedEffect
        }
        if (bitmap == null) bitmap = lastBitmap
        // Bundled provider/payment logo FIRST (synchronous asset decode off
        // thread) so normal logo shows immediately, never a letter.
        if (bitmap == null && fallback != null) {
            bitmap = withContext(Dispatchers.IO) {
                decodeAsset(context.assets, fallback, limit)?.let {
                    if (stripBackground) stripLogoBackgroundCached(cacheKey, it) else it
                }
            }
        }
        // Show the exact bundled image without waiting for a remote request.
        if (bitmap == null && bundledPath != null) {
            bitmap = withContext(Dispatchers.IO) {
                decodeAsset(context.assets, bundledPath.removePrefix("/"), limit)?.let {
                    if (stripBackground) stripLogoBackgroundCached(cacheKey, it) else it
                }
            }
        }
        var attempt = 0
        // A bundled fallback may already be showing, but the database image
        // (path) must still load and replace it; otherwise a missing/blank
        // fallback asset leaves an empty tile forever (eDahab payment logo).
        while (attempt < (if (networkAvailable) 3 else 1) && (bitmap == null || path.isNotBlank())) {
            if (attempt > 0) delay(1200L * attempt)
            attempt++
            val loaded = withContext(Dispatchers.IO) {
            val local = path.takeIf { it.startsWith("/offline-assets/tenant-bootstrap/") }?.removePrefix("/")
            // Database image FIRST (revalidated); bundled artwork only offline/fallback.
            val decoded = local?.let { decodeAsset(context.assets, it, limit) }
                ?: path.takeIf { it.startsWith("/") && !it.startsWith("/offline-assets/") }?.let { if (networkAvailable) decodeRemoteImage(context, "https://iftinagents.com" + it, limit) else null }
                ?: path.takeIf { it.startsWith("https://") }?.let { if (networkAvailable) decodeRemoteImage(context, it, limit) else null }
                ?: bundledPath?.removePrefix("/")?.let { decodeAsset(context.assets, it, limit) }
                ?: path.takeIf { it.startsWith("/storage/") }?.removePrefix("/storage/")?.let { decodeAsset(context.assets, it, limit) }
                ?: (if (path.startsWith("data:image/") && path.substringBefore(',').endsWith(";base64")) {
                    runCatching {
                        val bytes = android.util.Base64.decode(path.substringAfter(','), android.util.Base64.DEFAULT)
                        if (bytes.size > 4 * 1024 * 1024) null else {
                            // Sampled decode: a multi-MP base64 logo must not
                            // allocate a full-size bitmap for a 64dp slot.
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                            var sample = 1
                            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > limit * 2 && sample < 1024) sample *= 2
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                                BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
                                ?: decodeSvgImage(bytes, limit)
                        }
                    }.getOrNull()
                } else null)
                ?: fallback?.let { decodeAsset(context.assets, it, limit) }
            if (stripBackground && decoded != null) stripLogoBackgroundCached(cacheKey, decoded) else decoded
            }.also { decoded ->
                if (decoded != null) lastBitmap = decoded
                if (decoded != null) {
                    storefrontImages.put(cacheKey, decoded)
                    // Under the fallback key only for rows with no DB image,
                    // so one payment's logo can never appear on another.
                    if (path.isBlank()) fallback?.let { storefrontImages.put("$it:$limit", decoded) }
                    if (pinned) pinnedStorefrontImages.put(cacheKey, decoded)
                }
            }
            if (loaded != null) { bitmap = loaded; break }
            if (attempt >= (if (networkAvailable) 3 else 1)) loadFailed = true
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = if (crop) ContentScale.Crop else ContentScale.Fit)
        else if (!placeholderText.isNullOrBlank()) Text(placeholderText.trim().take(1).uppercase(Locale.ROOT),
            color = P.accent, fontWeight = FontWeight.Bold, fontSize = 20.sp, textAlign = TextAlign.Center)
        // Tenant logos (fallback asset): blank same-size box while loading,
        // never a phone placeholder icon.
        // DB image exists but not decoded yet: blank same-size box, no Wifi.
        // No database image and no bundled fallback artwork: show the icon,
        // never an empty tile.
        else if ((path.isBlank() || (showEmptyIconOnFailure && loadFailed)) && emptyIcon != null) Icon(emptyIcon, contentDescription = null, tint = if (iconTint == Color.Unspecified) P.muted else iconTint, modifier = Modifier.size(28.dp))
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
    // Normalize DB banner paths exactly like StorefrontImage: http://, bare
    // storage path or relative path must still load instead of white blank.
    val remoteUrl = when {
        path.startsWith("https://") -> path
        path.startsWith("http://", ignoreCase = true) -> "https://" + path.substring(7)
        path.startsWith("/") -> "https://iftinagents.com" + path
        path.isNotBlank() && !path.contains("://") && !path.startsWith("data:") ->
            "https://iftinagents.com/" + path
        else -> null
    }
    // Low egress order: bundled asset and on-disk cache first (zero network),
    // network only when nothing local exists. decodeRemoteImage revalidates
    // conditionally after 24h and keeps the stale copy on any failure, so a
    // banner that once loaded never turns white and is not re-downloaded
    // in full on every open.
    val bitmap = (if (path == "iftin-logo-banner") runCatching {
            val text = context.assets.open("iftin-logo-banner.jpg.b64").bufferedReader().use { it.readText() }
            val bytes = android.util.Base64.decode(text, android.util.Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull() else null)
        ?: bundled?.removePrefix("/")?.let { decodeAsset(context.assets, it, limit) }
        // Disk cache inside decodeRemoteImage: no network at all for 24h,
        // then one conditional revalidation; stale copy kept on failure.
        ?: remoteUrl?.let { decodeRemoteImage(context, it, limit, network) }
        ?: (if (path.startsWith("data:image/") && path.substringBefore(',').endsWith(";base64") && path.length <= 6 * 1024 * 1024) runCatching {
                val bytes = android.util.Base64.decode(path.substringAfter(','), android.util.Base64.DEFAULT)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > limit * 2 && sample < 1024) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull() else null)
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
private fun NativeBannerImage(catalog: JSONObject, path: String, online: Boolean, primary: Color, classic: Boolean = false) {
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
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = if (classic) 14.dp else 0.dp), contentAlignment = Alignment.Center) {
        val bannerHeight = if (classic) (maxWidth / 2.15f).coerceIn(160.dp, 210.dp) else (maxWidth / 2.5f).coerceAtMost(320.dp)
        val isIftinBanner = path == "iftin-logo-banner"
        Box(Modifier.fillMaxWidth().height(bannerHeight)
            .shadow(if (classic) 20.dp else 10.dp, RoundedCornerShape(if (classic) 12.dp else 22.dp), clip = false, ambientColor = primary.copy(alpha = .45f), spotColor = primary.copy(alpha = .55f))
            .clip(RoundedCornerShape(if (classic) 12.dp else 22.dp))
            .border(1.dp, P.border, RoundedCornerShape(if (classic) 12.dp else 22.dp))
            .background(if (isIftinBanner || (classic && image != null)) Color.White else primary)
            .then(if (isIftinBanner) Modifier.clickable {
                openExternal(context, android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://iftindigital.com/")))
            } else Modifier), contentAlignment = Alignment.Center) {
            if (image != null) Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = if (classic) ContentScale.Fit else ContentScale.Crop)
            else {
                // Never a white/blank banner: tenant colour + tenant name
                // placeholder while loading or if the image cannot load.
                val tenantName = catalog.optJSONObject("tenant")?.optString("name").orEmpty()
                    .ifBlank { catalog.optString("tenant_name") }
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (tenantName.isNotBlank()) Text(tenantName, color = Color.White,
                        fontWeight = FontWeight.Bold, fontSize = 20.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    if (online) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                }
            }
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
    // Revalidate at most once a day, conditionally (304 = no image body,
    // near-zero egress). A failed revalidation keeps the cached copy below
    // instead of returning null, so images/banners never turn blank.
    val stale = file.exists() && System.currentTimeMillis() - file.lastModified() > 86_400_000L
    if ((!file.exists() || stale) && allowNetwork && connectedNow(context)) {
        val temp = java.io.File.createTempFile("asset-", ".tmp", folder)
        val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        try {
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            // Database logo URLs may redirect (storage/CDN) or be served as
            // octet-stream: follow https redirects and let the decode below
            // be the proof it is an image, not the content-type header.
            conn.instanceFollowRedirects = true
            if (stale) conn.setRequestProperty("If-Modified-Since",
                java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US)
                    .apply { timeZone = java.util.TimeZone.getTimeZone("GMT") }
                    .format(java.util.Date(file.lastModified())))
            if (conn.responseCode == 304) { file.setLastModified(System.currentTimeMillis()) }
            else if (conn.responseCode != 200) {
                if (!file.exists()) return@runCatching null
                // Keep stale cached image; fall through to decode it.
            } else {
            val type = conn.contentType?.lowercase().orEmpty()
            if (type.isNotEmpty() && !type.startsWith("image/") &&
                type != "application/octet-stream" && type != "binary/octet-stream") {
                if (!file.exists()) return@runCatching null
            } else {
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
            if (stale) file.delete(); temp.renameTo(file)
            }
            }
        } catch (e: Exception) {
            // Network failure must not blank a cached image/banner.
            if (!file.exists()) return@runCatching null
        } finally { conn.disconnect(); temp.delete() }
    }
    if (!file.exists()) return@runCatching null
    // lastModified = download time (revalidation clock), do not touch on read.
    // Prune scan (listFiles+sort) only when a download just happened is
    // handled by size check below being cheap on small folders; skip the
    // sort entirely when total is under the cap.
    val filesNow = folder.listFiles()
    var size = filesNow?.sumOf { it.length() } ?: 0L
    if (size > 32L * 1024 * 1024) filesNow?.sortedBy { it.lastModified() }?.forEach {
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
private val pinnedStorefrontImages = object : LruCache<String, ImageBitmap>(3 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}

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
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = P.card,
        border = BorderStroke(1.dp, P.border)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(56.dp).background(primary.copy(alpha = .10f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(28.dp), tint = primary)
            }
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(description, fontSize = 13.sp, lineHeight = 20.sp, color = P.muted, textAlign = TextAlign.Center)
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
    val unread = remember(rows, seen) { rows?.count { keyOf(it) !in seen } ?: 0 }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Ogeysiisyada"), fontSize = (24 * scale).sp, fontWeight = FontWeight.Bold, color = P.ink)
                Text(if (unread > 0) "$unread " + tr("aan la akhrin") else tr("Dhammaan waad akhriday"),
                    fontSize = (13 * scale).sp, color = P.muted)
            }
            TextButton(onClick = { rows?.let { onSeen(it.map(keyOf)) } }, enabled = unread > 0) {
                Icon(Icons.Outlined.DoneAll, null, Modifier.size(17.dp),
                    tint = if (unread > 0) P.accent else P.muted)
                Spacer(Modifier.width(5.dp))
                Text(tr("Dhammaan akhri"), color = if (unread > 0) P.accent else P.muted,
                    fontWeight = FontWeight.SemiBold, fontSize = (13 * scale).sp)
            }
        }
        // The notifications table carries no type field, so the prototype's
        // tr("Dalabyada") tab has no honest data behind it and is not shown.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(tr("Dhammaan"), tr("Aan la akhrin")).forEachIndexed { index, label ->
                val active = tab == index
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .background(if (active) primary else P.card)
                        .clickable { tab = index }.padding(vertical = 9.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, fontSize = (13 * scale).sp, fontWeight = FontWeight.SemiBold,
                        color = if (active) Color.White else P.muted)
                }
            }
        }
        when {
            failed -> TenantFeedback(Icons.Outlined.WifiOff, tr("Fariimaha lama soo qaadi karin"), tr("Hubi internet-kaaga oo mar kale isku day."), primary, tr("Dib u isku day"), onRetry)
            rows == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(top = 48.dp).size(32.dp), color = primary)
            else -> {
                val visible = remember(rows, tab, seen) { rows.filter { tab == 0 || keyOf(it) !in seen } }
                if (visible.isEmpty()) Column(
                    Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Outlined.Notifications, null, tint = P.muted, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(if (tab == 1) tr("Ma jiraan ogeysiisyo aan la akhrin.") else tr("Weli fariin kuma jirto"),
                        fontSize = (17 * scale).sp, color = P.muted, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text(tr("Waxaad halkan ka arki doontaa fariimaha cusub"), fontSize = (14 * scale).sp,
                        color = P.muted, textAlign = TextAlign.Center)
                }
                var lastGroup = ""
                visible.forEach { notification ->
                    val group = notificationGroup(notification.optString("created_at"))
                    if (group != lastGroup) {
                        lastGroup = group
                        Text(group, fontSize = (13 * scale).sp, fontWeight = FontWeight.Bold, color = P.muted,
                            modifier = Modifier.padding(top = 6.dp))
                    }
                    val isUnread = keyOf(notification) !in seen
                    Surface(
                        onClick = { onSeen(listOf(keyOf(notification))); detailKey = keyOf(notification) },
                        shape = RoundedCornerShape(18.dp),
                        color = P.card, shadowElevation = 1.dp,
                        border = BorderStroke(1.dp, if (isUnread) P.chip else P.border)
                    ) {
                        Row(Modifier.fillMaxWidth().padding(15.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(41.dp).clip(RoundedCornerShape(14.dp)).background(P.tint),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Notifications, null, tint = P.accent, modifier = Modifier.size(21.dp))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    if (isUnread) Box(Modifier.size(7.dp).background(primary, CircleShape))
                                    Text(notification.optString("title"), Modifier.weight(1f),
                                        fontWeight = if (isUnread) FontWeight.Bold else FontWeight.SemiBold,
                                        fontSize = (14 * scale).sp, color = P.ink)
                                    Text(notificationTime(notification.optString("created_at")),
                                        fontSize = (12 * scale).sp, color = P.muted)
                                }
                                Text(notification.optString("message"), fontSize = (12 * scale).sp,
                                    lineHeight = (18 * scale).sp, color = P.muted)
                                Text(if (isUnread) tr("Aan la akhrin") else tr("Ogeysiis"), fontSize = (11 * scale).sp,
                                    fontWeight = FontWeight.SemiBold, color = P.accent,
                                    modifier = Modifier.padding(top = 7.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    val detail = rows?.firstOrNull { keyOf(it) == detailKey }
    if (detail != null) XirmoSheet(detail.optString("title").ifBlank { tr("Ogeysiis") }, { detailKey = null }) {
        Text(notificationDate(detail.optString("created_at")), fontSize = (13 * scale).sp, color = P.muted)
        Text(detail.optString("message"), fontSize = (15 * scale).sp, lineHeight = (22 * scale).sp, color = P.ink)
        Button(onClick = { detailKey = null }, modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = P.primary, contentColor = Color.White)) {
            Text(tr("Xir"), fontWeight = FontWeight.Bold)
        }
    }
}

// Cached per calendar day: constructing SimpleDateFormat per row per
// recomposition was measurable scroll jank on low-end phones.
@Volatile private var dayCache: Pair<Long, Pair<String, String>>? = null
internal fun dayString(offsetDays: Int): String {
    val dayNumber = System.currentTimeMillis() / 86_400_000L
    val cached = dayCache?.takeIf { it.first == dayNumber }?.second ?: run {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val pair = format.format(java.util.Date()) to
            format.format(java.util.Date(System.currentTimeMillis() - 86_400_000L))
        dayCache = dayNumber to pair
        pair
    }
    return if (offsetDays == 0) cached.first else cached.second
}

private fun notificationGroup(raw: String): String {
    val day = raw.take(10)
    val today = dayString(0)
    val yesterday = dayString(-1)
    return when (day) {
        today -> tr("Maanta")
        yesterday -> tr("Shalay")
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
private fun ClassicSimCard(providers: List<JSONObject>, primary: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().shadow(4.dp, shape).clip(shape).background(P.card)
        .border(1.dp, P.border, shape).clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(primary), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.SimCard, null, tint = tenantBarContentColor(primary), modifier = Modifier.size(26.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(tr("Iibso SIM Card VIP"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = P.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(tr("Dalbo SIM kaaga cusub hadda"), fontSize = 12.sp, color = P.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(Modifier.clip(RoundedCornerShape(50.dp)).background(primary).padding(horizontal = 20.dp, vertical = 9.dp)) {
                    Text(tr("Bilaw") + "  →", color = tenantBarContentColor(primary), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
            // SIM illustration (drawn, no external asset)
            Box(Modifier.size(64.dp, 82.dp).clip(RoundedCornerShape(topStart = 8.dp, topEnd = 22.dp, bottomStart = 8.dp, bottomEnd = 8.dp)).background(primary), contentAlignment = Alignment.Center) {
                Box(Modifier.size(38.dp, 30.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFFF5B301)).border(1.dp, Color(0xFFB45309), RoundedCornerShape(5.dp)), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFB45309)))
                }
            }
        }
        val simProviders = listOf("hormuud", "somnet", "somtel").mapNotNull { wanted ->
            providers.firstOrNull { it.optString("provider_name").lowercase(Locale.ROOT).contains(wanted) }
        }
        if (simProviders.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            simProviders.forEach { provider ->
                val label = provider.optString("provider_name")
                Row(Modifier.weight(1f).clip(RoundedCornerShape(50.dp)).background(P.card)
                    .border(1.dp, P.border, RoundedCornerShape(50.dp)).padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    StorefrontImage(provider.optString("provider_logo"), Modifier.size(20.dp, 16.dp), providerLogo(label), stripBackground = true)
                    Spacer(Modifier.width(5.dp))
                    Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = P.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun HomeLink(icon: ImageVector, title: String, subtitle: String, trailing: String, primary: Color, tinted: Boolean = true, classic: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(if (classic) 12.dp else 18.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(P.card)
        .border(1.dp, P.border, shape).clickable(onClick = onClick).padding(horizontal = if (classic) 12.dp else 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(if (classic) 10.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(if (classic) 42.dp else 46.dp).clip(RoundedCornerShape(if (classic) 9.dp else 15.dp)).background(primary.copy(alpha = .10f)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = primary, modifier = Modifier.size(if (classic) 19.dp else 24.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = if (classic) 14.sp else 16.sp, fontWeight = FontWeight.Bold, color = P.ink)
            Text(subtitle, fontSize = 12.sp, color = P.muted)
        }
        Text(trailing, fontSize = if (classic) 13.sp else 16.sp, color = primary, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TenantSettings(tenant: JSONObject, primary: Color, signedInPhone: String,
    openSupport: (Boolean) -> Unit, bigText: Boolean, classic: Boolean = false, onBigTextChange: (Boolean) -> Unit) {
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

    if (classic) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item { ClassicSettingsGroup("Taageero") {
            ClassicProfileOption("Chat on WhatsApp", Icons.Outlined.ChatBubbleOutline, primary) { openSupport(true) }
            Divider(color = P.border)
            ClassicProfileOption("Customer support call", Icons.Outlined.Call, primary) { openSupport(false) }
        } }
        item { ClassicSettingsGroup(name) {
            ClassicProfileOption("Qiimey $name App", Icons.Outlined.Star, primary) {
                val packageId = tenant.optString("play_package_id")
                if (packageId.isBlank()) error = true else launch(android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://play.google.com/store/apps/details?id=$packageId")))
            }
            Divider(color = P.border)
            ClassicProfileOption("Lawadaag Asxaabtaada", Icons.Outlined.Share, primary) {
                val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_SUBJECT, name)
                    putExtra(android.content.Intent.EXTRA_TEXT, "$name - https://iftinagents.com/t/${tenant.optString("slug")}")
                }
                launch(android.content.Intent.createChooser(share, null))
            }
        } }
        item { ClassicSettingsGroup("Dejinta") {
            var languageOpen by remember { mutableStateOf(false) }
            val languages = listOf("en" to "English", "so" to "Soomaali")
            Box {
                ClassicProfileOption("Luqadda", Icons.Outlined.Language, primary, trailing = {
                    Text(languages.firstOrNull { it.first == AppUi.lang }?.second.orEmpty(), fontSize = 12.sp, color = P.muted)
                }) { languageOpen = true }
                DropdownMenu(expanded = languageOpen, onDismissRequest = { languageOpen = false }, modifier = Modifier.background(P.card)) {
                    languages.forEach { (code, label) -> DropdownMenuItem(
                        text = { Text(label, color = P.ink) },
                        trailingIcon = if (AppUi.lang == code) ({ Icon(Icons.Filled.Check, null, tint = primary) }) else null,
                        onClick = { AppUi.setLang(context, code); languageOpen = false })
                    }
                }
            }
            Divider(color = P.border)
        } }
        item { ClassicSettingsGroup("Account") {
            ClassicProfileOption("Log Out", Icons.Outlined.Logout, primary, danger = true, action = ::logout)
            Divider(color = P.border)
            ClassicProfileOption("Delete Account", Icons.Outlined.DeleteOutline, primary, danger = true) { confirmDelete = true }
        } }
        item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            StorefrontImage("", Modifier.width(175.dp).height(58.dp)
                .clickable { launch(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://iftindigital.com/"))) },
                fallback = "iftin-digital-solutions-logo.png", decodeWidthDp = 175)
        } }
        if (error) item { TenantNotice(tr("Ficilka lama furi karin. Mar kale isku day."), Color(0xFFB91C1C)) }
    } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 17.dp, end = 17.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "title") { Text(tr("Dejinta"), fontSize = (24 * scale).sp, fontWeight = FontWeight.Bold, color = P.ink) }
        // Identity: what the demo Dejinta was missing from Profile.
        item(key = "identity") { Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp))
                .background(Brush.linearGradient(listOf(primary, primary.copy(alpha = .82f)))).padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(55.dp).clip(RoundedCornerShape(13.dp)).background(P.card).padding(5.dp), contentAlignment = Alignment.Center) {
                StorefrontImage(tenant.optString("logo_url"), Modifier.fillMaxSize(),
                    fallback = "tenant-login-logo.png", decodeWidthDp = 64, stripBackground = true)
            }
            Column(Modifier.weight(1f)) {
                Text(name, fontWeight = FontWeight.Bold, fontSize = (17 * scale).sp, color = Color.White)
                Text(tr("Adeegga Xirmo"), fontSize = (13 * scale).sp, color = tenantBarContentColor(primary).copy(alpha = .88f))
                if (signedInPhone.isNotBlank()) Row(
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("+252 $signedInPhone", fontSize = (13 * scale).sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    Icon(Icons.Outlined.VerifiedUser, tr("Verified Account"), tint = tenantBarContentColor(primary), modifier = Modifier.size(16.dp))
                    Text(tr("Verified Account"), fontSize = (12 * scale).sp, color = tenantBarContentColor(primary).copy(alpha = .88f))
                }
            }
        } }
        item(key = "notif") { Column { SettingsGroupTitle(tr("Ogeysiisyada"), scale)
        SettingsBlock {
            SettingsPrefToggle(Icons.Outlined.ReceiptLong, tr("Dalabyada"), tr("La soco dalabkaaga"), primary, tenantId, "pref_orders", true, scale)
            SettingsDivider()
            SettingsPrefToggle(Icons.Outlined.Campaign, tr("Dalacsiinta"), tr("Qiimo-dhimis iyo xirmooyin cusub"), Color(0xFF6840AC), tenantId, "pref_offers", true, scale)
            SettingsDivider()
            SettingsPrefToggle(Icons.Outlined.VolumeUp, tr("Codka"), tr("Codka ogeysiisyada"), Color(0xFF996009), tenantId, "pref_sound", false, scale)
        } } }
        item(key = "look") { Column { SettingsGroupTitle(tr("Muuqaalka"), scale)
        SettingsBlock {
            SettingsToggle(Icons.Outlined.TextFields, tr("Qoraal weyn"), tr("Ogeysiisyada iyo dejinta"), Color(0xFF236BAC), bigText, scale, onBigTextChange)
            SettingsDivider()
            Column(Modifier.padding(vertical = 10.dp)) {
                Text(tr("Luqadda") + " · " + tr("Dark Mode"), fontWeight = FontWeight.SemiBold, fontSize = (14 * scale).sp, color = P.ink)
                AppUiControls(primary)
            }
        } } }
        item(key = "help") { Column { SettingsGroupTitle(tr("Caawinta iyo xogta"), scale)
        SettingsBlock {
        ProfileOption(tr("Taageero — WhatsApp"), Icons.Outlined.ChatBubbleOutline, primary) { openSupport(true) }
        SettingsDivider()
        ProfileOption(tr("Taageero — Wac maamulka"), Icons.Outlined.Call, primary) { openSupport(false) }
        SettingsDivider()
        ProfileOption(tr("Ku saabsan app-ka"), Icons.Outlined.Info, primary) { aboutOpen = true }
        SettingsDivider()
        ProfileOption(tr("Qiimey") + " $name App", Icons.Outlined.Star, primary) {
            val packageId = tenant.optString("play_package_id")
            if (packageId.isBlank()) error = true
            else launch(android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("https://play.google.com/store/apps/details?id=$packageId")))
        }
        SettingsDivider()
        ProfileOption(tr("Lawadaag Asxaabtaada"), Icons.Outlined.Share, primary) {
            val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, name)
                putExtra(android.content.Intent.EXTRA_TEXT, tr("Soo degso") + " $name App - " + tr("Internet bundles iibso si fudud!") + "\nhttps://iftinagents.com/t/${tenant.optString("slug", "ayaan")}")
            }
            launch(android.content.Intent.createChooser(share, null))
        }
        val danger = MaterialTheme.colorScheme.error
        SettingsDivider()
        ProfileOption(tr("Log Out"), Icons.Outlined.Logout, danger, destructive = true, action = ::logout)
        SettingsDivider()
        ProfileOption(tr("Delete Account"), Icons.Outlined.DeleteOutline, danger, destructive = true) { confirmDelete = true }
        } } }
        item(key = "iftin") { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        StorefrontImage("", Modifier.padding(top = 10.dp).width(150.dp).height(52.dp)
            .clickable { launch(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://iftindigital.com/"))) },
            fallback = "iftin-digital-solutions-logo.png", decodeWidthDp = 150)
        } }
        item(key = "note") { Text(tr("Dejintani qalabkan ayay ku kaydsan tahay."), Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center, fontSize = (12 * scale).sp, color = P.muted) }
        if (error) item(key = "error") { TenantNotice(tr("Ficilka lama furi karin. Mar kale isku day."), Color(0xFFB91C1C)) }
    }
    if (aboutOpen) XirmoSheet(name, { aboutOpen = false }) {
        Text("Xirmo · Iftin Digital Solutions", fontSize = (15 * scale).sp, color = P.ink)
        Text(tr("Adeegga Xirmo") + " · $name", fontSize = (13 * scale).sp, color = P.muted)
        Button(onClick = { aboutOpen = false }, modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = P.primary, contentColor = Color.White)) {
            Text(tr("Xir"), fontWeight = FontWeight.Bold)
        }
    }
    if (confirmDelete) Dialog(onDismissRequest = { confirmDelete = false }) {
        Surface(Modifier.fillMaxWidth().widthIn(max = 384.dp), shape = RoundedCornerShape(24.dp), color = P.card) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Ma hubtaa in aad tirtirayso account-ka?"), fontSize = 20.sp, lineHeight = 27.sp,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = P.ink)
                Text(tr("Ma hubtaa inaad ka tirtirto xogta account-ka qalabkan?"), fontSize = 14.sp,
                    lineHeight = 21.sp, textAlign = TextAlign.Center, color = P.muted)
                Button(onClick = {
                    val offline = context.getSharedPreferences("offline-numbers", android.content.Context.MODE_PRIVATE)
                    val edit = offline.edit()
                    offline.all.keys.filter { it.startsWith("$tenantId:") }.forEach { edit.remove(it) }
                    edit.apply()
                    confirmDelete = false
                    logout()
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626), contentColor = Color.White)) {
                    Text(tr("Delete Account"), fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(onClick = { confirmDelete = false }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp)) { Text(tr("Cancel")) }
            }
        }
    }
}


@Composable
private fun SettingsPrefToggle(icon: ImageVector, title: String, subtitle: String, tone: Color,
    tenantId: String, prefKey: String, default: Boolean, scale: Float) {
    val context = LocalContext.current
    val prefs = remember(tenantId) { context.getSharedPreferences("xirmo-settings", android.content.Context.MODE_PRIVATE) }
    var checked by remember(tenantId, prefKey) { mutableStateOf(prefs.getBoolean("$tenantId:$prefKey", default)) }
    SettingsToggle(icon, title, subtitle, tone, checked, scale) {
        checked = it; prefs.edit().putBoolean("$tenantId:$prefKey", it).apply()
    }
}

@Composable
private fun SettingsGroupTitle(title: String, scale: Float) {
    Text(title, fontSize = (13 * scale).sp, fontWeight = FontWeight.Bold, color = P.muted,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
}

// Prototype .block: one white grouped block, rows divided by hairlines.
@Composable
private fun SettingsBlock(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(P.card)
        .padding(horizontal = 14.dp)) { content() }
}

@Composable
private fun SettingsDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(P.border))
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
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = (14 * scale).sp, color = P.ink)
            Text(subtitle, fontSize = (12 * scale).sp, color = P.muted)
        }
        // Prototype .control: 41x24 pill, 18px knob.
        Box(Modifier.size(41.dp, 24.dp).clip(RoundedCornerShape(20.dp))
            .background(if (checked) P.primary else P.border).padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(18.dp).background(P.card, CircleShape))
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
            .clip(RoundedCornerShape(14.dp)).background(if (destructive && !AppUi.dark) Color(0xFFFFEAED) else P.tint), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (destructive) Color(0xFFB52D3F) else primary, modifier = Modifier.size(21.dp))
        }
        Text(label, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            color = if (destructive) Color(0xFFB52D3F) else P.ink)
        Icon(Icons.Outlined.ChevronRight, null, tint = P.muted, modifier = Modifier.size(16.dp))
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
        Box(Modifier.size(43.dp).clip(RoundedCornerShape(14.dp)).background(P.card)
            .border(1.dp, P.tint, RoundedCornerShape(14.dp)).padding(4.dp),
            contentAlignment = Alignment.Center) {
            StorefrontImage(provider?.optString("provider_logo") ?: featured.optString("provider_logo"),
                Modifier.fillMaxSize(), providerLogo(network), stripBackground = true)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name.ifBlank { featured.optString("data_amount") }, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = P.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val details = listOf(network, featured.optString("validity_days").ifBlank { featured.optString("data_amount") })
                .map { it.trim() }.filter { it.isNotEmpty() && it != "null" }.distinct().joinToString(" · ")
            if (details.isNotBlank()) Text(details, fontSize = 12.sp, color = P.muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (cost != null) Text(
            String.format(Locale.US, if (cost > 0 && cost < .10) "$%.4f" else "$%.2f", cost).trimEnd('0').trimEnd('.'),
            color = Color(0xFFB91C31), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
        if (price.isFinite() && price > 0) Text(
            String.format(Locale.US, if (usesShillings) "Sh%,.0f" else if (price < .10) "$%.4f" else "$%.2f", price)
                .let { if (usesShillings) it else it.trimEnd('0').trimEnd('.') },
            fontWeight = FontWeight.Bold, fontSize = 16.sp, color = P.accent)
        Icon(Icons.Outlined.ChevronRight, null, tint = P.muted, modifier = Modifier.size(18.dp))
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(P.border))
}
private val prefixSplitRegex = Regex("""[^0-9]+""")
internal fun paymentSenderPrefixes(payment: JSONObject): List<String> {
    // Admin prefix is free (xor): whatever prefix(es) the admin entered are
    // used exactly, any separator (62/65, 62,65, 62 65) and any length.
    // Only empty or a legacy USSD dial prefix ("*712*") falls back to name.
    val name = payment.optString("provider_name").lowercase(Locale.ROOT)
    val raw = payment.optString("prefix_code").trim()
    if (raw.isNotEmpty() && !raw.startsWith("*")) {
        val groups = raw.split(prefixSplitRegex).filter { it.isNotEmpty() }.distinct()
        if (groups.isNotEmpty()) {
            // EVC Plus / Hormuud numbers start with 61 or 77: an admin entry
            // of only "61" must not reject 77 senders.
            return if (name.contains("hormuud") || name.contains("evc"))
                (groups + listOf("61", "77")).distinct() else groups
        }
    }
    return when {
        name.contains("hormuud") || name.contains("evc") -> listOf("61", "77")
        name.contains("somtel") || name.contains("edahab") || name.contains("e-dahab") || name.contains("e dahab") -> listOf("62", "65")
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
    Column(Modifier.fillMaxWidth().clip(shape).background(P.card)
        .border(if (featured) 2.dp else 1.dp, if (featured) primary else P.border, shape).clickable(onClick = buy)) {
        // Xirmo gradient face with the provider's own colours.
        Column(
            Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(deep, brand)))
                .heightIn(min = 104.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(P.card).padding(3.dp),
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
                Text(money(price), color = P.ink, fontWeight = FontWeight.Bold, fontSize = 23.sp)
                if (discounted || (!usesShillings && old.isFinite() && old >= 0))
                    Text(money(old), color = Color(0xFFB91C31), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
            }
            if (rewardPoints.isFinite() && rewardPoints > 0)
                Text("+${java.math.BigDecimal.valueOf(rewardPoints).stripTrailingZeros().toPlainString()} " + tr("Points"),
                    color = Color(0xFF935300), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PaymentSkeleton(count: Int) {
    val fill = P.tint
    repeat(count) {
        Row(Modifier.fillMaxWidth().background(P.card, RoundedCornerShape(16.dp)).padding(16.dp),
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
        "62", "65" -> "Somtel"
        "71" -> "Amtel"
        "64" -> "Somlink"
        else -> null
    }
}

// Build retry marker

// The archived 21 December Kaafiye layout is a visual option only. Every
// purchase, provider/category, session, feature and tenant check remains in
// StorefrontInner / PurchasePreview, shared with the current storefront.
internal const val CLASSIC_STOREFRONT_FLAG = "classic_storefront_20261221"

internal fun usesClassicStorefront(catalog: JSONObject): Boolean =
    catalog.optJSONObject("nativeFeatures")?.optBoolean(CLASSIC_STOREFRONT_FLAG, false) == true

@Composable
private fun ClassicHeader(title: String, subtitle: String, color: Color, grid: Boolean,
    showBack: Boolean, centered: Boolean, home: Boolean, onBack: () -> Unit,
    onSupport: () -> Unit) {
    val ink = tenantBarContentColor(color)
    Row(Modifier.fillMaxWidth().background(color).heightIn(min = if (grid) 72.dp else 64.dp)
        .padding(horizontal = 13.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showBack) IconButton(onClick = onBack, modifier = Modifier.size(34.dp, 43.dp)) {
            Icon(Icons.Outlined.ArrowBack, tr("Dib u noqo"), tint = ink, modifier = Modifier.size(21.dp))
        }
        Column(Modifier.weight(1f), horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
            Text(title, color = ink, fontSize = if (home) 20.sp else 17.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start)
            if (subtitle.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!centered && !home) Icon(Icons.Outlined.VerifiedUser, null, tint = ink, modifier = Modifier.size(14.dp))
                Text(subtitle, fontSize = 13.sp, color = ink.copy(alpha = .86f), maxLines = 1)
            }
        }
        if (grid) Spacer(Modifier.size(34.dp, 43.dp))
        if (home) IconButton(onClick = onSupport,
            modifier = Modifier.size(41.dp).background(ink.copy(alpha = .085f), CircleShape)) {
            Icon(Icons.Outlined.Call, tr("Taageero"), tint = ink, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
private fun ClassicNavigation(tab: Int, primary: Color, onSelect: (Int) -> Unit) {
    val items = listOf(
        StorefrontTab("Hoyga", Icons.Outlined.Home, Icons.Filled.Home),
        StorefrontTab("Dalabyada", Icons.Outlined.History, Icons.Filled.History),
        StorefrontTab("Ogeysiis", Icons.Outlined.Notifications, Icons.Filled.Notifications),
        StorefrontTab("Profile", Icons.Outlined.Person, Icons.Filled.Person)
    )
    val background = P.card
    val selectedColor = if (primary.luminance() > .76f && !AppUi.dark) Color(0xFF263238) else primary
    Column {
    Divider(color = P.border)
    Row(Modifier.fillMaxWidth().background(background)
        .heightIn(min = 66.dp).selectableGroup().padding(horizontal = 2.dp, vertical = 7.dp)) {
        items.forEachIndexed { index, item ->
            val active = index == tab
            Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) }).padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.size(52.dp, 31.dp)
                    .background(if (active) selectedColor else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(if (active) item.selectedIcon else item.icon, null,
                        tint = if (active) tenantBarContentColor(selectedColor) else P.muted, modifier = Modifier.size(22.dp))
                }
                Text(item.label, color = if (active) selectedColor else P.muted, fontSize = 11.sp, lineHeight = 15.sp,
                    maxLines = 1, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
    }
}

private fun primaryTint(primary: Color, alpha: Float): Color =
    androidx.compose.ui.graphics.lerp(P.card, primary, alpha)

private fun classicMoney(price: Double, usesShillings: Boolean): String =
    if (!price.isFinite()) "" else if (usesShillings) String.format(Locale.US, "Sh%,.0f", price)
    else String.format(Locale.US, if (price > 0 && price < .10) "$%.4f" else "$%.2f", price).trimEnd('0').trimEnd('.')

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClassicOffer(pack: JSONObject, primary: Color, usesShillings: Boolean, rewardPoints: Double,
    featured: Boolean, buy: () -> Unit) {
    val price = pack.optDouble("selling_price")
    val old = when {
        usesShillings -> pack.optDouble("original_price_sh")
        pack.opt("hide_cost_price") == false -> pack.optDouble("cost_price")
        else -> Double.NaN
    }
    val accent = if (AppUi.dark) P.ink else primary
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().shadow(if (featured) 5.dp else 3.dp, shape).clip(shape).background(P.card)
        .border(if (featured) 2.dp else 1.dp, if (featured) primary else primaryTint(primary, .16f), shape)
        .clickable(onClick = buy)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 70.dp).background(primaryTint(primary, if (featured) .18f else .10f))) {
            if (rewardPoints.isFinite() && rewardPoints > 0) {
                val points = java.math.BigDecimal.valueOf(rewardPoints).stripTrailingZeros().toPlainString()
                Text("+$points " + if (rewardPoints == 1.0) "Point" else tr("Points"),
                    Modifier.align(Alignment.TopStart).padding(8.dp).background(Color(0xFFF59E0B), RoundedCornerShape(12.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    color = Color(0xFF451A03), fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
            }
            if (featured) Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 7.dp)
                .size(18.dp).background(primary, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, "Xirmada la doortay", tint = tenantBarContentColor(primary), modifier = Modifier.size(12.dp))
            }
            Text(pack.optString("package_name").trim(),
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp).basicMarquee(),
                color = accent, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, lineHeight = 26.sp,
                maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
        }
        Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 11.dp)) {
            Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(classicMoney(price, usesShillings), Modifier.weight(1f), color = Color.Black,
                    fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (old.isFinite() && old > price) Text(classicMoney(old, usesShillings),
                    fontSize = 12.sp, color = P.muted, maxLines = 1,
                    textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
            }
            val validity = packageLabel(pack.optString("validity_days")).ifBlank { "—" }
            Text("Valid: $validity", Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 9.dp),
                textAlign = TextAlign.Center, fontSize = 12.sp, lineHeight = 18.sp, color = P.muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Read the actual catalog fields when dedicated labels are unset.
            // Display the stored text, including zero values; do not invent allowances.
            val details = remember(pack) {
                classicPackageDetails(pack.optString("card_left"), pack.optString("card_right"),
                    pack.optString("data_amount"), pack.optString("connection_type_label"))
            }
            if (details.isNotEmpty()) {
                Divider(color = P.border)
                // Call pinned to the start corner, SMS to the opposite
                // corner a touch lower; long text scrolls on one line.
                val ordered = details.sortedBy { if (it.kind == ClassicDetailKind.SMS) 1 else 0 }
                Row(Modifier.fillMaxWidth().heightIn(min = 34.dp).padding(top = 8.dp),
                    verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.SpaceBetween) {
                    ordered.forEach { detail ->
                        val isSms = detail.kind == ClassicDetailKind.SMS
                        Row(Modifier.weight(1f).padding(top = if (isSms) 5.dp else 0.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = if (isSms) Arrangement.End else Arrangement.Start) {
                            val icon = when (detail.kind) {
                                ClassicDetailKind.CALL -> Icons.Outlined.Call
                                ClassicDetailKind.SMS -> Icons.Outlined.ChatBubbleOutline
                                ClassicDetailKind.DATA -> Icons.Outlined.Wifi
                                ClassicDetailKind.OTHER -> Icons.Outlined.Info
                            }
                            Icon(icon, null, Modifier.size(13.dp),
                                tint = accent)
                            Spacer(Modifier.width(4.dp))
                            Text(detail.text, color = P.muted, fontSize = 12.sp, lineHeight = 16.sp,
                                maxLines = 1, softWrap = false,
                                textAlign = if (isSms) TextAlign.End else TextAlign.Start,
                                modifier = Modifier.weight(1f, fill = false).basicMarquee(
                                    iterations = Int.MAX_VALUE, initialDelayMillis = 1000, velocity = 30.dp))
                        }
                    }
                }
            } else Spacer(Modifier.height(34.dp))
        }
    }
}

@Composable
private fun ClassicPopularRow(entry: JSONObject, providers: List<JSONObject>, primary: Color, usesShillings: Boolean, onClick: () -> Unit) {
    val provider = providers.firstOrNull { it.optString("id") == entry.optString("provider_id") }
    val network = provider?.optString("provider_name") ?: entry.optString("provider_name")
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(P.card).border(1.dp, P.border, shape)
        .clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StorefrontImage(provider?.optString("provider_logo").orEmpty(), Modifier.size(38.dp, 34.dp), providerLogo(network), stripBackground = true)
        Column(Modifier.weight(1f)) {
            Text(entry.optString("package_name"), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = P.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(network, entry.optString("validity_days")).filter { it.isNotBlank() && it != "null" }.joinToString(" · "),
                fontSize = 12.sp, color = P.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(classicMoney(entry.optDouble("selling_price"), usesShillings), fontWeight = FontWeight.Bold, fontSize = 15.sp,
            color = if (AppUi.dark) P.ink else primary)
    }
}

@Composable
private fun ClassicNotifications(rows: List<JSONObject>?, failed: Boolean, primary: Color, retry: () -> Unit, onRead: (JSONObject) -> Unit) {
    var detail by remember { mutableStateOf<JSONObject?>(null) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        when {
            failed -> TenantFeedback(Icons.Outlined.WifiOff, tr("Fariimaha lama soo qaadi karin"), tr("Hubi internet-kaaga oo mar kale isku day."), primary, tr("Dib u isku day"), retry)
            rows == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(top = 48.dp).size(32.dp), color = primary)
            rows.isEmpty() -> Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Notifications, null, tint = P.muted, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(16.dp))
                Text(tr("Weli fariin kuma jirto"), fontSize = 18.sp, color = P.muted)
                Spacer(Modifier.height(8.dp))
                Text(tr("Waxaad halkan ka arki doontaa fariimaha cusub"), fontSize = 14.sp, color = P.muted, textAlign = TextAlign.Center)
            }
            else -> rows.forEach { row ->
                Surface(onClick = { onRead(row); detail = row }, shape = RoundedCornerShape(8.dp), color = P.card,
                    shadowElevation = 1.dp, border = BorderStroke(1.dp, P.border)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.Notifications, null, tint = primary, modifier = Modifier.size(20.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(row.optString("title"), fontWeight = FontWeight.Medium, color = P.ink)
                            Text(row.optString("message"), fontSize = 14.sp, color = P.muted)
                            Text(notificationDate(row.optString("created_at")), fontSize = 12.sp, color = P.muted)
                        }
                    }
                }
            }
        }
    }
    detail?.let { row -> XirmoSheet(row.optString("title"), { detail = null }) {
        Text(row.optString("message"), color = P.ink, fontSize = 14.sp)
        Text(notificationDate(row.optString("created_at")), fontSize = 12.sp, color = P.muted)
    } }
}

@Composable
private fun ClassicSettingsGroup(label: String, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(13.dp)
    Column {
        Text(label.uppercase(Locale.ROOT), color = P.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 5.dp, bottom = 7.dp))
        Column(Modifier.fillMaxWidth().clip(shape).background(P.card).border(1.dp, P.border, shape), content = content)
    }
}

@Composable
private fun ClassicProfileOption(label: String, icon: ImageVector, primary: Color,
    danger: Boolean = false, trailing: (@Composable () -> Unit)? = null, action: () -> Unit) {
    val tone = if (danger) Color(0xFFBD3443) else primary
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).clickable(onClick = action).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Box(Modifier.size(36.dp).background(tone.copy(alpha = .10f), RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tone, modifier = Modifier.size(18.dp))
        }
        Text(label, Modifier.weight(1f), color = if (danger) tone else P.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        if (trailing != null) trailing()
        else Icon(Icons.Outlined.ChevronRight, null, tint = P.muted, modifier = Modifier.size(15.dp))
    }
}
