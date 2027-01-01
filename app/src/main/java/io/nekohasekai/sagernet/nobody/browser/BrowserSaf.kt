package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserFs

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File

object BrowserSaf {

    data class Node(
        val docId: String,
        val name: String,
        val folder: Boolean,
        val size: Long,
        val time: Long,
        val uri: String,
    )

    fun trees(context: Context): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for (uri in BrowserStore.fsTrees()) {
            val name = nameOf(context, uri)
            out.add(uri to name)
        }
        return out
    }

    fun nameOf(context: Context, treeUri: String): String {
        val uri = runCatching { Uri.parse(treeUri) }.getOrNull() ?: return treeUri
        return runCatching {
            val doc = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
            query(context, doc)?.name ?: treeUri
        }.getOrDefault(treeUri)
    }

    fun add(context: Context, treeUri: Uri): Boolean {
        val ok = runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            true
        }.getOrDefault(false)
        if (!ok) return false
        val list = BrowserStore.fsTrees().toMutableList()
        val text = treeUri.toString()
        if (!list.contains(text)) list.add(0, text)
        BrowserStore.saveFsTrees(list)
        return true
    }

    fun remove(context: Context, treeUri: String) {
        val list = BrowserStore.fsTrees().filter { it != treeUri }
        BrowserStore.saveFsTrees(list)
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(treeUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    fun rootDocId(treeUri: String): String? = runCatching {
        DocumentsContract.getTreeDocumentId(Uri.parse(treeUri))
    }.getOrNull()

    fun docUri(treeUri: String, docId: String): Uri = runCatching {
        DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUri), docId)
    }.getOrElse { Uri.parse(treeUri) }

    private data class Doc(
        val name: String,
        val mime: String,
        val size: Long,
        val time: Long,
    )

    private fun query(context: Context, docUri: Uri): Doc? = runCatching {
        context.contentResolver.query(
            docUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            Doc(
                name = cursor.getString(0).orEmpty(),
                mime = cursor.getString(1).orEmpty(),
                size = cursor.getLong(2),
                time = cursor.getLong(3),
            )
        }
    }.getOrNull()

    fun listDir(context: Context, treeUri: String, parentDocId: String): List<Node> {
        val childrenUri = runCatching {
            DocumentsContract.buildChildDocumentsUriUsingTree(Uri.parse(treeUri), parentDocId)
        }.getOrNull() ?: return emptyList()
        val out = ArrayList<Node>()
        runCatching {
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0).orEmpty()
                    val name = cursor.getString(1).orEmpty()
                    val mime = cursor.getString(2).orEmpty()
                    val size = cursor.getLong(3)
                    val time = cursor.getLong(4)
                    if (id.isBlank() || name.isBlank()) continue
                    val folder = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    out.add(
                        Node(
                            docId = id,
                            name = name,
                            folder = folder,
                            size = if (folder) 0L else size,
                            time = time,
                            uri = docUri(treeUri, id).toString(),
                        ),
                    )
                }
            }
        }
        out.sortWith(compareByDescending<Node> { it.folder }.thenBy { it.name.lowercase() })
        return out
    }

    fun entries(context: Context, treeUri: String, parentDocId: String, showHidden: Boolean, queryText: String): List<BrowserFs.Entry> {
        val keyword = queryText.trim().lowercase()
        val nodes = listDir(context, treeUri, parentDocId)
        val out = ArrayList<BrowserFs.Entry>(nodes.size)
        for (node in nodes) {
            if (!showHidden && node.name.startsWith(".")) continue
            if (keyword.isNotEmpty() && !node.name.lowercase().contains(keyword)) continue
            out.add(
                BrowserFs.Entry(
                    file = fileOf(node.docId) ?: File(node.name),
                    name = node.name,
                    folder = node.folder,
                    size = node.size,
                    time = node.time,
                    kind = BrowserFs.kindOf(node.name, node.folder),
                    docUri = node.uri,
                ),
            )
        }
        return out
    }

    fun fileOf(docId: String): File? {
        val volume = docId.substringBefore(':', "")
        val rest = docId.substringAfter(':', "")
        if (volume.isBlank() || rest.isBlank()) return null
        val root = when {
            volume.equals("primary", true) -> Environment.getExternalStorageDirectory()
            volume.equals("home", true) -> null
            else -> File("/storage", volume)
        } ?: return null
        val target = File(root, rest)
        return if (root.exists()) target else null
    }

    fun createFolder(context: Context, treeUri: String, parentDocId: String, name: String): Boolean = runCatching {
        val parent = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUri), parentDocId)
        DocumentsContract.createDocument(
            context.contentResolver,
            parent,
            DocumentsContract.Document.MIME_TYPE_DIR,
            name,
        ) != null
    }.getOrDefault(false)

    fun createFile(context: Context, treeUri: String, parentDocId: String, name: String, mime: String): Boolean = runCatching {
        val parent = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUri), parentDocId)
        DocumentsContract.createDocument(context.contentResolver, parent, mime, name) != null
    }.getOrDefault(false)

    fun delete(context: Context, nodeUri: String): Boolean = runCatching {
        DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(nodeUri))
    }.getOrDefault(false)

    fun rename(context: Context, nodeUri: String, name: String): Boolean = runCatching {
        DocumentsContract.renameDocument(context.contentResolver, Uri.parse(nodeUri), name) != null
    }.getOrDefault(false)

    fun readText(context: Context, nodeUri: String, limit: Long = 4L * 1024L * 1024L): String? = runCatching {
        context.contentResolver.openInputStream(Uri.parse(nodeUri))?.use { input ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            var total = 0L
            while (total < limit) {
                val count = input.read(chunk)
                if (count <= 0) break
                buffer.write(chunk, 0, count)
                total += count
            }
            String(buffer.toByteArray(), Charsets.UTF_8)
        }
    }.getOrNull()

    fun writeText(context: Context, nodeUri: String, text: String): Boolean = runCatching {
        context.contentResolver.openOutputStream(Uri.parse(nodeUri), "wt")?.use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
        }
        true
    }.getOrDefault(false)

    fun copyToFile(context: Context, nodeUri: String, target: File): Boolean = runCatching {
        target.parentFile?.mkdirs()
        context.contentResolver.openInputStream(Uri.parse(nodeUri))?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        target.exists() && target.length() > 0L
    }.getOrDefault(false)

    fun copyFromFile(context: Context, treeUri: String, parentDocId: String, source: File): Boolean = runCatching {
        val mime = BrowserFs.mimeOf(BrowserFs.kindOf(source.name, source.isDirectory))
        val parent = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUri), parentDocId)
        val target = DocumentsContract.createDocument(
            context.contentResolver,
            parent,
            if (source.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else mime,
            source.name,
        ) ?: return@runCatching false
        if (source.isFile) {
            context.contentResolver.openOutputStream(target)?.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
            }
        }
        true
    }.getOrDefault(false)

    fun cacheCopy(context: Context, nodeUri: String, name: String): File? = runCatching {
        val dir = File(context.cacheDir, "saf")
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, name)
        if (copyToFile(context, nodeUri, target)) target else null
    }.getOrNull()

    fun siblingName(treeUri: String, parentDocId: String, current: String): String = current

    fun displayPath(treeUri: String, docId: String): String {
        val file = fileOf(docId)
        if (file != null) return file.absolutePath
        val rest = docId.substringAfter(':', docId)
        return "content://" + rest
    }
}
