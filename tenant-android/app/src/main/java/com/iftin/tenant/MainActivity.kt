package com.iftin.tenant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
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
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    var catalog by remember { mutableStateOf<JSONObject?>(null) }

                    LaunchedEffect(Unit) {
                        val initial = withContext(Dispatchers.IO) { readCatalog() }
                        catalog = initial
                        if (initial == null) return@LaunchedEffect
                        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                            while (isActive) {
                                val current = catalog ?: break
                                val updated = withContext(Dispatchers.IO) {
                                    try {
                                        refresh(current)
                                    } catch (_: IOException) {
                                        null
                                    } catch (_: org.json.JSONException) {
                                        null
                                    }
                                }
                                if (updated != null) catalog = updated
                                delay(15_000)
                            }
                        }
                    }
                    catalog?.let { Storefront(it) }
                }
            }
        }
    }

    private fun readCatalog(): JSONObject? {
        val cached = getPreferences(MODE_PRIVATE).getString("catalog-v2", null)
        if (cached != null) {
            try {
                return JSONObject(cached)
            } catch (_: org.json.JSONException) {
                // Fall back to the packaged snapshot.
            }
        }
        return try {
            assets.open("catalog.json").bufferedReader().use { JSONObject(it.readText()) }
        } catch (_: IOException) {
            null
        }
    }

    private fun refresh(current: JSONObject): JSONObject? {
        val settings = assets.open("catalog-api.json").bufferedReader().use { JSONObject(it.readText()) }
        val tenant = current.getJSONObject("tenant")
        val providers = rpc(settings, tenant, "get_active_providers", JSONObject())
        val packages = JSONObject()
        val categories = JSONArray()
        for (provider in providers.rows()) {
            val id = provider.getString("id")
            val providerCategories = rpc(settings, tenant, "get_active_categories", JSONObject().put("p_provider_id", id))
            for (category in providerCategories.rows()) {
                val previous = current.optJSONArray("categories").rows().firstOrNull { it.optString("id") == category.optString("id") }
                if (previous != null && previous.optString("category_image").startsWith("/offline-assets/")) {
                    category.put("category_image", previous.optString("category_image"))
                }
                categories.put(category)
            }
            val rows = rpc(settings, tenant, "get_public_packages", JSONObject().put("p_provider_id", id))
            packages.put(id, JSONArray(rows.rows().map { pack ->
                JSONObject().put("id", pack.getString("id"))
                    .put("package_name", pack.optString("package_name"))
                    .put("data_amount", pack.optString("data_amount"))
                    .put("validity_days", pack.optString("validity_days"))
                    .put("selling_price", pack.optString("selling_price"))
                    .put("category_id", pack.optString("category_id"))
                    .put("connection_type_label", pack.optString("connection_type_label"))
            }))
        }
        val updated = JSONObject(current.toString()).put("categories", categories).put("tenant", tenant).put("providers", JSONArray(providers.rows().map {
            val previous = current.optJSONArray("providers").rows().firstOrNull { old -> old.optString("id") == it.optString("id") }
            JSONObject().put("id", it.getString("id")).put("provider_name", it.getString("provider_name"))
                .put("provider_logo", previous?.optString("provider_logo") ?: it.optString("provider_logo"))
                .put("promotional_text", it.optString("promotional_text"))
        })).put("packages", packages)
        if (updated.toString() == current.toString()) return null
        getPreferences(MODE_PRIVATE).edit().putString("catalog-v2", updated.toString()).apply()
        return updated
    }

    private fun rpc(settings: JSONObject, tenant: JSONObject, name: String, body: JSONObject): JSONArray {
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
            return connection.inputStream.bufferedReader().use { JSONArray(it.readText()) }
        } finally {
            connection.disconnect()
        }
    }
}

internal fun JSONArray?.rows(): List<JSONObject> =
    if (this == null) emptyList() else List(length()) { getJSONObject(it) }
