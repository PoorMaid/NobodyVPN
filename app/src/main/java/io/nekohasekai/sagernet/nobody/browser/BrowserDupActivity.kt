package io.nekohasekai.sagernet.nobody.browser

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
import io.nekohasekai.sagernet.nobody.core.NbDup
import io.nekohasekai.sagernet.nobody.core.NbFmt
import io.nekohasekai.sagernet.nobody.core.NbHash
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File

class BrowserDupActivity : ThemedActivity() {

    companion object {
        const val EXTRA_ROOT = "root"
    }

    private var root: File? = null
    private var report: NbDup.Report? = null
    private var job: kotlinx.coroutines.Job? = null
    private var cancelled = false
    private lateinit var stateView: TextView
    private lateinit var listView: LinearLayout
    private lateinit var scanButton: TextView
    private lateinit var cleanButton: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        val page = buildUi()
        setContentView(page)
        NbInsets.apply(page, top = true, bottom = true)
        root = resolveRoot()
        scan()
    }

    override fun onDestroy() {
        cancelled = true
        job?.cancel()
        super.onDestroy()
    }

    private fun resolveRoot(): File {
        val direct = intent?.getStringExtra(EXTRA_ROOT).orEmpty()
        if (direct.isNotBlank()) {
            val file = File(direct)
            if (runCatching { file.isDirectory }.getOrDefault(false)) return file
        }
        val roots = BrowserFileScan.deviceRoots()
        for (candidate in roots) {
            if (runCatching { candidate.isDirectory }.getOrDefault(false)) return candidate
        }
        return File("/storage/emulated/0")
    }

    private fun buildUi(): View {
        val night = NbPalette.isNight(this)
        val accent = NbPalette.accent(this)
        val ink = if (night) 0xFFE7EDF3.toInt() else 0xFF1B1F24.toInt()
        val sub = NbPalette.textSecondary(this)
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
        title.text = "重复文件"
        title.setTextColor(ink)
        title.textSize = 19f
        title.setTypeface(title.typeface, android.graphics.Typeface.BOLD)
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        scanButton = TextView(this)
        scanButton.text = "重新扫描"
        scanButton.setTextColor(accent)
        scanButton.textSize = 13f
        scanButton.setPadding(dp(10), dp(6), dp(10), dp(6))
        scanButton.setOnClickListener { scan() }
        bar.addView(scanButton)
        page.addView(bar)

        stateView = TextView(this)
        stateView.text = "正在扫描…"
        stateView.setTextColor(sub)
        stateView.textSize = 12.5f
        stateView.setPadding(0, dp(4), 0, dp(8))
        page.addView(stateView)

        cleanButton = TextView(this)
        cleanButton.text = "清理多余副本（每组保留一份）"
        cleanButton.setTextColor(0xFFFFFFFF.toInt())
        cleanButton.textSize = 14f
        cleanButton.gravity = Gravity.CENTER
        cleanButton.setPadding(0, dp(11), 0, dp(11))
        cleanButton.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(accent)
        }
        cleanButton.visibility = View.GONE
        cleanButton.setOnClickListener { confirmClean() }
        page.addView(cleanButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val scroll = ScrollView(this)
        listView = LinearLayout(this)
        listView.orientation = LinearLayout.VERTICAL
        listView.setPadding(0, dp(8), 0, dp(24))
        scroll.addView(listView)
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return page
    }

    private fun scan() {
        val base = root ?: return
        cancelled = false
        job?.cancel()
        report = null
        cleanButton.visibility = View.GONE
        stateView.text = "正在扫描 " + base.absolutePath + " …"
        listView.removeAllViews()
        job = NbTask.launchHeavy {
            val result = NbDup.find(
                base,
                cancel = { cancelled },
                onStep = { step ->
                    NbUi.post {
                        if (isFinishing || isDestroyed) return@post
                        stateView.text = step
                    }
                },
            )
            NbUi.postAlive(this@BrowserDupActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                report = result
                stateView.text = result.note
                cleanButton.visibility = if (result.groups.isEmpty()) View.GONE else View.VISIBLE
                render(result)
            }
        }
    }

    private fun render(data: NbDup.Report) {
        listView.removeAllViews()
        if (data.groups.isEmpty()) {
            listView.addView(hint(data.note))
            return
        }
        for ((index, group) in data.groups.withIndex()) {
            listView.addView(section("第 " + (index + 1) + " 组 · " + group.title))
            listView.addView(hint("SHA-256 " + NbHash.short(group.hash, 20)))
            for ((fileIndex, file) in group.files.withIndex()) {
                val keep = fileIndex == 0
                val card = row(
                    file.absolutePath,
                    (if (keep) "建议保留" else "可删除") + " · " + NbFmt.size(group.size),
                    if (keep) "已保留" else "删除",
                    if (keep) accentColor() else 0xFFE53935.toInt(),
                ) {
                    if (keep) {
                        NbUi.toast(this, "这一份作为保留副本")
                    } else {
                        removeOne(file)
                    }
                }
                card.setOnClickListener { locate(file) }
                listView.addView(card)
            }
        }
    }

    private fun locate(file: File) {
        startActivity(
            android.content.Intent(this, BrowserFilesActivity::class.java)
                .putExtra(BrowserFilesActivity.EXTRA_PATH, file.absolutePath),
        )
    }

    private fun removeOne(file: File) {
        NbSheet.showConfirm(
            this,
            "删除重复文件",
            file.absolutePath,
            "删除",
            "取消",
            true,
        ) {
            val ok = BrowserFs.delete(file)
            if (ok) {
                NbUi.toast(this, "已删除 " + file.name + " · " + NbFmt.size(runCatching { file.length() }.getOrDefault(0L)))
                scan()
            } else {
                val shell = NbPrivRemove(file)
                if (shell) {
                    NbUi.toast(this, "已通过提权通道删除 " + file.name)
                    scan()
                } else {
                    NbUi.toast(this, "删除失败，可能没有写权限")
                }
            }
        }
    }

    private fun NbPrivRemove(file: File): Boolean {
        val result = io.nekohasekai.sagernet.nobody.core.NbPriv.execAny(this, "rm -f " + quote(file.absolutePath), 30)
        return result.ok && !file.exists()
    }

    private fun quote(text: String): String = "'" + text.replace("'", "'\\''") + "'"

    private fun confirmClean() {
        val data = report ?: return
        if (data.groups.isEmpty()) return
        NbSheet.showConfirm(
            this,
            "清理多余副本",
            "按大小与 SHA-256 判重，共 " + data.groups.size + " 组，预计释放 " + NbFmt.size(data.wasted) + "，每组保留第一份。",
            "清理",
            "取消",
            true,
        ) {
            NbTask.launchHeavy {
                var removed = 0
                var freed = 0L
                for (group in data.groups) {
                    for (file in group.files.drop(1)) {
                        val size = runCatching { file.length() }.getOrDefault(0L)
                        val ok = BrowserFs.delete(file)
                        if (ok) {
                            removed++
                            freed += size
                        }
                    }
                }
                NbUi.postAlive(this@BrowserDupActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    NbUi.toast(this@BrowserDupActivity, "已删除 " + removed + " 个副本 · 释放 " + NbFmt.size(freed))
                    scan()
                }
            }
        }
    }

    private fun section(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.setTextColor(NbPalette.accent(this))
        view.textSize = 13f
        view.setTypeface(view.typeface, android.graphics.Typeface.BOLD)
        view.setPadding(0, dp(14), 0, dp(6))
        return view
    }

    private fun hint(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.setTextColor(NbPalette.textSecondary(this))
        view.textSize = 12f
        view.setPadding(0, dp(2), 0, dp(6))
        return view
    }

    private fun row(path: String, sub: String, action: String, actionColor: Int, onClick: () -> Unit): LinearLayout {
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
        val name = TextView(this)
        name.text = File(path).name
        name.setTextColor(if (night) 0xFFE7EDF3.toInt() else 0xFF1B1F24.toInt())
        name.textSize = 14f
        name.maxLines = 1
        name.ellipsize = TextUtils.TruncateAt.MIDDLE
        column.addView(name)
        val detail = TextView(this)
        detail.text = path.substringBeforeLast('/', "") + "\n" + sub
        detail.setTextColor(NbPalette.textSecondary(this))
        detail.textSize = 11.5f
        detail.maxLines = 2
        detail.ellipsize = TextUtils.TruncateAt.MIDDLE
        column.addView(detail)
        card.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val button = TextView(this)
        button.text = action
        button.setTextColor(actionColor)
        button.textSize = 12.5f
        button.setPadding(dp(10), dp(6), dp(4), dp(6))
        button.setOnClickListener { onClick() }
        card.addView(button)
        return card
    }

    private fun accentColor(): Int = NbPalette.accent(this)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
