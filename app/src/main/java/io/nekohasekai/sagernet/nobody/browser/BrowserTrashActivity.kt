package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserFs

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbFmt
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserTrashActivity : ThemedActivity() {

    private lateinit var stateView: TextView
    private lateinit var listView: LinearLayout
    private lateinit var toggleView: TextView
    private lateinit var clearView: TextView
    private var entries: List<BrowserFs.TrashEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        val page = buildUi()
        setContentView(page)
        NbInsets.apply(page, top = true, bottom = true)
        refresh()
    }

    private fun buildUi(): View {
        val night = NbPalette.isNight(this)
        val accent = NbPalette.accent(this)
        val ink = if (night) 0xFFE7EDF3.toInt() else 0xFF1B1F24.toInt()
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setBackgroundColor(if (night) 0xFF0B0E12.toInt() else 0xFFF2F4F7.toInt())
        page.setPadding(dp(16), dp(10), dp(16), dp(10))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        val back = ImageButton(this)
        back.setImageResource(R.drawable.baseline_arrow_back_24)
        back.setBackgroundColor(0)
        back.setColorFilter(ink)
        back.setOnClickListener { finish() }
        bar.addView(back, LinearLayout.LayoutParams(dp(40), dp(40)))
        val title = TextView(this)
        title.text = "回收站"
        title.setTextColor(ink)
        title.textSize = 19f
        title.setTypeface(title.typeface, android.graphics.Typeface.BOLD)
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        toggleView = TextView(this)
        toggleView.setTextColor(accent)
        toggleView.textSize = 13f
        toggleView.setPadding(dp(10), dp(6), dp(10), dp(6))
        toggleView.setOnClickListener { toggle() }
        bar.addView(toggleView)
        page.addView(bar)

        stateView = TextView(this)
        stateView.text = "读取回收站…"
        stateView.setTextColor(NbPalette.textSecondary(this))
        stateView.textSize = 12.5f
        stateView.setPadding(0, dp(4), 0, dp(8))
        page.addView(stateView)

        clearView = TextView(this)
        clearView.text = "清空回收站"
        clearView.setTextColor(0xFFFFFFFF.toInt())
        clearView.textSize = 14f
        clearView.gravity = Gravity.CENTER
        clearView.setPadding(0, dp(11), 0, dp(11))
        clearView.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(0xFFE53935.toInt())
        }
        clearView.visibility = View.GONE
        clearView.setOnClickListener { confirmClear() }
        page.addView(clearView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val scroll = ScrollView(this)
        listView = LinearLayout(this)
        listView.orientation = LinearLayout.VERTICAL
        listView.setPadding(0, dp(8), 0, dp(24))
        scroll.addView(listView)
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return page
    }

    private fun toggle() {
        val next = !BrowserStore.trashEnabled
        BrowserStore.trashEnabled = next
        NbUi.toast(this, if (next) "回收站已开启，删除的文件会先进入回收站" else "回收站已关闭，删除将直接清除")
        refresh()
    }

    private fun refresh() {
        toggleView.text = if (BrowserStore.trashEnabled) "已开启" else "已关闭"
        stateView.text = "读取回收站…"
        listView.removeAllViews()
        NbTask.launchHeavy {
            val list = BrowserFs.trashEntries()
            NbUi.postAlive(this@BrowserTrashActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                entries = list
                val total = list.sumOf { it.size }
                stateView.text = if (list.isEmpty()) {
                    "回收站为空 · 删除的文件会保留在这里，可随时恢复"
                } else {
                    "共 " + list.size + " 项 · 占用 " + NbFmt.size(total) + " · 位于 " + BrowserFs.trashDir().absolutePath
                }
                clearView.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
                render()
            }
        }
    }

    private fun render() {
        listView.removeAllViews()
        if (entries.isEmpty()) {
            val hint = TextView(this)
            hint.text = "回收站里没有文件"
            hint.setTextColor(NbPalette.textSecondary(this))
            hint.textSize = 12.5f
            hint.setPadding(dp(4), dp(10), 0, 0)
            listView.addView(hint)
            return
        }
        val format = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
        for (entry in entries) {
            val subtitle = (if (entry.folder) "文件夹 · " else "") + NbFmt.size(entry.size) +
                " · 删除于 " + format.format(Date(entry.time))
            listView.addView(
                row(
                    entry,
                    entry.name,
                    (if (entry.origin.isBlank()) "原位置未知" else entry.origin) + "\n" + subtitle,
                ) { restore(entry) }
            )
        }
    }

    private fun restore(entry: BrowserFs.TrashEntry) {
        NbTask.launchHeavy {
            val ok = BrowserFs.restoreTrash(entry)
            NbUi.postAlive(this@BrowserTrashActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (ok) {
                    NbUi.toast(this@BrowserTrashActivity, "已恢复到 " + entry.origin)
                } else {
                    NbUi.toast(this@BrowserTrashActivity, "恢复失败：" + (if (entry.origin.isBlank()) "缺少原位置记录" else "目标位置已有同名文件"))
                }
                refresh()
            }
        }
    }

    private fun erase(entry: BrowserFs.TrashEntry) {
        NbSheet.showConfirm(this, "彻底删除", entry.name + "\n此操作不可撤销", "删除", "取消", true) {
            NbTask.launchHeavy {
                val ok = BrowserFs.eraseTrash(entry)
                NbUi.postAlive(this@BrowserTrashActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    NbUi.toast(this@BrowserTrashActivity, if (ok) "已彻底删除" else "删除失败，可能没有写权限")
                    refresh()
                }
            }
        }
    }

    private fun confirmClear() {
        if (entries.isEmpty()) return
        NbSheet.showConfirm(this, "清空回收站", "共 " + entries.size + " 项将被彻底删除，不可撤销", "清空", "取消", true) {
            NbTask.launchHeavy {
                val count = BrowserFs.clearTrash()
                NbUi.postAlive(this@BrowserTrashActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    NbUi.toast(this@BrowserTrashActivity, "已清除 " + count + " 项")
                    refresh()
                }
            }
        }
    }

    private fun row(entry: BrowserFs.TrashEntry, title: String, sub: String, onOpen: () -> Unit): LinearLayout {
        val night = NbPalette.isNight(this)
        val card = LinearLayout(this)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(if (night) 0xFF141A21.toInt() else 0xFFFFFFFF.toInt())
            setStroke(dp(1), if (night) 0xFF212934.toInt() else 0xFFE4E8EE.toInt())
        }
        card.setPadding(dp(12), dp(10), dp(10), dp(10))
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(6)
        card.layoutParams = params
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        val nameView = TextView(this)
        nameView.text = title
        nameView.setTextColor(if (night) 0xFFE7EDF3.toInt() else 0xFF1B1F24.toInt())
        nameView.textSize = 14f
        nameView.maxLines = 1
        nameView.ellipsize = TextUtils.TruncateAt.MIDDLE
        column.addView(nameView)
        val subView = TextView(this)
        subView.text = sub
        subView.setTextColor(NbPalette.textSecondary(this))
        subView.textSize = 11.5f
        subView.maxLines = 3
        subView.ellipsize = TextUtils.TruncateAt.MIDDLE
        column.addView(subView)
        card.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val restoreView = TextView(this)
        restoreView.text = "恢复"
        restoreView.setTextColor(NbPalette.accent(this))
        restoreView.textSize = 12.5f
        restoreView.setPadding(dp(10), dp(7), dp(6), dp(7))
        restoreView.setOnClickListener { onOpen() }
        card.addView(restoreView)
        val deleteView = TextView(this)
        deleteView.text = "删除"
        deleteView.setTextColor(0xFFE53935.toInt())
        deleteView.textSize = 12.5f
        deleteView.setPadding(dp(6), dp(7), dp(2), dp(7))
        deleteView.setOnClickListener { erase(entry) }
        card.addView(deleteView)
        return card
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
