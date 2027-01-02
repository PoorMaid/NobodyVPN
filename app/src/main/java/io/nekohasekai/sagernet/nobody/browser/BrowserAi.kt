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

object BrowserAi {

    data class Provider(
        val id: String,
        val name: String,
        val base: String,
        val model: String,
        val keyHint: String,
    )

    const val KIND_NONE = 0
    const val KIND_BUILTIN = 1
    const val KIND_API = 2

    val providers = listOf(
        Provider("builtin", "内置 AI（免密钥，默认）", "", "", ""),
        Provider("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", "sk- 开头的密钥"),
        Provider("openai", "OpenAI 兼容", "https://api.openai.com/v1", "gpt-4o-mini", "sk- 开头的密钥"),
        Provider("moonshot", "Kimi 月之暗面", "https://api.moonshot.cn/v1", "moonshot-v1-8k", "sk- 开头的密钥"),
        Provider("zhipu", "智谱 GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash", "密钥"),
        Provider("custom", "自定义中转站", "", "", "按你的服务商填写"),
        Provider("none", "关闭 AI", "", "", ""),
    )

    val defaultPrompt = "你是网页阅读助手。回答要短、直接、分点，不要客套话。"

    private val client: OkHttpClient get() = NbHttp.api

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

    fun apiReady(): Boolean {
        val provider = current()
        if (provider.id == "none" || provider.id == "builtin") return false
        if (BrowserStore.aiKey.isBlank()) return false
        return baseUrl().isNotBlank() && modelName().isNotBlank()
    }

    fun kind(): Int {
        val provider = current()
        if (provider.id == "builtin") return KIND_BUILTIN
        if (provider.id == "none") return KIND_NONE
        if (apiReady()) return KIND_API
        return if (BrowserStore.aiWebEnabled) KIND_BUILTIN else KIND_NONE
    }

    fun ready(): Boolean = kind() != KIND_NONE

    fun builtinActive(): Boolean = kind() == KIND_BUILTIN

    fun prompt(): String {
        val custom = BrowserStore.aiPrompt.trim()
        return if (custom.isBlank()) defaultPrompt else custom
    }

    fun ask(question: String, context: String, onDone: (Boolean, String) -> Unit) {
        val payload = question + if (context.isBlank()) "" else "\n\n【页面内容】\n" + context.take(4000)
        if (kind() == KIND_BUILTIN) {
            if (BrowserStore.aiHttpEnabled) {
                val messages = ArrayList<Pair<String, String>>()
                messages.add("system" to prompt())
                messages.add("user" to payload)
                BrowserAiHttp.chat(messages) { ok, text ->
                    if (ok) {
                        onDone(true, text)
                    } else if (BrowserStore.aiWebEnabled) {
                        BrowserAiWeb.ask(payload, onDone)
                    } else {
                        onDone(false, text)
                    }
                }
                return
            }
            if (!BrowserStore.aiWebEnabled) {
                onDone(false, "内置 AI 已关闭。请在 AI 设置里重新打开，或填入自己的密钥。")
                return
            }
            BrowserAiWeb.ask(payload, onDone)
            return
        }
        if (kind() == KIND_NONE) {
            onDone(false, "AI 当前是关闭状态。请在 AI 设置里选择「内置 AI」或填入自己的密钥。")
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
                if (BrowserStore.aiWebEnabled) {
                    BrowserAiWeb.ask(payload, onDone)
                    return@io
                }
                onDone(false, reason)
            } else {
                onDone(true, text)
            }
        }
    }

    fun channelName(): String = when (kind()) {
        KIND_BUILTIN -> "内置 AI"
        KIND_API -> providerName()
        else -> "AI 已关闭"
    }

    fun chat(history: List<Pair<String, String>>): String {
        if (kind() == KIND_API) {
            return runCatching { chatRequest(history) }.getOrElse {
                if (BrowserStore.aiWebEnabled) BrowserAiWeb.chatSync(history) else throw it
            }
        }
        if (kind() == KIND_BUILTIN) {
            if (BrowserStore.aiHttpEnabled) {
                val result = runCatching { BrowserAiHttp.chatSync(history) }
                val text = result.getOrNull().orEmpty().trim()
                if (text.isNotBlank()) return text
                val reason = result.exceptionOrNull()
                if (BrowserStore.aiWebEnabled) return BrowserAiWeb.chatSync(history)
                throw IllegalStateException(reason?.message ?: "免密钥接口没有返回内容")
            }
            if (BrowserStore.aiWebEnabled) return BrowserAiWeb.chatSync(history)
        }
        throw IllegalStateException("AI 当前不可用：请在内置 AI 与自有密钥之间选择一项")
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