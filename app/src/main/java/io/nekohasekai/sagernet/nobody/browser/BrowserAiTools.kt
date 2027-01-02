package io.nekohasekai.sagernet.nobody.browser

import android.webkit.WebView
import org.json.JSONObject

object BrowserAiTools {

    data class Tool(val name: String, val summary: String, val sample: String)

    interface Host {
        fun openUrl(url: String): String
        fun back(): String
        fun forward(): String
        fun reload(): String
        fun newTab(url: String): String
        fun zoom(percent: Int): String
        fun desktop(on: Boolean): String
        fun switchSetting(key: String, on: Boolean): String
        fun downloadPage(): String
        fun copy(text: String): String
        fun cookies(): String
        fun pageInfo(): String
    }

    var host: Host? = null

    val tools: List<Tool> = listOf(
        Tool("read_page", "读取当前页面正文（最多 6000 字）", "{}"),
        Tool("query", "用 CSS 选择器查元素，返回数量与前几个的标签和文字", "{\"selector\":\"a.download\"}"),
        Tool("click", "按文字或选择器点击元素，会先滚动到可见处", "{\"text\":\"立即下载\"}"),
        Tool("fill", "往输入框写内容并触发 input/change 事件", "{\"selector\":\"#q\",\"text\":\"关键词\"}"),
        Tool("press_enter", "在输入框或页面里按回车提交，可用 selector 或文字定位", "{\"selector\":\"#cmd\"}"),
        Tool("scroll", "滚动页面，dir 取 down/up/top/bottom", "{\"dir\":\"down\"}"),
        Tool("highlight", "把匹配元素描红加框，让用户看见位置", "{\"text\":\"价格\"}"),
        Tool("links", "列出页面前 40 条链接的标题与地址", "{}"),
        Tool("eval", "执行一段 JavaScript，仅在前面的工具做不到时用", "{\"js\":\"document.title\"}"),
        Tool("set_text", "改页面上元素的文字，selector 或 text 定位，value 是新文字", "{\"text\":\"下载\",\"value\":\"78\"}"),
        Tool("remove_element", "删除页面上的元素，广告、遮挡层、按钮都能删", "{\"selector\":\".ad-banner\"}"),
        Tool("set_number", "改网页里的数值或字符串变量，lock=true 时锁定不让页面改回", "{\"path\":\"player.gold\",\"value\":99999,\"lock\":true}"),
        Tool("page_data", "扫描网页里的数值与字符变量，用于 H5 游戏改数据", "{}"),
        Tool("edit_mode", "开启或关闭可视化编辑模式，on=false 关闭", "{\"on\":true}"),
        Tool("text_of", "取某个元素或选择器的完整文字，比 query 更详细", "{\"selector\":\"h1\"}"),
        Tool("html_of", "取某个元素的 HTML 源码片段，用来看结构", "{\"selector\":\"table\"}"),
        Tool("select_option", "在下拉框里选中一项，text 或 value 匹配", "{\"selector\":\"#city\",\"text\":\"广州\"}"),
        Tool("storage", "读写页面的本地存储，action 取 list/get/set/remove/clear", "{\"area\":\"local\",\"action\":\"list\"}"),
        Tool("open_url", "在浏览器里打开一个网址，网页、搜索词都行", "{\"url\":\"https://example.com\"}"),
        Tool("back", "浏览器返回上一页", "{}"),
        Tool("forward", "浏览器前进到下一页", "{}"),
        Tool("reload", "重新加载当前页面", "{}"),
        Tool("new_tab", "开一个新标签页，可带网址", "{\"url\":\"https://example.com\"}"),
        Tool("zoom", "设置网页缩放百分比，常用 100/120/150", "{\"percent\":120}"),
        Tool("desktop_mode", "切换电脑版或手机版网页，on=true 电脑版", "{\"on\":true}"),
        Tool("set_setting", "改浏览器开关，key 取 adblock/no_image/dark/desktop/third_cookie/dnt", "{\"key\":\"adblock\",\"on\":false}"),
        Tool("download_page", "把当前页面或链接直接交给下载器", "{}"),
        Tool("copy_text", "把一段文字复制到剪贴板", "{\"text\":\"要复制的文字\"}"),
        Tool("cookies", "读取当前站点的 Cookie", "{}"),
        Tool("page_info", "当前页面的地址、标题、能否返回前进、加载进度", "{}"),
        Tool("done", "任务结束，把最终答复给用户", "{\"answer\":\"已经打开下载页\"}"),
    )

    val writable: Set<String> = setOf(
        "click", "fill", "press_enter", "scroll", "highlight", "eval", "select_option", "storage",
        "set_text", "remove_element", "set_number", "page_data", "edit_mode",
    )

    val needScript: Set<String> = setOf("eval", "storage")

    val needNav: Set<String> = setOf("open_url", "back", "forward", "reload", "new_tab", "desktop_mode")

    val needSettings: Set<String> = setOf("zoom", "set_setting")

    val needClipboard: Set<String> = setOf("copy_text", "download_page")

    private const val ENTER_BODY =
        "var el=null;if(sel){el=document.querySelector(sel);}" +
            "if(!el&&t){var all=document.querySelectorAll('textarea,input,button,a,[contenteditable=\"true\"]');" +
            "for(var i=0;i<all.length;i++){var s=(all[i].innerText||all[i].value||all[i].getAttribute('aria-label')||'');" +
            "if(s.indexOf(t)>=0){el=all[i];break;}}}" +
            "if(!el){return JSON.stringify({ok:false,error:'找不到要按回车的元素'});}" +
            "try{el.focus();}catch(e){}" +
            "['keydown','keypress','keyup'].forEach(function(tp){el.dispatchEvent(new KeyboardEvent(tp,{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true}));});" +
            "var f=el.form;if(f&&f.requestSubmit){try{f.requestSubmit();}catch(e){}}" +
            "return JSON.stringify({ok:true,tag:el.tagName});"

    private val hostTools: Set<String> = setOf(
        "open_url", "back", "forward", "reload", "new_tab", "zoom", "desktop_mode",
        "set_setting", "download_page", "copy_text", "cookies", "page_info",
    )

    private val editOps = mapOf(
        "set_text" to "setText",
        "remove_element" to "remove",
        "set_number" to "set",
        "page_data" to "nums",
        "edit_mode" to "on",
    )

    fun spec(): String {
        val builder = StringBuilder()
        for (tool in tools) {
            builder.append("- ").append(tool.name).append("：").append(tool.summary)
            builder.append("，参数示例 ").append(tool.sample).append("\n")
        }
        return builder.toString()
    }

    fun run(view: WebView?, name: String, args: JSONObject, onResult: (String) -> Unit) {
        if (view == null) {
            onResult("{\"ok\":false,\"error\":\"没有可操作的页面\"}")
            return
        }
        if (name in hostTools) {
            val target = host
            if (target == null) {
                onResult("{\"ok\":false,\"error\":\"浏览器窗口没有就绪，先回到浏览器页面再试\"}")
                return
            }
            onResult(runHost(target, name, args))
            return
        }
        val editOp = editOps[name]
        if (editOp != null) {
            runEdit(view, editOp, name, args, onResult)
            return
        }
        val script = when (name) {
            "read_page" -> READ_JS
            "query" -> "(function(sel){" + QUERY_BODY + "})(" + JSONObject.quote(args.optString("selector", "body")) + ")"
            "click" -> "(function(t,sel){" + CLICK_BODY + "})(" +
                JSONObject.quote(args.optString("text")) + "," + JSONObject.quote(args.optString("selector")) + ")"
            "fill" -> "(function(sel,t){" + FILL_BODY + "})(" +
                JSONObject.quote(args.optString("selector")) + "," + JSONObject.quote(args.optString("text")) + ")"
            "press_enter" -> "(function(sel,t){" + ENTER_BODY + "})(" +
                JSONObject.quote(args.optString("selector")) + "," + JSONObject.quote(args.optString("text")) + ")"
            "scroll" -> "(function(dir){" + SCROLL_BODY + "})(" + JSONObject.quote(args.optString("dir", "down")) + ")"
            "highlight" -> "(function(t,sel){" + HIGHLIGHT_BODY + "})(" +
                JSONObject.quote(args.optString("text")) + "," + JSONObject.quote(args.optString("selector")) + ")"
            "links" -> LINKS_JS
            "text_of" -> "(function(sel){" + TEXT_OF_BODY + "})(" + JSONObject.quote(args.optString("selector", "body")) + ")"
            "html_of" -> "(function(sel){" + HTML_OF_BODY + "})(" + JSONObject.quote(args.optString("selector", "body")) + ")"
            "select_option" -> "(function(sel,t){" + SELECT_BODY + "})(" +
                JSONObject.quote(args.optString("selector")) + "," + JSONObject.quote(args.optString("text")) + ")"
            "storage" -> "(function(area,action,key,value){" + STORAGE_BODY + "})(" +
                JSONObject.quote(args.optString("area", "local")) + "," +
                JSONObject.quote(args.optString("action", "list")) + "," +
                JSONObject.quote(args.optString("key")) + "," +
                JSONObject.quote(args.optString("value")) + ")"
            "eval" -> "(function(){try{var v=eval(" + JSONObject.quote(args.optString("js")) +
                ");return JSON.stringify({ok:true,value:String(v).slice(0,2000)});}catch(e){return JSON.stringify({ok:false,error:String(e)});}})()"
            else -> {
                onResult("{\"ok\":false,\"error\":\"未知工具\"}")
                return
            }
        }
        runCatching {
            view.evaluateJavascript(script) { raw -> onResult(decode(raw)) }
        }.onFailure {
            onResult("{\"ok\":false,\"error\":\"" + (it.message ?: "执行失败").replace("\"", "'") + "\"}")
        }
    }

    private fun numeric(raw: Any?): Any {
        val text = raw?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return ""
        val asLong = text.toLongOrNull()
        if (asLong != null) return asLong
        val asDouble = text.toDoubleOrNull()
        if (asDouble != null) return asDouble
        return text
    }

    private fun runEdit(
        view: WebView,
        op: String,
        tool: String,
        args: JSONObject,
        onResult: (String) -> Unit,
    ) {
        val editArgs = JSONObject()
        when (tool) {
            "set_text" -> {
                editArgs.put("sel", args.optString("selector"))
                editArgs.put("text", args.optString("text"))
                editArgs.put("value", args.optString("value"))
                editArgs.put("html", args.optBoolean("html", false))
            }
            "remove_element" -> {
                editArgs.put("sel", args.optString("selector"))
                editArgs.put("text", args.optString("text"))
            }
            "set_number" -> {
                editArgs.put("path", args.optString("path"))
                editArgs.put("value", numeric(args.opt("value")))
            }
            "edit_mode" -> editArgs.put("on", args.optBoolean("on", true))
            else -> Unit
        }
        val context = view.context
        io.nekohasekai.sagernet.nobody.core.NbWebEdit.inject(view, context) {
            io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(view, op, editArgs) { first ->
                if (tool != "set_number" || !args.optBoolean("lock", false)) {
                    onResult(first?.toString() ?: "{\"ok\":false,\"error\":\"没有返回内容\"}")
                    return@call
                }
                val lockArgs = JSONObject()
                lockArgs.put("path", args.optString("path"))
                lockArgs.put("value", numeric(args.opt("value")))
                io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(view, "lock", lockArgs) { second ->
                    val merged = JSONObject()
                    merged.put("ok", second?.optBoolean("ok") == true)
                    merged.put("locked", args.optString("path"))
                    merged.put("set", first?.optBoolean("ok") == true)
                    view.postDelayed({
                        io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(view, "locks", JSONObject()) { third ->
                            val list = third?.optJSONArray("list")
                            var verified = false
                            if (list != null) {
                                for (i in 0 until list.length()) {
                                    val row = list.optJSONObject(i) ?: continue
                                    if (row.optString("path") != args.optString("path")) continue
                                    verified = row.optBoolean("ok", false)
                                    merged.put("now", row.opt("now") ?: "")
                                    merged.put("watch", row.optBoolean("hook", false))
                                    merged.put("hits", row.optInt("hits", 0))
                                    break
                                }
                            }
                            merged.put("verified", verified)
                            merged.put("note", if (verified) "已锁定并回读一致" else "锁定后回读不一致，值仍被页面改写")
                            onResult(merged.toString())
                        }
                    }, 900L)
                }
            }
        }
    }

    private fun runHost(target: Host, name: String, args: JSONObject): String = runCatching {
        when (name) {
            "open_url" -> target.openUrl(args.optString("url"))
            "back" -> target.back()
            "forward" -> target.forward()
            "reload" -> target.reload()
            "new_tab" -> target.newTab(args.optString("url"))
            "zoom" -> target.zoom(args.optInt("percent", 100))
            "desktop_mode" -> target.desktop(args.optBoolean("on", true))
            "set_setting" -> target.switchSetting(args.optString("key"), args.optBoolean("on", true))
            "download_page" -> target.downloadPage()
            "copy_text" -> target.copy(args.optString("text"))
            "cookies" -> target.cookies()
            "page_info" -> target.pageInfo()
            else -> "{\"ok\":false,\"error\":\"未知工具\"}"
        }
    }.getOrElse {
        "{\"ok\":false,\"error\":\"" + (it.message ?: "执行失败").replace("\"", "'") + "\"}"
    }

    private fun decode(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return "{\"ok\":false,\"error\":\"页面没有返回结果\"}"
        return runCatching { JSONObject("{\"v\":" + raw + "}").optString("v") }
            .getOrElse { raw }
            .ifBlank { "{\"ok\":false,\"error\":\"页面没有返回结果\"}" }
    }

    private const val PICK_JS = """
function nbPick(text, sel){
  if(sel){ try{ var one=document.querySelector(sel); if(one) return one; }catch(e){} }
  var pool=document.querySelectorAll('a,button,[role=button],input[type=submit],input[type=button],label,li,div,span');
  var hit=null;
  if(text){
    for(var i=0;i<pool.length;i++){
      var el=pool[i];
      var t=(el.innerText||el.value||el.getAttribute('aria-label')||'').trim();
      if(t && t.indexOf(text)>=0){ hit=el; break; }
    }
  }
  return hit;
}
"""

    private const val READ_JS = """
(function(){
  var a=document.querySelector('article,main,[role=main]')||document.body;
  var t=a?(a.innerText||''):'';
  t=t.replace(/\s+\n/g,'\n').trim().slice(0,6000);
  return JSON.stringify({ok:true,title:document.title,url:location.href,text:t});
})()
"""

    private const val QUERY_BODY = """
  var out={ok:true,count:0,items:[]};
  try{
    var els=document.querySelectorAll(sel);
    out.count=els.length;
    for(var i=0;i<els.length&&i<6;i++){
      var e=els[i];
      var t=(e.innerText||e.value||e.getAttribute('aria-label')||'').trim().slice(0,60);
      out.items.push({tag:e.tagName.toLowerCase(),text:t});
    }
  }catch(err){ out.ok=false; out.error=String(err); }
  return JSON.stringify(out);
"""

    private const val CLICK_BODY = PICK_JS + """
  try{
    var el=nbPick(t,sel);
    if(!el){ return JSON.stringify({ok:false,error:'没有找到可点的元素'}); }
    el.scrollIntoView({block:'center'});
    var label=(el.innerText||el.value||el.getAttribute('aria-label')||el.tagName||'').trim().slice(0,40);
    el.click();
    return JSON.stringify({ok:true,clicked:label});
  }catch(err){ return JSON.stringify({ok:false,error:String(err)}); }
"""

    private const val FILL_BODY = PICK_JS + """
  try{
    var el=nbPick('',sel);
    if(!el){ return JSON.stringify({ok:false,error:'没有找到输入框'}); }
    if(el.focus) el.focus();
    var proto=el.tagName==='TEXTAREA'?window.HTMLTextAreaElement.prototype:window.HTMLInputElement.prototype;
    var setter=Object.getOwnPropertyDescriptor(proto,'value').set;
    if(setter){ setter.call(el,t); } else { el.value=t; }
    el.dispatchEvent(new Event('input',{bubbles:true}));
    el.dispatchEvent(new Event('change',{bubbles:true}));
    return JSON.stringify({ok:true,filled:t.slice(0,60)});
  }catch(err){ return JSON.stringify({ok:false,error:String(err)}); }
"""

    private const val SCROLL_BODY = """
  try{
    var h=window.innerHeight||600;
    if(dir==='top'){ window.scrollTo(0,0); }
    else if(dir==='bottom'){ window.scrollTo(0,document.body.scrollHeight); }
    else if(dir==='up'){ window.scrollBy(0,-h*0.8); }
    else { window.scrollBy(0,h*0.8); }
    return JSON.stringify({ok:true,y:Math.round(window.scrollY),height:document.body.scrollHeight});
  }catch(err){ return JSON.stringify({ok:false,error:String(err)}); }
"""

    private const val HIGHLIGHT_BODY = PICK_JS + """
  try{
    var old=document.querySelectorAll('[data-nb-ai-mark]');
    for(var i=0;i<old.length;i++){ old[i].removeAttribute('data-nb-ai-mark'); old[i].style.outline=''; }
    var el=nbPick(t,sel);
    if(!el){ return JSON.stringify({ok:false,error:'没有找到要高亮的元素'}); }
    el.setAttribute('data-nb-ai-mark','1');
    el.style.outline='2px solid #ff3b30';
    el.scrollIntoView({block:'center'});
    return JSON.stringify({ok:true,marked:true});
  }catch(err){ return JSON.stringify({ok:false,error:String(err)}); }
"""

    private const val TEXT_OF_BODY = """
  try{
    var el=document.querySelector(sel);
    if(!el){ return JSON.stringify({ok:false,error:'页面上没有这个元素'}); }
    var t=(el.innerText||el.textContent||'').replace(/\s+\n/g,'\n').trim().slice(0,4000);
    return JSON.stringify({ok:true,text:t});
  }catch(err){ return JSON.stringify({ok:false,error:String(err)}); }
"""

    private const val HTML_OF_BODY = """
  try{
    var el=document.querySelector(sel);
    if(!el){ return JSON.stringify({ok:false,error:'页面上没有这个元素'}); }
    var h=(el.outerHTML||'').slice(0,4000);
    return JSON.stringify({ok:true,html:h});
  }catch(err){ return JSON.stringify({ok:false,error:String(err)}); }
"""

    private const val SELECT_BODY = """
  try{
    var el=document.querySelector(sel);
    if(!el){ return JSON.stringify({ok:false,error:'没有找到下拉框'}); }
    var tag=el.tagName.toLowerCase();
    if(tag!=='select'){ return JSON.stringify({ok:false,error:'这个元素不是下拉框'}); }
    var picked='';
    for(var i=0;i<el.options.length;i++){
      var op=el.options[i];
      if((t&&op.text.trim().indexOf(t)>=0)||(t&&op.value===t)){ el.selectedIndex=i; picked=op.text.trim(); break; }
    }
    if(!picked){ return JSON.stringify({ok:false,error:'下拉框里没有这一项'}); }
    el.dispatchEvent(new Event('input',{bubbles:true}));
    el.dispatchEvent(new Event('change',{bubbles:true}));
    return JSON.stringify({ok:true,selected:picked});
  }catch(err){ return JSON.stringify({ok:false,error:String(err)}); }
"""

    private const val STORAGE_BODY = """
  try{
    var box=area==='session'?window.sessionStorage:window.localStorage;
    if(action==='list'){
      var out={};
      for(var i=0;i<box.length&&i<60;i++){ var k=box.key(i); out[k]=String(box.getItem(k)).slice(0,300); }
      return JSON.stringify({ok:true,items:out,count:box.length});
    }
    if(action==='get'){
      var v=box.getItem(key);
      return JSON.stringify({ok:v!==null,value:v===null?'':String(v).slice(0,2000)});
    }
    if(action==='set'){
      box.setItem(key,String(value));
      return JSON.stringify({ok:true,key:key,value:String(value).slice(0,200)});
    }
    if(action==='remove'){
      box.removeItem(key);
      return JSON.stringify({ok:true,removed:key});
    }
    if(action==='clear'){
      box.clear();
      return JSON.stringify({ok:true,cleared:true});
    }
    return JSON.stringify({ok:false,error:'action 只支持 list/get/set/remove/clear'});
  }catch(err){ return JSON.stringify({ok:false,error:String(err)}); }
"""

    private const val LINKS_JS = """
(function(){
  var out=[];
  var as=document.querySelectorAll('a[href]');
  for(var i=0;i<as.length&&out.length<40;i++){
    var a=as[i];
    var t=(a.innerText||a.getAttribute('aria-label')||'').trim().slice(0,50);
    if(!t) continue;
    out.push({text:t,href:a.href});
  }
  return JSON.stringify({ok:true,count:out.length,items:out});
})()
"""
}