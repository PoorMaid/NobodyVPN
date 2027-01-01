package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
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
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.ui.ThemedActivity

private const val ROW_TAB = 0

private const val ROW_GROUP = 1

private data class TabRow(val type: Int, val key: String, val count: Int, val index: Int)

class BrowserTabsActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserTabsBinding
    private lateinit var adapter: TabAdapter
    private val folded = LinkedHashSet<String>()
    private val selected = LinkedHashSet<Int>()
    private var selecting = false
    private var query = ""
    private var tabs: MutableList<String> = ArrayList()
    private var rows: List<TabRow> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserTabsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        folded.clear()
        folded.addAll(BrowserStore.tabGroupFolded.split(",").map { it.trim() }.filter { it.isNotBlank() })
        binding.tabsBack.setOnClickListener { finish() }
        binding.tabsNew.setOnClickListener {
            newTab(TabStore.TAB_HOME, TabStore.groupOf(tabs.getOrNull(TabStore.activeIndex(tabs.size)).orEmpty()))
            finish()
        }
        binding.tabsMode.setOnClickListener {
            BrowserStore.tabMode = if (BrowserStore.tabMode == "grid") "list" else "grid"
            applyLayout()
        }
        binding.tabsMore.setOnClickListener { showMore() }
        binding.tabsSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                rebuild()
            }
        })
        binding.tabsActClose.setOnClickListener { closeSelected() }
        binding.tabsActGroup.setOnClickListener { groupSelected() }
        binding.tabsActBookmark.setOnClickListener { bookmarkSelected() }
        adapter = TabAdapter()
        binding.tabsList.adapter = adapter
        applyLayout()
    }

    override fun onResume() {
        super.onResume()
        rebuild()
    }

    private fun applyLayout() {
        val grid = BrowserStore.tabMode == "grid"
        val manager: RecyclerView.LayoutManager =
            if (grid) GridLayoutManager(this, 2) else LinearLayoutManager(this)
        if (manager is GridLayoutManager) {
            manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int =
                    if (rows.getOrNull(position)?.type == ROW_GROUP) 2 else 1
            }
        }
        binding.tabsList.layoutManager = manager
        rebuild()
    }

    private fun rebuild() {
        tabs = TabStore.load()
        selected.retainAll(tabs.indices.toSet())
        rows = buildRows(tabs)
        adapter.submit(rows, tabs)
        binding.tabsCount.text = if (query.isNotBlank()) {
            "搜索 · " + rows.count { it.type == ROW_TAB } + " 个匹配"
        } else {
            getString(R.string.nobody_browser_tabs) + " · " + tabs.size
        }
        binding.tabsActions.visibility = if (selecting) View.VISIBLE else View.GONE
        binding.tabsActClose.text = getString(R.string.nobody_browser_tabs_close_sel) + " " + selected.size
    }

    private fun buildRows(source: List<String>): List<TabRow> {
        val keyword = query.lowercase()
        val pinned = ArrayList<Int>()
        val grouped = LinkedHashMap<String, MutableList<Int>>()
        for (index in source.indices) {
            val raw = source[index]
            if (keyword.isNotEmpty()) {
                val title = TabStore.titleOf(raw).lowercase()
                val url = TabStore.urlOf(raw).lowercase()
                if (!title.contains(keyword) && !url.contains(keyword)) continue
            }
            if (TabStore.isPinned(raw)) {
                pinned.add(index)
                continue
            }
            val key = TabStore.effectiveGroup(raw)
            grouped.getOrPut(key) { ArrayList() }.add(index)
        }
        val out = ArrayList<TabRow>()
        if (pinned.isNotEmpty()) {
            out.add(TabRow(ROW_GROUP, TabStore.GROUP_PINNED, pinned.size, -1))
            if (!isFolded(TabStore.GROUP_PINNED)) {
                for (index in pinned) out.add(TabRow(ROW_TAB, TabStore.GROUP_PINNED, 0, index))
            }
        }
        for ((key, indexes) in grouped) {
            out.add(TabRow(ROW_GROUP, key, indexes.size, -1))
            if (isFolded(key)) continue
            for (index in indexes) out.add(TabRow(ROW_TAB, key, 0, index))
        }
        return out
    }

    private fun isFolded(key: String): Boolean = folded.contains(key)

    private fun toggleFold(key: String) {
        if (!folded.remove(key)) folded.add(key)
        BrowserStore.tabGroupFolded = folded.joinToString(",")
        rebuild()
    }

    private fun newTab(url: String, group: String) {
        val list = tabs.toMutableList()
        list.add(TabStore.encode(url, "", group))
        TabStore.save(list, list.size - 1)
    }

    private fun openTab(index: Int) {
        val list = TabStore.load()
        if (index !in list.indices) return
        TabStore.save(list, index)
        finish()
    }

    private fun closeTab(index: Int) {
        val list = tabs.toMutableList()
        if (index !in list.indices) return
        val removed = list.removeAt(index)
        if (removed != TabStore.TAB_HOME) {
            BrowserRecent.push(TabStore.urlOf(removed), TabStore.titleOf(removed), TabStore.groupOf(removed))
        }
        if (list.isEmpty() && BrowserStore.tabZeroNew) list.add(TabStore.TAB_HOME)
        TabStore.save(list, TabStore.activeIndex(list.size))
        rebuild()
        if (BrowserStore.closeUndo) NbUi.toast(this, getString(R.string.nobody_browser_tab_closed))
    }

    private fun showMore() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(
            NbSheet.Action("打开新的标签页", R.drawable.ic_nobody_add_24) {
                newTab(TabStore.TAB_HOME, TabStore.groupOf(tabs.getOrNull(TabStore.activeIndex(tabs.size)).orEmpty()))
                finish()
            },
        )
        actions.add(
            NbSheet.Action("打开新的无痕标签页", R.drawable.ic_action_lock) {
                openPrivateTab()
            },
        )
        actions.add(
            NbSheet.Action("新标签页分组", R.drawable.ic_baseline_layers_24) { createGroup() },
        )
        actions.add(
            NbSheet.Action(if (selecting) "退出选择模式" else "选择标签页", R.drawable.ic_baseline_favorite_24) {
                selecting = !selecting
                if (!selecting) selected.clear()
                rebuild()
            },
        )
        actions.add(
            NbSheet.Action("关闭所有标签页", R.drawable.ic_navigation_close, danger = true) { confirmCloseAll() },
        )
        actions.add(
            NbSheet.Action("删除浏览数据", R.drawable.ic_nobody_delete, danger = true) { confirmWipe() },
        )
        actions.add(
            NbSheet.Action("浏览器设置", R.drawable.ic_action_settings) {
                startActivity(Intent(this, BrowserSettingsActivity::class.java))
            },
        )
        NbSheet.showMenu(this, "标签页", "共 " + tabs.size + " 个，分组按站点自动归类", actions)
    }

    private fun openPrivateTab() {
        val intent = Intent(this, BrowserActivity::class.java)
        intent.putExtra(BrowserActivity.EXTRA_PRIVATE, true)
        intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        startActivity(intent)
        finish()
    }

    private fun createGroup() {
        val key = TabStore.newGroupKey()
        TabStore.renameGroup(key, "新分组")
        newTab(TabStore.TAB_HOME, key)
        folded.remove(key)
        rebuild()
        NbUi.toast(this, "已新建分组，长按分组头可改名换色")
    }

    private fun showGroupMenu(key: String) {
        val count = tabs.count { TabStore.effectiveGroup(it) == key }
        val actions = arrayListOf<NbSheet.Action>()
        if (key != TabStore.GROUP_PINNED) {
            actions.add(NbSheet.Action("重命名分组", R.drawable.ic_nobody_edit_24) { renameGroup(key) })
            actions.add(NbSheet.Action("换颜色", R.drawable.ic_baseline_color_lens_24) { pickColor(key) })
            if (TabStore.isManualGroup(key)) {
                actions.add(
                    NbSheet.Action("取消分组", R.drawable.ic_baseline_layers_24) {
                        val list = tabs.toMutableList()
                        val moved = TabStore.ungroup(list, key)
                        TabStore.save(list, TabStore.activeIndex(list.size))
                        rebuild()
                        NbUi.toast(this, "已取消分组，移动 " + moved + " 个")
                    },
                )
            }
            actions.add(
                NbSheet.Action("关闭该组 " + count + " 个", R.drawable.ic_navigation_close, danger = true) {
                    confirmCloseGroup(key)
                },
            )
        } else {
            actions.add(
                NbSheet.Action("全部取消固定", R.drawable.ic_baseline_push_pin_24) {
                    BrowserStore.tabPinned = ""
                    rebuild()
                },
            )
        }
        NbSheet.showMenu(this, TabStore.groupLabel(key), count.toString() + " 个标签页", actions)
    }

    private fun showTabMenu(index: Int) {
        val raw = tabs.getOrNull(index) ?: return
        val url = TabStore.urlOf(raw)
        val title = TabStore.titleOf(raw)
        val isHome = url == TabStore.TAB_HOME
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("打开", R.drawable.ic_nobody_open_in_new_24, emphasized = true) { openTab(index) })
        if (!isHome) {
            actions.add(
                NbSheet.Action("生成二维码", R.drawable.ic_baseline_qrcode_24) {
                    BrowserQr.show(this, title.ifBlank { BrowserIcons.host(url) }, url)
                },
            )
            actions.add(
                NbSheet.Action("向分组添加标签页", R.drawable.ic_baseline_layers_24) { moveToGroup(index) },
            )
            actions.add(
                NbSheet.Action("添加到书签", R.drawable.ic_nobody_star) {
                    val ok = BrowserStore.addBookmark(title.ifBlank { BrowserIcons.host(url) }, url)
                    NbUi.toast(this, if (ok) "已收藏" else "这个页面已经在书签里")
                },
            )
            actions.add(
                NbSheet.Action("分享", R.drawable.ic_social_share) {
                    val intent = Intent(Intent.ACTION_SEND)
                    intent.type = "text/plain"
                    intent.putExtra(Intent.EXTRA_TEXT, url)
                    startActivity(Intent.createChooser(intent, "分享链接"))
                },
            )
            actions.add(
                NbSheet.Action("复制链接", R.drawable.ic_baseline_link_24) {
                    BrowserClip.copy(this, url)
                    NbUi.toast(this, getString(R.string.nobody_browser_link_copied))
                },
            )
            val pinned = TabStore.isPinned(raw)
            actions.add(
                NbSheet.Action(if (pinned) "取消固定" else "固定标签页", R.drawable.ic_baseline_push_pin_24) {
                    TabStore.setPinned(raw, !pinned)
                    folded.remove(TabStore.GROUP_PINNED)
                    rebuild()
                    NbUi.toast(this, if (pinned) "已取消固定" else "已固定到顶部")
                },
            )
            val muted = TabStore.isMuted(url)
            actions.add(
                NbSheet.Action(if (muted) "取消该站静音" else "将单个网站静音", R.drawable.ic_nobody_volume_off_24) {
                    TabStore.setMuted(url, !muted)
                    NbUi.toast(this, if (muted) "已取消静音，刷新页面后生效" else "已静音该站，刷新页面后生效")
                },
            )
        }
        actions.add(
            NbSheet.Action(if (selecting) "取消选择" else "选择标签页", R.drawable.ic_baseline_favorite_24) {
                selecting = true
                if (!selected.remove(index)) selected.add(index)
                rebuild()
            },
        )
        actions.add(
            NbSheet.Action("关闭标签页", R.drawable.ic_navigation_close, danger = true) { closeTab(index) },
        )
        val subtitle = if (isHome) getString(R.string.nobody_browser_start_title) else url
        NbSheet.showMenu(this, title.ifBlank { subtitle }, subtitle, actions)
    }

    private fun moveToGroup(index: Int) {
        val keys = LinkedHashSet<String>()
        for (raw in tabs) {
            val key = TabStore.effectiveGroup(raw)
            if (key != TabStore.GROUP_PINNED) keys.add(key)
        }
        val list = keys.toList()
        val labels = list.map { TabStore.groupLabel(it) } + "新建分组…"
        MaterialAlertDialogBuilder(this)
            .setTitle("收进哪个分组")
            .setItems(labels.toTypedArray()) { _, which ->
                val target = if (which >= list.size) TabStore.newGroupKey() else list[which]
                if (which >= list.size) TabStore.renameGroup(target, "新分组")
                val data = tabs.toMutableList()
                data[index] = TabStore.withGroup(data[index], target)
                TabStore.save(data, TabStore.activeIndex(data.size))
                folded.remove(target)
                rebuild()
                NbUi.toast(this, "已放进「" + TabStore.groupLabel(target) + "」")
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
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

    private fun pickColor(key: String) {
        val labels = TabStore.COLORS.indices.map { "颜色 " + (it + 1) }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("分组颜色")
            .setItems(labels) { _, which ->
                TabStore.setColor(key, TabStore.COLORS[which])
                rebuild()
            }
            .setNeutralButton("跟随默认") { _, _ ->
                TabStore.clearColor(key)
                rebuild()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmCloseGroup(key: String) {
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
        val list = tabs.toMutableList()
        val activeUrl = list.getOrNull(TabStore.activeIndex(list.size))?.let { TabStore.urlOf(it) }
        TabStore.closeGroup(list, key)
        if (list.isEmpty() && BrowserStore.tabZeroNew) list.add(TabStore.TAB_HOME)
        var active = list.indexOfFirst { activeUrl != null && TabStore.urlOf(it) == activeUrl }
        if (active < 0) active = 0
        TabStore.save(list, active)
        rebuild()
        NbUi.toast(this, "已关闭 " + TabStore.groupLabel(key))
    }

    private fun confirmCloseAll() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_close_all)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                for (raw in tabs) {
                    if (raw != TabStore.TAB_HOME) {
                        BrowserRecent.push(TabStore.urlOf(raw), TabStore.titleOf(raw), TabStore.groupOf(raw))
                    }
                }
                TabStore.save(listOf(TabStore.TAB_HOME), 0)
                finish()
            }
            .show()
    }

    private fun confirmWipe() {
        MaterialAlertDialogBuilder(this)
            .setTitle("删除浏览数据")
            .setItems(arrayOf("Cookie 与站点数据", "浏览历史", "全部清掉")) { _, which ->
                when (which) {
                    0 -> {
                        wipeCookies()
                        NbUi.toast(this, "Cookie 与站点数据已清")
                    }
                    1 -> {
                        BrowserStore.clearHistoryBefore(System.currentTimeMillis() + 1000)
                        NbUi.toast(this, "浏览历史已清")
                    }
                    else -> {
                        wipeCookies()
                        runCatching { android.webkit.WebViewDatabase.getInstance(this).clearFormData() }
                        runCatching {
                            android.webkit.WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
                        }
                        BrowserStore.clearHistoryBefore(System.currentTimeMillis() + 1000)
                        NbUi.toast(this, "浏览数据已清掉，缓存可到设置里清")
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun wipeCookies() {
        runCatching {
            android.webkit.CookieManager.getInstance().removeAllCookies(null)
            android.webkit.CookieManager.getInstance().flush()
            android.webkit.WebStorage.getInstance().deleteAllData()
        }
    }

    private fun toggleSelect(index: Int) {
        if (!selected.remove(index)) selected.add(index)
        selecting = true
        rebuild()
    }

    private fun selectGroup(key: String) {
        val hit = rows.filter { it.type == ROW_TAB && it.key == key }.map { it.index }
        if (hit.isEmpty()) return
        val all = hit.all { selected.contains(it) }
        if (all) selected.removeAll(hit.toSet()) else selected.addAll(hit)
        selecting = true
        rebuild()
    }

    private fun closeSelected() {
        if (selected.isEmpty()) {
            NbUi.toast(this, "先点几个标签页再关闭")
            return
        }
        val keep = ArrayList<String>()
        for (index in tabs.indices) {
            val raw = tabs[index]
            if (index in selected) {
                if (raw != TabStore.TAB_HOME) {
                    BrowserRecent.push(TabStore.urlOf(raw), TabStore.titleOf(raw), TabStore.groupOf(raw))
                }
                continue
            }
            keep.add(raw)
        }
        if (keep.isEmpty() && BrowserStore.tabZeroNew) keep.add(TabStore.TAB_HOME)
        val count = selected.size
        selected.clear()
        selecting = false
        TabStore.save(keep, 0)
        rebuild()
        NbUi.toast(this, "已关闭 " + count + " 个")
    }

    private fun groupSelected() {
        if (selected.isEmpty()) {
            NbUi.toast(this, "先选标签页")
            return
        }
        val key = TabStore.newGroupKey()
        TabStore.renameGroup(key, "新分组")
        val list = tabs.toMutableList()
        TabStore.moveToGroup(list, selected.toList(), key)
        TabStore.save(list, TabStore.activeIndex(list.size))
        selected.clear()
        selecting = false
        folded.remove(key)
        rebuild()
        NbUi.toast(this, "已收进新分组，长按分组头可改名换色")
    }

    private fun bookmarkSelected() {
        if (selected.isEmpty()) {
            NbUi.toast(this, "先选标签页")
            return
        }
        var added = 0
        for (index in selected) {
            val raw = tabs.getOrNull(index) ?: continue
            val url = TabStore.urlOf(raw)
            if (url == TabStore.TAB_HOME) continue
            val title = TabStore.titleOf(raw).ifBlank { BrowserIcons.host(url) }
            if (BrowserStore.addBookmark(title, url)) added++
        }
        selected.clear()
        selecting = false
        rebuild()
        NbUi.toast(this, if (added > 0) "已收藏 " + added + " 个" else "这些页面已经在书签里")
    }

    private inner class TabAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var data: List<TabRow> = emptyList()
        private var source: List<String> = emptyList()

        fun submit(list: List<TabRow>, tabs: List<String>) {
            data = list
            source = tabs
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = data.size

        override fun getItemViewType(position: Int): Int = data[position].type

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            if (viewType == ROW_GROUP) {
                val view = LayoutInflater.from(parent.context).inflate(R.layout.item_nobody_tab_group, parent, false)
                return GroupHolder(view)
            }
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_nobody_tab, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = data[position]
            if (holder is GroupHolder) {
                holder.dot.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(TabStore.colorOf(row.key))
                }
                holder.title.text = TabStore.groupLabel(row.key)
                holder.count.text = row.count.toString()
                holder.arrow.rotation = if (isFolded(row.key)) 0f else 90f
                holder.itemView.setOnClickListener {
                    if (selecting) selectGroup(row.key) else toggleFold(row.key)
                }
                holder.itemView.setOnLongClickListener {
                    showGroupMenu(row.key)
                    true
                }
                holder.more.setOnClickListener { showGroupMenu(row.key) }
                return
            }
            if (holder !is Holder) return
            val raw = source.getOrNull(row.index) ?: return
            val url = TabStore.urlOf(raw)
            val title = TabStore.titleOf(raw)
            val home = url == TabStore.TAB_HOME
            holder.title.text = title.ifBlank {
                if (home) getString(R.string.nobody_browser_start_title) else url
            }
            holder.host.text = if (home) getString(R.string.nobody_browser_start_title) else BrowserIcons.host(url)
            holder.strip.setBackgroundColor(TabStore.colorOf(row.key))
            holder.itemView.tag = url
            holder.letter.text = BrowserIcons.letter(holder.title.text.toString(), url)
            if (home) {
                holder.icon.setImageDrawable(null)
                holder.icon.visibility = View.GONE
                holder.letter.visibility = View.VISIBLE
            } else {
                BrowserIcons.load(url, holder.icon, holder.letter) { holder.itemView.tag == url }
            }
            holder.pin.visibility = if (TabStore.isPinned(raw)) View.VISIBLE else View.GONE
            val checked = selected.contains(row.index)
            holder.check.visibility = if (selecting) View.VISIBLE else View.GONE
            holder.check.alpha = if (checked) 1f else 0.28f
            holder.close.visibility = if (selecting) View.GONE else View.VISIBLE
            holder.more.visibility = if (selecting) View.GONE else View.VISIBLE
            holder.itemView.setOnClickListener {
                if (selecting) toggleSelect(row.index) else openTab(row.index)
            }
            holder.itemView.setOnLongClickListener {
                showTabMenu(row.index)
                true
            }
            holder.more.setOnClickListener { showTabMenu(row.index) }
            holder.close.setOnClickListener { closeTab(row.index) }
            holder.itemView.alpha = if (row.index == TabStore.activeIndex(source.size)) 1f else 0.8f
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val strip: View = view.findViewById(R.id.tab_strip)
            val icon: ImageView = view.findViewById(R.id.tab_icon)
            val letter: TextView = view.findViewById(R.id.tab_letter)
            val title: TextView = view.findViewById(R.id.tab_title)
            val host: TextView = view.findViewById(R.id.tab_host)
            val pin: ImageView = view.findViewById(R.id.tab_pin)
            val check: ImageView = view.findViewById(R.id.tab_check)
            val more: ImageButton = view.findViewById(R.id.tab_more)
            val close: ImageButton = view.findViewById(R.id.tab_close)
        }

        inner class GroupHolder(view: View) : RecyclerView.ViewHolder(view) {
            val dot: View = view.findViewById(R.id.group_dot)
            val arrow: ImageView = view.findViewById(R.id.group_arrow)
            val title: TextView = view.findViewById(R.id.group_title)
            val count: TextView = view.findViewById(R.id.group_count)
            val more: ImageButton = view.findViewById(R.id.group_more)
        }
    }

    companion object {
        fun open(context: android.content.Context) {
            val intent = Intent(context, BrowserTabsActivity::class.java)
            if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}