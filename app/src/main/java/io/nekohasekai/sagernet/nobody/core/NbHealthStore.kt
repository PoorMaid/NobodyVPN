package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.Logs
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

object NbHealthStore {

    private const val PREF = "nobody_health_v1"
    private const val KEY_HEALTH = "health"
    private const val KEY_LAST_GOOD = "last_good_id"
    private const val KEY_LAST_PROBE = "last_probe_at"

    private val prefs by lazy { app.getSharedPreferences(PREF, Context.MODE_PRIVATE) }
    private val map = ConcurrentHashMap<String, NodeHealth>()
    private var loaded = false

    @Synchronized
    fun load() {
        if (loaded) return
        loaded = true
        val raw = prefs.getString(KEY_HEALTH, null) ?: return
        try {
            val root = JSONObject(raw)
            for (key in root.keys()) {
                val o = root.optJSONObject(key) ?: continue
                map[key] = NodeHealth(
                    ok = o.optInt("ok"),
                    fail = o.optInt("fail"),
                    lastPing = o.optInt("ping"),
                    lastTestAt = o.optLong("testAt"),
                    lastOkAt = o.optLong("okAt"),
                    deadUntil = o.optLong("deadUntil"),
                    egressFail = o.optInt("egressFail"),
                    egressOkAt = o.optLong("egressOkAt"),
                    egressFailAt = o.optLong("egressFailAt"),
                )
            }
        } catch (e: Exception) {
            Logs.w(e)
        }
    }

    fun health(key: String): NodeHealth {
        load()
        return map[key] ?: NodeHealth()
    }

    fun isDead(key: String): Boolean = health(key).isDead

    fun markSuccess(key: String, ping: Int) {
        load()
        val h = map.getOrPut(key) { NodeHealth() }
        h.ok += 1
        h.fail = 0
        h.lastPing = ping
        h.lastTestAt = System.currentTimeMillis()
        h.lastOkAt = h.lastTestAt
        h.deadUntil = 0L
    }

    fun markEgressOk(key: String) {
        load()
        val h = map.getOrPut(key) { NodeHealth() }
        h.egressOkAt = System.currentTimeMillis()
        h.egressFail = 0
        flush()
    }

    fun markEgressFail(key: String) {
        load()
        val h = map.getOrPut(key) { NodeHealth() }
        h.egressFail += 1
        h.egressFailAt = System.currentTimeMillis()
        flush()
    }

    fun egressBadCount(): Int {
        load()
        return map.values.count { it.egressBad }
    }

    fun egressBadKeys(keys: Collection<String>): List<String> {
        load()
        return keys.filter { map[it]?.egressBad == true }
    }

    fun markFail(key: String, weight: Int = 1) {
        load()
        val h = map.getOrPut(key) { NodeHealth() }
        h.fail += weight.coerceAtLeast(1)
        h.lastTestAt = System.currentTimeMillis()
        if (h.fail >= NbConfig.DEAD_THRESHOLD) {
            h.deadUntil = System.currentTimeMillis() + NbConfig.DEAD_COOLDOWN_MS
        }
    }

    fun clearDead(key: String) {
        load()
        map[key]?.let {
            it.deadUntil = 0L
            it.fail = 0
        }
    }

    fun lastGoodId(): Long = prefs.getLong(KEY_LAST_GOOD, -1L)

    fun setLastGoodId(id: Long) {
        prefs.edit().putLong(KEY_LAST_GOOD, id).apply()
    }

    var lastProbeAt: Long
        get() = prefs.getLong(KEY_LAST_PROBE, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_PROBE, value).apply()
        }

    fun flush() {
        load()
        try {
            val root = JSONObject()
            for ((key, h) in map) {
                if (h.ok == 0 && h.fail == 0 && h.deadUntil == 0L) continue
                root.put(key, JSONObject().apply {
                    put("ok", h.ok)
                    put("fail", h.fail)
                    put("ping", h.lastPing)
                    put("testAt", h.lastTestAt)
                    put("okAt", h.lastOkAt)
                    put("deadUntil", h.deadUntil)
                    put("egressFail", h.egressFail)
                    put("egressOkAt", h.egressOkAt)
                    put("egressFailAt", h.egressFailAt)
                })
            }
            prefs.edit().putString(KEY_HEALTH, root.toString()).apply()
        } catch (e: Exception) {
            Logs.w(e)
        }
    }

    fun prune(keepKeys: Set<String>) {
        load()
        val removed = map.keys.filter { it !in keepKeys }
        if (removed.isEmpty()) return
        removed.forEach { map.remove(it) }
        flush()
    }
}
