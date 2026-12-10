package com.twinbuzz.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import java.util.concurrent.ConcurrentHashMap

object Notifs {
    const val CH_MIRRORED = "mirrored"
    const val CH_SERVICE = "service"
    const val SERVICE_ID = 1
    const val KEY_REPLY = "reply_text"

    /** Mirrored notifications still on screen, so a reply can be added to them. */
    private class Shown(val p: Payload, val replies: MutableList<String> = mutableListOf())
    private val shown = ConcurrentHashMap<Int, Shown>()

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_MIRRORED, "From your twin", NotificationManager.IMPORTANCE_HIGH)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, "Running", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) }
        )
    }

    fun serviceNotification(ctx: Context): Notification {
        val pi = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(ContextCompat.getColor(ctx, R.color.cobalt))
            .setContentTitle("Connected to ${Prefs.twinName ?: "your twin"}")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pi)
            .build()
    }

    fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun idFor(p: Payload) = (p.from + p.key).hashCode()

    fun showMirrored(ctx: Context, p: Payload) {
        val id = idFor(p)
        shown[id] = Shown(p)
        post(ctx, id, alert = true)
    }

    /** After the user replied from this phone: show the reply in the conversation and stop the spinner. */
    fun addReply(ctx: Context, id: Int, text: String) {
        val s = shown[id] ?: return cancel(ctx, id)
        s.replies += text
        post(ctx, id, alert = false)
    }

    /** The twin couldn't run the action (e.g. the notification was already gone there). */
    fun markFailed(ctx: Context, p: Payload) {
        val id = idFor(p)
        val s = shown[id] ?: return
        s.replies += "⚠ Not sent: it's no longer open on ${p.deviceName}"
        post(ctx, id, alert = false)
    }

    fun cancel(ctx: Context, id: Int) {
        val s = shown.remove(id)
        NotificationManagerCompat.from(ctx).cancel(id)
        if (s != null) postSummary(ctx, s.p, excludeId = id)
    }

    /** One group per source app (and per twin): all WhatsApp copies together, all Instagram ones together… */
    private fun groupKey(p: Payload) = "tb:" + p.from + ":" + p.pkg.ifEmpty { "twinbuzz" }

    /**
     * The group's summary row: app icon, app name and the latest lines. Built from what is really
     * on screen, so swiped-away copies drop out. Removed when the group is empty.
     */
    private fun postSummary(ctx: Context, p: Payload, excludeId: Int = 0, includeId: Int = 0) {
        val group = groupKey(p)
        val summaryId = group.hashCode()
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val members = try {
            nm.activeNotifications.filter {
                it.id != excludeId && it.id != summaryId && it.notification.group == group
            }
        } catch (e: Exception) {
            emptyList()
        }
        // the copy just posted may not be listed yet: count it anyway
        val justPosted = includeId != 0 && members.none { it.id == includeId }
        val count = members.size + (if (justPosted) 1 else 0)
        // forget copies the user already dismissed
        val active = members.map { it.id }.toSet()
        shown.keys.removeAll { it != excludeId && it != includeId && groupKeyOf(it) == group && it !in active }

        if (count == 0) {
            NotificationManagerCompat.from(ctx).cancel(summaryId)
            return
        }
        if (!canPost(ctx)) return
        val appLabel = p.appLabel.ifEmpty { "Twinbuzz" }
        val inbox = NotificationCompat.InboxStyle().setSummaryText(p.deviceName)
        if (justPosted) inbox.addLine(listOf(p.title, p.text).filter { it.isNotEmpty() }.joinToString(": "))
        members.sortedByDescending { it.postTime }.take(if (justPosted) 5 else 6).forEach { sbn ->
            val ex = sbn.notification.extras
            val t = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val x = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            inbox.addLine(listOf(t, x).filter { it.isNotEmpty() }.joinToString(": "))
        }
        val density = ctx.resources.displayMetrics.density
        val summary = NotificationCompat.Builder(ctx, CH_MIRRORED)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(ContextCompat.getColor(ctx, R.color.cobalt))
            .setLargeIcon(Icons.badged(ctx, p.pkg, (64 * density).toInt()))
            .setContentTitle(appLabel)
            .setContentText(if (count == 1) "1 notification" else "$count notifications")
            .setSubText("$appLabel · ${p.deviceName}")
            .setStyle(inbox)
            .setGroup(group)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN) // only the new copy buzzes
            .setAutoCancel(true)
            .setContentIntent(openIntent(ctx, p, summaryId))
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(summaryId, summary)
        } catch (e: SecurityException) {
        }
    }

    private fun groupKeyOf(id: Int): String? = shown[id]?.p?.let { groupKey(it) }

    private fun post(ctx: Context, id: Int, alert: Boolean) {
        if (!canPost(ctx)) return
        val s = shown[id] ?: return
        val p = s.p
        val density = ctx.resources.displayMetrics.density
        val appLabel = p.appLabel.ifEmpty { "Twinbuzz" }

        // Who "speaks": the app's icon as avatar, named after the notification title (e.g. the contact).
        val iconBmp = Icons.appIcon(ctx, p.pkg, (96 * density).toInt())
        val sender = Person.Builder()
            .setName(p.title.ifEmpty { appLabel })
            .setIcon(IconCompat.createWithBitmap(iconBmp))
            .setKey(p.pkg + "/" + p.title)
            .build()
        val me = Person.Builder().setName("You").build()
        val style = NotificationCompat.MessagingStyle(me)
            .addMessage(p.text.ifEmpty { p.title }, p.time, sender)
        s.replies.forEach { style.addMessage(it, System.currentTimeMillis(), null as Person?) }

        val b = NotificationCompat.Builder(ctx, CH_MIRRORED)
            .setSmallIcon(R.drawable.ic_stat)                      // Android shows this as the corner badge
            .setColor(ContextCompat.getColor(ctx, R.color.cobalt))
            .setStyle(style)
            .setContentTitle(p.title.ifEmpty { appLabel })
            .setContentText(p.text)
            .setSubText("$appLabel · ${p.deviceName}")
            .setWhen(p.time)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setOnlyAlertOnce(!alert)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openIntent(ctx, p, id))
            .setGroup(groupKey(p))
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)

        // Android 11+: a conversation shortcut puts the app icon big on the left with our badge on it.
        shortcutFor(ctx, p, appLabel, iconBmp)?.let { b.setShortcutId(it) }
        // Older Android shows the large icon on the right: use the app icon with our badge drawn in.
        if (Build.VERSION.SDK_INT < 30) b.setLargeIcon(Icons.badged(ctx, p.pkg, (64 * density).toInt()))

        // The original notification's buttons; they run on the twin.
        if (p.type == "n") {
            p.actions.take(3).forEachIndexed { i, a -> b.addAction(action(ctx, p, id, i, a)) }
        }

        try {
            NotificationManagerCompat.from(ctx).notify(id, b.build())
        } catch (e: SecurityException) {
            // permission revoked between the check and the call
            return
        }
        postSummary(ctx, p, includeId = id)
    }

    private fun action(ctx: Context, p: Payload, id: Int, i: Int, a: Act): NotificationCompat.Action {
        val intent = Intent(ctx, ActionReceiver::class.java)
            .putExtra(ActionReceiver.EXTRA_ID, id)
            .putExtra(ActionReceiver.EXTRA_KEY, p.key)
            .putExtra(ActionReceiver.EXTRA_IDX, i)
            .putExtra(ActionReceiver.EXTRA_INPUT, a.input)
            .putExtra(ActionReceiver.EXTRA_TO, p.from)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (a.input) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE)
        val pi = PendingIntent.getBroadcast(ctx, id * 8 + i, intent, flags)
        val builder = NotificationCompat.Action.Builder(R.drawable.ic_stat, a.title, pi)
        if (a.input) {
            builder.addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel(a.label.ifEmpty { a.title }).build())
            builder.setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            builder.setShowsUserInterface(false)
        }
        return builder.build()
    }

    private fun openIntent(ctx: Context, p: Payload, id: Int): PendingIntent {
        val launch = (if (p.pkg.isNotEmpty() && p.pkg != ctx.packageName)
            ctx.packageManager.getLaunchIntentForPackage(p.pkg) else null)
            ?: Intent(ctx, MainActivity::class.java)
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(ctx, id, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** One long-lived conversation shortcut per source app, with that app's icon. */
    private fun shortcutFor(ctx: Context, p: Payload, appLabel: String, icon: android.graphics.Bitmap): String? {
        if (Build.VERSION.SDK_INT < 30 || p.pkg.isEmpty() || p.pkg == ctx.packageName) return null
        val id = "src_" + p.pkg
        return try {
            val sc = ShortcutInfoCompat.Builder(ctx, id)
                .setShortLabel(appLabel)
                .setLongLived(true)
                .setIcon(IconCompat.createWithBitmap(icon))
                .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW))
                .setPerson(Person.Builder().setName(appLabel).build())
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(ctx, sc)
            id
        } catch (e: Exception) {
            null
        }
    }
}
