package io.nekohasekai.sagernet.nobody.browser

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi

object NbFocus {

    const val EXTRA = "nb_focus"

    private val delays = longArrayOf(60L, 200L, 460L, 820L, 1300L)

    private var lastView: View? = null

    fun word(intent: Intent?): String = intent?.getStringExtra(EXTRA).orEmpty().trim()

    fun apply(
        activity: Activity,
        container: ViewGroup?,
        scroll: ScrollView?,
        word: String,
        notify: Boolean = true,
    ) {
        val target = word.trim()
        if (target.isEmpty() || container == null || scroll == null) return
        for (delay in delays) {
            scroll.postDelayed({ runCatching { locate(activity, container, scroll, target, notify) } }, delay)
        }
    }

    private fun locate(
        activity: Activity,
        container: ViewGroup,
        scroll: ScrollView,
        word: String,
        notify: Boolean,
    ) {
        val hit = best(container, word) ?: return
        var holder: View = hit
        while (true) {
            val parent = holder.parent as? View ?: break
            if (parent === container) break
            if (parent.parent === container) break
            holder = parent
        }
        val top = offset(container, holder)
        val gap = dp(activity, 96)
        val y = (top - gap).coerceAtLeast(0)
        runCatching { scroll.smoothScrollTo(0, y) }
        val label = (hit as? TextView)?.text?.toString().orEmpty().ifBlank { holder.tag?.toString().orEmpty() }
        decorate(activity, holder)
        if (notify && label.isNotBlank()) NbUi.toast(activity, "已定位到这一项：" + trim(label))
    }

    private fun best(root: ViewGroup, word: String): View? {
        val query = norm(word)
        if (query.isEmpty()) return null
        val direct = ArrayList<View>()
        for (index in 0 until root.childCount) {
            val child = root.getChildAt(index)
            if (matchesTag(child, query)) direct.add(child)
        }
        if (direct.isNotEmpty()) return direct.first()
        val found = ArrayList<View>()
        gather(root, query, found)
        return found.minByOrNull { lengthOf(it) }
    }

    private fun gather(root: ViewGroup, query: String, out: MutableList<View>) {
        for (index in 0 until root.childCount) {
            val child = root.getChildAt(index)
            if (child is TextView) {
                val text = child.text?.toString().orEmpty()
                if (text.length in 1..80 && (norm(text).contains(query) || text.contains(query, ignoreCase = true))) {
                    out.add(child)
                    continue
                }
            }
            if (matchesTag(child, query)) {
                out.add(child)
                continue
            }
            if (child is ViewGroup) gather(child, query, out)
        }
    }

    private fun matchesTag(view: View, query: String): Boolean {
        val tag = view.tag
        if (tag is String && norm(tag).contains(query)) return true
        val desc = view.contentDescription?.toString().orEmpty()
        return desc.isNotEmpty() && norm(desc).contains(query)
    }

    private fun lengthOf(view: View): Int = when (view) {
        is TextView -> view.text?.length ?: 999
        else -> 999
    }

    private fun offset(container: ViewGroup, view: View): Int {
        var total = 0
        var node: View? = view
        while (node != null && node !== container) {
            total += node.top
            node = node.parent as? View
        }
        return total
    }

    private fun decorate(activity: Activity, view: View) {
        if (lastView === view) return
        lastView = view
        val accent = NbPalette.accent(activity)
        val original = view.background
        val shape = GradientDrawable()
        shape.cornerRadius = dp(activity, 14).toFloat()
        shape.setColor((accent and 0x00FFFFFF) or 0x38FFFFFF)
        shape.setStroke(dp(activity, 3).coerceAtLeast(3), accent)
        view.background = shape
        view.animate().cancel()
        view.alpha = 1f
        repeat(3) { round ->
            view.postDelayed({
                runCatching {
                    view.animate().alpha(0.72f).setDuration(180L).withEndAction {
                        runCatching { view.animate().alpha(1f).setDuration(180L).start() }
                    }.start()
                }
            }, 260L * round)
        }
        view.postDelayed({
            runCatching {
                view.background = original
                view.alpha = 1f
                if (lastView === view) lastView = null
            }
        }, 4600L)
    }

    private fun trim(text: String): String = if (text.length <= 20) text else text.substring(0, 19) + "…"

    private fun norm(text: String): String = text.lowercase().replace(Regex("[\\s·:：,，。.、/|_\\-（）()\\[\\]【】]"), "")

    private fun dp(activity: Activity, value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
