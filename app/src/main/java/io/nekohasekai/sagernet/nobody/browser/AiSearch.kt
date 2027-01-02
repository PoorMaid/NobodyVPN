package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.core.NbHttp
import io.nekohasekai.sagernet.nobody.data.BrowserStore
import okhttp3.Request
import java.net.URLEncoder

object AiSearch {

    class Hit(val title: String, val url: String, val snippet: String)

    class Page(val query: String, val engine: String, val page: Int, val hits: List<Hit>, val note: String)

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    @Volatile
    private var last: Page? = null

    private val engines = linkedMapOf(
        "bing" to "必应",
        "duckduckgo" to "DuckDuckGo",
        "mojeek" to "Mojeek",
        "custom" to "自定义模板",
    )

    fun engineIds(): List<String> = engines.keys.toList()

    fun engineLabel(id: String): String = engines[id] ?: engines.getValue("bing")

    fun currentEngine(): String {
        val raw = BrowserStore.aiSearchEngine.trim().lowercase()
        return if (raw in engines) raw else "bing"
    }

    fun setEngine(id: String) {
        if (id in engines) BrowserStore.aiSearchEngine = id
    }

    fun lastPage(): Page? = last

    private fun encode(text: String): String = URLEncoder.encode(text, "utf-8")

    private fun urlFor(engine: String, query: String, page: Int): String {
        val index = (page - 1).coerceAtLeast(0)
        return when (engine) {
            "duckduckgo" -> "https://html.duckduckgo.com/html/?q=" + encode(query) +
                if (index > 0) "&s=" + (index * 30) else ""
            "mojeek" -> "https://www.mojeek.com/search?q=" + encode(query) +
                if (index > 0) "&s=" + (index * 10) else ""
            "custom" -> {
                val tpl = BrowserStore.aiSearchCustom.trim()
                if (tpl.isEmpty()) "" else tpl
                    .replace("{q}", encode(query))
                    .replace("{page}", (index + 1).toString())
                    .replace("{offset}", (index * 10).toString())
            }
            else -> "https://www.bing.com/search?q=" + encode(query) + "&setlang=zh-CN&cc=CN" +
                if (index > 0) "&first=" + (index * 10 + 1) else ""
        }
    }

    fun search(query: String, page: Int = 1, engine: String = ""): Page {
        val text = query.trim()
        if (text.isEmpty()) return Page("", "", page, emptyList(), "搜索词为空")
        val use = if (engine.isBlank()) currentEngine() else engine.lowercase()
        val url = urlFor(use, text, page.coerceAtLeast(1))
        if (url.isBlank()) return Page(text, use, page, emptyList(), "自定义搜索引擎还没填模板，去设置里填，模板用 {q} 代表搜索词")
        val html = fetch(url)
            ?: return Page(text, use, page, emptyList(), "搜索请求失败：网络不通或被拦截，可换引擎或稍后再试")
        if (html.length < 400) return Page(text, use, page, emptyList(), "搜索返回内容过短，可能被拦截，可换引擎再试")
        val hits = when (use) {
            "duckduckgo" -> parseDuck(html)
            "mojeek" -> parseMojeek(html)
            else -> parseBing(html)
        }.take(20)
        val result = Page(text, use, page, hits, if (hits.isEmpty()) "没有解析到结果，可能被拦截或页面改版" else "")
        last = result
        return result
    }

    fun next(step: Int = 1): Page {
        val base = last ?: return Page("", "", 1, emptyList(), "还没有搜索过，先用 search 搜一次")
        return search(base.query, (base.page + step).coerceAtLeast(1), base.engine)
    }

    fun render(page: Page): String {
        val builder = StringBuilder()
        builder.append("引擎：").append(engineLabel(page.engine)).append(" · 关键词：").append(page.query)
        builder.append(" · 第 ").append(page.page).append(" 页 · 结果 ").append(page.hits.size).append(" 条")
        if (page.note.isNotBlank()) builder.append("\n提示：").append(page.note)
        for ((index, hit) in page.hits.withIndex()) {
            builder.append("\n\n[").append(index + 1).append("] ").append(hit.title)
            builder.append("\n    ").append(hit.url)
            if (hit.snippet.isNotBlank()) builder.append("\n    ").append(hit.snippet)
        }
        if (page.hits.isNotEmpty()) {
            builder.append("\n\n用 search_open {\"index\":序号} 打开某一条，再用 read_page 读正文；换页用 search_next 或 search_prev。")
        }
        return builder.toString()
    }

    fun openUrl(index: Int): String {
        val page = last ?: return ""
        if (index < 1 || index > page.hits.size) return ""
        return page.hits[index - 1].url
    }

    private fun fetch(url: String): String? = runCatching {
        val client = NbHttp.of(12L, 18L)
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string()
        }
    }.getOrNull()

    private fun clean(raw: String): String {
        var text = raw
        text = text.replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
        text = text.replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
        text = text.replace(Regex("<[^>]+>"), " ")
        text = text.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
            .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
        text = text.replace(Regex("&#(\\d+);")) { m ->
            val code = m.groupValues[1].toIntOrNull() ?: 0
            if (code > 0) String(Character.toChars(code)) else ""
        }
        return text.replace(Regex("\\s+"), " ").trim()
    }

    private fun parseBing(html: String): List<Hit> {
        val out = ArrayList<Hit>()
        val blocks = Regex("<li class=\"b_algo\"[\\s\\S]*?</li>", RegexOption.IGNORE_CASE).findAll(html)
        for (block in blocks) {
            val part = block.value
            val link = Regex("<h2[^>]*>\\s*<a[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE)
                .find(part) ?: continue
            val url = link.groupValues[1]
            val title = clean(link.groupValues[2])
            val snippet = run {
                val p = Regex("<p[^>]*>([\\s\\S]*?)</p>", RegexOption.IGNORE_CASE).find(part)
                if (p != null) clean(p.groupValues[1]) else {
                    val cap = Regex("<div class=\"b_caption\"[^>]*>([\\s\\S]*?)</div>", RegexOption.IGNORE_CASE).find(part)
                    if (cap != null) clean(cap.groupValues[1]) else ""
                }
            }
            if (url.startsWith("http") && title.isNotBlank()) out.add(Hit(title, url, snippet))
        }
        return out
    }

    private fun parseDuck(html: String): List<Hit> {
        val out = ArrayList<Hit>()
        val blocks = Regex("<a[^>]*class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE)
            .findAll(html)
        for (block in blocks) {
            val url = block.groupValues[1]
            val title = clean(block.groupValues[2])
            if (title.isBlank()) continue
            out.add(Hit(title, url, ""))
        }
        if (out.isEmpty()) {
            val alt = Regex("<a[^>]*href=\"(https?://[^\"]+)\"[^>]*class=\"result__a\"[^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE)
                .findAll(html)
            for (block in alt) {
                val title = clean(block.groupValues[2])
                if (title.isNotBlank()) out.add(Hit(title, block.groupValues[1], ""))
            }
        }
        return out
    }

    private fun parseMojeek(html: String): List<Hit> {
        val out = ArrayList<Hit>()
        val blocks = Regex("<a[^>]*class=\"ob\"[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE)
            .findAll(html)
        for (block in blocks) {
            val title = clean(block.groupValues[2])
            if (title.isNotBlank()) out.add(Hit(title, block.groupValues[1], ""))
        }
        if (out.isEmpty()) {
            val alt = Regex("<h2>\\s*<a[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE).findAll(html)
            for (block in alt) {
                val title = clean(block.groupValues[2])
                if (title.isNotBlank()) out.add(Hit(title, block.groupValues[1], ""))
            }
        }
        return out
    }
}
