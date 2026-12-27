package io.nekohasekai.sagernet.nobody.browser

import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask

class BrowserHomeThemeActivity : BrowserPageActivity() {

    override val pageTitle: String = "浏览器主页"

    private var loading = false
    private var token = 0
    private var themes: List<HomeTheme> = emptyList()
    private var note = ""
    private var listBox: LinearLayout? = null

    override fun onPageCreate() {
        load()
    }

    private fun load() {
        if (loading) return
        loading = true
        val current = token + 1
        token = current
        pageBody.removeAllViews()
        listBox = null
        hint("浏览器主页是整套起始页模版：搜索框、常驻快捷入口与壁纸都由模版自带，应用后新标签页直接使用；随时可恢复原生主页。")
        row("当前主页", currentThemeLabel(), null) { }
        row("恢复原生主页", "关闭主题，回到内置首页") { restore() }
        row("刷新主页列表", "重新从模版库拉取，附预览图与作者") { load() }
        hint("正在拉取主题库…")
        NbTask.io {
            val result = NbHomeTheme.list(this)
            NbUi.post {
                if (!NbUi.alive(this) || current != token) return@post
                loading = false
                themes = result.first
                note = result.second
                render()
            }
        }
    }

    private fun currentThemeLabel(): String {
        val id = NbHomeTheme.appliedId()
        if (id.isBlank() || !NbHomeTheme.active(this)) return "原生主页"
        val cached = themes.firstOrNull { it.id == id }
        return cached?.name ?: id
    }

    private fun restore() {
        if (!NbHomeTheme.active(this) && NbHomeTheme.appliedId().isBlank()) {
            toast("当前已经是原生主页")
            return
        }
        NbB.confirm(this, "恢复原生主页", "主题页面会被删除，首页回到内置布局。", "恢复") {
            NbHomeTheme.clear(this)
            toast("已恢复原生主页")
            render()
        }
    }

    private fun render() {
        pageBody.removeAllViews()
        listBox = null
        hint(if (note.isBlank()) "浏览器主页" else "数据来源：" + note)
        row("当前主页", currentThemeLabel(), null) { }
        row("恢复原生主页", "关闭主题，回到内置首页") { restore() }
        row("刷新主页列表", "重新从模版库拉取，附预览图与作者") { load() }

        if (themes.isEmpty()) {
            hint(if (note.isBlank()) "主题库暂时没有内容，稍后重试" else note)
            return
        }

        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        pageBody.addView(holder)
        listBox = holder
        for (theme in themes) holder.addView(themeCard(holder, theme))
    }

    private fun themeCard(parent: LinearLayout, theme: HomeTheme): LinearLayout {
        val card = NbB.card(parent)
        val applied = NbHomeTheme.appliedId() == theme.id && NbHomeTheme.active(this)
        val line = LinearLayout(this)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        line.setPadding(dp(12), dp(10), dp(12), dp(10))

        val preview = ImageView(this)
        val shape = GradientDrawable()
        shape.cornerRadius = dp(10).toFloat()
        shape.setColor(if (NbPalette.isLight(this)) 0xFFEDEFF3.toInt() else 0xFF1B1F24.toInt())
        preview.background = shape
        preview.clipToOutline = true
        preview.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        preview.scaleType = ImageView.ScaleType.CENTER_CROP
        val size = LinearLayout.LayoutParams(dp(58), dp(100))
        size.marginEnd = dp(12)
        line.addView(preview, size)

        val text = LinearLayout(this)
        text.orientation = LinearLayout.VERTICAL
        val title = TextView(this)
        title.text = theme.name + (if (applied) " · 使用中" else "")
        title.textSize = 15f
        title.setTextColor(NbPalette.textPrimary(this))
        title.typeface = android.graphics.Typeface.DEFAULT_BOLD
        text.addView(title)
        if (theme.author.isNotBlank()) {
            val author = TextView(this)
            author.text = "作者 " + theme.author
            author.textSize = 12f
            author.setTextColor(NbPalette.textSecondary(this))
            author.setPadding(0, dp(3), 0, 0)
            text.addView(author)
        }
        val state = TextView(this)
        state.text = if (applied) "轻触更换或重置" else "轻触查看并应用"
        state.textSize = 12f
        state.setTextColor(NbPalette.textSecondary(this))
        state.setPadding(0, dp(6), 0, 0)
        text.addView(state)
        line.addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        card.addView(line)
        line.setOnClickListener { showTheme(theme) }

        if (theme.preview.isNotBlank()) {
            val tag = theme.preview
            NbTask.io {
                val bitmap = NbHomeTheme.preview(theme.preview, dp(58), dp(100))
                NbUi.post {
                    if (!NbUi.alive(this)) return@post
                    if (tag != theme.preview) return@post
                    if (bitmap != null) preview.setImageBitmap(bitmap)
                }
            }
        }
        return card
    }

    private fun showTheme(theme: HomeTheme) {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action(
            if (NbHomeTheme.appliedId() == theme.id) "重新应用" else "应用这套主题",
            emphasized = true,
            detail = if (theme.author.isBlank()) null else "作者 " + theme.author,
        ) { applyTheme(theme) })
        if (theme.preview.isNotBlank()) {
            actions.add(NbSheet.Action("预览效果图", detail = "在浏览器中打开主题预览图") {
                startActivity(android.content.Intent(this, BrowserActivity::class.java).putExtra(BrowserActivity.EXTRA_URL, theme.preview))
            })
        }
        if (NbHomeTheme.appliedId() == theme.id) {
            actions.add(NbSheet.Action("恢复原生主页", danger = true) { restore() })
        }
        NbSheet.showMenu(this, theme.name, "应用后立即生效，可随时恢复原生主页", actions, searchable = false)
    }

    private fun applyTheme(theme: HomeTheme) {
        toast("正在下载主题…")
        NbTask.io {
            val failure = NbHomeTheme.install(this, theme)
            NbUi.post {
                if (!NbUi.alive(this)) return@post
                if (failure == null) {
                    toast("已应用：" + theme.name + "，返回首页查看")
                    render()
                } else {
                    toast(failure)
                }
            }
        }
    }
}