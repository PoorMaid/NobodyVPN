package io.nekohasekai.sagernet.nobody.browser

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object BrowserAi {

    data class Provider(
        val id: String,
        val name: String,
        val base: String,
        val model: String,
        val keyHint: String,
    )

    val providers = listOf(
        Provider("none", "无", "", "", ""),
        Provider("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", "sk- 开头的密钥"),
        Provider("openai", "OpenAI 兼容", "https://api.openai.com/v1", "gpt-4o-mini", "sk- 开头的密钥"),
        Provider("moonshot", "Kimi 月之暗面", "https://api.moonshot.cn/v1", "moonshot-v1-8k", "sk- 开头的密钥"),
        Provider("zhipu", "智谱 GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash", "密钥"),
        Provider("custom", "自定义中转站", "", "", "按你的服务商填写"),
    )

    val defaultPrompt = "你是网页阅读助手。回答要短、直接、分点，不要客套话。"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun current(): Provider = providers.firstOrNull { it.id == BrowserStore.aiProvider } ?: providers[0]

    fun providerName(): String = current().name

    fun baseUrl(): String {
        val custom = BrowserStore.aiBaseUrl.trim().trimEnd('/')
        if (custom.isNotBlank()) return custom
        return current().base.trimEnd('/')
    }

    fun modelName(): String {
        val custom = BrowserStore.aiModel.trim()
        if (custom.isNotBlank()) return custom
        return current().model
    }

    fun ready(): Boolean {
        val provider = current()
        if (provider.id == "none") return false
        if (BrowserStore.aiKey.isBlank()) return false
        return baseUrl().isNotBlank() && modelName().isNotBlank()
    }

    fun prompt(): String {
        val custom = BrowserStore.aiPrompt.trim()
        return if (custom.isBlank()) defaultPrompt else custom
    }

    fun ask(question: String, context: String, onDone: (Boolean, String) -> Unit) {
        if (!ready()) {
            if (BrowserStore.aiWebEnabled) {
                BrowserAiWeb.ask(question + if (context.isBlank()) "" else "\n\n【页面内容】\n" + context.take(4000), onDone)
                return
            }
            onDone(false, "当前没有可用的 AI 通道。请在内置通道与自定义服务之间选择一项。")
            return
        }
        val base = baseUrl()
        val url = if (base.endsWith("/chat/completions")) base else base + "/chat/completions"
        io.nekohasekai.sagernet.nobody.core.NbTask.io {
            val result = runCatching { request(url, question, context) }
            val error = result.exceptionOrNull()
            val text = result.getOrNull()
            if (text.isNullOrBlank()) {
                val reason = when {
                    error == null -> "服务没有返回内容"
                    error.message?.contains("401") == true -> "密钥不对，401 未授权"
                    error.message?.contains("403") == true -> "密钥没有权限，403"
                    error.message?.contains("404") == true -> "地址或模型名不对，404"
                    error.message?.contains("429") == true -> "请求太频繁或被限流，429"
                    error is java.net.UnknownHostException -> "域名解析失败，检查网络或代理"
                    error is java.net.SocketTimeoutException -> "请求超时，服务商可能在排队"
                    else -> "请求失败：" + (error.message ?: "未知错误")
                }
                onDone(false, reason)
            } else {
                onDone(true, text)
            }
        }
    }

    fun channelName(): String = when {
        ready() -> providerName()
        BrowserStore.aiWebEnabled -> "内置免费通道"
        else -> "未配置"
    }

    fun chat(history: List<Pair<String, String>>): String {
        if (ready()) return chatRequest(history)
        if (BrowserStore.aiWebEnabled) return BrowserAiWeb.chatSync(history)
        throw IllegalStateException("没有可用的 AI 通道：填一个 API 密钥，或打开内置免费通道")
    }

    private fun chatRequest(history: List<Pair<String, String>>): String {
        val base = baseUrl()
        val url = if (base.endsWith("/chat/completions")) base else base + "/chat/completions"
        val messages = JSONArray()
        for ((role, content) in history) {
            messages.put(JSONObject().put("role", role).put("content", content))
        }
        return postMessages(url, messages)
    }

    private fun request(url: String, question: String, context: String): String {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", prompt()))
        val user = if (context.isBlank()) question else "网页内容：\n" + context + "\n\n我的要求：" + question
        messages.put(JSONObject().put("role", "user").put("content", user))
        return postMessages(url, messages)
    }

    private fun postMessages(url: String, messages: JSONArray): String {
        val payload = JSONObject()
            .put("model", modelName())
            .put("messages", messages)
            .put("temperature", 0.4)
            .put("stream", false)
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer " + BrowserStore.aiKey.trim())
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(response.code.toString() + " " + body.take(120))
            }
            val root = JSONObject(body)
            val choices = root.optJSONArray("choices")
            val first = choices?.optJSONObject(0)
            val message = first?.optJSONObject("message")
            val content = message?.optString("content").orEmpty()
            if (content.isNotBlank()) return content
            val delta = first?.optJSONObject("delta")
            return delta?.optString("content").orEmpty()
        }
    }

    fun pageContext(onReady: (String) -> Unit) {
        val view = DevtoolsAgent.web()
        if (view == null) {
            onReady("")
            return
        }
        runCatching {
            view.evaluateJavascript(
                "(function(){var t=(document.body&&document.body.innerText)||'';t=t.replace(/\\n{3,}/g,'\\n\\n').trim();return t.slice(0,6000);})()",
            ) { raw ->
                val text = if (raw.isNullOrBlank() || raw == "null") "" else {
                    runCatching { JSONObject("{\"v\":" + raw + "}").optString("v") }.getOrElse { "" }
                }
                onReady(text)
            }
        }.onFailure { onReady("") }
    }
}