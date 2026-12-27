package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.graphics.Typeface
import android.text.InputType
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.setPadding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserAiAssistantActivity : BrowserPageActivity() {

    override val pageTitle: String = "AI 助手"

    private lateinit var inputBox: EditText
    private lateinit var outputBox: TextView
    private var running = false
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

    override fun onPageCreate() {
        if (BrowserStore.aiWebEnabled) BrowserAiWeb.attach(pageRoot)

        section("通道", "有密钥用密钥，没有就用内置免费通道")
        row(
            "当前的通道",
            "API 密钥优先；没有配置时走内置网页通道",
            BrowserAi.channelName(),
        ) { startActivity(Intent(this, BrowserAiActivity::class.java)) }

        switchRow(
            "内置免费通道",
            "后台开一个隐藏网页替你提问，不需要密钥（实验性）",
            BrowserStore.aiWebEnabled,
        ) { checked ->
            BrowserStore.aiWebEnabled = checked
            if (checked) {
                BrowserAiWeb.attach(pageRoot)
                toast("已启动，第一次提问会加载站点")
            } else {
                BrowserAiWeb.detach(force = true)
                toast("已关闭内置通道")
            }
        }

        var linkConfirm: (() -> Unit)? = null

        switchRow(
            "允许 AI 操作页面",
            "打开后 AI 才能点击、输入、滚动、执行脚本；关着只能读",
            BrowserStore.aiAllowDom,
        ) { checked ->
            BrowserStore.aiAllowDom = checked
            toast(if (checked) "已允许改页面（实验性）" else "已收回改页面权限，只能读")
            linkConfirm?.invoke()
        }

        val confirmToggle = switchRow(
            "改页面前请求确认",
            if (BrowserStore.aiAllowDom) {
                "AI 每次点击、输入、滚动前都先问你一次，避免误操作"
            } else {
                "要先打开上面那一项，这里才有意义"
            },
            BrowserStore.aiConfirmWrites,
        ) { checked ->
            BrowserStore.aiConfirmWrites = checked
        }

        linkConfirm = {
            val allowed = BrowserStore.aiAllowDom
            confirmToggle.isEnabled = allowed
            confirmToggle.alpha = if (allowed) 1f else 0.42f
        }
        linkConfirm?.invoke()

        row("内置站点", "站点结构变了可以换一个同类站点", BrowserStore.aiWebUrl) { editWebUrl() }

        button("测试内置通道") { testChannel() }

        row("AI 服务设置", "密钥、模型、提示词都在这里", "打开") {
            startActivity(Intent(this, BrowserAiActivity::class.java))
        }

        section("指令", "AI 会先读页面，再决定用哪个工具")
        inputBox = EditText(this)
        inputBox.hint = "例如：把页面里的下载按钮点开，或者总结这一页讲了什么"
        inputBox.setTextColor(NbPalette.textPrimary(this))
        inputBox.setHintTextColor(NbPalette.subOn(this))
        inputBox.textSize = 15f
        inputBox.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
        inputBox.setPadding(dp(14))
        inputBox.minLines = 2
        inputBox.maxLines = 5
        inputBox.gravity = android.view.Gravity.TOP or android.view.Gravity.START
        inputBox.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        inputBox.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION
        pageBody.addView(
            inputBox,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4)
                bottomMargin = dp(10)
            },
        )

        button("让 AI 执行") { runTask() }

        button("历史记录") { showHistory() }

        section("执行过程", "每一行都是一步，工具调用与结果都会列出来")
        outputBox = TextView(this)
        outputBox.setTextColor(NbPalette.textPrimary(this))
        outputBox.textSize = 13f
        outputBox.typeface = Typeface.MONOSPACE
        outputBox.setTextIsSelectable(true)
        outputBox.setLineSpacing(dp(4).toFloat(), 1f)
        outputBox.text = "还没有执行。上面写好指令，点「让 AI 执行」，每一步都会在这里列出来。"
        pageBody.addView(
            outputBox,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            },
        )

        hint("这个功能是实验性的：内置通道靠网页里的输入框与回答区域工作，站点改版可能失效，换一个同类站点即可；API 通道更稳，建议长期用 API。")
    }

    override fun onDestroy() {
        BrowserAiAgent.cancel()
        BrowserAiWeb.detach()
        super.onDestroy()
    }

    private fun editWebUrl() {
        val box = EditText(this)
        box.setText(BrowserStore.aiWebUrl)
        box.setSingleLine(true)
        box.setPadding(dp(16))
        box.setTextColor(NbPalette.textPrimary(this))
        MaterialAlertDialogBuilder(this)
            .setTitle("内置站点地址")
            .setMessage("填一个能直接对话的 AI 网页，例如你常用的镜像站")
            .setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val text = box.text.toString().trim()
                if (text.isBlank()) return@setPositiveButton
                val normalized = if (text.startsWith("http")) text else "https://" + text
                BrowserStore.aiWebUrl = normalized
                BrowserAiWeb.detach(force = true)
                toast("已保存，下次提问会用新站点")
            }
            .show()
    }

    private fun testChannel() {
        if (!BrowserStore.aiWebEnabled) {
            toast("先把内置免费通道打开")
            return
        }
        BrowserAiWeb.attach(pageRoot)
        toast("正在加载站点…")
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            BrowserAiWeb.test { ok, text ->
                NbUi.post { toast(if (ok) "通了 · " + text else "没通 · " + text) }
            }
        }, 3500L)
    }

    private fun runTask() {
        if (running) {
            toast("还在跑，等这一步结束")
            return
        }
        val task = inputBox.text.toString().trim()
        if (task.isEmpty()) {
            toast("先写一句要让 AI 做什么")
            return
        }
        if (!BrowserAiAgent.available()) {
            outputBox.text = "没有可用通道，这次没有执行。\n\n1) 最稳：点上面「AI 服务设置」，填 API 密钥\n2) 或者打开「内置免费通道」，靠网页自动替你提问（实验性）\n\n配置完成后，返回本页执行指令。"
            toast("当前无可用通道，详情见下方说明")
            return
        }
        running = true
        outputBox.text = ""
        append("开始：" + task)
        BrowserAiAgent.run(
            task,
            onEvent = { line -> NbUi.post { append(line) } },
            onConfirm = { name, args, reply ->
                NbUi.post {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("AI 想执行 " + name)
                        .setMessage(args.toString().take(600))
                        .setNegativeButton("拒绝") { _, _ -> reply(false) }
                        .setPositiveButton("允许") { _, _ -> reply(true) }
                        .setCancelable(false)
                        .show()
                }
            },
        ) { ok, text ->
            NbUi.post {
                running = false
                append(if (ok) "完成：\n" + text else "失败：" + text)
                BrowserStore.addAiHistory(task, text, ok)
            }
        }
    }

    private fun append(line: String) {
        outputBox.append(line + "\n\n")
    }

    private fun showHistory() {
        val list = BrowserStore.aiHistory()
        if (list.isEmpty()) {
            toast("还没有历史记录")
            return
        }
        val labels = list.map { entry ->
            timeFormat.format(Date(entry.at)) + " · " + (if (entry.ok) "" else "失败 ") + entry.task.take(24)
        }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("历史记录（${list.size}）")
            .setItems(labels) { _, which -> showHistoryEntry(list[which]) }
            .setNeutralButton("清空全部") { _, _ ->
                BrowserStore.clearAiHistory()
                toast("已清空 AI 历史")
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showHistoryEntry(entry: AiHistoryEntry) {
        MaterialAlertDialogBuilder(this)
            .setTitle(entry.task)
            .setItems(arrayOf("回看这条", "删除这条")) { _, which ->
                if (which == 0) {
                    inputBox.setText(entry.task)
                    outputBox.text = ""
                    append("回看：" + entry.task)
                    append(if (entry.ok) "完成：\n" + entry.result else "失败：" + entry.result)
                } else {
                    BrowserStore.deleteAiHistory(setOf(entry.id))
                    toast("已删除这条记录")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }
}