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

    private const val MAX_STEPS = 60
    private const val MAX_STEPS_FREE = Int.MAX_VALUE

    private fun stepCap(): Int = if (BrowserStore.aiStepLimit) MAX_STEPS else MAX_STEPS_FREE
    private const val STEP_TIMEOUT = 75L
    private const val MAX_HISTORY = 18
    private const val TOOL_RESULT_LIMIT = 1400
    private const val DIGEST_LIMIT = 1400
    private const val REPAIR_LIMIT = 3
    private const val STALL_LIMIT = 8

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
            val trail = StringBuilder()
            val emit: (String) -> Unit = { line ->
                trail.append(line).append("\n")
                if (trail.length > 4000) trail.delete(0, trail.length - 4000)
                onEvent(line)
            }
            val apiMemory = BrowserAi.kind() == BrowserAi.KIND_API
            val finish: (Boolean, String) -> Unit = { ok, text ->
                val app = io.nekohasekai.sagernet.SagerNet.application
                runCatching {
                    io.nekohasekai.sagernet.nobody.core.NbAiFs.sessionSave(app, task, ok, text, trail.toString())
                }
                if (apiMemory) {
                    runCatching {
                        io.nekohasekai.sagernet.nobody.core.NbAiFs.dialogAppend(
                            app, task, if (ok) text else "未完成：" + text
                        )
                    }
                }
                onDone(ok, text)
            }
            emit("① 读取当前页面")
            val info = pageInfo()
            val noPage = info.first.isBlank() || info.first == "about:blank"
            val digest = if (noPage) "（当前没有打开的页面，只能用文件、命令、导航类工具；要操作网页先用 open_url 打开）"
            else runTool("read_page", JSONObject()).take(DIGEST_LIMIT)
            emit("   页面：" + info.first.take(120))
            BrowserAiWeb.onProgress = { note -> emit("   " + note) }
            BrowserAiHttp.onProgress = { note -> emit("   " + note) }
            val history = ArrayList<Pair<String, String>>()
            history.add("system" to systemPrompt(info.first, info.second))
            val app = io.nekohasekai.sagernet.SagerNet.application
            val memory = runCatching { io.nekohasekai.sagernet.nobody.core.NbAiFs.memoryBrief(app) }.getOrDefault("")
            val resume = if (task.contains("继续") || task.contains("接着") || task.contains("再来"))
                runCatching { io.nekohasekai.sagernet.nobody.core.NbAiFs.sessionRead(app) }.getOrDefault("") else ""
            if (apiMemory) {
                val dialog = runCatching {
                    io.nekohasekai.sagernet.nobody.core.NbAiFs.dialogBrief(app)
                }.getOrDefault("")
                if (dialog.isNotBlank()) {
                    history.add("user" to "这是之前几轮对话的记录，作为上下文延续：\n" + dialog)
                    history.add("assistant" to "已了解之前的对话，接着做这次的任务。")
                }
            }
            history.add("user" to openPrompt(task, digest, memory, resume))
            var steps = 0
            var denied = 0
            var repairs = 0
            var answer = ""
            var answerOk = true
            var failure = ""
            var lastKey = ""
            var repeatHits = 0
            var stall = 0
            while (!stopped) {
                val notes = BrowserAiLive.takeNotes()
                if (notes.isNotEmpty()) {
                    for (note in notes) {
                        emit("！" + note)
                        history.add(
                            "user" to "【页面变化】" + note + "。据此调整：需要继续就用 open_url 重新打开目标地址再操作，不要假设旧页面还在。"
                        )
                    }
                }
                emit("② 第 " + (steps + 1) + " 轮 · 交给 AI 决策")
                val reply = try {
                    askResilient(trimHistory(history), emit)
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
                    if (repairs < REPAIR_LIMIT) {
                        repairs++
                        emit("… 输出不是命令，纠正第 " + repairs + " 次")
                        history.add("assistant" to reply.take(600))
                        history.add("user" to repairPrompt(repairs))
                        continue
                    }
                    answer = reply.trim()
                    answerOk = !looksActionable(task)
                    break
                }
                val name = call.first
                val args = call.second
                if (name == "done") {
                    answer = args.optString("answer").ifBlank { "完成" }
                    break
                }
                if (toolMissing(name)) {
                    if (repairs < REPAIR_LIMIT) {
                        repairs++
                        emit("… 工具名不存在：" + name)
                        history.add("assistant" to reply.take(400))
                        history.add("user" to "没有名为 " + name + " 的工具。只能从这些工具里选：" + toolNames() + "。重新输出一行 JSON 命令。")
                        continue
                    }
                    answer = "AI 用了一个不存在的工具，先停在这里：" + name
                    break
                }
                if (steps >= stepCap()) {
                    answer = "到步骤上限了，当前进展：\n" + reply.trim().take(600)
                    break
                }
                val block = blockedReason(name)
                if (block.isNotEmpty()) {
                    denied++
                    emit("! 需要「" + block + "」权限：" + name)
                    if (denied > 3) {
                        answer = "这一步要「" + block + "」，在 AI 助手页面把对应权限打开后重试。"
                        break
                    }
                    history.add("assistant" to reply)
                    history.add("user" to "用户关掉了「" + block + "」权限，" + name + " 现在不能执行。请只用已允许的工具，或直接给答案。")
                    continue
                }
                if (name in BrowserAiTools.writable && !BrowserStore.aiFullPower &&
                    BrowserStore.aiConfirmWrites && onConfirm != null
                ) {
                    emit("? " + name + " 等待确认")
                    if (!askConfirm(name, args, onConfirm)) {
                        history.add("assistant" to reply)
                        history.add("user" to "用户拒绝了 " + name + " 这一次操作。不要重复同一动作，换个思路或说明需要用户手动做什么。")
                        denied++
                        if (denied > 3) {
                            answer = "连续被拒绝，先停在这里。"
                            break
                        }
                        continue
                    }
                }
                emit("→ " + name + " " + args.toString().take(160))
                val result = runTool(name, args)
                val brief = if (result.length > 240) result.take(240) + "…" else result
                emit("← " + brief)
                val key = name + "|" + args.toString()
                if (key == lastKey) {
                    repeatHits++
                    emit("… 与上一步完全相同的动作，页面没有推进")
                } else {
                    repeatHits = 0
                }
                lastKey = key
                val failed = result.contains("\"ok\":false")
                val noChange = result.contains("\"changed\":false") || result.contains("\"moved\":false")
                if (failed || noChange) stall++ else stall = 0
                history.add("assistant" to "{\"tool\":\"" + name + "\",\"args\":" + args.toString() + "}")
                history.add("user" to "工具结果（" + name + "）：" + result.take(TOOL_RESULT_LIMIT) + "\n" + reminderFor(repeatHits, failed, noChange))
                steps++
                if (repeatHits >= 2 || stall >= STALL_LIMIT) {
                    answer = "连续多步没有推进，先停在这里。\n最近一次结果：" + brief
                    break
                }
            }
            BrowserAiWeb.onProgress = null
            BrowserAiHttp.onProgress = null
            if (stopped) {
                finish(false, "已停止")
                return@io
            }
            if (answer.isNotBlank() && answerOk) {
                finish(true, answer)
            } else if (answer.isNotBlank()) {
                finish(false, "AI 没有按命令格式执行，只回了话：" + answer.take(320))
            } else {
                finish(false, failure.ifBlank { "AI 没有给出答复" })
            }
        }
    }

    private fun reminderFor(repeatHits: Int, failed: Boolean, noChange: Boolean): String {
        return when {
            repeatHits >= 1 -> REMIND + "\n警告：刚才这一步与上一步完全相同，页面没有推进。禁止再用同样参数：先 query 列出候选，用返回的 sel 或 index 点，或者换文字、滚动后再找。"
            failed -> REMIND + "\n警告：这一步失败了，原因见结果。不要重复同样的调用，换参数或换工具。"
            noChange -> REMIND + "\n提示：这一步页面没有变化，通常是没有点中真正的按钮。用 query 返回的 sel 再点。"
            else -> REMIND
        }
    }

    fun probeProtocol(onDone: (Boolean, String) -> Unit) {
        NbTask.io {
            val channel = BrowserAi.channelName()
            val system = "你只能输出一行 JSON 命令：{\"tool\":\"工具名\",\"args\":{...}}，不许输出解释文字。\n可用工具：\n" + BrowserAiTools.spec()
            val samples = StringBuilder()
            var ok = false
            var pass = 0
            for (round in 1..2) {
                val history = ArrayList<Pair<String, String>>()
                history.add("system" to system)
                history.add(
                    "user" to if (round == 1) {
                        "格式自检：只输出一行 JSON 命令，内容是读取当前页面。除这一行 JSON 外不要输出任何字符。"
                    } else {
                        "上一次输出不是 JSON 命令。现在只允许输出这一行：{\"tool\":\"read_page\",\"args\":{}}"
                    },
                )
                val reply = runCatching { askWithTimeout(trimHistory(history)) }.getOrElse {
                    onDone(false, "通道：" + channel + "\n第 " + round + " 次调用就失败了：" + (it.message ?: "未知错误"))
                    return@io
                }
                val call = parseCall(reply)
                samples.append("第 ").append(round).append(" 次原始输出（").append(reply.trim().length).append(" 字）：\n")
                samples.append(reply.trim().take(800).ifBlank { "空" }).append("\n\n")
                if (call != null) {
                    ok = true
                    pass = round
                    break
                }
            }
            val head = "通道：" + channel + "\n"
            if (ok) {
                onDone(true, head + "结论：这个通道能按 {\"tool\":...} 的格式回命令，第 " + pass + " 次通过。\n\n" + samples.toString().trim())
            } else {
                onDone(false, head + "结论：两次都没回命令格式，它回的是闲聊或无关内容，不能当执行通道用。换站点，或改用接口通道。\n\n" + samples.toString().trim())
            }
        }
    }

    private fun looksActionable(task: String): Boolean {
        val keys = listOf("改", "设", "点", "输入", "填", "提交", "打开", "下载", "复制", "锁", "删", "切", "跳", "执行", "帮我", "弄", "修")
        return keys.any { task.contains(it) }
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

    private fun askResilient(history: List<Pair<String, String>>, onTick: ((String) -> Unit)?): String {
        var last: Throwable? = null
        for (attempt in 1..3) {
            try {
                return askWithTimeout(history, onTick)
            } catch (error: Throwable) {
                if (stopped) throw error
                val message = error.message.orEmpty()
                if (message.contains("已停止")) throw error
                last = error
                if (attempt == 1) {
                    onTick?.invoke("这一步超时 · 刷新通道页面后重试")
                    BrowserAiWeb.reloadChannel()
                } else if (attempt == 2) {
                    val next = BrowserAiWeb.rotateSite()
                    if (next.isBlank()) throw error
                    onTick?.invoke("刷新仍不行 · 自动换站点：" + BrowserAiSites.label(next))
                    onTick?.invoke("新站点没有旧对话，任务、要求与上次回答已一并重新发送")
                } else {
                    throw error
                }
                Thread.sleep(2000L)
            }
        }
        throw last ?: IllegalStateException("通道没有返回内容")
    }

    private fun askWithTimeout(history: List<Pair<String, String>>, onTick: ((String) -> Unit)? = null): String {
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
        val started = System.currentTimeMillis()
        worker.start()
        val deadline = started + STEP_TIMEOUT * 1000
        var tick = 0
        while (System.currentTimeMillis() < deadline) {
            if (finished.get()) break
            if (stopped) throw IllegalStateException("已停止")
            Thread.sleep(120L)
            if (onTick != null) {
                val passed = ((System.currentTimeMillis() - started) / 1000L).toInt()
                if (passed >= 6 && passed / 6 > tick) {
                    tick = passed / 6
                    onTick("仍在等 AI 回答 · 已 " + passed + " 秒")
                }
            }
        }
        if (!finished.get()) {
            worker.interrupt()
            throw IllegalStateException("AI 在 " + STEP_TIMEOUT + " 秒内没有返回，卡在这一步：换一个通道或站点再试")
        }
        error.get()?.let { throw it }
        return result.get().orEmpty()
    }

    private fun toolNames(): String = BrowserAiTools.tools.joinToString("、") { it.name }

    private fun toolMissing(name: String): Boolean = BrowserAiTools.tools.none { it.name == name }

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

    private val REMIND =
        "下一步只输出一行 JSON 命令，例如 {\"tool\":\"read_page\",\"args\":{}}。不要解释、不要空话。"

    private fun systemPrompt(url: String, title: String): String {
        return "你是手机浏览器里的执行助手，能直接操作网页，不是聊天机器人。本轮权限：" + levelText() + "。\n" +
            "硬性规则：\n" +
            "1. 你有工具，工具一定可用，不存在“我没有工具”“我只能聊天”这种情况。\n" +
            "2. 缺信息就用工具查（read_page、query、links、page_data、storage），不要反问用户。\n" +
            "3. 每一步只输出一行 JSON：{\"tool\":\"工具名\",\"args\":{...}}。不要解释文字，不要代码围栏。\n" +
            "4. 用户要是在网页里输入某条命令（例如 help 之类），用 fill 写进输入框，再 press_enter 提交，然后 read_page 看返回。\n" +
            "5. 任务完成输出 {\"tool\":\"done\",\"args\":{\"answer\":\"一句话结果\"}}，答复用中文，短、直接、分点。\n" +
            "6. 不编造页面里没有的内容；改数值优先用 page_data 找到变量名，再用 set_number 改，需要锁值就带 lock=true。\n" +
            "7. set_number 返回 verified=false 表示值仍被页面改写，不算锁成功：换 page_data 里真正的数值变量再试，仍失败就如实说明锁不住，不许宣称已锁定。\n" +
            "8. click 返回 changed=false 表示页面没反应，元素不是真正的按钮：先 query 列候选，用返回的 sel 或 index 再点，同一写法最多试两次。\n" +
            "9. 不要连续重复同一个动作；连续两步完全一样就会被判定卡死。\n" +
            "10. 游戏类页面改完数值，用户要刷新也不掉，就在 set_number 里保持 deep=true，它会连带改写本地存档。\n" +
            "11. 你有一个不会被清理的 AI 空间目录：fs_list/fs_read/fs_write/fs_append/fs_replace/fs_delete/fs_mkdir/fs_move/fs_grep 都能直接用，path 是相对 ai_space 的路径。\n" +
            "12. 不知道哪条命令怎么写、有什么工具，就发 {\"tool\":\"help\",\"args\":{}} 看索引，再 fs_read 读 help/ 下对应那一篇；不要凭猜测硬试。\n" +
            "13. 要跑系统命令用 sh，args 形如 {\"cmd\":\"id\"}，channel 可取 app/root/shizuku/dhizuku/auto，没有提权也能跑受限命令。\n" +
            "14. 只在用户当前这个页面操作：所有 click、fill、eval、set_number 都打在用户正在看的那个 WebView 上；不要用 new_tab 另开标签页，也不要把同一个网址再打开一遍，那会改到别处去。用户明确要求开新标签时才用 new_tab。\n" +
            "18. 要外部资料就用 search 联网搜索（默认必应，可在设置换引擎）：结果按序号给出标题、网址、摘要；用 search_open 打开第几条，再 read_page 读正文；换页用 search_next 与 search_prev。\n" +
            "19. 执行环境先发 env 看清有哪些：sh 的 channel 取 app、root、shizuku、linux、auto；Dhizuku 只给系统接口权限，不能当 shell，接口类动作改用 api 工具（op 支持 app_state、app_enable、app_disable）。\n" +
            "20. 本机建文件、改文件、看日志除了 fs_* 也能用 sh 直接操作，路径写清楚；Linux 容器里跑命令用 channel=linux。\n" +
            "16. 页面里源码很长、要找某一处定义时，用 find_code 按正则一次拿到命中与上下文，不要一段段 eval 切片。\n" +
            "17. 要重复执行同一段逻辑，就 fs_write 写到 scripts/ 下再用 run_js 跑（网页内）或 run_sh 跑（系统脚本），脚本能 return 结果，比每步拼长代码省步数。\n" +
            "15. 学到下次还用得上的事实（站点状态变量路径、存档键名、用户偏好、踩过的坑），用 fs_append 追加到 memory/ 下按主题命名的 md，一次一条。\n" +
            "可用工具：\n" + BrowserAiTools.spec() + "\n" +
            "示范：\n" +
            "任务：把金币改成 17 亿并锁值\n" +
            "{\"tool\":\"page_data\",\"args\":{}}\n" +
            "工具结果给出变量名 gold 之后：\n" +
            "{\"tool\":\"set_number\",\"args\":{\"path\":\"gold\",\"value\":1700000000,\"lock\":true}}\n" +
            "{\"tool\":\"done\",\"args\":{\"answer\":\"金币已改为 17 亿并锁定\"}}\n" +
            "当前页面：" + url + "\n页面标题：" + title
    }

    private fun openPrompt(task: String, digest: String, memory: String, resume: String): String {
        val head = StringBuilder()
        head.append("任务：").append(task).append("\n")
        if (memory.isNotBlank()) head.append("\n【AI 空间记忆】\n").append(memory).append("\n")
        if (resume.isNotBlank()) head.append("\n【上次进度】\n").append(resume).append("\n")
        head.append("\n【当前页面正文摘要】\n").append(digest)
        head.append("\n\n【可用工具】\n").append(BrowserAiTools.spec())
        head.append("\n\n").append(REMIND).append(" 先决定第一步用哪个工具。需要先查资料可发 {\"tool\":\"help\",\"args\":{}}。")
        return head.toString()
    }

    private fun repairPrompt(round: Int): String {
        val tail = if (round >= 2) "如果已经能回答，就输出 {\"tool\":\"done\",\"args\":{\"answer\":\"...\"}}。" else "不要输出任何中文解释。"
        return "格式错误：刚才不是一条命令。只能输出一行 JSON，形如 {\"tool\":\"read_page\",\"args\":{}}。" +
            "可选工具：" + toolNames() + "。" + tail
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
        if (!latch.await(12, TimeUnit.SECONDS)) return "{\"ok\":false,\"error\":\"工具执行超时\"}"
        return output
    }

    private fun parseCall(reply: String): Pair<String, JSONObject>? {
        val text = reply.replace("```json", "```").replace("```", "").trim()

        var index = 0
        while (index < text.length) {
            val start = text.indexOf('{', index)
            if (start < 0) break
            val end = balanceEnd(text, start)
            if (end > start) {
                val obj = tryObject(text.substring(start, end + 1))
                if (obj != null) {
                    val tool = obj.optString("tool").ifBlank { obj.optString("name") }
                    if (tool.isNotBlank()) {
                        val args = obj.optJSONObject("args")
                            ?: obj.optJSONObject("arguments")
                            ?: obj.optJSONObject("params")
                            ?: JSONObject()
                        return normalize(tool) to args
                    }
                }
            }
            index = start + 1
        }

        val tagged = Regex("""<\s*(?:tool|command|call)\s+name\s*=\s*["']?([A-Za-z_]+)["']?\s*>([\s\S]*?)<\s*/\s*(?:tool|command|call)\s*>""").find(text)
        if (tagged != null) {
            val body = tagged.groupValues[2].trim()
            val args = if (body.startsWith("{")) tryObject(body) ?: JSONObject() else JSONObject()
            return normalize(tagged.groupValues[1]) to args
        }

        val named = Regex("""(?i)(?:tool|工具|调用)\s*[:：=]\s*([A-Za-z_]+)\s*(?:\{|args|参数)""").find(text)
        if (named != null) {
            val tool = normalize(named.groupValues[1])
            val brace = text.indexOf('{', named.range.last)
            val args = if (brace >= 0) {
                val end = balanceEnd(text, brace)
                if (end > brace) tryObject(text.substring(brace, end + 1)) ?: JSONObject() else JSONObject()
            } else {
                JSONObject()
            }
            return tool to args
        }

        return null
    }

    private fun normalize(raw: String): String {
        return raw.trim().lowercase().replace("-", "_").replace(" ", "_").removePrefix("tool.").removePrefix("tools.")
    }

    private fun tryObject(raw: String): JSONObject? {
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    private fun balanceEnd(text: String, start: Int): Int {
        var depth = 0
        var inString = false
        var escaped = false
        for (index in start until text.length) {
            val ch = text[index]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return index
                }
            }
        }
        return -1
    }
}
