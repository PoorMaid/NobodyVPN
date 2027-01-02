package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

object BrowserAiAgent {

    private const val MAX_STEPS = 16
    private const val STEP_TIMEOUT = 200L
    private const val MAX_HISTORY = 14
    private const val TOOL_RESULT_LIMIT = 1200

    @Volatile private var stopped = false

    fun available(): Boolean = BrowserAi.ready() || BrowserStore.aiWebEnabled

    fun cancel() {
        stopped = true
    }

    fun run(
        instruction: String,
        onEvent: (String) -> Unit,
        onConfirm: ((String, JSONObject, (Boolean) -> Unit) -> Unit)? = null,
        onDone: (Boolean, String) -> Unit,
    ) {
        stopped = false
        val task = instruction.trim()
        if (task.isEmpty()) {
            onDone(false, "先写一句要让 AI 做什么")
            return
        }
        if (!available()) {
            onDone(false, "还没有可用的 AI：在设置里填 API 密钥，或打开内置免费通道")
            return
        }
        NbTask.io {
            onEvent("① 读取当前页面")
            val info = pageInfo()
            if (info.first.isBlank() || info.first == "about:blank") {
                onDone(false, "现在没有打开的网页，先在浏览器里打开一个页面")
                return@io
            }
            onEvent("   页面：" + info.first.take(120))
            BrowserAiWeb.onProgress = { note -> onEvent("   " + note) }
            BrowserAiHttp.onProgress = { note -> onEvent("   " + note) }
            val history = ArrayList<Pair<String, String>>()
            history.add("system" to systemPrompt(info.first, info.second))
            history.add("user" to task)
            var steps = 0
            var denied = 0
            var answer = ""
            var failure = ""
            while (!stopped) {
                onEvent("② 第 " + (steps + 1) + " 轮 · 交给 AI 决策")
                val reply = try {
                    askWithTimeout(trimHistory(history))
                } catch (error: Throwable) {
                    failure = error.message ?: "AI 调用失败"
                    break
                }
                if (reply.isBlank()) {
                    failure = "AI 返回了空内容"
                    break
                }
                val call = parseCall(reply)
                if (call == null) {
                    answer = reply.trim()
                    break
                }
                val name = call.first
                val args = call.second
                if (name == "done") {
                    answer = args.optString("answer").ifBlank { "完成" }
                    break
                }
                if (steps >= MAX_STEPS) {
                    answer = "到步骤上限了，当前进展：\n" + reply.trim().take(600)
                    break
                }
                val block = blockedReason(name)
                if (block.isNotEmpty()) {
                    denied++
                    onEvent("! 需要「" + block + "」权限：" + name)
                    if (denied > 3) {
                        answer = "这一步要「" + block + "」，在 AI 助手页面把对应权限打开后重试。"
                        break
                    }
                    history.add("assistant" to reply)
                    history.add("user" to "用户关掉了「" + block + "」权限，$name 现在不能执行。请只用已允许的工具，或直接给答案。")
                    continue
                }
                if (name in BrowserAiTools.writable && !BrowserStore.aiFullPower &&
                    BrowserStore.aiConfirmWrites && onConfirm != null
                ) {
                    onEvent("? " + name + " 等待确认")
                    if (!askConfirm(name, args, onConfirm)) {
                        history.add("assistant" to reply)
                        history.add("user" to "用户拒绝了 $name 这一次操作。不要重复同一动作，换个思路或说明需要用户手动做什么。")
                        denied++
                        if (denied > 3) {
                            answer = "连续被拒绝，先停在这里。"
                            break
                        }
                        continue
                    }
                }
                onEvent("→ " + name + " " + args.toString().take(160))
                val result = runTool(name, args)
                val brief = if (result.length > 240) result.take(240) + "…" else result
                onEvent("← " + brief)
                history.add("assistant" to reply)
                history.add("user" to "工具结果（" + name + "）：" + result.take(TOOL_RESULT_LIMIT))
                steps++
            }
            BrowserAiWeb.onProgress = null
            BrowserAiHttp.onProgress = null
            if (stopped) {
                onDone(false, "已停止")
                return@io
            }
            if (answer.isNotBlank()) {
                onDone(true, answer)
            } else {
                onDone(false, failure.ifBlank { "AI 没有给出答复" })
            }
        }
    }

    private fun trimHistory(history: List<Pair<String, String>>): List<Pair<String, String>> {
        if (history.size <= MAX_HISTORY) return history
        val head = history.first()
        val tail = history.subList(history.size - (MAX_HISTORY - 1), history.size)
        val out = ArrayList<Pair<String, String>>(MAX_HISTORY)
        out.add(head)
        out.addAll(tail)
        return out
    }

    private fun askWithTimeout(history: List<Pair<String, String>>): String {
        val result = AtomicReference<String?>(null)
        val error = AtomicReference<Throwable?>(null)
        val finished = AtomicBoolean(false)
        val worker = Thread({
            try {
                result.set(BrowserAi.chat(history))
            } catch (throwable: Throwable) {
                error.set(throwable)
            } finally {
                finished.set(true)
            }
        }, "nobody-ai-step")
        worker.isDaemon = true
        worker.start()
        val deadline = System.currentTimeMillis() + STEP_TIMEOUT * 1000
        while (System.currentTimeMillis() < deadline) {
            if (finished.get()) break
            if (stopped) throw IllegalStateException("已停止")
            Thread.sleep(120L)
        }
        if (!finished.get()) {
            worker.interrupt()
            throw IllegalStateException("AI 在 " + STEP_TIMEOUT + " 秒内没有返回，检查网络或换一个通道")
        }
        error.get()?.let { throw it }
        return result.get().orEmpty()
    }

    private fun blockedReason(name: String): String {
        if (BrowserStore.aiFullPower) return ""
        if (name in BrowserAiTools.writable && !BrowserStore.aiAllowDom) return "操作页面"
        if (name in BrowserAiTools.needScript && !BrowserStore.aiAllowScript) return "执行脚本"
        if (name in BrowserAiTools.needNav && !BrowserStore.aiAllowNav) return "打开链接与前进后退"
        if (name in BrowserAiTools.needSettings && !BrowserStore.aiAllowSettings) return "改浏览器设置"
        if (name in BrowserAiTools.needClipboard && !BrowserStore.aiAllowClipboard) return "下载与写剪贴板"
        return ""
    }

    private fun levelText(): String = if (BrowserStore.aiFullPower) {
        "全部放开：可以直接点、输入、执行脚本、开关浏览器功能、打开链接、下载、复制，不需要申请"
    } else {
        buildString {
            append("按分项控制：")
            append(if (BrowserStore.aiAllowDom) "可改页面" else "只能读页面")
            append(if (BrowserStore.aiAllowScript) "、可执行脚本" else "")
            append(if (BrowserStore.aiAllowNav) "、可跳转" else "")
            append(if (BrowserStore.aiAllowSettings) "、可改设置" else "")
            append(if (BrowserStore.aiAllowClipboard) "、可下载与复制" else "")
            if (BrowserStore.aiAllowDom && BrowserStore.aiConfirmWrites) append("；每次动手前要用户确认")
        }
    }

    private fun systemPrompt(url: String, title: String): String {
        return "你是手机浏览器里的操作助手，本轮权限：" + levelText() + "。\n" +
            "能用工具就直接做，不要反问、不要申请权限、不要输出计划，做完再一句话汇报结果。\n" +
            "可用工具：\n" + BrowserAiTools.spec() + "\n" +
            "输出规则：\n" +
            "1. 要用工具时只输出一行 JSON：{\"tool\":\"工具名\",\"args\":{...}}，不要解释、不要代码围栏。\n" +
            "2. 一次只调用一个工具，等结果再决定下一步；最多 16 步，够用就停。\n" +
            "3. 任务完成，或用户只是问信息，就用 {\"tool\":\"done\",\"args\":{\"answer\":\"答复\"}} 结束。\n" +
            "4. 不要编造页面内容；不确定就先 read_page 或 page_info。\n" +
            "5. 点按输入前先用 query 确认元素在，找不到就换文字匹配，或直接用 eval 操作。\n" +
            "6. 要打开新地址用 open_url；要存文件用 download_page；要记住数值用 storage。\n" +
            "7. 答复用中文，短、直接、分点，不要客套。\n" +
            "当前页面：" + url + "\n页面标题：" + title
    }

    private fun pageInfo(): Pair<String, String> {
        val view = DevtoolsAgent.web() ?: return "" to ""
        var url = ""
        var title = ""
        val latch = CountDownLatch(1)
        NbUi.post {
            runCatching {
                url = view.url.orEmpty()
                title = view.title.orEmpty()
            }
            latch.countDown()
        }
        latch.await(3, TimeUnit.SECONDS)
        return url to title
    }

    private fun askConfirm(
        name: String,
        args: JSONObject,
        onConfirm: (String, JSONObject, (Boolean) -> Unit) -> Unit,
    ): Boolean {
        val latch = CountDownLatch(1)
        val allowed = java.util.concurrent.atomic.AtomicBoolean(false)
        NbUi.post {
            runCatching {
                onConfirm(name, args) { ok ->
                    allowed.set(ok)
                    latch.countDown()
                }
            }.onFailure { latch.countDown() }
        }
        latch.await(60, TimeUnit.SECONDS)
        return allowed.get()
    }

    private fun runTool(name: String, args: JSONObject): String {
        val latch = CountDownLatch(1)
        var output = "{\"ok\":false,\"error\":\"没有结果\"}"
        NbUi.post {
            BrowserAiTools.run(DevtoolsAgent.web(), name, args) { text ->
                output = text
                latch.countDown()
            }
        }
        if (!latch.await(10, TimeUnit.SECONDS)) return "{\"ok\":false,\"error\":\"工具执行超时\"}"
        return output
    }

    private fun parseCall(reply: String): Pair<String, JSONObject>? {
        val text = reply.trim()
        val start = text.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var end = -1
        for (index in start until text.length) {
            when (text[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        end = index
                        break
                    }
                }
            }
        }
        if (end < 0) return null
        val json = runCatching { JSONObject(text.substring(start, end + 1)) }.getOrNull() ?: return null
        val tool = json.optString("tool")
        if (tool.isBlank()) return null
        return tool to (json.optJSONObject("args") ?: JSONObject())
    }
}