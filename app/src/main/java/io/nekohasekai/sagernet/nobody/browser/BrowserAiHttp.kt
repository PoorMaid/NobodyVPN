package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.core.NbHttp
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.data.BrowserStore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import android.util.Base64

object BrowserAiHttp {

    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"

    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    data class Engine(val id: String, val label: String, val model: String, val note: String)

    val engines = listOf(
        Engine("nokeep", "nokeep · 免登录", "auto", "浏览器校验题自动解 PBKDF2，出 SSE 真回答"),
        Engine("chagpt", "chagpt.ai · Gemini 2.5 Flash-Lite", "", "POST /api/chat 直接回流式，免登录"),
        Engine("gptme", "gpt.me · DeepSeek V4.1 Flash", "gpt-6-1-terra", "每轮消耗站内 credits"),
        Engine("pollinations", "Pollinations · openai-fast", "openai-fast", "免登录不限次，偶发排队"),
    )

    private val random = SecureRandom()

    @Volatile private var visitor = ""

    @Volatile private var guardHeader = ""

    @Volatile private var guardUntil = 0L

    @Volatile var onProgress: ((String) -> Unit)? = null

    fun enabled(): List<Engine> {
        val raw = BrowserStore.aiEngines.trim()
        if (raw.isBlank()) return engines
        val keep = raw.split(",").map { it.trim().lowercase() }.toSet()
        val out = engines.filter { keep.contains(it.id) }
        return if (out.isEmpty()) engines else out
    }

    fun countText(): String = enabled().size.toString() + " / " + engines.size + " 个"

    private fun hex(bytes: Int = 16): String {
        val data = ByteArray(bytes)
        random.nextBytes(data)
        val sb = StringBuilder()
        for (b in data) sb.append(String.format("%02x", b))
        return sb.toString()
    }

    private fun visitorId(): String {
        var id = visitor
        if (id.isBlank()) {
            id = hex(16)
            visitor = id
        }
        return id
    }

    private fun messagesJson(history: List<Pair<String, String>>): String {
        val arr = JSONArray()
        for ((role, content) in history) {
            arr.put(JSONObject().put("role", role).put("content", content))
        }
        return arr.toString()
    }

    private fun pbkdf2(password: ByteArray, salt: ByteArray, iterations: Int, keyLength: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        val blockSize = 32
        val blocks = (keyLength + blockSize - 1) / blockSize
        val out = ByteArray(blocks * blockSize)
        for (block in 1..blocks) {
            mac.update(salt)
            mac.update(byteArrayOf(((block shr 24) and 0xff).toByte(), ((block shr 16) and 0xff).toByte(), ((block shr 8) and 0xff).toByte(), (block and 0xff).toByte()))
            var u = mac.doFinal()
            val t = u.copyOf()
            for (round in 1 until iterations.coerceAtLeast(1)) {
                u = mac.doFinal(u)
                for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
            }
            System.arraycopy(t, 0, out, (block - 1) * blockSize, blockSize)
        }
        return out.copyOf(keyLength)
    }

    private fun solve(challenge: JSONObject, timeoutMs: Long): JSONObject? {
        val params = challenge.optJSONObject("parameters") ?: return null
        val nonce = runCatching { hexToBytes(params.optString("nonce")) }.getOrNull() ?: return null
        val salt = runCatching { hexToBytes(params.optString("salt")) }.getOrNull() ?: return null
        val prefix = params.optString("keyPrefix").lowercase()
        val cost = params.optInt("cost", 1000).coerceAtLeast(1)
        val keyLength = params.optInt("keyLength", 32).coerceAtLeast(16)
        val start = System.currentTimeMillis()
        var counter = 0
        while (counter < 4_000_000) {
            if (System.currentTimeMillis() - start > timeoutMs) return null
            val mixed = ByteArray(nonce.size + 4)
            System.arraycopy(nonce, 0, mixed, 0, nonce.size)
            mixed[nonce.size] = ((counter shr 24) and 0xff).toByte()
            mixed[nonce.size + 1] = ((counter shr 16) and 0xff).toByte()
            mixed[nonce.size + 2] = ((counter shr 8) and 0xff).toByte()
            mixed[nonce.size + 3] = (counter and 0xff).toByte()
            val key = pbkdf2(mixed, salt, cost, keyLength)
            val text = toHex(key)
            if (text.startsWith(prefix)) {
                return JSONObject()
                    .put("counter", counter)
                    .put("derivedKey", text)
                    .put("time", System.currentTimeMillis() - start)
            }
            counter++
        }
        return null
    }

    private fun hexToBytes(text: String): ByteArray {
        val clean = text.trim()
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun toHex(data: ByteArray): String {
        val sb = StringBuilder()
        for (b in data) sb.append(String.format("%02x", b))
        return sb.toString()
    }

    private fun guardFor(challenge: JSONObject, timeoutMs: Long): String {
        val solution = solve(challenge, timeoutMs) ?: return ""
        val payload = JSONObject().put("k", JSONObject().put("challenge", challenge).put("solution", solution))
        val encoded = Base64.encodeToString(payload.toString().toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val expires = challenge.optJSONObject("parameters")?.optLong("expiresAt", 0L) ?: 0L
        guardHeader = encoded
        guardUntil = if (expires > 0) expires * 1000 else System.currentTimeMillis() + 600_000
        return encoded
    }

    private fun callNokeep(history: List<Pair<String, String>>): String {
        val body = JSONObject().put("messages", JSONArray(messagesJson(history)))
        val model = engines.first().model
        if (!model.equals("auto", ignoreCase = true)) body.put("model", model)
        val payload = body.toString()
        var response = post("https://nokeep.ai/api/chat", payload, nokeepHeaders())
        if (response.first == 402) {
            val challenge = runCatching { JSONObject(response.second).optJSONObject("challenge") }.getOrNull()
                ?: throw IllegalStateException("nokeep 校验题缺失")
            guardHeader = ""
            val guard = guardFor(challenge, 45_000)
            if (guard.isBlank()) throw IllegalStateException("nokeep 校验题解算超时")
            response = post("https://nokeep.ai/api/chat", payload, nokeepHeaders())
        }
        if (response.first == 403) throw IllegalStateException("nokeep 拒绝请求 403")
        if (response.first >= 400) throw IllegalStateException("nokeep HTTP " + response.first)
        val text = readSse(response.second)
        if (text.isBlank()) throw IllegalStateException("nokeep 空回复")
        return text
    }

    private fun nokeepHeaders(): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        map["Content-Type"] = "application/json"
        map["Accept"] = "text/event-stream"
        map["Origin"] = "https://nokeep.ai"
        map["Referer"] = "https://nokeep.ai/chat"
        map["User-Agent"] = UA
        map["x-nokeep-visitor"] = visitorId()
        val guard = guardHeader
        if (guard.isNotBlank() && System.currentTimeMillis() < guardUntil) map["x-freeguard"] = guard
        return map
    }

    private fun callChagpt(history: List<Pair<String, String>>): String {
        val body = JSONObject()
            .put("messages", JSONArray(messagesJson(history)))
            .put("stream", true)
        val headers = LinkedHashMap<String, String>()
        headers["Content-Type"] = "application/json"
        headers["Accept"] = "text/event-stream"
        headers["Origin"] = "https://chagpt.ai"
        headers["Referer"] = "https://chagpt.ai/zh"
        headers["User-Agent"] = UA
        val response = post("https://chagpt.ai/api/chat", body.toString(), headers)
        if (response.first >= 400) throw IllegalStateException("chagpt.ai HTTP " + response.first)
        val text = readSse(response.second)
        if (text.isBlank()) throw IllegalStateException("chagpt.ai 空回复")
        return text
    }

    private fun callGptme(history: List<Pair<String, String>>): String {
        val engine = engines.first { it.id == "gptme" }
        val body = JSONObject()
            .put("messages", JSONArray(messagesJson(history)))
            .put("model", engine.model)
            .put("stream", true)
        val headers = LinkedHashMap<String, String>()
        headers["Content-Type"] = "application/json"
        headers["Accept"] = "text/event-stream"
        headers["Origin"] = "https://gpt.me"
        headers["Referer"] = "https://gpt.me/"
        headers["User-Agent"] = UA
        val response = post("https://gpt.me/api/chat", body.toString(), headers)
        if (response.first >= 400) throw IllegalStateException("gpt.me HTTP " + response.first)
        val text = readSse(response.second)
        if (text.isBlank()) throw IllegalStateException("gpt.me 空回复")
        return text
    }

    private fun callPollinations(history: List<Pair<String, String>>): String {
        val body = JSONObject()
            .put("model", "openai-fast")
            .put("messages", JSONArray(messagesJson(history)))
            .put("referrer", "nobodyvpn")
            .put("stream", true)
        val headers = LinkedHashMap<String, String>()
        headers["Content-Type"] = "application/json"
        headers["Accept"] = "text/event-stream"
        headers["User-Agent"] = UA
        val response = post("https://text.pollinations.ai/openai", body.toString(), headers)
        if (response.first >= 400) throw IllegalStateException("Pollinations HTTP " + response.first)
        val text = readSse(response.second)
        if (text.isNotBlank()) return text
        throw IllegalStateException("Pollinations 空回复")
    }

    private fun post(url: String, payload: String, headers: Map<String, String>): Pair<Int, String> {
        val client = NbHttp.of(15, 180, 20)
        val builder = Request.Builder().url(url).post(payload.toRequestBody(JSON_TYPE))
        for ((key, value) in headers) builder.header(key, value)
        client.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            return response.code to raw
        }
    }

    fun readSse(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return ""
        if (!text.contains("data:")) return extractJson(text)
        val builder = StringBuilder()
        for (line in text.split("\n")) {
            val row = line.trim()
            if (!row.startsWith("data:")) continue
            val data = row.removePrefix("data:").trim()
            if (data == "[DONE]" || data == "DONE") break
            val piece = runCatching {
                val obj = JSONObject(data)
                val choices = obj.optJSONArray("choices")
                if (choices != null && choices.length() > 0) {
                    val first = choices.optJSONObject(0)
                    first?.optJSONObject("delta")?.optString("content").orEmpty()
                } else ""
            }.getOrDefault("")
            if (piece.isNotEmpty()) builder.append(piece)
        }
        return builder.toString().trim()
    }

    private fun extractJson(raw: String): String {
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return raw
        val choices = obj.optJSONArray("choices")
        if (choices != null && choices.length() > 0) {
            val first = choices.optJSONObject(0)
            val content = first?.optJSONObject("message")?.optString("content").orEmpty()
            if (content.isNotBlank()) return content.trim()
        }
        for (key in listOf("content", "text", "answer", "message", "result")) {
            val value = obj.optString(key)
            if (value.isNotBlank()) return value.trim()
        }
        return ""
    }

    fun chat(history: List<Pair<String, String>>, onDone: (Boolean, String) -> Unit) {
        val list = enabled()
        if (list.isEmpty()) {
            onDone(false, "免密钥接口全部关闭")
            return
        }
        NbTask.io {
            val reasons = ArrayList<String>()
            for (index in list.indices) {
                val engine = list[index]
                onProgress?.invoke("接口 " + (index + 1) + "/" + list.size + " · " + engine.label)
                val result = runCatching {
                    when (engine.id) {
                        "nokeep" -> callNokeep(history)
                        "chagpt" -> callChagpt(history)
                        "gptme" -> callGptme(history)
                        else -> callPollinations(history)
                    }
                }
                val text = result.getOrNull().orEmpty().trim()
                if (text.isNotBlank()) {
                    onDone(true, text)
                    return@io
                }
                val reason = result.exceptionOrNull()?.message ?: "没有返回内容"
                reasons.add(engine.label + "：" + reason)
                onProgress?.invoke("换下一个接口 · " + engine.label + " " + reason)
            }
            onDone(false, "免密钥接口都没走通：" + reasons.joinToString("；"))
        }
    }

    fun chatSync(history: List<Pair<String, String>>): String {
        val latch = java.util.concurrent.CountDownLatch(1)
        var ok = false
        var text = ""
        chat(history) { good, out ->
            ok = good
            text = out
            latch.countDown()
        }
        if (!latch.await(200, java.util.concurrent.TimeUnit.SECONDS)) {
            throw IllegalStateException("接口通道超时")
        }
        if (!ok) throw IllegalStateException(text.ifBlank { "接口通道没有返回内容" })
        return text
    }

    fun ping(onDone: (String) -> Unit) {
        NbTask.io {
            val list = enabled()
            if (list.isEmpty()) {
                onDone("免密钥接口全部关闭")
                return@io
            }
            val lines = ArrayList<String>()
            val probe = listOf("user" to "只回复两个字：在线")
            for (engine in list) {
                val start = System.currentTimeMillis()
                val result = runCatching {
                    when (engine.id) {
                        "nokeep" -> callNokeep(probe)
                        "chagpt" -> callChagpt(probe)
                        "gptme" -> callGptme(probe)
                        else -> callPollinations(probe)
                    }
                }
                val ms = System.currentTimeMillis() - start
                val ok = result.getOrNull().orEmpty().trim()
                val detail = if (ok.isNotBlank()) ok.take(40) else (result.exceptionOrNull()?.message ?: "无返回").take(60)
                lines.add(engine.label + " · " + ms + "ms · " + detail)
            }
            onDone(lines.joinToString("\n"))
        }
    }
}
