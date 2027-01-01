package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Intent
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbGestureActions
import io.nekohasekai.sagernet.nobody.NbPalette

class BrowserGestureActivity : BrowserPageActivity() {

    override val pageTitle: String = "手势设置"

    override fun onPageCreate() {
        switchRow(
            "启用手势",
            "关闭后所有手势都不触发，只保留页面自身操作",
            BrowserStore.gestureEnabled,
        ) { value ->
            BrowserStore.gestureEnabled = value
            render()
        }
        section("边缘滑动", "从屏幕左右边缘向中间滑动，触发一次动作；热区越宽越容易误触，建议 12–20dp")
        row("左边缘热区", widthText(BrowserStore.gestureLeftWidth)) { pickWidth(true) }
        row("左边缘动作", NbGestureActions.label(BrowserStore.gestureLeftAction)) {
            pickAction("左边缘滑动") { id -> BrowserStore.gestureLeftAction = id; render() }
        }
        row("右边缘热区", widthText(BrowserStore.gestureRightWidth)) { pickWidth(false) }
        row("右边缘动作", NbGestureActions.label(BrowserStore.gestureRightAction)) {
            pickAction("右边缘滑动") { id -> BrowserStore.gestureRightAction = id; render() }
        }
        section("双指与长按", "双指在页面上下拉，或长按页面空白处，触发一次动作")
        row("双指下拉", NbGestureActions.label(BrowserStore.gestureTwoAction)) {
            pickAction("双指下拉") { id -> BrowserStore.gestureTwoAction = id; render() }
        }
        row("长按页面", NbGestureActions.label(BrowserStore.gestureLongAction)) {
            pickAction("长按页面") { id -> BrowserStore.gestureLongAction = id; render() }
        }
        section("冲突提示", "手机上从屏幕边缘滑动常被系统返回手势占用。若左边缘时好时坏，可把热区调窄，或改用右边缘、双指与长按。")
        hint("手势只在网页区域内生效；对输入框长按选择文字时不会触发长按动作。")
        button("全部恢复默认") {
            BrowserStore.gestureEnabled = true
            BrowserStore.gestureLeftWidth = 16
            BrowserStore.gestureRightWidth = 0
            BrowserStore.gestureLeftAction = NbGestureActions.BACK
            BrowserStore.gestureRightAction = NbGestureActions.FORWARD
            BrowserStore.gestureTwoAction = NbGestureActions.NONE
            BrowserStore.gestureLongAction = NbGestureActions.NONE
            toast("已恢复默认手势")
            render()
        }
    }

    private fun render() {
        pageBody.removeAllViews()
        onPageCreate()
    }

    private fun widthText(dp: Int): String = if (dp <= 0) "关闭" else dp.toString() + " dp"

    private fun pickWidth(left: Boolean) {
        val current = if (left) BrowserStore.gestureLeftWidth else BrowserStore.gestureRightWidth
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(24), dp(16), dp(24), dp(4))
        val label = TextView(this)
        label.text = widthText(current)
        label.gravity = Gravity.CENTER
        label.textSize = 14f
        label.setTextColor(NbPalette.textPrimary(this))
        box.addView(label)
        val seek = SeekBar(this)
        seek.max = 64
        seek.progress = current
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                label.text = widthText(progress)
            }

            override fun onStartTrackingTouch(bar: SeekBar?) = Unit

            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        box.addView(seek)
        MaterialAlertDialogBuilder(this)
            .setTitle(if (left) "左边缘热区宽度" else "右边缘热区宽度")
            .setView(box)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (left) BrowserStore.gestureLeftWidth = seek.progress else BrowserStore.gestureRightWidth = seek.progress
                render()
            }
            .show()
    }

    private fun pickAction(title: String, onPick: (String) -> Unit) {
        val actions = NbGestureActions.all
        val labels = actions.map { it.label }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setItems(labels) { dialog, which ->
                onPick(actions[which].id)
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        fun open(context: android.content.Context) {
            val intent = Intent(context, BrowserGestureActivity::class.java)
            if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }

        fun summary(): String {
            val left = if (BrowserStore.gestureLeftWidth <= 0) "左关"
            else "左 " + BrowserStore.gestureLeftWidth + "dp " + NbGestureActions.label(BrowserStore.gestureLeftAction)
            val right = if (BrowserStore.gestureRightWidth <= 0) "右关"
            else "右 " + BrowserStore.gestureRightWidth + "dp " + NbGestureActions.label(BrowserStore.gestureRightAction)
            return left + " · " + right
        }
    }
}