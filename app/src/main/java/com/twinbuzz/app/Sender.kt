package com.twinbuzz.app

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object Sender {
    private const val TAG = "Twinbuzz.Sender"
    private val client = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
    private val executor = Executors.newSingleThreadExecutor()
    private val textPlain = "text/plain; charset=utf-8".toMediaType()

    fun topicUrl(code: String) = Prefs.serverUrl.trimEnd('/') + "/" + Pairing.topic(code)

    /** Encrypts and posts off the main thread; if offline, WorkManager retries when the network is back. */
    fun send(ctx: Context, payload: Payload) {
        val code = Prefs.code ?: return
        val appCtx = ctx.applicationContext
        executor.execute {
            try {
                val body = Crypto.encrypt(Pairing.key(code), payload.toJson())
                val url = topicUrl(code)
                if (!post(url, body)) SendWorker.enqueue(appCtx, url, body)
            } catch (e: Exception) {
                Log.w(TAG, "send failed", e)
            }
        }
    }

    fun post(url: String, body: String): Boolean = try {
        val req = Request.Builder()
            .url(url)
            .header("Firebase", "no")
            .post(body.toRequestBody(textPlain))
            .build()
        client.newCall(req).execute().use { it.isSuccessful }
    } catch (e: Exception) {
        Log.w(TAG, "post failed: ${e.message}")
        false
    }
}

class SendWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val url = inputData.getString("url") ?: return Result.failure()
        val body = inputData.getString("body") ?: return Result.failure()
        return when {
            Sender.post(url, body) -> Result.success()
            runAttemptCount < 15 -> Result.retry()
            else -> Result.failure()
        }
    }

    companion object {
        fun enqueue(ctx: Context, url: String, body: String) {
            val req = OneTimeWorkRequestBuilder<SendWorker>()
                .setInputData(workDataOf("url" to url, "body" to body))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(ctx).enqueue(req)
        }
    }
}
