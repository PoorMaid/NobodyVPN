package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserLimits
import io.nekohasekai.sagernet.nobody.data.BrowserStore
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
    const val LINK_APP = "link_app"
    const val POPUP = "popup"

    const val ASK = "ask"
    const val ALLOW = "allow"
    const val DENY = "deny"

    val keys = listOf(
        LOCATION, CAMERA, MIC, NOTIFY, EMBED, MOTION, NFC, USB,
        SERIAL, FILE_EDIT, CLIPBOARD, VR, AR, USAGE, LINK_APP, POPUP,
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

    fun nameOf(key: String): String = when (key) {
        LOCATION -> "定位"
        CAMERA -> "相机"
        MIC -> "麦克风"
        NOTIFY -> "通知"
        EMBED -> "内嵌框架"
        MOTION -> "动作传感器"
        NFC -> "NFC"
        USB -> "USB 设备"
        SERIAL -> "串口"
        FILE_EDIT -> "文件编辑"
        CLIPBOARD -> "剪贴板"
        VR -> "VR 设备"
        AR -> "AR 设备"
        USAGE -> "使用统计"
        LINK_APP -> "打开外部应用"
        POPUP -> "弹出窗口"
        else -> key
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
        runCatching {
            val context = io.nekohasekai.sagernet.ktx.app
            val known = LinkedHashSet<String>()
            fun addUrl(url: String) {
                runCatching { android.net.Uri.parse(url).host }.getOrNull()?.let { if (it.isNotBlank()) known.add(it) }
            }
            BrowserStore.history().forEach { addUrl(it.url) }
            BrowserStore.bookmarks().forEach { addUrl(it.url) }
            BrowserStore.quick().forEach { addUrl(it.url) }
            known.addAll(SiteOptions.hosts(context))
            for (host in known) {
                val cookies = countCookies("https://$host")
                val visited = SiteOptions.lastVisit(context, host)
                if (cookies > 0 || visited > 0L) map[host] = Site(host, cookies, 0L, true)
            }
        }
        return map.values.sortedBy { it.host }
    }

    fun hostSet(): List<String> {
        val known = LinkedHashSet<String>()
        fun addUrl(url: String) {
            runCatching { android.net.Uri.parse(url).host }.getOrNull()?.let { if (it.isNotBlank()) known.add(it) }
        }
        BrowserStore.history().forEach { addUrl(it.url) }
        BrowserStore.bookmarks().forEach { addUrl(it.url) }
        BrowserStore.quick().forEach { addUrl(it.url) }
        runCatching { known.addAll(SiteOptions.hosts(io.nekohasekai.sagernet.ktx.app)) }
        return known.toList()
    }

    fun details(): List<Site> {
        val out = ArrayList<Site>()
        val storage = WebStorage.getInstance()
        for (host in hostSet()) {
            val origin = "https://" + host
            val cookies = countCookies(origin)
            var size = 0L
            try {
                val method = WebStorage::class.java.getMethod("getUsageForOrigin", String::class.java)
                val value = method.invoke(storage, origin)
                size = (value as? Long) ?: 0L
            } catch (e: Throwable) {
                size = 0L
            }
            if (cookies == 0 && size == 0L) continue
            val site = Site(host, cookies, size, true)
            out.add(site)
        }
        out.sortWith(Comparator { a, b ->
            val left = a.cookies.toLong() * 4096L + a.size
            val right = b.cookies.toLong() * 4096L + b.size
            right.compareTo(left)
        })
        return out
    }

    fun cookiePairs(origin: String): List<Pair<String, String>> {
        val raw = runCatching { CookieManager.getInstance().getCookie(origin) }.getOrNull()
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<Pair<String, String>>()
        for (part in raw.split(";")) {
            val item = part.trim()
            if (item.isEmpty()) continue
            val name = item.substringBefore("=").trim()
            if (name.isEmpty()) continue
            out.add(name to item.substringAfter("=", ""))
        }
        return out
    }

    fun writeCookie(origin: String, name: String, value: String) {
        runCatching {
            val manager = CookieManager.getInstance()
            manager.setCookie(origin, name + "=" + value + "; Path=/")
            manager.flush()
        }
    }

    fun dropCookie(origin: String, name: String) {
        runCatching {
            val manager = CookieManager.getInstance()
            manager.setCookie(origin, name + "=; Max-Age=0; Path=/")
            manager.flush()
        }
    }

    fun clearStorage(host: String) {
        runCatching {
            val storage = WebStorage.getInstance()
            storage.deleteOrigin("https://" + host)
            storage.deleteOrigin("http://" + host)
            storage.deleteOrigin("https://www." + host)
            storage.deleteOrigin("http://www." + host)
        }
        runCatching {
            android.webkit.WebViewDatabase.getInstance(io.nekohasekai.sagernet.SagerNet.application).clearFormData()
        }
    }

    fun clearAllCookies() {
        runCatching {
            val manager = CookieManager.getInstance()
            manager.removeAllCookies(null)
            manager.flush()
        }
    }

    fun clearAllStorage() {
        runCatching { WebStorage.getInstance().deleteAllData() }
        runCatching {
            android.webkit.WebViewDatabase.getInstance(io.nekohasekai.sagernet.SagerNet.application).clearFormData()
        }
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
        runCatching {
            val storage = WebStorage.getInstance()
            storage.deleteOrigin("https://" + host)
            storage.deleteOrigin("http://" + host)
            storage.deleteOrigin("https://www." + host)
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

    fun bool(context: android.content.Context, host: String, name: String, fallback: Boolean): Boolean =
        prefs(context).getBoolean(key(host, name), fallback)

    fun setBool(context: android.content.Context, host: String, name: String, value: Boolean) {
        prefs(context).edit().putBoolean(key(host, name), value).apply()
    }

    fun text(context: android.content.Context, host: String, name: String): String =
        prefs(context).getString(key(host, name), "") ?: ""

    fun setText(context: android.content.Context, host: String, name: String, value: String) {
        prefs(context).edit().putString(key(host, name), value).apply()
    }

    fun script(context: android.content.Context, host: String): Boolean = bool(context, host, "js", true)

    fun setScript(context: android.content.Context, host: String, value: Boolean) = setBool(context, host, "js", value)

    fun cookies(context: android.content.Context, host: String): Boolean = bool(context, host, "cookie", true)

    fun setCookies(context: android.content.Context, host: String, value: Boolean) = setBool(context, host, "cookie", value)

    fun popup(context: android.content.Context, host: String): Boolean = bool(context, host, "popup", true)

    fun setPopup(context: android.content.Context, host: String, value: Boolean) = setBool(context, host, "popup", value)

    fun redirect(context: android.content.Context, host: String): Boolean = bool(context, host, "redirect", true)

    fun setRedirect(context: android.content.Context, host: String, value: Boolean) = setBool(context, host, "redirect", value)

    fun openApp(context: android.content.Context, host: String): Boolean = bool(context, host, "openapp", false)

    fun setOpenApp(context: android.content.Context, host: String, value: Boolean) = setBool(context, host, "openapp", value)

    fun backKeep(context: android.content.Context, host: String): Boolean = bool(context, host, "backkeep", true)

    fun setBackKeep(context: android.content.Context, host: String, value: Boolean) = setBool(context, host, "backkeep", value)

    fun ua(context: android.content.Context, host: String): String = text(context, host, "ua")

    fun setUa(context: android.content.Context, host: String, value: String) = setText(context, host, "ua", value)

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

    fun exportMap(context: android.content.Context): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        prefs(context).all.forEach { (key, value) ->
            when (value) {
                is String -> out[key] = "s:" + value
                is Boolean -> out[key] = "b:" + value
                is Int -> out[key] = "i:" + value
                is Long -> out[key] = "l:" + value
                is Float -> out[key] = "f:" + value
            }
        }
        return out
    }

    fun importMap(context: android.content.Context, map: Map<String, String>, overwrite: Boolean): Int {
        val editor = prefs(context).edit()
        var count = 0
        map.forEach { (key, raw) ->
            if (!overwrite && prefs(context).contains(key)) return@forEach
            val value = raw.substringAfter(":", "")
            when {
                raw.startsWith("s:") -> editor.putString(key, value)
                raw.startsWith("b:") -> editor.putBoolean(key, value.toBoolean())
                raw.startsWith("i:") -> value.toIntOrNull()?.let { editor.putInt(key, it) }
                raw.startsWith("l:") -> value.toLongOrNull()?.let { editor.putLong(key, it) }
                raw.startsWith("f:") -> value.toFloatOrNull()?.let { editor.putFloat(key, it) }
                else -> return@forEach
            }
            count++
        }
        editor.apply()
        return count
    }

    fun clearAll(context: android.content.Context) {
        prefs(context).edit().clear().apply()
    }
}
