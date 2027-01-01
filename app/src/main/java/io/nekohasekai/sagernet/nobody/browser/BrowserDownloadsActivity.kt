package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserDefaults

import io.nekohasekai.sagernet.nobody.data.BrowserPaths

import io.nekohasekai.sagernet.nobody.data.BrowserFs

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserDownloadsBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbSelect
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserDownloadsActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserDownloadsBinding
    private lateinit var adapter: DownloadAdapter
    private var selectBar: NbSelect.Bar? = null
    private val select = NbSelect.State { onSelectChanged() }
    private var listed: List<DownloadItem> = emptyList()

    private val dayFormat = SimpleDateFormat("yyyy年M月d日", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        NbDownloader.restore(this)
        binding = ActivityNobodyBrowserDownloadsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        binding.btnDlBack.setOnClickListener { finish() }
        binding.btnDlClose.setOnClickListener { finish() }
        binding.btnDlSettings.setOnClickListener { showTopMenu() }
        binding.dlUsage.setOnClickListener {
            if (!io.nekohasekai.sagernet.nobody.core.NbPerm.storageGranted(this)) {
                io.nekohasekai.sagernet.nobody.core.NbPerm.requestStorage(this)
            } else {
                startActivity(
                    Intent(this, BrowserFilesActivity::class.java)
                        .putExtra(BrowserFilesActivity.EXTRA_PATH, BrowserPaths.downloadRoot(this).absolutePath),
                )
            }
        }
        adapter = DownloadAdapter(
            onOpen = { item -> openDownload(item) },
            onMenu = { item -> showMenu(item) },
        )
        selectBar = NbSelect.Bar(this)
        binding.dlList.layoutManager = LinearLayoutManager(this)
        binding.dlList.adapter = adapter
    }

    private val downloadWatcher: () -> Unit = {
        NbUi.post { if (!isFinishing) refresh() }
    }

    override fun onResume() {
        super.onResume()
        NbDownloader.observe(downloadWatcher)
        refresh()
    }

    override fun onPause() {
        super.onPause()
        NbDownloader.forget(downloadWatcher)
    }

    private fun refresh() {
        val items = load()
        listed = items
        adapter.submit(items, NbDownloader.tasks())
        val root = Environment.getExternalStorageDirectory()
        val usable = runCatching { root.usableSpace }.getOrDefault(0L)
        val total = runCatching { root.totalSpace }.getOrDefault(0L)
        binding.dlUsage.text = BrowserPaths.label(this) + " · 已完成 " + formatSize(items.sumOf { it.size }) +
            " · 剩 " + formatSize(usable)
    }

    private fun formatSize(bytes: Long): String = io.nekohasekai.sagernet.nobody.core.NbFmt.size(bytes)

    data class DownloadItem(
        val id: Long,
        val name: String,
        val size: Long,
        val doneBytes: Long,
        val time: Long,
        val status: Int,
        val uri: String,
        val host: String,
        val localPath: String,
    )

    private fun load(): List<DownloadItem> {
        val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val list = ArrayList<DownloadItem>()
        runCatching {
            val cursor = manager.query(DownloadManager.Query())
            cursor?.use { c ->
                val idxId = cursor.getColumnIndex(DownloadManager.COLUMN_ID)
                val idxTitle = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE)
                val idxSize = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val idxDone = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val idxTime = cursor.getColumnIndex(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP)
                val idxStatus = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val idxUri = cursor.getColumnIndex(DownloadManager.COLUMN_URI)
                val idxLocal = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                while (c.moveToNext()) {
                    val uriText = c.getString(idxUri) ?: ""
                    val host = BrowserIcons.host(uriText)
                    val local = c.getString(idxLocal) ?: ""
                    list.add(
                        DownloadItem(
                            c.getLong(idxId),
                            c.getString(idxTitle) ?: "文件",
                            c.getLong(idxSize),
                            if (idxDone >= 0) c.getLong(idxDone) else 0L,
                            c.getLong(idxTime),
                            c.getInt(idxStatus),
                            uriText,
                            host,
                            local,
                        )
                    )
                }
            }
        }
        return list.sortedByDescending { it.time }
    }

    private fun showBuiltinMenu(task: NbDownloader.Task) {
        val actions = arrayListOf<NbSheet.Action>()
        val file = File(task.path)
        if (task.status == NbDownloader.DONE) {
            actions.add(NbSheet.Action("打开文件", R.drawable.ic_baseline_folder_24) { NbDownloader.open(this, task) })
            actions.add(NbSheet.Action("分享文件", R.drawable.ic_social_share) { shareFile(file) })
        }
        if (task.status == NbDownloader.RUNNING || task.status == NbDownloader.WAITING) {
            actions.add(NbSheet.Action("暂停下载", detail = "已下载的进度会保留，随时可以继续") {
                NbDownloader.pause(task.id)
                refresh()
            })
        }
        if (task.status == NbDownloader.PAUSED || task.status == NbDownloader.FAILED) {
            val hasData = task.doneBytes > 0L && file.exists()
            actions.add(NbSheet.Action(
                if (hasData) "继续下载" else "开始下载",
                detail = if (hasData) "从已下载的 " + formatSize(task.doneBytes) + " 处接着传" else "从头开始下载",
                emphasized = true,
            ) {
                NbDownloader.resume(this, task.id)
                refresh()
            })
        }
        if (task.status == NbDownloader.FAILED || task.status == NbDownloader.CANCELED) {
            actions.add(NbSheet.Action("重新下载", detail = "丢弃已有进度，从零开始") {
                NbDownloader.retry(this, task.id, BrowserDefaults.FALLBACK_UA, BrowserStore.downloadThreads)
                refresh()
            })
        }
        if (task.status != NbDownloader.DONE && task.status != NbDownloader.CANCELED) {
            actions.add(NbSheet.Action("取消下载", danger = false) {
                NbDownloader.cancel(task.id)
                refresh()
            })
        }
        actions.add(NbSheet.Action("复制下载链接", R.drawable.ic_baseline_link_24) {
            copyToClipboard(task.url)
        })
        actions.add(NbSheet.Action("分享下载链接", R.drawable.ic_social_share) {
            shareLink(task.url, task.name)
        })
        actions.add(NbSheet.Action("用浏览器打开链接") {
            openInBrowser(task.url)
        })
        actions.add(NbSheet.Action("复制文件路径") {
            copyToClipboard(task.path)
        })
        actions.add(NbSheet.Action("打开所在文件夹", R.drawable.ic_baseline_folder_24) {
            openFolder(file.parentFile)
        })
        actions.add(NbSheet.Action("任务详情", R.drawable.ic_baseline_info_24) {
            showTaskDetail(task)
        })
        actions.add(NbSheet.Action(getString(R.string.nobody_browser_delete), 0, danger = true, detail = "同时删除本地文件") {
            NbDownloader.removeFile(this, task.id)
            refresh()
        })
        val size = if (task.totalBytes > 0) formatSize(task.totalBytes) else formatSize(task.doneBytes)
        NbSheet.showMenu(this, task.name, size + " · " + BrowserIcons.host(task.url), actions)
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("nobody", text))
        NbUi.toast(this, getString(R.string.nobody_browser_link_copied))
    }

    private fun shareLink(url: String, name: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = "text/plain"
            intent.putExtra(Intent.EXTRA_SUBJECT, name)
            intent.putExtra(Intent.EXTRA_TEXT, url)
            startActivity(Intent.createChooser(intent, getString(R.string.nobody_browser_share)))
        }.onFailure {
            NbUi.toast(this, io.nekohasekai.sagernet.nobody.core.NbErr.text(it))
        }
    }

    private fun shareFile(file: File) {
        if (!file.exists()) {
            NbUi.toast(this, "文件不存在或已被删除")
            return
        }
        runCatching { BrowserFs.share(this, listOf(file)) }
            .onFailure { NbUi.toast(this, io.nekohasekai.sagernet.nobody.core.NbErr.text(it)) }
    }

    private fun openInBrowser(url: String) {
        runCatching {
            startActivity(
                Intent(this, BrowserActivity::class.java).putExtra(BrowserActivity.EXTRA_URL, url),
            )
        }.onFailure {
            NbUi.toast(this, io.nekohasekai.sagernet.nobody.core.NbErr.text(it))
        }
    }

    private fun openFolder(folder: File?) {
        if (folder == null) {
            NbUi.toast(this, "无法确定所在目录")
            return
        }
        runCatching { NbFiles.openFolder(this, folder) }
            .onFailure { NbUi.toast(this, io.nekohasekai.sagernet.nobody.core.NbErr.text(it)) }
    }

    private fun showTaskDetail(task: NbDownloader.Task) {
        val builder = StringBuilder()
        builder.appendLine("状态：" + statusLabel(task))
        builder.appendLine("进度：" + formatSize(task.doneBytes) +
            (if (task.totalBytes > 0) " / " + formatSize(task.totalBytes) else ""))
        if (task.speed > 0L) builder.appendLine("速度：" + io.nekohasekai.sagernet.nobody.core.NbFmt.compactSize(task.speed) + "/s")
        builder.appendLine("线程：" + (if (task.threads > 0) task.threads else BrowserStore.downloadThreads))
        builder.appendLine("开始时间：" + dayFormat.format(Date(task.at)) + " " +
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(task.at)))
        if (task.tries > 0) builder.appendLine("自动重试：" + task.tries + " 次")
        if (task.error.isNotBlank()) builder.appendLine("最近错误：" + task.error)
        if (task.verify.isNotBlank()) builder.appendLine("完整性：" + task.verify)
        if (task.pieces > 1) builder.appendLine("分段：" + task.pieces + " 段并行，断点保存在同目录 .nbpart 文件")
        builder.appendLine()
        builder.appendLine("链接：")
        builder.appendLine(task.url)
        builder.appendLine()
        builder.appendLine("保存路径：")
        builder.appendLine(task.path)
        val lines = builder.toString().trim().split("\n")
        NbSheet.showDetail(this, "下载详情", task.name, lines, onCopy = { copyToClipboard(task.url) })
    }

    private fun statusLabel(task: NbDownloader.Task): String = when (task.status) {
        NbDownloader.RUNNING -> "下载中"
        NbDownloader.WAITING -> "排队中"
        NbDownloader.DONE -> "已完成"
        NbDownloader.FAILED -> "失败"
        NbDownloader.PAUSED -> "已暂停"
        else -> "已取消"
    }

    private fun showTopMenu() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("下载设置") {
            startActivity(Intent(this, BrowserSettingsActivity::class.java))
        })
        if (!io.nekohasekai.sagernet.nobody.core.NbPerm.notifyGranted(this)) {
            actions.add(
                NbSheet.Action(
                    "开启下载通知",
                    emphasized = true,
                    detail = "允许通知后，下载进度与结果会显示在通知栏",
                ) {
                    io.nekohasekai.sagernet.nobody.core.NbPerm.requestNotify(this)
                },
            )
        }
        val running = NbDownloader.tasks().count { it.status == NbDownloader.RUNNING || it.status == NbDownloader.WAITING }
        val paused = NbDownloader.tasks().count { it.status == NbDownloader.PAUSED }
        if (running > 0) {
            actions.add(NbSheet.Action("全部暂停", detail = "共 " + running + " 个任务") {
                NbDownloader.pauseAll()
                refresh()
            })
        }
        if (paused > 0) {
            actions.add(NbSheet.Action("全部继续", detail = "共 " + paused + " 个任务") {
                NbDownloader.resumeAll(this)
                refresh()
            })
        }
        val failed = NbDownloader.tasks().count { it.status == NbDownloader.FAILED }
        if (failed > 0) {
            actions.add(NbSheet.Action("重试全部失败", detail = "共 " + failed + " 个任务") {
                for (task in NbDownloader.tasks()) {
                    if (task.status == NbDownloader.FAILED) NbDownloader.resume(this, task.id)
                }
                refresh()
            })
        }
        actions.add(NbSheet.Action("清理已完成与已取消", danger = false) {
            NbDownloader.forgetFinished()
            refresh()
        })
        actions.add(NbSheet.Action("刷新列表") { refresh() })
        NbSheet.showMenu(this, "下载中心", "断点续传、并发与限速都在这里管", actions)
    }

    private fun openDownload(item: DownloadItem) {
        if (item.localPath.startsWith("file://")) {
            val local = File(Uri.decode(item.localPath.removePrefix("file://")))
            if (local.exists()) {
                NbFiles.open(this, local)
                return
            }
        }
        val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        runCatching {
            val uri = manager.getUriForDownloadedFile(item.id)
            if (uri == null) {
                NbUi.toast(this, getString(R.string.nobody_browser_download_missing))
                return
            }
            val mime = manager.getMimeTypeForDownloadedFile(item.id) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW)
            intent.setDataAndType(uri, mime)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(intent)
        }.onFailure {
            NbUi.toast(this, getString(R.string.nobody_browser_no_app))
        }
    }

    private fun showMenu(item: DownloadItem) {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action(getString(R.string.nobody_browser_share), R.drawable.ic_social_share) { shareDownload(item) })
        if (item.uri.startsWith("http")) {
            actions.add(NbSheet.Action("分享下载链接", R.drawable.ic_social_share) { shareLink(item.uri, item.name) })
        }
        actions.add(NbSheet.Action(getString(R.string.nobody_browser_copy_link), R.drawable.ic_baseline_link_24) {
            copyToClipboard(item.uri)
        })
        actions.add(NbSheet.Action(getString(R.string.nobody_browser_rename)) { renameDownload(item) })
        actions.add(NbSheet.Action(getString(R.string.nobody_browser_open_with), 0) { openDownload(item) })
        if (item.localPath.startsWith("file://")) {
            val local = File(Uri.decode(item.localPath.removePrefix("file://")))
            if (local.exists()) {
                actions.add(NbSheet.Action("复制文件路径") { copyToClipboard(local.absolutePath) })
            }
            actions.add(NbSheet.Action("打开所在文件夹", R.drawable.ic_baseline_folder_24) {
                openFolder(local.parentFile)
            })
        }
        actions.add(NbSheet.Action("文件详情", R.drawable.ic_baseline_info_24) {
            val text = StringBuilder()
            text.appendLine("大小：" + formatSize(item.size) + (if (item.doneBytes > 0 && item.doneBytes != item.size) "（已下 " + formatSize(item.doneBytes) + "）" else ""))
            text.appendLine("来源：" + item.host.ifBlank { "未知" })
            text.appendLine("时间：" + dayFormat.format(Date(item.time)))
            text.appendLine("状态：" + when (item.status) {
                DownloadManager.STATUS_RUNNING -> "下载中"
                DownloadManager.STATUS_PAUSED -> "已暂停"
                DownloadManager.STATUS_PENDING -> "排队中"
                DownloadManager.STATUS_SUCCESSFUL -> "已完成"
                else -> "失败"
            })
            text.appendLine()
            text.appendLine("链接：")
            text.appendLine(item.uri)
            if (item.localPath.isNotBlank()) {
                text.appendLine()
                text.appendLine("本地文件：")
                text.appendLine(item.localPath)
            }
            NbSheet.showDetail(this, "文件详情", item.name, text.toString().trim().split("\n"),
                onCopy = { copyToClipboard(item.uri) })
        })
        actions.add(NbSheet.Action(getString(R.string.nobody_browser_delete), 0, danger = true) { deleteDownload(item) })
        NbSheet.showMenu(this, item.name, formatSize(item.size) + " · " + item.host, actions)
    }

    private fun shareDownload(item: DownloadItem) {
        val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        runCatching {
            val uri = manager.getUriForDownloadedFile(item.id)
            if (uri == null) {
                val intent = Intent(Intent.ACTION_SEND)
                intent.type = "text/plain"
                intent.putExtra(Intent.EXTRA_TEXT, item.uri)
                startActivity(Intent.createChooser(intent, getString(R.string.nobody_browser_share)))
                return
            }
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = manager.getMimeTypeForDownloadedFile(item.id) ?: "*/*"
            intent.putExtra(Intent.EXTRA_STREAM, uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, getString(R.string.nobody_browser_share)))
        }.onFailure {
            runCatching {
                val intent = Intent(Intent.ACTION_SEND)
                intent.type = "text/plain"
                intent.putExtra(Intent.EXTRA_TEXT, item.uri)
                startActivity(Intent.createChooser(intent, getString(R.string.nobody_browser_share)))
            }
        }
    }

    private fun renameDownload(item: DownloadItem) {
        val path = item.localPath.removePrefix("file://")
        val file = File(Uri.decode(path))
        if (!item.localPath.startsWith("file://") || !file.exists()) {
            NbUi.toast(this, getString(R.string.nobody_browser_rename_unsupported))
            return
        }
        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_TEXT
        input.setText(file.name)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_rename)
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val target = input.text.toString().trim()
                if (target.isEmpty()) return@setPositiveButton
                val ok = runCatching { file.renameTo(File(file.parentFile, target)) }.getOrDefault(false)
                NbUi.toast(
                    this,
                    getString(if (ok) R.string.nobody_browser_rename_done else R.string.nobody_browser_rename_failed)
                )
                refresh()
            }
            .show()
    }

    private fun pickedDownloads(): List<DownloadItem> = listed.filter { select.has(it.id.toString()) }

    private fun onSelectChanged() {
        adapter.notifyDataSetChanged()
        val bar = selectBar ?: return
        if (!select.active) {
            bar.hide()
            return
        }
        val picked = pickedDownloads()
        val actions = arrayListOf<NbSelect.Act>()
        actions.add(NbSelect.Act("分享") {
            val files = picked.mapNotNull { item ->
                if (item.localPath.startsWith("file://")) File(Uri.decode(item.localPath.removePrefix("file://"))) else null
            }.filter { it.exists() }
            if (files.isEmpty()) NbUi.toast(this, "选中的项目还没有本地文件") else BrowserFs.share(this, files)
        })
        actions.add(NbSelect.Act("复制路径") {
            BrowserClip.copy(this, picked.joinToString("\n") { it.localPath }, "下载路径")
        })
        actions.add(NbSelect.Act("重新下载") { redownload(picked) })
        actions.add(NbSelect.Act("删除", danger = true) { batchDelete(picked) })
        bar.render(
            picked.size,
            listed.size,
            actions,
            onAll = { select.selectAll(listed.map { it.id.toString() }) },
            onInvert = { select.invert(listed.map { it.id.toString() }) },
            onCancel = { select.clear() },
        )
    }

    private fun redownload(list: List<DownloadItem>) {
        val targets = list.filter { it.uri.startsWith("http") }
        if (targets.isEmpty()) {
            NbUi.toast(this, "选中的项目没有可重新下载的链接")
            return
        }
        val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        var ok = 0
        for (item in targets) {
            val request = DownloadManager.Request(Uri.parse(item.uri))
            request.setTitle(item.name)
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, item.name)
            if (runCatching { manager.enqueue(request) }.isSuccess) ok++
        }
        select.clear()
        refresh()
        NbUi.toast(this, "已重新加入 " + ok + " 个下载任务")
    }

    private fun batchDelete(list: List<DownloadItem>) {
        if (list.isEmpty()) {
            NbUi.toast(this, "先选择项目")
            return
        }
        val names = list.take(6).joinToString("、") { it.name }
        val tail = if (list.size > 6) " 等 " + list.size + " 项" else ""
        NbSheet.showConfirm(this, "删除确认", "将删除记录与本地文件：" + names + tail, "删除", "取消", danger = true) {
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            for (item in list) {
                runCatching { manager.remove(item.id) }
                if (item.localPath.startsWith("file://")) {
                    runCatching { File(Uri.decode(item.localPath.removePrefix("file://"))).delete() }
                }
            }
            select.clear()
            refresh()
            NbUi.toast(this, "已删除 " + list.size + " 项")
        }
    }

    private fun deleteDownload(item: DownloadItem) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_delete)
            .setMessage(item.name)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                runCatching { manager.remove(item.id) }
                val path = item.localPath.removePrefix("file://")
                if (item.localPath.startsWith("file://")) {
                    runCatching { File(Uri.decode(path)).delete() }
                }
                refresh()
            }
            .show()
    }

    private inner class DownloadAdapter(
        private val onOpen: (DownloadItem) -> Unit,
        private val onMenu: (DownloadItem) -> Unit,
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val rows = ArrayList<Any>()

        fun submit(items: List<DownloadItem>, builtins: List<NbDownloader.Task>) {
            rows.clear()
            if (builtins.isNotEmpty()) {
                rows.add("内置下载")
                for (task in builtins) rows.add(task)
            }
            var lastDay = ""
            for (item in items) {
                val day = dayFormat.format(Date(if (item.time > 0) item.time else System.currentTimeMillis()))
                if (day != lastDay) {
                    rows.add(day)
                    lastDay = day
                }
                rows.add(item)
            }
            notifyDataSetChanged()
        }

        override fun getItemViewType(position: Int): Int = when (rows[position]) {
            is String -> 1
            is NbDownloader.Task -> 2
            else -> 0
        }

        override fun getItemCount(): Int = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            if (viewType == 2) {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_nobody_download, parent, false)
                return BuiltinHolder(view)
            }
            return if (viewType == 1) {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_nobody_download_header, parent, false)
                HeaderHolder(view)
            } else {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_nobody_download, parent, false)
                RowHolder(view)
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = rows[position]
            if (row is String && holder is HeaderHolder) {
                holder.text.text = row
                return
            }
            if (row is NbDownloader.Task && holder is BuiltinHolder) {
                bindBuiltin(holder, row)
                return
            }
            if (row !is DownloadItem || holder !is RowHolder) return
            holder.name.text = row.name
            val statusText = when (row.status) {
                DownloadManager.STATUS_RUNNING -> getString(R.string.nobody_browser_download_running)
                DownloadManager.STATUS_FAILED -> getString(R.string.nobody_browser_download_failed)
                DownloadManager.STATUS_PAUSED -> getString(R.string.nobody_browser_download_paused)
                else -> formatSize(row.size)
            }
            val systemProgress = if (row.size > 0L) (row.doneBytes * 100L / row.size).coerceIn(0L, 100L) else -1L
            val progressText = if (row.status == DownloadManager.STATUS_RUNNING && systemProgress >= 0) {
                " · " + formatSize(row.doneBytes) + " / " + formatSize(row.size) + " · " + systemProgress + "%"
            } else {
                ""
            }
            holder.meta.text = if (row.host.isBlank()) statusText + progressText else "$statusText$progressText · ${row.host}"
            holder.progress?.let { bar ->
                if (row.status == DownloadManager.STATUS_RUNNING && systemProgress >= 0) {
                    bar.visibility = View.VISIBLE
                    bar.progress = systemProgress.toInt()
                } else {
                    bar.visibility = View.GONE
                }
            }
            holder.icon.setImageResource(
                if (row.status == DownloadManager.STATUS_RUNNING) R.drawable.ic_baseline_download_24
                else R.drawable.ic_action_description
            )
            val picked = select.has(row.id.toString())
            holder.name.text = (if (picked) "✓ " else "") + row.name
            holder.itemView.setOnClickListener {
                if (select.active) select.toggle(row.id.toString()) else onOpen(row)
            }
            holder.more.setOnClickListener { onMenu(row) }
            holder.itemView.setOnLongClickListener {
                if (select.active) select.toggle(row.id.toString()) else select.enter(row.id.toString())
                true
            }
        }

        private fun bindBuiltin(holder: BuiltinHolder, row: NbDownloader.Task) {
            holder.name.text = row.name
            val percent = if (row.totalBytes > 0) {
                (row.doneBytes * 100L / row.totalBytes).coerceIn(0L, 100L).toString() + "%"
            } else {
                formatSize(row.doneBytes)
            }
            val speed = if (row.speed > 0L) " · " + io.nekohasekai.sagernet.nobody.core.NbFmt.compactSize(row.speed) + "/s" else ""
            val base = when (row.status) {
                NbDownloader.RUNNING -> "下载中 " + percent
                NbDownloader.WAITING -> "排队中"
                NbDownloader.DONE -> "已完成 " + formatSize(if (row.totalBytes > 0) row.totalBytes else row.doneBytes)
                NbDownloader.FAILED -> "失败" + if (row.error.isBlank()) "" else " · " + row.error
                NbDownloader.PAUSED -> "已暂停 " + percent + " · 点按继续"
                else -> "已取消"
            }
            val retry = if (row.tries > 0) " · 重试 " + row.tries else ""
            val check = if (row.status == NbDownloader.DONE && row.verify.isNotBlank()) " · " + row.verify else ""
            val amount = if (row.totalBytes > 0) {
                " · " + formatSize(row.doneBytes) + " / " + formatSize(row.totalBytes)
            } else {
                " · " + formatSize(row.doneBytes)
            }
            holder.meta.text = base + amount + speed + retry + check
            holder.progress?.let { bar ->
                when (row.status) {
                    NbDownloader.RUNNING, NbDownloader.WAITING, NbDownloader.PAUSED -> {
                        bar.visibility = View.VISIBLE
                        val value = if (row.totalBytes > 0) {
                            (row.doneBytes * 100L / row.totalBytes).coerceIn(0L, 100L).toInt()
                        } else {
                            0
                        }
                        bar.isIndeterminate = row.totalBytes <= 0
                        if (row.totalBytes > 0) bar.progress = value
                    }
                    else -> {
                        bar.isIndeterminate = false
                        bar.visibility = View.GONE
                    }
                }
            }
            holder.icon.setImageResource(
                if (row.status == NbDownloader.RUNNING) R.drawable.ic_baseline_download_24
                else R.drawable.ic_action_description
            )
            io.nekohasekai.sagernet.nobody.NbBar.tintIcon(
                holder.icon,
                if (row.status == NbDownloader.PAUSED) {
                    io.nekohasekai.sagernet.nobody.NbPalette.accent(this@BrowserDownloadsActivity)
                } else {
                    io.nekohasekai.sagernet.nobody.NbPalette.textSecondary(this@BrowserDownloadsActivity)
                },
            )
            holder.more.let { io.nekohasekai.sagernet.nobody.NbBar.tintIcon(it, io.nekohasekai.sagernet.nobody.NbPalette.textSecondary(this@BrowserDownloadsActivity)) }
            holder.itemView.setOnClickListener {
                when (row.status) {
                    NbDownloader.DONE -> NbDownloader.open(this@BrowserDownloadsActivity, row)
                    NbDownloader.PAUSED -> {
                        NbDownloader.resume(this@BrowserDownloadsActivity, row.id)
                        refresh()
                    }
                    else -> showBuiltinMenu(row)
                }
            }
            holder.more.setOnClickListener { showBuiltinMenu(row) }
            holder.itemView.setOnLongClickListener {
                showBuiltinMenu(row)
                true
            }
        }

        inner class BuiltinHolder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.dl_icon)
            val name: TextView = view.findViewById(R.id.dl_name)
            val meta: TextView = view.findViewById(R.id.dl_meta)
            val more: ImageButton = view.findViewById(R.id.dl_more)
            val progress: android.widget.ProgressBar? = view.findViewById(R.id.dl_progress)
        }

        inner class HeaderHolder(view: View) : RecyclerView.ViewHolder(view) {
            val text: TextView = view as TextView
        }
        inner class RowHolder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.dl_icon)
            val name: TextView = view.findViewById(R.id.dl_name)
            val meta: TextView = view.findViewById(R.id.dl_meta)
            val more: ImageButton = view.findViewById(R.id.dl_more)
            val progress: android.widget.ProgressBar? = view.findViewById(R.id.dl_progress)
        }
    }
}