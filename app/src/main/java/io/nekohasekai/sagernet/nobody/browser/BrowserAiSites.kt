package io.nekohasekai.sagernet.nobody.browser

object BrowserAiSites {

    data class Preset(val host: String, val name: String, val url: String, val login: Boolean, val note: String)

    val presets: List<Preset> = listOf(
        Preset("gpt.me", "GPT.me", "https://gpt.me/zh/chat", false, "免登录，接口与网页都通"),
        Preset("chagpt.ai", "ChaGPT", "https://chagpt.ai/zh/chat", false, "免登录，接口与网页都通"),
        Preset("nokeep.ai", "nokeep", "https://nokeep.ai/chat?lang=zh", false, "免登录，接口自动解校验题"),
        Preset("codenews.cc", "CodeNews", "https://codenews.cc/chatgpt", false, "免登录，只能回车发送，有人机校验"),
        Preset("homiwork.com", "Homi", "https://homiwork.com/zh-hans/app/chat", false, "免登录，服务端渲染"),
        Preset("agent123.codenews.cc", "Agent123", "https://agent123.codenews.cc/", false, "免登录，前端渲染，需诊断确认"),
        Preset("doubao.com", "豆包", "https://www.doubao.com/chat/", true, "需登录"),
        Preset("yuanbao.tencent.com", "腾讯元宝", "https://yuanbao.tencent.com/chat", true, "需登录"),
        Preset("deepseek.com", "DeepSeek", "https://chat.deepseek.com/", true, "需登录"),
        Preset("kimi.com", "Kimi", "https://www.kimi.com/", true, "需登录"),
        Preset("chatgpt.com", "ChatGPT", "https://chatgpt.com/", true, "需登录"),
        Preset("claude.ai", "Claude", "https://claude.ai/new", true, "需登录"),
        Preset("gemini.google.com", "Gemini", "https://gemini.google.com/app", true, "需登录"),
        Preset("grok.com", "Grok", "https://grok.com/", true, "需登录"),
        Preset("qwen.ai", "Qwen", "https://chat.qwen.ai/", true, "需登录"),
        Preset("perplexity.ai", "Perplexity", "https://www.perplexity.ai/", true, "需登录"),
        Preset("z.ai", "Z.ai", "https://chat.z.ai/", true, "需登录")
    )

    fun free(): List<Preset> = presets.filter { !it.login }

    fun urls(): List<String> = presets.map { it.url }

    fun byHost(raw: String): Preset? {
        val host = BrowserUrl.hostOf(raw).lowercase()
        if (host.isBlank()) return null
        return presets.firstOrNull { host == it.host || host.endsWith("." + it.host) || host.contains(it.host) }
    }

    fun label(raw: String): String {
        val hit = byHost(raw) ?: return BrowserUrl.hostOf(raw)
        return hit.name
    }
}
