package com.twinbuzz.app

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Keeps one long-lived HTTP stream open to ntfy (GET /<topic>/json).
 * ntfy pushes each message down the stream the moment it is published.
 */
class ReceiverService : Service() {

    companion object {
        private const val TAG = "Twinbuzz.Receiver"

        @Volatile var state: String = "stopped"
            private set

        @Volatile private var instance: ReceiverService? = null

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, ReceiverService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "could not start service: ${e.message}")
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, ReceiverService::class.java))
        }

        /** Drop the current connection and reconnect now (after pairing changes or a network switch). */
        fun reconnect() {
            instance?.reconnectNow()
        }
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS) // ntfy sends a keepalive well within this
        .build()

    private val lock = Object()
    @Volatile private var running = false
    @Volatile private var call: Call? = null
    private var thread: Thread? = null
    private val seenIds = LinkedHashSet<String>()
    private var netCallback: ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        registerNetworkCallback()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceCompat.startForeground(
                    this, Notifs.SERVICE_ID, Notifs.serviceNotification(this),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(Notifs.SERVICE_ID, Notifs.serviceNotification(this))
            }
        } catch (e: Exception) {
            Log.w(TAG, "startForeground failed: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }
        if (Prefs.code == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            thread = Thread(::loop, "twinbuzz-receiver").apply { start() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        call?.cancel()
        wake()
        netCallback?.let {
            try {
                getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it)
            } catch (_: Exception) {
            }
        }
        if (instance === this) instance = null
        state = "stopped"
        super.onDestroy()
    }

    private fun reconnectNow() {
        call?.cancel()
        wake()
    }

    private fun wake() = synchronized(lock) { lock.notifyAll() }

    private fun pause(ms: Long) = synchronized(lock) {
        try {
            lock.wait(ms)
        } catch (_: InterruptedException) {
        }
    }

    private fun registerNetworkCallback() {
        val cb = object : ConnectivityManager.NetworkCallback() {
            private var current: Network? = null
            override fun onAvailable(network: Network) {
                // Fires once right away for the current network; only react to real switches.
                val previous = current
                current = network
                if (previous != null && previous != network) reconnectNow()
                else if (state != "connected") wake()
            }
        }
        try {
            getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(cb)
            netCallback = cb
        } catch (e: Exception) {
            Log.w(TAG, "network callback failed: ${e.message}")
        }
    }

    private fun loop() {
        var backoff = 1_000L
        while (running) {
            val code = Prefs.code
            if (code == null) {
                state = "not paired"
                pause(5_000)
                continue
            }
            val key = Pairing.key(code)
            // Resume after the last message seen; on a fresh pairing, start from the pairing moment
            // so the twin's hello isn't missed if it arrived before we connected.
            val since = Prefs.lastMsgId ?: Prefs.pairedAt.takeIf { it > 0 }?.toString()
            val url = Sender.topicUrl(code) + "/json" + (if (since != null) "?since=$since" else "")
            try {
                state = "connecting"
                val c = client.newCall(Request.Builder().url(url).build())
                call = c
                c.execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    state = "connected"
                    backoff = 1_000L
                    val source = resp.body!!.source()
                    while (running && Prefs.code == code) {
                        val line = source.readUtf8Line() ?: break
                        handleLine(line, key)
                    }
                }
            } catch (e: Exception) {
                if (running) Log.i(TAG, "stream ended: ${e.message}")
            }
            if (!running) break
            state = "reconnecting"
            pause(backoff)
            backoff = (backoff * 2).coerceAtMost(30_000L)
        }
    }

    private fun handleLine(line: String, key: ByteArray) {
        if (line.isBlank()) return
        val o = try { JSONObject(line) } catch (e: Exception) { return }
        if (o.optString("event") != "message") return
        val id = o.optString("id")
        if (id.isNotEmpty()) {
            Prefs.lastMsgId = id
            if (!seenIds.add(id)) return
            if (seenIds.size > 500) seenIds.remove(seenIds.first())
        }
        val plain = Crypto.decrypt(key, o.optString("message")) ?: return
        val p = Payload.fromJson(plain) ?: return
        if (p.from == Prefs.deviceId) return // our own message coming back
        if (System.currentTimeMillis() - p.time > TimeUnit.HOURS.toMillis(12)) return
        handle(p)
    }

    private fun handle(p: Payload) {
        val me = Prefs.deviceId
        if (p.to.isNotEmpty() && p.to != me) return // addressed to another device in the group

        // Anyone talking in the group is a member: remember / refresh it (also migrates older pairs).
        if (p.type != "lv" && p.type != "rm" && Prefs.upsertDevice(p.from, p.deviceName, p.kind)) {
            if (p.type != "h") Events.paired(p.deviceName)
        }
        if (!p.isFor(me)) return // the sender switched this device off

        when (p.type) {
            "n", "t" -> {
                Notifs.showMirrored(this, p)
                Prefs.lastBuzzAt = System.currentTimeMillis()
                Events.buzz()
            }
            "i" -> if (p.pkg.isNotEmpty() && p.icon.isNotEmpty()) Icons.save(this, p.pkg, p.icon)
            "h" -> { // a device joined: answer so it learns about us
                Sender.send(this, Payload(type = "ha", from = me, deviceName = Prefs.deviceName,
                    kind = Prefs.KIND, to = p.from))
                Events.paired(p.deviceName)
            }
            "ha" -> Events.paired(p.deviceName)
            "j" -> { // a group member scanned our QR: move into its group
                val code = Pairing.normalize(p.code) ?: return
                Prefs.pair(code, p.deviceName)
                Group.hello(this)
                reconnectNow()
            }
            "rk" -> { // a device was removed: same group, new code
                val code = Pairing.normalize(p.code) ?: return
                if (p.key.isNotEmpty()) Prefs.removeDevice(p.key)
                Prefs.rekey(code)
                reconnectNow()
                Events.changed()
            }
            "rm" -> { // we were removed from the group
                Prefs.unpair()
                Events.changed()
                stopSelf()
            }
            "lv" -> {
                Prefs.removeDevice(p.from)
                Events.changed()
            }
            "a" -> { // someone pressed a button on its copy: press it on the original here
                val ok = NotiListenerService.runAction(p.key, p.idx, p.reply)
                Sender.send(this, Payload(type = "r", from = me, deviceName = Prefs.deviceName,
                    key = p.key, ok = ok, to = p.from))
            }
            "r" -> if (!p.ok) Notifs.markFailed(this, p) // same sender + key as the mirrored copy
        }
    }
}
