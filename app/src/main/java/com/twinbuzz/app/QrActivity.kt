package com.twinbuzz.app

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** Shows this phone's pairing QR and waits for the twin's hello. */
class QrActivity : AppCompatActivity(), Events.Listener {

    private var pulse: ObjectAnimator? = null
    /** True when this screen adds a device to an existing group (nothing to undo on cancel). */
    private var inGroup = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_qr)

        // In a group: show the group code so a new device can join.
        // Otherwise reuse a pending code (QR re-opened before anyone scanned) or start fresh.
        inGroup = Prefs.code != null && Prefs.twinName != null
        val code = when {
            inGroup -> Prefs.code!!
            Prefs.code != null && Prefs.twinName == null -> Prefs.code!!
            else -> Pairing.newCode().also { Prefs.pair(it, null) }
        }
        ReceiverService.start(this)
        ReceiverService.reconnect()

        findViewById<ImageView>(R.id.qr).setImageBitmap(
            qrBitmap(PairLink.build(code, Prefs.deviceName, Prefs.KIND, Prefs.deviceId, group = inGroup))
        )
        findViewById<TextView>(R.id.code).text = code.replace("-", " ")

        pulse = ObjectAnimator.ofFloat(findViewById<View>(R.id.pulse), "alpha", 1f, 0.3f).apply {
            duration = 800
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            start()
        }

        findViewById<MaterialButton>(R.id.btnCancel).setOnClickListener { cancel() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = cancel()
        })
    }

    override fun onResume() {
        super.onResume()
        Events.add(this)
        if (!inGroup && Prefs.twinName != null && Prefs.hasDevices) onPaired(Prefs.twinName!!)
    }

    override fun onPause() {
        Events.remove(this)
        super.onPause()
    }

    override fun onDestroy() {
        pulse?.cancel()
        super.onDestroy()
    }

    override fun onPaired(twin: String) {
        Toast.makeText(this, if (inGroup) "Added $twin" else "Paired with $twin", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun cancel() {
        if (!inGroup && !Prefs.hasDevices) {
            Prefs.unpair()
            ReceiverService.stop(this)
        }
        finish()
    }

    /** Crisp QR: whole pixels per module, navy modules, the three corner squares in the twin colours. */
    private fun qrBitmap(text: String): Bitmap {
        val hints = mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
        val n = m.width
        val scale = 16
        val navy = ContextCompat.getColor(this, R.color.navy)
        val cobalt = ContextCompat.getColor(this, R.color.cobalt)
        val deepPink = 0xFFC2185B.toInt() // darker than the brand pink so scanners still read it as dark
        val margin = 1
        fun finderColor(x: Int, y: Int): Int? {
            val lo = margin; val hi = n - margin - 7
            return when {
                x in lo until lo + 7 && y in lo until lo + 7 -> cobalt
                x in hi until hi + 7 && y in lo until lo + 7 -> navy
                x in lo until lo + 7 && y in hi until hi + 7 -> deepPink
                else -> null
            }
        }
        val px = IntArray(n * scale * n * scale)
        for (y in 0 until n) for (x in 0 until n) {
            val color = if (m.get(x, y)) (finderColor(x, y) ?: navy) else 0xFFFFFFFF.toInt()
            for (dy in 0 until scale) {
                val row = (y * scale + dy) * n * scale + x * scale
                java.util.Arrays.fill(px, row, row + scale, color)
            }
        }
        return Bitmap.createBitmap(px, n * scale, n * scale, Bitmap.Config.ARGB_8888)
    }
}
