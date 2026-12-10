package com.twinbuzz.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.text.format.DateUtils
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

class MainActivity : AppCompatActivity(), Events.Listener {

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1_000)
        }
    }
    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    private val scanner = registerForActivityResult(ScanContract()) { result ->
        val text = result.contents ?: return@registerForActivityResult
        val link = PairLink.parse(text)
        if (link == null) toast("That's not a Twinbuzz code") else onScanned(link)
    }

    private lateinit var twin: TwinView
    private lateinit var swForward: MaterialSwitch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        twin = findViewById(R.id.twin)
        swForward = findViewById(R.id.swForward)

        step(R.id.stepAccess).label.text = "Read notifications"
        step(R.id.stepNotif).label.text = "Show notifications"
        step(R.id.stepBattery).label.text = "Run in the background"
        step(R.id.stepAccess).allow.setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        step(R.id.stepNotif).allow.setOnClickListener {
            if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        step(R.id.stepBattery).allow.setOnClickListener { askBatteryExemption() }

        setting(R.id.rowApps, "Apps to forward") { startActivity(Intent(this, AppsActivity::class.java)) }
        setting(R.id.rowDevices, "Devices") { startActivity(Intent(this, DevicesActivity::class.java)) }
        setting(R.id.rowAdd, "Add a device") { addDevice() }
        setting(R.id.rowName, "This phone's name") {
            askText("This phone's name", Prefs.deviceName) { v -> if (v.isNotEmpty()) Prefs.deviceName = v }
        }
        setting(R.id.rowServer, "Server") {
            askText("Server (same on both phones)", Prefs.serverUrl, InputType.TYPE_TEXT_VARIATION_URI) { v ->
                Prefs.serverUrl = v.ifEmpty { Prefs.DEFAULT_SERVER }.trimEnd('/')
                Prefs.lastMsgId = null
                ReceiverService.reconnect()
            }
        }

        click(R.id.btnShowQr) { startActivity(Intent(this, QrActivity::class.java)) }
        click(R.id.btnScan) { scan() }
        click(R.id.btnType) {
            askText("Code from your other phone", "", InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) { input ->
                val code = Pairing.normalize(input)
                if (code == null) toast("Codes have 12 letters and digits") else pairWith(code, null)
            }
        }
        click(R.id.btnTest) { sendTest() }
        twin.setOnClickListener {
            if (Prefs.code != null) startActivity(Intent(this, DevicesActivity::class.java))
        }
        swForward.setOnCheckedChangeListener { _, checked -> Prefs.enabled = checked }
        click(R.id.btnUnpair) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Unpair?")
                .setMessage("This phone stops sending and receiving until you pair again.")
                .setPositiveButton("Unpair") { _, _ ->
                    Group.leave(this)
                    refresh()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        Events.add(this)
        if (Prefs.code != null) ReceiverService.start(this)
        handler.post(ticker)
    }

    override fun onPause() {
        Events.remove(this)
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onPaired(twin: String) {
        refresh()
        if (twin.isNotEmpty()) toast("Paired with $twin")
    }

    override fun onChanged() = refresh()

    override fun onBuzz() {
        twin.flash()
        refresh()
    }

    private fun refresh() {
        val code = Prefs.code
        val twinName = Prefs.twinName
        val access = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val canPost = Notifs.canPost(this)
        val battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        val needsNotifStep = Build.VERSION.SDK_INT >= 33

        twin.paired = code != null && twinName != null
        findViewById<TextView>(R.id.meName).text = Prefs.deviceName
        findViewById<TextView>(R.id.twinName).text = when {
            code == null -> "Not paired"
            twinName == null -> "Connecting…"
            else -> twinName
        }
        val devices = Prefs.devices()
        findViewById<TextView>(R.id.twinCaption).text = if (devices.size > 1) "Your devices" else "Your twin"

        // Steps, numbered in order of what's shown
        var n = 0
        fun showStep(id: Int, visible: Boolean, done: Boolean) {
            val s = step(id)
            s.root.visibility = if (visible) View.VISIBLE else View.GONE
            if (!visible) return
            n++
            s.num.text = if (done) "✓" else n.toString()
            s.num.setBackgroundResource(if (done) R.drawable.bg_step_done else R.drawable.bg_step_num)
            s.num.setTextColor(if (done) 0xFFFFFFFF.toInt() else ContextCompat.getColor(this, R.color.ink))
            s.allow.visibility = if (done) View.GONE else View.VISIBLE
        }
        showStep(R.id.stepAccess, true, access)
        showStep(R.id.stepNotif, needsNotifStep, canPost)
        showStep(R.id.stepBattery, true, battery)
        val allDone = access && canPost && battery
        show(R.id.steps, code == null || !allDone)

        show(R.id.pairBlock, code == null)
        show(R.id.pairedBlock, code != null)
        show(R.id.statusRow, code != null)

        if (code != null) {
            val state = ReceiverService.state
            val connected = state == "connected"
            val last = Prefs.lastBuzzAt
            findViewById<TextView>(R.id.status).text = when {
                !connected -> "Connecting…"
                twinName == null -> "Waiting for your twin"
                last > 0 -> "Connected. Last buzz " +
                    DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                        .toString().replaceFirstChar { it.lowercase() }
                else -> "Connected"
            }
            findViewById<View>(R.id.statusDot).backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, if (connected) R.color.live else R.color.sub)
            )
            if (swForward.isChecked != Prefs.enabled) swForward.isChecked = Prefs.enabled
            settingValue(R.id.rowApps, appsSummary())
            settingValue(R.id.rowName, Prefs.deviceName)
            settingValue(R.id.rowServer, Uri.parse(Prefs.serverUrl).host ?: Prefs.serverUrl)
            settingValue(R.id.rowDevices, if (devices.size == 1) "1 other" else "${devices.size} others")
            settingValue(R.id.rowAdd, "")
        }
    }

    private fun pairWith(code: String, twinName: String?) {
        Group.joinCode(this, code, twinName)
        refresh()
        if (twinName != null) toast("Paired with $twinName")
    }

    private fun scan() {
        scanner.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("Scan the code on the other device")
                .setBeepEnabled(false)
                .setOrientationLocked(false)
        )
    }

    private fun onScanned(link: Link) {
        when (Group.onScan(this, link)) {
            Group.ScanResult.JOINED -> { refresh(); toast("Paired with ${link.name}") }
            Group.ScanResult.BROUGHT_IN -> toast("Adding ${link.name}…")
            Group.ScanResult.SAME_GROUP -> toast("${link.name} is already in your group")
            Group.ScanResult.NEEDS_CONFIRM -> MaterialAlertDialogBuilder(this)
                .setTitle("Join ${link.name}'s group?")
                .setMessage("This phone leaves its current group.")
                .setPositiveButton("Join") { _, _ ->
                    Group.leave(this)
                    pairWith(link.code, link.name)
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun addDevice() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Add a device")
            .setItems(arrayOf("Show my QR code", "Scan a QR code")) { _, which ->
                if (which == 0) startActivity(Intent(this, QrActivity::class.java)) else scan()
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
                title = "Test buzz",
                text = "From ${Prefs.deviceName}",
                key = "test-${System.currentTimeMillis()}",
            )
        )
        Prefs.lastBuzzAt = System.currentTimeMillis()
        twin.flash()
        refresh()
    }

    private fun appsSummary(): String {
        val muted = (Prefs.mutedApps - Filters.DEFAULT_MUTED).size
        return if (muted == 0) "All" else "All but $muted"
    }

    private fun askBatteryExemption() {
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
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
            .setPositiveButton("Save") { _, _ -> onOk(input.text.toString().trim()); refresh() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private class Step(val root: View, val num: TextView, val label: TextView, val allow: View)

    private fun step(id: Int): Step {
        val root = findViewById<View>(id)
        return Step(root, root.findViewById(R.id.num), root.findViewById(R.id.label), root.findViewById(R.id.allow))
    }

    private fun setting(id: Int, label: String, onClick: () -> Unit) {
        val root = findViewById<View>(id)
        root.findViewById<TextView>(R.id.label).text = label
        root.setOnClickListener { onClick() }
    }

    private fun settingValue(id: Int, value: String) {
        findViewById<View>(id).findViewById<TextView>(R.id.value).text = value
    }

    private fun click(id: Int, action: () -> Unit) = findViewById<View>(id).setOnClickListener { action() }
    private fun show(id: Int, visible: Boolean) {
        findViewById<View>(id).visibility = if (visible) View.VISIBLE else View.GONE
    }
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
