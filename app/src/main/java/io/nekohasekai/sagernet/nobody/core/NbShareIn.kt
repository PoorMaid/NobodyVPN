package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File

object NbShareIn {

    data class Result(
        val dir: File?,
        val focus: String,
        val copied: Int,
        val failed: Int,
        val note: String,
    )

    fun isShare(intent: Intent?): Boolean {
        val action = intent?.action ?: return false
        return action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE
    }

    fun urisOf(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val out = LinkedHashSet<Uri>()
        val action = intent.action
        if (action == Intent.ACTION_SEND) {
            intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { out.add(it) }
        } else if (action == Intent.ACTION_SEND_MULTIPLE) {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.forEach { out.add(it) }
        }
        val clip = intent.clipData
        if (clip != null) {
            for (index in 0 until clip.itemCount) {
                clip.getItemAt(index)?.uri?.let { out.add(it) }
            }
        }
        return out.toList()
    }

    fun intakeRoot(): File = File(Environment.getExternalStorageDirectory(), "Download/NobodyVPN/接收")

    fun pathOf(context: Context, uri: Uri): File? {
        if (uri.scheme == "file") {
            val path = uri.path ?: return null
            return File(path).takeIf { it.exists() }
        }
        if (uri.scheme != "content") return null
        val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        val file = fromDocumentId(id) ?: return null
        return file.takeIf { it.exists() }
    }

    private fun fromDocumentId(id: String): File? {
        if (!id.contains(':')) return null
        val volume = id.substringBefore(':')
        val rest = id.substringAfter(':')
        if (rest.isBlank()) return null
        if (volume == "raw") return File(rest)
        val base = when (volume) {
            "primary", "home" -> Environment.getExternalStorageDirectory()
            else -> File("/storage", volume)
        }
        if (!base.isDirectory) return null
        return File(base, rest)
    }

    fun displayName(context: Context, uri: Uri): String {
        var name: String? = null
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) name = cursor.getString(index)
                }
            }
        }
        val found = name
        if (!found.isNullOrBlank()) return found
        val tail = uri.lastPathSegment.orEmpty()
        if (tail.isBlank()) return "接收文件"
        return tail.substringAfterLast('/').ifBlank { "接收文件" }
    }

    fun receive(context: Context, uris: List<Uri>): Result {
        if (uris.isEmpty()) return Result(null, "", 0, 0, "没有可接收的内容")
        val root = intakeRoot()
        val ready = root.isDirectory || root.mkdirs()
        var copied = 0
        var failed = 0
        var anchor: File? = null
        for (uri in uris) {
            val direct = pathOf(context, uri)
            if (direct != null) {
                if (anchor == null) anchor = direct
                continue
            }
            if (!ready) {
                failed++
                continue
            }
            val file = copyIn(context, uri, root)
            if (file == null) {
                failed++
            } else {
                copied++
                if (anchor == null) anchor = file
            }
        }
        val target = anchor
        if (target == null) {
            return Result(null, "", copied, failed, "接收失败，来源不可读")
        }
        val dir = if (target.isDirectory) target else target.parentFile ?: root
        val focus = if (target.isDirectory) "" else target.name
        val parts = ArrayList<String>(3)
        parts.add("已定位到 " + dir.name.ifBlank { dir.absolutePath })
        if (copied > 0) parts.add("接收 " + copied + " 个文件到 接收 目录")
        if (failed > 0) parts.add("失败 " + failed + " 项")
        return Result(dir, focus, copied, failed, parts.joinToString(" · "))
    }

    private fun copyIn(context: Context, uri: Uri, dir: File): File? {
        val raw = displayName(context, uri)
        var file = File(dir, sanitize(raw))
        var index = 1
        while (file.exists() && index < 200) {
            val dot = raw.lastIndexOf('.')
            val base = if (dot > 0) raw.substring(0, dot) else raw
            val ext = if (dot > 0) raw.substring(dot) else ""
            file = File(dir, sanitize(base) + "(" + index + ")" + sanitize(ext))
            index++
        }
        return runCatching {
            val input = context.contentResolver.openInputStream(uri) ?: return@runCatching null
            input.use { source ->
                file.outputStream().use { output -> source.copyTo(output) }
            }
            if (file.length() <= 0L) {
                file.delete()
                null
            } else {
                file
            }
        }.getOrNull()
    }

    private fun sanitize(name: String): String {
        val bad = charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|', '\n', '\r')
        var text = name
        for (ch in bad) text = text.replace(ch.toString(), "_")
        if (text.isBlank()) text = "接收文件"
        return text.trim()
    }
}
