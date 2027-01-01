package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.ui.ThemedActivity

class BrowserBottomBarActivity : ThemedActivity() {

    private val all = listOf(
        "home" to "主页",
        "tabs" to "标签页",
        "panel" to "工具",
        "menu" to "菜单",
        "refresh" to "刷新",
        "share" to "分享",
        "bookmark" to "添加书签",
        "find" to "页内查找",
        "settings" to "设置",
        "back" to "后退",
        "forward" to "前进",
    )

    private val rows = ArrayList<Pair<String, Boolean>>()

    private fun migrate(raw: String): List<String> {
        val out = ArrayList<String>()
        for (part in raw.split(",")) {
            val id = part.trim()
            if (id.isBlank()) continue
            val mapped = if (id == "workbench" || id == "quick") "panel" else id
            if (mapped !in out) out.add(mapped)
        }
        return out
    }
    private lateinit var adapter: Adapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(if (NbPalette.isNight(this)) 0xFF101114.toInt() else 0xFFF7F8FA.toInt())
        setContentView(root)
        NbInsets.apply(root, top = true, bottom = true)

        val bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(12), dp(10), dp(12), dp(4))
        val back = TextView(this)
        back.text = "←"
        back.textSize = 22f
        back.setTextColor(NbPalette.textPrimary(this))
        back.setPadding(dp(4), dp(2), dp(14), dp(2))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val title = TextView(this)
        title.text = "底部栏定制"
        title.textSize = 18f
        title.setTextColor(NbPalette.textPrimary(this))
        bar.addView(title)
        root.addView(bar)

        val tip = TextView(this)
        tip.text = "长按并拖动可调整顺序，勾选决定显示哪些按钮（建议 4 个，最多 6 个）。"
        tip.textSize = 11.5f
        tip.setTextColor(NbPalette.textSecondary(this))
        tip.setPadding(dp(16), 0, dp(16), dp(8))
        root.addView(tip)

        val enabled = migrate(BrowserStore.bottomItems)
        val ordered = enabled.filter { id -> all.any { it.first == id } } +
            all.map { it.first }.filter { it !in enabled }
        ordered.forEach { id -> rows.add(id to (id in enabled)) }

        val list = RecyclerView(this)
        list.layoutManager = LinearLayoutManager(this)
        adapter = Adapter()
        list.adapter = adapter
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val helper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder,
            ): Boolean {
                val from = viewHolder.adapterPosition
                val to = target.adapterPosition
                if (from < 0 || to < 0) return false
                val item = rows.removeAt(from)
                rows.add(to, item)
                adapter.notifyItemMoved(from, to)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
        })
        helper.attachToRecyclerView(list)

        val save = TextView(this)
        save.text = "保存"
        save.gravity = Gravity.CENTER
        save.textSize = 15f
        save.setTextColor(NbPalette.accent(this))
        save.setPadding(dp(16), dp(14), dp(16), dp(14))
        save.setOnClickListener {
            val picked = rows.filter { it.second }.map { it.first }
            if (picked.size > 6) {
                NbUi.toast(this, "最多选 6 个")
                return@setOnClickListener
            }
            if (picked.isEmpty()) {
                NbUi.toast(this, "至少选 1 个")
                return@setOnClickListener
            }
            BrowserStore.bottomItems = picked.joinToString(",")
            NbUi.toast(this, "已保存")
            finish()
        }
        root.addView(save)
    }

    private fun dp(value: Int): Int = NbB.dp(this, value)

    private fun nameOf(id: String): String = all.firstOrNull { it.first == id }?.second ?: id

    private inner class Holder(val view: LinearLayout, val check: CheckBox) : RecyclerView.ViewHolder(view)

    private inner class Adapter : RecyclerView.Adapter<Holder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val row = LinearLayout(parent.context)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(18), dp(12), dp(18), dp(12))
            val check = CheckBox(parent.context)
            check.setTextColor(NbPalette.textPrimary(parent.context))
            check.textSize = 14.5f
            row.addView(check, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return Holder(row, check)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = rows[position]
            holder.check.text = nameOf(item.first)
            holder.check.setOnCheckedChangeListener(null)
            holder.check.isChecked = item.second
            holder.check.setOnCheckedChangeListener { _, isChecked ->
                val index = holder.adapterPosition
                if (index in rows.indices) rows[index] = rows[index].first to isChecked
            }
        }

        override fun getItemCount(): Int = rows.size
    }
}
