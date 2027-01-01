package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.SearchEngine

import android.net.Uri

object BrowserUrl {

    data class Target(val url: String, val searched: Boolean, val local: Boolean)

    private val KNOWN_SCHEMES = listOf(
        "http://", "https://", "file://", "content://", "about:", "javascript:", "data:", "blob:", "ftp://",
    )

    private val COMMON_TLDS = listOf(
        "com", "cn", "net", "org", "io", "dev", "app", "me", "co", "xyz", "top", "info", "site", "online",
        "cc", "tv", "gov", "edu", "mil", "pro", "vip", "club", "shop", "store", "tech", "ai", "so", "hk",
        "tw", "jp", "kr", "us", "uk", "de", "fr", "ru", "in", "au", "ca", "sg", "my", "th", "vn", "ph",
    )

    private val RETRY_CODES = setOf(-2, -6, -8, -9, -101, -104, -105, -106)

    fun hasScheme(text: String): Boolean {
        val lower = text.lowercase()
        return KNOWN_SCHEMES.any { lower.startsWith(it) }
    }

    fun isLocalPath(text: String): Boolean {
        if (text.startsWith("/")) return true
        if (text.startsWith("~/")) return true
        if (text.startsWith("storage/") || text.startsWith("sdcard/")) return true
        if (text.length > 2 && text[1] == ':' && (text[2] == '\\' || text[2] == '/')) return true
        return false
    }

    fun isPrivateHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local")) return true
        if (host == "::1") return true
        val parts = host.split(".")
        if (parts.size == 4 && parts.all { it.toIntOrNull() != null }) return true
        return false
    }

    fun hostOf(url: String): String = runCatching { Uri.parse(url).host ?: "" }.getOrDefault("")

    fun looksLikeHost(text: String): Boolean {
        if (text.contains(" ")) return false
        if (text.any { it.code in 0x4E00..0x9FFF || it == '。' }) return false
        if (!text.contains(".")) return false
        val host = text.substringBefore("/").substringBefore("?").substringBefore("#").substringBefore(":")
        if (host.isBlank()) return false
        val tld = host.substringAfterLast(".").lowercase()
        if (tld.isBlank()) return false
        if (tld in COMMON_TLDS) return true
        return host.count { it == '.' } >= 2
    }

    fun withWww(url: String): String? {
        if (!url.startsWith("http")) return null
        val host = hostOf(url)
        if (host.isBlank() || host.startsWith("www.")) return null
        if (isPrivateHost(host)) return null
        if (host.count { it == '.' } != 1) return null
        val rebuilt = url.replaceFirst("://" + host, "://www." + host)
        return if (rebuilt == url) null else rebuilt
    }

    fun fileUrl(path: String): String {
        val clean = path.removePrefix("file://")
        val normalized = if (clean.startsWith("/")) clean else "/" + clean
        return "file://" + Uri.encode(normalized, "/")
    }

    fun shouldRetryWithWww(errorCode: Int): Boolean = errorCode in RETRY_CODES

    fun normalize(text: String, engine: SearchEngine): Target {
        val raw = text.trim()
        if (raw.isEmpty()) return Target("", false, false)
        if (hasScheme(raw)) return Target(raw, false, raw.startsWith("file://"))
        if (isLocalPath(raw)) return Target(fileUrl(raw), false, true)
        if (looksLikeHost(raw)) return Target("https://" + raw, false, false)
        return Target(engine.template.replace("%s", Uri.encode(raw)), true, false)
    }
}
