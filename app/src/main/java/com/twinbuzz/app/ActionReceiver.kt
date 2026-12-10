package com.twinbuzz.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput

/** A button on a mirrored notification was tapped: ask the twin to press it on the original. */
class ActionReceiver : BroadcastReceiver() {
    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_KEY = "key"
        const val EXTRA_IDX = "idx"
        const val EXTRA_INPUT = "input"
        const val EXTRA_TO = "to"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_ID, 0)
        val key = intent.getStringExtra(EXTRA_KEY) ?: return
        val idx = intent.getIntExtra(EXTRA_IDX, -1)
        val reply = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifs.KEY_REPLY)?.toString().orEmpty()
        if (intent.getBooleanExtra(EXTRA_INPUT, false) && reply.isBlank()) return

        Sender.send(
            context,
            Payload(type = "a", from = Prefs.deviceId, deviceName = Prefs.deviceName, key = key, idx = idx, reply = reply,
                to = intent.getStringExtra(EXTRA_TO).orEmpty())
        )
        if (reply.isNotEmpty()) Notifs.addReply(context, id, reply) else Notifs.cancel(context, id)
    }
}
