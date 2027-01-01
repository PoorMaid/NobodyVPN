package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.webkit.WebView
import org.json.JSONObject

object NbWebEdit {

    private const val ASSET = "nb_webedit.js"

    private var cache: String? = null

    fun source(context: Context): String {
        val hit = cache
        if (hit != null) return hit
        val text = runCatching {
            context.assets.open(ASSET).use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrDefault("")
        cache = text
        return text
    }

    fun inject(web: WebView, context: Context, done: ((Boolean) -> Unit)? = null) {
        val code = source(context)
        if (code.isBlank()) {
            done?.invoke(false)
            return
        }
        web.evaluateJavascript(code) { done?.invoke(true) }
    }

    fun call(web: WebView, op: String, args: JSONObject, onResult: (JSONObject?) -> Unit) {
        val payload = JSONObject.quote(args.toString())
        val name = JSONObject.quote(op)
        val script = "(function(){try{var api=window.NBEdit;if(!api){return JSON.stringify({ok:false,err:\"编辑引擎还没注入，请先开启编辑模式\"});}" +
            "var r=api.call(" + name + "," + payload + ");return typeof r==='string'?r:JSON.stringify(r);}catch(e){return JSON.stringify({ok:false,err:String(e&&e.message||e)});}})()"
        web.evaluateJavascript(script) { raw -> onResult(decode(raw)) }
    }

    fun call(web: WebView, op: String, onResult: (JSONObject?) -> Unit) {
        call(web, op, JSONObject(), onResult)
    }

    private fun decode(raw: String?): JSONObject? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val first = runCatching { org.json.JSONTokener(raw).nextValue() }.getOrNull()
        val text = when (first) {
            is String -> first
            is JSONObject -> return first
            else -> raw
        }
        return runCatching { JSONObject(text) }.getOrNull()
    }
}
