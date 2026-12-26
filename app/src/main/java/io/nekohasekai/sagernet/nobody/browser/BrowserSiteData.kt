package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage

object SitePerms {

    const val LOCATION = "location"
    const val CAMERA = "camera"
    const val MIC = "mic"
    const val NOTIFY = "notify"
    const val EMBED = "embed"
    const val MOTION = "motion"
    const val NFC = "nfc"
    const val USB = "usb"
    const val SERIAL = "serial"
    const val FILE_EDIT = "file_edit"
    const val CLIPBOARD = "clipboard"
    const val VR = "vr"
    const val AR = "ar"
    const val USAGE = "usage"

    const val ASK = "ask"
    const val ALLOW = "allow"
    const val DENY = "deny"

    val keys = listOf(
        LOCATION, CAMERA, MIC, NOTIFY, EMBED, MOTION, NFC, USB,
        SERIAL, FILE_EDIT, CLIPBOARD, VR, AR, USAGE,
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences("nobody_site_perms_v1", Context.MODE_PRIVATE)

    fun get(context: Context, key: String): String {
        val fallback = if (key == MOTION || key == EMBED) ASK else ASK
        return prefs(context).getString("g_$key", fallback) ?: fallback
    }

    fun set(context: Context, key: String, value: String) {
        prefs(context).edit().putString("g_$key", value).apply()
    }

    fun getFor(context: Context, key: String, host: String): String {
        val site = prefs(context).getString("s_" + host + "_" + key, null)
        return site ?: get(context, key)
    }

    fun setFor(context: Context, key: String, host: String, value: String) {
        prefs(context).edit().putString("s_" + host + "_" + key, value).apply()
    }

    fun label(context: Context, value: String): String = when (value) {
        ALLOW -> "允许"
        DENY -> "不允许"
        else -> "先询问"
    }
}

object BrowserSiteData {

    data class Site(
        val host: String,
        val cookies: Int,
        val size: Long,
        val secure: Boolean,
    )

    fun list(): List<Site> {
        val map = LinkedHashMap<String, Site>()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) runCatching {
            val storage = WebStorage.getInstance()
            val origins = storage.origins ?: emptyMap<String, WebStorage.Origin>()
            for ((origin, info) in origins) {
                val host = runCatching { android.net.Uri.parse(origin).host ?: origin }.getOrElse { origin }
                val cookies = countCookies(origin)
                val size = runCatching { info.quota }.getOrElse { 0L }
                map[host] = Site(host, cookies, size, origin.startsWith("https"))
            }
        }
        runCatching {
            val known = HashSet<String>()
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val storage = WebStorage.getInstance()
                storage.origins?.keys?.forEach { origin ->
                    runCatching { android.net.Uri.parse(origin).host }.getOrNull()?.let { known.add(it) }
                }
            }
            BrowserStore.history().forEach { entry ->
                runCatching { android.net.Uri.parse(entry.url).host }.getOrNull()?.let { known.add(it) }
            }
            known.addAll(SiteOptions.hosts(io.nekohasekai.sagernet.ktx.app))
            for (host in known) {
                if (map.containsKey(host)) continue
                val cookies = countCookies("https://$host")
                if (cookies > 0 || SiteOptions.lastVisit(io.nekohasekai.sagernet.ktx.app, host) > 0L) {
                    map[host] = Site(host, cookies, 0L, true)
                }
            }
        }
        return map.values.sortedBy { it.host }
    }

    private fun countCookies(origin: String): Int {
        val raw = runCatching { CookieManager.getInstance().getCookie(origin) }.getOrNull()
        if (raw.isNullOrBlank()) return 0
        return raw.split(";").count { it.isNotBlank() }
    }

    fun clear(host: String) {
        runCatching {
            val manager = CookieManager.getInstance()
            for (scheme in listOf("https", "http")) {
                val raw = manager.getCookie("$scheme://$host") ?: continue
                for (part in raw.split(";")) {
                    val name = part.substringBefore("=").trim()
                    if (name.isEmpty()) continue
                    manager.setCookie("$scheme://$host", "$name=; Max-Age=0; Path=/")
                }
            }
            manager.flush()
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) runCatching {
            val storage = WebStorage.getInstance()
            val origins = storage.origins?.keys ?: emptySet<String>()
            for (origin in origins.toList()) {
                val h = runCatching { android.net.Uri.parse(origin).host }.getOrNull()
                if (h == host) storage.deleteOrigin(origin)
            }
        }
        runCatching {
            android.webkit.WebViewDatabase.getInstance(
                io.nekohasekai.sagernet.SagerNet.application
            ).clearFormData()
        }
    }

    fun format(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024 && index < units.size - 1) {
            value /= 1024
            index++
        }
        return if (index == 0) "${bytes} B" else String.format(java.util.Locale.getDefault(), "%.1f %s", value, units[index])
    }
}
object SiteOptions {

    private fun prefs(context: android.content.Context) =
        context.getSharedPreferences("nobody_site_options_v1", android.content.Context.MODE_PRIVATE)

    private fun key(host: String, name: String) = host.lowercase() + "|" + name

    fun zoom(context: android.content.Context, host: String): Int =
        prefs(context).getInt(key(host, "zoom"), 0)

    fun setZoom(context: android.content.Context, host: String, value: Int) {
        prefs(context).edit().putInt(key(host, "zoom"), value.coerceIn(0, 200)).apply()
    }

    fun desktop(context: android.content.Context, host: String): Boolean =
        prefs(context).getBoolean(key(host, "desktop"), false)

    fun setDesktop(context: android.content.Context, host: String, value: Boolean) {
        prefs(context).edit().putBoolean(key(host, "desktop"), value).apply()
    }

    fun adblock(context: android.content.Context, host: String): Boolean =
        prefs(context).getBoolean(key(host, "adblock"), true)

    fun setAdblock(context: android.content.Context, host: String, value: Boolean) {
        prefs(context).edit().putBoolean(key(host, "adblock"), value).apply()
    }

    fun images(context: android.content.Context, host: String): Boolean =
        prefs(context).getBoolean(key(host, "images"), true)

    fun setImages(context: android.content.Context, host: String, value: Boolean) {
        prefs(context).edit().putBoolean(key(host, "images"), value).apply()
    }

    fun lastVisit(context: android.content.Context, host: String): Long =
        prefs(context).getLong(key(host, "last"), 0L)

    fun hosts(context: android.content.Context): List<String> =
        prefs(context).all.keys.mapNotNull { it.substringBefore('|').takeIf { host -> host.isNotBlank() } }
            .distinct()
            .take(BrowserLimits.SITE_HOSTS)

    fun remove(context: android.content.Context, host: String) {
        val all = prefs(context).all
        val editor = prefs(context).edit()
        for (key in all.keys) {
            if (key.startsWith(host.lowercase() + "|")) editor.remove(key)
        }
        editor.apply()
    }

    fun touchVisit(context: android.content.Context, host: String) {
        if (host.isBlank()) return
        prefs(context).edit().putLong(key(host, "last"), System.currentTimeMillis()).apply()
    }
}
