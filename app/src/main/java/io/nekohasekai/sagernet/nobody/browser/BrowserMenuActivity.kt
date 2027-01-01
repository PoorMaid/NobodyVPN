package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi

class BrowserMenuActivity : BrowserPageActivity() {

    override val pageTitle: String = "定制菜单"

    private lateinit var mainBox: LinearLayout

    private lateinit var longBox: LinearLayout

    private lateinit var reverseBox: LinearLayout

    private var tabIndex = 0

    private lateinit var tabs: List<TextView>

    override fun onPageCreate() {
        tabIndex = intent.getIntExtra(EXTRA_TAB, 0)
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(0, dp(2), 0, dp(8))
        val names = listOf("主菜单", "长按菜单", "以图搜图")
        tabs = names.mapIndexed { index, name ->
            val item = TextView(this)
            item.text = name
            item.textSize = 13.5f
            item.gravity = Gravity.CENTER
            item.setPadding(dp(10), dp(8), dp(10), dp(8))
            item.setOnClickListener {
                tabIndex = index
                switchTab()
            }
            bar.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            item
        }
        pageBody.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        mainBox = LinearLayout(this)
        mainBox.orientation = LinearLayout.VERTICAL
        pageBody.addView(mainBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        longBox = LinearLayout(this)
        longBox.orientation = LinearLayout.VERTICAL
        pageBody.addView(longBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        reverseBox = LinearLayout(this)
        reverseBox.orientation = LinearLayout.VERTICAL
        pageBody.addView(reverseBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        buildMain()
        buildLong()
        buildReverse()
        switchTab()
    }

    override fun onBarExtra(bar: LinearLayout) {
        val reset = TextView(this)
        reset.text = "重置"
        reset.textSize = 14f
        reset.setTextColor(NbPalette.danger(this))
        reset.setPadding(dp(12), dp(4), dp(12), dp(4))
        reset.setOnClickListener {
            when (tabIndex) {
                0 -> BrowserMenuConfig.resetMain()
                1 -> BrowserMenuConfig.resetLong()
                else -> BrowserStore.reverseSources = ""
            }
            NbUi.toast(this, "已恢复默认")
            recreate()
        }
        bar.addView(reset)
    }

    private fun switchTab() {
        mainBox.visibility = if (tabIndex == 0) LinearLayout.VISIBLE else LinearLayout.GONE
        longBox.visibility = if (tabIndex == 1) LinearLayout.VISIBLE else LinearLayout.GONE
        reverseBox.visibility = if (tabIndex == 2) LinearLayout.VISIBLE else LinearLayout.GONE
        tabs.forEachIndexed { index, view ->
            view.setTextColor(if (index == tabIndex) NbPalette.accent(this) else NbPalette.textSecondary(this))
            view.alpha = if (index == tabIndex) 1f else 0.7f
        }
    }

    private fun buildMain() {
        mainBox.removeAllViews()
        val selected = BrowserMenuConfig.mainSelected()
        val all = BrowserMenuConfig.mainItems.filter { it.id !in BrowserMenuConfig.PAGE_LEVEL }
        val chosen = selected.mapNotNull { id -> all.firstOrNull { it.id == id } }
        val rest = all.filter { it.id !in selected }

        mainBox.addView(tipText("已选 " + chosen.size + " 项 · 按住并拖动可重新排列，轻触移除"))
        val grid = gridOf(chosen.map { it.id to it } , true) {
            val ids = BrowserMenuConfig.mainSelected().toMutableList()
            ids.remove(it)
            BrowserMenuConfig.saveMain(ids)
            NbUi.toast(this, "已移除：" + BrowserMenuConfig.mainTitle(it))
            buildMain()
        }
        mainBox.addView(grid)

        mainBox.addView(
            tipText("菜单默认只显示常用的一批动作，勾选什么就显示什么；密码管理、导入导出、无障碍、关于这类一次性配置都放在「浏览器设置」里，菜单底部固定有一个直达按钮")
        )
        mainBox.addView(tipText("轻触添加到菜单"))
        val restGrid = gridOf(rest.map { it.id to it }, false) {
            val ids = BrowserMenuConfig.mainSelected().toMutableList()
            if (it !in ids) ids.add(it)
            BrowserMenuConfig.saveMain(ids)
            NbUi.toast(this, "已添加：" + BrowserMenuConfig.mainTitle(it))
            buildMain()
        }
        mainBox.addView(restGrid)
    }

    private fun buildLong() {
        longBox.removeAllViews()
        val selected = BrowserMenuConfig.longSelected()
        longBox.addView(tipText("长按网页时的操作，开关决定显示哪些"))
        val all = BrowserMenuConfig.longItems
        for (item in all) {
            val checked = item.id in selected
            NbB.toggleRow(
                longBox,
                item.title,
                if (checked) "长按菜单里会显示" else "已隐藏",
                checked,
                { },
            ) { on ->
                val ids = BrowserMenuConfig.longSelected().toMutableList()
                if (on) {
                    if (item.id !in ids) ids.add(item.id)
                } else {
                    ids.remove(item.id)
                }
                BrowserMenuConfig.saveLong(ids)
            }
        }
        longBox.addView(tipText("顺序按这里的排列显示，越靠前越先出现"))
    }

    private fun buildReverse() {
        reverseBox.removeAllViews()
        val active = BrowserReverseImage.activeIds()
        reverseBox.addView(tipText("长按图片选「以图搜图」时，会用这些站点搜"))
        for (source in BrowserReverseImage.sources) {
            val checked = source.id in active
            NbB.toggleRow(
                reverseBox,
                source.name,
                if (checked) "会出现在以图搜图里" else "已关闭",
                checked,
                { },
            ) { on ->
                val ids = BrowserReverseImage.activeIds().toMutableList()
                if (on) {
                    if (source.id !in ids) ids.add(source.id)
                } else {
                    ids.remove(source.id)
                }
                BrowserReverseImage.setActive(ids)
            }
        }
    }

    private fun tipText(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 11.5f
        view.setTextColor(NbPalette.textSecondary(this))
        view.setPadding(dp(4), dp(10), dp(4), dp(6))
        return view
    }

    private fun gridOf(
        entries: List<Pair<String, BrowserMenuConfig.Entry>>,
        draggable: Boolean,
        onTap: (String) -> Unit,
    ): RecyclerView {
        val list = RecyclerView(this)
        list.layoutManager = GridLayoutManager(this, 5)
        list.setHasFixedSize(true)
        list.isNestedScrollingEnabled = false
        list.adapter = GridAdapter(entries.toMutableList(), onTap)
        if (draggable) {
            val helper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
                0,
            ) {
                override fun onMove(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder,
                    target: RecyclerView.ViewHolder,
                ): Boolean {
                    val from = viewHolder.adapterPosition
                    val to = target.adapterPosition
                    if (from < 0 || to < 0) return false
                    (list.adapter as? GridAdapter)?.move(from, to)
                    return true
                }

                override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

                override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                    super.clearView(recyclerView, viewHolder)
                    val adapter = list.adapter as? GridAdapter ?: return
                    BrowserMenuConfig.saveMain(adapter.currentIds())
                }
            })
            helper.attachToRecyclerView(list)
        }
        return list
    }

    private inner class GridHolder(val box: LinearLayout) : RecyclerView.ViewHolder(box)

    private inner class GridAdapter(
        private val data: MutableList<Pair<String, BrowserMenuConfig.Entry>>,
        private val onTap: (String) -> Unit,
    ) : RecyclerView.Adapter<GridHolder>() {

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): GridHolder {
            val box = LinearLayout(parent.context)
            box.orientation = LinearLayout.VERTICAL
            box.gravity = Gravity.CENTER
            box.setPadding(dp(4), dp(10), dp(4), dp(10))
            val icon = ImageView(parent.context)
            icon.layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
            icon.id = 1001
            box.addView(icon)
            val label = TextView(parent.context)
            label.textSize = 10.5f
            label.gravity = Gravity.CENTER
            label.maxLines = 2
            label.id = 1002
            box.addView(label)
            return GridHolder(box)
        }

        override fun onBindViewHolder(holder: GridHolder, position: Int) {
            val item = data[position]
            val icon = holder.box.findViewById<ImageView>(1001)
            val label = holder.box.findViewById<TextView>(1002)
            icon.setImageResource(item.second.icon)
            icon.setColorFilter(NbPalette.textPrimary(holder.itemView.context))
            label.text = item.second.title
            label.setTextColor(NbPalette.textSecondary(holder.itemView.context))
            holder.box.setOnClickListener { onTap(item.first) }
        }

        override fun getItemCount(): Int = data.size

        fun move(from: Int, to: Int) {
            val item = data.removeAt(from)
            data.add(to, item)
            notifyItemMoved(from, to)
        }

        fun currentIds(): List<String> = data.map { it.first }
    }

    companion object {
        const val EXTRA_TAB = "menu_tab"
    }
}