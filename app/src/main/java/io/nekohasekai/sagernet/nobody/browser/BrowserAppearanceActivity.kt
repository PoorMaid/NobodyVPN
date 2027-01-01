package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.ui.NbAppearance
import io.nekohasekai.sagernet.nobody.ui.NbKit
import io.nekohasekai.sagernet.utils.Theme

class BrowserAppearanceActivity : BrowserPageActivity() {

    override val pageTitle: String = "外观与动效"

    private data class Palette(val label: String, val value: Int, val color: Int)

    private val palette = listOf(
        Palette("青绿", Theme.TEAL, 0xFF00796B.toInt()),
        Palette("青色", Theme.CYAN, 0xFF00838F.toInt()),
        Palette("靛蓝", Theme.INDIGO, 0xFF3949AB.toInt()),
        Palette("蓝色", Theme.BLUE, 0xFF1E88E5.toInt()),
        Palette("绿色", Theme.GREEN, 0xFF2E7D32.toInt()),
        Palette("琥珀", Theme.AMBER, 0xFFEF6C00.toInt()),
        Palette("石墨", Theme.BLUE_GREY, 0xFF4A4F57.toInt()),
        Palette("紫色", Theme.DEEP_PURPLE, 0xFF6A1B9A.toInt()),
        Palette("黑色", Theme.BLACK, 0xFF111318.toInt()),
    )

    override fun onPageCreate() {
        row("云端预设", "一次套用圆角、玻璃、模糊与字号", if (BrowserPreset.current().isBlank()) "未套用" else "已套用") {
            startActivity(android.content.Intent(this, BrowserPresetActivity::class.java))
        }
        row("浏览器主页", "从模版库挑一套起始页，含搜索框与壁纸", homeThemeLabel()) {
            startActivity(android.content.Intent(this, BrowserHomeThemeActivity::class.java))
        }
        buildPreview()
        buildPalette()
        buildSliders()
        buildSwitches()
        hint("外观参数立即生效于设置页、面板与首页；背景模糊在 Android 12 及以上作用于背景图，较低版本自动降级为半透明处理。")
        button("恢复默认外观") {
            DataStore.appTheme = Theme.TEAL
            BrowserStore.cardRadius = 18
            BrowserStore.glassAlpha = 62
            BrowserStore.glassBlur = 0
            BrowserStore.auroraBg = true
            BrowserStore.motionFx = true
            recreate()
        }
    }

    private var themeMark = ""
    private var themeMarked = false

    private fun homeThemeLabel(): String {
        if (!NbHomeTheme.active(this)) return "原生主页"
        return "已启用"
    }

    override fun onResume() {
        super.onResume()
        val now = themeStamp()
        if (themeMarked && themeMark != now) {
            themeMark = now
            recreate()
        } else {
            themeMark = now
            themeMarked = true
        }
    }

    private fun themeStamp(): String = NbHomeTheme.appliedId() + ":" + NbHomeTheme.active(this)

    private fun buildPreview() {
        section("预览", "当前圆角、透明度与描边的实际效果")
        val card = card()
        val title = TextView(this)
        title.text = "NobodyVPN 浏览器"
        title.textSize = 15f
        title.setTextColor(NbPalette.textPrimary(this))
        card.addView(title)
        val sub = TextView(this)
        sub.text = "圆角 " + NbAppearance.cardRadius() + "dp · 透明度 " + NbAppearance.glassAlpha() + "% · 模糊 " +
            if (NbAppearance.glassBlur() <= 0) "关闭" else NbAppearance.glassBlur().toString() + "dp"
        sub.textSize = 11.5f
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(4), 0, 0)
        card.addView(sub)
    }

    private fun buildPalette() {
        section("主题色", "同时决定强调色、链接色与选中状态")
        val card = card()
        var line: LinearLayout? = null
        for ((index, item) in palette.withIndex()) {
            if (index % 5 == 0) {
                line = LinearLayout(this)
                line.orientation = LinearLayout.HORIZONTAL
                card.addView(line)
            }
            val cell = LinearLayout(this)
            cell.orientation = LinearLayout.VERTICAL
            cell.gravity = Gravity.CENTER
            val dot = android.view.View(this)
            val shape = GradientDrawable()
            shape.shape = GradientDrawable.OVAL
            shape.setColor(item.color)
            if (DataStore.appTheme == item.value) {
                shape.setStroke(dp(2), NbPalette.textPrimary(this))
            }
            dot.background = shape
            cell.addView(dot, LinearLayout.LayoutParams(dp(34), dp(34)))
            val label = TextView(this)
            label.text = item.label
            label.textSize = 10.5f
            label.gravity = Gravity.CENTER
            label.setTextColor(NbPalette.textSecondary(this))
            label.setPadding(0, dp(4), 0, 0)
            cell.addView(label)
            cell.setOnClickListener {
                DataStore.appTheme = item.value
                recreate()
            }
            val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            params.topMargin = dp(6)
            params.bottomMargin = dp(6)
            line?.addView(cell, params)
        }
    }

    private fun buildSliders() {
        section("形态", "圆角与玻璃透明度会作用于所有卡片、行与面板")
        sliderRow("卡片圆角", NbAppearance.cardRadius(), 6, 30, "dp") { value ->
            BrowserStore.cardRadius = value
        }
        sliderRow("玻璃透明度", NbAppearance.glassAlpha(), 0, 100, "%") { value ->
            BrowserStore.glassAlpha = value
        }
        sliderRow("背景模糊", NbAppearance.glassBlur(), 0, 25, "dp") { value ->
            BrowserStore.glassBlur = value
        }
    }

    private fun buildSwitches() {
        section("效果", "波粒背景为缓慢流动的极光层，动效控制页面进场与过渡")
        switchRow("波粒背景", "首页与设置页显示流动光斑，关闭后为纯色背景", NbAppearance.aurora()) { value ->
            BrowserStore.auroraBg = value
            recreate()
        }
        switchRow("界面动效", "页面进场淡入与位移动画，低配设备可关闭", NbAppearance.motion()) { value ->
            BrowserStore.motionFx = value
        }
    }

    private fun sliderRow(
        title: String,
        current: Int,
        min: Int,
        max: Int,
        suffix: String,
        onChange: (Int) -> Unit,
    ) {
        val card = card()
        val head = LinearLayout(this)
        head.gravity = Gravity.CENTER_VERTICAL
        val label = TextView(this)
        label.text = title
        label.textSize = 14f
        label.setTextColor(NbPalette.textPrimary(this))
        head.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val value = TextView(this)
        value.text = current.toString() + suffix
        value.textSize = 12.5f
        value.setTextColor(NbPalette.textSecondary(this))
        head.addView(value)
        card.addView(head)
        val seek = SeekBar(this)
        seek.max = max - min
        seek.progress = (current - min).coerceIn(0, max - min)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                value.text = (min + progress).toString() + suffix
            }

            override fun onStartTrackingTouch(bar: SeekBar?) = Unit

            override fun onStopTrackingTouch(bar: SeekBar?) {
                onChange(min + bar?.progress.orZero())
                refresh()
            }
        })
        card.addView(seek)
    }

    private fun Int?.orZero(): Int = this ?: 0

    private fun refresh() {
        pageBody.removeAllViews()
        onPageCreate()
    }
}