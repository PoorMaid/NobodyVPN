package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.InputStreamReader

object BrowserIntent {

    sealed class Target {
        data class Link(val url: String) : Target()
        data class HtmlFile(val uri: Uri, val name: String) : Target()
        data class HtmlInline(val base: String, val doc: String, val name: String) : Target()
    }

    private const val MAX_BYTES = 6 * 1024 * 1024
    private val HTML_EXT = listOf("html", "htm", "xhtml", "shtml", "mht", "mhtml")

    fun resolve(context: Context, intent: Intent?): Target? {
        if (intent == null) return null
        val action = intent.action ?: return textTarget(intent.getStringExtra(Intent.EXTRA_TEXT))
        when (action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return textTarget(intent.getStringExtra(Intent.EXTRA_TEXT))
                return uriTarget(context, uri)
            }
            Intent.ACTION_SEND -> {
                val stream = streamOf(intent)
                if (stream != null) {
                    val direct = uriTarget(context, stream)
                    if (direct != null) return direct
                }
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
                return textTarget(text)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                if (!list.isNullOrEmpty()) {
                    for (uri in list) {
                        val one = uriTarget(context, uri)
                        if (one != null) return one
                    }
                }
                return textTarget(intent.getStringExtra(Intent.EXTRA_TEXT))
            }
        }
        return textTarget(intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    private fun streamOf(intent: Intent): Uri? {
        val raw = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (raw != null) return raw
        val clip = intent.clipData ?: return null
        for (i in 0 until clip.itemCount) {
            val uri = clip.getItemAt(i).uri
            if (uri != null) return uri
        }
        return null
    }

    private fun uriTarget(context: Context, uri: Uri): Target? {
        val scheme = uri.scheme.orEmpty().lowercase()
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        if (scheme == "http" || scheme == "https") return Target.Link(uri.toString())
        if (mime == "text/html" || mime == "application/xhtml+xml" || mime == "application/xhtml") {
            return Target.HtmlFile(uri, nameOf(uri))
        }
        if (HTML_EXT.contains(extensionOf(uri))) return Target.HtmlFile(uri, nameOf(uri))
        if (mime.startsWith("text/")) {
            val text = readText(context, uri)
            if (text != null) return textTarget(text) ?: Target.HtmlInline(uri.toString(), text, nameOf(uri))
            return null
        }
        if ((scheme == "file" || scheme == "content") && (mime.isBlank() || mime.startsWith("text/"))) {
            return Target.HtmlFile(uri, nameOf(uri))
        }
        return null
    }

    private fun textTarget(raw: String?): Target? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (looksHtml(text)) return Target.HtmlInline("", text, "分享的页面")
        val first = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val candidate = if (first.length in 4..2048) first else text
        if (candidate.startsWith("http://") || candidate.startsWith("https://")) return Target.Link(candidate)
        if (candidate.startsWith("www.") || looksDomain(candidate)) return Target.Link("https://" + candidate)
        return Target.Link(BrowserUrl.normalize(candidate, BrowserStore.engine()).url)
    }

    fun looksHtml(text: String): Boolean {
        val head = text.take(2048).lowercase()
        return head.contains("<html") || head.contains("<!doctype html") || head.contains("<body") ||
            (head.contains("<div") && head.contains("</")) || head.contains("<meta charset")
    }

    private fun looksDomain(text: String): Boolean {
        if (text.contains(' ')) return false
        val host = text.substringBefore('/').substringBefore('?').substringBefore('#')
        if (!host.contains('.')) return false
        val tail = host.substringAfterLast('.').lowercase()
        return tail.length in 2..6 && tail.all { it.isLetter() }
    }

    private fun extensionOf(uri: Uri): String {
        val name = nameOf(uri).lowercase()
        return if (name.contains('.')) name.substringAfterLast('.') else ""
    }

    private fun nameOf(uri: Uri): String {
        val path = uri.lastPathSegment.orEmpty()
        return if (path.isBlank()) "分享的页面" else path.substringAfterLast('/')
    }

    fun readText(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            InputStreamReader(input, Charsets.UTF_8).use { reader ->
                val buffer = CharArray(8192)
                val builder = StringBuilder()
                var total = 0
                while (true) {
                    val read = reader.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_BYTES) break
                    builder.append(buffer, 0, read)
                }
                builder.toString()
            }
        }
    }.getOrNull()
}