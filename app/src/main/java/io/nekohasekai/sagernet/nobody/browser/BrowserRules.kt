package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.os.Handler
import android.os.Looper
import io.nekohasekai.sagernet.ktx.app
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class RuleSource(
    val id: String,
    val name: String,
    val desc: String,
    val url: String,
    val enabled: Boolean = true,
    val count: Int = 0,
    val at: Long = 0L,
    val custom: Boolean = false,
)

class CompiledRules(
    val suffixes: Set<String>,
    val wildcards: List<String>,
    val exceptions: Set<String>,
    val exceptionWildcards: List<String>,
    val cosmetic: String,
    val total: Int,
    val wildIndex: Map<String, List<WildPattern>> = emptyMap(),
    val genericWild: List<WildPattern> = emptyList(),
    val exceptionIndex: Map<String, List<WildPattern>> = emptyMap(),
    val genericException: List<WildPattern> = emptyList(),
)

class WildPattern(pattern: String) {

    private val raw = pattern
    private val parts: Array<String>
    val hostKey: String?
    val text: String get() = raw

    init {
        var body = pattern
        if (body.startsWith("||")) body = body.substring(2)
        parts = body.split('*').filter { it.isNotEmpty() }.toTypedArray()
        hostKey = if (pattern.startsWith("||")) {
            val end = body.indexOfFirst { it == '^' || it == '/' || it == '|' }
            val domain = (if (end >= 0) body.substring(0, end) else body).trim().lowercase()
            if (domain.contains('.')) domain else null
        } else {
            null
        }
    }

    fun matches(url: String): Boolean {
        if (raw.startsWith("|") && !raw.startsWith("||")) {
            val literal = raw.substring(1).trimEnd('|').lowercase()
            return literal.isNotEmpty() && url.startsWith(literal)
        }
        if (parts.isEmpty()) return false
        var index = 0
        for (part in parts) {
            val found = url.indexOf(part, index)
            if (found < 0) return false
            index = found + part.length
        }
        return true
    }
}

object RuleStore {

    private const val PREF = "nobody_browser_rules"
    private const val KEY_SOURCES = "sources"
    private const val KEY_CUSTOM = "custom"
    private const val KEY_BOOTSTRAP = "bootstrap"
    private const val MAX_FILE = 8 * 1024 * 1024

    val builtIn: List<RuleSource> = listOf(
        RuleSource("easylist", "EasyList", "国际主规则，最通用的广告拦截列表", "https://easylist-downloads.adblockplus.org/easylist.txt", true),
        RuleSource("easylist_china", "EasyList China", "中文站点专用主规则，国内网站必备", "https://easylist-downloads.adblockplus.org/easylistchina.txt", true),
        RuleSource("cjx_annoyance", "CJX's Annoyance List", "中文站点的牛皮癣、浮层、推广位清理", "https://raw.githubusercontent.com/cjx82630/cjxlist/master/cjx-annoyance.txt", true),
        RuleSource("easylist_privacy", "EasyList Privacy", "拦统计、追踪、点击埋点等隐私脚本", "https://easylist-downloads.adblockplus.org/easyprivacy.txt", true),
        RuleSource("easylist_warning", "EasyList Warning Removal", "去掉「请关闭广告拦截器」这类提示", "https://filters.adtidy.org/extension/ublock/filters/4.txt", true),
        RuleSource("ad_filter_j", "Ad Filter J", "400+ 规则，小巧精悍，日常够用", "https://raw.githubusercontent.com/jk278/Ad-J/main/Ad-J.txt", true),
        RuleSource("no_app_download", "去除 APP 下载提醒", "800+ 规则，专治「打开 APP 阅读全文」", "https://raw.githubusercontent.com/Noyllopa/NoAppDownload/master/NoAppDownload.txt", true),
        RuleSource("lightweight", "轻量广告拦截规则", "5K+ 规则，多数大型规则的上游", "https://raw.githubusercontent.com/damengzhu/banad/main/jiekouAD.txt", true),
        RuleSource("watermark", "网页水印过滤", "100+ 规则，过滤图片与文字水印", "https://raw.githubusercontent.com/runningcheese/RunningCheese-Firefox/master/Restore/Adblock_Watermark.txt", false),
        RuleSource("adguard_mobile", "AdGuard Mobile", "8K+ 规则，专治手机端广告", "https://filters.adtidy.org/extension/ublock/filters/11.txt", false),
        RuleSource("adguard_cookie", "AdGuard Cookie 提示", "20K+ 规则，压掉 Cookie 与订阅弹窗", "https://filters.adtidy.org/extension/ublock/filters/18.txt", false),
        RuleSource("adrules_lite", "AdRules 精简版", "34K+ 规则，国内站点适配好", "https://raw.githubusercontent.com/Cats-Team/AdRules/main/adblock_lite.txt", false),
        RuleSource("abp_merge", "ABP Merge", "77K+ 规则，多份规则合并", "https://raw.githubusercontent.com/damengzhu/abpmerge/main/abpmerge.txt", false),
        RuleSource("goodbyeads_dns", "GOODBYEADS DNS", "近 100K 规则，纯域名类，最省电", "https://raw.githubusercontent.com/8680/GOODBYEADS/master/data/rules/dns.txt", false),
        RuleSource("adblock_dns", "AdBlock DNS", "226K+ 规则，最全，但首次解析最慢", "https://raw.githubusercontent.com/217heidai/adblockfilters/main/rules/adblockdns.txt", false),
        RuleSource("goodbyeads_allow", "GOODBYEADS 白名单", "13K+ 规则，专门修正误杀", "https://raw.githubusercontent.com/8680/GOODBYEADS/master/data/rules/allow.txt", false),
        RuleSource("anti_adblock", "反广告拦截屏蔽", "近 2K 规则，解除「请关闭拦截器」", "https://easylist-downloads.adblockplus.org/antiadblockfilters.txt", false),
        RuleSource("adblock_other", "去广告规则其他部分", "近 9K 规则，补漏用", "https://raw.githubusercontent.com/lingeringsound/adblock_auto/main/base/%E5%85%B6%E4%BB%96.prop", false),
        RuleSource("mixed_lite", "混合规则精简版", "近 60K 规则，覆盖面广", "https://raw.githubusercontent.com/lingeringsound/adblock_auto/main/Rules/adblock_auto_lite.txt", false),
        RuleSource("no_cookie", "不关注 Cookie", "24K+ 规则，几乎全是元素隐藏", "https://www.i-dont-care-about-cookies.eu/abp/", false),
    )

    private fun prefs() = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    private fun directory(): File {
        val dir = File(app.filesDir, "browser_rules")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun fileOf(id: String): File = File(directory(), id + ".txt")

    fun read(id: String): String = runCatching {
        val file = fileOf(id)
        if (!file.exists()) return ""
        if (file.length() > MAX_FILE) file.readText().take(MAX_FILE) else file.readText()
    }.getOrElse { "" }

    fun write(id: String, text: String): Boolean = runCatching {
        fileOf(id).writeText(text)
        true
    }.getOrElse { false }

    fun sources(): List<RuleSource> {
        val raw = prefs().getString(KEY_SOURCES, null)
        if (raw.isNullOrBlank()) return builtIn
        val parsed = runCatching { parseSources(raw) }.getOrNull()
        if (parsed.isNullOrEmpty()) return builtIn
        val stored = parsed.associateBy { it.id }
        val merged = ArrayList<RuleSource>(builtIn.size + parsed.size)
        for (item in builtIn) {
            val saved = stored[item.id]
            merged.add(
                if (saved == null) item
                else item.copy(enabled = saved.enabled, count = saved.count, at = saved.at)
            )
        }
        for (item in parsed) {
            if (item.custom && builtIn.none { it.id == item.id }) merged.add(item)
        }
        return merged
    }

    fun saveSources(list: List<RuleSource>) {
        val array = JSONArray()
        for (item in list) {
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("enabled", item.enabled)
                    .put("count", item.count)
                    .put("at", item.at)
                    .put("name", item.name)
                    .put("desc", item.desc)
                    .put("url", item.url)
                    .put("custom", item.custom)
            )
        }
        prefs().edit().putString(KEY_SOURCES, array.toString()).apply()
    }

    fun toggle(id: String, enabled: Boolean) {
        saveSources(sources().map { if (it.id == id) it.copy(enabled = enabled) else it })
    }

    fun add(name: String, url: String) {
        val list = sources().toMutableList()
        val id = "custom_" + System.currentTimeMillis()
        list.add(RuleSource(id, name.ifBlank { "自定义规则" }, "手动添加的订阅源", url, true, 0, 0L, true))
        saveSources(list)
    }

    fun remove(id: String) {
        saveSources(sources().filterNot { it.id == id })
        runCatching { fileOf(id).delete() }
    }

    fun custom(): String = prefs().getString(KEY_CUSTOM, "").orEmpty()

    fun setCustom(text: String) {
        prefs().edit().putString(KEY_CUSTOM, text).apply()
    }

    fun bootstrap(): Boolean = prefs().getBoolean(KEY_BOOTSTRAP, false)

    fun markBootstrap() {
        prefs().edit().putBoolean(KEY_BOOTSTRAP, true).apply()
    }

    fun autoAt(): Long = prefs().getLong("rule_auto_at", 0L)

    fun markAuto() {
        prefs().edit().putLong("rule_auto_at", System.currentTimeMillis()).apply()
    }

    fun totalSize(): Long {
        var size = 0L
        for (item in sources()) {
            if (!item.enabled) continue
            size += runCatching { fileOf(item.id).length() }.getOrElse { 0L }
        }
        return size
    }

    private fun parseSources(raw: String): List<RuleSource> {
        val array = JSONArray(raw)
        val list = ArrayList<RuleSource>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id")
            if (id.isBlank()) continue
            list.add(
                RuleSource(
                    id = id,
                    name = item.optString("name", id),
                    desc = item.optString("desc"),
                    url = item.optString("url"),
                    enabled = item.optBoolean("enabled", true),
                    count = item.optInt("count", 0),
                    at = item.optLong("at", 0L),
                    custom = item.optBoolean("custom", false),
                )
            )
        }
        return list
    }
}

object RuleEngine {

    private const val MAX_WILDCARDS = 6000
    private const val MAX_COSMETIC = 4000
    private const val MAX_COSMETIC_LENGTH = 120000

    private val handler = io.nekohasekai.sagernet.nobody.NbUi.handler()

    @Volatile private var data: CompiledRules? = null

    @Volatile private var loading = false

    val ready: Boolean get() = data != null

    val total: Int get() = data?.total ?: 0

    val cosmetic: String get() = data?.cosmetic.orEmpty()

    fun ensureLoaded() {
        if (data != null || loading) return
        reload()
    }

    private val pendingDone = ArrayList<(Int) -> Unit>()

    fun reload(onDone: ((Int) -> Unit)? = null) {
        if (loading) {
            if (onDone != null) synchronized(pendingDone) { pendingDone.add(onDone) }
            return
        }
        loading = true
        io.nekohasekai.sagernet.nobody.core.NbTask.launchRules {
            val result = runCatching { compileAll() }.getOrElse {
                CompiledRules(emptySet(), emptyList(), emptySet(), emptyList(), "", 0)
            }
            data = result
            synchronized(decisionCache) { decisionCache.clear() }
            loading = false
            val waiting = synchronized(pendingDone) {
                val copy = ArrayList(pendingDone)
                pendingDone.clear()
                copy
            }
            handler.post {
                runCatching {
                    onDone?.invoke(result.total)
                    for (callback in waiting) callback(result.total)
                }
            }
        }
    }

    fun bootstrapIfNeeded() {
        if (RuleStore.bootstrap()) return
        RuleStore.markBootstrap()
        io.nekohasekai.sagernet.nobody.core.NbTask.launchRules {
            var changed = false
            for (item in RuleStore.sources()) {
                if (!item.enabled) continue
                if (RuleStore.read(item.id).isNotBlank()) continue
                val text = runCatching { BrowserMedia.fetchText(item.url, 20000) }.getOrNull()
                if (text.isNullOrBlank()) continue
                if (RuleStore.write(item.id, text)) {
                    updateMeta(item.id, text)
                    changed = true
                }
            }
            if (changed) reload()
        }
    }

    fun autoUpdateIfDue() {
        val days = BrowserStore.ruleAutoDays
        if (days <= 0) return
        val last = RuleStore.autoAt()
        val gap = System.currentTimeMillis() - last
        if (last > 0 && gap < days * 24L * 60L * 60L * 1000L) return
        RuleStore.markAuto()
        io.nekohasekai.sagernet.nobody.core.NbTask.launchRules {
            var changed = false
            for (item in RuleStore.sources()) {
                if (!item.enabled) continue
                val text = runCatching { BrowserMedia.fetchText(item.url, 25000) }.getOrNull()
                if (text.isNullOrBlank()) continue
                if (RuleStore.write(item.id, text)) {
                    updateMeta(item.id, text)
                    changed = true
                }
            }
            if (changed) reload()
        }
    }

    fun updateMeta(id: String, text: String) {
        val lines = text.count { it == '\n' } + 1
        RuleStore.saveSources(
            RuleStore.sources().map {
                if (it.id == id) it.copy(count = lines, at = System.currentTimeMillis()) else it
            }
        )
    }

    fun download(id: String, onDone: ((Boolean, String) -> Unit)? = null) {
        val source = RuleStore.sources().firstOrNull { it.id == id }
        if (source == null) {
            handler.post { onDone?.invoke(false, "没有找到这个规则源") }
            return
        }
        io.nekohasekai.sagernet.nobody.core.NbTask.launchRules {
            val text = runCatching { BrowserMedia.fetchText(source.url, 25000) }.getOrNull()
            val ok = !text.isNullOrBlank() && RuleStore.write(id, text)
            if (ok) updateMeta(id, text.orEmpty())
            handler.post {
                onDone?.invoke(ok, if (ok) "已更新" else "下载失败，换时间再试")
                if (ok) reload()
            }
        }
    }

    private val decisionCache = object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>): Boolean = size > 1536
    }

    fun shouldBlockUrl(url: String): Boolean {
        val compiled = data ?: return false
        if (compiled.total == 0) return false
        if (url.isEmpty() || url.length > 8192) return false
        var cached: Boolean? = null
        synchronized(decisionCache) { cached = decisionCache[url] }
        if (cached != null) return cached == true
        val result = runCatching { computeBlocked(compiled, url) }.getOrDefault(false)
        synchronized(decisionCache) { decisionCache[url] = result }
        return result
    }

    private fun computeBlocked(compiled: CompiledRules, url: String): Boolean {
        val lower = url.lowercase()
        val host = hostOf(lower)
        if (host.isBlank()) return false
        val chain = hostChain(host)
        val static = isStatic(lower)
        if (!static && hitWild(compiled.exceptionIndex, compiled.genericException, chain, lower)) return false
        if (matchHost(compiled.exceptions, host)) return false
        if (matchHost(compiled.suffixes, host)) return true
        if (!static && hitWild(compiled.wildIndex, compiled.genericWild, chain, lower)) return true
        return false
    }

    private fun hitWild(
        index: Map<String, List<WildPattern>>,
        generic: List<WildPattern>,
        chain: List<String>,
        url: String,
    ): Boolean {
        for (item in chain) {
            val list = index[item] ?: continue
            for (wild in list) {
                if (wild.matches(url)) return true
            }
        }
        for (wild in generic) {
            if (wild.matches(url)) return true
        }
        return false
    }

    private fun hostChain(host: String): List<String> {
        val chain = ArrayList<String>(4)
        var rest = host
        while (true) {
            chain.add(rest)
            val dot = rest.indexOf('.')
            if (dot < 0) break
            rest = rest.substring(dot + 1)
        }
        return chain
    }

    private fun isStatic(url: String): Boolean {
        val clean = url.substringBefore('?')
        return STATIC_EXTENSIONS.any { clean.endsWith(it) }
    }

    private val STATIC_EXTENSIONS = listOf(
        ".jpg", ".jpeg", ".png", ".gif", ".webp", ".svg", ".ico", ".bmp",
        ".css", ".woff", ".woff2", ".ttf", ".otf", ".eot",
        ".mp4", ".webm", ".mp3", ".m4a", ".ogg", ".wav",
    )

    fun cosmeticScript(): String {
        val css = data?.cosmetic.orEmpty()
        if (css.isBlank()) return ""
        return "(function(){var s=document.getElementById('nb-rules-css');" +
            "if(!s){s=document.createElement('style');s.id='nb-rules-css';" +
            "(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=" + JSONObject.quote(css) + ";return 'ok';})()"
    }

    private fun compileAll(): CompiledRules {
        val suffixes = HashSet<String>(8192)
        val exceptions = HashSet<String>(4096)
        val wildcards = ArrayList<String>(2048)
        val exceptionWildcards = ArrayList<String>(512)
        val cosmetic = ArrayList<String>(MAX_COSMETIC)
        var total = 0
        for (source in RuleStore.sources()) {
            if (!source.enabled) continue
            val text = RuleStore.read(source.id)
            if (text.isBlank()) continue
            feed(
                text = text,
                suffixes = suffixes,
                exceptions = exceptions,
                wildcards = wildcards,
                exceptionWildcards = exceptionWildcards,
                cosmetic = cosmetic,
            )
            total += text.count { it == '\n' }
        }
        val custom = RuleStore.custom()
        if (custom.isNotBlank()) {
            feed(
                text = custom,
                suffixes = suffixes,
                exceptions = exceptions,
                wildcards = wildcards,
                exceptionWildcards = exceptionWildcards,
                cosmetic = cosmetic,
            )
            total += custom.count { it == '\n' }
        }
        val cssBuilder = StringBuilder(4096)
        var count = 0
        for (selector in cosmetic) {
            val piece = if (cssBuilder.isEmpty()) selector else "," + selector
            if (cssBuilder.length + piece.length > MAX_COSMETIC_LENGTH) break
            cssBuilder.append(piece)
            count++
        }
        val css = if (cssBuilder.isEmpty()) "" else cssBuilder.toString() + "{display:none!important;}"
        val wildIndex = HashMap<String, ArrayList<WildPattern>>(512)
        val genericWild = ArrayList<WildPattern>(128)
        for (pattern in wildcards) {
            val wild = WildPattern(pattern)
            val key = wild.hostKey
            if (key != null) {
                wildIndex.getOrPut(key) { ArrayList(4) }.add(wild)
            } else {
                genericWild.add(wild)
            }
        }
        val exceptionIndex = HashMap<String, ArrayList<WildPattern>>(128)
        val genericException = ArrayList<WildPattern>(64)
        for (pattern in exceptionWildcards) {
            val wild = WildPattern(pattern)
            val key = wild.hostKey
            if (key != null) {
                exceptionIndex.getOrPut(key) { ArrayList(4) }.add(wild)
            } else {
                genericException.add(wild)
            }
        }
        return CompiledRules(
            suffixes = suffixes,
            wildcards = wildcards,
            exceptions = exceptions,
            exceptionWildcards = exceptionWildcards,
            cosmetic = css,
            total = total + count,
            wildIndex = wildIndex,
            genericWild = genericWild,
            exceptionIndex = exceptionIndex,
            genericException = genericException,
        )
    }

    private fun feed(
        text: String,
        suffixes: HashSet<String>,
        exceptions: HashSet<String>,
        wildcards: ArrayList<String>,
        exceptionWildcards: ArrayList<String>,
        cosmetic: ArrayList<String>,
    ) {
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.length < 3) continue
            val first = trimmed[0]
            if (first == '!' || first == '[') continue
            if (trimmed.startsWith("#@#")) continue
            val cosmeticIndex = trimmed.indexOf("##")
            if (cosmeticIndex >= 0) {
                if (cosmetic.size >= MAX_COSMETIC) continue
                val selector = trimmed.substring(cosmeticIndex + 2).trim()
                if (selector.isEmpty()) continue
                if (selector.startsWith("+js(") || selector.startsWith("^")) continue
                if (selector.contains("{") || selector.contains("}")) continue
                if (selector.length > 180) continue
                cosmetic.add(selector)
                continue
            }
            if (first == '#') continue
            val except = trimmed.startsWith("@@")
            val body = if (except) trimmed.substring(2) else trimmed
            var pattern = body
            val optionIndex = pattern.indexOf('$')
            if (optionIndex > 0) {
                val options = pattern.substring(optionIndex + 1)
                pattern = pattern.substring(0, optionIndex)
                if (options.contains("domain=") || options.contains("rewrite=")) continue
            }
            pattern = pattern.trim()
            if (pattern.isEmpty()) continue
            when {
                pattern.startsWith("||") && pattern.length > 2 -> {
                    val domain = domainOf(pattern)
                    if (domain.isEmpty() || !domain.contains('.')) continue
                    if (pattern.contains('*')) {
                        if (pattern.length > 3) {
                            if (except) {
                                if (exceptionWildcards.size < MAX_WILDCARDS) exceptionWildcards.add(pattern)
                            } else {
                                if (wildcards.size < MAX_WILDCARDS) wildcards.add(pattern)
                            }
                        }
                    } else if (except) {
                        exceptions.add(domain)
                    } else {
                        suffixes.add(domain)
                    }
                }
                pattern.contains('*') -> {
                    if (except) {
                        if (exceptionWildcards.size < MAX_WILDCARDS) exceptionWildcards.add(pattern)
                    } else {
                        if (wildcards.size < MAX_WILDCARDS) wildcards.add(pattern)
                    }
                }
                pattern.startsWith("|") -> {
                    val literal = pattern.substring(1).trimEnd('|')
                    if (literal.length < 8) continue
                    if (literal.startsWith("||")) continue
                    if (except) {
                        if (exceptionWildcards.size < MAX_WILDCARDS) exceptionWildcards.add(literal)
                    } else {
                        if (wildcards.size < MAX_WILDCARDS) wildcards.add(literal)
                    }
                }
                !pattern.contains('/') && pattern.contains('.') -> {
                    val domain = pattern.trimEnd('^').lowercase()
                    if (except) exceptions.add(domain) else suffixes.add(domain)
                }
            }
        }
    }

    private fun domainOf(pattern: String): String {
        var body = pattern
        if (body.startsWith("||")) body = body.substring(2)
        val end = body.indexOfFirst { it == '^' || it == '/' || it == '|' || it == '*' }
        if (end >= 0) body = body.substring(0, end)
        return body.trim().lowercase()
    }

    private fun hostOf(url: String): String {
        var rest = url
        val scheme = rest.indexOf("://")
        if (scheme >= 0) rest = rest.substring(scheme + 3)
        val stop = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }
        if (stop >= 0) rest = rest.substring(0, stop)
        val at = rest.indexOf('@')
        if (at >= 0) rest = rest.substring(at + 1)
        val colon = rest.indexOf(':')
        if (colon >= 0) rest = rest.substring(0, colon)
        return rest.trim().lowercase()
    }

    fun explain(url: String): String {
        val compiled = data ?: return "规则还没加载完，稍等再试"
        if (compiled.total == 0) return "当前没有启用任何规则，所有请求都不会被拦"
        val raw = url.trim()
        if (raw.isEmpty()) return "先填一个网址"
        val target = if (raw.contains("://")) raw else "https://" + raw
        val lower = target.lowercase()
        val host = hostOf(lower)
        if (host.isBlank()) return "这个地址里没解析出域名"
        val chain = hostChain(host)
        val static = isStatic(lower)
        if (!static) {
            val exception = findWildIn(compiled.exceptionIndex, compiled.genericException, chain, lower)
            if (exception != null) return "命中例外规则，放行\n@@ " + exception
        }
        val exceptionHost = firstMatchHost(compiled.exceptions, host)
        if (exceptionHost != null) return "命中例外域名，放行\n@@||" + exceptionHost + "^"
        val suffix = firstMatchHost(compiled.suffixes, host)
        if (suffix != null) return "命中域名规则，拦截\n||" + suffix + "^"
        if (!static) {
            val wild = findWildIn(compiled.wildIndex, compiled.genericWild, chain, lower)
            if (wild != null) return "命中通配规则，拦截\n" + wild
        }
        if (static) return "这是图片/脚本/样式这类静态资源，默认不套通配规则\n所以没被拦"
        return "没有命中任何规则，这个地址不会被拦\n想拦它就把规则加进自定义规则"
    }

    private fun findWildIn(
        index: Map<String, List<WildPattern>>,
        generic: List<WildPattern>,
        chain: List<String>,
        url: String,
    ): String? {
        for (item in chain) {
            val list = index[item] ?: continue
            for (wild in list) {
                if (wild.matches(url)) return wild.text
            }
        }
        for (wild in generic) {
            if (wild.matches(url)) return wild.text
        }
        return null
    }

    private fun firstMatchHost(set: Set<String>, host: String): String? {
        if (set.isEmpty()) return null
        var rest = host
        while (true) {
            if (set.contains(rest)) return rest
            val dot = rest.indexOf('.')
            if (dot < 0) return null
            rest = rest.substring(dot + 1)
        }
    }

    private fun matchHost(set: Set<String>, host: String): Boolean {
        if (set.isEmpty()) return false
        var rest = host
        while (true) {
            if (set.contains(rest)) return true
            val dot = rest.indexOf('.')
            if (dot < 0) return false
            rest = rest.substring(dot + 1)
        }
    }
}