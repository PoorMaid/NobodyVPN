package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import java.io.File

object NbCrashReport {

    private const val PREF = "nobody_crash_report"
    private const val KEY_SHOWN_AT = "shown_at"

    private fun file(context: Context): File = File(context.filesDir, "crash_last.txt")

    fun last(context: Context): String? {
        val target = file(context)
        if (!target.exists()) return null
        val text = runCatching { target.readText() }.getOrNull().orEmpty()
        return text.ifBlank { null }
    }

    fun pending(context: Context): String? {
        val report = last(context) ?: return null
        val shown = prefs(context).getLong(KEY_SHOWN_AT, 0L)
        if (shown > 0L && System.currentTimeMillis() - shown < 6L * 60L * 60L * 1000L) return null
        return report
    }

    fun markShown(context: Context) {
        prefs(context).edit().putLong(KEY_SHOWN_AT, System.currentTimeMillis()).apply()
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
        prefs(context).edit().remove(KEY_SHOWN_AT).apply()
    }

    fun lines(context: Context, limit: Int = 40): List<String> {
        val report = last(context) ?: return listOf("没有崩溃记录")
        return report.split("\n").take(limit)
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
}