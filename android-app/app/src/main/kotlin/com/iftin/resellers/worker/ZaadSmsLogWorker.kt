package com.iftin.resellers.worker

import android.content.Context
import android.provider.Settings
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.iftin.resellers.auth.AuthRepository
import com.iftin.resellers.config.ApiConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/** Durable raw ZAAD SMS forwarding, with no client-side payment creation. */
class ZaadSmsLogWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        fun isZaadShilling(body: String): Boolean =
            body.contains("ZAAD SHILLING", ignoreCase = true)

        private const val KAAFIYE_TENANT = "25b025f2-f07c-4e61-b991-9ddfc6bfc57b"
        private val somtelBalance = Regex("""Hadhaagaga\s+cusubi\s+waa\s*:?\s*\$\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)

        fun extractSomtelBalance(sender: String, body: String): String? =
            if (sender.trim().removePrefix("+") == "9999") somtelBalance.find(body)?.groupValues?.get(1) else null

        // Only the Kaafiye delivery agent handles these verified incoming carrier formats.
        fun isKaafiyeExtraShilling(sender: String, body: String): Boolean {
            val cleanSender = sender.trim().removePrefix("+")
            return (cleanSender == "222" && body.contains("ZAAD SERVICES", ignoreCase = true) &&
                body.contains("via Soltelco", ignoreCase = true) && body.contains("SLSH", ignoreCase = true) &&
                Regex("""ka\s*heshay""", RegexOption.IGNORE_CASE).containsMatchIn(body)) ||
                (cleanSender.equals("eDahab-SHL", ignoreCase = true) &&
                    body.contains("Shilling You received from", ignoreCase = true) &&
                    body.contains("[eDahab Service-Shilling]", ignoreCase = true))
        }

        fun supports(tenant: String?, sender: String, body: String): Boolean =
            isZaadShilling(body) || (tenant == KAAFIYE_TENANT && (extractSomtelBalance(sender, body) != null || isKaafiyeExtraShilling(sender, body)))

        fun shouldForward(context: Context, sender: String, body: String): Boolean =
            isZaadShilling(body) || ((extractSomtelBalance(sender, body) != null || isKaafiyeExtraShilling(sender, body)) &&
                AuthRepository(context.applicationContext).getTenantId() == KAAFIYE_TENANT)

        fun enqueue(context: Context, sender: String, body: String, timestamp: Long, slot: Int, number: String) {
            if (slot !in 1..2 || timestamp <= 0L) return
            val app = context.applicationContext
            val tenant = AuthRepository(app).getTenantId() ?: return
            if (!supports(tenant, sender, body)) return
            val device = Settings.Secure.getString(app.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
            if (device.isBlank()) return
            val hash = MessageDigest.getInstance("SHA-256")
                .digest("$tenant|$device|$slot|$sender|$body".toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            val request = OneTimeWorkRequestBuilder<ZaadSmsLogWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf("tenant" to tenant, "device" to device, "sender" to sender,
                    "body" to body, "timestamp" to timestamp, "slot" to slot, "number" to number))
                .build()
            WorkManager.getInstance(app).enqueueUniqueWork("zaad-log-$hash", ExistingWorkPolicy.KEEP, request)
        }

        private val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val tenant = inputData.getString("tenant") ?: return@withContext Result.failure()
        val body = inputData.getString("body") ?: return@withContext Result.failure()
        val device = inputData.getString("device") ?: return@withContext Result.failure()
        val slot = inputData.getInt("slot", -1)
        val stamp = inputData.getLong("timestamp", 0L)
        val auth = AuthRepository(applicationContext)
        val sender = inputData.getString("sender").orEmpty()
        if (auth.getTenantId() != tenant || !supports(tenant, sender, body) || slot !in 1..2 || stamp <= 0L) {
            return@withContext Result.failure()
        }
        try {
            if (!auth.ensureValidSession()) return@withContext Result.retry()
            val token = auth.getAccessToken() ?: return@withContext Result.retry()
            val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date(stamp))
            val payload = JSONObject().apply {
                put("device_id", device)
                put("sim_slot", slot)
                put("sim_number", inputData.getString("number").orEmpty())
                put("sms_sender", if (sender == "+222") "222" else sender)
                put("sms_body", body)
                // Incoming SMS is a physical carrier notification; outgoing payment text
                // is not a receipt and is classified separately by the server parser.
                put("sms_type", "incoming")
                put("tx_type", if (extractSomtelBalance(sender, body) != null) "evoucher" else "carrier_sms")
                put("received_at", iso)
            }
            val req = Request.Builder().url(ApiConfig.FUNCTIONS_URL + "/activate-package/log-sms")
                .header("apikey", ApiConfig.ANON_KEY)
                .header("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody("application/json".toMediaType())).build()
            client.newCall(req).execute().use { response ->
                if (response.isSuccessful && JSONObject(response.body?.string().orEmpty()).optBoolean("success")) {
                    if (tenant == KAAFIYE_TENANT && (sender.trim().removePrefix("+") == "222" && isZaadShilling(body) || isKaafiyeExtraShilling(sender, body))) {
                        // The authenticated SMS upload has returned; wake the local delivery service.
                        com.iftin.resellers.service.UssdDialerService.requestOrderPoll()
                    }
                    Result.success()
                } else {
                    Result.retry()
                }
            }
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
