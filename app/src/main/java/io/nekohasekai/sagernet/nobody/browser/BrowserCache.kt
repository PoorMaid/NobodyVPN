package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore
import android.content.Context
import java.io.File
import java.security.MessageDigest

object BrowserCache {

    private const val MAX_ITEM = 3 * 1024 * 1024
    private const val STATS = "nb_preview_stats"

    class Entry(
        val file: File,
        val mime: String,
        val encoding: String,
        val at: Long,
        val digest: String,
        val etag: String,
    )

    fun root(context: Context): File {
        val dir = File(context.cacheDir, "nb_preview")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun enabled(): Boolean = BrowserStore.previewCache

    fun limitBytes(): Long = BrowserStore.previewLimitMb.coerceIn(8, 512) * 1024L * 1024L

    fun name(url: String): String = sha1(url.toByteArray())

    fun sha1(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-1")
        val out = md.digest(bytes)
        val sb = StringBuilder(out.size * 2)
        for (b in out) {
            val v = b.toInt() and 0xFF
            if (v < 16) sb.append('0')
            sb.append(Integer.toHexString(v))
        }
        return sb.toString()
    }

    fun keyOf(url: String): String = name(normalize(url))

    fun normalize(url: String): String {
        val cut = url.trim().substringBefore('#')
        return if (cut.endsWith("/") && cut.length > 8) cut.removeSuffix("/") else cut
    }

    fun lookup(context: Context, url: String): Entry? {
        val safe = normalize(url)
        val key = name(safe)
        val body = File(root(context), key + ".bin")
        val meta = File(root(context), key + ".meta")
        if (!body.exists() || !meta.exists() || body.length() <= 0L) return null
        val parts = runCatching { meta.readText().split('\n') }.getOrNull() ?: return null
        if (parts.size < 6) {
            body.delete()
            meta.delete()
            return null
        }
        if (normalize(parts[0]) != safe) {
            body.delete()
            meta.delete()
            return null
        }
        val mime = parts[1].ifBlank { "application/octet-stream" }
        val encoding = parts[2].ifBlank { "utf-8" }
        val at = parts[3].toLongOrNull() ?: 0L
        val digest = parts[4]
        val etag = parts[5]
        return Entry(body, mime, encoding, at, digest, etag)
    }

    fun store(
        context: Context,
        url: String,
        mime: String,
        encoding: String,
        bytes: ByteArray,
        etag: String,
    ): Boolean {
        if (bytes.isEmpty() || bytes.size > MAX_ITEM) return false
        return runCatching {
            val safe = normalize(url)
            if (safe.isBlank()) return false
            val key = name(safe)
            val dir = root(context)
            val digest = sha1(bytes)
            val body = File(dir, key + ".bin")
            val meta = File(dir, key + ".meta")
            body.writeBytes(bytes)
            meta.writeText(
                listOf(
                    safe,
                    mime.ifBlank { "application/octet-stream" },
                    encoding.ifBlank { "utf-8" },
                    System.currentTimeMillis().toString(),
                    digest,
                    etag.replace('\n', ' '),
                ).joinToString("\n"),
            )
            val total = size(context)
            if (total > limitBytes()) trim(context)
            true
        }.getOrDefault(false)
    }

    fun size(context: Context): Long {
        val files = root(context).listFiles() ?: return 0L
        var total = 0L
        for (f in files) total += f.length()
        return total
    }

    fun count(context: Context): Int = root(context).listFiles { f -> f.name.endsWith(".bin") }?.size ?: 0

    fun clear(context: Context) {
        runCatching {
            root(context).listFiles()?.forEach { it.delete() }
            prefs(context).edit().clear().apply()
        }
    }

    private fun trim(context: Context) {
        val dir = root(context)
        val metas = dir.listFiles { f -> f.name.endsWith(".meta") } ?: return
        val sorted = metas.sortedBy { it.lastModified() }
        for (meta in sorted) {
            if (size(context) <= limitBytes()) return
            val bin = File(dir, meta.name.removeSuffix(".meta") + ".bin")
            bin.delete()
            meta.delete()
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(STATS, Context.MODE_PRIVATE)

    fun recordHit(context: Context, bytes: Long) {
        val p = prefs(context)
        p.edit()
            .putInt("hits", p.getInt("hits", 0) + 1)
            .putLong("bytes", p.getLong("bytes", 0L) + bytes)
            .putLong("last", System.currentTimeMillis())
            .apply()
    }

    fun hits(context: Context): Int = prefs(context).getInt("hits", 0)

    fun savedBytes(context: Context): Long = prefs(context).getLong("bytes", 0L)

    fun lastHit(context: Context): Long = prefs(context).getLong("last", 0L)

    fun changed(context: Context, url: String, body: ByteArray): Boolean {
        val entry = lookup(context, url) ?: return true
        return entry.digest != sha1(body)
    }
}