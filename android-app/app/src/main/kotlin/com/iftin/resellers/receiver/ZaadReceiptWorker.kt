package com.iftin.resellers.receiver

import android.content.Context
import androidx.work.*
import com.iftin.resellers.auth.AuthRepository
import com.iftin.resellers.config.ApiConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class ZaadReceiptWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val auth = AuthRepository(applicationContext)
        if (auth.getTenantId() != TENANT) return@withContext Result.failure()
        if (!auth.ensureValidSession()) return@withContext retryLater()
        val payload = JSONObject().apply {
            put("p_body", inputData.getString("body"))
            put("p_ref", inputData.getString("ref"))
            put("p_device", inputData.getString("device"))
        }
        val request = Request.Builder().url(ApiConfig.REST_URL + "/rpc/fulfil_kaafiye_zaad")
            .header("apikey", ApiConfig.ANON_KEY)
            .header("Authorization", "Bearer " + auth.getAccessToken())
            .post(payload.toString().toRequestBody("application/json".toMediaType())).build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful || response.body?.string()?.trim() == "\"awaiting_log\"") retryLater()
                else Result.success()
            }
        } catch (e: java.io.IOException) { retryLater() }
    }
    private fun retryLater() = if (runAttemptCount < 12) Result.retry() else Result.failure()

    companion object {
        private const val TENANT = "25b025f2-f07c-4e61-b991-9ddfc6bfc57b"
        private val client = OkHttpClient()
        private val reference = Regex("""(?:Tix|Ref):\s*(\d{5,30})""", RegexOption.IGNORE_CASE)
        fun enqueue(context: Context, device: String, sender: String, body: String) {
            if (sender != "222" || !body.contains("ZAAD SHILLING", true) ||
                AuthRepository(context).getTenantId() != TENANT) return
            val ref = reference.find(body)?.groupValues?.get(1) ?: return
            val job = OneTimeWorkRequestBuilder<ZaadReceiptWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf("ref" to ref, "body" to body.take(2048), "device" to device)).build()
            WorkManager.getInstance(context).enqueueUniqueWork("kaafiye-zaad-" + ref, ExistingWorkPolicy.KEEP, job)
        }
    }
}
