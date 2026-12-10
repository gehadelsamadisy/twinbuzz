package com.twinbuzz.app

import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Everyone in the group; remove a device or add a new one. */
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
        row(list, Prefs.deviceName, "This phone", null)
        Prefs.devices().forEach { d ->
            val kind = if (d.kind == "pc") "Computer" else "Phone"
            val seen = if (d.seen > 0) DateUtils.getRelativeTimeSpanString(
                d.seen, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
            ).toString() else ""
            row(list, d.name, listOf(kind, seen).filter { it.isNotEmpty() }.joinToString(", ")) { confirmRemove(d) }
        }
    }

    private fun row(parent: LinearLayout, name: String, detail: String, onClick: (() -> Unit)?) {
        val v = layoutInflater.inflate(R.layout.row_setting, parent, false)
        v.findViewById<TextView>(R.id.label).text = name
        v.findViewById<TextView>(R.id.value).text = detail
        if (onClick != null) v.setOnClickListener { onClick() } else v.isClickable = false
        parent.addView(v)
    }

    private fun confirmRemove(d: Device) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Remove ${d.name}?")
            .setMessage("It stops receiving notifications from this group. The others keep working.")
            .setPositiveButton("Remove") { _, _ ->
                Group.remove(this, d)
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
