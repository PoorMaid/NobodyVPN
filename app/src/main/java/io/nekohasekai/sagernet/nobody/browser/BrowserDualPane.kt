package io.nekohasekai.sagernet.nobody.browser

import android.app.Activity
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbB
import io.nekohasekai.sagernet.nobody.core.NbSelect
import io.nekohasekai.sagernet.nobody.core.NbTask
import java.io.File

class BrowserDualPane(
    private val activity: Activity,
    private val host: FrameLayout,
) {

    private var axis = 0
    private var built = false
    private lateinit var topPane: Column
    private lateinit var bottomPane: Column
    private lateinit var split: LinearLayout
    private lateinit var barSelect: LinearLayout
    private lateinit var barSelectText: TextView
    private lateinit var barTitle: TextView
    private var active: Column? = null

    fun isVisible(): Boolean = host.visibility == View.VISIBLE

    fun show(axisValue: Int, topPath: String, bottomPath: String) {
        axis = axisValue
        build()
        host.visibility = View.VISIBLE
        if (topPath.isNotBlank()) topPane.moveTo(topPath, false)
        if (bottomPath.isNotBlank()) bottomPane.moveTo(bottomPath, false)
        applyAxis()
        topPane.load()
        bottomPane.load()
        markActive(topPane)
    }

    fun hide() {
        if (built) {
            BrowserStore.fsDualTop = topPane.path
            BrowserStore.fsDualBottom = bottomPane.path
        }
        host.visibility = View.GONE
    }

    fun refresh() {
        if (!built) return
        topPane.load()
        bottomPane.load()
    }

    private fun String.blank(): Boolean = trim().isEmpty()

    private fun dp(value: Int): Int = NbB.dp(activity, value)

    private fun tint(): Int = 0x1A000000 or (NbPalette.accent(activity) and 0x00FFFFFF)

    private fun build() {
        if (built) return
        built = true
        host.removeAllViews()
        host.setBackgroundColor(NbPalette.pageBackground(activity))
        val column = LinearLayout(activity)
        column.orientation = LinearLayout.VERTICAL
        column.setBackgroundColor(NbPalette.pageBackground(activity))
        host.addView(
            column,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )

        val head = LinearLayout(activity)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(dp(12), dp(6), dp(6), dp(6))
        column.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        barTitle = TextView(activity)
        barTitle.text = "双栏对拷"
        barTitle.textSize = 16f
        barTitle.setTextColor(NbPalette.textPrimary(activity))
        barTitle.typeface = android.graphics.Typeface.DEFAULT_BOLD
        head.addView(barTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        head.addView(action("左右/上下") {
            axis = if (axis == 0) 1 else 0
            BrowserStore.fsDualAxis = axis
            applyAxis()
        })
        head.addView(action("刷新") { refresh() })
        head.addView(action("退出双栏") { closePane() })

        split = LinearLayout(activity)
        split.orientation = LinearLayout.HORIZONTAL
        column.addView(split, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        topPane = Column("上")
        bottomPane = Column("下")
        split.addView(topPane.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        split.addView(bottomPane.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))

        barSelect = LinearLayout(activity)
        barSelect.orientation = LinearLayout.HORIZONTAL
        barSelect.gravity = Gravity.CENTER_VERTICAL
        barSelect.setPadding(dp(12), dp(6), dp(6), dp(6))
        barSelect.visibility = View.GONE
        column.addView(barSelect, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        barSelectText = TextView(activity)
        barSelectText.textSize = 13f
        barSelectText.setTextColor(NbPalette.textPrimary(activity))
        barSelect.addView(barSelectText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        barSelect.addView(action("复制到对侧") { transfer(false) })
        barSelect.addView(action("移动到对侧") { transfer(true) })
        barSelect.addView(action("删除") { deleteSelected() })
        barSelect.addView(action("全选") { selectAll() })
        barSelect.addView(action("取消") { clearSelect() })
    }

    private fun action(label: String, onClick: () -> Unit): TextView {
        val view = TextView(activity)
        view.text = label
        view.textSize = 13f
        view.setTextColor(NbPalette.accent(activity))
        view.setPadding(dp(10), dp(4), dp(10), dp(4))
        view.setOnClickListener { onClick() }
        return view
    }

    private fun applyAxis() {
        split.orientation = if (axis == 0) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        for (pane in listOf(topPane, bottomPane)) {
            val params = pane.root.layoutParams as? LinearLayout.LayoutParams
                ?: LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            params.width = if (axis == 0) 0 else ViewGroup.LayoutParams.MATCH_PARENT
            params.height = if (axis == 0) ViewGroup.LayoutParams.MATCH_PARENT else 0
            params.weight = 1f
            pane.root.layoutParams = params
        }
        barTitle.text = if (axis == 0) "双栏对拷 · 左右" else "双栏对拷 · 上下"
    }

    private fun closePane() {
        hide()
        BrowserStore.fsDual = false
        NbSheet.showConfirm(
            activity,
            "已退出双栏",
            "双栏模式已关闭。下次需要时，文件管理右上角菜单里的视图模式可以随时切回。",
            "知道了",
        ) {}
    }

    private fun markActive(pane: Column) {
        active = pane
        topPane.setActive(pane === topPane)
        bottomPane.setActive(pane === bottomPane)
        renderSelectBar()
    }

    private fun other(pane: Column): Column = if (pane === topPane) bottomPane else topPane

    private fun renderSelectBar() {
        val pane = active ?: return
        if (pane.select.count > 0) {
            barSelect.visibility = View.VISIBLE
            barSelectText.text = pane.side + " 列已选 " + pane.select.count + " 项 · 对侧目录 " + short(if (pane === topPane) bottomPane.path else topPane.path)
        } else {
            barSelect.visibility = View.GONE
        }
    }

    private fun short(path: String): String =
        if (path.length <= 22) path else "…" + path.takeLast(20)

    private fun transfer(move: Boolean) {
        val pane = active ?: return
        val target = other(pane)
        val paths = pane.selectedFiles()
        if (paths.isEmpty()) {
            NbUi.toast(activity, "请先长按选择文件")
            return
        }
        val dir = File(target.path)
        if (!dir.isDirectory) {
            NbUi.toast(activity, "对侧目录不可用：" + target.path)
            return
        }
        BrowserFileClip.putLocal(paths.map { it.absolutePath }, move)
        val label = if (move) "移动" else "复制"
        NbTask.io {
            val result = runCatching { BrowserFileClip.pasteInto(activity, dir) }.getOrNull()
            val ok = result?.first ?: 0
            val fail = result?.second ?: 0
            NbUi.postAlive(activity) {
                if (activity.isFinishing) return@postAlive
                NbUi.toast(activity, label + "完成 " + ok + " 项" + if (fail > 0) " · 失败 " + fail else "")
                pane.clearSelect()
                target.load()
                if (move) pane.load()
            }
        }
    }

    private fun deleteSelected() {
        val pane = active ?: return
        val files = pane.selectedFiles()
        if (files.isEmpty()) return
        NbSheet.showConfirm(
            activity,
            "删除 " + files.size + " 项",
            "选中项" + (if (BrowserFs.trashEnabled()) "会移入回收站" else "会被直接删除，且无法恢复") + "。",
            "删除",
        ) {
            NbTask.io {
                var ok = 0
                for (file in files) {
                    val done = if (BrowserFs.trashEnabled()) BrowserFs.moveToTrash(file) else BrowserFs.delete(file)
                    if (done) ok++
                }
                val count = ok
                NbUi.postAlive(activity) {
                    if (activity.isFinishing) return@postAlive
                    NbUi.toast(activity, "已删除 " + count + " / " + files.size + " 项")
                    pane.clearSelect()
                    pane.load()
                }
            }
        }
    }

    private fun selectAll() {
        val pane = active ?: return
        pane.selectAll()
    }

    private fun clearSelect() {
        active?.clearSelect()
    }

    private inner class Column(private val side: String) {

        val root: LinearLayout = LinearLayout(activity)
        var path: String = ""
        var items: List<BrowserFs.Entry> = emptyList()
        val select = NbSelect.State { onSelectChanged() }
        lateinit var adapter: Adapter
        lateinit var crumb: TextView
        lateinit var emptyView: TextView
        lateinit var list: RecyclerView
        lateinit var countText: TextView

        init {
            root.orientation = LinearLayout.VERTICAL
            root.setBackgroundColor(NbPalette.pageBackground(activity))
            root.setPadding(dp(4), dp(2), dp(4), dp(2))
            val headRow = LinearLayout(activity)
            headRow.orientation = LinearLayout.HORIZONTAL
            headRow.gravity = Gravity.CENTER_VERTICAL
            root.addView(headRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            val up = TextView(activity)
            up.text = "↑"
            up.textSize = 16f
            up.setTextColor(NbPalette.accent(activity))
            up.setPadding(dp(8), dp(2), dp(8), dp(2))
            up.setOnClickListener { goUp() }
            headRow.addView(up)

            crumb = TextView(activity)
            crumb.textSize = 12f
            crumb.setTextColor(NbPalette.textSecondary(activity))
            crumb.isSingleLine = true
            crumb.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            crumb.setOnClickListener { markActive(this); showPathMenu() }
            headRow.addView(crumb, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            countText = TextView(activity)
            countText.textSize = 11f
            countText.setTextColor(NbPalette.textSecondary(activity))
            headRow.addView(countText)

            headRow.addView(action("刷新") { markActive(this); load() })
            headRow.addView(action("多选") {
                markActive(this)
                select.enter(null)
                renderSelectBar()
            })

            list = RecyclerView(activity)
            list.layoutManager = LinearLayoutManager(activity)
            adapter = Adapter()
            list.adapter = adapter
            root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

            emptyView = TextView(activity)
            emptyView.textSize = 12f
            emptyView.setTextColor(NbPalette.textSecondary(activity))
            emptyView.gravity = Gravity.CENTER
            emptyView.visibility = View.GONE
            root.addView(emptyView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        fun setActive(on: Boolean) {
            root.setBackgroundColor(if (on) tint() else NbPalette.pageBackground(activity))
        }

        fun moveTo(target: String, reload: Boolean = true) {
            path = target
            if (reload) load()
        }

        fun load() {
            if (path.blank()) path = defaultPath()
            val dir = File(path)
            NbTask.io {
                val entries = BrowserFs.list(dir, BrowserStore.fsShowHidden, "")
                val error = BrowserFs.takeError()
                NbUi.postAlive(activity) {
                    if (activity.isFinishing) return@postAlive
                    if (this@Column.path != dir.absolutePath) return@postAlive
                    items = entries
                    adapter.submit(entries)
                    crumb.text = dir.absolutePath
                    countText.text = entries.size.toString() + " 项"
                    val empty = entries.isEmpty()
                    emptyView.visibility = if (empty) View.VISIBLE else View.GONE
                    if (empty) {
                        emptyView.text = if (error.isBlank()) "此目录没有内容" else error
                    }
                }
            }
        }

        private fun defaultPath(): String {
            val saved = if (side == "上") BrowserStore.fsDualTop else BrowserStore.fsDualBottom
            if (saved.isNotBlank() && File(saved).isDirectory) return saved
            val roots = BrowserFs.roots(activity)
            return roots.firstOrNull()?.second?.absolutePath ?: "/sdcard"
        }

        fun goUp() {
            val parent = File(path).parentFile ?: return
            markActive(this)
            moveTo(parent.absolutePath)
        }

        fun open(entry: BrowserFs.Entry) {
            markActive(this)
            if (entry.folder) {
                moveTo(entry.file.absolutePath)
                return
            }
            val done = runCatching { BrowserFs.openWith(activity, entry.file) }.getOrDefault(false)
            if (!done) NbUi.toast(activity, "没有可打开这个文件的应用")
        }

        fun selectedFiles(): List<File> = items.filter { select.has(it.key) }.map { it.file }

        fun selectAll() {
            select.selectAll(items.map { it.key })
            adapter.notifyDataSetChanged()
            renderSelectBar()
        }

        fun clearSelect() {
            select.clear()
            adapter.notifyDataSetChanged()
            renderSelectBar()
        }

        private fun onSelectChanged() {
            adapter.notifyDataSetChanged()
            renderSelectBar()
        }

        fun showPathMenu() {
            val actions = arrayListOf<NbSheet.Action>()
            actions.add(NbSheet.Action("复制当前路径", detail = path) {
                BrowserClip.copy(activity, path, "路径")
            })
            for ((name, file) in BrowserFs.roots(activity)) {
                actions.add(NbSheet.Action(name, detail = file.absolutePath) {
                    moveTo(file.absolutePath)
                })
            }
            actions.add(NbSheet.Action("上一层") { goUp() })
            NbSheet.showMenu(activity, side + "列目录", short(path), actions, searchable = false)
        }

        inner class Adapter : RecyclerView.Adapter<Adapter.Holder>() {

            private var data: List<BrowserFs.Entry> = emptyList()

            fun submit(next: List<BrowserFs.Entry>) {
                data = next
                notifyDataSetChanged()
            }

            override fun getItemCount(): Int = data.size

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
                val view = LayoutInflater.from(activity).inflate(R.layout.item_nobody_file, parent, false)
                return Holder(view)
            }

            override fun onBindViewHolder(holder: Holder, position: Int) {
                val entry = data[position]
                holder.name.text = entry.name
                holder.meta.text = buildString {
                    append(if (entry.folder) "文件夹" else BrowserFs.sizeText(entry.size))
                    append(" · ")
                    append(BrowserFs.stamp(entry.time))
                }
                holder.icon.setImageResource(BrowserFs.iconOf(entry.kind))
                holder.icon.setColorFilter(NbPalette.accent(activity))
                val checked = select.has(entry.key)
                holder.check.visibility = if (checked) View.VISIBLE else View.GONE
                holder.itemView.setOnClickListener { open(entry) }
                holder.itemView.setOnLongClickListener {
                    markActive(this@Column)
                    select.enter(entry.key)
                    adapter.notifyDataSetChanged()
                    renderSelectBar()
                    true
                }
                holder.more.setOnClickListener {
                    markActive(this@Column)
                    entryMenu(entry)
                }
                val ratio = holder.ratio
                ratio.visibility = View.GONE
            }

            inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
                val icon: ImageView = view.findViewById(R.id.file_icon)
                val name: TextView = view.findViewById(R.id.file_name)
                val meta: TextView = view.findViewById(R.id.file_meta)
                val check: ImageView = view.findViewById(R.id.file_check)
                val more: ImageButton = view.findViewById(R.id.file_more)
                val ratio: View = view.findViewById(R.id.file_ratio)
            }
        }

        private fun entryMenu(entry: BrowserFs.Entry) {
            val actions = arrayListOf<NbSheet.Action>()
            if (entry.folder) {
                actions.add(NbSheet.Action("进入", detail = entry.file.absolutePath) { moveTo(entry.file.absolutePath) })
                actions.add(NbSheet.Action("在另一列打开") {
                    other(this).moveTo(entry.file.absolutePath)
                })
            } else {
                actions.add(NbSheet.Action("打开") { open(entry) })
                actions.add(NbSheet.Action("复制到另一列", detail = other(this).path) {
                    BrowserFileClip.putLocal(listOf(entry.file.absolutePath), false)
                    val target = File(other(this).path)
                    NbTask.io {
                        val result = runCatching { BrowserFileClip.pasteInto(activity, target) }.getOrNull()
                        val ok = result?.first ?: 0
                        NbUi.postAlive(activity) {
                            if (activity.isFinishing) return@postAlive
                            NbUi.toast(activity, if (ok > 0) "已复制到对侧" else "复制失败")
                            other(this@Column).load()
                        }
                    }
                })
                actions.add(NbSheet.Action("移动到另一列", detail = other(this).path) {
                    BrowserFileClip.putLocal(listOf(entry.file.absolutePath), true)
                    val target = File(other(this).path)
                    NbTask.io {
                        val result = runCatching { BrowserFileClip.pasteInto(activity, target) }.getOrNull()
                        val ok = result?.first ?: 0
                        NbUi.postAlive(activity) {
                            if (activity.isFinishing) return@postAlive
                            NbUi.toast(activity, if (ok > 0) "已移动到对侧" else "移动失败")
                            other(this@Column).load()
                            load()
                        }
                    }
                })
            }
            actions.add(NbSheet.Action("复制路径", detail = entry.file.absolutePath) {
                BrowserClip.copy(activity, entry.file.absolutePath, "路径")
            })
            NbSheet.showMenu(activity, entry.name, if (entry.folder) "文件夹" else BrowserFs.sizeText(entry.size), actions, searchable = false)
        }
    }
}
