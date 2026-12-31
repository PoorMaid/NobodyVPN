package io.nekohasekai.sagernet.nobody.browser

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserLinuxBinding
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbLinux
import io.nekohasekai.sagernet.nobody.core.NbLinuxTools
import io.nekohasekai.sagernet.nobody.core.NbPriv
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class BrowserLinuxActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserLinuxBinding
    private val busy = AtomicBoolean(false)
    private var installing = false
    private var states: Map<String, Boolean> = emptyMap()
    private val log = StringBuilder()
    private var pendingLog = ""

    private val logLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@registerForActivityResult
        val text = pendingLog
        NbTask.io {
            val ok = runCatching {
                contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                true
            }.getOrDefault(false)
            NbUi.post { NbUi.toast(this@BrowserLinuxActivity, if (ok) "日志已导出" else "导出失败") }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserLinuxBinding.inflate(layoutInflater)
        setContentView(binding.root)
        NbInsets.apply(binding.root, top = true, bottom = true)
        style()
        log.append(NbLinux.readLog(this))
        binding.btnLinuxBack.setOnClickListener { finish() }
        binding.btnLinuxRefresh.setOnClickListener { refresh(true) }
        binding.btnLinuxInstall.setOnClickListener { installEnvironment() }
        binding.btnLinuxTerminal.setOnClickListener { BrowserTerminalActivity.start(this) }
        binding.btnLinuxMore.setOnClickListener { showMore() }
    }

    override fun onResume() {
        super.onResume()
        refresh(false)
    }

    private fun style() {
        binding.linuxCard.background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(if (NbPalette.isLight(this@BrowserLinuxActivity)) 0xFFFFFFFF.toInt() else 0xFF171B22.toInt())
            setStroke(dp(1), if (NbPalette.isLight(this@BrowserLinuxActivity)) 0x12000000 else 0x1AFFFFFF)
        }
        binding.linuxProgress.progressTintList =
            android.content.res.ColorStateList.valueOf(NbPalette.accent(this))
        binding.linuxLog.setBackgroundResource(R.drawable.bg_nobody_row)
    }

    private fun repairRootLinks() {
        if (!NbLinux.installed(this) && !NbLinux.rootfs(this).isDirectory) {
            NbUi.toast(this, "还没有解出过根文件系统，先安装 Linux 环境")
            return
        }
        if (!busy.compareAndSet(false, true)) {
            NbUi.toast(this, "正在执行其他任务，请稍候")
            return
        }
        val root = NbLinux.rootfs(this)
        val started = System.currentTimeMillis()
        io.nekohasekai.sagernet.nobody.core.NbTask.io {
            val fixed = NbLinux.repairLinks(root)
            val ok = NbLinux.complete(root)
            val cost = System.currentTimeMillis() - started
            NbUi.post {
                busy.set(false)
                val text = "改写链接 " + fixed + " 个 · 耗时 " + cost + "ms · 完整性校验 " + (if (ok) "通过" else "未通过")
                NbLinux.appendLog(this@BrowserLinuxActivity, "手动修复根文件系统：" + text)
                if (ok) {
                    NbUi.toast(this@BrowserLinuxActivity, text)
                } else {
                    val detail = NbLinux.diagnose(root)
                    NbUi.toast(this@BrowserLinuxActivity, "仍未通过：" + detail.take(90))
                }
                refresh(false)
            }
        }
    }

    private fun showMore() {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action("一键修复环境", detail = "重建依赖 → 切换镜像 → 刷新索引 → 连通自检") {
            repairAll()
        })
        actions.add(NbSheet.Action("修复根文件系统链接", detail = "把绝对符号链接改写为相对链接，不用重新下载就可以救回已解出的环境") {
            repairRootLinks()
        })
        actions.add(NbSheet.Action("查看安装日志", detail = "安装与解包的每一步记录") {
            showInstallLog()
        })
        actions.add(NbSheet.Action("切换为国内镜像", detail = NbLinux.sourceLabel(this)) {
            NbLinux.useMirror(this)
            NbUi.toast(this, "已切到国内镜像，装工具时会自动生效")
            refresh(false)
        })
        actions.add(NbSheet.Action("切换为官方源", detail = "dl-cdn.alpinelinux.org") {
            NbLinux.useOfficial(this)
            NbUi.toast(this, "已切到官方源")
            refresh(false)
        })
        actions.add(NbSheet.Action("刷新软件索引", detail = "apk update") {
            if (!busy.compareAndSet(false, true)) {
                NbUi.toast(this, "正在处理中")
                return@Action
            }
            showLog("\n" + DOLLAR + " apk update")
            NbTask.launchHeavy {
                val result = NbLinux.execIn(this@BrowserLinuxActivity, "apk update", 300)
                appendLog(result.output)
                NbUi.post {
                    busy.set(false)
                    if (isFinishing || isDestroyed) return@post
                    NbUi.toast(this@BrowserLinuxActivity, if (result.ok) "软件索引已更新" else "索引更新失败，试试切换镜像")
                }
            }
        })
        actions.add(NbSheet.Action("导出安装日志") {
            val text = synchronized(log) { log.toString() }.ifBlank { NbLinux.readLog(this) }
            if (text.isBlank()) {
                NbUi.toast(this, "还没有日志")
                return@Action
            }
            val name = "nobody-linux-" + java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(java.util.Date()) + ".txt"
            pendingLog = text
            logLauncher.launch(name)
        })
        actions.add(NbSheet.Action("复制根目录路径") {
            val path = NbLinux.rootfs(this).absolutePath
            val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("path", path))
            NbUi.toast(this, "已复制")
        })
        if (NbLinux.installed(this)) {
            actions.add(NbSheet.Action("卸载 Linux 环境", danger = true) {
                NbSheet.showConfirm(
                    this,
                    "卸载 Linux 环境",
                    "会删除根文件系统与里面装过的全部工具，浏览器数据不受影响",
                    "卸载",
                    "取消",
                    true,
                ) {
                    NbTask.io {
                        val ok = NbLinux.remove(this@BrowserLinuxActivity)
                        NbUi.post {
                            NbUi.toast(this@BrowserLinuxActivity, if (ok) "已卸载" else "卸载没完成")
                            refresh(false)
                        }
                    }
                }
            })
        }
        NbSheet.showMenu(this, "Linux 环境", "Alpine " + (NbLinux.version(this).ifBlank { "未安装" }), actions)
    }

    private fun refresh(toast: Boolean) {
        NbTask.io {
            NbPriv.warmUp(this@BrowserLinuxActivity)
            val ready = NbLinux.installed(this@BrowserLinuxActivity)
            val version = if (ready) NbLinux.version(this@BrowserLinuxActivity) else ""
            val map = NbLinuxTools.state(this@BrowserLinuxActivity)
            val channel = NbPriv.firstReady(this@BrowserLinuxActivity)
            val size = NbLinux.cachedSize(this@BrowserLinuxActivity)
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                states = map
                renderState(ready, version, channel, size)
                renderTools(ready)
                if (toast) NbUi.toast(this@BrowserLinuxActivity, if (ready) "状态已刷新" else "环境还没安装")
            }
        }
    }

    private fun renderState(ready: Boolean, version: String, channel: Int, size: Long) {
        if (installing) return
        binding.linuxBadge.text = if (ready) "已就绪" else "未安装"
        binding.linuxBadge.setTextColor(if (ready) NbPalette.ok(this) else NbPalette.danger(this))
        binding.linuxHeadline.text = if (ready) "Alpine " + version else "Alpine Linux"
        binding.linuxSub.text = if (ready) {
            "根目录 " + NbLinux.rootfs(this).absolutePath + "\n执行身份 " + NbPriv.label(channel) + " · 已占用 " + sizeText(size)
        } else if (!NbLinux.abiSupported()) {
            "这台设备的 CPU 只支持 32 位，64 位 Linux 环境跑不起来。可以继续用 Android Shell 执行系统命令。"
        } else if (!NbLinux.spaceEnough(this)) {
            "存储空间不足，至少要留出 320MB 才能装下环境与工具。清一点空间再回来。"
        } else {
            "在手机里跑一个独立 Linux：装 Python、SSH、Git 都不动系统。首次安装会下载约 3MB 的根文件系统，全部文件放在应用私有目录，卸载应用即清空。"
        }
        binding.linuxStats.removeAllViews()
        if (ready) {
            addStat(states.count { it.value }.toString() + " / " + NbLinuxTools.ALL.size, "已装工具")
            addStat(if (NbLinux.proot(this).exists()) "proot 就绪" else "缺 proot", "运行组件")
            addStat(NbPriv.label(channel), "执行身份")
        }
        binding.btnLinuxInstall.text = if (ready) "重装环境" else "安装 Linux 环境"
        val usable = NbLinux.abiSupported() && NbLinux.spaceEnough(this)
        binding.btnLinuxInstall.isEnabled = usable
        binding.btnLinuxInstall.alpha = if (usable) 1f else 0.5f
        binding.btnLinuxTerminal.isEnabled = ready
        binding.btnLinuxTerminal.alpha = if (ready) 1f else 0.5f
    }

    private fun addStat(value: String, label: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(20), 0)
        }
        box.addView(TextView(this).apply {
            text = value
            textSize = 14f
            setTextColor(NbPalette.textPrimary(this@BrowserLinuxActivity))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        box.addView(TextView(this).apply {
            text = label
            textSize = 10f
            setTextColor(NbPalette.textSecondary(this@BrowserLinuxActivity))
        })
        binding.linuxStats.addView(box)
    }

    private fun renderTools(ready: Boolean) {
        val host = binding.linuxTools
        host.removeAllViews()
        binding.linuxToolsHint.text = if (!ready) {
            "先安装 Linux 环境，装完这里就能一键装工具"
        } else {
            "点一下卡片开始安装，装完状态自动更新；长按卡片可以重装或卸载"
        }
        for (group in NbLinuxTools.groups()) {
            val list = NbLinuxTools.of(group)
            if (list.isEmpty()) continue
            val done = list.count { states[it.id] == true }
            host.addView(groupHeader(group, list.size, done, sizeSum(list)))
            var row: LinearLayout? = null
            var column = 0
            for (tool in list) {
                if (column == 0) {
                    row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                    }
                    host.addView(
                        row,
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        ),
                    )
                }
                row?.addView(toolCard(tool, ready && states[tool.id] == true, ready))
                if (column == 0) {
                    row?.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(10), 1)
                    })
                }
                column++
                if (column == 2) {
                    column = 0
                    host.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(1, dp(10))
                    })
                }
            }
            if (column == 1) {
                row?.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
                host.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(1, dp(10))
                })
            }
        }
    }

    private fun groupHeader(group: String, total: Int, done: Int, size: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(8), dp(2), dp(8))
        }
        row.addView(TextView(this).apply {
            text = group + " · " + done + "/" + total + " 已装" + (if (size.isNotEmpty()) " · " + size else "")
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(NbPalette.textSecondary(this@BrowserLinuxActivity))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (done < total) {
            row.addView(TextView(this).apply {
                text = "装本组"
                textSize = 11f
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setTextColor(NbPalette.accent(this@BrowserLinuxActivity))
                background = GradientDrawable().apply {
                    cornerRadius = dp(9).toFloat()
                    setColor(NbPalette.accentSoft(this@BrowserLinuxActivity))
                }
                setOnClickListener { installGroup(group) }
            })
        }
        return row
    }

    private fun installGroup(group: String) {
        if (!NbLinux.installed(this)) {
            NbUi.toast(this, "先安装 Linux 环境")
            return
        }
        if (!busy.compareAndSet(false, true)) {
            NbUi.toast(this, "正在处理中，稍等一下")
            return
        }
        val pending = NbLinuxTools.of(group).filter { states[it.id] != true }
        if (pending.isEmpty()) {
            busy.set(false)
            NbUi.toast(this, "这一组已经装好了")
            return
        }
        showLog("\n" + DOLLAR + " 批量安装 " + group + " · " + pending.size + " 项")
        NbTask.launchHeavy {
            var failed = 0
            for (tool in pending) {
                appendLog(DOLLAR + " apk add --no-cache " + tool.packages)
                val ok = NbLinuxTools.install(this@BrowserLinuxActivity, tool) { line -> appendLog(line) }
                if (!ok) failed++
            }
            NbUi.post {
                busy.set(false)
                if (isFinishing || isDestroyed) return@post
                NbLinux.invalidateSize()
                NbUi.toast(
                    this@BrowserLinuxActivity,
                    if (failed == 0) group + " 全部就绪" else group + " 有 " + failed + " 项没装上，看下方输出",
                )
                refresh(false)
            }
        }
    }

    private fun sizeSum(list: List<NbLinuxTools.Tool>): String {
        var total = 0L
        for (tool in list) {
            val raw = tool.size.replace("≈", "").trim()
            if (raw.isEmpty()) continue
            val number = raw.takeWhile { it.isDigit() }.toLongOrNull() ?: continue
            total += if (raw.endsWith("MB")) number else if (raw.endsWith("KB")) number / 1024L else number
        }
        if (total <= 0L) return ""
        return if (total >= 1024L) "≈" + (total / 1024L) + "GB" else "≈" + total + "MB"
    }

    private fun toolCard(tool: NbLinuxTools.Tool, installed: Boolean, ready: Boolean): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            background = cardBackground()
            setPadding(dp(13), dp(12), dp(13), dp(12))
            isClickable = true
            isFocusable = true
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this).apply {
            text = tool.name
            textSize = 14f
            setTextColor(NbPalette.textPrimary(this@BrowserLinuxActivity))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        head.addView(TextView(this).apply {
            text = when {
                !ready -> "待环境"
                installed -> "已安装"
                else -> "未安装"
            }
            textSize = 10f
            setPadding(dp(7), dp(2), dp(7), dp(2))
            setTextColor(if (installed) NbPalette.ok(this@BrowserLinuxActivity) else NbPalette.textSecondary(this@BrowserLinuxActivity))
            background = pillBackground(installed)
        })
        box.addView(head)
        box.addView(TextView(this).apply {
            text = tool.summary + (if (tool.size.isNotEmpty()) " · " + tool.size else "")
            textSize = 11f
            setTextColor(NbPalette.textSecondary(this@BrowserLinuxActivity))
            setPadding(0, dp(6), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        })
        box.setOnClickListener {
            if (!ready) {
                NbUi.toast(this@BrowserLinuxActivity, "先安装 Linux 环境")
                return@setOnClickListener
            }
            if (busy.get()) {
                NbUi.toast(this@BrowserLinuxActivity, "正在处理上一个任务，稍等一下")
                return@setOnClickListener
            }
            if (installed) showToolMenu(tool) else installTool(tool)
        }
        box.setOnLongClickListener {
            if (!ready) {
                NbUi.toast(this@BrowserLinuxActivity, "先安装 Linux 环境")
                return@setOnLongClickListener true
            }
            showToolMenu(tool)
            true
        }
        return box
    }

    private fun cardBackground(): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(15).toFloat()
        setColor(if (NbPalette.isLight(this@BrowserLinuxActivity)) 0xFFFFFFFF.toInt() else 0xFF1A1F27.toInt())
        setStroke(dp(1), if (NbPalette.isLight(this@BrowserLinuxActivity)) 0x14000000 else 0x18FFFFFF)
    }

    private fun pillBackground(installed: Boolean): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(9).toFloat()
        setColor(if (installed) 0x3300C853 else 0x223F8CFF)
    }

    private fun showToolMenu(tool: NbLinuxTools.Tool) {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("安装或更新", R.drawable.ic_baseline_download_24) { installTool(tool) })
        actions.add(NbSheet.Action("复制安装命令", R.drawable.ic_nobody_copy) {
            val text = "apk add --no-cache " + tool.packages
            val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("linux", text))
            NbUi.toast(this@BrowserLinuxActivity, "已复制")
        })
        actions.add(NbSheet.Action("卸载这个工具", R.drawable.ic_nobody_delete, danger = true) { removeTool(tool) })
        NbSheet.showMenu(this, tool.name, tool.summary, actions)
    }

    private fun installTool(tool: NbLinuxTools.Tool) {
        if (!busy.compareAndSet(false, true)) return
        val need = needBytes(tool)
        val free = NbLinux.freeSpace(this)
        if (need > 0L && free in 1L..(need * 2)) {
            busy.set(false)
            NbSheet.showConfirm(
                this,
                "空间可能不够",
                tool.name + " 大约要 " + tool.size + "，当前剩余 " + sizeText(free) + "。空间太紧会让解包失败，建议先清出空间再装。",
                "仍然继续",
                "先清理空间",
                true,
            ) { installToolForce(tool) }
            return
        }
        installToolForce(tool)
    }

    private fun needBytes(tool: NbLinuxTools.Tool): Long {
        val raw = tool.size.replace("≈", "").trim()
        if (raw.isEmpty()) return 0L
        val number = raw.takeWhile { it.isDigit() }.toLongOrNull() ?: return 0L
        return when {
            raw.endsWith("MB") -> number * 1024L * 1024L
            raw.endsWith("KB") -> number * 1024L
            else -> number
        }
    }

    private fun installToolForce(tool: NbLinuxTools.Tool) {
        if (!busy.compareAndSet(false, true)) return
        showLog("\n" + DOLLAR + " apk add --no-cache " + tool.packages)
        NbTask.launchHeavy {
            val ok = NbLinuxTools.install(this@BrowserLinuxActivity, tool) { line -> appendLog(line) }
            NbUi.post {
                busy.set(false)
                if (isFinishing || isDestroyed) return@post
                NbUi.toast(this@BrowserLinuxActivity, if (ok) tool.name + " 安装完成" else tool.name + " 没装上，看看下方输出")
                NbLinux.invalidateSize()
                refresh(false)
            }
        }
    }

    private fun removeTool(tool: NbLinuxTools.Tool) {
        if (!busy.compareAndSet(false, true)) return
        showLog("\n" + DOLLAR + " apk del " + tool.packages)
        NbTask.launchHeavy {
            val ok = NbLinuxTools.remove(this@BrowserLinuxActivity, tool) { line -> appendLog(line) }
            NbUi.post {
                busy.set(false)
                if (isFinishing || isDestroyed) return@post
                NbUi.toast(this@BrowserLinuxActivity, if (ok) tool.name + " 已卸载" else "卸载没有成功")
                NbLinux.invalidateSize()
                refresh(false)
            }
        }
    }

    private fun repairAll() {
        if (!NbLinux.installed(this)) {
            NbUi.toast(this, "先安装 Linux 环境")
            return
        }
        if (!busy.compareAndSet(false, true)) {
            NbUi.toast(this, "正在处理中，稍等一下")
            return
        }
        binding.linuxProgress.visibility = View.VISIBLE
        binding.linuxProgressText.visibility = View.VISIBLE
        binding.linuxProgress.progress = 0
        binding.linuxProgressText.text = "正在修复"
        showLog("\n" + DOLLAR + " 一键修复：依赖 → 软件源 → 索引 → 连通自检")
        NbTask.launchHeavy {
            val report = ArrayList<String>()
            val libs = NbLinux.repairLibs(this@BrowserLinuxActivity)
            report.add("依赖库 " + libs)
            appendLog("依赖库 " + libs)
            NbUi.post {
                binding.linuxProgress.progress = 25
                binding.linuxProgressText.text = "正在切换软件源"
            }
            NbLinux.useMirror(this@BrowserLinuxActivity)
            val label = NbLinux.sourceLabel(this@BrowserLinuxActivity)
            report.add("软件源 " + label)
            appendLog("软件源 " + label)
            NbUi.post {
                binding.linuxProgress.progress = 45
                binding.linuxProgressText.text = "正在更新索引"
            }
            val update = NbLinux.execIn(this@BrowserLinuxActivity, "apk update", 300)
            report.add("索引 " + (if (update.ok) "已更新" else "失败，可能网络不通"))
            appendLog(update.output)
            NbUi.post {
                binding.linuxProgress.progress = 70
                binding.linuxProgressText.text = "正在连通自检"
            }
            val probe = NbLinux.execIn(this@BrowserLinuxActivity, "echo nobody-ok && cat /etc/alpine-release", 90)
            val alive = probe.ok && probe.output.contains("nobody-ok")
            report.add("自检 " + (if (alive) "环境可用，可以正常执行命令" else "环境仍起不来"))
            appendLog(probe.output)
            val diag = NbLinux.diagnose(this@BrowserLinuxActivity)
            appendLog(diag)
            val detail = ArrayList<String>(report)
            detail.add("")
            detail.add("—— 依赖对照 ——")
            detail.addAll(diag.lines())
            if (!alive) {
                detail.add("")
                detail.add("若依赖对照显示全部满足、却仍报找不到库，说明系统加载器没有采纳库路径，请把这页内容发给开发者，改走静态链接方案")
            }
            NbUi.post {
                busy.set(false)
                if (isFinishing || isDestroyed) return@post
                binding.linuxProgress.progress = 100
                binding.linuxProgress.visibility = View.GONE
                binding.linuxProgressText.visibility = View.GONE
                NbLinux.invalidateSize()
                NbSheet.showDetail(
                    this@BrowserLinuxActivity,
                    "一键修复结果",
                    if (alive) "环境已可用" else "环境仍起不来，下面是证据",
                    detail,
                )
                refresh(false)
            }
        }
    }

    private fun installEnvironment() {
        if (!busy.compareAndSet(false, true)) {
            NbUi.toast(this@BrowserLinuxActivity, "正在处理中，稍等一下")
            return
        }
        installing = true
        binding.linuxProgress.visibility = View.VISIBLE
        binding.linuxProgressText.visibility = View.VISIBLE
        binding.linuxProgress.progress = 0
        binding.linuxProgressText.text = "正在准备"
        binding.btnLinuxInstall.isEnabled = false
        NbTask.launchHeavy {
            val error = NbLinux.install(this@BrowserLinuxActivity) { progress ->
                NbUi.post {
                    if (isFinishing || isDestroyed) return@post
                    binding.linuxProgress.progress = progress.percent
                    binding.linuxProgressText.text = progress.message
                }
            }
            NbUi.post {
                busy.set(false)
                installing = false
                if (isFinishing || isDestroyed) return@post
                binding.linuxProgress.visibility = View.GONE
                binding.linuxProgressText.visibility = View.GONE
                binding.btnLinuxInstall.isEnabled = true
                if (error.isBlank()) {
                    NbLinux.invalidateSize()
                    NbUi.toast(this@BrowserLinuxActivity, "Linux 环境已就绪")
                    refresh(false)
                } else {
                    binding.linuxSub.text = error
                    showLog("\n[安装失败] " + error)
                    val tail = NbLinux.readLog(this@BrowserLinuxActivity)
                        .lines()
                        .filter { it.isNotBlank() }
                        .takeLast(40)
                    val detail = ArrayList<String>()
                    detail.add("原因：" + error)
                    detail.add("")
                    detail.add("—— 最近日志 ——")
                    if (tail.isEmpty()) {
                        detail.add("日志为空，说明失败发生在写日志之前")
                    } else {
                        detail.addAll(tail)
                    }
                    detail.add("")
                    detail.add("日志文件：" + NbLinux.logFile(this@BrowserLinuxActivity).absolutePath)
                    detail.add("也可以在终端里执行 cat " + NbLinux.logFile(this@BrowserLinuxActivity).absolutePath)
                    NbSheet.showDetail(
                        this@BrowserLinuxActivity,
                        "安装失败",
                        "下面是完整现场记录",
                        detail,
                        onCopy = {
                            BrowserClip.copy(this@BrowserLinuxActivity, NbLinux.readLog(this@BrowserLinuxActivity), "安装日志")
                        },
                    )
                }
            }
        }
    }

    private fun showInstallLog() {
        val text = NbLinux.readLog(this)
        val lines = text.lines().filter { it.isNotBlank() }.takeLast(60)
        if (lines.isEmpty()) {
            NbUi.toast(this, "还没有安装日志")
            return
        }
        NbSheet.showDetail(
            this,
            "安装日志",
            NbLinux.logFile(this).absolutePath,
            lines,
            onCopy = { BrowserClip.copy(this, text, "安装日志") },
        )
    }

    private fun showLog(line: String) {
        binding.linuxLog.visibility = View.VISIBLE
        appendLog(line)
    }

    private fun appendLog(line: String) {
        if (line.isBlank()) return
        NbLinux.appendLog(this, line)
        synchronized(log) {
            log.append(line.trimEnd()).append('\n')
            if (log.length > 12000) log.delete(0, log.length - 9000)
        }
        NbUi.post {
            if (isFinishing || isDestroyed) return@post
            binding.linuxLog.text = log.toString()
            binding.linuxScroll.post {
                runCatching { binding.linuxScroll.fullScroll(View.FOCUS_DOWN) }
            }
        }
    }


    private fun sizeText(bytes: Long): String = when {
        bytes <= 0L -> "0 B"
        bytes < 1024L -> bytes.toString() + " B"
        bytes < 1024L * 1024L -> (bytes / 1024L).toString() + " KB"
        bytes < 1024L * 1024L * 1024L -> (bytes / 1024L / 1024L).toString() + " MB"
        else -> String.format(Locale.US, "%.2f GB", bytes.toDouble() / 1024 / 1024 / 1024)
    }

    private val DOLLAR = "$"

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        fun start(context: android.content.Context) {
            runCatching {
                context.startActivity(android.content.Intent(context, BrowserLinuxActivity::class.java))
            }
        }
    }
}