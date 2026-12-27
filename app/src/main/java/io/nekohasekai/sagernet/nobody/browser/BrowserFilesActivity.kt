package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserFilesBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File

class BrowserFilesActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserFilesBinding
    private lateinit var adapter: FileAdapter

    private var current: File? = null
    private var selecting = false
    private var showHidden = false
    private var deepSearch = false
    private var sortMode = SORT_NAME
    private var query = ""
    private var entries: List<BrowserFs.Entry> = emptyList()
    private val selected = LinkedHashSet<String>()

    private var clipPaths: List<String> = emptyList()
    private var clipCut = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserFilesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(binding.root)
        binding.btnFsBack.setOnClickListener { onBack() }
        binding.btnFsSearch.setOnClickListener { toggleSearch() }
        binding.btnFsRefresh.setOnClickListener { reload(true) }
        binding.btnFsMore.setOnClickListener { showMore() }
        binding.fsPermAction.setOnClickListener { requestPermission() }
        binding.fsPath.setOnClickListener { goPositions() }
        binding.fsSelCancel.setOnClickListener { exitSelect() }
        binding.fsSelCopy.setOnClickListener { copySelected() }
        binding.fsSelShare.setOnClickListener { shareSelected() }
        binding.fsSelDelete.setOnClickListener { deleteSelected() }
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                onBack()
            }
        })
        binding.fsSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                refreshEntries()
            }
        })
        adapter = FileAdapter(
            onClick = { entry -> onEntry(entry) },
            onLongClick = { entry -> onLong(entry) },
            onMore = { entry -> showEntryMenu(entry) },
        )
        binding.fsList.layoutManager = LinearLayoutManager(this)
        binding.fsList.adapter = adapter
        sortMode = io.nekohasekai.sagernet.nobody.browser.BrowserStore.fsSort
        showHidden = io.nekohasekai.sagernet.nobody.browser.BrowserStore.fsShowHidden
        val entry = intent?.getStringExtra(EXTRA_PATH).orEmpty()
        if (entry.isNotBlank()) {
            openPath(entry)
        } else {
            goPositions()
        }
        if (!io.nekohasekai.sagernet.nobody.core.NbPerm.storageGranted(this) && !autoAsked) {
            autoAsked = true
            binding.fsPermBar.postDelayed({
                if (!isFinishing && !isDestroyed) io.nekohasekai.sagernet.nobody.core.NbPerm.requestStorage(this)
            }, 350)
        }
    }

    private var autoAsked = false

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == io.nekohasekai.sagernet.nobody.core.NbPerm.REQ_STORAGE) {
            binding.fsPermBar.visibility =
                if (io.nekohasekai.sagernet.nobody.core.NbPerm.storageGranted(this)) View.GONE else View.VISIBLE
            reload(true)
        }
    }

    private fun openPath(path: String) {
        val clean = path.removePrefix("file://")
        val file = File(clean)
        if (file.isDirectory) {
            current = file
            reload(true)
            return
        }
        val parent = file.parentFile
        if (parent == null) {
            goPositions()
            return
        }
        current = parent
        query = file.name
        binding.fsSearch.setText(file.name)
        binding.fsSearch.visibility = View.VISIBLE
        reload(true)
        if (!file.exists()) NbUi.toast(this, "文件不在这里了：" + file.name)
    }

    override fun onResume() {
        super.onResume()
        binding.fsPermBar.visibility = if (BrowserFs.allAllowed(this)) View.GONE else View.VISIBLE
        reload(false)
    }

    private fun onBack() {
        if (selecting) {
            exitSelect()
            return
        }
        val dir = current
        if (dir == null) {
            finish()
            return
        }
        val parent = BrowserFs.parentOf(dir)
        if (parent == null) {
            goPositions()
        } else {
            current = parent
            query = ""
            binding.fsSearch.setText("")
            reload(true)
        }
    }

    private fun toggleSearch() {
        val bar = binding.fsSearch
        if (bar.visibility == View.VISIBLE) {
            bar.visibility = View.GONE
            bar.setText("")
            query = ""
            refreshEntries()
        } else {
            bar.visibility = View.VISIBLE
            bar.requestFocus()
            bar.post {
                runCatching {
                    val service = getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                    (service as android.view.inputmethod.InputMethodManager)
                        .showSoftInput(bar, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                }
            }
        }
    }

    private fun goPositions() {
        current = null
        selecting = false
        selected.clear()
        query = ""
        binding.fsSearch.setText("")
        binding.fsSearch.visibility = View.GONE
        binding.fsTitle.text = "文件管理"
        binding.fsPath.text = "全部位置"
        binding.fsMeta.text = if (BrowserFs.allAllowed(this)) "可读写共享存储" else "只读，修改共享存储前请先授权"
        binding.fsPermBar.visibility = if (BrowserFs.allAllowed(this)) View.GONE else View.VISIBLE
        val rows = ArrayList<BrowserFs.Entry>()
        for ((label, dir) in BrowserFs.roots(this)) {
            rows.add(
                BrowserFs.Entry(
                    file = dir,
                    name = label,
                    folder = true,
                    size = runCatching { dir.usableSpace }.getOrDefault(0L),
                    time = dir.absolutePath.hashCode().toLong(),
                    kind = BrowserFs.Kind.FOLDER,
                ),
            )
        }
        entries = rows
        adapter.submit(rows, emptySet(), selecting)
        binding.fsEmpty.visibility = View.GONE
        renderActions()
    }

    private fun reload(scrollTop: Boolean) {
        val dir = current
        if (dir == null) {
            goPositions()
            return
        }
        if (!dir.exists()) {
            current = BrowserFs.parentOf(dir)
            reload(true)
            return
        }
        binding.fsTitle.text = dir.name.ifBlank { "文件管理" }
        binding.fsPath.text = dir.absolutePath
        val kernel = if (deepSearch && query.isNotBlank()) "搜索 · " else ""
        binding.fsMeta.text = kernel + BrowserFs.sizeText(runCatching { dir.usableSpace }.getOrDefault(0L)) + " 可用"
        refreshEntries(scrollTop)
    }

    private fun refreshEntries(scrollTop: Boolean = true) {
        val dir = current ?: return
        val deep = deepSearch
        val keyword = query
        val hidden = showHidden
        NbTask.io {
            val list = if (deep && keyword.isNotBlank()) {
                BrowserFs.searchDeep(dir, keyword)
            } else {
                BrowserFs.list(dir, hidden, keyword)
            }
            val sorted = sortEntries(list)
            NbUi.post {
                if (isFinishing || current == null || current!!.absolutePath != dir.absolutePath) return@post
                entries = sorted
                adapter.submit(sorted, selected, selecting)
                binding.fsEmpty.visibility = if (sorted.isEmpty()) View.VISIBLE else View.GONE
                binding.fsEmpty.text = if (keyword.isNotBlank()) "没有匹配「" + keyword + "」的项目" else "这个位置没有内容"
                if (scrollTop) binding.fsList.scrollToPosition(0)
                renderActions()
            }
        }
    }

    private fun sortEntries(list: List<BrowserFs.Entry>): List<BrowserFs.Entry> {
        val sorted = when (sortMode) {
            SORT_SIZE -> list.sortedWith(compareByDescending<BrowserFs.Entry> { it.folder }.thenByDescending { it.size })
            SORT_TIME -> list.sortedWith(compareByDescending<BrowserFs.Entry> { it.folder }.thenByDescending { it.time })
            else -> list.sortedWith(compareByDescending<BrowserFs.Entry> { it.folder }.thenBy { it.name.lowercase() })
        }
        return sorted
    }

    private fun onEntry(entry: BrowserFs.Entry) {
        if (selecting) {
            toggleSelect(entry)
            return
        }
        if (current == null) {
            current = entry.file
            reload(true)
            return
        }
        if (entry.folder) {
            current = entry.file
            query = ""
            binding.fsSearch.setText("")
            reload(true)
            return
        }
        openFile(entry)
    }

    private fun onLong(entry: BrowserFs.Entry) {
        if (!selecting) {
            selecting = true
            selected.clear()
        }
        toggleSelect(entry)
    }

    private fun toggleSelect(entry: BrowserFs.Entry) {
        val key = entry.file.absolutePath
        if (selected.contains(key)) selected.remove(key) else selected.add(key)
        if (selected.isEmpty()) selecting = false
        adapter.submit(entries, selected, selecting)
        renderActions()
    }

    private fun exitSelect() {
        selecting = false
        selected.clear()
        adapter.submit(entries, selected, selecting)
        renderActions()
    }

    private fun renderActions() {
        binding.fsActions.visibility = if (selecting && selected.isNotEmpty()) View.VISIBLE else View.GONE
        binding.fsSelCount.text = "已选 " + selected.size + " 项"
    }

    private fun openFile(entry: BrowserFs.Entry) {
        when (entry.kind) {
            BrowserFs.Kind.HTML -> openInBrowser(entry.file)
            BrowserFs.Kind.TEXT -> showTextMenu(entry)
            BrowserFs.Kind.APK -> confirmInstall(entry)
            else -> {
                if (!BrowserFs.openWith(this, entry.file)) {
                    NbUi.toast(this, "没有能打开它的应用，已尝试用浏览器查看")
                    openInBrowser(entry.file)
                }
            }
        }
    }

    private fun openInBrowser(file: File) {
        if (!BrowserFs.allAllowed(this) && file.absolutePath.startsWith("/storage")) {
            NbUi.toast(this, "没有文件访问权限，网页可能加载失败，点上方「去授权」")
        }
        startActivity(
            Intent(this, BrowserActivity::class.java)
                .putExtra(BrowserActivity.EXTRA_URL, BrowserFs.fileUriOf(file)),
        )
    }

    private fun showTextMenu(entry: BrowserFs.Entry) {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("用浏览器查看", R.drawable.ic_baseline_code_24) { openInBrowser(entry.file) })
        actions.add(NbSheet.Action("用其他应用打开", R.drawable.ic_nobody_open_in_new_24) {
            if (!BrowserFs.openWith(this, entry.file)) NbUi.toast(this, "没有能打开它的应用")
        })
        actions.add(NbSheet.Action("分享", R.drawable.ic_social_share) { BrowserFs.share(this, listOf(entry.file)) })
        actions.add(NbSheet.Action("查看属性", R.drawable.ic_baseline_info_24) { showProperties(entry.file) })
        NbSheet.showMenu(this, entry.name, BrowserFs.kindLabel(entry.kind), actions)
    }

    private fun confirmInstall(entry: BrowserFs.Entry) {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("安装", R.drawable.ic_nobody_file_apk, emphasized = true) {
            if (!BrowserFs.openWith(this, entry.file)) NbUi.toast(this, "系统安装器没有响应")
        })
        actions.add(NbSheet.Action("分享安装包", R.drawable.ic_social_share) { BrowserFs.share(this, listOf(entry.file)) })
        actions.add(NbSheet.Action("查看属性", R.drawable.ic_baseline_info_24) { showProperties(entry.file) })
        NbSheet.showMenu(this, entry.name, "安装包 · " + BrowserFs.sizeText(entry.size), actions)
    }

    private fun showEntryMenu(entry: BrowserFs.Entry) {
        val actions = arrayListOf<NbSheet.Action>()
        if (entry.folder) {
            actions.add(NbSheet.Action("进入", R.drawable.ic_baseline_rule_folder_24) {
                current = entry.file
                reload(true)
            })
        } else {
            actions.add(NbSheet.Action("打开", R.drawable.ic_nobody_open_in_new_24) { openFile(entry) })
            actions.add(NbSheet.Action("在浏览器打开", R.drawable.ic_baseline_code_24) { openInBrowser(entry.file) })
        }
        actions.add(NbSheet.Action("分享", R.drawable.ic_social_share) { BrowserFs.share(this, listOf(entry.file)) })
        actions.add(NbSheet.Action("重命名", R.drawable.ic_nobody_edit_24) { rename(entry.file) })
        actions.add(NbSheet.Action("复制", R.drawable.ic_nobody_copy) {
            clipPaths = listOf(entry.file.absolutePath)
            clipCut = false
            NbUi.toast(this, "已复制到剪贴板，进入目标文件夹后点更多里的「粘贴」")
        })
        actions.add(NbSheet.Action("移动", R.drawable.ic_baseline_import_contacts_24) {
            clipPaths = listOf(entry.file.absolutePath)
            clipCut = true
            NbUi.toast(this, "已剪切，进入目标文件夹后点更多里的「粘贴」")
        })
        if (entry.folder) {
            actions.add(NbSheet.Action("收藏此目录", R.drawable.ic_nobody_star_outline) {
                BrowserStore.addFsFavourite(entry.file.absolutePath)
                NbUi.toast(this, "已收藏")
            })
        }
        actions.add(NbSheet.Action("查看属性", R.drawable.ic_baseline_info_24) { showProperties(entry.file) })
        actions.add(NbSheet.Action("选择", R.drawable.nobody_ic_check) {
            selecting = true
            toggleSelect(entry)
        })
        actions.add(NbSheet.Action("删除", R.drawable.ic_nobody_delete, danger = true) { confirmDelete(listOf(entry.file)) })
        NbSheet.showMenu(this, entry.name, entry.file.parent.orEmpty(), actions)
    }

    private fun showMore() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("位置", R.drawable.ic_baseline_home_24) { goPositions() })
        val dir = current
        if (dir != null) {
            actions.add(NbSheet.Action("上一级", R.drawable.baseline_arrow_back_24) { onBack() })
            actions.add(NbSheet.Action("新建文件夹", R.drawable.ic_nobody_add_24) { newFolder(dir) })
            actions.add(NbSheet.Action("新建文本文件", R.drawable.ic_action_description) { newText(dir) })
        }
        if (clipPaths.isNotEmpty()) {
            actions.add(NbSheet.Action(if (clipCut) "粘贴（移动）" else "粘贴（复制）", R.drawable.ic_nobody_copy) {
                val target = current
                if (target != null) pasteInto(target)
            })
        }
        actions.add(NbSheet.Action(
            "排序：" + sortLabel(),
            R.drawable.ic_baseline_view_list_24,
        ) { showSort() })
        actions.add(NbSheet.Action(
            "显示隐藏文件",
            R.drawable.ic_baseline_manage_search_24,
            checked = showHidden,
            onToggle = { on ->
                showHidden = on
                BrowserStore.fsShowHidden = on
                refreshEntries(false)
            },
        ) {})
        actions.add(NbSheet.Action(
            "深度搜索",
            R.drawable.ic_baseline_manage_search_24,
            checked = deepSearch,
            onToggle = { on ->
                deepSearch = on
                if (on) NbUi.toast(this, "会在子目录里找，目录很大时慢一些")
                refreshEntries()
            },
        ) {})
        actions.add(NbSheet.Action("所有文件访问权限", R.drawable.ic_action_lock) { requestPermission() })
        actions.add(NbSheet.Action("收藏的目录", R.drawable.ic_nobody_star) { showFavourites() })
        if (dir != null) {
            actions.add(NbSheet.Action("选择多项", R.drawable.nobody_ic_check) { selecting = true; renderActions() })
            actions.add(NbSheet.Action("目录属性", R.drawable.ic_baseline_info_24) { showProperties(dir) })
        }
        NbSheet.showMenu(this, "文件管理", current?.absolutePath ?: "全部位置", actions)
    }

    private fun sortLabel(): String = when (sortMode) {
        SORT_SIZE -> "大小"
        SORT_TIME -> "时间"
        else -> "名称"
    }

    private fun showSort() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("按名称", R.drawable.ic_baseline_view_list_24, checked = sortMode == SORT_NAME) {
            sortMode = SORT_NAME
            applySort()
        })
        actions.add(NbSheet.Action("按大小", R.drawable.ic_baseline_view_list_24, checked = sortMode == SORT_SIZE) {
            sortMode = SORT_SIZE
            applySort()
        })
        actions.add(NbSheet.Action("按时间", R.drawable.ic_baseline_view_list_24, checked = sortMode == SORT_TIME) {
            sortMode = SORT_TIME
            applySort()
        })
        NbSheet.showMenu(this, "排序方式", "只影响显示顺序", actions)
    }

    private fun applySort() {
        BrowserStore.fsSort = sortMode
        val sorted = sortEntries(entries)
        entries = sorted
        adapter.submit(sorted, selected, selecting)
    }

    private fun newFolder(dir: File) {
        input("新建文件夹", "", "文件夹名") { name ->
            val clean = name.trim()
            if (clean.isEmpty()) {
                NbUi.toast(this, "名字不能为空")
                return@input
            }
            val target = File(dir, clean)
            val ok = runCatching { target.mkdirs() }.getOrDefault(false) || target.exists()
            if (ok) {
                NbUi.toast(this, "已创建")
                reload(true)
            } else {
                NbUi.toast(this, "创建失败，检查是否已授权")
            }
        }
    }

    private fun newText(dir: File) {
        input("新建文本文件", "note.txt", "文件名") { name ->
            val clean = name.trim()
            if (clean.isEmpty()) {
                NbUi.toast(this, "名字不能为空")
                return@input
            }
            val target = File(dir, clean)
            val ok = runCatching {
                target.parentFile?.mkdirs()
                target.writeText("")
                true
            }.getOrDefault(false)
            if (ok) {
                NbUi.toast(this, "已创建")
                reload(true)
            } else {
                NbUi.toast(this, "创建失败，检查是否已授权")
            }
        }
    }

    private fun rename(file: File) {
        input("重命名", file.name, "新名字") { name ->
            val clean = name.trim()
            if (clean.isEmpty() || clean == file.name) return@input
            val target = File(file.parentFile, clean)
            val ok = runCatching { file.renameTo(target) }.getOrDefault(false)
            if (ok) {
                NbUi.toast(this, "已重命名")
                reload(true)
            } else {
                NbUi.toast(this, "重命名失败，检查是否已授权")
            }
        }
    }

    private fun pasteInto(dir: File) {
        if (clipPaths.isEmpty()) return
        val cut = clipCut
        val paths = clipPaths
        NbTask.io {
            var done = 0
            var fail = 0
            for (path in paths) {
                val source = File(path)
                if (!source.exists()) {
                    fail++
                    continue
                }
                val result = if (cut) BrowserFs.moveInto(source, dir) else BrowserFs.copyInto(source, dir)
                if (result != null) done++ else fail++
            }
            NbUi.post {
                if (clipCut) {
                    clipPaths = emptyList()
                    clipCut = false
                }
                NbUi.toast(this, "完成 " + done + " 项" + if (fail > 0) "，失败 " + fail + " 项" else "")
                reload(true)
            }
        }
    }

    private fun copySelected() {
        val paths = selected.toList()
        if (paths.isEmpty()) return
        clipPaths = paths
        clipCut = false
        NbUi.toast(this, "已复制 " + paths.size + " 项，去目标文件夹粘贴")
        exitSelect()
    }

    private fun shareSelected() {
        val files = selected.map { File(it) }.filter { it.exists() }
        if (files.isEmpty()) return
        BrowserFs.share(this, files)
    }

    private fun deleteSelected() {
        val files = selected.map { File(it) }.filter { it.exists() }
        if (files.isEmpty()) return
        confirmDelete(files)
    }

    private fun confirmDelete(files: List<File>) {
        val names = files.joinToString("、") { it.name }
        MaterialAlertDialogBuilder(this)
            .setTitle("删除确认")
            .setMessage("将从设备删除：" + (if (names.length > 120) names.take(120) + "…" else names))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("删除") { _, _ ->
                NbTask.io {
                    var ok = 0
                    var fail = 0
                    for (file in files) {
                        if (BrowserFs.delete(file)) ok++ else fail++
                    }
                    NbUi.post {
                        NbUi.toast(this, "已删除 " + ok + " 项" + if (fail > 0) "，失败 " + fail + " 项" else "")
                        exitSelect()
                        reload(true)
                    }
                }
            }
            .show()
    }

    private fun showProperties(file: File) {
        NbTask.io {
            val dirSize = if (file.isDirectory) folderSize(file) else 0L
            val count = if (file.isDirectory) runCatching { file.listFiles()?.size ?: 0 }.getOrDefault(0) else 0
            val lines = ArrayList<String>()
            lines.add("路径：" + file.absolutePath)
            lines.add("类型：" + BrowserFs.kindLabel(BrowserFs.kindOf(file.name, file.isDirectory)))
            if (file.isDirectory) {
                lines.add("子项：" + count + " 个")
                lines.add("占用：" + BrowserFs.sizeText(dirSize))
            } else {
                lines.add("大小：" + BrowserFs.sizeText(runCatching { file.length() }.getOrDefault(0L)))
            }
            lines.add("修改时间：" + BrowserFs.timeText(runCatching { file.lastModified() }.getOrDefault(0L)))
            lines.add("可读：" + (if (file.canRead()) "是" else "否") + "　可写：" + (if (file.canWrite()) "是" else "否"))
            val copy = file.absolutePath
            NbUi.post {
                MaterialAlertDialogBuilder(this)
                    .setTitle(file.name)
                    .setMessage(lines.joinToString("\n"))
                    .setNegativeButton("关闭", null)
                    .setNeutralButton("复制路径") { _, _ -> BrowserClip.copy(this, copy, "路径") }
                    .show()
            }
        }
    }

    private fun folderSize(dir: File): Long {
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        var guard = 0
        while (stack.isNotEmpty() && guard < 20000) {
            guard++
            val current = stack.removeLast()
            val children = runCatching { current.listFiles() }.getOrNull() ?: continue
            for (file in children) {
                if (file.isDirectory) stack.addLast(file) else total += runCatching { file.length() }.getOrDefault(0L)
            }
        }
        return total
    }

    private fun showFavourites() {
        val list = BrowserStore.fsFavourites()
        if (list.isEmpty()) {
            NbUi.toast(this, "还没有收藏的目录，长按目录可以收藏")
            return
        }
        val actions = arrayListOf<NbSheet.Action>()
        for (path in list) {
            actions.add(NbSheet.Action(File(path).name.ifBlank { path }, R.drawable.ic_baseline_rule_folder_24, detail = path) {
                val dir = File(path)
                if (dir.exists()) {
                    current = dir
                    reload(true)
                } else {
                    NbUi.toast(this, "这个目录已不存在")
                }
            })
        }
        actions.add(NbSheet.Action("清空收藏", R.drawable.ic_nobody_delete, danger = true) {
            BrowserStore.clearFsFavourites()
            NbUi.toast(this, "已清空")
        })
        NbSheet.showMenu(this, "收藏的目录", list.size.toString() + " 个", actions)
    }

    private fun requestPermission() {
        if (io.nekohasekai.sagernet.nobody.core.NbPerm.storageGranted(this)) {
            NbUi.toast(this, "已经有权限了")
            return
        }
        val ok = io.nekohasekai.sagernet.nobody.core.NbPerm.requestStorage(this)
        if (!ok) NbUi.toast(this, "这台设备需要手动在系统设置里授权")
    }

    private fun input(title: String, value: String, hint: String, onDone: (String) -> Unit) {
        val field = EditText(this)
        field.setText(value)
        field.setHint(hint)
        field.setSingleLine(true)
        field.setPadding(dp(20), dp(14), dp(20), dp(14))
        val wrap = android.widget.FrameLayout(this)
        wrap.setPadding(dp(8), dp(8), dp(8), 0)
        wrap.addView(field, android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(wrap)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("确定") { _, _ -> onDone(field.text?.toString().orEmpty()) }
            .show()
    }

    private fun dp(value: Int): Int = NbB.dp(this, value)

    inner class FileAdapter(
        private val onClick: (BrowserFs.Entry) -> Unit,
        private val onLongClick: (BrowserFs.Entry) -> Unit,
        private val onMore: (BrowserFs.Entry) -> Unit,
    ) : RecyclerView.Adapter<FileAdapter.Holder>() {

        private var items: List<BrowserFs.Entry> = emptyList()
        private var chosen: Set<String> = emptySet()
        private var selecting = false

        fun submit(list: List<BrowserFs.Entry>, selected: Set<String>, selecting: Boolean) {
            items = list
            chosen = selected
            this.selecting = selecting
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
            holder.icon.setImageResource(BrowserFs.iconOf(entry.kind))
            val parts = ArrayList<String>()
            if (entry.kind == BrowserFs.Kind.FOLDER && current == null) {
                parts.add(BrowserFs.sizeText(runCatching { entry.file.usableSpace }.getOrDefault(0L)) + " 可用")
            } else {
                if (entry.folder) parts.add("文件夹") else parts.add(BrowserFs.kindLabel(entry.kind))
                if (!entry.folder) parts.add(BrowserFs.sizeText(entry.size))
                val whenText = if (current == null) "" else BrowserFs.timeText(entry.time)
                if (whenText.isNotBlank()) parts.add(whenText)
            }
            holder.meta.text = parts.joinToString(" · ")
            val picked = chosen.contains(entry.file.absolutePath)
            holder.check.visibility = if (selecting) View.VISIBLE else View.GONE
            holder.check.setImageResource(R.drawable.nobody_ic_check)
            holder.check.background = if (picked) {
                androidx.core.content.ContextCompat.getDrawable(holder.itemView.context, R.drawable.nobody_circle_bg_on)
            } else {
                androidx.core.content.ContextCompat.getDrawable(holder.itemView.context, R.drawable.nobody_circle_bg_off)
            }
            holder.itemView.setOnClickListener { onClick(entry) }
            holder.itemView.setOnLongClickListener {
                onLongClick(entry)
                true
            }
            holder.more.setOnClickListener { onMore(entry) }
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.file_icon)
            val name: TextView = view.findViewById(R.id.file_name)
            val meta: TextView = view.findViewById(R.id.file_meta)
            val check: ImageView = view.findViewById(R.id.file_check)
            val more: View = view.findViewById(R.id.file_more)
        }
    }

    companion object {
        const val EXTRA_PATH = "nobody_fs_path"

        fun usageText(ms: Long): String = when {
            ms < 60_000L -> (ms / 1000L).toString() + " 秒"
            ms < 3_600_000L -> (ms / 60_000L).toString() + " 分钟"
            else -> (ms / 3_600_000L).toString() + " 小时 " + ((ms % 3_600_000L) / 60_000L) + " 分"
        }

        const val SORT_NAME = 0
        const val SORT_SIZE = 1
        const val SORT_TIME = 2
    }
}