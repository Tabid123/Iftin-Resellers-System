package com.iftin.tenant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject
import org.json.JSONArray
import java.net.URL
import java.net.HttpURLConnection
import java.io.IOException

internal fun connectedNow(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
    return manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
}

@Composable
internal fun Modifier.offlineEffect(dim: Boolean, bounce: Boolean): Modifier {
    if (dim) return blur(5.dp).alpha(.36f)
    if (!bounce) return this
    val jump = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        while (isActive) {
            jump.animateTo(-6f, androidx.compose.animation.core.tween(300))
            jump.animateTo(0f, androidx.compose.animation.core.tween(300))
            delay(600)
        }
    }
    return offset(y = jump.value.dp)
}

private fun postTenant(context: Context, tenant: JSONObject, route: String, payload: JSONObject): String {
    val api = context.assets.open("catalog-api.json").bufferedReader().use { JSONObject(it.readText()) }
    val key = api.getString("publicKey")
    val conn = URL(api.getString("url").trimEnd('/') + route).openConnection() as HttpURLConnection
    try {
        conn.requestMethod = "POST"
        conn.connectTimeout = 6000
        conn.readTimeout = 20000
        conn.setRequestProperty("apikey", key)
        if (!key.startsWith("sb_publishable_")) conn.setRequestProperty("Authorization", "Bearer $key")
        conn.setRequestProperty("x-tenant-id", tenant.getString("id"))
        conn.setRequestProperty("Content-Type", "application/json")
        conn.doOutput = true
        conn.outputStream.use { it.write(payload.toString().toByteArray()) }
        if (conn.responseCode !in 200..299) throw IOException("Adeegga lama helin.")
        return conn.inputStream.bufferedReader().use { it.readText() }
    } finally { conn.disconnect() }
}

internal fun offlineKey(tenant: JSONObject, sender: String) = tenant.getString("id") + ":zaad:" + sender

internal fun registerOffline(context: Context, tenant: JSONObject, provider: String, pack: JSONObject, sender: String, receiver: String) {
    val prefs = context.getSharedPreferences("offline-numbers", Context.MODE_PRIVATE)
    val key = offlineKey(tenant, sender)
    prefs.edit().remove(key).commit()
    postTenant(context, tenant, "/rest/v1/rpc/storefront_save_offline_registration",
        JSONObject().put("p_sender",sender).put("p_receiver",receiver).put("p_provider_id",provider)
            .put("p_provider_name","Somtel").put("p_package_id",pack.getString("id")).put("p_package_name",pack.getString("package_name")))
    prefs.edit().putString(key, receiver + ":" + pack.getString("id")).apply()
}

@Composable
internal fun HelpButton(tenant: JSONObject, primary: Color, contacts: JSONObject, expanded: Boolean, toggle: () -> Unit, callOnly: Boolean = false) {
    val context = LocalContext.current
    fun contact(wa: Boolean) {
        val digits = listOf(contacts.optString(if (wa) "support_whatsapp" else "support_call"),tenant.optString("support_phone"),"619535029")
            .map { it.filter(Char::isDigit).removePrefix("252").removePrefix("0") }.first { it.length in 7..10 }
        val intent = if (wa) Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/252" + digits))
            else Intent(Intent.ACTION_DIAL, Uri.fromParts("tel","+252" + digits,null))
        if (runCatching { context.startActivity(intent) }.isFailure)
            android.widget.Toast.makeText(context,"Adeegga lama furi karo.",android.widget.Toast.LENGTH_SHORT).show()
    }
    if (callOnly) {
        IconButton(onClick = { contact(false) }, modifier = Modifier.size(40.dp).background(Color.White.copy(.16f),CircleShape)) {
            Icon(Icons.Outlined.Call,"Wac",tint=Color.White)
        }
        return
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (expanded) {
            FloatingActionButton(onClick = { toggle(); contact(false) }, shape = CircleShape, containerColor = primary) {
                Icon(Icons.Outlined.Call,"Wac",tint=Color.White)
            }
            FloatingActionButton(onClick = { toggle(); contact(true) }, shape = CircleShape, containerColor = Color(0xFF128C4A)) {
                Icon(Icons.Outlined.ChatBubbleOutline,"WhatsApp",tint=Color.White)
            }
        }
        Box {
            FloatingActionButton(onClick = toggle, shape = CircleShape, containerColor = primary) {
                Icon(if (expanded) Icons.Outlined.Close else Icons.Outlined.HeadsetMic,"Taageero",tint=Color.White)
            }
            if (!expanded) Text("24",Modifier.align(Alignment.TopEnd).background(Color(0xFF69F9AA),CircleShape).padding(3.dp),fontSize=10.sp,color=primary)
        }
    }
}

@Composable
internal fun AssistantBox(tenant: JSONObject, online: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val history = remember { mutableListOf<JSONObject>() }
    AlertDialog(onDismissRequest = close, title = { Text("Kaaliyaha AI") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (answer.isNotBlank()) Text(answer,Modifier.padding(bottom=12.dp))
            if (!online) Text("AI wuxuu u baahan yahay internet. Xirmooyinka ka eeg Offline Mode.")
            else OutlinedTextField(input,{input=it.take(500)},label={Text("Su’aashaada")},enabled=!busy)
        }
    },dismissButton={TextButton(onClick=close){Text("Xir")}},confirmButton={
        TextButton(enabled=online && !busy && input.isNotBlank(),onClick={
            busy=true
            val question=JSONObject().put("role","user").put("content",input.trim())
            scope.launch {
                try {
                    val body=JSONObject().put("tenantSlug",tenant.getString("slug")).put("language","so")
                        .put("messages",JSONArray((history+question).takeLast(9)))
                    answer=withContext(Dispatchers.IO) { JSONObject(postTenant(context,tenant,"/functions/v1/storefront-ai-chat",body)).getString("answer") }
                    history.add(question)
                    history.add(JSONObject().put("role","assistant").put("content",answer))
                    input=""
                } catch (_: IOException) { answer="Adeegga lama helin. Mar kale isku day." }
                catch (_: org.json.JSONException) { answer="Jawaab lama helin." }
                finally { busy=false }
            }
        }) { Text(if(busy) "Sug…" else "Dir") }
    })
}

internal fun registerOfflineNumbers(context: Context,tenant: JSONObject,provider: JSONObject,sender:String,receiver:String) {
    val name = provider.getString("provider_name")
    if (tenant.optString("delivery_mode") == "api_partner") {
        val conn = URL("https://iftinagents.com/api/public/offline-register").openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects=false
            conn.connectTimeout=6000
            conn.readTimeout=15000
            conn.requestMethod="POST"
            conn.setRequestProperty("Content-Type","application/json")
            conn.doOutput=true
            val payload=JSONObject().put("action","register").put("tenant_id",tenant.getString("id"))
                .put("sender_phone",sender).put("receiver_phone",receiver).put("provider_name",name)
            conn.outputStream.use { it.write(payload.toString().toByteArray()) }
            if (conn.responseCode !in 200..299 || !JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optBoolean("ok"))
                throw IOException("Lama diiwaangelin.")
        } finally { conn.disconnect() }
    } else {
        postTenant(context,tenant,"/rest/v1/rpc/storefront_save_offline_registration",
            JSONObject().put("p_sender",sender).put("p_receiver",receiver)
                .put("p_provider_id",provider.getString("id")).put("p_provider_name",name))
    }
}
