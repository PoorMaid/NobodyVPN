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
        else -> R.style.ThemeOverlay_Nobody_Palette_Teal
    }

    fun apply(activity: Activity) {
        activity.theme.applyStyle(styleOf(DataStore.appTheme), true)
        if (DataStore.nightTheme == 2) {
            activity.theme.applyStyle(R.style.ThemeOverlay_Nobody_Day, true)
        }
    }

    fun accent(context: Context): Int {
        val value = TypedValue()
        return if (context.theme.resolveAttribute(R.attr.nobodyAccent, value, true)) value.data else 0xFF00796B.toInt()
    }

    fun accentSoft(context: Context): Int {
        val value = TypedValue()
        return if (context.theme.resolveAttribute(R.attr.nobodyAccentSoft, value, true)) value.data else 0xFF00897B.toInt()
    }

    fun textPrimary(context: Context): Int {
        val value = TypedValue()
        return if (context.theme.resolveAttribute(android.R.attr.textColorPrimary, value, true)) {
            resolveColor(context, value)
        } else {
            0xFFEDEDED.toInt()
        }
    }

    fun textSecondary(context: Context): Int {
        val value = TypedValue()
        return if (context.theme.resolveAttribute(android.R.attr.textColorSecondary, value, true)) {
            resolveColor(context, value)
        } else {
            0xFF9E9E9E.toInt()
        }
    }

    fun danger(context: Context): Int =
        if (isNight(context)) 0xFFFF8A80.toInt() else 0xFFD32F2F.toInt()

    fun isNight(context: Context): Boolean =
        (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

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