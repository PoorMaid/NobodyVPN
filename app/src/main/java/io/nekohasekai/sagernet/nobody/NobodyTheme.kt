package io.nekohasekai.sagernet.nobody

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.utils.Theme

object NobodyTheme {

    private const val PREF = "nobody_theme_v1"
    private const val KEY_MIGRATED = "migrated_v2"

    data class Preset(val id: Int, val labelRes: Int)

    private val presets = listOf(
        Preset(Theme.TEAL, R.string.nobody_theme_teal),
        Preset(Theme.CYAN, R.string.nobody_theme_cyan),
        Preset(Theme.INDIGO, R.string.nobody_theme_indigo),
        Preset(Theme.BLUE, R.string.nobody_theme_blue),
        Preset(Theme.GREEN, R.string.nobody_theme_green),
        Preset(Theme.AMBER, R.string.nobody_theme_amber),
        Preset(Theme.BLUE_GREY, R.string.nobody_theme_graphite),
        Preset(Theme.DEEP_PURPLE, R.string.nobody_theme_purple),
    )

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun migrateIfNeeded(context: Context): Boolean {
        val p = prefs(context)
        if (p.getBoolean(KEY_MIGRATED, false)) return false
        p.edit().putBoolean(KEY_MIGRATED, true).apply()
        val current = DataStore.appTheme
        val isPink = current == Theme.PINK || current == Theme.PINK_SSR || current == 0
        if (isPink) {
            DataStore.appTheme = Theme.TEAL
            return true
        }
        return false
    }

    fun showPicker(activity: Activity) {
        val labels = presets.map { activity.getString(it.labelRes) }.toTypedArray()
        val current = presets.indexOfFirst { it.id == DataStore.appTheme }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.nobody_theme_title)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                dialog.dismiss()
                apply(activity, presets[which])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun apply(activity: Activity, preset: Preset) {
        if (DataStore.appTheme == preset.id) return
        DataStore.appTheme = preset.id
        android.widget.Toast.makeText(
            activity,
            activity.getString(R.string.nobody_theme_applied, activity.getString(preset.labelRes)),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
        activity.recreate()
    }

    fun currentLabel(context: Context): String {
        val preset = presets.firstOrNull { it.id == DataStore.appTheme }
        return if (preset != null) context.getString(preset.labelRes) else ""
    }
}
