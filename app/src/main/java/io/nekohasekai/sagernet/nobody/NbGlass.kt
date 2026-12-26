package io.nekohasekai.sagernet.nobody

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.ShapeDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.widget.FrameLayout
import io.nekohasekai.sagernet.R

object NbGlass {

    fun colorOf(context: Context, attr: Int, fallback: Int): Int {
        val value = TypedValue()
        if (!context.theme.resolveAttribute(attr, value, true)) return fallback
        if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return value.data
        }
        if (value.resourceId != 0) {
            return runCatching { androidx.core.content.ContextCompat.getColor(context, value.resourceId) }.getOrDefault(fallback)
        }
        return fallback
    }

    fun fill(context: Context): Int = colorOf(context, R.attr.nobodyGlass, 0x1AFFFFFF)

    fun stroke(context: Context): Int = colorOf(context, R.attr.nobodyGlassStroke, 0x2EFFFFFF)

    fun background(context: Context): Int = colorOf(context, android.R.attr.colorBackground, 0xFF111318.toInt())

    fun isLight(context: Context): Boolean {
        val mode = runCatching { io.nekohasekai.sagernet.database.DataStore.nightTheme }.getOrDefault(0)
        if (mode == 2) return true
        if (mode == 1) return false
        val cardLight = luminance(fill(context)) > 0.55f
        val textLight = luminance(NbPalette.textPrimary(context)) > 0.5f
        if (textLight && cardLight) return true
        return !textLight
    }

    fun luminance(color: Int): Float {
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    fun blend(base: Int, over: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val ar = (base shr 16) and 0xFF
        val ag = (base shr 8) and 0xFF
        val ab = base and 0xFF
        val br = (over shr 16) and 0xFF
        val bg = (over shr 8) and 0xFF
        val bb = over and 0xFF
        val r = (ar + (br - ar) * t).toInt()
        val g = (ag + (bg - ag) * t).toInt()
        val b = (ab + (bb - ab) * t).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun apply(root: View) {
        val context = root.context
        val light = isLight(context)
        val base = if (light) 0xFFF4F7FC.toInt() else NbPalette.darkBase(context)
        val accent = NbPalette.accent(context) and 0x00FFFFFF
        val top = blend(base, accent, if (light) 0.07f else 0.16f)
        val bottom = blend(base, if (light) 0xFF000000.toInt() else 0xFFFFFFFF.toInt(), if (light) 0.05f else 0.04f)
        val gradient = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom))
        val glow = ShapeDrawable().apply {
            shaderFactory = object : ShapeDrawable.ShaderFactory() {
                override fun resize(width: Int, height: Int): Shader = RadialGradient(
                    width * 0.5f,
                    height * 0.04f,
                    (width * 0.95f).coerceAtLeast(1f),
                    intArrayOf(accent or ((if (light) 0x1E else 0x33) shl 24), 0x00000000),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
        }
        root.background = LayerDrawable(arrayOf<android.graphics.drawable.Drawable>(gradient, glow))
    }
}

class NbGlassCard @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    var accentEdge: Boolean = false
    var cornerDp: Float = 20f
    var solid: Boolean = false

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val clip = Path()

    init {
        if (attrs != null) {
            val array = context.obtainStyledAttributes(attrs, R.styleable.NbGlassCard)
            accentEdge = array.getBoolean(R.styleable.NbGlassCard_accentEdge, accentEdge)
            cornerDp = array.getFloat(R.styleable.NbGlassCard_cornerDp, cornerDp)
            solid = array.getBoolean(R.styleable.NbGlassCard_solid, solid)
            array.recycle()
        }
        setWillNotDraw(false)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        val fill = NbGlass.fill(context)
        val stroke = NbGlass.stroke(context)
        val accent = NbPalette.accent(context)
        val light = NbGlass.isLight(context)
        val radius = dp(cornerDp)
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        clip.reset()
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW)

        val base = if (solid) {
            NbGlass.blend(fill, if (light) 0xFFFFFFFF.toInt() else 0xFF20242B.toInt(), 0.55f)
        } else {
            fill
        }
        val topColor = NbGlass.blend(base, 0xFFFFFFFF.toInt(), if (light) 0.28f else 0.12f)
        fillPaint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), topColor, base, Shader.TileMode.CLAMP)
        canvas.drawPath(clip, fillPaint)
        fillPaint.shader = null

        glowPaint.shader = RadialGradient(
            width * 0.92f,
            -dp(10f),
            (width * 0.65f).coerceAtLeast(dp(90f)),
            intArrayOf((accent and 0x00FFFFFF) or ((if (accentEdge) 0x3A else 0x18) shl 24), 0x00000000),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(clip, glowPaint)
        glowPaint.shader = null

        canvas.save()
        canvas.clipPath(clip)
        linePaint.color = 0x00FFFFFF or ((if (light) 0x66 else 0x1C) shl 24)
        canvas.drawRect(0f, 0f, width.toFloat(), dp(1f), linePaint)
        canvas.restore()

        strokePaint.strokeWidth = dp(1f)
        strokePaint.color = if (accentEdge) (accent and 0x00FFFFFF) or (0x55 shl 24) else stroke
        canvas.drawRoundRect(rect, radius, radius, strokePaint)

        super.onDraw(canvas)
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        super.onSizeChanged(w, h, oldW, oldH)
        invalidate()
    }
}