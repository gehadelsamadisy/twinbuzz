package com.twinbuzz.app

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/** Android hands every new notification on this phone to this service (once access is granted). */
class NotiListenerService : NotificationListenerService() {
    private val dedupe = Dedupe()

    override fun onListenerConnected() {
        if (Prefs.code != null) ReceiverService.start(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            handle(sbn)
        } catch (e: Exception) {
            Log.w("Twinbuzz.Listener", "handle failed", e)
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

        Sender.send(
            this,
            Payload(
                type = "n",
                from = Prefs.deviceId,
                deviceName = Prefs.deviceName,
                pkg = pkg,
                appLabel = appLabel(pkg),
                title = title,
                text = text,
                key = sbn.key.hashCode().toString(),
                time = sbn.postTime,
            )
        )
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        pkg
    }
}
