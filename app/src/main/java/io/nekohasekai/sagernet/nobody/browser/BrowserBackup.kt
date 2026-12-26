package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.webkit.CookieManager
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object BrowserBackup {

    const val DATA_HISTORY = "history"
    const val DATA_BOOKMARKS = "bookmarks"
    const val DATA_QUICK = "quick"
    const val DATA_SETTINGS = "settings"
    const val DATA_SCRIPTS = "scripts"
    const val DATA_COOKIES = "cookies"
    const val DATA_CACHE = "cache"
    const val DATA_DEVICE = "device"

    val allKinds = listOf(
        DATA_HISTORY, DATA_BOOKMARKS, DATA_QUICK, DATA_SETTINGS,
        DATA_SCRIPTS, DATA_COOKIES, DATA_CACHE, DATA_DEVICE,
    )

    fun label(kind: String): String = when (kind) {
        DATA_HISTORY -> "历史记录"
        DATA_BOOKMARKS -> "网页收藏"
        DATA_QUICK -> "主页快捷栏"
        DATA_SETTINGS -> "浏览器设置"
        DATA_SCRIPTS -> "用户脚本"
        DATA_COOKIES -> "网站 Cookie"
        DATA_CACHE -> "网页缓存"
        DATA_DEVICE -> "设备信息 / 浏览器标识"
        else -> kind
    }

    data class CookieEntry(val url: String, val value: String)

    fun export(context: Context, target: File, kinds: Set<String>): Int {
        val gson = Gson()
        var count = 0
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            fun put(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
                count++
            }
            if (DATA_HISTORY in kinds) put("history.json", gson.toJson(BrowserStore.history()))
            if (DATA_BOOKMARKS in kinds) {
                put("bookmarks.json", gson.toJson(BrowserStore.bookmarks()))
                put("groups.json", gson.toJson(BrowserStore.groups()))
            }
            if (DATA_QUICK in kinds) put("quick.json", gson.toJson(BrowserStore.quick()))
            if (DATA_SETTINGS in kinds) put("settings.json", gson.toJson(BrowserStore.snapshot()))
            if (DATA_DEVICE in kinds) {
                put("device.json", gson.toJson(mapOf(
                    "ua" to BrowserStore.uaId,
                    "uaCustom" to BrowserStore.uaCustom,
                )))
            }
            if (DATA_SCRIPTS in kinds) put("scripts.json", gson.toJson(ScriptStore.list()))
            if (DATA_COOKIES in kinds) {
                val urls = LinkedHashSet<String>()
                BrowserStore.history().forEach { urls.add(it.url) }
                BrowserStore.bookmarks().forEach { urls.add(it.url) }
                BrowserStore.quick().forEach { urls.add(it.url) }
                val cookies = ArrayList<CookieEntry>()
                val manager = CookieManager.getInstance()
                for (url in urls) {
                    if (!url.startsWith("http")) continue
                    val value = runCatching { manager.getCookie(url) }.getOrNull()
                    if (!value.isNullOrBlank()) cookies.add(CookieEntry(url, value))
                }
                put("cookies.json", gson.toJson(cookies))
            }
            if (DATA_CACHE in kinds) {
                val cacheDir = File(context.cacheDir, "WebView")
                if (cacheDir.exists()) addDir(zip, cacheDir, "cache/WebView", null)
                val codeCache = File(context.cacheDir, "WebViewCodeCache")
                if (codeCache.exists()) addDir(zip, codeCache, "cache/WebViewCodeCache", null)
            }
            zip.putNextEntry(ZipEntry("meta.json"))
            zip.write(gson.toJson(mapOf(
                "version" to 1,
                "at" to System.currentTimeMillis(),
                "kinds" to kinds.toList(),
            )).toByteArray())
            zip.closeEntry()
        }
        return count
    }

    private fun addDir(zip: ZipOutputStream, dir: File, prefix: String, filter: ((File) -> Boolean)?) {
        val files = dir.listFiles() ?: return
        for (file in files) {
            if (filter != null && !filter(file)) continue
            val path = "$prefix/${file.name}"
            if (file.isDirectory) {
                addDir(zip, file, path, filter)
            } else {
                runCatching {
                    zip.putNextEntry(ZipEntry(path))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    data class ImportResult(
        val history: Int = 0,
        val bookmarks: Int = 0,
        val cookies: Int = 0,
        val scripts: Int = 0,
        val cache: Boolean = false,
        val settings: Boolean = false,
    )

    fun import(context: Context, source: File, kinds: Set<String>, overwrite: Boolean): ImportResult {
        val gson = Gson()
        var history = 0
        var bookmarks = 0
        var cookies = 0
        var scripts = 0
        var cache = false
        var settings = false
        val entries = HashMap<String, String>()
        ZipInputStream(source.inputStream().buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name.startsWith("cache/")) {
                    if (DATA_CACHE in kinds) {
                        val relative = name.removePrefix("cache/")
                        val out = File(context.cacheDir, relative)
                        out.parentFile?.mkdirs()
                        runCatching { out.outputStream().use { zip.copyTo(it) } }
                        cache = true
                    }
                } else if (!entry.isDirectory) {
                    entries[name] = zip.readBytes().toString(Charsets.UTF_8)
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        if (DATA_HISTORY in kinds && entries["history.json"] != null) {
            val imported: List<HistoryEntry> = gson.fromJson(
                entries["history.json"],
                object : TypeToken<List<HistoryEntry>>() {}.type,
            ) ?: emptyList()
            if (overwrite) {
                BrowserStore.saveHistory(imported)
            } else {
                val exist = BrowserStore.history().map { it.url }.toHashSet()
                val add = imported.filter { it.url !in exist }
                BrowserStore.saveHistory((BrowserStore.history() + add).sortedByDescending { it.at })
                history = add.size
            }
        }
        if (DATA_BOOKMARKS in kinds && entries["bookmarks.json"] != null) {
            val imported: List<BookmarkEntry> = gson.fromJson(
                entries["bookmarks.json"],
                object : TypeToken<List<BookmarkEntry>>() {}.type,
            ) ?: emptyList()
            val importedGroups: List<BookmarkGroup> = entries["groups.json"]?.let {
                gson.fromJson(it, object : TypeToken<List<BookmarkGroup>>() {}.type)
            } ?: emptyList()
            if (overwrite) {
                BrowserStore.saveBookmarks(imported)
                if (importedGroups.isNotEmpty()) BrowserStore.saveGroups(importedGroups)
                bookmarks = imported.size
            } else {
                if (importedGroups.isNotEmpty()) {
                    val existGroups = BrowserStore.groups().map { it.id }.toHashSet()
                    BrowserStore.saveGroups(BrowserStore.groups() + importedGroups.filter { it.id !in existGroups })
                }
                val exist = BrowserStore.bookmarks().map { it.url }.toHashSet()
                val add = imported.filter { it.url !in exist }
                BrowserStore.saveBookmarks(add + BrowserStore.bookmarks())
                bookmarks = add.size
            }
        }
        if (DATA_QUICK in kinds && entries["quick.json"] != null) {
            val imported: List<QuickItem> = gson.fromJson(
                entries["quick.json"],
                object : TypeToken<List<QuickItem>>() {}.type,
            ) ?: emptyList()
            if (overwrite) {
                BrowserStore.saveQuick(imported)
            } else {
                val exist = BrowserStore.quick().map { it.url }.toHashSet()
                BrowserStore.saveQuick(BrowserStore.quick() + imported.filter { it.url !in exist })
            }
        }
        if (DATA_SETTINGS in kinds && entries["settings.json"] != null) {
            val map: Map<String, String> = gson.fromJson(
                entries["settings.json"],
                object : TypeToken<Map<String, String>>() {}.type,
            ) ?: emptyMap()
            BrowserStore.restore(map, overwrite)
            settings = true
        }
        if (DATA_DEVICE in kinds && entries["device.json"] != null) {
            val map: Map<String, String> = gson.fromJson(
                entries["device.json"],
                object : TypeToken<Map<String, String>>() {}.type,
            ) ?: emptyMap()
            map["ua"]?.let { if (overwrite || BrowserStore.uaId.isBlank()) BrowserStore.uaId = it }
            map["uaCustom"]?.let { if (overwrite || BrowserStore.uaCustom.isBlank()) BrowserStore.uaCustom = it }
        }
        if (DATA_SCRIPTS in kinds && entries["scripts.json"] != null) {
            val imported: List<UserScript> = gson.fromJson(
                entries["scripts.json"],
                object : TypeToken<List<UserScript>>() {}.type,
            ) ?: emptyList()
            if (overwrite) {
                ScriptStore.save(imported)
                scripts = imported.size
            } else {
                val exist = ScriptStore.list().map { it.name }.toHashSet()
                val add = imported.filter { it.name !in exist }
                ScriptStore.save(ScriptStore.list() + add)
                scripts = add.size
            }
        }
        if (DATA_COOKIES in kinds && entries["cookies.json"] != null) {
            val imported: List<CookieEntry> = gson.fromJson(
                entries["cookies.json"],
                object : TypeToken<List<CookieEntry>>() {}.type,
            ) ?: emptyList()
            val manager = CookieManager.getInstance()
            manager.setAcceptCookie(true)
            for (item in imported) {
                if (!item.url.startsWith("http") || item.value.isBlank()) continue
                runCatching { manager.setCookie(item.url, item.value) }
                cookies++
            }
            runCatching { manager.flush() }
        }
        return ImportResult(history, bookmarks, cookies, scripts, cache, settings)
    }

    fun describe(result: ImportResult): String {
        val parts = ArrayList<String>()
        if (result.history > 0) parts.add("历史 ${result.history} 条")
        if (result.bookmarks > 0) parts.add("收藏 ${result.bookmarks} 条")
        if (result.cookies > 0) parts.add("Cookie ${result.cookies} 组")
        if (result.scripts > 0) parts.add("脚本 ${result.scripts} 个")
        if (result.cache) parts.add("缓存已还原")
        if (result.settings) parts.add("设置已还原")
        return if (parts.isEmpty()) "没有可导入的数据" else parts.joinToString("、")
    }
}
