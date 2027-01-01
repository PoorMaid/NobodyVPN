package io.nekohasekai.sagernet.nobody.browser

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
import io.nekohasekai.sagernet.nobody.core.NbStorage
import io.nekohasekai.sagernet.nobody.core.NbTask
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
        render()
        startScan()
    }

    override fun onDestroy() {
        cancelled = true
        job?.cancel()
        super.onDestroy()
    }

    private fun resolveRoot(): File {
        val device = BrowserFileScan.deviceRoots()
        val direct = intent?.getStringExtra(EXTRA_ROOT).orEmpty()
        if (direct.isNotBlank()) {
            val file = File(direct)
            if (runCatching { file.isDirectory }.getOrDefault(false)) return file
        }
        return device.firstOrNull() ?: File("/storage/emulated/0")
    }

    private fun showMenu() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("重新扫描", R.drawable.ic_baseline_refresh_24) { startScan() })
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
        actions.add(NbSheet.Action("删除", 0, danger = true) {
            if (BrowserFs.delete(file)) {
                NbUi.toast(this, "已删除")
                startScan()
            } else {
                NbUi.toast(this, "删除失败，可能没有权限")
            }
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
