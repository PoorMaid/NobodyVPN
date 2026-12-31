package io.nekohasekai.sagernet.nobody.browser

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserRemoteBinding
import io.nekohasekai.sagernet.databinding.ItemNobodyRemoteBinding
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbFmt
import io.nekohasekai.sagernet.nobody.core.NbSelect
import io.nekohasekai.sagernet.nobody.core.NbRemote
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserRemoteActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserRemoteBinding
    private val adapter = RemoteAdapter()
    private val select = NbSelect.State { onSelectChanged() }
    private var selectBar: NbSelect.Bar? = null
    private var rows: List<NbRemote.Entry> = emptyList()

    @Volatile
    private var client: NbRemote.Client? = null
    private var config: NbRemote.Config? = null
    private var path = "/"
    private var busy = false
    private var pendingCopy: File? = null
    private var editRemote: String? = null
    private var editLocal: File? = null
    private var editStamp = 0L

    private val editor = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            if (config == null) finish()
            return@registerForActivityResult
        }
        val id = result.data?.getStringExtra(BrowserRemoteEditActivity.EXTRA_ID).orEmpty()
        if (id.isEmpty()) {
            finish()
            return@registerForActivityResult
        }
        val found = NbRemote.find(this, id)
        if (found == null) {
            NbUi.toast(this, "配置不存在")
            finish()
            return@registerForActivityResult
        }
        config = found
        remember(id)
        path = "/"
        resetClient()
        refresh()
    }

    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) uploadAll(uris)
    }

    private val saveCopy = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val file = pendingCopy
        pendingCopy = null
        if (uri == null || file == null) return@registerForActivityResult
        val target = uri
        NbTask.io {
            var ok = false
            try {
                contentResolver.openOutputStream(target)?.use { sink ->
                    file.inputStream().use { source -> source.copyTo(sink) }
                }
                ok = true
            } catch (e: Throwable) {
                ok = false
            }
            NbUi.postAlive(this) { NbUi.toast(this, if (ok) "已保存到所选位置" else "保存失败，请换一个位置重试") }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserRemoteBinding.inflate(layoutInflater)
        setContentView(binding.root)
        NbInsets.apply(binding.root, top = true, bottom = true)
        binding.btnRemoteBack.setOnClickListener { goUp() }
        binding.btnRemoteUp.setOnClickListener { goUp() }
        binding.btnRemoteRefresh.setOnClickListener { refresh() }
        binding.btnRemoteMore.setOnClickListener { showMore() }
        binding.remoteTitle.setOnClickListener { pickConfig() }
        binding.remotePath.setOnClickListener { copyPath() }
        binding.btnRemoteMkdir.setOnClickListener { newFolder() }
        binding.btnRemoteFile.setOnClickListener { newFile() }
        binding.btnRemoteUpload.setOnClickListener { pickFiles.launch(arrayOf("*/*")) }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (busy || path == "/") finish() else goUp()
            }
        })
        binding.remoteList.layoutManager = LinearLayoutManager(this)
        binding.remoteList.adapter = adapter
        selectBar = NbSelect.Bar(this)
        selectBar?.hide()
        val preset = intent?.getStringExtra(EXTRA_ID).orEmpty()
        val all = NbRemote.configs(this)
        val picked = all.firstOrNull { it.id == preset }
            ?: all.firstOrNull { it.id == lastId() }
            ?: all.firstOrNull()
        if (picked == null) {
            openEditor("")
        } else {
            config = picked
            remember(picked.id)
            refresh()
            val queued = intent?.getStringArrayListExtra(EXTRA_UPLOAD).orEmpty()
            val files = queued.map { File(it) }.filter { it.isFile }
            if (files.isNotEmpty()) {
                uploadLocal(files)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val local = editLocal
        val remote = editRemote
        if (local == null || remote == null) return
        if (!local.exists()) return
        val stamp = local.lastModified()
        if (stamp == editStamp) return
        editStamp = stamp
        val name = NbRemote.nameOf(remote)
        NbSheet.showConfirm(
            this,
            "上传修改",
            "远程文件 " + name + " 已在本机修改（" + NbFmt.size(local.length()) + "），是否覆盖上传到当前目录？",
            confirm = "上传",
            onCancel = { editRemote = null; editLocal = null },
            onConfirm = { pushEdited(local, remote) },
        )
    }

    override fun onDestroy() {
        resetClient()
        super.onDestroy()
    }

    private fun prefs() = getSharedPreferences("nb_remote_ui", MODE_PRIVATE)

    private fun lastId(): String = prefs().getString("last", "").orEmpty()

    private fun remember(id: String) {
        prefs().edit().putString("last", id).apply()
    }

    private fun clientOf(): NbRemote.Client {
        client?.let { return it }
        val current = config ?: throw NbRemote.Error("请先选择远程存储")
        val created = NbRemote.open(current)
        client = created
        return created
    }

    private fun resetClient() {
        val old = client
        client = null
        if (old != null) NbTask.io { runCatching { old.close() } }
    }

    private fun openEditor(id: String) {
        val intent = Intent(this, BrowserRemoteEditActivity::class.java)
        if (id.isNotEmpty()) intent.putExtra(BrowserRemoteEditActivity.EXTRA_ID, id)
        editor.launch(intent)
    }

    private fun refresh() {
        if (busy) return
        val current = config
        if (current == null) {
            openEditor("")
            return
        }
        busy = true
        loadState("正在连接 " + current.kindLabel() + " · " + current.host)
        val target = path
        NbTask.io {
            var list: List<NbRemote.Entry>? = null
            var note = ""
            try {
                list = clientOf().list(target)
            } catch (e: Throwable) {
                resetClient()
                note = e.message ?: e.javaClass.simpleName
            }
            NbUi.postAlive(this) {
                busy = false
                idleState()
                rows = list ?: emptyList()
                if (list == null) {
                    adapter.submitList(emptyList())
                    emptyState("连接失败：" + note + "\n点右上角菜单可修改配置或重试")
                    NbUi.toast(this, "连接失败：" + note)
                } else {
                    adapter.submitList(list)
                    if (list.isEmpty()) {
                        emptyState("当前目录为空，可用底部按钮上传文件或新建文件夹")
                    } else {
                        binding.remoteEmpty.visibility = View.GONE
                    }
                    updateHead()
                }
            }
        }
    }

    private fun enter(entry: NbRemote.Entry) {
        if (!entry.folder) return
        path = entry.path
        if (select.active) select.clear()
        rows = emptyList()
        adapter.submitList(emptyList())
        refresh()
    }

    private fun goUp() {
        if (busy) {
            NbUi.toast(this, "正在处理，请稍候")
            return
        }
        if (path == "/") {
            finish()
            return
        }
        path = NbRemote.parentOf(path)
        refresh()
    }

    private fun copyPath() {
        val full = currentUrl()
        BrowserClip.copy(this, full, "远程路径")
        NbUi.toast(this, "已复制：" + full)
    }

    private fun currentUrl(): String {
        val current = config ?: return path
        return when (current.kind) {
            NbRemote.SMB -> "smb://" + current.host + "/" + current.share.trim('/') + path
            NbRemote.DAV -> "https://" + current.host + path
            NbRemote.SFTP -> "sftp://" + current.host + path
            NbRemote.FTPS -> "ftps://" + current.host + path
            else -> "ftp://" + current.host + path
        }
    }

    private fun pickConfig() {
        val all = NbRemote.configs(this)
        val actions = ArrayList<NbSheet.Action>()
        for (item in all) {
            actions.add(
                NbSheet.Action(
                    label = item.label.ifBlank { item.host },
                    detail = item.kindLabel() + " · " + item.endpoint(),
                    checked = item.id == config?.id,
                    onClick = {
                        config = item
                        remember(item.id)
                        path = "/"
                        resetClient()
                        refresh()
                    },
                ),
            )
        }
        actions.add(
            NbSheet.Action(
                label = "新建远程存储",
                section = "管理",
                onClick = { openEditor("") },
            ),
        )
        if (config != null) {
            actions.add(
                NbSheet.Action(
                    label = "编辑当前存储",
                    section = "管理",
                    onClick = { openEditor(config?.id.orEmpty()) },
                ),
            )
            actions.add(
                NbSheet.Action(
                    label = "断开连接",
                    section = "管理",
                    onClick = {
                        resetClient()
                        adapter.submitList(emptyList())
                        emptyState("已断开连接，下拉刷新或点刷新按钮重新连接")
                    },
                ),
            )
        }
        NbSheet.showMenu(this, "远程存储", "选择要浏览的服务器", actions)
    }

    private fun showMore() {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action(label = "刷新当前目录", onClick = { refresh() }))
        actions.add(NbSheet.Action(label = "上传文件到此处", onClick = { pickFiles.launch(arrayOf("*/*")) }))
        actions.add(NbSheet.Action(label = "新建文件夹", onClick = { newFolder() }))
        actions.add(NbSheet.Action(label = "新建空白文件", onClick = { newFile() }))
        actions.add(NbSheet.Action(label = "复制当前路径", onClick = { copyPath() }))
        actions.add(
            NbSheet.Action(
                label = "收藏当前路径",
                detail = path,
                section = "收藏",
                onClick = { favCurrent() },
            ),
        )
        actions.add(
            NbSheet.Action(
                label = "收藏夹",
                detail = NbRemote.favs(this).size.toString() + " 项",
                section = "收藏",
                onClick = { showFavs() },
            ),
        )
        actions.add(NbSheet.Action(label = "切换或新建存储", section = "服务器", onClick = { pickConfig() }))
        actions.add(
            NbSheet.Action(
                label = "编辑当前存储",
                section = "服务器",
                onClick = { openEditor(config?.id.orEmpty()) },
            ),
        )
        actions.add(
            NbSheet.Action(
                label = "清理远程下载缓存",
                detail = "已下载 " + NbFmt.size(remoteCacheSize()) + "，位于应用私有目录",
                section = "帮助",
                danger = true,
                onClick = { clearRemoteCache() },
            ),
        )
        actions.add(NbSheet.Action(label = "协议与使用说明", section = "帮助", onClick = { help() }))
        NbSheet.showMenu(this, "远程存储", config?.let { it.kindLabel() + " · " + it.endpoint() }, actions)
    }

    private fun favCurrent() {
        val current = config ?: return
        val label = current.label.ifBlank { current.host } + " · " + NbRemote.nameOf(path).ifBlank { "根目录" }
        NbRemote.addFav(this, current.id, label, path)
        NbUi.toast(this, "已收藏当前路径")
    }

    private fun showFavs() {
        val list = NbRemote.favs(this)
        if (list.isEmpty()) {
            NbUi.toast(this, "还没有收藏路径，可在菜单里收藏当前目录")
            return
        }
        val actions = ArrayList<NbSheet.Action>()
        val alive = ArrayList<String>()
        for (fav in list) {
            val owner = NbRemote.find(this, fav.configId)
            if (owner != null) alive.add(fav.id)
            actions.add(
                NbSheet.Action(
                    label = fav.label,
                    detail = (owner?.kindLabel() ?: "服务器已删除") + " · " + fav.path,
                    onClick = {
                        if (owner == null) {
                            NbUi.toast(this, "该收藏对应的服务器已删除，请先新建存储")
                        } else {
                            config = owner
                            remember(owner.id)
                            path = fav.path
                            resetClient()
                            refresh()
                        }
                    },
                ),
            )
        }
        actions.add(
            NbSheet.Action(
                label = "清理失效收藏",
                detail = (list.size - alive.size).toString() + " 项对应的服务器已删除",
                section = "管理",
                danger = true,
                onClick = { clearBrokenFavs(list, alive) },
            ),
        )
        NbSheet.showMenu(this, "收藏夹", "常用远程路径", actions)
    }

    private fun clearBrokenFavs(all: List<NbRemote.Fav>, alive: List<String>) {
        val broken = all.filterNot { alive.contains(it.id) }
        if (broken.isEmpty()) {
            NbUi.toast(this, "没有失效的收藏")
            return
        }
        val removed = NbRemote.removeFavs(this, broken.map { it.id })
        NbUi.toast(this, "已清理 " + removed + " 项失效收藏")
    }

    private fun remoteCacheSize(): Long {
        val root = File(filesDir, "remote")
        if (!root.exists()) return 0L
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) stack.add(child) else total += child.length()
            }
        }
        return total
    }

    private fun clearRemoteCache() {
        val size = remoteCacheSize()
        if (size <= 0L) {
            NbUi.toast(this, "没有需要清理的下载缓存")
            return
        }
        NbSheet.showConfirm(
            this,
            "清理下载缓存",
            "将删除本机已下载的 " + NbFmt.size(size) + " 远程文件，服务器上的文件不受影响。",
            confirm = "清理",
            danger = true,
            onConfirm = {
                val root = File(filesDir, "remote")
                NbTask.io {
                    val ok = runCatching { root.deleteRecursively() }.getOrDefault(false)
                    NbUi.postAlive(this) {
                        NbUi.toast(this, if (ok) "已清理 " + NbFmt.size(size) else "部分文件未能删除")
                    }
                }
            },
        )
    }

    private fun help() {
        NbSheet.showDetail(
            this,
            "远程存储说明",
            "协议、端口与文件去向",
            listOf(
                "FTP：默认 21，明文传输，建议只在局域网使用",
                "FTPS：默认 21，显式 TLS 加密，证书不做严格校验",
                "WebDAV：默认 443，基于 HTTPS，需要填写服务器路径",
                "SFTP：默认 22，基于 SSH，首次连接自动接受服务器指纹",
                "SMB：默认 445，SMB2 及以上，需要填写共享名",
                "下载的文件存放在应用缓存目录，可另存到本机任意位置",
                "远程编辑会先下载到本机，返回本页时提示是否覆盖上传",
                "配置与密码保存在本机应用私有目录，不会上传到任何服务器",
            ),
        )
    }

    private fun entryMenu(entry: NbRemote.Entry) {
        val actions = ArrayList<NbSheet.Action>()
        if (entry.folder) {
            actions.add(NbSheet.Action(label = "进入目录", onClick = { enter(entry) }))
        } else {
            actions.add(NbSheet.Action(label = "下载到本机", onClick = { download(entry, false) }))
            actions.add(NbSheet.Action(label = "下载并编辑", onClick = { download(entry, true) }))
        }
        actions.add(NbSheet.Action(label = "重命名", section = "编辑", onClick = { rename(entry) }))
        actions.add(
            NbSheet.Action(
                label = "删除",
                section = "编辑",
                danger = true,
                onClick = { remove(entry) },
            ),
        )
        actions.add(
            NbSheet.Action(
                label = "复制远程路径",
                section = "信息",
                onClick = {
                    BrowserClip.copy(this, currentUrl().trimEnd('/') + entry.path, "远程路径")
                    NbUi.toast(this, "已复制远程路径")
                },
            ),
        )
        actions.add(
            NbSheet.Action(
                label = "属性",
                section = "信息",
                onClick = { showInfo(entry) },
            ),
        )
        NbSheet.showMenu(this, entry.name, if (entry.folder) "目录" else NbFmt.size(entry.size), actions)
    }

    private fun showInfo(entry: NbRemote.Entry) {
        val lines = ArrayList<String>()
        lines.add("名称：" + entry.name)
        lines.add("类型：" + if (entry.folder) "目录" else "文件")
        lines.add("大小：" + if (entry.folder) "-" else NbFmt.size(entry.size) + "（" + entry.size + " 字节）")
        lines.add("修改时间：" + timeText(entry.time))
        lines.add("远程路径：" + entry.path)
        lines.add("完整地址：" + currentUrl().trimEnd('/') + entry.path)
        NbSheet.showDetail(this, entry.name, "远程条目属性", lines, onCopy = {
            BrowserClip.copy(this, lines.joinToString("\n"), "远程条目")
            NbUi.toast(this, "已复制属性")
        })
    }

    private fun download(entry: NbRemote.Entry, andEdit: Boolean) {
        if (busy) {
            NbUi.toast(this, "正在处理，请稍候")
            return
        }
        busy = true
        val target = File(filesDir, "remote/" + safeName(entry.name))
        target.parentFile?.mkdirs()
        loadState("正在下载 " + entry.name)
        NbTask.io {
            var note = ""
            var ok = false
            try {
                clientOf().download(entry.path, target) { done, total ->
                    val percent = if (total > 0) ((done * 100) / total).toInt() else -1
                    NbUi.postAlive(this) {
                        if (!busy) return@postAlive
                        val label = if (total > 0) {
                            "正在下载 " + NbFmt.size(done) + " / " + NbFmt.size(total)
                        } else {
                            "正在下载 " + NbFmt.size(done)
                        }
                        loadState(label, percent)
                    }
                }
                ok = true
            } catch (e: Throwable) {
                resetClient()
                note = e.message ?: e.javaClass.simpleName
            }
            NbUi.postAlive(this) {
                busy = false
                idleState()
                if (!ok) {
                    NbUi.toast(this, "下载失败：" + note)
                    return@postAlive
                }
                if (andEdit) {
                    startEdit(entry, target)
                } else {
                    afterDownload(entry, target)
                }
            }
        }
    }

    private fun startEdit(entry: NbRemote.Entry, file: File) {
        editRemote = entry.path
        editLocal = file
        editStamp = file.lastModified()
        val intent = Intent(this, BrowserEditorActivity::class.java)
        intent.putExtra(BrowserEditorActivity.EXTRA_PATH, file.absolutePath)
        intent.putExtra(BrowserEditorActivity.EXTRA_TITLE, entry.name)
        startActivity(intent)
    }

    private fun afterDownload(entry: NbRemote.Entry, file: File) {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(
            NbSheet.Action(
                label = "用其他应用打开",
                emphasized = true,
                onClick = { BrowserOpener.chooseOpener(this, file, "选择打开方式") },
            ),
        )
        actions.add(NbSheet.Action(label = "用文本编辑器打开", onClick = { startEdit(entry, file) }))
        actions.add(
            NbSheet.Action(
                label = "另存到本机",
                onClick = {
                    pendingCopy = file
                    saveCopy.launch(entry.name)
                },
            ),
        )
        actions.add(
            NbSheet.Action(
                label = "分享文件",
                onClick = { BrowserOpener.shareTo(this, file, "application/octet-stream") },
            ),
        )
        actions.add(
            NbSheet.Action(
                label = "复制本机路径",
                section = "信息",
                onClick = {
                    BrowserClip.copy(this, file.absolutePath, "本机路径")
                    NbUi.toast(this, "已复制本机路径")
                },
            ),
        )
        NbSheet.showMenu(this, entry.name, "已下载 " + NbFmt.size(file.length()), actions)
    }

    private fun uploadLocal(files: List<File>) {
        if (files.isEmpty()) return
        val folder = path
        busy = true
        loadState("正在上传 " + files.size + " 个文件")
        NbTask.io {
            var ok = 0
            var failed = 0
            for (file in files) {
                val done = runCatching {
                    clientOf().upload(file, NbRemote.join(folder, file.name)) { sent, total ->
                        val percent = if (total > 0L) ((sent * 100) / total).toInt() else -1
                        NbUi.postAlive(this@BrowserRemoteActivity) {
                            if (percent >= 0) loadState("正在上传 " + file.name + " " + percent + "%", percent)
                        }
                    }
                    true
                }.getOrDefault(false)
                if (done) ok++ else failed++
            }
            NbUi.postAlive(this@BrowserRemoteActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                busy = false
                binding.remoteProgress.visibility = View.GONE
                refresh()
                val tail = if (failed > 0) "，失败 " + failed + " 个" else ""
                NbUi.toast(this@BrowserRemoteActivity, "已上传 " + ok + " 个文件" + tail)
            }
        }
    }

    private fun uploadAll(uris: List<Uri>) {
        if (busy) {
            NbUi.toast(this, "正在处理，请稍候")
            return
        }
        busy = true
        loadState("正在上传 " + uris.size + " 个文件")
        val folder = path
        NbTask.io {
            var okCount = 0
            var failCount = 0
            var lastNote = ""
            for (uri in uris) {
                val name = displayName(uri)
                var local: File? = null
                try {
                    val temp = File(cacheDir, "upload/" + safeName(name))
                    temp.parentFile?.mkdirs()
                    contentResolver.openInputStream(uri)?.use { source ->
                        temp.outputStream().use { sink -> source.copyTo(sink) }
                    } ?: throw NbRemote.Error("无法读取所选文件")
                    local = temp
                    clientOf().upload(temp, NbRemote.join(folder, name)) { done, total ->
                        val percent = if (total > 0) ((done * 100) / total).toInt() else -1
                        NbUi.postAlive(this) {
                            if (!busy) return@postAlive
                            val label = if (total > 0) {
                                "正在上传 " + name + " " + NbFmt.size(done) + " / " + NbFmt.size(total)
                            } else {
                                "正在上传 " + name + " " + NbFmt.size(done)
                            }
                            loadState(label, percent)
                        }
                    }
                    okCount++
                } catch (e: Throwable) {
                    failCount++
                    lastNote = e.message ?: e.javaClass.simpleName
                } finally {
                    local?.delete()
                }
            }
            NbUi.postAlive(this) {
                busy = false
                idleState()
                val message = if (failCount == 0) {
                    "已上传 " + okCount + " 个文件"
                } else {
                    "上传完成 " + okCount + " 个，失败 " + failCount + " 个" + if (lastNote.isEmpty()) "" else "：" + lastNote
                }
                NbUi.toast(this, message)
                if (okCount > 0) refresh()
            }
        }
    }

    private fun pushEdited(file: File, remotePath: String) {
        if (busy) return
        busy = true
        loadState("正在上传修改")
        NbTask.io {
            var note = ""
            var ok = false
            try {
                clientOf().upload(file, remotePath) { done, total ->
                    val percent = if (total > 0) ((done * 100) / total).toInt() else -1
                    NbUi.postAlive(this) {
                        if (busy) loadState("正在上传修改 " + NbFmt.size(done), percent)
                    }
                }
                ok = true
            } catch (e: Throwable) {
                resetClient()
                note = e.message ?: e.javaClass.simpleName
            }
            NbUi.postAlive(this) {
                busy = false
                idleState()
                editRemote = null
                editLocal = null
                NbUi.toast(this, if (ok) "已覆盖上传" else "上传失败：" + note)
                if (ok) refresh()
            }
        }
    }

    private fun newFolder() {
        NbSheet.showInput(
            this,
            "新建文件夹",
            "当前目录：" + path,
            "",
            "文件夹名称",
            onSave = { name ->
                val clean = name.trim()
                if (clean.isEmpty()) return@showInput
                mkdir(clean)
            },
        )
    }

    private fun mkdir(name: String) {
        if (busy) {
            NbUi.toast(this, "正在处理，请稍候")
            return
        }
        busy = true
        loadState("正在创建文件夹")
        val target = NbRemote.join(path, name)
        NbTask.io {
            var note = ""
            var ok = false
            try {
                clientOf().mkdir(target)
                ok = true
            } catch (e: Throwable) {
                note = e.message ?: e.javaClass.simpleName
            }
            NbUi.postAlive(this) {
                busy = false
                idleState()
                NbUi.toast(this, if (ok) "已创建文件夹 " + name else "创建失败：" + note)
                if (ok) refresh()
            }
        }
    }

    private fun newFile() {
        NbSheet.showInput(
            this,
            "新建空白文件",
            "当前目录：" + path,
            "",
            "文件名（含扩展名）",
            onSave = { name ->
                val clean = name.trim()
                if (clean.isEmpty()) return@showInput
                createFile(clean)
            },
        )
    }

    private fun createFile(name: String) {
        if (busy) {
            NbUi.toast(this, "正在处理，请稍候")
            return
        }
        busy = true
        loadState("正在创建文件")
        val target = NbRemote.join(path, name)
        NbTask.io {
            var note = ""
            var ok = false
            var temp: File? = null
            try {
                val blank = File(cacheDir, "blank/" + safeName(name))
                blank.parentFile?.mkdirs()
                blank.writeBytes(ByteArray(0))
                temp = blank
                clientOf().upload(blank, target) { _, _ -> }
                ok = true
            } catch (e: Throwable) {
                note = e.message ?: e.javaClass.simpleName
            } finally {
                temp?.delete()
            }
            NbUi.postAlive(this) {
                busy = false
                idleState()
                NbUi.toast(this, if (ok) "已创建文件 " + name else "创建失败：" + note)
                if (ok) refresh()
            }
        }
    }

    private fun rename(entry: NbRemote.Entry) {
        NbSheet.showInput(
            this,
            "重命名",
            "远程路径：" + entry.path,
            entry.name,
            "新名称",
            onSave = { value ->
                val clean = value.trim()
                if (clean.isEmpty() || clean == entry.name) return@showInput
                doRename(entry, clean)
            },
        )
    }

    private fun doRename(entry: NbRemote.Entry, name: String) {
        if (busy) {
            NbUi.toast(this, "正在处理，请稍候")
            return
        }
        busy = true
        loadState("正在重命名")
        val target = NbRemote.join(NbRemote.parentOf(entry.path), name)
        NbTask.io {
            var note = ""
            var ok = false
            try {
                clientOf().rename(entry.path, target)
                ok = true
            } catch (e: Throwable) {
                note = e.message ?: e.javaClass.simpleName
            }
            NbUi.postAlive(this) {
                busy = false
                idleState()
                NbUi.toast(this, if (ok) "已重命名为 " + name else "重命名失败：" + note)
                if (ok) refresh()
            }
        }
    }

    private fun onSelectChanged() {
        adapter.notifyDataSetChanged()
        val bar = selectBar ?: return
        if (!select.active) {
            bar.hide()
            return
        }
        val picked = rows.filter { select.has(it.path) }
        val actions = ArrayList<NbSelect.Act>()
        actions.add(
            NbSelect.Act("下载选中") { batchDownload(picked) },
        )
        actions.add(
            NbSelect.Act("复制路径") {
                BrowserClip.copy(this, picked.joinToString("\n") { it.path }, "远程路径")
                NbUi.toast(this, "已复制 " + picked.size + " 条远程路径")
            },
        )
        actions.add(
            NbSelect.Act("删除选中", danger = true) { batchRemove(picked) },
        )
        bar.render(
            picked.size,
            rows.size,
            actions,
            onAll = { select.selectAll(rows.map { it.path }) },
            onInvert = { select.invert(rows.map { it.path }) },
            onCancel = { select.clear() },
        )
    }

    private fun batchDownload(picked: List<NbRemote.Entry>) {
        val files = picked.filter { !it.folder }
        if (files.isEmpty()) {
            NbUi.toast(this, "请选择至少一个文件")
            return
        }
        if (busy) {
            NbUi.toast(this, "正在处理，请稍候")
            return
        }
        busy = true
        NbTask.io {
            var ok = 0
            var failed = 0
            var note = ""
            for (entry in files) {
                val target = File(cacheDir, "remote/" + safeName(entry.name))
                target.parentFile?.mkdirs()
                try {
                    clientOf().download(entry.path, target) { done, total ->
                        val percent = if (total > 0) ((done * 100) / total).toInt() else -1
                        NbUi.postAlive(this) {
                            if (busy) loadState("正在下载 " + entry.name + " " + NbFmt.size(done), percent)
                        }
                    }
                    ok++
                } catch (e: Throwable) {
                    failed++
                    note = e.message ?: e.javaClass.simpleName
                }
            }
            NbUi.postAlive(this) {
                busy = false
                idleState()
                select.clear()
                val tail = when {
                    failed == 0 -> "已下载 " + ok + " 个文件到应用缓存目录"
                    else -> "完成 " + ok + " 个，失败 " + failed + " 个" + if (note.isEmpty()) "" else "：" + note
                }
                NbUi.toast(this, tail)
            }
        }
    }

    private fun batchRemove(picked: List<NbRemote.Entry>) {
        if (picked.isEmpty()) {
            NbUi.toast(this, "请先选择远程条目")
            return
        }
        if (busy) {
            NbUi.toast(this, "正在处理，请稍候")
            return
        }
        NbSheet.showConfirm(
            this,
            "删除远程条目",
            "将删除服务器上的 " + picked.size + " 个条目，删除后无法恢复。",
            confirm = "删除",
            danger = true,
            onConfirm = {
                busy = true
                loadState("正在删除")
                NbTask.io {
                    var ok = 0
                    var failed = 0
                    var note = ""
                    for (entry in picked) {
                        try {
                            clientOf().delete(entry.path, entry.folder)
                            ok++
                        } catch (e: Throwable) {
                            failed++
                            note = e.message ?: e.javaClass.simpleName
                        }
                    }
                    NbUi.postAlive(this@BrowserRemoteActivity) {
                        busy = false
                        idleState()
                        select.clear()
                        val tail = if (failed == 0) {
                            "已删除 " + ok + " 个条目"
                        } else {
                            "删除 " + ok + " 个，失败 " + failed + " 个" + if (note.isEmpty()) "" else "：" + note
                        }
                        NbUi.toast(this@BrowserRemoteActivity, tail)
                        refresh()
                    }
                }
            },
        )
    }

    private fun remove(entry: NbRemote.Entry) {
        NbSheet.showConfirm(
            this,
            "删除远程条目",
            if (entry.folder) {
                "将删除目录 " + entry.name + "，服务器端必须为空目录才能删除。"
            } else {
                "将删除文件 " + entry.name + "，删除后无法恢复。"
            },
            confirm = "删除",
            danger = true,
            onConfirm = { doRemove(entry) },
        )
    }

    private fun doRemove(entry: NbRemote.Entry) {
        if (busy) {
            NbUi.toast(this, "正在处理，请稍候")
            return
        }
        busy = true
        loadState("正在删除")
        NbTask.io {
            var note = ""
            var ok = false
            try {
                clientOf().delete(entry.path, entry.folder)
                ok = true
            } catch (e: Throwable) {
                note = e.message ?: e.javaClass.simpleName
            }
            NbUi.postAlive(this) {
                busy = false
                idleState()
                NbUi.toast(this, if (ok) "已删除 " + entry.name else "删除失败：" + note)
                if (ok) refresh()
            }
        }
    }

    private fun displayName(uri: Uri): String {
        val fallback = "upload_" + System.currentTimeMillis()
        val name = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                } else {
                    null
                }
            }
        }.getOrNull()
        val value = name?.trim().orEmpty()
        return if (value.isEmpty()) fallback else value
    }

    private fun safeName(name: String): String {
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_").trim()
        return if (cleaned.isEmpty()) "item" else cleaned
    }

    private fun loadState(label: String, percent: Int = -1) {
        binding.remoteProgress.visibility = View.VISIBLE
        if (percent >= 0) {
            binding.remoteProgress.isIndeterminate = false
            binding.remoteProgress.progress = percent.coerceIn(0, 100)
        } else {
            binding.remoteProgress.isIndeterminate = true
        }
        binding.remoteSub.text = label
    }

    private fun idleState() {
        binding.remoteProgress.isIndeterminate = false
        binding.remoteProgress.progress = 0
        binding.remoteProgress.visibility = View.GONE
        updateHead()
    }

    private fun emptyState(text: String) {
        binding.remoteEmpty.text = text
        binding.remoteEmpty.visibility = View.VISIBLE
    }

    private fun updateHead() {
        val current = config
        if (current == null) {
            binding.remoteTitle.text = "远程存储"
            binding.remoteSub.text = "未选择服务器"
            binding.remotePath.text = path
            return
        }
        binding.remoteTitle.text = current.label.ifBlank { current.kindLabel() + " 服务器" }
        val count = adapter.itemCount
        binding.remoteSub.text = current.kindLabel() + " · " + current.endpoint() + " · " + count + " 项"
        binding.remotePath.text = path
    }

    private fun timeText(time: Long): String {
        if (time <= 0L) return "未知"
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(time))
        }.getOrDefault("未知")
    }

    inner class RemoteAdapter : ListAdapter<NbRemote.Entry, RemoteAdapter.Holder>(RemoteDiff) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val itemBinding = ItemNobodyRemoteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(itemBinding)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(getItem(position))
        }

        inner class Holder(private val item: ItemNobodyRemoteBinding) : RecyclerView.ViewHolder(item.root) {

            fun bind(entry: NbRemote.Entry) {
                val chosen = select.has(entry.path)
                item.remoteName.text = (if (chosen) "✓ " else "") + entry.name
                item.remoteIcon.setImageResource(iconOf(entry))
                if (entry.folder) {
                    item.remoteMeta.text = "文件夹"
                } else {
                    val time = timeText(entry.time)
                    item.remoteMeta.text = NbFmt.size(entry.size) + " · " + time
                }
                item.root.setOnClickListener {
                    if (select.active) {
                        select.toggle(entry.path)
                    } else if (entry.folder) {
                        enter(entry)
                    } else {
                        entryMenu(entry)
                    }
                }
                item.root.setOnLongClickListener {
                    if (select.active) select.toggle(entry.path) else select.enter(entry.path)
                    true
                }
                item.remoteMore.setOnClickListener {
                    if (select.active) select.toggle(entry.path) else entryMenu(entry)
                }
            }

            private fun iconOf(entry: NbRemote.Entry): Int {
                if (entry.folder) return R.drawable.ic_baseline_folder_24
                val name = entry.name.lowercase()
                return when {
                    name.endsWith(".apk") -> R.drawable.ic_nobody_file_apk
                    name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") ||
                        name.endsWith(".gif") || name.endsWith(".webp") || name.endsWith(".bmp") ->
                        R.drawable.ic_nobody_file_image
                    else -> R.drawable.ic_nobody_file_generic
                }
            }
        }
    }

    companion object {
        const val EXTRA_ID = "nobody_remote_connect"
        const val EXTRA_UPLOAD = "nobody_remote_upload"
    }
}

private object RemoteDiff : DiffUtil.ItemCallback<NbRemote.Entry>() {

    override fun areItemsTheSame(oldItem: NbRemote.Entry, newItem: NbRemote.Entry): Boolean =
        oldItem.path == newItem.path

    override fun areContentsTheSame(oldItem: NbRemote.Entry, newItem: NbRemote.Entry): Boolean =
        oldItem == newItem
}
