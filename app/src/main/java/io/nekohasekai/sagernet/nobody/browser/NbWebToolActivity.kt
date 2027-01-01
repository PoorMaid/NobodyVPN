package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbWebHost
import io.nekohasekai.sagernet.ui.ThemedActivity

class NbWebToolActivity : ThemedActivity() {

    private var web: WebView? = null
    private var progress: ProgressBar? = null
    private var titleView: TextView? = null
    private var errorView: TextView? = null
    private var currentUrl = ""
    private var toolTitle = ""
    private var desktop = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = NbPalette.isNight(this)
        NbPalette.apply(this)
        toolTitle = intent.getStringExtra(EXTRA_TITLE) ?: "网页服务"
        currentUrl = intent.getStringExtra(EXTRA_URL) ?: ""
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
        title.text = toolTitle
        title.textSize = 17f
        title.setTextColor(NbPalette.textPrimary(this))
        titleView = title
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val reload = TextView(this)
        reload.text = "⟳"
        reload.textSize = 20f
        reload.setTextColor(NbPalette.textSecondary(this))
        reload.setPadding(dp(10), dp(2), dp(10), dp(2))
        reload.setOnClickListener {
            errorView?.visibility = View.GONE
            web?.reload()
        }
        bar.addView(reload)
        val more = TextView(this)
        more.text = "⋯"
        more.textSize = 20f
        more.setTextColor(NbPalette.textSecondary(this))
        more.setPadding(dp(10), dp(2), dp(6), dp(2))
        more.setOnClickListener { showMenu() }
        bar.addView(more)
        root.addView(bar)
        val bar2 = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar2.max = 100
        bar2.visibility = View.GONE
        progress = bar2
        root.addView(bar2, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)))
        val error = TextView(this)
        error.textSize = 12.5f
        error.setTextColor(NbPalette.danger(this))
        error.setPadding(dp(14), dp(10), dp(14), dp(10))
        error.visibility = View.GONE
        errorView = error
        root.addView(error, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val view = WebView(this)
        web = view
        root.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        NbWebHost.configure(view, dark, true)
        view.webViewClient = object : android.webkit.WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url ?: return false
                val scheme = url.scheme ?: return false
                if (scheme == "http" || scheme == "https" || scheme == "file") return false
                return runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                }.getOrDefault(false)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (url != null) currentUrl = url
                progress?.visibility = View.GONE
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, err: android.webkit.WebResourceError?) {
                if (request != null && request.isForMainFrame) {
                    val message = "打不开 " + (request.url?.host ?: "") + "：错误码 " + (err?.errorCode ?: -1) + " " + (err?.description ?: "")
                    errorView?.text = message
                    errorView?.visibility = View.VISIBLE
                }
            }
        }
        view.webChromeClient = NbWebHost.chrome(
            onProgress = { value ->
                val barView = progress ?: return@chrome
                barView.progress = value
                barView.visibility = if (value in 1..99) View.VISIBLE else View.GONE
            },
            onTitle = { text -> if (text.isNotBlank()) titleView?.text = text },
        )
        view.setDownloadListener { url, userAgent, contentDisposition, mime, _ ->
            NbWebHost.download(this, url, userAgent, mime, null)
        }
        if (currentUrl.isBlank()) {
            errorView?.text = "没有可打开的地址"
            errorView?.visibility = View.VISIBLE
        } else {
            view.loadUrl(currentUrl)
        }
    }

    private fun showMenu() {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action(label = if (desktop) "切换为手机版" else "切换为桌面版", detail = "部分站点只有桌面版才完整") {
            desktop = !desktop
            web?.settings?.userAgentString = if (desktop) DESKTOP_UA else NbWebHost.UA
            web?.reload()
        })
        actions.add(NbSheet.Action(label = "用外部浏览器打开") {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { NbUi.toast(this, "没有可用的外部浏览器") }
        })
        actions.add(NbSheet.Action(label = "复制当前地址", detail = currentUrl) {
            val manager = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            manager.setPrimaryClip(android.content.ClipData.newPlainText("url", currentUrl))
            NbUi.toast(this, "已复制地址")
        })
        actions.add(NbSheet.Action(label = "回到首页", detail = toolTitle) { web?.loadUrl(intent.getStringExtra(EXTRA_URL) ?: currentUrl) })
        NbSheet.showMenu(this, toolTitle, "第三方网页服务 · 内容由站点提供", actions, searchable = false)
    }

    override fun onBackPressed() {
        val view = web
        if (view != null && view.canGoBack()) view.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        runCatching {
            web?.let { view ->
                view.stopLoading()
                view.loadUrl("about:blank")
                view.destroy()
            }
        }
        web = null
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_URL = "web_url"
        const val EXTRA_TITLE = "web_title"
        private const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        fun open(context: Context, title: String, url: String) {
            val intent = Intent(context, NbWebToolActivity::class.java)
            intent.putExtra(EXTRA_TITLE, title)
            intent.putExtra(EXTRA_URL, url)
            try {
                context.startActivity(intent)
            } catch (e: Throwable) {
                NbUi.toast(context, "无法打开网页服务：" + (e.message ?: e.javaClass.simpleName))
            }
        }
    }
}
