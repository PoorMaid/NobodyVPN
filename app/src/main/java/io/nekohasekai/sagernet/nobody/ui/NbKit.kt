package io.nekohasekai.sagernet.nobody.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import io.nekohasekai.sagernet.R
import android.graphics.drawable.GradientDrawable
import io.nekohasekai.sagernet.nobody.NbGlass
import io.nekohasekai.sagernet.nobody.NbPalette

object NbKit {


    fun dp(context: Context, value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    fun attach(parent: LinearLayout, child: View, params: LinearLayout.LayoutParams? = null) {
        val holder = child.parent
        if (holder is ViewGroup) holder.removeView(child)
        if (params == null) parent.addView(child) else parent.addView(child, params)
    }

    fun attachAt(parent: LinearLayout, child: View, weight: Float, marginRightDp: Int = 0) {
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
        params.rightMargin = dp(parent.context, marginRightDp)
        attach(parent, child, params)
    }

    fun cardBackground(context: Context, radiusDp: Int = NbAppearance.cardRadius()): GradientDrawable {
        val base = NbGlass.fill(context)
        val alpha = NbAppearance.glassAlpha() * 255 / 100
        val color = (base and 0x00FFFFFF) or (alpha shl 24)
        val drawable = GradientDrawable()
        drawable.cornerRadius = dp(context, radiusDp).toFloat()
        drawable.setColor(color)
        drawable.setStroke(dp(context, 1), NbGlass.stroke(context))
        return drawable
    }

    fun tintedBackground(context: Context, color: Int, radiusDp: Int = NbAppearance.cardRadius()): GradientDrawable {
        val drawable = GradientDrawable()
        drawable.cornerRadius = dp(context, radiusDp).toFloat()
        drawable.setColor(color)
        return drawable
    }

    fun applyCard(view: View, radiusDp: Int = NbAppearance.cardRadius()) {
        view.background = cardBackground(view.context, radiusDp)
    }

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
        card.background = cardBackground(parent.context)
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
        row.background = cardBackground(context, (NbAppearance.cardRadius() - 4).coerceAtLeast(6))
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
        row.background = cardBackground(context, (NbAppearance.cardRadius() - 4).coerceAtLeast(6))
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
        row.background = cardBackground(context, (NbAppearance.cardRadius() - 4).coerceAtLeast(6))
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

    fun divider(parent: LinearLayout, inset: Int = 16) {
        val context = parent.context
        val line = View(context)
        val color = if (NbPalette.isLight(context)) 0x14000000 else 0x1AFFFFFF
        line.setBackgroundColor(color)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 1))
        params.leftMargin = dp(context, inset)
        params.rightMargin = dp(context, inset)
        params.bottomMargin = dp(context, 8)
        parent.addView(line, params)
    }

    fun empty(parent: LinearLayout, title: String, desc: String? = null): LinearLayout {
        val context = parent.context
        val box = LinearLayout(context)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.setPadding(dp(context, 20), dp(context, 36), dp(context, 20), dp(context, 36))
        val titleView = TextView(context)
        titleView.text = title
        titleView.textSize = 14f
        titleView.gravity = Gravity.CENTER
        titleView.setTextColor(NbPalette.textPrimary(context))
        box.addView(titleView)
        if (!desc.isNullOrBlank()) {
            val sub = TextView(context)
            sub.text = desc
            sub.textSize = 11.5f
            sub.gravity = Gravity.CENTER
            sub.setTextColor(NbPalette.textSecondary(context))
            sub.setPadding(0, dp(context, 6), 0, 0)
            box.addView(sub)
        }
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(context, 10)
        parent.addView(box, params)
        return box
    }

    fun loading(parent: LinearLayout, text: String? = null): LinearLayout {
        val context = parent.context
        val box = LinearLayout(context)
        box.gravity = Gravity.CENTER_VERTICAL
        box.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14))
        val bar = android.widget.ProgressBar(context)
        bar.isIndeterminate = true
        box.addView(bar, LinearLayout.LayoutParams(dp(context, 18), dp(context, 18)))
        val label = TextView(context)
        label.text = text ?: "处理中…"
        label.textSize = 12.5f
        label.setTextColor(NbPalette.textSecondary(context))
        label.setPadding(dp(context, 12), 0, 0, 0)
        box.addView(label)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(context, 8)
        parent.addView(box, params)
        return box
    }

}
