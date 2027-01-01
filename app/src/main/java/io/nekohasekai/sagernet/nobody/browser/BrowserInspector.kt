package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserLimits

import java.util.Collections

data class SniffedResource(
    val url: String,
    val kind: String,
    val host: String,
    val at: Long,
)

object BrowserSniff {

    private val items = Collections.synchronizedList(ArrayList<SniffedResource>())

    private val imageExt = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "avif", "ico")
    private val mediaExt = setOf("mp4", "m3u8", "mpd", "webm", "mp3", "m4a", "aac", "flac", "ogg", "wav", "ts")
    private val docExt = setOf("pdf", "zip", "apk", "rar", "7z", "epub", "mobi", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt")

    fun kindOf(url: String, mime: String?): String {
        val clean = url.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('.', "").lowercase()
        if (ext in imageExt) return "图片"
        if (ext in mediaExt) return "媒体"
        if (ext in docExt) return "文件"
        if (clean.contains(".m3u8") || clean.contains(".mpd")) return "媒体"
        val type = mime?.lowercase() ?: ""
        if (type.startsWith("image/")) return "图片"
        if (type.startsWith("video/") || type.startsWith("audio/")) return "媒体"
        if (type.startsWith("application/pdf")) return "文件"
        return ""
    }

    fun record(url: String, mime: String? = null) {
        if (url.isBlank() || !url.startsWith("http")) return
        if (url.startsWith("data:") || url.startsWith("blob:")) return
        val kind = kindOf(url, mime)
        if (kind.isEmpty()) return
        val host = runCatching { android.net.Uri.parse(url).host ?: "" }.getOrElse { "" }
        if (host.isBlank()) return
        synchronized(items) {
            if (items.any { it.url == url }) return
            items.add(0, SniffedResource(url, kind, host, System.currentTimeMillis()))
            while (items.size > BrowserLimits.SNIFF) items.removeAt(items.size - 1)
        }
    }

    fun list(host: String = "", kind: String = ""): List<SniffedResource> = synchronized(items) {
        items.filter { (host.isBlank() || it.host == host) && (kind.isBlank() || it.kind == kind) }
    }

    fun hosts(): List<String> = synchronized(items) { items.map { it.host }.distinct() }

    fun clear() {
        synchronized(items) { items.clear() }
    }
}

data class ConsoleEntry(
    val level: String,
    val message: String,
    val source: String,
    val line: Int,
    val at: Long,
)

object BrowserConsole {

    private val items = Collections.synchronizedList(ArrayList<ConsoleEntry>())

    fun add(level: String, message: String, source: String, line: Int) {
        synchronized(items) {
            items.add(ConsoleEntry(level, message.take(2000), source, line, System.currentTimeMillis()))
            while (items.size > BrowserLimits.CONSOLE) items.removeAt(0)
        }
    }

    fun list(): List<ConsoleEntry> = synchronized(items) { ArrayList(items) }

    fun clear() {
        synchronized(items) { items.clear() }
    }

    fun dump(): String = list().joinToString("\n") { item ->
        "[" + item.level + "] " + item.source + ":" + item.line + "  " + item.message
    }
}