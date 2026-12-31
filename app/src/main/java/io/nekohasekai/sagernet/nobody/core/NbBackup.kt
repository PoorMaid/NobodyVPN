package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import org.json.JSONArray
import org.json.JSONObject

object NbBackup {

    private const val FORMAT = 3

    data class RestoreResult(
        val ok: Boolean,
        val message: String,
        val favs: Int = 0,
        val sources: Int = 0,
        val prefs: Int = 0,
        val guard: Int = 0,
    )

    fun exportJson(): String {
        val root = JSONObject()
        root.put("app", "NobodyVPN")
        root.put("format", FORMAT)
        root.put("exportedAt", System.currentTimeMillis())

        val sourceState = NbSources.exportState()
        val sources = JSONObject()
        sources.put("enabled", sourceState.enabled)
        sources.put("custom", sourceState.custom)
        root.put("sources", sources)

        val favs = JSONArray()
        NbFavs.all().forEach { favs.put(it) }
        root.put("favs", favs)

        val prefs = JSONObject()
        prefs.put("autoHeal", NbPrefs.autoHeal)
        prefs.put("autoImprove", NbPrefs.autoImprove)
        prefs.put("autoConnect", NbPrefs.autoConnect)
        prefs.put("routeMode", NbPrefs.routeMode)
        prefs.put("syncHours", NbPrefs.syncHours)
        prefs.put("syncWifiOnly", NbPrefs.syncWifiOnly)
        prefs.put("probeTimeoutMs", NbPrefs.probeTimeoutMs)
        prefs.put("probeConcurrency", NbPrefs.probeConcurrency)
        prefs.put("probeUrl", NbPrefs.probeUrl)
        prefs.put("sortMode", NbPrefs.sortMode)
        prefs.put("preferRegion", NbPrefs.preferRegion)
        prefs.put("egressCheck", NbPrefs.egressCheck)
        prefs.put("egressUrl", NbPrefs.egressUrl)
        prefs.put("egressTimeoutMs", NbPrefs.egressTimeoutMs)
        root.put("prefs", prefs)

        root.put("tags", NbTags.exportJson())

        val network = JSONObject()
        network.put("remoteDns", DataStore.remoteDns)
        network.put("directDns", DataStore.directDns)
        root.put("network", network)

        val guard = JSONArray()
        runCatching {
            NbMemStats.whitelist(SagerNet.application).forEach { guard.put(it) }
        }
        root.put("guard", guard)

        return root.toString(FORMAT)
    }

    fun importJson(text: String): RestoreResult {
        val root = try {
            JSONObject(text)
        } catch (e: Throwable) {
            return RestoreResult(false, "文件不是有效的备份内容")
        }
        if (root.optString("app") != "NobodyVPN") {
            return RestoreResult(false, "这不是 NobodyVPN 的备份文件")
        }
        var favs = 0
        var sources = 0
        var prefs = 0

        root.optJSONObject("sources")?.let { node ->
            val enabled = ArrayList<String>()
            node.optJSONArray("enabled")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i, "")
                    if (id.isNotEmpty()) enabled.add(id)
                }
            }
            val custom = ArrayList<Triple<String, String, String>>()
            node.optJSONArray("custom")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val url = o.optString("url", "")
                    if (url.isBlank()) continue
                    custom.add(
                        Triple(
                            o.optString("name", "自定义订阅"),
                            url,
                            o.optString("id", ""),
                        )
                    )
                }
            }
            sources = NbSources.importState(enabled, custom)
        }

        root.optJSONArray("favs")?.let { arr ->
            val list = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val key = arr.optString(i, "")
                if (key.isNotEmpty()) list.add(key)
            }
            favs = NbFavs.replaceAll(list)
        }

        root.optJSONObject("prefs")?.let { node ->
            if (node.has("autoHeal")) NbPrefs.autoHeal = node.optBoolean("autoHeal")
            if (node.has("autoImprove")) NbPrefs.autoImprove = node.optBoolean("autoImprove")
            if (node.has("autoConnect")) NbPrefs.autoConnect = node.optBoolean("autoConnect")
            if (node.has("routeMode")) NbPrefs.routeMode = node.optInt("routeMode")
            if (node.has("syncHours")) NbPrefs.syncHours = node.optInt("syncHours")
            if (node.has("syncWifiOnly")) NbPrefs.syncWifiOnly = node.optBoolean("syncWifiOnly")
            if (node.has("probeTimeoutMs")) NbPrefs.probeTimeoutMs = node.optInt("probeTimeoutMs")
            if (node.has("probeConcurrency")) NbPrefs.probeConcurrency = node.optInt("probeConcurrency")
            if (node.has("probeUrl")) NbPrefs.probeUrl = node.optString("probeUrl")
            if (node.has("sortMode")) NbPrefs.sortMode = node.optInt("sortMode")
            if (node.has("preferRegion")) NbPrefs.preferRegion = node.optString("preferRegion")
            if (node.has("egressCheck")) NbPrefs.egressCheck = node.optBoolean("egressCheck")
            if (node.has("egressUrl")) NbPrefs.egressUrl = node.optString("egressUrl")
            if (node.has("egressTimeoutMs")) NbPrefs.egressTimeoutMs = node.optInt("egressTimeoutMs")
            prefs = node.length()
        }

        root.optJSONObject("network")?.let { node ->
            val remote = node.optString("remoteDns", "")
            if (remote.isNotBlank()) DataStore.remoteDns = remote
            val direct = node.optString("directDns", "")
            if (direct.isNotBlank()) DataStore.directDns = direct
        }

        val tagCount = root.optJSONObject("tags")?.let { node ->
            NbTags.importJson(node)
            node.length()
        } ?: 0

        var guard = 0
        root.optJSONArray("guard")?.let { arr ->
            val set = LinkedHashSet<String>()
            for (i in 0 until arr.length()) {
                val name = arr.optString(i, "").trim()
                if (name.isNotEmpty()) set.add(name)
            }
            guard = NbMemStats.restoreWhitelist(SagerNet.application, set)
        }

        val summary = "订阅源 " + sources + " 项 · 收藏 " + favs + " 个 · 偏好 " + prefs +
            " 项 · 标签 " + tagCount + " 节点" + (if (guard > 0) " · 内存白名单 " + guard + " 个" else "")
        NbEventLog.record("已从备份恢复：" + summary)
        return RestoreResult(true, summary, favs, sources, prefs, guard)
    }
}