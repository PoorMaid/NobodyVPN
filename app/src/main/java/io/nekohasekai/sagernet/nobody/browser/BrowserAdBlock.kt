package io.nekohasekai.sagernet.nobody.browser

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

    fun shouldBlock(host: String, path: String): Boolean {
        if (RuleEngine.ready && RuleEngine.shouldBlockUrl("https://" + host + path)) return true
        val lower = host.lowercase()
        if (hosts.contains(lower)) return true
        if (hosts.any { lower.endsWith("." + it) }) return true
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
        val base = "(function(){var s=document.getElementById('nb-adblock');" +
            "if(!s){s=document.createElement('style');s.id='nb-adblock';" +
            "(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=\"" + CSS.replace("\"", "\\\"") + "\";return 'ok';})()"
        val extra = RuleEngine.cosmeticScript()
        return if (extra.isBlank()) base else base + ";" + extra
    }
}