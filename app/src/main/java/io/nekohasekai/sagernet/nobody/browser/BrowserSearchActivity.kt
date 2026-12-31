package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserSearchBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbErr
import io.nekohasekai.sagernet.nobody.core.NbPerm
import io.nekohasekai.sagernet.nobody.core.NbSelect
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File

class BrowserSearchActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserSearchBinding
    private lateinit var adapter: ScanAdapter

    private var roots: List<File> = emptyList()
    private var scopeIndex = SCOPE_DEVICE
    private var kindIndex = 0
    private var customExts: Set<String> = emptySet()
    private var customRoot: String = ""
    private var exclude = ""
    private var running = false
    private var cancelled = false
    private var job: kotlinx.coroutines.Job? = null
    private var token = 0
    private var selectBar: NbSelect.Bar? = null
    private val select = NbSelect.State { onSelectChanged() }
    private var listed: List<BrowserFs.Entry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserSearchBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        binding.btnSeBack.setOnClickListener { finish() }
        binding.btnSeClose.setOnClickListener { finish() }
        binding.btnSeGo.setOnClickListener { if (running) stop() else scan() }
        binding.seScope.setOnClickListener { pickScope() }
        binding.seKind.setOnClickListener { pickKind() }
        binding.seExclude.setOnClickListener { askExclude() }
        adapter = ScanAdapter({ entry -> openEntry(entry) }, { entry -> showMenu(entry) })
        selectBar = NbSelect.Bar(this)
        binding.seList.layoutManager = LinearLayoutManager(this)
        binding.seList.adapter = adapter
        binding.seInput.setOnEditorActionListener { _, _, _ ->
            scan()
            true
        }
        val preset = intent?.getStringExtra(EXTRA_ROOT).orEmpty()
        if (preset.isNotBlank()) {
            customRoot = preset
            scopeIndex = SCOPE_CUSTOM
        }
        val presetKind = intent?.getStringExtra(EXTRA_KIND).orEmpty()
        if (presetKind.isNotBlank()) {
            val index = KINDS.indexOfFirst { it.name == presetKind }
            if (index >= 0) kindIndex = index + 1
        }
        val presetExt = intent?.getStringExtra(EXTRA_EXT).orEmpty()
        if (presetExt.isNotBlank()) {
            customExts = presetExt.split(',', ' ').map { it.trim().removePrefix(".").lowercase() }
                .filter { it.isNotBlank() }.toSet()
            kindIndex = KINDS.size + 1
        }
        updateLabels()
        if (!NbPerm.storageGranted(this)) NbPerm.requestStorage(this)
        if (preset.isNotBlank() || presetKind.isNotBlank() || presetExt.isNotBlank()) scan()
    }

    override fun onDestroy() {
        cancelled = true
        job?.cancel()
        super.onDestroy()
    }

    private fun stop() {
        cancelled = true
        running = false
        binding.seState.text = "已停止检索"
        binding.btnSeGo.setImageResource(R.drawable.ic_baseline_manage_search_24)
    }

    private fun updateLabels() {
        binding.seScope.text = when (scopeIndex) {
            SCOPE_DEVICE -> "范围：本机存储"
            SCOPE_REMOVABLE -> "范围：可移除存储"
            else -> "范围：" + (customRoot.ifBlank { "未选择目录" }).substringAfterLast('/')
        }
        binding.seKind.text = when {
            kindIndex == 0 -> "类型：全部"
            kindIndex == KINDS.size + 1 -> "类型：" + customExts.joinToString("/") { "." + it }
            kindIndex - 1 in KINDS.indices -> "类型：" + BrowserFs.kindLabel(KINDS[kindIndex - 1])
            else -> "类型：全部"
        }
        binding.seExclude.text = if (exclude.isBlank()) "排除：无" else "排除：" + exclude
    }

    private fun askExclude() {
        NbSheet.showInput(
            this,
            "排除关键词",
            "命中的文件不会出现在结果里，支持 * 与 ? 通配，留空表示不排除",
            exclude,
            "例如 tmp 或 *.log",
        ) { text ->
            exclude = text.trim()
            updateLabels()
            if (running) NbUi.toast(this, "下一轮检索生效，可点右上角重新开始")
        }
    }

    private fun pickScope() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("本机存储", detail = BrowserFileScan.deviceRoots().joinToString("、") { it.absolutePath }) {
            scopeIndex = SCOPE_DEVICE
            updateLabels()
        })
        val removable = BrowserFileScan.removableRoots(this)
        actions.add(
            NbSheet.Action(
                "可移除存储",
                detail = if (removable.isEmpty()) "未检测到 SD 卡或外接存储" else removable.joinToString("、") { it.absolutePath },
            ) {
                scopeIndex = SCOPE_REMOVABLE
                updateLabels()
            },
        )
        actions.add(NbSheet.Action("指定目录", detail = customRoot.ifBlank { "手动输入路径，例如 /storage/emulated/0/Download" }) {
            askRoot()
        })
        actions.add(NbSheet.Action("从文件管理选择", detail = "进入文件管理，用菜单里的「在此检索」") {
            startActivity(Intent(this, BrowserFilesActivity::class.java))
        })
        NbSheet.showMenu(this, "检索范围", "选择后会覆盖当前范围", actions)
    }

    private fun askRoot() {
        val input = android.widget.EditText(this)
        input.setText(customRoot)
        input.hint = "/storage/emulated/0/Download"
        input.textSize = 14f
        input.setPadding(dp(12), dp(10), dp(12), dp(10))
        input.background = getDrawable(R.drawable.bg_nobody_field)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("输入目录路径")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val path = input.text.toString().trim()
                if (path.isBlank()) return@setPositiveButton
                val file = File(path)
                if (!runCatching { file.isDirectory }.getOrDefault(false)) {
                    NbUi.toast(this, "该路径不存在或不可读")
                    return@setPositiveButton
                }
                customRoot = path
                scopeIndex = SCOPE_CUSTOM
                updateLabels()
            }
            .show()
    }

    private fun pickKind() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("全部文件", checked = kindIndex == 0) {
            kindIndex = 0
            customExts = emptySet()
            updateLabels()
        })
        for ((index, kind) in KINDS.withIndex()) {
            actions.add(NbSheet.Action(BrowserFs.kindLabel(kind), checked = kindIndex == index + 1) {
                kindIndex = index + 1
                customExts = emptySet()
                updateLabels()
            })
        }
        actions.add(NbSheet.Action("自定义后缀", detail = if (customExts.isEmpty()) "输入 apk、js、txt 等任意后缀" else customExts.joinToString("/") { "." + it }, checked = kindIndex == KINDS.size + 1) {
            askExt()
        })
        NbSheet.showMenu(this, "文件类型", "可以只看某一类，也可以按后缀自由组合", actions)
    }

    private fun askExt() {
        val input = android.widget.EditText(this)
        input.setText(customExts.joinToString(" "))
        input.hint = "例如：apk js txt（空格分隔）"
        input.textSize = 14f
        input.setPadding(dp(12), dp(10), dp(12), dp(10))
        input.background = getDrawable(R.drawable.bg_nobody_field)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("自定义后缀")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val exts = input.text.toString().split(',', ' ', ';')
                    .map { it.trim().removePrefix(".").lowercase() }
                    .filter { it.isNotBlank() }
                    .toSet()
                if (exts.isEmpty()) return@setPositiveButton
                customExts = exts
                kindIndex = KINDS.size + 1
                updateLabels()
            }
            .show()
    }

    private fun currentRoots(): List<File> = when (scopeIndex) {
        SCOPE_DEVICE -> BrowserFileScan.deviceRoots()
        SCOPE_REMOVABLE -> BrowserFileScan.removableRoots(this)
        else -> {
            val file = File(customRoot)
            if (customRoot.isNotBlank() && runCatching { file.isDirectory }.getOrDefault(false)) listOf(file) else emptyList()
        }
    }

    private fun scan() {
        val scopeRoots = currentRoots()
        if (scopeRoots.isEmpty()) {
            NbUi.toast(this, "当前范围没有可检索的目录，请先在「范围」里选择")
            return
        }
        roots = scopeRoots
        cancelled = false
        running = true
        token++
        val current = token
        val keyword = binding.seInput.text.toString().trim()
        val kinds = if (kindIndex in 1..KINDS.size) setOf(KINDS[kindIndex - 1]) else emptySet()
        val exts = if (kindIndex == KINDS.size + 1) customExts else emptySet()
        binding.btnSeGo.setImageResource(R.drawable.ic_navigation_close)
        binding.seState.text = "正在扫描…"
        binding.seEmpty.visibility = View.GONE
        adapter.submit(emptyList())
        job?.cancel()
        job = NbTask.launchHeavy {
            val query = BrowserFileScan.Query(
                roots = scopeRoots,
                kinds = kinds,
                exts = exts,
                keyword = keyword,
                exclude = exclude,
                limit = 3000,
            )
            val result = BrowserFileScan.scan(query, { cancelled }) { scanned, hits ->
                NbUi.post {
                    if (isFinishing || isDestroyed) return@post
                    if (current != token) return@post
                    binding.seState.text = "已扫描 " + scanned + " 个文件，命中 " + hits
                }
            }
            NbUi.postAlive(this@BrowserSearchActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (current != token) return@postAlive
                running = false
                binding.btnSeGo.setImageResource(R.drawable.ic_baseline_manage_search_24)
                adapter.submit(result.entries)
                binding.seEmpty.visibility = if (result.entries.isEmpty()) View.VISIBLE else View.GONE
                binding.seEmpty.text = if (result.entries.isEmpty()) "没有匹配的文件" else ""
                val tail = if (result.truncated) " · 结果过多已截断" else ""
                binding.seState.text = "扫描 " + result.scanned + " 个文件 · 命中 " + result.entries.size +
                    " · 合计 " + BrowserFs.sizeText(result.entries.sumOf { it.size }) + tail
            }
        }
    }

    private fun openEntry(entry: BrowserFs.Entry) {
        runCatching { NbFiles.open(this, entry.file) }
            .onFailure { NbUi.toast(this, NbErr.text(it)) }
    }

    private fun showMenu(entry: BrowserFs.Entry) {
        val file = entry.file
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("打开", R.drawable.ic_baseline_folder_24) { openEntry(entry) })
        actions.add(NbSheet.Action("用其它应用打开") { NbFiles.openExternal(this, file) })
        actions.add(NbSheet.Action("打开所在文件夹", R.drawable.ic_baseline_folder_24) {
            runCatching { NbFiles.openFolder(this, file.parentFile ?: file) }
        })
        if (entry.kind == BrowserFs.Kind.APK) {
            actions.add(NbSheet.Action("安装应用") { NbFiles.install(this, file) })
        }
        actions.add(NbSheet.Action("分享", R.drawable.ic_social_share) { BrowserFs.share(this, listOf(file)) })
        actions.add(NbSheet.Action("重命名") { rename(file) })
        actions.add(NbSheet.Action("复制路径") {
            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("path", file.absolutePath))
            NbUi.toast(this, "路径已复制")
        })
        actions.add(NbSheet.Action("属性", R.drawable.ic_baseline_info_24) { showInfo(entry) })
        actions.add(NbSheet.Action("删除", 0, danger = true) {
            if (NbFiles.delete(file)) {
                NbUi.toast(this, "已删除")
                scan()
            } else {
                NbUi.toast(this, "删除失败，可能没有权限")
            }
        })
        NbSheet.showMenu(this, entry.name, BrowserFs.sizeText(entry.size) + " · " + file.parentFile?.absolutePath.orEmpty(), actions)
    }

    private fun rename(file: File) {
        val input = android.widget.EditText(this)
        input.setText(file.name)
        input.textSize = 14f
        input.setPadding(dp(12), dp(10), dp(12), dp(10))
        input.background = getDrawable(R.drawable.bg_nobody_field)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("重命名")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val target = NbFiles.rename(file, input.text.toString())
                if (target == null) {
                    NbUi.toast(this, "重命名失败，名称已存在或含非法字符")
                } else {
                    NbUi.toast(this, "已重命名为 " + target.name)
                    scan()
                }
            }
            .show()
    }

    private fun showInfo(entry: BrowserFs.Entry) {
        val file = entry.file
        val lines = arrayListOf<String>()
        lines.add("大小： " + BrowserFs.sizeText(runCatching { file.length() }.getOrDefault(0L)))
        lines.add("类型： " + BrowserFs.kindLabel(entry.kind))
        lines.add("修改： " + BrowserFs.timeText(entry.time))
        lines.add("目录： " + file.parentFile?.absolutePath.orEmpty())
        lines.add("路径： " + file.absolutePath)
        NbSheet.showDetail(this, entry.name, BrowserFs.kindLabel(entry.kind), lines)
    }

    private fun pickedEntries(): List<BrowserFs.Entry> = listed.filter { select.has(it.key) }

    private fun onSelectChanged() {
        adapter.notifyDataSetChanged()
        val bar = selectBar ?: return
        if (!select.active) {
            bar.hide()
            return
        }
        val picked = pickedEntries()
        val actions = arrayListOf<NbSelect.Act>()
        actions.add(NbSelect.Act("复制路径") {
            BrowserClip.copy(this, picked.joinToString("\n") { it.file.absolutePath }, "路径列表")
        })
        actions.add(NbSelect.Act("分享") {
            val files = picked.map { it.file }.filter { it.exists() }
            if (files.isEmpty()) NbUi.toast(this, "先选择文件") else BrowserFs.share(this, files)
        })
        actions.add(NbSelect.Act("导出到下载") { exportPicked(picked) })
        actions.add(NbSelect.Act("删除", danger = true) { deletePicked(picked) })
        bar.render(
            picked.size,
            listed.size,
            actions,
            onAll = { select.selectAll(listed.map { it.key }) },
            onInvert = { select.invert(listed.map { it.key }) },
            onCancel = { select.clear() },
        )
    }

    private fun exportPicked(list: List<BrowserFs.Entry>) {
        if (list.isEmpty()) {
            NbUi.toast(this, "先选择文件")
            return
        }
        NbTask.io {
            val root = BrowserFileScan.deviceRoots().firstOrNull()
            if (root == null) {
                NbUi.postAlive(this@BrowserSearchActivity) { NbUi.toast(this@BrowserSearchActivity, "没有可写入的存储位置") }
                return@io
            }
            val target = File(root, "Download")
            target.mkdirs()
            var ok = 0
            var failed = 0
            for (entry in list) {
                if (BrowserFs.copyInto(entry.file, target) == null) failed++ else ok++
            }
            NbUi.postAlive(this@BrowserSearchActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                select.clear()
                val tail = if (failed > 0) "，失败 " + failed + " 项" else ""
                NbUi.toast(this@BrowserSearchActivity, "已导出 " + ok + " 项到下载目录" + tail)
            }
        }
    }

    private fun deletePicked(list: List<BrowserFs.Entry>) {
        if (list.isEmpty()) {
            NbUi.toast(this, "先选择文件")
            return
        }
        val names = list.take(6).joinToString("、") { it.name }
        val tail = if (list.size > 6) " 等 " + list.size + " 项" else ""
        NbSheet.showConfirm(this, "删除确认", "将删除：" + names + tail, "删除", "取消", danger = true) {
            NbTask.io {
                var ok = 0
                var failed = 0
                for (entry in list) {
                    if (BrowserFs.delete(entry.file)) ok++ else failed++
                }
                NbUi.postAlive(this@BrowserSearchActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    select.clear()
                    val remaining = listed.filter { it.file.exists() }
                    adapter.submit(remaining)
                    val extra = if (failed > 0) "，失败 " + failed + " 项" else ""
                    NbUi.toast(this@BrowserSearchActivity, "已删除 " + ok + " 项" + extra)
                }
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private inner class ScanAdapter(
        private val onClick: (BrowserFs.Entry) -> Unit,
        private val onLongClick: (BrowserFs.Entry) -> Unit,
    ) : RecyclerView.Adapter<ScanAdapter.Holder>() {

        private var items: List<BrowserFs.Entry> = emptyList()

        fun submit(list: List<BrowserFs.Entry>) {
            items = list
            listed = list
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_nobody_file, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = items[position]
            holder.name.text = entry.name
            if (entry.kind == BrowserFs.Kind.IMAGE) {
                holder.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                BrowserThumbs.load(holder.icon, entry.file, dp(96), R.drawable.ic_nobody_file_image)
            } else if (entry.kind == BrowserFs.Kind.APK) {
                holder.icon.scaleType = ImageView.ScaleType.FIT_CENTER
                BrowserThumbs.loadApk(holder.icon, entry.file, dp(96), R.drawable.ic_nobody_file_apk)
            } else {
                holder.icon.scaleType = ImageView.ScaleType.FIT_CENTER
                holder.icon.setImageResource(BrowserFs.iconOf(entry.kind))
            }
            val where = entry.file.parentFile?.absolutePath.orEmpty()
            val tail = where.substringAfterLast('/')
            holder.meta.text = BrowserFs.sizeText(entry.size) + " · " + BrowserFs.timeText(entry.time) +
                if (tail.isBlank()) "" else " · " + tail
            holder.ratio.visibility = View.GONE
            val picked = select.has(entry.key)
            holder.check.visibility = if (select.active) View.VISIBLE else View.GONE
            if (holder.check.visibility == View.VISIBLE) {
                holder.check.setImageResource(R.drawable.nobody_ic_check)
                holder.check.background = if (picked) {
                    androidx.core.content.ContextCompat.getDrawable(this@BrowserSearchActivity, R.drawable.nobody_circle_bg_on)
                } else {
                    androidx.core.content.ContextCompat.getDrawable(this@BrowserSearchActivity, R.drawable.nobody_circle_bg_off)
                }
            }
            holder.itemView.setOnClickListener {
                if (select.active) select.toggle(entry.key) else onClick(entry)
            }
            holder.itemView.setOnLongClickListener {
                if (select.active) select.toggle(entry.key) else select.enter(entry.key)
                true
            }
            holder.more.setOnClickListener {
                if (select.active) select.toggle(entry.key) else onLongClick(entry)
            }
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.file_icon)
            val name: TextView = view.findViewById(R.id.file_name)
            val meta: TextView = view.findViewById(R.id.file_meta)
            val check: ImageView = view.findViewById(R.id.file_check)
            val more: View = view.findViewById(R.id.file_more)
            val ratio: io.nekohasekai.sagernet.nobody.NbStoreBar = view.findViewById(R.id.file_ratio)
        }
    }

    companion object {
        const val EXTRA_ROOT = "nobody_scan_root"
        const val EXTRA_KIND = "nobody_scan_kind"
        const val EXTRA_EXT = "nobody_scan_ext"
        const val SCOPE_DEVICE = 0
        const val SCOPE_REMOVABLE = 1
        const val SCOPE_CUSTOM = 2

        private val KINDS = listOf(
            BrowserFs.Kind.APK,
            BrowserFs.Kind.VIDEO,
            BrowserFs.Kind.IMAGE,
            BrowserFs.Kind.AUDIO,
            BrowserFs.Kind.TEXT,
            BrowserFs.Kind.ARCHIVE,
        )
    }
}
