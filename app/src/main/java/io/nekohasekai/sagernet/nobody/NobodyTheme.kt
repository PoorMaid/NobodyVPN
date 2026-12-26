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

    data class Preset(val id: Int, val labelRes: Int, val color: Int)

    private val presets = listOf(
        Preset(Theme.TEAL, R.string.nobody_theme_teal, 0xFF009688.toInt()),
        Preset(Theme.CYAN, R.string.nobody_theme_cyan, 0xFF00ACC1.toInt()),
        Preset(Theme.INDIGO, R.string.nobody_theme_indigo, 0xFF3F51B5.toInt()),
        Preset(Theme.BLUE, R.string.nobody_theme_blue, 0xFF1E88E5.toInt()),
        Preset(Theme.GREEN, R.string.nobody_theme_green, 0xFF43A047.toInt()),
        Preset(Theme.AMBER, R.string.nobody_theme_amber, 0xFFFFB300.toInt()),
        Preset(Theme.BLUE_GREY, R.string.nobody_theme_graphite, 0xFF546E7A.toInt()),
        Preset(Theme.DEEP_PURPLE, R.string.nobody_theme_purple, 0xFF5E35B1.toInt()),
    )

    fun accentColor(context: Context): Int {
        val preset = presets.firstOrNull { it.id == DataStore.appTheme }
        return preset?.color ?: presets.first().color
    }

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
        val current = presets.indexOfFirst { it.id == DataStore.appTheme }
        val density = activity.resources.displayMetrics.density
        val rows = presets.mapIndexed { index, preset ->
            val row = android.widget.LinearLayout(activity).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding((density * 20).toInt(), (density * 12).toInt(), (density * 20).toInt(), (density * 12).toInt())
                isClickable = true
                setBackgroundResource(android.R.drawable.list_selector_background)
            }
            val dot = android.view.View(activity).apply {
                setBackgroundColor(preset.color)
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    (density * 22).toInt(),
                    (density * 22).toInt(),
                )
            }
            val label = android.widget.TextView(activity).apply {
                text = activity.getString(preset.labelRes)
                textSize = 16f
                setPadding((density * 14).toInt(), 0, 0, 0)
            }
            val check = android.widget.TextView(activity).apply {
                text = if (index == current) "✓" else ""
                textSize = 16f
                gravity = android.view.Gravity.END
                layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            row.addView(dot)
            row.addView(label)
            row.addView(check)
            row
        }
        val appearanceRow = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding((density * 20).toInt(), (density * 14).toInt(), (density * 20).toInt(), (density * 14).toInt())
            setBackgroundResource(android.R.drawable.list_selector_background)
            addView(android.widget.TextView(activity).apply {
                text = activity.getString(R.string.nobody_appearance)
                textSize = 16f
            })
            addView(android.widget.TextView(activity).apply {
                text = activity.getString(appearanceLabelRes(DataStore.nightTheme))
                textSize = 13f
                gravity = android.view.Gravity.END
                layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        val appearanceHint = android.widget.TextView(activity).apply {
            text = "外观决定黑白底色，主题色只用于按钮和强调元素"
            textSize = 12f
            setTextColor(NbPalette.textSecondary(activity))
            setPadding((density * 20).toInt(), (density * 12).toInt(), (density * 20).toInt(), (density * 4).toInt())
        }
        val container = android.widget.ScrollView(activity).apply {
            addView(android.widget.LinearLayout(activity).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                addView(appearanceHint)
                addView(appearanceRow)
                addView(android.view.View(activity).apply {
                    layoutParams = android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                        (density * 1).toInt(),
                    )
                    setBackgroundColor(0x1F000000)
                })
                for (row in rows) addView(row)
            })
        }
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.nobody_theme_title)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        rows.forEachIndexed { index, row ->
            row.setOnClickListener {
                dialog.dismiss()
                apply(activity, presets[index])
            }
        }
        appearanceRow.setOnClickListener {
            dialog.dismiss()
            showAppearance(activity)
        }
        dialog.show()
    }

    private fun appearanceLabelRes(mode: Int): Int = when (mode) {
        1 -> R.string.nobody_appearance_dark
        2 -> R.string.nobody_appearance_light
        else -> R.string.nobody_appearance_follow
    }

    private fun showAppearance(activity: Activity) {
        val labels = arrayOf(
            activity.getString(R.string.nobody_appearance_follow),
            activity.getString(R.string.nobody_appearance_dark),
            activity.getString(R.string.nobody_appearance_light),
        )
        val current = when (DataStore.nightTheme) {
            1 -> 1
            2 -> 2
            else -> 0
        }
        NbUi.show(
            activity,
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.nobody_appearance)
                .setSingleChoiceItems(labels, current) { d, which ->
                    d.dismiss()
                    val mode = when (which) {
                        1 -> 1
                        2 -> 2
                        else -> 0
                    }
                    DataStore.nightTheme = mode
                    Theme.applyNightTheme(mode)
                    NbUi.post {
                        if (NbUi.alive(activity)) activity.recreate()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private fun apply(activity: Activity, preset: Preset) {
        if (DataStore.appTheme == preset.id) return
        DataStore.appTheme = preset.id
        NbUi.toast(
            activity,
            activity.getString(R.string.nobody_theme_applied, activity.getString(preset.labelRes)),
        )
        activity.recreate()
    }

    fun currentLabel(context: Context): String {
        val preset = presets.firstOrNull { it.id == DataStore.appTheme }
        return if (preset != null) context.getString(preset.labelRes) else ""
    }
}
