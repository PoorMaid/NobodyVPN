package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Intent
import android.os.SystemClock
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask

class BrowserFeedActivity : BrowserPageActivity() {

    override val pageTitle = "云资源"

    private var checking = false

    override fun onBarExtra(bar: LinearLayout) {
        val action = TextView(this)
        action.text = "检测"
        action.textSize = 14f
        action.setTextColor(NbPalette.accent(this))
        action.setPadding(dp(10), dp(4), dp(6), dp(4))
        action.setOnClickListener { checkMirrors() }
        bar.addView(action)
    }

    override fun onPageCreate() {
        render()
    }

    private fun render() {
        pageBody.removeAllViews()
        section("资源库", "全部支持直连与备用镜像，连不上会自动换源")
        val themes = card()
        NbB.row(themes, "浏览器主页", "整套起始页模版，含搜索框、快捷入口与壁纸", themeLabel()) {
            startActivity(Intent(this, BrowserHomeThemeActivity::class.java))
        }
        NbB.row(themes, "脚本大全", "按域名自动注入的增强脚本，可在站点设置里单独开关", scriptLabel()) {
            startActivity(Intent(this, BrowserScriptLibActivity::class.java))
        }
        val presets = card()
        NbB.row(presets, "个性化预设", "一次套用圆角、玻璃、模糊、动效与字号", presetLabel()) {
            startActivity(Intent(this, BrowserPresetActivity::class.java))
        }
        section("备用镜像", "直连不通时按顺序自动切换，也可手动指定")
        row("检测全部资源源", "逐个源测连通性与耗时，结果可复制", if (checking) "检测中" else "未检测") {
            checkMirrors()
        }
        row("镜像顺序", "自有源优先，其次公共 CDN 与代理", "6 个") {
            val lines = BrowserFeed.mirrors("themes.json").mapIndexed { index, mirror ->
                (index + 1).toString() + ". " + mirror.label + (if (mirror.domestic) "（境内可用）" else "（需连通外网）")
            }
            NbSheet.showDetail(this, "镜像顺序", "resource feed 自动轮询以下地址", lines)
        }
        hint("资源以 JSON 形式托管在项目仓库的 feed 目录，任何一台设备都可用同一份清单；离线时使用内置副本。")
    }

    private fun themeLabel(): String {
        val id = BrowserStore.homeThemeId
        return if (id.isBlank()) "原生主页" else id
    }

    private fun scriptLabel(): String {
        val count = runCatching { ScriptStore.list().count { it.enabled } }.getOrDefault(0)
        return if (count <= 0) "未导入" else count.toString() + " 个脚本"
    }

    private fun presetLabel(): String {
        val id = BrowserPreset.current()
        return if (id.isBlank()) "未套用" else id
    }

    private fun checkMirrors() {
        if (checking) {
            toast("正在检测")
            return
        }
        checking = true
        render()
        val names = listOf("themes.json", "scripts.json", "presets.json")
        NbTask.io {
            val lines = ArrayList<String>()
            var ok = 0
            for (name in names) {
                val mirrors = BrowserFeed.mirrors(name)
                var hit = ""
                var cost = 0L
                for (mirror in mirrors) {
                    val begin = SystemClock.elapsedRealtime()
                    val text = runCatching { BrowserMedia.fetchText(mirror.url, 6000) }.getOrNull()
                    val spent = SystemClock.elapsedRealtime() - begin
                    if (!text.isNullOrBlank() && text.trimStart().startsWith("{")) {
                        hit = mirror.label
                        cost = spent
                        break
                    }
                }
                if (hit.isBlank()) {
                    lines.add(name + "：全部镜像不可用，使用内置副本")
                } else {
                    ok++
                    lines.add(name + "：" + hit + " · " + cost + "ms")
                }
            }
            val summary = "可用 " + ok + " / " + names.size
            NbUi.post {
                checking = false
                if (isFinishing || isDestroyed) return@post
                render()
                NbSheet.showDetail(this, "资源源检测", summary, lines)
            }
        }
    }

    companion object {
        fun start(context: android.content.Context) {
            runCatching {
                context.startActivity(Intent(context, BrowserFeedActivity::class.java))
            }
        }
    }
}