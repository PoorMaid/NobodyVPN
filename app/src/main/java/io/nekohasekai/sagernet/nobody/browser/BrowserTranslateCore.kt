package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import io.nekohasekai.sagernet.nobody.core.NbHttp
import io.nekohasekai.sagernet.nobody.core.NbPools
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

object BrowserTranslateCore {

    const val MODE_SMART = "smart"
    const val MODE_MICROSOFT = "microsoft"
    const val MODE_GOOGLE = "google"
    const val MODE_LOCAL = "local"

    val modes: List<Pair<String, String>> = listOf(
        MODE_SMART to "智能（自动选最快可用通道）",
        MODE_MICROSOFT to "微软必应",
        MODE_GOOGLE to "谷歌",
        MODE_LOCAL to "本地离线",
    )

    fun modeLabel(mode: String): String = when (mode) {
        MODE_MICROSOFT -> "微软必应"
        MODE_GOOGLE -> "谷歌"
        MODE_LOCAL -> "本地离线"
        else -> "智能"
    }

    private val racePool = NbPools.fixed("nb-translate-race", 4)

    private val errors = java.util.Collections.synchronizedMap(LinkedHashMap<String, String>())

    private val cost = java.util.Collections.synchronizedMap(LinkedHashMap<String, Long>())

    @Volatile var lastChannel: String = ""

    fun note(channel: String, message: String) {
        errors[channel] = message
    }

    fun clearNotes() {
        errors.clear()
        cost.clear()
    }

    fun notes(): List<String> {
        val out = ArrayList<String>()
        synchronized(errors) {
            for ((name, message) in errors) out.add(name + "：" + message)
        }
        if (out.isEmpty()) out.add("本轮还没有失败记录")
        return out
    }

    fun costs(): String {
        val out = ArrayList<String>()
        synchronized(cost) {
            for ((name, ms) in cost) out.add(name + " " + ms + " 毫秒")
        }
        return if (out.isEmpty()) "还没有响应记录" else out.joinToString(" · ")
    }

    private fun time(name: String, start: Long) {
        cost[name] = System.currentTimeMillis() - start
    }

    fun batch(texts: List<String>, to: String): List<String>? {
        if (texts.isEmpty()) return emptyList()
        val mode = BrowserStore.translateEngine
        if (mode == MODE_LOCAL) {
            val local = BrowserLocalTranslate.translate(texts, to)
            if (local != null) {
                lastChannel = "本地离线"
                lastEngineApply("本地离线词库")
                return local
            }
            note("本地离线", "词库未覆盖这些段落，可在本地翻译里下载扩展词库，或切换到智能通道")
            return null
        }
        if (mode == MODE_MICROSOFT) {
            return chain(texts, to, ::microsoft, ::bing, ::youdao, ::myMemory)
        }
        if (mode == MODE_GOOGLE) {
            return chain(texts, to, ::google, ::myMemory, ::youdao, ::bing)
        }
        val fast = ArrayList<() -> List<String>?>()
        if (BrowserTranslate.aiReady()) fast.add { BrowserTranslate.aiBatchOrNull(texts, to) }
        if (to == "zh-Hans" || to == "zh-Hant") fast.add { youdao(texts, to) }
        fast.add { microsoft(texts, to) }
        fast.add { bing(texts, to) }
        val raced = race(texts, to, fast)
        if (raced != null) return raced
        val backup = chain(texts, to, ::myMemory, ::google)
        if (backup != null) return backup
        if (BrowserLocalTranslate.enabled() && BrowserLocalTranslate.mode() == "prefer") {
            val local = BrowserLocalTranslate.translate(texts, to)
            if (local != null) {
                lastChannel = "本地离线"
                lastEngineApply("本地离线词库（联网通道全部失败）")
                return local
            }
        }
        return null
    }

    private fun lastEngineApply(name: String) {
        io.nekohasekai.sagernet.nobody.browser.BrowserTranslate.markEngine(name)
    }

    private fun chain(texts: List<String>, to: String, vararg list: (List<String>, String) -> List<String>?): List<String>? {
        for (channel in list) {
            val out = runCatching { channel(texts, to) }.getOrNull()
            if (out != null && out.size == texts.size) return out
        }
        return null
    }

    private fun race(
        texts: List<String>,
        to: String,
        list: List<() -> List<String>?>,
    ): List<String>? {
        if (list.isEmpty()) return null
        val ref = AtomicReference<List<String>?>()
        val latch = CountDownLatch(list.size)
        for (i in list.indices) {
            val index = i
            racePool.execute {
                try {
                    if (ref.get() == null) {
                        val out = runCatching { list[index].invoke() }.getOrNull()
                        if (out != null && out.size == texts.size) ref.compareAndSet(null, out)
                    }
                } finally {
                    latch.countDown()
                }
            }
        }
        runCatching { latch.await(25, TimeUnit.SECONDS) }
        val win = ref.get()
        if (win != null) lastChannel = "竞速胜出"
        return win
    }

    private fun client() = NbHttp.text

    private fun msToken(): String? {
        val cached = io.nekohasekai.sagernet.nobody.browser.BrowserTranslate.token()
        if (!cached.isNullOrBlank()) return cached
        val fresh = runCatching {
            val request = Request.Builder()
                .url("https://edge.microsoft.com/translate/auth")
                .header("User-Agent", UA_DESKTOP)
                .build()
            client().newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else response.body?.string()?.trim()
            }
        }.getOrNull()
        if (!fresh.isNullOrBlank()) {
            BrowserTranslate.putToken(fresh)
            return fresh
        }
        note("微软", "取 token 失败，可能被网络拦截或需要代理")
        return null
    }

    private fun microsoft(texts: List<String>, to: String): List<String>? {
        val started = System.currentTimeMillis()
        val token = msToken() ?: return null
        val payload = JSONArray()
        for (text in texts) payload.put(JSONObject().put("Text", text))
        val request = Request.Builder()
            .url("https://api-edge.cognitive.microsofttranslator.com/translate?from=&to=" + to + "&api-version=3.0")
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .header("User-Agent", UA_DESKTOP)
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return runCatching {
            client().newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    note("微软", "接口返回 " + response.code + "，可能是网络受限")
                    return@use null
                }
                val body = response.body?.string() ?: return@use null
                val array = JSONArray(body)
                if (array.length() != texts.size) {
                    note("微软", "返回条数与请求不一致")
                    return@use null
                }
                val out = ArrayList<String>(texts.size)
                for (i in texts.indices) {
                    val item = array.optJSONObject(i)
                    val translated = item?.optJSONArray("translations")?.optJSONObject(0)?.optString("text")
                    out.add(translated?.ifBlank { texts[i] } ?: texts[i])
                }
                lastChannel = "微软"
                time("微软", started)
                out
            }
        }.getOrNull()
    }

    private fun bingState(): Triple<String, String, String>? = runCatching {
        val request = Request.Builder()
            .url("https://cn.bing.com/translator")
            .header("User-Agent", UA_DESKTOP)
            .build()
        client().newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val html = response.body?.string() ?: return@use null
            val ig = Regex("IG:\"([0-9A-Fa-f]+)\"").find(html)?.groupValues?.get(1)
                ?: Regex("IG:\"([^\"]+)\"").find(html)?.groupValues?.get(1)
                ?: return@use null
            val iid = Regex("data-iid=\"([^\"]+)\"").find(html)?.groupValues?.get(1) ?: "translator.5028"
            val helper = Regex("params_AbusePreventionHelper\\s*=\\s*\\[([0-9]+),\"([^\"]+)\"")
                .find(html) ?: return@use null
            val key = helper.groupValues[1]
            val token = helper.groupValues[2]
            Triple(ig, iid, key + "|" + token)
        }
    }.getOrNull()

    private fun bing(texts: List<String>, to: String): List<String>? {
        val started = System.currentTimeMillis()
        val state = bingState() ?: run {
            note("必应", "取会话参数失败，网页结构可能已调整")
            return null
        }
        val ig = state.first
        val iid = state.second
        val key = state.third.substringBefore('|')
        val token = state.third.substringAfter('|')
        val target = when (to) {
            "zh-Hans" -> "zh-Hans"
            "zh-Hant" -> "zh-Hant"
            else -> to
        }
        val out = ArrayList<String>(texts.size)
        for (text in texts) {
            val body = "fromLang=auto-detect&to=" + target +
                "&text=" + URLEncoder.encode(text, "UTF-8") +
                "&token=" + URLEncoder.encode(token, "UTF-8") +
                "&key=" + key
            val request = Request.Builder()
                .url("https://cn.bing.com/ttranslatev3?isVertical=1&IG=" + ig + "&IID=" + iid)
                .header("User-Agent", UA_DESKTOP)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Referer", "https://cn.bing.com/translator")
                .post(body.toRequestBody(FORM))
                .build()
            val value = runCatching {
                client().newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val raw = response.body?.string() ?: return@use null
                    val json = runCatching { JSONObject(raw) }.getOrNull()
                    json?.optJSONArray("translations")?.optJSONObject(0)?.optString("text")
                }
            }.getOrNull()
            if (value.isNullOrBlank()) {
                note("必应", "单段翻译无结果，可能触发限流")
                return null
            }
            out.add(value)
        }
        if (out.size != texts.size) return null
        lastChannel = "必应"
        time("必应", started)
        return out
    }

    private fun youdao(texts: List<String>, to: String): List<String>? {
        if (to != "zh-Hans" && to != "zh-Hant") {
            note("有道", "只用于译成中文，其他目标语言走微软或谷歌")
            return null
        }
        val started = System.currentTimeMillis()
        val out = arrayOfNulls<String>(texts.size)
        val latch = java.util.concurrent.CountDownLatch(texts.size)
        for (i in texts.indices) {
            racePool.execute {
                try {
                    val url = "https://fanyi.youdao.com/translate?&doctype=json&type=AUTO&i=" +
                        URLEncoder.encode(texts[i], "UTF-8")
                    val body = runCatching {
                        client().newCall(
                            Request.Builder().url(url).header("User-Agent", UA_DESKTOP).build(),
                        ).execute().use { response ->
                            if (response.isSuccessful) response.body?.string() else null
                        }
                    }.getOrNull()
                    val json = body?.let { JSONObject(it) }
                    if (json == null || json.optInt("errorCode", -1) != 0) {
                        out[i] = texts[i]
                        return@execute
                    }
                    val first = json.optJSONArray("translateResult")?.optJSONArray(0)
                    val builder = StringBuilder()
                    if (first != null) {
                        for (k in 0 until first.length()) {
                            builder.append(first.optJSONObject(k)?.optString("tgt").orEmpty())
                        }
                    }
                    val value = builder.toString().trim()
                    out[i] = value.ifBlank { texts[i] }
                } finally {
                    latch.countDown()
                }
            }
        }
        runCatching { latch.await(35, java.util.concurrent.TimeUnit.SECONDS) }
        if (out.any { it == null }) {
            note("有道", "部分段落超时没有返回")
            return null
        }
        var changed = 0
        for (i in texts.indices) {
            if (out[i] != null && out[i] != texts[i]) changed++
        }
        if (changed == 0) {
            note("有道", "返回内容与原文一致，可能被限流")
            return null
        }
        lastChannel = "有道"
        time("有道", started)
        return ArrayList(out.map { it ?: "" })
    }

    private fun myMemory(texts: List<String>, to: String): List<String>? {
        val started = System.currentTimeMillis()
        val target = when (to) {
            "zh-Hans" -> "zh-CN"
            "zh-Hant" -> "zh-TW"
            else -> to
        }
        val out = ArrayList<String>(texts.size)
        for (text in texts) {
            val source = BrowserTranslate.detect(text).ifBlank { "en" }.substringBefore('-')
            val url = "https://api.mymemory.translated.net/get?q=" + URLEncoder.encode(text, "UTF-8") +
                "&langpair=" + source + "%7C" + target
            val value = runCatching {
                client().newCall(
                    Request.Builder().url(url).header("User-Agent", UA_DESKTOP).build(),
                ).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val raw = response.body?.string() ?: return@use null
                    val json = runCatching { JSONObject(raw) }.getOrNull() ?: return@use null
                    val status = json.optInt("responseStatus", 200)
                    if (status != 200) return@use null
                    json.optJSONObject("responseData")?.optString("translatedText")?.trim()
                }
            }.getOrNull()
            if (value.isNullOrBlank()) {
                note("MyMemory", "免费额度用尽或接口异常")
                return null
            }
            val cleaned = value.replace("&quot;", "\"")
            if (cleaned.contains("MYMEMORY WARNING", true)) {
                note("MyMemory", "今日免费额度已用完")
                return null
            }
            out.add(cleaned)
        }
        if (out.size != texts.size) return null
        lastChannel = "MyMemory"
        time("MyMemory", started)
        return out
    }

    private fun google(texts: List<String>, to: String): List<String>? {
        val started = System.currentTimeMillis()
        val lang = when (to) {
            "zh-Hans" -> "zh-CN"
            "zh-Hant" -> "zh-TW"
            else -> to
        }
        val out = ArrayList<String>(texts.size)
        for (text in texts) {
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=" +
                lang + "&dt=t&q=" + URLEncoder.encode(text, "UTF-8")
            val value = runCatching {
                client().newCall(
                    Request.Builder().url(url).header("User-Agent", UA_DESKTOP).build(),
                ).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val raw = response.body?.string() ?: return@use null
                    val root = runCatching { JSONArray(raw) }.getOrNull() ?: return@use null
                    val segments = root.optJSONArray(0) ?: return@use null
                    val builder = StringBuilder()
                    for (i in 0 until segments.length()) {
                        builder.append(segments.optJSONArray(i)?.optString(0).orEmpty())
                    }
                    builder.toString().ifBlank { null }
                }
            }.getOrNull()
            if (value.isNullOrBlank()) {
                note("谷歌", "域名在当前网络不可达，通常需要代理")
                return null
            }
            out.add(value)
        }
        if (out.size != texts.size) return null
        lastChannel = "谷歌"
        time("谷歌", started)
        return out
    }

    fun probe(): List<BrowserTranslate.Probe> {
        val sample = "Hello, this is a translation test."
        val out = ArrayList<BrowserTranslate.Probe>()
        fun run(name: String, call: () -> List<String>?) {
            val started = System.currentTimeMillis()
            val value = runCatching { call() }.getOrNull()
            val cost = System.currentTimeMillis() - started
            out.add(
                BrowserTranslate.Probe(
                    name,
                    value != null,
                    if (value == null) {
                        val reason = synchronized(errors) { errors[name] } ?: "无响应"
                        reason + " · " + cost + " 毫秒"
                    } else {
                        "可用，" + cost + " 毫秒，示例：" + value.first()
                    },
                ),
            )
        }
        run("微软") { microsoft(listOf(sample), "zh-Hans") }
        run("必应") { bing(listOf(sample), "zh-Hans") }
        run("MyMemory") { myMemory(listOf(sample), "zh-Hans") }
        run("谷歌") { google(listOf(sample), "zh-Hans") }
        val localStarted = System.currentTimeMillis()
        val local = BrowserLocalTranslate.translate(listOf("hello"), "zh-Hans")
        out.add(
            BrowserTranslate.Probe(
                "本地离线",
                local != null,
                if (local == null) BrowserLocalTranslate.note() else "可用，" + (System.currentTimeMillis() - localStarted) + " 毫秒，示例：" + local.first(),
            ),
        )
        return out
    }

    private const val UA_DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private val JSON = "application/json".toMediaType()

    private val FORM = "application/x-www-form-urlencoded".toMediaType()
}
