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
    /** ntfy converts bigger messages into attachments; stay below. */
    private const val MAX_BODY = 3900
    private val client = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
    private val executor = Executors.newSingleThreadExecutor() // keeps messages in order (icon before its notification)
    private val textPlain = "text/plain; charset=utf-8".toMediaType()

    fun topicUrl(code: String) = Prefs.serverUrl.trimEnd('/') + "/" + Pairing.topic(code)

    /** Encrypts and posts off the main thread; if offline, WorkManager retries when the network is back. */
    fun send(ctx: Context, payload: Payload) {
        sendOn(ctx, Prefs.code ?: return, payload)
    }

    /** Same, but on the channel of [code] (used to bring a new device into the group). */
    fun sendOn(ctx: Context, code: String, payload: Payload) {
        val skip = Prefs.skipDevices
        val msg = if ((payload.type == "n" || payload.type == "t") && skip.isNotEmpty())
            payload.copy(skip = skip.toList()) else payload
        val appCtx = ctx.applicationContext
        executor.execute {
            try {
                val body = Crypto.encrypt(Pairing.key(code), msg.toJson())
                val url = topicUrl(code)
                if (!post(url, body)) SendWorker.enqueue(appCtx, url, body)
            } catch (e: Exception) {
                Log.w(TAG, "send failed", e)
            }
        }
    }

    /** Sends [pkg]'s icon once per pairing, shrinking it until the message fits. Queued before the notification. */
    fun sendIconIfNeeded(ctx: Context, pkg: String, appLabel: String) {
        if (Prefs.iconSent(pkg)) return
        val code = Prefs.code ?: return
        val appCtx = ctx.applicationContext
        executor.execute {
            try {
                if (Prefs.iconSent(pkg)) return@execute
                val key = Pairing.key(code)
                for ((px, q) in listOf(72 to 75, 64 to 60, 56 to 50, 48 to 40)) {
                    val b64 = Icons.encode(appCtx, pkg, px, q) ?: return@execute
                    val p = Payload(type = "i", from = Prefs.deviceId, deviceName = Prefs.deviceName,
                        pkg = pkg, appLabel = appLabel, icon = b64)
                    val body = Crypto.encrypt(key, p.toJson(maxBytes = Int.MAX_VALUE))
                    if (body.length <= MAX_BODY) {
                        if (post(topicUrl(code), body)) Prefs.markIconSent(pkg)
                        return@execute
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "icon send failed", e)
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
