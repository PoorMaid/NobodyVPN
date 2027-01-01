package io.nekohasekai.sagernet.nobody.core

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import io.nekohasekai.sagernet.ktx.app

object NbWebHost {

    const val UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    fun configure(view: WebView, dark: Boolean, javaScript: Boolean = true) {
        val settings = view.settings
        settings.javaScriptEnabled = javaScript
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.userAgentString = UA
        settings.textZoom = 100
        if (dark) {
            runCatching {
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    settings.forceDark = WebSettings.FORCE_DARK_ON
                }
            }
        }
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                settings.safeBrowsingEnabled = true
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
        }
        CookieManager.getInstance().setAcceptCookie(true)
        view.setBackgroundColor(if (dark) 0xFF101114.toInt() else 0xFFF7F8FA.toInt())
        view.isVerticalScrollBarEnabled = true
        view.overScrollMode = View.OVER_SCROLL_NEVER
    }

    fun download(context: Context, url: String, userAgent: String?, mime: String?, name: String?) {
        try {
            val request = DownloadManager.Request(Uri.parse(url))
            request.setMimeType(mime)
            request.addRequestHeader("User-Agent", userAgent ?: UA)
            val cookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
            if (!cookie.isNullOrBlank()) request.addRequestHeader("Cookie", cookie)
            val fileName = name ?: url.substringAfterLast('/').substringBefore('?').ifBlank { "download.bin" }
            request.setTitle(fileName)
            request.setDescription("保存到系统下载目录")
            request.allowScanningByMediaScanner()
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            io.nekohasekai.sagernet.nobody.NbUi.toast(context, "已交给系统下载：" + fileName)
        } catch (e: Throwable) {
            io.nekohasekai.sagernet.nobody.NbUi.toast(context, "下载失败：" + (e.message ?: e.javaClass.simpleName))
        }
    }

    fun client(onPageStart: (String) -> Unit = {}, onPageFinish: (String) -> Unit = {}, onError: (String) -> Unit = {}): WebViewClient =
        object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                if (url != null) onPageStart(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (url != null) onPageFinish(url)
            }

            override fun onReceivedError(view: WebView?, request: android.webkit.WebResourceRequest?, error: android.webkit.WebResourceError?) {
                if (request != null && request.isForMainFrame) {
                    onError("无法访问 " + (request.url?.host ?: "") + "：错误码 " + (error?.errorCode ?: -1) + " " + (error?.description ?: "网络不可用"))
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean = false
        }

    fun chrome(onProgress: (Int) -> Unit, onTitle: (String) -> Unit = {}): WebChromeClient =
        object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                onProgress(newProgress)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) onTitle(title)
            }
        }

    fun errorPage(message: String): String {
        val safe = message.replace("<", "&lt;")
        return "<!doctype html><html><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<style>body{font-family:system-ui,sans-serif;background:#101114;color:#e8eaed;margin:0;padding:28px 22px}" +
            "h1{font-size:17px;margin:0 0 10px}p{color:#9aa0a6;font-size:13px;line-height:1.7}" +
            ".box{background:#181b21;border:1px solid #262a33;border-radius:14px;padding:16px;margin-top:16px;font-size:12.5px;color:#f87171;word-break:break-all}" +
            "</style></head><body><h1>页面打不开</h1>" +
            "<p>可能是网络不通、站点限制了内置浏览器，或者地址已经变更。可以返回后重试，或用外部浏览器打开。</p>" +
            "<div class=\"box\">" + safe + "</div></body></html>"
    }

    fun assetIndex(context: Context = app): String? = runCatching {
        context.assets.open(NbKqStore.ASSET_INDEX).bufferedReader().use { it.readText() }
    }.getOrNull()
}
