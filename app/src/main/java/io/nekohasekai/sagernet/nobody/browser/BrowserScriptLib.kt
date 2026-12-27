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

    private const val REPO_RAW = "JiGuroLGC/BetterVia/main/scripts.json"
    private const val REPO_CDN = "JiGuroLGC/BetterVia@main/scripts.json"

    data class Mirror(val label: String, val url: String)

    val mirrors = listOf(
        Mirror("jsDelivr 主线", "https://cdn.jsdelivr.net/gh/" + REPO_CDN),
        Mirror("jsDelivr 国际", "https://fastly.jsdelivr.net/gh/" + REPO_CDN),
        Mirror("jsDelivr 亚太", "https://gcore.jsdelivr.net/gh/" + REPO_CDN),
        Mirror("jsDelivr 备用", "https://testingcf.jsdelivr.net/gh/" + REPO_CDN),
        Mirror("gh-proxy 反代", "https://gh-proxy.com/https://raw.githubusercontent.com/" + REPO_RAW),
        Mirror("ghproxy.net 反代", "https://ghproxy.net/https://raw.githubusercontent.com/" + REPO_RAW),
        Mirror("GitHub 直连", "https://raw.githubusercontent.com/" + REPO_RAW),
        Mirror("GitHub 备用仓", "https://cdn.jsdelivr.net/gh/JiGuroLGC/CDN@main/scripts.json"),
    )

    val builtInSources: List<String> = mirrors.map { it.url }

    fun mirrorLabel(url: String): String =
        mirrors.firstOrNull { it.url == url }?.label ?: if (url.isBlank()) "自动" else "自定义"

    fun candidates(): List<String> {
        val out = ArrayList<String>()
        val custom = BrowserStore.scriptLibSource
        if (custom.isNotBlank()) out.add(custom)
        val fixed = BrowserStore.scriptLibMirror
        if (fixed.isNotBlank()) out.add(fixed)
        val last = BrowserStore.scriptLibLastGood
        if (last.isNotBlank()) out.add(last)
        for (mirror in mirrors) if (mirror.url !in out) out.add(mirror.url)
        return out
    }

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

    fun sources(): List<String> = candidates()

    fun load(): ScriptLibResult {
        val fetched = fetchAny()
        if (fetched != null) {
            val parsed = runCatching { parse(fetched.second) }.getOrNull()
            if (!parsed.isNullOrEmpty()) {
                BrowserStore.scriptLibLastGood = fetched.first
                return ScriptLibResult(
                    parsed,
                    mirrorLabel(fetched.first) + " · 共 " + parsed.size + " 个脚本",
                    true,
                )
            }
        }
        val offline = bundled()
        return if (offline.isEmpty()) {
            ScriptLibResult(emptyList(), "所有镜像都没有连上，也没有可用的内置清单", false)
        } else {
            ScriptLibResult(offline, "内置离线清单 · 共 " + offline.size + " 个脚本（联网源暂不可用）", false)
        }
    }

    private fun fetchAny(): Pair<String, String>? {
        val list = candidates().distinct().take(8)
        if (list.isEmpty()) return null
        val pool = java.util.concurrent.Executors.newFixedThreadPool(list.size.coerceAtMost(6))
        val completion = java.util.concurrent.ExecutorCompletionService<Pair<String, String>?>(pool)
        for (source in list) {
            completion.submit(java.util.concurrent.Callable {
                val text = runCatching { BrowserMedia.fetchText(source, 6000) }.getOrNull()
                if (text.isNullOrBlank() || !text.trimStart().startsWith("{")) null else source to text
            })
        }
        var got: Pair<String, String>? = null
        val deadline = System.currentTimeMillis() + 10000
        try {
            var left = list.size
            while (left > 0 && got == null) {
                val remain = deadline - System.currentTimeMillis()
                if (remain <= 0) break
                val future = completion.poll(remain, java.util.concurrent.TimeUnit.MILLISECONDS) ?: break
                left--
                val value = runCatching { future.get() }.getOrNull() ?: continue
                if (value != null) got = value
            }
        } finally {
            pool.shutdownNow()
        }
        return got
    }

    fun testMirror(url: String): String {
        val text = runCatching { BrowserMedia.fetchText(url, 8000) }.getOrNull()
        if (text.isNullOrBlank()) return "连不上"
        val parsed = runCatching { parse(text) }.getOrNull()
        if (parsed.isNullOrEmpty()) return "返回内容不是脚本清单"
        return "可用 · " + parsed.size + " 个脚本"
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