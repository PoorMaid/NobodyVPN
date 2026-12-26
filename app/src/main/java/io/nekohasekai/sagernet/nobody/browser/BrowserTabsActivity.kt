package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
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

class BrowserTabsActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserTabsBinding
    private lateinit var adapter: TabAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserTabsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(binding.root)
        binding.tabsBack.setOnClickListener { finish() }
        binding.tabsNew.setOnClickListener {
            save(TabStore.load().plus(TabStore.TAB_HOME), TabStore.load().size)
            finish()
        }
        binding.tabsMode.setOnClickListener {
            BrowserStore.tabMode = if (BrowserStore.tabMode == "grid") "list" else "grid"
            applyLayout()
        }
        binding.tabsCloseAll.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.nobody_browser_close_all)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    save(listOf(TabStore.TAB_HOME), 0)
                    finish()
                }
                .show()
        }
        adapter = TabAdapter(
            onOpen = { index -> save(TabStore.load(), index); finish() },
            onClose = { index -> closeTab(index) },
        )
        binding.tabsList.adapter = adapter
        applyLayout()
    }

    private fun applyLayout() {
        val grid = BrowserStore.tabMode == "grid"
        binding.tabsList.layoutManager =
            if (grid) GridLayoutManager(this, 2) else LinearLayoutManager(this)
        adapter.grid = grid
        adapter.submit(TabStore.load())
        binding.tabsCount.text = getString(R.string.nobody_browser_tabs) + " · " + TabStore.load().size
    }

    private fun closeTab(index: Int) {
        val tabs = TabStore.load().toMutableList()
        if (index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        if (tabs.isEmpty() && BrowserStore.tabZeroNew) tabs.add(TabStore.TAB_HOME)
        val active = BrowserStore.activeTab.coerceIn(0, tabs.size - 1)
        save(tabs, active)
        applyLayout()
        if (BrowserStore.closeUndo) {
            NbUi.toast(this, getString(R.string.nobody_browser_tab_closed))
        }
    }

    private fun save(tabs: List<String>, active: Int) {
        TabStore.save(tabs, active)
    }

    private inner class TabAdapter(
        private val onOpen: (Int) -> Unit,
        private val onClose: (Int) -> Unit,
    ) : RecyclerView.Adapter<TabAdapter.Holder>() {

        private val items = ArrayList<String>()
        var grid: Boolean = true

        fun submit(list: List<String>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_nobody_tab, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val raw = items[position]
            val url = TabStore.urlOf(raw)
            val title = TabStore.titleOf(raw)
            holder.title.text = title.ifBlank { url }
            holder.host.text = if (url == TabStore.TAB_HOME) getString(R.string.nobody_browser_start_title) else BrowserIcons.host(url)
            holder.itemView.setOnClickListener { onOpen(position) }
            holder.close.setOnClickListener { onClose(position) }
            holder.itemView.alpha = if (position == BrowserStore.activeTab) 1f else 0.72f
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(R.id.tab_title)
            val host: TextView = view.findViewById(R.id.tab_host)
            val close: ImageButton = view.findViewById(R.id.tab_close)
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

object TabStore {

    const val TAB_HOME = "about:blank#nobody_home"

    fun load(): MutableList<String> {
        val list = BrowserStore.tabs().toMutableList()
        if (list.isEmpty()) list.add(TAB_HOME)
        return list
    }

    fun save(tabs: List<String>, active: Int) {
        BrowserStore.saveTabs(tabs)
        BrowserStore.activeTab = active.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    }

    fun urlOf(raw: String): String = raw.substringBefore("\t", raw)

    fun titleOf(raw: String): String {
        val parts = raw.split("\t")
        return if (parts.size > 1) parts[1] else ""
    }

    fun encode(url: String, title: String): String = url + "\t" + title.replace("\t", " ")
}