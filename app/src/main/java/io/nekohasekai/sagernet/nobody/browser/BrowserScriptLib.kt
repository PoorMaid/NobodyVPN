package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.ktx.app
import org.json.JSONObject

data class ScriptLibResult(
    val list: List<LibScript>,
    val note: String,
    val online: Boolean,
)

data class LibScript(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val urls: List<String>,
)

object BrowserScriptLib {

    val builtInSources = listOf(
        "https://raw.githubusercontent.com/JiGuroLGC/BetterVia/main/scripts.json",
        "https://cdn.jsdelivr.net/gh/JiGuroLGC/BetterVia@main/scripts.json",
        "https://raw.githubusercontent.com/JiGuroLGC/CDN/main/scripts.json",
        "https://cdn.jsdelivr.net/gh/JiGuroLGC/CDN@main/scripts.json",
        "https://ghproxy.net/https://raw.githubusercontent.com/JiGuroLGC/BetterVia/main/scripts.json",
    )

    fun categorize(name: String, description: String): String {
        val text = (name + " " + description).lowercase()
        return when {
            text.contains("bilibili") || text.contains("哔哩") || text.contains("b站") || text.contains("b 站") -> "B 站"
            text.contains("网盘") || text.contains("alipan") || text.contains("aliyundrive") || text.contains("123云盘") || text.contains("夸克") -> "网盘"
            text.contains("youtube") || text.contains("视频") || text.contains("video") || text.contains("直播") -> "视频"
            text.contains("音乐") || text.contains("music") || text.contains("网易云") || text.contains("spotify") -> "音乐"
            text.contains("淘宝") || text.contains("京东") || text.contains("拼多多") || text.contains("购物") -> "购物"
            text.contains("广告") || text.contains("adblock") || text.contains("adguard") || text.contains("拦截") -> "去广告"
            text.contains("下载") || text.contains("download") || text.contains("m3u8") -> "下载增强"
            text.contains("cookie") || text.contains("登录") || text.contains("login") -> "登录与 Cookie"
            text.contains("小说") || text.contains("阅读") || text.contains("reader") -> "阅读"
            text.contains("百度") || text.contains("搜索") || text.contains("知乎") || text.contains("贴吧") ||
                text.contains("微博") || text.contains("csdn") || text.contains("掘金") -> "站点增强"
            else -> "通用增强"
        }
    }

    fun sources(): List<String> {
        val custom = BrowserStore.scriptLibSource
        return if (custom.isBlank()) builtInSources else listOf(custom) + builtInSources
    }

    fun load(): ScriptLibResult {
        var lastError = "没有可用的脚本源"
        val candidates = sources().take(3)
        for (source in candidates) {
            val text = runCatching { BrowserMedia.fetchText(source, 7000) }.getOrNull()
            if (text.isNullOrBlank()) {
                lastError = "无法连接脚本源"
                continue
            }
            val parsed = runCatching { parse(text) }.getOrNull()
            if (parsed.isNullOrEmpty()) {
                lastError = "脚本源内容为空或格式不符"
                continue
            }
            return ScriptLibResult(parsed, "在线脚本库 · 共 " + parsed.size + " 个脚本", true)
        }
        val offline = bundled()
        return if (offline.isEmpty()) {
            ScriptLibResult(emptyList(), lastError, false)
        } else {
            ScriptLibResult(offline, "内置离线清单 · 共 " + offline.size + " 个脚本（" + lastError + "）", false)
        }
    }

    fun bundled(): List<LibScript> = runCatching {
        val text = app.assets.open("scripts_seed.json").bufferedReader().use { it.readText() }
        parse(text)
    }.getOrDefault(emptyList())

    private fun parse(text: String): List<LibScript> {
        val root = JSONObject(text)
        val array = root.optJSONArray("scripts") ?: return emptyList()
        val list = ArrayList<LibScript>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id").ifBlank { "lib_" + index }
            val name = pickLocalized(item.opt("names")) ?: id
            val category = item.optString("category").ifBlank { "未分类" }
            val description = pickLocalized(item.opt("descriptions")) ?: ""
            val urls = ArrayList<String>()
            val downloadUrls = item.optJSONObject("downloadUrls")
            if (downloadUrls != null) {
                val keys = downloadUrls.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    downloadUrls.optString(key).takeIf { it.startsWith("http") }?.let { urls.add(it) }
                }
            }
            if (urls.isEmpty()) {
                item.optString("url").takeIf { it.startsWith("http") }?.let { urls.add(it) }
            }
            if (urls.isEmpty()) continue
            list.add(LibScript(id, name, category, description, urls))
        }
        return list
    }

    private fun pickLocalized(value: Any?): String? {
        if (value == null) return null
        if (value is String) return value
        val json = value as? JSONObject ?: return null
        return json.optString("zh").ifBlank {
            json.optString("zh-CN").ifBlank {
                val keys = json.keys()
                if (keys.hasNext()) json.optString(keys.next()) else ""
            }
        }.ifBlank { null }
    }

    fun download(script: LibScript): String? {
        for (url in script.urls) {
            val code = runCatching { BrowserMedia.fetchText(url, 15000) }.getOrNull()
            if (!code.isNullOrBlank()) {
                val existing = ScriptStore.list().filter { it.name == ScriptStore.metaName(code) }
                ScriptStore.save(ScriptStore.list().filterNot { existing.contains(it) } + UserScript(
                    id = "lib_" + script.id + "_" + System.currentTimeMillis(),
                    name = ScriptStore.metaName(code),
                    version = ScriptStore.metaVersion(code),
                    matches = ScriptStore.metaMatches(code),
                    runAt = "document-end",
                    enabled = true,
                    code = code,
                    at = System.currentTimeMillis(),
                ))
                return null
            }
        }
        return "下载失败，换一个源再试"
    }
}