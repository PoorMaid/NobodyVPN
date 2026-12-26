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
        section("服务", "选一家能直连的大模型服务，密钥只存在本机")
        row("AI 服务提供商", "填地址、密钥、模型名后就能用", BrowserAi.providerName()) { pickProvider() }
        row("接口地址", if (BrowserAi.baseUrl().isBlank()) "还没填" else BrowserAi.baseUrl()) { editBase() }
        row("密钥", if (BrowserStore.aiKey.isBlank()) "还没填" else mask(BrowserStore.aiKey)) { editKey() }
        row("模型名", BrowserAi.modelName().ifBlank { "还没填" }) { editModel() }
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

        section("回答")
        val status = TextView(this)
        status.textSize = 12f
        status.setTextColor(NbPalette.textSecondary(this))
        status.text = if (BrowserAi.ready()) "已就绪：" + BrowserAi.providerName() + " · " + BrowserAi.modelName()
        else "还没配置好，先去上面选提供商并填密钥。"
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
                    if (provider.base.isNotBlank()) BrowserStore.aiBaseUrl = provider.base
                    if (provider.model.isNotBlank()) BrowserStore.aiModel = provider.model
                    dialog.dismiss()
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
        val editor = EditText(this)
        editor.setText(value)
        editor.hint = hint
        editor.setTextColor(NbPalette.textPrimary(this))
        editor.setHintTextColor(NbPalette.textSecondary(this))
        editor.textSize = 13f
        editor.inputType = type
        editor.setPadding(dp(12), dp(10), dp(12), dp(10))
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
            toast("先配置 AI 服务提供商与密钥")
            return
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
                        "回答完成 · " + BrowserAi.providerName() + " · " + BrowserAi.modelName()
                    } else {
                        "没成功：" + text
                    }
                }
            }
        }
    }
}