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
    }

    fun accent(context: Context): Int {
        val value = TypedValue()
        return if (context.theme.resolveAttribute(R.attr.nobodyAccent, value, true)) value.data else 0xFF00796B.toInt()
    }

    fun accentSoft(context: Context): Int {
        val value = TypedValue()
        return if (context.theme.resolveAttribute(R.attr.nobodyAccentSoft, value, true)) value.data else 0xFF00897B.toInt()
    }
}