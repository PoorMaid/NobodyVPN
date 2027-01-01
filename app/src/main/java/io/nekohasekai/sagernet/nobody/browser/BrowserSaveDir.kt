package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import java.io.File

object BrowserSaveDir {

    fun pickedUri(): Uri? {
        val raw = BrowserStore.downloadTreeUri
        if (raw.isBlank()) return null
        return runCatching { Uri.parse(raw) }.getOrNull()
    }

    fun takePermission(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    fun describe(context: Context): String {
        val uri = pickedUri() ?: return ""
        return runCatching {
            val dir = DocumentsContract.buildDocumentUriUsingTree(
                uri,
                DocumentsContract.getTreeDocumentId(uri),
            )
            context.contentResolver.query(
                dir,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else ""
            }.orEmpty()
        }.getOrDefault("")
    }

    fun deliver(context: Context, file: File): String? {
        if (!BrowserStore.askSavePath) return null
        val uri = pickedUri() ?: return null
        if (!file.exists() || file.length() <= 0L) return null
        val mime = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
        val target = runCatching {
            val dir = DocumentsContract.buildDocumentUriUsingTree(
                uri,
                DocumentsContract.getTreeDocumentId(uri),
            )
            DocumentsContract.createDocument(context.contentResolver, dir, mime, file.name)
        }.getOrNull() ?: return null
        val ok = runCatching {
            context.contentResolver.openOutputStream(target)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
                true
            } ?: false
        }.getOrDefault(false)
        if (!ok) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
            return null
        }
        return runCatching {
            context.contentResolver.query(
                target,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else file.name }
        }.getOrDefault(file.name)
    }
}