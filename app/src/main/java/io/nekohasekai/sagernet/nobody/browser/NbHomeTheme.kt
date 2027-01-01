package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class HomeTheme(
    val id: String,
    val name: String,
    val author: String,
    val preview: String,
    val html: String,
    val css: String,
)

object NbHomeTheme {

    private const val CACHE_JSON = "home_themes.json"
    private const val CACHE_STAMP = "home_themes_stamp"

    private const val SEED_JSON = "home_themes_seed.json"
    private const val SEED_DIR = "home_themes"

    val sources: List<String> = BrowserFeed.urls("themes.json") + listOf(
        "https://jsd.onmicrosoft.cn/gh/JiGuroLGC/CDN@main/themes_new.json",
        "https://cdn.jsdelivr.net/gh/JiGuroLGC/CDN@main/themes_new.json",
        "https://fastly.jsdelivr.net/gh/JiGuroLGC/CDN@main/themes_new.json",
        "https://gcore.jsdelivr.net/gh/JiGuroLGC/CDN@main/themes_new.json",
        "https://testingcf.jsdelivr.net/gh/JiGuroLGC/CDN@main/themes_new.json",
        "https://raw.196104.xyz/themes_new.json",
        "https://gh-proxy.com/https://raw.githubusercontent.com/JiGuroLGC/CDN/main/themes_new.json",
        "https://raw.githubusercontent.com/JiGuroLGC/CDN/main/themes_new.json",
    )

    private fun dir(context: Context): File {
        val base = File(context.filesDir, "home_theme")
        if (!base.exists()) base.mkdirs()
        return base
    }

    private fun themeDir(context: Context, id: String) = File(dir(context), id)

    fun appliedId(): String = BrowserStore.homeThemeId

    fun active(context: Context): Boolean {
        val id = appliedId()
        if (id.isBlank()) return false
        return File(themeDir(context, id), "index.html").exists()
    }

    fun clear(context: Context) {
        BrowserStore.homeThemeId = ""
        runCatching { dir(context).listFiles()?.forEach { it.deleteRecursively() } }
    }

    fun list(context: Context): Pair<List<HomeTheme>, String> {
        val cached = cachedList(context)
        for (source in sources) {
            val text = runCatching { BrowserMedia.fetchText(source, 7000) }.getOrNull()
            if (text.isNullOrBlank()) continue
            val parsed = runCatching { parse(text) }.getOrNull()
            if (parsed.isNullOrEmpty()) continue
            runCatching { context.filesDir.resolve(CACHE_JSON).writeText(text) }
            runCatching { context.filesDir.resolve(CACHE_STAMP).writeText(System.currentTimeMillis().toString()) }
            return parsed to "在线主题库 · 共 " + parsed.size + " 套"
        }
        if (cached.isNotEmpty()) {
            val stamp = runCatching { context.filesDir.resolve(CACHE_STAMP).readText().toLong() }.getOrDefault(0L)
            val when_ = if (stamp > 0L) android.text.format.DateFormat.format("MM-dd HH:mm", stamp).toString() else "本地"
            return cached to "离线缓存（" + when_ + " 更新）"
        }
        val bundled = bundled(context)
        if (bundled.isNotEmpty()) return bundled to "内置主题库 · 共 " + bundled.size + " 套（未联网）"
        return emptyList<HomeTheme>() to "主题库连不上，请连接节点后重试"
    }

    fun bundled(context: Context): List<HomeTheme> {
        val text = runCatching {
            context.assets.open(SEED_JSON).use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull() ?: return emptyList()
        return runCatching { parse(text) }.getOrDefault(emptyList())
    }

    private fun builtinHtml(context: Context, id: String): String? {
        if (id.isBlank() || id.contains("/") || id.contains("..")) return null
        val html = runCatching {
            context.assets.open(SEED_DIR + "/" + id + ".html").use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull() ?: return null
        val css = runCatching {
            context.assets.open(SEED_DIR + "/" + id + ".css").use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull().orEmpty()
        return compose(html, css)
    }

    private fun cachedList(context: Context): List<HomeTheme> {
        val file = context.filesDir.resolve(CACHE_JSON)
        if (!file.exists()) return emptyList()
        return runCatching { parse(file.readText()) }.getOrDefault(emptyList())
    }

    private fun parse(text: String): List<HomeTheme> {
        val root = JSONObject(text)
        val array = root.optJSONArray("themes") ?: return emptyList()
        val out = ArrayList<HomeTheme>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id").ifBlank { "theme_" + index }
            val name = localized(item.opt("names")) ?: id
            val author = localized(item.opt("authors")).orEmpty()
            val preview = item.optString("previewUrl")
            val html = firstUrl(item.opt("htmlUrls"))
            val css = firstUrl(item.opt("cssUrls"))
            if (html.isBlank()) continue
            out.add(HomeTheme(id, name, author, preview, html, css))
        }
        return out
    }

    private fun localized(value: Any?): String? {
        if (value == null) return null
        if (value is String) return value
        val json = value as? JSONObject ?: return null
        return json.optString("zh-CN").ifBlank {
            json.optString("zh").ifBlank {
                json.optString("zh-TW").ifBlank {
                    json.optString("en").ifBlank {
                        val keys = json.keys()
                        if (keys.hasNext()) json.optString(keys.next()) else ""
                    }
                }
            }
        }.ifBlank { null }
    }

    private fun firstUrl(value: Any?): String {
        if (value == null) return ""
        if (value is String) return if (value.startsWith("http")) value else ""
        val json = value as? JSONObject ?: return ""
        val keys = json.keys()
        var http = ""
        while (keys.hasNext()) {
            val url = json.optString(keys.next())
            if (!url.startsWith("http")) continue
            if (url.contains("jsdelivr") || url.contains("raw.196104")) return url
            if (http.isBlank()) http = url
        }
        return http
    }

    private fun fetchMirror(url: String, timeout: Int): String? {
        if (url.isBlank()) return null
        val list = runCatching { BrowserScriptLib.mirrorUrls(url) }.getOrDefault(listOf(url))
        for (candidate in list) {
            val text = runCatching { BrowserMedia.fetchText(candidate, timeout) }.getOrNull()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    fun install(context: Context, theme: HomeTheme): String? {
        val target = themeDir(context, theme.id)
        val html = fetchMirror(theme.html, 15000)
        val css = if (theme.css.isBlank()) "" else fetchMirror(theme.css, 15000).orEmpty()
        val body = if (html.isNullOrBlank()) builtinHtml(context, theme.id) else compose(html, css)
        if (body.isNullOrBlank()) return "主题页面下载失败，请换网络后重试"
        runCatching {
            if (target.exists()) target.deleteRecursively()
            target.mkdirs()
            File(target, "index.html").writeText(body)
            File(target, "source.css").writeText(css)
        }.onFailure { return "主题写入失败：" + (it.message ?: "存储不可写") }
        BrowserStore.homeThemeId = theme.id
        return null
    }

    fun page(context: Context): String? {
        val id = appliedId()
        if (id.isBlank()) return null
        val file = File(themeDir(context, id), "index.html")
        if (!file.exists()) return null
        return runCatching { file.readText() }.getOrNull()
    }

    private val previewCache = android.util.LruCache<String, android.graphics.Bitmap>(24)

    init {
        io.nekohasekai.sagernet.nobody.core.NbMem.registerCache("主页主题预览", io.nekohasekai.sagernet.nobody.core.NbMem.KIND_IMAGE, previewCache)
    }

    fun preview(url: String, width: Int, height: Int): android.graphics.Bitmap? {
        if (url.isBlank()) return null
        val key = url + "@" + width + "x" + height
        previewCache.get(key)?.let { return it }
        val bitmap = runCatching {
            val real = url.replace("https://cdn.jsdelivr.net/gh/", "https://jsd.onmicrosoft.cn/gh/")
            val connection = java.net.URL(real).openConnection() as java.net.HttpURLConnection
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) NobodyVPN-Browser")
            val bytes = connection.inputStream.use { it.readBytes() }
            val options = android.graphics.BitmapFactory.Options()
            options.inJustDecodeBounds = true
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            var scale = 1
            while (options.outWidth / (scale * 2) >= width && options.outHeight / (scale * 2) >= height) scale *= 2
            options.inJustDecodeBounds = false
            options.inSampleSize = scale
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }.getOrNull()
        if (bitmap != null) previewCache.put(key, bitmap)
        return bitmap
    }

    private fun compose(html: String, css: String): String {
        if (css.isBlank()) return html
        val style = "<style id=\"nb_theme_css\">" + css + "</style>"
        val headEnd = html.indexOf("</head>", ignoreCase = true)
        if (headEnd >= 0) return html.substring(0, headEnd) + style + html.substring(headEnd)
        val headStart = html.indexOf("<head", ignoreCase = true)
        if (headStart >= 0) {
            val close = html.indexOf('>', headStart)
            if (close > 0) return html.substring(0, close + 1) + style + html.substring(close + 1)
        }
        return style + html
    }
}