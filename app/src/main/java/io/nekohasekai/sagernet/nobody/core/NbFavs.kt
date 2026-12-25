package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.Logs
import org.json.JSONArray

object NbFavs {

    private const val PREF = "nobody_favs_v1"
    private const val KEY_LIST = "keys"
    private const val MAX_FAVS = 200

    private val prefs by lazy { app.getSharedPreferences(PREF, Context.MODE_PRIVATE) }
    private val keys = LinkedHashSet<String>()
    private var loaded = false

    @Synchronized
    fun load() {
        if (loaded) return
        loaded = true
        val raw = prefs.getString(KEY_LIST, null) ?: return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val key = arr.optString(i, "")
                if (key.isNotEmpty()) keys.add(key)
            }
        } catch (e: Exception) {
            Logs.w(e)
        }
    }

    @Synchronized
    fun all(): List<String> {
        load()
        return keys.toList()
    }

    @Synchronized
    fun count(): Int {
        load()
        return keys.size
    }

    fun isFavoriteKey(key: String?): Boolean {
        if (key.isNullOrBlank()) return false
        load()
        return keys.contains(key)
    }

    fun isFavorite(entity: ProxyEntity?): Boolean {
        if (entity == null) return false
        val key = keyOf(entity) ?: return false
        return isFavoriteKey(key)
    }

    @Synchronized
    fun toggleKey(key: String): Boolean {
        load()
        val added = if (keys.contains(key)) {
            keys.remove(key)
            false
        } else {
            if (keys.size >= MAX_FAVS) {
                val first = keys.firstOrNull()
                if (first != null) keys.remove(first)
            }
            keys.add(key)
            true
        }
        persist()
        return added
    }

    fun add(entity: ProxyEntity): Boolean {
        val key = keyOf(entity) ?: return false
        load()
        if (keys.contains(key)) return true
        if (keys.size >= MAX_FAVS) {
            val first = keys.firstOrNull()
            if (first != null) keys.remove(first)
        }
        keys.add(key)
        persist()
        return true
    }

    fun remove(entity: ProxyEntity): Boolean {
        val key = keyOf(entity) ?: return false
        load()
        if (!keys.contains(key)) return true
        keys.remove(key)
        persist()
        return true
    }

    fun toggle(entity: ProxyEntity): Boolean {
        val key = keyOf(entity) ?: return false
        return toggleKey(key)
    }

    fun keyOf(entity: ProxyEntity): String? = try {
        NbParser.key(entity.requireBean())
    } catch (t: Throwable) {
        null
    }

    @Synchronized
    private fun persist() {
        try {
            val arr = JSONArray()
            for (key in keys) arr.put(key)
            prefs.edit().putString(KEY_LIST, arr.toString()).apply()
        } catch (e: Exception) {
            Logs.w(e)
        }
    }

    @Synchronized
    fun replaceAll(list: List<String>): Int {
        load()
        keys.clear()
        for (key in list) {
            if (key.isNotBlank() && keys.size < MAX_FAVS) keys.add(key)
        }
        persist()
        return keys.size
    }

    fun retainOnly(aliveKeys: Set<String>) {
        load()
        if (keys.retainAll(aliveKeys)) persist()
    }
}
