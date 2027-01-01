package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserFs

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserStorageBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbStoreBar
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbDelete
import io.nekohasekai.sagernet.nobody.core.NbFmt
import io.nekohasekai.sagernet.nobody.core.NbStorage
import io.nekohasekai.sagernet.nobody.core.NbStorageTrend
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbTrendChart
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File

class BrowserStorageActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserStorageBinding
    private var scanning = false
    private var token = 0
    private var job: kotlinx.coroutines.Job? = null
    private var cancelled = false
    private val groups = ArrayList<BrowserFileScan.Group>()
    private val big = ArrayList<File>()
    private var root: File? = null
    private var emptyFolders = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserStorageBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        binding.btnStBack.setOnClickListener { finish() }
        binding.btnStClose.setOnClickListener { finish() }
        binding.btnStRefresh.setOnClickListener { startScan() }
        binding.btnStMore.setOnClickListener { showMenu() }
        binding.stRefresh.setOnRefreshListener { startScan() }
        root = resolveRoot()
        BrowserStore.stRoot = root?.absolutePath.orEmpty()
        render()
        startScan()
    }

    override fun onResume() {
        super.onResume()
        val saved = BrowserStore.stRoot
        if (saved.isNotBlank() && saved != root?.absolutePath) {
            val file = File(saved)
            if (runCatching { file.isDirectory }.getOrDefault(false)) applyRoot(file)
        }
    }

    override fun onDestroy() {
        cancelled = true
        job?.cancel()
        super.onDestroy()
    }

    private fun resolveRoot(): File {
        val device = BrowserFileScan.deviceRoots()
        val direct = intent?.getStringExtra(EXTRA_ROOT).orEmpty().ifBlank { BrowserStore.stRoot }
        if (direct.isNotBlank()) {
            val file = File(direct)
            if (runCatching { file.isDirectory }.getOrDefault(false)) return file
        }
        return device.firstOrNull() ?: File("/storage/emulated/0")
    }

    private fun showMenu() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("重新扫描", R.drawable.ic_baseline_refresh_24) { startScan() })
        actions.add(
            NbSheet.Action(
                "分析目录",
                R.drawable.ic_baseline_folder_24,
                section = "扫描范围",
                detail = root?.absolutePath.orEmpty(),
            ) { chooseRoot() },
        )
        actions.add(
            NbSheet.Action(
                "存储历史",
                R.drawable.ic_baseline_view_list_24,
                section = "扫描范围",
                detail = "查看已用空间的变化记录与增减",
            ) { showTrendAll() },
        )
        actions.add(NbSheet.Action("清理空文件夹", R.drawable.ic_action_delete) { confirmEmpty() })
        actions.add(
            NbSheet.Action(
                "回收站",
                R.drawable.ic_action_delete,
                detail = if (BrowserStore.trashEnabled) "已开启 · 删除的文件先进入回收站，可恢复" else "已关闭 · 删除直接清除",
            ) {
                startActivity(Intent(this, BrowserTrashActivity::class.java))
            },
        )
        actions.add(
            NbSheet.Action(
                "查找重复文件",
                R.drawable.ic_baseline_compare_arrows_24,
                detail = "按文件大小 + SHA-256 判重，可一键清理多余副本",
            ) {
                val base = root
                if (base == null) {
                    NbUi.toast(this, "还没有确定扫描目录")
                } else {
                    startActivity(
                        Intent(this, BrowserDupActivity::class.java)
                            .putExtra(BrowserDupActivity.EXTRA_ROOT, base.absolutePath),
                    )
                }
            },
        )
        actions.add(NbSheet.Action("按类型浏览", R.drawable.ic_baseline_folder_24) {
            startActivity(Intent(this, BrowserSearchActivity::class.java))
        })
        actions.add(NbSheet.Action("打开文件管理", R.drawable.ic_baseline_folder_24) {
            val base = root
            if (base == null) {
                NbUi.toast(this, "还没有可浏览的目录")
            } else {
                runCatching {
                    startActivity(
                        Intent(this, BrowserFilesActivity::class.java)
                            .putExtra(BrowserFilesActivity.EXTRA_PATH, base.absolutePath),
                    )
                }.onFailure { NbUi.toast(this, io.nekohasekai.sagernet.nobody.core.NbErr.text(it)) }
            }
        })
        NbSheet.showMenu(this, "存储管理", root?.absolutePath.orEmpty(), actions)
    }

    private fun chooseRoot() {
        val actions = arrayListOf<NbSheet.Action>()
        val current = root?.absolutePath.orEmpty()
        val seen = LinkedHashSet<String>()
        val candidates = ArrayList<File>()
        candidates.addAll(BrowserFileScan.deviceRoots())
        candidates.addAll(BrowserFileScan.removableRoots(this))
        for (file in candidates) {
            val path = file.absolutePath
            if (!seen.add(path)) continue
            actions.add(
                NbSheet.Action(
                    if (path == current) path + " · 当前" else path,
                    R.drawable.ic_baseline_folder_24,
                    section = "可用目录",
                    detail = if (isRemovable(file)) "外部存储" else "内部存储",
                ) { applyRoot(file) },
            )
        }
        val primary = candidates.firstOrNull() ?: File("/storage/emulated/0")
        for (name in listOf("Download", "DCIM", "Pictures", "Movies", "Music", "Documents", "Android")) {
            val dir = File(primary, name)
            if (runCatching { dir.isDirectory }.getOrDefault(false) && seen.add(dir.absolutePath)) {
                actions.add(NbSheet.Action(dir.absolutePath, R.drawable.ic_baseline_folder_24, section = "常用子目录") { applyRoot(dir) })
            }
        }
        actions.add(NbSheet.Action("手动输入路径", R.drawable.ic_action_settings, section = "其它") { inputRoot() })
        actions.add(
            NbSheet.Action("浏览目录选择", R.drawable.ic_baseline_manage_search_24, section = "其它", detail = "在文件管理里挑一个目录") {
                runCatching {
                    startActivity(
                        Intent(this, BrowserFilesActivity::class.java)
                            .putExtra(BrowserFilesActivity.EXTRA_PATH, current)
                            .putExtra(BrowserFilesActivity.EXTRA_PICK_DIR, true),
                    )
                }.onFailure { NbUi.toast(this, io.nekohasekai.sagernet.nobody.core.NbErr.text(it)) }
            },
        )
        actions.add(NbSheet.Action("存储历史记录", R.drawable.ic_baseline_view_list_24, section = "其它") { showTrendAll() })
        NbSheet.showMenu(this, "分析目录", current, actions, searchable = true)
    }

    private fun isRemovable(file: File): Boolean =
        file.absolutePath != android.os.Environment.getExternalStorageDirectory().absolutePath

    private fun inputRoot() {
        NbSheet.showInput(this, "手动输入路径", "支持内部存储与外部存储的任意目录", root?.absolutePath.orEmpty(), "/storage/emulated/0", confirm = "分析") { text ->
            val path = text.trim()
            if (path.isBlank()) {
                NbUi.toast(this, "路径不能为空")
                return@showInput
            }
            val file = File(path)
            if (!runCatching { file.isDirectory }.getOrDefault(false)) {
                NbUi.toast(this, "目录不存在或无访问权限：" + path)
                return@showInput
            }
            applyRoot(file)
        }
    }

    private fun applyRoot(file: File) {
        root = file
        BrowserStore.stRoot = file.absolutePath
        groups.clear()
        big.clear()
        emptyFolders = 0
        render()
        startScan()
    }

    private fun showTrendAll() {
        val list = NbStorageTrend.load().reversed()
        if (list.isEmpty()) {
            NbUi.toast(this, "还没有历史记录，扫描一次后开始记录")
            return
        }
        val lines = ArrayList<String>(list.size + 4)
        val step = NbStorageTrend.step()
        lines.add("当前 " + NbFmt.size(list.first().used) + " / " + NbFmt.size(list.first().total))
        lines.add("较上次 " + NbStorageTrend.signed(-step))
        lines.add("近 7 天 " + NbStorageTrend.signed(-NbStorageTrend.since(7L * 24 * 3600 * 1000)))
        lines.add("记录点 " + list.size + " 条")
        var previous: NbStorageTrend.Point? = null
        for (point in list.take(60)) {
            val delta = previous?.let { NbStorageTrend.signed(point.used - it.used) }.orEmpty()
            lines.add(
                NbStorageTrend.stamp(point.at) + " · " + NbFmt.size(point.used) + " / " + NbFmt.size(point.total) +
                    (if (delta.isNotEmpty() && delta != "+0 B" && delta != "0 B") " · " + delta else "") +
                    (if (point.path.isNotBlank()) " · " + point.path else ""),
            )
            previous = point
        }
        NbSheet.showDetail(this, "存储历史", "已用空间的每次变化", lines, onCopy = {})
    }

    private fun confirmEmpty() {
        if (emptyFolders <= 0) {
            NbUi.toast(this, "没有可清理的空文件夹")
            return
        }
        NbSheet.showConfirm(this, "清理空文件夹", "将删除 " + emptyFolders + " 个没有内容的最深层文件夹，不会删除任何文件。", "清理") {
            removeEmpty()
        }
    }

    private fun removeEmpty() {
        val base = root ?: return
        NbTask.io {
            var removed = 0
            val stack = ArrayDeque<File>()
            val depths = ArrayDeque<Int>()
            stack.addLast(base)
            depths.addLast(0)
            val folders = ArrayList<File>(256)
            while (stack.isNotEmpty()) {
                val dir = stack.removeLast()
                val depth = depths.removeLast()
                if (depth > 8) continue
                val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
                for (child in children) {
                    if (runCatching { child.isDirectory }.getOrDefault(false)) {
                        folders.add(child)
                        stack.addLast(child)
                        depths.addLast(depth + 1)
                    }
                }
            }
            folders.sortByDescending { it.absolutePath.length }
            for (folder in folders) {
                val inside = runCatching { folder.listFiles() }.getOrNull() ?: continue
                if (inside.isEmpty()) {
                    if (runCatching { folder.delete() }.getOrDefault(false)) removed++
                }
            }
            NbUi.postAlive(this@BrowserStorageActivity) {
                NbUi.toast(this@BrowserStorageActivity, "已清理 " + removed + " 个空文件夹")
                startScan()
            }
        }
    }

    private fun startScan() {
        val base = root ?: return
        cancelled = false
        scanning = true
        token++
        val current = token
        job?.cancel()
        render()
        job = NbTask.launchHeavy {
            val list = BrowserFileScan.classify(base, { cancelled }) { _ -> }
            val empty = countEmpty(base)
            val large = BrowserFileScan.bigFiles(base, 40L * 1024 * 1024, 24)
            NbUi.postAlive(this@BrowserStorageActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (current != token) return@postAlive
                groups.clear()
                groups.addAll(list)
                big.clear()
                big.addAll(large)
                emptyFolders = empty
                scanning = false
                val totalSpace = BrowserFileScan.totalSpace(base)
                val freeSpace = BrowserFileScan.freeSpace(base)
                NbStorageTrend.record((totalSpace - freeSpace).coerceAtLeast(0L), totalSpace, base.absolutePath)
                if (binding.stRefresh.isRefreshing) binding.stRefresh.isRefreshing = false
                render()
            }
        }
    }

    private fun countEmpty(base: File): Int {
        var count = 0
        val stack = ArrayDeque<File>()
        val depths = ArrayDeque<Int>()
        stack.addLast(base)
        depths.addLast(0)
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            val depth = depths.removeLast()
            if (depth > 8) continue
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            if (children.isEmpty() && dir.absolutePath != base.absolutePath) count++
            for (child in children) {
                if (runCatching { child.isDirectory }.getOrDefault(false)) {
                    stack.addLast(child)
                    depths.addLast(depth + 1)
                }
            }
        }
        return count
    }

    private fun render() {
        val body = binding.stBody
        body.removeAllViews()
        val base = root ?: return
        val total = BrowserFileScan.totalSpace(base)
        val free = BrowserFileScan.freeSpace(base)
        val used = (total - free).coerceAtLeast(0L)

        val head = TextView(this)
        head.text = "存储概览"
        head.textSize = 12f
        head.setTextColor(NbPalette.textSecondary(this))
        head.setPadding(dp(4), dp(6), 0, dp(6))
        body.addView(head)

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setBackgroundResource(R.drawable.bg_nobody_row)
        card.setPadding(dp(14), dp(14), dp(14), dp(14))
        body.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val title = TextView(this)
        title.text = "已用 " + BrowserFs.sizeText(used) + " / 共 " + BrowserFs.sizeText(total)
        title.textSize = 14f
        title.setTextColor(NbPalette.textPrimary(this))
        card.addView(title)

        val sub = TextView(this)
        sub.text = "可用 " + BrowserFs.sizeText(free) + " · " + BrowserFs.sizeText(used) + " 已占用"
        sub.textSize = 11.5f
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(4), 0, dp(8))
        card.addView(sub)

        val bar = NbStoreBar(this)
        card.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)))
        bar.setRatio(
            NbStorage.percent(used, total),
            NbPalette.accent(this),
            if (NbPalette.isDark(this)) 0x33FFFFFF else 0x22000000,
        )

        val scan = TextView(this)
        scan.text = if (scanning) {
            "正在统计 " + base.absolutePath + " …"
        } else {
            base.absolutePath + " · 已统计 " + BrowserFs.sizeText(groups.sumOf { it.bytes })
        }
        scan.textSize = 11.5f
        scan.setTextColor(NbPalette.textSecondary(this))
        scan.setPadding(0, dp(10), 0, 0)
        card.addView(scan)

        section("存储历史")
        val chart = NbTrendChart(this)
        val window = NbStorageTrend.window(30L * 24 * 3600 * 1000)
        body.addView(chart, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        chart.submit(window)
        val step = NbStorageTrend.step()
        val week = NbStorageTrend.since(7L * 24 * 3600 * 1000)
        hint(
            "较上次 " + NbStorageTrend.signed(-step) +
                " · 近 7 天 " + NbStorageTrend.signed(-week) +
                " · 记录 " + NbStorageTrend.load().size + " 条",
        )
        row("历史记录", "按时间查看每次增减", "查看") { showTrendAll() }
        row("清空历史", "只删除趋势记录，不动任何文件", "清空") {
            NbSheet.showConfirm(this, "清空存储历史", "将删除全部用量趋势记录，不影响设备上的文件。", "清空") {
                NbStorageTrend.clear()
                render()
            }
        }

        section("按类型")
        val share = groups.sumOf { it.bytes }
        if (groups.isEmpty() && !scanning) hint("没有可统计的文件")
        for (group in groups) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(2), dp(8), dp(2), dp(8))

            val icon = ImageView(this)
            icon.setImageResource(BrowserFs.iconOf(group.kind))
            icon.setColorFilter(BrowserFs.ratioColor(group.kind))
            row.addView(icon, LinearLayout.LayoutParams(dp(26), dp(26)))

            val column = LinearLayout(this)
            column.orientation = LinearLayout.VERTICAL
            column.setPadding(dp(12), 0, 0, 0)
            val name = TextView(this)
            name.text = BrowserFs.kindLabel(group.kind)
            name.textSize = 14f
            name.setTextColor(NbPalette.textPrimary(this))
            column.addView(name)
            val meta = TextView(this)
            meta.text = BrowserFs.sizeText(group.bytes) + " · " + group.count + " 个文件"
            meta.textSize = 11.5f
            meta.setTextColor(NbPalette.textSecondary(this))
            meta.setPadding(0, dp(2), 0, dp(4))
            column.addView(meta)
            val ratio = NbStoreBar(this)
            column.addView(ratio, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4)))
            ratio.setRatio(
                NbStorage.percent(group.bytes, share),
                BrowserFs.ratioColor(group.kind),
                if (NbPalette.isDark(this)) 0x33FFFFFF else 0x22000000,
            )
            row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.setOnClickListener { openKind(group.kind) }
            body.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        section("大文件")
        if (big.isEmpty()) {
            hint(if (scanning) "统计中…" else "没有超过 40 MB 的文件")
        } else {
            for (file in big) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(dp(2), dp(9), dp(2), dp(9))
                val icon = ImageView(this)
                icon.setImageResource(BrowserFs.iconOf(BrowserFs.kindOf(file.name, false)))
                icon.setColorFilter(NbPalette.textSecondary(this))
                row.addView(icon, LinearLayout.LayoutParams(dp(24), dp(24)))
                val column = LinearLayout(this)
                column.orientation = LinearLayout.VERTICAL
                column.setPadding(dp(12), 0, 0, 0)
                val name = TextView(this)
                name.text = file.name
                name.textSize = 13.5f
                name.maxLines = 1
                name.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                name.setTextColor(NbPalette.textPrimary(this))
                column.addView(name)
                val meta = TextView(this)
                meta.text = BrowserFs.sizeText(runCatching { file.length() }.getOrDefault(0L)) + " · " +
                    file.parentFile?.absolutePath.orEmpty()
                meta.textSize = 11f
                meta.maxLines = 1
                meta.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                meta.setTextColor(NbPalette.textSecondary(this))
                meta.setPadding(0, dp(2), 0, 0)
                column.addView(meta)
                row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.setOnClickListener { openEntry(file) }
                row.setOnLongClickListener { showEntryMenu(file); true }
                body.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }

        section("清理")
        row("空文件夹", emptyFolders.toString() + " 个可清理", if (emptyFolders > 0) "清理" else "无") { confirmEmpty() }
        row("按后缀检索", "输入任意后缀，列出全盘同类文件", "打开") {
            startActivity(
                Intent(this, BrowserSearchActivity::class.java).putExtra(
                    BrowserSearchActivity.EXTRA_ROOT,
                    base.absolutePath,
                ),
            )
        }
    }

    private fun openKind(kind: BrowserFs.Kind) {
        val base = root ?: return
        startActivity(
            Intent(this, BrowserSearchActivity::class.java)
                .putExtra(BrowserSearchActivity.EXTRA_ROOT, base.absolutePath)
                .putExtra(BrowserSearchActivity.EXTRA_KIND, kind.name),
        )
    }

    private fun openEntry(file: File) {
        runCatching { NbFiles.open(this, file) }
            .onFailure { NbUi.toast(this, io.nekohasekai.sagernet.nobody.core.NbErr.text(it)) }
    }

    private fun showEntryMenu(file: File) {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("打开", R.drawable.ic_baseline_folder_24) { openEntry(file) })
        actions.add(NbSheet.Action("用其它应用打开") { NbFiles.openExternal(this, file) })
        actions.add(NbSheet.Action("打开所在文件夹", R.drawable.ic_baseline_folder_24) {
            runCatching { NbFiles.openFolder(this, file.parentFile ?: file) }
        })
        actions.add(NbSheet.Action("分享", R.drawable.ic_social_share) { BrowserFs.share(this, listOf(file)) })
        actions.add(NbSheet.Action("定位到所在位置", R.drawable.ic_baseline_folder_24, detail = "在文件管理中打开并高亮该文件") {
            startActivity(
                Intent(this, BrowserFilesActivity::class.java)
                    .putExtra(BrowserFilesActivity.EXTRA_PATH, file.absolutePath),
            )
        })
        actions.add(NbSheet.Action("复制路径") {
            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("path", file.absolutePath))
            NbUi.toast(this, "路径已复制")
        })
        actions.add(NbSheet.Action("删除", R.drawable.ic_action_delete, danger = true, detail = "可选择放入回收站或永久删除") {
            NbDelete.ask(this, listOf(file)) { _, _, _ -> startScan() }
        })
        NbSheet.showMenu(this, file.name, BrowserFs.sizeText(runCatching { file.length() }.getOrDefault(0L)), actions)
    }

    private fun section(title: String) {
        val text = TextView(this)
        text.text = title
        text.textSize = 12f
        text.setTextColor(NbPalette.textSecondary(this))
        text.setPadding(dp(4), dp(16), 0, dp(6))
        binding.stBody.addView(text)
    }

    private fun hint(text: String) {
        val view = TextView(this)
        view.text = text
        view.textSize = 12f
        view.setTextColor(NbPalette.textSecondary(this))
        view.setPadding(dp(4), dp(4), 0, dp(4))
        binding.stBody.addView(view)
    }

    private fun row(title: String, detail: String, action: String, onClick: () -> Unit) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(2), dp(9), dp(2), dp(9))
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        val name = TextView(this)
        name.text = title
        name.textSize = 14f
        name.setTextColor(NbPalette.textPrimary(this))
        column.addView(name)
        val meta = TextView(this)
        meta.text = detail
        meta.textSize = 11.5f
        meta.setTextColor(NbPalette.textSecondary(this))
        meta.setPadding(0, dp(2), 0, 0)
        column.addView(meta)
        row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val button = TextView(this)
        button.text = action
        button.textSize = 12.5f
        button.setTextColor(NbPalette.accent(this))
        button.setPadding(dp(12), dp(6), dp(12), dp(6))
        row.addView(button)
        row.setOnClickListener { onClick() }
        binding.stBody.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_ROOT = "nobody_storage_root"
    }
}
