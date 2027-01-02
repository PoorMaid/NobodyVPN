package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask


internal fun BrowserActivity.serveFromPreview(request: WebResourceRequest): WebResourceResponse? {
    if (!BrowserCache.enabled()) return null
    if (!request.isForMainFrame) return null
    if (incognito || BrowserStore.privacy) return null
    if (request.method != "GET") return null
    val url = request.url?.toString().orEmpty()
    if (!url.startsWith("http://") && !url.startsWith("https://")) return null
    if (url.startsWith("http://") && BrowserStore.httpsOnly) return null
    val headers = request.requestHeaders ?: return null
    val hasCookie = !headers["Cookie"].isNullOrBlank()
    if (!headers["Range"].isNullOrBlank()) return null
    if (!headers["X-Requested-With"].isNullOrBlank()) return null
    val accept = headers["Accept"].orEmpty()
    if (accept.contains("application/json") || accept.contains("text/event-stream")) return null
    val entry = BrowserCache.lookup(this, url) ?: return null
    if (entry.file.length() <= 0L) return null
    val age = System.currentTimeMillis() - entry.at
    if (age > 30L * 24 * 3600 * 1000L) return null
    if (hasCookie && age > 24L * 3600 * 1000L) return null
    val stream = runCatching { entry.file.inputStream() }.getOrNull() ?: return null
    BrowserCache.recordHit(this, entry.file.length())
    pendingPreviewUrl = url
    revalidatePreview(url, accept, entry, true)
    val response = WebResourceResponse(entry.mime, entry.encoding, stream)
    runCatching { response.setResponseHeaders(mapOf("X-Nb-Preview" to "1")) }
    return response
}

internal fun BrowserActivity.revalidatePreview(
    url: String,
    accept: String,
    entry: BrowserCache.Entry,
    mainFrame: Boolean,
) {
    val ua = currentUserAgent()
    NbTask.io {
        var fetched: Pair<Triple<String, String, ByteArray>, String>? = null
        try {
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("User-Agent", ua)
            if (accept.isNotBlank()) conn.setRequestProperty("Accept", accept)
            if (entry.etag.isNotBlank()) conn.setRequestProperty("If-None-Match", entry.etag)
            val code = conn.responseCode
            if (code in 200..299) {
                val contentType = conn.contentType.orEmpty()
                val mime = contentType.substringBefore(';').trim().ifBlank { entry.mime }
                val encoding = contentType.substringAfter("charset=", "").substringBefore(';').trim()
                    .ifBlank { entry.encoding }
                val etag = conn.getHeaderField("ETag").orEmpty()
                val bytes = conn.inputStream.use { it.readBytes() }
                fetched = Pair(Triple(mime, encoding, bytes), etag)
            }
            conn.disconnect()
        } catch (_: Throwable) {
        }
        val result = fetched ?: return@io
        val info = result.first
        val etag = result.second
        val changed = BrowserCache.changed(this, BrowserCache.normalize(url), info.third)
        BrowserCache.store(this, BrowserCache.normalize(url), info.first, info.second, info.third, etag)
        if (!changed || !mainFrame) return@io
        NbUi.post {
            if (isFinishing || isDestroyed) return@post
            if (BrowserStore.previewAutoRefresh) {
                val now = System.currentTimeMillis()
                if (now - lastPreviewReload > 6000L) {
                    lastPreviewReload = now
                    runCatching { binding.web.reload() }
                }
            } else {
                showPreviewBar("已获取最新内容", true)
            }
        }
    }
}

internal fun BrowserActivity.captureReadLaterSnapshot(url: String) {
    if (!url.startsWith("http")) return
    binding.web.evaluateJavascript(
        "(function(){var a=document.querySelector('article,main,[role=main]')||document.body;" +
            "return a?(a.innerText||'').slice(0,200000):'';})()"
    ) { raw ->
        val text = runCatching {
            org.json.JSONArray("[" + raw + "]").getString(0)
        }.getOrNull().orEmpty()
        if (text.isBlank()) return@evaluateJavascript
        val title = currentTitle
        NbTask.io {
            val html = BrowserReadLater.buildSnapshotHtml(title, url, text)
            BrowserReadLater.saveSnapshot(this, url, html)
        }
    }
}

internal fun BrowserActivity.loadReadLaterSnapshot(url: String) {
    val html = BrowserReadLater.readSnapshot(this, url)
    if (html.isNullOrBlank()) {
        openInput(url)
        NbUi.toast(this, "这篇没有离线快照，已按联网方式打开")
        return
    }
    pendingPreviewUrl = ""
    binding.startPage.visibility = View.GONE
    binding.webRefresh.visibility = View.VISIBLE
    binding.addrInput.setText(url)
    binding.web.loadDataWithBaseURL(url, html, "text/html", "utf-8", null)
}

internal fun BrowserActivity.capturePreview(url: String) {
    if (!BrowserCache.enabled()) return
    if (incognito || BrowserStore.privacy) return
    if (!url.startsWith("http://") && !url.startsWith("https://")) return
    if (BrowserStore.httpsOnly && url.startsWith("http://")) return
    val cached = BrowserCache.lookup(this, url)
    if (cached != null && System.currentTimeMillis() - cached.at < 10 * 60 * 1000L) return
    val ua = currentUserAgent()
    NbTask.io {
        runCatching {
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("User-Agent", ua)
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return@runCatching
            }
            val contentType = conn.contentType.orEmpty()
            if (!contentType.contains("text/html", true)) {
                conn.disconnect()
                return@runCatching
            }
            val mime = contentType.substringBefore(';').trim().ifBlank { "text/html" }
            val encoding = contentType.substringAfter("charset=", "").substringBefore(';').trim()
                .ifBlank { "utf-8" }
            val etag = conn.getHeaderField("ETag").orEmpty()
            val finalUrl = runCatching { conn.url.toString() }.getOrDefault(url)
            val bytes = conn.inputStream.use { it.readBytes() }
            conn.disconnect()
            if (BrowserCache.normalize(finalUrl) != BrowserCache.normalize(url)) return@runCatching
            BrowserCache.store(this, BrowserCache.normalize(url), mime, encoding, bytes, etag)
        }
    }
}

internal fun BrowserActivity.showPreviewBar(message: String, allowReload: Boolean) {
    val quoted = runCatching { org.json.JSONObject.quote(message) }.getOrDefault("''")
    val js = StringBuilder()
    js.append("(function(){var id='nb_preview_bar';var el=document.getElementById(id);if(!el){")
    js.append("el=document.createElement('div');el.id=id;")
    js.append("el.style.cssText='position:fixed;left:0;right:0;top:0;z-index:2147483647;background:#1f6feb;color:#fff;font-size:13px;padding:8px 12px;display:flex;align-items:center;gap:10px;box-shadow:0 2px 8px rgba(0,0,0,.25)';")
    js.append("(document.body||document.documentElement).appendChild(el);}")
    js.append("el.innerHTML='';var s=document.createElement('span');s.style.flex='1';s.textContent=")
        .append(quoted).append(";el.appendChild(s);")
    if (allowReload) {
        js.append("var b=document.createElement('button');b.textContent='立即刷新';")
        js.append("b.style.cssText='background:#fff;color:#1f6feb;border:0;border-radius:10px;padding:4px 10px;font-size:12px;';")
        js.append("b.onclick=function(){location.reload();};el.appendChild(b);")
    } else {
        js.append("setTimeout(function(){var e=document.getElementById(id);if(e)e.remove();},2600);")
    }
    js.append("})()")
    runCatching { binding.web.evaluateJavascript(js.toString(), null) }
}
