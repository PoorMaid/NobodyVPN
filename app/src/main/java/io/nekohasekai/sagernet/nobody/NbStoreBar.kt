package io.nekohasekai.sagernet.nobody

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

class NbStoreBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : View(context, attrs, defStyle) {

    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private var ratio = 0f
    private var hasFill = false

    init {
        track.color = 0x22888888
        fill.color = 0xFF00897B.toInt()
    }

    fun setRatio(value: Float, fillColor: Int, trackColor: Int) {
        ratio = value.coerceIn(0f, 1f)
        hasFill = ratio > 0f
        fill.color = fillColor
        track.color = trackColor
        invalidate()
    }

    fun clear() {
        ratio = 0f
        hasFill = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val radius = h / 2f
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, track)
        if (!hasFill) return
        val fillWidth = (w * ratio).coerceAtLeast(h).coerceAtMost(w)
        canvas.drawRoundRect(0f, 0f, fillWidth, h, radius, radius, fill)
    }
}
