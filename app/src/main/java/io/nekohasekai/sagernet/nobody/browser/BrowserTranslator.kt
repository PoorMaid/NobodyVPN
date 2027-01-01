package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import io.nekohasekai.sagernet.nobody.NbUi
import org.json.JSONObject

object BrowserTranslator {

    const val MAX_NODES = 4000
    private const val BATCH_NODES = 300

    private val handler = io.nekohasekai.sagernet.nobody.NbUi.handler()

    @Volatile private var running = false

    @Volatile private var busy = false

    @Volatile private var live = false

    @Volatile private var translated = 0

    @Volatile private var skipped = 0

    @Volatile private var phase = "idle"

    @Volatile private var totalNodes = 0
    private var retried = false

    private var progress: ((String) -> Unit)? = null

    private var finish: ((Boolean, String) -> Unit)? = null

    private val liveTask = object : Runnable {
        override fun run() {
            if (!BrowserStore.translateLive) {
                live = false
                return
            }
            runCatching { step(true) }
            handler.postDelayed(this, 2200L)
        }
    }

    private const val COLLECT_JS = """(function(){
if(!window.__nbT){window.__nbT={list:[],orig:[],seen:new Set(),lang:document.documentElement.lang||''};}
var t=window.__nbT;
var out=[];
var start=t.list.length;
if(start>=4000)return JSON.stringify({done:true,texts:[],start:start,total:start});
var docs=[document];
try{var fs=document.querySelectorAll('iframe');for(var f=0;f<fs.length&&f<8;f++){try{var d=fs[f].contentDocument;if(d&&(d.body||d.documentElement))docs.push(d);}catch(e){}}}catch(e){}
for(var di=0;di<docs.length&&out.length<300;di++){
var doc=docs[di];
var root=doc.body||doc.documentElement;
if(!root)continue;
var walker=doc.createTreeWalker(root,NodeFilter.SHOW_TEXT,{acceptNode:function(node){
var v=node.nodeValue;
if(!v)return NodeFilter.FILTER_REJECT;
var s=v.trim();
if(s.length<2)return NodeFilter.FILTER_REJECT;
var p=node.parentNode;
if(!p||p.nodeType!==1)return NodeFilter.FILTER_REJECT;
var tag=p.nodeName;
if(tag==='SCRIPT'||tag==='STYLE'||tag==='NOSCRIPT'||tag==='TEXTAREA'||tag==='CODE'||tag==='PRE')return NodeFilter.FILTER_REJECT;
if(p.isContentEditable)return NodeFilter.FILTER_REJECT;
if(t.seen.has(node))return NodeFilter.FILTER_REJECT;
var r=p.getBoundingClientRect();
if(r&&r.width===0&&r.height===0)return NodeFilter.FILTER_REJECT;
return NodeFilter.FILTER_ACCEPT;
}});
var n;
while((n=walker.nextNode())&&out.length<300){
t.seen.add(n);
t.list.push(n);
t.orig.push(n.nodeValue);
out.push(n.nodeValue.trim());
}
}
return JSON.stringify({start:start,texts:out,total:t.list.length});
})()"""

    private const val RESET_JS = """(function(){try{window.__nbT=null;}catch(e){}return 1;})()"""

    private const val APPLY_JS = """(function(items){
var t=window.__nbT;
if(!t)return 0;
var hits=0;
for(var i=0;i<items.length;i++){
var idx=items[i][0];
var node=t.list[idx];
if(!node)continue;
var origin=t.orig[idx]||'';
var lead=(origin.match(/^\s*/)||[''])[0];
var tail=(origin.match(/\s*$/)||[''])[0];
node.nodeValue=lead+items[i][1]+tail;
hits++;
}
return hits;
})"""

    private const val RESTORE_JS = """(function(){
var t=window.__nbT;
if(!t)return 0;
var hits=0;
for(var i=0;i<t.list.length;i++){
var node=t.list[i];
if(!node)continue;
if(t.orig[i]!==undefined){node.nodeValue=t.orig[i];hits++;}
}
t.seen=new Set();
t.list=[];
t.orig=[];
return hits;
})()"""

    fun isRunning(): Boolean = running

    fun translatedCount(): Int = translated

    fun totalCount(): Int = totalNodes

    fun phaseText(): String = when (phase) {
        "collect" -> "收集中"
        "translate" -> "翻译中"
        "done" -> "已完成"
        "fail" -> "失败"
        else -> "待命"
    }

    fun stateLines(): String {
        val progress = if (totalNodes > 0) " · 已翻 " + translated + "/" + totalNodes + " 段" else ""
        return "阶段：" + phaseText() + progress + "\n通道：" + BrowserTranslate.engineName() +
            "\n响应：" + BrowserTranslateCore.costs()
    }

    fun start(
        view: WebView?,
        to: String,
        onProgress: ((String) -> Unit)?,
        onFinish: ((Boolean, String) -> Unit)?,
    ) {
        if (view == null) {
            onFinish?.invoke(false, "请先在浏览器里打开一个网页")
            return
        }
        if (running) {
            onFinish?.invoke(false, "正在翻译中，请稍候")
            return
        }
        running = true
        translated = 0
        skipped = 0
        retried = false
        phase = "collect"
        totalNodes = 0
        progress = onProgress
        finish = onFinish
        view.evaluateJavascript(RESET_JS, null)
        step(false)
    }

    fun stopLive() {
        live = false
        handler.removeCallbacks(liveTask)
    }

    fun startLiveLoop() {
        if (!BrowserStore.translateLive) return
        live = true
        handler.removeCallbacks(liveTask)
        handler.postDelayed(liveTask, 1800L)
    }

    fun restore(view: WebView?) {
        stopLive()
        if (view == null) return
        runCatching { view.evaluateJavascript(RESTORE_JS + "();", null) }
        translated = 0
    }

    @Volatile private var stepAt = 0L

    private fun armWatchdog(incremental: Boolean) {
        val started = stepAt
        handler.postDelayed({
            if (!busy || stepAt != started) return@postDelayed
            busy = false
            if (!incremental) {
                phase = "fail"
                done(false, "这次翻译超过 110 秒还没结果，已经停下。建议先连上节点再试，或缩小到当前可视区域")
            }
        }, 110_000L)
    }

    private fun step(incremental: Boolean) {
        if (busy) return
        busy = true
        stepAt = System.currentTimeMillis()
        armWatchdog(incremental)
        val view = DevtoolsAgent.web()
        if (view == null) {
            busy = false
            if (!incremental) done(false, "请先在浏览器里打开一个网页")
            return
        }
        if (running && !incremental) {
            progress?.invoke("正在收集页面文字…")
        }
        runCatching {
            view.evaluateJavascript(COLLECT_JS, { raw ->
                val payload = decodeString(raw)
                if (payload.isBlank()) {
                    busy = false
                    if (!incremental) done(false, "没能读取页面文字，页面可能还没加载完")
                    return@evaluateJavascript
                }
                val json = runCatching { JSONObject(payload) }.getOrNull()
                if (json == null) {
                    if (!incremental) done(false, "页面结构异常，读不到文字")
                    return@evaluateJavascript
                }
                val start = json.optInt("start", 0)
                val total = json.optInt("total", 0)
                if (total > totalNodes) totalNodes = total
                val rawList = ArrayList<String>()
                val array = json.optJSONArray("texts")
                if (array != null) {
                    for (i in 0 until array.length()) {
                        rawList.add(array.optString(i))
                    }
                }
                if (rawList.isEmpty()) {
                    busy = false
                    if (incremental) return@evaluateJavascript
                    if (translated > 0 && total > 0 && translated >= total) {
                        done(true, resultText(true))
                        return@evaluateJavascript
                    }
                    if (!retried && total > 0) {
                        retried = true
                        translated = 0
                        progress?.invoke("正在重新收集页面文字…")
                        view.evaluateJavascript(RESET_JS, null)
                        step(false)
                        return@evaluateJavascript
                    }
                    done(false, "未能从页面收集到可翻译文字，请刷新页面后重试")
                    return@evaluateJavascript
                }
                val target = BrowserStore.translateTo
                val from = BrowserStore.translateFrom
                val outgoing = ArrayList<String>()
                val shields = ArrayList<List<String>>()
                val offsets = ArrayList<Int>()
                for (i in rawList.indices) {
                    val text = rawList[i]
                    if (text.isBlank()) continue
                    if (skipSame(text, from, target)) {
                        skipped++
                        continue
                    }
                    val shield = BrowserGlossary.protect(text)
                    outgoing.add(shield.first)
                    shields.add(shield.second)
                    offsets.add(start + i)
                }
                if (outgoing.isEmpty()) {
                    busy = false
                    if (json.optInt("total", 0) <= start + rawList.size) {
                        if (skipped > 0 && translated == 0 && !incremental) {
                            done(false, "本页文字与目标语言相同，已跳过 " + skipped + " 段。如需强制翻译，请关闭「跳过同语言段落」后重试")
                        } else {
                            done(true, resultText(true))
                        }
                    } else {
                        step(incremental)
                    }
                    return@evaluateJavascript
                }
                phase = "translate"
                progress?.invoke("正在翻译 " + (start + 1) + " 到 " + (start + rawList.size) + " 段…")
                val base = translated
                io.nekohasekai.sagernet.nobody.core.NbTask.launchHeavy {
                    val result = BrowserTranslate.translateAll(outgoing, target) { done, total ->
                        handler.post {
                            if (!view.isAttachedToWindow) return@post
                            translated = base + done
                            progress?.invoke("正在翻译 " + translated + "/" + (base + total) + " 段")
                        }
                    }
                    handler.post {
                        busy = false
                        if (!view.isAttachedToWindow) return@post
                        if (result == null) {
                            done(false, BrowserTranslate.failureNote())
                            return@post
                        }
                        val restored = ArrayList<String>()
                        for (i in result.indices) {
                            restored.add(BrowserGlossary.restore(result[i], shields.getOrElse(i) { emptyList() }))
                        }
                        applyBatch(view, offsets, restored) { hits ->
                            handler.post {
                                if (!view.isAttachedToWindow) return@post
                                if (hits <= 0) {
                                    done(false, "翻译结果未能写入页面，请刷新页面后重试")
                                    return@post
                                }
                                translated = base + result.size
                                progress?.invoke("已翻译 " + translated + " 段")
                                if (translated >= MAX_NODES) {
                                    done(true, resultText(false))
                                    return@post
                                }
                                if (json.optInt("total", 0) <= start + rawList.size) {
                                    done(true, resultText(true))
                                } else {
                                    step(incremental)
                                }
                            }
                        }
                    }
                }
            })
        }.onFailure {
            busy = false
            if (!incremental) done(false, "页面还没准备好，等加载完再试")
        }
    }

    private fun applyBatch(view: WebView, offsets: List<Int>, texts: List<String>, onHits: (Int) -> Unit) {
        if (texts.isEmpty()) {
            onHits(0)
            return
        }
        val array = org.json.JSONArray()
        for (i in texts.indices) {
            val pair = org.json.JSONArray()
            pair.put(offsets.getOrElse(i) { 0 })
            pair.put(texts[i])
            array.put(pair)
        }
        val script = APPLY_JS + "(" + array.toString() + ");"
        val applied = runCatching {
            view.evaluateJavascript(script) { raw ->
                val hits = raw?.trim()?.toIntOrNull() ?: 0
                onHits(hits)
            }
            true
        }.getOrDefault(false)
        if (!applied) onHits(0)
    }

    private fun skipSame(text: String, from: String, to: String): Boolean {
        if (!BrowserStore.translateSkipSame) return false
        val source = if (from == "auto") BrowserTranslate.detect(text) else from
        if (source.isBlank()) return false
        return BrowserTranslate.sameLang(source, to)
    }

    private fun resultText(all: Boolean): String {
        val done = if (all) "整页翻译完成" else "先翻到这儿"
        val base = done + "，共 " + translated + " 段"
        return if (skipped > 0) base + "，跳过 " + skipped + " 段（已经是目标语言）" else base
    }

    private fun done(success: Boolean, message: String) {
        running = false
        phase = if (success) "done" else "fail"
        val callback = finish
        finish = null
        val reporter = progress
        progress = null
        if (success && BrowserStore.translateLive) startLiveLoop()
        handler.post {
            reporter?.invoke(message)
            callback?.invoke(success, message)
        }
    }

    private fun decodeString(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        val text = if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length > 1) {
            runCatching { JSONObject("{\"v\":" + raw + "}").optString("v") }.getOrElse { raw }
        } else {
            raw
        }
        return text
    }

    fun toast(activity: android.app.Activity, text: String) {
        if (NbUi.alive(activity)) NbUi.toast(activity, text)
    }
}