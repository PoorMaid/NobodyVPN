package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Intent
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.ui.NbKit

class BrowserPrivacyActivity : BrowserPageActivity() {

    override val pageTitle: String = "隐私看板"

    private var siteLine: TextView? = null
    private var blockLine: TextView? = null
    private var cookieLine: TextView? = null
    private var storeLine: TextView? = null
    private var thirdBox: LinearLayout? = null
    private var origins: List<OriginUsage> = emptyList()

    override fun onPageCreate() {
        build()
        refresh()
    }

    private fun build() {
        val host = BrowserPrivacyStats.hostOf(BrowserStore.lastVisit)
        section("当前站点", if (host.isBlank()) "还没有访问过网页" else BrowserStore.lastVisit)
        if (host.isBlank()) {
            NbKit.empty(pageBody, "先去打开一个网页", "打开网页后再回来看这个站点带了哪些第三方、占了多少存储。")
            row("清除全部 Cookie", "影响所有站点，需要重新登录") { confirmClearCookies() }
            return
        }
        val card = card()
        siteLine = TextView(this).apply {
            text = host
            textSize = 16f
            setTextColor(NbPalette.textPrimary(this@BrowserPrivacyActivity))
        }
        card.addView(siteLine)
        blockLine = TextView(this).apply {
            textSize = 12f
            setTextColor(NbPalette.textSecondary(this@BrowserPrivacyActivity))
            setPadding(0, dp(4), 0, dp(8))
        }
        card.addView(blockLine)
        cookieLine = TextView(this).apply {
            textSize = 12.5f
            setTextColor(NbPalette.textSecondary(this@BrowserPrivacyActivity))
        }
        card.addView(cookieLine)
        storeLine = TextView(this).apply {
            textSize = 12.5f
            setTextColor(NbPalette.textSecondary(this@BrowserPrivacyActivity))
            setPadding(0, dp(4), 0, 0)
        }
        card.addView(storeLine)

        section("第三方域名", "被拦截请求最多的来源")
        thirdBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pageBody.addView(thirdBox)

        section("操作", "下面第一项只影响当前站点")
        button("清除本站存储") { clearSite(host) }
        row("清除全部 Cookie", "所有站点一起清，登录状态会丢") { confirmClearCookies() }
        hint("网页缓存由系统在内存紧张时清理，也可在浏览器设置里手动清。")
    }

    private fun refresh() {
        val host = BrowserPrivacyStats.hostOf(BrowserStore.lastVisit)
        BrowserPrivacyStats.loadOrigins { list ->
            origins = list
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                render(host)
            }
        }
    }

    private fun render(host: String) {
        if (host.isBlank()) return
        val cookieUrl = "https://" + host + "/"
        siteLine?.text = host
        blockLine?.text = "已拦截 " + AdBlockStats.total() + " 次 · 约省 " + BrowserPrivacyStats.human(AdBlockStats.saved())
        cookieLine?.text = "本站 Cookie " + BrowserPrivacyStats.cookieCount(cookieUrl) + " 条 · " +
            BrowserPrivacyStats.human(BrowserPrivacyStats.cookieBytes(cookieUrl))
        storeLine?.text = "本站存储 " + BrowserPrivacyStats.human(BrowserPrivacyStats.usageOf(origins, host))

        val box = thirdBox ?: return
        box.removeAllViews()
        val thirds = BrowserPrivacyStats.thirdParties(host)
        if (thirds.isEmpty()) {
            NbKit.empty(box, "没有第三方记录", "这个站点暂时没有拦截到第三方请求，或拦截统计已重置。")
            return
        }
        val cardView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_glass)
        }
        for ((index, item) in thirds.withIndex()) {
            val line = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val name = TextView(this).apply {
                text = item.first
                textSize = 12.5f
                setTextColor(NbPalette.textPrimary(this@BrowserPrivacyActivity))
            }
            line.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val count = TextView(this).apply {
                text = item.second.toString()
                textSize = 12f
                setTextColor(NbPalette.textSecondary(this@BrowserPrivacyActivity))
            }
            line.addView(count)
            cardView.addView(line)
            if (index != thirds.lastIndex) NbKit.divider(cardView, 0)
        }
        box.addView(cardView)
    }

    private fun clearSite(host: String) {
        BrowserPrivacyStats.clearOrigin(host) {
            NbUi.post {
                if (!isFinishing) {
                    toast("已清除 " + host + " 的本地存储")
                    refresh()
                }
            }
        }
    }

    private fun confirmClearCookies() {
        NbKit.confirm(this, "清除全部 Cookie", "所有网站的登录状态都会失效，确定继续？", "清除", true) {
            BrowserPrivacyStats.clearAllCookies()
            toast("已清除全部 Cookie")
            refresh()
        }
    }

    companion object {
        fun open(context: android.content.Context) {
            val intent = Intent(context, BrowserPrivacyActivity::class.java)
            if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}