package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.webkit.WebViewAssetLoader
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbWebHost
import io.nekohasekai.sagernet.nobody.games.NbGameSites
import io.nekohasekai.sagernet.ui.ThemedActivity

class NbGameActivity : ThemedActivity() {

    private var web: WebView? = null
    private var errorView: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        title.text = "蜥蜴小游戏"
        title.textSize = 17f
        title.setTextColor(NbPalette.textPrimary(this))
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
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        NbWebHost.configure(view, dark, true)
        view.addJavascriptInterface(SiteBridge(), "NBApps")
        view.webViewClient = object : android.webkit.WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                if (request == null) return null
                return loader.shouldInterceptRequest(request.url)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return !url.startsWith("https://appassets.androidplatform.net/")
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                if (request != null && request.isForMainFrame) {
                    showError("游戏页加载失败：错误码 " + (error?.errorCode ?: -1) + " " + (error?.description ?: ""))
                }
            }
        }
        view.webChromeClient = NbWebHost.chrome(onProgress = { })
        view.loadUrl("https://appassets.androidplatform.net/assets/games/index.html")
    }

    private inner class SiteBridge {
        @android.webkit.JavascriptInterface
        fun open(url: String) {
            val target = url.trim()
            if (!target.startsWith("http://") && !target.startsWith("https://")) return
            runOnUiThread { BrowserActivity.open(this@NbGameActivity, target) }
        }

        @android.webkit.JavascriptInterface
        fun sites(): String = runCatching { NbGameSites.asJson(this@NbGameActivity) }.getOrElse { "{}" }
    }

    private fun onlineSites() {
        val actions = ArrayList<NbSheet.Action>()
        val groups = NbGameSites.groups(this)
        for (group in groups) {
            for (site in group.sites) {
                actions.add(
                    NbSheet.Action(
                        label = site.name,
                        detail = site.desc.ifEmpty { site.url },
                        section = group.name,
                    ) { BrowserActivity.open(this, site.url) },
                )
            }
        }
        if (actions.isEmpty()) {
            NbUi.toast(this, "站点清单是空的")
            return
        }
        actions.add(
            NbSheet.Action(label = "更新在线站点清单", detail = "上次更新：" + NbGameSites.stamp(this)) {
                refreshSites()
            },
        )
        actions.add(
            NbSheet.Action(label = "恢复内置清单", detail = "清掉在线清单，回到出厂内置站点", danger = true) {
                NbGameSites.clear(this)
                NbUi.toast(this, "已恢复内置清单")
            },
        )
        NbSheet.showMenu(this, "在线游戏站", "免登录网页游戏，点开用内置浏览器打开", actions, searchable = true)
    }

    private fun refreshSites() {
        NbUi.toast(this, "正在拉取在线站点清单…")
        NbTask.io {
            val result = NbGameSites.refresh(this)
            NbUi.postAlive(this) {
                web?.reload()
                NbSheet.showDetail(
                    this,
                    "在线站点清单",
                    if (result.ok) "更新成功" else "更新失败",
                    listOf(
                        result.message,
                        "清单地址：" + NbGameSites.REMOTE,
                        "当前共 " + NbGameSites.total(this) + " 个站点",
                        "上次更新：" + NbGameSites.stamp(this),
                        "清单只提供站点入口地址，游戏本身在对方站点运行，不下载、不转存。",
                    ),
                )
            }
        }
    }

    private fun showError(message: String) {
        errorView?.text = message
        errorView?.visibility = View.VISIBLE
        NbUi.toast(this, message)
    }

    private fun showMenu() {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action(label = "重新载入", detail = "重新开始当前游戏页") { web?.reload() })
        actions.add(NbSheet.Action(label = "清空本机进度", detail = "2048 存档与猜数记录会一起删除", danger = true) {
            NbSheet.showConfirm(this, "清空进度", "本机保存的游戏进度会被清空", "清空", "取消", danger = true) {
                runCatching { web?.evaluateJavascript("try{for(var k in localStorage){if(k.indexOf('nbgame_')===0)localStorage.removeItem(k)}}catch(e){}", null) }
                NbUi.toast(this, "已清空，重新进入即可")
                web?.reload()
            }
        })
        actions.add(NbSheet.Action(label = "在线游戏站", detail = "别人家的免登录网页游戏，内置浏览器打开") { onlineSites() })
        actions.add(NbSheet.Action(label = "关于小游戏", detail = "离线内置，不联网") {
            NbSheet.showDetail(
                this,
                "关于小游戏",
                "离线内置 · 不联网不弹广告",
                listOf(
                    "离线内置六个小游戏：2048、贪吃蛇、打砖块、记忆翻牌、猜数字、一笔画",
                "另内置「在线站点」：4399、7k7k、Poki、CrazyGames、Y8、复古街机、DOS 游戏等免登录站点，点开由内置浏览器打开",
                    "全部在本机运行，不请求网络、不加载广告、不读取任何个人数据",
                    "2048 与猜数字的进度保存在本机，清空进度会一起删除",
                    "更多游戏可以继续加，也可以从网页服务里打开在线小游戏站",
                ),
            )
        })
        NbSheet.showMenu(this, "小游戏", "全部离线运行", actions, searchable = false)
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
                view.destroy()
            }
        }
        web = null
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        fun open(context: Context) {
            try {
                context.startActivity(Intent(context, NbGameActivity::class.java))
            } catch (e: Throwable) {
                NbUi.toast(context, "无法打开小游戏")
            }
        }
    }
}
