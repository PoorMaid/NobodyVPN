package io.nekohasekai.sagernet.nobody.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.core.NbFmt
import io.nekohasekai.sagernet.nobody.core.NbStorageTrend

class NbTrendChart @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var points: List<NbStorageTrend.Point> = ArrayList()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(2f); strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1f) }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(10.5f) }

    fun submit(list: List<NbStorageTrend.Point>) {
        points = list
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(width, dp(132f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val accent = NbPalette.accent(context)
        val weak = NbPalette.textSecondary(context)
        val left = dp(4f)
        val right = width - dp(4f)
        val top = dp(10f)
        val bottom = height - dp(22f)
        line.color = accent
        grid.color = if (NbPalette.isDark(context)) 0x22FFFFFF else 0x15000000
        label.color = weak

        for (index in 1..3) {
            val y = top + (bottom - top) * index / 4f
            canvas.drawLine(left, y, right, y, grid)
        }

        if (points.size < 2) {
            canvas.drawText("数据不足，再记录一次后显示趋势", left, (top + bottom) / 2f, label)
            return
        }

        val values = points.map { it.used }
        var min = values.minOrNull() ?: 0L
        var max = values.maxOrNull() ?: 0L
        if (max - min < 32L * 1024 * 1024) {
            val center = (max + min) / 2
            min = center - 16L * 1024 * 1024
            max = center + 16L * 1024 * 1024
        }
        val span = (max - min).toFloat().coerceAtLeast(1f)
        val step = (right - left) / (points.size - 1).toFloat()

        val path = Path()
        for ((index, point) in points.withIndex()) {
            val x = left + step * index
            val y = bottom - (point.used - min) / span * (bottom - top)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        val area = Path(path)
        area.lineTo(right, bottom)
        area.lineTo(left, bottom)
        area.close()
        fill.shader = LinearGradient(
            0f,
            top,
            0f,
            bottom,
            (accent and 0x00FFFFFF) or 0x55000000,
            accent and 0x00FFFFFF,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(area, fill)
        canvas.drawPath(path, line)

        val first = points.first()
        val last = points.last()
        dot.color = accent
        canvas.drawCircle(right, bottom - (last.used - min) / span * (bottom - top), dp(3f), dot)
        canvas.drawText(NbFmt.size(last.used), left, height - dp(6f), label)
        val tail = NbStorageTrend.stamp(last.at)
        val tailWidth = label.measureText(tail)
        canvas.drawText(tail, right - tailWidth, height - dp(6f), label)
        canvas.drawText(NbFmt.size(first.used), left, top + dp(9f), label)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
