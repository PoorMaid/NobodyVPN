package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.content.SharedPreferences
import io.nekohasekai.sagernet.ktx.app
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object NbStorageTrend {

    private const val PREF = "nobody_storage_trend"
    private const val KEY_POINTS = "points"
    private const val LIMIT = 300
    private const val MIN_GAP = 15 * 60 * 1000L

    private val prefs: SharedPreferences by lazy { app.getSharedPreferences(PREF, Context.MODE_PRIVATE) }

    data class Point(val at: Long, val used: Long, val total: Long, val path: String) {
        val free: Long get() = (total - used).coerceAtLeast(0L)
    }

    fun load(): List<Point> {
        val raw = prefs.getString(KEY_POINTS, "").orEmpty()
        if (raw.isBlank()) return ArrayList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return ArrayList()
        val out = ArrayList<Point>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            out.add(
                Point(
                    at = item.optLong("at"),
                    used = item.optLong("used"),
                    total = item.optLong("total"),
                    path = item.optString("path", ""),
                ),
            )
        }
        out.sortBy { it.at }
        return out
    }

    fun save(list: List<Point>) {
        val trimmed = if (list.size > LIMIT) list.subList(list.size - LIMIT, list.size) else list
        val array = JSONArray()
        for (point in trimmed) {
            val item = JSONObject()
            item.put("at", point.at)
            item.put("used", point.used)
            item.put("total", point.total)
            item.put("path", point.path)
            array.put(item)
        }
        prefs.edit().putString(KEY_POINTS, array.toString()).apply()
    }

    fun record(used: Long, total: Long, path: String) {
        if (total <= 0L) return
        val list = ArrayList(load())
        val now = System.currentTimeMillis()
        val last = list.lastOrNull()
        if (last != null && now - last.at < MIN_GAP && Math.abs(last.used - used) < 32L * 1024 * 1024) return
        list.add(Point(now, used, total, path))
        save(list)
    }

    fun clear() {
        prefs.edit().remove(KEY_POINTS).apply()
    }

    fun recent(count: Int): List<Point> {
        val list = load()
        if (list.size <= count) return list.reversed()
        return list.subList(list.size - count, list.size).reversed()
    }

    fun window(span: Long): List<Point> {
        val list = load()
        if (list.isEmpty()) return list
        val edge = list.last().at - span
        val out = list.filter { it.at >= edge }
        return if (out.isEmpty()) list.subList(list.size - 1, list.size) else out
    }

    fun since(span: Long): Long {
        val list = load()
        if (list.isEmpty()) return 0L
        val edge = list.last().at - span
        val base = list.lastOrNull { it.at <= edge } ?: list.first()
        return list.last().used - base.used
    }

    fun step(): Long {
        val list = load()
        if (list.size < 2) return 0L
        return list.last().used - list[list.size - 2].used
    }

    fun first(): Point? = load().firstOrNull()

    fun last(): Point? = load().lastOrNull()

    fun stamp(at: Long): String {
        val format = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
        return format.format(Date(at))
    }

    fun signed(bytes: Long): String {
        val prefix = if (bytes > 0L) "+" else if (bytes < 0L) "-" else ""
        return prefix + NbFmt.size(Math.abs(bytes))
    }
}
