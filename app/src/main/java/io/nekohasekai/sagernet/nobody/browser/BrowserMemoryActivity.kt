package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserMemoryBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbAppPerms
import io.nekohasekai.sagernet.nobody.core.NbErr
import io.nekohasekai.sagernet.nobody.core.NbMem
import io.nekohasekai.sagernet.nobody.core.NbMemStats
import io.nekohasekai.sagernet.nobody.core.NbProbeLog
import io.nekohasekai.sagernet.nobody.core.NbPriv
import io.nekohasekai.sagernet.nobody.core.NbSelect
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import kotlinx.coroutines.Job
import java.util.Locale

class BrowserMemoryActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserMemoryBinding
    private lateinit var adapter: ProcAdapter

    private var withPss = true

    private companion object {
        const val MODE_DETAIL = 0
        const val MODE_BRIEF = 1
        const val MODE_MERGE = 2
        const val SORT_DEFAULT = 0
        const val SORT_SIZE = 1
        const val SORT_NAME = 2
        const val SORT_PID = 3
        const val SORT_USER = 4
        const val HEADER = 0
        const val PROC = 1
        const val TYPE_HEADER = 0
        const val TYPE_PROC = 1
    }
    private var snapshot: NbMemStats.Snapshot? = null
    private var rows: List<Row> = emptyList()
    private var token = 0
    private var job: Job? = null
    private var loading = false
    private var viewMode = MODE_DETAIL
    private var sortMode = SORT_DEFAULT
    private var stage = "正在读取内存"
    private var startedAt = 0L
    private val icons = android.util.LruCache<String, Drawable>(80)
    private var colorSystem = 0xFF9E9E9E.toInt()
    private var colorUser = 0xFF42A5F5.toInt()
    private val iconLoading = HashSet<String>()
    private var selectBar: NbSelect.Bar? = null
    private var query = ""
    private var filterMode = 0
    private val collapsed = HashSet<String>()
    private var systemPss = false
    private val select = NbSelect.State { onSelectChanged() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserMemoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        adapter = ProcAdapter()
        binding.mmList.layoutManager = LinearLayoutManager(this)
        binding.mmList.adapter = adapter
        binding.btnMmBack.setOnClickListener { finish() }
        binding.btnMmClose.setOnClickListener { finish() }
        binding.btnMmMore.setOnClickListener { showMore() }
        binding.btnMmClean.setOnClickListener { showCleanModes() }
        binding.btnMmRefresh.setOnClickListener { load(true) }
        binding.btnMmUnit.setOnClickListener { switchUnit() }
        binding.mmTitle.text = "进程与内存"
        val prefs = getSharedPreferences("nb_mem_guard", android.content.Context.MODE_PRIVATE)
        viewMode = prefs.getInt("view_mode", MODE_DETAIL)
        sortMode = prefs.getInt("sort_mode", SORT_DEFAULT)
        selectBar = NbSelect.Bar(this)
        io.nekohasekai.sagernet.nobody.core.NbTextGuard.attach(binding.mmSearch) { next ->
            query = next
            snapshot?.let { render(it) }
        }
        binding.mmFilter.setOnClickListener { cycleFilter() }
        binding.mmBatch.setOnClickListener {
            if (select.active) {
                select.clear()
            } else {
                val first = procRows().firstOrNull()
                if (first == null) NbUi.toast(this, "还没有可选进程") else select.enter(first.pid.toString())
            }
        }
        load(false)
    }

    override fun onResume() {
        super.onResume()
        if (snapshot != null) load(false)
    }

    override fun onDestroy() {
        job?.cancel()
        selectBar?.hide()
        super.onDestroy()
    }

    private fun cycleFilter() {
        filterMode = (filterMode + 1) % 3
        binding.mmFilter.text = when (filterMode) {
            1 -> "应用"
            2 -> "系统"
            else -> "全部"
        }
        snapshot?.let { render(it) }
    }

    private fun toggleGroup(name: String) {
        if (!collapsed.add(name)) collapsed.remove(name)
        snapshot?.let { render(it) }
    }

    private fun switchUnit() {
        withPss = !withPss
        NbUi.toast(this, if (withPss) "切换到 PSS 口径" else "切换到 RSS 口径")
        load(true)
    }

    private fun load(force: Boolean) {
        if (loading && !force) return
        loading = true
        token++
        val current = token
        job?.cancel()
        binding.btnMmUnit.text = if (withPss) "PSS" else "RSS"
        stage = "正在读取内存"
        startedAt = System.currentTimeMillis()
        binding.mmState.text = stage + "…"
        tick(current)
        job = NbTask.launchHeavy {
            val context = this@BrowserMemoryActivity.applicationContext
            val quick = runCatching { NbMemStats.ramOf(context) }.getOrNull()
            if (quick != null) {
                NbUi.postAlive(this@BrowserMemoryActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    if (current != token) return@postAlive
                    stage = "正在读取进程"
                    renderRam(quick)
                }
            }
            val fallback = NbMemStats.Snapshot(
                quick ?: NbMemStats.ramOf(context),
                emptyList(),
                false,
                NbPriv.best(context),
                "",
            )
            val data = runCatching { NbMemStats.snapshot(context, withPss, systemPss) }.getOrElse {
                fallback.copy(
                    note = "读取进程失败：" + (it.message ?: it.javaClass.simpleName),
                    diag = listOf("异常 · " + it.javaClass.simpleName + " · " + (it.message ?: "")),
                )
            }
            NbUi.postAlive(this@BrowserMemoryActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (current != token) return@postAlive
                loading = false
                snapshot = data
                render(data)
            }
        }
    }

    private fun tick(target: Int) {
        val view = binding.mmState
        view.postDelayed(object : Runnable {
            override fun run() {
                if (target != token || !loading) return
                val sec = (System.currentTimeMillis() - startedAt) / 1000L
                if (sec >= 20L) {
                    loading = false
                    view.text = "读取超时 20 秒 · 停在「" + stage + "」，点右上角菜单里的「读取诊断」看每一步结果"
                    return
                }
                view.text = stage + "… 已用 " + sec + " 秒"
                view.postDelayed(this, 500)
            }
        }, 300)
    }

    private fun renderRam(ram: NbMemStats.Ram) {
        val accent = NbPalette.accent(this)
        val track = NbPalette.textSecondary(this)
        binding.mmRamText.text = buildString {
            append("物理内存 · 已用 ")
            append(NbMemStats.sizeText(ram.used))
            append(" / 共 ")
            append(NbMemStats.sizeText(ram.total))
            if (ram.total > 0L) {
                append("（")
                append(String.format(Locale.US, "%.1f", ram.used * 100.0 / ram.total))
                append("%）")
            }
        }
        val ramRatio = if (ram.total > 0L) (ram.used.toFloat() / ram.total).coerceIn(0f, 1f) else 0f
        binding.mmBarRam.setRatio(ramRatio, if (ram.low) 0xFFE53935.toInt() else accent, track)
        if (ram.swapTotal > 0L) {
            binding.mmSwapText.text = "虚拟内存 · 已用 " + NbMemStats.sizeText(ram.swapUsed) +
                " / 共 " + NbMemStats.sizeText(ram.swapTotal)
            val swapRatio = (ram.swapUsed.toFloat() / ram.swapTotal).coerceIn(0f, 1f)
            binding.mmBarSwap.setRatio(swapRatio, 0xFF7E57C2.toInt(), track)
            binding.mmBarSwap.visibility = View.VISIBLE
        } else {
            binding.mmSwapText.text = "虚拟内存 · 本机未启用 Swap"
            binding.mmBarSwap.clear()
            binding.mmBarSwap.visibility = View.GONE
        }
    }

    private fun mergeByPkg(procs: List<NbMemStats.Proc>): List<NbMemStats.Proc> {
        val map = LinkedHashMap<String, NbMemStats.Proc>(procs.size)
        for (item in procs) {
            val key = if (item.pkg.isBlank()) "pid:" + item.pid else item.pkg
            val old = map[key]
            map[key] = if (old == null) item else old.copy(
                label = if (old.label.length >= item.label.length) old.label else item.label,
                pss = old.pss + item.pss,
                rss = old.rss + item.rss,
                vsz = old.vsz + item.vsz,
                service = old.service || item.service,
                foreground = old.foreground || item.foreground,
            )
        }
        return map.values.toList()
    }

    private fun render(data: NbMemStats.Snapshot) {
        renderRam(data.ram)
        colorSystem = NbPalette.textSecondary(this)
        colorUser = NbPalette.accent(this)
        trackColor = NbPalette.textSecondary(this)
        binding.mmLegend.text = legendText()
        binding.mmNote.text = "系统内存 共 " + NbMemStats.sizeText(data.ram.total) +
            " · 已用 " + NbMemStats.sizeText(data.ram.used) +
            " · 剩余 " + NbMemStats.sizeText(data.ram.available) +
            "\n" + data.note + " · 线程 " + NbMemStats.threadCount() + " 条 · " +
            NbMemStats.apiHint()
        val list = ArrayList<Row>()
        var kept = 0
        for (proc in data.procs) if (proc.protected) kept++
        val keyword = query.trim().lowercase(Locale.US)
        val slice = when (viewMode) {
            MODE_BRIEF -> data.procs.filter { !it.system }
            MODE_MERGE -> mergeByPkg(data.procs)
            else -> data.procs
        }
        val filtered = slice.filter { proc ->
            val modeOk = when (filterMode) {
                1 -> !proc.system
                2 -> proc.system
                else -> true
            }
            if (!modeOk) return@filter false
            if (keyword.isBlank()) return@filter true
            proc.label.lowercase(Locale.US).contains(keyword) ||
                proc.pkg.lowercase(Locale.US).contains(keyword) ||
                proc.pid.toString() == keyword ||
                proc.user.lowercase(Locale.US) == keyword
        }
        val sorted = when (sortMode) {
            SORT_SIZE -> filtered.sortedByDescending { it.size }
            SORT_NAME -> filtered.sortedBy { it.label.lowercase(Locale.US) }
            SORT_PID -> filtered.sortedBy { it.pid }
            SORT_USER -> filtered.sortedBy { it.user }
            else -> filtered
        }
        val grouped = viewMode == MODE_DETAIL
        val seen = HashSet<String>()
        for (proc in sorted) {
            val group = when {
                proc.foreground -> "前台应用"
                proc.system -> "系统与内核"
                else -> "后台应用"
            }
            if (grouped) {
                if (seen.add(group)) {
                    val folded = collapsed.contains(group)
                    list.add(Row(HEADER, if (folded) group + "（已折叠，点开）" else group, "", "", 0L, false, "", group))
                }
                if (collapsed.contains(group)) continue
            }
            val share = if (data.ram.total > 0L) proc.size * 100.0 / data.ram.total else 0.0
            val shareText = String.format(Locale.US, "%.1f", share)
            val sub = buildString {
                append(if (proc.pkg.isBlank()) "pid " + proc.pid else proc.pkg + " · pid " + proc.pid)
                append(" · ").append(proc.user)
                if (proc.vsz > 0L) append(" · VSZ ").append(NbMemStats.sizeText(proc.vsz))
                if (proc.protected) append(" · 受保护")
            }
            val state = NbMemStats.sizeText(proc.size) + " · " + shareText + "%" +
                (if (proc.pss > 0L) " · PSS" else " · RSS")
            list.add(
                Row(
                    kind = PROC,
                    title = proc.label,
                    sub = sub,
                    state = state,
                    size = proc.size,
                    protected = proc.protected,
                    pkg = proc.pkg,
                    group = when {
                        proc.foreground -> "前台应用"
                        proc.system -> "系统与内核"
                        else -> "后台应用"
                    },
                    isSystem = proc.system,
                    pid = proc.pid,
                    user = proc.user,
                ),
            )
        }
        rows = list
        adapter.submit(list)
        binding.mmEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        val channel = NbPriv.best(this)
        val killedHint = if (channel == NbPriv.APP) {
            " · 通道 应用沙箱，结束进程需授权"
        } else {
            " · 通道 " + NbPriv.label(channel)
        }
        val sysCount = data.procs.count { it.system }
        val userCount = data.procs.count { !it.system }
        val cost = if (data.elapsed > 0L) " · 耗时 " + (data.elapsed / 100 / 10.0) + " 秒" else ""
        binding.mmState.text = "共 " + data.procs.size + " 个进程 · 应用 " + userCount + " · 系统 " + sysCount +
            " · 保留 " + kept + " 个受保护进程" + killedHint + cost
        if (data.procs.size <= 1) {
            binding.mmState.text = "仅 " + data.procs.size + " 个可见进程 · " + data.note
        }
    }

    private fun legendText(): CharSequence {
        val builder = SpannableStringBuilder()
        builder.append("● 自装应用")
        builder.setSpan(
            ForegroundColorSpan(colorUser),
            0,
            builder.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        builder.append("    ")
        val start = builder.length
        builder.append("● 系统应用")
        builder.setSpan(
            ForegroundColorSpan(colorSystem),
            start,
            builder.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        builder.append("    ● 受保护进程不会被清理")
        return builder
    }

    private fun showCleanModes() {
        val data = snapshot
        if (data == null) {
            NbUi.toast(this, "还没有读到进程列表，请稍后再试")
            return
        }
        val actions = ArrayList<NbSheet.Action>(5)
        for ((mode, name) in NbMemStats.MODES) {
            actions.add(
                NbSheet.Action(name, 0, detail = NbMemStats.modeNote(mode)) {
                    runClean(mode)
                },
            )
        }
        NbSheet.showMenu(
            this,
            "清理内存",
            "当前可用 " + NbMemStats.sizeText(data.ram.available) + "，共 " + NbMemStats.sizeText(data.ram.total),
            actions,
        )
    }

    private fun runClean(mode: Int) {
        val data = snapshot ?: return
        val needForce = mode >= NbMemStats.MODE_DEEP
        if (needForce && NbPriv.firstReady(this) == NbPriv.APP) {
            NbSheet.showConfirm(
                this,
                "缺少提权通道",
                "「" + NbMemStats.labelOf(mode) + "」需要强制结束其他应用，当前没有 Root、Shizuku 或 Dhizuku 通道，可以改用标准清理。",
                "用标准清理",
            ) {
                execute(NbMemStats.MODE_STANDARD, data.procs)
            }
            return
        }
        execute(mode, data.procs)
    }

    private fun execute(mode: Int, procs: List<NbMemStats.Proc>) {
        binding.mmState.text = "正在清理…"
        binding.btnMmClean.isEnabled = false
        binding.btnMmClean.alpha = 0.5f
        job = NbTask.launchHeavy {
            val report = NbMemStats.clean(this@BrowserMemoryActivity, mode, procs)
            val after = NbMemStats.snapshot(this@BrowserMemoryActivity, withPss, systemPss)
            NbUi.postAlive(this@BrowserMemoryActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                binding.btnMmClean.isEnabled = true
                binding.btnMmClean.alpha = 1f
                snapshot = after
                render(after)
                NbSheet.showDetail(
                    this@BrowserMemoryActivity,
                    report.mode,
                    "结束 " + report.killed + " 个，跳过 " + report.skipped + " 个",
                    listOf(
                        report.detail,
                        "执行通道：" + NbPriv.label(NbPriv.best(this@BrowserMemoryActivity)),
                        "",
                        "清理后可用 " + NbMemStats.sizeText(after.ram.available) + " / 共 " + NbMemStats.sizeText(after.ram.total),
                        "白名单与系统核心始终保留，不会影响正常使用。",
                    ),
                )
            }
        }
    }

    private fun showPrivChannel() {
        NbTask.io {
            NbPriv.warmUp(this)
            val status = NbPriv.status(this)
            val channel = NbPriv.firstProcessChannel(this)
            NbUi.postAlive(this@BrowserMemoryActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                val lines = arrayListOf(
                    "Root：" + if (status.root) "可用" else "不可用",
                    "Shizuku：" + when {
                        !status.shizukuInstalled -> "未安装"
                        !status.shizukuAlive -> "服务未运行"
                        !status.shizukuGranted -> "未授权本应用"
                        else -> "已授权"
                    },
                    "Dhizuku：" + when {
                        !status.dhizukuInstalled -> "未安装"
                        !status.dhizukuReady -> "未初始化"
                        !status.dhizukuGranted -> "未授权本应用"
                        else -> "已授权"
                    },
                    "结束进程通道：" + NbPriv.label(channel),
                    "结束方式：am force-stop（Shizuku 或 Root 身份执行），失败时自动降级为 am kill。",
                )
                val actions = arrayListOf<NbSheet.Action>()
                actions.add(
                    NbSheet.Action("重新检测", R.drawable.ic_baseline_refresh_24, emphasized = true) {
                        NbTask.io {
                            NbPriv.clearProbe()
                            NbPriv.warmUp(this)
                            val next = NbPriv.firstProcessChannel(this)
                            NbUi.postAlive(this@BrowserMemoryActivity) {
                                NbUi.toast(this@BrowserMemoryActivity, "当前结束进程通道：" + NbPriv.label(next))
                                load(true)
                            }
                        }
                    },
                )
                actions.add(NbSheet.Action("连接 Shizuku", R.drawable.ic_baseline_security_24) {
                    NbPriv.requestShizuku(this@BrowserMemoryActivity) { ok, message ->
                        NbUi.toast(this@BrowserMemoryActivity, if (ok) "Shizuku 已授权" else message)
                    }
                })
                NbSheet.showMenu(this@BrowserMemoryActivity, "提权通道", lines.joinToString("\n"), actions)
            }
        }
    }

    private fun showMore() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("刷新进程列表", R.drawable.ic_baseline_refresh_24) { load(true) })
        actions.add(
            NbSheet.Action(
                "内存口径：" + (if (withPss) "PSS" else "RSS"),
                R.drawable.ic_baseline_rule_folder_24,
                detail = if (withPss) "PSS 含共享内存按比例分摊，更接近真实占用" else "RSS 为常驻物理内存，会把共享内存重复计入",
            ) { switchUnit() },
        )
        actions.add(
            NbSheet.Action(
                "显示档位：" + viewName(),
                R.drawable.ic_baseline_view_list_24,
                detail = "详细列出全部进程，精简只看自装应用，合并进程按应用汇总",
            ) { chooseViewMode() }
        )
        actions.add(
            NbSheet.Action(
                "排序：" + sortName(),
                R.drawable.ic_baseline_swap_horiz_24,
                detail = "按内存占用、名称、进程号或所属用户排列",
            ) { chooseSortMode() }
        )
        actions.add(
            NbSheet.Action(
                "系统进程内存：" + (if (systemPss) "已加载" else "按需加载"),
                R.drawable.ic_av_playlist_add,
                detail = "加载后会给系统与内核进程也算 PSS，耗时更长；默认只算应用进程",
            ) {
                systemPss = !systemPss
                NbUi.toast(this, if (systemPss) "将读取系统进程内存，扫描会久一些" else "系统进程不再计算 PSS，扫描更快")
                load(true)
            },
        )
        actions.add(
            NbSheet.Action(
                "分组：" + if (collapsed.isEmpty()) "全部展开" else "已折叠 " + collapsed.size + " 组",
                R.drawable.ic_baseline_layers_24,
                detail = "点分组标题也能折叠，减少滚动距离",
            ) {
                if (collapsed.isEmpty()) {
                    collapsed.add("前台应用")
                    collapsed.add("后台应用")
                    collapsed.add("系统与内核")
                } else {
                    collapsed.clear()
                }
                snapshot?.let { render(it) }
            },
        )
        actions.add(NbSheet.Action("清理模式说明", R.drawable.ic_baseline_info_24) { showCleanModes() })
        actions.add(
            NbSheet.Action(
                "读取诊断",
                R.drawable.ic_baseline_bug_report_24,
                detail = "看每一步通道探测的耗时与结果，失败时会写清原因",
            ) { showDiag() }
        )
        actions.add(
            NbSheet.Action(
                "提权通道",
                R.drawable.ic_baseline_security_24,
                detail = "结束进程依赖 Root / Shizuku，Dhizuku 只提供系统 API 权限",
            ) { showPrivChannel() }
        )
        actions.add(NbSheet.Action("白名单管理", R.drawable.ic_baseline_lock_24, detail = "白名单内的应用永远不会被结束") {
            showWhiteList()
        })
        actions.add(NbSheet.Action("释放自身缓存", R.drawable.ic_action_delete) {
            val freed = NbMem.trim(android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
            NbMem.gc()
            NbUi.toast(this, "已释放 " + freed + " 项缓存")
            load(true)
        })
        actions.add(NbSheet.Action("内存与线程看板", R.drawable.ic_baseline_view_list_24) {
            runCatching { startActivity(Intent(this, BrowserCheckupActivity::class.java)) }
                .onFailure { NbUi.toast(this, "打开失败：" + NbErr.text(it)) }
        })
        actions.add(NbSheet.Action("应用管理", R.drawable.ic_baseline_apps_24) {
            runCatching { startActivity(Intent(this, BrowserAppsActivity::class.java)) }
                .onFailure { NbUi.toast(this, "打开失败：" + NbErr.text(it)) }
        })
        NbSheet.showMenu(this, "进程与内存", "共 " + rows.count { it.kind == PROC } + " 个进程", actions)
    }

    private fun viewName(): String = when (viewMode) {
        MODE_BRIEF -> "精简"
        MODE_MERGE -> "合并进程"
        else -> "详细"
    }

    private fun sortName(): String = when (sortMode) {
        SORT_SIZE -> "内存"
        SORT_NAME -> "名称"
        SORT_PID -> "进程号"
        SORT_USER -> "用户"
        else -> "默认"
    }

    private fun chooseViewMode() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("详细", detail = "按前台、后台、系统与内核分组列出全部进程") {
            viewMode = MODE_DETAIL
            savePrefs()
            snapshot?.let { render(it) }
        })
        actions.add(NbSheet.Action("精简", detail = "只列出自装应用，一眼看清谁在吃内存") {
            viewMode = MODE_BRIEF
            savePrefs()
            snapshot?.let { render(it) }
        })
        actions.add(NbSheet.Action("合并进程", detail = "同一应用的多个进程合并为一条，内存相加") {
            viewMode = MODE_MERGE
            savePrefs()
            snapshot?.let { render(it) }
        })
        NbSheet.showMenu(this, "显示档位", "当前 " + viewName(), actions)
    }

    private fun chooseSortMode() {
        val items = listOf(
            "默认" to "前台优先，再按内存从大到小",
            "内存" to "按占用从大到小",
            "名称" to "按进程名升序",
            "进程号" to "按 pid 升序",
            "用户" to "按所属用户分组排列",
        )
        val actions = arrayListOf<NbSheet.Action>()
        for ((index, pair) in items.withIndex()) {
            actions.add(NbSheet.Action(pair.first, detail = pair.second) {
                sortMode = index
                savePrefs()
                snapshot?.let { render(it) }
            })
        }
        NbSheet.showMenu(this, "排序方式", "当前 " + sortName(), actions)
    }

    private fun savePrefs() {
        getSharedPreferences("nb_mem_guard", android.content.Context.MODE_PRIVATE).edit()
            .putInt("view_mode", viewMode)
            .putInt("sort_mode", sortMode)
            .apply()
    }

    private fun showDiag() {
        val data = snapshot
        val lines = ArrayList<String>(40)
        if (data != null) {
            lines.add("快照 · 耗时 " + (data.elapsed / 100 / 10.0) + " 秒 · 进程 " + data.procs.size + " 个")
            lines.add("通道 · " + NbPriv.label(data.channel) + " · " + data.note)
            lines.add("")
            lines.add("阶段明细")
            if (data.diag.isEmpty()) lines.add("（无）") else lines.addAll(data.diag)
            lines.add("")
        }
        lines.add("通道状态")
        lines.add(NbProbeLog.channels(this))
        lines.add("")
        lines.add("最近调用（新→旧 500 条内）")
        val log = NbProbeLog.list()
        if (log.isEmpty()) {
            lines.add("（还没有记录）")
        } else {
            for (i in log.indices.reversed()) {
                if (lines.size > 90) break
                lines.add(log[i])
            }
        }
        val body = lines.joinToString("\n")
        NbSheet.showDetail(
            this,
            "读取诊断",
            "把这一段整段复制发出去，就能直接定位卡在哪一步",
            lines,
            onCopy = { BrowserClip.copy(this, body, "诊断记录") },
        )
    }

    private fun showWhiteList() {
        val white = NbMemStats.whitelist(this)
        if (white.isEmpty()) {
            NbUi.toast(this, "白名单为空，可在进程菜单里加入")
            return
        }
        val actions = ArrayList<NbSheet.Action>(white.size)
        for (pkg in white) {
            actions.add(
                NbSheet.Action(pkg, R.drawable.ic_baseline_lock_24, danger = true, detail = "点击移出白名单") {
                    NbMemStats.toggleWhite(this, pkg)
                    NbUi.toast(this, "已移出白名单：" + pkg)
                    load(true)
                },
            )
        }
        NbSheet.showMenu(this, "白名单", white.size.toString() + " 个应用", actions)
    }

    private fun showProcDetail(row: Row) {
        NbUi.toast(this, "正在读取进程详情…")
        NbTask.io {
            val channel = NbPriv.firstProcessChannel(this)
            val detail = NbMemStats.detail(this, row.pid, channel)
            NbUi.postAlive(this@BrowserMemoryActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                val lines = ArrayList<String>(detail.lines.size + 6)
                lines.add("进程：" + row.title)
                lines.add("PID：" + row.pid)
                if (row.pkg.isNotBlank()) lines.add("包名：" + row.pkg)
                lines.add("用户：" + row.user + " · 类别：" + (if (row.isSystem) "系统" else "应用") +
                    (if (row.protected) " · 受保护" else ""))
                lines.add("当前口径：" + (if (withPss) "PSS " else "RSS ") + NbMemStats.sizeText(row.size))
                lines.addAll(detail.lines)
                lines.add("读取通道：" + NbPriv.label(channel))
                NbSheet.showDetail(this@BrowserMemoryActivity, "进程详情", row.title, lines, onCopy = {})
            }
        }
    }

    private fun showProcMenu(row: Row) {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(
            NbSheet.Action("结束运行", R.drawable.ic_baseline_layers_24, emphasized = true, detail = "先按后台结束，失败再走强制结束") {
                stopProc(row)
            },
        )
        actions.add(
            NbSheet.Action("进程详情", R.drawable.ic_baseline_info_24, section = "查看", detail = "线程数、PSS 明细、回收优先级、CPU 时间") {
                showProcDetail(row)
            },
        )
        actions.add(
            NbSheet.Action("强制停止应用", R.drawable.ic_action_delete, section = "结束方式", detail = "am force-stop，按包名停掉整组进程") {
                forceStopPkg(row)
            },
        )
        if (row.pkg.isNotBlank()) {
            val same = procRows().filter { it.pkg == row.pkg && it.pid != row.pid }
            if (same.isNotEmpty()) {
                actions.add(
                    NbSheet.Action("结束同包全部进程", R.drawable.ic_baseline_layers_24, section = "结束方式", detail = "同包还有 " + same.size + " 个进程") {
                        batchStop(procRows().filter { it.pkg == row.pkg }, true)
                    },
                )
            }
        }
        actions.add(
            NbSheet.Action("调整优先级", R.drawable.ic_action_settings, section = "高级", detail = "renice：数值越大越晚被回收") {
                choosePriority(row)
            },
        )
        actions.add(NbSheet.Action("复制 PID", R.drawable.ic_nobody_copy, section = "高级") {
            BrowserClip.copy(this, row.pid.toString(), "PID")
        })
        actions.add(
            NbSheet.Action("强制结束（kill -9）", R.drawable.ic_action_delete, danger = true, detail = "立即杀掉进程，系统组件可能引起界面重启") {
                NbSheet.showConfirm(
                    this,
                    "强制结束 " + row.title,
                    (if (row.protected) "该进程在白名单保护范围内，" else if (row.isSystem) "该进程属于关键系统组件，" else "") +
                        "kill -9 会立即终止它，可能引起界面重启、通知丢失或功能短暂异常，确认继续？",
                    "强制结束",
                    "取消",
                    true,
                ) {
                    doStop(row, true)
                }
            },
        )
        if (row.pkg.isNotBlank()) {
            actions.add(NbSheet.Action("打开应用", R.drawable.ic_nobody_open_in_new_24) {
                val intent = runCatching { packageManager.getLaunchIntentForPackage(row.pkg) }.getOrNull()
                if (intent == null) {
                    NbUi.toast(this, "它没有可启动的界面")
                } else {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { startActivity(intent) }
                        .onFailure { NbUi.toast(this, "启动失败：" + NbErr.text(it)) }
                }
            })
            actions.add(
                NbSheet.Action(
                    if (row.protected) "移出白名单" else "加入白名单",
                    R.drawable.ic_baseline_lock_24,
                    detail = "白名单内的应用不会被任何清理模式结束",
                ) {
                    val added = NbMemStats.toggleWhite(this, row.pkg)
                    NbUi.toast(this, if (added) "已加入白名单：" + row.pkg else "已移出白名单：" + row.pkg)
                    load(true)
                },
            )
            actions.add(NbSheet.Action("权限管理", R.drawable.ic_baseline_security_24) {
                val intent = Intent(this, BrowserAppPermActivity::class.java)
                intent.putExtra(BrowserAppPermActivity.EXTRA_PKG, row.pkg)
                runCatching { startActivity(intent) }
                    .onFailure { NbUi.toast(this, "打开失败：" + NbErr.text(it)) }
            })
            actions.add(NbSheet.Action("应用信息", R.drawable.ic_baseline_info_24) {
                val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                intent.data = android.net.Uri.parse("package:" + row.pkg)
                runCatching { startActivity(intent) }
                    .onFailure { NbUi.toast(this, "打开失败：" + NbErr.text(it)) }
            })
        }
        actions.add(NbSheet.Action("复制进程名", R.drawable.ic_nobody_copy) {
            BrowserClip.copy(this, row.title, "进程名")
        })
        if (row.pkg.isNotBlank()) {
            actions.add(NbSheet.Action("复制包名", R.drawable.ic_nobody_copy) {
                BrowserClip.copy(this, row.pkg, "包名")
            })
        }
        NbSheet.showMenu(this, row.title, row.sub, actions)
    }

    private fun forceStopPkg(row: Row) {
        if (row.pkg.isBlank()) {
            NbUi.toast(this, "这个进程没有包名，只能用 kill 结束")
            return
        }
        NbSheet.showConfirm(
            this,
            "强制停止 " + row.pkg,
            "会通过 am force-stop 停掉该应用的全部进程，比单个 kill 更彻底，应用下次打开会重新启动。",
            "强制停止",
            "取消",
            true,
        ) {
            binding.mmState.text = "正在强制停止 " + row.pkg + "…"
            job = NbTask.launchHeavy {
                val channel = NbPriv.firstProcessChannel(this@BrowserMemoryActivity)
                val ok = NbMemStats.forceStopPackage(this@BrowserMemoryActivity, row.pkg, channel)
                val after = NbMemStats.snapshot(this@BrowserMemoryActivity, withPss, systemPss)
                NbUi.postAlive(this@BrowserMemoryActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    snapshot = after
                    render(after)
                    NbUi.toast(this@BrowserMemoryActivity, if (ok) "已强制停止 " + row.pkg else "强制停止失败 · 需要 Root 或 Shizuku 通道")
                }
            }
        }
    }

    private fun choosePriority(row: Row) {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("降低优先级（renice 19）", 0, detail = "更容易被系统回收，适合后台常驻进程") {
            applyPriority(row, 19)
        })
        actions.add(NbSheet.Action("默认优先级（renice 0）", 0, detail = "恢复系统默认") {
            applyPriority(row, 0)
        })
        actions.add(NbSheet.Action("提高优先级（renice -10）", 0, danger = true, detail = "更常驻，过度使用会增加耗电") {
            applyPriority(row, -10)
        })
        NbSheet.showMenu(this, "调整 " + row.title + " 的优先级", "renice", actions)
    }

    private fun applyPriority(row: Row, value: Int) {
        NbTask.io {
            val channel = NbPriv.firstProcessChannel(this)
            val ok = NbMemStats.renice(this, row.pid, value, channel)
            NbUi.postAlive(this@BrowserMemoryActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                NbUi.toast(this@BrowserMemoryActivity, if (ok) "优先级已调整为 " + value else "调整失败 · 需要 Root 或 Shizuku 通道")
            }
        }
    }

    private fun stopProc(row: Row) {
        if (row.pkg == packageName) {
            NbUi.toast(this, "不能结束当前应用自身")
            return
        }
        if (row.pkg.isBlank() && row.pid <= 0) {
            NbUi.toast(this, "这个进程没有可用的标识，无法结束")
            return
        }
        if (row.protected || row.isSystem) {
            val what = if (row.isSystem) "这是系统进程" else "这是受保护进程"
            NbSheet.showConfirm(
                this,
                "结束 " + row.title,
                what + "，结束后可能影响系统功能或当前使用体验，确认继续？",
                "仍然结束",
                "取消",
                true,
            ) {
                doStop(row, false)
            }
            return
        }
        doStop(row, false)
    }

    private fun doStop(row: Row, force: Boolean) {
        binding.mmState.text = "正在结束 " + row.title + "…"
        job = NbTask.launchHeavy {
            var ok = false
            var fail = ""
            if (force || row.pkg.isBlank()) {
                val killed = NbMemStats.killPid(this@BrowserMemoryActivity, row.pid)
                ok = killed.ok
                if (!ok) fail = killed.output.trim()
            } else {
                val soft = NbMemStats.killBackground(this@BrowserMemoryActivity, row.pkg)
                if (soft) {
                    ok = true
                } else {
                    val hard = NbMemStats.forceStop(this@BrowserMemoryActivity, row.pkg)
                    ok = hard.ok
                    if (!ok) fail = hard.output.trim()
                }
            }
            val after = NbMemStats.snapshot(this@BrowserMemoryActivity, withPss, systemPss)
            NbUi.postAlive(this@BrowserMemoryActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                snapshot = after
                render(after)
                val message = if (ok) {
                    "已结束 " + row.title
                } else {
                    "结束失败：" + fail.take(90).ifBlank { "需要 Root 或 Shizuku 通道" }
                }
                NbUi.toast(this@BrowserMemoryActivity, message)
            }
        }
    }

    private fun procRows(): List<Row> = rows.filter { it.kind == PROC }

    private fun pickedRows(): List<Row> = procRows().filter { select.has(it.pid.toString()) }

    private fun onSelectChanged() {
        adapter.notifyDataSetChanged()
        val bar = selectBar ?: return
        if (!select.active) {
            bar.hide()
            return
        }
        val picked = pickedRows()
        val actions = arrayListOf<NbSelect.Act>()
        actions.add(NbSelect.Act("结束运行") { batchStop(picked, false) })
        actions.add(NbSelect.Act("强制结束", danger = true) { batchStop(picked, true) })
        actions.add(NbSelect.Act("加入白名单") { batchWhite(picked, true) })
        actions.add(NbSelect.Act("移出白名单") { batchWhite(picked, false) })
        actions.add(NbSelect.Act("复制信息") { copyRows(picked) })
        bar.render(
            picked.size,
            procRows().size,
            actions,
            onAll = { select.selectAll(procRows().map { it.pid.toString() }) },
            onInvert = { select.invert(procRows().map { it.pid.toString() }) },
            onCancel = { select.clear() },
        )
    }

    private fun batchStop(list: List<Row>, force: Boolean) {
        if (list.isEmpty()) return
        val guarded = list.count { it.protected }
        val body = StringBuilder()
        body.append("将结束 ").append(list.size).append(" 个进程")
        if (guarded > 0) {
            body.append("，其中 ").append(guarded).append(" 个为受保护或系统进程，结束可能影响系统稳定性")
        }
        NbSheet.showConfirm(
            this,
            if (force) "强制结束进程" else "结束进程",
            body.toString(),
            "结束",
            "取消",
            force || guarded > 0,
        ) {
            binding.mmState.text = "正在结束 " + list.size + " 个进程…"
            job = NbTask.launchHeavy {
                var ok = 0
                val fails = ArrayList<String>()
                for (row in list) {
                    var done = false
                    if (force || row.pkg.isBlank()) {
                        done = NbMemStats.killPid(this@BrowserMemoryActivity, row.pid).ok
                    } else {
                        done = NbMemStats.killBackground(this@BrowserMemoryActivity, row.pkg)
                        if (!done) {
                            done = NbMemStats.forceStop(this@BrowserMemoryActivity, row.pkg).ok
                        }
                    }
                    if (done) ok++ else if (fails.size < 4) fails.add(row.title)
                }
                val after = NbMemStats.snapshot(this@BrowserMemoryActivity, withPss)
                NbUi.postAlive(this@BrowserMemoryActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    snapshot = after
                    render(after)
                    select.clear()
                    val tail = if (fails.isEmpty()) "" else " · 失败 " + fails.joinToString("、")
                    NbUi.toast(this@BrowserMemoryActivity, "已结束 " + ok + " 个进程" + tail)
                }
            }
        }
    }

    private fun batchWhite(list: List<Row>, add: Boolean) {
        if (list.isEmpty()) return
        val current = NbMemStats.whitelist(this)
        var changed = 0
        for (row in list) {
            if (row.pkg.isBlank()) continue
            if (current.contains(row.pkg) == add) continue
            NbMemStats.toggleWhite(this, row.pkg)
            changed++
        }
        select.clear()
        NbUi.toast(this, if (changed == 0) "没有需要变更的进程" else (if (add) "已加入白名单 " else "已移出白名单 ") + changed + " 项")
        load(true)
    }

    private fun copyRows(list: List<Row>) {
        if (list.isEmpty()) return
        val text = list.joinToString("\n") { row ->
            row.title + "  " + row.pkg + "  PID " + row.pid + "  " + NbMemStats.sizeText(row.size) +
                (if (row.protected) "  受保护" else "")
        }
        BrowserClip.copy(this, text, "进程信息")
    }

    private var trackColor: Int = 0

    private data class Row(
        val kind: Int,
        val title: String,
        val sub: String,
        val state: String,
        val size: Long,
        val protected: Boolean,
        val pkg: String,
        val group: String,
        val isSystem: Boolean = false,
        val pid: Int = 0,
        val user: String = "",
    )

    private inner class ProcAdapter : RecyclerView.Adapter<ProcAdapter.Holder>() {

        private var data: List<Row> = emptyList()
        private var total = 0L

        fun submit(list: List<Row>) {
            data = list
            total = list.filter { it.kind == PROC }.sumOf { it.size }
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = data.size

        override fun getItemViewType(position: Int): Int = if (data[position].kind == HEADER) TYPE_HEADER else TYPE_PROC

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val layout = if (viewType == TYPE_HEADER) R.layout.item_nobody_group else R.layout.item_nobody_proc
            return Holder(LayoutInflater.from(parent.context).inflate(layout, parent, false))
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val row = data[position]
            if (row.kind == HEADER) {
                holder.bindHeader(row.title, data.count { it.kind == PROC && it.group == row.group })
                holder.itemView.setOnClickListener { toggleGroup(row.group) }
                return
            }
            holder.dot?.setBackgroundColor(if (row.kind == HEADER) colorSystem else if (row.isSystem) colorSystem else colorUser)
            holder.name?.text = row.title
            holder.pkg?.text = row.sub
            val totalSize = total
            val ratio = if (totalSize > 0L) (row.size.toFloat() / totalSize).coerceIn(0f, 1f) else 0f
            val percent = String.format(Locale.US, "%.1f", ratio * 100) + "%"
            holder.bar?.visibility = if (row.size > 0L) View.VISIBLE else View.GONE
            holder.bar?.setRatio(ratio, if (row.isSystem) colorSystem else colorUser, trackColor)
            holder.mem?.text = if (row.size > 0L) {
                (if (withPss) "PSS " else "RSS ") + NbMemStats.sizeText(row.size) + " · " + percent +
                    (if (row.protected) " · 受保护" else "")
            } else {
                if (row.protected) "受保护 · 占用未知" else "占用未知"
            }
            holder.stop?.visibility = if (row.pkg.isBlank() && row.isSystem) View.GONE else View.VISIBLE
            holder.stop?.setOnClickListener { stopProc(row) }
            holder.icon?.let { view ->
                val pkg = row.pkg
                if (pkg.isBlank()) {
                    view.setImageResource(R.drawable.ic_baseline_android_24)
                } else {
                    val cached = icons.get(pkg)
                    if (cached != null) {
                        view.setImageDrawable(cached)
                    } else {
                        view.setImageResource(R.drawable.ic_baseline_android_24)
                        if (iconLoading.add(pkg)) {
                            NbTask.io {
                                val drawable = runCatching {
                                    val info = packageManager.getApplicationInfo(pkg, 0)
                                    info.loadIcon(packageManager)
                                }.getOrNull()
                                NbUi.postAlive(this@BrowserMemoryActivity) {
                                    if (isFinishing || isDestroyed) return@postAlive
                                    iconLoading.remove(pkg)
                                    if (drawable == null) return@postAlive
                                    icons.put(pkg, drawable)
                                    if (holder.pkg?.text?.contains(pkg) == true) {
                                        view.setImageDrawable(drawable)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val chosen = select.has(row.pid.toString())
            holder.name?.text = if (chosen) "✓ " + row.title else row.title
            holder.dot?.setBackgroundColor(
                if (chosen) NbPalette.accent(this@BrowserMemoryActivity) else if (row.isSystem) colorSystem else colorUser,
            )
            holder.itemView.setOnClickListener {
                if (select.active) select.toggle(row.pid.toString()) else showProcMenu(row)
            }
            holder.itemView.setOnLongClickListener {
                if (select.active) select.toggle(row.pid.toString()) else select.enter(row.pid.toString())
                true
            }
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val dot: View? = view.findViewById(R.id.proc_dot)
            val icon: ImageView? = view.findViewById(R.id.proc_icon)
            val name: TextView? = view.findViewById(R.id.proc_name)
            val pkg: TextView? = view.findViewById(R.id.proc_pkg)
            val mem: TextView? = view.findViewById(R.id.proc_mem)
            val bar: io.nekohasekai.sagernet.nobody.NbStoreBar? = view.findViewById(R.id.proc_bar)
            val stop: TextView? = view.findViewById(R.id.proc_stop)
            val groupTitle: TextView? = view.findViewById(R.id.group_title)
            val groupNote: TextView? = view.findViewById(R.id.group_note)

            fun bindHeader(name: String, count: Int) {
                groupTitle?.text = name
                groupNote?.text = count.toString() + " 个"
            }
        }
    }

}
