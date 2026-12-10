package com.twinbuzz.app

import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch

/** Everyone in the group: choose who gets this phone's notifications, remove a device, add one. */
class DevicesActivity : AppCompatActivity(), Events.Listener {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_devices)
        findViewById<View>(R.id.btnAdd).setOnClickListener {
            startActivity(Intent(this, QrActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        Events.add(this)
        render()
    }

    override fun onPause() {
        Events.remove(this)
        super.onPause()
    }

    override fun onPaired(twin: String) = render()
    override fun onChanged() = render()

    private fun render() {
        val list = findViewById<LinearLayout>(R.id.list)
        list.removeAllViews()

        val me = layoutInflater.inflate(R.layout.row_setting, list, false)
        me.findViewById<TextView>(R.id.label).text = Prefs.deviceName
        me.findViewById<TextView>(R.id.value).text = "This phone"
        me.isClickable = false
        list.addView(me)

        Prefs.devices().forEach { d -> list.addView(deviceRow(list, d)) }
    }

    private fun deviceRow(parent: LinearLayout, d: Device): View {
        val v = layoutInflater.inflate(R.layout.row_device, parent, false)
        val sw = v.findViewById<MaterialSwitch>(R.id.sw)
        val value = v.findViewById<TextView>(R.id.value)
        v.findViewById<TextView>(R.id.label).text = d.name

        fun show(on: Boolean) {
            sw.isChecked = on
            val kind = if (d.kind == "pc") "Computer" else "Phone"
            val seen = if (d.seen > 0) DateUtils.getRelativeTimeSpanString(
                d.seen, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
            ).toString() else ""
            value.text = listOf(kind, if (on) seen else "Not sending here").filter { it.isNotEmpty() }.joinToString(", ")
            v.contentDescription = "${d.name}, " + if (on) "gets this phone's notifications" else "doesn't get this phone's notifications"
        }
        show(Prefs.sendsTo(d.id))

        v.setOnClickListener {
            val on = !Prefs.sendsTo(d.id)
            Prefs.setSendsTo(d.id, on)
            show(on)
        }
        v.setOnLongClickListener { confirmRemove(d); true }
        return v
    }

    private fun confirmRemove(d: Device) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Remove ${d.name} from the group?")
            .setMessage("It stops getting notifications from every device in the group, and has to scan a QR code to come back. To only stop this phone sending to it, use the switch instead.")
            .setPositiveButton("Remove") { _, _ ->
                Group.remove(this, d)
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
