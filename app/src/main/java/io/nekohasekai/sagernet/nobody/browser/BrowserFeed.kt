package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import java.io.File

object BrowserFeed {

    const val OWNER = "PoorMaid"
    const val REPO = "NobodyVPN"
    const val BRANCH = "main"
    const val DIR = "feed"

    data class Mirror(val label: String, val url: String, val domestic: Boolean)

    private fun raw(name: String) = "https://raw.githubusercontent.com/$OWNER/$REPO/$BRANCH/$DIR/$name"

    private fun cdn(name: String, host: String) = "https://$host/gh/$OWNER/$REPO@$BRANCH/$DIR/$name"

    fun mirrors(name: String): List<Mirror> {
        val path = raw(name)
        return listOf(
            Mirror("自有源 · jsDelivr 国内", cdn(name, "jsd.onmicrosoft.cn"), true),
            Mirror("自有源 · jsDelivr 主线", cdn(name, "cdn.jsdelivr.net"), true),
            Mirror("自有源 · jsDelivr 亚太", cdn(name, "gcore.jsdelivr.net"), true),
            Mirror("自有源 · jsDelivr 国际", cdn(name, "fastly.jsdelivr.net"), true),
            Mirror("自有源 · gh-proxy", "https://gh-proxy.com/" + path, true),
            Mirror("自有源 · GitHub 直连", path, false),
        )
    }

    fun urls(name: String): List<String> = mirrors(name).map { it.url }

    fun label(url: String, name: String): String =
        mirrors(name).firstOrNull { it.url == url }?.label ?: "自定义源"

    private fun cacheFile(context: Context, name: String): File {
        val dir = File(context.filesDir, "feed_cache")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, name)
    }

    fun cached(context: Context, name: String): String? {
        val file = cacheFile(context, name)
        if (!file.exists()) return null
        return runCatching { file.readText() }.getOrNull()
    }

    fun fetch(context: Context, name: String, timeoutMs: Int = 7000): Pair<String, String>? {
        for (mirror in mirrors(name)) {
            val text = runCatching { BrowserMedia.fetchText(mirror.url, timeoutMs) }.getOrNull()
            if (text.isNullOrBlank() || !text.trimStart().startsWith("{")) continue
            runCatching { cacheFile(context, name).writeText(text) }
            return text to mirror.label
        }
        val cached = cached(context, name)
        return if (cached.isNullOrBlank()) null else cached to "本地缓存"
    }
}