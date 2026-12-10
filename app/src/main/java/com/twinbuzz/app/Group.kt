package com.twinbuzz.app

import android.content.Context

/** Joining, adding and removing devices. Every device in a group shares one code. */
object Group {

    fun hello(ctx: Context) = Sender.send(
        ctx, Payload(type = "h", from = Prefs.deviceId, deviceName = Prefs.deviceName, kind = Prefs.KIND)
    )

    /** Start or join the group with [code]. */
    fun joinCode(ctx: Context, code: String, placeholderName: String?) {
        Prefs.pair(code, placeholderName)
        ReceiverService.start(ctx)
        ReceiverService.reconnect()
        hello(ctx)
    }

    enum class ScanResult { JOINED, BROUGHT_IN, SAME_GROUP, NEEDS_CONFIRM }

    /**
     * A QR was scanned on this phone.
     * - not in a group yet: join the scanned code
     * - in a group, scanned a lone device: send it our code so it joins us
     * - in a group, scanned another group: the caller asks before switching ([NEEDS_CONFIRM])
     */
    fun onScan(ctx: Context, link: Link): ScanResult {
        val mine = Prefs.code
        return when {
            mine == null -> { joinCode(ctx, link.code, link.name); ScanResult.JOINED }
            mine == link.code -> ScanResult.SAME_GROUP
            !link.group -> {
                Sender.sendOn(ctx, link.code, Payload(type = "j", from = Prefs.deviceId, deviceName = Prefs.deviceName,
                    kind = Prefs.KIND, to = link.id, code = mine))
                ScanResult.BROUGHT_IN
            }
            else -> ScanResult.NEEDS_CONFIRM
        }
    }

    /**
     * Removes [device]: the rest of the group moves to a new code it never learns,
     * and the removed device is told it was removed.
     */
    fun remove(ctx: Context, device: Device) {
        val newCode = Pairing.newCode()
        val me = Prefs.deviceId
        Sender.send(ctx, Payload(type = "rm", from = me, deviceName = Prefs.deviceName, to = device.id))
        Prefs.devices().filter { it.id != device.id }.forEach {
            Sender.send(ctx, Payload(type = "rk", from = me, deviceName = Prefs.deviceName, to = it.id,
                code = newCode, key = device.id))
        }
        // Messages above are queued with the old code; now switch.
        Prefs.removeDevice(device.id)
        Prefs.rekey(newCode)
        ReceiverService.reconnect()
    }

    /** This phone leaves: the others drop it from their lists. */
    fun leave(ctx: Context) {
        Sender.send(ctx, Payload(type = "lv", from = Prefs.deviceId, deviceName = Prefs.deviceName))
        Prefs.unpair()
        ReceiverService.stop(ctx)
    }
}
