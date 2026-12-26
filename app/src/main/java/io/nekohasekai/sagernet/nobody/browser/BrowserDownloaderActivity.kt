package io.nekohasekai.sagernet.nobody.browser

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette

class BrowserDownloaderActivity : BrowserPageActivity() {

    override val pageTitle: String = "下载任务"

    private val handler = Handler(Looper.getMainLooper())
    private var listBox: LinearLayout? = null
    private var emptyText: TextView? = null
    private var rendered = -1

    private val tick = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 700L)
        }
    }

    override fun onPageCreate() {
        section("保存位置", NbDownloader.dir(this).absolutePath)
        hint("内建下载器支持多线程分片，文件保存在上面的目录，点任务里的“打开”可以直接查看。")
        button("清空已结束的任务") {
            NbDownloader.clearFinished()
            rendered = -1
            render()
        }
        section("任务列表")
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        pageBody.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        listBox = box
        val empty = TextView(this)
        empty.text = "还没有下载任务。在网页里点下载链接，选择“内建下载器”就会出现在这里。"
        empty.textSize = 12.5f
        empty.setTextColor(NbPalette.textSecondary(this))
        empty.setPadding(0, dp(8), 0, dp(8))
        pageBody.addView(empty, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        emptyText = empty
    }

    private fun render() {
        val box = listBox ?: return
        val tasks = NbDownloader.tasks()
        val signature = tasks.joinToString("|") { it.id.toString() + ":" + it.status + ":" + (it.doneBytes / 262144) }
        if (signature.hashCode() == rendered) return
        rendered = signature.hashCode()
        box.removeAllViews()
        emptyText?.visibility = if (tasks.isEmpty()) TextView.VISIBLE else TextView.GONE
        for (task in tasks) {
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.topMargin = dp(8)
            box.addView(taskCard(task), params)
        }
    }

    private fun taskCard(task: NbDownloader.Task): LinearLayout {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(14), dp(12), dp(14), dp(12))
        card.background = getDrawable(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)

        val title = TextView(this)
        title.text = task.name
        title.textSize = 13.5f
        title.maxLines = 1
        title.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        title.setTextColor(NbPalette.textPrimary(this))
        card.addView(title)

        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = 1000
        bar.progress = if (task.totalBytes > 0) ((task.doneBytes * 1000) / task.totalBytes).toInt().coerceIn(0, 1000) else 0
        bar.progressTintList = android.content.res.ColorStateList.valueOf(NbPalette.accent(this))
        card.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)).apply {
            topMargin = dp(8)
        })

        val footer = LinearLayout(this)
        footer.orientation = LinearLayout.HORIZONTAL
        footer.gravity = Gravity.CENTER_VERTICAL
        val state = TextView(this)
        state.textSize = 11.5f
        state.setTextColor(NbPalette.textSecondary(this))
        val done = formatSize(task.doneBytes)
        val total = if (task.totalBytes > 0) formatSize(task.totalBytes) else "未知大小"
        state.text = when (task.status) {
            NbDownloader.DONE -> "已完成 · " + total
            NbDownloader.FAILED -> "失败 · " + task.error
            NbDownloader.CANCELED -> "已取消"
            NbDownloader.WAITING -> "等待中 · " + total
            else -> done + " / " + total
        }
        footer.addView(state, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (task.status == NbDownloader.RUNNING || task.status == NbDownloader.WAITING) {
            val cancel = TextView(this)
            cancel.text = "取消"
            cancel.textSize = 12f
            cancel.setTextColor(NbPalette.danger(this))
            cancel.setPadding(dp(10), dp(4), dp(4), dp(4))
            cancel.setOnClickListener {
                NbDownloader.cancel(task.id)
                rendered = -1
                render()
            }
            footer.addView(cancel)
        }
        if (task.status == NbDownloader.DONE) {
            val open = TextView(this)
            open.text = "打开"
            open.textSize = 12f
            open.setTextColor(NbPalette.accent(this))
            open.setPadding(dp(10), dp(4), dp(4), dp(4))
            open.setOnClickListener { NbDownloader.open(this, task) }
            footer.addView(open)
        }
        if (task.status == NbDownloader.FAILED) {
            val retry = TextView(this)
            retry.text = "重试"
            retry.textSize = 12f
            retry.setTextColor(NbPalette.accent(this))
            retry.setPadding(dp(10), dp(4), dp(4), dp(4))
            retry.setOnClickListener {
                NbDownloader.retry(this, task.id, android.webkit.WebSettings.getDefaultUserAgent(this), BrowserStore.downloadThreads)
                rendered = -1
                render()
            }
            footer.addView(retry)
        }
        card.addView(footer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4)
        })

        return card
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024 && index < units.size - 1) {
            value /= 1024
            index++
        }
        return String.format(java.util.Locale.US, "%.1f %s", value, units[index])
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(tick)
        rendered = -1
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        listBox = null
        emptyText = null
        super.onDestroy()
    }
}