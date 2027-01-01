package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import okhttp3.MediaType.Companion.toMediaType
import io.nekohasekai.sagernet.nobody.core.NbHttp
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object BrowserReader {

    fun script(): String = """
(function(){
try{
var cands=['article','main','[role=main]'];
var best=null,bestLen=0;
for(var i=0;i<cands.length;i++){
  var list=document.querySelectorAll(cands[i]);
  for(var j=0;j<list.length;j++){
    var t=list[j].innerText||'';
    if(t.length>bestLen){best=list[j];bestLen=t.length;}
  }
}
if(!best||bestLen<400){
  var divs=document.querySelectorAll('div,section');
  for(var k=0;k<divs.length;k++){
    var d=divs[k];
    if(d.children.length>12)continue;
    var t2=d.innerText||'';
    if(t2.length>bestLen){best=d;bestLen=t2.length;}
  }
}
if(!best||bestLen<200){return 'fail';}
var title=document.title||'';
var nodes=best.querySelectorAll('h1,h2,h3,p,li,blockquote,pre');
var html='';
for(var n=0;n<nodes.length;n++){
  var el=nodes[n];
  var txt=(el.innerText||'').trim();
  if(!txt)continue;
  var tag=el.tagName.toLowerCase();
  if(tag==='li'){html+='<li>'+escapeHtml(txt)+'</li>';continue;}
  if(tag==='pre'){html+='<pre>'+escapeHtml(txt)+'</pre>';continue;}
  if(tag==='blockquote'){html+='<blockquote>'+escapeHtml(txt)+'</blockquote>';continue;}
  html+='<'+tag+'>'+escapeHtml(txt)+'</'+tag+'>';
}
if(html.length<200){html='<p>'+escapeHtml(best.innerText).replace(/\n/g,'</p><p>')+'</p>';}
var dark=document.documentElement.getAttribute('data-nb-reader-dark')==='1';
var bg=dark?'#111315':'#ffffff';
var fg=dark?'#e8eaed':'#1a1a1a';
var out='<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>'+
'body{margin:0;padding:18px 16px 60px;background:'+bg+';color:'+fg+';font:17px/1.8 -apple-system,"PingFang SC","Noto Sans CJK SC",sans-serif;}'+
'h1{font-size:24px;line-height:1.4;margin:0 0 6px;}h2{font-size:20px;margin:22px 0 8px;}h3{font-size:18px;margin:18px 0 6px;}'+
'p{margin:0 0 14px;text-align:justify;}li{margin:0 0 8px 20px;}pre{background:rgba(128,128,128,.14);padding:12px;border-radius:8px;overflow:auto;font-size:13px;}'+
'blockquote{margin:0 0 14px;padding-left:12px;border-left:3px solid #888;color:#888;}'+
'a{color:#4c8bf5;}.nb-meta{font-size:12px;color:#888;margin-bottom:18px}'+
'</style></head><body><h1>'+escapeHtml(title)+'</h1><div class="nb-meta">'+escapeHtml(location.href)+'</div>'+html+'</body></html>';
document.open();document.write(out);document.close();
return 'ok';
}catch(e){return 'fail';}
function escapeHtml(s){return String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');}
})()
    """.trimIndent()
}

object BrowserTranslate {

    private val client: OkHttpClient get() = NbHttp.text

    private const val BLOCK = 8

    @Volatile private var cachedToken: String? = null

    @Volatile private var tokenAt = 0L

    fun token(): String? {
        val cached = cachedToken
        if (cached.isNullOrBlank()) return null
        if (System.currentTimeMillis() - tokenAt > 8 * 60 * 1000L) return null
        return cached
    }

    fun putToken(value: String) {
        cachedToken = value
        tokenAt = System.currentTimeMillis()
    }

    fun markEngine(name: String) {
        lastEngine = name
    }

    private fun authToken(): String? {
        val cached = token()
        if (!cached.isNullOrBlank()) return cached
        val fresh = fetchToken()
        if (!fresh.isNullOrBlank()) putToken(fresh)
        return fresh
    }

    private fun fetchToken(): String? = runCatching {
        val request = Request.Builder()
            .url("https://edge.microsoft.com/translate/auth")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string()?.trim()
        }
    }.getOrNull()

    fun translateBatch(texts: List<String>, to: String = "zh-Hans"): List<String> =
        translateBatchOrNull(texts, to) ?: texts

    fun translateBatchOrNull(texts: List<String>, to: String): List<String>? {
        if (texts.isEmpty()) return texts
        val token = authToken() ?: return null
        val payload = JSONArray()
        for (text in texts) payload.put(JSONObject().put("Text", text))
        val request = Request.Builder()
            .url("https://api-edge.cognitive.microsofttranslator.com/translate?from=&to=$to&api-version=3.0")
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                lastEngine = "微软 Edge 通道"
                val array = JSONArray(body)
                val out = ArrayList<String>(texts.size)
                for (i in texts.indices) {
                    val item = array.optJSONObject(i)
                    val translated = item?.optJSONArray("translations")?.optJSONObject(0)?.optString("text")
                    out.add(translated ?: texts[i])
                }
                out
            }
        }.getOrNull()
    }

    fun aiReady(): Boolean =
        BrowserStore.aiKey.isNotBlank() && BrowserStore.aiBaseUrl.isNotBlank() && BrowserStore.aiModel.isNotBlank()

    private fun chatUrl(): String {
        val base = BrowserStore.aiBaseUrl.trim().trimEnd('/')
        if (base.endsWith("/chat/completions")) return base
        return base + "/chat/completions"
    }

    fun aiBatchOrNull(texts: List<String>, to: String): List<String>? {
        if (!aiReady() || texts.isEmpty()) return null
        val target = when (to) {
            "zh-Hans" -> "简体中文"
            "zh-Hant" -> "繁体中文"
            else -> to
        }
        val payload = JSONObject()
            .put("model", BrowserStore.aiModel)
            .put("temperature", 0)
            .put("stream", false)
            .put(
                "messages",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("role", "system")
                            .put(
                                "content",
                                "你是翻译引擎。把用户给出的 JSON 字符串数组逐条翻译为" + target +
                                    "，只输出与输入等长的 JSON 字符串数组，不要输出任何解释、编号或代码块标记。",
                            )
                    )
                    .put(
                        JSONObject()
                            .put("role", "user")
                            .put("content", JSONArray(texts).toString())
                    )
            )
        val request = Request.Builder()
            .url(chatUrl())
            .header("Authorization", "Bearer " + BrowserStore.aiKey)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                val content = JSONObject(body)
                    .optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    ?: return@use null
                val cleaned = content.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
                val start = cleaned.indexOf('[')
                val end = cleaned.lastIndexOf(']')
                if (start < 0 || end <= start) return@use null
                val array = runCatching { JSONArray(cleaned.substring(start, end + 1)) }.getOrNull() ?: return@use null
                if (array.length() != texts.size) return@use null
                val out = ArrayList<String>(texts.size)
                for (i in texts.indices) {
                    val value = array.optString(i)
                    out.add(value.ifBlank { texts[i] })
                }
                lastEngine = "AI 通道"
                out
            }
        }.getOrNull()
    }

    data class Probe(val name: String, val ok: Boolean, val detail: String)

    fun selfTest(): List<Probe> = BrowserTranslateCore.probe()

    private val cache = android.util.LruCache<String, String>(2048)

    init {
        io.nekohasekai.sagernet.nobody.core.NbMem.registerCache("翻译结果", io.nekohasekai.sagernet.nobody.core.NbMem.KIND_TEXT, cache)
    }

    private fun cacheKey(to: String, text: String): String = to + "\u0001" + text

    fun cached(to: String, text: String): String? = cache.get(cacheKey(to, text))

    private val translatePool = io.nekohasekai.sagernet.nobody.core.NbPools.fixed("nb-translate", 4)
    private val translateSub = io.nekohasekai.sagernet.nobody.core.NbPools.fixed("nb-translate-sub", 4)

    fun translateAll(
        texts: List<String>,
        to: String = "zh-Hans",
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ): List<String>? {
        if (texts.isEmpty()) return emptyList()
        BrowserTranslateCore.clearNotes()
        val total = texts.size
        val result = arrayOfNulls<String>(total)
        val answered = java.util.concurrent.atomic.AtomicBoolean(false)
        val finished = java.util.concurrent.atomic.AtomicInteger(0)
        val deadline = System.currentTimeMillis() + 90_000L
        val blocks = ArrayList<IntArray>()
        var cursor = 0
        while (cursor < total) {
            val end = minOf(cursor + BLOCK, total)
            blocks.add(IntArray(end - cursor) { cursor + it })
            cursor = end
        }
        val latch = java.util.concurrent.CountDownLatch(blocks.size)
        for (range in blocks) {
            translatePool.execute {
                try {
                    val part = translateBlock(texts, range, to, deadline, answered, finished, total, onProgress)
                    for (k in range.indices) result[range[k]] = part[k]
                } catch (error: Throwable) {
                    for (k in range.indices) {
                        result[range[k]] = texts[range[k]]
                        report(finished, onProgress, total)
                    }
                } finally {
                    latch.countDown()
                }
            }
        }
        runCatching { latch.await(100, TimeUnit.SECONDS) }
        for (i in 0 until total) if (result[i] == null) result[i] = texts[i]
        if (!answered.get()) return null
        runCatching { onProgress?.invoke(total, total) }
        return ArrayList(result.map { it ?: "" })
    }

    private fun translateBlock(
        texts: List<String>,
        range: IntArray,
        to: String,
        deadline: Long,
        answered: java.util.concurrent.atomic.AtomicBoolean,
        finished: java.util.concurrent.atomic.AtomicInteger,
        total: Int,
        onProgress: ((Int, Int) -> Unit)?,
    ): Array<String> {
        val out = Array(range.size) { texts[range[it]] }
        val todo = ArrayList<Int>()
        val todoText = ArrayList<String>()
        for (k in range.indices) {
            val text = texts[range[k]]
            if (text.length > 1800) {
                out[k] = text.take(1800)
                report(finished, onProgress, total)
                continue
            }
            val hit = cache.get(cacheKey(to, text))
            if (hit != null) {
                out[k] = hit
                report(finished, onProgress, total)
                continue
            }
            todo.add(k)
            todoText.add(text)
        }
        if (todoText.isEmpty()) {
            answered.set(true)
            return out
        }
        if (System.currentTimeMillis() >= deadline) return out
        val windows = ArrayList<IntArray>()
        var cursor = 0
        while (cursor < todoText.size) {
            val end = minOf(cursor + 4, todoText.size)
            windows.add(IntArray(end - cursor) { cursor + it })
            cursor = end
        }
        val values = arrayOfNulls<String>(todoText.size)
        val gate = java.util.concurrent.CountDownLatch(windows.size)
        for (indexes in windows) {
            translateSub.execute {
                try {
                    val chunk = indexes.map { todoText[it] }
                    val piece = BrowserTranslateCore.batch(chunk, to)
                    if (piece != null) {
                        answered.set(true)
                        for (k in indexes.indices) {
                            values[indexes[k]] = piece.getOrElse(k) { chunk[k] }
                            report(finished, onProgress, total)
                        }
                        return@execute
                    }
                    for (k in indexes.indices) {
                        val single = BrowserTranslateCore.batch(listOf(chunk[k]), to)
                        val value = single?.firstOrNull() ?: continue
                        values[indexes[k]] = value
                        answered.set(true)
                        report(finished, onProgress, total)
                    }
                } catch (error: Throwable) {
                } finally {
                    gate.countDown()
                }
            }
        }
        runCatching { gate.await(70, TimeUnit.SECONDS) }
        if (values.all { it == null }) return out
        for (k in todo.indices) {
            val value = values[k] ?: continue
            out[todo[k]] = value
            if (value.isNotBlank() && value != todoText[k]) {
                cache.put(cacheKey(to, todoText[k]), value)
            }
        }
        return out
    }

    private fun report(
        finished: java.util.concurrent.atomic.AtomicInteger,
        onProgress: ((Int, Int) -> Unit)?,
        total: Int,
    ) {
        val now = finished.incrementAndGet()
        runCatching { onProgress?.invoke(minOf(now, total), total) }
    }

    fun detect(text: String): String {
        var han = 0
        var kana = 0
        var hangul = 0
        var cyrillic = 0
        var arabic = 0
        var thai = 0
        var latin = 0
        for (char in text) {
            val code = char.code
            when {
                code in 0x4E00..0x9FFF -> han++
                code in 0x3040..0x30FF -> kana++
                code in 0xAC00..0xD7AF -> hangul++
                code in 0x0400..0x04FF -> cyrillic++
                code in 0x0600..0x06FF -> arabic++
                code in 0x0E00..0x0E7F -> thai++
                code in 0x41..0x7A -> latin++
            }
        }
        val total = han + kana + hangul + cyrillic + arabic + thai + latin
        if (total < 4) return ""
        return when {
            kana > total / 8 -> "ja"
            hangul > total / 6 -> "ko"
            han > total / 2 -> "zh"
            cyrillic > total / 3 -> "ru"
            arabic > total / 3 -> "ar"
            thai > total / 3 -> "th"
            latin > total / 2 -> "en"
            else -> ""
        }
    }

    fun sameLang(from: String, to: String): Boolean {
        val a = from.substringBefore('-')
        val b = to.substringBefore('-')
        if (a.isBlank()) return false
        if (a != b) return false
        if (a != "zh") return true
        return !(from == "zh-Hans" && to == "zh-Hant" || from == "zh-Hant" && to == "zh-Hans")
    }

    @Volatile private var lastEngine = ""

    fun engineName(): String {
        if (lastEngine.isNotBlank()) return lastEngine
        val mode = BrowserStore.translateEngine
        return when (mode) {
            BrowserTranslateCore.MODE_LOCAL -> "本地离线"
            BrowserTranslateCore.MODE_MICROSOFT -> "微软必应（失败自动换 MyMemory）"
            BrowserTranslateCore.MODE_GOOGLE -> "谷歌（失败自动换 MyMemory）"
            else -> if (aiReady()) "智能（AI／微软／必应竞速，全部失败换 MyMemory 与谷歌）" else "智能（微软／必应竞速，全部失败换 MyMemory 与谷歌）"
        }
    }

    fun failureNote(): String {
        val lines = BrowserTranslateCore.notes()
        return "翻译通道全部失败：" + lines.joinToString("；") + "。可在引擎里切换到本地离线，或连上节点后重试"
    }

    fun engineKnown(): Boolean = lastEngine.isNotBlank()

    private fun googleBatch(texts: List<String>, to: String): List<String>? {
        val out = ArrayList<String>(texts.size)
        for (text in texts) {
            val translated = googleOne(text, to) ?: return if (out.isEmpty()) null else out
            out.add(translated)
        }
        return out
    }

    private fun googleOne(text: String, to: String): String? = runCatching {
        val lang = when (to) {
            "zh-Hans" -> "zh-CN"
            "zh-Hant" -> "zh-TW"
            else -> to
        }
        val encoded = java.net.URLEncoder.encode(text, "UTF-8")
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=" +
            lang + "&dt=t&q=" + encoded
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            val root = JSONArray(body)
            val segments = root.optJSONArray(0) ?: return null
            val builder = StringBuilder()
            for (i in 0 until segments.length()) {
                val piece = segments.optJSONArray(i)?.optString(0).orEmpty()
                builder.append(piece)
            }
            lastEngine = "Google 备用通道"
            builder.toString().ifBlank { null }
        }
    }.getOrNull()

    val targets: List<Pair<String, String>> = listOf(
        "zh-Hans" to "中文（简体）",
        "zh-Hant" to "中文（繁体）",
        "en" to "英语",
        "ja" to "日语",
        "ko" to "韩语",
        "fr" to "法语",
        "de" to "德语",
        "ru" to "俄语",
        "es" to "西班牙语",
        "pt" to "葡萄牙语",
        "it" to "意大利语",
        "ar" to "阿拉伯语",
        "th" to "泰语",
        "vi" to "越南语",
        "id" to "印尼语",
        "tr" to "土耳其语",
        "hi" to "印地语",
        "ms" to "马来语",
    )

    fun targetLabel(code: String): String = targets.firstOrNull { it.first == code }?.second ?: code
}
