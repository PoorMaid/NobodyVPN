package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import io.nekohasekai.sagernet.nobody.core.NbPools

import io.nekohasekai.sagernet.ktx.app
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

data class ScriptLibResult(
    val list: List<LibScript>,
    val note: String,
    val online: Boolean,
    val tried: List<Pair<String, String>> = emptyList(),
)

data class LibScript(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val urls: List<String>,
)

object BrowserScriptLib {

    private const val REPO = "JiGuroLGC/BetterVia"
    private const val REPO_BRANCH = "main"
    private const val REPO_PATH = "scripts.json"
    private const val REPO_RAW = "$REPO/$REPO_BRANCH/$REPO_PATH"
    private const val REPO_CDN = "$REPO@$REPO_BRANCH/$REPO_PATH"
    private const val UA = "Mozilla/5.0 (Linux; Android 10; NobodyVPN) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"

    data class Mirror(val label: String, val url: String, val domestic: Boolean = false)

    val mirrors: List<Mirror> = BrowserFeed.mirrors("scripts.json").map {
        Mirror(it.label, it.url, it.domestic)
    } + listOf(
        Mirror("jsDelivr 国内", "https://jsd.onmicrosoft.cn/gh/$REPO_CDN", true),
        Mirror("jsDelivr 主线", "https://cdn.jsdelivr.net/gh/$REPO_CDN", true),
        Mirror("jsDelivr 备用 CDN", "https://jsdelivr.b-cdn.net/gh/$REPO_CDN"),
        Mirror("jsDelivr 国际", "https://fastly.jsdelivr.net/gh/$REPO_CDN"),
        Mirror("jsDelivr 亚太", "https://gcore.jsdelivr.net/gh/$REPO_CDN"),
        Mirror("jsDelivr 测试节点", "https://testingcf.jsdelivr.net/gh/$REPO_CDN"),
        Mirror("gh-proxy 反代", "https://gh-proxy.com/https://raw.githubusercontent.com/$REPO_RAW", true),
        Mirror("ghproxy.net 反代", "https://ghproxy.net/https://raw.githubusercontent.com/$REPO_RAW"),
        Mirror("GitHub 直连", "https://raw.githubusercontent.com/$REPO_RAW"),
        Mirror("CDN 仓库备用", "https://cdn.jsdelivr.net/gh/JiGuroLGC/CDN@main/$REPO_PATH"),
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
                    fetched.third,
                )
            }
        }
        val offline = bundled()
        val why = fetched?.third?.takeIf { it.isNotEmpty() }
        val tried = fetched?.third.orEmpty()
        return if (offline.isEmpty()) {
            ScriptLibResult(emptyList(), "全部镜像都连不上，内置清单也读不出来", false, tried)
        } else {
            ScriptLibResult(
                offline,
                if (why == null) "内置离线清单 · 共 " + offline.size + " 个脚本" else "内置离线清单 · 共 " + offline.size + " 个脚本（联网源不可用）",
                false,
                tried,
            )
        }
    }

    private fun fetchAny(): Triple<String, String, List<Pair<String, String>>>? {
        val list = candidates().distinct().take(10)
        if (list.isEmpty()) return null
        val pool = NbPools.fixed("nb-script-src", list.size.coerceAtMost(6))
        val completion = ExecutorCompletionService<Pair<String, String>?>(pool)
        val tried = java.util.Collections.synchronizedList(ArrayList<Pair<String, String>>())
        for (source in list) {
            completion.submit(Callable {
                val response = runCatching { httpGet(source, 7000) }.getOrNull()
                if (response == null) {
                    tried.add(mirrorLabel(source) to "连不上")
                    return@Callable null
                }
                val body = response.second.trimStart()
                if (response.first != 200) {
                    tried.add(mirrorLabel(source) to ("HTTP " + response.first))
                    return@Callable null
                }
                if (!body.startsWith("{")) {
                    tried.add(mirrorLabel(source) to "返回内容不是脚本清单")
                    return@Callable null
                }
                tried.add(mirrorLabel(source) to ("可用 · " + (body.length / 1024) + " KB"))
                source to response.second
            })
        }
        var got: Pair<String, String>? = null
        val deadline = System.currentTimeMillis() + 11000
        try {
            var left = list.size
            while (left > 0 && got == null) {
                val remain = deadline - System.currentTimeMillis()
                if (remain <= 0) break
                val future = completion.poll(remain, TimeUnit.MILLISECONDS) ?: break
                left--
                val value = runCatching { future.get() }.getOrNull() ?: continue
                if (value != null) got = value
            }
        } finally {
            pool.shutdownNow()
        }
        val result = got ?: return null
        return Triple(result.first, result.second, ArrayList(tried))
    }

    fun testMirror(url: String): String {
        val response = runCatching { httpGet(url, 9000) }.getOrNull() ?: return "连不上"
        if (response.first != 200) return "HTTP " + response.first
        val parsed = runCatching { parse(response.second) }.getOrNull()
        if (parsed.isNullOrEmpty()) return "返回内容不是脚本清单"
        return "可用 · " + parsed.size + " 个脚本"
    }

    fun testAll(): List<Triple<String, String, String>> {
        val pool = NbPools.fixed("nb-script-test", 6)
        val completion = ExecutorCompletionService<Triple<String, String, String>>(pool)
        for (mirror in mirrors) {
            completion.submit(Callable {
                val started = System.currentTimeMillis()
                val result = runCatching { testMirror(mirror.url) }.getOrDefault("连不上")
                val cost = System.currentTimeMillis() - started
                Triple(mirror.label, result + (if (result.startsWith("可用")) " · " + cost + " ms" else ""), mirror.url)
            })
        }
        val out = ArrayList<Triple<String, String, String>>()
        try {
            repeat(mirrors.size) {
                val future = completion.poll(12, TimeUnit.SECONDS) ?: return@repeat
                runCatching { future.get() }.getOrNull()?.let { out.add(it) }
            }
        } finally {
            pool.shutdownNow()
        }
        return out
    }

    fun prettyUrl(url: String): String {
        val raw = url.trim()
        if (raw.isEmpty()) return raw
        val normalized = raw
        val match = Regex("^https://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/([^/]+)/(.+)$").find(normalized)
        if (match != null) {
            val owner = match.groupValues[1]
            val repo = match.groupValues[2]
            val branch = match.groupValues[3]
            val path = match.groupValues[4]
            return "https://jsd.onmicrosoft.cn/gh/$owner/$repo@$branch/$path"
        }
        val blob = Regex("^https://github\\.com/([^/]+)/([^/]+)/(?:blob|raw)/([^/]+)/(.+)$").find(normalized)
        if (blob != null) {
            val owner = blob.groupValues[1]
            val repo = blob.groupValues[2]
            val branch = blob.groupValues[3]
            val path = blob.groupValues[4]
            return "https://jsd.onmicrosoft.cn/gh/$owner/$repo@$branch/$path"
        }
        return raw
    }

    fun mirrorUrls(url: String): List<String> {
        val out = ArrayList<String>()
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return out
        val raw = Regex("^https://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/([^/]+)/(.+)$").find(trimmed)
        val blob = Regex("^https://github\\.com/([^/]+)/([^/]+)/(?:blob|raw)/([^/]+)/(.+)$").find(trimmed)
        val match = raw ?: blob
        if (match == null) {
            out.add(trimmed)
            return out
        }
        val owner = match.groupValues[1]
        val repo = match.groupValues[2]
        val branch = match.groupValues[3]
        val path = match.groupValues[4]
        out.add("https://jsd.onmicrosoft.cn/gh/$owner/$repo@$branch/$path")
        out.add("https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/$path")
        out.add("https://fastly.jsdelivr.net/gh/$owner/$repo@$branch/$path")
        out.add("https://gh-proxy.com/https://raw.githubusercontent.com/$owner/$repo/$branch/$path")
        out.add("https://ghproxy.net/https://raw.githubusercontent.com/$owner/$repo/$branch/$path")
        out.add(trimmed)
        return out.distinct()
    }

    fun bundled(): List<LibScript> = runCatching {
        val text = app.assets.open("scripts_seed.json").bufferedReader().use { it.readText() }
        parse(text)
    }.getOrDefault(emptyList())

    fun parseText(text: String): List<LibScript> = runCatching { parse(text) }.getOrDefault(emptyList())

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

    fun httpGet(url: String, timeout: Int): Pair<Int, String>? {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = timeout
            connection.readTimeout = timeout
            connection.instanceFollowRedirects = true
            connection.requestMethod = "GET"
            connection.setRequestProperty("User-Agent", UA)
            connection.setRequestProperty("Accept", "application/json,text/plain,*/*")
            connection.setRequestProperty("Accept-Encoding", "gzip")
            connection.setRequestProperty("Cache-Control", "no-cache")
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val encoding = connection.contentEncoding.orEmpty().lowercase()
            val bytes = stream?.let { input ->
                val source = if (encoding.contains("gzip")) GZIPInputStream(input) else input
                source.use { raw ->
                    val out = ByteArrayOutputStream()
                    raw.copyTo(out, 32 * 1024)
                    out.toByteArray()
                }
            } ?: ByteArray(0)
            code to String(bytes, Charsets.UTF_8)
        } catch (error: Throwable) {
            null
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    fun download(script: LibScript): String? {
        val queue = ArrayList<String>()
        for (url in script.urls) mirrorUrls(url).forEach { if (it !in queue) queue.add(it) }
        for (url in queue) {
            val response = runCatching { httpGet(url, 15000) }.getOrNull() ?: continue
            if (response.first !in 200..299) continue
            val code = response.second
            if (code.isBlank()) continue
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
        return "下载失败，所有镜像都没拿到脚本内容"
    }
}