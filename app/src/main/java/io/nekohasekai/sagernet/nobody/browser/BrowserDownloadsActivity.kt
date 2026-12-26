package io.nekohasekai.sagernet.nobody.browser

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
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserDownloadsActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserDownloadsBinding
    private lateinit var adapter: DownloadAdapter

    private val dayFormat = SimpleDateFormat("yyyy年M月d日", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserDownloadsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(binding.root)
        binding.btnDlBack.setOnClickListener { finish() }
        binding.btnDlClose.setOnClickListener { finish() }
        binding.btnDlSettings.setOnClickListener {
            startActivity(Intent(this, BrowserSettingsActivity::class.java))
        }
        adapter = DownloadAdapter(
            onOpen = { item -> openDownload(item) },
            onMenu = { item -> showMenu(item) },
        )
        binding.dlList.layoutManager = LinearLayoutManager(this)
        binding.dlList.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val items = load()
        adapter.submit(items)
        val root = Environment.getExternalStorageDirectory()
        val usable = runCatching { root.usableSpace }.getOrDefault(0L)
        val total = runCatching { root.totalSpace }.getOrDefault(0L)
        binding.dlUsage.text = getString(
            R.string.nobody_browser_download_usage,
            formatSize(items.sumOf { it.size }),
            formatSize(usable),
        )
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024 && index < units.size - 1) {
            value /= 1024
            index++
        }
        return if (index == 0) "${bytes} B" else String.format(Locale.getDefault(), "%.2f %s", value, units[index])
    }

    data class DownloadItem(
        val id: Long,
        val name: String,
        val size: Long,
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
            val cursor = manager.query(
                DownloadManager.Query().setSortingOrder(DownloadManager.Query.SORT_BY_DATE_DESCENDING)
            )
            cursor?.use { c ->
                val idxId = cursor.getColumnIndex(DownloadManager.COLUMN_ID)
                val idxTitle = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE)
                val idxSize = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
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
        return list
    }

    private fun openDownload(item: DownloadItem) {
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
        val actions = arrayListOf(
            NbSheet.Action(getString(R.string.nobody_browser_share)) { shareDownload(item) },
            NbSheet.Action(getString(R.string.nobody_browser_rename)) { renameDownload(item) },
            NbSheet.Action(getString(R.string.nobody_browser_copy_link)) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("url", item.uri))
                NbUi.toast(this, getString(R.string.nobody_browser_link_copied))
            },
            NbSheet.Action(getString(R.string.nobody_browser_open_with), 0) { openDownload(item) },
            NbSheet.Action(getString(R.string.nobody_browser_delete), 0, danger = true) { deleteDownload(item) },
        )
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

        fun submit(items: List<DownloadItem>) {
            rows.clear()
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

        override fun getItemViewType(position: Int): Int = if (rows[position] is String) 1 else 0

        override fun getItemCount(): Int = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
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
                holder.view.text = row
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
            holder.meta.text = if (row.host.isBlank()) statusText else "$statusText · ${row.host}"
            holder.icon.setImageResource(
                if (row.status == DownloadManager.STATUS_RUNNING) R.drawable.ic_baseline_download_24
                else R.drawable.ic_action_description
            )
            holder.itemView.setOnClickListener { onOpen(row) }
            holder.more.setOnClickListener { onMenu(row) }
            holder.itemView.setOnLongClickListener {
                onMenu(row)
                true
            }
        }

        inner class HeaderHolder(val view: TextView) : RecyclerView.ViewHolder(view)
        inner class RowHolder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.dl_icon)
            val name: TextView = view.findViewById(R.id.dl_name)
            val meta: TextView = view.findViewById(R.id.dl_meta)
            val more: ImageButton = view.findViewById(R.id.dl_more)
        }
    }
}