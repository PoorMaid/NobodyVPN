package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PointF
import android.graphics.drawable.BitmapDrawable
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView

class NbZoomView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AppCompatImageView(context, attrs) {

    var onSwipe: ((Int) -> Unit)? = null

    private val matrix = Matrix()
    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            dragging = false
            return true
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val factor = detector.scaleFactor
            scale *= factor
            scale = scale.coerceIn(MIN_SCALE, MAX_SCALE)
            matrix.postScale(factor, factor, detector.focusX, detector.focusY)
            imageMatrix = matrix
            return true
        }
    })

    private val gesture = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(event: MotionEvent): Boolean {
            dragging = false
            lastX = event.x
            lastY = event.y
            return true
        }

        override fun onScroll(event: MotionEvent?, current: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (scaleDetector.isInProgress) return false
            if (scale > 1.02f) {
                matrix.postTranslate(-distanceX, -distanceY)
                imageMatrix = matrix
            }
            lastX = current.x
            lastY = current.y
            return true
        }

        override fun onFling(start: MotionEvent?, end: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (scale > 1.02f) return false
            if (kotlin.math.abs(velocityX) > 1400f && kotlin.math.abs(velocityX) > kotlin.math.abs(velocityY) * 1.6f) {
                onSwipe?.invoke(if (velocityX > 0) -1 else 1)
                return true
            }
            return false
        }

        override fun onDoubleTap(event: MotionEvent): Boolean {
            if (scale > 1.6f) {
                reset()
            } else {
                scale = 2.4f
                matrix.postScale(2.4f, 2.4f, event.x, event.y)
                imageMatrix = matrix
            }
            return true
        }
    })

    private var scale = 1f
    private var dragging = false
    private var lastX = 0f
    private var lastY = 0f
    private val lastPoint = PointF()

    init {
        scaleType = ScaleType.FIT_CENTER
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gesture.onTouchEvent(event)
        if (event.pointerCount == 1) {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (!scaleDetector.isInProgress && scale <= 1.02f) {
                        val dx = event.x - lastX
                        val dy = event.y - lastY
                        if (scale <= 1.02f && kotlin.math.abs(dx) > 0) {
                            matrix.postTranslate(dx * 0.35f, dy * 0.35f)
                            imageMatrix = matrix
                        }
                        lastX = event.x
                        lastY = event.y
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!scaleDetector.isInProgress && scale <= 1.02f) reset()
                }
            }
        }
        return true
    }

    fun setBitmap(bitmap: Bitmap?) {
        setImageBitmap(bitmap)
        reset()
    }

    fun reset() {
        scale = 1f
        matrix.reset()
        val drawable = drawable as? BitmapDrawable
        val bitmap = drawable?.bitmap
        if (bitmap != null && width > 0 && height > 0) {
            val scaleX = width.toFloat() / bitmap.width
            val scaleY = height.toFloat() / bitmap.height
            val fit = kotlin.math.min(scaleX, scaleY)
            matrix.setScale(fit, fit)
            matrix.postTranslate((width - bitmap.width * fit) / 2f, (height - bitmap.height * fit) / 2f)
            imageMatrix = matrix
        }
        imageMatrix = matrix
    }

    companion object {
        private const val MIN_SCALE = 0.8f
        private const val MAX_SCALE = 6f
    }
}
