package io.nekohasekai.sagernet.nobody.browser

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import io.nekohasekai.sagernet.nobody.core.NbFmt

data class OriginUsage(val origin: String, val usage: Long)

object BrowserPrivacyStats {

    fun hostOf(url: String): String = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")

    fun cookieBytes(url: String): Long {
        if (url.isBlank()) return 0
        val raw = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()
        return raw.toByteArray().size.toLong()
    }

    fun cookieCount(url: String): Int {
        if (url.isBlank()) return 0
        val raw = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()
        if (raw.isBlank()) return 0
        return raw.split(";").count { it.contains("=") }
    }

    fun loadOrigins(onDone: (List<OriginUsage>) -> Unit) {
        runCatching {
            WebStorage.getInstance().getOrigins { origins ->
                val list = ArrayList<OriginUsage>()
                val map = origins as? Map<*, *>
                if (map != null) {
                    for (entry in map.entries) {
                        val origin = entry.key as? String ?: continue
                        if (origin.isBlank()) continue
                        val value = entry.value as? WebStorage.Origin
                        list.add(OriginUsage(origin, value?.usage ?: 0L))
                    }
                }
                list.sortByDescending { it.usage }
                onDone(list)
            }
        }.onFailure { onDone(emptyList()) }
    }

    fun usageOf(list: List<OriginUsage>, host: String): Long {
        if (host.isBlank()) return 0
        var total = 0L
        for (item in list) {
            if (item.origin.contains(host)) total += item.usage
        }
        return total
    }

    fun clearOrigin(host: String, onDone: () -> Unit) {
        if (host.isBlank()) {
            onDone()
            return
        }
        loadOrigins { list ->
            for (item in list) {
                if (item.origin.contains(host)) {
                    runCatching { WebStorage.getInstance().deleteOrigin(item.origin) }
                }
            }
            onDone()
        }
    }

    fun clearAllCookies() {
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
    }

    fun thirdParties(host: String, limit: Int = 12): List<Pair<String, Int>> {
        val base = host.removePrefix("www.")
        return AdBlockStats.topHosts(40)
            .filter { it.first.removePrefix("www.") != base }
            .take(limit)
    }

    fun summary(host: String): String {
        val cookies = cookieCountOf(host)
        val blocked = AdBlockStats.total()
        return "Cookie " + cookies + " 条 · 拦截 " + blocked + " 次"
    }

    private fun cookieCountOf(host: String): Int {
        if (host.isBlank()) return 0
        return cookieCount("https://" + host + "/")
    }

    fun human(bytes: Long): String = NbFmt.size(bytes)
}