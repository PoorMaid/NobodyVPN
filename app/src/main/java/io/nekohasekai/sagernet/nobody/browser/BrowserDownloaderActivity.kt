package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import io.nekohasekai.sagernet.nobody.NbUi

class BrowserDownloaderActivity : BrowserPageActivity() {

    override val pageTitle: String = "下载任务"

    private val handler = io.nekohasekai.sagernet.nobody.NbUi.handler()
    private var listBox: LinearLayout? = null
    private var emptyText: TextView? = null
    private var rendered = -1

    private val tick = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 800L)
        }
    }

    override fun onPageCreate() {
        NbDownloader.restore(this)
        section("保存位置")
        row(
            "内建下载目录",
            NbDownloader.dir(this).absolutePath,
            "打开",
        ) { NbFiles.openFolder(this, NbDownloader.dir(this)) }
        val custom = BrowserSaveDir.describe(this)
        row(
            "另存目录",
            if (custom.isBlank()) "未设置，下载完成后不再复制到其他目录" else custom,
            "设置",
        ) {
            runCatching { startActivity(Intent(this, BrowserSettingsActivity::class.java)) }
        }
        hint("内建下载器采用多线程分片下载。任务完成后可直接预览图片、播放视频或安装应用。")
        row("全部暂停", "保留每个任务已下载的进度", "执行") {
            NbDownloader.pauseAll()
            rendered = -1
            render()
        }
        row("全部继续", "从各自断点接着下载", "执行") {
            NbDownloader.resumeAll(this)
            rendered = -1
            render()
        }
        button("清空已结束的任务") {
            NbDownloader.clearFinished()
            rendered = -1
            render()
        }
        section("任务列表")
        val empty = TextView(this).apply {
            text = "当前没有下载任务。在网页中触发下载并选择内建下载器后，任务将显示在此处。"
            textSize = 12.5f
            setTextColor(NbPalette.textSecondary(this@BrowserDownloaderActivity))
            setPadding(0, dp(8), 0, dp(8))
        }
        pageBody.addView(empty, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        emptyText = empty
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        pageBody.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        listBox = box
    }

    private fun render() {
        val box = listBox ?: return
        val tasks = NbDownloader.tasks()
        emptyText?.visibility = if (tasks.isEmpty()) View.VISIBLE else View.GONE
        val signature = tasks.joinToString("|") { task ->
            task.id.toString() + ":" + task.status + ":" + (task.doneBytes / 131072) + ":" + task.name
        }
        if (signature.hashCode() == rendered) return
        rendered = signature.hashCode()
        box.removeAllViews()
        for (task in tasks) {
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.topMargin = dp(10)
            box.addView(taskCard(task), params)
        }
    }

    private fun taskCard(task: NbDownloader.Task): LinearLayout {
        val file = File(task.path)
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(14), dp(12), dp(14), dp(10))
        card.background = getDrawable(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL

        val frame = android.widget.FrameLayout(this)
        val thumb = ImageView(this)
        thumb.scaleType = ImageView.ScaleType.CENTER_CROP
        thumb.clipToOutline = true
        thumb.outlineProvider = ViewOutlineProvider.BACKGROUND
        thumb.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(NbPalette.accentSoft(this@BrowserDownloaderActivity))
        }
        frame.addView(thumb, ViewGroup.LayoutParams(dp(48), dp(48)))
        val icon = ImageView(this)
        icon.setImageResource(NbFiles.typeIcon(task.name))
        icon.setColorFilter(NbPalette.accent(this))
        val iconSize = dp(24)
        frame.addView(icon, android.widget.FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
        head.addView(frame, LinearLayout.LayoutParams(dp(48), dp(48)))

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(dp(12), 0, 0, 0)
        val name = TextView(this)
        name.text = task.name
        name.textSize = 13.5f
        name.maxLines = 2
        name.ellipsize = TextUtils.TruncateAt.MIDDLE
        name.setTextColor(NbPalette.textPrimary(this))
        column.addView(name)
        val state = TextView(this)
        state.textSize = 11.5f
        state.setTextColor(NbPalette.textSecondary(this))
        state.setPadding(0, dp(4), 0, 0)
        state.text = stateLine(task)
        column.addView(state)
        head.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(head)

        if (task.status != NbDownloader.DONE) {
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
            bar.max = 1000
            bar.progress = if (task.totalBytes > 0) {
                ((task.doneBytes * 1000) / task.totalBytes).toInt().coerceIn(0, 1000)
            } else {
                0
            }
            bar.isIndeterminate = task.totalBytes <= 0 &&
                (task.status == NbDownloader.RUNNING || task.status == NbDownloader.WAITING)
            bar.progressTintList = android.content.res.ColorStateList.valueOf(NbPalette.accent(this))
            card.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4)).apply {
                topMargin = dp(10)
            })
        }

        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        actions.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        actions.setPadding(0, dp(6), 0, 0)
        when (task.status) {
            NbDownloader.DONE -> {
                actions.addView(action("打开", NbPalette.accent(this)) { NbFiles.open(this, file) })
                actions.addView(action("分享", NbPalette.accent(this)) { NbFiles.share(this, file) })
                actions.addView(action("重命名", NbPalette.accent(this)) { rename(file) })
                actions.addView(action("删除", NbPalette.danger(this)) { delete(file, task) })
            }
            NbDownloader.FAILED -> {
                actions.addView(action("重试", NbPalette.accent(this)) {
                    NbDownloader.retry(this, task.id, android.webkit.WebSettings.getDefaultUserAgent(this), BrowserStore.downloadThreads)
                    rendered = -1
                    render()
                })
                actions.addView(action("删除", NbPalette.danger(this)) { delete(file, task) })
            }
            NbDownloader.CANCELED -> {
                actions.addView(action("重新开始", NbPalette.accent(this)) {
                    NbDownloader.retry(this, task.id, android.webkit.WebSettings.getDefaultUserAgent(this), BrowserStore.downloadThreads)
                    rendered = -1
                    render()
                })
                actions.addView(action("删除", NbPalette.danger(this)) { delete(file, task) })
            }
            NbDownloader.PAUSED -> {
                actions.addView(action("继续", NbPalette.accent(this)) {
                    NbDownloader.resume(this, task.id)
                    rendered = -1
                    render()
                })
                actions.addView(action("删除", NbPalette.danger(this)) { delete(file, task) })
            }
            else -> {
                actions.addView(action("暂停", NbPalette.accent(this)) {
                    NbDownloader.pause(task.id)
                    rendered = -1
                    render()
                })
            }
        }
        card.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        bindThumb(thumb, icon, file, task)
        card.setOnClickListener {
            if (task.status == NbDownloader.DONE) NbFiles.open(this, file) else showTaskMenu(task, file)
        }
        card.setOnLongClickListener {
            showTaskMenu(task, file)
            true
        }
        return card
    }

    private fun bindThumb(thumb: ImageView, icon: ImageView, file: File, task: NbDownloader.Task) {
        val media = NbFiles.isMedia(task.name) && file.exists() && file.length() > 0
        if (!media) {
            thumb.visibility = View.GONE
            icon.visibility = View.VISIBLE
            return
        }
        val key = file.absolutePath + ":" + file.length()
        thumb.tag = key
        thumb.visibility = View.VISIBLE
        icon.visibility = View.VISIBLE
        val px = dp(96)
        NbTask.scope.launch(Dispatchers.IO) {
            val bitmap = NbFiles.thumbnail(file, px)
            if (bitmap == null) return@launch
            NbUi.postAlive(this@BrowserDownloaderActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (thumb.tag == key) {
                    thumb.setImageBitmap(bitmap)
                    icon.visibility = View.GONE
                }
            }
        }
    }

    private fun action(text: String, color: Int, onClick: () -> Unit): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 12.5f
        view.setTextColor(color)
        view.setPadding(dp(12), dp(6), dp(4), dp(6))
        view.setOnClickListener { onClick() }
        return view
    }

    private fun stateLine(task: NbDownloader.Task): String {
        val total = if (task.totalBytes > 0) NbFiles.sizeText(task.totalBytes) else "大小未知"
        val percent = if (task.totalBytes > 0) (task.doneBytes * 100 / task.totalBytes) else 0
        return when (task.status) {
            NbDownloader.DONE -> NbFiles.typeLabel(task.name) + " · " + total + " · 已完成"
            NbDownloader.FAILED -> "下载失败 · " + task.error.ifBlank { "未知原因" }
            NbDownloader.CANCELED -> "已取消 · " + NbFiles.sizeText(task.doneBytes) + " / " + total
            NbDownloader.PAUSED -> "已暂停 " + percent + "% · " + NbFiles.sizeText(task.doneBytes) + " / " + total + " · 点继续接着传"
            NbDownloader.WAITING -> "等待中 · " + total
            else -> {
                NbFiles.sizeText(task.doneBytes) + " / " + total + " · " + percent + "%" +
                    if (task.speed > 0) " · " + NbFiles.sizeText(task.speed) + "/s" else ""
            }
        }
    }

    private fun showTaskMenu(task: NbDownloader.Task, file: File) {
        val actions = arrayListOf<NbSheet.Action>()
        if (task.status == NbDownloader.DONE) {
            actions.add(NbSheet.Action("打开") { NbFiles.open(this, file) })
            actions.add(NbSheet.Action("用其他应用打开") { NbFiles.openExternal(this, file) })
            actions.add(NbSheet.Action(getString(io.nekohasekai.sagernet.R.string.nobody_browser_share)) {
                NbFiles.share(this, file)
            })
            actions.add(NbSheet.Action(getString(io.nekohasekai.sagernet.R.string.nobody_browser_rename)) { rename(file) })
            if (NbFiles.isApk(task.name)) {
                actions.add(NbSheet.Action("安装应用") { NbFiles.install(this, file) })
            }
            actions.add(NbSheet.Action("复制文件路径") {
                val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("path", file.absolutePath))
                toast("路径已复制")
            })
            actions.add(NbSheet.Action("文件信息") {
                NbSheet.showDetail(
                    this,
                    task.name,
                    NbFiles.typeLabel(task.name),
                    listOf(
                        "大小： " + (if (file.exists()) NbFiles.sizeText(file.length()) else "未知"),
                        "来源： " + task.url,
                        "路径： " + file.absolutePath,
                    ),
                    null,
                    null,
                )
            })
        }
        if (task.status == NbDownloader.RUNNING || task.status == NbDownloader.WAITING) {
            actions.add(NbSheet.Action("暂停任务", detail = "进度保留，可随时继续") {
                NbDownloader.pause(task.id)
                rendered = -1
                render()
            })
            actions.add(NbSheet.Action("取消任务", detail = "放弃已下载的部分") {
                NbDownloader.cancel(task.id)
                rendered = -1
                render()
            })
        }
        if (task.status == NbDownloader.PAUSED) {
            actions.add(NbSheet.Action("继续下载", detail = "从已下载的 " + NbFiles.sizeText(task.doneBytes) + " 处接着传", emphasized = true) {
                NbDownloader.resume(this, task.id)
                rendered = -1
                render()
            })
        }
        if (task.status == NbDownloader.FAILED || task.status == NbDownloader.CANCELED) {
            actions.add(NbSheet.Action("重新开始") {
                NbDownloader.retry(this, task.id, android.webkit.WebSettings.getDefaultUserAgent(this), BrowserStore.downloadThreads)
                rendered = -1
                render()
            })
        }
        actions.add(NbSheet.Action("复制下载链接", io.nekohasekai.sagernet.R.drawable.ic_baseline_link_24) {
            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("url", task.url))
            toast("链接已复制")
        })
        actions.add(NbSheet.Action("分享下载链接", io.nekohasekai.sagernet.R.drawable.ic_social_share) {
            runCatching {
                val intent = android.content.Intent(android.content.Intent.ACTION_SEND)
                intent.type = "text/plain"
                intent.putExtra(android.content.Intent.EXTRA_SUBJECT, task.name)
                intent.putExtra(android.content.Intent.EXTRA_TEXT, task.url)
                startActivity(android.content.Intent.createChooser(intent, getString(io.nekohasekai.sagernet.R.string.nobody_browser_share)))
            }.onFailure { toast(io.nekohasekai.sagernet.nobody.core.NbErr.text(it)) }
        })
        actions.add(NbSheet.Action("用浏览器打开链接") {
            runCatching {
                startActivity(
                    android.content.Intent(this, BrowserActivity::class.java)
                        .putExtra(BrowserActivity.EXTRA_URL, task.url),
                )
            }.onFailure { toast(io.nekohasekai.sagernet.nobody.core.NbErr.text(it)) }
        })
        actions.add(NbSheet.Action("打开所在文件夹", io.nekohasekai.sagernet.R.drawable.ic_baseline_folder_24) {
            runCatching { NbFiles.openFolder(this, file.parentFile ?: file) }
                .onFailure { toast(io.nekohasekai.sagernet.nobody.core.NbErr.text(it)) }
        })
        actions.add(NbSheet.Action(getString(io.nekohasekai.sagernet.R.string.nobody_browser_delete), 0, danger = true) {
            delete(file, task)
        })
        NbSheet.showMenu(this, task.name, stateLine(task), actions)
    }

    private fun rename(file: File) {
        if (!file.exists()) {
            toast("文件不存在或已被移动")
            return
        }
        val input = NbKit.input(this, "输入新的文件名", file.name)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("重命名")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val dest = NbFiles.rename(file, input.text.toString())
                if (dest == null) {
                    toast("重命名失败，名称已存在或含非法字符")
                } else {
                    toast("已重命名为 " + dest.name)
                }
                rendered = -1
                render()
            }
            .show()
    }

    private fun delete(file: File, task: NbDownloader.Task) {
        NbKit.confirm(this, "删除文件", "将删除 " + task.name + " 及其记录，此操作不可撤销。", "删除", danger = true) {
            NbDownloader.cancel(task.id)
            NbFiles.delete(file)
            NbDownloader.remove(task.id)
            rendered = -1
            render()
        }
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