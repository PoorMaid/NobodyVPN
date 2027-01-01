package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserLimits

import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette

class BrowserSniffActivity : BrowserPageActivity() {

    companion object {
        const val EXTRA_KIND = "nobody_sniff_kind"
    }

    override val pageTitle: String = "资源嗅探"

    private lateinit var listBox: LinearLayout
    private var filter: String = ""
    private lateinit var filterLabel: TextView

    override fun onBarExtra(bar: LinearLayout) {
        filterLabel = TextView(this)
        filterLabel.text = "全部"
        filterLabel.textSize = 13f
        filterLabel.setPadding(dp(8), dp(4), dp(8), dp(4))
        filterLabel.setTextColor(NbPalette.accent(this))
        filterLabel.setOnClickListener { pickFilter() }
        bar.addView(filterLabel)
        val clear = TextView(this)
        clear.text = "清空"
        clear.textSize = 13f
        clear.setPadding(dp(8), dp(4), dp(4), dp(4))
        clear.setTextColor(NbPalette.textSecondary(this))
        clear.setOnClickListener {
            NbB.confirm(this, "清空嗅探结果", "只清空本次记录的地址，不影响已下载的文件。", "清空") {
                BrowserSniff.clear()
                render()
            }
        }
        bar.addView(clear)
    }

    override fun onPageCreate() {
        filter = intent.getStringExtra(EXTRA_KIND) ?: ""
        if (filter.isNotBlank()) filterLabel.text = filter
        hint("浏览网页时这里会收集页面加载过的图片、音视频和文件地址，方便一次性保存。最多保留 " + BrowserLimits.SNIFF + " 条，超出后自动丢弃最早的记录。")
        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        pageBody.addView(listBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        render()
    }

    private fun pickFilter() {
        val options = arrayOf("全部", "图片", "媒体", "文件")
        MaterialAlertDialogBuilder(this)
            .setTitle("筛选类型")
            .setItems(options) { _, which ->
                filter = if (which == 0) "" else options[which]
                filterLabel.text = options[which]
                render()
            }
            .show()
    }

    private fun render() {
        listBox.removeAllViews()
        val items = BrowserSniff.list(kind = filter)
        if (items.isEmpty()) {
            hint("暂无记录，请先打开包含图片或视频的网页。")
            return
        }
        for (item in items) {
            val name = item.url.substringBefore('?').substringAfterLast('/').ifBlank { item.url }
            val row = NbB.row(listBox, name, item.kind + " · " + item.host, null) {
                MaterialAlertDialogBuilder(this)
                    .setTitle(name)
                    .setItems(arrayOf("新标签打开", "下载文件", "复制链接")) { _, which ->
                        when (which) {
                            0 -> {
                                BrowserActivity.open(this, item.url)
                                finish()
                            }
                            1 -> {
                                BrowserVideoDownload.start(this, item.url, null) { message -> toast(message) }
                            }
                            else -> {
                                copy(item.url)
                            }
                        }
                    }
                    .show()
            }
            row.setOnLongClickListener {
                copy(item.url)
                true
            }
        }
    }

    private fun copy(text: String) {
        val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("url", text))
        toast("已复制")
    }
}