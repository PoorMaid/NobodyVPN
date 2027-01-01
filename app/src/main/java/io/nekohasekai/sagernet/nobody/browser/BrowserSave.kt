package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserPaths

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

object BrowserSave {

    fun bytes(context: Context, name: String, mime: String, data: ByteArray): String {
        val safe = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "nobody.bin" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues()
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, safe)
                values.put(MediaStore.MediaColumns.MIME_TYPE, mime.ifBlank { "application/octet-stream" })
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(data) }
                    return safe
                }
            }
        }
        val dir = BrowserPaths.downloadRoot(context)
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, safe)
        target.writeBytes(data)
        return target.absolutePath
    }

    fun text(context: Context, name: String, mime: String, content: String): String =
        bytes(context, name, if (mime.isBlank()) "text/plain" else mime, content.toByteArray())

    fun unique(context: Context, name: String): String {
        val dir = BrowserPaths.downloadRoot(context)
        val base = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "nobody.bin" }
        if (!File(dir, base).exists()) return base
        val dot = base.lastIndexOf('.')
        val stem = if (dot > 0) base.substring(0, dot) else base
        val ext = if (dot > 0) base.substring(dot) else ""
        var index = 1
        while (index < 999) {
            val candidate = stem + "(" + index + ")" + ext
            if (!File(dir, candidate).exists()) return candidate
            index++
        }
        return stem + "_" + System.currentTimeMillis() + ext
    }
}
