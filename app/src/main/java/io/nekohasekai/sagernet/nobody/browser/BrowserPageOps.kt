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

    fun quote(text: String): String = JSONObject.quote(text)
}