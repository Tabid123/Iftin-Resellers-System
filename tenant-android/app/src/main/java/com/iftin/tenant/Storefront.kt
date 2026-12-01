package com.iftin.tenant

import android.graphics.BitmapFactory
import android.content.res.AssetManager
import android.util.LruCache
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

@Composable
internal fun Storefront(catalog: JSONObject) {
    val tenant = catalog.getJSONObject("tenant")
    val primary = themeColor(tenant.optString("primary_color"), Color(0xFF344252))
    val accent = themeColor(tenant.optString("accent_color"), Color(0xFFE0E6EB))
    val name = tenant.getString("name")
    val providers = remember(catalog) { catalog.optJSONArray("providers").rows() }
    var providerId by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var offline by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var purchaseId by rememberSaveable { mutableStateOf<String?>(null) }
    val provider = providers.firstOrNull { it.optString("id") == providerId }
    val providerName = provider?.optString("provider_name").orEmpty()
    val brand = providerColor(providerName)
    val categories = remember(catalog, providerId) {
        catalog.optJSONArray("categories").rows().filter { it.optString("provider_id") == providerId }
    }
    val category = categories.firstOrNull { it.optString("id") == categoryId }
    val showPackages = category != null || (provider != null && categories.isEmpty())
    val packages = remember(catalog, providerId, categoryId, category) {
        catalog.optJSONObject("packages")?.optJSONArray(providerId.orEmpty()).rows()
            .filter { category == null || it.optString("category_id") == categoryId }
    }
    val purchase = packages.firstOrNull { it.optString("id") == purchaseId }

    fun back() {
        when {
            purchaseId != null -> purchaseId = null
            tab != 0 -> tab = 0
            categoryId != null -> categoryId = null
            providerId != null -> providerId = null
            else -> offline = false
        }
    }

    BackHandler(providerId != null || offline || tab != 0) { back() }
    Column(Modifier.fillMaxSize().background(Color(0xFFFAF9FB))) {
        Row(
            Modifier.fillMaxWidth().background(if (showPackages) brand else primary)
                .heightIn(min = if (showPackages) 76.dp else 56.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (providerId != null || offline || tab != 0) {
                TextButton(onClick = { back() }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(40.dp)) {
                    Text("‹", color = if (showPackages) Color.White else accent, fontSize = 32.sp)
                }
            }
            Column(Modifier.weight(1f), horizontalAlignment = if (providerId == null) Alignment.Start else Alignment.CenterHorizontally) {
                Text(
                    when {
                        purchase != null -> "Lacag Bixin"
                        tab != 0 -> StorefrontTabs[tab].first
                        showPackages -> category?.optString("category_name") ?: providerName
                        provider != null -> "$name - $providerName"
                        offline -> "Offline Mode"
                        else -> name
                    },
                    color = if (showPackages) Color.White else accent,
                    fontSize = if (providerId == null) 20.sp else 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                if (showPackages && category != null) Text(providerName, color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
            }
            if (providerId != null || offline || tab != 0) Spacer(Modifier.width(40.dp))
        }
        key(providerId, categoryId, offline, tab, purchaseId) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (purchase != null) {
                    item { PurchasePreview(purchase, brand) }
                } else if (tab != 0) {
                    item {
                        Text(
                            when (tab) {
                                1 -> "Dalabyada waxay u baahan yihiin akoonkaaga."
                                2 -> "Ogeysiisyada akoonkaaga waxay ku xiran yihiin adeegga app-ka."
                                else -> "Ma gelin"
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                } else if (!showPackages) {
                    item { StorefrontBanners(catalog, primary) }
                    item {
                        Text(if (provider == null) "Dooro shirkada aa rabtid" else "Dooro nooca xirmada", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    val labels = if (provider == null) providers else categories
                    val count = labels.size + if (provider == null && !offline) 1 else 0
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
                                        Modifier.weight(1f).height(if (provider == null) 100.dp else 112.dp)
                                            .clip(shape).background(if (item == null) primary else Color.White)
                                            .border(if (provider == null) 2.dp else 1.dp, if (item == null) primary else color, shape)
                                            .clickable {
                                                when {
                                                    item == null -> offline = true
                                                    provider == null -> providerId = item.getString("id")
                                                    else -> categoryId = item.getString("id")
                                                }
                                            }.padding(8.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        if (item == null) Text("⌁", color = Color.White, fontSize = 28.sp)
                                        else StorefrontImage(
                                            item.optString(if (provider == null) "provider_logo" else "category_image"),
                                            Modifier.size(if (provider == null) 56.dp else 48.dp),
                                            if (provider == null) providerLogo(label) else null
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(label, fontSize = if (provider == null) 12.sp else 10.sp, fontWeight = FontWeight.SemiBold,
                                            textAlign = TextAlign.Center, color = if (item == null) Color.White else Color(0xFF16131C), maxLines = 2)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val promotion = "$name ka iibso Internet adigoona qof wicin, waqti kasta, xitaa offline!"
                    if (promotion.isNotBlank() && promotion != "null") item {
                        Text(promotion, Modifier.fillMaxWidth().background(primary.copy(alpha = .05f)).padding(12.dp),
                            textAlign = TextAlign.Center, fontSize = 14.sp)
                    }
                    items(packages, key = { it.getString("id") }) { pack -> PackageCard(pack, brand) { purchaseId = pack.getString("id") } }
                }
            }
        }
        if (purchase == null) StorefrontNavigation(tab, primary) { next ->
            tab = next
            if (next == 0) {
                providerId = null
                categoryId = null
                offline = false
            }
        }
    }
}

private val StorefrontTabs = listOf(
    "Hoyga" to Icons.Outlined.Home,
    "Dalabyada" to Icons.Outlined.History,
    "Ogeysiis" to Icons.Outlined.Notifications,
    "Profile" to Icons.Outlined.Person
)

@Composable
private fun StorefrontNavigation(tab: Int, primary: Color, onSelect: (Int) -> Unit) {
    Divider(color = Color(0xFFE7E2EC))
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        StorefrontTabs.forEachIndexed { index, (label, icon) ->
            val tint = if (index == tab) primary else Color(0xFF737987)
            Column(
                Modifier.weight(1f).clickable { onSelect(index) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PurchasePreview(pack: JSONObject, brand: Color) {
    var sender by rememberSaveable { mutableStateOf("") }
    var receiver by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PackageCard(pack, brand)
        OutlinedTextField(
            value = sender, onValueChange = { sender = it.filter { char -> char in '0'..'9' }.take(9) },
            label = { Text("Lambarka aad lacagta ka direyso") }, prefix = { Text("+252") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        OutlinedTextField(
            value = receiver, onValueChange = { receiver = it.filter { char -> char in '0'..'9' }.take(9) },
            label = { Text("Lambarka xirmada lagu shubaayo") }, prefix = { Text("+252") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Text("Lacag bixintu wali kuma xirna noocan tijaabada ah.", fontSize = 13.sp)
    }
}

@Composable
private fun PackageDetail(icon: ImageVector, value: String, brand: Color, detailColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = brand, modifier = Modifier.size(18.dp))
        Text(value, color = detailColor, fontSize = 14.sp)
    }
}

@Composable
private fun PackageCard(pack: JSONObject, brand: Color, onBuy: (() -> Unit)? = null) {
    val detailColor = Color(0xFF625E6B)
    Column(
        Modifier.fillMaxWidth().border(1.dp, Color(0xFFE7E2EC), RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp)).background(Color.White).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(pack.optString("package_name"), Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            val price = pack.optDouble("selling_price")
            if (price.isFinite()) Text(String.format(Locale.US, "$%.2f", price), color = brand, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(brand))
        PackageDetail(Icons.Outlined.Bolt, pack.optString("data_amount"), brand, detailColor)
        PackageDetail(Icons.Outlined.Smartphone, pack.optString("connection_type_label").takeUnless { it == "null" }.orEmpty().ifBlank { "Mobile Internet" }, brand, detailColor)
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
    val banners = catalog.optJSONArray("banners").rows().map { it.optString("banner_image") }
        .filter { it.startsWith("/offline-assets/") }
    if (banners.isEmpty()) return
    var index by remember(banners) { mutableStateOf(0) }
    LaunchedEffect(banners) {
        if (banners.size > 1) while (true) {
            delay(5_000)
            index = (index + 1) % banners.size
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        StorefrontImage(banners[index], Modifier.fillMaxWidth().aspectRatio(2.5f).clip(RoundedCornerShape(12.dp)), crop = true)
        if (banners.size > 1) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            banners.indices.forEach { dot ->
                Box(Modifier.width(if (dot == index) 32.dp else 16.dp).height(6.dp)
                    .clip(RoundedCornerShape(6.dp)).background(primary.copy(alpha = if (dot == index) 1f else .3f))
                    .clickable { index = dot })
            }
        }
    }
}

@Composable
private fun StorefrontImage(path: String, modifier: Modifier, fallback: String? = null, crop: Boolean = false) {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val limit = if (crop) context.resources.displayMetrics.widthPixels else (64 * density).toInt()
    val bitmap by produceState<ImageBitmap?>(null, path, fallback, limit) {
        value = withContext(Dispatchers.IO) {
            val local = path.takeIf { it.startsWith("/offline-assets/tenant-bootstrap/") }?.removePrefix("/")
            local?.let { decodeAsset(context.assets, it, limit) }
                ?: fallback?.let { decodeAsset(context.assets, it, limit) }
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = if (crop) ContentScale.Crop else ContentScale.Fit) }
    }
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
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= limit) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        assets.open(path).use { BitmapFactory.decodeStream(it, null, options)?.asImageBitmap() }
    }.getOrNull() ?: return null
    storefrontImages.put(key, bitmap)
    return bitmap
}

private fun providerLogo(name: String): String? = when (name.lowercase()) {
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

private fun themeColor(value: String, fallback: Color): Color {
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
