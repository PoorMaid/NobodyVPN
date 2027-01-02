package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserFs
import io.nekohasekai.sagernet.nobody.data.BrowserStore
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.webkit.WebViewAssetLoader
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbKqBridge
import io.nekohasekai.sagernet.nobody.core.NbKqStore
import io.nekohasekai.sagernet.nobody.core.NbWebHost
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File

class NbKqRunActivity : ThemedActivity() {

    private var storageStrip: LinearLayout? = null
    private var storageStripText: TextView? = null

    private var web: WebView? = null
    private var progress: ProgressBar? = null
    private var titleView: TextView? = null
    private var errorView: TextView? = null
    private var pkg = ""
    private var bridge: NbKqBridge? = null
    private var pendingEvent: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pkg = intent.getStringExtra(EXTRA_PKG) ?: intent.getStringExtra("pkg") ?: ""
        pendingEvent = intent.getStringExtra("nb_kq_event").orEmpty()
        NbPalette.apply(this)
        val dark = NbPalette.isNight(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(if (dark) 0xFF101114.toInt() else 0xFFF7F8FA.toInt())
        setContentView(root)
        if (BrowserStore.screenProtect) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(root, top = true, bottom = true)
        val bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(10), dp(8), dp(8), dp(6))
        val back = TextView(this)
        back.text = "←"
        back.textSize = 22f
        back.setTextColor(NbPalette.textPrimary(this))
        back.setPadding(dp(6), dp(2), dp(12), dp(2))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val title = TextView(this)
        title.text = NbKqStore.title(pkg)
        title.textSize = 17f
        title.setTextColor(NbPalette.textPrimary(this))
        titleView = title
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val reload = TextView(this)
        reload.text = "⟳"
        reload.textSize = 20f
        reload.setTextColor(NbPalette.textSecondary(this))
        reload.setPadding(dp(10), dp(2), dp(10), dp(2))
        reload.setOnClickListener { web?.reload() }
        bar.addView(reload)
        val more = TextView(this)
        more.text = "⋯"
        more.textSize = 20f
        more.setTextColor(NbPalette.textSecondary(this))
        more.setPadding(dp(10), dp(2), dp(6), dp(2))
        more.setOnClickListener { showMenu() }
        bar.addView(more)
        root.addView(bar)
        val barProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        barProgress.max = 100
        barProgress.progress = 0
        barProgress.visibility = View.GONE
        progress = barProgress
        root.addView(barProgress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)))
        val storage = LinearLayout(this)
        storage.orientation = LinearLayout.HORIZONTAL
        storage.gravity = Gravity.CENTER_VERTICAL
        storage.setPadding(dp(14), dp(8), dp(14), dp(8))
        storage.background = io.nekohasekai.sagernet.nobody.ui.NbKit.tintedBackground(
            this,
            if (dark) 0xFF2A2118.toInt() else 0xFFFFF4E5.toInt(),
            12,
        )
        val storageText = TextView(this)
        storageText.textSize = 12f
        storageText.setTextColor(NbPalette.textPrimary(this))
        storageText.text = "这个程序读不到手机文件：还缺「所有文件访问」权限"
        storage.addView(storageText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val grant = TextView(this)
        grant.text = "去开启"
        grant.textSize = 12.5f
        grant.setTextColor(NbPalette.accent(this))
        grant.setPadding(dp(10), dp(4), dp(4), dp(4))
        grant.setOnClickListener { BrowserFs.requestAll(this) }
        storage.addView(grant)
        storageStrip = storage
        storageStripText = storageText
        root.addView(storage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val error = TextView(this)
        error.textSize = 12.5f
        error.setTextColor(NbPalette.danger(this))
        error.setPadding(dp(14), dp(10), dp(14), dp(10))
        error.visibility = View.GONE
        error.setOnClickListener { error.visibility = View.GONE }
        errorView = error
        root.addView(error, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val view = WebView(this)
        web = view
        root.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (!NbKqStore.isInstalled(pkg)) {
            showError("这个快程序还没有安装，先回到列表点安装")
            return
        }
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/kq/", KqPathHandler(File(io.nekohasekai.sagernet.ktx.app.filesDir, "kq")))
            .build()
        NbWebHost.configure(view, dark, true)
        val app = NbKqStore.installedApps().firstOrNull { it.pkg == pkg }
            ?: NbKqStore.App(pkg, NbKqStore.title(pkg), NbKqStore.installedVersion(pkg), NbKqStore.installedVcode(pkg), 0, "", "", "", "", emptyList())
        val js = NbKqBridge(this, app, { target, arg ->
            if (target.isBlank()) {
                NbUi.toast(this, "目标程序为空")
            } else if (!NbKqStore.isInstalled(target)) {
                NbUi.toast(this, "未安装：" + target)
            } else {
                startActivity(Intent(this, NbKqRunActivity::class.java).putExtra(EXTRA_PKG, target).putExtra(EXTRA_ARG, arg))
            }
        }, { message ->
            runOnUiThread { showProblem(message) }
        })
        bridge = js
        view.addJavascriptInterface(js, "NbKq")
        view.webViewClient = object : android.webkit.WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                if (request == null) return null
                return loader.shouldInterceptRequest(request.url)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url ?: return false
                return handleLink(url)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                view?.evaluateJavascript(SHIM, null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                view?.evaluateJavascript(SHIM, null)
                progress?.visibility = View.GONE
                deliverEvent(view)
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                if (request != null && request.isForMainFrame) {
                    showError("页面加载失败：错误码 " + (error?.errorCode ?: -1) + " " + (error?.description ?: ""))
                }
            }
        }
        view.webChromeClient = NbWebHost.chrome(
            onProgress = { value ->
                val bar2 = progress ?: return@chrome
                bar2.progress = value
                bar2.visibility = if (value in 1..99) View.VISIBLE else View.GONE
            },
            onTitle = { text ->
                if (text.isNotBlank()) titleView?.text = text
            },
        )
        val entry = "https://appassets.androidplatform.net/kq/" + pkg + "/www/index.html"
        view.loadUrl(entry)
        runCatching {
            val clip = getSharedPreferences("nobody_kq_entry", MODE_PRIVATE)
            clip.edit().putInt("count", clip.getInt("count", 0) + 1).apply()
        }
    }

    private fun deliverEvent(view: WebView?) {
        val raw = pendingEvent
        if (raw.isBlank() || view == null) return
        pendingEvent = ""
        val js = "(function(){try{var ev=" + raw + ";if(typeof window.kqNotify==='function'){window.kqNotify(ev);return true}return false}catch(e){return false}})()"
        runCatching { view.evaluateJavascript(js, null) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val other = intent.getStringExtra(EXTRA_PKG) ?: intent.getStringExtra("pkg") ?: ""
        if (other.isNotBlank() && other != pkg) {
            finish()
            startActivity(intent)
            return
        }
        pendingEvent = intent.getStringExtra("nb_kq_event").orEmpty()
        deliverEvent(web)
    }

    private fun handleLink(url: Uri): Boolean {
        val scheme = url.scheme ?: return false
        if (scheme == "https" && url.host == "appassets.androidplatform.net") return false
        return runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    private fun showProblem(message: String) {
        val view = errorView ?: return
        view.text = "文件访问出错：" + message
        view.visibility = View.VISIBLE
    }

    private fun showStorageProbe() {
        val lines = NbKqStore.storageProbe()
        NbSheet.showDetail(this, "文件访问自检", "读到这几行就说明下面的目录能不能读", lines, onCopy = {
            val manager = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            manager.setPrimaryClip(android.content.ClipData.newPlainText("文件访问自检", lines.joinToString("\n")))
            NbUi.toast(this, "已复制自检结果")
        })
    }

    private fun refreshStorageStrip() {
        val strip = storageStrip ?: return
        val root = NbKqStore.sharedRoot()
        if (root.dir != null) {
            strip.visibility = View.GONE
            return
        }
        storageStripText?.text = "读不到手机共享存储：" + root.reason
        strip.visibility = View.VISIBLE
    }

    private fun showError(message: String) {
        errorView?.text = message
        errorView?.visibility = View.VISIBLE
        NbUi.toast(this, message)
    }

    private fun showRunLog() {
        val file = File(NbKqStore.dataDir(pkg), "run.log")
        if (!file.exists() || file.length() == 0L) {
            NbUi.toast(this, "这个程序还没有写过日志")
            return
        }
        val lines = runCatching { file.readLines().takeLast(160) }.getOrElse { emptyList() }
        NbSheet.showDetail(this, "运行日志", NbKqStore.title(pkg) + " · 最近 160 行", lines)
    }

    private fun showMenu() {
        val app = NbKqStore.installedApps().firstOrNull { it.pkg == pkg }
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action(label = "清空这个程序的数据", detail = "笔记、记录会一起删除，程序本身保留", danger = true) {
            NbSheet.showConfirm(this, "清空数据", "将删除 " + NbKqStore.title(pkg) + " 在本机的全部数据", "清空", "取消", danger = true) {
                NbKqStore.kvPrefs(pkg).edit().clear().apply()
                val data = NbKqStore.dataDir(pkg)
                data.deleteRecursively()
                data.mkdirs()
                NbUi.toast(this, "已清空，重新进入即可")
                web?.reload()
            }
        })
        actions.add(NbSheet.Action(label = "卸载这个快程序", detail = "同时删除它的数据与缓存", danger = true) {
            val result = NbKqStore.uninstall(pkg)
            NbUi.toast(this, result.message)
            if (result.ok) finish()
        })
        actions.add(NbSheet.Action(label = "检查文件访问", detail = "列出每个候选目录的可读可写与实际条目", emphasized = true) { showStorageProbe() })
        actions.add(NbSheet.Action(label = "查看运行日志", detail = "程序报错与数据保存失败都会记在这里") { showRunLog() })
        actions.add(NbSheet.Action(label = "复制包名", detail = pkg) {
            val manager = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            manager.setPrimaryClip(android.content.ClipData.newPlainText("pkg", pkg))
            NbUi.toast(this, "已复制包名")
        })
        actions.add(NbSheet.Action(label = "数据目录占用", detail = NbKqStore.sizeOnDisk(pkg).toString() + " 字节") { })
        NbSheet.showMenu(this, NbKqStore.title(pkg), "版本 " + (app?.version ?: "-") + " · 运行在蜥蜴工具箱内置运行时", actions, searchable = false)
    }

    override fun onResume() {
        super.onResume()
        refreshStorageStrip()
    }

    override fun onBackPressed() {
        val view = web
        if (view != null && view.canGoBack()) {
            view.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        runCatching {
            web?.let { view ->
                view.stopLoading()
                view.loadUrl("about:blank")
                view.removeJavascriptInterface("NbKq")
                view.destroy()
            }
        }
        web = null
        bridge = null
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    class KqPathHandler(private val root: File) : WebViewAssetLoader.PathHandler {
        override fun handle(path: String): WebResourceResponse? {
            val clean = path.trimStart('/')
            val file = File(root, clean)
            val rootPath = root.canonicalPath
            if (!file.canonicalPath.startsWith(rootPath)) return null
            if (!file.exists() || file.isDirectory) return null
            return runCatching {
                WebResourceResponse(mime(file.name), "utf-8", 200, "OK", mapOf("Cache-Control" to "no-store"), file.inputStream())
            }.getOrNull()
        }

        private fun mime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html"
            "js", "mjs" -> "application/javascript"
            "css" -> "text/css"
            "json" -> "application/json"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "svg" -> "image/svg+xml"
            "webp" -> "image/webp"
            "ico" -> "image/x-icon"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "ttf" -> "font/ttf"
            "wasm" -> "application/wasm"
            "txt", "md" -> "text/plain"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            else -> "application/octet-stream"
        }
    }

    companion object {
        const val EXTRA_PKG = "kq_pkg"
        const val EXTRA_ARG = "kq_arg"

        private const val SHIM = """(function(){
if (typeof window.kq === 'function' && window.kq.__nb) return;
function call(name, params){
  return new Promise(function(resolve, reject){
    var raw;
    try { raw = window.NbKq.call(String(name || ''), JSON.stringify(params || {})); }
    catch (e) { reject(new Error('框架通道不可用: ' + e)); return; }
    var r;
    try { r = JSON.parse(raw); } catch (e) { reject(new Error('框架返回内容无法解析')); return; }
    if (r && r.err) { var err = new Error(String(r.err)); err.data = r; reject(err); return; }
    resolve(r && r.data !== undefined ? r.data : r);
  });
}
call.call = call;
call.__nb = true;
window.kq = call;
})();"""

        fun open(context: Context, pkg: String) {
            try {
                context.startActivity(Intent(context, NbKqRunActivity::class.java).putExtra(EXTRA_PKG, pkg))
            } catch (e: Throwable) {
                NbUi.toast(context, "无法打开该快程序：" + (e.message ?: e.javaClass.simpleName))
            }
        }
    }
}
