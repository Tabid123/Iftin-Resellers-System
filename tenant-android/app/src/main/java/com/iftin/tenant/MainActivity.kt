package com.iftin.tenant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
                    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }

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

                    val current = catalog
                    val providers = current?.optJSONArray("providers").rows()
                    val selected = providers.firstOrNull { it.getString("id") == selectedId }
                    BackHandler(selectedId != null) { selectedId = null }
                    Column(Modifier.fillMaxSize().padding(20.dp)) {
                        Text(
                            current?.getJSONObject("tenant")?.optString("name") ?: "Ayaan Data",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        if (selected != null) {
                            TextButton(onClick = { selectedId = null }) { Text("Shirkadaha") }
                            Text(selected.getString("provider_name"), style = MaterialTheme.typography.titleLarge)
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (selected == null) {
                                items(providers, key = { it.getString("id") }) { provider ->
                                    Button(
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = { selectedId = provider.getString("id") }
                                    ) { Text(provider.getString("provider_name")) }
                                }
                            } else {
                                val packages = current?.optJSONObject("packages")
                                    ?.optJSONArray(selected.getString("id")).rows()
                                items(packages, key = { it.getString("id") }) { pack ->
                                    Text(pack.getString("package_name"), style = MaterialTheme.typography.titleMedium)
                                    Text("${pack.optString("data_amount")} · ${pack.optString("validity_days")} · $${pack.optString("selling_price")}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun readCatalog(): JSONObject? {
        val cached = getPreferences(MODE_PRIVATE).getString("catalog", null)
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
        for (provider in providers.rows()) {
            val id = provider.getString("id")
            val rows = rpc(settings, tenant, "get_public_packages", JSONObject().put("p_provider_id", id))
            packages.put(id, JSONArray(rows.rows().map { pack ->
                JSONObject().put("id", pack.getString("id"))
                    .put("package_name", pack.optString("package_name"))
                    .put("data_amount", pack.optString("data_amount"))
                    .put("validity_days", pack.optString("validity_days"))
                    .put("selling_price", pack.optString("selling_price"))
            }))
        }
        val updated = JSONObject().put("tenant", tenant).put("providers", JSONArray(providers.rows().map {
            JSONObject().put("id", it.getString("id")).put("provider_name", it.getString("provider_name"))
        })).put("packages", packages)
        if (updated.toString() == current.toString()) return null
        getPreferences(MODE_PRIVATE).edit().putString("catalog", updated.toString()).apply()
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

private fun JSONArray?.rows(): List<JSONObject> =
    if (this == null) emptyList() else List(length()) { getJSONObject(it) }
