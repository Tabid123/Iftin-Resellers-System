package com.iftin.tenant

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.Choreographer
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// Test telemetry: startup / scroll-jank / crash only. No personal data:
// no phone, no name, no device id, no location. Tenant slug + app version + SDK only.
object TestTelemetry {
    private var startMs = 0L
    private var slug = ""
    private var appContext: Context? = null
    private var frames = 0
    private var jank = 0
    private var lastFrame = 0L
    private var monitoring = false

    fun onCreate(context: Context) {
        startMs = SystemClock.elapsedRealtime()
        appContext = context.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                context.getSharedPreferences("test-telemetry", Context.MODE_PRIVATE)
                    .edit().putString("pending_crash", error.javaClass.simpleName).apply()
            }
            prev?.uncaughtException(thread, error)
        }
    }

    fun onCatalogReady(context: Context, tenantSlug: String) {
        slug = tenantSlug
        appContext = context.applicationContext
        val startup = SystemClock.elapsedRealtime() - startMs
        send(context, JSONObject().put("event", "startup").put("startup_ms", startup))
        val prefs = context.getSharedPreferences("test-telemetry", Context.MODE_PRIVATE)
        prefs.getString("pending_crash", null)?.let { crash ->
            prefs.edit().remove("pending_crash").apply()
            send(context, JSONObject().put("event", "crash").put("crash_class", crash))
        }
        startFrameMonitor(context)
    }

    private fun startFrameMonitor(context: Context) {
        if (monitoring) return
        monitoring = true
        val choreographer = Choreographer.getInstance()
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (lastFrame != 0L) {
                    frames++
                    if ((frameTimeNanos - lastFrame) / 1_000_000 > 32) jank++
                }
                lastFrame = frameTimeNanos
                choreographer.postFrameCallback(this)
            }
        }
        choreographer.postFrameCallback(callback)
        Thread {
            while (true) {
                Thread.sleep(30_000)
                if (frames > 0) {
                    send(context, JSONObject().put("event", "scroll")
                        .put("total_frames", frames).put("jank_frames", jank))
                    frames = 0; jank = 0
                }
            }
        }.apply { isDaemon = true }.start()
    }

    private fun send(context: Context, body: JSONObject) {
        Thread {
            runCatching {
                val settings = context.assets.open("catalog-api.json").bufferedReader()
                    .use { JSONObject(it.readText()) }
                val endpoint = settings.getString("url").trimEnd('/')
                body.put("tenant_slug", slug)
                    .put("android_sdk", Build.VERSION.SDK_INT)
                    .put("app_version", runCatching {
                        context.packageManager.getPackageInfo(context.packageName, 0).versionName
                    }.getOrNull() ?: "")
                val conn = URL("$endpoint/rest/v1/native_telemetry_events")
                    .openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 4_000; conn.readTimeout = 4_000
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.setRequestProperty("Prefer", "return=minimal")
                    val key = settings.getString("publicKey")
                    conn.setRequestProperty("apikey", key)
                    if (!key.startsWith("sb_publishable_")) {
                        conn.setRequestProperty("Authorization", "Bearer $key")
                    }
                    conn.doOutput = true
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    conn.responseCode // fire and forget; table may not exist yet
                } finally { conn.disconnect() }
            }
        }.apply { isDaemon = true }.start()
    }
}
