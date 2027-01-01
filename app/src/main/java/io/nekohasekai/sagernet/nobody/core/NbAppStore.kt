package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.os.Build
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

object NbAppStore {

    private const val PREF = "nb_app_store"
    private const val KEY_SOURCES = "sources"
    private const val KEY_TOKEN = "token"
    private const val KEY_PKG = "pkgmap"
    private const val KEY_MEMO = "memo"
    private const val API = "https://api.github.com"
    private const val PER_PAGE = 30
    private const val UA_WEB = "Mozilla/5.0 (Linux; Android 13) NobodyVPN-Store"

    data class Source(val repo: String, val label: String)

    data class Variant(
        val asset: String,
        val size: Long,
        val url: String,
        val abi: String,
    )

    data class Item(
        val repo: String,
        val repoLabel: String,
        val owner: String,
        val icon: String,
        val pkg: String,
        val name: String,
        val tag: String,
        val asset: String,
        val size: Long,
        val url: String,
        val publishedAt: Long,
        val prerelease: Boolean,
        val abi: String,
        val notes: String,
        val variants: List<Variant> = emptyList(),
    )

    data class Result(val ok: Boolean, val items: List<Item>, val message: String)

    private val builtin = listOf(
        Source("termux/termux-app", "Termux 终端"),
        Source("RikkaApps/Shizuku", "Shizuku 提权服务"),
        Source("MuntashirAkon/AppManager", "App Manager 应用管理"),
        Source("Kunzisoft/KeePassDX", "KeePassDX 密码库"),
        Source("markusfisch/BinaryEye", "Binary Eye 扫码"),
        Source("TeamNewPipe/NewPipe", "NewPipe 影音客户端"),
        Source("libre-tube/LibreTube", "LibreTube 视频客户端"),
        Source("zhanghai/MaterialFiles", "Material Files 文件管理"),
        Source("TeamAmaze/AmazeFileManager", "Amaze 文件管理"),
        Source("gedoor/legado", "阅读 3.0 电子书"),
        Source("duckduckgo/Android", "DuckDuckGo 浏览器"),
        Source("AntennaPod/AntennaPod", "AntennaPod 播客"),
        Source("thunderbird/thunderbird-android", "Thunderbird 邮件"),
        Source("tailscale/tailscale-android", "Tailscale 组网"),
        Source("kiwix/kiwix-android", "Kiwix 离线百科"),
        Source("beemdevelopment/Aegis", "Aegis 两步验证"),
        Source("f-droid/fdroidclient", "F-Droid 官方客户端"),
        Source("Droid-ify/client", "Droid-ify 应用市场"),
        Source("NeoApplications/Neo-Store", "Neo Store 应用市场"),
        Source("osmandapp/OsmAnd", "OsmAnd 离线地图"),
        Source("organicmaps/organicmaps", "Organic Maps 离线地图"),
        Source("syncthing/syncthing-android", "Syncthing 文件同步"),
        Source("proninyaroslav/libretorrent", "LibreTorrent 下载"),
        Source("Auxio/Auxio", "Auxio 音乐播放"),
        Source("KotatsuApp/Kotatsu", "Kotatsu 漫画阅读"),
        Source("2dust/v2rayNG", "v2rayNG 网络工具"),
        Source("MatsuriDayo/NekoBoxForAndroid", "NekoBox 网络工具"),
        Source("MetaCubeX/ClashMetaForAndroid", "Clash Meta 网络工具"),
        Source("hiddify/hiddify-app", "Hiddify 网络工具"),
        Source("ReVanced/revanced-manager", "ReVanced 补丁管理"),
        Source("shadowsocks/shadowsocks-android", "Shadowsocks 客户端"),
        Source("AnkiDroid/Anki-Android", "AnkiDroid 记忆卡"),
    )

    fun token(context: Context): String = prefs(context).getString(KEY_TOKEN, "").orEmpty()

    fun setToken(context: Context, value: String) {
        prefs(context).edit().putString(KEY_TOKEN, value.trim()).apply()
    }

    fun sources(context: Context): List<Source> {
        val stored = ArrayList<Source>()
        val raw = prefs(context).getString(KEY_SOURCES, "").orEmpty()
        if (raw.isNotEmpty()) {
            runCatching {
                val array = JSONArray(raw)
                for (index in 0 until array.length()) {
                    val node = array.optJSONObject(index) ?: continue
                    val repo = normalize(node.optString("repo", "")) ?: continue
                    val label = node.optString("label", "").ifBlank { repo }
                    stored.add(Source(repo, label))
                }
            }
        }
        val merged = ArrayList<Source>()
        val seen = HashSet<String>()
        for (item in builtin + stored) {
            val key = item.repo.lowercase()
            if (!seen.add(key)) continue
            merged.add(item)
        }
        return merged
    }

    fun customSources(context: Context): List<Source> {
        val stored = ArrayList<Source>()
        val raw = prefs(context).getString(KEY_SOURCES, "").orEmpty()
        if (raw.isNotEmpty()) {
            runCatching {
                val array = JSONArray(raw)
                for (index in 0 until array.length()) {
                    val node = array.optJSONObject(index) ?: continue
                    val repo = normalize(node.optString("repo", "")) ?: continue
                    stored.add(Source(repo, node.optString("label", "").ifBlank { repo }))
                }
            }
        }
        return stored
    }

    fun addSource(context: Context, input: String, label: String): Pair<Boolean, String> {
        val repo = normalize(input) ?: return false to "请填写 owner/repo 形式的仓库地址"
        val list = ArrayList(customSources(context))
        if (list.any { it.repo.equals(repo, true) } || builtin.any { it.repo.equals(repo, true) }) {
            return false to "该仓库已在列表里"
        }
        list.add(Source(repo, label.trim().ifBlank { repo }))
        save(context, list)
        return true to repo
    }

    fun removeSource(context: Context, repo: String): Boolean {
        val list = ArrayList(customSources(context))
        val before = list.size
        list.removeAll { it.repo.equals(repo, true) }
        if (list.size == before) return false
        save(context, list)
        return true
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_SOURCES).remove(KEY_TOKEN).remove(KEY_PKG).apply()
    }

    fun resetSources(context: Context) {
        prefs(context).edit().remove(KEY_SOURCES).apply()
    }

    private fun save(context: Context, list: List<Source>) {
        val array = JSONArray()
        for (item in list) {
            array.put(JSONObject().put("repo", item.repo).put("label", item.label))
        }
        prefs(context).edit().putString(KEY_SOURCES, array.toString()).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun normalize(input: String): String? {
        var text = input.trim()
        if (text.isEmpty()) return null
        text = text.removePrefix("https://").removePrefix("http://")
        text = text.removePrefix("www.github.com/").removePrefix("github.com/")
        text = text.removeSuffix(".git")
        if (text.startsWith("api.github.com/repos/")) text = text.removePrefix("api.github.com/repos/")
        text = text.trim('/')
        val parts = text.split('/').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val owner = parts[0]
        val repo = parts[1]
        if (!owner.matches(Regex("[A-Za-z0-9._-]+")) || !repo.matches(Regex("[A-Za-z0-9._-]+"))) return null
        return owner + "/" + repo
    }

    fun fetch(source: Source, token: String): Result {
        cached(source.repo)?.let { return it }
        val mirror = fetchMirror(source)
        if (mirror.ok) {
            remember(source.repo, mirror)
            return mirror
        }
        val direct = fetchDirect(source, token)
        if (direct.ok) {
            remember(source.repo, direct)
            return direct
        }
        val web = fetchHtml(source)
        if (web.ok) {
            remember(source.repo, web)
            return web
        }
        if (direct.items.isNotEmpty()) return direct
        return if (mirror.message.isNotBlank()) direct else mirror
    }

    private val memo = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Result>>()
    private const val MEMO_TTL = 30 * 60 * 1000L

    private fun cached(repo: String): Result? {
        val hit = memo[repo] ?: return null
        if (System.currentTimeMillis() - hit.first > MEMO_TTL) {
            memo.remove(repo)
            return null
        }
        return hit.second
    }

    private fun remember(repo: String, result: Result) {
        memo[repo] = System.currentTimeMillis() to result
    }

    fun clearMemo() {
        memo.clear()
    }

    fun restore(context: Context) {
        if (memo.isNotEmpty()) return
        val raw = prefs(context).getString(KEY_MEMO, "").orEmpty()
        if (raw.isEmpty()) return
        runCatching {
            val root = JSONObject(raw)
            val at = root.optLong("at", 0L)
            if (at <= 0L || System.currentTimeMillis() - at > 6 * 60 * 60 * 1000L) return
            val map = root.optJSONObject("items") ?: return
            val keys = map.keys()
            while (keys.hasNext()) {
                val repo = keys.next()
                val array = map.optJSONArray(repo) ?: continue
                val items = ArrayList<Item>()
                for (i in 0 until array.length()) {
                    val node = array.optJSONObject(i) ?: continue
                    items.add(
                        Item(
                            repo = repo,
                            repoLabel = node.optString("repoLabel", repo),
                            owner = node.optString("owner", repo.substringBefore('/')),
                            icon = node.optString("icon", iconOf(repo)),
                            pkg = node.optString("pkg", ""),
                            name = node.optString("name", ""),
                            tag = node.optString("tag", ""),
                            asset = node.optString("asset", ""),
                            size = node.optLong("size", 0L),
                            url = node.optString("url", ""),
                            publishedAt = node.optLong("publishedAt", 0L),
                            prerelease = node.optBoolean("prerelease", false),
                            abi = node.optString("abi", ""),
                            notes = node.optString("notes", ""),
                        ),
                    )
                }
                if (items.isNotEmpty()) memo[repo] = at to Result(true, items, "")
            }
        }
    }

    fun persist(context: Context) {
        if (memo.isEmpty()) return
        runCatching {
            val map = JSONObject()
            for ((repo, pair) in memo) {
                if (!pair.second.ok) continue
                val array = JSONArray()
                for (item in pair.second.items.take(40)) {
                    array.put(
                        JSONObject()
                            .put("repoLabel", item.repoLabel)
                            .put("owner", item.owner)
                            .put("icon", item.icon)
                            .put("pkg", item.pkg)
                            .put("name", item.name)
                            .put("tag", item.tag)
                            .put("asset", item.asset)
                            .put("size", item.size)
                            .put("url", item.url)
                            .put("publishedAt", item.publishedAt)
                            .put("prerelease", item.prerelease)
                            .put("abi", item.abi)
                            .put("notes", item.notes)
                    )
                }
                map.put(repo, array)
            }
            val root = JSONObject().put("at", System.currentTimeMillis()).put("items", map)
            prefs(context).edit().putString(KEY_MEMO, root.toString()).apply()
        }
    }

    fun ownerOf(repo: String): String = repo.substringBefore('/')

    fun iconOf(repo: String): String = "https://github.com/" + ownerOf(repo) + ".png?size=96"

    private fun fetchMirror(source: Source): Result {
        val request = Request.Builder()
            .url("https://ungh.cc/repos/" + source.repo + "/releases")
            .header("User-Agent", "NobodyVPN-Store")
            .build()
        return runCatching {
            NbHttp.api.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result(false, emptyList(), "备用接口返回 " + response.code)
                }
                parseMirror(source, response.body?.string().orEmpty())
            }
        }.getOrElse { Result(false, emptyList(), "备用接口不可用：" + (it.message ?: "未知错误")) }
    }

    private fun parseMirror(source: Source, body: String): Result {
        val root = runCatching { JSONObject(body) }.getOrElse {
            return Result(false, emptyList(), "备用接口返回内容异常")
        }
        val releases = root.optJSONArray("releases") ?: return Result(false, emptyList(), "备用接口没有版本列表")
        for (index in 0 until releases.length()) {
            val release = releases.optJSONObject(index) ?: continue
            if (release.optBoolean("draft")) continue
            val tag = release.optString("tag", "")
            val title = release.optString("name", "").ifBlank { tag }
            val published = time(release.optString("publishedAt", release.optString("published_at", "")))
            val notes = release.optString("markdown", "").trim()
            val assets = release.optJSONArray("assets") ?: continue
            val pool = ArrayList<Asset>()
            for (a in 0 until assets.length()) {
                val asset = assets.optJSONObject(a) ?: continue
                val url = asset.optString("downloadUrl", asset.optString("url", ""))
                if (url.isEmpty()) continue
                pool.add(Asset(url.substringAfterLast('/'), asset.optLong("size", 0L), url))
            }
            val item = releaseItem(source, tag, title, published, release.optBoolean("prerelease"), notes, pool)
            if (item != null) return Result(true, listOf(item), "")
        }
        return Result(false, emptyList(), "该仓库暂无安装包发布")
    }


    private fun fetchHtml(source: Source): Result {
        val latest = Request.Builder()
            .url("https://github.com/" + source.repo + "/releases/latest")
            .header("User-Agent", UA_WEB)
            .header("Accept", "text/html")
            .build()
        val tag = runCatching {
            NbHttp.api.newCall(latest).execute().use { response ->
                if (!response.isSuccessful) return Result(false, emptyList(), "网页通道返回 " + response.code)
                response.request.url.toString().substringAfter("/releases/tag/", "").substringBefore('?')
            }
        }.getOrElse { return Result(false, emptyList(), "网页通道不可用：" + (it.message ?: "未知错误")) }
        if (tag.isEmpty()) return Result(false, emptyList(), "网页通道没有解析到版本号")
        val assets = Request.Builder()
            .url("https://github.com/" + source.repo + "/releases/expanded_assets/" + tag)
            .header("User-Agent", UA_WEB)
            .header("Accept", "text/html")
            .build()
        return runCatching {
            NbHttp.api.newCall(assets).execute().use { response ->
                if (!response.isSuccessful) return Result(false, emptyList(), "资产列表返回 " + response.code)
                val html = response.body?.string().orEmpty()
                val pool = ArrayList<Asset>()
                for (match in Regex("href=\"(/[^\"]*releases/download/[^\"]+)\"").findAll(html)) {
                    val url = "https://github.com" + match.groupValues[1]
                    val name = url.substringAfterLast('/')
                    if (!usableAsset(name)) continue
                    pool.add(Asset(name, 0L, url))
                }
                val item = releaseItem(source, tag, tag, 0L, false, "", pool)
                if (item == null) {
                    Result(false, emptyList(), "这一版没有可直接下载的安装包")
                } else {
                    Result(true, listOf(item), "")
                }
            }
        }.getOrElse { Result(false, emptyList(), "资产列表不可用：" + (it.message ?: "未知错误")) }
    }

    private data class Asset(val name: String, val size: Long, val url: String)

    private fun usableAsset(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".apk") || lower.endsWith(".apks") || lower.endsWith(".xapk")
    }

    private fun extRank(name: String): Int {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".apk") -> 3
            lower.endsWith(".xapk") -> 2
            lower.endsWith(".apks") -> 1
            else -> 0
        }
    }

    private fun archRank(name: String): Int {
        val lower = name.lowercase()
        val abis = Build.SUPPORTED_ABIS.map { it.lowercase() }
        val hit = when {
            lower.contains("arm64") || lower.contains("aarch64") -> "arm64"
            lower.contains("armeabi") || lower.contains("armv7") || lower.contains("arm32") -> "arm32"
            lower.contains("x86_64") || lower.contains("x64") -> "x86_64"
            lower.contains("x86") || lower.contains("i686") -> "x86"
            else -> ""
        }
        if (hit.isEmpty()) return 1
        val match = abis.any { abi ->
            when (hit) {
                "arm64" -> abi.contains("arm64") || abi.contains("aarch64")
                "arm32" -> abi.contains("armeabi") || abi.contains("armv7")
                else -> abi == hit
            }
        }
        return if (match) 3 else 0
    }

    private fun releaseItem(
        source: Source,
        tag: String,
        title: String,
        published: Long,
        prerelease: Boolean,
        notes: String,
        assets: List<Asset>,
    ): Item? {
        val usable = assets.filter { it.url.isNotEmpty() && usableAsset(it.name) }
        if (usable.isEmpty()) return null
        val variants = usable.map { Variant(it.name, it.size, it.url, abiOf(it.name)) }
        val ordered = usable.sortedWith(
            compareByDescending<Asset> { extRank(it.name) }
                .thenByDescending { archRank(it.name) }
                .thenByDescending { it.size }
                .thenBy { it.name },
        )
        val main = ordered.first()
        return Item(
            repo = source.repo,
            repoLabel = source.label,
            owner = ownerOf(source.repo),
            icon = iconOf(source.repo),
            pkg = guessPackage(source.repo).orEmpty(),
            name = title,
            tag = tag,
            asset = main.name,
            size = main.size,
            url = main.url,
            publishedAt = published,
            prerelease = prerelease,
            abi = abiOf(main.name),
            notes = notes,
            variants = variants,
        )
    }

    private fun fetchDirect(source: Source, token: String): Result {
        val request = Request.Builder()
            .url(API + "/repos/" + source.repo + "/releases?per_page=" + PER_PAGE)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "NobodyVPN-Store")
            .apply { if (token.isNotEmpty()) header("Authorization", "Bearer " + token) }
            .build()
        val client = NbHttp.api
        val outcome = runCatching {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return Result(false, emptyList(), hint(response.code, body))
                }
                parse(source, body)
            }
        }.getOrElse {
            return Result(false, emptyList(), "网络错误：" + (it.message ?: it.javaClass.simpleName))
        }
        return outcome
    }

    private fun hint(code: Int, body: String): String = when (code) {
        403, 429 -> "接口限流，请在下方填写 GitHub 访问令牌后重试"
        404 -> "仓库不存在或没有公开发布版本"
        else -> "接口返回 " + code + (if (body.isBlank()) "" else "：" + body.take(60))
    }

    private fun parse(source: Source, body: String): Result {
        val array = runCatching { JSONArray(body) }.getOrElse {
            return Result(false, emptyList(), "返回内容不是版本列表")
        }
        val items = ArrayList<Item>()
        var note = ""
        for (index in 0 until array.length()) {
            val release = array.optJSONObject(index) ?: continue
            if (release.optBoolean("draft")) continue
            val assets = release.optJSONArray("assets") ?: continue
            val tag = release.optString("tag_name", "")
            val title = release.optString("name", "").ifBlank { tag }
            val published = time(release.optString("published_at", ""))
            val notes = release.optString("body", "").trim()
            val prerelease = release.optBoolean("prerelease")
            val pool = ArrayList<Asset>()
            for (a in 0 until assets.length()) {
                val asset = assets.optJSONObject(a) ?: continue
                val name = asset.optString("name", "")
                if (!usableAsset(name)) continue
                val url = asset.optString("browser_download_url", "")
                if (url.isEmpty()) continue
                pool.add(Asset(name, asset.optLong("size", 0L), url))
            }
            val item = releaseItem(source, tag, title, published, prerelease, notes, pool)
            if (item != null) {
                items.add(item)
                break
            }
            if (note.isEmpty()) note = "最新版本没有安装包资产"
        }
        val message = if (items.isEmpty()) note.ifBlank { "该仓库暂无安装包发布" } else ""
        return Result(items.isNotEmpty(), items, message)
    }

    private fun time(text: String): Long {
        if (text.isEmpty()) return 0L
        return runCatching {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            format.parse(text)?.time ?: 0L
        }.getOrDefault(0L)
    }

    fun abiOf(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.contains("arm64") || lower.contains("aarch64") -> "arm64-v8a"
            lower.contains("armeabi") || lower.contains("armv7") || lower.contains("arm32") -> "armeabi-v7a"
            lower.contains("x86_64") -> "x86_64"
            lower.contains("x86") -> "x86"
            else -> "通用"
        }
    }

    fun search(items: List<Item>, query: String): List<Item> {
        val text = query.trim().lowercase()
        if (text.isEmpty()) return items
        return items.filter { item ->
            item.name.lowercase().contains(text) ||
                item.repo.lowercase().contains(text) ||
                item.repoLabel.lowercase().contains(text) ||
                item.asset.lowercase().contains(text) ||
                item.variants.any { it.asset.lowercase().contains(text) }
        }
    }

    fun exportState(context: Context): JSONObject {
        val root = JSONObject()
        val custom = JSONArray()
        for (item in customSources(context)) {
            custom.put(JSONObject().put("repo", item.repo).put("label", item.label))
        }
        root.put("custom", custom)
        root.put("token", token(context))
        val packages = runCatching {
            JSONObject(prefs(context).getString(KEY_PKG, "").orEmpty())
        }.getOrNull() ?: JSONObject()
        root.put("packages", packages)
        return root
    }

    fun importState(context: Context, node: JSONObject, overwrite: Boolean): Int {
        var added = 0
        node.optJSONArray("custom")?.let { array ->
            val incoming = ArrayList<Source>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val repo = normalize(item.optString("repo", "")) ?: continue
                incoming.add(Source(repo, item.optString("label", repo)))
            }
            val base = if (overwrite) ArrayList<Source>() else ArrayList(customSources(context))
            val known = base.map { it.repo.lowercase() }.toHashSet()
            for (item in incoming) {
                if (known.contains(item.repo.lowercase())) continue
                base.add(item)
                known.add(item.repo.lowercase())
                added++
            }
            if (overwrite || added > 0) save(context, base)
        }
        val tokenText = node.optString("token", "")
        if (tokenText.isNotEmpty() && (overwrite || token(context).isEmpty())) setToken(context, tokenText)
        node.optJSONObject("packages")?.let { packages ->
            if (packages.length() > 0) {
                val merged = if (overwrite) {
                    JSONObject()
                } else {
                    runCatching { JSONObject(prefs(context).getString(KEY_PKG, "").orEmpty()) }.getOrNull() ?: JSONObject()
                }
                val keys = packages.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = packages.optString(key, "")
                    if (value.isNotEmpty()) merged.put(key, value)
                }
                prefs(context).edit().putString(KEY_PKG, merged.toString()).apply()
            }
        }
        return added
    }

    fun rememberPackage(context: Context, repo: String, pkg: String) {
        if (repo.isBlank() || pkg.isBlank()) return
        val raw = prefs(context).getString(KEY_PKG, "").orEmpty()
        val node = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
        if (node.optString(repo) == pkg) return
        node.put(repo, pkg)
        prefs(context).edit().putString(KEY_PKG, node.toString()).apply()
    }

    fun knownPackage(context: Context, repo: String): String {
        val raw = prefs(context).getString(KEY_PKG, "").orEmpty()
        if (raw.isNotEmpty()) {
            val stored = runCatching { JSONObject(raw).optString(repo, "") }.getOrDefault("")
            if (stored.isNotEmpty()) return stored
        }
        return guessPackage(repo).orEmpty()
    }

    fun versionOf(context: Context, repo: String): String {
        val pkg = knownPackage(context, repo)
        if (pkg.isEmpty()) return ""
        return runCatching {
            context.packageManager.getPackageInfo(pkg, 0).versionName.orEmpty()
        }.getOrDefault("")
    }

    private fun guessPackage(repo: String): String? = when (repo.lowercase()) {
        "termux/termux-app" -> "com.termux"
        "rikkaapps/shizuku" -> "moe.shizuku.privileged.api"
        "muntashirakon/appmanager" -> "io.github.muntashirakon.appmanager"
        "kunzisoft/keepassdx" -> "com.kunzisoft.keepass.libre"
        "markusfisch/binaryeye" -> "de.markusfisch.android.binaryeye"
        else -> null
    }
}
