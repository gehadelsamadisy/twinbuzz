package com.twinbuzz.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.NotificationManagerCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MainActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1_000)
        }
    }
    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    private lateinit var status: TextView
    private lateinit var enabled: SwitchCompat

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        enabled = findViewById(R.id.enabled)

        enabled.isChecked = Prefs.enabled
        enabled.setOnCheckedChangeListener { _, checked -> Prefs.enabled = checked }

        click(R.id.btnAccess) { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        click(R.id.btnNotifPerm) {
            if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        click(R.id.btnBattery) { askBatteryExemption() }
        click(R.id.btnCreate) {
            val code = Pairing.newCode()
            setCode(code)
            showCode(code)
        }
        click(R.id.btnEnter) {
            askText("Enter the code shown on your other phone", "", InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) { input ->
                val code = Pairing.normalize(input)
                if (code == null) toast("That code doesn't look right — it has 12 letters/digits")
                else setCode(code)
            }
        }
        click(R.id.btnShowCode) { Prefs.code?.let { showCode(it) } }
        click(R.id.btnTest) { sendTest() }
        click(R.id.btnApps) { chooseApps() }
        click(R.id.btnName) {
            askText("Name shown on the other phone", Prefs.deviceName) { v ->
                if (v.isNotEmpty()) Prefs.deviceName = v
            }
        }
        click(R.id.btnServer) {
            askText("Server (leave empty for ${Prefs.DEFAULT_SERVER})", Prefs.serverUrl, InputType.TYPE_TEXT_VARIATION_URI) { v ->
                Prefs.serverUrl = v.ifEmpty { Prefs.DEFAULT_SERVER }.trimEnd('/')
                Prefs.lastMsgId = null
                ReceiverService.reconnect()
                toast("Use the same server on both phones")
            }
        }
        click(R.id.btnUnpair) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Unpair this phone?")
                .setMessage("It will stop sending and receiving until you pair again.")
                .setPositiveButton("Unpair") { _, _ ->
                    Prefs.code = null
                    Prefs.lastMsgId = null
                    ReceiverService.stop(this)
                    refresh()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.code != null) ReceiverService.start(this)
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    private fun refresh() {
        val paired = Prefs.code != null
        val access = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val canPost = Notifs.canPost(this)
        val battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

        fun mark(ok: Boolean) = if (ok) "✅" else "❌"
        status.text = buildString {
            appendLine("This phone: ${Prefs.deviceName}")
            appendLine("${mark(paired)} Paired")
            appendLine("${mark(access)} Notification access (to send)")
            appendLine("${mark(canPost)} Show notifications (to receive)")
            appendLine("${if (battery) "✅" else "⚠️"} Unrestricted battery")
            append("Connection: ${if (paired) ReceiverService.state else "—"}")
        }

        show(R.id.btnAccess, !access)
        show(R.id.accessHint, !access)
        show(R.id.btnNotifPerm, !canPost && Build.VERSION.SDK_INT >= 33)
        show(R.id.btnBattery, !battery)
        show(R.id.btnCreate, !paired)
        show(R.id.btnEnter, !paired)
        show(R.id.btnShowCode, paired)
        show(R.id.btnTest, paired)
        show(R.id.btnUnpair, paired)
        if (enabled.isChecked != Prefs.enabled) enabled.isChecked = Prefs.enabled
    }

    private fun setCode(code: String) {
        Prefs.code = code
        Prefs.lastMsgId = null
        ReceiverService.start(this)
        ReceiverService.reconnect()
        refresh()
        toast("Paired with code $code")
    }

    private fun showCode(code: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Pair code")
            .setMessage("$code\n\nOn your other phone open Twinbuzz → Enter pair code, and type this code. Keep it private.")
            .setPositiveButton("Done", null)
            .setNeutralButton("Copy") { _, _ ->
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Twinbuzz code", code))
                toast("Copied")
            }
            .show()
    }

    private fun sendTest() {
        Sender.send(
            this,
            Payload(
                type = "t",
                from = Prefs.deviceId,
                deviceName = Prefs.deviceName,
                pkg = packageName,
                appLabel = "Twinbuzz",
                title = "Test",
                text = "Hello from ${Prefs.deviceName} 👋",
                key = "test-${System.currentTimeMillis()}",
                time = System.currentTimeMillis(),
            )
        )
        toast("Sent — check the other phone")
    }

    private fun chooseApps() {
        val pm = packageManager
        val apps = Prefs.seenApps.map { pkg ->
            val label = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (e: PackageManager.NameNotFoundException) {
                pkg
            }
            pkg to label
        }.sortedBy { it.second.lowercase() }

        if (apps.isEmpty()) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Choose apps")
                .setMessage("No apps yet. Apps appear here after they post a notification on this phone. All apps are forwarded by default.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val muted = Prefs.mutedApps
        val checked = BooleanArray(apps.size) { apps[it].first !in muted }
        MaterialAlertDialogBuilder(this)
            .setTitle("Forward notifications from")
            .setMultiChoiceItems(apps.map { it.second }.toTypedArray(), checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("Save") { _, _ ->
                // Keep mutes for apps not in this list, replace the rest.
                val listed = apps.map { it.first }.toSet()
                val newlyMuted = apps.filterIndexed { i, _ -> !checked[i] }.map { it.first }
                Prefs.mutedApps = (muted - listed) + newlyMuted
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun askBatteryExemption() {
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun askText(title: String, initial: String, inputType: Int = InputType.TYPE_CLASS_TEXT, onOk: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(initial)
            setSingleLine()
            this.inputType = InputType.TYPE_CLASS_TEXT or inputType
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val frame = FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(frame)
            .setPositiveButton("OK") { _, _ -> onOk(input.text.toString().trim()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun click(id: Int, action: () -> Unit) = findViewById<Button>(id).setOnClickListener { action() }
    private fun show(id: Int, visible: Boolean) {
        findViewById<View>(id).visibility = if (visible) View.VISIBLE else View.GONE
    }
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
