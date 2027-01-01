package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.content.Intent
import android.net.Uri

object BrowserOpen {

    fun media(context: Context, url: String, mime: String): Boolean {
        if (url.isBlank()) return false
        val type = mime.ifBlank { guessMime(url) }
        val pkg = BrowserStore.externalPlayerPkg
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(url), type)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val sent = if (pkg.isNotBlank() && BrowserApps.installed(context, pkg)) {
            runCatching {
                start(context, Intent(intent).setPackage(pkg))
                true
            }.getOrDefault(false)
        } else {
            false
        }
        if (sent) return true
        return runCatching {
            start(context, Intent.createChooser(intent, "选择播放器"))
            true
        }.getOrDefault(false)
    }

    fun other(context: Context, url: String, mime: String): Boolean {
        if (url.isBlank()) return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(url), mime.ifBlank { guessMime(url) })
        }
        return runCatching {
            start(context, Intent.createChooser(intent, "用其他应用打开"))
            true
        }.getOrDefault(false)
    }

    private fun start(context: Context, intent: Intent) {
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun guessMime(url: String): String {
        val clean = url.lowercase().substringBefore('?')
        return when {
            clean.endsWith(".mp4") -> "video/mp4"
            clean.endsWith(".m3u8") -> "application/x-mpegURL"
            clean.endsWith(".webm") -> "video/webm"
            clean.endsWith(".mkv") -> "video/x-matroska"
            clean.endsWith(".mp3") -> "audio/mpeg"
            clean.endsWith(".m4a") -> "audio/mp4"
            clean.endsWith(".jpg") || clean.endsWith(".jpeg") -> "image/jpeg"
            clean.endsWith(".png") -> "image/png"
            clean.endsWith(".gif") -> "image/gif"
            clean.endsWith(".webp") -> "image/webp"
            clean.endsWith(".pdf") -> "application/pdf"
            clean.endsWith(".zip") -> "application/zip"
            clean.endsWith(".apk") -> "application/vnd.android.package-archive"
            else -> "application/octet-stream"
        }
    }
}