package io.nekohasekai.sagernet.nobody

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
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
import android.view.View
import android.widget.FrameLayout
import kotlin.math.max

object NbGlass {

    fun apply(root: View) {
        val context = root.context
        val night = NbPalette.isNight(context)
        val accent = NbPalette.accent(context)
        val edge = accent and 0x00FFFFFF
        val base = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                if (night) 0xFF0A0C10.toInt() else 0xFFF1F5FA.toInt(),
                if (night) 0xFF161A21.toInt() else 0xFFDDE5F0.toInt(),
            ),
        )
        val glow = ShapeDrawable().apply {
            shaderFactory = object : ShapeDrawable.ShaderFactory() {
                override fun resize(width: Int, height: Int): Shader = RadialGradient(
                    width * 0.5f,
                    height * 0.06f,
                    max(width * 0.95f, 1f),
                    intArrayOf(edge or (0x38 shl 24), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
        }
        root.background = LayerDrawable(arrayOf<android.graphics.drawable.Drawable>(base, glow))
    }
}

class NbGlassCard @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    var accentEdge: Boolean = false
    var glassAlpha: Int = 0x1C
    var cornerDp: Float = 20f

    init {
        if (attrs != null) {
            val array = context.obtainStyledAttributes(attrs, io.nekohasekai.sagernet.R.styleable.NbGlassCard)
            accentEdge = array.getBoolean(io.nekohasekai.sagernet.R.styleable.NbGlassCard_accentEdge, accentEdge)
            cornerDp = array.getFloat(io.nekohasekai.sagernet.R.styleable.NbGlassCard_cornerDp, cornerDp)
            glassAlpha = array.getInt(io.nekohasekai.sagernet.R.styleable.NbGlassCard_glassAlpha, glassAlpha)
            array.recycle()
        }
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val clip = Path()

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        val night = NbPalette.isNight(context)
        val accent = NbPalette.accent(context)
        val edge = accent and 0x00FFFFFF
        val radius = dp(cornerDp)
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        clip.reset()
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW)

        if (glassAlpha > 0) {
            fillPaint.shader = LinearGradient(
                0f, 0f, width * 0.35f, height.toFloat(),
                intArrayOf(
                    (Color.WHITE and 0x00FFFFFF) or ((if (night) glassAlpha else glassAlpha + 0x1E) shl 24),
                    (Color.BLACK and 0x00FFFFFF) or ((if (night) glassAlpha / 2 else glassAlpha / 3) shl 24),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(clip, fillPaint)
            fillPaint.shader = null
        }

        glowPaint.shader = RadialGradient(
            width * 0.95f,
            -dp(6f),
            max(width * 0.72f, dp(110f)),
            intArrayOf(edge or ((if (accentEdge) 0x3D else 0x1A) shl 24), Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(clip, glowPaint)
        glowPaint.shader = null

        canvas.save()
        canvas.clipPath(clip)
        linePaint.shader = LinearGradient(
            0f, 0f, 0f, dp(2f),
            intArrayOf(Color.WHITE, Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP,
        )
        linePaint.alpha = if (night) 0x18 else 0x50
        canvas.drawRect(0f, 0f, width.toFloat(), dp(1.2f), linePaint)
        linePaint.shader = null
        canvas.restore()

        strokePaint.strokeWidth = dp(1f)
        strokePaint.color = if (accentEdge) {
            edge or (0x4D shl 24)
        } else if (night) {
            (Color.WHITE and 0x00FFFFFF) or (0x1A shl 24)
        } else {
            (Color.WHITE and 0x00FFFFFF) or (0x8C shl 24)
        }
        canvas.drawRoundRect(rect, radius, radius, strokePaint)

        super.onDraw(canvas)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        invalidate()
    }
}

class NbFitLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    var minScale: Float = 0.7f
    private var contentHeight = 0
    private var fitScale = 1f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val available = MeasureSpec.getSize(heightMeasureSpec)
        val child = if (childCount > 0) getChildAt(0) else null
        if (child == null || available <= 0) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        child.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        contentHeight = child.measuredHeight
        fitScale = if (contentHeight > available) {
            max(minScale, available.toFloat() / contentHeight)
        } else {
            1f
        }
        val layoutWidth = (width / fitScale).toInt()
        child.measure(
            MeasureSpec.makeMeasureSpec(layoutWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        contentHeight = max(contentHeight, child.measuredHeight)
        child.measure(
            MeasureSpec.makeMeasureSpec(layoutWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(contentHeight, MeasureSpec.EXACTLY),
        )
        setMeasuredDimension(width, available)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val child = if (childCount > 0) getChildAt(0) else null
        if (child == null) return
        val width = right - left
        val layoutWidth = (width / fitScale).toInt()
        child.layout(0, 0, layoutWidth, contentHeight)
        child.pivotX = layoutWidth / 2f
        child.pivotY = if (fitScale < 1f) 0f else contentHeight / 2f
        child.scaleX = fitScale
        child.scaleY = fitScale
    }
}