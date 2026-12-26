package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbPalette

class BrowserAboutActivity : BrowserPageActivity() {

    override val pageTitle: String = "关于"

    override fun onPageCreate() {
        val logo = ImageView(this)
        logo.setImageResource(R.drawable.ic_nobody_browser_logo)
        val logoParams = LinearLayout.LayoutParams(dp(84), dp(84))
        logoParams.gravity = Gravity.CENTER_HORIZONTAL
        logoParams.topMargin = dp(18)
        pageBody.addView(logo, logoParams)

        val name = TextView(this)
        name.text = "NobodyVPN 浏览器"
        name.textSize = 17f
        name.gravity = Gravity.CENTER
        name.setTextColor(NbPalette.textPrimary(this))
        pageBody.addView(
            name,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) },
        )

        val version = TextView(this)
        version.text = "版本 " + versionName() + "  ·  内核 " + kernelTag()
        version.textSize = 12f
        version.gravity = Gravity.CENTER
        version.setTextColor(NbPalette.textSecondary(this))
        pageBody.addView(version)

        row("检查更新") { open(REPO + "/releases") }
        row("项目主页") { open(REPO) }
        row("问题反馈") { open(REPO + "/issues") }
        row("使用协议") { textDialog("使用协议", TERMS) }
        row("隐私政策") { textDialog("隐私政策", PRIVACY) }
        row("开源许可") { textDialog("开源许可", LICENSES) }
        row("数据说明") {
            textDialog(
                "数据说明",
                "浏览器数据默认只存在本机。开启 GitHub 同步后，数据会以 zip 形式存进你指定的私有仓库，仓库归属你的 GitHub 账号，本软件不经过任何中转服务器。",
            )
        }
        row("备案号") { toast("本软件为开源软件，无备案号") }
    }

    private fun versionName(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    }.getOrElse { "" }

    private fun kernelTag(): String = "WebView " + runCatching {
        android.webkit.WebSettings.getDefaultUserAgent(this)
            .substringAfter("Chrome/")
            .substringBefore(" Mobile")
            .substringBefore(" ")
    }.getOrElse { "未知" }

    private fun open(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { toast("无法打开链接") }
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
        private const val LICENSES = "AndroidX、Material Components（Apache License 2.0）\nGson（Apache License 2.0）\nZXing core（Apache License 2.0）\nsing-box（GPL-3.0）\n本软件源代码以开源方式发布。"
    }
}