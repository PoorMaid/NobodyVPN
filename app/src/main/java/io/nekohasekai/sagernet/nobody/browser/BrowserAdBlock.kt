package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

object AdBlockStats {

    private const val HOST_LIMIT = 200

    @Volatile private var count = -1

    @Volatile private var bytes = -1L

    @Volatile private var hostsLoaded = false

    private val hostCounts = java.util.concurrent.ConcurrentHashMap<String, Int>()

    private fun ensure() {
        if (count < 0) count = BrowserStore.adblockCount
        if (bytes < 0) bytes = BrowserStore.adblockBytes
        if (!hostsLoaded) loadHosts()
    }

    private fun loadHosts() {
        hostsLoaded = true
        val raw = BrowserStore.adblockHosts
        if (raw.isBlank()) return
        for (part in raw.split(';')) {
            val index = part.lastIndexOf('=')
            if (index <= 0) continue
            val host = part.substring(0, index)
            val value = part.substring(index + 1).toIntOrNull() ?: continue
            if (host.isNotBlank() && value > 0) hostCounts[host] = value
        }
    }

    fun hit(weight: Long) {
        ensure()
        count += 1
        bytes += weight
    }

    fun hitHost(host: String) {
        if (host.isBlank()) return
        if (!hostsLoaded) ensure()
        val key = host.lowercase()
        val current = hostCounts[key]
        if (current == null && hostCounts.size >= HOST_LIMIT) return
        hostCounts[key] = (current ?: 0) + 1
    }

    fun hostCount(host: String): Int {
        if (!hostsLoaded) ensure()
        return hostCounts[host.lowercase()] ?: 0
    }

    fun hostTotal(): Int {
        if (!hostsLoaded) ensure()
        return hostCounts.values.sum()
    }

    fun topHosts(limit: Int = 5): List<Pair<String, Int>> {
        if (!hostsLoaded) ensure()
        return hostCounts.entries.sortedByDescending { it.value }.take(limit).map { it.key to it.value }
    }

    fun total(): Int {
        ensure()
        return count
    }

    fun saved(): Long {
        ensure()
        return bytes
    }

    fun flush() {
        if (count < 0) return
        BrowserStore.adblockCount = count
        BrowserStore.adblockBytes = bytes
        if (hostsLoaded) {
            val builder = StringBuilder()
            for ((host, value) in hostCounts) {
                if (value <= 0) continue
                if (builder.isNotEmpty()) builder.append(';')
                builder.append(host).append('=').append(value)
            }
            BrowserStore.adblockHosts = builder.toString()
        }
    }

    fun reset() {
        count = 0
        bytes = 0L
        hostCounts.clear()
        hostsLoaded = true
        BrowserStore.adblockCount = 0
        BrowserStore.adblockBytes = 0L
        BrowserStore.adblockHosts = ""
    }

    fun weightOf(url: String): Long {
        val lower = url.lowercase().substringBefore('?')
        return when {
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") ||
                lower.endsWith(".gif") || lower.endsWith(".webp") -> 18 * 1024L
            lower.endsWith(".js") -> 32 * 1024L
            lower.endsWith(".css") -> 8 * 1024L
            lower.endsWith(".mp4") || lower.endsWith(".m3u8") -> 512 * 1024L
            else -> 6 * 1024L
        }
    }

    fun text(): String {
        val size = saved()
        val human = when {
            size >= 1024 * 1024 -> String.format(java.util.Locale.getDefault(), "%.1f MB", size / 1048576.0)
            size >= 1024 -> (size / 1024).toString() + " KB"
            else -> size.toString() + " B"
        }
        return "已拦截 " + total() + " 个请求，约省下 " + human
    }
}

object BrowserAdBlock {

    val hosts: Set<String> = setOf(
        "doubleclick.net",
        "googleadservices.com",
        "googlesyndication.com",
        "googletagmanager.com",
        "googletagservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "pos.baidu.com",
        "cpro.baidu.com",
        "cbjs.baidu.com",
        "dup.baidustatic.com",
        "tanx.com",
        "alimama.com",
        "mmstat.com",
        "tanxlog.com",
        "umeng.com",
        "cnzz.com",
        "51.la",
        "hm.baidu.com",
        "admaster.com.cn",
        "adnxs.com",
        "adsrvr.org",
        "criteo.com",
        "criteo.net",
        "taboola.com",
        "outbrain.com",
        "moatads.com",
        "scorecardresearch.com",
        "quantserve.com",
        "zedo.com",
        "adcolony.com",
        "applovin.com",
        "unityads.unity3d.com",
        "inmobi.com",
        "mopub.com",
        "chartboost.com",
        "vungle.com",
        "ironsrc.com",
        "supersonicads.com",
        "adform.net",
        "smartadserver.com",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "casalemedia.com",
        "360.cn.cdn",
        "gdt.qq.com",
        "e.qq.com",
        "pingjs.qq.com",
        "adx.360.cn",
        "show.360.com",
        "union.360.cn",
    )

    private val markers = listOf(
        "/ad/",
        "/ads/",
        "/advert",
        "/banner/",
        "/popunder",
        "/pop.js",
        "adserver",
        "adsense",
    )

    private val suffixSet: Set<String> = hosts.mapTo(HashSet(hosts.size * 2)) { "." + it }

    fun shouldBlock(host: String, path: String): Boolean {
        if (RuleEngine.ready && RuleEngine.shouldBlockUrl("https://" + host + path)) return true
        if (!BrowserStore.adblockBuiltin) return false
        val lower = host.lowercase()
        if (hosts.contains(lower)) return true
        var dot = lower.indexOf('.')
        while (dot >= 0) {
            if (suffixSet.contains(lower.substring(dot))) return true
            dot = lower.indexOf('.', dot + 1)
        }
        val p = path.lowercase()
        return markers.any { p.contains(it) }
    }

    const val CSS =
        "[id^='ad-'],[id^='ads-'],[id^='google_ads'],[id*='div-gpt-ad']," +
            "[class*='ad-banner'],[class*='adsbygoogle'],[class*='advertisement']," +
            "[class*='ad-container'],[class*='ad-wrapper'],[class*='ad-slot']," +
            "[class*='sponsor'],[class*='popup-ad'],[id*='taboola'],[class*='taboola']," +
            "[id*='BAIDU_SSP'],[class*='ec_ad'],[class*='gg-ads']" +
            "{display:none!important;height:0!important;width:0!important;overflow:hidden!important}"

    fun script(): String {
        val base = if (!BrowserStore.adblockBuiltin) "''" else "(function(){var s=document.getElementById('nb-adblock');" +
            "if(!s){s=document.createElement('style');s.id='nb-adblock';" +
            "(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=\"" + CSS.replace("\"", "\\\"") + "\";return 'ok';})()"
        val extra = RuleEngine.cosmeticScript()
        return if (extra.isBlank()) base else base + ";" + extra
    }
}