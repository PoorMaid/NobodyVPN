package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.content.Intent
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbSiteDataActivity : BrowserPageActivity() {

    override val pageTitle: String
        get() = "站点 Cookie 与缓存"

    private var listHost: LinearLayout? = null

    override fun onPageCreate() {
        section("按站点管理", "Cookie 与本地缓存按站点分开存放；点开任意一个站点就能查看、修改、删除")
        val bar = NbKit.card(pageBody)
        val refresh = NbKit.solidButton(bar, "刷新站点列表") { render() }
        refresh.gravity = android.view.Gravity.CENTER
        NbKit.attach(
            bar,
            refresh,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        NbKit.button(bar, "清除全部 Cookie", danger = true) {
            NbSheet.showConfirm(this, "清除全部 Cookie", "所有站点的登录状态都会失效，确定继续？", danger = true) {
                BrowserSiteData.clearAllCookies()
                NbUi.toast(this, "已清除全部 Cookie")
                render()
            }
        }
        NbKit.button(bar, "清除全部缓存与存储", danger = true) {
            NbSheet.showConfirm(this, "清除全部缓存", "localStorage、IndexedDB 与表单数据都会清空，确定继续？", danger = true) {
                BrowserSiteData.clearAllStorage()
                NbUi.toast(this, "已清除全部缓存")
                render()
            }
        }
        listHost = NbKit.card(pageBody)
        hint("Cookie 的可视字段只有名称与值：路径、过期时间、HttpOnly 由网页自己设置，在系统接口里读不到，修改值会立刻写回该站点")
        render()
    }

    private fun render() {
        val body = listHost ?: return
        body.removeAllViews()
        val loading = TextView(this)
        loading.text = "正在读取站点数据…"
        loading.textSize = 13f
        loading.setTextColor(NbPalette.textSecondary(this))
        loading.setPadding(dp(4), dp(10), dp(4), dp(10))
        body.addView(loading, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        NbTask.io {
            val sites = BrowserSiteData.details()
            NbUi.postAlive(this) { fill(sites) }
        }
    }

    private fun fill(sites: List<BrowserSiteData.Site>) {
        val body = listHost ?: return
        body.removeAllViews()
        if (sites.isEmpty()) {
            val empty = TextView(this)
            empty.text = "还没有记录到任何站点。正常浏览几个网页后再回来，这里会按站点列出 Cookie 与缓存"
            empty.textSize = 13f
            empty.setTextColor(NbPalette.textSecondary(this))
            empty.setPadding(dp(4), dp(12), dp(4), dp(12))
            body.addView(empty, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return
        }
        for (site in sites) {
            val row = NbKit.button(
                body,
                site.host,
                false,
            ) { siteSheet(site.host) }
            row.text = site.host + "\n" + site.cookies + " 条 Cookie · 缓存 " + BrowserSiteData.format(site.size)
            row.gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
            row.setPadding(dp(14), dp(11), dp(14), dp(11))
        }
    }

    private fun siteSheet(host: String) {
        val actions = ArrayList<NbSheet.Action>()
        val cookies = BrowserSiteData.cookiePairs("https://" + host)
        actions.add(
            NbSheet.Action(
                "Cookie（" + cookies.size + " 条）",
                R.drawable.ic_action_description,
                detail = "点开可逐条改名改值或删除",
            ) { cookieSheet(host) }
        )
        actions.add(
            NbSheet.Action("新增一条 Cookie", R.drawable.ic_nobody_add_24) {
                NbSheet.showInput(this, "新增 Cookie", "站点：" + host, "", "名称，例如 sid") { name ->
                    val key = name.trim()
                    if (key.isBlank()) {
                        NbUi.toast(this, "名称不能为空")
                        return@showInput
                    }
                    NbSheet.showInput(this, "这条 Cookie 的值", "名称：" + key, "", "值") { value ->
                        BrowserSiteData.writeCookie("https://" + host, key, value)
                        NbUi.toast(this, "已写入 " + key)
                        siteSheet(host)
                    }
                }
            }
        )
        actions.add(
            NbSheet.Action(
                "清除本站 Cookie",
                R.drawable.ic_action_delete,
                detail = "删除该站点全部 " + cookies.size + " 条 Cookie",
                danger = true,
            ) {
                NbSheet.showConfirm(this, "清除 " + host + " 的 Cookie", "该站点会退出登录状态，确定继续？", danger = true) {
                    BrowserSiteData.clear(host)
                    NbUi.toast(this, "已清除 " + host + " 的 Cookie")
                    render()
                }
            }
        )
        actions.add(
            NbSheet.Action(
                "清除本站缓存与存储",
                R.drawable.ic_action_delete,
                detail = "localStorage、IndexedDB 与表单数据",
                danger = true,
            ) {
                NbSheet.showConfirm(this, "清除 " + host + " 的缓存", "这不会删除 Cookie，确定继续？", danger = true) {
                    BrowserSiteData.clearStorage(host)
                    NbUi.toast(this, "已清除 " + host + " 的缓存")
                    render()
                }
            }
        )
        actions.add(
            NbSheet.Action(
                "本站权限",
                R.drawable.ic_action_lock,
                detail = "定位、相机、麦克风、通知、弹窗等逐项设定",
            ) { permSheet(host) }
        )
        NbSheet.showMenu(this, host, "站点数据与会话", actions)
    }

    private fun cookieSheet(host: String) {
        val cookies = BrowserSiteData.cookiePairs("https://" + host)
        if (cookies.isEmpty()) {
            NbUi.toast(this, "这个站点当前没有 Cookie")
            return
        }
        val actions = ArrayList<NbSheet.Action>()
        for (pair in cookies) {
            val name = pair.first
            actions.add(
                NbSheet.Action(
                    name,
                    R.drawable.ic_nobody_edit_24,
                    detail = previewValue(pair.second),
                ) {
                    NbSheet.showInput(
                        this,
                        "修改 Cookie：" + name,
                        "站点：" + host + " · 保存后立即对该站点生效",
                        pair.second,
                        "新的值",
                        multiline = true,
                    ) { value ->
                        BrowserSiteData.writeCookie("https://" + host, name, value)
                        NbUi.toast(this, "已更新 " + name)
                        cookieSheet(host)
                    }
                }
            )
            actions.add(
                NbSheet.Action(
                    "删除 " + name,
                    R.drawable.ic_action_delete,
                    detail = "只删这一条",
                    danger = true,
                ) {
                    BrowserSiteData.dropCookie("https://" + host, name)
                    NbUi.toast(this, "已删除 " + name)
                    cookieSheet(host)
                }
            )
        }
        NbSheet.showMenu(this, host + " 的 Cookie", "共 " + cookies.size + " 条，点条目改值，点「删除」逐条清除", actions)
    }

    private fun permSheet(host: String) {
        val actions = ArrayList<NbSheet.Action>()
        for (key in SitePerms.keys) {
            val current = SitePerms.getFor(this, key, host)
            actions.add(
                NbSheet.Action(
                    SitePerms.nameOf(key) + "：" + SitePerms.label(this, current),
                    R.drawable.ic_action_lock,
                    detail = "点一下在 先询问 / 允许 / 不允许 之间切换",
                ) {
                    val next = when (current) {
                        SitePerms.ALLOW -> SitePerms.DENY
                        SitePerms.DENY -> SitePerms.ASK
                        else -> SitePerms.ALLOW
                    }
                    SitePerms.setFor(this, key, host, next)
                    NbUi.toast(this, SitePerms.nameOf(key) + " 已设为 " + SitePerms.label(this, next))
                    permSheet(host)
                }
            )
        }
        NbSheet.showMenu(this, host + " 的权限", "只对这个站点生效，其余站点仍按默认策略", actions)
    }

    private fun previewValue(value: String): String {
        if (value.isBlank()) return "（空值）"
        return if (value.length > 60) value.take(60) + "…" else value
    }

    companion object {
        fun open(context: Context) {
            try {
                context.startActivity(Intent(context, NbSiteDataActivity::class.java))
            } catch (e: Throwable) {
                NbUi.toast(context, "无法打开站点数据页")
            }
        }
    }
}
