package io.nekohasekai.sagernet.nobody.browser

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserTerminalBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbLinux
import io.nekohasekai.sagernet.nobody.core.NbShellHelp
import io.nekohasekai.sagernet.nobody.core.NbLinuxTools
import io.nekohasekai.sagernet.nobody.core.NbPrefs
import io.nekohasekai.sagernet.nobody.core.NbPriv
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbTermInput
import io.nekohasekai.sagernet.nobody.core.NbTermSession
import io.nekohasekai.sagernet.ui.ThemedActivity

class BrowserTerminalActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserTerminalBinding
    private var session: NbTermSession? = null
    private var channel = NbPriv.APP
    private var linux = false
    private var installing = false
    private val history = ArrayList<String>()
    private var historyIndex = -1
    private val transcript = StringBuilder()
    private var fontSp = 13
    @Volatile
    private var flushQueued = false
    private var pendingSave = ""

    private val saveOutput = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val text = pendingSave
        pendingSave = ""
        if (uri == null || text.isEmpty()) return@registerForActivityResult
        val ok = runCatching {
            contentResolver.openOutputStream(uri)?.use { stream -> stream.write(text.toByteArray()) }
            true
        }.getOrDefault(false)
        NbUi.toast(this, if (ok) "输出已保存" else "保存失败，换个目录再试")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserTerminalBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        styleWindow()
        bindActions()
        history.addAll(NbPrefs.termHistory)
        fontSp = NbPrefs.termFont
        applyFont()
        refreshState()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val running = session?.running() == true
                if (!running) {
                    finish()
                    return
                }
                NbSheet.showConfirm(
                    this@BrowserTerminalActivity,
                    "关闭终端",
                    "当前会话还在运行，关闭会结束它以及里面正在执行的命令",
                    "关闭会话",
                    "继续使用",
                    false,
                ) { finish() }
            }
        })
    }

    private fun styleWindow() {
        val night = NbPalette.isNight(this)
        val canvas = if (night) 0xFF0B0E12.toInt() else 0xFFF2F4F7.toInt()
        val paper = if (night) 0xFF10151B.toInt() else 0xFF1B2027.toInt()
        val ink = if (night) 0xFFD8E2EC.toInt() else 0xFFE7EDF3.toInt()
        val accent = NbPalette.accent(this)
        binding.termScroll.background = null
        binding.termWindow.background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(paper)
            setStroke(dp(1), if (night) 0xFF1F2732.toInt() else 0xFF2A3340.toInt())
        }
        binding.termWindowBar.background = GradientDrawable().apply {
            cornerRadii = floatArrayOf(dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), 0f, 0f, 0f, 0f)
            setColor(if (night) 0xFF161D25.toInt() else 0xFF232B35.toInt())
        }
        val dots = arrayOf(binding.termDotOne, binding.termDotTwo, binding.termDotThree)
        val colors = intArrayOf(0xFFFF5F57.toInt(), 0xFFFEBC2E.toInt(), 0xFF28C840.toInt())
        for (index in dots.indices) {
            dots[index].background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(colors[index])
            }
        }
        binding.termWindowTitle.setTextColor(if (night) 0xFF8E9BAA.toInt() else 0xFF9AA6B4.toInt())
        binding.termOutput.setTextColor(ink)
        binding.termPrompt.background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(accent)
        }
        binding.termInputBar.background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(if (night) 0xFF151B22.toInt() else 0xFFFFFFFF.toInt())
            setStroke(dp(1), if (night) 0xFF222A34.toInt() else 0xFFE3E7ED.toInt())
        }
        binding.termInstall.background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(if (night) 0xFF141A21.toInt() else 0xFFFBFCFE.toInt())
            setStroke(dp(1), if (night) 0xFF212934.toInt() else 0xFFE4E8EE.toInt())
        }
        binding.btnTermInstall.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(accent)
        }
        binding.btnTermSend.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(accent)
        }
        binding.btnTermChannel.background = GradientDrawable().apply {
            cornerRadius = dp(15).toFloat()
            setColor(NbPalette.accentSoft(this@BrowserTerminalActivity))
        }
        binding.btnTermChannel.setTextColor(accent)
        binding.termInput.setTextColor(if (night) ink else 0xFF1B1F24.toInt())
        binding.root.setBackgroundColor(canvas)
    }

    private fun bindActions() {
        binding.btnTermClose.setOnClickListener { finish() }
        binding.btnTermSend.setOnClickListener { submit() }
        binding.termInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                submit()
                true
            } else {
                false
            }
        }
        binding.btnTermEnv.setOnClickListener { BrowserLinuxActivity.start(this) }
        binding.btnTermChannel.setOnClickListener { showChannelMenu() }
        binding.btnTermMore.setOnClickListener { showMoreMenu() }
        binding.btnTermInstall.setOnClickListener { installEnvironment() }
        binding.termInstall.setOnClickListener { installEnvironment() }
        binding.btnTermDiag.setOnClickListener { showDiagnose() }
        binding.termInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                renderHints(s?.toString().orEmpty())
            }
        })
    }

    private fun helpEnv(): Int {
        if (linux) return NbShellHelp.ENV_LINUX
        return when (channel) {
            NbPriv.ROOT -> NbShellHelp.ENV_ROOT
            NbPriv.SHIZUKU -> NbShellHelp.ENV_SHIZUKU
            NbPriv.DHIZUKU -> NbShellHelp.ENV_DHIZUKU
            else -> NbShellHelp.ENV_ANDROID
        }
    }

    private fun renderHints(text: String) {
        val host = binding.termHint
        host.removeAllViews()
        val head = text.substringBefore(' ').trim()
        val env = helpEnv()
        val options = NbShellHelp.suggest(text, env)
        if (options.isEmpty()) {
            binding.termHintScroll.visibility = View.GONE
            return
        }
        binding.termHintScroll.visibility = View.VISIBLE
        for (item in options) {
            val view = chip(if (item.contains(' ')) item.substringAfterLast(' ') else item) {
                binding.termInput.setText(item)
                binding.termInput.setSelection(item.length)
            }
            view.textSize = 11f
            host.addView(view)
        }
        val brief = if (head.isEmpty()) "" else NbShellHelp.brief(head, env)
        if (brief.isNotEmpty()) {
            val label = TextView(this)
            label.text = brief
            label.textSize = 11f
            label.setTextColor(NbPalette.textSecondary(this))
            label.setPadding(dp(6), dp(7), dp(6), dp(7))
            host.addView(label)
        }
    }

    override fun onResume() {
        super.onResume()
        if (!installing) refreshState()
    }

    override fun onDestroy() {
        session?.stop()
        session = null
        super.onDestroy()
    }

    private fun refreshState() {
        NbTask.io {
            val ready = NbLinux.installed(this)
            val version = if (ready) NbLinux.version(this) else ""
            val best = NbPriv.firstReady(this)
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                linux = ready
                binding.termInstall.visibility = if (ready) View.GONE else View.VISIBLE
                binding.termState.text = if (ready) {
                    "Alpine Linux " + version + " · 本机身份运行 · 无需提权"
                } else {
                    "基础 Shell · " + NbPriv.label(best) + " · 可安装 Linux 环境"
                }
                renderQuick()
                if (session == null) {
                    channel = best
                    updateChannelButton()
                    startSession()
                } else if (channel != best) {
                    updateChannelButton()
                }
            }
        }
    }

    private fun updateChannelButton() {
        binding.btnTermChannel.text = if (linux) "本机" else NbPriv.label(channel)
        renderHints(binding.termInput.text.toString())
    }

    private fun startSession() {
        session?.stop()
        session = null
        NbLinux.ensureLibs(this)
        val app = if (linux) NbPriv.APP else channel
        val argv = if (linux) NbLinux.startArgv(this) else arrayOf("/system/bin/sh")
        val env = if (linux) NbLinux.startEnv(this) else emptyArray()
        val current = NbTermSession(this, argv, env, app, if (linux) NbLinux.rootfs(this).absolutePath else "/")
        val error = current.start(object : NbTermSession.Listener {
            override fun onOutput(text: String) {
                append(text)
            }

            override fun onExit(code: Int) {
                if (isFinishing || isDestroyed) return
                append(System.lineSeparator() + "[会话已结束，退出码 " + code + "]" + System.lineSeparator())
            }
        })
        if (error.isNotEmpty()) {
            append(error + System.lineSeparator())
            append("[已触发自动自检，下面是对照信息]" + System.lineSeparator())
            NbTask.io {
                val detail = NbLinux.diagnose(this)
                NbUi.post {
                    if (isFinishing || isDestroyed) return@post
                    append(detail + System.lineSeparator())
                    append("点右上角「诊断」可一键重建依赖并重连" + System.lineSeparator())
                }
            }
            return
        }
        session = current
        binding.termPrompt.text = if (linux) "#" else "$"
        val title = if (linux) "Alpine Linux" else "Android Shell"
        val who = if (linux) "本机" else NbPriv.label(channel)
        binding.termWindowTitle.text = if (linux) "alpine · nobodyvpn" else "android · " + who
        append(System.lineSeparator() + "NobodyVPN 终端 · " + title + " · " + who + System.lineSeparator())
        if (linux) {
            append(welcomeText())
        } else {
            append("输入命令后点击执行，交互式程序请先安装 Linux 环境" + System.lineSeparator())
            append("输 help 看中文帮助，下方会给出补全候选" + System.lineSeparator())
        }
    }

    private fun append(text: String) {
        synchronized(transcript) {
            transcript.append(text)
            if (transcript.length > 160000) {
                transcript.delete(0, transcript.length - 120000)
            }
        }
        scheduleFlush()
    }

    private fun scheduleFlush() {
        if (flushQueued) return
        flushQueued = true
        NbUi.post {
            flushQueued = false
            if (isFinishing || isDestroyed) return@post
            binding.termOutput.text = synchronized(transcript) { transcript.toString() }
            if (!NbPrefs.termAutoScroll) return@post
            binding.termScroll.post {
                runCatching { binding.termScroll.fullScroll(ScrollView.FOCUS_DOWN) }
            }
        }
    }

    private fun applyFont() {
        binding.termOutput.textSize = fontSp.toFloat()
        binding.termInput.textSize = (fontSp + 1).toFloat()
        renderKeys()
    }

    private fun changeFont(step: Int) {
        fontSp = (fontSp + step).coerceIn(9, 22)
        NbPrefs.termFont = fontSp
        applyFont()
        NbUi.toast(this, "字号 " + fontSp + "sp")
    }

    private fun renderKeys() {
        val host = binding.termKeys
        host.removeAllViews()
        if (!NbPrefs.termKeys) {
            binding.termKeyScroll.visibility = View.GONE
            return
        }
        binding.termKeyScroll.visibility = View.VISIBLE
        host.addView(keyChip("粘贴") { pasteInto() })
        for (key in NbTermInput.KEYS) {
            host.addView(keyChip(key.label) { sendKey(key.payload) })
        }
        host.addView(keyChip("A-") { changeFont(-1) })
        host.addView(keyChip("A+") { changeFont(1) })
    }

    private fun keyChip(label: String, action: () -> Unit): TextView {
        val view = TextView(this)
        view.text = label
        view.textSize = 11f
        view.gravity = Gravity.CENTER
        view.setPadding(dp(10), dp(5), dp(10), dp(5))
        view.setTextColor(NbPalette.textSecondary(this))
        view.background = GradientDrawable().apply {
            cornerRadius = dp(9).toFloat()
            setColor(NbPalette.accentSoft(this@BrowserTerminalActivity))
        }
        val params = android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        params.rightMargin = dp(6)
        view.layoutParams = params
        view.setOnClickListener { action() }
        return view
    }

    private fun sendKey(payload: String) {
        val current = session
        if (current == null || !current.running()) {
            NbUi.toast(this, "会话未运行，正在重连")
            startSession()
            return
        }
        current.sendRaw(payload)
        if (payload == NbTermInput.CTRL_L) clearScreen()
    }

    private fun pasteInto() {
        val manager = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val clip = manager.primaryClip
        val text = if (clip != null && clip.itemCount > 0) {
            runCatching { clip.getItemAt(0).coerceToText(this).toString() }.getOrDefault("")
        } else {
            ""
        }
        if (text.isBlank()) {
            NbUi.toast(this, "剪贴板是空的")
            return
        }
        val input = binding.termInput
        val single = text.replace("\r\n", " ").replace('\n', ' ').trim()
        val body = input.text?.toString().orEmpty()
        val start = input.selectionStart.coerceIn(0, body.length)
        val end = input.selectionEnd.coerceIn(start, body.length)
        val next = body.substring(0, start) + single + body.substring(end)
        input.setText(next)
        input.setSelection(start + single.length)
        if (text.contains('\n')) NbUi.toast(this, "多行内容已合并为一行，确认后再执行")
    }

    private fun submit(preset: String? = null) {
        val line = preset ?: binding.termInput.text?.toString().orEmpty()
        if (line.isBlank()) return
        if (preset == null) binding.termInput.setText("")
        val trimmed = line.trim()
        if (handleLocal(trimmed)) return
        val current = session
        if (current == null) {
            NbUi.toast(this, "会话未启动，正在重连")
            startSession()
            return
        }
        history.remove(line)
        history.add(line)
        if (history.size > 50) history.removeAt(0)
        historyIndex = history.size
        NbPrefs.termHistory = history
        append((if (linux) "# " else "$ ") + line + System.lineSeparator())
        current.send(line)
    }

    private fun handleLocal(command: String): Boolean {
        val head = command.substringBefore(' ').lowercase()
        when (head) {
            "help", "?", "man", "帮助" -> {
                append(NbShellHelp.render(command.substringAfter(' ', "").trim().ifEmpty { null }, helpEnv()) + System.lineSeparator())
                return true
            }
            "clear", "cls", "清屏" -> {
                clearScreen()
                return true
            }
            "diag", "诊断" -> {
                showDiagnose()
                return true
            }
            "tools", "工具" -> {
                showToolCenter()
                return true
            }
        }
        return false
    }

    private fun dumpInstallLog() {
        val text = NbLinux.readLog(this)
        val lines = text.lines().filter { it.isNotBlank() }.takeLast(40)
        if (lines.isEmpty()) {
            NbUi.toast(this, "还没有安装日志")
            return
        }
        append(System.lineSeparator() + "[安装日志]" + System.lineSeparator())
        for (line in lines) append("  " + line + System.lineSeparator())
        append("[文件] " + NbLinux.logFile(this).absolutePath + System.lineSeparator())
    }

    private fun showDiagnose() {
        append(System.lineSeparator() + "[正在自检终端环境]" + System.lineSeparator())
        NbTask.io {
            val text = NbLinux.diagnose(this)
            val ready = NbLinux.libsReady(this)
            val tail = if (ready) {
                "依赖库已就位；若仍提示找不到库，点「修复依赖」重建副本"
            } else {
                "依赖库缺失，点「修复依赖」从安装包重新解包"
            }
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                append(text + System.lineSeparator() + tail + System.lineSeparator())
                NbSheet.showConfirm(
                    this,
                    "终端依赖自检",
                    (if (ready) "当前依赖完整。" else "依赖不完整。") + "是否立即重建依赖副本并重连会话？",
                    "修复并重连",
                    "先不改",
                    false,
                ) {
                    NbTask.io {
                        NbLinux.repairLibs(this@BrowserTerminalActivity)
                        NbUi.post {
                            if (!isFinishing && !isDestroyed) {
                                NbPriv.clearProbe()
                                startSession()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun showToolCenter() {
        if (!linux) {
            NbUi.toast(this, "先安装 Linux 环境再装工具")
            installEnvironment()
            return
        }
        val actions = ArrayList<NbSheet.Action>()
        for (group in NbLinuxTools.groups()) {
            for (tool in NbLinuxTools.of(group)) {
                actions.add(NbSheet.Action(
                    tool.name,
                    detail = group + " · " + tool.summary + (if (tool.size.isNotEmpty()) " · " + tool.size else ""),
                ) {
                    quickTool(tool.id)
                })
            }
        }
        actions.add(NbSheet.Action("完整环境与工具面板") { BrowserLinuxActivity.start(this) })
        NbSheet.showMenu(this, "一键装工具", "按分组装好即用，装完可直接输命令", actions, searchable = true)
    }

    private fun showChannelMenu() {
        if (linux) {
            NbUi.toast(this, "Linux 会话始终以本机身份运行，不需要提权")
            return
        }
        NbTask.io {
            NbPriv.warmUp(this)
            val status = NbPriv.status(this)
            NbUi.post {
                val actions = ArrayList<NbSheet.Action>()
                actions.add(NbSheet.Action("应用权限", detail = "无需授权，受系统沙箱限制") {
                    switchChannel(NbPriv.APP)
                })
                actions.add(NbSheet.Action(
                    "Root",
                    detail = if (status.root) "可用" else "不可用",
                    emphasized = status.root,
                ) {
                    switchChannel(NbPriv.ROOT)
                })
                actions.add(NbSheet.Action(
                    "Shizuku",
                    detail = when {
                        !status.shizukuInstalled -> "未安装"
                        !status.shizukuAlive -> "服务未运行"
                        !status.shizukuGranted -> "未授权"
                        else -> "可用"
                    },
                    emphasized = status.shizukuGranted,
                ) {
                    switchChannel(NbPriv.SHIZUKU)
                })
                actions.add(NbSheet.Action(
                    "Dhizuku",
                    detail = when {
                        !status.dhizukuInstalled -> "未安装"
                        !status.dhizukuReady -> "未初始化"
                        !status.dhizukuGranted -> "未授权"
                        else -> "可用"
                    },
                    emphasized = status.dhizukuGranted,
                ) {
                    switchChannel(NbPriv.DHIZUKU)
                })
                actions.add(NbSheet.Action("提权与权限设置") {
                    BrowserPrivilegeActivity.start(this)
                })
                NbSheet.showMenu(this, "执行身份", NbPriv.label(channel), actions)
            }
        }
    }

    private fun switchChannel(target: Int) {
        if (target == channel) return
        if (target != NbPriv.APP && !NbPriv.channelReady(this, target)) {
            NbUi.toast(this, NbPriv.label(target) + " 当前不可用，先完成授权或启动服务")
            return
        }
        if (target != NbPriv.APP) {
            append(System.lineSeparator() + "[切换身份：" + NbPriv.label(target) + "]" + System.lineSeparator())
            append("[校验中…]" + System.lineSeparator())
            NbTask.io {
                val usable = NbPriv.probeProcess(this, target)
                NbUi.post {
                    if (isFinishing || isDestroyed) return@post
                    if (usable) {
                        channel = target
                        updateChannelButton()
                        startSession()
                    } else {
                        val note = if (target == NbPriv.DHIZUKU) {
                            "Dhizuku 只提供设备管理 API 权限，不能创建子进程，改用" + NbPriv.label(NbPriv.firstProcessChannel(this))
                        } else {
                            NbPriv.label(target) + " 无法启动子进程，改用" + NbPriv.label(NbPriv.firstProcessChannel(this))
                        }
                        append("[未切换] " + note + System.lineSeparator())
                        NbUi.toast(this, note)
                        channel = NbPriv.firstProcessChannel(this)
                        updateChannelButton()
                        startSession()
                    }
                }
            }
            return
        }
        channel = target
        updateChannelButton()
        append(System.lineSeparator() + "[切换身份：" + NbPriv.label(target) + "]" + System.lineSeparator())
        startSession()
    }

    private fun showMoreMenu() {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action("清屏") {
            synchronized(transcript) { transcript.setLength(0) }
            binding.termOutput.text = ""
        })
        actions.add(NbSheet.Action("中文帮助") { submit("help") })
        actions.add(NbSheet.Action("一键装工具") { showToolCenter() })
        actions.add(NbSheet.Action("环境诊断与修复") { showDiagnose() })
        actions.add(NbSheet.Action("查看安装日志", detail = "安装与解包每一步") { dumpInstallLog() })
        actions.add(NbSheet.Action("保存输出到文件") {
            val text = synchronized(transcript) { transcript.toString() }
            if (text.isBlank()) {
                NbUi.toast(this, "还没有输出")
            } else {
                pendingSave = text
                val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
                saveOutput.launch("nobody-terminal-" + stamp + ".txt")
            }
        })
        actions.add(NbSheet.Action("复制全部输出") {
            val text = synchronized(transcript) { transcript.toString() }
            val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("terminal", text))
            NbUi.toast(this, "已复制")
        })
        actions.add(NbSheet.Action("粘贴到输入框") { pasteInto() })
        actions.add(NbSheet.Action("字号放大", detail = "当前 " + fontSp + "sp") { changeFont(1) })
        actions.add(NbSheet.Action("字号缩小", detail = "当前 " + fontSp + "sp") { changeFont(-1) })
        actions.add(NbSheet.Action(
            if (NbPrefs.termKeys) "隐藏快捷键条" else "显示快捷键条",
            detail = "CTRL / 方向键 / TAB / ESC / 粘贴",
        ) {
            NbPrefs.termKeys = !NbPrefs.termKeys
            renderKeys()
        })
        actions.add(NbSheet.Action(
            if (NbPrefs.termAutoScroll) "关闭输出自动滚动" else "开启输出自动滚动",
        ) {
            NbPrefs.termAutoScroll = !NbPrefs.termAutoScroll
        })
        actions.add(NbSheet.Action("上一条命令") { pickHistory(-1) })
        actions.add(NbSheet.Action("下一条命令") { pickHistory(1) })
        actions.add(NbSheet.Action("命令历史") {
            if (history.isEmpty()) {
                NbUi.toast(this, "暂无历史命令")
            } else {
                val items = history.reversed().map { value ->
                    NbSheet.Action(value) {
                        binding.termInput.setText(value)
                        binding.termInput.setSelection(value.length)
                    }
                }
                NbSheet.showMenu(this, "命令历史", history.size.toString() + " 条", items, searchable = true)
            }
        })
        actions.add(NbSheet.Action(if (linux) "重新连接 Linux 会话" else "重新打开 Shell 会话") { startSession() })
        actions.add(NbSheet.Action("环境与工具（一键安装）") { BrowserLinuxActivity.start(this) })
        actions.add(NbSheet.Action(if (linux) "安装常用工具" else "安装 Linux 环境") {
            if (linux) installTools() else installEnvironment()
        })
        if (linux) {
            actions.add(NbSheet.Action("Linux 环境信息") {
                NbSheet.showDetail(this, "Linux 环境", "Alpine " + NbLinux.version(this), listOf(
                    "根文件系统：" + NbLinux.rootfs(this).absolutePath,
                    "proot：" + NbLinux.proot(this).absolutePath,
                    "加载器：" + NbLinux.loader(this).absolutePath,
                    "镜像缓存：" + NbLinux.archive(this).absolutePath
                ))
            })
            actions.add(NbSheet.Action("卸载 Linux 环境", danger = true) {
                NbSheet.showConfirm(this, "卸载 Linux 环境", "将删除根文件系统与已安装的工具，不影响浏览器数据", "卸载", "取消", true) {
                    NbTask.io {
                        val ok = NbLinux.remove(this@BrowserTerminalActivity)
                        NbUi.post {
                            NbUi.toast(this@BrowserTerminalActivity, if (ok) "已卸载" else "卸载失败")
                            session?.stop()
                            session = null
                            refreshState()
                        }
                    }
                }
            })
        }
        NbSheet.showMenu(this, "终端", if (linux) "Alpine Linux" else "Android Shell", actions)
    }

    private fun pickHistory(step: Int) {
        if (history.isEmpty()) return
        historyIndex = (historyIndex + step).coerceIn(0, history.size - 1)
        val value = history[historyIndex]
        binding.termInput.setText(value)
        binding.termInput.setSelection(value.length)
    }

    private fun installEnvironment() {
        if (installing) return
        installing = true
        binding.termInstall.visibility = View.VISIBLE
        binding.termProgress.visibility = View.VISIBLE
        binding.termProgress.progress = 0
        binding.btnTermInstall.isEnabled = false
        binding.termInstallText.text = "正在准备"
        NbTask.launchHeavy {
            val error = NbLinux.install(this@BrowserTerminalActivity) { progress ->
                NbUi.post {
                    if (isFinishing || isDestroyed) return@post
                    binding.termProgress.progress = progress.percent
                    binding.termInstallText.text = progress.message
                }
            }
            NbUi.post {
                installing = false
                binding.btnTermInstall.isEnabled = true
                binding.termProgress.visibility = View.GONE
                if (isFinishing || isDestroyed) return@post
                if (error.isEmpty()) {
                    binding.termInstallText.text = "Linux 环境安装完成"
                    binding.termInstall.visibility = View.GONE
                    linux = true
                    startSession()
                    refreshState()
                } else {
                    binding.termInstallText.text = "安装失败，已把详细过程写进终端"
                    append(System.lineSeparator() + "[安装失败] " + error + System.lineSeparator())
                    val tail = NbLinux.readLog(this@BrowserTerminalActivity)
                        .lines()
                        .filter { it.isNotBlank() }
                        .takeLast(30)
                    if (tail.isEmpty()) {
                        append("[日志为空，失败发生在写日志之前]" + System.lineSeparator())
                    } else {
                        append("[安装日志]" + System.lineSeparator())
                        for (line in tail) append("  " + line + System.lineSeparator())
                    }
                    append("[完整日志] cat " + NbLinux.logFile(this@BrowserTerminalActivity).absolutePath + System.lineSeparator())
                    NbUi.toast(this@BrowserTerminalActivity, "安装失败，终端里有详细日志")
                }
            }
        }
    }

    private fun installTools() {
        if (!linux) {
            installEnvironment()
            return
        }
        val tool = NbLinuxTools.find("base") ?: return
        append(System.lineSeparator() + "[正在安装基础工具，可能需要一两分钟]" + System.lineSeparator())
        NbTask.launchHeavy {
            val ok = NbLinuxTools.install(this@BrowserTerminalActivity, tool) { line ->
                if (line.isNotBlank()) append(line + System.lineSeparator())
            }
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                NbUi.toast(this@BrowserTerminalActivity, if (ok) "基础工具已就绪" else "基础工具没装完，看上方输出")
                renderQuick()
            }
        }
    }

    private fun welcomeText(): String {
        val version = NbLinux.version(this)
        val builder = StringBuilder()
        builder.append(System.lineSeparator())
        builder.append("NobodyVPN Linux · Alpine ").append(version.ifBlank { "3.20" }).append(System.lineSeparator())
        builder.append("中文帮助   help           看全部命令").append(System.lineSeparator())
        builder.append("单条说明   help apk       看某条命令怎么用").append(System.lineSeparator())
        builder.append("装软件     apk add 包名   例：apk add python3").append(System.lineSeparator())
        builder.append("刷索引     apk update").append(System.lineSeparator())
        builder.append("一键工具   点下方快捷条或右上角图层图标").append(System.lineSeparator())
        builder.append("快捷键条   CTRL-C / TAB / 方向键 / 粘贴，见输入框上方").append(System.lineSeparator())
        builder.append("环境自检   输 diag 或点右上角「诊断」").append(System.lineSeparator())
        builder.append(System.lineSeparator())
        return builder.toString()
    }

    private fun renderQuick() {
        val host = binding.termQuick
        host.removeAllViews()
        val list = ArrayList<Pair<String, () -> Unit>>()
        if (linux) {
            list.add("帮助" to { submit("help") })
            list.add("工具中心" to { showToolCenter() })
            list.add("装 Java" to { quickTool("java") })
            list.add("装 Python" to { quickTool("python") })
            list.add("装 SSH" to { quickTool("ssh") })
            list.add("磁盘" to { runCommand("df -h") })
            list.add("内存" to { runCommand("free -m") })
            list.add("诊断" to { showDiagnose() })
            list.add("清屏" to { clearScreen() })
        } else {
            list.add("帮助" to { submit("help") })
            list.add("设备信息" to { runCommand("id; uname -a") })
            list.add("安装 Linux 环境" to { installEnvironment() })
            list.add("清屏" to { clearScreen() })
        }
        for ((label, action) in list) {
            host.addView(chip(label, action))
        }
        renderKeys()
    }

    private fun chip(label: String, action: () -> Unit): TextView {
        val view = TextView(this)
        view.text = label
        view.textSize = 12f
        view.gravity = Gravity.CENTER
        view.setPadding(dp(13), dp(7), dp(13), dp(7))
        view.setTextColor(NbPalette.accent(this))
        view.background = GradientDrawable().apply {
            cornerRadius = dp(13).toFloat()
            setColor(NbPalette.accentSoft(this@BrowserTerminalActivity))
        }
        val params = android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        params.rightMargin = dp(8)
        view.layoutParams = params
        view.setOnClickListener { action() }
        return view
    }

    private fun runCommand(command: String) {
        if (session?.running() != true) {
            append(System.lineSeparator() + "[会话已断开，正在重新连接]" + System.lineSeparator())
            startSession()
            binding.termInput.postDelayed({
                if (!isFinishing && !isDestroyed) submit(command)
            }, 800)
            return
        }
        submit(command)
    }

    private fun quickTool(id: String) {
        val tool = NbLinuxTools.find(id) ?: return
        if (!linux) {
            NbUi.toast(this, "先安装 Linux 环境")
            return
        }
        append(System.lineSeparator() + "[安装 " + tool.name + "]" + System.lineSeparator())
        NbTask.launchHeavy {
            val ok = NbLinuxTools.install(this@BrowserTerminalActivity, tool) { line ->
                if (line.isNotBlank()) append(line + System.lineSeparator())
            }
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                NbUi.toast(this@BrowserTerminalActivity, if (ok) tool.name + " 已就绪" else tool.name + " 没装完")
            }
        }
    }

    private fun clearScreen() {
        synchronized(transcript) { transcript.setLength(0) }
        binding.termOutput.text = ""
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        fun start(context: android.content.Context) {
            runCatching {
                context.startActivity(android.content.Intent(context, BrowserTerminalActivity::class.java))
            }
        }
    }
}
