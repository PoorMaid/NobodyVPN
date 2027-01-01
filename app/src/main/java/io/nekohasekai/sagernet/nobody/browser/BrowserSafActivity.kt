package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserPaths

import io.nekohasekai.sagernet.nobody.data.BrowserFs

import io.nekohasekai.sagernet.nobody.data.BrowserStore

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
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserSafBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File

class BrowserSafActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserSafBinding
    private lateinit var adapter: SafAdapter
    private var treeUri: String = ""
    private var currentDoc: String = ""
    private var showHidden = false
    private var query = ""
    private var search: io.nekohasekai.sagernet.nobody.core.NbTextGuard? = null
    private var entries: List<BrowserFs.Entry> = emptyList()
    private val crumbs = ArrayList<Pair<String, String>>()

    private val pickTree = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@registerForActivityResult
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        if (BrowserSaf.add(this, uri)) {
            NbUi.toast(this, "目录已授权，可读写")
            finish()
        } else {
            NbUi.toast(this, "授权未生效，请重新选择该目录")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserSafBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        treeUri = intent?.getStringExtra(EXTRA_TREE).orEmpty()
        val doc = intent?.getStringExtra(EXTRA_DOC).orEmpty()
        if (treeUri.isBlank()) {
            finish()
            return
        }
        currentDoc = doc.ifBlank { BrowserSaf.rootDocId(treeUri).orEmpty() }
        crumbs.add(currentDoc to BrowserSaf.nameOf(this, treeUri))
        binding.btnSafClose.setOnClickListener { finish() }
        binding.btnSafUp.setOnClickListener { goUp() }
        binding.btnSafRefresh.setOnClickListener { reload() }
        binding.btnSafMore.setOnClickListener { showMore() }
        binding.btnSafSearch.setOnClickListener { toggleSearch() }
        binding.safPath.setOnClickListener { showCrumbs() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goUp()
            }
        })
        search = io.nekohasekai.sagernet.nobody.core.NbTextGuard.attach(binding.safSearch) { next ->
            query = next
            reload()
        }
        adapter = SafAdapter(
            onClick = { entry -> onEntry(entry) },
            onMore = { entry -> showEntryMenu(entry) },
        )
        binding.safList.layoutManager = LinearLayoutManager(this)
        binding.safList.adapter = adapter
        reload()
    }

    private fun reload() {
        binding.safTitle.text = crumbs.last().second
        binding.safPath.text = crumbs.joinToString(" / ") { it.second }
        binding.safMeta.text = "已授权目录 · 可读写"
        val tree = treeUri
        val doc = currentDoc
        val hidden = showHidden
        val keyword = query
        NbTask.io {
            val list = BrowserSaf.entries(this, tree, doc, hidden, keyword)
            NbUi.post {
                if (isFinishing) return@post
                entries = list
                adapter.submit(list)
                binding.safEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                binding.safEmpty.text = if (keyword.isNotBlank()) "没有匹配「" + keyword + "」的项目" else "此目录为空"
            }
        }
    }

    private fun setQueryText(text: String) {
        query = text
        val guard = search
        if (guard != null) {
            guard.set(text)
        } else if (binding.safSearch.text?.toString() != text) {
            runCatching { binding.safSearch.setText(text) }
        }
    }

    private fun goUp() {
        if (crumbs.size <= 1) {
            finish()
            return
        }
        crumbs.removeAt(crumbs.size - 1)
        currentDoc = crumbs.last().first
        query = ""
        setQueryText("")
        reload()
    }

    private fun toggleSearch() {
        val bar = binding.safSearch
        if (bar.visibility == View.VISIBLE) {
            bar.visibility = View.GONE
            setQueryText("")
            query = ""
            reload()
        } else {
            bar.visibility = View.VISIBLE
            bar.requestFocus()
        }
    }

    private fun showCrumbs() {
        val actions = arrayListOf<NbSheet.Action>()
        for (index in crumbs.indices.reversed()) {
            val pair = crumbs[index]
            actions.add(NbSheet.Action(pair.second, R.drawable.ic_baseline_rule_folder_24, detail = if (index == crumbs.size - 1) "当前目录" else "返回此层") {
                while (crumbs.size > index + 1) crumbs.removeAt(crumbs.size - 1)
                currentDoc = pair.first
                reload()
            })
        }
        NbSheet.showMenu(this, "目录层级", BrowserSaf.nameOf(this, treeUri), actions)
    }

    private fun onEntry(entry: BrowserFs.Entry) {
        if (entry.folder) {
            currentDoc = docIdOf(entry) ?: return
            crumbs.add(currentDoc to entry.name)
            query = ""
            setQueryText("")
            reload()
            return
        }
        openSafFile(entry)
    }

    private fun docIdOf(entry: BrowserFs.Entry): String? {
        val uri = entry.docUri ?: return null
        return runCatching { android.provider.DocumentsContract.getDocumentId(Uri.parse(uri)) }.getOrNull()
    }

    private fun openSafFile(entry: BrowserFs.Entry) {
        val uri = entry.docUri ?: return
        when (entry.kind) {
            BrowserFs.Kind.TEXT -> startActivity(
                Intent(this, BrowserEditorActivity::class.java)
                    .putExtra(BrowserEditorActivity.EXTRA_URI, uri)
                    .putExtra(BrowserEditorActivity.EXTRA_TITLE, entry.name),
            )
            BrowserFs.Kind.IMAGE -> openMedia(entry)
            BrowserFs.Kind.HTML, BrowserFs.Kind.VIDEO, BrowserFs.Kind.AUDIO, BrowserFs.Kind.APK, BrowserFs.Kind.OTHER, BrowserFs.Kind.ARCHIVE -> openMedia(entry)
            BrowserFs.Kind.FOLDER -> Unit
        }
    }

    private fun openMedia(entry: BrowserFs.Entry) {
        val uri = entry.docUri ?: return
        NbTask.io {
            val cache = BrowserSaf.cacheCopy(this, uri, entry.name)
            NbUi.post {
                if (cache == null) {
                    NbUi.toast(this, "无法读取该文件，请重新授权此目录")
                    return@post
                }
                when (entry.kind) {
                    BrowserFs.Kind.HTML -> startActivity(
                        Intent(this, BrowserActivity::class.java)
                            .putExtra(BrowserActivity.EXTRA_URL, BrowserFs.fileUriOf(cache)),
                    )
                    BrowserFs.Kind.IMAGE -> startActivity(
                        Intent(this, BrowserImageViewerActivity::class.java)
                            .putExtra(BrowserImageViewerActivity.EXTRA_PATH, cache.absolutePath),
                    )
                    BrowserFs.Kind.APK -> confirmInstall(cache)
                    else -> BrowserOpener.chooseOpener(this, cache, "打开方式")
                }
            }
        }
    }

    private fun confirmInstall(file: File) {
        NbSheet.showMenu(
            this,
            file.name,
            "安装包 · " + BrowserFs.sizeText(file.length()),
            listOf(
                NbSheet.Action("安装", R.drawable.ic_nobody_file_apk, emphasized = true) {
                    if (!BrowserFs.openWith(this, file)) NbUi.toast(this, "系统安装组件没有响应")
                },
                NbSheet.Action("打开方式", R.drawable.ic_nobody_open_in_new_24) {
                    BrowserOpener.chooseOpener(this, file, "打开安装包")
                },
            ),
        )
    }

    private fun showEntryMenu(entry: BrowserFs.Entry) {
        val uri = entry.docUri ?: return
        val actions = arrayListOf<NbSheet.Action>()
        if (entry.folder) {
            actions.add(NbSheet.Action("进入", R.drawable.ic_baseline_rule_folder_24) { onEntry(entry) })
            actions.add(NbSheet.Action("收藏此目录", R.drawable.ic_nobody_star_outline) {
                BrowserStore.addFsFavourite("saf:" + treeUri + "#" + docIdOf(entry))
                NbUi.toast(this, "已收藏")
            })
            actions.add(NbSheet.Action("复制到内部存储", R.drawable.ic_nobody_copy) {
                copyToLocal(entry)
            })
        } else {
            actions.add(NbSheet.Action("打开", R.drawable.ic_nobody_open_in_new_24) { openSafFile(entry) })
            if (entry.kind == BrowserFs.Kind.TEXT) {
                actions.add(NbSheet.Action("编辑文本", R.drawable.ic_nobody_edit_24) {
                    startActivity(
                        Intent(this, BrowserEditorActivity::class.java)
                            .putExtra(BrowserEditorActivity.EXTRA_URI, uri)
                            .putExtra(BrowserEditorActivity.EXTRA_TITLE, entry.name),
                    )
                })
            }
            actions.add(NbSheet.Action("打开方式", R.drawable.ic_nobody_open_in_new_24) { openMedia(entry) })
            actions.add(NbSheet.Action("分享", R.drawable.ic_social_share) {
                val intent = Intent(Intent.ACTION_SEND)
                intent.type = BrowserFs.mimeOf(entry.kind)
                intent.putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                runCatching { startActivity(Intent.createChooser(intent, "分享")) }
            })
            actions.add(NbSheet.Action("复制到内部存储", R.drawable.ic_nobody_copy) { copyToLocal(entry) })
        }
        actions.add(NbSheet.Action("重命名", R.drawable.ic_nobody_edit_24) { rename(entry) })
        actions.add(NbSheet.Action("删除", R.drawable.ic_nobody_delete, danger = true) { confirmDelete(entry) })
        actions.add(NbSheet.Action("属性", R.drawable.ic_baseline_info_24) { showInfo(entry) })
        NbSheet.showMenu(this, entry.name, if (entry.folder) "文件夹" else BrowserFs.kindLabel(entry.kind), actions)
    }

    private fun copyToLocal(entry: BrowserFs.Entry) {
        val uri = entry.docUri ?: return
        val target = File(BrowserPaths.downloadRoot(this), entry.name)
        NbTask.io {
            val ok = BrowserSaf.copyToFile(this, uri, target)
            NbUi.post {
                if (ok) {
                    NbUi.toast(this, "已保存到 " + target.absolutePath)
                } else {
                    NbUi.toast(this, "复制失败，请重新授权此目录")
                }
            }
        }
    }

    private fun rename(entry: BrowserFs.Entry) {
        val uri = entry.docUri ?: return
        NbSheet.showInput(this, "重命名", entry.name, entry.name, "新名称") { name ->
            val clean = name.trim()
            if (clean.isEmpty() || clean == entry.name) return@showInput
            val ok = BrowserSaf.rename(this, uri, clean)
            if (ok) {
                NbUi.toast(this, "已重命名")
                reload()
            } else {
                NbUi.toast(this, "重命名失败，请检查该目录是否允许写入")
            }
        }
    }

    private fun confirmDelete(entry: BrowserFs.Entry) {
        val uri = entry.docUri ?: return
        NbSheet.showConfirm(this, "删除", "将删除：" + entry.name, "删除", danger = true) {
            if (BrowserSaf.delete(this, uri)) {
                NbUi.toast(this, "已删除")
                reload()
            } else {
                NbUi.toast(this, "删除失败，请检查该目录是否允许写入")
            }
        }
    }

    private fun showInfo(entry: BrowserFs.Entry) {
        val lines = arrayListOf<String>()
        lines.add("名称：" + entry.name)
        lines.add("类型：" + if (entry.folder) "文件夹" else BrowserFs.kindLabel(entry.kind))
        if (!entry.folder) lines.add("大小：" + BrowserFs.sizeText(entry.size))
        if (entry.time > 0L) lines.add("修改时间：" + BrowserFs.timeText(entry.time))
        val path = BrowserSaf.displayPath(treeUri, docIdOf(entry).orEmpty())
        lines.add("位置：" + path)
        lines.add("访问方式：系统目录授权（SAF）")
        NbSheet.showDetail(this, entry.name, "属性", lines)
    }

    private fun showMore() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("上一级", R.drawable.baseline_arrow_back_24) { goUp() })
        actions.add(NbSheet.Action("新建文件夹", R.drawable.ic_nobody_add_24) {
            NbSheet.showInput(this, "新建文件夹", "位置：" + crumbs.last().second, "", "文件夹名称") { name ->
                val clean = name.trim()
                if (clean.isEmpty()) return@showInput
                if (BrowserSaf.createFolder(this, treeUri, currentDoc, clean)) {
                    NbUi.toast(this, "已创建")
                    reload()
                } else {
                    NbUi.toast(this, "创建失败，请检查该目录是否允许写入")
                }
            }
        })
        actions.add(NbSheet.Action("新建文本文件", R.drawable.ic_action_description) {
            NbSheet.showInput(this, "新建文本文件", "位置：" + crumbs.last().second, "note.txt", "文件名") { name ->
                val clean = name.trim()
                if (clean.isEmpty()) return@showInput
                if (BrowserSaf.createFile(this, treeUri, currentDoc, clean, "text/plain")) {
                    NbUi.toast(this, "已创建")
                    reload()
                } else {
                    NbUi.toast(this, "创建失败，请检查该目录是否允许写入")
                }
            }
        })
        if (!BrowserFileClip.isEmpty()) {
            actions.add(NbSheet.Action(
                (if (BrowserFileClip.isCut()) "粘贴（移动）到此目录" else "粘贴（复制）到此目录") + " · " + BrowserFileClip.count() + " 项",
                R.drawable.ic_nobody_copy,
            ) {
                NbTask.io {
                    val result = BrowserFileClip.pasteIntoSaf(this, treeUri, currentDoc)
                    NbUi.post {
                        NbUi.toast(this, "完成 " + result.first + " 项" + if (result.second > 0) "，失败 " + result.second + " 项" else "")
                        reload()
                    }
                }
            })
        }
        actions.add(NbSheet.Action(
            "显示隐藏文件",
            R.drawable.ic_baseline_manage_search_24,
            checked = showHidden,
            onToggle = { on ->
                showHidden = on
                reload()
            },
        ) {})
        actions.add(NbSheet.Action("已授权目录", R.drawable.ic_baseline_rule_folder_24) { showTrees() })
        actions.add(NbSheet.Action("添加其他目录授权", R.drawable.ic_nobody_add_24) { pickDirectory() })
        actions.add(NbSheet.Action("移除当前目录授权", R.drawable.ic_nobody_delete, danger = true) {
            BrowserSaf.remove(this, treeUri)
            NbUi.toast(this, "已移除授权")
            finish()
        })
        NbSheet.showMenu(this, "目录管理", BrowserSaf.nameOf(this, treeUri), actions)
    }

    private fun showTrees() {
        val list = BrowserSaf.trees(this)
        if (list.isEmpty()) {
            NbUi.toast(this, "还没有授权任何目录")
            return
        }
        val actions = arrayListOf<NbSheet.Action>()
        for ((uri, name) in list) {
            actions.add(NbSheet.Action(name, R.drawable.ic_baseline_rule_folder_24) {
                treeUri = uri
                currentDoc = BrowserSaf.rootDocId(uri).orEmpty()
                crumbs.clear()
                crumbs.add(currentDoc to name)
                reload()
            })
        }
        NbSheet.showMenu(this, "已授权目录", list.size.toString() + " 个", actions)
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

    inner class SafAdapter(
        private val onClick: (BrowserFs.Entry) -> Unit,
        private val onMore: (BrowserFs.Entry) -> Unit,
    ) : RecyclerView.Adapter<SafAdapter.Holder>() {

        private var items: List<BrowserFs.Entry> = emptyList()

        fun submit(list: List<BrowserFs.Entry>) {
            items = list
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
            holder.check.visibility = View.GONE
            if (entry.kind == BrowserFs.Kind.IMAGE) {
                val uri = entry.docUri ?: ""
                val context = holder.itemView.context
                BrowserThumbs.loadUri(holder.icon, "saf:" + uri, NbB.dp(context, 80), R.drawable.ic_nobody_file_image) {
                    runCatching {
                        context.contentResolver.openInputStream(Uri.parse(uri))?.use { stream ->
                            BrowserThumbs.decodeStream(stream, 240)
                        }
                    }.getOrNull()
                }
                holder.icon.scaleType = ImageView.ScaleType.CENTER_CROP
            } else {
                holder.icon.scaleType = ImageView.ScaleType.FIT_CENTER
                holder.icon.setImageResource(BrowserFs.iconOf(entry.kind))
            }
            val parts = ArrayList<String>()
            if (entry.folder) parts.add("文件夹") else parts.add(BrowserFs.kindLabel(entry.kind))
            if (!entry.folder) parts.add(BrowserFs.sizeText(entry.size))
            if (entry.time > 0L) parts.add(BrowserFs.timeText(entry.time))
            holder.meta.text = parts.joinToString(" · ")
            holder.itemView.setOnClickListener { onClick(entry) }
            holder.itemView.setOnLongClickListener {
                onMore(entry)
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
        const val EXTRA_TREE = "nobody_saf_tree"
        const val EXTRA_DOC = "nobody_saf_doc"
    }
}
