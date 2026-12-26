package io.nekohasekai.sagernet.nobody.browser

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.google.android.material.switchmaterial.SwitchMaterial
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.ui.ThemedActivity

class BrowserA11yActivity : ThemedActivity() {

    private lateinit var container: LinearLayout
    private lateinit var previewTitle: TextView
    private lateinit var previewBody: TextView
    private lateinit var previewImage: ImageView
    private lateinit var scaleLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(if (NbPalette.isNight(this)) 0xFF101114.toInt() else 0xFFF7F8FA.toInt())
        setContentView(root)
        NbInsets.applyBottom(root)

        val bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(12), dp(10), dp(12), dp(4))
        val back = TextView(this)
        back.text = "←"
        back.textSize = 22f
        back.setTextColor(NbPalette.textPrimary(this))
        back.setPadding(dp(4), dp(2), dp(14), dp(2))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val title = TextView(this)
        title.text = "无障碍"
        title.textSize = 18f
        title.setTextColor(NbPalette.textPrimary(this))
        bar.addView(title)
        root.addView(bar)

        container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(dp(14), 0, dp(14), dp(28))
        val scroll = ScrollView(this)
        scroll.addView(container)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        buildScaleCard()
        buildPreview()
        buildToggles()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun card(): LinearLayout {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(16), dp(14), dp(16), dp(14))
        card.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(10)
        container.addView(card, params)
        return card
    }

    private fun buildScaleCard() {
        val card = card()
        val title = TextView(this)
        title.text = "默认缩放设置"
        title.textSize = 15f
        title.setTextColor(NbPalette.textPrimary(this))
        card.addView(title)
        val sub = TextView(this)
        sub.text = "在你访问的所有网站上放大或缩小文字和图片"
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
        seek.progress = BrowserStore.a11yFontScale - 70
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                BrowserStore.a11yFontScale = 70 + progress
                refreshScale()
            }
            override fun onStartTrackingTouch(bar: SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        row.addView(seek, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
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
    }

    private fun refreshScale() {
        scaleLabel.text = BrowserStore.a11yFontScale.toString() + "%"
        val factor = BrowserStore.a11yFontScale / 100f
        previewTitle.textSize = 15f * factor
        previewBody.textSize = 11.5f * factor
    }

    private fun buildPreview() {
        val card = card()
        val label = TextView(this)
        label.text = "预览"
        label.textSize = 12f
        label.setTextColor(NbPalette.textSecondary(this))
        card.addView(label)
        previewImage = ImageView(this)
        previewImage.setImageResource(io.nekohasekai.sagernet.R.drawable.ic_nobody_browser_logo)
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
        toggle("在主菜单中显示缩放选项", "更轻松地自定义不同网站的缩放级别", BrowserStore.showZoomInMenu) {
            BrowserStore.showZoomInMenu = it
        }
        toggle("强制启用缩放功能", "覆盖网站的限制，防止页面禁止放大", BrowserStore.forceZoom) {
            BrowserStore.forceZoom = it
        }
        toggle("使用简化版视图查看网页", "文章可读时提示进入阅读模式", BrowserStore.readerHint) {
            BrowserStore.readerHint = it
        }
        toggle("高对比度", "提升网页文字与背景的对比度", BrowserStore.a11yHighContrast) {
            BrowserStore.a11yHighContrast = it
        }
        toggle("粗体文字", "网页文字加粗显示", BrowserStore.a11yBoldText) {
            BrowserStore.a11yBoldText = it
        }
        toggle("减少动画", "关闭网页动画与平滑滚动", BrowserStore.a11yReduceMotion) {
            BrowserStore.a11yReduceMotion = it
        }
        val note = TextView(this)
        note.text = "说明：蓝牙键盘光标浏览、字幕、触控板双指导航依赖外接设备与系统能力，本机未接入设备时不提供入口。"
        note.textSize = 11f
        note.setTextColor(NbPalette.textSecondary(this))
        note.setPadding(dp(6), dp(8), dp(6), 0)
        container.addView(note)
    }

    private fun toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val card = card()
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER_VERTICAL
        val text = LinearLayout(this)
        text.orientation = LinearLayout.VERTICAL
        val name = TextView(this)
        name.text = title
        name.textSize = 14.5f
        name.setTextColor(NbPalette.textPrimary(this))
        text.addView(name)
        val sub = TextView(this)
        sub.text = subtitle
        sub.textSize = 11.5f
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(3), 0, 0)
        text.addView(sub)
        row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val switch = SwitchMaterial(this)
        switch.isChecked = checked
        switch.setOnCheckedChangeListener { _, value -> onChange(value) }
        row.addView(switch)
        card.addView(row)
    }
}
