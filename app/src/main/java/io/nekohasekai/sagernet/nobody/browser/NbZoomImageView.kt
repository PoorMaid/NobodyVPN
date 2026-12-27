package io.nekohasekai.sagernet.nobody.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView

class NbZoomImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AppCompatImageView(context, attrs) {

    private val matrix = Matrix()
    private var zoom = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val next = (zoom * detector.scaleFactor).coerceIn(1f, 8f)
            if (next == zoom) return true
            val ratio = next / zoom
            zoom = next
            val cx = detector.focusX - width / 2f
            val cy = detector.focusY - height / 2f
            offsetX = (offsetX - cx) * ratio + cx
            offsetY = (offsetY - cy) * ratio + cy
            applyTransform()
            return true
        }
    })

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (zoom > 1.2f) {
                zoom = 1f
                offsetX = 0f
                offsetY = 0f
            } else {
                zoom = 2.6f
                offsetX = (width / 2f - e.x) * (zoom - 1f)
                offsetY = (height / 2f - e.y) * (zoom - 1f)
            }
            applyTransform()
            return true
        }
    })

    init {
        scaleType = ScaleType.MATRIX
    }

    fun showImage(bm: android.graphics.Bitmap?) {
        setImageBitmap(bm)
        zoom = 1f
        offsetX = 0f
        offsetY = 0f
        post { applyTransform() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyTransform()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && zoom > 1.02f) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    offsetX += dx
                    offsetY += dy
                    if (kotlin.math.abs(dx) > 3f || kotlin.math.abs(dy) > 3f) dragging = true
                    lastX = event.x
                    lastY = event.y
                    clampOffsets()
                    applyTransform()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) performClick()
                dragging = false
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun clampOffsets() {
        val drawable = drawable ?: return
        val dw = drawable.intrinsicWidth.toFloat()
        val dh = drawable.intrinsicHeight.toFloat()
        if (dw <= 0f || dh <= 0f) return
        val fit = minOf(width / dw, height / dh)
        val scale = fit * zoom
        val maxX = ((dw * scale - width) / 2f).coerceAtLeast(0f)
        val maxY = ((dh * scale - height) / 2f).coerceAtLeast(0f)
        offsetX = offsetX.coerceIn(-maxX, maxX)
        offsetY = offsetY.coerceIn(-maxY, maxY)
    }

    private fun applyTransform() {
        val drawable = drawable ?: return
        val dw = drawable.intrinsicWidth.toFloat()
        val dh = drawable.intrinsicHeight.toFloat()
        if (dw <= 0f || dh <= 0f || width == 0 || height == 0) return
        clampOffsets()
        val fit = minOf(width / dw, height / dh)
        val scale = fit * zoom
        matrix.setScale(scale, scale)
        matrix.postTranslate((width - dw * scale) / 2f + offsetX, (height - dh * scale) / 2f + offsetY)
        imageMatrix = matrix
    }
}