package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbPalette

class BrowserA11yActivity : BrowserPageActivity() {

    override val pageTitle: String = "无障碍"

    private lateinit var scaleLabel: TextView
    private lateinit var previewTitle: TextView
    private lateinit var previewBody: TextView
    private lateinit var previewImage: ImageView

    override fun onPageCreate() {
        buildScaleCard()
        buildPreview()
        buildToggles()
        hint("说明：蓝牙键盘光标浏览、字幕、触控板双指导航依赖外接设备与系统能力，本机未接入设备时不提供入口。需要网页控制台时，到页面菜单打开「控制台日志」。")
    }

    private fun buildScaleCard() {
        val card = card()
        val title = TextView(this)
        title.text = "默认缩放设置"
        title.textSize = 15f
        title.setTextColor(NbPalette.textPrimary(this))
        card.addView(title)
        val sub = TextView(this)
        sub.text = "在你访问的所有网站上放大或缩小文字，会和页面缩放相乘"
        sub.textSize = 11.5f
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(4), 0, dp(8))
        card.addView(sub)
        scaleLabel = TextView(this)
        scaleLabel.text = BrowserStore.a11yFontScale.toString() + "%"
        scaleLabel.gravity = Gravity.CENTER
        scaleLabel.textSize = 14f
        scaleLabel.setTextColor(NbPalette.textPrimary(this))
        card.addView(scaleLabel)
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER_VERTICAL
        val minus = TextView(this)
        minus.text = "−"
        minus.textSize = 22f
        minus.setTextColor(NbPalette.textPrimary(this))
        minus.setPadding(dp(8), 0, dp(8), 0)
        minus.setOnClickListener {
            BrowserStore.a11yFontScale = BrowserStore.a11yFontScale - 5
            refreshScale()
        }
        row.addView(minus)
        val seek = SeekBar(this)
        seek.max = 130
        seek.progress = (BrowserStore.a11yFontScale - 70).coerceIn(0, 130)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                BrowserStore.a11yFontScale = 70 + progress
                refreshScale()
            }

            override fun onStartTrackingTouch(bar: SeekBar?) = Unit

            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        row.addView(seek, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val plus = TextView(this)
        plus.text = "+"
        plus.textSize = 22f
        plus.setTextColor(NbPalette.textPrimary(this))
        plus.setPadding(dp(8), 0, dp(8), 0)
        plus.setOnClickListener {
            BrowserStore.a11yFontScale = BrowserStore.a11yFontScale + 5
            refreshScale()
        }
        row.addView(plus)
        card.addView(row)
        val reset = TextView(this)
        reset.text = "恢复 100%"
        reset.textSize = 12f
        reset.gravity = Gravity.CENTER
        reset.setTextColor(NbPalette.accent(this))
        reset.setPadding(0, dp(10), 0, 0)
        reset.setOnClickListener {
            BrowserStore.a11yFontScale = 100
            seek.progress = 30
            refreshScale()
        }
        card.addView(reset)
    }

    private fun refreshScale() {
        scaleLabel.text = BrowserStore.a11yFontScale.toString() + "%"
        val factor = BrowserStore.a11yFontScale / 100f
        previewTitle.textSize = 15f * factor
        previewBody.textSize = 11.5f * factor
        val size = dp((28 * factor).toInt())
        previewImage.layoutParams = previewImage.layoutParams.apply { width = size; height = size }
        previewImage.requestLayout()
    }

    private fun buildPreview() {
        val card = card()
        val label = TextView(this)
        label.text = "预览"
        label.textSize = 12f
        label.setTextColor(NbPalette.textSecondary(this))
        card.addView(label)
        previewImage = ImageView(this)
        previewImage.setImageResource(R.drawable.ic_nobody_browser_logo)
        card.addView(previewImage, LinearLayout.LayoutParams(dp(28), dp(28)).apply { topMargin = dp(8) })
        previewTitle = TextView(this)
        previewTitle.text = "NobodyVPN 浏览器"
        previewTitle.setTextColor(NbPalette.textPrimary(this))
        previewTitle.setPadding(0, dp(8), 0, 0)
        card.addView(previewTitle)
        previewBody = TextView(this)
        previewBody.text = "这是缩放预览文字。调整上面的滑块可以实时看到文字大小的变化，所有网站都会按这个比例显示。"
        previewBody.setTextColor(NbPalette.textSecondary(this))
        previewBody.setPadding(0, dp(6), 0, 0)
        card.addView(previewBody)
        refreshScale()
    }

    private fun buildToggles() {
        switchRow("在主菜单中显示缩放选项", "更轻松地自定义不同网站的缩放级别", BrowserStore.showZoomInMenu) {
            BrowserStore.showZoomInMenu = it
        }
        switchRow("强制启用缩放功能", "覆盖网站的限制，防止页面禁止放大", BrowserStore.forceZoom) {
            BrowserStore.forceZoom = it
        }
        switchRow("使用简化版视图查看网页", "文章可读时提示进入阅读模式", BrowserStore.readerHint) {
            BrowserStore.readerHint = it
        }
        switchRow("高对比度", "提升网页文字与背景的对比度", BrowserStore.a11yHighContrast) {
            BrowserStore.a11yHighContrast = it
        }
        switchRow("粗体文字", "网页文字加粗显示", BrowserStore.a11yBoldText) {
            BrowserStore.a11yBoldText = it
        }
        switchRow("减少动画", "关闭网页动画与平滑滚动", BrowserStore.a11yReduceMotion) {
            BrowserStore.a11yReduceMotion = it
        }
        switchRow("保持屏幕常亮", "看长文章时屏幕不会自动熄灭", BrowserStore.keepScreenOn) {
            BrowserStore.keepScreenOn = it
            if (it) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}