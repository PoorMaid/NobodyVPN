package io.nekohasekai.sagernet.nobody.browser

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserTerminalBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbLinux
import io.nekohasekai.sagernet.nobody.core.NbPriv
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbTermSession
import io.nekohasekai.sagernet.ui.ThemedActivity

class BrowserTerminalActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserTerminalBinding
    private var session: NbTermSession? = null
    private var channel = NbPriv.APP
    private var linux = false
    private var installing = false
    private var autoInstallStarted = false
    private val history = ArrayList<String>()
    private var historyIndex = -1
    private val transcript = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserTerminalBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(binding.root)
        styleWindow()
        bindActions()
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
        val paper = if (night) 0xFF11161C.toInt() else 0xFFFFFFFF.toInt()
        val ink = if (night) 0xFFD8E2EC.toInt() else 0xFF1B1F24.toInt()
        binding.termScroll.background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(paper)
            setStroke(dp(1), if (night) 0xFF1E2630.toInt() else 0xFFE2E6EC.toInt())
        }
        binding.termOutput.setTextColor(ink)
        binding.termInstall.background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(if (night) 0xFF141A21.toInt() else 0xFFFBFCFE.toInt())
            setStroke(dp(1), if (night) 0xFF212934.toInt() else 0xFFE4E8EE.toInt())
        }
        binding.btnTermInstall.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(NbPalette.accent(this@BrowserTerminalActivity))
        }
        binding.btnTermSend.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(NbPalette.accent(this@BrowserTerminalActivity))
        }
        binding.termPrompt.setTextColor(ink)
        binding.termInput.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(if (night) 0xFF151B22.toInt() else 0xFFF4F6F9.toInt())
            setStroke(dp(1), if (night) 0xFF222A34.toInt() else 0xFFE3E7ED.toInt())
        }
        binding.termInput.setPadding(dp(10), dp(8), dp(10), dp(8))
        binding.termInput.setTextColor(ink)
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
        binding.btnTermChannel.setOnClickListener { showChannelMenu() }
        binding.btnTermMore.setOnClickListener { showMoreMenu() }
        binding.btnTermInstall.setOnClickListener { installEnvironment() }
        binding.termInstall.setOnClickListener { installEnvironment() }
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
                    "Alpine Linux " + version + " · " + NbPriv.label(best)
                } else {
                    "基础 Shell · " + NbPriv.label(best) + " · 可安装 Linux 环境"
                }
                if (session == null) {
                    channel = best
                    updateChannelButton()
                    startSession()
                } else if (channel != best) {
                    updateChannelButton()
                }
                if (!ready && !autoInstallStarted) {
                    autoInstallStarted = true
                    binding.termInstallText.text = "首次使用会自动安装 Linux 环境"
                    installEnvironment()
                }
            }
        }
    }

    private fun updateChannelButton() {
        binding.btnTermChannel.text = NbPriv.label(channel)
    }

    private fun startSession() {
        session?.stop()
        session = null
        val argv = if (linux) NbLinux.startArgv(this) else arrayOf("/system/bin/sh")
        val env = if (linux) NbLinux.startEnv(this) else emptyArray()
        val current = NbTermSession(this, argv, env, channel, if (linux) NbLinux.rootfs(this).absolutePath else "/")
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
            return
        }
        session = current
        binding.termPrompt.text = if (linux) "#" else "$"
        val title = if (linux) "Alpine Linux" else "Android Shell"
        append(System.lineSeparator() + "NobodyVPN 终端 · " + title + " · " + NbPriv.label(channel) + System.lineSeparator())
        append(if (linux) "输入命令后点击执行，cd 与变量在同一会话内保持" else "输入命令后点击执行，交互式程序请安装 Linux 环境后使用" + System.lineSeparator())
    }

    private fun append(text: String) {
        synchronized(transcript) {
            transcript.append(text)
            if (transcript.length > 200000) {
                transcript.delete(0, transcript.length - 150000)
            }
        }
        NbUi.post {
            if (isFinishing || isDestroyed) return@post
            binding.termOutput.text = synchronized(transcript) { transcript.toString() }
            binding.termScroll.post {
                runCatching { binding.termScroll.fullScroll(ScrollView.FOCUS_DOWN) }
            }
        }
    }

    private fun submit() {
        val line = binding.termInput.text?.toString().orEmpty()
        if (line.isBlank()) return
        val current = session
        if (current == null) {
            NbUi.toast(this, "会话未启动，请切换身份后重试")
            return
        }
        binding.termInput.setText("")
        history.add(line)
        if (history.size > 200) history.removeAt(0)
        historyIndex = history.size
        append((if (linux) "# " else "$ ") + line + System.lineSeparator())
        current.send(line)
    }

    private fun showChannelMenu() {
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
        actions.add(NbSheet.Action("复制全部输出") {
            val text = synchronized(transcript) { transcript.toString() }
            val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("terminal", text))
            NbUi.toast(this, "已复制")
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
                    binding.termInstallText.text = error
                    NbUi.toast(this@BrowserTerminalActivity, error)
                }
            }
        }
    }

    private fun installTools() {
        append(System.lineSeparator() + "[正在安装常用工具，可能需要几分钟]" + System.lineSeparator())
        NbTask.launchHeavy {
            val ok = NbLinux.installTools(this@BrowserTerminalActivity) { line ->
                if (line.isNotBlank()) append(line + System.lineSeparator())
            }
            NbUi.post { NbUi.toast(this@BrowserTerminalActivity, if (ok) "工具安装完成" else "工具安装未完成，请检查网络与镜像源") }
        }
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
