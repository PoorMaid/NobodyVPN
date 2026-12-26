package io.nekohasekai.sagernet.nobody.browser

import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.Collections

object DevtoolsLimits {
    const val NETWORK = 200
    const val RESPONSE_PREVIEW = 6000
    const val NODES = 800
    const val STORE_ITEMS = 300
}

class NetRecord(
    val at: Long,
    val method: String,
    val url: String,
    val status: Int,
    val cost: Long,
    val size: Long,
    val kind: String,
    val response: String,
    val failed: Boolean,
)

class StoreRecord(
    val scope: String,
    val key: String,
    val value: String,
)

class DomNode(
    val index: Int,
    val depth: Int,
    val tag: String,
    val id: String,
    val classes: String,
    val text: String,
    val attrs: String,
    val width: Int,
    val height: Int,
)

object DevtoolsStore {

    private val nets = Collections.synchronizedList(ArrayList<NetRecord>())
    private val doms = Collections.synchronizedList(ArrayList<DomNode>())
    private val stores = Collections.synchronizedList(ArrayList<StoreRecord>())

    @Volatile
    var domStamp: Long = 0L

    fun addNet(record: NetRecord) {
        nets.add(record)
        while (nets.size > DevtoolsLimits.NETWORK) nets.removeAt(0)
    }

    fun nets(): List<NetRecord> = synchronized(nets) { nets.toList() }

    fun clearNet() = nets.clear()

    fun setDom(list: List<DomNode>) {
        doms.clear()
        doms.addAll(list)
        domStamp = System.currentTimeMillis()
    }

    fun dom(): List<DomNode> = synchronized(doms) { doms.toList() }

    fun setStore(list: List<StoreRecord>) {
        stores.clear()
        stores.addAll(list)
    }

    fun store(): List<StoreRecord> = synchronized(stores) { stores.toList() }

    fun clearStore() = stores.clear()

    fun clearAll() {
        nets.clear()
        doms.clear()
        stores.clear()
        BrowserConsole.clear()
    }

    private val recent = Collections.synchronizedMap(HashMap<String, Long>())

    fun recordResource(web: WebView?, method: String, url: String, mime: String) {
        if (web == null) return
        val now = System.currentTimeMillis()
        val stamp = synchronized(recent) { recent[url] }
        if (stamp != null && now - stamp < 1500L) return
        synchronized(recent) {
            recent[url] = now
            if (recent.size > 400) {
                val cutoff = now - 8000L
                recent.entries.removeAll { it.value < cutoff }
            }
        }
        addNet(NetRecord(now, method, url.take(600), 0, 0L, 0L, "resource", mime, false))
    }

    fun parseNet(raw: String) {
        runCatching {
            val json = JSONObject(raw)
            addNet(
                NetRecord(
                    System.currentTimeMillis(),
                    json.optString("method", "GET").uppercase(),
                    json.optString("url"),
                    json.optInt("status", 0),
                    json.optLong("cost", 0L),
                    json.optLong("size", 0L),
                    json.optString("kind", "xhr"),
                    json.optString("body", "").take(DevtoolsLimits.RESPONSE_PREVIEW),
                    json.optBoolean("failed", false),
                )
            )
        }
    }

    fun parseDom(raw: String) {
        runCatching {
            val array = JSONArray(raw)
            val list = ArrayList<DomNode>(array.length())
            for (index in 0 until array.length()) {
                if (list.size >= DevtoolsLimits.NODES) break
                val item = array.optJSONObject(index) ?: continue
                list.add(
                    DomNode(
                        item.optInt("i", list.size),
                        item.optInt("d", 0),
                        item.optString("t"),
                        item.optString("id"),
                        item.optString("c"),
                        item.optString("x", "").take(90),
                        item.optString("a", "").take(400),
                        item.optInt("w", 0),
                        item.optInt("h", 0),
                    )
                )
            }
            setDom(list)
        }
    }

    fun parseStore(raw: String) {
        runCatching {
            val array = JSONArray(raw)
            val list = ArrayList<StoreRecord>(array.length())
            for (index in 0 until array.length()) {
                if (list.size >= DevtoolsLimits.STORE_ITEMS) break
                val item = array.optJSONObject(index) ?: continue
                list.add(
                    StoreRecord(
                        item.optString("s"),
                        item.optString("k"),
                        item.optString("v", "").take(400),
                    )
                )
            }
            setStore(list)
        }
    }
}

class DevBridge {

    @JavascriptInterface
    fun net(payload: String) {
        DevtoolsStore.parseNet(payload)
    }

    @JavascriptInterface
    fun dom(payload: String) {
        DevtoolsStore.parseDom(payload)
    }

    @JavascriptInterface
    fun store(payload: String) {
        DevtoolsStore.parseStore(payload)
    }

    @JavascriptInterface
    fun log(level: String, message: String) {
        BrowserConsole.add(level.uppercase(), message, "", 0)
    }
}

object ConsoleDraft {
    var text: String = ""
    val history = ArrayList<String>()

    fun push(command: String) {
        history.remove(command)
        history.add(0, command)
        while (history.size > 20) history.removeAt(history.size - 1)
    }
}

object DevtoolsAgent {

    private var current: WeakReference<WebView>? = null

    fun attach(web: WebView) {
        current = WeakReference(web)
    }

    fun detach(web: WebView) {
        if (current?.get() === web) current = null
    }

    fun web(): WebView? = current?.get()

    fun evaluate(script: String, callback: ((String) -> Unit)? = null) {
        val target = web() ?: return
        runCatching {
            if (callback == null) {
                target.evaluateJavascript(script, null)
            } else {
                target.evaluateJavascript(script) { value -> callback(value?.let { unquote(it) } ?: "") }
            }
        }
    }

    private fun unquote(raw: String): String {
        if (raw.length < 2 || raw.first() != '"') return raw
        return runCatching { JSONObject("{\"v\":$raw}").optString("v") }.getOrDefault(raw)
    }

    fun inject(web: WebView) {
        attach(web)
        web.evaluateJavascript(SCRIPT, null)
    }

    fun collectDom() {
        evaluate(DOM_JS, null)
    }

    fun highlight(index: Int) {
        evaluate(
            "(function(){try{var all=document.querySelectorAll('[data-nbdev]');" +
                "for(var i=0;i<all.length;i++){all[i].style.outline='';}" +
                "var t=document.querySelector('[data-nbdev=\"$index\"]');" +
                "if(t){t.style.outline='3px solid #FF3B30';t.scrollIntoView({block:'center'});}" +
                "}catch(e){}})()",
            null,
        )
    }

    fun collectStore() {
        evaluate(STORE_JS, null)
    }

    fun clearStore(scope: String) {
        if (scope == "cookie") {
            android.webkit.CookieManager.getInstance().removeAllCookies(null)
            android.webkit.CookieManager.getInstance().flush()
            return
        }
        evaluate("try{window.$scope.clear();}catch(e){}", null)
        collectStore()
    }

    private const val DOM_JS = """(function(){try{
var out=[];var limit=800;
function walk(el,d){
  if(out.length>=limit||d>14)return;
  if(!el||el.nodeType!==1)return;
  var cs=null;try{cs=getComputedStyle(el);}catch(e){}
  var r=null;try{r=el.getBoundingClientRect();}catch(e){}
  var attrs='';
  try{for(var i=0;i<el.attributes.length&&i<8;i++){var a=el.attributes[i];attrs+=a.name+'="'+String(a.value).slice(0,40)+'" ';}}catch(e){}
  var text='';
  try{for(var j=0;j<el.childNodes.length;j++){var n=el.childNodes[j];if(n.nodeType===3){text+=n.nodeValue;}}text=text.replace(/\s+/g,' ').trim().slice(0,90);}catch(e){}
  try{el.setAttribute('data-nbdev',String(out.length));}catch(e){}
  out.push({i:out.length,d:d,t:el.tagName?el.tagName.toLowerCase():'',id:el.id||'',c:(el.className&&el.className.toString)?el.className.toString().slice(0,60):'',x:text,a:attrs,w:r?Math.round(r.width):0,h:r?Math.round(r.height):0});
  var kids=el.children||[];
  for(var k=0;k<kids.length;k++)walk(kids[k],d+1);
}
walk(document.body||document.documentElement,0);
window.NBDev&&window.NBDev.dom(JSON.stringify(out));
}catch(e){}})()"""

    private const val STORE_JS = """(function(){try{
var out=[];
function dump(scope,obj){
  try{for(var i=0;i<obj.length&&i<100;i++){var k=obj.key(i);var v=obj.getItem(k);out.push({s:scope,k:k,v:String(v).slice(0,400)});}}catch(e){}
}
dump('localStorage',localStorage);
dump('sessionStorage',sessionStorage);
try{var ck=document.cookie||'';var parts=ck?ck.split('; '):[];for(var i=0;i<parts.length;i++){var p=parts[i];var idx=p.indexOf('=');out.push({s:'cookie',k:idx>0?p.slice(0,idx):p,v:idx>0?p.slice(idx+1):''});}}catch(e){}
window.NBDev&&window.NBDev.store(JSON.stringify(out));
}catch(e){}})()"""

    private const val SCRIPT = """(function(){
if(window.__nbDevHooked)return;window.__nbDevHooked=true;
function send(o){try{window.NBDev&&window.NBDev.net(JSON.stringify(o));}catch(e){}}
function report(method,url,status,cost,size,kind,body,failed){send({method:method,url:String(url).slice(0,600),status:status,cost:cost,size:size,kind:kind,body:String(body||''),failed:!!failed});}
try{
var XO=XMLHttpRequest.prototype.open, XS=XMLHttpRequest.prototype.send;
XMLHttpRequest.prototype.open=function(m,u){this.__nb={m:m,u:u,t:Date.now()};return XO.apply(this,arguments);};
XMLHttpRequest.prototype.send=function(){
 var self=this;
 this.addEventListener('loadend',function(){
  try{
   var b='';try{if(self.responseType===''||self.responseType==='text')b=self.responseText||'';}catch(e){}
   report(self.__nb?self.__nb.m:'GET',self.__nb?self.__nb.u:'',self.status,Date.now()-(self.__nb?self.__nb.t:Date.now()),b.length,'xhr',b.slice(0,6000),self.status===0);
  }catch(e){}
 });
 return XS.apply(this,arguments);};
}catch(e){}
try{
var F=window.fetch;
if(F){window.fetch=function(input,init){
 var url=(typeof input==='string')?input:(input&&input.url)||'';
 var method=(init&&init.method)||'GET';var t=Date.now();
 return F.apply(this,arguments).then(function(res){
  try{res.clone().text().then(function(b){report(method,url,res.status,Date.now()-t,b.length,'fetch',b.slice(0,6000),!res.ok);}).catch(function(){});}catch(e){}
  return res;}).catch(function(err){report(method,url,0,Date.now()-t,0,'fetch',String(err),true);throw err;});
};}
}catch(e){}
try{
window.addEventListener('error',function(e){try{window.NBDev&&window.NBDev.log('ERROR',(e.message||'script error')+' @ '+(e.filename||'')+':'+(e.lineno||0));}catch(x){}} ,true);
window.addEventListener('unhandledrejection',function(e){try{window.NBDev&&window.NBDev.log('ERROR','unhandled '+(e.reason&&e.reason.message?e.reason.message:String(e.reason)));}catch(x){}});
}catch(e){}
})()"""
}