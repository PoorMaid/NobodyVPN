package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.Logs
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object NbScene {

    const val MAX_SCENES = 12

    private const val PREF = "nobody_scenes_v1"
    private const val KEY_LIST = "list"
    private const val KEY_CURRENT = "current"

    data class Scene(
        val id: String,
        val name: String,
        val routeMode: Int,
        val sortMode: Int,
        val preferRegion: String,
        val egressCheck: Boolean,
        val probeTimeoutMs: Int,
        val probeConcurrency: Int,
        val syncHours: Int,
        val syncWifiOnly: Boolean,
    ) {
        fun describe(): String {
            val parts = ArrayList<String>(6)
            parts.add(NbRouteMode.label(routeMode))
            if (preferRegion.isNotBlank()) parts.add("优先 " + NbRegion.label(preferRegion))
            parts.add(sortLabel(sortMode))
            parts.add(if (egressCheck) "校验开" else "校验关")
            parts.add("测速 " + probeTimeoutMs / 1000 + "s×" + probeConcurrency)
            parts.add("同步 " + syncHours + "h" + if (syncWifiOnly) "/仅WiFi" else "")
            return parts.joinToString(" · ")
        }
    }

    private val prefs by lazy { app.getSharedPreferences(PREF, Context.MODE_PRIVATE) }

    private fun sortLabel(mode: Int): String = when (mode) {
        NbPrefs.SORT_NAME -> "按名称"
        NbPrefs.SORT_FAV -> "收藏优先"
        NbPrefs.SORT_STABLE -> "最稳优先"
        else -> "延迟优先"
    }

    fun all(): List<Scene> {
        val raw = prefs.getString(KEY_LIST, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = ArrayList<Scene>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                result.add(
                    Scene(
                        id = o.optString("id", ""),
                        name = o.optString("name", ""),
                        routeMode = o.optInt("routeMode", NbRouteMode.RULE),
                        sortMode = o.optInt("sortMode", NbPrefs.SORT_PING),
                        preferRegion = o.optString("preferRegion", ""),
                        egressCheck = o.optBoolean("egressCheck", true),
                        probeTimeoutMs = o.optInt("probeTimeoutMs", NbPrefs.probeTimeoutMs),
                        probeConcurrency = o.optInt("probeConcurrency", NbPrefs.probeConcurrency),
                        syncHours = o.optInt("syncHours", NbPrefs.syncHours),
                        syncWifiOnly = o.optBoolean("syncWifiOnly", NbPrefs.syncWifiOnly),
                    )
                )
            }
            result
        } catch (e: Exception) {
            Logs.w(e)
            emptyList()
        }
    }

    fun capture(name: String, id: String = UUID.randomUUID().toString()): Scene {
        return Scene(
            id = id,
            name = name,
            routeMode = NbPrefs.routeMode,
            sortMode = NbPrefs.sortMode,
            preferRegion = NbPrefs.preferRegion,
            egressCheck = NbPrefs.egressCheck,
            probeTimeoutMs = NbPrefs.probeTimeoutMs,
            probeConcurrency = NbPrefs.probeConcurrency,
            syncHours = NbPrefs.syncHours,
            syncWifiOnly = NbPrefs.syncWifiOnly,
        )
    }

    fun save(scene: Scene): Boolean {
        val list = all().toMutableList()
        val index = list.indexOfFirst { it.id == scene.id }
        if (index >= 0) {
            list[index] = scene
        } else {
            if (list.size >= MAX_SCENES) return false
            list.add(scene)
        }
        write(list)
        return true
    }

    fun delete(id: String): Boolean {
        val list = all().toMutableList()
        if (!list.removeAll { it.id == id }) return false
        write(list)
        if (currentId() == id) setCurrent("")
        return true
    }

    fun apply(scene: Scene): Boolean {
        NbPrefs.routeMode = scene.routeMode
        NbPrefs.sortMode = scene.sortMode
        NbPrefs.preferRegion = scene.preferRegion
        NbPrefs.egressCheck = scene.egressCheck
        NbPrefs.probeTimeoutMs = scene.probeTimeoutMs
        NbPrefs.probeConcurrency = scene.probeConcurrency
        NbPrefs.syncHours = scene.syncHours
        NbPrefs.syncWifiOnly = scene.syncWifiOnly
        setCurrent(scene.id)
        return true
    }

    fun currentId(): String = prefs.getString(KEY_CURRENT, "") ?: ""

    fun setCurrent(id: String) {
        prefs.edit().putString(KEY_CURRENT, id).apply()
    }

    fun currentName(): String? {
        val id = currentId()
        if (id.isEmpty()) return null
        return all().firstOrNull { it.id == id }?.name
    }

    fun hasRouteDifference(other: Int): Boolean = NbPrefs.routeMode != other

    fun exportOne(scene: Scene): String {
        return JSONObject().apply {
            put("app", "NobodyVPN")
            put("type", "scene")
            put("name", scene.name)
            put("routeMode", scene.routeMode)
            put("sortMode", scene.sortMode)
            put("preferRegion", scene.preferRegion)
            put("egressCheck", scene.egressCheck)
            put("probeTimeoutMs", scene.probeTimeoutMs)
            put("probeConcurrency", scene.probeConcurrency)
            put("syncHours", scene.syncHours)
            put("syncWifiOnly", scene.syncWifiOnly)
        }.toString()
    }

    fun importOne(text: String): Scene? {
        return try {
            val o = JSONObject(text)
            if (o.optString("type") != "scene") return null
            val name = o.optString("name", "").trim()
            if (name.isEmpty()) return null
            Scene(
                id = UUID.randomUUID().toString(),
                name = name,
                routeMode = o.optInt("routeMode", NbRouteMode.RULE),
                sortMode = o.optInt("sortMode", NbPrefs.SORT_PING),
                preferRegion = o.optString("preferRegion", ""),
                egressCheck = o.optBoolean("egressCheck", true),
                probeTimeoutMs = o.optInt("probeTimeoutMs", NbPrefs.probeTimeoutMs),
                probeConcurrency = o.optInt("probeConcurrency", NbPrefs.probeConcurrency),
                syncHours = o.optInt("syncHours", NbPrefs.syncHours),
                syncWifiOnly = o.optBoolean("syncWifiOnly", NbPrefs.syncWifiOnly),
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun write(list: List<Scene>) {
        try {
            val arr = JSONArray()
            for (scene in list) {
                arr.put(JSONObject().apply {
                    put("id", scene.id)
                    put("name", scene.name)
                    put("routeMode", scene.routeMode)
                    put("sortMode", scene.sortMode)
                    put("preferRegion", scene.preferRegion)
                    put("egressCheck", scene.egressCheck)
                    put("probeTimeoutMs", scene.probeTimeoutMs)
                    put("probeConcurrency", scene.probeConcurrency)
                    put("syncHours", scene.syncHours)
                    put("syncWifiOnly", scene.syncWifiOnly)
                })
            }
            prefs.edit().putString(KEY_LIST, arr.toString()).apply()
        } catch (e: Exception) {
            Logs.w(e)
        }
    }
}