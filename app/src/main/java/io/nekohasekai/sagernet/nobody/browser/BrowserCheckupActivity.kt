package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Intent
import android.webkit.WebSettings
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbSourceMap
import io.nekohasekai.sagernet.nobody.core.NbFmt
import io.nekohasekai.sagernet.nobody.core.NbHttp
import io.nekohasekai.sagernet.nobody.core.NbLog
import io.nekohasekai.sagernet.nobody.core.NbMem
import io.nekohasekai.sagernet.nobody.core.NbSources
import io.nekohasekai.sagernet.nobody.core.NbTask
import java.io.File

class BrowserCheckupActivity : BrowserPageActivity() {

    override val pageTitle: String = "体检中心"

    private var cacheText: String = "正在统计…"

    override fun onPageCreate() {
        render()
        measureCache()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun ok(): String = "正常"

    private fun warn(): String = "要注意"

    private fun bad(): String = "异常"

    private fun render() {
        pageBody.removeAllViews()
        val problems = ArrayList<String>()

        val ruleCount = RuleEngine.total
        val adapterOpen = BrowserStore.adBlock
        val builtin = BrowserStore.adblockBuiltin
        val enabledRuleSources = RuleStore.sources().count { it.enabled }

        section("内容拦截", "广告、追踪与规则加载状态")
        if (!adapterOpen) problems.add("广告拦截被关掉了")
        row(
            "广告拦截",
            if (adapterOpen) "正在生效，被拦下的资源不会下载" else "关掉后广告与追踪脚本会照常加载",
            if (adapterOpen) ok() else bad(),
        ) { startActivity(Intent(this, BrowserAdBlockActivity::class.java)) }
        if (!builtin) problems.add("内建规则没开")
        row(
            "内建规则",
            "只有常见广告的轻量规则，订阅规则才补得全",
            if (builtin) ok() else warn(),
        ) { startActivity(Intent(this, BrowserAdBlockActivity::class.java)) }
        if (!RuleEngine.ready || ruleCount <= 0) problems.add("规则还没加载")
        row(
            "规则已加载",
            if (ruleCount > 0) "当前生效 " + ruleCount + " 行过滤规则" else "还没加载规则，拦截等于没开",
            if (ruleCount > 0) ok() else bad(),
        ) { startActivity(Intent(this, BrowserRulesActivity::class.java)) }
        row(
            "规则订阅",
            "订阅列表越多越准，首次解析也越慢",
            enabledRuleSources.toString() + " 个启用",
        ) { startActivity(Intent(this, BrowserRulesActivity::class.java).putExtra(BrowserRulesActivity.EXTRA_TAB, 0)) }
        row("累计拦截", "从装上到现在拦下的次数与省下的流量", AdBlockStats.text())
        val top = AdBlockStats.topHosts(1).firstOrNull()
        row(
            "最吵的站点",
            "按域名统计谁被拦得最多",
            if (top == null) "还没有数据" else top.first + " · " + top.second + " 次",
        )
        row(
            "自动更新规则",
            "规则会过期，长期不更新会漏拦新广告",
            if (BrowserStore.ruleAutoDays <= 0) "已关闭" else "每 " + BrowserStore.ruleAutoDays + " 天",
        ) { startActivity(Intent(this, BrowserRulesActivity::class.java)) }

        section("订阅与节点", "免费源够不够用、有没有被自动关掉")
        val enabledSources = NbSources.enabledSources()
        val pool = NbSourceMap.countBySource().values.sum()
        val autoOff = NbSources.autoOffReasons()
        if (enabledSources.isEmpty()) problems.add("没有一个启用中的订阅源")
        if (autoOff.isNotEmpty()) problems.add("有 " + autoOff.size + " 个源被自动关闭")
        row(
            "启用中的源",
            "默认仅启用精选节点，单轮测速耗时较短",
            enabledSources.size.toString() + " 个",
        ) {
            startActivity(Intent(this, io.nekohasekai.sagernet.nobody.SourceManagerActivity::class.java))
        }
        row(
            "节点池",
            "已经抓进本地的节点数，越多可选越多",
            pool.toString() + " 个",
        ) {
            startActivity(Intent(this, io.nekohasekai.sagernet.nobody.SourceManagerActivity::class.java))
        }
        if (autoOff.isEmpty()) {
            row(
                "被自动关闭的源",
                "连续失败太多次会被自动关掉，修好后可以在这里恢复",
                ok(),
            )
        } else {
            row(
                "被自动关闭的源",
                "轻触可恢复这 " + autoOff.size + " 个源",
                warn(),
            ) { restoreAutoOff() }
        }

        section("隐私", "默认越严越安全，但可能影响个别网站")
        if (!BrowserStore.privacy) problems.add("隐私模式没开")
        row(
            "隐私模式",
            "关掉第三方 Cookie、限制追踪参数",
            if (BrowserStore.privacy) ok() else warn(),
        ) { startActivity(Intent(this, BrowserSettingsActivity::class.java).putExtra(BrowserSettingsActivity.EXTRA_GROUP, "privacy")) }
        row(
            "第三方 Cookie",
            "跨站追踪最常用的手段",
            if (BrowserStore.thirdPartyCookie) "允许" else "已禁止",
        ) { startActivity(Intent(this, BrowserSettingsActivity::class.java).putExtra(BrowserSettingsActivity.EXTRA_GROUP, "privacy")) }
        row(
            "Do Not Sell",
            "向网站发送不出售个人信息信号",
            if (BrowserStore.doNotSell) "已开启" else "已关闭",
        ) { startActivity(Intent(this, BrowserSettingsActivity::class.java).putExtra(BrowserSettingsActivity.EXTRA_GROUP, "privacy")) }
        row(
            "指纹防护",
            "Canvas、WebGL、音频、时区、元素位置逐项开关",
            if (BrowserFingerprint.enabled()) "已启用 " + BrowserFingerprint.count() + " 项" else "全部关闭",
        ) { startActivity(Intent(this, BrowserFingerprintActivity::class.java)) }
        row(
            "混合内容策略",
            "HTTPS 页面里的 HTTP 资源如何处理",
            when (BrowserStore.mixedContent) {
                1 -> "全部阻止"
                2 -> "全部允许"
                else -> "兼容模式"
            },
        ) { startActivity(Intent(this, BrowserFingerprintActivity::class.java)) }
        row(
            "术语表",
            "专有名词固定译法，翻译前保护、译后还原",
            if (BrowserGlossary.count() > 0) BrowserGlossary.count().toString() + " 条" else "未配置",
        ) { startActivity(Intent(this, BrowserGlossaryActivity::class.java)) }
        row(
            "退出时清数据",
            "退出浏览器自动清缓存、Cookie 与网页存储",
            if (BrowserStore.clearOnExit) "已开启" else "已关闭",
        ) { startActivity(Intent(this, BrowserSettingsActivity::class.java).putExtra(BrowserSettingsActivity.EXTRA_GROUP, "general")) }

        section("翻译与 AI", "均依赖外部服务，未配置时不可用")
        row("翻译目标语言", "整页翻译与持续翻译都用这个语言", BrowserTranslate.targetLabel(BrowserStore.translateTo))
        row("翻译源语言", "自动判断或指定，同语言段落会跳过", if (BrowserStore.translateFrom == "auto") "自动判断" else BrowserTranslate.targetLabel(BrowserStore.translateFrom))
        row("翻译通道", "点击自检各通道是否可用", BrowserTranslate.engineName()) { testTranslate() }
        val autoHosts = BrowserStore.autoTranslateHosts()
        row(
            "按站点自动翻译",
            "打开这些网站时直接翻，不用再点",
            if (autoHosts.isEmpty()) "还没设置" else autoHosts.size.toString() + " 个站点",
        ) { startActivity(Intent(this, BrowserTranslateActivity::class.java)) }
        row(
            "AI 助手",
            "内置免费通道或自填密钥，能读页面也能改页面",
            when {
                BrowserAi.ready() -> "密钥通道：" + BrowserAi.providerName()
                BrowserStore.aiWebEnabled -> "内置网页通道"
                else -> warn()
            },
        ) { startActivity(Intent(this, BrowserAiAssistantActivity::class.java)) }
        row(
            "内置免费通道",
            "在后台隐藏网页里替你提问，站点改版可换地址",
            if (!BrowserStore.aiWebEnabled) "未开启" else if (BrowserStore.aiAllowDom) "已开启 · 允许改页面" else "已开启 · 只读",
        ) { startActivity(Intent(this, BrowserAiActivity::class.java)) }
        if (!BrowserAi.ready() && !BrowserStore.aiWebEnabled) problems.add("AI 没有可用通道")
        row(
            "AI 服务",
            if (BrowserAi.ready()) "已配置，可以用来总结和解读网页" else "没填密钥就用不了",
            if (BrowserAi.ready()) BrowserAi.providerName() else warn(),
        ) { startActivity(Intent(this, BrowserAiActivity::class.java)) }

        section("代理路由", "分应用代理是否真的生效，看这里的落地记录")
        row(
            "当前模式",
            "全局、仅代理所选、或绕过所选",
            when {
                !io.nekohasekai.sagernet.database.DataStore.proxyApps -> "全部应用走代理"
                io.nekohasekai.sagernet.database.DataStore.bypass -> "绕过所选应用"
                else -> "仅代理所选应用"
            },
        ) { startActivity(Intent(this, io.nekohasekai.sagernet.nobody.AppProxyActivity::class.java)) }
        row("上次生效", "建连时真正写进系统的应用列表", io.nekohasekai.sagernet.nobody.NbAppRoute.summary()) {
            NbUi.toastLong(this, io.nekohasekai.sagernet.nobody.NbAppRoute.detail())
        }

        section("运行环境", "内核、缓存、调度与外观")
        row("后台调度", "轻通道管界面短任务，重通道管规则解析与抓取", NbTask.snapshot())
        row(
            "内存与线程",
            "堆占用、原生内存、存活线程与后台任务，点击看完整看板",
            "堆 " + NbMem.heapUsedText() + " · 已用 " + NbMem.heapPercent() + "% · 线程 " + NbMem.threadCount() + " 个",
        ) { showMemory() }
        row("网络连接池", "下载、脚本库、AI、图标与在线主题共用一套连接，超时按用途派生", NbHttp.describe())
        row("WebView 内核", "系统 WebView 决定网页兼容性", webViewVersion())
        row("缓存占用", "临时文件、翻译缓存与图片缓存", cacheText)
        row(
            "缓存预览",
            "访问过的页面优先使用本地副本快速呈现，随后覆盖为最新内容",
            if (!BrowserStore.previewCache) {
                "未开启"
            } else {
                io.nekohasekai.sagernet.nobody.core.NbFmt.size(BrowserCache.size(this)) + " / " +
                    BrowserStore.previewLimitMb + " MB · 命中 " + BrowserCache.hits(this) + " 次"
            },
        ) { startActivity(Intent(this, BrowserSettingsActivity::class.java).putExtra(BrowserSettingsActivity.EXTRA_GROUP, "general")) }
        val snapCount = BrowserReadLater.snapshotCount(this)
        row(
            "稍后读离线正文",
            "存稍后读时顺手抓下来的正文快照，断网也能读",
            if (snapCount <= 0) "还没有快照" else snapCount.toString() + " 篇 · " +
                NbFmt.size(BrowserReadLater.snapshotSize(this)),
        ) { startActivity(Intent(this, BrowserReadLaterActivity::class.java)) }
        row(
            "界面主题",
            "跟随系统或强制深浅色",
            if (NbPalette.isDark(this)) "深色" else "浅色",
        ) { startActivity(Intent(this, BrowserSettingsActivity::class.java).putExtra(BrowserSettingsActivity.EXTRA_GROUP, "general")) }

        val summary = when {
            problems.isEmpty() -> "没发现问题，当前配置可以正常用"
            problems.size <= 2 -> "有 " + problems.size + " 处要注意：" + problems.joinToString("、")
            else -> "有 " + problems.size + " 处要注意，建议先完善拦截与规则配置"
        }
        hint(summary)

        button("重新加载规则") {
            toast("正在解析规则…")
            RuleEngine.reload { count ->
                if (count > 0) {
                    toast("规则已生效，共 " + count + " 行")
                } else {
                    toast("还没有规则文件，去规则订阅里更新一次")
                }
                render()
            }
        }
        button("清理临时文件") {
            clearTemp()
        }
        button("释放内存缓存") {
            val freed = NbMem.release(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
            toast(freed)
            render()
        }
        button("导出诊断包") {
            toast("正在打包…")
            NbTask.io {
                BrowserDiag.export(this) { file ->
                    NbUi.postAlive(this) {
                        if (file == null) {
                            toast("导出失败，去日志里看看原因")
                        } else {
                            toast("已导出 " + file.name + " · " + NbFmt.size(file.length()) + "\n" + file.parentFile?.absolutePath)
                        }
                    }
                }
            }
        }
        row("最近日志", "环形缓存最近 500 条运行记录", NbLog.list().size.toString() + " 条") {
            showLog()
        }
        row(
            "异常退出记录",
            "崩溃堆栈全文，可复制、分享或保存到你选择的目录",
            if (io.nekohasekai.sagernet.nobody.core.NbCrashReport.last(this) == null) "无记录" else "有记录",
        ) {
            runCatching { startActivity(Intent(this, BrowserCrashActivity::class.java)) }
                .onFailure { toast("打不开记录页面") }
        }
        button("刷新体检", danger = false) {
            measureCache()
            render()
        }
    }

    private fun showMemory() {
        NbSheet.showDetail(
            this,
            "内存与线程看板",
            "堆、原生内存、缓存与后台通道的实时读数",
            NbMem.report(),
            onCopy = {
                runCatching {
                    val clip = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clip.setPrimaryClip(android.content.ClipData.newPlainText("nobody-mem", NbMem.report().joinToString("\n")))
                    toast("已复制到剪贴板")
                }
            },
        )
    }

    private fun testTranslate() {
        toast("正在检测翻译通道")
        NbTask.io {
            val probes = BrowserTranslate.selfTest()
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                NbSheet.showDetail(
                    this,
                    "翻译通道自检",
                    "逐条测试当前网络下的可用性",
                    probes.map { (if (it.ok) "可用  " else "不可用  ") + it.name + "：" + it.detail },
                )
            }
        }
    }

    private fun showLog() {
        val text = NbLog.text(200)
        val box = android.widget.ScrollView(this)
        val view = android.widget.TextView(this)
        view.text = text
        view.textSize = 10.5f
        view.typeface = android.graphics.Typeface.MONOSPACE
        view.setTextColor(NbPalette.textSecondary(this))
        view.setPadding(28, 20, 28, 20)
        view.setTextIsSelectable(true)
        box.addView(view)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("最近日志")
            .setView(box)
            .setNeutralButton("清空日志") { _, _ ->
                NbLog.clear()
                render()
            }
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun restoreAutoOff() {
        val ids = NbSources.autoOffReasons()
        if (ids.isEmpty()) {
            toast("没有被自动关闭的源")
            return
        }
        for (id in ids) NbSources.clearAutoOff(id)
        toast("已恢复 " + ids.size + " 个源，下次同步会重新抓取")
        render()
    }

    private fun webViewVersion(): String {
        val ua = runCatching { WebSettings.getDefaultUserAgent(this) }.getOrNull().orEmpty()
        val start = ua.indexOf("Chrome/")
        if (start < 0) return "未知内核"
        val end = ua.indexOf(' ', start)
        return if (end < 0) ua.substring(start) else ua.substring(start, end)
    }

    private fun measureCache() {
        NbTask.io {
            val size = runCatching { dirSize(cacheDir) }.getOrDefault(0L)
            val text = formatSize(size)
            NbUi.postAlive(this) {
                cacheText = text
                if (!isFinishing) render()
            }
        }
    }

    private fun clearTemp() {
        NbTask.io {
            var removed = 0L
            runCatching {
                cacheDir.listFiles()?.forEach { file ->
                    if (file.isFile && (file.name.startsWith("nbimg_") || file.name.startsWith("scan_"))) {
                        removed += file.length()
                        file.delete()
                    }
                }
            }
            val size = runCatching { dirSize(cacheDir) }.getOrDefault(0L)
            NbUi.postAlive(this) {
                cacheText = formatSize(size)
                if (!isFinishing) {
                    render()
                    toast("已清理 " + formatSize(removed))
                }
            }
        }
    }

    private fun dirSize(dir: File): Long = NbFmt.dirSize(dir)

    private fun formatSize(bytes: Long): String = NbFmt.size(bytes)
}