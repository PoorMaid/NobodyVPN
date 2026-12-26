package io.nekohasekai.sagernet.nobody.browser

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

object BrowserLimits {

    const val HISTORY = 500
    const val DOWNLOADS = 300
    const val SNIFF = 400
    const val CONSOLE = 300
    const val IMPORT_ENTRY = 32L * 1024 * 1024
    const val IMPORT_TOTAL = 128L * 1024 * 1024
    const val SYNC_PAYLOAD = 64L * 1024 * 1024
    const val PASSWORD_ITEMS = 2000
    const val SITE_HOSTS = 800
}

object NbB {

    fun dp(context: Context, value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    fun section(parent: LinearLayout, title: String, desc: String? = null): TextView {
        val label = TextView(parent.context)
        label.text = title
        label.textSize = 12f
        label.setTextColor(NbPalette.textSecondary(parent.context))
        label.setPadding(dp(parent.context, 6), dp(parent.context, 14), dp(parent.context, 6), dp(parent.context, 6))
        parent.addView(label)
        if (!desc.isNullOrBlank()) {
            val sub = TextView(parent.context)
            sub.text = desc
            sub.textSize = 11f
            sub.setTextColor(NbPalette.textSecondary(parent.context))
            sub.setPadding(dp(parent.context, 6), 0, dp(parent.context, 6), dp(parent.context, 6))
            parent.addView(sub)
        }
        return label
    }

    fun card(parent: LinearLayout): LinearLayout {
        val card = LinearLayout(parent.context)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(parent.context, 16), dp(parent.context, 14), dp(parent.context, 16), dp(parent.context, 14))
        card.setBackgroundResource(R.drawable.bg_nobody_glass)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(parent.context, 10)
        parent.addView(card, params)
        return card
    }

    fun row(parent: LinearLayout, title: String, subtitle: String? = null, value: String? = null, onClick: (() -> Unit)? = null): LinearLayout {
        val context = parent.context
        val row = LinearLayout(context)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(context, 16), dp(context, 13), dp(context, 16), dp(context, 13))
        row.setBackgroundResource(R.drawable.bg_nobody_glass)
        val texts = LinearLayout(context)
        texts.orientation = LinearLayout.VERTICAL
        val titleView = TextView(context)
        titleView.text = title
        titleView.textSize = 14.5f
        titleView.setTextColor(NbPalette.textPrimary(context))
        texts.addView(titleView)
        if (!subtitle.isNullOrBlank()) {
            val sub = TextView(context)
            sub.text = subtitle
            sub.textSize = 11.5f
            sub.setTextColor(NbPalette.textSecondary(context))
            sub.setPadding(0, dp(context, 3), 0, 0)
            texts.addView(sub)
        }
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (!value.isNullOrBlank()) {
            val valueView = TextView(context)
            valueView.text = value
            valueView.textSize = 12.5f
            valueView.setTextColor(NbPalette.textSecondary(context))
            row.addView(valueView)
        }
        if (onClick != null) {
            row.setOnClickListener { onClick() }
        }
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(context, 8)
        parent.addView(row, params)
        return row
    }

    fun switchRow(parent: LinearLayout, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit): SwitchMaterial {
        val context = parent.context
        val row = LinearLayout(context)
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(context, 16), dp(context, 11), dp(context, 12), dp(context, 11))
        row.setBackgroundResource(R.drawable.bg_nobody_glass)
        val texts = LinearLayout(context)
        texts.orientation = LinearLayout.VERTICAL
        val titleView = TextView(context)
        titleView.text = title
        titleView.textSize = 14.5f
        titleView.setTextColor(NbPalette.textPrimary(context))
        texts.addView(titleView)
        if (!subtitle.isNullOrBlank()) {
            val sub = TextView(context)
            sub.text = subtitle
            sub.textSize = 11.5f
            sub.setTextColor(NbPalette.textSecondary(context))
            sub.setPadding(0, dp(context, 3), 0, 0)
            texts.addView(sub)
        }
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val toggle = SwitchMaterial(context)
        toggle.isChecked = checked
        toggle.setOnCheckedChangeListener { _, value -> onChange(value) }
        row.addView(toggle)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(context, 8)
        parent.addView(row, params)
        return toggle
    }

    fun button(parent: LinearLayout, text: String, danger: Boolean = false, onClick: () -> Unit): TextView {
        val context = parent.context
        val button = TextView(context)
        button.text = text
        button.gravity = Gravity.CENTER
        button.textSize = 14f
        button.setPadding(dp(context, 12), dp(context, 14), dp(context, 12), dp(context, 14))
        button.setTextColor(if (danger) NbPalette.danger(context) else NbPalette.textPrimary(context))
        button.setBackgroundResource(R.drawable.bg_nobody_row)
        button.setOnClickListener { onClick() }
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(context, 8)
        parent.addView(button, params)
        return button
    }

    fun hint(parent: LinearLayout, text: String) {
        val context = parent.context
        val label = TextView(context)
        label.text = text
        label.textSize = 11.5f
        label.setTextColor(NbPalette.textSecondary(context))
        label.setPadding(dp(context, 6), dp(context, 6), dp(context, 6), dp(context, 12))
        parent.addView(label)
    }

    fun input(context: Context, hintText: String, value: String = ""): EditText = EditText(context).apply {
        hint = hintText
        setText(value)
        setSingleLine(false)
    }

    fun confirm(context: Context, title: String, message: String, positive: String, danger: Boolean = false, onConfirm: () -> Unit) {
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(positive) { _, _ -> onConfirm() }
        builder.show()
    }

    fun toggleRow(
        parent: LinearLayout,
        title: String,
        subtitle: String?,
        checked: Boolean,
        onClick: (() -> Unit)?,
        onChange: (Boolean) -> Unit,
    ): SwitchMaterial {
        val context = parent.context
        val row = LinearLayout(context)
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(context, 16), dp(context, 11), dp(context, 12), dp(context, 11))
        row.setBackgroundResource(R.drawable.bg_nobody_glass)
        val texts = LinearLayout(context)
        texts.orientation = LinearLayout.VERTICAL
        val titleView = TextView(context)
        titleView.text = title
        titleView.textSize = 14.5f
        titleView.setTextColor(NbPalette.textPrimary(context))
        texts.addView(titleView)
        val subView = TextView(context)
        subView.text = subtitle.orEmpty()
        subView.textSize = 11.5f
        subView.setTextColor(NbPalette.textSecondary(context))
        subView.setPadding(0, dp(context, 3), 0, 0)
        texts.addView(subView)
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val toggle = SwitchMaterial(context)
        toggle.isChecked = checked
        toggle.setOnCheckedChangeListener { _, value -> onChange(value) }
        row.addView(toggle)
        if (onClick != null) texts.setOnClickListener { onClick() }
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(context, 8)
        parent.addView(row, params)
        return toggle
    }

    fun action(parent: LinearLayout, label: String, onClick: () -> Unit): TextView {
        val context = parent.context
        val view = TextView(context)
        view.text = label
        view.textSize = 13f
        view.gravity = Gravity.CENTER
        view.setTextColor(NbPalette.accent(context))
        view.setPadding(dp(context, 10), dp(context, 9), dp(context, 10), dp(context, 9))
        view.setOnClickListener { onClick() }
        return view
    }

    fun solidButton(parent: LinearLayout, label: String, onClick: () -> Unit): TextView {
        val context = parent.context
        val view = TextView(context)
        view.text = label
        view.textSize = 13.5f
        view.gravity = Gravity.CENTER
        view.setTextColor(NbPalette.onAccent(context))
        view.setPadding(dp(context, 14), dp(context, 11), dp(context, 14), dp(context, 11))
        val drawable = android.graphics.drawable.GradientDrawable()
        drawable.cornerRadius = dp(context, 10).toFloat()
        drawable.setColor(NbPalette.accent(context))
        view.background = drawable
        view.setOnClickListener { onClick() }
        return view
    }
}

abstract class BrowserPageActivity : ThemedActivity() {

    protected lateinit var pageRoot: LinearLayout
    protected lateinit var pageBody: LinearLayout

    open val pageTitle: String = ""

    open fun onPageCreate() = Unit

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        pageRoot = LinearLayout(this)
        pageRoot.orientation = LinearLayout.VERTICAL
        pageRoot.setBackgroundColor(if (NbPalette.isNight(this)) 0xFF101114.toInt() else 0xFFF7F8FA.toInt())
        setContentView(pageRoot)
        io.nekohasekai.sagernet.nobody.NbGlass.apply(pageRoot)
        if (BrowserStore.screenProtect) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        BrowserEye.attach(this)
        NbInsets.applyBottom(pageRoot)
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
        scroll.addView(pageBody)
        pageRoot.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        onPageCreate()
    }

    protected open fun onBarExtra(bar: LinearLayout) = Unit

    fun dp(value: Int): Int = NbB.dp(this, value)

    fun section(title: String, desc: String? = null) = NbB.section(pageBody, title, desc)

    fun card(): LinearLayout = NbB.card(pageBody)

    fun row(title: String, subtitle: String? = null, value: String? = null, onClick: (() -> Unit)? = null) =
        NbB.row(pageBody, title, subtitle, value, onClick)

    fun switchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
        NbB.switchRow(pageBody, title, subtitle, checked, onChange)

    fun button(text: String, danger: Boolean = false, onClick: () -> Unit) = NbB.button(pageBody, text, danger, onClick)

    fun hint(text: String) = NbB.hint(pageBody, text)

    fun toast(text: String) = NbUi.toast(this, text)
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
