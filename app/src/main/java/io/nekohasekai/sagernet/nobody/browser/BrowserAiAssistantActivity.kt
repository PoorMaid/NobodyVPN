package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.HistoryEntry
import io.nekohasekai.sagernet.nobody.data.AiHistoryEntry
import io.nekohasekai.sagernet.nobody.data.BrowserStore
import android.content.Intent
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.setPadding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbAiFs
import io.nekohasekai.sagernet.nobody.core.NbPriv
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserAiAssistantActivity : BrowserPageActivity() {

    override val pageTitle: String = "AI 助手"

    private lateinit var inputBox: EditText
    private lateinit var outputBox: TextView
    private var running = false
    private var probeText = ""
    private var logTask = ""
    private var logAt = 0L
    private var channelPanel: FrameLayout? = null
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
            "免密钥接口",
            "直连接口出回答，不打开网页：nokeep、chagpt.ai、gpt.me、Pollinations 按顺序自动换",
            BrowserStore.aiHttpEnabled,
        ) { checked ->
            BrowserStore.aiHttpEnabled = checked
            toast(if (checked) "已开启免密钥接口" else "已关闭免密钥接口")
        }

        row("接口引擎", "点开逐个开关；关掉的不会再被使用", BrowserAiHttp.countText()) { pickEngines() }

        row("接口自检", "每个引擎真发一句「只回复两个字：在线」，显示耗时与回复", "") { pingEngines() }

        row("复制执行记录", "把下面整段执行过程复制到剪贴板，方便反馈定位", "") { copyLog() }

        switchRow(
            "网页备用通道",
            "接口全部失败时，后台开一个隐藏网页替你提问，不需要密钥",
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

        switchRow(
            "权限全部放开",
            "默认全开：AI 直接点、输入、执行脚本、跳转页面、改浏览器开关、下载与复制，不再逐次申请",
            BrowserStore.aiFullPower,
        ) { checked ->
            BrowserStore.aiFullPower = checked
            toast(if (checked) "已全部放开，AI 可以直接动手" else "已改为分项控制")
            recreate()
        }

        if (!BrowserStore.aiFullPower) {
            switchRow(
                "允许 AI 操作页面",
                "点击、输入、滚动、改文字、删元素、改数值",
                BrowserStore.aiAllowDom,
            ) { checked -> BrowserStore.aiAllowDom = checked }
            switchRow(
                "执行脚本与下载",
                "在页面里跑 JavaScript、把页面交给下载器、写剪贴板",
                BrowserStore.aiAllowScript && BrowserStore.aiAllowClipboard,
            ) { checked ->
                BrowserStore.aiAllowScript = checked
                BrowserStore.aiAllowClipboard = checked
            }
            switchRow(
                "跳转与改设置",
                "打开新地址、返回前进、新标签、缩放、广告拦截、无图、深色",
                BrowserStore.aiAllowNav && BrowserStore.aiAllowSettings,
            ) { checked ->
                BrowserStore.aiAllowNav = checked
                BrowserStore.aiAllowSettings = checked
            }
            switchRow(
                "动手前问我一次",
                "只有分项控制模式下才生效",
                BrowserStore.aiConfirmWrites,
            ) { checked -> BrowserStore.aiConfirmWrites = checked }
        }

        row("内置站点", "站点结构变了可以换一个同类站点", BrowserStore.aiWebUrl) { editWebUrl() }

        row(
            "备用站点",
            "内置站点失效时按顺序自动换下一个，一行一个地址；地址里写 %s 表示把问题直接带进网页",
            BrowserAiWeb.sites().size.toString() + " 个",
        ) { editFallbacks() }

        row("优先站点", "手动指定这一次先用哪个站点，不填则按列表顺序", BrowserAiWeb.currentUrl()) { pickSite() }

        switchRow(
            "自动换站点",
            "关闭后只用优先站点提问，不再自动试后面的站点",
            BrowserStore.aiWebAutoFallback,
        ) { checked ->
            BrowserStore.aiWebAutoFallback = checked
            toast(if (checked) "已开启自动换站点" else "已关闭，只使用优先站点")
        }

        row("通道页面", "就在这里显示内置通道正在用的那个网页，登录、过验证、手动对话都在同一页面", "") { openChannelPage() }

        row("通道体检", "启动、页面加载、输入框、发送按钮，最后真问一句，给可用或不可用的结论", "运行") { diagnoseChannel() }

        row("搜索引擎", "AI 联网搜索用哪个引擎，默认必应，也可以填自定义模板", AiSearch.engineLabel(AiSearch.currentEngine())) { pickEngine() }

        row("对话记忆", "走 API 密钥通道时自动记下每轮指令与结论，下一轮接着说", "查看/清空") { manageDialog() }

        row("AI 空间", "AI 自己的数据目录：可建文件夹、读写改文件、写记忆，换通道后照样衔接", NbAiFs.items(this, "").size.toString() + " 项") { openSpace("") }

        row("强锁管理", "刷新后自动重放的强锁记录，可逐条取消", BrowserAiLocks.forUrl(currentPageUrl()).size.toString() + " 条") { manageLocks() }

        switchRow(
            "显示执行浏览器",
            "把内部正在执行提问的那个网页放大显示在这里，可手动切站、登录或过验证",
            BrowserAiWeb.isLive(),
        ) { checked ->
            BrowserAiWeb.attach(pageRoot)
            BrowserAiWeb.showLive(checked)
            toast(if (checked) "已显示执行浏览器" else "已收起执行浏览器")
        }

        button("测试内置通道") { testChannel() }

        row("命令协议自检", "真发一次探测，检查当前 AI 是否按 {\"tool\":...} 的格式回命令", "运行") { runProbe() }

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

        button("停止当前任务", danger = true) {
            if (!running) {
                toast("现在没有在跑的任务")
                return@button
            }
            BrowserAiAgent.cancel()
            append("! 已请求停止，等当前这一步结束")
        }

        button("复制全部执行过程") { copyLog() }

        button("历史记录") { showHistory() }

        section("执行过程", "每一行都是一步，工具调用与结果都会列出来，可整段复制")
        button("继续上次任务") { resumeTask() }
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

        if (BrowserAiLive.running) {
            running = true
            outputBox.text = BrowserAiLive.dump()
            BrowserAiLive.attach { line ->
                NbUi.post {
                    if (running && aliveNow()) append(line)
                }
            }
            toast("上次的任务还在后台跑，进度已接上")
        }

        section("通道与能力", "执行前先确认通道可用，工具与权限一览")
        row("可用工具", "读页面、点按、输入、执行脚本、下载、改设置都在里面", BrowserAiTools.tools.size.toString() + " 个")
        row("当前通道", "密钥通道优先，没有密钥时用内置网页通道", BrowserAi.channelName())
        switchRow(
            "60 次来回上限",
            "默认关闭：不数来回次数，靠「连续无进展自动停」与停止按钮收尾；打开后每轮最多 60 次工具调用就停",
            BrowserStore.aiStepLimit,
        ) { checked ->
            BrowserStore.aiStepLimit = checked
            toast(if (checked) "已打开，每轮最多 60 次" else "已关闭，不限来回次数")
        }

        hint("内置通道靠网页里的输入框与回答区域工作，站点改版会失效，这时换 API 密钥通道最稳；执行过程可一键复制，卡住时点停止，或先跑「通道体检」看是通道问题还是页面问题。")
    }

    override fun onDestroy() {
        BrowserAiLive.attach(null)
        if (!BrowserAiLive.running) {
            BrowserAiAgent.cancel()
            BrowserAiWeb.detach()
        }
        super.onDestroy()
    }

    override val backGlyph: String = "−"

    private fun aliveNow(): Boolean = !isFinishing && !isDestroyed

    private fun minimize() {
        BrowserAiLive.attach(null)
        toast("已最小化，AI 继续在后台跑，点网页右下角的 AI 球回来")
        finish()
    }

    private fun editWebUrl() {
        NbSheet.showInput(
            this,
            "内置站点地址",
            "填一个能直接对话的 AI 网页，例如你常用的镜像站",
            BrowserStore.aiWebUrl,
            "https://…",
        ) { text ->
            val clean = text.trim()
            if (clean.isBlank()) {
                toast("地址不能为空")
                return@showInput
            }
            val normalized = if (clean.startsWith("http")) clean else "https://" + clean
            BrowserStore.aiWebUrl = normalized
            BrowserAiWeb.detach(force = true)
            toast("已保存，下次提问会用新站点")
            recreate()
        }
    }

    private fun editFallbacks() {
        NbSheet.showInput(
            this,
            "备用站点",
            "一行一个地址，内置站点失效时按顺序自动换；留空则只用内置站点",
            BrowserStore.aiWebFallbacks,
            "https://gpt.me/zh/chat",
        ) { text ->
            BrowserStore.aiWebFallbacks = text
            BrowserAiWeb.detach(force = true)
            toast("已保存备用站点")
            recreate()
        }
    }

    private fun pickEngines() {
        val current = BrowserAiHttp.enabled().map { it.id }.toSet()
        val actions = ArrayList<NbSheet.Action>()
        for (engine in BrowserAiHttp.engines) {
            val on = current.contains(engine.id)
            actions.add(
                NbSheet.Action(
                    engine.label,
                    detail = engine.note,
                    checked = on,
                    onToggle = { value ->
                        val ids = BrowserAiHttp.enabled().map { it.id }.toMutableList()
                        if (value) {
                            if (!ids.contains(engine.id)) ids.add(engine.id)
                        } else {
                            ids.remove(engine.id)
                        }
                        BrowserStore.aiEngines = ids.joinToString(",")
                        toast(if (value) "已开启 " + engine.label else "已关闭 " + engine.label)
                        recreate()
                    },
                ) {},
            )
        }
        NbSheet.showMenu(this, "接口引擎", "开关逐个生效，顺序固定", actions)
    }

    private fun pingEngines() {
        toast("开始自检，最多等一分钟")
        BrowserAiHttp.ping { text ->
            NbSheet.showConfirm(this, "接口自检", text) {}
        }
    }

    private fun copyLog() {
        val body = outputBox.text.toString()
        val text = if (body.isBlank()) body else {
            "任务：" + logTask + "\n时间：" + timeFormat.format(Date(logAt)) + "\n版本：" + io.nekohasekai.sagernet.BuildConfig.VERSION_NAME + "\n\n" + body
        }
        if (text.isBlank()) {
            toast("执行记录还是空的")
            return
        }
        val manager = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        manager.setPrimaryClip(android.content.ClipData.newPlainText("nobody-ai-log", text))
        toast("执行记录已复制")
    }

    private fun pickSite() {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(
            NbSheet.Action("按列表顺序（自动）", detail = BrowserStore.aiWebManual.ifBlank { "当前" }) {
                BrowserAiWeb.resetManual()
                toast("已恢复按列表顺序")
                recreate()
            },
        )
        val free = BrowserAiSites.free()
        for (item in free) {
            val inUse = BrowserAiWeb.currentUrl().let { cur -> BrowserUrl.hostOf(cur).contains(item.host) }
            actions.add(
                NbSheet.Action(item.name + " · 免登录", section = "免登录站点", detail = if (inUse) "使用中 · " + item.note else item.note) {
                    switchTo(item.url)
                },
            )
        }
        for (item in BrowserAiSites.presets.filter { it.login }) {
            val inUse = BrowserAiWeb.currentUrl().let { cur -> BrowserUrl.hostOf(cur).contains(item.host) }
            actions.add(
                NbSheet.Action(item.name + " · 需登录", section = "需登录站点", detail = if (inUse) "使用中 · " + item.note else item.note) {
                    switchTo(item.url)
                },
            )
        }
        for (item in BrowserAiWeb.sites()) {
            if (BrowserAiSites.byHost(item) != null) continue
            actions.add(
                NbSheet.Action(item, section = "自定义站点", detail = if (BrowserAiWeb.currentUrl() == item) "使用中" else null) {
                    switchTo(item)
                },
            )
        }
        NbSheet.showMenu(this, "优先站点", "选一个站点，这次先用它提问；切换会立即生效", actions, searchable = true)
    }

    private fun switchTo(url: String) {
        BrowserStore.aiWebManual = url
        BrowserAiWeb.pickSite(url)
        BrowserAiWeb.showLive(BrowserAiWeb.isLive())
        toast("已切到 " + BrowserAiSites.label(url))
        if (channelPanel != null) {
            closeChannelPanel()
            openChannelPage()
        } else {
            recreate()
        }
    }

    private fun openChannelPage() {
        if (!BrowserStore.aiWebEnabled) {
            toast("先打开「内置免费通道」，通道没启动就没有页面可看")
            return
        }
        BrowserAiWeb.attach(pageRoot)
        if (BrowserAiWeb.view() == null) {
            toast("通道页面还没建好，等两秒再点一次")
            return
        }
        val host = window.decorView.findViewById<ViewGroup>(android.R.id.content)
        val panel = channelPanel
        if (panel != null && panel.parent != null) {
            panel.bringToFront()
            return
        }
        val frame = FrameLayout(this)
        frame.setBackgroundColor(if (NbPalette.isNight(this)) 0xFF101114.toInt() else 0xFFF7F8FA.toInt())
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        val bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(12), dp(8), dp(12), dp(6))
        val back = TextView(this)
        back.text = "← 回到对话"
        back.textSize = 15f
        back.setTextColor(NbPalette.accent(this))
        back.setPadding(0, dp(6), dp(10), dp(6))
        back.setOnClickListener { closeChannelPanel() }
        bar.addView(back)
        val label = TextView(this)
        label.text = BrowserAiSites.label(BrowserAiWeb.currentUrl())
        label.textSize = 14f
        label.setTextColor(NbPalette.textPrimary(this))
        label.maxLines = 1
        label.ellipsize = android.text.TextUtils.TruncateAt.END
        bar.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val reload = TextView(this)
        reload.text = "刷新"
        reload.textSize = 14f
        reload.setTextColor(NbPalette.accent(this))
        reload.setPadding(dp(10), dp(6), dp(4), dp(6))
        reload.setOnClickListener { BrowserAiWeb.reload() }
        bar.addView(reload)
        val sites = TextView(this)
        sites.text = "换站"
        sites.textSize = 14f
        sites.setTextColor(NbPalette.accent(this))
        sites.setPadding(dp(10), dp(6), 0, dp(6))
        sites.setOnClickListener { pickSite() }
        bar.addView(sites)
        column.addView(bar)
        val box = FrameLayout(this)
        column.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        frame.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        channelPanel = frame
        host.addView(frame, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        BrowserAiWeb.moveTo(box)
    }

    private fun closeChannelPanel() {
        val panel = channelPanel ?: return
        BrowserAiWeb.moveBack(pageRoot)
        runCatching { (panel.parent as? ViewGroup)?.removeView(panel) }
        channelPanel = null
    }

    override fun onBackPressed() {
        if (channelPanel != null) {
            closeChannelPanel()
            return
        }
        if (running || BrowserAiLive.running) {
            minimize()
            return
        }
        super.onBackPressed()
    }

    private fun diagnoseChannel() {
        if (!BrowserStore.aiWebEnabled) {
            toast("先打开「网页备用通道」，通道没启动时体检没有意义")
            return
        }
        BrowserAiWeb.attach(pageRoot)
        outputBox.text = ""
        append("通道体检开始，会真问一句，最多等两分钟")
        toast("开始体检")
        BrowserAiWeb.checkup({ step -> NbUi.post { append(step) } }) { text ->
            NbUi.post {
                append(text.ifBlank { "通道没有返回任何结果" })
                probeText = text.ifBlank { "通道没有返回任何结果" }
                val actions = arrayListOf(
                    NbSheet.Action("复制结果", detail = "整段结果复制到剪贴板", onClick = { copyProbe() }),
                    NbSheet.Action("再测一次", onClick = { diagnoseChannel() }),
                    NbSheet.Action("打开通道页面", onClick = { openChannelPage() }),
                )
                val body = text.ifBlank {
                    "通道没有返回任何结果：页面可能还没加载完，或站点改版。先点「打开通道页面」确认能正常对话，再回来体检。"
                }
                NbSheet.showMenu(this, "通道体检结果", body, actions)
            }
        }
    }

    private fun currentPageUrl(): String = runCatching { DevtoolsAgent.web()?.url.orEmpty() }.getOrDefault("")

    private fun manageLocks() {
        val url = currentPageUrl()
        val host = BrowserAiLocks.hostOf(url)
        val list = BrowserAiLocks.forUrl(url)
        if (list.isEmpty()) {
            toast("当前站点没有强锁记录")
            return
        }
        val actions = ArrayList<NbSheet.Action>()
        for (row in list) {
            actions.add(
                NbSheet.Action(
                    "取消 " + row.optString("path"),
                    detail = "锁定值 " + row.opt("value"),
                    danger = true,
                ) {
                    BrowserAiLocks.forget(host, row.optString("path"))
                    toast("已取消这条强锁")
                    recreate()
                },
            )
        }
        actions.add(
            NbSheet.Action("取消本页全部强锁", detail = host, danger = true) {
                BrowserAiLocks.forgetHost(host)
                toast("已取消本页强锁")
                recreate()
            },
        )
        actions.add(
            NbSheet.Action("清空全部强锁", danger = true) {
                BrowserAiLocks.clear()
                toast("已清空全部强锁")
                recreate()
            },
        )
        NbSheet.showMenu(this, "强锁管理", BrowserAiLocks.summary(url), actions)
    }

    private fun manageDialog() {
        val text = runCatching {
            io.nekohasekai.sagernet.nobody.core.NbAiFs.dialogBrief(this, 20000)
        }.getOrDefault("")
        val actions = arrayListOf(
            NbSheet.Action("复制最近记录", detail = if (text.isBlank()) "还没有记录" else text.length.toString() + " 字", onClick = { copyText("对话记忆", text) }),
            NbSheet.Action("看最近一次", detail = "打开 dialog.md 片段", onClick = {
                val tail = if (text.length <= 1200) text else text.substring(text.length - 1200)
                NbSheet.showMenu(this, "最近一次对话", "memory/dialog.md", arrayListOf(
                    NbSheet.Action("复制这段", onClick = { copyText("对话记忆", tail) }),
                ))
            }),
            NbSheet.Action("清空对话记忆", danger = true, onClick = {
                NbSheet.showConfirm(this, "清空对话记忆", "会删除记忆文件里的对话记录，不动其他记忆。", "清空", "取消", true, null) {
                    toast(io.nekohasekai.sagernet.nobody.core.NbAiFs.dialogClear(this))
                }
            }),
        )
        NbSheet.showMenu(this, "对话记忆", if (text.isBlank()) "还没有记录，走 API 密钥跑一轮就会有" else "共 " + text.length + " 字", actions)
    }

    private fun pickEngine() {
        val actions = ArrayList<NbSheet.Action>()
        for (id in AiSearch.engineIds()) {
            actions.add(
                NbSheet.Action(
                    AiSearch.engineLabel(id),
                    detail = if (id == AiSearch.currentEngine()) "当前" else null,
                    checked = id == AiSearch.currentEngine(),
                    onClick = {
                        if (id == "custom") editSearchTemplate() else {
                            AiSearch.setEngine(id)
                            toast("已切到 " + AiSearch.engineLabel(id))
                            recreate()
                        }
                    },
                )
            )
        }
        NbSheet.showMenu(this, "搜索引擎", "AI 联网搜索用哪个引擎", actions)
    }

    private fun editSearchTemplate() {
        NbSheet.showInput(
            this,
            "自定义搜索模板",
            "把 {q} 换成搜索词占位，{page} 是页码，{offset} 是偏移；例如 https://www.bing.com/search?q={q}&first={offset}",
            BrowserStore.aiSearchCustom,
            "https://example.com/search?q={q}&page={page}",
            multiline = true,
        ) { input ->
            BrowserStore.aiSearchCustom = input.trim()
            AiSearch.setEngine("custom")
            toast(if (input.isBlank()) "模板为空，先别用自定义" else "已保存自定义模板")
            recreate()
        }
    }

    private fun openSpace(path: String) {
        val entries = NbAiFs.items(this, path)
        val actions = ArrayList<NbSheet.Action>()
        val up = if (path.contains("/")) path.substringBeforeLast("/") else ""
        if (path.isNotBlank()) {
            actions.add(NbSheet.Action("返回上级", detail = if (up.isBlank()) "根目录" else up, section = "导航", onClick = { openSpace(up) }))
        }
        actions.add(NbSheet.Action("新建文件", section = "操作", onClick = { newSpaceFile(path) }))
        actions.add(NbSheet.Action("新建文件夹", section = "操作", onClick = { newSpaceFolder(path) }))
        actions.add(NbSheet.Action("复制全文清单", detail = "把这一层内容复制到剪贴板", section = "操作", onClick = {
            copyText("AI 空间", NbAiFs.list(this, path))
        }))
        if (path.isBlank()) {
            actions.add(NbSheet.Action("恢复种子文件", detail = "补回教程与说明，已有文件不覆盖", section = "操作", onClick = { reseedSpace() }))
            actions.add(NbSheet.Action("清空 AI 空间", detail = "删除全部文件，含记忆与教程", section = "操作", danger = true, onClick = { wipeSpace() }))
        }
        for ((name, dir) in entries.take(40)) {
            val child = if (path.isBlank()) name else path + "/" + name
            if (dir) {
                actions.add(NbSheet.Action(name, detail = "目录 · 点进查看", section = "内容", onClick = { openSpace(child) }))
            } else {
                actions.add(NbSheet.Action(name, detail = "文件", section = "内容", onClick = { fileSpace(child, name) }))
            }
        }
        NbSheet.showMenu(this, if (path.isBlank()) "AI 空间" else "AI 空间 · " + path, NbAiFs.usage(this), actions, searchable = true)
    }

    private fun fileSpace(path: String, name: String) {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action("打开编辑", detail = "带保存，可只读", onClick = {
            val file = NbAiFs.resolve(this, path)
            if (file == null) toast("路径不合法") else startActivity(
                Intent(this, BrowserEditorActivity::class.java)
                    .putExtra(BrowserEditorActivity.EXTRA_PATH, file.absolutePath)
                    .putExtra(BrowserEditorActivity.EXTRA_TITLE, name)
            )
        }))
        actions.add(NbSheet.Action("查看内容", detail = "按行读，最多 200 行", onClick = {
            NbSheet.showMenu(this, name, NbAiFs.read(this, path, 1, 200), arrayListOf(
                NbSheet.Action("复制内容", onClick = { copyText(name, NbAiFs.read(this, path, 1, 0)) }),
            ))
        }))
        actions.add(NbSheet.Action("按行读", detail = "只看其中一段", onClick = {
            NbSheet.showInput(this, "按行读 " + name, "起始行与结束行，例如 20-60", "", "1-80", multiline = false) { input ->
                val range = input.trim()
                val from = range.substringBefore("-").trim().toIntOrNull() ?: 1
                val to = range.substringAfter("-", "").trim().toIntOrNull() ?: (from + 79)
                NbSheet.showMenu(this, name + " · " + from + "-" + to, NbAiFs.read(this, path, from, to), emptyList())
            }
        }))
        actions.add(NbSheet.Action("删除文件", detail = "不可恢复", danger = true, onClick = { deleteSpace(path, name) }))
        NbSheet.showMenu(this, name, "所在目录：" + path.substringBeforeLast("/", ""), actions)
    }

    private fun newSpaceFile(path: String) {
        NbSheet.showInput(this, "新建文件", "相对路径，可以带子目录，例如 notes/2027/计划.md", "", "notes/a.md", multiline = false) { input ->
            val name = input.trim()
            if (name.isBlank()) {
                toast("名字不能为空")
                return@showInput
            }
            val child = if (path.isBlank()) name else path + "/" + name
            val result = NbAiFs.write(this, child, "", false)
            toast(result)
            openSpace(path)
        }
    }

    private fun newSpaceFolder(path: String) {
        NbSheet.showInput(this, "新建文件夹", "相对路径，例如 notes/2027", "", "notes/2027", multiline = false) { input ->
            val name = input.trim()
            if (name.isBlank()) {
                toast("名字不能为空")
                return@showInput
            }
            val child = if (path.isBlank()) name else path + "/" + name
            toast(NbAiFs.mkdir(this, child))
            openSpace(path)
        }
    }

    private fun deleteSpace(path: String, name: String) {
        NbSheet.showConfirm(this, "删除 " + name, "文件会从 AI 空间直接删除，不能恢复。", "删除", "取消", true, null) {
            toast(NbAiFs.delete(this, path))
            openSpace(path.substringBeforeLast("/", ""))
        }
    }

    private fun reseedSpace() {
        io.nekohasekai.sagernet.nobody.core.NbTask.io {
            val result = NbAiFs.seedMissing(this)
            NbUi.post {
                toast(result)
                openSpace("")
            }
        }
    }

    private fun wipeSpace() {
        NbSheet.showConfirm(this, "清空 AI 空间", "会删除 AI 写的全部记忆、笔记、教程与脚本，不能恢复。", "清空", "取消", true, null) {
            io.nekohasekai.sagernet.nobody.core.NbTask.io {
                val result = NbAiFs.wipe(this)
                NbUi.post {
                    toast(result)
                    openSpace("")
                }
            }
        }
    }

    private fun copyText(label: String, text: String) {
        if (text.isBlank()) {
            toast("没有内容")
            return
        }
        runCatching {
            val board = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            board.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
            toast("已复制")
        }.onFailure { toast("复制失败：" + (it.message ?: "未知原因")) }
    }

    private fun resumeTask() {
        if (running) {
            toast("还在跑，等这一步结束")
            return
        }
        val last = BrowserStore.aiHistory().firstOrNull()
        if (last == null) {
            toast("还没有上次任务")
            return
        }
        inputBox.setText(last.task)
        runTask()
    }

    private fun runProbe() {
        if (!BrowserAiAgent.available()) {
            toast("先打开内置免费通道或填好 API 密钥")
            return
        }
        toast("正在探测…")
        BrowserAiAgent.probeProtocol { ok, text ->
            NbUi.post {
                probeText = text
                val actions = arrayListOf(
                    NbSheet.Action("复制原始输出", detail = "贴给技术支持或存进记录", onClick = { copyProbe() }),
                    NbSheet.Action("重新探测", onClick = { runProbe() }),
                )
                NbSheet.showMenu(this, if (ok) "命令协议正常" else "命令协议异常", text.ifBlank { "通道没有返回内容" }, actions)
            }
        }
    }

    private fun copyProbe() {
        val text = probeText
        if (text.isBlank()) {
            toast("还没有探测结果")
            return
        }
        runCatching {
            val board = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            board.setPrimaryClip(android.content.ClipData.newPlainText("命令协议自检", text))
            toast("已复制原始输出")
        }.onFailure { toast("复制失败：" + (it.message ?: "未知原因")) }
    }

    private fun testChannel() {
        if (!BrowserStore.aiWebEnabled) {
            toast("先把内置免费通道打开")
            return
        }
        BrowserAiWeb.attach(pageRoot)
        BrowserAiWeb.warmUp()
        toast("正在加载站点…")
        NbUi.postDelayedAlive(this, 2600L) {
            BrowserAiWeb.test { ok, text ->
                NbUi.post { toast(if (ok) "通了 · " + text else "没通 · " + text) }
            }
        }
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
        logTask = task
        logAt = System.currentTimeMillis()
        BrowserAiLive.start(task)
        BrowserAiLive.attach { line ->
            NbUi.post {
                if (running && aliveNow()) append(line)
            }
        }
        BrowserAiLive.push("开始：" + task)
        BrowserAiAgent.run(
            task,
            onEvent = { line -> BrowserAiLive.push(line) },
            onConfirm = { name, args, reply ->
                NbUi.post {
                    NbSheet.showConfirm(
                        this,
                        "AI 想执行 " + name,
                        args.toString().take(600),
                        confirm = "允许",
                        cancel = "拒绝",
                        onCancel = { reply(false) },
                    ) { reply(true) }
                }
            },
        ) { ok, text ->
            BrowserAiLive.push(if (ok) "完成：\n" + text else "失败：" + text)
            BrowserAiLive.finish()
            BrowserStore.addAiHistory(task, text, ok)
            if (!aliveNow()) return@run
            NbUi.post {
                running = false
                if (!aliveNow()) return@post
                append(if (ok) "完成：\n" + text else "失败：" + text)
                if (!ok && (text.contains("输入框") || text.contains("内置通道") || text.contains("内置站点"))) {
                    NbSheet.showConfirm(
                        this,
                        "内置通道没走通",
                        text + "\n\n可以在浏览器里打开内置站点登录或完成验证一次，内置通道会共用这次登录状态。",
                        "打开站点",
                        "稍后",
                    ) {
                        val intent = Intent(this, BrowserActivity::class.java)
                            .putExtra(BrowserActivity.EXTRA_URL, BrowserStore.aiWebUrl)
                        startActivity(intent)
                    }
                }
            }
        }
    }

    private fun append(line: String) {
        val nearBottom = pageScroll.scrollY + pageScroll.height >= pageScroll.getChildAt(0).height - dp(48)
        outputBox.append(line + "\n\n")
        if (nearBottom) {
            pageScroll.post {
                runCatching { pageScroll.fullScroll(android.view.View.FOCUS_DOWN) }
            }
        }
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