package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

class NbPullRefresh @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : SwipeRefreshLayout(context, attrs) {

    var topZonePx: Int = 0

    private var blocked = false
    private var startY = 0f

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!isEnabled) {
            blocked = false
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startY = ev.y
                blocked = topZonePx > 0 && ev.y > topZonePx
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                blocked = false
            }
        }
        if (blocked) return false
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!isEnabled) {
            blocked = false
            return false
        }
        if (blocked) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> blocked = false
                else -> return false
            }
        }
        return super.onTouchEvent(ev)
    }

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (blocked) return
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    fun startOffset(): Float = startY
}
