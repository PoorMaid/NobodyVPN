package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserTabsBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.ui.ThemedActivity

private const val TAB_ROW_TAB = 0

private const val TAB_ROW_GROUP = 1

private data class TabRow(val type: Int, val key: String, val count: Int, val index: Int)

class BrowserTabsActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserTabsBinding
    private lateinit var adapter: TabAdapter
    private val folded = LinkedHashSet<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserTabsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(binding.root)
        folded.clear()
        folded.addAll(BrowserStore.tabGroupFolded.split(",").map { it.trim() }.filter { it.isNotBlank() })
        binding.tabsBack.setOnClickListener { finish() }
        binding.tabsNew.setOnClickListener {
            val tabs = TabStore.load()
            val current = TabStore.activeIndex(tabs.size)
            val group = TabStore.groupOf(tabs.getOrNull(current).orEmpty())
            tabs.add(TabStore.encode(TabStore.TAB_HOME, "", group))
            save(tabs, tabs.size - 1)
            finish()
        }
        binding.tabsMode.setOnClickListener {
            BrowserStore.tabMode = if (BrowserStore.tabMode == "grid") "list" else "grid"
            applyLayout()
        }
        binding.tabsCloseAll.setOnClickListener { confirmCloseAll() }
        adapter = TabAdapter(
            onOpen = { index -> save(TabStore.load(), index); finish() },
            onClose = { index -> closeTab(index) },
            onFold = { key -> toggleFold(key) },
            onCloseGroup = { key -> confirmCloseGroup(key) },
        )
        binding.tabsList.adapter = adapter
        applyLayout()
    }

    private fun applyLayout() {
        val grid = BrowserStore.tabMode == "grid"
        val manager: RecyclerView.LayoutManager = if (grid) GridLayoutManager(this, 2) else LinearLayoutManager(this)
        if (manager is GridLayoutManager) {
            manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int =
                    if (adapter.typeAt(position) == TAB_ROW_GROUP) 2 else 1
            }
        }
        binding.tabsList.layoutManager = manager
        adapter.grid = grid
        rebuild()
    }

    private fun rebuild() {
        val tabs = TabStore.load()
        adapter.submit(buildRows(tabs), tabs)
        binding.tabsCount.text = getString(R.string.nobody_browser_tabs) + " · " + tabs.size
    }

    private fun buildRows(tabs: List<String>): List<TabRow> {
        val rows = ArrayList<TabRow>()
        val order = ArrayList<String>()
        val grouped = LinkedHashMap<String, MutableList<Int>>()
        for (index in tabs.indices) {
            val key = TabStore.effectiveGroup(tabs[index])
            if (!grouped.containsKey(key)) {
                grouped[key] = ArrayList()
                order.add(key)
            }
            grouped[key]?.add(index)
        }
        for (key in order) {
            val indexes = grouped[key] ?: continue
            rows.add(TabRow(TAB_ROW_GROUP, key, indexes.size, -1))
            if (folded.contains(key)) continue
            for (index in indexes) rows.add(TabRow(TAB_ROW_TAB, key, 0, index))
        }
        return rows
    }

    private fun toggleFold(key: String) {
        if (!folded.remove(key)) folded.add(key)
        BrowserStore.tabGroupFolded = folded.joinToString(",")
        rebuild()
    }

    private fun closeTab(index: Int) {
        val tabs = TabStore.load().toMutableList()
        if (index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        if (removed != TabStore.TAB_HOME) {
            BrowserRecent.push(TabStore.urlOf(removed), TabStore.titleOf(removed), TabStore.groupOf(removed))
        }
        if (tabs.isEmpty() && BrowserStore.tabZeroNew) tabs.add(TabStore.TAB_HOME)
        val active = TabStore.activeIndex(tabs.size)
        save(tabs, active)
        rebuild()
        if (BrowserStore.closeUndo) NbUi.toast(this, getString(R.string.nobody_browser_tab_closed))
    }

    private fun confirmCloseGroup(key: String) {
        val tabs = TabStore.load()
        val count = tabs.count { TabStore.effectiveGroup(it) == key }
        if (count <= 0) return
        MaterialAlertDialogBuilder(this)
            .setTitle(TabStore.groupLabel(key))
            .setMessage("关闭该组 " + count + " 个标签？")
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ -> closeGroup(key) }
            .show()
    }

    private fun closeGroup(key: String) {
        val tabs = TabStore.load()
        val keep = ArrayList<String>()
        val activeUrl = tabs.getOrNull(TabStore.activeIndex(tabs.size))?.let { TabStore.urlOf(it) }
        for (raw in tabs) {
            if (TabStore.effectiveGroup(raw) == key) {
                if (raw != TabStore.TAB_HOME) {
                    BrowserRecent.push(TabStore.urlOf(raw), TabStore.titleOf(raw), TabStore.groupOf(raw))
                }
                continue
            }
            keep.add(raw)
        }
        if (keep.isEmpty() && BrowserStore.tabZeroNew) keep.add(TabStore.TAB_HOME)
        var active = keep.indexOfFirst { activeUrl != null && TabStore.urlOf(it) == activeUrl }
        if (active < 0) active = 0
        save(keep, active)
        rebuild()
        NbUi.toast(this, "已关闭 " + TabStore.groupLabel(key))
    }

    private fun confirmCloseAll() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_close_all)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                for (raw in TabStore.load()) {
                    if (raw != TabStore.TAB_HOME) {
                        BrowserRecent.push(TabStore.urlOf(raw), TabStore.titleOf(raw), TabStore.groupOf(raw))
                    }
                }
                save(listOf(TabStore.TAB_HOME), 0)
                finish()
            }
            .show()
    }

    private fun save(tabs: List<String>, active: Int) {
        TabStore.save(tabs, active)
    }

    private inner class TabAdapter(
        private val onOpen: (Int) -> Unit,
        private val onClose: (Int) -> Unit,
        private val onFold: (String) -> Unit,
        private val onCloseGroup: (String) -> Unit,
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val rows = ArrayList<TabRow>()
        private var tabs: List<String> = emptyList()
        var grid: Boolean = true

        fun submit(list: List<TabRow>, source: List<String>) {
            rows.clear()
            rows.addAll(list)
            tabs = source
            notifyDataSetChanged()
        }

        fun typeAt(position: Int): Int = rows.getOrNull(position)?.type ?: TAB_ROW_TAB

        override fun getItemCount(): Int = rows.size

        override fun getItemViewType(position: Int): Int = typeAt(position)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            if (viewType == TAB_ROW_GROUP) {
                val view = LayoutInflater.from(parent.context).inflate(R.layout.item_nobody_tab_group, parent, false)
                return GroupHolder(view)
            }
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_nobody_tab, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = rows[position]
            if (holder is GroupHolder) {
                holder.title.text = TabStore.groupLabel(row.key)
                holder.count.text = row.count.toString()
                holder.arrow.rotation = if (isFolded(row.key)) 0f else 90f
                holder.itemView.setOnClickListener { onFold(row.key) }
                holder.itemView.setOnLongClickListener {
                    renameGroup(row.key)
                    true
                }
                holder.close.setOnClickListener { onCloseGroup(row.key) }
                return
            }
            if (holder !is Holder) return
            val raw = tabs.getOrNull(row.index) ?: return
            val url = TabStore.urlOf(raw)
            val title = TabStore.titleOf(raw)
            holder.title.text = title.ifBlank { url }
            holder.host.text = if (url == TabStore.TAB_HOME) getString(R.string.nobody_browser_start_title) else BrowserIcons.host(url)
            holder.itemView.setOnClickListener { onOpen(row.index) }
            holder.close.setOnClickListener { onClose(row.index) }
            holder.itemView.alpha = if (row.index == TabStore.activeIndex(itemCount)) 1f else 0.72f
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(R.id.tab_title)
            val host: TextView = view.findViewById(R.id.tab_host)
            val close: ImageButton = view.findViewById(R.id.tab_close)
        }

        inner class GroupHolder(view: View) : RecyclerView.ViewHolder(view) {
            val arrow: ImageView = view.findViewById(R.id.group_arrow)
            val title: TextView = view.findViewById(R.id.group_title)
            val count: TextView = view.findViewById(R.id.group_count)
            val close: ImageButton = view.findViewById(R.id.group_close)
        }
    }

    private fun renameGroup(key: String) {
        val input = android.widget.EditText(this)
        input.setText(TabStore.renameOf(key))
        input.setHint(TabStore.groupLabel(key))
        input.setSingleLine(true)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val wrap = android.widget.FrameLayout(this)
        wrap.setPadding(pad, pad / 2, pad, 0)
        wrap.addView(input)
        MaterialAlertDialogBuilder(this)
            .setTitle("给这组起个名字")
            .setView(wrap)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton("恢复默认") { _, _ ->
                TabStore.renameGroup(key, "")
                rebuild()
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                TabStore.renameGroup(key, input.text.toString().trim())
                rebuild()
            }
            .show()
    }

    private fun isFolded(key: String): Boolean = folded.contains(key)

    companion object {
        fun open(context: android.content.Context) {
            val intent = Intent(context, BrowserTabsActivity::class.java)
            if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}

object TabStore {

    const val TAB_HOME = "about:blank#nobody_home"

    const val GROUP_HOME = "auto:home"

    private const val GROUP_PREFIX = "auto:"

    fun load(): MutableList<String> {
        val source = if (NbPrivacy.isActive()) BrowserStore.privacyTabList() else BrowserStore.tabs()
        val list = source.toMutableList()
        if (list.isEmpty()) list.add(TAB_HOME)
        return list
    }

    fun activeIndex(size: Int): Int {
        val raw = if (NbPrivacy.isActive()) BrowserStore.privacyActiveTab else BrowserStore.activeTab
        return raw.coerceIn(0, (size - 1).coerceAtLeast(0))
    }

    fun save(tabs: List<String>, active: Int) {
        val index = active.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
        if (NbPrivacy.isActive()) {
            BrowserStore.savePrivacyTabs(tabs)
            BrowserStore.privacyActiveTab = index
        } else {
            BrowserStore.saveTabs(tabs)
            BrowserStore.activeTab = index
        }
    }

    fun urlOf(raw: String): String = raw.substringBefore("\t", raw)

    fun titleOf(raw: String): String {
        val parts = raw.split("\t")
        return if (parts.size > 1) parts[1] else ""
    }

    fun groupOf(raw: String): String {
        val parts = raw.split("\t")
        return if (parts.size > 2) parts[2] else ""
    }

    fun encode(url: String, title: String, group: String = ""): String {
        val safeTitle = title.replace("\t", " ")
        if (group.isBlank()) return url + "\t" + safeTitle
        return url + "\t" + safeTitle + "\t" + group.replace("\t", " ")
    }

    fun withGroup(raw: String, group: String): String = encode(urlOf(raw), titleOf(raw), group)

    fun autoGroup(url: String): String {
        if (url.isBlank() || url == TAB_HOME) return GROUP_HOME
        val host = BrowserIcons.host(url).lowercase()
        if (host.isBlank()) return "auto:other"
        return GROUP_PREFIX + host.removePrefix("www.")
    }

    fun effectiveGroup(raw: String): String {
        val manual = groupOf(raw)
        if (manual.isNotBlank()) return manual
        return autoGroup(urlOf(raw))
    }

    private fun names(): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        val raw = BrowserStore.tabGroupNames
        if (raw.isBlank()) return map
        for (part in raw.split(";")) {
            if (part.isBlank()) continue
            val index = part.indexOf('=')
            if (index <= 0) continue
            map[part.substring(0, index)] = part.substring(index + 1)
        }
        return map
    }

    fun renameOf(key: String): String = names()[key].orEmpty()

    fun renameGroup(key: String, name: String) {
        val map = names()
        if (name.isBlank()) map.remove(key) else map[key] = name.replace(";", " ").replace("=", " ")
        val builder = StringBuilder()
        for ((k, v) in map) {
            if (builder.isNotEmpty()) builder.append(';')
            builder.append(k).append('=').append(v)
        }
        BrowserStore.tabGroupNames = builder.toString()
    }

    fun groupLabel(key: String): String {
        val custom = renameOf(key)
        if (custom.isNotBlank()) return custom
        if (key == GROUP_HOME) return "起始页"
        if (key.startsWith(GROUP_PREFIX)) return key.removePrefix(GROUP_PREFIX)
        return key
    }
}