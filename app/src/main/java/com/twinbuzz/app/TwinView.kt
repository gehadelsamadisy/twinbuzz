package com.twinbuzz.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat

/**
 * The hero: this phone (cobalt disc) and the twin (pink disc, or a dashed slot before pairing).
 * Where they overlap, the white lens. [flash] makes the lens pulse when a buzz passes.
 */
class TwinView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    var paired: Boolean = false
        set(v) { field = v; invalidate() }

    private val cobalt = ContextCompat.getColor(ctx, R.color.cobalt)
    private val pink = ContextCompat.getColor(ctx, R.color.pink)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = pink
    }
    private val qPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = pink
        textAlign = Paint.Align.CENTER
        typeface = ResourcesCompat.getFont(ctx, R.font.unbounded)
    }
    private val lens = Path()
    private val tmp = Path()
    private var glow = 0f
    private var animator: ValueAnimator? = null

    fun flash() {
        if (!paired) return
        animator?.cancel()
        animator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 900
            interpolator = DecelerateInterpolator()
            addUpdateListener { glow = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()
        val r = h * 0.36f
        val gap = r * 0.98f            // distance between centres
        val cy = h / 2f
        val lx = w / 2f - gap / 2f
        val rx = w / 2f + gap / 2f

        fill.color = cobalt
        c.drawCircle(lx, cy, r, fill)

        if (paired) {
            fill.color = pink
            c.drawCircle(rx, cy, r, fill)
            lens.reset(); lens.addCircle(lx, cy, r, Path.Direction.CW)
            tmp.reset(); tmp.addCircle(rx, cy, r, Path.Direction.CW)
            lens.op(tmp, Path.Op.INTERSECT)
            if (glow > 0f) {
                // soft halo around the lens while a buzz passes
                fill.color = 0xFFFFFFFF.toInt()
                fill.alpha = (90 * glow).toInt()
                c.save()
                val s = 1f + 0.18f * glow
                c.scale(s, s, w / 2f, cy)
                c.drawPath(lens, fill)
                c.restore()
            }
            fill.color = 0xFFFFFFFF.toInt()
            fill.alpha = 255
            c.drawPath(lens, fill)
        } else {
            val d = resources.displayMetrics.density
            dash.strokeWidth = 2.5f * d
            dash.pathEffect = DashPathEffect(floatArrayOf(6f * d, 7f * d), 0f)
            c.drawCircle(rx, cy, r, dash)
            qPaint.textSize = r * 0.55f
            c.drawText("?", rx + r * 0.42f, cy + qPaint.textSize * 0.36f, qPaint)
        }
    }
}
