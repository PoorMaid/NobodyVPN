package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Intent

class BrowserAdBlockActivity : BrowserPageActivity() {

    override val pageTitle: String = "广告拦截"

    override fun onPageCreate() {
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        pageBody.removeAllViews()
        row("广告拦截", AdBlockStats.text(), null) { }
        switchRow(
            "启用内建规则",
            "内建规则只拦常见广告，订阅规则能补更多",
            BrowserStore.adblockBuiltin,
        ) { enabled ->
            BrowserStore.adblockBuiltin = enabled
            toast(if (enabled) "内建规则已开启，刷新网页生效" else "内建规则已关闭")
        }
        val enabledSources = RuleStore.sources().count { it.enabled }
        row(
            "自定义规则",
            "包括你手动拦的规则、标记过的广告",
            if (RuleStore.custom().isNotBlank()) "已编辑" else null,
        ) { startActivity(Intent(this, BrowserRulesActivity::class.java).putExtra(BrowserRulesActivity.EXTRA_TAB, 2)) }
        row(
            "规则订阅",
            "订阅 EasyList、AdGuard 这类公开规则列表",
            enabledSources.toString() + " 个启用",
        ) { startActivity(Intent(this, BrowserRulesActivity::class.java).putExtra(BrowserRulesActivity.EXTRA_TAB, 0)) }
        switchRow(
            "拦截广告弹窗",
            "拦截脚本自动弹出的窗口，并清掉盖住正文的全屏广告浮层；你主动点击的弹窗不受影响",
            BrowserStore.adPopupBlock,
        ) { enabled ->
            BrowserStore.adPopupBlock = enabled
            toast(if (enabled) "已开启，刷新网页生效" else "已关闭弹窗拦截")
        }
        switchRow(
            "自动展开网页全文",
            "打开网页时自动点掉“展开全文”，把折叠内容摊开",
            BrowserStore.autoExpand,
        ) { enabled ->
            BrowserStore.autoExpand = enabled
            toast(if (enabled) "下次打开网页会自动展开" else "已关闭自动展开")
        }
        val tops = AdBlockStats.topHosts(5)
        if (tops.isEmpty()) {
            row("拦截最多的站点", "这里会按域名统计，谁最吵一眼看出来", "还没有数据")
        } else {
            for ((host, value) in tops) {
                val item = row(host, "轻触复制域名，长按查看判定详情", value.toString() + " 次") { copyHost(host) }
                item.setOnLongClickListener {
                    showExplain(host)
                    true
                }
            }
        }
        button("为什么没拦住某个网址") {
            io.nekohasekai.sagernet.nobody.NbDialogs.input(
                this,
                "测试规则命中",
                "填网址或域名，比如 cpro.baidu.com/h.js",
                300,
                "",
            ) { text ->
                if (text.isNullOrBlank()) {
                    toast("没填网址")
                } else {
                    showExplain(text.trim())
                }
            }
        }
        if (AdBlockStats.total() > 0) {
            button("把拦截计数归零", danger = true) {
                AdBlockStats.reset()
                render()
                toast("已归零")
            }
        }
        hint("拦截在请求层完成，被拦掉的广告根本不会下载，所以能省流量。订阅规则越多越准，但首次解析会慢一点。")
    }

    private fun copyHost(host: String) {
        val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("域名", host))
        toast("已复制 " + host)
    }

    private fun hostOf(target: String): String {
        val full = if (target.contains("://")) target else "https://" + target
        return runCatching { android.net.Uri.parse(full).host.orEmpty() }.getOrDefault("")
    }

    private fun showExplain(target: String) {
        val result = RuleEngine.explain(target)
        val body = target + "\n\n" + result
        val host = hostOf(target)
        val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("规则判定")
            .setMessage(body)
            .setPositiveButton("复制结果") { _, _ ->
                val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("规则判定", body))
                toast("已复制")
            }
            .setNegativeButton("关闭", null)
        if (host.isNotBlank()) {
            builder.setNeutralButton("拦下 " + host) { _, _ -> blockHost(host) }
        }
        builder.show()
    }

    private fun blockHost(host: String) {
        val existing = RuleStore.custom()
        val line = "||" + host + "^"
        if (existing.lineSequence().any { it.trim() == line }) {
            toast("这条规则已经有了")
            return
        }
        val merged = if (existing.isBlank()) line else existing.trimEnd() + "\n" + line
        RuleStore.setCustom(merged)
        toast("已加进自定义规则，正在重载")
        RuleEngine.reload { count -> toast("规则已生效，共 " + count + " 行") }
    }
}
