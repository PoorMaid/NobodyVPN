package io.nekohasekai.sagernet.nobody

import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import io.nekohasekai.sagernet.nobody.browser.BrowserStore

interface NbGestureHost {

    fun gestureAction(id: String): Boolean

    fun gestureContext(): android.content.Context
}

object NbGestureActions {

    const val NONE = "none"
    const val BACK = "back"
    const val FORWARD = "forward"
    const val NEW_TAB = "new_tab"
    const val CLOSE_TAB = "close_tab"
    const val RELOAD = "reload"
    const val MENU = "menu"
    const val QUICK = "quick"
    const val WORKBENCH = "workbench"
    const val TABS = "tabs"
    const val SCROLL_TOP = "scroll_top"
    const val SCROLL_BOTTOM = "scroll_bottom"
    const val RECENT = "recent"

    data class Action(val id: String, val label: String)

    val all: List<Action> = listOf(
        Action(NONE, "不执行"),
        Action(BACK, "返回上一页"),
        Action(FORWARD, "前进下一页"),
        Action(NEW_TAB, "新建标签"),
        Action(CLOSE_TAB, "关闭当前标签"),
        Action(RELOAD, "刷新页面"),
        Action(MENU, "打开菜单"),
        Action(QUICK, "打开快捷板"),
        Action(WORKBENCH, "打开工作台"),
        Action(TABS, "打开标签页列表"),
        Action(RECENT, "恢复关闭的标签"),
        Action(SCROLL_TOP, "回到顶部"),
        Action(SCROLL_BOTTOM, "跳到页尾"),
    )

    fun label(id: String): String = all.firstOrNull { it.id == id }?.label ?: "不执行"
}

class NbGestureEngine(private val host: NbGestureHost) {

    private val handler = io.nekohasekai.sagernet.nobody.NbUi.handler()

    private var mode = 0
    private var tracking = false
    private var fired = false
    private var startX = 0f
    private var startY = 0f
    private var twoStartY = 0f
    private var twoTrack = false
    private var longRun: Runnable? = null

    fun onTouch(ev: MotionEvent): Boolean {
        if (!BrowserStore.gestureEnabled) return false
        val density = host.gestureContext().resources.displayMetrics.density
        val width = host.gestureContext().resources.displayMetrics.widthPixels
        val leftEdge = BrowserStore.gestureLeftWidth * density
        val rightEdge = BrowserStore.gestureRightWidth * density
        val step = 56f * density
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracking = true
                fired = false
                twoTrack = false
                startX = ev.x
                startY = ev.y
                mode = when {
                    leftEdge > 0 && ev.x <= leftEdge -> 1
                    rightEdge > 0 && ev.x >= width - rightEdge -> 2
                    else -> 0
                }
                if (mode == 0) {
                    val long = BrowserStore.gestureLongAction
                    if (long != NbGestureActions.NONE) {
                        longRun = Runnable {
                            if (tracking && !fired) {
                                fired = true
                                host.gestureAction(long)
                            }
                        }
                        handler.postDelayed(longRun!!, 480)
                    }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (ev.pointerCount >= 2) {
                    twoTrack = true
                    twoStartY = ev.getY(1)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (twoTrack) {
                    val dy = ev.getY(1) - twoStartY
                    if (dy > step * 1.4f && kotlin.math.abs(ev.getX(0) - startX) < step) {
                        twoTrack = false
                        tracking = false
                        cancelLong()
                        return fire(BrowserStore.gestureTwoAction)
                    }
                    return false
                }
                if (!tracking || fired) return false
                if (kotlin.math.abs(ev.y - startY) > step) cancelLong()
                when (mode) {
                    1 -> {
                        val dx = ev.x - startX
                        if (dx > step && kotlin.math.abs(ev.y - startY) < step) {
                            return fire(BrowserStore.gestureLeftAction)
                        }
                    }
                    2 -> {
                        val dx = startX - ev.x
                        if (dx > step && kotlin.math.abs(ev.y - startY) < step) {
                            return fire(BrowserStore.gestureRightAction)
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                cancelLong()
                tracking = false
                twoTrack = false
            }
        }
        return false
    }

    private fun fire(action: String): Boolean {
        fired = true
        tracking = false
        cancelLong()
        if (action == NbGestureActions.NONE) return false
        return host.gestureAction(action)
    }

    private fun cancelLong() {
        longRun?.let { handler.removeCallbacks(it) }
        longRun = null
    }

    fun release() {
        cancelLong()
        tracking = false
        twoTrack = false
    }
}