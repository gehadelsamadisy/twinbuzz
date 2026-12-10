package com.twinbuzz.app

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/** Android hands every new notification on this phone to this service (once access is granted). */
class NotiListenerService : NotificationListenerService() {

    companion object {
        private const val TAG = "Twinbuzz.Listener"
        @Volatile private var instance: NotiListenerService? = null

        /**
         * The twin pressed button [idx] (with optional reply text) on the mirrored copy of [key].
         * Presses it on the original notification here. Returns false if that's no longer possible.
         */
        fun runAction(key: String, idx: Int, reply: String): Boolean {
            val svc = instance ?: return false
            return try {
                val sbn = svc.activeNotifications?.firstOrNull { it.key == key } ?: return false
                val action = usableActions(sbn.notification).getOrNull(idx) ?: return false
                val inputs = action.remoteInputs
                if (!inputs.isNullOrEmpty()) {
                    if (reply.isEmpty()) return false
                    val fill = Intent()
                    val results = Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, reply) } }
                    android.app.RemoteInput.addResultsToIntent(inputs, fill, results)
                    action.actionIntent.send(svc, 0, fill)
                } else {
                    action.actionIntent.send()
                }
                true
            } catch (e: PendingIntent.CanceledException) {
                false
            } catch (e: Exception) {
                Log.w(TAG, "action failed", e)
                false
            }
        }

        /** The buttons we mirror, in the same order on both phones. */
        fun usableActions(n: Notification): List<Notification.Action> =
            n.actions?.filter { it.title != null && it.actionIntent != null } ?: emptyList()
    }

    private val dedupe = Dedupe()

    override fun onListenerConnected() {
        instance = this
        if (Prefs.code != null) ReceiverService.start(this)
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            handle(sbn)
        } catch (e: Exception) {
            Log.w(TAG, "handle failed", e)
        }
    }

    private fun handle(sbn: StatusBarNotification) {
        if (!Prefs.enabled || Prefs.code == null) return
        val n = sbn.notification ?: return
        val pkg = sbn.packageName
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()

        if (pkg != packageName) Prefs.addSeenApp(pkg)

        val forward = Filters.shouldForward(
            pkg = pkg,
            ownPkg = packageName,
            ongoing = sbn.isOngoing,
            groupSummary = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
            foregroundService = (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0,
            title = title,
            text = text,
            muted = Prefs.mutedApps,
        )
        if (!forward) return
        if (!dedupe.shouldSend(sbn.key, title + "\u0000" + text)) return

        val label = appLabel(pkg)
        val acts = usableActions(n).take(3).map { a ->
            val input = a.remoteInputs?.firstOrNull { it.allowFreeFormInput }
            Act(a.title.toString(), input != null, input?.label?.toString().orEmpty())
        }

        Sender.sendIconIfNeeded(this, pkg, label)
        Sender.send(
            this,
            Payload(
                type = "n",
                from = Prefs.deviceId,
                deviceName = Prefs.deviceName,
                pkg = pkg,
                appLabel = label,
                title = title,
                text = text,
                key = sbn.key,
                time = sbn.postTime,
                actions = acts,
            )
        )
        Prefs.lastBuzzAt = System.currentTimeMillis()
        Events.buzz()
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        pkg
    }
}
