package io.nekohasekai.sagernet.nobody.browser

import android.content.ComponentCallbacks2
import android.content.Intent
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbFmt
import io.nekohasekai.sagernet.nobody.core.NbMem
import io.nekohasekai.sagernet.nobody.core.NbMemStats
import io.nekohasekai.sagernet.nobody.core.NbStorage
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.data.BrowserStore

class BrowserRuntimeActivity : BrowserPageActivity() {

    override val pageTitle = "运行状态"

    override fun onPageCreate() {
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        pageBody.removeAllViews()
        memoryBlock()
        threadBlock()
        browserBlock()
        downloadBlock()
        actionBlock()
    }

    private fun memoryBlock() {
        val ram = runCatching { NbMemStats.ram() }.getOrNull()
        val self = runCatching { NbMemStats.selfProc(this, ram ?: ramFallback()) }.getOrNull()
        section("内存", "本进程与整机的实时占用，数值来自系统口径")
        val card1 = card()
        NbB.row(card1, "Java 堆", "虚拟机内对象占用，达到上限会卡顿", NbMem.heapUsedText() + " · " + NbMem.heapPercent() + "%", null)
        NbB.row(card1, "原生内存", "图形与解码等底层分配", NbMem.nativeText(), null)
        if (self != null) {
            NbB.row(card1, "本进程 PSS", "包含所有页面与后台线程的实际占用", NbFmt.size(self.pss), null)
            NbB.row(card1, "本进程 RSS", "包含共享库的驻留大小", NbFmt.size(self.rss), null)
        }
        if (ram != null) {
            val card2 = card()
            NbB.row(card2, "整机内存", "全部物理内存与当前可用", NbFmt.size(ram.used) + " / " + NbFmt.size(ram.total), null)
            NbB.row(card2, "可用内存", "系统可立即分配的内存", NbFmt.size(ram.available), null)
            if (ram.swapTotal > 0L) {
                NbB.row(card2, "交换区", "内存吃紧时会压到交换区", NbFmt.size(ram.swapUsed) + " / " + NbFmt.size(ram.swapTotal), null)
            }
            NbB.row(card2, "内存压力", "低内存标记触发时系统会杀后台", if (ram.low) "偏低" else "正常", null)
        }
        val names = NbMem.cacheNames()
        row("已登记缓存", "这些缓存可以在内存紧张时被回收", if (names.isEmpty()) "无" else names.size.toString() + " 组")
    }

    private fun ramFallback(): NbMemStats.Ram {
        val activity = getSystemService(android.app.ActivityManager::class.java)
        val info = android.app.ActivityManager.MemoryInfo()
        activity?.getMemoryInfo(info)
        return NbMemStats.Ram(
            info.totalMem,
            info.availMem,
            info.availMem,
            0L,
            0L,
            0L,
            info.threshold,
            info.lowMemory,
        )
    }

    private fun threadBlock() {
        section("线程与任务", "后台线程与任务池的实时状态")
        val card = card()
        NbB.row(card, "存活线程", "本进程当前线程数", NbMem.threadCount().toString() + " 个", null)
        NbB.row(card, "后台任务池", "轻任务、重任务与规则任务分开排队", NbTask.snapshot(), null)
        NbB.row(card, "协程调度", "统一收口的调度器，异常会进事件日志", "已启用", null)
    }

    private fun browserBlock() {
        section("浏览器与 AI", "页面内核、AI 通道与权限状态")
        val card = card()
        val alive = DevtoolsAgent.web() != null
        NbB.row(card, "页面内核", "WebView 是否在运行", if (alive) "运行中" else "未加载", null)
        NbB.row(card, "多进程渲染", "渲染进程独立，崩溃不会带走主进程", "已开启", null)
        NbB.row(card, "AI 通道", "密钥通道优先，其次内置网页通道", BrowserAi.channelName(), null)
        NbB.row(card, "内置通道页面", "内置通道的隐藏网页状态", if (BrowserAiWeb.isReady()) "已加载" else "未启动", null)
        NbB.row(card, "AI 工具", "AI 可调用的工具数量", BrowserAiTools.tools.size.toString() + " 个", null)
        NbB.row(card, "AI 权限", "当前放开范围", if (BrowserStore.aiFullPower) "全部放开" else "按分项控制", null)
    }

    private fun downloadBlock() {
        section("下载与存储", "任务队列与本机占用")
        val tasks = runCatching { NbDownloader.tasks() }.getOrDefault(emptyList())
        val running = tasks.count { it.status == NbDownloader.RUNNING }
        val done = tasks.count { it.status == NbDownloader.DONE }
        val failed = tasks.count { it.status == NbDownloader.FAILED }
        val card = card()
        NbB.row(card, "下载任务", "进行中 / 已完成 / 失败", running.toString() + " / " + done + " / " + failed, null)
        val dl = runCatching { NbDownloader.dir(this) }.getOrNull()
        if (dl != null) {
            NbB.row(card, "下载目录", dl.absolutePath, NbFmt.size(NbStorage.folderSize(dl)), null)
        }
        val cache = cacheDir
        NbB.row(card, "缓存目录", "网页临时文件与图片缓存", NbFmt.size(NbStorage.folderSize(cache)), null)
        NbB.row(card, "剩余空间", "应用数据所在分区", NbFmt.size(NbStorage.free(filesDir)), null)
    }

    private fun actionBlock() {
        section("操作", "清理与诊断")
        button("回收内存") {
            val before = NbMem.heapUsed()
            NbMem.release(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
            val after = NbMem.heapUsed()
            val saved = (before - after).coerceAtLeast(0L)
            toast("已回收 " + NbFmt.size(saved) + "，当前堆 " + NbMem.heapUsedText())
            render()
        }
        button("清理网页缓存") {
            NbUi.post {
                runCatching { android.webkit.WebView(this).clearCache(true) }
            }
            NbMem.release(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
            toast("已清理网页缓存")
            render()
        }
        button("打开进程明细") {
            startActivity(Intent(this, BrowserMemoryActivity::class.java))
        }
        button("复制诊断摘要") {
            val text = NbMem.report().joinToString("\n")
            val manager = getSystemService(android.content.ClipboardManager::class.java)
            manager?.setPrimaryClip(android.content.ClipData.newPlainText("诊断摘要", text))
            toast("已复制诊断摘要")
        }
        hint("这里只展示口径明确的数据：堆、原生、PSS、RSS、线程与队列，不估算、不猜测。")
    }
}
