package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.content.SharedPreferences
import io.nekohasekai.sagernet.ktx.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object NbUsage {

    private const val PREF = "nobody_usage_v1"
    private const val KEY_DAY = "day"
    private const val KEY_UP = "up"
    private const val KEY_DOWN = "down"
    private const val KEY_TOTAL_UP = "total_up"
    private const val KEY_TOTAL_DOWN = "total_down"
    private const val KEY_SECONDS = "seconds"

    data class Snapshot(
        val day: Long,
        val up: Long,
        val down: Long,
        val totalUp: Long,
        val totalDown: Long,
        val seconds: Long,
    ) {
        val todayBytes: Long get() = up + down
    }

    private val prefs: SharedPreferences by lazy {
        app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }

    private var cursorAt = 0L
    private var cursorTx = 0L
    private var cursorRx = 0L

    private fun today(): Long = System.currentTimeMillis() / 86_400_000L

    private fun rollover(editor: SharedPreferences.Editor): SharedPreferences.Editor {
        if (prefs.getLong(KEY_DAY, today()) == today()) return editor
        return editor
            .putLong(KEY_DAY, today())
            .putLong(KEY_UP, 0L)
            .putLong(KEY_DOWN, 0L)
            .putLong(KEY_SECONDS, 0L)
    }

    fun snapshot(): Snapshot = Snapshot(
        day = prefs.getLong(KEY_DAY, today()),
        up = prefs.getLong(KEY_UP, 0L),
        down = prefs.getLong(KEY_DOWN, 0L),
        totalUp = prefs.getLong(KEY_TOTAL_UP, 0L),
        totalDown = prefs.getLong(KEY_TOTAL_DOWN, 0L),
        seconds = prefs.getLong(KEY_SECONDS, 0L),
    )

    fun resetCursor() {
        cursorAt = 0L
        cursorTx = 0L
        cursorRx = 0L
    }

    fun sample(tx: Long, rx: Long, connected: Boolean) {
        val now = System.currentTimeMillis()
        if (!connected || tx < 0 || rx < 0) {
            cursorAt = now
            cursorTx = if (tx < 0) 0L else tx
            cursorRx = if (rx < 0) 0L else rx
            return
        }
        if (cursorAt == 0L) {
            cursorAt = now
            cursorTx = tx
            cursorRx = rx
            return
        }
        val dt = (now - cursorAt) / 1000.0
        if (dt <= 0.0) return
        if (dt > 15.0) {
            cursorAt = now
            cursorTx = tx
            cursorRx = rx
            return
        }
        val upBytes = (tx * dt).toLong()
        val downBytes = (rx * dt).toLong()
        cursorAt = now
        cursorTx = tx
        cursorRx = rx
        val editor = rollover(prefs.edit())
        editor
            .putLong(KEY_UP, prefs.getLong(KEY_UP, 0L) + upBytes)
            .putLong(KEY_DOWN, prefs.getLong(KEY_DOWN, 0L) + downBytes)
            .putLong(KEY_TOTAL_UP, prefs.getLong(KEY_TOTAL_UP, 0L) + upBytes)
            .putLong(KEY_TOTAL_DOWN, prefs.getLong(KEY_TOTAL_DOWN, 0L) + downBytes)
            .putLong(KEY_SECONDS, prefs.getLong(KEY_SECONDS, 0L) + dt.toLong())
            .apply()
    }

    suspend fun clear(): Unit = withContext(Dispatchers.IO) {
        prefs.edit()
            .putLong(KEY_DAY, today())
            .putLong(KEY_UP, 0L)
            .putLong(KEY_DOWN, 0L)
            .putLong(KEY_SECONDS, 0L)
            .apply()
        resetCursor()
    }

    fun format(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> String.format("%.2f GB", bytes / 1024.0 / 1024.0 / 1024.0)
        bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
        bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    fun formatDuration(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        return if (h > 0) "${h}小时${m}分" else "${m}分"
    }
}
