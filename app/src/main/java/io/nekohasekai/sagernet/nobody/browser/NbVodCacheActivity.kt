package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbFmt
import io.nekohasekai.sagernet.nobody.ui.NbKit
import io.nekohasekai.sagernet.nobody.vod.NbVodOffline
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NbVodCacheActivity : BrowserPageActivity() {

    override val pageTitle: String = "影视缓存"

    private var host: LinearLayout? = null
    private val refresh = { if (NbUi.alive(this)) render() }

    override fun onBarExtra(bar: LinearLayout) {
        val more = TextView(this)
        more.text = "说明"
        more.textSize = 13f
        more.setTextColor(NbPalette.textSecondary(this))
        more.setPadding(dp(8), dp(2), dp(4), dp(2))
        more.setOnClickListener { showTips() }
        bar.addView(more)
    }

    override fun onPageCreate() {
        section("影视缓存", "把在线播放的剧集分片缓存到本机，断网也能接着看")
        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        host = container
        pageBody.addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        NbVodOffline.restore(this)
        NbVodOffline.observe(refresh)
        render()
        hint("缓存文件落在 " + NbVodOffline.storageHint(this) + " 的视频目录，属于你自己的设备，不上传、不分享")
    }

    override fun onDestroy() {
        NbVodOffline.forget(refresh)
        super.onDestroy()
    }

    private fun render() {
        val container = host ?: return
        container.removeAllViews()
        val tasks = NbVodOffline.tasks()
        if (tasks.isEmpty()) {
            NbKit.empty(container, "还没有缓存任何影片", "在影视详情里长按某一集，选「缓存到本机」")
            return
        }
        val running = tasks.count { it.status == NbVodOffline.RUNNING }
        val done = tasks.count { it.status == NbVodOffline.DONE }
        val totalBytes = tasks.filter { it.status == NbVodOffline.DONE }.sumOf { it.bytes }
        val head = NbKit.card(container)
        val summary = TextView(this)
        summary.text = "进行中 " + running + " · 已完成 " + done + " · 共占 " + NbFmt.size(totalBytes)
        summary.textSize = 12.5f
        summary.setTextColor(NbPalette.textSecondary(this))
        head.addView(summary)
        for (task in tasks) {
            buildRow(task, container)
        }
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        actions.setPadding(0, dp(10), 0, 0)
        val clean = NbKit.button(actions, "清理已完成", danger = true) {
            if (tasks.none { it.status != NbVodOffline.RUNNING }) {
                NbUi.toast(this, "没有已完成的缓存")
            } else {
                NbSheet.showConfirm(this, "清理已完成", "会删除这些缓存文件，影片需要重新缓存", "删除", "取消", danger = true) {
                    NbVodOffline.clearFinished(this)
                    render()
                    NbUi.toast(this, "已清理")
                }
            }
        }
        NbKit.attach(actions, clean, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val dir = NbKit.button(actions, "复制缓存目录") {
            runCatching {
                val clip = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clip.setPrimaryClip(android.content.ClipData.newPlainText("dir", NbVodOffline.dir(this).absolutePath))
                NbUi.toast(this, "已复制目录路径：" + NbVodOffline.dir(this).absolutePath)
            }.onFailure { NbUi.toast(this, "复制失败：" + (it.message ?: it.javaClass.simpleName)) }
        }
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        params.leftMargin = dp(8)
        NbKit.attach(actions, dir, params)
        container.addView(actions)
    }

    private fun buildRow(task: NbVodOffline.Task, container: LinearLayout) {
        val card = NbKit.card(container)
        val title = TextView(this)
        title.text = task.name
        title.textSize = 14f
        title.setTextColor(NbPalette.textPrimary(this))
        title.maxLines = 2
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        card.addView(title)

        val status = TextView(this)
        status.textSize = 12f
        status.setTextColor(if (task.status == NbVodOffline.FAILED) NbPalette.danger(this) else NbPalette.textSecondary(this))
        status.setPadding(0, dp(4), 0, 0)
        status.text = when (task.status) {
            NbVodOffline.RUNNING -> "正在缓存 " + task.done + " / " + task.segments + " 段 · 已存 " + NbFmt.size(task.bytes)
            NbVodOffline.DONE -> "已完成 · " + NbFmt.size(task.bytes) + " · " + formatTime(task.at)
            NbVodOffline.CANCELED -> "已取消 · " + formatTime(task.at)
            else -> "失败 · " + task.error.ifBlank { "没有拿到具体原因" }
        }
        card.addView(status)

        if (task.status == NbVodOffline.RUNNING) {
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
            bar.max = 100
            bar.progress = if (task.segments > 0) ((task.done * 100) / task.segments).coerceIn(0, 100) else 0
            bar.isIndeterminate = task.segments <= 0
            bar.setPadding(0, dp(8), 0, 0)
            card.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(10), 0, 0)

        if (task.status == NbVodOffline.DONE) {
            val play = NbKit.solidButton(row, "播放缓存") {
                NbPlayerActivity.open(this, "file://" + task.path, task.name, "")
            }
            NbKit.attach(row, play, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val share = NbKit.button(row, "用其他应用打开") { openExternal(task) }
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            params.leftMargin = dp(8)
            NbKit.attach(row, share, params)
        } else if (task.status == NbVodOffline.RUNNING) {
            val cancel = NbKit.button(row, "停止缓存", danger = true) {
                NbVodOffline.cancel(task.id)
                NbUi.toast(this, "已发出停止指令，正在收尾")
            }
            NbKit.attach(row, cancel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        } else {
            val retry = NbKit.button(row, "重新缓存") { retry(task) }
            NbKit.attach(row, retry, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }

        val remove = NbKit.button(row, if (task.status == NbVodOffline.RUNNING) "放弃并删除" else "删除", danger = true) {
            NbSheet.showConfirm(this, "删除缓存", "会删除这条缓存记录与已经缓存的文件", "删除", "取消", danger = true) {
                NbVodOffline.remove(this, task.id)
                render()
                NbUi.toast(this, "已删除")
            }
        }
        val removeParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        removeParams.leftMargin = dp(8)
        NbKit.attach(row, remove, removeParams)
        card.addView(row)

        card.setOnClickListener {
            if (task.status == NbVodOffline.DONE) {
                NbPlayerActivity.open(this, "file://" + task.path, task.name, "")
            } else {
                NbUi.toast(this, status.text.toString())
            }
        }
    }

    private fun retry(task: NbVodOffline.Task) {
        val result = NbVodOffline.start(this, task.name, task.url)
        if (result.ok) {
            render()
            NbUi.toast(this, result.message)
        } else {
            NbUi.toast(this, result.message)
        }
    }

    private fun openExternal(task: NbVodOffline.Task) {
        runCatching {
            val file = java.io.File(task.path)
            val uri = androidx.core.content.FileProvider.getUriForFile(this, packageName + ".cache", file)
            val intent = Intent(Intent.ACTION_VIEW)
            intent.setDataAndType(uri, "video/mp2t")
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, "用其他应用打开"))
        }.onFailure {
            NbUi.toast(this, "没有能打开这个文件的应用：" + (it.message ?: it.javaClass.simpleName))
        }
    }

    private fun showTips() {
        NbSheet.showDetail(
            this,
            "影视缓存",
            "只在本机，不上传、不分享",
            listOf(
                "缓存是把播放地址里的分片逐段下载到本机，然后按顺序拼成一个文件，断网或源站抽风时也能看。",
                "分片可能是加密的，加密分片会在下载时用源站给的密钥解开，解不开会写明是哪一段失败。",
                "文件落在下载目录的视频分类里，其他播放器也能直接打开。",
                "缓存只存你自己点播的那一集，应用不内置、不预装、不分发任何影片。",
                "全部任务在后台线程跑，最多同时下 4 段，进度会实时回写这一页与通知栏。",
            ),
        )
    }

    private fun formatTime(at: Long): String = runCatching {
        SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(at))
    }.getOrElse { "" }

    companion object {
        fun open(context: Context) {
            runCatching { context.startActivity(Intent(context, NbVodCacheActivity::class.java)) }
        }
    }
}
