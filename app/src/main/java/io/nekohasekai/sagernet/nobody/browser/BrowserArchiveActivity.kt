package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserFs

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbArchive
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File

class BrowserArchiveActivity : ThemedActivity() {

    private var sources: List<File> = emptyList()
    private var archive: File? = null
    private var format = NbArchive.Format.ZIP
    private var level = 5
    private var password = ""
    private var showPassword = false
    private var destDir: File? = null
    private var nameField: EditText? = null
    private var passwordRow: TextView? = null
    private var formatRow: TextView? = null
    private var levelRow: TextView? = null
    private var destRow: TextView? = null
    private var summary: TextView? = null
    private var stateView: TextView? = null
    private var progress: ProgressBar? = null
    private var startButton: TextView? = null
    private var cancelButton: TextView? = null
    private var running = false
    private var cancelled = false
    private var job: kotlinx.coroutines.Job? = null

    private val extracting: Boolean get() = archive != null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        readIntent()
        val page = buildUi()
        setContentView(page)
        NbInsets.apply(page, top = true, bottom = true)
        if (!extracting) nameField?.setText(NbArchive.suggestName(sources, format))
        refreshForm()
    }

    override fun onDestroy() {
        cancelled = true
        job?.cancel()
        super.onDestroy()
    }

    private fun readIntent() {
        val single = intent?.getStringExtra(EXTRA_ARCHIVE).orEmpty()
        if (single.isNotBlank()) {
            val file = File(single)
            if (file.isFile) {
                archive = file
                format = NbArchive.formatOf(file.name) ?: NbArchive.Format.ZIP
                destDir = File(file.parentFile ?: File("/storage/emulated/0"), file.name.removeSuffix("." + format.ext))
                return
            }
        }
        val list = intent?.getStringArrayListExtra(EXTRA_SOURCES).orEmpty()
        sources = list.map { File(it) }.filter { it.exists() }
        val parent = sources.firstOrNull()?.parentFile ?: File("/storage/emulated/0")
        destDir = parent
    }

    private fun buildUi(): View {
        val night = NbPalette.isNight(this)
        val accent = NbPalette.accent(this)
        val ink = if (night) 0xFFE7EDF3.toInt() else 0xFF1B1F24.toInt()
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setBackgroundColor(if (night) 0xFF0B0E12.toInt() else 0xFFF2F4F7.toInt())
        page.setPadding(dp(16), dp(10), dp(16), dp(12))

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
        title.text = if (extracting) "解压" else "打包压缩"
        title.setTextColor(ink)
        title.textSize = 19f
        title.setTypeface(title.typeface, Typeface.BOLD)
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = ImageButton(this)
        close.setImageResource(R.drawable.ic_navigation_close)
        close.setBackgroundColor(0)
        close.setColorFilter(ink)
        close.setOnClickListener { finish() }
        bar.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        page.addView(bar)

        val summaryView = TextView(this)
        summaryView.setTextColor(NbPalette.textSecondary(this))
        summaryView.textSize = 12.5f
        summaryView.setPadding(0, dp(2), 0, dp(8))
        summary = summaryView
        page.addView(summaryView)

        val scroll = ScrollView(this)
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.setPadding(0, 0, 0, dp(16))
        scroll.addView(body)
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        if (!extracting) {
            val input = EditText(this)
            input.setTextSize(13.5f)
            input.setTextColor(ink)
            input.setSingleLine(true)
            input.background = getDrawable(R.drawable.bg_nobody_field)
            input.setPadding(dp(12), dp(9), dp(12), dp(9))
            nameField = input
            body.addView(field("压缩包名称", input))
            formatRow = row(body, "格式", "") { pickFormat() }
            levelRow = row(body, "压缩等级", "") { pickLevel() }
            passwordRow = row(body, "密码", "") { editPassword() }
        } else {
            passwordRow = row(body, "密码", "") { editPassword() }
        }
        destRow = row(body, "保存位置", "") { pickDest() }

        stateView = TextView(this)
        stateView?.setTextColor(NbPalette.textSecondary(this))
        stateView?.textSize = 12.5f
        stateView?.setPadding(0, dp(10), 0, 0)
        body.addView(stateView)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress?.max = 100
        progress?.progress = 0
        progress?.visibility = View.GONE
        body.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)))

        startButton = TextView(this)
        startButton?.text = if (extracting) "开始解压" else "开始打包"
        startButton?.setTextColor(0xFFFFFFFF.toInt())
        startButton?.textSize = 15f
        startButton?.gravity = Gravity.CENTER
        startButton?.setPadding(0, dp(13), 0, dp(13))
        startButton?.background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(accent)
        }
        startButton?.setOnClickListener { start() }
        page.addView(startButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        cancelButton = TextView(this)
        cancelButton?.text = "取消任务"
        cancelButton?.setTextColor(NbPalette.danger(this))
        cancelButton?.textSize = 14f
        cancelButton?.gravity = Gravity.CENTER
        cancelButton?.setPadding(0, dp(11), 0, dp(11))
        cancelButton?.visibility = View.GONE
        cancelButton?.setOnClickListener {
            if (running) {
                cancelled = true
                stateView?.text = "正在取消…"
            }
        }
        page.addView(cancelButton)
        return page
    }

    private fun field(label: String, input: EditText): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(0, dp(4), 0, dp(8))
        val caption = TextView(this)
        caption.text = label
        caption.setTextColor(NbPalette.textSecondary(this))
        caption.textSize = 12f
        box.addView(caption)
        box.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return box
    }

    private fun row(parent: LinearLayout, label: String, value: String, onClick: () -> Unit): TextView {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.setPadding(dp(14), dp(12), dp(14), dp(12))
        card.background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(if (NbPalette.isNight(this@BrowserArchiveActivity)) 0xFF161B21.toInt() else 0xFFFFFFFF.toInt())
        }
        val caption = TextView(this)
        caption.text = label
        caption.setTextColor(NbPalette.textPrimary(this))
        caption.textSize = 14f
        card.addView(caption, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val valueView = TextView(this)
        valueView.text = value
        valueView.setTextColor(NbPalette.accent(this))
        valueView.textSize = 13f
        card.addView(valueView)
        val chevron = TextView(this)
        chevron.text = " ›"
        chevron.setTextColor(NbPalette.textSecondary(this))
        chevron.textSize = 15f
        card.addView(chevron)
        card.setOnClickListener { onClick() }
        val wrap = LinearLayout(this)
        wrap.setPadding(0, dp(3), 0, dp(3))
        wrap.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        parent.addView(wrap)
        return valueView
    }

    private fun refreshForm() {
        val target = archive
        if (target != null) {
            summary?.text = target.name + " · " + BrowserFs.sizeText(target.length()) + " · " + format.label
            passwordRow?.text = if (password.isBlank()) "未填写" else if (showPassword) password else "••••••"
            val dest = destDir
            destRow?.text = dest?.absolutePath ?: "未选择"
            return
        }
        val total = sources.sumOf { if (it.isDirectory) BrowserFs.folderSize(it) else it.length() }
        summary?.text = "共 " + sources.size + " 项 · " + BrowserFs.sizeText(total) + " · 含子目录整树打包"
        formatRow?.text = format.label
        levelRow?.text = if (format.level) NbArchive.levelLabel(level) else "该格式固定"
        passwordRow?.text = when {
            !format.password -> "该格式不支持"
            password.isBlank() -> "未设置"
            showPassword -> password
            else -> "••••••"
        }
        val dest = destDir
        destRow?.text = dest?.absolutePath ?: "未选择"
        nameField?.hint = NbArchive.suggestName(sources, format)
    }

    private fun pickFormat() {
        val actions = ArrayList<NbSheet.Action>()
        for (item in NbArchive.Format.values()) {
            actions.add(
                NbSheet.Action(
                    item.label,
                    R.drawable.ic_baseline_save_24,
                    checked = item == format,
                    detail = item.hint,
                ) {
                    val oldName = nameField?.text?.toString().orEmpty()
                    format = item
                    if (oldName.isNotBlank()) {
                        val base = oldName.substringBeforeLast('.', oldName)
                        nameField?.setText(base + "." + item.ext)
                    }
                    if (!item.password) password = ""
                    refreshForm()
                },
            )
        }
        NbSheet.showMenu(this, "选择压缩格式", format.label, actions)
    }

    private fun pickLevel() {
        if (!format.level) {
            NbUi.toast(this, format.label + " 的压缩等级固定，不可调整")
            return
        }
        val actions = ArrayList<NbSheet.Action>()
        for (item in NbArchive.levels) {
            actions.add(
                NbSheet.Action(item.label, R.drawable.ic_baseline_view_list_24, checked = item.value == level, detail = item.hint) {
                    level = item.value
                    refreshForm()
                },
            )
        }
        NbSheet.showMenu(this, "压缩等级", NbArchive.levelLabel(level), actions)
    }

    private fun editPassword() {
        if (!format.password) {
            NbUi.toast(this, format.label + " 不支持密码，改用 ZIP 才能加密")
            return
        }
        NbSheet.showInput(
            this,
            "压缩密码",
            "留空表示不加密 · 仅 ZIP 支持 AES-256",
            password,
            "输入密码",
        ) { raw ->
            password = raw
            showPassword = password.isNotBlank()
            refreshForm()
        }
    }

    private fun pickDest() {
        val actions = ArrayList<NbSheet.Action>()
        val start = archive?.parentFile ?: sources.firstOrNull()?.parentFile
        if (start != null) {
            actions.add(NbSheet.Action("源文件所在目录", R.drawable.ic_baseline_folder_24, detail = start.absolutePath) {
                destDir = start
                refreshForm()
            })
        }
        val download = File("/storage/emulated/0/Download")
        actions.add(NbSheet.Action("下载目录", R.drawable.ic_baseline_download_24, detail = download.absolutePath) {
            destDir = download
            refreshForm()
        })
        actions.add(NbSheet.Action("手动输入路径", R.drawable.ic_baseline_link_24) {
            NbSheet.showInput(this, "保存位置", "输入绝对路径", destDir?.absolutePath.orEmpty(), "/storage/emulated/0/Download") { raw ->
                val text = raw.trim()
                if (text.isBlank()) return@showInput
                val dir = File(text)
                if (!dir.isDirectory && !dir.mkdirs()) {
                    NbUi.toast(this, "该路径不可写")
                    return@showInput
                }
                destDir = dir
                refreshForm()
            }
        })
        NbSheet.showMenu(this, "保存位置", destDir?.absolutePath, actions)
    }

    private fun start() {
        if (running) return
        val home = destDir
        if (home == null) {
            NbUi.toast(this, "请先选择保存位置")
            return
        }
        if (!home.isDirectory && !home.mkdirs()) {
            NbUi.toast(this, "保存位置不可写")
            return
        }
        if (extracting) startExtract(home) else startCompress(home)
    }

    private fun beginUi(text: String) {
        running = true
        cancelled = false
        stateView?.text = text
        progress?.visibility = View.VISIBLE
        progress?.progress = 0
        startButton?.visibility = View.GONE
        cancelButton?.visibility = View.VISIBLE
    }

    private fun endUi(text: String) {
        running = false
        stateView?.text = text
        progress?.visibility = View.GONE
        startButton?.visibility = View.VISIBLE
        cancelButton?.visibility = View.GONE
    }

    private fun startCompress(home: File) {
        if (sources.isEmpty()) {
            NbUi.toast(this, "没有可打包的内容")
            return
        }
        if (format == NbArchive.Format.GZ && sources.size != 1) {
            NbUi.toast(this, "GZ 只能打包单个文件，请改选 ZIP")
            return
        }
        val typed = nameField?.text?.toString()?.trim().orEmpty()
        val base = typed.ifBlank { NbArchive.suggestName(sources, format) }
        val name = if (base.contains('.')) base else base + "." + format.ext
        val target = NbArchive.uniqueArchive(home, name)
        val options = NbArchive.Options(format, level, password)
        beginUi("正在打包 " + target.name + " …")
        job = NbTask.io {
            var lastTick = 0L
            val outcome = NbArchive.compress(sources, target, options, { cancelled }) { step ->
                val now = System.currentTimeMillis()
                if (now - lastTick >= 120L) {
                    lastTick = now
                    NbUi.post {
                        stateView?.text = "正在打包 " + step.done + " / " + step.total + " · " + step.name
                        progress?.progress = if (step.total > 0) (step.done * 100 / step.total) else 0
                    }
                }
            }
            NbUi.postAlive(this@BrowserArchiveActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (outcome.ok) {
                    endUi("已生成 " + target.name + " · " + BrowserFs.sizeText(target.length()) + " · 条目 " + outcome.count)
                    NbUi.toast(this@BrowserArchiveActivity, "打包完成：" + target.name)
                    destDir = home
                    refreshForm()
                } else {
                    endUi(outcome.message)
                    NbUi.toast(this@BrowserArchiveActivity, outcome.message)
                }
            }
        }
    }

    private fun startExtract(home: File) {
        val file = archive ?: return
        if (!NbArchive.isArchive(file)) {
            NbUi.toast(this, "无法识别这个压缩包格式")
            return
        }
        beginUi("正在解压 " + file.name + " …")
        job = NbTask.io {
            var lastTick = 0L
            val outcome = NbArchive.extract(file, home, password, { cancelled }) { step ->
                val now = System.currentTimeMillis()
                if (now - lastTick >= 120L) {
                    lastTick = now
                    NbUi.post {
                        stateView?.text = "已解压 " + step.done + " 项 · " + step.name
                        if (step.total > 0) progress?.progress = (step.done * 100 / step.total)
                    }
                }
            }
            NbUi.postAlive(this@BrowserArchiveActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (outcome.ok) {
                    endUi("已解压 " + outcome.count + " 个文件到 " + home.name)
                    NbUi.toast(this@BrowserArchiveActivity, "解压完成，共 " + outcome.count + " 个文件")
                } else {
                    endUi(outcome.message)
                    NbUi.toast(this@BrowserArchiveActivity, outcome.message)
                }
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_SOURCES = "archive_sources"
        const val EXTRA_ARCHIVE = "archive_file"
    }
}
