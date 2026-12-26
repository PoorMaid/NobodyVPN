package io.nekohasekai.sagernet.nobody.browser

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
            "自动展开网页全文",
            "打开网页时自动点掉“展开全文”，把折叠内容摊开",
            BrowserStore.autoExpand,
        ) { enabled ->
            BrowserStore.autoExpand = enabled
            toast(if (enabled) "下次打开网页会自动展开" else "已关闭自动展开")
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
}
