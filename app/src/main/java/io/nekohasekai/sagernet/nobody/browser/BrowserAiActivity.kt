package io.nekohasekai.sagernet.nobody.browser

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
            "关掉后网页右下角不再出现悬浮球，功能本身仍然保留",
            !BrowserStore.aiFabHidden,
        ) { checked ->
            BrowserStore.aiFabHidden = !checked
            toast(if (checked) "已显示悬浮球，回到网页即可看到" else "已隐藏悬浮球")
        }
        row("打开 AI 助手", "完整对话页，能读当前网页、能改页面") {
            startActivity(android.content.Intent(this, BrowserAiAssistantActivity::class.java))
        }

        section("通道选择", "内置 AI 免密钥、开箱可用；想更稳可以填自己的密钥")
        row("AI 服务提供商", "决定用内置 AI 还是自己的大模型服务", BrowserAi.providerName()) { pickProvider() }

        if (BrowserAi.kind() == BrowserAi.KIND_BUILTIN) {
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
            row("测试内置通道", "发一句「你好」，看站点是否还能正常回答") { testBuiltin() }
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

        section("页面能力", "决定它是只读，还是可以动手改页面")
        switchRow(
            "允许 AI 操作页面",
            "打开后 AI 才能点击、输入、滚动、执行脚本；关着只能读",
            BrowserStore.aiAllowDom,
        ) { checked ->
            BrowserStore.aiAllowDom = checked
            toast(if (checked) "已允许改页面" else "已收回改页面权限，只能读")
        }
        switchRow(
            "改页面前请求确认",
            "每次点击、输入、滚动前都先问你一次，避免误操作",
            BrowserStore.aiConfirmWrites,
        ) { checked -> BrowserStore.aiConfirmWrites = checked }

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
        statusView?.text = "正在测试内置通道，第一次会加载站点，约十几秒…"
        resultView?.text = ""
        BrowserAiWeb.attach(pageRoot)
        BrowserAiWeb.test { ok, text ->
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                statusView?.text = if (ok) "内置通道可用" else "内置通道不可用：" + text
                if (ok) resultView?.text = text
            }
        }
    }

    private fun mask(key: String): String {
        val clean = key.trim()
        if (clean.length <= 8) return "已填写"
        return clean.take(4) + "…" + clean.takeLast(4)
    }

    private fun pickProvider() {
        val labels = BrowserAi.providers.map { it.name }.toTypedArray()
        val index = BrowserAi.providers.indexOfFirst { it.id == BrowserStore.aiProvider }.coerceAtLeast(0)
        NbUi.show(
            this,
            MaterialAlertDialogBuilder(this)
                .setTitle("AI 服务提供商")
                .setSingleChoiceItems(labels, index) { dialog, which ->
                    val provider = BrowserAi.providers[which]
                    BrowserStore.aiProvider = provider.id
                    if (provider.id == "builtin") BrowserStore.aiWebEnabled = true
                    if (provider.base.isNotBlank()) BrowserStore.aiBaseUrl = provider.base
                    if (provider.model.isNotBlank()) BrowserStore.aiModel = provider.model
                    dialog.dismiss()
                    if (provider.id != "builtin") BrowserAiWeb.detach(force = true)
                    recreate()
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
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
        val editor = EditText(this)
        editor.setText(BrowserStore.aiPrompt.ifBlank { BrowserAi.defaultPrompt })
        editor.setTextColor(NbPalette.textPrimary(this))
        editor.setHintTextColor(NbPalette.textSecondary(this))
        editor.textSize = 13f
        editor.minLines = 4
        editor.maxLines = 10
        editor.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        editor.setPadding(dp(12), dp(10), dp(12), dp(10))
        val wrap = LinearLayout(this)
        wrap.setPadding(dp(8), dp(4), dp(8), dp(4))
        wrap.addView(editor, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        NbUi.show(
            this,
            MaterialAlertDialogBuilder(this)
                .setTitle("AI 提示词")
                .setView(wrap)
                .setNeutralButton("恢复默认") { _, _ ->
                    BrowserStore.aiPrompt = ""
                    recreate()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("保存") { _, _ ->
                    BrowserStore.aiPrompt = editor.text.toString().trim()
                    recreate()
                }
        )
    }

    private fun inputDialog(
        title: String,
        tip: String,
        value: String,
        hint: String,
        type: Int,
        onSave: (String) -> Unit,
    ) {
        val editor = NbB.input(this, hint, value)
        editor.setText(value)
        editor.inputType = type
        val wrap = LinearLayout(this)
        wrap.setPadding(dp(8), dp(4), dp(8), dp(4))
        wrap.addView(editor, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        NbUi.show(
            this,
            MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setMessage(tip)
                .setView(wrap)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("保存") { _, _ -> onSave(editor.text.toString()) }
        )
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
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                statusView?.text = "已读取 " + context.length + " 字网页内容，正在等模型回答…"
                if (context.isBlank()) statusView?.text = "没读到网页正文，只按你的问题回答。"
            }
            BrowserAi.ask(question, context) { ok, text ->
                runOnUiThread {
                    busy = false
                    if (isFinishing) return@runOnUiThread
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