package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.Logs
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

object NbTags {

    const val MAX_TAGS_PER_NODE = 6
    const val MAX_TAG_LENGTH = 10
    const val MAX_TAGS = 200

    private const val PREF = "nobody_tags_v1"
    private const val KEY_MAP = "map"
    private const val KEY_ALL = "all"

    private val prefs by lazy { app.getSharedPreferences(PREF, Context.MODE_PRIVATE) }
    private val map = ConcurrentHashMap<String, MutableSet<String>>()
    private val known = LinkedHashSet<String>()
    private var loaded = false

    @Synchronized
    fun load() {
        if (loaded) return
        loaded = true
        val raw = prefs.getString(KEY_MAP, null) ?: return
        try {
            val root = JSONObject(raw)
            val all = root.optJSONArray(KEY_ALL)
            if (all != null) {
                for (i in 0 until all.length()) {
                    val tag = all.optString(i, "")
                    if (tag.isNotEmpty()) known.add(tag)
                }
            }
            val nodes = root.optJSONObject("nodes")
            if (nodes != null) {
                for (key in nodes.keys()) {
                    val arr = nodes.optJSONArray(key) ?: continue
                    val set = LinkedHashSet<String>()
                    for (i in 0 until arr.length()) {
                        val tag = arr.optString(i, "")
                        if (tag.isNotEmpty()) set.add(tag)
                    }
                    if (set.isNotEmpty()) map[key] = set
                }
            }
        } catch (e: Exception) {
            Logs.w(e)
        }
    }

    fun all(): List<String> {
        load()
        val result = LinkedHashSet(known)
        for (set in map.values) result.addAll(set)
        return result.sorted()
    }

    fun tagsOf(key: String): List<String> {
        load()
        return map[key]?.toList() ?: emptyList()
    }

    fun countOf(tag: String): Int {
        load()
        return map.values.count { it.contains(tag) }
    }

    fun keysOf(tag: String): List<String> {
        load()
        return map.entries.filter { it.value.contains(tag) }.map { it.key }
    }

    fun label(tags: Collection<String>): String = tags.joinToString(" · ")

    fun add(key: String, tag: String): Boolean {
        val clean = sanitize(tag) ?: return false
        load()
        val current = map[key]
        if (current != null && current.contains(clean)) return false
        if (current != null && current.size >= MAX_TAGS_PER_NODE) return false
        if (!known.contains(clean) && known.size >= MAX_TAGS) return false
        val set = map.getOrPut(key) { LinkedHashSet() }
        set.add(clean)
        known.add(clean)
        flush()
        return true
    }

    fun remove(key: String, tag: String): Boolean {
        load()
        val set = map[key] ?: return false
        if (!set.remove(tag)) return false
        if (set.isEmpty()) map.remove(key)
        flush()
        return true
    }

    fun set(key: String, tags: Collection<String>) {
        load()
        val set = LinkedHashSet<String>()
        for (tag in tags) {
            val clean = sanitize(tag) ?: continue
            if (set.size >= MAX_TAGS_PER_NODE) break
            set.add(clean)
        }
        if (set.isEmpty()) map.remove(key) else map[key] = set
        for (tag in set) {
            if (known.size >= MAX_TAGS) break
            known.add(tag)
        }
        flush()
    }

    fun clear(key: String) {
        load()
        if (map.remove(key) != null) flush()
    }

    fun deleteTag(tag: String): Int {
        load()
        var touched = 0
        for ((key, set) in map.entries) {
            if (set.remove(tag)) {
                touched++
                if (set.isEmpty()) map.remove(key)
            }
        }
        known.remove(tag)
        flush()
        return touched
    }

    fun renameTag(from: String, to: String): Int {
        val clean = sanitize(to) ?: return 0
        if (from == clean) return 0
        load()
        var touched = 0
        for (set in map.values) {
            if (set.remove(from)) {
                set.add(clean)
                touched++
            }
        }
        known.remove(from)
        known.add(clean)
        flush()
        return touched
    }

    fun prune(keepKeys: Set<String>) {
        load()
        val stale = map.keys.filter { it !in keepKeys }
        if (stale.isEmpty()) return
        stale.forEach { map.remove(it) }
        flush()
    }

    fun countByNode(): Int {
        load()
        return map.size
    }

    fun flush() {
        try {
            val root = JSONObject()
            val knownArr = JSONArray()
            for (tag in known) knownArr.put(tag)
            root.put(KEY_ALL, knownArr)
            val nodes = JSONObject()
            for ((key, set) in map) {
                val arr = JSONArray()
                for (tag in set) arr.put(tag)
                nodes.put(key, arr)
            }
            root.put("nodes", nodes)
            prefs.edit().putString(KEY_MAP, root.toString()).apply()
        } catch (e: Exception) {
            Logs.w(e)
        }
    }

    fun exportJson(): JSONObject {
        load()
        val root = JSONObject()
        for ((key, set) in map) {
            val arr = JSONArray()
            for (tag in set) arr.put(tag)
            root.put(key, arr)
        }
        return root
    }

    fun importJson(root: JSONObject) {
        load()
        for (key in root.keys()) {
            val arr = root.optJSONArray(key) ?: continue
            val set = LinkedHashSet<String>()
            for (i in 0 until arr.length()) {
                val tag = sanitize(arr.optString(i, "")) ?: continue
                if (set.size >= MAX_TAGS_PER_NODE) break
                set.add(tag)
            }
            if (set.isEmpty()) continue
            map[key] = set
            for (tag in set) {
                if (known.size >= MAX_TAGS) break
                known.add(tag)
            }
        }
        flush()
    }

    fun sanitize(raw: String): String? {
        val clean = raw.trim().replace(" ", "")
        if (clean.isEmpty()) return null
        return if (clean.length > MAX_TAG_LENGTH) clean.substring(0, MAX_TAG_LENGTH) else clean
    }
}