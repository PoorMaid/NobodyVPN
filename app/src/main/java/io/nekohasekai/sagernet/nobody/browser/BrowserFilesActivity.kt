package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserFilesBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbLinux
import io.nekohasekai.sagernet.nobody.core.NbPerm
import io.nekohasekai.sagernet.nobody.core.NbPriv
import io.nekohasekai.sagernet.nobody.core.NbShell
import io.nekohasekai.sagernet.nobody.core.NbShareIn
import io.nekohasekai.sagernet.nobody.core.NbArchive
import io.nekohasekai.sagernet.nobody.core.NbHash
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File

class BrowserFilesActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserFilesBinding
    private lateinit var adapter: FileAdapter

    private var current: File? = null
    private var focusName = ""
    private var selecting = false
    private var showHidden = false
    private var deepSearch = false
    private var sortMode = SORT_NAME
    private var query = ""
    private var entries: List<BrowserFs.Entry> = emptyList()
    private val selected = LinkedHashSet<String>()
    private var autoAsked = false
    private var childSizes: Map<String, Long> = emptyMap()
    private var dirTotal = 0L
    private var statsToken = 0
    private var statsPath = ""
    private var statsJob: kotlinx.coroutines.Job? = null
    private var search: io.nekohasekai.sagernet.nobody.core.NbTextGuard? = null

    private val pickTree = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode != RESULT_OK || uri == null) return@registerForActivityResult
        if (BrowserSaf.add(this, uri)) {
            NbUi.toast(this, "目录授权成功，已加入可用位置")
            goPositions()
        } else {
            NbUi.toast(this, "授权未生效，请重新选择该目录")
        }
    }

    private var dualPane: BrowserDualPane? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserFilesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        binding.btnFsBack.setOnClickListener { exitManager() }
        binding.btnFsUp.setOnClickListener { goUp() }
        binding.btnFsStar.setOnClickListener { toggleFavouriteHere() }
        binding.btnFsEye.setOnClickListener { toggleHidden() }
        binding.btnFsSearch.setOnClickListener { toggleSearch() }
        binding.btnFsRefresh.setOnClickListener { reload(true) }
        binding.btnFsMore.setOnClickListener { showMore() }
        binding.fsPermAction.setOnClickListener { requestPermission() }
        binding.fsPath.setOnClickListener { showCrumbs() }
        binding.fsSelCount.setOnClickListener { showBatchPanel() }
        binding.fsSelCancel.setOnClickListener { exitSelect() }
        binding.fsSelCopy.setOnClickListener { copySelected(false) }
        binding.fsSelShare.setOnClickListener { shareSelected() }
        binding.fsSelDelete.setOnClickListener { deleteSelected() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val pane = dualPane
                if (pane != null && pane.isVisible()) {
                    pane.hide()
                    BrowserStore.fsDual = false
                    NbUi.toast(this@BrowserFilesActivity, "已退出双栏")
                    return
                }
                if (selecting) exitSelect() else goUp()
            }
        })
        if (BrowserStore.fsDual) {
            binding.root.post { openDualInline(if (BrowserStore.fsDualAxis == 1) 1 else 0) }
        }
        search = io.nekohasekai.sagernet.nobody.core.NbTextGuard.attach(binding.fsSearch) { next ->
            query = next
            refreshEntries()
        }
        adapter = FileAdapter(
            onClick = { entry -> onEntry(entry) },
            onLongClick = { entry -> showEntryMenu(entry) },
            onMore = { entry -> showEntryMenu(entry) },
        )
        binding.fsList.layoutManager = LinearLayoutManager(this)
        binding.fsList.adapter = adapter
        binding.fsRefresh.setOnRefreshListener {
            if (current == null) {
                stopRefresh()
                goPositions()
            } else {
                refreshEntries(false)
            }
        }
        sortMode = BrowserStore.fsSort
        showHidden = BrowserStore.fsShowHidden
        binding.btnFsEye.setImageResource(
            if (showHidden) R.drawable.ic_baseline_visibility_24 else R.drawable.ic_baseline_visibility_off_24,
        )
        val entry = intent?.getStringExtra(EXTRA_PATH).orEmpty()
        val shared = NbShareIn.urisOf(intent)
        if (entry.isNotBlank()) {
            openPath(entry)
        } else if (shared.isNotEmpty()) {
            receiveShare(shared)
        } else {
            goPositions()
        }
        if (!NbPerm.storageGranted(this) && !autoAsked) {
            autoAsked = true
            binding.fsPermBar.postDelayed({
                if (!isFinishing && !isDestroyed) NbPerm.requestStorage(this)
            }, 350)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val shared = NbShareIn.urisOf(intent)
        val entry = intent.getStringExtra(EXTRA_PATH).orEmpty()
        if (entry.isNotBlank()) {
            openPath(entry)
        } else if (shared.isNotEmpty()) {
            receiveShare(shared)
        }
    }

    private fun receiveShare(uris: List<Uri>) {
        binding.fsMeta.text = "正在接收分享的内容…"
        NbTask.io {
            val result = NbShareIn.receive(this@BrowserFilesActivity, uris)
            NbUi.postAlive(this@BrowserFilesActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                val dir = result.dir
                if (dir == null) {
                    NbUi.toast(this@BrowserFilesActivity, result.note)
                    goPositions()
                    return@postAlive
                }
                focusName = result.focus
                current = dir
                reload(true)
                if (result.note.isNotBlank()) NbUi.toast(this@BrowserFilesActivity, result.note)
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == NbPerm.REQ_STORAGE) {
            binding.fsPermBar.visibility = if (NbPerm.storageGranted(this)) View.GONE else View.VISIBLE
            goPositions()
        }
    }

    override fun onResume() {
        super.onResume()
        binding.fsPermBar.visibility = if (NbPerm.storageGranted(this)) View.GONE else View.VISIBLE
        reload(false)
    }

    private fun openPath(path: String) {
        val clean = path.removePrefix("file://")
        val file = File(clean)
        if (file.isDirectory) {
            current = file
            focusName = ""
            reload(true)
            return
        }
        val parent = file.parentFile
        if (parent == null) {
            goPositions()
            return
        }
        current = parent
        query = ""
        setQueryText("")
        binding.fsSearch.visibility = View.GONE
        focusName = file.name
        reload(true)
        if (!file.exists()) NbUi.toast(this, "目标文件已不存在")
    }

    private fun exitManager() {
        if (selecting) exitSelect() else finish()
    }

    private fun goUp() {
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
            setQueryText("")
            reload(true)
        }
    }

    private fun toggleSearch() {
        val bar = binding.fsSearch
        if (bar.visibility == View.VISIBLE) {
            bar.visibility = View.GONE
            setQueryText("")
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

    private fun toggleHidden() {
        showHidden = !showHidden
        BrowserStore.fsShowHidden = showHidden
        binding.btnFsEye.setImageResource(
            if (showHidden) R.drawable.ic_baseline_visibility_24 else R.drawable.ic_baseline_visibility_off_24,
        )
        NbUi.toast(this, if (showHidden) "已显示隐藏文件" else "已隐藏以点开头的文件")
        reload(false)
    }

    private fun toggleFavouriteHere() {
        val dir = current
        if (dir == null) {
            NbUi.toast(this, "请先进入一个目录再收藏")
            return
        }
        val path = dir.absolutePath
        if (BrowserStore.fsFavourites().contains(path)) {
            BrowserStore.removeFsFavourite(path)
            NbUi.toast(this, "已取消收藏")
        } else {
            BrowserStore.addFsFavourite(path)
            NbUi.toast(this, "已收藏此目录")
        }
        refreshStar()
    }

    private fun refreshStar() {
        val saved = current?.let { BrowserStore.fsFavourites().contains(it.absolutePath) } ?: false
        binding.btnFsStar.setImageResource(if (saved) R.drawable.ic_nobody_star else R.drawable.ic_nobody_star_outline)
    }

    private fun setQueryText(text: String) {
        query = text
        val guard = search
        if (guard != null) {
            guard.set(text)
        } else if (binding.fsSearch.text?.toString() != text) {
            runCatching { binding.fsSearch.setText(text) }
        }
    }

    private fun goPositions() {
        current = null
        selecting = false
        selected.clear()
        setQueryText("")
        binding.fsSearch.visibility = View.GONE
        binding.fsTitle.text = "文件管理"
        binding.fsPath.text = "全部位置"
        binding.fsMeta.text = if (NbPerm.storageGranted(this)) {
            "共享存储可读写"
        } else {
            "共享存储只读，修改前需要授予文件访问权限"
        }
        binding.fsPermBar.visibility = if (NbPerm.storageGranted(this)) View.GONE else View.VISIBLE
        refreshStar()
        val rows = ArrayList<BrowserFs.Entry>()

        val favourites = BrowserStore.fsFavourites()
        if (favourites.isNotEmpty()) {
            rows.add(sectionOf("收藏的目录"))
            for (path in favourites) {
                val item = favouriteEntry(path)
                if (item != null) rows.add(item)
            }
        }

        val history = BrowserStore.fsHistory()
        if (history.isNotEmpty()) {
            rows.add(sectionOf("最近访问"))
            for (path in history) {
                val dir = File(path)
                if (!dir.isDirectory) continue
                rows.add(
                    BrowserFs.Entry(
                        file = dir,
                        name = dir.name.ifBlank { path },
                        folder = true,
                        size = 0L,
                        time = runCatching { dir.lastModified() }.getOrDefault(0L),
                        kind = BrowserFs.Kind.FOLDER,
                    ),
                )
            }
        }

        val trees = BrowserSaf.trees(this)
        rows.add(sectionOf("已授权目录"))
        if (trees.isEmpty()) {
            rows.add(infoOf("尚未添加授权目录", "存储卡等目录若被系统限制为只读，可在此添加授权后读写"))
        } else {
            for ((uri, name) in trees) {
                rows.add(
                    BrowserFs.Entry(
                        file = File("/"),
                        name = name.ifBlank { "已授权目录" },
                        folder = true,
                        size = 0L,
                        time = 0L,
                        kind = BrowserFs.Kind.FOLDER,
                        docUri = SAF_DIR + uri,
                    ),
                )
            }
        }
        rows.add(
            BrowserFs.Entry(
                file = File("/"),
                name = "添加目录授权",
                folder = true,
                size = 0L,
                time = 0L,
                kind = BrowserFs.Kind.FOLDER,
                docUri = ADD_TREE,
            ),
        )

        rows.add(sectionOf("远程存储"))
        val remotes = io.nekohasekai.sagernet.nobody.core.NbRemote.configs(this)
        if (remotes.isEmpty()) {
            rows.add(infoOf("尚未添加远程存储", "支持 FTP、SFTP、WebDAV、SMB，添加后可在此浏览并与本机互传"))
        } else {
            for (config in remotes) {
                rows.add(
                    BrowserFs.Entry(
                        file = File("/"),
                        name = config.label + "（" + config.kindLabel() + "）",
                        folder = true,
                        size = 0L,
                        time = 0L,
                        kind = BrowserFs.Kind.FOLDER,
                        docUri = REMOTE_DIR + config.id,
                    ),
                )
            }
        }
        rows.add(
            BrowserFs.Entry(
                file = File("/"),
                name = "添加或管理远程存储",
                folder = true,
                size = 0L,
                time = 0L,
                kind = BrowserFs.Kind.FOLDER,
                docUri = REMOTE_ADD,
            ),
        )

        rows.add(sectionOf("功能"))
        rows.add(
            BrowserFs.Entry(
                file = File("/"),
                name = "双链文件 · 左右",
                folder = true,
                size = 0L,
                time = 0L,
                kind = BrowserFs.Kind.FOLDER,
                docUri = DUAL_LEFT,
            ),
        )
        rows.add(
            BrowserFs.Entry(
                file = File("/"),
                name = "双链文件 · 上下",
                folder = true,
                size = 0L,
                time = 0L,
                kind = BrowserFs.Kind.FOLDER,
                docUri = DUAL_UP,
            ),
        )
        rows.add(
            BrowserFs.Entry(
                file = File("/"),
                name = "全机搜索",
                folder = true,
                size = 0L,
                time = 0L,
                kind = BrowserFs.Kind.FOLDER,
                docUri = SEARCH_ALL,
            ),
        )

        rows.add(sectionOf("本机位置"))
        for ((label, dir) in BrowserFs.roots(this)) {
            rows.add(
                BrowserFs.Entry(
                    file = dir,
                    name = label,
                    folder = true,
                    size = runCatching { dir.usableSpace }.getOrDefault(0L),
                    time = 0L,
                    kind = BrowserFs.Kind.FOLDER,
                ),
            )
        }
        entries = rows
        adapter.submit(rows, emptySet(), false, emptyMap(), 0L, focusName)
        binding.fsEmpty.visibility = View.GONE
        renderActions()
    }

    private fun sectionOf(title: String): BrowserFs.Entry = BrowserFs.Entry(
        file = File("/"),
        name = title,
        folder = false,
        size = 0L,
        time = 0L,
        kind = BrowserFs.Kind.OTHER,
        section = true,
    )

    private fun infoOf(title: String, detail: String): BrowserFs.Entry = BrowserFs.Entry(
        file = File("/"),
        name = title,
        folder = false,
        size = 0L,
        time = 0L,
        kind = BrowserFs.Kind.OTHER,
        docUri = INFO + detail,
    )

    private fun favouriteEntry(path: String): BrowserFs.Entry? {
        if (path.startsWith("saf:")) {
            val body = path.removePrefix("saf:")
            val uri = body.substringBefore("#")
            val doc = body.substringAfter("#", "")
            if (uri.isBlank()) return null
            return BrowserFs.Entry(
                file = File("/"),
                name = BrowserSaf.nameOf(this, uri),
                folder = true,
                size = 0L,
                time = 0L,
                kind = BrowserFs.Kind.FOLDER,
                docUri = SAF_FAVOURITE + uri + "#" + doc,
            )
        }
        val dir = File(path)
        if (!dir.isDirectory) return null
        return BrowserFs.Entry(
            file = dir,
            name = dir.name.ifBlank { path },
            folder = true,
            size = 0L,
            time = runCatching { dir.lastModified() }.getOrDefault(0L),
            kind = BrowserFs.Kind.FOLDER,
        )
    }

    private fun reload(scrollTop: Boolean) {
        val dir = current
        if (dir == null) {
            goPositions()
            return
        }
        if (!dir.isDirectory) {
            current = BrowserFs.parentOf(dir)
            reload(true)
            return
        }
        binding.fsTitle.text = dir.name.ifBlank { "文件管理" }
        binding.fsPath.text = dir.absolutePath
        val deep = if (deepSearch && query.isNotBlank()) " · 深度搜索" else ""
        binding.fsMeta.text = BrowserFs.sizeText(runCatching { dir.usableSpace }.getOrDefault(0L)) + " 可用" + deep
        refreshStar()
        BrowserStore.addFsHistory(dir.absolutePath)
        refreshEntries(scrollTop)
    }

    private fun stopRefresh() {
        if (binding.fsRefresh.isRefreshing) binding.fsRefresh.isRefreshing = false
    }

    private fun refreshEntries(scrollTop: Boolean = true) {
        val dir = current
        if (dir == null) {
            goPositions()
            return
        }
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
            val fsError = BrowserFs.takeError()
            NbUi.post {
                stopRefresh()
                if (isFinishing) return@post
                if (sorted.isEmpty() && fsError.isNotBlank()) NbUi.toast(this, fsError)
                val now = current
                if (now == null || now.absolutePath != dir.absolutePath) return@post
                if (dir.absolutePath != statsPath) {
                    childSizes = emptyMap()
                    dirTotal = 0L
                }
                entries = sorted
                adapter.submit(sorted, selected, selecting, childSizes, dirTotal, focusName)
                val focusIndex = if (focusName.isBlank()) -1 else sorted.indexOfFirst { !it.section && it.name == focusName }
                if (focusIndex >= 0) {
                    binding.fsList.post {
                        (binding.fsList.layoutManager as? LinearLayoutManager)
                            ?.scrollToPositionWithOffset(minOf(focusIndex + 1, sorted.size - 1), 0)
                    }
                }
                binding.fsEmpty.visibility = if (sorted.isEmpty()) View.VISIBLE else View.GONE
                binding.fsEmpty.text = if (keyword.isNotBlank()) "没有匹配项目" else "此目录为空"
                if (scrollTop) binding.fsList.scrollToPosition(0)
                renderActions()
                startStats(dir)
            }
        }
    }

    private fun startStats(dir: File) {
        if (query.isNotBlank() || deepSearch) {
            childSizes = emptyMap()
            dirTotal = 0L
            return
        }
        statsToken++
        val token = statsToken
        statsJob?.cancel()
        statsJob = NbTask.io {
            val sizes = io.nekohasekai.sagernet.nobody.core.NbStorage.childrenSizes(dir) { child ->
                !showHidden && child.name.startsWith(".")
            }
            val total = io.nekohasekai.sagernet.nobody.core.NbStorage.total(sizes)
            NbUi.postAlive(this@BrowserFilesActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (token != statsToken) return@postAlive
                childSizes = sizes
                dirTotal = total
                statsPath = dir.absolutePath
                adapter.submit(entries, selected, selecting, childSizes, dirTotal, focusName)
                if (total > 0L) {
                    binding.fsMeta.text = BrowserFs.sizeText(total) + " · " +
                        BrowserFs.sizeText(io.nekohasekai.sagernet.nobody.core.NbStorage.free(dir)) + " 可用"
                }
            }
        }
    }

    private fun sortEntries(list: List<BrowserFs.Entry>): List<BrowserFs.Entry> = when (sortMode) {
        SORT_SIZE -> list.sortedWith(compareByDescending<BrowserFs.Entry> { it.folder }.thenByDescending { it.size })
        SORT_TIME -> list.sortedWith(compareByDescending<BrowserFs.Entry> { it.folder }.thenByDescending { it.time })
        else -> list.sortedWith(compareByDescending<BrowserFs.Entry> { it.folder }.thenBy { it.name.lowercase() })
    }

    private fun onEntry(entry: BrowserFs.Entry) {
        if (entry.section) return
        if (selecting) {
            toggleSelect(entry)
            return
        }
        val doc = entry.docUri
        if (doc != null) {
            if (doc == ADD_TREE) {
                pickDirectory()
                return
            }
            if (doc.startsWith(INFO)) {
                NbUi.toast(this, doc.removePrefix(INFO))
                return
            }
            if (doc.startsWith(SAF_DIR) || doc.startsWith(SAF_FAVOURITE)) {
                openAuthorised(doc)
                return
            }
            if (doc.startsWith(REMOTE_DIR)) {
                startActivity(
                    Intent(this, BrowserRemoteActivity::class.java)
                        .putExtra(BrowserRemoteActivity.EXTRA_ID, doc.removePrefix(REMOTE_DIR)),
                )
                return
            }
            if (doc == REMOTE_ADD) {
                startActivity(Intent(this, BrowserRemoteActivity::class.java))
                return
            }
            if (doc == DUAL_LEFT || doc == DUAL_UP) {
                openDualInline(if (doc == DUAL_UP) 1 else 0)
                return
            }
            if (doc == SEARCH_ALL) {
                startActivity(
                    Intent(this, BrowserSearchActivity::class.java)
                        .putExtra(BrowserSearchActivity.EXTRA_ROOT, current?.absolutePath.orEmpty()),
                )
                return
            }
        }
        if (current == null) {
            if (!entry.folder) return
            current = entry.file
            reload(true)
            return
        }
        if (entry.folder) {
            current = entry.file
            setQueryText("")
            reload(true)
            return
        }
        openFile(entry)
    }

    private fun openAuthorised(doc: String) {
        val body = doc.removePrefix(SAF_FAVOURITE).removePrefix(SAF_DIR)
        val uri = body.substringBefore("#")
        val target = body.substringAfter("#", "")
        if (uri.isBlank()) {
            NbUi.toast(this, "授权信息不完整，请重新添加该目录")
            return
        }
        startActivity(
            Intent(this, BrowserSafActivity::class.java)
                .putExtra(BrowserSafActivity.EXTRA_TREE, uri)
                .putExtra(BrowserSafActivity.EXTRA_DOC, target),
        )
    }

    private fun toggleSelect(entry: BrowserFs.Entry) {
        val key = entry.key
        if (selected.contains(key)) selected.remove(key) else selected.add(key)
        if (selected.isEmpty()) selecting = false
        adapter.submit(entries, selected, selecting)
        renderActions()
    }

    private fun selectedFiles(): List<File> =
        selected.mapNotNull { key -> entries.firstOrNull { it.key == key }?.file }

    private fun visibleKeys(): List<String> = entries.filter { !it.section }.map { it.key }

    private fun selectAllVisible() {
        selected.clear()
        selected.addAll(visibleKeys())
        selecting = selected.isNotEmpty()
        adapter.submit(entries, selected, selecting)
        renderActions()
    }

    private fun invertVisible() {
        val next = LinkedHashSet<String>()
        for (key in visibleKeys()) if (!selected.contains(key)) next.add(key)
        selected.clear()
        selected.addAll(next)
        selecting = selected.isNotEmpty()
        adapter.submit(entries, selected, selecting)
        renderActions()
    }

    private fun showBatchPanel() {
        val files = selectedFiles()
        if (files.isEmpty()) {
            NbUi.toast(this, "先选择文件，长按任意一项即可进入多选")
            return
        }
        val totalSize = files.sumOf { if (it.isDirectory) BrowserFs.folderSize(it) else it.length() }
        val folderCount = files.count { it.isDirectory }
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("全选本目录", R.drawable.nobody_ic_check, section = "选择") { selectAllVisible() })
        actions.add(NbSheet.Action("反选", R.drawable.ic_baseline_swap_horiz_24, section = "选择") { invertVisible() })
        actions.add(NbSheet.Action("发送到远程存储", R.drawable.ic_file_cloud_queue, section = "搬运", detail = "上传到远程服务器当前目录") {
            val remotes = io.nekohasekai.sagernet.nobody.core.NbRemote.configs(this)
            if (remotes.isEmpty()) {
                NbUi.toast(this, "尚未添加远程存储，请先在全部位置里添加")
            } else {
                val paths = ArrayList(files.map { it.absolutePath })
                startActivity(
                    Intent(this, BrowserRemoteActivity::class.java)
                        .putStringArrayListExtra(BrowserRemoteActivity.EXTRA_UPLOAD, paths),
                )
                exitSelect()
            }
        })
        actions.add(NbSheet.Action("剪切", R.drawable.ic_nobody_copy, section = "搬运", detail = "进入目标目录后粘贴即可移动") {
            putClip(files, true)
            exitSelect()
        })
        actions.add(NbSheet.Action("批量重命名", R.drawable.ic_nobody_edit_24, section = "整理", detail = "按前缀加序号统一改名") {
            batchRename(files)
        })
        actions.add(NbSheet.Action("打包压缩…", R.drawable.ic_baseline_save_24, section = "整理", detail = "ZIP / 7Z / TAR 系列，可选等级与密码") {
            openArchive(files)
            exitSelect()
        })
        actions.add(NbSheet.Action("回收站", R.drawable.ic_action_delete, section = "数据", detail = if (BrowserStore.trashEnabled) "已开启 · 删除先入回收站" else "已关闭 · 删除直接清除") {
            startActivity(android.content.Intent(this, BrowserTrashActivity::class.java))
        })
        actions.add(NbSheet.Action("属性合计", R.drawable.ic_baseline_info_24, section = "信息", detail = "查看总大小与数量") {
            val biggest = files.maxByOrNull { if (it.isDirectory) BrowserFs.folderSize(it) else it.length() }
            NbSheet.showDetail(
                this,
                "属性合计",
                "已选 " + files.size + " 项 · 目录 " + folderCount + " 个 · 文件 " + (files.size - folderCount) + " 个",
                listOf(
                    "总占用：" + BrowserFs.sizeText(totalSize),
                    "所在目录：" + (current?.absolutePath ?: ""),
                    "最大的项：" + (biggest?.name ?: "无"),
                ),
            )
        })
        actions.add(NbSheet.Action("复制完整路径", R.drawable.ic_nobody_copy, section = "信息") {
            BrowserClip.copy(this, files.joinToString("\n") { it.absolutePath }, "路径列表")
        })
        actions.add(NbSheet.Action("取消选择", R.drawable.ic_navigation_close, section = "选择") { exitSelect() })
        NbSheet.showMenu(
            this,
            "批量操作",
            "已选 " + files.size + " 项 · 合计 " + BrowserFs.sizeText(totalSize),
            actions,
        )
    }

    private fun batchRename(files: List<File>) {
        if (files.isEmpty()) return
        NbSheet.showInput(this, "批量重命名", "按前缀加序号，扩展名保持不变", "", "前缀") { raw ->
            val prefix = raw.trim()
            if (prefix.isEmpty()) return@showInput
            NbTask.io {
                var ok = 0
                var failed = 0
                var index = 1
                val ordered = files.sortedBy { it.name.lowercase() }
                for (file in ordered) {
                    val parent = file.parentFile
                    if (parent == null) {
                        failed++
                        continue
                    }
                    val extension = if (file.isDirectory) "" else "." + file.name.substringAfterLast('.', "")
                    val base = prefix + "_" + index
                    val name = BrowserFs.uniqueName(parent, if (extension == "." || extension.isEmpty()) base else base + extension)
                    val target = File(parent, name)
                    val done = runCatching { file.renameTo(target) }.getOrDefault(false)
                    if (done) {
                        ok++
                        index++
                    } else {
                        failed++
                    }
                }
                NbUi.postAlive(this@BrowserFilesActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    exitSelect()
                    reload(true)
                    val tail = if (failed > 0) "，失败 " + failed + " 项" else ""
                    NbUi.toast(this@BrowserFilesActivity, "已重命名 " + ok + " 项" + tail)
                }
            }
        }
    }

    private fun openArchive(files: List<File>) {
        if (files.isEmpty()) return
        val paths = ArrayList<String>(files.size)
        for (file in files) paths.add(file.absolutePath)
        startActivity(
            Intent(this, BrowserArchiveActivity::class.java)
                .putStringArrayListExtra(BrowserArchiveActivity.EXTRA_SOURCES, paths),
        )
    }

    private fun openExtract(file: File) {
        startActivity(
            Intent(this, BrowserArchiveActivity::class.java)
                .putExtra(BrowserArchiveActivity.EXTRA_ARCHIVE, file.absolutePath),
        )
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
        val file = entry.file
        when (entry.kind) {
            BrowserFs.Kind.HTML -> openInBrowser(file)
            BrowserFs.Kind.TEXT -> openEditor(file)
            BrowserFs.Kind.IMAGE -> openImage(entry)
            BrowserFs.Kind.VIDEO -> showVideoMenu(entry)
            BrowserFs.Kind.AUDIO -> showAudioMenu(entry)
            BrowserFs.Kind.APK -> confirmInstall(entry)
            BrowserFs.Kind.ARCHIVE -> {
                NbSheet.showMenu(
                    this,
                    file.name,
                    BrowserFs.sizeText(file.length()) + " · " + (NbArchive.formatOf(file.name)?.label ?: "压缩包"),
                    arrayListOf(
                        NbSheet.Action("解压到当前目录", R.drawable.ic_baseline_folder_24, emphasized = true) { openExtract(file) },
                        NbSheet.Action("解压到指定目录…", R.drawable.ic_baseline_folder_24) { openArchive(listOf(file)) },
                        NbSheet.Action("用其它应用打开", R.drawable.ic_nobody_open_in_new_24) {
                            if (!BrowserOpener.openDefault(this, file)) BrowserOpener.chooseOpener(this, file)
                        },
                        NbSheet.Action("属性", R.drawable.ic_baseline_info_24) { showProperties(file) },
                    ),
                )
            }
            else -> {
                if (!BrowserOpener.openDefault(this, file)) BrowserOpener.chooseOpener(this, file)
            }
        }
    }

    private fun openImage(entry: BrowserFs.Entry) {
        val siblings = entries
            .filter { !it.folder && it.kind == BrowserFs.Kind.IMAGE }
            .map { it.file.absolutePath }
        startActivity(
            Intent(this, BrowserImageViewerActivity::class.java)
                .putExtra(BrowserImageViewerActivity.EXTRA_PATH, entry.file.absolutePath)
                .putExtra(BrowserImageViewerActivity.EXTRA_LIST, siblings.joinToString(LINE)),
        )
    }

    private fun openEditor(file: File) {
        startActivity(
            Intent(this, BrowserEditorActivity::class.java)
                .putExtra(BrowserEditorActivity.EXTRA_PATH, file.absolutePath)
                .putExtra(BrowserEditorActivity.EXTRA_TITLE, file.name),
        )
    }

    private fun openInBrowser(file: File) {
        startActivity(
            Intent(this, BrowserActivity::class.java)
                .putExtra(BrowserActivity.EXTRA_URL, BrowserFs.fileUriOf(file)),
        )
    }

    private fun showVideoMenu(entry: BrowserFs.Entry) {
        val file = entry.file
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("播放", R.drawable.ic_nobody_file_video, emphasized = true) {
            BrowserOpener.chooseOpener(this, file, "选择播放器")
        })
        actions.add(NbSheet.Action("分享给视频播放器", R.drawable.ic_social_share) {
            BrowserOpener.playVideo(this, file)
        })
        actions.add(NbSheet.Action("在浏览器中播放", R.drawable.ic_baseline_code_24) { openInBrowser(file) })
        actions.add(NbSheet.Action("设为默认打开方式", R.drawable.ic_nobody_star) {
            pickDefault(file, "设为默认播放器")
        })
        actions.add(NbSheet.Action("清除默认打开方式", R.drawable.ic_nobody_delete) {
            BrowserOpener.clearDefault(this, file)
        })
        actions.add(NbSheet.Action("属性", R.drawable.ic_baseline_info_24) { showProperties(file) })
        NbSheet.showMenu(this, entry.name, "视频 · " + BrowserFs.sizeText(entry.size), actions)
    }

    private fun showAudioMenu(entry: BrowserFs.Entry) {
        val file = entry.file
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("播放", R.drawable.ic_nobody_file_audio, emphasized = true) {
            BrowserOpener.chooseOpener(this, file, "选择播放器")
        })
        actions.add(NbSheet.Action("分享", R.drawable.ic_social_share) {
            BrowserOpener.shareTo(this, file, "audio/*")
        })
        actions.add(NbSheet.Action("在浏览器中播放", R.drawable.ic_baseline_code_24) { openInBrowser(file) })
        actions.add(NbSheet.Action("属性", R.drawable.ic_baseline_info_24) { showProperties(file) })
        NbSheet.showMenu(this, entry.name, "音频 · " + BrowserFs.sizeText(entry.size), actions)
    }

    private fun pickDefault(file: File, title: String) {
        val targets = BrowserOpener.candidates(this, file)
        if (targets.isEmpty()) {
            NbUi.toast(this, "未找到可打开该类型文件的应用")
            return
        }
        val picker = arrayListOf<NbSheet.Action>()
        for (target in targets) {
            picker.add(
                NbSheet.Action(target.label, R.drawable.ic_nobody_star, detail = target.packageName) {
                    BrowserOpener.setDefault(this, file, target)
                },
            )
        }
        NbSheet.showMenu(this, title, BrowserFs.extensionOf(file) + " 类型文件", picker)
    }

    private fun confirmInstall(entry: BrowserFs.Entry) {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("安装", R.drawable.ic_nobody_file_apk, emphasized = true) {
            if (!BrowserFs.openWith(this, entry.file)) NbUi.toast(this, "系统安装组件没有响应")
        })
        actions.add(NbSheet.Action("分享安装包", R.drawable.ic_social_share) {
            BrowserFs.share(this, listOf(entry.file))
        })
        actions.add(NbSheet.Action("属性", R.drawable.ic_baseline_info_24) { showProperties(entry.file) })
        NbSheet.showMenu(this, entry.name, "安装包 · " + BrowserFs.sizeText(entry.size), actions)
    }

    private fun showEntryMenu(entry: BrowserFs.Entry) {
        if (entry.section) return
        if (entry.docUri == ADD_TREE) {
            pickDirectory()
            return
        }
        val file = entry.file
        val actions = arrayListOf<NbSheet.Action>()
        if (entry.folder) {
            actions.add(NbSheet.Action("进入", R.drawable.ic_baseline_folder_24) {
                current = file
                reload(true)
            })
        } else {
            actions.add(NbSheet.Action("打开", R.drawable.ic_nobody_open_in_new_24) { openFile(entry) })
            if (entry.kind == BrowserFs.Kind.TEXT) {
                actions.add(NbSheet.Action("编辑文本", R.drawable.ic_nobody_edit_24) { openEditor(file) })
            }
            if (BrowserFs.scriptExt.contains(BrowserFs.extensionOf(file))) {
                actions.add(
                    NbSheet.Action("执行脚本", R.drawable.ic_action_description, emphasized = true) {
                        runScript(file, false)
                    },
                )
                if (io.nekohasekai.sagernet.nobody.core.NbPriv.escalated(this)) {
                    actions.add(
                        NbSheet.Action("以提权身份执行脚本", R.drawable.ic_baseline_bug_report_24) {
                            runScript(file, true)
                        },
                    )
                }
            }
            actions.add(NbSheet.Action("打开方式", R.drawable.ic_nobody_open_in_new_24) {
                BrowserOpener.chooseOpener(this, file)
            })
            actions.add(NbSheet.Action("设为默认打开方式", R.drawable.ic_nobody_star) {
                pickDefault(file, "设为默认打开方式")
            })
            actions.add(NbSheet.Action("清除默认打开方式", R.drawable.ic_nobody_delete) {
                BrowserOpener.clearDefault(this, file)
            })
            if (entry.kind == BrowserFs.Kind.HTML || entry.kind == BrowserFs.Kind.TEXT) {
                actions.add(NbSheet.Action("在浏览器打开", R.drawable.ic_baseline_code_24) { openInBrowser(file) })
            }
            actions.add(NbSheet.Action("分享", R.drawable.ic_social_share) { BrowserFs.share(this, listOf(file)) })
        }
        if (NbArchive.isArchive(file)) {
            actions.add(
                NbSheet.Action(
                    "解压到当前目录",
                    R.drawable.ic_baseline_folder_24,
                    section = "压缩",
                    emphasized = true,
                    detail = NbArchive.formatOf(file.name)?.label.orEmpty(),
                ) { openExtract(file) },
            )
            actions.add(NbSheet.Action("解压到指定目录…", R.drawable.ic_baseline_folder_24, section = "压缩") { openArchive(listOf(file)) })
        }
        actions.add(
            NbSheet.Action("打包压缩…", R.drawable.ic_baseline_save_24, section = "压缩", detail = "含子目录整树，可选格式与密码") {
                openArchive(listOf(file))
            },
        )
        actions.add(NbSheet.Action("重命名", R.drawable.ic_nobody_edit_24) { rename(file) })
        actions.add(NbSheet.Action("复制", R.drawable.ic_nobody_copy) { putClip(listOf(file), false) })
        actions.add(NbSheet.Action("移动", R.drawable.ic_baseline_import_contacts_24) { putClip(listOf(file), true) })
        if (entry.folder) {
            actions.add(NbSheet.Action("收藏此目录", R.drawable.ic_nobody_star_outline) {
                BrowserStore.addFsFavourite(file.absolutePath)
                refreshStar()
                NbUi.toast(this, "已收藏此目录")
            })
        }
        actions.add(NbSheet.Action("属性", R.drawable.ic_baseline_info_24) { showProperties(file) })
        actions.add(NbSheet.Action("选择", R.drawable.nobody_ic_check) {
            selecting = true
            toggleSelect(entry)
        })
        actions.add(NbSheet.Action("删除", R.drawable.ic_nobody_delete, danger = true) { confirmDelete(listOf(file)) })
        NbSheet.showMenu(this, entry.name, if (entry.folder) "文件夹" else BrowserFs.kindLabel(entry.kind), actions)
    }

    private fun runScript(file: File, root: Boolean) {
        chooseScriptChannel(file, if (root) io.nekohasekai.sagernet.nobody.core.NbPriv.ROOT else io.nekohasekai.sagernet.nobody.core.NbPriv.APP)
    }

    private fun chooseScriptChannel(file: File, preset: Int) {
        NbTask.io {
            NbPriv.warmUp(this)
            val status = NbPriv.status(this)
            val linuxReady = NbLinux.installed(this)
            val linuxVisible = NbShell.linuxVisible(file.absolutePath)
            val linux = linuxReady && linuxVisible
            val usable = LinkedHashMap<Int, Boolean>()
            usable[NbShell.LINUX] = linux
            for (channel in intArrayOf(NbPriv.APP, NbPriv.SHIZUKU, NbPriv.DHIZUKU, NbPriv.ROOT)) {
                usable[channel] = if (channel == NbPriv.APP) true else NbPriv.probeProcess(this, channel)
            }
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                val actions = arrayListOf<NbSheet.Action>()
                actions.add(NbSheet.Action(
                    "Alpine Linux",
                    detail = when {
                        !linuxReady -> "不可用：终端里还没安装 Linux 环境"
                        !linuxVisible -> "不可用：文件不在 /sdcard 或 /storage，Linux 里看不到它"
                        else -> "独立 Linux 环境，可跑 bash、python、node 脚本"
                    },
                    emphasized = preset == NbShell.LINUX && linux,
                ) {
                    if (!linux) {
                        NbUi.toast(this, if (!linuxReady) "先安装 Linux 环境" else "把脚本复制到共享目录再用 Linux 执行")
                    } else {
                        confirmRunScript(file, NbShell.LINUX)
                    }
                })
                for (channel in intArrayOf(NbPriv.APP, NbPriv.SHIZUKU, NbPriv.DHIZUKU, NbPriv.ROOT)) {
                    val on = usable[channel] == true
                    val detail = when (channel) {
                        NbPriv.APP -> "应用沙箱身份，无需授权"
                        NbPriv.SHIZUKU -> if (on) "shell 身份，可改系统文件" else "不可用：" + when {
                            !status.shizukuInstalled -> "未安装 Shizuku"
                            !status.shizukuAlive -> "服务未运行"
                            !status.shizukuGranted -> "未授权"
                            else -> "无法创建子进程"
                        }
                        NbPriv.DHIZUKU -> if (on) "设备管理 API 可spawn" else "不可用：Dhizuku 只给系统 API 权限，不能创建子进程"
                        else -> if (on) "root 身份，权限最高" else "不可用：本机没有 root"
                    }
                    actions.add(NbSheet.Action(
                        NbPriv.label(channel),
                        detail = detail,
                        emphasized = channel == preset && on,
                    ) {
                        if (!on) {
                            NbUi.toast(this, NbPriv.label(channel) + " 当前不可用")
                        } else {
                            confirmRunScript(file, channel)
                        }
                    })
                }
                NbSheet.showMenu(this, "选择执行环境", file.name, actions)
            }
        }
    }

    private fun confirmRunScript(file: File, channel: Int) {
        NbSheet.showConfirm(
            this,
            "执行脚本 · " + NbPriv.label(channel),
            file.absolutePath + "\n\n将通过「" + NbPriv.label(channel) + "」运行该脚本，请确认脚本来源可信。",
            "执行",
            danger = true,
        ) {
            NbTask.io {
                val result = NbShell.runFileIn(this, file.absolutePath, channel, 90)
                NbUi.post {
                    if (isFinishing || isDestroyed) return@post
                    val lines = arrayListOf<String>()
                    lines.add("退出码：" + result.code)
                    lines.add("执行环境：" + NbPriv.label(result.channel))
                    if (result.note.isNotEmpty()) lines.add("说明：" + result.note)
                    lines.add("输出：")
                    val body = result.output.trim()
                    if (body.isEmpty()) lines.add("（没有输出）") else lines.add(body.take(4000))
                    NbSheet.showDetail(this, file.name, "脚本执行结果", lines)
                }
            }
        }
    }

    private fun showMore() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("存储管理", R.drawable.ic_baseline_rule_folder_24, section = "子功能", emphasized = true, detail = "按类型统计占用、大文件与空文件夹清理") {
            startActivity(
                Intent(this, BrowserStorageActivity::class.java)
                    .putExtra(BrowserStorageActivity.EXTRA_ROOT, current?.absolutePath.orEmpty()),
            )
        })
        actions.add(NbSheet.Action("全部位置", R.drawable.ic_baseline_home_24) { goPositions() })
        val dir = current
        if (dir != null) {
            actions.add(NbSheet.Action("上一级目录", R.drawable.ic_navigation_arrow_up) { goUp() })
            actions.add(NbSheet.Action("新建文件夹", R.drawable.ic_nobody_add_24) { newFolder(dir) })
            actions.add(NbSheet.Action("新建文本文件", R.drawable.ic_action_description) { newText(dir) })
        }
        if (!BrowserFileClip.isEmpty()) {
            val label = if (BrowserFileClip.isCut()) "粘贴（移动）" else "粘贴（复制）"
            actions.add(NbSheet.Action(label + " · " + BrowserFileClip.count() + " 项", R.drawable.ic_nobody_copy) {
                val target = current
                if (target != null) pasteInto(target)
            })
        }
        val trees = BrowserSaf.trees(this)
        if (trees.isNotEmpty()) {
            actions.add(NbSheet.Action("复制到授权目录", R.drawable.ic_baseline_folder_24) { copyToAuthorised(trees) })
        }
        actions.add(NbSheet.Action("添加目录授权", R.drawable.ic_nobody_add_24) { pickDirectory() })
        actions.add(NbSheet.Action("视图模式 · 单栏", R.drawable.ic_baseline_view_list_24, section = "视图", detail = "当前为单栏浏览") {
            NbUi.toast(this, "当前已是单栏，可在全部位置切换到双链文件")
        })
        actions.add(
            NbSheet.Action(
                "视图模式 · 左右双栏",
                R.drawable.ic_baseline_swap_horiz_24,
                section = "视图",
                detail = "就在这个页面分成两列，左侧与右侧各自独立浏览与多选",
            ) { openDualInline(0) }
        )
        actions.add(
            NbSheet.Action(
                "视图模式 · 上下双栏",
                R.drawable.ic_baseline_compare_arrows_24,
                section = "视图",
                detail = "就在这个页面分成上下两栏，适合窄屏对拷",
            ) { openDualInline(1) }
        )
        actions.add(NbSheet.Action("排序：" + sortLabel(), R.drawable.ic_baseline_view_list_24) { showSort() })
        actions.add(
            NbSheet.Action(
                "显示隐藏文件",
                R.drawable.ic_baseline_visibility_24,
                checked = showHidden,
                onToggle = { on ->
                    showHidden = on
                    BrowserStore.fsShowHidden = on
                    binding.btnFsEye.setImageResource(
                        if (on) R.drawable.ic_baseline_visibility_24 else R.drawable.ic_baseline_visibility_off_24,
                    )
                    reload(false)
                },
            ) {},
        )
        actions.add(
            NbSheet.Action(
                "深度搜索",
                R.drawable.ic_baseline_manage_search_24,
                checked = deepSearch,
                onToggle = { on ->
                    deepSearch = on
                    if (on) NbUi.toast(this, "将同时搜索子目录，目录较大时耗时较长")
                    refreshEntries()
                },
            ) {},
        )
        actions.add(
            NbSheet.Action(
                "双链文件模式",
                R.drawable.ic_baseline_compare_arrows_24,
                checked = BrowserStore.fsDual,
                detail = if (BrowserStore.fsDual) "已开启：文件页直接以双栏打开" else "开启后文件页默认以双栏打开，两列各自多选",
                onToggle = { on ->
                    BrowserStore.fsDual = on
                    NbUi.toast(this, if (on) "双链文件模式已开启" else "双链文件模式已关闭")
                },
            ) {
                openDual()
            },
        )
        if (dir != null) {
            actions.add(NbSheet.Action("在此检索", R.drawable.ic_baseline_manage_search_24) {
                startActivity(
                    Intent(this, BrowserSearchActivity::class.java)
                        .putExtra(BrowserSearchActivity.EXTRA_ROOT, dir.absolutePath),
                )
            })
        }
        actions.add(NbSheet.Action("文件访问权限", R.drawable.ic_action_lock) { requestPermission() })
        actions.add(NbSheet.Action("收藏的目录", R.drawable.ic_nobody_star) { showFavourites() })
        actions.add(NbSheet.Action("访问历史", R.drawable.ic_baseline_refresh_24) { showHistory() })
        if (dir != null) {
            actions.add(NbSheet.Action("选择多项", R.drawable.nobody_ic_check) {
                selecting = true
                renderActions()
            })
            actions.add(NbSheet.Action("目录属性", R.drawable.ic_baseline_info_24) { showProperties(dir) })
        }
        NbSheet.showMenu(this, "文件管理", current?.absolutePath ?: "全部位置", actions)
    }

    fun openDual() {
        openDualInline(if (BrowserStore.fsDual) 1 else 0)
    }

    private fun openDualInline(axis: Int) {
        val pane = dualPane ?: BrowserDualPane(this, binding.fsDualHost).also { dualPane = it }
        val here = current?.absolutePath.orEmpty()
        val saved = if (axis == 0) BrowserStore.fsDualTop else BrowserStore.fsDualBottom
        val otherPath = when {
            saved.isNotBlank() -> saved
            here.isNotBlank() -> File(here).parentFile?.absolutePath.orEmpty()
            else -> ""
        }
        pane.show(axis, here, otherPath)
        BrowserStore.fsDual = true
        NbUi.toast(this, if (axis == 0) "已切换为左右双栏" else "已切换为上下双栏")
    }

    private fun copyToAuthorised(trees: List<Pair<String, String>>) {
        val picked = ArrayList<File>()
        if (selected.isNotEmpty()) {
            for (key in selected) {
                val item = entries.firstOrNull { it.key == key }
                if (item != null && !item.folder) picked.add(item.file)
            }
        } else {
            for (item in entries) {
                if (!item.folder && !item.section) picked.add(item.file)
            }
        }
        if (picked.isEmpty()) {
            NbUi.toast(this, "没有可复制的文件")
            return
        }
        val actions = arrayListOf<NbSheet.Action>()
        for ((uri, name) in trees) {
            val rootDoc = BrowserSaf.rootDocId(uri).orEmpty()
            actions.add(
                NbSheet.Action(name, R.drawable.ic_baseline_folder_24, detail = picked.size.toString() + " 个文件") {
                    NbTask.io {
                        var done = 0
                        var fail = 0
                        for (file in picked) {
                            if (BrowserSaf.copyFromFile(this, uri, rootDoc, file)) done++ else fail++
                        }
                        NbUi.post {
                            NbUi.toast(this, "已复制 " + done + " 个文件" + if (fail > 0) "，失败 " + fail + " 个" else "")
                        }
                    }
                },
            )
        }
        NbSheet.showMenu(this, "复制到授权目录", picked.size.toString() + " 个文件", actions)
    }

    private fun pickDirectory() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
            )
        }
        runCatching { pickTree.launch(intent) }.onFailure {
            NbUi.toast(this, "当前系统没有提供目录选择界面")
        }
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
        NbSheet.showMenu(this, "排序方式", "仅影响显示顺序", actions)
    }

    private fun applySort() {
        BrowserStore.fsSort = sortMode
        val sorted = sortEntries(entries)
        entries = sorted
        adapter.submit(sorted, selected, selecting)
    }

    private fun newFolder(dir: File) {
        NbSheet.showInput(this, "新建文件夹", dir.absolutePath, "", "文件夹名称") { name ->
            val clean = name.trim()
            if (clean.isEmpty()) {
                NbUi.toast(this, "名称不能为空")
                return@showInput
            }
            val target = File(dir, clean)
            val ok = runCatching { target.mkdirs() }.getOrDefault(false) || target.isDirectory
            if (ok) {
                NbUi.toast(this, "已创建")
                reload(true)
            } else {
                NbUi.toast(this, "创建失败，请检查该目录的写入权限")
            }
        }
    }

    private fun newText(dir: File) {
        NbSheet.showInput(this, "新建文本文件", dir.absolutePath, "note.txt", "文件名") { name ->
            val clean = name.trim()
            if (clean.isEmpty()) {
                NbUi.toast(this, "文件名不能为空")
                return@showInput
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
                openEditor(target)
            } else {
                NbUi.toast(this, "创建失败，请检查该目录的写入权限")
            }
        }
    }

    private fun rename(file: File) {
        NbSheet.showInput(this, "重命名", file.parent.orEmpty(), file.name, "新名称") { name ->
            val clean = name.trim()
            if (clean.isEmpty() || clean == file.name) return@showInput
            val target = File(file.parentFile, clean)
            val ok = runCatching { file.renameTo(target) }.getOrDefault(false)
            if (ok) {
                NbUi.toast(this, "已重命名")
                reload(true)
            } else {
                NbUi.toast(this, "重命名失败，请检查该目录的写入权限")
            }
        }
    }

    private fun putClip(files: List<File>, move: Boolean) {
        BrowserFileClip.putLocal(files.map { it.absolutePath }, move)
        NbUi.toast(
            this,
            if (move) {
                "已剪切 " + files.size + " 项，进入目标目录后选择粘贴"
            } else {
                "已复制 " + files.size + " 项，进入目标目录后选择粘贴"
            },
        )
    }

    private fun pasteInto(dir: File) {
        NbTask.io {
            val result = BrowserFileClip.pasteInto(this, dir)
            NbUi.post {
                val extra = if (result.second > 0) "，失败 " + result.second + " 项" else ""
                NbUi.toast(this, "完成 " + result.first + " 项" + extra)
                reload(true)
            }
        }
    }

    private fun copySelected(move: Boolean) {
        val files = selected.mapNotNull { key -> entries.firstOrNull { it.key == key }?.file }
        if (files.isEmpty()) return
        putClip(files, move)
        exitSelect()
    }

    private fun shareSelected() {
        val files = selected.mapNotNull { key -> entries.firstOrNull { it.key == key }?.file }.filter { it.exists() }
        if (files.isEmpty()) return
        BrowserFs.share(this, files)
    }

    private fun deleteSelected() {
        val files = selected.mapNotNull { key -> entries.firstOrNull { it.key == key }?.file }.filter { it.exists() }
        if (files.isEmpty()) return
        confirmDelete(files)
    }

    private fun confirmDelete(files: List<File>) {
        val names = files.joinToString("、") { it.name }
        val shown = if (names.length > 160) names.take(160) + "…" else names
        NbSheet.showConfirm(
            this,
            "删除确认",
            "将从设备删除 " + files.size + " 项：\n" + shown,
            "删除",
            danger = true,
        ) {
            NbTask.io {
                var ok = 0
                var fail = 0
                for (file in files) {
                    if (BrowserFs.delete(file)) ok++ else fail++
                }
                NbUi.post {
                    val extra = if (fail > 0) "，失败 " + fail + " 项" else ""
                    NbUi.toast(this, "已删除 " + ok + " 项" + extra)
                    exitSelect()
                    reload(true)
                }
            }
        }
    }

    private fun showProperties(file: File) {
        NbTask.io {
            val total = if (file.isDirectory) BrowserFs.folderSize(file) else 0L
            val count = if (file.isDirectory) runCatching { file.listFiles()?.size ?: 0 }.getOrDefault(0) else 0
            val lines = arrayListOf<String>()
            lines.add("路径：" + file.absolutePath)
            lines.add("类型：" + BrowserFs.kindLabel(BrowserFs.kindOf(file.name, file.isDirectory)))
            if (file.isDirectory) {
                lines.add("子项：" + count + " 个")
                lines.add("占用：" + BrowserFs.sizeText(total))
            } else {
                lines.add("大小：" + BrowserFs.sizeText(runCatching { file.length() }.getOrDefault(0L)))
            }
            lines.add("修改时间：" + BrowserFs.timeText(runCatching { file.lastModified() }.getOrDefault(0L)))
            if (!file.isDirectory) {
                lines.add("SHA-256：" + NbHash.sha256(file).ifBlank { "不可读" })
                lines.add("MD5：" + NbHash.md5(file).ifBlank { "不可读" })
            }
            lines.add("可读：" + (if (file.canRead()) "是" else "否") + "　可写：" + (if (file.canWrite()) "是" else "否"))
            NbUi.post {
                NbSheet.showDetail(this, file.name, "属性", lines)
            }
        }
    }

    private fun showCrumbs() {
        val dir = current
        if (dir == null) {
            NbUi.toast(this, "当前位于全部位置")
            return
        }
        val chain = ArrayList<File>()
        var cursor: File? = dir
        var guard = 0
        while (cursor != null && guard < 24) {
            guard++
            chain.add(0, cursor)
            cursor = BrowserFs.parentOf(cursor)
        }
        val actions = arrayListOf<NbSheet.Action>()
        for (item in chain.reversed()) {
            actions.add(
                NbSheet.Action(
                    item.name.ifBlank { item.absolutePath },
                    R.drawable.ic_baseline_folder_24,
                    detail = item.absolutePath,
                ) {
                    current = item
                    reload(true)
                },
            )
        }
        actions.add(NbSheet.Action("全部位置", R.drawable.ic_baseline_home_24) { goPositions() })
        NbSheet.showMenu(this, "目录层级", dir.absolutePath, actions)
    }

    private fun showFavourites() {
        val list = BrowserStore.fsFavourites()
        if (list.isEmpty()) {
            NbUi.toast(this, "还没有收藏的目录，可在目录内点星标收藏")
            return
        }
        val actions = arrayListOf<NbSheet.Action>()
        for (path in list) {
            if (path.startsWith("saf:")) {
                val body = path.removePrefix("saf:")
                val uri = body.substringBefore("#")
                val doc = body.substringAfter("#", "")
                actions.add(
                    NbSheet.Action(BrowserSaf.nameOf(this, uri), R.drawable.ic_baseline_folder_24, detail = "授权目录") {
                        startActivity(
                            Intent(this, BrowserSafActivity::class.java)
                                .putExtra(BrowserSafActivity.EXTRA_TREE, uri)
                                .putExtra(BrowserSafActivity.EXTRA_DOC, doc),
                        )
                    },
                )
            } else {
                val dir = File(path)
                actions.add(
                    NbSheet.Action(
                        dir.name.ifBlank { path },
                        R.drawable.ic_baseline_folder_24,
                        detail = if (dir.isDirectory) path else "目录已不存在",
                    ) {
                        if (dir.isDirectory) {
                            current = dir
                            reload(true)
                        } else {
                            NbUi.toast(this, "该目录已不存在")
                        }
                    },
                )
            }
        }
        actions.add(NbSheet.Action("清空收藏", R.drawable.ic_nobody_delete, danger = true) {
            BrowserStore.clearFsFavourites()
            NbUi.toast(this, "已清空")
            if (current == null) goPositions()
        })
        NbSheet.showMenu(this, "收藏的目录", list.size.toString() + " 个", actions)
    }

    private fun showHistory() {
        val list = BrowserStore.fsHistory()
        if (list.isEmpty()) {
            NbUi.toast(this, "还没有访问记录")
            return
        }
        val actions = arrayListOf<NbSheet.Action>()
        for (path in list) {
            val dir = File(path)
            actions.add(
                NbSheet.Action(dir.name.ifBlank { path }, R.drawable.ic_baseline_folder_24, detail = path) {
                    if (dir.isDirectory) {
                        current = dir
                        reload(true)
                    } else {
                        NbUi.toast(this, "该目录已不存在")
                    }
                },
            )
        }
        actions.add(NbSheet.Action("清空访问历史", R.drawable.ic_nobody_delete, danger = true) {
            BrowserStore.clearFsHistory()
            NbUi.toast(this, "已清空")
            if (current == null) goPositions()
        })
        NbSheet.showMenu(this, "访问历史", list.size.toString() + " 条", actions)
    }

    private fun requestPermission() {
        if (NbPerm.storageGranted(this)) {
            NbUi.toast(this, "文件访问权限已开启")
            return
        }
        if (!NbPerm.requestStorage(this)) {
            NbUi.toast(this, "当前系统需要在设置中手动授予该权限")
        }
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

        private var sizes: Map<String, Long> = emptyMap()
        private var total = 0L

        private var focus = ""

        fun submit(
            list: List<BrowserFs.Entry>,
            selected: Set<String>,
            selecting: Boolean,
            sizeMap: Map<String, Long> = emptyMap(),
            sizeTotal: Long = 0L,
            focusName: String = "",
        ) {
            items = list
            chosen = selected
            this.selecting = selecting
            sizes = sizeMap
            total = sizeTotal
            focus = focusName
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_nobody_file, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = items[position]
            if (entry.section) {
                holder.name.text = entry.name
                holder.name.textSize = 11f
                holder.name.alpha = 0.62f
                holder.name.setPadding(dp(6), dp(8), 0, dp(4))
                holder.meta.visibility = View.GONE
                holder.icon.visibility = View.GONE
                holder.check.visibility = View.GONE
                holder.more.visibility = View.GONE
                holder.ratio.visibility = View.GONE
                holder.itemView.setOnClickListener(null)
                holder.itemView.setOnLongClickListener(null)
                holder.itemView.isClickable = false
                return
            }
            holder.name.textSize = 14f
            holder.name.alpha = 1f
            holder.name.setPadding(0, 0, 0, 0)
            holder.meta.visibility = View.VISIBLE
            holder.icon.visibility = View.VISIBLE
            holder.more.visibility = View.VISIBLE
            holder.name.text = entry.name
            val info = entry.docUri?.takeIf { it.startsWith(INFO) }
            if (entry.kind == BrowserFs.Kind.IMAGE && !entry.folder) {
                holder.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                BrowserThumbs.load(holder.icon, entry.file, dp(96), R.drawable.ic_nobody_file_image)
            } else if (entry.kind == BrowserFs.Kind.APK && !entry.folder && info == null) {
                holder.icon.scaleType = ImageView.ScaleType.FIT_CENTER
                BrowserThumbs.loadApk(holder.icon, entry.file, dp(96), R.drawable.ic_nobody_file_apk)
            } else {
                holder.icon.scaleType = ImageView.ScaleType.FIT_CENTER
                holder.icon.setImageResource(
                    if (info != null) R.drawable.ic_baseline_info_24 else BrowserFs.iconOf(entry.kind),
                )
            }
            val parts = ArrayList<String>()
            if (info != null) {
                parts.add(info.removePrefix(INFO))
            } else if (current == null) {
                if (entry.docUri != null) {
                    parts.add(if (entry.docUri == ADD_TREE) "选择系统目录并授予读写权限" else "授权目录 · 可读写")
                } else {
                    parts.add(BrowserFs.sizeText(runCatching { entry.file.usableSpace }.getOrDefault(0L)) + " 可用")
                }
            } else {
                if (entry.folder) parts.add("文件夹") else parts.add(BrowserFs.kindLabel(entry.kind))
                if (!entry.folder) parts.add(BrowserFs.sizeText(entry.size))
                val whenText = BrowserFs.timeText(entry.time)
                if (whenText.isNotBlank()) parts.add(whenText)
            }
            val share = if (total > 0L && !entry.section && info == null && current != null) {
                val own = sizes[entry.name] ?: entry.size
                if (own > 0L) own else 0L
            } else {
                0L
            }
            if (share > 0L) {
                parts.add("占 " + io.nekohasekai.sagernet.nobody.core.NbStorage.label(share, total))
            }
            holder.meta.text = parts.joinToString(" · ")
            if (share > 0L) {
                holder.ratio.visibility = View.VISIBLE
                holder.ratio.setRatio(
                    io.nekohasekai.sagernet.nobody.core.NbStorage.percent(share, total),
                    BrowserFs.ratioColor(entry.kind),
                    if (NbPalette.isDark(holder.itemView.context)) 0x33FFFFFF else 0x22000000,
                )
            } else {
                holder.ratio.visibility = View.GONE
            }
            val picked = chosen.contains(entry.key)
            holder.check.visibility = if (selecting) View.VISIBLE else View.GONE
            holder.check.setImageResource(R.drawable.nobody_ic_check)
            holder.check.background = if (picked) {
                androidx.core.content.ContextCompat.getDrawable(holder.itemView.context, R.drawable.nobody_circle_bg_on)
            } else {
                androidx.core.content.ContextCompat.getDrawable(holder.itemView.context, R.drawable.nobody_circle_bg_off)
            }
            val focused = focus.isNotEmpty() && entry.name == focus
            holder.name.setTextColor(
                if (focused) NbPalette.accent(holder.itemView.context)
                else NbPalette.textPrimary(holder.itemView.context),
            )
            holder.itemView.setBackgroundColor(
                if (focused) NbPalette.accentSoft(holder.itemView.context) else 0x00000000,
            )
            holder.itemView.isClickable = true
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
            val ratio: io.nekohasekai.sagernet.nobody.NbStoreBar = view.findViewById(R.id.file_ratio)
        }
    }

    companion object {
        const val EXTRA_PATH = "nobody_fs_path"
        const val SORT_NAME = 0
        const val SORT_SIZE = 1
        const val SORT_TIME = 2
        private const val LINE = "\n"
        private const val SAF_DIR = "safdir:"
        private const val SAF_FAVOURITE = "saffav:"
        private const val ADD_TREE = "safadd:"
        private const val INFO = "safinfo:"
        private const val REMOTE_DIR = "remote:"
        private const val REMOTE_ADD = "remoteadd:"
        private const val DUAL_LEFT = "dual0:"
        private const val DUAL_UP = "dual1:"
        private const val SEARCH_ALL = "searchall:"

        fun usageText(ms: Long): String = when {
            ms < 60_000L -> (ms / 1000L).toString() + " 秒"
            ms < 3_600_000L -> (ms / 60_000L).toString() + " 分钟"
            else -> (ms / 3_600_000L).toString() + " 小时 " + ((ms % 3_600_000L) / 60_000L) + " 分"
        }
    }
}
