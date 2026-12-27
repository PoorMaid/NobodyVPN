package io.nekohasekai.sagernet.nobody.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator
import io.nekohasekai.sagernet.nobody.NbPalette

class NbAuroraDrawable(private val context: Context) : Drawable() {

    private class Spot(val nx: Float, val ny: Float, val radius: Float, val speed: Float, val drift: Float, val alpha: Int)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val dots = ArrayList<FloatArray>()

    private val spots = arrayOf(
        Spot(0.18f, 0.14f, 0.62f, 0.030f, 0.10f, 0x30),
        Spot(0.82f, 0.26f, 0.55f, 0.022f, 0.14f, 0x26),
        Spot(0.42f, 0.78f, 0.68f, 0.018f, 0.12f, 0x22),
        Spot(0.70f, 0.60f, 0.42f, 0.026f, 0.08f, 0x1C),
    )

    private var phase = 0f

    private var animator: ValueAnimator? = null

    init {
        val random = java.util.Random(7L)
        for (i in 0 until 54) {
            dots.add(
                floatArrayOf(
                    random.nextFloat(),
                    random.nextFloat(),
                    0.6f + random.nextFloat() * 1.8f,
                    0.010f + random.nextFloat() * 0.028f,
                    0.06f + random.nextFloat() * 0.10f,
                )
            )
        }
    }

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.width() <= 0 || bounds.height() <= 0) return
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val base = NbPalette.pageBackground(context)
        canvas.drawColor(base)
        val accent = NbPalette.accent(context)
        val soft = NbPalette.accentSoft(context)
        val radius = kotlin.math.max(w, h) * 0.9f
        for ((index, spot) in spots.withIndex()) {
            val t = (phase * spot.speed + index * 0.27f) % 1f
            val cx = w * (spot.nx + kotlin.math.sin((t + index) * 6.283f) * spot.drift * 0.5f)
            val cy = h * (spot.ny + kotlin.math.cos((t + index) * 6.283f) * spot.drift)
            val color = if (index % 2 == 0) accent else soft
            paint.shader = RadialGradient(
                cx,
                cy,
                radius * spot.radius,
                intArrayOf((color and 0x00FFFFFF) or (spot.alpha shl 24), (color and 0x00FFFFFF) or (0x04 shl 24), 0x00000000),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, radius * spot.radius, paint)
        }
        paint.shader = null
        val dotColor = if (NbPalette.isLight(context)) 0x12000000 else 0x14FFFFFF
        paint.color = dotColor
        for (dot in dots) {
            val t = (phase * dot[3] + dot[0]) % 1f
            val x = ((dot[0] + t * dot[4]) % 1f) * w
            val y = ((dot[1] + t * dot[4] * 0.7f) % 1f) * h
            canvas.drawCircle(x, y, dot[2] * context.resources.displayMetrics.density, paint)
        }
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        if (visible) start() else stop()
        return super.setVisible(visible, restart)
    }

    private fun start() {
        if (animator != null) return
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = 26000L
        anim.repeatCount = ValueAnimator.INFINITE
        anim.interpolator = LinearInterpolator()
        anim.addUpdateListener {
            phase = it.animatedValue as Float
            invalidateSelf()
        }
        anim.start()
        animator = anim
    }

    private fun stop() {
        animator?.cancel()
        animator = null
    }
}