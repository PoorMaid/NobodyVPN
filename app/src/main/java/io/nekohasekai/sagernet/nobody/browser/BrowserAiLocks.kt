package io.nekohasekai.sagernet.nobody.browser

import android.webkit.WebView
import io.nekohasekai.sagernet.nobody.core.NbWebEdit
import io.nekohasekai.sagernet.nobody.data.BrowserStore
import org.json.JSONArray
import org.json.JSONObject

object BrowserAiLocks {

    private fun raw(): JSONArray {
        val text = BrowserStore.aiLocks.ifBlank { "[]" }
        return runCatching { JSONArray(text) }.getOrDefault(JSONArray())
    }

    private fun save(list: JSONArray) {
        BrowserStore.aiLocks = list.toString()
    }

    fun all(): List<JSONObject> {
        val arr = raw()
        val out = ArrayList<JSONObject>()
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { out.add(it) }
        }
        return out
    }

    fun hostOf(url: String): String = runCatching { BrowserUrl.hostOf(url) }.getOrDefault("")

    fun remember(url: String, path: String, value: Any) {
        if (path.isBlank()) return
        val host = hostOf(url)
        if (host.isBlank()) return
        val arr = raw()
        val next = JSONArray()
        var hit = false
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            if (row.optString("host") == host && row.optString("path") == path) {
                row.put("value", value)
                hit = true
            }
            next.put(row)
        }
        if (!hit) {
            next.put(JSONObject().put("host", host).put("path", path).put("value", value))
        }
        save(next)
    }

    fun forget(host: String, path: String) {
        val arr = raw()
        val next = JSONArray()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            if (row.optString("host") == host && row.optString("path") == path) continue
            next.put(row)
        }
        save(next)
    }

    fun forgetHost(host: String) {
        val arr = raw()
        val next = JSONArray()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            if (row.optString("host") == host) continue
            next.put(row)
        }
        save(next)
    }

    fun clear() {
        save(JSONArray())
    }

    fun forUrl(url: String): List<JSONObject> {
        val host = hostOf(url)
        if (host.isBlank()) return emptyList()
        return all().filter { it.optString("host") == host }
    }

    fun replay(view: WebView, url: String) {
        val list = forUrl(url)
        if (list.isEmpty()) return
        val context = view.context
        NbWebEdit.inject(view, context) {
            for (row in list) {
                val path = row.optString("path")
                if (path.isBlank()) continue
                val value = row.opt("value") ?: continue
                val setArgs = JSONObject()
                setArgs.put("path", path)
                setArgs.put("value", value)
                NbWebEdit.call(view, "set", setArgs) {
                    val lockArgs = JSONObject()
                    lockArgs.put("path", path)
                    lockArgs.put("value", value)
                    NbWebEdit.call(view, "lock", lockArgs) { }
                }
            }
        }
    }

    fun summary(url: String): String {
        val list = forUrl(url)
        if (list.isEmpty()) return "当前站点没有强锁记录"
        val builder = StringBuilder()
        for (row in list) {
            builder.append("· ").append(row.optString("path")).append(" = ").append(row.opt("value")).append("\n")
        }
        return builder.toString().trim()
    }
}
