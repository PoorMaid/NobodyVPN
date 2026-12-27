package io.nekohasekai.sagernet.nobody.browser

import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi

class BrowserTranslateActivity : BrowserPageActivity() {

    override val pageTitle: String = "网页翻译"

    private var status: TextView? = null

    override fun onPageCreate() {
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        section("当前页面", title.ifBlank { url.ifBlank { "还没有打开网页" } })
        if (url.isNotBlank()) hint(url)

        section("语言", "源语言选自动时会按每段文字判断，同语言直接跳过，不多跑流量")
        row("翻译成", "点击更换目标语言", BrowserTranslate.targetLabel(BrowserStore.translateTo)) { pickTarget() }
        row("源语言", "选自动就交给脚本判断；指定后更快更准", sourceLabel(BrowserStore.translateFrom)) { pickSource() }
        row("术语表", "指定专有名词的固定译法，或保持原文不翻译", "已配置 " + BrowserGlossary.count() + " 条") {
            startActivity(android.content.Intent(this, BrowserGlossaryActivity::class.java))
        }
        switchRow(
            "跳过同语言段落",
            "已经是要翻的语言就原样留着，不再送去翻译",
            BrowserStore.translateSkipSame,
        ) { on ->
            BrowserStore.translateSkipSame = on
        }
        val host = runCatching { android.net.Uri.parse(url).host }.getOrNull().orEmpty()
        if (host.isNotBlank()) {
            switchRow(
                "这个网站自动翻译",
                "记住 " + host + "，以后打开就直接翻",
                BrowserStore.isAutoTranslateHost(host),
            ) { on ->
                BrowserStore.setAutoTranslateHost(host, on)
            }
        }

        section("整页翻译", "逐段翻译可见文字，广告、按钮、评论都会翻到")
        button(if (BrowserTranslator.isRunning()) "正在翻译…" else "翻译整个页面") {
            if (BrowserTranslator.isRunning()) {
                toast("上一轮还没结束")
                return@button
            }
            if (DevtoolsAgent.web() == null) {
                toast("请先回到浏览器打开一个网页")
                return@button
            }
            setStatus("正在收集页面文字…")
            BrowserTranslator.start(
                DevtoolsAgent.web(),
                BrowserStore.translateTo,
                onProgress = { text -> setStatus(text) },
                onFinish = { ok, message ->
                    setStatus(message)
                    toast(message)
                    if (!ok) setStatus(message + "\n可以换一个目标语言再试，或在设置里关掉代理后重试")
                },
            )
        }

        section("持续翻译", "开着的时候，页面新加载出来的内容也会自动翻译，直到你关掉")
        switchRow(
            "持续翻译",
            if (BrowserStore.translateLive) "已开启：滚动新加载、翻页新内容都会自动翻" else "关闭时只在点按钮时翻译一次",
            BrowserStore.translateLive,
        ) { enabled ->
            BrowserStore.translateLive = enabled
            if (enabled) {
                BrowserTranslator.startLiveLoop()
                setStatus("持续翻译已开启，正在等页面文字")
                toast("持续翻译已开启")
            } else {
                BrowserTranslator.stopLive()
                setStatus("持续翻译已关闭")
                toast("持续翻译已关闭")
            }
        }

        section("还原")
        button("恢复页面原文", danger = true) {
            BrowserTranslator.restore(DevtoolsAgent.web())
            setStatus("已恢复原文")
            toast("已恢复原文，刷新页面也会恢复")
        }

        section("状态")
        val label = TextView(this)
        label.textSize = 12.5f
        label.setTextColor(NbPalette.textPrimary(this))
        label.setPadding(dp(4), dp(6), dp(4), dp(6))
        label.text = "还没开始。\n翻译通道：" + BrowserTranslate.engineName() + "\n已翻译：" + BrowserTranslator.translatedCount() + " 段"
        pageBody.addView(label, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        status = label

        hint("翻译走的是微软 Edge 与谷歌两条免费通道，先试 Edge，不通再自动换谷歌。失败会有明确提示，不会假装已经翻好。")
    }

    private fun setStatus(text: String) {
        runOnUiThread {
            val view = status ?: return@runOnUiThread
            if (!NbUi.alive(this)) return@runOnUiThread
            view.text = text + "\n翻译通道：" + BrowserTranslate.engineName() + "\n已翻译：" +
                BrowserTranslator.translatedCount() + " 段"
        }
    }

    private fun sourceLabel(code: String): String =
        when (code) {
            "auto" -> "自动判断"
            else -> BrowserTranslate.targetLabel(code)
        }

    private fun pickSource() {
        val codes = ArrayList<String>()
        val labels = ArrayList<String>()
        codes.add("auto")
        labels.add("自动判断")
        for (item in BrowserTranslate.targets) {
            codes.add(item.first)
            labels.add(item.second)
        }
        val current = codes.indexOf(BrowserStore.translateFrom).coerceAtLeast(0)
        NbUi.show(
            this,
            MaterialAlertDialogBuilder(this)
                .setTitle("源语言")
                .setSingleChoiceItems(labels.toTypedArray(), current) { dialog, which ->
                    BrowserStore.translateFrom = codes[which]
                    dialog.dismiss()
                    recreate()
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private fun pickTarget() {
        val labels = BrowserTranslate.targets.map { it.second }.toTypedArray()
        val current = BrowserTranslate.targets.indexOfFirst { it.first == BrowserStore.translateTo }.coerceAtLeast(0)
        NbUi.show(
            this,
            MaterialAlertDialogBuilder(this)
                .setTitle("翻译成")
                .setSingleChoiceItems(labels, current) { dialog, which ->
                    val code = BrowserTranslate.targets[which].first
                    BrowserStore.translateTo = code
                    dialog.dismiss()
                    recreate()
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    companion object {
        const val EXTRA_URL = "translate_url"
        const val EXTRA_TITLE = "translate_title"
    }
}