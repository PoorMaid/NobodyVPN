package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.ui.ThemedActivity

class BrowserAboutActivity : ThemedActivity() {

    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(if (NbPalette.isNight(this)) 0xFF101114.toInt() else 0xFFF7F8FA.toInt())
        setContentView(root)
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(root)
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
        title.text = "关于"
        title.textSize = 18f
        title.setTextColor(NbPalette.textPrimary(this))
        bar.addView(title)
        root.addView(bar)

        val logo = ImageView(this)
        logo.setImageResource(io.nekohasekai.sagernet.R.drawable.ic_nobody_browser_logo)
        val logoParams = LinearLayout.LayoutParams(dp(84), dp(84))
        logoParams.gravity = Gravity.CENTER_HORIZONTAL
        logoParams.topMargin = dp(18)
        root.addView(logo, logoParams)

        val name = TextView(this)
        name.text = "NobodyVPN 浏览器"
        name.textSize = 17f
        name.gravity = Gravity.CENTER
        name.setTextColor(NbPalette.textPrimary(this))
        root.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        val version = TextView(this)
        version.text = versionName()
        version.textSize = 12f
        version.gravity = Gravity.CENTER
        version.setTextColor(NbPalette.textSecondary(this))
        root.addView(version)

        container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(dp(14), dp(18), dp(14), dp(28))
        val scroll = ScrollView(this)
        scroll.addView(container)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        row("检查更新") { open(REPO + "/releases") }
        row("项目主页") { open(REPO) }
        row("问题反馈") { open(REPO + "/issues") }
        row("使用协议") { textDialog("使用协议", TERMS) }
        row("隐私政策") { textDialog("隐私政策", PRIVACY) }
        row("开源许可") { textDialog("开源许可", LICENSES) }
        row("备案号") { NbUi.toast(this, "本软件为开源软件，无备案号") }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun versionName(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    }.getOrElse { "" }

    private fun row(text: String, action: () -> Unit) {
        val view = TextView(this)
        view.text = text
        view.textSize = 14.5f
        view.setTextColor(NbPalette.textPrimary(this))
        view.setPadding(dp(16), dp(16), dp(16), dp(16))
        view.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(8)
        view.setOnClickListener { action() }
        container.addView(view, params)
    }

    private fun open(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { NbUi.toast(this, "无法打开链接") }
    }

    private fun textDialog(title: String, body: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(body)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    companion object {
        private const val REPO = "https://github.com/PoorMaid/NobodyVPN"
        private const val TERMS = "本软件按原样提供，仅供个人合法使用。使用本软件访问网络时，请遵守所在地区的法律法规，不得用于任何违法用途。因使用本软件产生的任何后果由使用者自行承担。"
        private const val PRIVACY = "浏览器数据（书签、历史、下载记录、脚本、首页定制图片）全部保存在本机，不会上传到任何服务器。内置浏览器不收集、不统计、不分享你的浏览行为；开启「不跟踪」「不出售或分享数据」后会向网站发送对应请求头。"
        private const val LICENSES = "AndroidX、Material Components（Apache License 2.0）\nGson（Apache License 2.0）\nsing-box（GPL-3.0）\n本软件源代码以开源方式发布。"
    }
}
