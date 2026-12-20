package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.Logs
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object NbEventLog {

    private const val PREF = "nobody_events_v1"
    private const val KEY_LIST = "events"
    private const val MAX_KEEP = 40

    private val prefs by lazy { app.getSharedPreferences(PREF, Context.MODE_PRIVATE) }
    private val format = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())
    private val items = ArrayList<String>()
    private var loaded = false

    @Synchronized
    fun load() {
        if (loaded) return
        loaded = true
        val raw = prefs.getString(KEY_LIST, null) ?: return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val line = arr.optString(i, "")
                if (line.isNotEmpty()) items.add(line)
            }
        } catch (e: Exception) {
            Logs.w(e)
        }
    }

    @Synchronized
    fun record(text: String) {
        load()
        items.add(format.format(Date()) + " " + text)
        while (items.size > MAX_KEEP) items.removeAt(0)
        persist()
    }

    @Synchronized
    fun recent(limit: Int = 12): List<String> {
        load()
        if (items.isEmpty()) return emptyList()
        return items.takeLast(limit).reversed()
    }

    @Synchronized
    fun clear() {
        load()
        items.clear()
        persist()
    }

    @Synchronized
    private fun persist() {
        try {
            val arr = JSONArray()
            for (line in items) arr.put(line)
            prefs.edit().putString(KEY_LIST, arr.toString()).apply()
        } catch (e: Exception) {
            Logs.w(e)
        }
    }
}
