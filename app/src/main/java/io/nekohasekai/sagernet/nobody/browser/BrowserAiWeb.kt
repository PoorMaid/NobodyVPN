package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore
import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import io.nekohasekai.sagernet.nobody.NbUi
import org.json.JSONObject
import org.json.JSONTokener
import io.nekohasekai.sagernet.nobody.core.NbErr

object BrowserAiWeb {

    private var web: WebView? = null
    private var loadedUrl = ""
    private var pendingQuestion: String? = null

    private var pendingText = ""

    private var autoMode = false
    private var callback: ((Boolean, String) -> Unit)? = null

    private var owners = 0

    private var baselineCount = 0
    private var baselineText = ""
    private var stableText = ""
    private var stableHits = 0
    private var pollStopped = true

    private var handler: Handler? = null

    @Volatile var onProgress: ((String) -> Unit)? = null

    @Volatile var activeSite: String = ""

    private val queue = ArrayDeque<String>()

    private val reasons = ArrayList<String>()

    private var siteTask: Runnable? = null

    private var engineJs = ""
    private var askChecks = 0
    private var liveShown = false

    private var waited = 0

    private val timeoutTask = Runnable { finish(false, "内置通道超时，站点可能在排队、需要验证或改版") }

    private val progressTask = object : Runnable {
        override fun run() {
            if (pollStopped) return
            waited += 5
            onProgress?.invoke("等待站点回答 · 已等 " + waited + " 秒")
            main().postDelayed(this, 5000L)
        }
    }

    private val pollTask = object : Runnable {
        override fun run() {
            if (pollStopped) return
            pollOnce()
        }
    }

    fun isReady(): Boolean = web != null

    fun view(): WebView? = web

    fun moveTo(container: ViewGroup) {
        val target = web ?: return
        liveShown = true
        NbUi.post {
            runCatching {
                (target.parent as? ViewGroup)?.removeView(target)
                container.addView(target, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                target.isFocusable = true
                target.isFocusableInTouchMode = true
                target.bringToFront()
                target.requestFocus()
            }
        }
    }

    fun moveBack(parent: ViewGroup) {
        val target = web ?: return
        liveShown = false
        NbUi.post {
            runCatching {
                (target.parent as? ViewGroup)?.removeView(target)
                parent.addView(target, ViewGroup.LayoutParams(1, 1))
            }
        }
    }

    fun reload() {
        runCatching { web?.reload() }
    }

    fun currentUrl(): String = if (activeSite.isNotBlank()) activeSite else BrowserStore.aiWebUrl

    fun sites(): List<String> {
        val base = LinkedHashSet<String>()
        val head = BrowserStore.aiWebUrl.trim()
        if (head.isNotBlank()) base.add(normalize(head))
        for (line in BrowserStore.aiWebFallbacks.split("\n")) {
            val clean = line.trim()
            if (clean.isNotBlank()) base.add(normalize(clean))
        }
        if (base.size < 4) {
            for (preset in BrowserAiSites.free()) {
                if (base.none { BrowserUrl.hostOf(it) == preset.host || BrowserUrl.hostOf(it).endsWith("." + preset.host) }) base.add(preset.url)
            }
        }
        val manual = BrowserStore.aiWebManual.trim()
        if (manual.isBlank()) return base.toList()
        val pin = normalize(manual)
        val list = LinkedHashSet<String>()
        list.add(pin)
        for (item in base) if (item != pin) list.add(item)
        return list.toList()
    }

    private fun buildQueue(): List<String> {
        val all = sites()
        if (all.isEmpty()) return emptyList()
        if (!BrowserStore.aiWebAutoFallback) return listOf(activeSite.ifBlank { all.first() }).filter { it.isNotBlank() }
        return all
    }

    fun pickSite(url: String) {
        val clean = normalize(url)
        BrowserStore.aiWebManual = clean
        activeSite = clean
        activeSite = clean
        val view = web ?: return
        runCatching { view.loadUrl(clean) }
    }

    fun resetManual() {
        BrowserStore.aiWebManual = ""
        activeSite = ""
    }

    fun diagnose(done: (String) -> Unit) {
        val view = web ?: run {
            done("内置通道没有启动，先打开「内置免费通道」开关")
            return
        }
        if (loadedUrl.isBlank()) {
            done("通道页面还没加载\n正在打开 " + currentUrl() + "\n等几秒再点一次「通道体检」")
            runCatching { view.loadUrl(currentUrl()) }
            return
        }
        eval(view, diagJs()) { raw ->
            val text = plain(raw)
            if (text.isBlank() || text == "null") {
                done("页面没有返回诊断信息\n地址：" + runCatching { view.url.orEmpty() }.getOrDefault(loadedUrl) +
                    "\n可能原因：页面还在加载、脚本被拦，或站点改版")
            } else {
                done(text)
            }
        }
    }

    fun checkup(onStep: (String) -> Unit, done: (String) -> Unit) {
        val view = web
        if (view == null) {
            done("① 通道没启动\n在本页打开「内置免费通道」开关，再回来体检。通道没启动时，检测页面结构没有任何意义。")
            return
        }
        if (callback != null) {
            done("通道正忙：上一条提问还没结束，等它回答完再体检")
            return
        }
        val url = activeSite.ifBlank { currentUrl() }
        if (loadedUrl.isBlank()) {
            onStep("① 通道页面还没加载，正在打开 " + url)
            runCatching { view.loadUrl(url) }
            done("① 通道页面没加载，已经让它打开：\n" + url + "\n\n等 5 秒再点一次「通道体检」，会跑完五项。")
            return
        }
        val lines = ArrayList<String>()
        lines.add("① 通道页面已加载：" + loadedUrl)
        onStep("② 读取输入框与发送按钮")
        eval(view, diagJs()) { raw ->
            val text = plain(raw)
            if (text.isBlank() || text == "null") {
                lines.add("")
                lines.add("② 引擎没有回话：页面拿不到诊断数据。")
                lines.add("可能原因：站点改版、脚本被拦、页面还没加载完。")
                lines.add("下一步：点「打开通道页面」看页面是否正常，再重试。")
                done(lines.joinToString("\n"))
                return@eval
            }
            lines.add("② 页面结构：")
            for (line in text.split("\n")) if (line.isNotBlank()) lines.add("   " + line)
            val inputOk = text.contains("命中 ") && !text.contains("命中 无")
            if (!inputOk) {
                lines.add("")
                lines.add("结论：这个站点找不到输入框，不能当通道用。换站点，或打开通道页面看是不是要登录。")
                done(lines.joinToString("\n"))
                return@eval
            }
            if (text.contains("发送按钮 未匹配")) lines.add("   注意：没匹配到发送按钮，只能用回车提交")
            if (text.contains("拦截 ") && !text.contains("拦截 无")) lines.add("   注意：页面有人机校验或登录拦截，要先手动过验证")
            lines.add("")
            lines.add("③ 上面只是页面长相，不代表能用。现在真发一句试问。")
            onStep("③ 真实试问：让站点回答两个字")
            val previous = onProgress
            onProgress = { note -> onStep("   " + note) }
            ask("[体检] 只回答两个字：可用") { ok, result ->
                onProgress = previous
                lines.add("④ 真实回答：" + if (ok) result.take(160) else "失败 · " + result.take(200))
                lines.add("")
                lines.add(
                    if (ok) "结论：通道可用。输入框能定位，也能真提问并拿到回答。"
                    else "结论：通道不可用。上面的失败原因就是真相，按它换站点或手动过验证。"
                )
                done(lines.joinToString("\n"))
            }
        }
    }

    private fun normalize(raw: String): String {
        val text = raw.trim()
        return if (text.startsWith("http")) text else "https://" + text
    }

    private fun main(): Handler {
        val h = handler ?: io.nekohasekai.sagernet.nobody.NbUi.handler().also { handler = it }
        return h
    }

    private fun afterLoad() {
        val question = pendingQuestion
        if (question != null) {
            pendingQuestion = null
            submit(question)
            return
        }
        if (autoMode) {
            autoMode = false
            captureAndPoll()
            return
        }
        if (!pollStopped) {
            stableText = ""
            stableHits = 0
            main().postDelayed(pollTask, 600)
        }
    }

    private fun loadEngine(context: android.content.Context): String {
        if (engineJs.isNotBlank()) return engineJs
        engineJs = runCatching {
            context.assets.open("nb_ai_site.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
        return engineJs
    }

    private fun injectEngine(view: WebView, after: () -> Unit) {
        val js = loadEngine(view.context)
        if (js.isBlank()) {
            after()
            return
        }
        eval(view, js) { after() }
    }

    fun showLive(on: Boolean) {
        val view = web ?: return
        liveShown = on
        NbUi.post {
            runCatching {
                val params = view.layoutParams
                if (on) {
                    params.width = ViewGroup.LayoutParams.MATCH_PARENT
                    params.height = 900
                    view.layoutParams = params
                    view.isFocusable = true
                    view.isFocusableInTouchMode = true
                    view.bringToFront()
                    view.requestFocus()
                } else {
                    params.width = 1
                    params.height = 1
                    view.layoutParams = params
                }
            }
        }
    }

    fun isLive(): Boolean = liveShown

    @SuppressLint("SetJavaScriptEnabled")
    fun attach(parent: ViewGroup) {
        owners++
        if (web != null) return
        val context = parent.context
        val view = WebView(context)
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.loadsImagesAutomatically = true
        view.settings.blockNetworkImage = false
        view.settings.mediaPlaybackRequiresUserGesture = false
        view.setBackgroundColor(0)
        view.webViewClient = object : WebViewClient() {
            override fun onPageFinished(target: WebView, url: String?) {
                loadedUrl = url.orEmpty()
                injectEngine(target) { afterLoad() }
            }

            override fun onRenderProcessGone(target: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                stopPoll()
                pendingQuestion = null
                web = null
                loadedUrl = ""
                NbUi.post {
                    runCatching { (target.parent as? ViewGroup)?.removeView(target) }
                    runCatching { target.destroy() }
                }
                finish(false, "内置通道的页面进程崩了，重开一次 AI 就能恢复")
                return true
            }

            override fun onReceivedError(target: WebView, request: android.webkit.WebResourceRequest, error: android.webkit.WebResourceError) {
                if (!request.isForMainFrame) return
                failSite((if (activeSite.isBlank()) "站点" else activeSite) + " 打不开网络")
            }
        }
        parent.addView(view, ViewGroup.LayoutParams(1, 1))
        web = view
    }

    fun idleRelease() {
        if (owners > 0) return
        if (callback != null || pendingQuestion != null || !pollStopped) return
        val view = web ?: return
        runCatching { view.stopLoading() }
        runCatching { view.destroy() }
        web = null
        loadedUrl = ""
    }

    fun detach(force: Boolean = false) {
        owners = if (force) 0 else (owners - 1).coerceAtLeast(0)
        if (owners > 0) return
        stopPoll()
        runCatching { web?.stopLoading() }
        runCatching { web?.destroy() }
        web = null
        loadedUrl = ""
        pendingQuestion = null
        callback = null
    }

    fun warmUp() {
        val view = web ?: return
        if (callback != null) return
        val target = BrowserStore.aiWebUrl
        if (loadedUrl.isBlank() || BrowserUrl.hostOf(loadedUrl) != BrowserUrl.hostOf(target)) {
            runCatching { view.loadUrl(target) }
        }
    }

    private fun finish(ok: Boolean, text: String) {
        stopPoll()
        siteTask?.let { main().removeCallbacks(it) }
        siteTask = null
        queue.clear()
        handler?.removeCallbacks(timeoutTask)
        handler?.removeCallbacks(progressTask)
        val cb = callback
        callback = null
        pendingQuestion = null
        cb?.invoke(ok, text)
    }

    private fun stopPoll() {
        pollStopped = true
        handler?.removeCallbacks(pollTask)
    }

    fun resetIdle() {
        stopPoll()
        siteTask?.let { main().removeCallbacks(it) }
        siteTask = null
        queue.clear()
        handler?.removeCallbacks(timeoutTask)
        handler?.removeCallbacks(progressTask)
        callback = null
        pendingQuestion = null
        pendingText = ""
        autoMode = false
        waited = 0
        baselineCount = 0
        baselineText = ""
        stableText = ""
        stableHits = 0
    }

    fun reloadChannel(): Boolean {
        val view = web ?: return false
        resetIdle()
        val target = activeSite.ifBlank { currentUrl() }
        runCatching { view.loadUrl(target) }
        return true
    }

    fun rotateSite(): String {
        val all = sites()
        if (all.isEmpty()) return ""
        resetIdle()
        val current = activeSite.ifBlank { currentUrl() }
        var index = -1
        for ((position, item) in all.withIndex()) {
            if (normalize(item) == normalize(current)) {
                index = position
                break
            }
        }
        val next = all[(index + 1) % all.size]
        if (normalize(next) == normalize(current) && all.size == 1) return ""
        activeSite = next
        BrowserStore.aiWebManual = next
        runCatching { web?.loadUrl(next) }
        return next
    }

    fun ask(question: String, onDone: (Boolean, String) -> Unit) {
        val view = web
        if (view == null) {
            onDone(false, "内置通道没启动，先点上面的启动按钮")
            return
        }
        if (callback != null) {
            onDone(false, "上一条还在等回答，稍后再试")
            return
        }
        val clean = question.trim()
        if (clean.isEmpty()) {
            onDone(false, "问题不能为空")
            return
        }
        callback = onDone
        baselineCount = 0
        baselineText = ""
        stableText = ""
        stableHits = 0
        pollStopped = true
        main().removeCallbacks(timeoutTask)
        main().removeCallbacks(progressTask)
        waited = 0
        main().postDelayed(timeoutTask, 190_000L)
        pendingText = clean
        queue.clear()
        queue.addAll(buildQueue())
        reasons.clear()
        tryNext()
    }

    private fun tryNext() {
        val view = web ?: run {
            finish(false, "内置通道没启动")
            return
        }
        val text = pendingText
        if (text.isBlank()) {
            finish(false, "没有待提交的问题")
            return
        }
        val site = if (queue.isEmpty()) null else queue.removeFirst()
        if (site == null) {
            val detail = reasons.joinToString("；").ifBlank { "没有配置可用站点" }
            finish(false, "内置通道的站点都没走通：" + detail)
            return
        }
        activeSite = site
        val index = sites().indexOf(site) + 1
        val total = sites().size.coerceAtLeast(1)
        onProgress?.invoke("内置站点 " + index + "/" + total + " · " + site)
        if (site.contains("%s")) {
            autoMode = true
            pendingQuestion = null
            armGuard(site, 50)
            val target = runCatching {
                site.replace("%s", java.net.URLEncoder.encode(text, "UTF-8"))
            }.getOrDefault(site)
            runCatching { view.loadUrl(target) }.onFailure {
                failSite(site + " 打不开：" + NbErr.text(it))
            }
            return
        }
        autoMode = false
        pendingQuestion = text
        armGuard(site, 26)
        runCatching { view.loadUrl(site) }.onFailure {
            failSite(site + " 打不开：" + NbErr.text(it))
        }
    }

    private fun armGuard(site: String, seconds: Int) {
        siteTask?.let { main().removeCallbacks(it) }
        val guard = Runnable { failSite(site + " 超时没回应") }
        siteTask = guard
        main().postDelayed(guard, seconds * 1000L)
    }

    private fun failSite(reason: String) {
        siteTask?.let { main().removeCallbacks(it) }
        siteTask = null
        stopPoll()
        reasons.add(reason)
        onProgress?.invoke("换下一个站点 · " + reason)
        if (queue.isEmpty()) {
            val detail = reasons.joinToString("；")
            finish(false, "内置通道的站点都没走通：" + detail)
            return
        }
        tryNext()
    }

    private fun submit(question: String) {
        val view = web ?: run {
            finish(false, "内置通道没启动")
            return
        }
        attemptSubmit(view, question, 0)
    }

    private fun attemptSubmit(view: WebView, question: String, attempt: Int) {
        eval(view, readJs()) { raw ->
            val base = parseRead(raw)
            if (base != null) {
                baselineCount = base.first
                baselineText = base.second
            }
            askChecks = 0
            eval(view, askJs(question)) { result ->
                handleAsk(view, question, attempt, result)
            }
        }
    }

    private fun handleAsk(view: WebView, question: String, attempt: Int, raw: String?) {
        val obj = runCatching { JSONObject(plain(raw)) }.getOrNull()
        val phase = obj?.optString("phase").orEmpty()
        val msg = obj?.optString("msg").orEmpty()
        when {
            phase == "sent" -> startPoll()
            phase.isEmpty() && plain(raw) == "sent" -> startPoll()
            phase == "need-input" -> {
                if (attempt < 3) {
                    onProgress?.invoke("等页面出现输入框 · 第 " + (attempt + 1) + " 次")
                    main().postDelayed({
                        injectEngine(view) { attemptSubmit(view, question, attempt + 1) }
                    }, 1200L)
                } else {
                    failSite(activeSite + " 找不到输入框 · " + msg)
                }
            }
            phase == "error" -> failSite(activeSite + " 写入失败 · " + msg)
            else -> {
                if (msg.isNotBlank()) onProgress?.invoke(msg)
                askChecks++
                if (askChecks > 30) {
                    failSite(activeSite + " 发送阶段超时")
                } else {
                    main().postDelayed({
                        eval(view, "NbAI.state()") { next -> handleAsk(view, question, attempt, next) }
                    }, 500L)
                }
            }
        }
    }

    private fun captureAndPoll() {
        val view = web ?: run {
            finish(false, "内置通道没启动")
            return
        }
        pollStopped = true
        eval(view, readJs()) { raw ->
            parseRead(raw)?.let {
                baselineCount = it.first
                baselineText = it.second
            }
            startPoll()
        }
    }

    private fun startPoll() {
        pollStopped = false
        armGuard(activeSite, 44)
        onProgress?.invoke("已提交问题，等待站点回答")
        main().removeCallbacks(progressTask)
        main().postDelayed(progressTask, 5000L)
        stableText = ""
        stableHits = 0
        main().removeCallbacks(pollTask)
        main().postDelayed(pollTask, 1200L)
    }

    private fun pollOnce() {
        val view = web ?: run {
            finish(false, "内置通道没启动")
            return
        }
        eval(view, readJs()) { raw ->
            if (pollStopped) return@eval
            var again = true
            val pair = parseRead(raw)
            if (pair != null) {
                val count = pair.first
                val text = pair.second
                val bodyMode = pair.third
                val minLen = if (bodyMode) 40 else 6
                val fresh = count > baselineCount || (text.isNotEmpty() && text != baselineText) || (bodyMode && text != baselineText)
                if (fresh && text.length >= minLen) {
                    if (text == stableText) {
                        stableHits++
                        if (stableHits >= 3) {
                            again = false
                            finish(true, text.take(4000))
                        }
                    } else {
                        stableText = text
                        stableHits = 0
                    }
                }
            }
            if (again && !pollStopped) main().postDelayed(pollTask, 700L)
        }
    }

    private fun eval(view: WebView, script: String, done: (String?) -> Unit) {
        NbUi.post {
            runCatching {
                view.evaluateJavascript(script) { raw -> NbUi.post { done(raw) } }
            }.onFailure {
                done(null)
            }
        }
    }

    private fun plain(raw: String?): String {
        val value = runCatching { JSONTokener(raw ?: "null").nextValue() }.getOrNull()
        if (value is String) return value.trim()
        return (raw ?: "").trim().trim('"')
    }

    private fun parseRead(raw: String?): Triple<Int, String, Boolean>? {
        val inner = runCatching { JSONTokener(raw ?: "null").nextValue() as? String }.getOrNull() ?: return null
        val obj = runCatching { JSONObject(inner) }.getOrNull() ?: return null
        return Triple(obj.optInt("c", 0), obj.optString("t", "").trim(), obj.optInt("b", 0) == 1)
    }

    fun test(onDone: (Boolean, String) -> Unit) {
        val view = web
        if (view == null) {
            onDone(false, "还没启动")
            return
        }
        eval(view, "document.title") { raw ->
            val title = plain(raw)
            onDone(title.isNotBlank(), if (title.isBlank()) "页面是空的" else "页面标题：" + title)
        }
    }

    fun chatSync(history: List<Pair<String, String>>): String {
        val prompt = StringBuilder()
        for ((role, text) in history) {
            when (role) {
                "system" -> prompt.append("【要求】").append(text).append("\n\n")
                "assistant" -> prompt.append("【你上次的回答】").append(text).append("\n\n")
                else -> prompt.append("【任务】").append(text).append("\n\n")
            }
        }
        val latch = java.util.concurrent.CountDownLatch(1)
        var success = false
        var output = ""
        NbUi.post {
            ask(prompt.toString()) { ok, text ->
                success = ok
                output = text
                latch.countDown()
            }
        }
        if (!latch.await(195, java.util.concurrent.TimeUnit.SECONDS)) {
            throw IllegalStateException("内置通道没有在限时内返回，换 API 密钥通道更稳")
        }
        if (!success) throw IllegalStateException(output.ifBlank { "内置通道没有返回内容" })
        return output
    }

    private fun readJs(): String = "(function(){try{if(window.NbAI)return NbAI.read();}catch(e){}}return " + LEGACY_READ + ";})()"

    private fun diagJs(): String = "(function(){try{if(window.NbAI)return NbAI.diag();}catch(e){}}return " + LEGACY_DIAG + ";})()"

    private fun askJs(q: String): String = "(function(){try{if(window.NbAI)return NbAI.ask(" + JSONObject.quote(q) + ");}catch(e){}}return " + LEGACY_ASK + "(" + JSONObject.quote(q) + ");})()"

    private const val LEGACY_READ = """(function(){
 var sels=['[data-message-author-role="assistant"]','.prose-chat','[class*="prose"]','[class*="markdown"]','[class*="answer"]','[class*="message"]','article','main'];
 var nodes=[];var last='';var s=0;
 for(;s<sels.length;s++){
  var found=document.querySelectorAll(sels[s]);
  if(found.length){
   nodes=found;
   for(var i=found.length-1;i>=0;i--){
    var txt=(found[i].innerText||'').replace(/\s+/g,' ').trim();
    if(txt.length>8){ last=txt; break; }
   }
   if(last.length>8) break;
  }
 }
 if(last.length>8) return JSON.stringify({c:nodes.length,t:last.slice(0,4000),b:0});
 var body=((document.body&&document.body.innerText)||'').replace(/\s+/g,' ').trim();
 return JSON.stringify({c:nodes.length,t:body.slice(-4000),b:1});
})()"""

    private const val LEGACY_DIAG = """(function(){
 function collect(root,out){
  try{
   var all=root.querySelectorAll('textarea,div[contenteditable],input[type="text"],input:not([type]),[role="textbox"]');
   for(var i=0;i<all.length;i++) out.push(all[i]);
   var hosts=root.querySelectorAll('*');
   for(var j=0;j<hosts.length&&j<800;j++){ if(hosts[j].shadowRoot) collect(hosts[j].shadowRoot,out); }
  }catch(e){}
 }
 var out=[];collect(document,out);
 var vis=0;
 for(var i=0;i<out.length;i++){ if(out[i].offsetParent!==null) vis++; }
 var body=((document.body&&document.body.innerText)||'').replace(/\s+/g,' ').trim();
 var ans='';
 var sels=['[data-message-author-role="assistant"]','.prose-chat','[class*="prose"]','[class*="markdown"]','[class*="answer"]'];
 for(var s=0;s<sels.length;s++){ var n=document.querySelectorAll(sels[s]); if(n.length){ ans=sels[s]+' x'+n.length; break; } }
 return '地址 ' + location.href + '\n标题 ' + ((document.title||'').slice(0,60)) + '\n输入框 ' + out.length + ' 个，其中可见 ' + vis + ' 个\n回答容器 ' + (ans||'未匹配') + '\n正文 ' + body.length + ' 字\n正文开头 ' + body.slice(0,80);
})()"""

    private const val LEGACY_ASK = """(function(q){
 var visited=[];
 function pushRoot(root){
  if(root&&visited.indexOf(root)<0) visited.push(root);
 }
 function collect(root,out){
  try{
   var all=root.querySelectorAll('textarea,div[contenteditable],input[type="text"],input:not([type]),[role="textbox"]');
   for(var i=0;i<all.length;i++) out.push(all[i]);
   var hosts=root.querySelectorAll('*');
   for(var j=0;j<hosts.length&&j<800;j++){ if(hosts[j].shadowRoot) collect(hosts[j].shadowRoot,out); }
   var frames=root.querySelectorAll('iframe');
   for(var k=0;k<frames.length;k++){ try{ var d=frames[k].contentDocument; if(d) collect(d,out); }catch(e){} }
  }catch(e){}
 }
 function inputEl(){
  var out=[];collect(document,out);
  for(var i=0;i<out.length;i++){
   var e=out[i];
   if(e.offsetParent!==null&&!e.disabled&&!e.readOnly) return e;
  }
  return null;
 }
 function diag(){
  var out=[];collect(document,out);
  var title=(document.title||'').slice(0,40);
  var body=((document.body&&document.body.innerText)||'').replace(/\s+/g,' ').slice(0,60);
  return '|' + title + '|输入框候选 ' + out.length + ' 个|' + body;
 }
 var el=inputEl();
 if(!el) return 'need-input' + diag();
 if(el.tagName==='TEXTAREA'||el.tagName==='INPUT'){
  var proto=el.tagName==='TEXTAREA'?window.HTMLTextAreaElement.prototype:window.HTMLInputElement.prototype;
  var setter=Object.getOwnPropertyDescriptor(proto,'value').set;
  if(setter){ setter.call(el,q); } else { el.value=q; }
  el.dispatchEvent(new Event('input',{bubbles:true}));
  el.dispatchEvent(new Event('change',{bubbles:true}));
 } else {
  el.focus();
  try{ document.execCommand('insertText',false,q); }catch(e){ el.textContent=q; }
  el.dispatchEvent(new Event('input',{bubbles:true}));
 }
 el.focus();
 setTimeout(function(){
  var cands=['button[aria-label="Send to chat"]','button[aria-label="Send"]','button[type="submit"]','button[aria-label*="send" i]'];
  for(var i=0;i<cands.length;i++){
   var b=document.querySelector(cands[i]);
   if(b&&b.offsetParent!==null){ b.click(); return; }
  }
  var btns=document.querySelectorAll('button,[role="button"]');
  for(var j=0;j<btns.length;j++){
   var t=(btns[j].innerText||btns[j].getAttribute('aria-label')||'').toLowerCase();
   if(t.indexOf('send')>=0||t.indexOf('发送')>=0){ btns[j].click(); return; }
  }
  try{ if(el.form&&el.form.requestSubmit) el.form.requestSubmit(); }catch(e){}
  el.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));
 },450);
 return 'sent';
})("""
}