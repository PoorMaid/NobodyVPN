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
import io.nekohasekai.sagernet.R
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
import io.nekohasekai.sagernet.nobody.core.NbTermSessions
import io.nekohasekai.sagernet.ui.ThemedActivity

class BrowserTerminalActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserTerminalBinding
    private val session: NbTermSession? get() = NbTermSessions.active()?.session
    private var channel = NbPriv.APP
    private var linux = false
    private var installing = false
    private val history = ArrayList<String>()
    private var historyIndex = -1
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
        NbTermSessions.bind(object : NbTermSessions.Sink {
            override fun onUpdate(id: Int) {
                if (isFinishing || isDestroyed) return
                if (id != NbTermSessions.activeId) return
                scheduleFlush()
            }

            override fun onExit(id: Int, code: Int) {
                if (isFinishing || isDestroyed) return
                if (id == NbTermSessions.activeId) {
                    scheduleFlush()
                    renderActive()
                }
            }
        })
        refreshState()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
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
        val tab = NbTermSessions.active()
        if (tab != null && tab.linux) return NbShellHelp.ENV_LINUX
        if (linux && tab == null) return NbShellHelp.ENV_LINUX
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
        NbTermSessions.bind(null)
        super.onDestroy()
    }

    private fun refreshState() {
        binding.termState.text = "正在检测终端环境…"
        NbTask.io {
            val ready = NbLinux.installed(this)
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                val active = NbTermSessions.active()
                if (active != null) {
                    linux = active.linux
                    channel = active.channel
                    binding.termInstall.visibility = View.GONE
                    renderActive()
                    binding.termState.text = "终端已就绪 · " + envTitle()
                    return@post
                }
                binding.termInstall.visibility = if (ready) View.GONE else View.VISIBLE
                renderQuick()
                val saved = NbPrefs.termEnv
                if (saved.isEmpty()) {
                    binding.termState.text = "未选择环境 · 请选择终端环境"
                    pickEnvironment(true)
                    return@post
                }
                applyEnv(saved, true)
            }
        }
    }

    private fun envTitle(): String = when {
        linux -> "Linux 环境"
        channel == NbPriv.ROOT -> "本机 Shell · Root"
        channel == NbPriv.SHIZUKU -> "本机 Shell · Shizuku"
        channel == NbPriv.DHIZUKU -> "本机 Shell · Dhizuku"
        else -> "本机 Shell · 普通"
    }

    private fun envNote(): String = when {
        linux -> "Alpine Linux，以本机身份运行，不需要提权"
        channel == NbPriv.ROOT -> "root 身份，可读写系统目录"
        channel == NbPriv.SHIZUKU -> "shell 身份，经 Shizuku 服务执行"
        channel == NbPriv.DHIZUKU -> "设备所有者 API，不能创建子进程"
        else -> "应用沙箱身份，无需授权"
    }

    private fun pickEnvironment(first: Boolean) {
        NbTask.io {
            NbPriv.warmUp(this)
            val status = NbPriv.status(this)
            val readyLinux = NbLinux.installed(this)
            val version = if (readyLinux) NbLinux.version(this) else ""
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                val active = NbTermSessions.active()
                val currentLinux = active?.linux ?: linux
                val currentChannel = active?.channel ?: channel
                val actions = ArrayList<NbSheet.Action>()
                actions.add(NbSheet.Action(
                    if (readyLinux) "Linux 环境" else "Linux 环境 · 未安装",
                    R.drawable.ic_baseline_folder_24,
                    section = "系统环境",
                    detail = if (readyLinux) {
                        "Alpine Linux " + version.ifBlank { "3.20" } + " · 文件、包管理与脚本都在这里"
                    } else {
                        "选它会先安装 Alpine（约 12 MB），以本机身份运行"
                    },
                    emphasized = true,
                    checked = currentLinux,
                ) { applyEnv("linux", false) })
                actions.add(NbSheet.Action(
                    "普通身份",
                    R.drawable.ic_baseline_code_24,
                    section = "本机 Shell",
                    detail = "应用沙箱内执行，无需任何授权",
                    checked = !currentLinux && currentChannel == NbPriv.APP,
                ) { applyEnv("app", false) })
                actions.add(NbSheet.Action(
                    "Shizuku 身份",
                    R.drawable.ic_baseline_code_24,
                    section = "本机 Shell",
                    detail = when {
                        !status.shizukuInstalled -> "未安装 Shizuku，点按去授权页查看指引"
                        !status.shizukuAlive -> "Shizuku 服务未运行，点按去授权页启动"
                        !status.shizukuGranted -> "尚未授权本应用，点按去授权"
                        else -> "shell 身份，可管理应用与系统设置"
                    },
                    checked = !currentLinux && currentChannel == NbPriv.SHIZUKU,
                ) { applyEnv("shizuku", false) })
                actions.add(NbSheet.Action(
                    "Root 身份",
                    R.drawable.ic_baseline_code_24,
                    section = "本机 Shell",
                    detail = if (status.root) "root 身份，可读写系统目录" else "当前设备未取得 root，点按查看原因",
                    checked = !currentLinux && currentChannel == NbPriv.ROOT,
                ) { applyEnv("root", false) })
                NbSheet.showMenu(
                    this,
                    if (first) "选择终端环境" else "切换终端环境",
                    "Linux 与本机 Shell 是两套环境；权限不足的身份会先引导授权",
                    actions,
                )
            }
        }
    }

    private fun applyEnv(env: String, quiet: Boolean) {
        when (env) {
            "linux" -> {
                if (!NbLinux.installed(this)) {
                    linux = true
                    NbPrefs.termEnv = "linux"
                    updateChannelButton()
                    binding.termState.text = "Linux 环境尚未安装"
                    NbUi.toast(this, "先安装 Alpine 环境")
                    installEnvironment()
                    return
                }
                linux = true
                channel = NbPriv.APP
                NbPrefs.termEnv = "linux"
                updateChannelButton()
                launch()
            }
            "shizuku" -> escalate(NbPriv.SHIZUKU, "shizuku")
            "root" -> escalate(NbPriv.ROOT, "root")
            else -> {
                linux = false
                channel = NbPriv.APP
                NbPrefs.termEnv = "app"
                updateChannelButton()
                launch()
            }
        }
    }

    private fun escalate(target: Int, key: String) {
        if (!NbPriv.channelReady(this, target)) {
            NbUi.toast(this, NbPriv.label(target) + " 尚未就绪，先完成授权")
            BrowserPrivilegeActivity.start(this)
            return
        }
        append(System.lineSeparator() + "[切换环境：" + NbPriv.label(target) + "]" + System.lineSeparator())
        append("[校验中…]" + System.lineSeparator())
        NbTask.io {
            val usable = NbPriv.probeProcess(this, target)
            val fallback = NbPriv.firstProcessChannel(this)
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                linux = false
                if (usable) {
                    channel = target
                    NbPrefs.termEnv = key
                } else {
                    channel = fallback
                    NbPrefs.termEnv = "app"
                    val note = NbPriv.label(target) + " 无法启动子进程，已改用" + NbPriv.label(fallback)
                    append("[未切换] " + note + System.lineSeparator())
                    NbUi.toast(this, note)
                }
                updateChannelButton()
                launch()
            }
        }
    }

    private fun launch() {
        binding.termState.text = "正在启动 " + envTitle() + "…"
        NbTask.io {
            val started = startSession()
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                binding.termState.text = if (started) {
                    "终端已就绪 · " + envTitle() + " · " + envNote()
                } else {
                    "会话启动失败，可点安装 Linux 环境或查看自检"
                }
            }
        }
    }

    private fun updateChannelButton() {
        val tab = NbTermSessions.active()
        val linuxNow = tab?.linux ?: linux
        val channelNow = tab?.channel ?: channel
        binding.btnTermChannel.text = if (linuxNow) {
            "Linux · Alpine"
        } else {
            "本机 · " + when (channelNow) {
                NbPriv.ROOT -> "Root"
                NbPriv.SHIZUKU -> "Shizuku"
                NbPriv.DHIZUKU -> "Dhizuku"
                else -> "普通"
            }
        }
        renderHints(binding.termInput.text.toString())
    }

    private fun startSession(): Boolean {
        val app = if (linux) NbPriv.APP else channel
        val title = if (linux) "alpine" else "android · " + NbPriv.label(app)
        val error = NbTermSessions.open(this, app, linux, title)
        if (error.isNotEmpty()) {
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                append(error + System.lineSeparator())
                append("[已触发自动自检，下面是对照信息]" + System.lineSeparator())
            }
            NbTask.io {
                val detail = NbLinux.diagnose(this)
                NbUi.post {
                    if (isFinishing || isDestroyed) return@post
                    append(detail + System.lineSeparator())
                    append("点右上角「诊断」可一键重建依赖并重连" + System.lineSeparator())
                }
            }
            return false
        }
        NbUi.post {
            if (isFinishing || isDestroyed) return@post
            renderActive()
            if (linux) {
                append(welcomeText())
            } else {
                append("输入命令后点击执行，交互式程序请先安装 Linux 环境" + System.lineSeparator())
                append("输 help 看中文帮助，下方会给出补全候选" + System.lineSeparator())
                append("右上角「终端」菜单里有会话管理，可同时开多个会话" + System.lineSeparator())
            }
        }
        return true
    }

    private fun renderActive() {
        val tab = NbTermSessions.active()
        if (tab == null) {
            binding.termWindowTitle.text = "no session"
            binding.termOutput.text = ""
            return
        }
        channel = tab.channel
        linux = tab.linux
        binding.termPrompt.text = if (tab.linux) "#" else "$"
        binding.termWindowTitle.text = tab.title + " · " + tab.id + (if (tab.running) "" else " · 已结束")
        updateChannelButton()
        binding.termOutput.text = transcriptText()
        if (!NbPrefs.termAutoScroll) return
        binding.termScroll.post {
            runCatching { binding.termScroll.fullScroll(ScrollView.FOCUS_DOWN) }
        }
    }

    private fun append(text: String) {
        NbTermSessions.append(text)
        scheduleFlush()
    }

    private fun transcriptText(): String = NbTermSessions.text(NbTermSessions.activeId)

    private fun scheduleFlush() {
        if (flushQueued) return
        flushQueued = true
        NbUi.post {
            flushQueued = false
            if (isFinishing || isDestroyed) return@post
            binding.termOutput.text = transcriptText()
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
        pickEnvironment(NbTermSessions.active() == null)
    }

    private fun showSessions() {
        val actions = arrayListOf<NbSheet.Action>()
        val tabs = NbTermSessions.list()
        for (tab in tabs) {
            val current = tab.id == NbTermSessions.activeId
            actions.add(
                NbSheet.Action(
                    (if (current) "当前 · " else "") + tab.title + " #" + tab.id,
                    if (tab.linux) R.drawable.ic_baseline_android_24 else R.drawable.ic_baseline_code_24,
                    section = "已有会话",
                    emphasized = current,
                    detail = (if (tab.running) "运行中" else "已结束 · 退出码 " + tab.exitCode) +
                        " · 输出 " + tab.buffer.length + " 字",
                ) {
                    if (NbTermSessions.select(tab.id)) {
                        renderActive()
                        renderHints(binding.termInput.text.toString())
                    }
                },
            )
        }
        if (tabs.isEmpty()) {
            actions.add(NbSheet.Action("还没有会话", R.drawable.ic_baseline_info_24, section = "已有会话", detail = "下面选一个环境新建") {
                startSession()
            })
        }
        actions.add(NbSheet.Action("新建本机会话", R.drawable.ic_baseline_apps_24, section = "新建会话", detail = "普通应用身份，无需提权") {
            openTab(NbPriv.APP, false)
        })
        if (NbPriv.channelReady(this, NbPriv.SHIZUKU)) {
            actions.add(NbSheet.Action("新建 Shizuku 会话", R.drawable.ic_baseline_security_24, section = "新建会话", detail = "shell 身份，可读多数系统信息") {
                openTab(NbPriv.SHIZUKU, false)
            })
        }
        if (NbPriv.channelReady(this, NbPriv.ROOT)) {
            actions.add(NbSheet.Action("新建 Root 会话", R.drawable.ic_baseline_lock_24, section = "新建会话", detail = "root 身份，权限最高") {
                openTab(NbPriv.ROOT, false)
            })
        }
        if (NbPriv.channelReady(this, NbPriv.DHIZUKU)) {
            actions.add(NbSheet.Action("Dhizuku 会话不可用", R.drawable.ic_baseline_info_24, section = "新建会话", detail = "Dhizuku 只提供设备管理 API，不能创建子进程") {
                NbUi.toast(this, "Dhizuku 只能做设备管理调用，开不了终端进程")
            })
        }
        if (NbLinux.installed(this)) {
            actions.add(NbSheet.Action("新建 Linux 会话", R.drawable.ic_baseline_android_24, section = "新建会话", detail = "Alpine " + NbLinux.version(this)) {
                openTab(NbPriv.APP, true)
            })
        } else {
            actions.add(NbSheet.Action("安装 Linux 环境", R.drawable.ic_baseline_download_24, section = "新建会话", detail = "装好后可开 Linux 会话") {
                installEnvironment()
            })
        }
        actions.add(NbSheet.Action("重命名当前会话", R.drawable.ic_baseline_info_24, section = "管理") {
            renameActive()
        })
        actions.add(NbSheet.Action("关闭当前会话", R.drawable.ic_navigation_close, section = "管理", danger = true, detail = "会话里的进程会被结束") {
            val id = NbTermSessions.activeId
            if (id == 0) {
                NbUi.toast(this, "当前没有会话")
            } else {
                NbTermSessions.close(id)
                renderActive()
                NbUi.toast(this, "已关闭该会话")
            }
        })
        actions.add(NbSheet.Action("关闭全部会话", R.drawable.ic_nobody_delete, section = "管理", danger = true) {
            NbTermSessions.closeAll()
            renderActive()
            NbUi.toast(this, "已关闭全部会话")
        })
        actions.add(NbSheet.Action("复制当前会话输出", R.drawable.ic_nobody_copy, section = "输出") {
            val text = transcriptText()
            if (text.isBlank()) NbUi.toast(this, "当前会话还没有输出") else BrowserClip.copy(this, text, "终端输出")
        })
        actions.add(NbSheet.Action("保存当前会话输出", R.drawable.ic_baseline_save_24, section = "输出") {
            val text = transcriptText()
            if (text.isBlank()) {
                NbUi.toast(this, "当前会话还没有输出")
            } else {
                pendingSave = text
                val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
                saveOutput.launch("nobody-terminal-" + stamp + ".txt")
            }
        })
        NbSheet.showMenu(
            this,
            "会话管理",
            "共 " + tabs.size + " 个 · 运行中 " + NbTermSessions.running() + " 个",
            actions,
        )
    }

    private fun openTab(target: Int, linuxEnv: Boolean) {
        if (linuxEnv && !NbLinux.installed(this)) {
            NbUi.toast(this, "还没安装 Linux 环境，先装再开")
            installEnvironment()
            return
        }
        if (target != NbPriv.APP && !NbPriv.channelReady(this, target)) {
            NbUi.toast(this, NbPriv.label(target) + " 当前不可用，先在提权页完成授权")
            return
        }
        val app = if (linuxEnv) NbPriv.APP else target
        val title = if (linuxEnv) "alpine" else "android · " + NbPriv.label(app)
        val error = NbTermSessions.open(this, app, linuxEnv, title)
        if (error.isNotEmpty()) {
            NbUi.toast(this, error)
            append(error + System.lineSeparator())
            return
        }
        renderActive()
        if (linuxEnv) {
            append(welcomeText())
        } else {
            append("新会话已就绪，可与其他会话来回切换" + System.lineSeparator())
        }
        renderHints(binding.termInput.text.toString())
    }

    private fun renameActive() {
        val tab = NbTermSessions.active()
        if (tab == null) {
            NbUi.toast(this, "当前没有会话")
            return
        }
        val input = android.widget.EditText(this)
        input.setText(tab.title)
        input.setSelection(input.text.length)
        io.nekohasekai.sagernet.nobody.core.NbTextGuard.attach(input) { }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("重命名会话")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("保存") { _, _ ->
                NbTermSessions.rename(tab.id, input.text.toString())
                renderActive()
            }
            .show()
    }

    private fun showMoreMenu() {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action("会话管理", R.drawable.ic_baseline_apps_24, detail = "共 " + NbTermSessions.count() + " 个 · 可同时开多个") {
            showSessions()
        })
        actions.add(NbSheet.Action("清屏") {
            NbTermSessions.clear(NbTermSessions.activeId)
            binding.termOutput.text = ""
        })
        actions.add(NbSheet.Action("中文帮助") { submit("help") })
        actions.add(NbSheet.Action("一键装工具") { showToolCenter() })
        actions.add(NbSheet.Action("环境诊断与修复") { showDiagnose() })
        actions.add(NbSheet.Action("查看安装日志", detail = "安装与解包每一步") { dumpInstallLog() })
        actions.add(NbSheet.Action("保存输出到文件") {
            val text = transcriptText()
            if (text.isBlank()) {
                NbUi.toast(this, "还没有输出")
            } else {
                pendingSave = text
                val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
                saveOutput.launch("nobody-terminal-" + stamp + ".txt")
            }
        })
        actions.add(NbSheet.Action("复制全部输出") {
            val text = transcriptText()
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
                            NbTermSessions.closeAll()
                            renderActive()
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
        NbTermSessions.clear(NbTermSessions.activeId)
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
