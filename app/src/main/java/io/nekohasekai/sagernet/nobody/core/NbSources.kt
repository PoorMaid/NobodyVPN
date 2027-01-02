package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.Logs
import org.json.JSONArray
import org.json.JSONObject

data class NbSource(
    val id: String,
    val name: String,
    val url: String,
    val builtIn: Boolean,
    val defaultEnabled: Boolean,
    val note: String,
)

object NbSources {

    private const val PREF = "nobody_sources_v2"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_CUSTOM = "custom"
    private const val KEY_STATE = "state"
    private const val KEY_AUTO_OFF = "auto_off"
    private const val AUTO_OFF_FAILS = 5

    private val prefs by lazy { app.getSharedPreferences(PREF, Context.MODE_PRIVATE) }

    val builtIn: List<NbSource> = listOf(
        NbSource(
            "snakem-v2ray2", "snakem982 proxypool · v2ray-2",
            "https://raw.githubusercontent.com/snakem982/proxypool/main/source/v2ray-2.txt",
            true, true, "53 节点 · 2027-01 实测抽样可达 100%，最稳的小池"
        ),
        NbSource(
            "ripaojiedian", "ripaojiedian · freenode",
            "https://raw.githubusercontent.com/ripaojiedian/freenode/main/sub",
            true, true, "19 节点 · base64，实测抽样可达 100%"
        ),
        NbSource(
            "pawdroid", "Pawdroid Free-servers",
            "https://raw.githubusercontent.com/Pawdroid/Free-servers/main/sub",
            true, false, "10 节点 · base64，实测抽样可达 100%，日更"
        ),
        NbSource(
            "nomorewalls", "Peasoft · NoMoreWalls",
            "https://raw.githubusercontent.com/Peasoft/NoMoreWalls/master/list.txt",
            true, false, "285 节点 · 实测抽样可达 83%，社区日更"
        ),
        NbSource(
            "freefq", "freefq · free（已停更）",
            "https://raw.githubusercontent.com/freefq/free/master/v2",
            true, false, "上游停更，实测抽样仅半数可连，默认关闭仅留备查"
        ),
        NbSource(
            "barabama", "Barabama · FreeNodes merged",
            "https://raw.githubusercontent.com/Barabama/FreeNodes/main/nodes/merged.txt",
            true, false, "5300 节点超大池 · 抽样可达 100%，测速耗时长"
        ),
        NbSource(
            "ermaozi01", "ermaozi01 · free_clash_vpn",
            "https://raw.githubusercontent.com/ermaozi01/free_clash_vpn/main/subscribe/v2ray.txt",
            true, false, "16 节点 · 实测抽样可达 100%，日更小池"
        ),
        NbSource(
            "cnnews-endgfw", "hello-world-1989 · end-gfw-free",
            "https://raw.githubusercontent.com/hello-world-1989/cn-news/main/end-gfw-free",
            false, false, "4 节点 · 实测抽样可达 100%，备用小池"
        ),
        NbSource(
            "ermaozi", "ermaozi · get_subscribe",
            "https://raw.githubusercontent.com/ermaozi/get_subscribe/main/subscribe/v2ray.txt",
            false, false, "338 节点 · 实测抽样可达 83%，大池测速慢"
        ),
        NbSource(
            "tssffly", "ts-sf · fly",
            "https://raw.githubusercontent.com/ts-sf/fly/main/v2",
            false, false, "201 节点 · 实测抽样可达 75%，日更大池"
        ),
        NbSource(
            "mahdibland", "mahdibland · V2RayAggregator 合并池",
            "https://raw.githubusercontent.com/mahdibland/V2RayAggregator/master/sub/sub_merge.txt",
            true, false, "4293 节点 · 实测抽样可达 100%，多协议合并，测速偏慢"
        ),
        NbSource(
            "roosterkid", "roosterkid · openproxylist",
            "https://raw.githubusercontent.com/roosterkid/openproxylist/main/V2RAY_BASE64.txt",
            true, false, "150 节点 · 实测抽样可达 100%，base64 聚合"
        ),
        NbSource(
            "barryfar", "barry-far · V2ray-Config",
            "https://raw.githubusercontent.com/barry-far/V2ray-Config/main/All_Configs_Sub.txt",
            false, false, "7267 节点 · 实测抽样可达 100%，超大池测速很慢"
        ),
        NbSource(
            "aliilapro", "ALIILAPRO · v2rayNG-Config",
            "https://raw.githubusercontent.com/ALIILAPRO/v2rayNG-Config/main/server.txt",
            false, false, "2869 节点 · 实测抽样可达 98%，大池测速慢"
        ),
        NbSource(
            "proxy-clashmeta2", "snakem982 proxypool · clash-meta-2",
            "https://raw.githubusercontent.com/snakem982/proxypool/main/source/clash-meta-2.yaml",
            false, false, "Clash yaml，本体解析不了，留给 Clash 客户端"
        ),
        NbSource(
            "cnnews-clash", "hello-world-1989 · clash-free",
            "https://raw.githubusercontent.com/hello-world-1989/cn-news/main/clash-free.yaml",
            false, false, "Clash yaml，本体解析不了，留给 Clash 客户端"
        ),
        NbSource(
            "anaersub", "anaer · Sub（Clash）",
            "https://raw.githubusercontent.com/anaer/Sub/main/clash.yaml",
            false, false, "Clash yaml，本体解析不了，留给 Clash 客户端"
        ),
        NbSource(
            "xiaotian352187", "352187 · 小天下 yaml",
            "https://www.352187.xyz/xiaotian.yaml",
            false, false, "Clash yaml，本体解析不了"
        ),
        NbSource(
            "wlget", "WLget V2Ray_configs_64",
            "https://raw.githubusercontent.com/WLget/V2Ray_configs_64/refs/heads/master/ConfigSub_list.txt",
            false, false, "49 节点 · 实测抽样可达 100%，旧源仍可用"
        ),
    )

    init {
        runCatching { migrateDefaults() }
        runCatching { migrateDefaultsV4() }
        runCatching { migrateDefaultsV5() }
        runCatching { migrateDefaultsV6() }
        runCatching { migrateDefaultsV7() }
    }

    private fun migrateDefaults() {
        if (prefs.getBoolean("merged_defaults_v3", false)) return
        val set = enabled()
        builtIn.filter { it.defaultEnabled }.forEach { set.add(it.id) }
        saveEnabled(set)
        prefs.edit().putBoolean("merged_defaults_v3", true).apply()
    }

    private fun migrateDefaultsV7() {
        if (prefs.getBoolean("defaults_v7_two_pools", false)) return
        val set = HashSet<String>()
        set.add("snakem-v2ray2")
        set.add("ripaojiedian")
        saveEnabled(set)
        prefs.edit().putBoolean("defaults_v7_two_pools", true).apply()
    }

    private fun migrateDefaultsV5() {
        if (prefs.getBoolean("merged_defaults_v5", false)) return
        val set = enabled()
        set.remove("freefq")
        listOf("snakem-v2ray2", "v2rayfree", "ripaojiedian", "pawdroid").forEach { set.add(it) }
        listOf("wh352187", "wh352187", "352187").forEach { set.remove(it) }
        saveEnabled(set)
        prefs.edit().putBoolean("merged_defaults_v5", true).apply()
    }

    private fun migrateDefaultsV6() {
        if (prefs.getBoolean("merged_defaults_v6", false)) return
        val set = enabled()
        set.remove("v2rayfree")
        listOf("snakem-v2ray2", "ripaojiedian", "pawdroid", "ermaozi01", "roosterkid", "mahdibland", "nomorewalls")
            .forEach { set.add(it) }
        saveEnabled(set)
        prefs.edit().putBoolean("merged_defaults_v6", true).apply()
    }

    private fun migrateDefaultsV4() {
        if (prefs.getBoolean("merged_defaults_v4", false)) return
        val set = enabled()
        set.add("ermaozi01")
        listOf("proxy-clashmeta2", "cnnews-clash", "anaersub", "xiaotian352187", "wh352187").forEach { set.remove(it) }
        saveEnabled(set)
        prefs.edit().putBoolean("merged_defaults_v4", true).apply()
    }

    private fun enabled(): MutableSet<String> {
        val raw = prefs.getString(KEY_ENABLED, null) ?: return HashSet(builtIn.filter { it.defaultEnabled }.map { it.id })
        return try {
            val arr = JSONArray(raw)
            val set = HashSet<String>()
            for (i in 0 until arr.length()) set.add(arr.getString(i))
            set
        } catch (e: Exception) {
            Logs.w(e)
            HashSet(builtIn.filter { it.defaultEnabled }.map { it.id })
        }
    }

    private fun saveEnabled(set: Set<String>) {
        val arr = JSONArray()
        set.toList().sorted().forEach { arr.put(it) }
        prefs.edit().putString(KEY_ENABLED, arr.toString()).apply()
    }

    fun custom(): List<NbSource> {
        val raw = prefs.getString(KEY_CUSTOM, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<NbSource>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    NbSource(
                        o.optString("id"),
                        o.optString("name"),
                        o.optString("url"),
                        false,
                        true,
                        o.optString("note", "自定义订阅")
                    )
                )
            }
            list
        } catch (e: Exception) {
            Logs.w(e)
            emptyList()
        }
    }

    fun all(): List<NbSource> = builtIn + custom()

    fun enabledSources(): List<NbSource> {
        val on = enabled()
        return all().filter { on.contains(it.id) }
    }

    fun isEnabled(id: String): Boolean = enabled().contains(id)

    fun setEnabled(id: String, on: Boolean) {
        val set = enabled()
        if (on) set.add(id) else set.remove(id)
        saveEnabled(set)
    }

    fun addCustom(name: String, url: String): NbSource? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return null
        val id = "u_" + Integer.toHexString(trimmed.hashCode())
        val list = custom().toMutableList()
        if (list.any { it.id == id }) return list.first { it.id == id }
        val source = NbSource(id, name.trim().ifBlank { "自定义订阅" }, trimmed, false, true, "自定义订阅")
        list.add(source)
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("name", it.name)
                put("url", it.url)
                put("note", it.note)
            })
        }
        prefs.edit().putString(KEY_CUSTOM, arr.toString()).apply()
        setEnabled(id, true)
        return source
    }

    fun removeCustom(id: String) {
        val list = custom().filter { it.id != id }
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("name", it.name)
                put("url", it.url)
                put("note", it.note)
            })
        }
        prefs.edit().putString(KEY_CUSTOM, arr.toString()).apply()
        setEnabled(id, false)
        stateRemove(id)
    }

    private fun stateRoot(): JSONObject {
        val raw = prefs.getString(KEY_STATE, null) ?: return JSONObject()
        return try {
            JSONObject(raw)
        } catch (e: Exception) {
            JSONObject()
        }
    }

    private fun stateSave(root: JSONObject) {
        prefs.edit().putString(KEY_STATE, root.toString()).apply()
    }

    fun stateOf(id: String): SourceHealth {
        val o = stateRoot().optJSONObject(id) ?: return SourceHealth()
        return SourceHealth(
            lastOkAt = o.optLong("lastOkAt"),
            lastTryAt = o.optLong("lastTryAt"),
            failCount = o.optInt("failCount"),
            nodeCount = o.optInt("nodeCount"),
            lastError = o.optString("lastError").ifBlank { null },
        )
    }

    fun markFetchOk(id: String, nodeCount: Int) {
        val root = stateRoot()
        val o = root.optJSONObject(id) ?: JSONObject()
        o.put("lastOkAt", System.currentTimeMillis())
        o.put("lastTryAt", System.currentTimeMillis())
        o.put("failCount", 0)
        o.put("nodeCount", nodeCount)
        o.put("lastError", "")
        root.put(id, o)
        stateSave(root)
    }

    fun markFetchFail(id: String, error: String) {
        val root = stateRoot()
        val o = root.optJSONObject(id) ?: JSONObject()
        val fails = o.optInt("failCount") + 1
        o.put("lastTryAt", System.currentTimeMillis())
        o.put("failCount", fails)
        o.put("lastError", error.take(160))
        root.put(id, o)
        stateSave(root)
    }

    private fun stateRemove(id: String) {
        val root = stateRoot()
        root.remove(id)
        stateSave(root)
    }

    fun isFresh(id: String): Boolean {
        val st = stateOf(id)
        val window = NbPrefs.syncHours * 60L * 60L * 1000L
        return st.lastOkAt > 0 && System.currentTimeMillis() - st.lastOkAt < window
    }

    fun inBackoff(id: String): Boolean {
        val st = stateOf(id)
        return st.failCount > 0 && System.currentTimeMillis() < st.backoffUntil
    }

    data class ExportedState(val enabled: Set<String>, val custom: List<NbSource>)

    fun exportState(): ExportedState = ExportedState(enabled(), custom())

    fun importState(enabledIds: List<String>, customList: List<Triple<String, String, String>>): Int {
        val arr = JSONArray()
        val added = ArrayList<String>()
        for ((name, url, givenId) in customList) {
            val id = givenId.ifBlank { "u_" + Integer.toHexString(url.hashCode()) }
            arr.put(JSONObject().apply {
                put("id", id)
                put("name", name)
                put("url", url)
                put("note", "自定义订阅")
            })
            added.add(id)
        }
        prefs.edit().putString(KEY_CUSTOM, arr.toString()).apply()
        val enabledSet = HashSet(enabledIds)
        if (enabledSet.isEmpty()) {
            added.forEach { enabledSet.add(it) }
        }
        saveEnabled(enabledSet)
        prefs.edit().putString(KEY_AUTO_OFF, "[]").apply()
        return added.size + enabledSet.size
    }

    private fun autoOffSet(): MutableSet<String> {
        val raw = prefs.getString(KEY_AUTO_OFF, null) ?: return HashSet()
        return try {
            val arr = JSONArray(raw)
            val set = HashSet<String>()
            for (i in 0 until arr.length()) {
                val id = arr.optString(i, "")
                if (id.isNotEmpty()) set.add(id)
            }
            set
        } catch (e: Exception) {
            HashSet()
        }
    }

    private fun saveAutoOff(set: Set<String>) {
        val arr = JSONArray()
        set.toList().sorted().forEach { arr.put(it) }
        prefs.edit().putString(KEY_AUTO_OFF, arr.toString()).apply()
    }

    fun isAutoOff(id: String): Boolean = autoOffSet().contains(id)

    fun autoOffReasons(): Set<String> = autoOffSet()

    fun autoOffIfNeeded(id: String): Boolean {
        val st = stateOf(id)
        if (st.failCount < AUTO_OFF_FAILS) return false
        if (!isEnabled(id)) return false
        setEnabled(id, false)
        val set = autoOffSet()
        set.add(id)
        saveAutoOff(set)
        val name = all().firstOrNull { it.id == id }?.name ?: id
        NbEventLog.record("订阅源「" + name + "」连续失败 " + st.failCount + " 次，已自动停用")
        return true
    }

    fun clearAutoOff(id: String) {
        val set = autoOffSet()
        if (set.remove(id)) saveAutoOff(set)
    }

    fun staleSources(): List<NbSource> = enabledSources().filter { !isFresh(it.id) && !inBackoff(it.id) }
}
