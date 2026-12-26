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
            "freefq", "freefq · free",
            "https://raw.githubusercontent.com/freefq/free/master/v2",
            true, true, "老牌免费池，base64 订阅，vmess 为主"
        ),
        NbSource(
            "ermaozi", "ermaozi · get_subscribe",
            "https://raw.githubusercontent.com/ermaozi/get_subscribe/main/subscribe/v2ray.txt",
            true, true, "日更池，明文分享链接，节点量大"
        ),
        NbSource(
            "ripaojiedian", "ripaojiedian · freenode",
            "https://raw.githubusercontent.com/ripaojiedian/freenode/main/sub",
            true, true, "小而精，走量少但连通率高"
        ),
        NbSource(
            "tssffly", "ts-sf · fly",
            "https://raw.githubusercontent.com/ts-sf/fly/main/v2",
            true, true, "日更机场池，base64 订阅"
        ),
        NbSource(
            "mahdibland", "mahdibland · ShadowsocksAggregator",
            "https://raw.githubusercontent.com/mahdibland/ShadowsocksAggregator/master/Eternity.txt",
            true, true, "高星聚合器，ss 协议为主"
        ),
        NbSource(
            "roosterkid", "roosterkid · openproxylist",
            "https://raw.githubusercontent.com/roosterkid/openproxylist/main/V2RAY_BASE64.txt",
            true, true, "base64 聚合，vless 多"
        ),
        NbSource(
            "barryfar", "barry-far · V2ray-Config 超大池",
            "https://raw.githubusercontent.com/barry-far/V2ray-Config/main/All_Configs_Sub.txt",
            true, false, "近 2MB 超大池，协议杂，建议测速后用"
        ),
        NbSource(
            "aliilapro", "ALIILAPRO · v2rayNG-Config",
            "https://raw.githubusercontent.com/ALIILAPRO/v2rayNG-Config/main/server.txt",
            true, false, "海外大池，解析率一般，备用"
        ),
        NbSource(
            "anaersub", "anaer · Sub（Clash）",
            "https://raw.githubusercontent.com/anaer/Sub/main/clash.yaml",
            true, false, "Clash yaml 格式，给 Clash 内核用"
        ),
        NbSource(
            "pawdroid", "Pawdroid Free-servers", "https://raw.githubusercontent.com/Pawdroid/Free-servers/main/sub",
            true, true, "更新最勤，节点量大"
        ),
        NbSource(
            "proxy-v2ray2", "snakem982 proxypool · v2ray-2", "https://raw.githubusercontent.com/snakem982/proxypool/main/source/v2ray-2.txt",
            true, true, "社区聚合池，vmess/vless 为主"
        ),
        NbSource(
            "cnnews-clash", "hello-world-1989 · clash-free", "https://raw.githubusercontent.com/hello-world-1989/cn-news/main/clash-free.yaml",
            true, true, "Clash 订阅，含 hy2/tuic"
        ),
        NbSource(
            "proxy-clashmeta2", "snakem982 proxypool · clash-meta-2", "https://raw.githubusercontent.com/snakem982/proxypool/main/source/clash-meta-2.yaml",
            true, true, "Clash Meta 订阅，协议更全"
        ),
        NbSource(
            "wlget", "WLget V2Ray_configs_64", "https://raw.githubusercontent.com/WLget/V2Ray_configs_64/refs/heads/master/ConfigSub_list.txt",
            true, false, "旧内置源，可手动开启"
        ),
        NbSource(
            "cnnews-endgfw", "hello-world-1989 · end-gfw-free", "https://raw.githubusercontent.com/hello-world-1989/cn-news/main/end-gfw-free",
            true, false, "备用源，节点较少"
        ),
        NbSource(
            "wh352187", "352187 · 网页订阅", "https://www.352187.xyz/wh",
            true, true, "自建网页订阅，格式按返回内容自动识别"
        ),
        NbSource(
            "xiaotian352187", "352187 · 小天下 yaml", "https://www.352187.xyz/xiaotian.yaml",
            true, true, "Clash yaml 订阅，含分组与规则"
        ),
    )

    init {
        runCatching { migrateDefaults() }
    }

    private fun migrateDefaults() {
        if (prefs.getBoolean("merged_defaults_v3", false)) return
        val set = enabled()
        builtIn.filter { it.defaultEnabled }.forEach { set.add(it.id) }
        saveEnabled(set)
        prefs.edit().putBoolean("merged_defaults_v3", true).apply()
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
