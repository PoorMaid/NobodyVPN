package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.Logs
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

object NbSourceMap {

    const val MANUAL = "manual"

    private const val PREF = "nobody_source_map_v1"
    private const val KEY_MAP = "map"
    private const val LIMIT = 8000

    private val prefs by lazy { app.getSharedPreferences(PREF, Context.MODE_PRIVATE) }
    private val map = ConcurrentHashMap<String, String>()
    private var loaded = false

    @Synchronized
    fun load() {
        if (loaded) return
        loaded = true
        val raw = prefs.getString(KEY_MAP, null) ?: return
        try {
            val root = JSONObject(raw)
            for (key in root.keys()) {
                val value = root.optString(key, "")
                if (value.isNotEmpty()) map[key] = value
            }
        } catch (e: Exception) {
            Logs.w(e)
        }
    }

    fun sourceOf(key: String): String? {
        load()
        return map[key]
    }

    fun assign(keys: Collection<String>, sourceId: String) {
        if (keys.isEmpty() || sourceId.isEmpty()) return
        load()
        var changed = false
        for (key in keys) {
            if (map.put(key, sourceId) != sourceId) changed = true
        }
        if (changed) flush()
    }

    fun countBySource(): Map<String, Int> {
        load()
        val result = HashMap<String, Int>()
        for (value in map.values) {
            result[value] = (result[value] ?: 0) + 1
        }
        return result
    }

    fun countOf(sourceId: String): Int {
        load()
        return map.values.count { it == sourceId }
    }

    fun keysOf(sourceId: String): List<String> {
        load()
        return map.entries.filter { it.value == sourceId }.map { it.key }
    }

    fun removeSource(sourceId: String): Int {
        load()
        val removed = map.entries.filter { it.value == sourceId }.map { it.key }
        if (removed.isEmpty()) return 0
        removed.forEach { map.remove(it) }
        flush()
        return removed.size
    }

    fun prune(keepKeys: Set<String>) {
        load()
        val stale = map.keys.filter { it !in keepKeys }
        if (stale.isEmpty()) return
        stale.forEach { map.remove(it) }
        flush()
    }

    fun clear() {
        map.clear()
        flush()
    }

    @Synchronized
    fun flush() {
        try {
            val root = JSONObject()
            var count = 0
            for ((key, value) in map) {
                if (count >= LIMIT) break
                root.put(key, value)
                count++
            }
            prefs.edit().putString(KEY_MAP, root.toString()).apply()
        } catch (e: Exception) {
            Logs.w(e)
        }
    }
}