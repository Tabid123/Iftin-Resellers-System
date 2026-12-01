package com.iftin.tenant

import android.graphics.BitmapFactory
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
    val providers = catalog.optJSONArray("providers").rows()
    var providerId by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var offline by rememberSaveable { mutableStateOf(false) }
    val provider = providers.firstOrNull { it.optString("id") == providerId }
    val providerName = provider?.optString("provider_name").orEmpty()
    val brand = providerColor(providerName)
    val categories = catalog.optJSONArray("categories").rows().filter { it.optString("provider_id") == providerId }
    val category = categories.firstOrNull { it.optString("id") == categoryId }
    val showPackages = category != null || (provider != null && categories.isEmpty())
    val packages = catalog.optJSONObject("packages")?.optJSONArray(providerId.orEmpty()).rows()
        .filter { category == null || it.optString("category_id") == categoryId }

    fun back() {
        when {
            categoryId != null -> categoryId = null
            providerId != null -> providerId = null
            else -> offline = false
        }
    }

    BackHandler(providerId != null || offline) { back() }
    Column(Modifier.fillMaxSize().background(Color(0xFFFAF9FB))) {
        Row(
            Modifier.fillMaxWidth().background(if (showPackages) brand else primary)
                .heightIn(min = if (showPackages) 76.dp else 56.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (providerId != null || offline) {
                TextButton(onClick = { back() }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(40.dp)) {
                    Text("‹", color = if (showPackages) Color.White else accent, fontSize = 32.sp)
                }
            }
            Column(Modifier.weight(1f), horizontalAlignment = if (providerId == null) Alignment.Start else Alignment.CenterHorizontally) {
                Text(
                    when {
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
            if (providerId != null || offline) Spacer(Modifier.width(40.dp))
        }
        key(providerId, categoryId, offline) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!showPackages) {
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
                    val promotion = provider?.optString("promotional_text").orEmpty()
                    if (promotion.isNotBlank() && promotion != "null") item {
                        Text(promotion, Modifier.fillMaxWidth().background(primary.copy(alpha = .05f)).padding(12.dp),
                            textAlign = TextAlign.Center, fontSize = 14.sp)
                    }
                    items(packages, key = { it.getString("id") }) { pack -> PackageCard(pack, brand) }
                }
            }
        }
    }
}

@Composable
private fun PackageCard(pack: JSONObject, brand: Color) {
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
        Text("ϟ   " + pack.optString("data_amount"), color = detailColor, fontSize = 14.sp)
        Text("▯   " + pack.optString("connection_type_label").takeUnless { it.isBlank() || it == "null" }.orEmpty().ifBlank { "Mobile Internet" }, color = detailColor, fontSize = 14.sp)
        Text("◷   " + pack.optString("validity_days"), color = detailColor, fontSize = 14.sp)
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
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, path, fallback) {
        value = withContext(Dispatchers.IO) {
            val local = path.takeIf { it.startsWith("/offline-assets/tenant-bootstrap/") }?.removePrefix("/")
            val asset = local?.takeUnless { it.endsWith(".svg", ignoreCase = true) } ?: fallback
            asset?.let {
                runCatching { context.assets.open(it).use { stream -> BitmapFactory.decodeStream(stream)?.asImageBitmap() } }.getOrNull()
            }
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = if (crop) ContentScale.Crop else ContentScale.Fit) }
    }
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
