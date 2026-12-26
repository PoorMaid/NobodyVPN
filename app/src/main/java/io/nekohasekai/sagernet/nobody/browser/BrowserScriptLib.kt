package io.nekohasekai.sagernet.nobody.browser

import org.json.JSONObject

data class LibScript(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val urls: List<String>,
)

object BrowserScriptLib {

    val builtInSources = listOf(
        "https://raw.githubusercontent.com/JiGuroLGC/CDN/main/scripts.json",
        "https://cdn.jsdelivr.net/gh/JiGuroLGC/CDN@main/scripts.json",
        "https://ghproxy.net/https://raw.githubusercontent.com/JiGuroLGC/CDN/main/scripts.json",
    )

    fun sources(): List<String> {
        val custom = BrowserStore.scriptLibSource
        return if (custom.isBlank()) builtInSources else listOf(custom) + builtInSources
    }

    fun load(): Pair<List<LibScript>, String> {
        var lastError = "没有可用的脚本源"
        for (source in sources()) {
            val text = runCatching { BrowserMedia.fetchText(source, 12000) }.getOrNull()
            if (text.isNullOrBlank()) {
                lastError = "源不可用：" + source
                continue
            }
            val parsed = runCatching { parse(text) }.getOrNull()
            if (parsed.isNullOrEmpty()) {
                lastError = "源内容为空或格式不对：" + source
                continue
            }
            return parsed to ""
        }
        return emptyList<LibScript>() to lastError
    }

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