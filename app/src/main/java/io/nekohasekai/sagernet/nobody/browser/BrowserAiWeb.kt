package io.nekohasekai.sagernet.nobody.browser

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import io.nekohasekai.sagernet.nobody.NbUi

object BrowserAiWeb {

    private var web: WebView? = null
    private var loadedUrl = ""
    private var pendingQuestion: String? = null
    private var callback: ((Boolean, String) -> Unit)? = null
    private var watchdog: android.os.Handler? = null

    private var owners = 0

    fun isReady(): Boolean = web != null

    fun currentUrl(): String = BrowserStore.aiWebUrl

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
                    inject(target, question)
                }
            }

            override fun onRenderProcessGone(target: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                val cb = callback
                callback = null
                pendingQuestion = null
                watchdog?.removeCallbacksAndMessages(null)
                watchdog = null
                web = null
                loadedUrl = ""
                runCatching { (target.parent as? ViewGroup)?.removeView(target) }
                runCatching { target.destroy() }
                cb?.invoke(false, "内置通道的页面进程崩了，重开一次 AI 就能恢复")
                return true
            }

            override fun onReceivedError(target: WebView, request: android.webkit.WebResourceRequest, error: android.webkit.WebResourceError) {
                if (!request.isForMainFrame) return
                val cb = callback
                callback = null
                watchdog?.removeCallbacksAndMessages(null)
                cb?.invoke(false, "内置通道打不开站点，检查网络或换一个站点地址")
            }
        }
        parent.addView(view, ViewGroup.LayoutParams(1, 1))
        web = view
    }

    fun idleRelease() {
        if (owners > 0) return
        if (callback != null || pendingQuestion != null) return
        if (web == null) return
        runCatching { web?.stopLoading() }
        runCatching { web?.destroy() }
        web = null
        loadedUrl = ""
    }

    fun detach(force: Boolean = false) {
        owners = if (force) 0 else (owners - 1).coerceAtLeast(0)
        if (owners > 0) return
        runCatching { web?.stopLoading() }
        runCatching { web?.destroy() }
        web = null
        loadedUrl = ""
        pendingQuestion = null
        callback = null
        watchdog?.removeCallbacksAndMessages(null)
        watchdog = null
    }

    fun ask(question: String, onDone: (Boolean, String) -> Unit) {
        val view = web
        if (view == null) {
            onDone(false, "内置通道没启动，先在上面的按钮里启动一次")
            return
        }
        val target = BrowserStore.aiWebUrl
        callback = onDone
        startWatchdog()
        val loadedHost = BrowserUrl.hostOf(loadedUrl)
        val targetHost = BrowserUrl.hostOf(target)
        if (loadedUrl.isBlank() || loadedHost != targetHost) {
            pendingQuestion = question
            view.loadUrl(target)
            return
        }
        inject(view, question)
    }

    private fun startWatchdog() {
        watchdog?.removeCallbacksAndMessages(null)
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        watchdog = handler
        handler.postDelayed({
            val cb = callback
            callback = null
            cb?.invoke(false, "内置通道超时，没有拿到回答")
        }, 150_000L)
    }

    private fun inject(view: WebView, question: String) {
        runCatching { view.removeJavascriptInterface("NBRESULT") }
        val bridge = Bridge { ok, text ->
            watchdog?.removeCallbacksAndMessages(null)
            val cb = callback
            callback = null
            cb?.invoke(ok, text)
        }
        runCatching { view.addJavascriptInterface(bridge, "NBRESULT") }
        val script = "(function(q){" + ASK_BODY + "})(" + org.json.JSONObject.quote(question) + ")"
        NbUi.post {
            runCatching {
                view.evaluateJavascript(script) { raw ->
                    if (raw != null && raw.contains("busy")) {
                        watchdog?.removeCallbacksAndMessages(null)
                        val cb = callback
                        callback = null
                        cb?.invoke(false, "上一条还在等回答，稍后再试")
                    }
                }
            }.onFailure {
                watchdog?.removeCallbacksAndMessages(null)
                val cb = callback
                callback = null
                cb?.invoke(false, "注入失败：" + (it.message ?: ""))
            }
        }
    }

    fun test(onDone: (Boolean, String) -> Unit) {
        val view = web
        if (view == null) {
            onDone(false, "还没启动")
            return
        }
        NbUi.post {
            runCatching {
                view.evaluateJavascript("document.title") { raw ->
                    val title = raw.orEmpty().trim('"')
                    onDone(title.isNotBlank(), if (title.isBlank()) "页面是空的" else "页面标题：" + title)
                }
            }.onFailure { onDone(false, "读不到页面：" + (it.message ?: "")) }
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
        if (!latch.await(170, java.util.concurrent.TimeUnit.SECONDS)) {
            throw IllegalStateException("内置通道没有在限时内返回")
        }
        if (!success) throw IllegalStateException(output.ifBlank { "内置通道没有返回内容" })
        return output
    }

    private class Bridge(private val onResult: (Boolean, String) -> Unit) {

        @JavascriptInterface
        fun ok(text: String) {
            NbUi.post { onResult(true, text) }
        }

        @JavascriptInterface
        fun fail(text: String) {
            NbUi.post { onResult(false, text) }
        }
    }

    private const val ASK_BODY = """
  if(window.__nbAsking){ return 'busy'; }
  window.__nbAsking=1;
  var finished=false, sent=false, tries=0, last='', stable=0;
  function finish(ok,txt){
    if(finished) return;
    finished=true; window.__nbAsking=0; window.__nbLast=''; window.__nbStable=0;
    try{ if(ok){ NBRESULT.ok(txt); } else { NBRESULT.fail(txt); } }catch(e){}
  }
  function inputEl(){
    var list=document.querySelectorAll('textarea,div[contenteditable="true"],input[type="text"]');
    for(var i=0;i<list.length;i++){
      var e=list[i];
      if(e.offsetParent!==null && !e.disabled && !e.readOnly) return e;
    }
    return null;
  }
  function answerEl(){
    var sels=['[data-message-author-role="assistant"]','.markdown','.prose','article','[class*="answer"]','[class*="response"]','[class*="message"]'];
    for(var i=0;i<sels.length;i++){
      var list=document.querySelectorAll(sels[i]);
      if(list.length){ return list[list.length-1]; }
    }
    return null;
  }
  function write(el,text){
    if(!el) return false;
    if(el.tagName==='TEXTAREA'||el.tagName==='INPUT'){
      var proto=el.tagName==='TEXTAREA'?window.HTMLTextAreaElement.prototype:window.HTMLInputElement.prototype;
      var setter=Object.getOwnPropertyDescriptor(proto,'value').set;
      if(setter){ setter.call(el,text); } else { el.value=text; }
      el.dispatchEvent(new Event('input',{bubbles:true}));
      el.dispatchEvent(new Event('change',{bubbles:true}));
    } else {
      el.innerHTML='';
      el.textContent=text;
      el.dispatchEvent(new Event('input',{bubbles:true}));
    }
    return true;
  }
  function fire(){
    var btns=document.querySelectorAll('button,[role="button"],[type="submit"]');
    for(var i=0;i<btns.length;i++){
      var b=btns[i];
      var t=(b.innerText||b.getAttribute('aria-label')||b.title||'').toLowerCase();
      if(t.indexOf('send')>=0||t.indexOf('发送')>=0||t.indexOf('submit')>=0){ b.click(); return true; }
    }
    var inp=inputEl();
    if(inp){
      inp.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));
      return true;
    }
    return false;
  }
  var timer=setInterval(function(){
    tries++;
    if(!sent){
      var inp=inputEl();
      if(inp){
        write(inp,q);
        sent=true;
        setTimeout(fire,400);
      } else if(tries>25){
        clearInterval(timer);
        finish(false,'页面上找不到输入框，这个站点可能需要登录或加载失败');
      }
      return;
    }
    if(tries>150){
      clearInterval(timer);
      finish(false,'等了两分钟还没出答案，站点可能在排队或要验证');
      return;
    }
    var el=answerEl();
    if(!el) return;
    var txt=(el.innerText||'').trim();
    if(txt.length<3) return;
    if(txt===last){
      stable++;
      if(stable>=3){
        clearInterval(timer);
        finish(true,txt.slice(0,4000));
      }
    } else {
      last=txt;
      stable=0;
    }
  },800);
  return 'started';
"""
}