package io.nekohasekai.sagernet.nobody.ui

import android.content.Context
import io.nekohasekai.sagernet.nobody.browser.BrowserStore

object NbAppearance {

    fun glassAlpha(): Int = BrowserStore.glassAlpha.coerceIn(0, 100)

    fun glassBlur(): Int = BrowserStore.glassBlur.coerceIn(0, 25)

    fun cardRadius(): Int = BrowserStore.cardRadius.coerceIn(6, 30)

    fun aurora(): Boolean = BrowserStore.auroraBg

    fun motion(): Boolean = BrowserStore.motionFx

    fun fill(context: Context, base: Int): Int {
        val alpha = (glassAlpha() * 255 / 100)
        val rgb = base and 0x00FFFFFF
        return rgb or (alpha shl 24)
    }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun supportsBlur(): Boolean = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
}