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

    fun currentUrl(): String = if (activeSite.isNotBlank()) activeSite else BrowserStore.aiWebUrl

    fun sites(): List<String> {
        val list = LinkedHashSet<String>()
        val head = BrowserStore.aiWebUrl.trim()
        if (head.isNotBlank()) list.add(normalize(head))
        for (line in BrowserStore.aiWebFallbacks.split("\n")) {
            val clean = line.trim()
            if (clean.isNotBlank()) list.add(normalize(clean))
        }
        return list.toList()
    }

    private fun normalize(raw: String): String {
        val text = raw.trim()
        return if (text.startsWith("http")) text else "https://" + text
    }

    private fun main(): Handler {
        val h = handler ?: io.nekohasekai.sagernet.nobody.NbUi.handler().also { handler = it }
        return h
    }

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
                val question = pendingQuestion
                if (question != null) {
                    pendingQuestion = null
                    submit(question)
                    return
                }
                if (!pollStopped) main().postDelayed(pollTask, 300)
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
        main().postDelayed(timeoutTask, 130_000L)
        queue.clear()
        queue.addAll(sites())
        reasons.clear()
        pendingQuestion = clean
        tryNext()
    }

    private fun tryNext() {
        val view = web ?: run {
            finish(false, "内置通道没启动")
            return
        }
        val question = pendingQuestion ?: run {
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
        armGuard(site, 30)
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
        eval(view, READ_JS) { raw ->
            val base = parseRead(raw)
            if (base != null) {
                baselineCount = base.first
                baselineText = base.second
            }
            eval(view, ASK_JS + JSONObject.quote(question) + ")") { result ->
                val tag = plain(result)
                if (tag == "sent") {
                    startPoll()
                    return@eval
                }
                if (tag.startsWith("need-input") && attempt < 12) {
                    onProgress?.invoke("等页面出现输入框 · 第 " + (attempt + 1) + " 次")
                    main().postDelayed({ attemptSubmit(view, question, attempt + 1) }, 1000L)
                    return@eval
                }
                val detail = tag.removePrefix("need-input").replace("|", " · ").trim()
                failSite(
                    activeSite + (if (tag.startsWith("need-input")) " 找不到输入框" else " 输入框没接收内容") + detail.take(60),
                )
            }
        }
    }

    private fun startPoll() {
        pollStopped = false
        armGuard(activeSite, 62)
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
        eval(view, READ_JS) { raw ->
            if (pollStopped) return@eval
            var again = true
            val pair = parseRead(raw)
            if (pair != null) {
                val count = pair.first
                val text = pair.second
                val fresh = count > baselineCount || (text.isNotEmpty() && text != baselineText)
                if (fresh && text.length >= 6) {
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

    private fun parseRead(raw: String?): Pair<Int, String>? {
        val inner = runCatching { JSONTokener(raw ?: "null").nextValue() as? String }.getOrNull() ?: return null
        val obj = runCatching { JSONObject(inner) }.getOrNull() ?: return null
        return obj.optInt("c", 0) to obj.optString("t", "").trim()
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
        if (!latch.await(135, java.util.concurrent.TimeUnit.SECONDS)) {
            throw IllegalStateException("内置通道没有在限时内返回，换 API 密钥通道更稳")
        }
        if (!success) throw IllegalStateException(output.ifBlank { "内置通道没有返回内容" })
        return output
    }

    private const val READ_JS = """(function(){
 var sels=['.prose-chat','[class*="prose"]','[class*="markdown"]','article','main'];
 var nodes=[];var last='';
 for(var s=0;s<sels.length;s++){
  var found=document.querySelectorAll(sels[s]);
  if(found.length){
   nodes=found;
   var picked='';
   for(var i=found.length-1;i>=0;i--){
    var txt=(found[i].innerText||'').replace(/\s+/g,' ').trim();
    if(txt.length>8){ picked=txt; break; }
   }
   last=picked;
   break;
  }
 }
 return JSON.stringify({c:nodes.length,t:last.slice(0,4000)});
})()"""

    private const val ASK_JS = """(function(q){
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