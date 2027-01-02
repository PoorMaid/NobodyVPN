package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi

class BrowserAiActivity : BrowserPageActivity() {

    override val pageTitle: String = "AI 设置"

    private var resultView: TextView? = null

    private var statusView: TextView? = null

    private var input: EditText? = null

    private var busy = false

    override fun onPageCreate() {
        section("当前状态", "通道与开关随时可以换，改了立即生效")
        row(
            "正在使用的通道",
            "内置 AI 不需要密钥；自有密钥优先于内置通道",
            BrowserAi.channelName() + if (BrowserAi.ready()) " · 可用" else " · 不可用",
        ) { pickProvider() }
        switchRow(
            "显示 AI 悬浮球",
            "默认关闭；打开后网页右下角出现悬浮球，功能本身仍然保留",
            BrowserStore.aiFabVisible,
        ) { checked ->
            BrowserStore.aiFabVisible = checked
            toast(if (checked) "已显示悬浮球，回到网页即可看到" else "已隐藏悬浮球")
        }
        row("打开 AI 助手", "完整对话页，能读当前网页、能改页面") {
            startActivity(android.content.Intent(this, BrowserAiAssistantActivity::class.java))
        }

        section("通道选择", "内置 AI 免密钥、开箱可用；想更稳可以填自己的密钥")
        row("AI 服务提供商", "决定用内置 AI 还是自己的大模型服务", BrowserAi.providerName()) { pickProvider() }

        if (BrowserStore.aiProvider == "builtin") {
            section("内置 AI", "在后台跑一个隐藏页面替你提问，不占前台；关闭浏览器即消失，不常驻")
            row("内置站点", "第三方对话站点，改版可能失效，可换成你常用的站点", BrowserUrl.hostOf(BrowserStore.aiWebUrl).ifBlank { "默认站点" }) { editWebUrl() }
            switchRow(
                "启用内置 AI",
                "关掉后内置 AI 不再运行，任何后台页面都会立即销毁",
                BrowserStore.aiWebEnabled,
            ) { checked ->
                BrowserStore.aiWebEnabled = checked
                if (!checked) BrowserAiWeb.detach(force = true)
                toast(if (checked) "已启用内置 AI" else "已关闭内置 AI，后台页面已销毁")
            }
            row("测试内置通道", "先看站点是否打得开，再实测一次真实回答", "开始") { testBuiltin() }
            row("实测回答", "真发一句话过去，验证注入与读取是否有效", "发一句") { liveCheck() }
            hint("内置 AI 依赖公开对话站点，属于免费通道；需要稳定长文能力时，建议在下面填自己的密钥。")
        }

        if (BrowserAi.kind() == BrowserAi.KIND_API || BrowserStore.aiProvider == "custom" || BrowserStore.aiProvider == "deepseek" ||
            BrowserStore.aiProvider == "openai" || BrowserStore.aiProvider == "moonshot" || BrowserStore.aiProvider == "zhipu"
        ) {
            section("自有密钥", "密钥只存在本机，不会上传到别处")
            row("接口地址", if (BrowserAi.baseUrl().isBlank()) "还没填" else BrowserAi.baseUrl()) { editBase() }
            row("密钥", if (BrowserStore.aiKey.isBlank()) "还没填" else mask(BrowserStore.aiKey)) { editKey() }
            row("模型名", BrowserAi.modelName().ifBlank { "还没填" }) { editModel() }
        }

        section("回答风格")
        row("AI 提示词", "决定它的回答风格和身份", if (BrowserStore.aiPrompt.isBlank()) "默认" else "已自定义") { editPrompt() }

        section("试一试", "会带上当前网页正文一起发过去")
        val editor = EditText(this)
        editor.hint = "问点什么，比如：帮我总结这篇、这页讲了什么、列出重点"
        editor.setTextColor(NbPalette.textPrimary(this))
        editor.setHintTextColor(NbPalette.textSecondary(this))
        editor.textSize = 13f
        editor.minLines = 2
        editor.maxLines = 6
        editor.setPadding(dp(12), dp(10), dp(12), dp(10))
        pageBody.addView(
            editor,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        input = editor

        button("用当前网页问它") { ask(editor.text.toString().trim()) }
        button("总结当前网页") { ask("把这一页的要点总结成 5 条以内，每条一句话。") }
        button("讲讲这页在说什么") { ask("用大白话解释这一页主要在讲什么，适合给完全不懂的人听。") }

        section("执行权限", "默认全部放开：说了就做，不用每次点允许")
        switchRow(
            "权限全部放开",
            "AI 可以直接点、输入、执行脚本、跳转页面、改浏览器开关、下载与复制，不再逐项申请",
            BrowserStore.aiFullPower,
        ) { checked ->
            BrowserStore.aiFullPower = checked
            toast(if (checked) "已全部放开，AI 可以直接动手" else "已改为分项控制")
            recreate()
        }
        if (!BrowserStore.aiFullPower) {
            switchRow("操作页面", "点击、输入、滚动、改文字、删元素、改数值", BrowserStore.aiAllowDom) { checked ->
                BrowserStore.aiAllowDom = checked
            }
            switchRow("执行脚本", "在页面里跑任意 JavaScript，能做页面上其它工具做不到的事", BrowserStore.aiAllowScript) { checked ->
                BrowserStore.aiAllowScript = checked
            }
            switchRow("跳转与标签", "打开新地址、返回、前进、刷新、新标签页、切电脑版", BrowserStore.aiAllowNav) { checked ->
                BrowserStore.aiAllowNav = checked
            }
            switchRow("改浏览器设置", "缩放、广告拦截、无图模式、深色、第三方 Cookie、DNT", BrowserStore.aiAllowSettings) { checked ->
                BrowserStore.aiAllowSettings = checked
            }
            switchRow("下载与剪贴板", "把当前页面交给下载器、往剪贴板写文字", BrowserStore.aiAllowClipboard) { checked ->
                BrowserStore.aiAllowClipboard = checked
            }
            switchRow(
                "动手前问我一次",
                "只有分项控制模式下才生效；放松管可以关掉",
                BrowserStore.aiConfirmWrites,
            ) { checked -> BrowserStore.aiConfirmWrites = checked }
        }
        row("恢复全部放开", "一键把上面所有权限打开，并关掉逐次确认", "恢复") {
            BrowserStore.aiFullPower = true
            BrowserStore.aiAllowDom = true
            BrowserStore.aiAllowScript = true
            BrowserStore.aiAllowNav = true
            BrowserStore.aiAllowSettings = true
            BrowserStore.aiAllowClipboard = true
            BrowserStore.aiConfirmWrites = false
            toast("已恢复全部放开")
            recreate()
        }

        section("回答")
        val status = TextView(this)
        status.textSize = 12f
        status.setTextColor(NbPalette.textSecondary(this))
        status.text = if (BrowserAi.ready()) {
            "已就绪：" + BrowserAi.channelName() + if (BrowserAi.kind() == BrowserAi.KIND_API) " · " + BrowserAi.modelName() else ""
        } else {
            "AI 当前不可用，先在上面选一个通道。"
        }
        pageBody.addView(status, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        statusView = status

        val answer = TextView(this)
        answer.textSize = 13.5f
        answer.setTextColor(NbPalette.textPrimary(this))
        answer.setTextIsSelectable(true)
        answer.setPadding(dp(2), dp(8), dp(2), dp(8))
        answer.text = ""
        pageBody.addView(answer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        resultView = answer

        button("复制回答") {
            val text = resultView?.text?.toString().orEmpty()
            if (text.isBlank()) {
                toast("还没有回答")
                return@button
            }
            val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.setPrimaryClip(ClipData.newPlainText("ai", text))
            toast("已复制")
        }
    }

    override fun onDestroy() {
        BrowserAiWeb.detach()
        super.onDestroy()
    }

    private fun editWebUrl() {
        inputDialog(
            "内置站点",
            "填一个能对话的网页地址。内置 AI 会在后台打开它并自动提问，换站点后建议先测试一次。",
            BrowserStore.aiWebUrl,
            "https://chatgpt.ai",
            InputType.TYPE_TEXT_VARIATION_URI,
        ) { text ->
            val clean = text.trim()
            BrowserStore.aiWebUrl = clean
            BrowserAiWeb.detach(force = true)
            toast(if (clean.isBlank()) "已恢复默认站点" else "已保存站点")
            recreate()
        }
    }

    private fun testBuiltin() {
        if (!BrowserStore.aiWebEnabled) {
            toast("先打开「启用内置 AI」")
            return
        }
        statusView?.text = "正在加载内置站点，第一次会慢一点…"
        resultView?.text = ""
        BrowserAiWeb.attach(pageRoot)
        BrowserAiWeb.warmUp()
        NbUi.postDelayedAlive(this, 2600L) {
            BrowserAiWeb.test { ok, text ->
                NbUi.postAlive(this) {
                    statusView?.text = if (ok) "站点已打开 · " + text else "站点打不开：" + text
                    if (ok) resultView?.text = "站点可访问，点下面「实测回答」会真发一句过去。"
                }
            }
        }
    }

    private fun liveCheck() {
        if (!BrowserStore.aiWebEnabled) {
            toast("先打开「启用内置 AI」")
            return
        }
        if (busy) {
            toast("上一条还在等回复")
            return
        }
        busy = true
        statusView?.text = "正在实测内置通道：写入问题 → 点发送 → 等回答…"
        resultView?.text = ""
        BrowserAiWeb.attach(pageRoot)
        BrowserAiWeb.ask("用一句话说明你已收到这条消息。") { ok, text ->
            NbUi.postAlive(this) {
                busy = false
                if (isFinishing) return@postAlive
                statusView?.text = if (ok) "内置通道实测通过" else "内置通道没通过：" + text
                resultView?.text = text
            }
        }
    }

    private fun mask(key: String): String {
        val clean = key.trim()
        if (clean.length <= 8) return "已填写"
        return clean.take(4) + "…" + clean.takeLast(4)
    }

    private fun pickProvider() {
        val choices = BrowserAi.providers.map { provider ->
            NbSheet.Choice(provider.name, providerSubtitle(provider))
        }
        val index = BrowserAi.providers.indexOfFirst { it.id == BrowserStore.aiProvider }.coerceAtLeast(0)
        NbSheet.showChoice(this, "AI 服务提供商", "内置 AI 免密钥、开箱可用；有密钥时可选自己的服务", choices, index) { which ->
            val provider = BrowserAi.providers.getOrNull(which) ?: return@showChoice
            BrowserStore.aiProvider = provider.id
            if (provider.id == "builtin") BrowserStore.aiWebEnabled = true
            if (provider.base.isNotBlank()) BrowserStore.aiBaseUrl = provider.base
            if (provider.model.isNotBlank()) BrowserStore.aiModel = provider.model
            if (provider.id != "builtin") BrowserAiWeb.detach(force = true)
            recreate()
        }
    }

    private fun providerSubtitle(provider: BrowserAi.Provider): String = when (provider.id) {
        "builtin" -> "免密钥 · 默认 · 后台隐藏网页替你提问"
        "none" -> "彻底关闭 AI，悬浮球与助手都不再响应"
        "custom" -> "自己填接口地址、密钥与模型名"
        else -> provider.model.ifBlank { "需要填密钥" }
    }

    private fun editBase() {
        inputDialog(
            "接口地址",
            "填到 /v1 这一层就够，程序会自动补 /chat/completions。中转站也可以填自己的地址。",
            BrowserStore.aiBaseUrl,
            "https://api.deepseek.com/v1",
            InputType.TYPE_TEXT_VARIATION_URI,
        ) { text ->
            BrowserStore.aiBaseUrl = text.trim()
            recreate()
        }
    }

    private fun editKey() {
        inputDialog(
            "密钥",
            "只保存在手机本地，不会上传到别处。换服务商要一起换密钥。",
            BrowserStore.aiKey,
            "sk-...",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
        ) { text ->
            BrowserStore.aiKey = text.trim()
            recreate()
        }
    }

    private fun editModel() {
        inputDialog(
            "模型名",
            "要和这个服务商实际提供的名字一致，写错会报 404。",
            BrowserStore.aiModel,
            "deepseek-chat",
            InputType.TYPE_CLASS_TEXT,
        ) { text ->
            BrowserStore.aiModel = text.trim()
            recreate()
        }
    }

    private fun editPrompt() {
        NbSheet.showInput(
            this,
            "AI 提示词",
            "决定它的回答风格和身份，留空恢复默认",
            BrowserStore.aiPrompt.ifBlank { BrowserAi.defaultPrompt },
            "你是网页阅读助手…",
            multiline = true,
        ) { text ->
            BrowserStore.aiPrompt = text.trim()
            recreate()
        }
    }

    private fun inputDialog(
        title: String,
        tip: String,
        value: String,
        hint: String,
        type: Int,
        onSave: (String) -> Unit,
    ) {
        NbSheet.showInput(
            this,
            title,
            tip,
            value,
            hint,
            password = type == (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD),
            multiline = false,
        ) { text -> onSave(text) }
    }

    private fun ask(question: String) {
        if (busy) {
            toast("上一条还在等回复")
            return
        }
        if (!BrowserAi.ready()) {
            toast("AI 当前不可用，先选内置 AI 或填入密钥")
            return
        }
        if (BrowserAi.kind() == BrowserAi.KIND_BUILTIN && !BrowserAiWeb.isReady()) {
            BrowserAiWeb.attach(pageRoot)
        }
        if (question.isBlank()) {
            toast("先写一句要问的")
            return
        }
        busy = true
        statusView?.text = "正在读取当前网页…"
        resultView?.text = ""
        BrowserAi.pageContext { context ->
            NbUi.postAlive(this) {
                if (isFinishing) return@postAlive
                statusView?.text = "已读取 " + context.length + " 字网页内容，正在等模型回答…"
                if (context.isBlank()) statusView?.text = "没读到网页正文，只按你的问题回答。"
            }
            BrowserAi.ask(question, context) { ok, text ->
                NbUi.postAlive(this) {
                    busy = false
                    if (isFinishing) return@postAlive
                    resultView?.text = text
                    statusView?.text = if (ok) {
                        "回答完成 · " + BrowserAi.channelName()
                    } else {
                        "没成功：" + text
                    }
                }
            }
        }
    }
}