package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserDefaults

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.os.Build
import android.webkit.WebView
import io.nekohasekai.sagernet.nobody.NbAppRoute
import io.nekohasekai.sagernet.nobody.core.NbLog
import io.nekohasekai.sagernet.nobody.core.NbTask
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import io.nekohasekai.sagernet.nobody.core.NbErr

object BrowserDiag {

    private fun versionName(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        (info.versionName ?: "?") + " (" + (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()) + ")"
    }.getOrDefault("?")

    private fun webViewLine(): String = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            WebView.getCurrentWebViewPackage()?.let { it.packageName + " " + it.versionName }
        } else {
            null
        }
    }.getOrNull() ?: "未知"

    fun snapshot(context: Context): String {
        val builder = StringBuilder()
        builder.append("NobodyVPN 浏览器诊断\n")
        builder.append("时间: ").append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())).append('\n')
        builder.append("版本: ").append(versionName(context)).append('\n')
        builder.append("设备: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        builder.append("系统: Android ").append(Build.VERSION.RELEASE).append(" / API ").append(Build.VERSION.SDK_INT).append('\n')
        builder.append("ABI: ").append(Build.SUPPORTED_ABIS.joinToString(",")).append('\n')
        builder.append("WebView: ").append(webViewLine()).append('\n')
        builder.append("线程: ").append(runCatching { NbTask.snapshot() }.getOrDefault("-")).append('\n')
        builder.append("路由: ").append(runCatching { NbAppRoute.summary() }.getOrDefault("-")).append('\n')
        builder.append('\n').append("[开关快照]\n")
        builder.append("搜索引擎=").append(BrowserStore.currentEngineId.ifBlank { BrowserDefaults.DEFAULT_ENGINE }).append('\n')
        builder.append("广告拦截=").append(BrowserStore.adBlock).append(" 无图=").append(BrowserStore.noImage).append('\n')
        builder.append("HTTPS优先=").append(BrowserStore.httpsOnly).append(" 第三方Cookie=").append(BrowserStore.thirdPartyCookie).append('\n')
        builder.append("隐私模式=").append(BrowserStore.privacy).append(" 隐身保持=").append(BrowserStore.keepIncognito).append('\n')
        builder.append("UA=").append(BrowserStore.uaId).append(" 强制缩放=").append(BrowserStore.forceZoom).append('\n')
        builder.append("翻译目标=").append(BrowserStore.translateTo).append(" 持续翻译=").append(BrowserStore.translateLive).append('\n')
        builder.append("AI提供方=").append(BrowserStore.aiProvider).append(" 内置通道=").append(BrowserStore.aiWebEnabled)
            .append(" 允许改页面=").append(BrowserStore.aiAllowDom).append('\n')
        builder.append("手势=").append(BrowserStore.gestureEnabled)
            .append(" 左=").append(BrowserStore.gestureLeftWidth).append("dp/").append(BrowserStore.gestureLeftAction)
            .append(" 右=").append(BrowserStore.gestureRightWidth).append("dp/").append(BrowserStore.gestureRightAction).append('\n')
        builder.append("标签=").append(BrowserStore.tabs().size).append(" 最近关闭=").append(BrowserRecent.size()).append('\n')
        builder.append("最近访问=").append(BrowserStore.lastVisit).append('\n')
        builder.append('\n').append("[最近日志]\n").append(NbLog.text())
        return builder.toString()
    }

    fun export(context: Context, onDone: (File?) -> Unit) {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "diag")
        val target = File(dir, "nobody-diag-" + System.currentTimeMillis() + ".zip")
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            ZipOutputStream(target.outputStream().buffered()).use { zip ->
                zip.putNextEntry(ZipEntry("diag.txt"))
                zip.write(snapshot(context).toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("log.txt"))
                zip.write(NbLog.text().toByteArray())
                zip.closeEntry()
            }
            NbLog.add("diag", "导出成功 " + target.name + " " + target.length() + "B")
            onDone(target)
        }.onFailure {
            NbLog.add("diag", "导出失败 " + NbErr.text(it))
            onDone(null)
        }
    }
}