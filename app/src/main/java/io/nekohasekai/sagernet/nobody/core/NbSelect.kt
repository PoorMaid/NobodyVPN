package io.nekohasekai.sagernet.nobody.core

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.nobody.NbPalette

object NbSelect {

    class State(private val onChanged: () -> Unit) {

        private val keys = LinkedHashSet<String>()

        var active = false
            private set

        val count: Int
            get() = keys.size

        fun has(key: String): Boolean = keys.contains(key)

        fun toggle(key: String) {
            if (!keys.remove(key)) keys.add(key)
            active = keys.isNotEmpty()
            onChanged()
        }

        fun add(key: String) {
            if (keys.add(key)) {
                active = true
                onChanged()
            }
        }

        fun enter(key: String?) {
            active = true
            if (key != null) keys.add(key)
            onChanged()
        }

        fun selectAll(all: Collection<String>) {
            keys.clear()
            keys.addAll(all)
            active = keys.isNotEmpty()
            onChanged()
        }

        fun invert(all: Collection<String>) {
            val next = LinkedHashSet<String>(all.size)
            for (key in all) if (!keys.contains(key)) next.add(key)
            keys.clear()
            keys.addAll(next)
            active = keys.isNotEmpty()
            onChanged()
        }

        fun restore(list: Collection<String>) {
            keys.clear()
            keys.addAll(list)
            active = keys.isNotEmpty()
            onChanged()
        }

        fun clear() {
            if (keys.isEmpty() && !active) return
            keys.clear()
            active = false
            onChanged()
        }

        fun picked(): List<String> = ArrayList(keys)
    }

    data class Act(val label: String, val danger: Boolean = false, val onClick: () -> Unit)

    fun dp(activity: Activity, value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()

    private fun pill(activity: Activity, text: CharSequence, color: Int, filled: Boolean, size: Int = 13): TextView {
        val view = TextView(activity)
        view.text = text
        view.setTextColor(color)
        view.textSize = size.toFloat()
        view.gravity = Gravity.CENTER
        view.setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 14), dp(activity, 8))
        view.typeface = Typeface.DEFAULT_BOLD
        val shape = GradientDrawable()
        shape.cornerRadius = dp(activity, 16).toFloat()
        if (filled) {
            shape.setColor(color)
            view.setTextColor(NbPalette.onColor(color))
        } else {
            shape.setColor(if (NbPalette.isDark(activity)) 0x1FFFFFFF else 0x14000000)
            shape.setStroke(dp(activity, 1), if (NbPalette.isDark(activity)) 0x33FFFFFF else 0x22000000)
        }
        view.background = shape
        return view
    }

    class Bar(private val activity: Activity) {

        private var host: FrameLayout? = null
        private var slot: LinearLayout? = null
        private var countView: TextView? = null

        fun hide() {
            val view = host ?: return
            (view.parent as? ViewGroup)?.removeView(view)
            host = null
            slot = null
            countView = null
        }

        fun render(
            count: Int,
            total: Int,
            actions: List<Act>,
            onAll: (() -> Unit)? = null,
            onInvert: (() -> Unit)? = null,
            onCancel: () -> Unit,
        ) {
            hide()
            val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
            val root = FrameLayout(activity)
            NbInsets.apply(root, top = false, bottom = true)
            val params = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.gravity = Gravity.BOTTOM
            params.leftMargin = dp(activity, 10)
            params.rightMargin = dp(activity, 10)
            params.bottomMargin = dp(activity, 10)
            val card = LinearLayout(activity)
            card.orientation = LinearLayout.VERTICAL
            card.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            val shape = GradientDrawable()
            shape.cornerRadius = dp(activity, 18).toFloat()
            shape.setColor(if (NbPalette.isDark(activity)) 0xFF1B2028.toInt() else 0xFFFFFFFF.toInt())
            shape.setStroke(dp(activity, 1), if (NbPalette.isDark(activity)) 0x33FFFFFF else 0x22000000)
            card.background = shape
            card.elevation = dp(activity, 8).toFloat()
            val head = LinearLayout(activity)
            head.orientation = LinearLayout.HORIZONTAL
            head.gravity = Gravity.CENTER_VERTICAL
            val label = TextView(activity)
            label.text = "已选 " + count + " 项 · 共 " + total + " 项"
            label.setTextColor(NbPalette.textPrimary(activity))
            label.textSize = 13f
            label.typeface = Typeface.DEFAULT_BOLD
            val lineParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            head.addView(label, lineParams)
            val close = pill(activity, "取消", NbPalette.textSecondary(activity), false)
            close.setOnClickListener { onCancel() }
            head.addView(close)
            card.addView(head)
            val scroll = HorizontalScrollView(activity)
            scroll.isHorizontalScrollBarEnabled = false
            scroll.overScrollMode = View.OVER_SCROLL_NEVER
            val strip = LinearLayout(activity)
            strip.orientation = LinearLayout.HORIZONTAL
            val gap = dp(activity, 8)
            if (onAll != null) {
                val view = pill(activity, "全选", NbPalette.accent(activity), false)
                view.setOnClickListener { onAll() }
                strip.addView(view)
                strip.addView(spacer(activity))
            }
            if (onInvert != null) {
                val view = pill(activity, "反选", NbPalette.accent(activity), false)
                view.setOnClickListener { onInvert() }
                strip.addView(view)
                strip.addView(spacer(activity))
            }
            for (action in actions) {
                val color = if (action.danger) NbPalette.danger(activity) else NbPalette.accent(activity)
                val view = pill(activity, action.label, color, false)
                view.setOnClickListener { action.onClick() }
                strip.addView(view)
                strip.addView(spacer(activity))
            }
            scroll.addView(strip, HorizontalScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val scrollParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            scrollParams.topMargin = dp(activity, 8)
            card.addView(scroll, scrollParams)
            root.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            content.addView(root, params)
            host = root
            slot = strip
            countView = label
            strip.setPadding(0, 0, gap, 0)
        }

        fun update(count: Int, total: Int) {
            countView?.text = "已选 " + count + " 项 · 共 " + total + " 项"
        }

        private fun spacer(context: Activity): View {
            val view = View(context)
            view.layoutParams = LinearLayout.LayoutParams(dp(context, 8), 1)
            return view
        }
    }
}
