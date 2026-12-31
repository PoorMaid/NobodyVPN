package io.nekohasekai.sagernet.nobody.browser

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
    private var scanTotal = 0
    private var scanDone = 0
    private var limitShown = false
    private var permMode = false
    private val timeFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserAppsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        binding.btnAppsBack.setOnClickListener { finish() }
        binding.btnAppsRefresh.setOnClickListener { load(true) }
        binding.btnAppsMore.setOnClickListener { showMore() }
        binding.appsFilter.setOnClickListener { showFilter() }
        io.nekohasekai.sagernet.nobody.core.NbTextGuard.attach(binding.appsSearch) { next ->
            query = next
            applyFilter()
        }
        permMode = intent?.getBooleanExtra(EXTRA_PERM_MODE, false) == true
        if (permMode) binding.appsTitle.text = "选择应用"
        adapter = AppAdapter({ item -> if (permMode) openPerm(item) else launch(item) }, { item -> showAppMenu(item) })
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
        val usage = if (lastUsage) todayUsage() else emptyMap()
        NbAppsScan.scan(
            this,
            usage,
            24,
            { chunk, done, total ->
                if (gen != scanGen || isFinishing || isDestroyed) return@scan
                scanTotal = total
                scanDone = done
                apps.addAll(chunk)
                binding.appsEmpty.visibility = View.GONE
                applyFilter()
            },
            { total ->
                if (gen != scanGen || isFinishing || isDestroyed) return@scan
                scanTotal = total
                scanDone = total
                loading = false
                applyFilter()
                val limit = NbAppsScan.limit(this)
                if (limit.limited && !limitShown) {
                    limitShown = true
                    notifyLimit(limit)
                }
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
        val base = apps.filter { item ->
            when (filter) {
                FILTER_USER -> !item.system
                FILTER_SYSTEM -> item.system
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
        adapter.submit(shown)
        binding.appsFilter.text = when (filter) {
            FILTER_USER -> "用户"
            FILTER_SYSTEM -> "系统"
            else -> "全部"
        }
        val userCount = apps.count { !it.system }
        val systemCount = apps.size - userCount
        val total = apps.sumOf { it.size }
        val progressText = if (loading) {
            if (scanTotal > 0) " · 读取中 " + scanDone + "/" + scanTotal else " · 读取中"
        } else {
            ""
        }
        binding.appsMeta.text = "共 " + apps.size + " 个 · 用户 " + userCount + " · 系统 " + systemCount +
            " · 安装包共 " + BrowserFs.sizeText(total) + progressText
        binding.appsEmpty.visibility = if (shown.isEmpty() && !loading) View.VISIBLE else View.GONE
        if (shown.isEmpty() && !loading) binding.appsEmpty.text = "没有匹配的应用"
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
        val actions = arrayListOf<NbSheet.Action>()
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
        actions.add(NbSheet.Action("筛选：全部", R.drawable.ic_baseline_apps_24, checked = filter == FILTER_ALL) {
            filter = FILTER_ALL
            applyFilter()
        })
        actions.add(NbSheet.Action("筛选：用户应用", R.drawable.ic_baseline_android_24, checked = filter == FILTER_USER) {
            filter = FILTER_USER
            applyFilter()
        })
        actions.add(NbSheet.Action("筛选：系统应用", R.drawable.ic_baseline_lock_24, checked = filter == FILTER_SYSTEM) {
            filter = FILTER_SYSTEM
            applyFilter()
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

    private fun forceStop(item: AppItem) {
        NbTask.io {
            val channel = io.nekohasekai.sagernet.nobody.core.NbPriv.firstReady(this)
            if (channel == io.nekohasekai.sagernet.nobody.core.NbPriv.APP) {
                NbUi.post {
                    NbUi.toast(this, "需要 Root 或 Shizuku 授权，已打开系统应用信息页")
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + item.pkg)))
                }
                return@io
            }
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

    private fun clearData(item: AppItem) {
        if (item.pkg == packageName) {
            NbUi.toast(this, "不能清除本应用数据")
            return
        }
        NbSheet.showConfirm(this, "清除数据", "将删除 " + item.label + " 的全部数据与登录状态", "清除", "取消", true) {
            NbTask.io {
                val channel = io.nekohasekai.sagernet.nobody.core.NbPriv.firstReady(this)
                if (channel == io.nekohasekai.sagernet.nobody.core.NbPriv.APP) {
                    NbUi.post {
                        NbUi.toast(this, "需要 Root 或 Shizuku 授权，已打开系统应用信息页")
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + item.pkg)))
                    }
                    return@io
                }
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
        MaterialAlertDialogBuilder(this)
            .setTitle("卸载 " + item.label)
            .setMessage("会交给系统卸载器处理，数据一并删除。")
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("继续") { _, _ ->
                val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:" + item.pkg))
                runCatching { startActivity(intent) }.onFailure { NbUi.toast(this, "打不开卸载器") }
            }
            .show()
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
        private val onMore: (AppItem) -> Unit,
    ) : RecyclerView.Adapter<AppAdapter.Holder>() {

        private var items: List<AppItem> = emptyList()

        fun submit(list: List<AppItem>) {
            items = list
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
            parts.add(if (item.version.isBlank()) "未知版本" else "v" + item.version)
            parts.add(BrowserFs.sizeText(item.size))
            if (item.system) parts.add("系统")
            if (!item.enabled) parts.add("已停用")
            if (item.today > 0L) parts.add("今日 " + BrowserFilesActivity.usageText(item.today))
            holder.meta.text = parts.joinToString(" · ") + " · " + item.pkg
            val drawable = item.icon
            if (drawable != null) {
                holder.icon.setImageDrawable(drawable)
            } else {
                holder.icon.setImageResource(R.drawable.ic_baseline_android_24)
            }
            holder.itemView.setOnClickListener { onClick(item) }
            holder.itemView.setOnLongClickListener {
                onMore(item)
                true
            }
            holder.more.setOnClickListener { onMore(item) }
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.manage_app_icon)
            val name: TextView = view.findViewById(R.id.manage_app_name)
            val meta: TextView = view.findViewById(R.id.manage_app_meta)
            val more: View = view.findViewById(R.id.manage_app_more)
        }
    }

    companion object {
        const val FILTER_ALL = 0
        const val FILTER_USER = 1
        const val FILTER_SYSTEM = 2
        const val SORT_NAME = 0
        const val SORT_SIZE = 1
        const val SORT_TIME = 2
        const val EXTRA_PERM_MODE = "nobody_apps_perm_mode"
    }
}