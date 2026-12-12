package com.iftin.tenant

import kotlinx.coroutines.channels.Channel
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

// Only a public catalog invalidation signal is subscribed to, never payment/order rows.
internal class NativeCatalogRealtime(settings: JSONObject, private val tenantId: String) : AutoCloseable {
    val changes = Channel<Unit>(Channel.CONFLATED)
    private val client = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS).build()
    private val joined = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private val ref = AtomicInteger(1)
    private val generation = AtomicInteger(0)
    private val topic = "realtime:catalog-$tenantId"
    private val key = settings.getString("publicKey")
    private val endpoint = settings.getString("url").trimEnd('/')
        .replaceFirst("https://", "wss://") + "/realtime/v1/websocket?apikey=" +
        android.net.Uri.encode(key) + "&vsn=1.0.0"
    private var socket: WebSocket? = null
    val connected: Boolean get() = joined.get() && !closed.get()

    fun start() {
        if (closed.get()) return
        val epoch = generation.incrementAndGet()
        socket?.cancel()
        joined.set(false)
        socket = client.newWebSocket(Request.Builder().url(endpoint).build(), object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                if (generation.get() != epoch || closed.get()) { ws.cancel(); return }
                val config = JSONObject().put("broadcast", JSONObject().put("ack", false).put("self", false))
                    .put("presence", JSONObject().put("key", ""))
                    .put("postgres_changes", JSONArray().put(JSONObject().put("event", "*")
                        .put("schema", "public").put("table", "native_catalog_revisions")
                        .put("filter", "tenant_id=eq.$tenantId")))
                val payload = JSONObject().put("config", config)
                if (!key.startsWith("sb_publishable_")) payload.put("access_token", key)
                ws.send(frame(topic, "phx_join", payload, "1"))
            }
            override fun onMessage(ws: WebSocket, text: String) {
                if (generation.get() != epoch || closed.get()) return
                val msg = runCatching { JSONObject(text) }.getOrNull() ?: return
                when (msg.optString("event")) {
                    "phx_reply" -> if (msg.optString("ref") == "1") {
                        joined.set(msg.optJSONObject("payload")?.optString("status") == "ok")
                        if (joined.get()) changes.trySend(Unit)
                    }
                    "postgres_changes" -> if (msg.optString("topic") == topic && joined.get()) changes.trySend(Unit)
                    "phx_error", "phx_close" -> { joined.set(false); ws.cancel() }
                }
            }
            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) { if (generation.get() == epoch) joined.set(false) }
            override fun onClosed(ws: WebSocket, code: Int, reason: String) { if (generation.get() == epoch) joined.set(false) }
        })
    }

    fun heartbeat() {
        if (!closed.get()) socket?.send(frame("phoenix", "heartbeat", JSONObject(), ref.incrementAndGet().toString()))
    }
    private fun frame(topic: String, event: String, payload: JSONObject, ref: String) =
        JSONObject().put("topic", topic).put("event", event).put("payload", payload).put("ref", ref).toString()

    override fun close() {
        closed.set(true)
        joined.set(false)
        socket?.cancel()
        changes.close()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }
}
