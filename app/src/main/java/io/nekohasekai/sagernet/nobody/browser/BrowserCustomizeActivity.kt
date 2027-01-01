package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.ui.ThemedActivity
import io.nekohasekai.sagernet.nobody.core.NbErr

class BrowserCustomizeActivity : ThemedActivity() {

    private lateinit var root: LinearLayout
    private lateinit var container: LinearLayout
    private lateinit var logoPreview: ImageView
    private lateinit var bgPreview: ImageView
    private var pendingTarget = ""

    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        applyImage(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(if (NbPalette.isNight(this)) 0xFF101114.toInt() else 0xFFF7F8FA.toInt())
        setContentView(root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(root, top = true, bottom = true)
        val bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(12), dp(10), dp(12), dp(8))
        val back = TextView(this)
        back.text = "←"
        back.textSize = 22f
        back.setTextColor(NbPalette.textPrimary(this))
        back.setPadding(dp(4), dp(2), dp(14), dp(2))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val title = TextView(this)
        title.text = "首页定制"
        title.textSize = 18f
        title.setTextColor(NbPalette.textPrimary(this))
        bar.addView(title)
        root.addView(bar)

        logoPreview = ImageView(this)
        logoPreview.setImageResource(io.nekohasekai.sagernet.R.drawable.ic_nobody_browser_logo)
        logoPreview.scaleType = ImageView.ScaleType.FIT_CENTER
        logoPreview.setPadding(dp(8), dp(8), dp(8), dp(8))
        logoPreview.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
        val logoParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120))
        logoParams.setMargins(dp(14), 0, dp(14), dp(8))
        root.addView(logoPreview, logoParams)

        bgPreview = ImageView(this)
        bgPreview.scaleType = ImageView.ScaleType.CENTER_CROP
        bgPreview.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
        val bgParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(140))
        bgParams.setMargins(dp(14), 0, dp(14), dp(10))
        root.addView(bgPreview, bgParams)

        container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(dp(14), 0, dp(14), dp(28))
        val scroll = ScrollView(this)
        scroll.addView(container)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        buildLogoSection()
        buildSearchSection()
        buildBackgroundSection()
        buildContentSection()
        buildAdvancedSection()
        refreshPreview()
    }

    private fun dp(value: Int): Int = NbB.dp(this, value)

    private fun sectionTitle(text: String) {
        val view = TextView(this)
        view.text = text
        view.textSize = 13f
        view.setTextColor(NbPalette.accent(this))
        view.setPadding(dp(4), dp(16), 0, dp(6))
        container.addView(view)
    }

    private fun switchRow(titleText: String, subText: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(14), dp(10), dp(10), dp(10))
        row.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_glass)
        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        val title = TextView(this)
        title.text = titleText
        title.textSize = 14f
        title.setTextColor(NbPalette.textPrimary(this))
        texts.addView(title)
        if (subText.isNotBlank()) {
            val sub = TextView(this)
            sub.text = subText
            sub.textSize = 11.5f
            sub.setTextColor(NbPalette.textSecondary(this))
            sub.setPadding(0, dp(3), 0, 0)
            texts.addView(sub)
        }
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val toggle = com.google.android.material.switchmaterial.SwitchMaterial(this)
        toggle.isChecked = checked
        toggle.setOnCheckedChangeListener { _, value -> onChange(value) }
        row.addView(toggle)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(8)
        container.addView(row, params)
    }

    private fun rowButton(text: String, action: () -> Unit) {
        val button = MaterialButton(this)
        button.text = text
        button.textSize = 13f
        button.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        button.setPadding(dp(14), 0, dp(14), 0)
        button.setOnClickListener { action() }
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        params.bottomMargin = dp(6)
        container.addView(button, params)
    }

    private fun sliderRow(label: String, from: Int, to: Int, value: Int, unit: String, onChange: (Int) -> Unit) {
        val wrapper = LinearLayout(this)
        wrapper.orientation = LinearLayout.VERTICAL
        wrapper.setPadding(dp(6), dp(8), dp(6), dp(8))
        wrapper.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(6)
        wrapper.layoutParams = params
        val title = TextView(this)
        title.text = label + "：" + value + unit
        title.textSize = 13f
        title.setTextColor(NbPalette.textPrimary(this))
        wrapper.addView(title)
        val bar = SeekBar(this)
        bar.max = to - from
        bar.progress = (value - from).coerceIn(0, bar.max)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val real = from + progress
                title.text = label + "：" + real + unit
                onChange(real)
                refreshPreview()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        wrapper.addView(bar)
        container.addView(wrapper)
    }

    private fun buildLogoSection() {
        sectionTitle("图标")
        rowButton("选择图标图片（透明 PNG 最佳）") { pick("logo") }
        rowButton("恢复默认图标") {
            BrowserStore.homeLogo = ""
            refreshPreview()
        }
        sliderRow("图标宽度", 32, 240, BrowserStore.logoWidth, "dp") { BrowserStore.logoWidth = it }
        sliderRow("图标高度", 32, 240, BrowserStore.logoHeight, "dp") { BrowserStore.logoHeight = it }
        sliderRow("图标圆角", 0, 100, BrowserStore.logoRadius, "%") { BrowserStore.logoRadius = it }
    }

    private fun buildSearchSection() {
        sectionTitle("搜索框")
        sliderRow("圆角", 0, 100, BrowserStore.searchRadius, "%") { BrowserStore.searchRadius = it }
        sliderRow("不透明度", 0, 100, BrowserStore.searchAlpha, "%") { BrowserStore.searchAlpha = it }
        sliderRow("描边粗细", 0, 6, BrowserStore.searchStroke, "dp") { BrowserStore.searchStroke = it }
        sliderRow("宽度", 60, 100, BrowserStore.searchWidth, "%") { BrowserStore.searchWidth = it }
    }

    private fun buildBackgroundSection() {
        sectionTitle("背景")
        rowButton("选择背景图片") { pick("bg") }
        sliderRow("背景不透明度", 0, 100, BrowserStore.homeBgAlpha, "%") { BrowserStore.homeBgAlpha = it }
        rowButton("清除背景") {
            BrowserStore.homeBg = ""
            refreshPreview()
        }
    }

    private fun buildContentSection() {
        sectionTitle("主页内容")
        switchRow("在主页显示每日一言", "取自一言接口，每次回主页换一句，失败时显示原来的提示文字", BrowserStore.homeHitokoto) { checked ->
            BrowserStore.homeHitokoto = checked
            NbUi.toast(this, if (checked) "已开启每日一言" else "已关闭")
        }
        rowButton("换一句一言") {
            BrowserStore.homeHitokotoText = ""
            NbUi.toast(this, "返回主页后将自动更换")
        }
        switchRow("快捷入口接收收藏", "收藏的站点自动出现在主页快捷区，最多补 8 个，重复地址不重复出现", BrowserStore.quickTakeBookmarks) { checked ->
            BrowserStore.quickTakeBookmarks = checked
            NbUi.toast(this, if (checked) "回到主页即可看到收藏站" else "主页只显示自定义快捷入口")
        }
    }

    private fun buildAdvancedSection() {
        sectionTitle("高级")
        rowButton("编辑自定义 CSS") {
            val editor = EditText(this)
            editor.setText(BrowserStore.homeCss)
            editor.hint = "body{background:#101114}"
            editor.setTextColor(NbPalette.textPrimary(this))
            editor.textSize = 12f
            editor.typeface = android.graphics.Typeface.MONOSPACE
            editor.minLines = 8
            MaterialAlertDialogBuilder(this)
                .setTitle("自定义 CSS")
                .setView(editor)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("保存") { _, _ ->
                    BrowserStore.homeCss = editor.text.toString()
                    NbUi.toast(this, "已保存")
                }
                .show()
        }
        rowButton("编辑主页收藏") {
            val intent = android.content.Intent(this, BrowserActivity::class.java)
            intent.putExtra(BrowserActivity.EXTRA_EDIT_QUICK, true)
            startActivity(intent)
        }
        rowButton("重置全部外观") {
            BrowserStore.homeBg = ""
            BrowserStore.homeLogo = ""
            BrowserStore.homeBgAlpha = 100
            BrowserStore.logoWidth = 72
            BrowserStore.logoHeight = 72
            BrowserStore.logoRadius = 0
            BrowserStore.searchRadius = 50
            BrowserStore.searchAlpha = 10
            BrowserStore.searchStroke = 1
            BrowserStore.searchWidth = 100
            BrowserStore.homeCss = ""
            refreshPreview()
            NbUi.toast(this, "已重置")
        }
    }

    private fun pick(target: String) {
        pendingTarget = target
        runCatching { picker.launch("image/*") }.onFailure { NbUi.toast(this, "无法打开图片选择器") }
    }

    private fun applyImage(uri: Uri) {
        runCatching {
            val dir = java.io.File(filesDir, "home")
            if (!dir.exists()) dir.mkdirs()
            val file = java.io.File(dir, pendingTarget + "_" + System.currentTimeMillis() + ".img")
            contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            if (pendingTarget == "logo") BrowserStore.homeLogo = file.absolutePath else BrowserStore.homeBg = file.absolutePath
            refreshPreview()
            NbUi.toast(this, "已应用")
        }.onFailure { NbUi.toast(this, "读取失败：" + NbErr.text(it)) }
    }

    private fun refreshPreview() {
        val logo = BrowserStore.homeLogo
        if (logo.isNotBlank()) {
            val bitmap = runCatching { android.graphics.BitmapFactory.decodeFile(logo) }.getOrNull()
            if (bitmap != null) logoPreview.setImageBitmap(bitmap) else logoPreview.setImageResource(io.nekohasekai.sagernet.R.drawable.ic_nobody_browser_logo)
        } else {
            logoPreview.setImageResource(io.nekohasekai.sagernet.R.drawable.ic_nobody_browser_logo)
        }
        logoPreview.alpha = 1f
        val bg = BrowserStore.homeBg
        if (bg.isNotBlank()) {
            val bitmap = runCatching { android.graphics.BitmapFactory.decodeFile(bg) }.getOrNull()
            if (bitmap != null) {
                bgPreview.setImageBitmap(bitmap)
                bgPreview.alpha = BrowserStore.homeBgAlpha / 100f
            } else {
                bgPreview.setImageDrawable(null)
            }
        } else {
            bgPreview.setImageDrawable(null)
        }
    }
}
