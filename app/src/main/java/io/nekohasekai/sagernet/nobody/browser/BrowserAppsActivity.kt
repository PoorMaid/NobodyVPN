package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserFs

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserAppsBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbAppBatch
import io.nekohasekai.sagernet.nobody.core.NbAppPerms
import io.nekohasekai.sagernet.nobody.core.NbAppsScan
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import io.nekohasekai.sagernet.nobody.core.NbErr

typealias AppItem = NbAppsScan.Entry

class BrowserAppsActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserAppsBinding
    private lateinit var adapter: AppAdapter

    private val apps = ArrayList<AppItem>()
    private var shown: List<AppItem> = emptyList()
    private var filter = FILTER_ALL
    private var sort = SORT_NAME
    private var query = ""
    private var loading = true
    private var lastUsage = false
    private var scanGen = 0
    private var detailSettled = 0
    private var scanTotal = 0
    private var scanDone = 0
    private var limitShown = false
    private var permMode = false
    private var selecting = false
    private var orphans: List<String> = emptyList()
    private var orphanLoaded = false
    private var orphanOk = false
    private var orphanNote = ""
    private val selected = LinkedHashSet<String>()
    private val timeFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserAppsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        binding.btnAppsBack.setOnClickListener {
            if (selecting) {
                exitSelect()
            } else {
                finish()
            }
        }
        binding.btnAppsRefresh.setOnClickListener { load(true) }
        binding.btnAppsMore.setOnClickListener { showMore() }
        binding.appsFilter.setOnClickListener {
            if (selecting) showBatchMenu() else showFilter()
        }
        io.nekohasekai.sagernet.nobody.core.NbTextGuard.attach(binding.appsSearch) { next ->
            query = next
            applyFilter()
        }
        permMode = intent?.getBooleanExtra(EXTRA_PERM_MODE, false) == true
        if (permMode) binding.appsTitle.text = "选择应用 · 权限"
        adapter = AppAdapter(
            { item -> onRowClick(item) },
            { item -> onRowLongClick(item) },
            { item -> showAppMenu(item) },
        )
        lastUsage = io.nekohasekai.sagernet.nobody.core.NbPerm.usageGranted(this)
        binding.appsList.layoutManager = LinearLayoutManager(this)
        binding.appsList.adapter = adapter
        load(false)
    }

    private fun todayUsage(): Map<String, Long> {
        if (!io.nekohasekai.sagernet.nobody.core.NbPerm.usageGranted(this)) return emptyMap()
        return runCatching {
            val manager = getSystemService(android.content.Context.USAGE_STATS_SERVICE) as android.app.usage.UsageStatsManager
            val calendar = java.util.Calendar.getInstance()
            calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
            calendar.set(java.util.Calendar.MINUTE, 0)
            calendar.set(java.util.Calendar.SECOND, 0)
            calendar.set(java.util.Calendar.MILLISECOND, 0)
            val stats = manager.queryUsageStats(
                android.app.usage.UsageStatsManager.INTERVAL_DAILY,
                calendar.timeInMillis,
                System.currentTimeMillis(),
            ).orEmpty()
            val map = HashMap<String, Long>()
            for (item in stats) {
                if (item.totalTimeInForeground <= 0) continue
                map[item.packageName] = (map[item.packageName] ?: 0L) + item.totalTimeInForeground
            }
            map
        }.getOrDefault(emptyMap())
    }

    override fun onResume() {
        super.onResume()
        val now = io.nekohasekai.sagernet.nobody.core.NbPerm.usageGranted(this)
        if (now != lastUsage) {
            lastUsage = now
            load(true)
        }
    }

    private fun load(force: Boolean) {
        if (loading && !force) return
        loading = true
        scanGen++
        val gen = scanGen
        scanTotal = 0
        scanDone = 0
        apps.clear()
        shown = emptyList()
        adapter.submit(shown)
        binding.appsEmpty.visibility = View.VISIBLE
        binding.appsEmpty.text = "正在读取已安装应用…"
        binding.appsMeta.text = "正在读取…"
        val wantUsage = lastUsage
        NbTask.io {
            val usage = if (wantUsage) todayUsage() else emptyMap()
            NbUi.post {
                if (gen != scanGen || isFinishing || isDestroyed) return@post
                startScan(usage, gen)
            }
        }
    }

    private fun startScan(usage: Map<String, Long>, gen: Int) {
        NbAppsScan.scanLite(
            this,
            usage,
            24,
            { chunk, done, total ->
                if (gen != scanGen || isFinishing || isDestroyed) return@scanLite
                scanTotal = total
                scanDone = done
                apps.addAll(chunk)
                binding.appsEmpty.visibility = View.GONE
                applyFilter()
            },
            { total ->
                if (gen != scanGen || isFinishing || isDestroyed) return@scanLite
                scanTotal = total
                scanDone = total
                loading = false
                applyFilter()
                startDetail(usage, gen)
                NbTask.io {
                    val limit = NbAppsScan.limit(this)
                    NbUi.postAlive(this@BrowserAppsActivity) {
                        if (gen != scanGen || isFinishing || isDestroyed) return@postAlive
                        if (limit.limited && !limitShown) {
                            limitShown = true
                            notifyLimit(limit)
                        }
                    }
                }
            },
        )
    }

    private fun startDetail(usage: Map<String, Long>, gen: Int) {
        detailSettled = 0
        NbAppsScan.scanDetail(
            this,
            usage,
            14,
            { chunk ->
                if (gen != scanGen || isFinishing || isDestroyed) return@scanDetail
                for (item in chunk) {
                    val at = apps.indexOfFirst { it.pkg == item.pkg }
                    if (at >= 0) apps[at] = item
                }
                detailSettled += chunk.size
                if (detailSettled >= 24) {
                    detailSettled = 0
                    applyFilter()
                }
            },
            {
                if (gen != scanGen || isFinishing || isDestroyed) return@scanDetail
                detailSettled = 0
                applyFilter()
            },
        )
    }

    private fun notifyLimit(limit: NbAppsScan.Limit) {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(
            NbSheet.Action("打开应用详情", R.drawable.ic_baseline_info_24, emphasized = true, detail = "在系统页面里核对权限") {
                openAppDetail(packageName)
            },
        )
        actions.add(NbSheet.Action("重新读取", R.drawable.ic_baseline_refresh_24) {
            limitShown = false
            load(true)
        })
        NbSheet.showMenu(this, "读取应用列表受限", limit.reason + " · " + limit.hint, actions)
    }

    private fun applyFilter() {
        val keyword = query.trim().lowercase()
        val base = (if (filter == FILTER_ORPHAN) orphanRows() else apps).filter { item ->
            when (filter) {
                FILTER_USER -> !item.system
                FILTER_SYSTEM -> item.system
                FILTER_PLUGIN -> item.plugin
                FILTER_DISABLED -> !item.enabled
                else -> true
            }
        }.filter { item ->
            keyword.isEmpty() || item.label.lowercase().contains(keyword) || item.pkg.lowercase().contains(keyword)
        }
        shown = when (sort) {
            SORT_SIZE -> base.sortedByDescending { it.size }
            SORT_TIME -> base.sortedByDescending { it.installed }
            else -> base.sortedBy { it.label.lowercase() }
        }
        adapter.submit(shown, selecting, selected)
        binding.appsFilter.text = if (selecting) "批量操作" else filterName(filter)
        val userCount = apps.count { !it.system }
        val systemCount = apps.size - userCount
        val pluginCount = apps.count { it.plugin }
        val disabledCount = apps.count { !it.enabled }
        val orphanCount = if (orphanLoaded) orphans.size else -1
        val total = apps.sumOf { it.size }
        val progressText = if (loading) {
            if (scanTotal > 0) " · 读取中 " + scanDone + "/" + scanTotal else " · 读取中"
        } else {
            ""
        }
        binding.appsMeta.text = "共 " + apps.size + " 个 · 个人 " + userCount + " · 系统 " + systemCount +
            " · 服务插件 " + pluginCount + " · 已停用 " + disabledCount +
            (if (orphanCount >= 0) " · 残留数据 " + orphanCount + (if (orphanLoaded && !orphanOk) "（未连通）" else "") else "") +
            " · 安装包共 " + BrowserFs.sizeText(total) + progressText + channelSuffix()
        binding.appsEmpty.visibility = if (shown.isEmpty() && !loading) View.VISIBLE else View.GONE
        if (shown.isEmpty() && !loading) {
            binding.appsEmpty.text = when {
                filter == FILTER_ORPHAN && !orphanLoaded -> "正在读取残留数据…"
                filter == FILTER_ORPHAN -> orphanNote.ifBlank { "没有残留数据目录" }
                else -> "没有匹配的应用"
            }
        }
        if (selecting) {
            binding.appsTitle.text = "已选 " + selected.size + " 个"
        } else {
            binding.appsTitle.text = if (permMode) "选择应用 · 权限" else "应用管理"
        }
    }

    private fun filterName(value: Int): String = when (value) {
        FILTER_USER -> "个人"
        FILTER_SYSTEM -> "系统"
        FILTER_PLUGIN -> "服务插件"
        FILTER_DISABLED -> "已停用"
        FILTER_ORPHAN -> "残留数据"
        else -> "全部"
    }

    private fun onRowClick(item: AppItem) {
        if (selecting) {
            toggleSelect(item)
            return
        }
        if (permMode) {
            openPerm(item)
            return
        }
        launch(item)
    }

    private fun onRowLongClick(item: AppItem) {
        if (permMode) {
            showAppMenu(item)
            return
        }
        if (!selecting) {
            selecting = true
            selected.clear()
        }
        toggleSelected(item.pkg)
        applyFilter()
    }

    private fun toggleSelect(item: AppItem) {
        toggleSelected(item.pkg)
        applyFilter()
    }

    private fun toggleSelected(pkg: String) {
        if (selected.contains(pkg)) {
            selected.remove(pkg)
        } else {
            selected.add(pkg)
        }
        if (selected.isEmpty()) selecting = false
    }

    private fun exitSelect() {
        selecting = false
        selected.clear()
        applyFilter()
    }

    private fun collectSelected(): List<AppItem> {
        val out = ArrayList<AppItem>(selected.size)
        for (item in shown) {
            if (item.virtual) continue
            if (selected.contains(item.pkg)) out.add(item)
        }
        return out
    }

    private fun showBatchMenu() {
        val items = collectSelected()
        val userOnly = items.filter { !it.system }
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("全选当前结果", R.drawable.nobody_ic_check, section = "选择", detail = "已筛选的 " + shown.size + " 个全部选中") {
            selected.clear()
            for (row in shown) selected.add(row.pkg)
            selecting = selected.isNotEmpty()
            applyFilter()
            showBatchMenu()
        })
        actions.add(NbSheet.Action("反选", R.drawable.ic_baseline_swap_horiz_24, section = "选择") {
            val next = LinkedHashSet<String>()
            for (row in shown) if (!selected.contains(row.pkg)) next.add(row.pkg)
            selected.clear()
            selected.addAll(next)
            selecting = selected.isNotEmpty()
            applyFilter()
            showBatchMenu()
        })
        if (items.isEmpty()) {
            actions.add(NbSheet.Action("全选后可批量操作", R.drawable.ic_baseline_info_24, section = "批量操作", detail = "先全选或反选，再回到这里执行") {})
        }
        actions.add(NbSheet.Action("停用（禁用）", R.drawable.ic_baseline_lock_24, section = "批量操作", emphasized = true, detail = "系统会把它从启动器隐藏，等同隐藏") {
            batchEnable(items, false)
        })
        actions.add(NbSheet.Action("启用", R.drawable.ic_baseline_apps_24, section = "批量操作") {
            batchEnable(items, true)
        })
        actions.add(NbSheet.Action("结束运行", R.drawable.ic_baseline_view_list_24, section = "批量操作", detail = "逐个执行 am force-stop") {
            batchForceStop(items)
        })
        actions.add(NbSheet.Action("清理缓存", R.drawable.ic_baseline_rule_folder_24, section = "批量操作", detail = "保留数据与登录状态") {
            batchClearCache(items)
        })
        actions.add(NbSheet.Action("卸载", R.drawable.ic_action_delete, section = "批量操作", danger = true, detail = "仅个人应用，系统应用会逐条提示失败") {
            batchUninstall(items)
        })
        actions.add(NbSheet.Action("复制包名列表", R.drawable.ic_nobody_copy, section = "复制与导出") {
            BrowserClip.copy(this, items.joinToString("\n") { it.pkg }, "包名列表")
        })
        actions.add(NbSheet.Action("导出这些应用", R.drawable.ic_baseline_save_24, section = "复制与导出") {
            exportSelected(items)
        })
        actions.add(NbSheet.Action("清空选择", R.drawable.ic_navigation_close, section = "其他") { exitSelect() })
        NbSheet.showMenu(
            this,
            "批量操作",
            if (items.isEmpty()) {
                "尚未选择 · 当前筛选结果 " + shown.size + " 个，可用全选"
            } else {
                "已选 " + items.size + " 个 · 个人 " + userOnly.size + " · 系统 " + (items.size - userOnly.size)
            },
            actions,
        )
    }

    private fun batchEnable(items: List<AppItem>, enable: Boolean) {
        val label = if (enable) "启用" else "停用"
        NbSheet.showConfirm(
            this,
            label + "应用",
            "将" + label + " " + items.size + " 个应用：" + items.take(6).joinToString("、") { it.label } +
                (if (items.size > 6) " 等" else ""),
            label,
            "取消",
            !enable,
        ) {
            NbTask.io {
                val report = runCatching { NbAppBatch.enable(this, items, enable) }.getOrNull()
                NbUi.post {
                    load(true)
                    if (report == null) {
                        NbUi.toast(this, label + "失败：执行异常")
                        return@post
                    }
                    if (report.failed == 0) {
                        NbUi.toast(this, report.summary())
                    } else {
                        showReport(report)
                    }
                }
            }
        }
    }

    private fun batchForceStop(items: List<AppItem>) {
        NbTask.io {
            val report = runCatching { NbAppBatch.forceStop(this, items) }.getOrNull()
            NbUi.post {
                if (report == null) {
                    NbUi.toast(this, "结束运行失败：执行异常")
                    return@post
                }
                if (report.failed == 0) {
                    NbUi.toast(this, report.summary())
                } else {
                    showReport(report)
                }
            }
        }
    }

    private fun batchClearCache(items: List<AppItem>) {
        NbSheet.showConfirm(this, "清理缓存", "将清理 " + items.size + " 个应用的缓存，登录状态与数据保留", "清理", "取消") {
            NbTask.io {
                val report = runCatching { NbAppBatch.clearCache(this, items) }.getOrNull()
                NbUi.post {
                    if (report == null) {
                        NbUi.toast(this, "清理失败：执行异常")
                        return@post
                    }
                    if (report.failed == 0) {
                        NbUi.toast(this, report.summary())
                    } else {
                        showReport(report)
                    }
                }
            }
        }
    }

    private fun batchUninstall(items: List<AppItem>) {
        NbSheet.showConfirm(this, "卸载应用", "将卸载 " + items.size + " 个应用，数据一并删除", "卸载", "取消", true) {
            NbTask.io {
                val report = runCatching { NbAppBatch.uninstall(this, items) }.getOrNull()
                NbUi.post {
                    load(true)
                    if (report == null) {
                        NbUi.toast(this, "卸载失败：执行异常")
                        return@post
                    }
                    if (report.failed == 0) {
                        NbUi.toast(this, report.summary())
                    } else {
                        showReport(report)
                    }
                }
            }
        }
    }

    private fun showReport(report: NbAppBatch.Report) {
        val lines = report.lines()
        NbSheet.showDetail(this, report.action + "结果", "逐个执行并回读状态", lines, onCopy = {
            BrowserClip.copy(this, lines.joinToString("\n"), report.action + "结果")
        })
    }

    private fun openPerm(item: AppItem) {
        val intent = Intent(this, BrowserAppPermActivity::class.java)
        intent.putExtra(BrowserAppPermActivity.EXTRA_PKG, item.pkg)
        intent.putExtra(BrowserAppPermActivity.EXTRA_LABEL, item.label)
        runCatching { startActivity(intent) }.onFailure { NbUi.toast(this, "打开失败：" + NbErr.text(it)) }
    }

    private fun launch(item: AppItem) {
        if (!item.enabled) {
            NbUi.toast(this, "这个应用已停用，先在菜单里启用")
            return
        }
        val intent = runCatching { packageManager.getLaunchIntentForPackage(item.pkg) }.getOrNull()
        if (intent == null) {
            NbUi.toast(this, "它没有可启动的界面，可查看应用信息")
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }.onFailure { NbUi.toast(this, "启动失败：" + NbErr.text(it)) }
    }

    private fun showAppMenu(item: AppItem) {
        if (isOrphan(item)) {
            showOrphanMenu(item)
            return
        }
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(
            NbSheet.Action("完整信息", R.drawable.ic_baseline_info_24, emphasized = true, detail = "uid、首装、更新时间、缓存、权限与组件数") {
                showAppInfo(item)
            },
        )
        actions.add(
            NbSheet.Action("清理缓存", R.drawable.ic_baseline_rule_folder_24, detail = "保留数据与登录状态") {
                clearCache(item)
            },
        )
        if (!item.enabled) {
            actions.add(
                NbSheet.Action("启用这个应用", R.drawable.ic_baseline_lock_24, emphasized = true, detail = "恢复后即可正常启动") {
                    toggleEnabled(item)
                },
            )
        }
        actions.add(NbSheet.Action("启动", R.drawable.ic_nobody_open_in_new_24, emphasized = item.launchable) { launch(item) })
        actions.add(
            NbSheet.Action("权限管理", R.drawable.ic_baseline_security_24, detail = "运行时权限与应用操作") {
                openPerm(item)
            },
        )
        actions.add(
            NbSheet.Action("组件管理", R.drawable.ic_baseline_layers_24, detail = "页面、服务、广播、提供器启停") {
                openPerm(item)
            },
        )
        actions.add(NbSheet.Action("应用信息", R.drawable.ic_baseline_info_24) { openAppDetail(item.pkg) })
        actions.add(NbSheet.Action("复制包名", R.drawable.ic_nobody_copy) {
            BrowserClip.copy(this, item.pkg, "包名")
        })
        actions.add(NbSheet.Action("提取安装包", R.drawable.ic_nobody_file_apk) { extractApk(item) })
        actions.add(NbSheet.Action("分享安装包", R.drawable.ic_social_share) { shareApk(item) })
        actions.add(NbSheet.Action("停止运行", R.drawable.ic_baseline_layers_24) { forceStop(item) })
        if (item.enabled) {
            actions.add(NbSheet.Action("停用", R.drawable.ic_baseline_lock_24, danger = true) { toggleEnabled(item) })
        }
        actions.add(NbSheet.Action("清除数据", R.drawable.ic_nobody_delete) { clearData(item) })
        actions.add(NbSheet.Action("卸载", R.drawable.ic_action_delete, danger = true) { uninstall(item) })
        actions.add(NbSheet.Action("分享包名", R.drawable.ic_baseline_link_24) {
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = "text/plain"
            intent.putExtra(Intent.EXTRA_TEXT, item.label + " · " + item.pkg)
            runCatching { startActivity(Intent.createChooser(intent, "分享应用信息")) }
        })
        NbSheet.showMenu(
            this,
            item.label,
            item.pkg + (if (item.version.isBlank()) "" else " · " + item.version),
            actions,
        )
    }

    private fun showMore() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("应用商店", R.drawable.ic_baseline_download_24, section = "子功能", emphasized = true, detail = "内置 GitHub 源，下载后按提权通道智能安装") {
            startActivity(Intent(this, BrowserStoreActivity::class.java))
        })
        actions.add(NbSheet.Action("权限管理", R.drawable.ic_baseline_lock_24, section = "子功能", detail = "逐个应用管理运行时权限、应用操作与组件启停") {
            permMode = true
            binding.appsTitle.text = "选择应用 · 权限"
            NbUi.toast(this, "点任意应用进入它的权限管理")
        })
        actions.add(NbSheet.Action("提权通道状态", R.drawable.ic_baseline_security_24, section = "子功能", detail = "Root、Shizuku、Dhizuku 的状态与稳定性策略") {
            startActivity(Intent(this, BrowserPrivilegeActivity::class.java))
        })
        actions.add(NbSheet.Action("一键授予本软件权限", R.drawable.ic_baseline_security_24, section = "子功能") {
            startActivity(Intent(this, BrowserPermGrantActivity::class.java).putExtra(BrowserPermGrantActivity.EXTRA_PKG, packageName))
        })
        actions.add(NbSheet.Action("筛选：全部", R.drawable.ic_baseline_apps_24, section = "分类筛选", checked = filter == FILTER_ALL) {
            filter = FILTER_ALL
            applyFilter()
        })
        actions.add(NbSheet.Action("筛选：个人应用", R.drawable.ic_baseline_android_24, section = "分类筛选", checked = filter == FILTER_USER, detail = apps.count { !it.system }.toString() + " 个") {
            filter = FILTER_USER
            applyFilter()
        })
        actions.add(NbSheet.Action("筛选：系统应用", R.drawable.ic_baseline_lock_24, section = "分类筛选", checked = filter == FILTER_SYSTEM, detail = apps.count { it.system }.toString() + " 个") {
            filter = FILTER_SYSTEM
            applyFilter()
        })
        actions.add(NbSheet.Action("筛选：服务插件", R.drawable.ic_baseline_layers_24, section = "分类筛选", checked = filter == FILTER_PLUGIN, detail = "没有启动图标、只提供服务的组件类应用 · " + apps.count { it.plugin } + " 个") {
            filter = FILTER_PLUGIN
            applyFilter()
        })
        actions.add(NbSheet.Action("筛选：已停用", R.drawable.ic_baseline_lock_24, section = "分类筛选", checked = filter == FILTER_DISABLED, detail = apps.count { !it.enabled }.toString() + " 个") {
            filter = FILTER_DISABLED
            applyFilter()
        })
        actions.add(NbSheet.Action("筛选：残留数据", R.drawable.ic_nobody_delete, section = "分类筛选", checked = filter == FILTER_ORPHAN, detail = "已卸载但 /data/data 还留着目录 · 需要提权通道") {
            filter = FILTER_ORPHAN
            applyFilter()
            loadOrphans()
        })
        actions.add(NbSheet.Action("排序：名称", R.drawable.ic_baseline_view_list_24, checked = sort == SORT_NAME) {
            sort = SORT_NAME
            applyFilter()
        })
        actions.add(NbSheet.Action("排序：大小", R.drawable.ic_baseline_view_list_24, checked = sort == SORT_SIZE) {
            sort = SORT_SIZE
            applyFilter()
        })
        actions.add(NbSheet.Action("排序：安装时间", R.drawable.ic_baseline_view_list_24, checked = sort == SORT_TIME) {
            sort = SORT_TIME
            applyFilter()
        })
        actions.add(NbSheet.Action(
            "提权通道",
            R.drawable.ic_baseline_security_24,
            detail = "Root / Shizuku / Dhizuku 状态与当前执行通道",
        ) { showChannelStatus() })
        actions.add(NbSheet.Action(
            if (io.nekohasekai.sagernet.nobody.core.NbPerm.usageGranted(this)) "使用情况已授权" else "授权使用情况（显示今日用量）",
            R.drawable.ic_baseline_shutter_speed_24,
            emphasized = !io.nekohasekai.sagernet.nobody.core.NbPerm.usageGranted(this),
        ) {
            if (!io.nekohasekai.sagernet.nobody.core.NbPerm.usageGranted(this)) {
                io.nekohasekai.sagernet.nobody.core.NbPerm.requestUsage(this)
            } else {
                NbUi.toast(this, "已授权，列表会显示今日前台用量")
            }
        })
        actions.add(NbSheet.Action(
            "读取权限诊断",
            R.drawable.ic_baseline_manage_search_24,
            detail = "当前读到 " + apps.size + " 个应用",
        ) { diagnoseRead() })
        actions.add(NbSheet.Action("导出应用清单", R.drawable.ic_baseline_save_24) { exportList() })
        actions.add(NbSheet.Action("刷新列表", R.drawable.ic_baseline_refresh_24) { load(true) })
        NbSheet.showMenu(this, "应用管理", apps.size.toString() + " 个已安装", actions)
    }

    private fun orphanRows(): List<AppItem> {
        val installed = HashSet<String>(apps.size)
        for (item in apps) installed.add(item.pkg)
        val out = ArrayList<AppItem>(orphans.size)
        for (pkg in orphans) {
            if (installed.contains(pkg)) continue
            out.add(
                NbAppsScan.Entry(
                    pkg = pkg,
                    label = pkg,
                    version = "",
                    size = 0L,
                    system = false,
                    installed = 0L,
                    apk = "",
                    launchable = false,
                    enabled = true,
                    plugin = false,
                    virtual = true,
                ),
            )
        }
        return out
    }

    private fun isOrphan(item: AppItem): Boolean = item.virtual || (orphans.contains(item.pkg) && apps.none { it.pkg == item.pkg })

    private fun showOrphanMenu(item: AppItem) {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(
            NbSheet.Action("查看目录内容", R.drawable.ic_baseline_folder_24, emphasized = true, detail = "/data/data/" + item.pkg) {
                NbTask.io {
                    val result = io.nekohasekai.sagernet.nobody.core.NbPriv.execAny(
                        this,
                        "ls -la /data/data/" + item.pkg + " 2>/dev/null",
                        20,
                    )
                    val text = result.output.trim()
                    NbUi.post {
                        val lines = if (text.isBlank()) {
                            arrayListOf("读不到目录内容，可能已无提权通道")
                        } else {
                            ArrayList(text.lines().take(40))
                        }
                        NbSheet.showDetail(this, item.pkg, "残留数据目录", lines, onCopy = {
                            BrowserClip.copy(this, lines.joinToString("\n"), "残留目录")
                        })
                    }
                }
            },
        )
        actions.add(NbSheet.Action("删除残留数据", R.drawable.ic_nobody_delete, danger = true, detail = "连同目录一起删除，不可恢复") {
            NbSheet.showConfirm(this, "删除残留数据", "将删除 " + item.pkg + " 的全部残留目录", "删除", "取消", true) {
                NbTask.io {
                    val result = NbAppsScan.removeOrphan(this, item.pkg)
                    NbUi.post {
                        if (result.ok) {
                            orphans = orphans - item.pkg
                            applyFilter()
                            NbUi.toast(this, "已删除 " + item.pkg + " 的残留数据")
                        } else {
                            NbUi.toast(this, "删除失败：" + NbAppPerms.explain(result))
                        }
                    }
                }
            }
        })
        actions.add(NbSheet.Action("复制包名", R.drawable.ic_nobody_copy) {
            BrowserClip.copy(this, item.pkg, "包名")
        })
        actions.add(NbSheet.Action("重新读取残留列表", R.drawable.ic_baseline_refresh_24) {
            orphanLoaded = false
            loadOrphans()
        })
        NbSheet.showMenu(this, "残留数据", item.pkg, actions)
    }

    private fun loadOrphans() {
        if (orphanLoaded) return
        NbTask.io {
            val scan = runCatching { NbAppsScan.scanOrphans(this) }.getOrNull()
            NbUi.post {
                orphans = scan?.list.orEmpty()
                orphanOk = scan?.ok == true
                orphanNote = scan?.note.orEmpty()
                orphanLoaded = true
                applyFilter()
                if (scan != null && !scan.ok) {
                    NbUi.toast(this, scan.note)
                }
            }
        }
    }

    private fun showAppInfo(item: AppItem) {
        NbUi.toast(this, "正在读取 " + item.label + " 的详细信息")
        NbTask.io {
            val detail = runCatching { NbAppsScan.detail(this, item.pkg) }.getOrNull()
            NbUi.post {
                if (detail == null) {
                    NbUi.toast(this, "读不到 " + item.label + " 的详细信息")
                    return@post
                }
                val lines = ArrayList<String>()
                lines.add("应用名称：" + detail.label)
                lines.add("包名：" + detail.pkg)
                lines.add("uid：" + detail.uid)
                lines.add("版本：" + detail.version.ifBlank { "未知" })
                lines.add("状态：" + (if (detail.enabled) "已启用" else "已停用") + (if (detail.system) " · 系统应用" else " · 个人应用"))
                lines.add("安装包大小：" + BrowserFs.sizeText(detail.apkSize))
                lines.add("缓存占用：" + (if (detail.cacheSize >= 0) BrowserFs.sizeText(detail.cacheSize) else "读不到（需要 Root）"))
                lines.add("首次安装：" + (if (detail.installed > 0) timeFormat.format(Date(detail.installed)) else "未知"))
                lines.add("最近更新：" + (if (detail.updated > 0) timeFormat.format(Date(detail.updated)) else "未知"))
                lines.add("权限数：" + detail.permCount + " 个")
                lines.add("组件数：" + (if (detail.componentDetail) detail.compCount.toString() + " 个" else "读不到"))
                lines.add("目标 SDK：" + detail.targetSdk + (if (detail.minSdk > 0) " · 最低 " + detail.minSdk else ""))
                if (detail.signature.isNotBlank()) lines.add("签名指纹：" + detail.signature)
                if (detail.abi.isNotBlank()) lines.add("主 ABI：" + detail.abi)
                if (item.today > 0L) lines.add("今日前台：" + BrowserFilesActivity.usageText(item.today))
                NbSheet.showDetail(this, detail.label, detail.pkg, lines, onCopy = {
                    BrowserClip.copy(this, lines.joinToString("\n"), "应用详情")
                })
            }
        }
    }

    private fun clearCache(item: AppItem) {
        NbTask.io {
            val size = runCatching { NbAppsScan.cacheOf(this, item.pkg) }.getOrDefault(0L)
            val result = runCatching { NbAppsScan.clearCache(this, item.pkg) }.getOrNull()
            NbUi.post {
                if (result != null && result.ok) {
                    NbUi.toast(this, "已清理 " + item.label + " 的缓存" + (if (size > 0) "，约 " + BrowserFs.sizeText(size) else ""))
                } else {
                    NbUi.toast(this, "清理失败：" + (result?.output?.trim()?.take(80) ?: "没有可用通道"))
                }
            }
        }
    }

    private fun exportSelected(items: List<AppItem>) {
        if (items.isEmpty()) {
            NbUi.toast(this, "没有选中的应用")
            return
        }
        val builder = StringBuilder()
        builder.append("已选应用清单 · ").append(timeFormat.format(Date())).append('\n')
        builder.append("名称\t版本\t大小\t类型\t包名\n")
        for (item in items) {
            builder.append(item.label).append('\t')
                .append(item.version).append('\t')
                .append(BrowserFs.sizeText(item.size)).append('\t')
                .append(if (item.system) "系统" else "个人").append('\t')
                .append(item.pkg).append('\n')
        }
        val text = builder.toString()
        NbTask.io {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "NobodyBrowser")
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, "apps-select-" + System.currentTimeMillis() + ".txt")
            val ok = runCatching {
                target.writeText(text)
                target.length() > 0
            }.getOrDefault(false)
            NbUi.post {
                if (ok) NbUi.toast(this, "已导出到 下载/NobodyBrowser/" + target.name)
                else NbUi.toast(this, "导出失败，需要「所有文件访问权限」")
            }
        }
    }

    private fun showFilter() {
        showMore()
    }

    private fun extractApk(item: AppItem) {
        if (item.apk.isBlank()) {
            NbUi.toast(this, "读不到安装包路径")
            return
        }
        val source = File(item.apk)
        if (!source.exists()) {
            NbUi.toast(this, "安装包不可读")
            return
        }
        val name = (item.label.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")).ifBlank { item.pkg } +
            "-" + item.version.ifBlank { "1" } + ".apk"
        NbTask.io {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "NobodyBrowser")
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, BrowserFs.uniqueName(dir, name))
            val ok = runCatching {
                source.inputStream().use { input -> target.outputStream().use { output -> input.copyTo(output) } }
                target.length() > 0
            }.getOrDefault(false)
            NbUi.post {
                if (ok) {
                    NbUi.toast(this, "已保存到 下载/NobodyBrowser/" + target.name)
                } else {
                    val copy = io.nekohasekai.sagernet.nobody.core.NbPriv.execAny(
                        this,
                        "cp " + BrowserFs.shellQuote(source.absolutePath) + " " + BrowserFs.shellQuote(target.absolutePath),
                        60,
                    )
                    if (copy.ok) {
                        NbUi.toast(this, "已保存到 下载/NobodyBrowser/" + target.name)
                    } else {
                        NbUi.toast(this, "保存失败，需要「所有文件访问权限」或 Root、Shizuku 授权")
                    }
                }
            }
        }
    }

    private fun shareApk(item: AppItem) {
        if (item.apk.isBlank()) {
            NbUi.toast(this, "读不到安装包路径")
            return
        }
        BrowserFs.share(this, listOf(File(item.apk)))
    }

    private fun channelSuffix(): String {
        val priv = io.nekohasekai.sagernet.nobody.core.NbPriv
        val channel = priv.firstReady(this)
        return if (channel == priv.APP) " · 通道 应用沙箱" else " · 通道 " + priv.label(channel)
    }

    private fun showChannelStatus() {
        val priv = io.nekohasekai.sagernet.nobody.core.NbPriv
        NbTask.io {
            priv.warmUp(this)
            val status = priv.status(this)
            val channel = priv.firstProcessChannel(this)
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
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
                    "当前执行通道：" + priv.label(channel),
                    "说明：Dhizuku 只提供系统 API 权限，不能启动子进程；停用、清数据、结束进程优先使用 Shizuku 或 Root。",
                )
                val actions = arrayListOf<NbSheet.Action>()
                actions.add(
                    NbSheet.Action("重新检测", R.drawable.ic_baseline_refresh_24, emphasized = true) {
                        NbTask.io {
                            priv.clearProbe()
                            priv.warmUp(this)
                            val next = priv.firstProcessChannel(this)
                            NbUi.post {
                                NbUi.toast(this, "当前通道：" + priv.label(next))
                                load(true)
                            }
                        }
                    },
                )
                actions.add(
                    NbSheet.Action("连接 Shizuku", R.drawable.ic_baseline_security_24, detail = "授权后可直接停用、清数据与结束进程") {
                        priv.requestShizuku(this) { ok, message ->
                            NbUi.toast(this, if (ok) "Shizuku 已授权" else message)
                        }
                    },
                )
                actions.add(
                    NbSheet.Action("打开提权与权限", R.drawable.ic_baseline_lock_24) {
                        runCatching { startActivity(Intent(this, BrowserPrivilegeActivity::class.java)) }
                    },
                )
                NbSheet.showMenu(this, "提权通道", lines.joinToString("\n"), actions)
            }
        }
    }

    private fun forceStop(item: AppItem) {
        ensureChannel("停止 " + item.label) { channel ->
            NbTask.io {
                val result = io.nekohasekai.sagernet.nobody.core.NbPriv.exec(this, "am force-stop " + item.pkg, channel, 20)
                NbUi.post {
                    if (result.ok) {
                        NbUi.toast(this, "已停止 " + item.label + "（" + io.nekohasekai.sagernet.nobody.core.NbPriv.label(channel) + "）")
                    } else {
                        NbUi.toast(this, "停止失败：" + result.output.trim().take(80))
                    }
                }
            }
        }
    }

    private fun ensureChannel(reason: String, ready: (Int) -> Unit) {
        NbTask.io {
            val priv = io.nekohasekai.sagernet.nobody.core.NbPriv
            priv.warmUp(this)
            val channel = priv.firstProcessChannel(this)
            if (channel != priv.APP) {
                NbUi.post { ready(channel) }
                return@io
            }
            NbUi.post {
                priv.clearProbe()
                priv.requestShizuku(this) { ok, message ->
                    if (ok) {
                        NbTask.io {
                            priv.clearProbe()
                            priv.warmUp(this)
                            val next = priv.firstProcessChannel(this)
                            NbUi.post {
                                if (next == priv.APP) {
                                    showChannelHelp(reason, "Shizuku 已授权，但命令通道没有就绪，请在 Shizuku 里重启服务后再试")
                                } else {
                                    ready(next)
                                }
                            }
                        }
                    } else {
                        showChannelHelp(reason, message)
                    }
                }
            }
        }
    }

    private fun showChannelHelp(reason: String, message: String) {
        if (isFinishing || isDestroyed) return
        val priv = io.nekohasekai.sagernet.nobody.core.NbPriv
        val status = priv.status(this)
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(
            NbSheet.Action(
                "重新检测通道",
                R.drawable.ic_baseline_refresh_24,
                emphasized = true,
                detail = "检测 Root、Shizuku、Dhizuku 的当前可用状态",
            ) {
                NbTask.io {
                    priv.clearProbe()
                    priv.warmUp(this)
                    val channel = priv.firstProcessChannel(this)
                    NbUi.post {
                        NbUi.toast(
                            this,
                            if (channel == priv.APP) {
                                "仍未检测到可用通道"
                            } else {
                                "已就绪：" + priv.label(channel) + "，" + reason + "可重新执行"
                            },
                        )
                    }
                }
            },
        )
        actions.add(
            NbSheet.Action("连接 Shizuku", R.drawable.ic_baseline_security_24, detail = "打开 Shizuku 或 Shevery 并给本应用授权") {
                priv.requestShizuku(this) { ok, text ->
                    NbUi.toast(this, if (ok) "Shizuku 已授权，可重新执行" else text)
                }
            },
        )
        actions.add(
            NbSheet.Action("Dhizuku 授权引导", R.drawable.ic_baseline_lock_24, detail = "设备所有者权限，可管理应用与系统设置") {
                runCatching { startActivity(Intent(this, BrowserPrivilegeActivity::class.java)) }
            },
        )
        actions.add(
            NbSheet.Action("打开提权与权限", R.drawable.ic_action_settings, detail = "查看三条通道的完整状态与说明") {
                runCatching { startActivity(Intent(this, BrowserPrivilegeActivity::class.java)) }
            },
        )
        val lines = arrayListOf<String>()
        lines.add("Root：" + if (status.root) "可用" else "不可用")
        lines.add(
            "Shizuku：" + when {
                !status.shizukuInstalled -> "未安装"
                !status.shizukuAlive -> "服务未运行"
                !status.shizukuGranted -> "未授权本应用"
                else -> "已授权"
            } + (if (status.shizukuRoute.isBlank()) "" else " · " + status.shizukuRoute),
        )
        lines.add(
            "Dhizuku：" + when {
                !status.dhizukuInstalled -> "未安装"
                !status.dhizukuReady -> "未初始化"
                !status.dhizukuGranted -> "未授权本应用"
                else -> "已授权"
            } + (if (status.dhizukuRoute.isBlank()) "" else " · " + status.dhizukuRoute),
        )
        NbSheet.showMenu(
            this,
            reason + "需要提权通道",
            if (message.isBlank()) lines.joinToString(" · ") else message + " · " + lines.joinToString(" · "),
            actions,
        )
    }

    private fun clearData(item: AppItem) {
        if (item.pkg == packageName) {
            NbUi.toast(this, "不能清除本应用数据")
            return
        }
        NbSheet.showConfirm(this, "清除数据", "将删除 " + item.label + " 的全部数据与登录状态", "清除", "取消", true) {
            ensureChannel("清除 " + item.label + " 数据") { channel ->
                NbTask.io {
                    val result = io.nekohasekai.sagernet.nobody.core.NbPriv.exec(this, "pm clear " + item.pkg, channel, 30)
                    NbUi.post {
                        if (result.ok && result.output.contains("Success")) {
                            NbUi.toast(this, "已清除 " + item.label + " 的数据")
                        } else {
                            NbUi.toast(this, "清除失败：" + result.output.trim().take(80))
                        }
                    }
                }
            }
        }
    }

    private fun toggleEnabled(item: AppItem) {
        if (item.pkg == packageName) {
            NbUi.toast(this, "不能停用自己")
            return
        }
        val enable = !item.enabled
        val label = if (enable) "启用" else "停用"
        NbUi.toast(this, "正在" + label + " " + item.label)
        NbTask.io {
            io.nekohasekai.sagernet.nobody.core.NbPriv.warmUp(this)
            val outcome = io.nekohasekai.sagernet.nobody.core.NbAppOps.setEnabled(this, item.pkg, enable)
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                if (outcome.ok) {
                    NbUi.toast(this, item.label + " 已" + label)
                    load(true)
                } else {
                    showToggleFailed(item, enable, outcome)
                }
            }
        }
    }

    private fun showToggleFailed(
        item: AppItem,
        enable: Boolean,
        outcome: io.nekohasekai.sagernet.nobody.core.NbAppOps.Outcome,
    ) {
        val title = if (enable) "启用没有生效" else "停用没有生效"
        val channel = io.nekohasekai.sagernet.nobody.core.NbPriv.label(outcome.channel)
        val subtitle = "通道：" + channel + " · " + outcome.detail
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(
            NbSheet.Action("打开应用详情", R.drawable.ic_baseline_info_24, emphasized = true, detail = "在系统页面里手动启用") {
                openAppDetail(item.pkg)
            },
        )
        actions.add(
            NbSheet.Action("打开提权与权限", R.drawable.ic_baseline_lock_24, detail = "Shizuku / Dhizuku 授权后可自动启停") {
                runCatching {
                    startActivity(Intent(this, BrowserPrivilegeActivity::class.java))
                }.onFailure { NbUi.toast(this, "打不开提权页面") }
            },
        )
        actions.add(
            NbSheet.Action("再试一次", R.drawable.ic_baseline_refresh_24) { toggleEnabled(item) },
        )
        NbSheet.showMenu(this, title, subtitle, actions)
    }

    private fun openAppDetail(pkg: String) {
        runCatching {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)))
        }.onFailure { NbUi.toast(this, "打不开应用详情") }
    }

    private fun uninstall(item: AppItem) {
        if (item.pkg == packageName) {
            NbUi.toast(this, "不能卸载本应用")
            return
        }
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(
            NbSheet.Action("静默卸载", R.drawable.ic_action_delete, danger = true, emphasized = true, detail = "直接执行卸载，不经过系统确认框") {
                ensureChannel("卸载 " + item.label) { channel ->
                    NbTask.io {
                        val result = io.nekohasekai.sagernet.nobody.core.NbPriv.exec(this, "pm uninstall --user 0 " + item.pkg, channel, 40)
                        NbUi.post {
                            if (result.ok && result.output.contains("Success")) {
                                NbUi.toast(this, "已卸载 " + item.label)
                                load(true)
                            } else {
                                NbUi.toast(this, "卸载失败：" + result.output.trim().take(80))
                            }
                        }
                    }
                }
            },
        )
        actions.add(
            NbSheet.Action("系统卸载器", R.drawable.ic_baseline_android_24, detail = "交给系统界面确认，数据一并删除") {
                val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:" + item.pkg))
                runCatching { startActivity(intent) }.onFailure { NbUi.toast(this, "打不开卸载器") }
            },
        )
        NbSheet.showMenu(this, "卸载 " + item.label, item.pkg, actions)
    }

    private fun diagnoseRead() {
        val limit = NbAppsScan.limit(this)
        val lines = ArrayList<String>()
        lines.add("读到 " + apps.size + " 个应用")
        lines.add("系统版本 " + android.os.Build.VERSION.RELEASE + " · API " + android.os.Build.VERSION.SDK_INT)
        lines.add("包可见性：" + (if (limit.limited) "受限 · " + limit.reason else "正常"))
        lines.add("使用情况授权：" + (if (io.nekohasekai.sagernet.nobody.core.NbPerm.usageGranted(this)) "已授权" else "未授权"))
        lines.add("读取方式：分批读取，每批 24 个，边读边显示")
        lines.add("")
        lines.add(limit.hint.ifBlank { "如需更多应用，可在系统设置里给本应用开启应用列表相关权限" })
        NbSheet.showDetail(this, "读取权限诊断", "应用列表读取链路", lines, onCopy = {
            BrowserClip.copy(this, lines.joinToString("\n"), "诊断结果")
        })
    }

    private fun exportList() {
        if (apps.isEmpty()) {
            NbUi.toast(this, "列表还没读完")
            return
        }
        val builder = StringBuilder()
        builder.append("应用清单 · ").append(timeFormat.format(Date())).append('\n')
        builder.append("名称\t版本\t大小\t类型\t安装时间\t包名\n")
        for (item in apps.sortedBy { it.label.lowercase() }) {
            builder.append(item.label).append('\t')
                .append(item.version).append('\t')
                .append(BrowserFs.sizeText(item.size)).append('\t')
                .append(if (item.system) "系统" else "用户").append('\t')
                .append(if (item.installed > 0) timeFormat.format(Date(item.installed)) else "-").append('\t')
                .append(item.pkg).append('\n')
        }
        val text = builder.toString()
        NbTask.io {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "NobodyBrowser")
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, "apps-" + System.currentTimeMillis() + ".txt")
            val ok = runCatching {
                target.writeText(text)
                target.length() > 0
            }.getOrDefault(false)
            NbUi.post {
                if (ok) NbUi.toast(this, "已导出到 下载/NobodyBrowser/" + target.name)
                else NbUi.toast(this, "导出失败，需要「所有文件访问权限」")
            }
        }
    }

    inner class AppAdapter(
        private val onClick: (AppItem) -> Unit,
        private val onLong: (AppItem) -> Unit,
        private val onMore: (AppItem) -> Unit,
    ) : RecyclerView.Adapter<AppAdapter.Holder>() {

        private var items: List<AppItem> = emptyList()
        private var multi = false
        private var chosen: Set<String> = emptySet()

        fun submit(list: List<AppItem>, inSelect: Boolean = false, chosenPkgs: Set<String> = emptySet()) {
            items = list
            multi = inSelect
            chosen = HashSet(chosenPkgs)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_nobody_manage_app, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            holder.name.text = item.label
            val parts = ArrayList<String>()
            if (item.version.isBlank() && item.size <= 0L) {
                parts.add(if (item.system) "系统 · 详情读取中" else "详情读取中")
            } else {
                parts.add(if (item.version.isBlank()) "未知版本" else "v" + item.version)
                parts.add(BrowserFs.sizeText(item.size))
                if (item.system) parts.add("系统")
            }
            if (!item.enabled) parts.add("已停用")
            if (item.today > 0L) parts.add("今日 " + BrowserFilesActivity.usageText(item.today))
            holder.meta.text = parts.joinToString(" · ") + " · " + item.pkg
            val drawable = item.icon
            if (drawable != null) {
                holder.icon.setImageDrawable(drawable)
            } else {
                holder.icon.setImageResource(R.drawable.ic_baseline_android_24)
            }
            val picked = multi && chosen.contains(item.pkg)
            if (multi) {
                holder.check.visibility = View.VISIBLE
                holder.check.text = if (picked) "✓" else ""
                holder.name.setTextColor(
                    if (picked) NbPalette.accent(holder.itemView.context) else NbPalette.textPrimary(holder.itemView.context),
                )
                holder.more.visibility = View.GONE
            } else {
                holder.check.visibility = View.GONE
                holder.name.setTextColor(NbPalette.textPrimary(holder.itemView.context))
                holder.more.visibility = View.VISIBLE
            }
            holder.itemView.setOnClickListener { onClick(item) }
            holder.itemView.setOnLongClickListener {
                onLong(item)
                true
            }
            holder.more.setOnClickListener { onMore(item) }
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.manage_app_icon)
            val name: TextView = view.findViewById(R.id.manage_app_name)
            val meta: TextView = view.findViewById(R.id.manage_app_meta)
            val more: View = view.findViewById(R.id.manage_app_more)
            val check: TextView = view.findViewById(R.id.manage_app_check)
        }
    }

    companion object {
        const val FILTER_ALL = 0
        const val FILTER_USER = 1
        const val FILTER_SYSTEM = 2
        const val FILTER_PLUGIN = 3
        const val FILTER_DISABLED = 4
        const val FILTER_ORPHAN = 5
        const val SORT_NAME = 0
        const val SORT_SIZE = 1
        const val SORT_TIME = 2
        const val EXTRA_PERM_MODE = "nobody_apps_perm_mode"
    }
}