package io.nekohasekai.sagernet.nobody

import android.app.Activity
import android.content.Context
import android.util.TypedValue
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.utils.Theme

object NbPalette {

    private fun styleOf(preset: Int): Int = when (preset) {
        Theme.CYAN -> R.style.ThemeOverlay_Nobody_Palette_Cyan
        Theme.INDIGO -> R.style.ThemeOverlay_Nobody_Palette_Indigo
        Theme.BLUE -> R.style.ThemeOverlay_Nobody_Palette_Blue
        Theme.GREEN -> R.style.ThemeOverlay_Nobody_Palette_Green
        Theme.AMBER -> R.style.ThemeOverlay_Nobody_Palette_Amber
        Theme.BLUE_GREY -> R.style.ThemeOverlay_Nobody_Palette_Graphite
        Theme.DEEP_PURPLE -> R.style.ThemeOverlay_Nobody_Palette_Purple
        Theme.BLACK -> R.style.ThemeOverlay_Nobody_Palette_Black
        Theme.GREY -> R.style.ThemeOverlay_Nobody_Palette_Graphite
        else -> R.style.ThemeOverlay_Nobody_Palette_Teal
    }

    fun apply(activity: Activity) {
        activity.theme.applyStyle(styleOf(DataStore.appTheme), true)
        runCatching { applySystemBars(activity) }
        runCatching { NbBar.polish(activity) }
    }

    fun isDark(context: Context): Boolean {
        return when (runCatching { DataStore.nightTheme }.getOrDefault(0)) {
            1 -> true
            2 -> false
            else -> (unwrapActivity(context).resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
    }

    fun unwrapActivity(context: Context): Context {
        var current: Context = context
        while (current is android.content.ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return context
    }

    fun isLight(context: Context): Boolean = !isDark(context)

    fun applySystemBars(activity: Activity) {
        val light = isLight(activity)
        val background = pageBackground(activity)
        activity.window.statusBarColor = background
        activity.window.navigationBarColor = background
        val controller = androidx.core.view.WindowInsetsControllerCompat(
            activity.window,
            activity.window.decorView,
        )
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }

    fun darkBase(context: Context): Int = 0xFF0E1116.toInt()

    fun lightBase(context: Context): Int = 0xFFFFFFFF.toInt()

    fun pageBackground(context: Context): Int =
        if (isLight(context)) lightBase(context) else darkBase(context)

    fun textOn(context: Context): Int =
        if (isLight(context)) 0xFF12151A.toInt() else 0xFFEDF1F5.toInt()

    fun subOn(context: Context): Int =
        if (isLight(context)) 0xFF5A6472.toInt() else 0xFFA7B0BB.toInt()

    fun onAccent(context: Context): Int = onColor(accent(context))

    fun onColor(color: Int): Int {
        val lum = NbGlass.luminance(color)
        return if (lum > 0.46f) 0xFF10141A.toInt() else 0xFFFFFFFF.toInt()
    }

    fun accent(context: Context): Int = NbGlass.colorOf(context, R.attr.nobodyAccent, 0xFF00796B.toInt())

    fun accentSoft(context: Context): Int = NbGlass.colorOf(context, R.attr.nobodyAccentSoft, 0xFF00897B.toInt())

    fun textPrimary(context: Context): Int =
        if (isLight(context)) 0xFF12151A.toInt() else 0xFFECF1F7.toInt()

    fun textSecondary(context: Context): Int =
        if (isLight(context)) 0xFF5A6472.toInt() else 0xFFA7B0BB.toInt()

    private fun isTransparentOrBlank(color: Int): Boolean = (color ushr 24) < 0x30

    fun danger(context: Context): Int =
        if (isLight(context)) 0xFFC62828.toInt() else 0xFFFF8A80.toInt()

    fun ok(context: Context): Int =
        if (isLight(context)) 0xFF2E7D32.toInt() else 0xFF81C784.toInt()

    fun warn(context: Context): Int =
        if (isLight(context)) 0xFFB26A00.toInt() else 0xFFFFCC80.toInt()

    fun info(context: Context): Int =
        if (isLight(context)) 0xFF1565C0.toInt() else 0xFF90CAF9.toInt()

    fun status(context: Context, state: Int): Int = when (state) {
        1 -> ok(context)
        2 -> danger(context)
        3 -> info(context)
        else -> textSecondary(context)
    }

    fun isNight(context: Context): Boolean = isDark(context)

    private fun resolveColor(context: Context, value: TypedValue): Int {
        if (value.resourceId != 0) {
            return try {
                androidx.core.content.ContextCompat.getColor(context, value.resourceId)
            } catch (e: Throwable) {
                value.data
            }
        }
        return value.data
    }
}