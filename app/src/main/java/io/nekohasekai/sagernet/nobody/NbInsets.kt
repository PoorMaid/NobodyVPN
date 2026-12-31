package io.nekohasekai.sagernet.nobody

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

object NbInsets {

    fun applyBottom(root: View) = apply(root, top = false, bottom = true)

    fun applyCutoutSides(view: View) {
        val baseLeft = view.paddingLeft
        val baseRight = view.paddingRight
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val cut = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.updatePadding(
                left = baseLeft + cut.left,
                right = baseRight + cut.right,
            )
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }

    fun apply(root: View, top: Boolean = true, bottom: Boolean = true) {
        val baseTop = root.paddingTop
        val baseBottom = root.paddingBottom
        val baseLeft = root.paddingLeft
        val baseRight = root.paddingRight
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val cut = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val safeTop = maxOf(bars.top, cut.top)
            val safeLeft = maxOf(bars.left, cut.left)
            val safeRight = maxOf(bars.right, cut.right)
            view.updatePadding(
                left = baseLeft + safeLeft,
                right = baseRight + safeRight,
                top = if (top) baseTop + safeTop else baseTop,
                bottom = if (bottom) baseBottom + bars.bottom else baseBottom,
            )
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }
}
