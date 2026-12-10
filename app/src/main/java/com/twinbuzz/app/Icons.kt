package com.twinbuzz.app

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

/** App icons for mirrored notifications: sent once per app, cached on the receiving phone. */
object Icons {

    fun drawableToBitmap(d: Drawable, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        d.setBounds(0, 0, size, size)
        d.draw(c)
        return bmp
    }

    /** Small WebP of an installed app's icon, base64. [px] and [quality] get smaller until it fits. */
    fun encode(ctx: Context, pkg: String, px: Int, quality: Int): String? = try {
        val d = ctx.packageManager.getApplicationIcon(pkg)
        val bmp = drawableToBitmap(d, px)
        val out = ByteArrayOutputStream()
        @Suppress("DEPRECATION")
        val fmt = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        bmp.compress(fmt, quality, out)
        Base64.getEncoder().encodeToString(out.toByteArray())
    } catch (e: Exception) {
        null
    }

    private fun file(ctx: Context, pkg: String): File =
        File(File(ctx.filesDir, "icons").apply { mkdirs() }, pkg.replace(Regex("[^A-Za-z0-9._]"), "_") + ".webp")

    fun save(ctx: Context, pkg: String, b64: String) {
        try {
            file(ctx, pkg).writeBytes(Base64.getDecoder().decode(b64))
        } catch (_: Exception) {
        }
    }

    /** Best icon for [pkg] on this phone: the installed app, then the copy sent by the twin, then ours. */
    fun appIcon(ctx: Context, pkg: String, size: Int): Bitmap {
        if (pkg.isNotEmpty()) {
            try {
                return drawableToBitmap(ctx.packageManager.getApplicationIcon(pkg), size)
            } catch (_: PackageManager.NameNotFoundException) {
            }
            val f = file(ctx, pkg)
            if (f.exists()) {
                BitmapFactory.decodeFile(f.path)?.let { return Bitmap.createScaledBitmap(it, size, size, true) }
            }
        }
        return drawableToBitmap(ContextCompat.getDrawable(ctx, R.mipmap.ic_launcher)!!, size)
    }

    /** App icon with the little Twinbuzz badge in the bottom-right corner (used where Android has no badge of its own). */
    fun badged(ctx: Context, pkg: String, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val app = appIcon(ctx, pkg, (size * 0.92f).toInt())
        c.drawBitmap(app, 0f, 0f, null)
        if (pkg == ctx.packageName) return bmp

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = size * 0.21f
        val cx = size - r
        val cy = size - r
        p.color = 0xFFFFFFFF.toInt(); c.drawCircle(cx, cy, r, p)
        p.color = ContextCompat.getColor(ctx, R.color.navy); c.drawCircle(cx, cy, r * 0.84f, p)
        drawMark(c, cx, cy, r * 0.62f, ctx)
        return bmp
    }

    /** The twin mark (two discs + white lens) centred at cx,cy with total width 2*halfW. */
    fun drawMark(c: Canvas, cx: Float, cy: Float, halfW: Float, ctx: Context) {
        val rr = halfW * 0.62f
        val off = halfW - rr
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = ContextCompat.getColor(ctx, R.color.cobalt); c.drawCircle(cx - off, cy, rr, p)
        p.color = ContextCompat.getColor(ctx, R.color.pink); c.drawCircle(cx + off, cy, rr, p)
        val a = Path().apply { addCircle(cx - off, cy, rr, Path.Direction.CW) }
        val b = Path().apply { addCircle(cx + off, cy, rr, Path.Direction.CW) }
        a.op(b, Path.Op.INTERSECT)
        p.color = 0xFFFFFFFF.toInt(); c.drawPath(a, p)
    }
}
