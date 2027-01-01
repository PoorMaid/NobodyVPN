package io.nekohasekai.sagernet.nobody.browser

import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.ui.NbKit
import io.nekohasekai.sagernet.nobody.NbSheet
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NbNoteActivity : BrowserPageActivity() {

    override val pageTitle: String = "笔记与待办"

    private class Item {
        var id: Long = 0
        var title: String = ""
        var body: String = ""
        var done: Boolean = false
        var updated: Long = 0
    }

    private val items = ArrayList<Item>()
    private var keyword = ""
    private var listHost: LinearLayout? = null
    private var countView: TextView? = null

    private val prefs by lazy { getSharedPreferences("nobody_notes", 0) }

    override fun onPageCreate() {
        load()
        section("笔记与待办", "内容只保存在本机，可标记完成、搜索与导出")
        val search = NbKit.input(this, "搜索标题或内容", "")
        pageBody.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                keyword = s?.toString()?.trim() ?: ""
                rebuild()
            }
        })
        val actions = NbKit.card(pageBody)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val add = NbKit.solidButton(row, "新建笔记") { edit(null) }
        val export = NbKit.button(row, "导出全部") { exportAll() }
        val p1 = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f)
        p1.rightMargin = dp(8)
        row.addView(add, p1)
        NbKit.attach(row, export, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val count = TextView(this)
        count.textSize = 13f
        count.setTextColor(NbPalette.textSecondary(this))
        count.setPadding(dp(2), dp(10), dp(2), dp(6))
        pageBody.addView(count, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        countView = count
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        pageBody.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        listHost = host
        rebuild()
        hint("点击条目编辑，长按删除；已完成的条目会自动沉到底部")
    }

    private fun load() {
        items.clear()
        val raw = prefs.getString("data", null) ?: return
        try {
            val array = JSONArray(raw)
            for (index in 0 until array.length()) {
                val objectItem = array.optJSONObject(index) ?: continue
                val item = Item()
                item.id = objectItem.optLong("id")
                item.title = objectItem.optString("title")
                item.body = objectItem.optString("body")
                item.done = objectItem.optBoolean("done")
                item.updated = objectItem.optLong("updated")
                items.add(item)
            }
        } catch (e: Throwable) {
            NbUi.toast(this, "笔记数据读取失败：" + (e.message ?: e.javaClass.simpleName))
        }
    }

    private fun save() {
        try {
            val array = JSONArray()
            for (item in items) {
                val objectItem = JSONObject()
                objectItem.put("id", item.id)
                objectItem.put("title", item.title)
                objectItem.put("body", item.body)
                objectItem.put("done", item.done)
                objectItem.put("updated", item.updated)
                array.put(objectItem)
            }
            prefs.edit().putString("data", array.toString()).apply()
        } catch (e: Throwable) {
            NbUi.toast(this, "保存失败：" + (e.message ?: e.javaClass.simpleName))
        }
    }

    private fun rebuild() {
        val host = listHost ?: return
        host.removeAllViews()
        val filtered = items.filter {
            keyword.isEmpty() || it.title.contains(keyword) || it.body.contains(keyword)
        }.sortedWith(compareBy({ it.done }, { -it.updated }))
        countView?.text = "共 " + items.size + " 条 · 未完成 " + items.count { !it.done } + " 条" +
            (if (keyword.isNotEmpty()) " · 匹配 " + filtered.size + " 条" else "")
        if (filtered.isEmpty()) {
            val empty = TextView(this)
            empty.text = if (items.isEmpty()) "还没有笔记，点新建写第一条" else "没有匹配的条目"
            empty.textSize = 14f
            empty.setTextColor(NbPalette.textSecondary(this))
            empty.setPadding(dp(4), dp(16), dp(4), dp(16))
            host.addView(empty)
            return
        }
        val format = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
        for (item in filtered) {
            val card = NbKit.card(host)
            val head = LinearLayout(this)
            head.orientation = LinearLayout.HORIZONTAL
            head.gravity = Gravity.CENTER_VERTICAL
            val mark = TextView(this)
            mark.text = if (item.done) "✓" else "○"
            mark.textSize = 18f
            mark.setTextColor(if (item.done) NbPalette.ok(this) else NbPalette.accent(this))
            mark.setPadding(0, 0, dp(10), 0)
            head.addView(mark)
            val title = TextView(this)
            title.text = item.title.ifBlank { "无标题" }
            title.textSize = 15f
            title.setTextColor(if (item.done) NbPalette.textSecondary(this) else NbPalette.textPrimary(this))
            head.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            if (item.body.isNotBlank()) {
                val body = TextView(this)
                body.text = item.body
                body.textSize = 13f
                body.setTextColor(NbPalette.textSecondary(this))
                body.setPadding(0, dp(6), 0, 0)
                card.addView(body)
            }
            val meta = TextView(this)
            meta.text = format.format(Date(item.updated))
            meta.textSize = 11f
            meta.setTextColor(NbPalette.textSecondary(this))
            meta.setPadding(0, dp(6), 0, 0)
            card.addView(meta)
            card.setOnClickListener { edit(item) }
            card.setOnLongClickListener {
                NbSheet.showConfirm(this, "删除这条笔记", item.title.ifBlank { "无标题" }, "删除", "取消", danger = true) {
                    items.remove(item)
                    save()
                    rebuild()
                    NbUi.toast(this, "已删除")
                }
                true
            }
            mark.setOnClickListener {
                item.done = !item.done
                item.updated = System.currentTimeMillis()
                save()
                rebuild()
            }
        }
    }

    private fun edit(item: Item?) {
        NbSheet.showInput(this, if (item == null) "新建笔记" else "编辑笔记", "先写标题", item?.title ?: "", "标题", confirm = "下一步") { title ->
            val cleanTitle = title.trim()
            if (cleanTitle.isEmpty()) {
                NbUi.toast(this, "标题不能为空")
                return@showInput
            }
            NbSheet.showInput(this, "笔记内容", "可以留空，稍后再补充", item?.body ?: "", "正文", multiline = true, confirm = "保存") { body ->
                val target = item ?: Item().also { it.id = System.currentTimeMillis() }
                target.title = cleanTitle
                target.body = body.trim()
                target.updated = System.currentTimeMillis()
                if (item == null) items.add(target)
                save()
                rebuild()
                NbUi.toast(this, "已保存")
            }
        }
    }

    private fun exportAll() {
        if (items.isEmpty()) {
            NbUi.toast(this, "还没有可导出的内容")
            return
        }
        val builder = StringBuilder()
        for (item in items) {
            builder.append(if (item.done) "[x] " else "[ ] ").append(item.title).append("\n")
            if (item.body.isNotBlank()) builder.append("    ").append(item.body.replace("\n", "\n    ")).append("\n")
            builder.append("\n")
        }
        val text = builder.toString()
        val intent = android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT)
        intent.type = "text/plain"
        intent.putExtra(android.content.Intent.EXTRA_TITLE, "蜥蜴笔记-" + System.currentTimeMillis() + ".txt")
        try {
            startActivityForResult(intent, 9911)
        } catch (e: Throwable) {
            NbUi.toast(this, "无法打开保存对话框")
            return
        }
        exporting = text
    }

    private var exporting: String? = null

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 9911) return
        val text = exporting ?: return
        if (resultCode != RESULT_OK || data?.data == null) {
            NbUi.toast(this, "已取消导出")
            return
        }
        try {
            contentResolver.openOutputStream(data.data!!)?.use { it.write(text.toByteArray()) }
            NbUi.toast(this, "导出完成")
        } catch (e: Throwable) {
            NbUi.toast(this, "导出失败：" + (e.message ?: e.javaClass.simpleName))
        }
    }
}
