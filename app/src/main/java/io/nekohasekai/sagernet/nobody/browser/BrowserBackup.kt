package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserLimits
import io.nekohasekai.sagernet.nobody.data.QuickItem
import io.nekohasekai.sagernet.nobody.data.HistoryEntry
import io.nekohasekai.sagernet.nobody.data.BookmarkGroup
import io.nekohasekai.sagernet.nobody.data.BookmarkEntry
import io.nekohasekai.sagernet.nobody.data.AiHistoryEntry
import io.nekohasekai.sagernet.nobody.data.BrowserDefaults
import io.nekohasekai.sagernet.nobody.data.BrowserStore
import android.content.Context
import android.webkit.CookieManager
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.json.JSONObject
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
    const val DATA_AI = "ai"
    const val DATA_SITES = "sites"
    const val DATA_THEMES = "themes"
    const val DATA_VPN = "vpn"
    const val DATA_TOOLS = "tools"

    val allKinds = listOf(
        DATA_HISTORY, DATA_BOOKMARKS, DATA_QUICK, DATA_SETTINGS,
        DATA_SCRIPTS, DATA_COOKIES, DATA_CACHE, DATA_DEVICE, DATA_AI,
        DATA_SITES, DATA_VPN, DATA_THEMES, DATA_TOOLS,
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
        DATA_AI -> "AI 助手记忆（配置 + 会话）"
        DATA_THEMES -> "浏览器主页与头像"
        DATA_SITES -> "站点设置（缩放 / 桌面模式 / 脚本）"
        DATA_VPN -> "连接配置（订阅源 / 收藏 / 路由）"
        DATA_TOOLS -> "本机工具台（远程存储 / 商店源 / 内存白名单）"
        else -> kind
    }

    data class CookieEntry(val url: String, val value: String)

    data class CookieRecord(
        val name: String,
        val value: String,
        val domain: String,
        val path: String = "/",
        val secure: Boolean = true,
        val httpOnly: Boolean = false,
        val session: Boolean = true,
    )

    private fun cookiesFor(urls: Collection<String>): List<CookieRecord> {
        val manager = CookieManager.getInstance()
        val result = LinkedHashMap<String, CookieRecord>()
        for (url in urls) {
            if (!url.startsWith("http")) continue
            val host = runCatching { android.net.Uri.parse(url).host ?: "" }.getOrElse { "" }
            if (host.isBlank()) continue
            val raw = runCatching { manager.getCookie(url) }.getOrNull() ?: continue
            if (raw.isBlank()) continue
            for (pair in raw.split(";")) {
                val name = pair.substringBefore("=").trim()
                val value = pair.substringAfter("=", "").trim()
                if (name.isBlank()) continue
                result[host + "|" + name] = CookieRecord(name, value, host)
            }
        }
        return result.values.toList()
    }

    private fun applyCookies(records: List<CookieRecord>) {
        val manager = CookieManager.getInstance()
        manager.setAcceptCookie(true)
        for (item in records) {
            if (item.name.isBlank() || item.domain.isBlank()) continue
            val scheme = if (item.secure) "https" else "http"
            val path = item.path.ifBlank { "/" }
            val builder = StringBuilder()
            builder.append(item.name).append("=").append(item.value)
            builder.append("; Path=").append(path)
            builder.append("; Domain=").append(item.domain)
            if (item.secure) builder.append("; Secure")
            if (item.httpOnly) builder.append("; HttpOnly")
            runCatching { manager.setCookie("$scheme://${item.domain}$path", builder.toString()) }
        }
        runCatching { manager.flush() }
    }

    fun cookieHosts(context: android.content.Context): List<String> {
        val urls = LinkedHashSet<String>()
        BrowserStore.history().forEach { urls.add(it.url) }
        BrowserStore.bookmarks().forEach { urls.add(it.url) }
        BrowserStore.quick().forEach { urls.add(it.url) }
        SiteOptions.hosts(context).forEach { urls.add("https://" + it + "/") }
        return urls.toList()
    }

    private fun sha256(data: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(data)
        val builder = StringBuilder(bytes.size * 2)
        for (byte in bytes) builder.append(String.format("%02x", byte))
        return builder.toString()
    }

    fun export(context: Context, target: File, kinds: Set<String>): Int {
        val gson = Gson()
        var count = 0
        val hashes = LinkedHashMap<String, String>()
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            fun put(name: String, text: String) {
                val data = text.toByteArray()
                hashes[name] = sha256(data)
                val entry = ZipEntry(name)
                entry.size = data.size.toLong()
                entry.crc = java.util.zip.CRC32().apply { update(data) }.value
                zip.putNextEntry(entry)
                zip.write(data)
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
                put("cookies.json", gson.toJson(cookiesFor(cookieHosts(context))))
            }
            if (DATA_CACHE in kinds) {
                val cacheDir = File(context.cacheDir, "WebView")
                if (cacheDir.exists()) addDir(zip, cacheDir, "cache/WebView", null)
                val codeCache = File(context.cacheDir, "WebViewCodeCache")
                if (codeCache.exists()) addDir(zip, codeCache, "cache/WebViewCodeCache", null)
            }
            if (DATA_AI in kinds) put("ai.json", gson.toJson(mapOf(
                "config" to BrowserStore.aiConfig(),
                "history" to BrowserStore.aiHistory(),
            )))
            if (DATA_THEMES in kinds) {
                addDir(zip, File(context.filesDir, "home_theme"), "themes/home_theme", null)
                addDir(zip, File(context.filesDir, "profile"), "themes/profile", null)
            }
            if (DATA_SITES in kinds) put("sites.json", gson.toJson(SiteOptions.exportMap(context)))
            if (DATA_VPN in kinds) put("vpn.json", io.nekohasekai.sagernet.nobody.core.NbBackup.exportJson())
            if (DATA_TOOLS in kinds) put("tools.json", io.nekohasekai.sagernet.nobody.core.NbToolsBackup.exportJson(context))
            zip.putNextEntry(ZipEntry("checksums.json"))
            zip.write(gson.toJson(hashes).toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("meta.json"))
            zip.write(gson.toJson(mapOf(
                "version" to 2,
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

    data class Meta(
        val at: Long,
        val kinds: List<String>,
        val entries: Int,
        val bytes: Long,
        val version: Int,
    )

    fun inspect(source: File): Meta? {
        var at = 0L
        var version = 0
        var kinds: List<String> = emptyList()
        var entries = 0
        var bytes = 0L
        ZipInputStream(source.inputStream().buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries++
                    if (entry.size > 0) bytes += entry.size
                    if (entry.name == "meta.json") {
                        val buffer = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(4 * 1024)
                        var read = 0
                        while (read < 64 * 1024) {
                            val got = zip.read(chunk)
                            if (got <= 0) break
                            buffer.write(chunk, 0, got)
                            read += got
                        }
                        val node = runCatching { JSONObject(buffer.toString("UTF-8")) }.getOrNull()
                        if (node != null) {
                            at = node.optLong("at", 0L)
                            version = node.optInt("version", 0)
                            val array = node.optJSONArray("kinds")
                            if (array != null) {
                                val list = ArrayList<String>()
                                for (index in 0 until array.length()) {
                                    val name = array.optString(index, "")
                                    if (name.isNotEmpty()) list.add(name)
                                }
                                kinds = list
                            }
                        }
                    }
                }
                runCatching { zip.closeEntry() }
                entry = zip.nextEntry
            }
        }
        if (entries == 0) return null
        return Meta(at, kinds, entries, bytes, version)
    }

    data class ImportResult(
        val history: Int = 0,
        val bookmarks: Int = 0,
        val cookies: Int = 0,
        val scripts: Int = 0,
        val cache: Boolean = false,
        val settings: Boolean = false,
        val ai: Int = 0,
        val sites: Int = 0,
        val vpn: Boolean = false,
        val themes: Boolean = false,
        val tools: Int = 0,
        val toolsSecrets: Boolean = false,
        val broken: Long = 0L,
    )

    fun import(context: Context, source: File, kinds: Set<String>, overwrite: Boolean): ImportResult {
        val gson = Gson()
        var history = 0
        var bookmarks = 0
        var cookies = 0
        var scripts = 0
        var cache = false
        var settings = false
        var themes = false
        val entries = HashMap<String, String>()
        val cacheRoot = context.cacheDir.canonicalFile
        var total = 0L
        ZipInputStream(source.inputStream().buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name.startsWith("cache/")) {
                    if (DATA_CACHE in kinds && !entry.isDirectory) {
                        val relative = name.removePrefix("cache/")
                        val target = File(cacheRoot, relative).canonicalFile
                        val inside = target.path.startsWith(cacheRoot.path + File.separator)
                        if (inside) {
                            target.parentFile?.mkdirs()
                            runCatching {
                                target.outputStream().use { output ->
                                    val buffer = ByteArray(64 * 1024)
                                    var written = 0L
                                    while (true) {
                                        val read = zip.read(buffer)
                                        if (read <= 0) break
                                        written += read
                                        total += read
                                        if (written > BrowserLimits.IMPORT_ENTRY || total > BrowserLimits.IMPORT_TOTAL) {
                                            throw IllegalStateException("备份包过大")
                                        }
                                        output.write(buffer, 0, read)
                                    }
                                }
                            }
                            cache = true
                        }
                    }
                } else if (name.startsWith("themes/")) {
                    if (DATA_THEMES in kinds && !entry.isDirectory) {
                        val relative = name.removePrefix("themes/")
                        val base = context.filesDir.canonicalFile
                        val target = File(base, relative).canonicalFile
                        if (target.path.startsWith(base.path + File.separator)) {
                            target.parentFile?.mkdirs()
                            runCatching {
                                target.outputStream().use { output ->
                                    val buffer = ByteArray(64 * 1024)
                                    var written = 0L
                                    while (true) {
                                        val read = zip.read(buffer)
                                        if (read <= 0) break
                                        written += read
                                        total += read
                                        if (written > BrowserLimits.IMPORT_ENTRY || total > BrowserLimits.IMPORT_TOTAL) {
                                            throw IllegalStateException("备份包过大")
                                        }
                                        output.write(buffer, 0, read)
                                    }
                                }
                            }
                            themes = true
                        }
                    }
                } else if (!entry.isDirectory) {
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(64 * 1024)
                    var overflow = false
                    while (true) {
                        val read = zip.read(chunk)
                        if (read <= 0) break
                        total += read
                        if (buffer.size() > BrowserLimits.IMPORT_ENTRY || total > BrowserLimits.IMPORT_TOTAL) {
                            overflow = true
                            break
                        }
                        buffer.write(chunk, 0, read)
                    }
                    if (!overflow) entries[name] = buffer.toString("UTF-8")
                }
                runCatching { zip.closeEntry() }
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
            val groupsRaw = entries["groups.json"]
            val importedGroups: List<BookmarkGroup> = if (groupsRaw == null) {
                emptyList()
            } else {
                gson.fromJson<ArrayList<BookmarkGroup>>(groupsRaw, object : TypeToken<ArrayList<BookmarkGroup>>() {}.type)
                    ?: emptyList()
            }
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
                val exist = HashSet<String>()
                val current = ScriptStore.list()
                for (item in current) exist.add(item.name)
                val add = ArrayList<UserScript>()
                for (item in imported) if (!exist.contains(item.name)) add.add(item)
                ScriptStore.save(current + add)
                scripts = add.size
            }
        }
        if (DATA_COOKIES in kinds && entries["cookies.json"] != null) {
            val rewritten = importCookies(gson, entries["cookies.json"]!!)
            cookies = rewritten
        }
        var aiImported = 0
        if (DATA_AI in kinds && entries["ai.json"] != null) {
            val payload = runCatching { JSONObject(entries["ai.json"]!!) }.getOrNull()
            payload?.optJSONObject("config")?.let { cfg ->
                val map = HashMap<String, String>()
                for (k in listOf("provider", "baseUrl", "key", "model", "prompt", "webUrl", "allowDom", "webEnabled")) {
                    map[k] = cfg.optString(k)
                }
                BrowserStore.restoreAiConfig(map, overwrite)
            }
            val historyRaw = payload?.optJSONArray("history")?.toString()
            val historyList: List<AiHistoryEntry> = if (historyRaw == null) {
                emptyList()
            } else {
                gson.fromJson<ArrayList<AiHistoryEntry>>(historyRaw, object : TypeToken<ArrayList<AiHistoryEntry>>() {}.type)
                    ?: emptyList()
            }
            if (overwrite) {
                BrowserStore.replaceAiHistory(historyList)
            } else {
                val exist = BrowserStore.aiHistory().map { it.id }.toHashSet()
                historyList.filter { it.id !in exist }.forEach {
                    BrowserStore.addAiHistory(it.task, it.result, it.ok)
                }
            }
            aiImported = historyList.size
        }
        var sites = 0
        if (DATA_SITES in kinds && entries["sites.json"] != null) {
            val sitesRaw = entries["sites.json"]
            val map: Map<String, String> = if (sitesRaw == null) {
                emptyMap()
            } else {
                runCatching {
                    gson.fromJson<HashMap<String, String>>(sitesRaw, object : TypeToken<HashMap<String, String>>() {}.type)
                }.getOrNull() ?: emptyMap()
            }
            sites = SiteOptions.importMap(context, map, overwrite)
        }
        var vpnOk = false
        if (DATA_VPN in kinds && entries["vpn.json"] != null) {
            vpnOk = runCatching {
                io.nekohasekai.sagernet.nobody.core.NbBackup.importJson(entries["vpn.json"]!!).ok
            }.getOrDefault(false)
        }
        var tools = 0
        var toolsSecrets = false
        if (DATA_TOOLS in kinds && entries["tools.json"] != null) {
            val result = runCatching {
                io.nekohasekai.sagernet.nobody.core.NbToolsBackup.importJson(context, entries["tools.json"]!!, overwrite)
            }.getOrNull()
            if (result != null && result.ok) {
                tools = result.remote + result.store + result.guard
                toolsSecrets = result.secrets
            }
        }
        var broken = 0L
        val sums = entries["checksums.json"]
        if (!sums.isNullOrBlank()) {
            val map = runCatching {
                gson.fromJson<HashMap<String, String>>(sums, object : TypeToken<HashMap<String, String>>() {}.type)
            }.getOrNull()
            if (map != null) {
                for ((name, value) in map) {
                    val text = entries[name] ?: continue
                    if (sha256(text.toByteArray()) != value) broken++
                }
            }
        }
        entries.clear()
        return ImportResult(
            history = history,
            bookmarks = bookmarks,
            cookies = cookies,
            scripts = scripts,
            cache = cache,
            settings = settings,
            ai = aiImported,
            sites = sites,
            vpn = vpnOk,
            themes = themes,
            tools = tools,
            toolsSecrets = toolsSecrets,
            broken = broken,
        )
    }

    private fun importCookies(gson: Gson, raw: String): Int {
        val rawRows = runCatching {
            val parsed: List<Map<String, String>> = gson.fromJson(
                raw,
                object : TypeToken<List<Map<String, String>>>() {}.type,
            )
            parsed
        }.getOrNull()
        val records = ArrayList<CookieRecord>()
        if (!rawRows.isNullOrEmpty()) {
            for (row in rawRows) {
                val name = row["name"] ?: continue
                val domain = row["domain"] ?: continue
                if (name.isBlank() || domain.isBlank()) continue
                records.add(
                    CookieRecord(
                        name = name,
                        value = row["value"] ?: "",
                        domain = domain,
                        path = row["path"] ?: "/",
                        secure = row["secure"]?.toBoolean() ?: true,
                        httpOnly = row["httpOnly"]?.toBoolean() ?: false,
                    )
                )
            }
        }
        if (records.isNotEmpty()) {
            applyCookies(records)
            return records.size
        }
        val legacy = runCatching {
            val parsed: List<CookieEntry> = gson.fromJson(raw, object : TypeToken<List<CookieEntry>>() {}.type)
            parsed
        }.getOrNull() ?: return 0
        val converted = ArrayList<CookieRecord>()
        for (item in legacy) {
            if (!item.url.startsWith("http") || item.value.isBlank()) continue
            val host = runCatching { android.net.Uri.parse(item.url).host ?: "" }.getOrElse { "" }
            if (host.isBlank()) continue
            for (pair in item.value.split(";")) {
                val name = pair.substringBefore("=").trim()
                val value = pair.substringAfter("=", "").trim()
                if (name.isBlank()) continue
                converted.add(CookieRecord(name, value, host))
            }
        }
        applyCookies(converted)
        return converted.size
    }

    fun importBookmarkHtml(html: String): Int {
        val entries = parseBookmarkHtml(html)
        var added = 0
        for (entry in entries) {
            if (BrowserStore.addBookmark(entry.first, entry.second, BrowserDefaults.GROUP_DEFAULT)) added++
        }
        return added
    }

    fun looksLikeBookmarkHtml(text: String): Boolean {
        if (text.length < 16) return false
        val head = text.substring(0, 4096).lowercase()
        return head.contains("<a ") || head.contains("<dl") || head.contains("</a>")
    }

    private fun parseBookmarkHtml(html: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val regex = Regex(
            "<A\\b[^>]*HREF=\"([^\"]+)\"[^>]*>(.*?)</A>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        for (match in regex.findAll(html)) {
            val url = decodeEntity(match.groupValues[1].trim())
            val title = stripTags(decodeEntity(match.groupValues[2].trim())).ifBlank { url }
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue
            out.add(title to url)
        }
        return out
    }

    private fun decodeEntity(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")

    private fun stripTags(raw: String): String = Regex("<[^>]+>").replace(raw, "").trim()

    fun describe(result: ImportResult): String {
        val parts = ArrayList<String>()
        if (result.history > 0) parts.add("历史 ${result.history} 条")
        if (result.bookmarks > 0) parts.add("收藏 ${result.bookmarks} 条")
        if (result.cookies > 0) parts.add("Cookie ${result.cookies} 组")
        if (result.scripts > 0) parts.add("脚本 ${result.scripts} 个")
        if (result.cache) parts.add("缓存已还原")
        if (result.settings) parts.add("设置已还原")
        if (result.ai > 0) parts.add("AI 会话 ${result.ai} 条")
        if (result.sites > 0) parts.add("站点设置 ${result.sites} 项")
        if (result.vpn) parts.add("连接配置已还原")
        if (result.themes) parts.add("主题与头像已还原")
        if (result.tools > 0) parts.add("本机工具台 " + result.tools + " 项")
        if (result.broken > 0) parts.add("校验不一致 " + result.broken + " 项，建议重新导出")
        return if (parts.isEmpty()) "没有可导入的数据" else parts.joinToString("、")
    }
}
