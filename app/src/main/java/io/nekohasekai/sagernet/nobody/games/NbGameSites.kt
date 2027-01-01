package io.nekohasekai.sagernet.nobody.games

import android.content.Context
import io.nekohasekai.sagernet.nobody.core.NbHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

object NbGameSites {

    const val REMOTE = "https://poormaid.github.io/NobodyVPN/data/games-sites.json"

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    data class Site(val name: String, val url: String, val desc: String)

    data class Group(val name: String, val sites: List<Site>)

    private fun prefs(context: Context) =
        context.getSharedPreferences("nb_game_sites", Context.MODE_PRIVATE)

    fun bundled(context: Context): String = runCatching {
        context.assets.open("games/sites.json").bufferedReader().use { it.readText() }
    }.getOrElse { "" }

    fun cached(context: Context): String = prefs(context).getString("body", "") ?: ""

    fun updatedAt(context: Context): Long = prefs(context).getLong("at", 0L)

    fun stamp(context: Context): String {
        val at = updatedAt(context)
        if (at <= 0L) return "从未更新，当前使用内置清单"
        val text = runCatching {
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA)
                .format(java.util.Date(at))
        }.getOrNull() ?: "未知"
        return text
    }

    fun groups(context: Context): List<Group> {
        val remote = cached(context)
        if (remote.isNotBlank()) {
            val parsed = parse(remote)
            if (parsed.isNotEmpty()) return parsed
        }
        return parse(bundled(context))
    }

    fun parse(text: String): List<Group> {
        if (text.isBlank()) return emptyList()
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val groups = root.optJSONArray("groups") ?: return emptyList()
        val out = ArrayList<Group>()
        for (i in 0 until groups.length()) {
            val group = groups.optJSONObject(i) ?: continue
            val name = group.optString("name").trim()
            val sites = group.optJSONArray("sites") ?: continue
            val list = ArrayList<Site>()
            for (j in 0 until sites.length()) {
                val site = sites.optJSONObject(j) ?: continue
                val url = site.optString("url").trim()
                if (!url.startsWith("http")) continue
                val title = site.optString("name").trim().ifEmpty { url }
                list.add(Site(title, url, site.optString("desc").trim()))
            }
            if (list.isEmpty()) continue
            out.add(Group(name.ifEmpty { "未分组" }, list))
        }
        return out
    }

    fun total(context: Context): Int = groups(context).sumOf { it.sites.size }

    fun asJson(context: Context): String {
        val root = JSONObject()
        val groups = JSONArray()
        for (group in groups(context)) {
            val item = JSONObject()
            item.put("name", group.name)
            val sites = JSONArray()
            for (site in group.sites) {
                val one = JSONObject()
                one.put("name", site.name)
                one.put("url", site.url)
                one.put("desc", site.desc)
                sites.put(one)
            }
            item.put("sites", sites)
            groups.put(item)
        }
        root.put("groups", groups)
        root.put("source", if (cached(context).isBlank()) "bundled" else "online")
        return root.toString()
    }

    data class Refresh(val ok: Boolean, val count: Int, val message: String)

    suspend fun refresh(context: Context, url: String = REMOTE): Refresh = withContext(Dispatchers.IO) {
        val text = runCatching { fetch(url, 15) }.getOrElse {
            return@withContext Refresh(false, 0, "清单下载失败：" + reason(it))
        }
        val parsed = parse(text)
        if (parsed.isEmpty()) {
            return@withContext Refresh(false, 0, "清单格式不正确，没有解析到任何站点")
        }
        prefs(context).edit()
            .putString("body", text)
            .putLong("at", System.currentTimeMillis())
            .apply()
        Refresh(true, parsed.sumOf { it.sites.size }, "清单已更新，共 " + parsed.size + " 组 " + parsed.sumOf { it.sites.size } + " 个站点")
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    private fun reason(error: Throwable): String {
        val message = error.message ?: ""
        val name = error.javaClass.simpleName
        return when {
            message.contains("Unable to resolve host") || message.contains("UnknownHost") -> "域名解析失败，可能被网络拦截"
            message.contains("timeout", true) || name.contains("Timeout") -> "连接超时，站点响应太慢"
            message.contains("SSL", true) || message.contains("certificate", true) -> "证书校验失败"
            name == "ConnectException" -> "连不上清单服务器"
            message.isNotEmpty() -> message.take(120)
            else -> name
        }
    }

    private fun fetch(url: String, timeout: Int): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "application/json, text/plain, */*")
            .build()
        NbHttp.of(9, timeout.toLong(), 15).newCall(request).execute().use { response ->
            val body = response.body?.string() ?: throw IllegalStateException("响应为空")
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP " + response.code + "：" + body.take(120))
            }
            return body
        }
    }
}
