package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserLibraryBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserLibraryActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserLibraryBinding
    private lateinit var adapter: EntryAdapter
    private var mode = MODE_HISTORY
    private var groupId = ""
    private var selecting = false
    private var query = ""

    private val timeFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserLibraryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(binding.root)
        mode = intent.getIntExtra(EXTRA_MODE, MODE_HISTORY)
        binding.libTitle.text = getString(
            if (mode == MODE_HISTORY) R.string.nobody_browser_history else R.string.nobody_browser_bookmarks
        )
        binding.groupBar.visibility = if (mode == MODE_BOOKMARKS) View.VISIBLE else View.GONE
        binding.batchMove.visibility = if (mode == MODE_BOOKMARKS) View.VISIBLE else View.GONE
        binding.btnLibBack.setOnClickListener { finish() }
        binding.btnLibAction.setOnClickListener {
            if (mode == MODE_HISTORY && !selecting) {
                showClearRanges()
            } else {
                toggleSelecting()
            }
        }
        binding.btnLibAction.setOnLongClickListener {
            if (mode == MODE_BOOKMARKS) {
                showGroupManager()
                true
            } else false
        }
        binding.libSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim()?.lowercase() ?: ""
                refresh()
            }
        })
        adapter = EntryAdapter(
            onClick = { row ->
                if (selecting) {
                    adapter.toggle(row.id)
                } else {
                    BrowserActivity.open(this, row.url)
                }
            },
            onLongClick = { row ->
                if (!selecting) {
                    toggleSelecting()
                }
                adapter.toggle(row.id)
            },
            onToggleHeader = { host ->
                adapter.toggleFold(host)
                refresh()
            },
        )
        binding.libList.layoutManager = LinearLayoutManager(this)
        binding.libList.adapter = adapter
        binding.batchDelete.setOnClickListener { deleteSelected() }
        binding.batchMove.setOnClickListener { moveSelected() }
        binding.batchCount.setOnClickListener { toggleSelecting() }
        refresh()
    }

    private fun toggleSelecting() {
        selecting = !selecting
        adapter.selecting = selecting
        binding.batchBar.visibility = if (selecting) View.VISIBLE else View.GONE
        binding.btnLibAction.text = getString(
            if (selecting) R.string.nobody_browser_cancel else R.string.nobody_browser_select
        )
        if (!selecting) adapter.clearSelection()
        updateBatchCount()
    }

    private fun updateBatchCount() {
        binding.batchCount.text = getString(R.string.nobody_browser_selected_count, adapter.selected.size)
    }

    private fun refresh() {
        if (mode == MODE_HISTORY) {
            val rows = buildHistoryRows()
            adapter.submit(rows)
            binding.libList.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
        } else {
            val groups = BrowserStore.groups()
            renderGroupChips(groups)
            val list = BrowserStore.bookmarks()
                .filter { groupId.isBlank() || it.groupId == groupId }
                .filter { query.isBlank() || it.title.lowercase().contains(query) || it.url.lowercase().contains(query) }
                .map { LibRow(it.id, it.title.ifBlank { it.url }, it.url, it.at) }
            adapter.submit(list)
            binding.libList.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        }
        updateBatchCount()
    }

    private fun buildHistoryRows(): List<Any> {
        val matched = BrowserStore.history()
            .filter { query.isBlank() || it.title.lowercase().contains(query) || it.url.lowercase().contains(query) }
        val byHost = LinkedHashMap<String, MutableList<LibRow>>()
        for (entry in matched) {
            val host = BrowserUrl.hostOf(entry.url).ifBlank { entry.url }
            val row = LibRow(entry.id, entry.title.ifBlank { entry.url }, entry.url, entry.at)
            byHost.getOrPut(host) { ArrayList() }.add(row)
        }
        val rows = ArrayList<Any>()
        for ((host, items) in byHost) {
            rows.add(HostHeader(host, items.size, adapter.isFolded(host)))
            if (!adapter.isFolded(host)) rows.addAll(items)
        }
        return rows
    }

    private fun renderGroupChips(groups: List<BookmarkGroup>) {
        binding.groupRow.removeAllViews()
        val allChip = chip(getString(R.string.nobody_browser_group_all), groupId.isBlank())
        allChip.setOnClickListener {
            groupId = ""
            refresh()
        }
        binding.groupRow.addView(allChip)
        for (group in groups) {
            val view = chip(group.name, group.id == groupId)
            view.setOnClickListener {
                groupId = group.id
                refresh()
            }
            view.setOnLongClickListener {
                editGroup(group)
                true
            }
            binding.groupRow.addView(view)
        }
        val add = chip("＋", false)
        add.setOnClickListener {
            addGroup()
        }
        binding.groupRow.addView(add)
    }

    private fun chip(text: String, active: Boolean): MaterialButton {
        val button = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
        button.text = text
        button.textSize = 13f
        button.isAllCaps = false
        button.minWidth = 0
        button.minimumHeight = 0
        if (active) {
            button.backgroundTintList = android.content.res.ColorStateList.valueOf(NbPalette.accent(this))
            button.setTextColor(android.graphics.Color.parseColor("#101010"))
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            (34 * resources.displayMetrics.density).toInt(),
        )
        params.marginEnd = (6 * resources.displayMetrics.density).toInt()
        button.layoutParams = params
        return button
    }

    private fun addGroup() {
        val input = EditText(this).apply {
            hint = getString(R.string.nobody_browser_group_name)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_group_add)
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val group = BrowserStore.addGroup(input.text.toString())
                if (group == null) {
                    NbUi.toast(this, getString(R.string.nobody_browser_group_invalid))
                } else {
                    groupId = group.id
                    refresh()
                }
            }
            .show()
    }

    private fun editGroup(group: BookmarkGroup) {
        val input = EditText(this).apply {
            setText(group.name)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_group_edit)
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.nobody_browser_delete) { _, _ ->
                if (group.id == BrowserDefaults.GROUP_DEFAULT) {
                    NbUi.toast(this, getString(R.string.nobody_browser_group_default_keep))
                } else {
                    BrowserStore.removeGroup(group.id)
                    if (groupId == group.id) groupId = ""
                    refresh()
                }
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                BrowserStore.renameGroup(group.id, input.text.toString().trim().ifBlank { group.name })
                refresh()
            }
            .show()
    }

    private fun showGroupManager() {
        val groups = BrowserStore.groups()
        val names = groups.map { it.name }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_group_manage)
            .setItems(names) { _, which -> editGroup(groups[which]) }
            .setNeutralButton(R.string.nobody_browser_group_add) { _, _ -> addGroup() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showClearRanges() {
        val labels = arrayOf(
            getString(R.string.nobody_browser_clear_10m),
            getString(R.string.nobody_browser_clear_30m),
            getString(R.string.nobody_browser_clear_1h),
            getString(R.string.nobody_browser_clear_1d),
            getString(R.string.nobody_browser_clear_3d),
            getString(R.string.nobody_browser_clear_7d),
            getString(R.string.nobody_browser_clear_30d),
            getString(R.string.nobody_browser_clear_all),
        )
        val spans = longArrayOf(
            10 * 60_000L,
            30 * 60_000L,
            60 * 60_000L,
            24 * 60 * 60_000L,
            3 * 24 * 60 * 60_000L,
            7 * 24 * 60 * 60_000L,
            30 * 24 * 60 * 60_000L,
            -1L,
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_clear_title)
            .setItems(labels) { _, which ->
                val span = spans[which]
                if (span < 0) {
                    BrowserStore.saveHistory(emptyList())
                } else {
                    BrowserStore.clearHistoryBefore(System.currentTimeMillis() - span)
                }
                refresh()
                NbUi.toast(this, getString(R.string.nobody_browser_cleared))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun deleteSelected() {
        val ids = adapter.selected.toSet()
        if (ids.isEmpty()) {
            NbUi.toast(this, getString(R.string.nobody_browser_nothing_selected))
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_delete)
            .setMessage(getString(R.string.nobody_browser_delete_confirm, ids.size))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (mode == MODE_HISTORY) BrowserStore.deleteHistory(ids) else BrowserStore.deleteBookmarks(ids)
                toggleSelecting()
                refresh()
            }
            .show()
    }

    private fun moveSelected() {
        val ids = adapter.selected.toSet()
        if (ids.isEmpty()) {
            NbUi.toast(this, getString(R.string.nobody_browser_nothing_selected))
            return
        }
        val groups = BrowserStore.groups()
        val names = groups.map { it.name }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_move_group)
            .setItems(names) { _, which ->
                BrowserStore.moveBookmarks(ids, groups[which].id)
                toggleSelecting()
                refresh()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    data class LibRow(val id: String, val title: String, val url: String, val time: Long)

    data class HostHeader(val host: String, val count: Int, val folded: Boolean)

    inner class EntryAdapter(
        private val onClick: (LibRow) -> Unit,
        private val onLongClick: (LibRow) -> Unit,
        private val onToggleHeader: (String) -> Unit,
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val rows = ArrayList<Any>()
        private val foldedHosts = LinkedHashSet<String>()
        val selected = LinkedHashSet<String>()

        var selecting: Boolean = false
            set(value) {
                field = value
                notifyDataSetChanged()
            }

        fun submit(list: List<Any>) {
            rows.clear()
            rows.addAll(list)
            selected.clear()
            notifyDataSetChanged()
        }

        fun isFolded(host: String): Boolean = host in foldedHosts

        fun toggleFold(host: String) {
            if (foldedHosts.contains(host)) foldedHosts.remove(host) else foldedHosts.add(host)
        }

        fun toggle(id: String) {
            if (selected.contains(id)) selected.remove(id) else selected.add(id)
            notifyDataSetChanged()
            updateBatchCount()
        }

        fun clearSelection() {
            selected.clear()
            notifyDataSetChanged()
            updateBatchCount()
        }

        override fun getItemViewType(position: Int): Int =
            if (rows[position] is HostHeader) TYPE_HEADER else TYPE_ITEM

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            if (viewType == TYPE_HEADER) {
                val view = inflater.inflate(R.layout.item_nobody_download_header, parent, false)
                return HeaderHolder(view)
            }
            val view = inflater.inflate(R.layout.item_nobody_browser_entry, parent, false)
            return Holder(view)
        }

        override fun getItemCount(): Int = rows.size

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = rows[position]
            if (holder is HeaderHolder) {
                val header = row as HostHeader
                holder.text.text = (if (header.folded) "▸ " else "▾ ") + header.host + " · " + header.count + " 条"
                holder.itemView.setOnClickListener { onToggleHeader(header.host) }
                return
            }
            val entry = row as LibRow
            val entryHolder = holder as Holder
            entryHolder.title.text = entry.title
            entryHolder.url.text = entry.url
            entryHolder.time.text = timeFormat.format(Date(entry.time))
            entryHolder.check.visibility = if (selecting) View.VISIBLE else View.GONE
            entryHolder.check.isChecked = selected.contains(entry.id)
            entryHolder.itemView.setOnClickListener { onClick(entry) }
            entryHolder.itemView.setOnLongClickListener {
                onLongClick(entry)
                true
            }
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(R.id.entry_title)
            val url: TextView = view.findViewById(R.id.entry_url)
            val time: TextView = view.findViewById(R.id.entry_time)
            val check: CheckBox = view.findViewById(R.id.entry_check)
        }

        inner class HeaderHolder(view: View) : RecyclerView.ViewHolder(view) {
            val text: TextView = view.findViewById(R.id.dl_header)
        }

        companion object {
            const val TYPE_ITEM = 0
            const val TYPE_HEADER = 1
        }
    }

    companion object {
        const val EXTRA_MODE = "browser_lib_mode"
        const val MODE_HISTORY = 0
        const val MODE_BOOKMARKS = 1
    }
}