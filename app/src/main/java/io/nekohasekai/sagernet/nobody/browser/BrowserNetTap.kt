package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import io.nekohasekai.sagernet.nobody.core.NbHttp
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class TapItem(
    val at: Long,
    val method: String,
    val url: String,
    val headers: String,
    val mainFrame: Boolean,
    val status: Int,
    val size: Long,
    val cost: Long,
    val mime: String,
    val note: String,
)

class TapReplay(
    val status: Int,
    val reason: String,
    val cost: Long,
    val mime: String,
    val headers: String,
    val body: String,
    val size: Long,
    val error: String,
)

object BrowserNetTap {

    private const val LIMIT = 1500
    private const val BODY_LIMIT = 131072
    private const val HEADER_LIMIT = 3200

    const val NOTE_NONE = ""
    const val NOTE_BLOCK = "已拦截"
    const val NOTE_REWRITE = "已改包"

    private val items = Collections.synchronizedList(ArrayList<TapItem>())
    private val imported = Collections.synchronizedList(ArrayList<TapItem>())
    private val seen = Collections.synchronizedMap(LinkedHashMap<String, Long>())
    private val stamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    fun list(): List<TapItem> = synchronized(items) { items.toList() }

    fun imported(): List<TapItem> = synchronized(imported) { imported.toList() }

    fun clear() {
        items.clear()
        synchronized(seen) { seen.clear() }
    }

    fun clearImported() = imported.clear()

    fun total(): JSONObject {
        val array = JSONArray()
        synchronized(items) { items.forEach { array.put(pack(it)) } }
        return JSONObject().put("count", items.size).put("items", array)
    }

    private fun pack(item: TapItem): JSONObject = JSONObject()
        .put("at", item.at)
        .put("method", item.method)
        .put("url", item.url)
        .put("headers", item.headers)
        .put("main", item.mainFrame)
        .put("status", item.status)
        .put("size", item.size)
        .put("cost", item.cost)
        .put("mime", item.mime)
        .put("note", item.note)

    private fun unpack(json: JSONObject): TapItem = TapItem(
        json.optLong("at", System.currentTimeMillis()),
        json.optString("method", "GET"),
        json.optString("url"),
        json.optString("headers"),
        json.optBoolean("main", false),
        json.optInt("status", 0),
        json.optLong("size", 0L),
        json.optLong("cost", 0L),
        json.optString("mime"),
        json.optString("note"),
    )

    fun record(
        method: String,
        url: String,
        headers: String,
        mainFrame: Boolean,
        status: Int,
        size: Long,
        cost: Long,
        mime: String,
        note: String,
    ) {
        val now = System.currentTimeMillis()
        val key = method + " " + url
        synchronized(seen) {
            val last = seen[key]
            if (last != null && now - last < 600L) return
            seen[key] = now
            if (seen.size > 4000) {
                val cutoff = now - 10000L
                val iterator = seen.entries.iterator()
                while (iterator.hasNext()) {
                    if (iterator.next().value < cutoff) iterator.remove()
                }
            }
        }
        items.add(
            TapItem(
                now,
                method,
                url.take(1200),
                headers.take(HEADER_LIMIT),
                mainFrame,
                status,
                size,
                cost,
                mime,
                note,
            )
        )
        while (items.size > LIMIT) items.removeAt(0)
    }

    fun headerText(map: Map<String, String>?): String {
        if (map.isNullOrEmpty()) return ""
        val builder = StringBuilder()
        for ((name, value) in map) {
            if (builder.isNotEmpty()) builder.append('\n')
            builder.append(name).append(": ").append(value.take(600))
        }
        return builder.toString()
    }

    fun wild(pattern: String, text: String): Boolean {
        val rule = pattern.trim()
        if (rule.isEmpty()) return false
        val builder = StringBuilder()
        for (ch in rule) {
            when (ch) {
                '*' -> builder.append(".*")
                '?' -> builder.append('.')
                else -> builder.append(java.util.regex.Pattern.quote(ch.toString()))
            }
        }
        return runCatching {
            Regex("^" + builder.toString() + "$", RegexOption.IGNORE_CASE).matches(text)
        }.getOrDefault(false)
    }

    fun lines(raw: String): List<String> = raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }

    fun blocked(url: String): String? {
        if (BrowserStore.tapBlockAll && BrowserStore.tapEnabled) return "全部停止发包"
        for (line in lines(BrowserStore.tapBlock)) {
            if (wild(line, url)) return line
        }
        return null
    }

    class TapRule(
        val pattern: String,
        val method: String?,
        val headers: List<Pair<String, String>>,
        val body: String?,
        val find: String?,
        val replace: String?,
        val status: Int,
    )

    fun parseRule(line: String): TapRule? {
        val parts = line.split("|").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        var method: String? = null
        var body: String? = null
        var find: String? = null
        var replace: String? = null
        var status = 0
        val headers = ArrayList<Pair<String, String>>()
        for (index in 1 until parts.size) {
            val part = parts[index]
            val value = part.substringAfter('=', "").trim()
            when {
                part.startsWith("h=") -> {
                    val name = value.substringBefore(':', "").trim()
                    val headerValue = value.substringAfter(':', "").trim()
                    if (name.isNotEmpty()) headers.add(name to headerValue)
                }
                part.startsWith("m=") -> method = value.uppercase()
                part.startsWith("b=") -> body = value
                part.startsWith("f=") -> find = value
                part.startsWith("r=") -> replace = value
                part.startsWith("s=") -> status = value.toIntOrNull() ?: 0
                else -> headers.add(part.substringBefore(':') to part.substringAfter(':', "").trim())
            }
        }
        return TapRule(parts[0], method, headers, body, find, replace, status)
    }

    fun ruleFor(url: String): TapRule? {
        for (line in lines(BrowserStore.tapRules)) {
            val rule = parseRule(line) ?: continue
            if (wild(rule.pattern, url)) return rule
        }
        return null
    }

    private fun empty(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    fun intercept(request: WebResourceRequest): WebResourceResponse? {
        if (!BrowserStore.tapEnabled) return null
        val url = request.url.toString()
        val method = request.method ?: "GET"
        val headers = headerText(request.requestHeaders)
        val main = request.isForMainFrame
        val hit = blocked(url)
        if (hit != null) {
            record(method, url, headers, main, 0, 0L, 0L, "", NOTE_BLOCK)
            return empty()
        }
        val rule = ruleFor(url)
        if (rule == null) {
            record(method, url, headers, main, 0, 0L, 0L, "", NOTE_NONE)
            return null
        }
        if (main && rule.headers.isEmpty() && rule.body == null && rule.find == null && rule.status <= 0) {
            record(method, url, headers, main, 0, 0L, 0L, "", NOTE_NONE)
            return null
        }
        val started = System.currentTimeMillis()
        val replay = replay(method, url, headers, rule)
        val cost = System.currentTimeMillis() - started
        record(method, url, headers, main, replay.status, replay.size, cost, replay.mime, NOTE_REWRITE)
        if (replay.error.isNotEmpty()) return empty()
        val type = replay.mime.ifBlank { "text/plain" }
        val name = type.substringBefore(';').trim()
        if (!textual(name)) {
            record(method, url, headers, main, replay.status, replay.size, cost, replay.mime, NOTE_REWRITE)
            return null
        }
        val payload = replay.body.toByteArray(Charsets.UTF_8)
        return WebResourceResponse(name, "utf-8", ByteArrayInputStream(payload))
    }

    fun textual(mime: String): Boolean {
        val lower = mime.lowercase()
        if (lower.isEmpty()) return true
        return lower.startsWith("text/") || lower.contains("json") || lower.contains("javascript") ||
            lower.contains("xml") || lower.contains("css") || lower.contains("html")
    }

    fun replay(
        method: String,
        url: String,
        headers: String,
        rule: TapRule?,
        override: JSONObject? = null,
    ): TapReplay {
        val targetUrl = override?.optString("url", "").orEmpty().ifBlank { url }
        var verb = (override?.optString("method", "").orEmpty().ifBlank { rule?.method ?: method }).uppercase()
        val bodyText = override?.optString("body", null) ?: rule?.body
        val find = override?.optString("find", null) ?: rule?.find
        val replace = override?.optString("replace", null) ?: rule?.replace
        val headerOverride = override?.optString("headers", null)
        val started = System.currentTimeMillis()
        val builder = Request.Builder().url(targetUrl)
        var hasType = false
        val source = headerOverride?.let { lines(it) } ?: headers.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        for (line in source) {
            val name = line.substringBefore(':', "").trim()
            val value = line.substringAfter(':', "").trim()
            if (name.isEmpty()) continue
            if (name.equals("content-length", true)) continue
            if (name.equals("host", true)) continue
            if (name.equals("connection", true)) continue
            if (name.equals("accept-encoding", true)) continue
            if (name.equals("content-type", true)) hasType = true
            runCatching { builder.header(name, value) }
        }
        rule?.headers?.forEach { pair ->
            if (pair.first.equals("content-type", true)) hasType = true
            builder.header(pair.first, pair.second)
        }
        if (bodyText != null && (verb == "GET" || verb == "HEAD")) verb = "POST"
        val payload = when {
            bodyText != null -> bodyText.toRequestBody(if (hasType) null else "application/x-www-form-urlencoded".toMediaTypeOrNull())
            verb == "POST" || verb == "PUT" || verb == "PATCH" -> ByteArray(0).toRequestBody(null)
            else -> null
        }
        builder.method(verb, payload)
        val call = NbHttp.of(15, 20, 20).newCall(builder.build())
        return try {
            call.execute().use { response ->
                val raw = response.body?.let { body ->
                    val length = body.contentLength()
                    val stream = body.byteStream()
                    val buffer = ByteArray(BODY_LIMIT)
                    var read = 0
                    var total = 0
                    while (total < BODY_LIMIT) {
                        read = stream.read(buffer, total, BODY_LIMIT - total)
                        if (read <= 0) break
                        total += read
                    }
                    Triple(String(buffer, 0, total, Charsets.UTF_8), total, length)
                } ?: Triple("", 0, 0L)
                var text = raw.first
                if (find != null && replace != null && find.isNotEmpty()) text = text.replace(find, replace)
                val headerBuilder = StringBuilder()
                for (name in response.headers.names()) {
                    for (value in response.headers.values(name)) {
                        if (headerBuilder.isNotEmpty()) headerBuilder.append('\n')
                        headerBuilder.append(name).append(": ").append(value.take(600))
                    }
                }
                TapReplay(
                    response.code,
                    response.message,
                    System.currentTimeMillis() - started,
                    response.header("Content-Type").orEmpty(),
                    headerBuilder.toString(),
                    text,
                    if (raw.third > 0) raw.third else raw.second.toLong(),
                    "",
                )
            }
        } catch (error: Exception) {
            TapReplay(
                0,
                "",
                System.currentTimeMillis() - started,
                "",
                "",
                "",
                0L,
                error.message ?: error.javaClass.simpleName,
            )
        }
    }

    fun curl(item: TapItem): String {
        val builder = StringBuilder("curl -X " + item.method)
        for (line in item.headers.split('\n')) {
            val name = line.substringBefore(':', "").trim()
            val value = line.substringAfter(':', "").trim()
            if (name.isEmpty() || name.equals("content-length", true)) continue
            builder.append(" -H '").append(name).append(": ").append(value.replace("'", "'\\''")).append("'")
        }
        builder.append(" '").append(item.url).append("'")
        return builder.toString()
    }

    fun toHar(): String {
        val creator = JSONObject().put("name", "NobodyVPN").put("version", "1.95.12")
        val entries = JSONArray()
        for (item in list()) {
            val headers = JSONArray()
            for (line in item.headers.split('\n')) {
                val name = line.substringBefore(':', "").trim()
                if (name.isEmpty()) continue
                headers.put(JSONObject().put("name", name).put("value", line.substringAfter(':', "").trim()))
            }
            val request = JSONObject()
                .put("method", item.method)
                .put("url", item.url)
                .put("httpVersion", "HTTP/1.1")
                .put("headers", headers)
                .put("queryString", JSONArray())
                .put("headersSize", -1)
                .put("bodySize", -1)
            val response = JSONObject()
                .put("status", item.status)
                .put("statusText", "")
                .put("httpVersion", "HTTP/1.1")
                .put("headers", JSONArray())
                .put("content", JSONObject().put("size", item.size).put("mimeType", item.mime))
                .put("redirectURL", "")
                .put("headersSize", -1)
                .put("bodySize", item.size)
            val entry = JSONObject()
                .put("startedDateTime", synchronized(stamp) { stamp.format(Date(item.at)) })
                .put("time", item.cost)
                .put("request", request)
                .put("response", response)
                .put("cache", JSONObject())
                .put("timings", JSONObject().put("send", 0).put("wait", item.cost).put("receive", 0))
                .put("comment", item.note)
            entries.put(entry)
        }
        return JSONObject().put("log", JSONObject().put("version", "1.2").put("creator", creator).put("entries", entries)).toString(2)
    }

    fun fromHar(text: String): Int {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return 0
        val log = root.optJSONObject("log") ?: root
        val entries = log.optJSONArray("entries") ?: return 0
        val target = ArrayList<TapItem>()
        for (index in 0 until entries.length()) {
            val entry = entries.optJSONObject(index) ?: continue
            val request = entry.optJSONObject("request") ?: continue
            val response = entry.optJSONObject("response") ?: JSONObject()
            val headerBuilder = StringBuilder()
            val rawHeaders = request.optJSONArray("headers") ?: JSONArray()
            for (position in 0 until rawHeaders.length()) {
                val header = rawHeaders.optJSONObject(position) ?: continue
                if (headerBuilder.isNotEmpty()) headerBuilder.append('\n')
                headerBuilder.append(header.optString("name")).append(": ").append(header.optString("value"))
            }
            val content = response.optJSONObject("content") ?: JSONObject()
            target.add(
                TapItem(
                    entry.optLong("time", 0L) + System.currentTimeMillis(),
                    request.optString("method", "GET"),
                    request.optString("url"),
                    headerBuilder.toString().take(HEADER_LIMIT),
                    false,
                    response.optInt("status", 0),
                    content.optLong("size", entry.optLong("bodySize", 0L)),
                    entry.optLong("time", 0L),
                    content.optString("mimeType"),
                    "导入",
                )
            )
        }
        synchronized(imported) {
            imported.clear()
            imported.addAll(target)
        }
        return target.size
    }

    fun describe(item: TapItem): List<String> {
        val rows = ArrayList<String>()
        rows.add("时间 " + synchronized(stamp) { stamp.format(Date(item.at)) })
        rows.add("方法 " + item.method)
        rows.add("地址 " + item.url)
        rows.add("类型 " + if (item.mainFrame) "主框架" else "子资源")
        rows.add("状态 " + if (item.status > 0) item.status.toString() else "未取得，重放后可看")
        rows.add("大小 " + if (item.size > 0) item.size.toString() + " B" else "未取得")
        rows.add("耗时 " + item.cost + " ms")
        if (item.mime.isNotEmpty()) rows.add("类型 " + item.mime)
        if (item.note.isNotEmpty()) rows.add("标记 " + item.note)
        if (item.headers.isNotEmpty()) {
            rows.add("")
            rows.add("请求头")
            item.headers.split('\n').take(30).forEach { rows.add("  " + it) }
        }
        return rows
    }
}
