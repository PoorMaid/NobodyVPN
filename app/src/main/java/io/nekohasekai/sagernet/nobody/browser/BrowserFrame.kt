package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.ui.ThemedActivity

object NbB {

    fun dp(context: Context, value: Int): Int = io.nekohasekai.sagernet.nobody.ui.NbKit.dp(context, value)

    fun section(parent: LinearLayout, title: String, desc: String? = null) =
        io.nekohasekai.sagernet.nobody.ui.NbKit.section(parent, title, desc)

    fun card(parent: LinearLayout) = io.nekohasekai.sagernet.nobody.ui.NbKit.card(parent)

    fun row(parent: LinearLayout, title: String, subtitle: String? = null, value: String? = null, onClick: (() -> Unit)? = null) =
        io.nekohasekai.sagernet.nobody.ui.NbKit.row(parent, title, subtitle, value, onClick)

    fun switchRow(parent: LinearLayout, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
        io.nekohasekai.sagernet.nobody.ui.NbKit.switchRow(parent, title, subtitle, checked, onChange)

    fun button(parent: LinearLayout, text: String, danger: Boolean = false, onClick: () -> Unit) =
        io.nekohasekai.sagernet.nobody.ui.NbKit.button(parent, text, danger, onClick)

    fun hint(parent: LinearLayout, text: String) = io.nekohasekai.sagernet.nobody.ui.NbKit.hint(parent, text)

    fun input(context: Context, hintText: String, value: String = "") =
        io.nekohasekai.sagernet.nobody.ui.NbKit.input(context, hintText, value)

    fun confirm(context: Context, title: String, message: String, positive: String, danger: Boolean = false, onConfirm: () -> Unit) =
        io.nekohasekai.sagernet.nobody.ui.NbKit.confirm(context, title, message, positive, danger, onConfirm)

    fun toggleRow(
        parent: LinearLayout,
        title: String,
        subtitle: String?,
        checked: Boolean,
        onClick: (() -> Unit)?,
        onChange: (Boolean) -> Unit,
    ) = io.nekohasekai.sagernet.nobody.ui.NbKit.toggleRow(parent, title, subtitle, checked, onClick, onChange)

    fun action(parent: LinearLayout, label: String, onClick: () -> Unit) =
        io.nekohasekai.sagernet.nobody.ui.NbKit.action(parent, label, onClick)

    fun solidButton(parent: LinearLayout, label: String, onClick: () -> Unit) =
        io.nekohasekai.sagernet.nobody.ui.NbKit.solidButton(parent, label, onClick)

    fun divider(parent: LinearLayout, inset: Int = 16) =
        io.nekohasekai.sagernet.nobody.ui.NbKit.divider(parent, inset)

    fun attach(parent: LinearLayout, child: View, params: LinearLayout.LayoutParams? = null) =
        io.nekohasekai.sagernet.nobody.ui.NbKit.attach(parent, child, params)

    fun attachAt(parent: LinearLayout, child: View, weight: Float, marginRightDp: Int = 0) =
        io.nekohasekai.sagernet.nobody.ui.NbKit.attachAt(parent, child, weight, marginRightDp)

    fun empty(parent: LinearLayout, title: String, desc: String? = null) =
        io.nekohasekai.sagernet.nobody.ui.NbKit.empty(parent, title, desc)

    fun loading(parent: LinearLayout, text: String? = null) =
        io.nekohasekai.sagernet.nobody.ui.NbKit.loading(parent, text)
}

abstract class BrowserPageActivity : ThemedActivity() {

    protected lateinit var pageRoot: LinearLayout
    protected lateinit var pageBody: LinearLayout
    protected lateinit var pageScroll: ScrollView

    open val pageTitle: String = ""

    open fun onPageCreate() = Unit

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        pageRoot = LinearLayout(this)
        pageRoot.orientation = LinearLayout.VERTICAL
        setContentView(pageRoot)
        if (io.nekohasekai.sagernet.nobody.ui.NbAppearance.aurora()) {
            pageRoot.background = io.nekohasekai.sagernet.nobody.ui.NbAuroraDrawable(this)
        } else {
            pageRoot.setBackgroundColor(if (NbPalette.isNight(this)) 0xFF101114.toInt() else 0xFFF7F8FA.toInt())
            io.nekohasekai.sagernet.nobody.NbGlass.apply(pageRoot)
        }
        if (BrowserStore.screenProtect) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        BrowserEye.attach(this)
        NbInsets.apply(pageRoot, top = true, bottom = true)
        val bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(12), dp(10), dp(12), dp(4))
        val back = TextView(this)
        back.text = "←"
        back.textSize = 22f
        back.setTextColor(NbPalette.textPrimary(this))
        back.setPadding(dp(4), dp(2), dp(14), dp(2))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val title = TextView(this)
        title.text = pageTitle
        title.textSize = 18f
        title.setTextColor(NbPalette.textPrimary(this))
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        onBarExtra(bar)
        pageRoot.addView(bar)
        pageBody = LinearLayout(this)
        pageBody.orientation = LinearLayout.VERTICAL
        pageBody.setPadding(dp(14), 0, dp(14), dp(28))
        val scroll = ScrollView(this)
        pageScroll = scroll
        scroll.addView(pageBody)
        pageRoot.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        try {
            onPageCreate()
        } catch (e: Throwable) {
            showPageFailure(e)
        }
        scroll.post { runCatching { scroll.scrollTo(0, 0) } }
        scroll.post {
            runCatching {
                BrowserSearchIndex.register(pageTitle, this::class.java)
                BrowserSearchIndex.record(pageTitle, rowTexts())
                val focus = intent?.getStringExtra(EXTRA_FOCUS).orEmpty()
                if (focus.isNotBlank()) focusRow(focus)
            }
        }
        if (io.nekohasekai.sagernet.nobody.ui.NbAppearance.motion()) {
            scroll.alpha = 0f
            scroll.translationY = dp(12).toFloat()
            scroll.animate().alpha(1f).translationY(0f).setDuration(220L).start()
        }
    }

    protected open fun onBarExtra(bar: LinearLayout) = Unit

    private fun rowTexts(): List<String> {
        val out = ArrayList<String>()
        collectTexts(pageBody, out)
        return out
    }

    private fun collectTexts(root: View, out: MutableList<String>) {
        if (root is TextView) {
            val text = root.text?.toString().orEmpty().trim()
            if (text.isNotEmpty()) out.add(text)
            val hint = root.hint?.toString().orEmpty().trim()
            if (hint.isNotEmpty()) out.add(hint)
        }
        val desc = root.contentDescription?.toString().orEmpty().trim()
        if (desc.isNotEmpty()) out.add(desc)
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) collectTexts(root.getChildAt(index), out)
        }
    }

    private fun findText(root: View, query: String): TextView? {
        if (root is TextView) {
            val text = root.text?.toString().orEmpty()
            if (text.contains(query, ignoreCase = true)) return root
        }
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                val hit = findText(root.getChildAt(index), query)
                if (hit != null) return hit
            }
        }
        return null
    }

    private fun offsetInBody(view: View): Int {
        var total = 0
        var node: View? = view
        while (node != null && node !== pageBody) {
            total += node.top
            node = node.parent as? View
        }
        return total
    }

    private fun focusRow(query: String) {
        val matched = findText(pageBody, query) ?: return
        var holder: View = matched
        while (true) {
            val parent = holder.parent as? View ?: break
            if (parent === pageBody) break
            holder = parent
        }
        val top = offsetInBody(holder)
        pageScroll.postDelayed({ runCatching { pageScroll.smoothScrollTo(0, (top - dp(72)).coerceAtLeast(0)) } }, 260L)
        val accent = NbPalette.accent(this)
        val glow = android.graphics.drawable.GradientDrawable()
        glow.cornerRadius = dp(14).toFloat()
        glow.setColor((accent and 0x00FFFFFF) or 0x30FFFFFF)
        glow.setStroke(dp(2).coerceAtLeast(2), accent)
        val original = holder.background
        holder.background = glow
        holder.postDelayed({ runCatching { holder.background = original } }, 2200L)
    }

    private fun showPageFailure(e: Throwable) {
        runCatching { android.util.Log.e("NbPage", "onPageCreate failed: " + pageTitle, e) }
        runCatching {
            pageBody.removeAllViews()
            val card = NbB.card(pageBody)
            val title = TextView(this)
            title.text = "页面打开失败"
            title.textSize = 15f
            title.setTextColor(NbPalette.danger(this))
            card.addView(title)
            val reason = TextView(this)
            reason.text = e.javaClass.name + "\n" + (e.message ?: "没有更多信息")
            reason.textSize = 12.5f
            reason.setTextColor(NbPalette.textPrimary(this))
            reason.setPadding(0, dp(8), 0, dp(4))
            reason.setTextIsSelectable(true)
            card.addView(reason)
            val trace = e.stackTrace.take(6).joinToString("\n") { "· " + it.toString() }
            val frame = TextView(this)
            frame.text = trace
            frame.textSize = 11.5f
            frame.setTextColor(NbPalette.textSecondary(this))
            frame.setTextIsSelectable(true)
            card.addView(frame)
            val diag = "页面：" + pageTitle + "\n异常：" + e.javaClass.name + "\n信息：" + (e.message ?: "") + "\n调用栈：\n" + e.stackTrace.take(12).joinToString("\n")
            NbB.button(pageBody, "复制诊断信息") {
                runCatching {
                    val clip = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clip.setPrimaryClip(android.content.ClipData.newPlainText("diagnose", diag))
                    NbUi.toast(this, "已复制，可直接发给我定位")
                }
            }
            NbB.button(pageBody, "重新打开该页面") {
                runCatching { recreate() }
            }
        }
    }

    fun dp(value: Int): Int = NbB.dp(this, value)

    fun scrollToBottom() {
        if (!::pageScroll.isInitialized) return
        val target = pageScroll
        target.post { runCatching { target.fullScroll(ScrollView.FOCUS_DOWN) } }
    }

    fun section(title: String, desc: String? = null) = NbB.section(pageBody, title, desc)

    fun card(): LinearLayout = NbB.card(pageBody)

    fun row(title: String, subtitle: String? = null, value: String? = null, onClick: (() -> Unit)? = null) =
        NbB.row(pageBody, title, subtitle, value, onClick)

    fun switchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
        NbB.switchRow(pageBody, title, subtitle, checked, onChange)

    fun button(text: String, danger: Boolean = false, onClick: () -> Unit) = NbB.button(pageBody, text, danger, onClick)

    fun hint(text: String) = NbB.hint(pageBody, text)

    fun toast(text: String) = NbUi.toast(this, text)

    companion object {
        const val EXTRA_FOCUS = "nb_focus"
    }
}
object BrowserA11y {

    fun textZoom(): Int {
        val scale = BrowserStore.a11yFontScale.coerceIn(70, 200)
        val zoom = BrowserStore.zoomPercent.coerceIn(50, 250)
        return ((scale * zoom) / 100).coerceIn(40, 500)
    }

    fun css(): String {
        val builder = StringBuilder()
        if (BrowserStore.a11yHighContrast) builder.append("html{filter:contrast(1.25) saturate(1.1)!important;}")
        if (BrowserStore.a11yBoldText) builder.append("body,body *{font-weight:600!important;}")
        if (BrowserStore.a11yReduceMotion) builder.append("*{transition:none!important;animation:none!important;scroll-behavior:auto!important;}")
        return builder.toString()
    }

    fun script(): String = "(function(){var s=document.getElementById('nb_a11y');if(!s){s=document.createElement('style');s.id='nb_a11y';(document.head||document.documentElement).appendChild(s);}s.textContent=" +
        org.json.JSONObject.quote(css()) + ";})()"

    fun apply(view: android.webkit.WebView) {
        view.settings.textZoom = textZoom()
        runCatching { view.evaluateJavascript(script(), null) }
    }
}
