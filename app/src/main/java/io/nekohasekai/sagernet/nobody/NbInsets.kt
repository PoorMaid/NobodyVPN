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
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(
                top = if (top) baseTop + bars.top else baseTop,
                bottom = if (bottom) baseBottom + bars.bottom else baseBottom,
            )
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }
}
