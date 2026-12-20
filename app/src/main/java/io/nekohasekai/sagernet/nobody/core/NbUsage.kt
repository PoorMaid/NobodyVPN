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
    private const val FLUSH_MS = 5_000L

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

    private var pendingUp = 0L
    private var pendingDown = 0L
    private var pendingSeconds = 0L
    private var lastFlushAt = 0L
    private var cursorAt = 0L

    private fun today(): Long = System.currentTimeMillis() / 86_400_000L

    private fun rolloverIfNeeded(editor: SharedPreferences.Editor): SharedPreferences.Editor {
        if (prefs.getLong(KEY_DAY, today()) == today()) return editor
        return editor
            .putLong(KEY_DAY, today())
            .putLong(KEY_UP, 0L)
            .putLong(KEY_DOWN, 0L)
            .putLong(KEY_SECONDS, 0L)
    }

    fun snapshot(): Snapshot = Snapshot(
        day = prefs.getLong(KEY_DAY, today()),
        up = prefs.getLong(KEY_UP, 0L) + pendingUp,
        down = prefs.getLong(KEY_DOWN, 0L) + pendingDown,
        totalUp = prefs.getLong(KEY_TOTAL_UP, 0L) + pendingUp,
        totalDown = prefs.getLong(KEY_TOTAL_DOWN, 0L) + pendingDown,
        seconds = prefs.getLong(KEY_SECONDS, 0L) + pendingSeconds,
    )

    fun resetCursor() {
        cursorAt = 0L
    }

    fun sample(tx: Long, rx: Long, connected: Boolean) {
        val now = System.currentTimeMillis()
        if (!connected || tx < 0 || rx < 0) {
            cursorAt = now
            flushIfDue(now, force = false)
            return
        }
        if (cursorAt == 0L) {
            cursorAt = now
            return
        }
        val dt = (now - cursorAt) / 1000.0
        if (dt <= 0.0) return
        cursorAt = now
        if (dt > 15.0) return
        pendingUp += (tx * dt).toLong()
        pendingDown += (rx * dt).toLong()
        pendingSeconds += dt.toLong()
        flushIfDue(now, force = false)
    }

    fun flush() = flushIfDue(System.currentTimeMillis(), force = true)

    private fun flushIfDue(now: Long, force: Boolean) {
        if (pendingUp == 0L && pendingDown == 0L && pendingSeconds == 0L) return
        if (!force && lastFlushAt > 0 && now - lastFlushAt < FLUSH_MS) return
        val up = pendingUp
        val down = pendingDown
        val seconds = pendingSeconds
        pendingUp = 0L
        pendingDown = 0L
        pendingSeconds = 0L
        lastFlushAt = now
        val editor = rolloverIfNeeded(prefs.edit())
        editor
            .putLong(KEY_UP, prefs.getLong(KEY_UP, 0L) + up)
            .putLong(KEY_DOWN, prefs.getLong(KEY_DOWN, 0L) + down)
            .putLong(KEY_TOTAL_UP, prefs.getLong(KEY_TOTAL_UP, 0L) + up)
            .putLong(KEY_TOTAL_DOWN, prefs.getLong(KEY_TOTAL_DOWN, 0L) + down)
            .putLong(KEY_SECONDS, prefs.getLong(KEY_SECONDS, 0L) + seconds)
            .apply()
    }

    suspend fun clear(): Unit = withContext(Dispatchers.IO) {
        pendingUp = 0L
        pendingDown = 0L
        pendingSeconds = 0L
        lastFlushAt = 0L
        cursorAt = 0L
        prefs.edit()
            .putLong(KEY_DAY, today())
            .putLong(KEY_UP, 0L)
            .putLong(KEY_DOWN, 0L)
            .putLong(KEY_SECONDS, 0L)
            .apply()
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
