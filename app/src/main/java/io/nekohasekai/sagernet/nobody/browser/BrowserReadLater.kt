package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import org.json.JSONArray
import java.io.File

object BrowserReadLater {

    private const val LIMIT = 200

    data class Item(val url: String, val title: String, val at: Long)

    fun list(): List<Item> {
        val raw = BrowserStore.readLater
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val items = ArrayList<Item>(array.length())
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                val url = obj.optString("url")
                if (url.isBlank()) continue
                items.add(Item(url, obj.optString("title"), obj.optLong("at")))
            }
            items
        }.getOrDefault(emptyList())
    }

    fun add(url: String, title: String): Boolean {
        if (url.isBlank() || url.startsWith("about:")) return false
        val items = list().toMutableList()
        if (items.any { it.url == url }) return false
        items.add(0, Item(url, title.ifBlank { url }, System.currentTimeMillis()))
        while (items.size > LIMIT) items.removeAt(items.size - 1)
        save(items)
        return true
    }

    fun remove(url: String) {
        val items = list().filterNot { it.url == url }
        save(items)
    }

    fun clear() {
        BrowserStore.readLater = ""
    }

    fun snapshotFile(context: Context, url: String): File {
        val dir = File(context.cacheDir, "nb_readlater")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, BrowserCache.sha1(url.toByteArray()) + ".html")
    }

    fun saveSnapshot(context: Context, url: String, html: String): Boolean {
        if (html.length < 200) return false
        return runCatching {
            snapshotFile(context, url).writeText(html)
            true
        }.getOrDefault(false)
    }

    fun hasSnapshot(context: Context, url: String): Boolean {
        val file = snapshotFile(context, url)
        return file.exists() && file.length() > 0L
    }

    fun readSnapshot(context: Context, url: String): String? =
        runCatching { snapshotFile(context, url).readText() }.getOrNull()

    fun dropSnapshot(context: Context, url: String) {
        runCatching { snapshotFile(context, url).delete() }
    }

    fun clearAllSnapshots(context: Context) {
        runCatching {
            File(context.cacheDir, "nb_readlater").listFiles()?.forEach { it.delete() }
        }
    }

    fun snapshotCount(context: Context): Int =
        File(context.cacheDir, "nb_readlater").listFiles { f -> f.name.endsWith(".html") }?.size ?: 0

    fun snapshotSize(context: Context): Long {
        val files = File(context.cacheDir, "nb_readlater").listFiles() ?: return 0L
        var total = 0L
        for (f in files) total += f.length()
        return total
    }

    fun buildSnapshotHtml(title: String, sourceUrl: String, text: String): String {
        val safeTitle = title.ifBlank { sourceUrl }
        val paragraphs = text.split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("") { "<p>" + escapeHtml(it) + "</p>" }
        return "<!doctype html><html lang=\"zh\"><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<title>" + escapeHtml(safeTitle) + "</title><style>" +
            "body{margin:0;padding:16px 16px 48px;background:#fff;color:#1b1b1b;" +
            "font:17px/1.75 -apple-system,system-ui,'Noto Sans SC',sans-serif}" +
            "h1{font-size:20px;line-height:1.45;margin:0 0 6px}" +
            ".meta{font-size:12px;color:#7a7a7a;margin:0 0 18px;word-break:break-all}" +
            "p{margin:0 0 14px;white-space:pre-wrap}" +
            ".tip{margin:24px 0 0;padding-top:14px;border-top:1px solid #eee;font-size:12px;color:#8a8a8a}" +
            "</style></head><body><h1>" + escapeHtml(safeTitle) + "</h1>" +
            "<p class=\"meta\">" + escapeHtml(sourceUrl) + "</p>" +
            paragraphs +
            "<p class=\"tip\">这是保存时的正文快照，离线也能看；网页后续更新不会同步到这里。</p>" +
            "</body></html>"
    }

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun save(items: List<Item>) {
        val array = JSONArray()
        for (item in items) {
            val obj = org.json.JSONObject()
            obj.put("url", item.url)
            obj.put("title", item.title)
            obj.put("at", item.at)
            array.put(obj)
        }
        BrowserStore.readLater = array.toString()
    }
}