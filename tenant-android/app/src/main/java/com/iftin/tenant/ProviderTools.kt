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
import androidx.compose.ui.focus.focusRequester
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

// The same three original voice prompts used by the tenant storefront.
internal object NativeVoicePrompts {
    private var player: android.media.MediaPlayer? = null

    fun stop() {
        player?.let { runCatching { it.release() } }
        player = null
    }

    fun play(context: Context, kind: String) {
        if (kind !in setOf("phone", "otp", "offline")) return
        stop()
        val next = android.media.MediaPlayer()
        player = next
        try {
            context.assets.openFd("audio/$kind.wav").use { fd ->
                next.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
            }
            next.setAudioAttributes(android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
            next.setOnPreparedListener { if (player === it) it.start() }
            next.setOnCompletionListener { if (player === it) stop() }
            next.setOnErrorListener { mp, _, _ -> if (player === mp) stop(); true }
            next.prepareAsync()
        } catch (_: Exception) {
            if (player === next) stop()
        }
    }
}

@Composable
internal fun AssistantBox(tenant: JSONObject, online: Boolean, primary: Color, contacts: JSONObject, close: () -> Unit) {
    val context = LocalContext.current
    val tenantName = tenant.optString("name", "App-ka")
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf<Pair<String, String>>() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val quickQuestions = listOf("Xirmada ugu jaban maxay tahay?", "Somtel xirmooyinka ii sheeg",
        "Sidee Offline Mode u shaqeeyaa?", "Sideen ula xiriiraa support-ka?")
    fun send(raw: String) {
        val question = raw.trim()
        if (question.isEmpty() || busy || !online || tenant.optString("slug").isBlank()) return
        messages.add("user" to question)
        input = ""
        busy = true
        val history = JSONArray(messages.takeLast(10).map { (role, content) ->
            JSONObject().put("role", role).put("content", content)
        })
        scope.launch {
            try {
                val body = JSONObject().put("tenantSlug", tenant.getString("slug")).put("language", "so").put("messages", history)
                val reply = withContext(Dispatchers.IO) {
                    JSONObject(postTenant(context, tenant, "/functions/v1/storefront-ai-chat", body)).optString("answer").trim()
                }
                if (reply.isEmpty()) throw IOException("Empty AI reply")
                messages.add("assistant" to reply)
            } catch (_: IOException) {
                messages.add("assistant" to "AI-ga hadda xogta tenant-kan ma soo qaadi karo. Fadlan mar kale isku day.")
            } catch (_: org.json.JSONException) {
                messages.add("assistant" to "AI-ga hadda xogta tenant-kan ma soo qaadi karo. Fadlan mar kale isku day.")
            } finally {
                while (messages.size > 12) messages.removeAt(0)
                busy = false
            }
        }
    }
    fun support(whatsapp: Boolean) {
        val digits = listOf(contacts.optString(if (whatsapp) "support_whatsapp" else "support_call"),
            tenant.optString("support_phone")).map { it.filter(Char::isDigit).removePrefix("252").removePrefix("0") }
            .firstOrNull { it.length in 7..10 } ?: return
        val intent = if (whatsapp) Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/252" + digits))
            else Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", "+252" + digits, null))
        if (runCatching { context.startActivity(intent) }.isFailure)
            android.widget.Toast.makeText(context, "Adeegga lama furi karo.", android.widget.Toast.LENGTH_SHORT).show()
    }
    LaunchedEffect(messages.size, busy) { scroll.animateScrollTo(scroll.maxValue) }
    androidx.compose.ui.window.Dialog(onDismissRequest = close,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding().imePadding(), contentAlignment = Alignment.BottomCenter) {
            val keyboardVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
            val sheetHeight = (if (keyboardVisible) maxHeight else maxHeight * .78f).coerceAtMost(720.dp)
            Surface(Modifier.widthIn(max = 448.dp).fillMaxWidth().height(sheetHeight),
                color = Color.White, shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
                Column {
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(36.dp, 4.dp).background(Color(0xFFD1D5DB), CircleShape))
                    }
                    Row(Modifier.fillMaxWidth().background(primary.copy(alpha = .05f)).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(40.dp).background(primary, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.AutoAwesome, null, tint = Color.White)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Iftin Ai", fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                            Text("Kusoo dhawow $tenantName, maxaa kaa caawinaa", fontSize = 12.sp, color = Color.Gray, maxLines = 1)
                        }
                        if (messages.isNotEmpty()) IconButton(onClick = { messages.clear(); input = "" }, enabled = !busy) {
                            Icon(Icons.Outlined.DeleteOutline, "Nadiifi chat-ka")
                        }
                        IconButton(onClick = close) { Icon(Icons.Outlined.Close, "Xir") }
                    }
                    Divider(color = Color(0xFFE5E7EB))
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (messages.isEmpty()) {
                            Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, Color(0xFFE5E7EB))) {
                                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Outlined.SmartToy, null, Modifier.size(40.dp), tint = primary)
                                    Text("Salaan! I weydii xirmooyinka, shirkadaha, qiimaha iyo sida $tenantName loo isticmaalo.",
                                        fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                            quickQuestions.chunked(2).forEach { row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEach { question ->
                                        OutlinedButton(onClick = { send(question) }, enabled = online && !busy,
                                            modifier = Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) {
                                            Text(question, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                        }
                                    }
                                }
                            }
                            Divider(color = Color(0xFFE5E7EB))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                OutlinedButton(onClick = { support(false) }) { Icon(Icons.Outlined.Call, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Wac") }
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(onClick = { support(true) }) { Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("WhatsApp") }
                            }
                        }
                        messages.forEach { (role, content) ->
                            val user = role == "user"
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start,
                                verticalAlignment = Alignment.Top) {
                                if (!user) Box(Modifier.size(32.dp).background(Color(0xFFF1F3F5), CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.SmartToy, null, Modifier.size(17.dp), tint = primary)
                                }
                                Surface(Modifier.padding(horizontal = 8.dp).weight(1f, fill = false).widthIn(max = 270.dp),
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                                    color = if (user) primary else Color(0xFFF1F3F5),
                                    contentColor = if (user) Color.White else Color(0xFF202124)) {
                                    Text(content, Modifier.padding(horizontal = 12.dp, vertical = 10.dp), fontSize = 14.sp)
                                }
                                if (user) Box(Modifier.size(32.dp).background(primary, CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.Person, null, Modifier.size(17.dp), tint = Color.White)
                                }
                            }
                        }
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = primary, strokeWidth = 2.dp)
                        if (!online) TenantNotice("AI wuxuu u baahan yahay internet. Xirmooyinka ka eeg Offline Mode.", primary)
                    }
                    Divider(color = Color(0xFFE5E7EB))
                    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(input, { input = it.take(700) }, Modifier.weight(1f).then(Modifier.focusRequester(focus)),
                                enabled = online && !busy, singleLine = true, placeholder = { Text("Weydii AI-ga...") },
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Send),
                                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSend = { send(input) }))
                            Button(onClick = { send(input) }, enabled = online && !busy && input.isNotBlank(),
                                modifier = Modifier.size(56.dp), contentPadding = PaddingValues(0.dp),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = Color.White)) {
                                if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                else Icon(Icons.Outlined.Send, "Dir")
                            }
                        }
                        Text("AI-gu wuxuu isticmaalaa xogta public-ka ee tenant-kan oo keliya.", Modifier.padding(top = 6.dp),
                            fontSize = 10.sp, color = Color.Gray, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
        LaunchedEffect(Unit) { if (online) { delay(120); focus.requestFocus() } }
    }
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
