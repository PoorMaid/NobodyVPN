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
        Tool("read_page", "读取当前页面正文，并列出页面上可点的元素与它们的 sel", "{}"),
        Tool("query", "用 CSS 选择器查元素，返回每一项的文字、sel 与是否可点", "{\"selector\":\"button\"}"),
        Tool("click", "点元素，可用 text 文字、selector 选择器或 query 返回的 index", "{\"selector\":\"[data-nb-ai=\\\"q0\\\"]\"}"),
        Tool("fill", "往输入框写内容并触发 input/change 事件", "{\"selector\":\"#q\",\"text\":\"关键词\"}"),
        Tool("press_enter", "在输入框或页面里按回车提交，可用 selector 或文字定位", "{\"selector\":\"#cmd\"}"),
        Tool("scroll", "滚动页面真实的滚动容器，dir 取 down/up/top/bottom", "{\"dir\":\"down\"}"),
        Tool("highlight", "把匹配元素描红加框，让用户看见位置", "{\"text\":\"价格\"}"),
        Tool("links", "列出页面前 40 条链接的标题与地址", "{}"),
        Tool("eval", "执行一段 JavaScript，仅在前面的工具做不到时用", "{\"js\":\"document.title\"}"),
        Tool("set_text", "改页面上元素的文字，selector 或 text 定位，value 是新文字", "{\"text\":\"下载\",\"value\":\"78\"}"),
        Tool("remove_element", "删除页面上的元素，广告、遮挡层、按钮都能删", "{\"selector\":\".ad-banner\"}"),
        Tool("set_number", "改网页里的数值变量，lock=true 常驻强锁，deep=true 同时改写本地存档", "{\"path\":\"player.gold\",\"value\":99999,\"lock\":true}"),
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
        Tool("help", "查看 AI 空间教程索引与命令清单，args 带 topic 可直读某一篇", "{}"),
        Tool("fs_list", "列出 AI 空间里的目录内容", "{\"path\":\"\"}"),
        Tool("fs_read", "按行读 AI 空间里的文件，from 起始行，to 结束行", "{\"path\":\"help/10-fs.md\",\"from\":1,\"to\":80}"),
        Tool("fs_write", "整文件写入 AI 空间里的文件，父目录会自动创建", "{\"path\":\"notes/a.md\",\"text\":\"内容\"}"),
        Tool("fs_append", "往 AI 空间文件末尾追加内容，适合写记忆", "{\"path\":\"memory/a.md\",\"text\":\"一条事实\"}"),
        Tool("fs_replace", "在 AI 空间文件里按文本替换", "{\"path\":\"notes/a.md\",\"find\":\"旧\",\"repl\":\"新\"}"),
        Tool("fs_delete", "删除 AI 空间里的文件或目录", "{\"path\":\"tmp/a.md\"}"),
        Tool("fs_mkdir", "在 AI 空间建目录", "{\"path\":\"notes/2027\"}"),
        Tool("fs_move", "移动或重命名 AI 空间里的文件", "{\"from\":\"tmp/a.md\",\"to\":\"notes/a.md\"}"),
        Tool("fs_grep", "在 AI 空间目录里搜索文本，返回文件与行号", "{\"path\":\"memory\",\"pattern\":\"金币\"}"),
        Tool("sh", "执行系统命令，channel 取 app/root/shizuku/linux/auto", "{\"cmd\":\"id\",\"channel\":\"auto\"}"),
        Tool("run_sh", "执行 AI 空间 scripts/ 下的 shell 脚本，返回退出码与输出", "{\"path\":\"scripts/a.sh\"}"),
        Tool("run_js", "在当前页面执行 AI 空间 scripts/ 下的 js 脚本，return 的值就是结果", "{\"path\":\"scripts/probe.js\"}"),
        Tool("search", "联网搜索，返回带序号的标题、网址与摘要；args 可带 query、page、engine", "{\"query\":\"地铁逃生 攻略\"}"),
        Tool("search_open", "打开上次搜索结果里的第几条，随后用 read_page 读正文", "{\"index\":2}"),
        Tool("search_next", "看搜索结果的下一页", "{}"),
        Tool("search_prev", "看搜索结果的上一页", "{}"),
        Tool("env", "看本机可用执行环境：应用身份、Root、Shizuku、Dhizuku 接口权限、Linux 容器", "{}"),
        Tool("api", "走系统接口权限做事（应用启停等），不走 shell 语法；args 带 op 与 pkg", "{\"op\":\"app_disable\",\"pkg\":\"com.example\"}"),
        Tool("find_code", "在页面内联脚本里按正则搜索，一次返回命中位置与上下文，替代反复切片", "{\"pattern\":\"money\\\\s*:\",\"limit\":6}"),
        Tool("done", "任务结束，把最终答复给用户", "{\"answer\":\"已经打开下载页\"}"),
    )

    val localTools: Set<String> = setOf(
        "help", "fs_list", "fs_read", "fs_write", "fs_append", "fs_replace",
        "fs_delete", "fs_mkdir", "fs_move", "fs_grep", "sh", "run_sh", "search", "search_next", "search_prev", "env", "api",
    )

    val writable: Set<String> = setOf(
        "click", "fill", "press_enter", "scroll", "highlight", "eval", "select_option", "storage",
        "set_text", "remove_element", "set_number", "page_data", "edit_mode",
    )

    val needScript: Set<String> = setOf("eval", "storage", "sh")

    val needNav: Set<String> = setOf("open_url", "back", "forward", "reload", "new_tab", "desktop_mode")

    val needSettings: Set<String> = setOf("zoom", "set_setting")

    val needClipboard: Set<String> = setOf("copy_text", "download_page")

    private const val SCAN = """
function nbDepth(n){var d=0;while(n&&n.parentElement){d++;n=n.parentElement;}return d;}
function nbVis(n){try{var cs=getComputedStyle(n);if(cs.visibility==='hidden'||cs.display==='none')return false;var r=n.getBoundingClientRect();if(r.width>1&&r.height>1)return true;return n.getClientRects().length>0;}catch(e){return false;}}
function nbInt(n){try{var tag=String(n.tagName||'');if(/^(A|BUTTON|INPUT|SELECT|TEXTAREA|SUMMARY|LABEL|OPTION)$/.test(tag))return true;var role=n.getAttribute('role');if(role&&/button|link|tab|menuitem|option|radio|checkbox|switch/.test(role))return true;if(n.hasAttribute('onclick'))return true;if(n.getAttribute('tabindex')==='0')return true;return getComputedStyle(n).cursor==='pointer';}catch(e){return false;}}
function nbText(n){try{var t=(n.innerText||n.value||n.getAttribute('aria-label')||n.getAttribute('title')||'');return String(t).replace(/\s+/g,' ').trim();}catch(e){return '';}}
function nbPool(){var out=[];function walk(root,d){if(!root||d>5||out.length>3000)return;var list;try{list=root.querySelectorAll('a,button,input,select,textarea,summary,label,[role],[onclick],[tabindex],li,div,span,p,td,th,h1,h2,h3,h4');}catch(e){return;}for(var i=0;i<list.length;i++)out.push(list[i]);var all;try{all=root.querySelectorAll('*');}catch(e){all=[];}for(var j=0;j<all.length;j++){if(all[j].shadowRoot)walk(all[j].shadowRoot,d+1);}var fr;try{fr=root.querySelectorAll('iframe');}catch(e){fr=[];}for(var k=0;k<fr.length;k++){try{var doc=fr[k].contentDocument;if(doc)walk(doc,d+1);}catch(e){}}}
walk(document,0);return out;}
function nbBest(t,sel){if(sel){try{var one=document.querySelector(sel);if(one)return one;}catch(e){}}if(!t)return null;var pool=nbPool();var best=null;var bs=-1;for(var i=0;i<pool.length;i++){var e=pool[i];var tx=nbText(e);if(!tx||tx.indexOf(t)<0)continue;if(!nbVis(e))continue;var hid=nbInt(e)?2:(tx===t?1:0);var ex=tx===t?2:1;var sc=hid*1000000+ex*100000+(1000-Math.min(tx.length,999))+Math.min(nbDepth(e),99)*10;if(sc>=bs){best=e;bs=sc;}}
return best;}
function nbSig(){var b=document.body;var t=b?(b.innerText||''):'';return location.href+'#'+t.length+'#'+t.slice(0,160)+'#'+t.slice(-160);}
function nbMark(n,k){try{n.setAttribute('data-nb-ai',k);return '[data-nb-ai="'+k+'"]';}catch(e){return '';}}
function nbCut(s,n){s=String(s||'');return s.length>n?s.slice(0,n)+'…':s;}
"""

    private val readJs: String get() = "(function(){" + SCAN + READ_BODY + "})()"

    private fun scrollJs(dir: String): String = "(function(dir){" + SCROLL_BODY + "})(" + JSONObject.quote(dir) + ")"

    private const val ENTER_BODY = """
  var el=null;
  if(sel){ el=document.querySelector(sel); }
  if(!el&&t){ el=nbBest(t,''); }
  if(!el){ return JSON.stringify({ok:false,error:'找不到要按回车的元素'}); }
  try{ el.focus(); }catch(e){}
  ['keydown','keypress','keyup'].forEach(function(tp){el.dispatchEvent(new KeyboardEvent(tp,{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true}));});
  var f=el.form;
  if(f&&f.requestSubmit){ try{ f.requestSubmit(); }catch(e){} }
  return JSON.stringify({ok:true,tag:String(el.tagName||'').toLowerCase()});
"""

    private const val CLICK_BODY = """
  try{
    var el=null;
    if(ix>=0){ try{ el=document.querySelector('[data-nb-ai="q'+ix+'"]'); }catch(e){} }
    if(!el&&sel){ try{ el=document.querySelector(sel); }catch(e){} }
    if(!el){ el=nbBest(t,''); }
    if(!el){ return JSON.stringify({ok:false,error:'没有找到可点的元素，先用 query 看候选再按 sel 点'}); }
    if(!nbInt(el)){ var up=null; try{ up=el.closest('button,a,[role=button],[onclick],label,li'); }catch(e){ up=null; } if(up) el=up; }
    try{ el.scrollIntoView({block:'center',inline:'center'}); }catch(e){}
    var sig=nbSig();
    var mark='';
    try{ mark=nbMark(el,'hit'); }catch(e){}
    var fired=false;
    try{ if(el.click){ el.click(); fired=true; } }catch(e){ fired=false; }
    if(!fired){
      try{
        el.dispatchEvent(new MouseEvent('mousedown',{bubbles:true,cancelable:true,view:window}));
        el.dispatchEvent(new MouseEvent('mouseup',{bubbles:true,cancelable:true,view:window}));
        el.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true,view:window}));
      }catch(e){}
    }
    return JSON.stringify({ok:true,clicked:nbCut(nbText(el),40),tag:String(el.tagName||'').toLowerCase(),sel:mark,sig:sig});
  }catch(err){ return JSON.stringify({ok:false,error:String(err)}); }
"""

    private const val SIG_BODY = """
  try{ var b=document.body; var t=b?(b.innerText||''):''; return JSON.stringify({sig:location.href+'#'+t.length+'#'+t.slice(0,160)+'#'+t.slice(-160),len:t.length}); }catch(e){ return JSON.stringify({sig:'',len:0}); }
"""

    private const val QUERY_BODY = """
  var out={ok:true,count:0,items:[],shown:0,inter:0};
  try{
    var els=document.querySelectorAll(sel);
    out.count=els.length;
    var n=0;
    for(var i=0;i<els.length&&n<8;i++){
      var e=els[i];
      if(!nbVis(e))continue;
      var t=nbText(e);
      if(!t||t.length>140)continue;
      var inner=0;
      try{ inner=e.querySelectorAll('a,button,[role=button]').length; }catch(err){ inner=0; }
      var inter=nbInt(e);
      if(inner>3&&!inter)continue;
      var s=nbMark(e,'q'+n);
      var area='';
      try{ var r=e.getBoundingClientRect(); area=Math.round(r.width)+'x'+Math.round(r.height); }catch(err){}
      out.items.push({tag:String(e.tagName||'').toLowerCase(),text:nbCut(t,40),sel:s,inter:inter,area:area});
      if(inter)out.inter++;
      n++;
    }
    out.shown=n;
  }catch(err){ out.ok=false; out.error=String(err); }
  return JSON.stringify(out);
"""

    private const val READ_BODY = """
  var a=document.querySelector('article,main,[role=main]')||document.body;
  var t=a?(a.innerText||''):'';
  t=t.replace(/\s+\n/g,'\n').trim().slice(0,6000);
  var cs=[];
  try{
    var pool=nbPool();
    for(var i=0;i<pool.length&&cs.length<24;i++){
      var e=pool[i];
      if(!nbInt(e))continue;
      if(!nbVis(e))continue;
      var tx=nbText(e);
      if(!tx||tx.length>30)continue;
      var s=nbMark(e,'c'+cs.length);
      cs.push({text:tx,sel:s,tag:String(e.tagName||'').toLowerCase()});
    }
  }catch(e){}
  return JSON.stringify({ok:true,title:document.title,url:location.href,text:t,clickables:cs});
"""

    private const val SCROLL_BODY = """
  try{
    var se=document.scrollingElement||document.documentElement;
    var best=se;
    var gain=Math.max(0,(se.scrollHeight||0)-(se.clientHeight||0));
    var all=document.querySelectorAll('div,main,section,article,ul,ol,body');
    for(var i=0;i<all.length;i++){
      var e=all[i];
      var cs=null;
      try{ cs=getComputedStyle(e); }catch(err){ continue; }
      if(!/(auto|scroll|overlay)/.test(cs.overflowY))continue;
      var g=(e.scrollHeight||0)-(e.clientHeight||0);
      if(g>gain+20){ gain=g; best=e; }
    }
    var box=best||window;
    var useWin=(box===window);
    var h=useWin?(window.innerHeight||600):(box.clientHeight||600);
    var before=useWin?(window.scrollY||0):(box.scrollTop||0);
    var max=(useWin)?((document.body&&document.body.scrollHeight)||0):(box.scrollHeight||0);
    if(dir==='top'){ if(useWin)window.scrollTo(0,0); else box.scrollTop=0; }
    else if(dir==='bottom'){ if(useWin)window.scrollTo(0,max); else box.scrollTop=max; }
    else if(dir==='up'){ if(useWin)window.scrollBy(0,-h*0.8); else box.scrollTop=before-h*0.8; }
    else { if(useWin)window.scrollBy(0,h*0.8); else box.scrollTop=before+h*0.8; }
    var after=useWin?(window.scrollY||0):(box.scrollTop||0);
    var tag=useWin?'window':(String(box.tagName||'').toLowerCase()+(box.id?('#'+box.id):'')+(box.className?('.'+String(box.className).split(' ')[0]):''));
    return JSON.stringify({ok:true,where:tag,y:Math.round(after),moved:Math.round(after)!==Math.round(before),max:Math.round(max)});
  }catch(err){ return JSON.stringify({ok:false,error:String(err)}); }
"""

    private const val HIGHLIGHT_BODY = """
  try{
    var old=document.querySelectorAll('[data-nb-ai-hl]');
    for(var i=0;i<old.length;i++){ old[i].removeAttribute('data-nb-ai-hl'); old[i].style.outline=''; }
    var el=nbBest(t,sel);
    if(!el){ return JSON.stringify({ok:false,error:'没有找到要高亮的元素'}); }
    el.setAttribute('data-nb-ai-hl','1');
    el.style.outline='2px solid #ff3b30';
    try{ el.scrollIntoView({block:'center'}); }catch(e){}
    return JSON.stringify({ok:true,marked:true});
  }catch(err){ return JSON.stringify({ok:false,error:String(err)}); }
"""

    private const val FILL_BODY = """
  try{
    var el=null;
    if(sel){ try{ el=document.querySelector(sel); }catch(e){ el=null; } }
    if(!el){
      var cand=document.querySelectorAll('input,textarea,[contenteditable="true"],[role="textbox"]');
      for(var i=0;i<cand.length;i++){ if(nbVis(cand[i])){ el=cand[i]; break; } }
    }
    if(!el){ return JSON.stringify({ok:false,error:'没有找到输入框'}); }
    if(el.focus) el.focus();
    if(el.isContentEditable){
      el.textContent=t;
      el.dispatchEvent(new Event('input',{bubbles:true}));
    } else {
      var tag=String(el.tagName||'').toUpperCase();
      var proto=tag==='TEXTAREA'?window.HTMLTextAreaElement.prototype:window.HTMLInputElement.prototype;
      var setter=Object.getOwnPropertyDescriptor(proto,'value').set;
      if(setter){ setter.call(el,t); } else { el.value=t; }
      el.dispatchEvent(new Event('input',{bubbles:true}));
      el.dispatchEvent(new Event('change',{bubbles:true}));
    }
    return JSON.stringify({ok:true,filled:nbCut(t,60)});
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
    var tag=String(el.tagName||'').toLowerCase();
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
        builder.append("- click 也可以写成 {\"text\":\"按钮文字\"} 或 {\"index\":0}，index 取 query 结果里第几项\n")
        builder.append("- 点完如果返回 changed=false，说明页面没反应，元素不是真正的按钮：先 query 出候选再按它的 sel 点，不要用同一个写法反复点\n")
        return builder.toString()
    }

    fun run(view: WebView?, name: String, args: JSONObject, onResult: (String) -> Unit) {
        if (name in localTools) {
            runLocal(name, args, onResult)
            return
        }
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
        if (name == "click") {
            runClick(view, args, onResult)
            return
        }
        if (name == "run_js") {
            runJsFile(view, args, onResult)
            return
        }
        if (name == "search_open") {
            runSearchOpen(args, onResult)
            return
        }
        val script = when (name) {
            "read_page" -> readJs
            "query" -> "(function(sel){" + SCAN + QUERY_BODY + "})(" + JSONObject.quote(args.optString("selector", "body")) + ")"
            "fill" -> "(function(sel,t){" + SCAN + FILL_BODY + "})(" +
                JSONObject.quote(args.optString("selector")) + "," + JSONObject.quote(args.optString("text")) + ")"
            "press_enter" -> "(function(sel,t){" + SCAN + ENTER_BODY + "})(" +
                JSONObject.quote(args.optString("selector")) + "," + JSONObject.quote(args.optString("text")) + ")"
            "scroll" -> scrollJs(args.optString("dir", "down"))
            "highlight" -> "(function(t,sel){" + SCAN + HIGHLIGHT_BODY + "})(" +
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
            "find_code" -> "(function(p,lim,c2){var out=[];var re;try{re=new RegExp(p,'g');}catch(e){return JSON.stringify({ok:false,error:'正则不合法 '+String(e)});}var ss=document.querySelectorAll('script:not([src])');for(var i=0;i<ss.length;i++){var t=ss[i].textContent||'';if(!t)continue;re.lastIndex=0;var m;var hits=0;while((m=re.exec(t))!==null&&hits<lim){var a=Math.max(0,m.index-c2);var b=Math.min(t.length,m.index+m[0].length+c2);out.push({script:i,offset:m.index,code:t.slice(a,b)});hits++;if(out.length>=lim)break;}if(out.length>=lim)break;}return JSON.stringify({ok:true,count:out.length,items:out});})(" +
                JSONObject.quote(args.optString("pattern")) + "," + args.optInt("limit", 6).coerceIn(1, 20) + "," + args.optInt("context", 200).coerceIn(40, 800) + ")"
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

    private fun runClick(view: WebView, args: JSONObject, onResult: (String) -> Unit) {
        val script = "(function(t,sel,ix){" + SCAN + CLICK_BODY + "})(" +
            JSONObject.quote(args.optString("text")) + "," +
            JSONObject.quote(args.optString("selector")) + "," +
            args.optInt("index", -1) + ")"
        runCatching {
            view.evaluateJavascript(script) { raw ->
                val text = decode(raw)
                val obj = runCatching { JSONObject(text) }.getOrNull()
                if (obj == null || !obj.optBoolean("ok")) {
                    onResult(text)
                    return@evaluateJavascript
                }
                val sig = obj.optString("sig")
                view.postDelayed({
                    runCatching {
                        view.evaluateJavascript("(function(){" + SIG_BODY + "})()") { raw2 ->
                            val after = runCatching { JSONObject(decode(raw2)) }.getOrNull()
                            val now = after?.optString("sig").orEmpty()
                            val changed = now.isNotBlank() && now != sig
                            obj.put("changed", changed)
                            obj.put("len", after?.optInt("len", 0) ?: 0)
                            if (!changed) obj.put("hint", "点击后页面没有变化，这个元素不是真正的按钮：用 query 列出候选，再按返回的 sel 点，不要重复同样的写法")
                            onResult(obj.toString())
                        }
                    }.onFailure { onResult(obj.toString()) }
                }, 320L)
            }
        }.onFailure {
            onResult("{\"ok\":false,\"error\":\"" + (it.message ?: "执行失败").replace("\"", "'") + "\"}")
        }
    }

    private fun runSearchOpen(args: JSONObject, onResult: (String) -> Unit) {
        val index = args.optInt("index", 1)
        val url = AiSearch.openUrl(index)
        if (url.isBlank()) {
            onResult(failText("没有这条结果：先 search 搜一次，序号从 1 开始，点开后再 read_page"))
            return
        }
        io.nekohasekai.sagernet.nobody.NbUi.post {
            val target = host
            if (target == null) {
                onResult(JSONObject().put("ok", true).put("url", url).put("note", "浏览器窗口没就绪，用 open_url 打开这个网址").toString())
                return@post
            }
            onResult(JSONObject().put("ok", true).put("url", url).put("opened", target.openUrl(url)).toString())
        }
    }

    private fun environmentReport(): String {
        val context = localContext()
        val priv = io.nekohasekai.sagernet.nobody.core.NbPriv
        val status = priv.status(context)
        val linux = io.nekohasekai.sagernet.nobody.core.NbLinux
        val builder = StringBuilder()
        builder.append("应用身份：可用，可读写本应用目录与共享存储，跑普通命令")
        builder.append("\nRoot：").append(if (status.root) "可用，shell 最高权限" else "不可用")
        builder.append("\nShizuku：").append(
            when {
                !status.shizukuInstalled -> "未安装"
                !status.shizukuAlive -> "已安装但服务没启动"
                !status.shizukuGranted -> "已安装，未授权"
                else -> "可用，shell 权限接近 root"
            }
        )
        builder.append("\nDhizuku：").append(
            when {
                !status.dhizukuInstalled -> "未安装"
                !status.dhizukuReady -> "已安装但服务没就绪"
                !status.dhizukuGranted -> "已安装，未授权"
                else -> "可用，只给系统接口权限（应用启停等），不拿来自跑一般命令"
            }
        )
        builder.append("\nLinux 容器：").append(
            when {
                !linux.abiSupported() -> "当前 CPU 不支持"
                !linux.installed(context) -> "未安装，去「Linux 环境」装好后可用"
                else -> "已安装（" + linux.version(context) + "），用 sh 的 channel=linux"
            }
        )
        builder.append("\n\nsh 的 channel 可选：app、root、shizuku、linux、auto（默认按 Root → Shizuku → 应用身份挑，Linux 要显式指定）")
        builder.append("\napi 工具走接口权限，op 支持 app_state、app_enable、app_disable")
        return builder.toString()
    }

    private fun runApi(args: JSONObject): String {
        val context = localContext()
        val op = args.optString("op").trim().lowercase()
        val pkg = args.optString("pkg").trim()
        val ops = io.nekohasekai.sagernet.nobody.core.NbAppOps
        if (op.isBlank()) return failText("op 不能为空，可用 app_state、app_enable、app_disable")
        if (pkg.isBlank()) return failText("pkg 不能为空")
        if (!ops.installed(context, pkg)) return failText("设备上找不到这个包：" + pkg)
        return when (op) {
            "app_state" -> JSONObject()
                .put("ok", true)
                .put("pkg", pkg)
                .put("enabled", ops.isEnabled(context, pkg))
                .toString()
            "app_enable", "app_disable" -> {
                val outcome = ops.setEnabled(context, pkg, op == "app_enable")
                JSONObject()
                    .put("ok", outcome.ok)
                    .put("pkg", pkg)
                    .put("channel", io.nekohasekai.sagernet.nobody.core.NbPriv.label(outcome.channel))
                    .put("detail", outcome.detail)
                    .toString()
            }
            else -> failText("op 只支持 app_state、app_enable、app_disable")
        }
    }

    private fun runJsFile(view: WebView, args: JSONObject, onResult: (String) -> Unit) {
        io.nekohasekai.sagernet.nobody.core.NbTask.io {
            val context = localContext()
            val path = args.optString("path").trim()
            val code = if (path.isBlank()) args.optString("code") else
                io.nekohasekai.sagernet.nobody.core.NbAiFs.read(context, path, 1, 0)
            if (code.isBlank() || code.startsWith("文件不存在") || code.startsWith("路径不合法")) {
                io.nekohasekai.sagernet.nobody.NbUi.post { onResult(failText("脚本内容为空或文件不存在，先用 fs_write 写到 scripts/ 下")) }
                return@io
            }
            io.nekohasekai.sagernet.nobody.NbUi.post {
                val script = "(function(){try{var v=(function(){\n" + code + "\n})();var s=(typeof v==='string')?v:JSON.stringify(v);" +
                    "return JSON.stringify({ok:true,value:String(s===undefined?'':s).slice(0,4000)});}catch(e){return JSON.stringify({ok:false,error:String(e)});}})()"
                runCatching { view.evaluateJavascript(script) { raw -> onResult(decode(raw)) } }
                    .onFailure { onResult(failText(it.message ?: "执行失败")) }
            }
        }
    }

    private fun runLocal(name: String, args: JSONObject, onResult: (String) -> Unit) {
        io.nekohasekai.sagernet.nobody.core.NbTask.io {
            val out = runCatching { localText(name, args) }.getOrElse {
                failText(it.message ?: "执行失败")
            }
            io.nekohasekai.sagernet.nobody.NbUi.post { onResult(out) }
        }
    }

    private fun localContext(): android.content.Context = io.nekohasekai.sagernet.SagerNet.application

    private fun okText(tool: String, body: String): String = JSONObject()
        .put("ok", true)
        .put("tool", tool)
        .put("result", body)
        .toString()

    private fun failText(text: String): String = JSONObject()
        .put("ok", false)
        .put("error", text)
        .toString()

    private fun localText(name: String, args: JSONObject): String {
        val context = localContext()
        val fs = io.nekohasekai.sagernet.nobody.core.NbAiFs
        return when (name) {
            "help" -> {
                val topic = args.optString("topic").trim()
                if (topic.isBlank()) {
                    okText("help", fs.helpIndex(context) + "\n\n命令格式：{\"tool\":\"工具名\",\"args\":{...}}，全部工具见上一条提示里的清单。")
                } else {
                    val path = if (topic.contains("/")) topic else "help/" + topic
                    val clean = if (path.endsWith(".md")) path else path + ".md"
                    okText("help", fs.read(context, clean, 1, 0))
                }
            }
            "fs_list" -> okText("fs_list", fs.list(context, args.optString("path")))
            "fs_read" -> okText(
                "fs_read",
                fs.read(context, args.optString("path"), args.optInt("from", 1), args.optInt("to", 0)),
            )
            "fs_write" -> okText("fs_write", fs.write(context, args.optString("path"), args.optString("text"), false))
            "fs_append" -> okText("fs_append", fs.write(context, args.optString("path"), args.optString("text"), true))
            "fs_replace" -> okText(
                "fs_replace",
                fs.replace(context, args.optString("path"), args.optString("find"), args.optString("repl")),
            )
            "fs_delete" -> {
                if (!args.optBoolean("confirm", true)) failText("删除要在 args 里带 confirm=true")
                else okText("fs_delete", fs.delete(context, args.optString("path")))
            }
            "fs_mkdir" -> okText("fs_mkdir", fs.mkdir(context, args.optString("path")))
            "fs_move" -> okText("fs_move", fs.move(context, args.optString("from"), args.optString("to")))
            "fs_grep" -> okText(
                "fs_grep",
                fs.grep(context, args.optString("path"), args.optString("pattern"), args.optInt("limit", 60)),
            )
            "sh" -> runShell(args)
            "run_sh" -> runScriptFile(args)
            "search" -> AiSearch.render(AiSearch.search(args.optString("query"), args.optInt("page", 1), args.optString("engine")))
            "search_next" -> AiSearch.render(AiSearch.next(1))
            "search_prev" -> AiSearch.render(AiSearch.next(-1))
            "env" -> environmentReport()
            "api" -> runApi(args)
            else -> failText("未知工具")
        }
    }

    private fun runScriptFile(args: JSONObject): String {
        val context = localContext()
        val path = args.optString("path").trim()
        if (path.isBlank()) return failText("path 不能为空，脚本放在 scripts/ 下")
        val file = io.nekohasekai.sagernet.nobody.core.NbAiFs.resolve(context, path) ?: return failText("路径不合法")
        if (!file.exists() || file.isDirectory) return failText("脚本不存在：" + path)
        val command = "sh " + file.absolutePath
        val timeout = args.optInt("timeout", 25).coerceIn(3, 60)
        val result = io.nekohasekai.sagernet.nobody.core.NbPriv.execAny(context, command, timeout, "/")
        return JSONObject()
            .put("ok", result.ok)
            .put("code", result.code)
            .put("script", path)
            .put("channel", io.nekohasekai.sagernet.nobody.core.NbPriv.label(result.channel))
            .put("output", result.output.take(6000))
            .toString()
    }

    private fun runShell(args: JSONObject): String {
        val command = args.optString("cmd").trim()
        if (command.isBlank()) return failText("cmd 不能为空")
        val context = localContext()
        val priv = io.nekohasekai.sagernet.nobody.core.NbPriv
        val timeout = args.optInt("timeout", 20).coerceIn(3, 60)
        val cwd = args.optString("cwd", "/").ifBlank { "/" }
        val channelName = args.optString("channel", "auto").lowercase().trim()
        if (channelName == "linux" || channelName == "proot" || channelName == "container") {
            val linux = io.nekohasekai.sagernet.nobody.core.NbLinux
            if (!linux.installed(context)) return failText("Linux 容器还没安装，去「Linux 环境」装好再跑；本机命令先用 channel=app 或 auto")
            val result = linux.execIn(context, command, timeout.coerceAtMost(60))
            return JSONObject()
                .put("ok", result.ok)
                .put("code", result.code)
                .put("channel", "Linux 容器")
                .put("output", result.output.take(6000))
                .toString()
        }
        if (channelName == "dhizuku") {
            return failText("Dhizuku 只提供系统接口权限，不能当 shell 用；本机命令用 app、root、shizuku 或 linux，接口类操作改用 api 工具")
        }
        val result = if (channelName.isBlank() || channelName == "auto") {
            priv.execAny(context, command, timeout, cwd)
        } else {
            val channel = when (channelName) {
                "app" -> priv.APP
                "root" -> priv.ROOT
                "shizuku" -> priv.SHIZUKU
                else -> priv.best(context)
            }
            priv.exec(context, command, channel, timeout, cwd)
        }
        return JSONObject()
            .put("ok", result.ok)
            .put("code", result.code)
            .put("channel", priv.label(result.channel))
            .put("output", result.output.take(6000))
            .toString()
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
                val path = args.optString("path")
                val value = numeric(args.opt("value"))
                val lockArgs = JSONObject()
                lockArgs.put("path", path)
                lockArgs.put("value", value)
                io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(view, "lock", lockArgs) { second ->
                    val merged = JSONObject()
                    merged.put("ok", second?.optBoolean("ok") == true)
                    merged.put("locked", path)
                    merged.put("set", first?.optBoolean("ok") == true)
                    view.postDelayed({
                        io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(view, "locks", JSONObject()) { third ->
                            val firstPass = readLockRow(third, path)
                            if (firstPass?.optBoolean("ok", false) == true) {
                                BrowserAiLocks.remember(view.url.orEmpty(), path, value)
                                onResult(lockedOut(merged, firstPass, true, ""))
                                return@call
                            }
                            if (args.optBoolean("deep", true)) {
                                val deepArgs = JSONObject()
                                deepArgs.put("path", path)
                                deepArgs.put("value", value)
                                io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(view, "deep", deepArgs) { deepRes ->
                                    val keys = deepRes?.optJSONArray("keys")
                                    val deepCount = keys?.length() ?: 0
                                    io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(view, "set", editArgs) {
                                        io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(view, "lock", lockArgs) {
                                            view.postDelayed({
                                                io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(view, "locks", JSONObject()) { fourth ->
                                                    val secondPass = readLockRow(fourth, path)
                                                    val okSecond = secondPass?.optBoolean("ok", false) == true
                                                    if (okSecond) BrowserAiLocks.remember(view.url.orEmpty(), path, value)
                                                    val note = when {
                                                        okSecond && deepCount > 0 -> "已强锁，并改写本地存档 " + deepCount + " 处"
                                                        okSecond -> "已强锁，回读一致"
                                                        else -> "锁不住：页面每帧重写这个值，换 page_data 里真正的数值变量再试"
                                                    }
                                                    onResult(lockedOut(merged, secondPass, okSecond, note, deepCount))
                                                }
                                            }, 500L)
                                        }
                                    }
                                }
                            } else {
                                onResult(lockedOut(merged, firstPass, false, "锁定后回读不一致，值仍被页面改写"))
                            }
                        }
                    }, 900L)
                }
            }
        }
    }

    private fun readLockRow(payload: JSONObject?, path: String): JSONObject? {
        val list = payload?.optJSONArray("list") ?: return null
        for (i in 0 until list.length()) {
            val row = list.optJSONObject(i) ?: continue
            if (row.optString("path") == path) return row
        }
        return null
    }

    private fun lockedOut(
        merged: JSONObject,
        row: JSONObject?,
        verified: Boolean,
        note: String,
        deepCount: Int = 0,
    ): String {
        merged.put("now", row?.opt("now") ?: "")
        merged.put("watch", row?.optBoolean("hook", false) ?: false)
        merged.put("hits", row?.optInt("hits", 0) ?: 0)
        merged.put("verified", verified)
        merged.put("strong", verified)
        merged.put("deepKeys", deepCount)
        merged.put("note", note)
        return merged.toString()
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
}
