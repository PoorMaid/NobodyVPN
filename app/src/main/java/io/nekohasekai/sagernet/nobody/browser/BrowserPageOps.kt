package io.nekohasekai.sagernet.nobody.browser

import android.webkit.WebView
import org.json.JSONObject

object BrowserPageOps {

    private val KEYWORDS = listOf(
        "展开全文", "展开阅读全文", "阅读全文", "显示全文", "查看全文",
        "展开全部", "查看更多", "继续阅读", "点击展开",
    )

    fun expandScript(): String {
        val words = KEYWORDS.joinToString("|")
        return "(function(){" +
            "var re=new RegExp('(" + words + ")');" +
            "var nodes=document.querySelectorAll('a,button,div,span,p,i,em,strong');" +
            "var hits=0;" +
            "for(var i=0;i<nodes.length&&hits<10;i++){" +
            "var e=nodes[i];var t=(e.innerText||e.textContent||'').trim();" +
            "if(!t||t.length>14||!re.test(t))continue;" +
            "var r=e.getBoundingClientRect();" +
            "if(r.width<=0||r.height<=0)continue;" +
            "try{e.click();hits++;}catch(err){}" +
            "}" +
            "return hits;})()"
    }

    fun expand(view: WebView) {
        runCatching { view.evaluateJavascript(expandScript(), null) }
    }

    fun markAdScript(): String =
        "(function(){" +
            "if(window.__nbMark)return 'on';" +
            "window.__nbMark=true;" +
            "var last=null;" +
            "function paint(e){" +
            "if(last&&last!==e){last.style.outline=last.__nbOutline||'';}" +
            "if(!e)return;last=e;window.__nbLastMark=e;e.__nbOutline=e.style.outline;e.style.outline='2px solid #E53935';}" +
            "document.addEventListener('touchstart',function(ev){paint(ev.target);},true);" +
            "document.addEventListener('mousedown',function(ev){paint(ev.target);},true);" +
            "return 'ok';})()"

    fun collectMarkedScript(): String =
        "(function(){var e=window.__nbLastMark;return e?'1':'';})()"

    fun cssForElement(selector: String): String {
        val clean = selector.replace("'", "").trim()
        if (clean.isEmpty()) return ""
        return clean + "{display:none!important;}"
    }

    fun selectorHintScript(): String =
        "(function(){" +
            "var e=window.__nbLastMark;if(!e)return '';" +
            "function path(n){var parts=[];while(n&&n.nodeType===1&&parts.length<5){" +
            "var s=n.tagName.toLowerCase();if(n.id){parts.unshift('#'+n.id);break;}" +
            "var c=(n.className||'').toString().trim().split(/\\s+/).filter(Boolean).slice(0,2);" +
            "if(c.length)s+='.'+c.join('.');parts.unshift(s);n=n.parentElement;}return parts.join(' > ');}" +
            "return path(e);})()"

    fun popupBlockScript(): String =
        "(function(){" +
            "if(window.__nbPopup)return 'on';window.__nbPopup=1;" +
            "var last=0;" +
            "function mark(){last=Date.now();}" +
            "document.addEventListener('touchstart',mark,true);" +
            "document.addEventListener('mousedown',mark,true);" +
            "document.addEventListener('keydown',mark,true);" +
            "var raw=window.open;" +
            "window.open=function(u,n,f){" +
            "if(Date.now()-last>1200){try{window.__nbPopKilled=(window.__nbPopKilled||0)+1;}catch(e){}return null;}" +
            "return raw.apply(window,arguments);};" +
            "try{Object.defineProperty(window,'open',{value:window.open,writable:false,configurable:false});}catch(e){}" +
            "return 'ok';})()"

    fun overlayCleanScript(): String =
        "(function(){" +
            "if(window.__nbOverlay)return 0;window.__nbOverlay=1;" +
            "var w=window.innerWidth,h=window.innerHeight,hit=0;" +
            "var all=document.body?document.body.querySelectorAll('div,ins,iframe,section,aside'):[];" +
            "for(var i=0;i<all.length;i++){" +
            "var e=all[i];if(!e||e.__nbKeep)continue;" +
            "var st=getComputedStyle(e);if(st.position!=='fixed')continue;" +
            "var r=e.getBoundingClientRect();" +
            "if(r.width<w*0.75||r.height<h*0.45)continue;" +
            "if(parseInt(st.zIndex||'0',10)<100)continue;" +
            "var tag=(e.id+' '+e.className).toLowerCase();" +
            "var ad=/ad|ads|adv|gg|guang|pop|mask|overlay|modal|sponsor|推广|广告/.test(tag);" +
            "if(!ad)continue;" +
            "e.style.setProperty('display','none','important');hit++;}" +
            "return hit;})()"

    fun mediaScanScript(): String =
        "(function(){" +
            "var out=[],seen={};" +
            "function add(u,t){if(!u)return;u=String(u).trim();" +
            "if(!/^https?:/i.test(u))return;if(seen[u])return;seen[u]=1;out.push({u:u,t:t});}" +
            "var vs=document.querySelectorAll('video,audio');" +
            "for(var i=0;i<vs.length;i++){" +
            "var v=vs[i];add(v.currentSrc,v.tagName.toLowerCase());" +
            "var ss=v.querySelectorAll('source');" +
            "for(var j=0;j<ss.length;j++)add(ss[j].src,v.tagName.toLowerCase());}" +
            "var es=document.querySelectorAll('embed,iframe');" +
            "for(var k=0;k<es.length;k++){" +
            "var s=es[k].src||'';if(/\\.(mp4|m3u8|webm|mp3|m4a|flv|mkv)/i.test(s))add(s,'media');}" +
            "var ls=document.querySelectorAll('a[href]');" +
            "for(var m=0;m<ls.length&&out.length<120;m++){" +
            "var h=ls[m].href||'';if(/\\.(mp4|m3u8|webm|mp3|m4a|flv|mkv)(\\?|$)/i.test(h))add(h,'link');}" +
            "return JSON.stringify(out.slice(0,120));})()"

    fun quote(text: String): String = JSONObject.quote(text)
}