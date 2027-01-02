package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.os.Build
import android.os.Environment
import io.nekohasekai.sagernet.ktx.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object NbKqStore {

    const val INDEX_URL = "https://nobady.bbroot.com/kq/index.json"
    const val PKG_BASE = "https://nobady.bbroot.com/kq/pkgs/"
    const val ASSET_INDEX = "kq/index.json"

    private val fallbackUas = listOf(
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
    )

    data class Fetch(val ok: Boolean, val code: Int, val bytes: Long, val message: String)

    data class App(
        val pkg: String,
        val name: String,
        val version: String,
        val vcode: Int,
        val size: Long,
        val sha256: String,
        val url: String,
        val category: String,
        val desc: String,
        val perms: List<String>,
        val merged: List<String> = emptyList(),
    ) {
        val shortName: String get() = name
    }

    data class Result(val ok: Boolean, val message: String, val detail: String = "")

    private val prefs by lazy { app.getSharedPreferences("nobody_kq", Context.MODE_PRIVATE) }

    fun root(): File = File(app.filesDir, "kq").apply { if (!exists()) mkdirs() }

    fun appDir(pkg: String): File = File(root(), pkg)

    fun wwwDir(pkg: String): File = File(appDir(pkg), "www")

    fun entryFile(pkg: String): File = File(wwwDir(pkg), "index.html")

    fun dataDir(pkg: String): File = File(appDir(pkg), "data").apply { if (!exists()) mkdirs() }

    fun installedVersion(pkg: String): String = prefs.getString("v_" + pkg, "") ?: ""

    fun installedVcode(pkg: String): Int = prefs.getInt("c_" + pkg, 0)

    fun installedName(pkg: String): String = prefs.getString("n_" + pkg, "") ?: ""

    fun isInstalled(pkg: String): Boolean = entryFile(pkg).exists() && installedVersion(pkg).isNotEmpty()

    fun installedList(): List<String> = prefs.getString("installed", "")?.split(",")?.filter { it.isNotBlank() } ?: emptyList()

    fun installedApps(): List<App> {
        val catalog = cachedCatalog().associateBy { it.pkg }
        return installedList().mapNotNull { pkg ->
            catalog[pkg] ?: App(
                pkg, installedName(pkg).ifBlank { pkg }, installedVersion(pkg), installedVcode(pkg),
                0, "", "", prefs.getString("cat_" + pkg, "") ?: "", prefs.getString("desc_" + pkg, "") ?: "",
                emptyList(),
            )
        }.sortedBy { it.name }
    }

    fun markInstalled(item: App) {
        val list = installedList().toMutableList()
        if (!list.contains(item.pkg)) list.add(item.pkg)
        prefs.edit()
            .putString("installed", list.joinToString(","))
            .putString("v_" + item.pkg, item.version)
            .putInt("c_" + item.pkg, item.vcode)
            .putString("n_" + item.pkg, item.name)
            .putString("cat_" + item.pkg, item.category)
            .putString("desc_" + item.pkg, item.desc)
            .apply()
    }

    fun uninstall(pkg: String): Result {
        val list = installedList().toMutableList()
        list.remove(pkg)
        prefs.edit()
            .putString("installed", list.joinToString(","))
            .remove("v_" + pkg)
            .remove("c_" + pkg)
            .apply()
        kvPrefs(pkg).edit().clear().apply()
        val dir = appDir(pkg)
        val ok = !dir.exists() || dir.deleteRecursively()
        return Result(ok, if (ok) "已删除 " + pkg else "删除失败：目录可能被占用")
    }

    fun kvPrefs(pkg: String) = app.getSharedPreferences("kq_kv_" + pkg, Context.MODE_PRIVATE)

    fun putPendingNotify(pkg: String, event: String) {
        runCatching {
            app.getSharedPreferences("kq_notify_" + pkg, Context.MODE_PRIVATE)
                .edit()
                .putString("pending", event)
                .apply()
        }
    }

    fun takePendingNotify(pkg: String): String? {
        val prefs = runCatching { app.getSharedPreferences("kq_notify_" + pkg, Context.MODE_PRIVATE) }.getOrNull() ?: return null
        val value = prefs.getString("pending", "") ?: ""
        if (value.isBlank()) return null
        prefs.edit().remove("pending").apply()
        return value
    }

    fun sharedDir(): File {
        val candidates = ArrayList<File>()
        if (Build.VERSION.SDK_INT < 29) {
            runCatching {
                val pub = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                candidates.add(File(pub, "蜥蜴工具箱"))
            }
        }
        runCatching { app.getExternalFilesDir(null)?.let { candidates.add(File(it, "共享")) } }
        for (dir in candidates) {
            if (dir.exists() || dir.mkdirs()) {
                if (dir.canWrite()) return dir
            }
        }
        return File(app.filesDir, "共享").apply { if (!exists()) mkdirs() }
    }

    private fun indexCacheFile(): File = File(root(), "index.json")

    private fun workingUa(): String {
        val saved = prefs.getString("ua", "") ?: ""
        if (saved.isNotEmpty()) return saved
        return fallbackUas.first()
    }

    private fun uaCandidates(): List<String> {
        val list = ArrayList<String>()
        list.add(workingUa())
        for (item in fallbackUas) if (!list.contains(item)) list.add(item)
        return list
    }

    fun fetch(url: String, target: File, progress: ((Long) -> Unit)? = null): Fetch {
        var lastCode = -1
        var lastMessage = ""
        for (ua in uaCandidates()) {
            val attempt = runCatching {
                val request = Request.Builder().url(url)
                    .header("User-Agent", ua)
                    .header("Accept", "*/*")
                    .header("Cache-Control", "no-cache")
                    .build()
                NbHttp.download.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return Fetch(false, response.code, 0L, "服务器返回 HTTP " + response.code)
                    }
                    val body = response.body ?: return Fetch(false, response.code, 0L, "服务器没有返回内容")
                    val total = body.contentLength()
                    target.delete()
                    var written = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(target).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                written += read
                                if (progress != null && total > 0) progress(written * 100 / total)
                            }
                        }
                    }
                    if (written == 0L) return Fetch(false, response.code, 0L, "下载内容为空")
                    return Fetch(true, response.code, written, "")
                }
            }.getOrElse { Fetch(false, -2, 0L, it.message ?: it.javaClass.simpleName) }
            if (attempt.ok) {
                prefs.edit().putString("ua", ua).apply()
                return attempt
            }
            lastCode = attempt.code
            lastMessage = attempt.message
        }
        return Fetch(false, lastCode, 0L, lastMessage)
    }

    class SharedRoot(val dir: File?, val path: String, val reason: String)

    fun sharedRootCandidates(): List<File> {
        val list = ArrayList<File>()
        runCatching { list.add(Environment.getExternalStorageDirectory()) }
        list.add(File("/storage/emulated/0"))
        list.add(File("/sdcard"))
        runCatching {
            val external = app.getExternalFilesDir(null)
            if (external != null) {
                val volume = external.parentFile?.parentFile?.parentFile
                if (volume != null) list.add(volume)
            }
        }
        return list.distinctBy { runCatching { it.absolutePath }.getOrDefault(it.path) }
    }

    fun sharedRoot(): SharedRoot {
        for (dir in sharedRootCandidates()) {
            val readable = runCatching { dir.exists() && dir.canRead() && dir.listFiles() != null }.getOrDefault(false)
            if (readable) return SharedRoot(dir, runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath), "")
        }
        return SharedRoot(null, "", "手机共享存储一个都读不出来：系统拒绝了文件访问")
    }

    fun storageRoot(): File = sharedRoot().dir ?: Environment.getExternalStorageDirectory()

    fun storageProbe(): List<String> {
        val lines = ArrayList<String>()
        lines.add("系统版本：Android " + Build.VERSION.RELEASE + "（API " + Build.VERSION.SDK_INT + "）")
        lines.add("所有文件访问： " + (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            (if (runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)) "已开启" else "未开启")
        else "API " + Build.VERSION.SDK_INT + " 不需要该权限"))
        val legacy = if (Build.VERSION.SDK_INT >= 33) {
            app.checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES)
        } else {
            app.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        lines.add("存储权限：" + (if (legacy == android.content.pm.PackageManager.PERMISSION_GRANTED) "已授予" else "未授予"))
        for (dir in sharedRootCandidates()) {
            val exists = runCatching { dir.exists() }.getOrDefault(false)
            val canRead = runCatching { dir.canRead() }.getOrDefault(false)
            val canWrite = runCatching { dir.canWrite() }.getOrDefault(false)
            val names = runCatching { dir.listFiles()?.take(5)?.joinToString("、") { it.name } }.getOrNull()
            var count = -1
            runCatching { dir.listFiles() }.getOrNull()?.let { count = it.size }
            lines.add(
                dir.absolutePath + " · 存在 " + (if (exists) "是" else "否") +
                    " · 可读 " + (if (canRead) "是" else "否") +
                    " · 可写 " + (if (canWrite) "是" else "否") +
                    " · 条目 " + (if (count < 0) "读取失败" else count.toString()) +
                    (if (!names.isNullOrBlank()) " · 示例 " + names else "")
            )
        }
        val root = sharedRoot()
        lines.add("当前使用的根目录：" + (root.path.ifBlank { "无" }))
        if (root.reason.isNotBlank()) lines.add("原因：" + root.reason)
        return lines
    }

    fun sharedAccessible(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        }
        return app.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun catalogUrl(): String {
        val saved = prefs.getString("index_url", "") ?: ""
        return if (saved.startsWith("http")) saved else INDEX_URL
    }

    fun setCatalogUrl(url: String) {
        val value = url.trim()
        if (value.startsWith("http")) prefs.edit().putString("index_url", value).apply()
    }

    fun clearCatalogUrl() {
        prefs.edit().remove("index_url").apply()
    }

    fun uploadEndpoint(): String = prefs.getString("upload_url", "") ?: ""

    fun setUploadEndpoint(url: String) {
        prefs.edit().putString("upload_url", url.trim()).apply()
    }

    fun uploadPackage(pkg: String, progress: ((Long) -> Unit)? = null): Fetch {
        val endpoint = uploadEndpoint()
        if (endpoint.isBlank()) return Fetch(false, -1, 0L, "还没有设置上传地址")
        if (!endpoint.startsWith("http")) return Fetch(false, -1, 0L, "上传地址要以 http 或 https 开头")
        val dir = appDir(pkg)
        if (!dir.exists()) return Fetch(false, -1, 0L, "这个程序还没有安装")
        val temp = File(app.cacheDir, pkg + ".kqpg")
        if (temp.exists()) temp.delete()
        val packed = exportPackage(pkg, temp)
        if (!packed.ok) return Fetch(false, -1, 0L, packed.message)
        val digest = sha256(temp)
        val size = temp.length()
        return runCatching {
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file", pkg + ".kqpg", temp.asRequestBody("application/zip".toMediaType()))
                .addFormDataPart("name", title(pkg))
                .addFormDataPart("pkg", pkg)
                .addFormDataPart("version", installedVersion(pkg))
                .addFormDataPart("vcode", installedVcode(pkg).toString())
                .addFormDataPart("size", size.toString())
                .addFormDataPart("sha256", digest)
                .build()
            progress?.invoke(0L)
            val request = Request.Builder().url(endpoint).post(body).build()
            NbHttp.download.newCall(request).execute().use { response ->
                val text = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                progress?.invoke(100L)
                if (!response.isSuccessful) {
                    return Fetch(false, response.code, size, "服务器返回 HTTP " + response.code + (if (text.isBlank()) "" else " · " + text.take(160)))
                }
                temp.delete()
                Fetch(true, response.code, size, if (text.isBlank()) "上传完成" else text.take(200))
            }
        }.getOrElse {
            Fetch(false, -2, 0L, it.message ?: it.javaClass.simpleName)
        }
    }

    fun failureHint(code: Int): String = when {
        code == 403 -> "服务器拒绝了这次请求（HTTP 403）。已自动轮换多种客户端标识仍被拒，通常是当前代理节点或运营商出口被站点限制：关掉代理换网络重试，或用“导入安装包”从本地文件安装。"
        code == 404 -> "服务器上没有这个文件（HTTP 404），该程序可能已被下架"
        code < 0 -> "网络没有通，或者证书校验失败：" + "请检查网络与代理"
        else -> "下载没有成功，HTTP " + code
    }

    fun cachedCatalog(): List<App> {
        val file = indexCacheFile()
        if (file.exists()) {
            runCatching { return parseCatalog(file.readText()) }
        }
        val builtin = runCatching {
            app.assets.open(ASSET_INDEX).bufferedReader().use { it.readText() }
        }.getOrNull()
        if (!builtin.isNullOrBlank()) {
            runCatching { return parseCatalog(builtin) }
        }
        return emptyList()
    }

    suspend fun catalog(force: Boolean = false): Result {
        val remote = withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(catalogUrl())
                    .header("User-Agent", workingUa())
                    .header("Cache-Control", "no-cache")
                    .build()
                NbHttp.plain.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IllegalStateException("目录接口返回 " + response.code)
                    response.body?.string() ?: throw IllegalStateException("目录接口没有返回内容")
                }
            }
        }
        remote.onSuccess { text ->
            val parsed = runCatching { parseCatalog(text) }
            if (parsed.isSuccess && parsed.getOrNull()!!.isNotEmpty()) {
                indexCacheFile().writeText(text)
                return Result(true, "已更新到 " + parsed.getOrNull()!!.size + " 个快程序", "来源：云端官方程序集")
            }
            return Result(false, "目录内容无法解析", text.take(120))
        }
        val cached = cachedCatalog()
        if (cached.isNotEmpty()) {
            return Result(false, "联网失败，已用本机缓存", remote.exceptionOrNull()?.message ?: (if (force) "网络不可用" else "") + "共 " + cached.size + " 个快程序")
        }
        return Result(false, "联网失败且没有缓存", remote.exceptionOrNull()?.message ?: "网络不可用")
    }

    fun parseCatalog(text: String): List<App> {
        val root = JSONObject(text)
        val array = root.optJSONArray("items") ?: return emptyList()
        val raw = ArrayList<App>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val pkg = item.optString("pkg").trim()
            if (pkg.isEmpty()) continue
            val perms = ArrayList<String>()
            val permArray = item.optJSONArray("perms")
            if (permArray != null) {
                for (slot in 0 until permArray.length()) perms.add(permArray.optString(slot))
            }
            raw.add(
                App(
                    pkg = pkg,
                    name = item.optString("name", pkg),
                    version = item.optString("version", "1.0.0"),
                    vcode = item.optInt("vcode", 0),
                    size = item.optLong("size", 0L),
                    sha256 = item.optString("sha256", ""),
                    url = item.optString("url", PKG_BASE + pkg + ".kqpg"),
                    category = item.optString("category", "其他"),
                    desc = item.optString("desc", ""),
                    perms = perms,
                )
            )
        }
        return dedupe(raw)
    }

    private fun dedupe(list: List<App>): List<App> {
        val byName = LinkedHashMap<String, App>()
        for (item in list) {
            val key = item.name.trim()
            val exists = byName[key]
            if (exists == null) {
                byName[key] = item
                continue
            }
            val winner = if (item.size > exists.size) item else exists
            val loser = if (winner === item) exists else item
            byName[key] = winner.copy(
                merged = (winner.merged + listOf(loser.pkg) + loser.merged).distinct(),
                desc = if (winner.desc.length >= loser.desc.length) winner.desc else loser.desc,
            )
        }
        return byName.values.sortedWith(compareBy({ it.category }, { it.name }))
    }

    fun categories(list: List<App> = cachedCatalog()): List<String> {
        val order = listOf("工具", "效率", "生活", "教育", "健康", "开发", "设计", "系统", "安全", "其他")
        val present = list.map { it.category }.distinct()
        val result = ArrayList<String>()
        for (item in order) if (present.contains(item)) result.add(item)
        for (item in present) if (!order.contains(item)) result.add(item)
        return result
    }

    suspend fun install(item: App, verify: Boolean = true): Result = withContext(Dispatchers.IO) {
        try {
            val temp = File(app.cacheDir, "kq_" + item.pkg + ".kqpg")
            val fetched = fetch(item.url, temp)
            if (!fetched.ok) {
                return@withContext Result(false, "安装失败：下载没有成功", failureHint(fetched.code) + " · " + fetched.message)
            }
            if (verify && item.sha256.isNotBlank()) {
                val actual = sha256(temp)
                if (!actual.equals(item.sha256, ignoreCase = true)) {
                    val size = temp.length()
                    temp.delete()
                    return@withContext Result(false, "校验失败，安装包与官方不一致", "期望 " + item.sha256.take(16) + "… 实际 " + actual.take(16) + "…，包大小 " + size + " 字节")
                }
            }
            val stage = File(root(), ".stage_" + item.pkg)
            if (stage.exists()) stage.deleteRecursively()
            stage.mkdirs()
            unzip(temp, stage)
            temp.delete()
            val manifest = File(stage, "manifest.json")
            if (!manifest.exists()) {
                stage.deleteRecursively()
                return@withContext Result(false, "安装包结构不正确", "缺少 manifest.json")
            }
            val stageWww = File(stage, "www")
            if (!File(stageWww, "index.html").exists()) {
                stage.deleteRecursively()
                return@withContext Result(false, "安装包缺少入口页面", "www/index.html 不存在")
            }
            val target = appDir(item.pkg)
            target.mkdirs()
            listOf("www", "res").forEach { name ->
                val old = File(target, name)
                if (old.exists()) old.deleteRecursively()
                val from = File(stage, name)
                if (from.exists()) from.renameTo(File(target, name))
            }
            manifest.copyTo(File(target, "manifest.json"), overwrite = true)
            dataDir(item.pkg)
            stage.deleteRecursively()
            markInstalled(item)
            Result(true, "已安装 " + item.name + " " + item.version, "占用 " + NbToolNet.formatBytes(item.size))
        } catch (e: Throwable) {
            Result(false, "安装失败：" + (e.message ?: e.javaClass.simpleName), e.javaClass.name)
        }
    }

    private fun unzip(zip: File, target: File) {
        ZipInputStream(zip.inputStream().buffered()).use { stream ->
            var entry = stream.nextEntry
            while (entry != null) {
                val name = entry.name.replace('\\', '/')
                if (name.contains("..")) {
                    entry = stream.nextEntry
                    continue
                }
                val out = File(target, name)
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { output -> copyLimited(stream, output) }
                }
                entry = stream.nextEntry
            }
        }
    }

    private fun copyLimited(input: InputStream, output: FileOutputStream) {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { String.format("%02x", it) }
    }

    fun manifest(pkg: String): JSONObject? = runCatching {
        val file = File(appDir(pkg), "manifest.json")
        if (!file.exists()) null else JSONObject(file.readText())
    }.getOrNull()

    fun title(pkg: String): String = manifest(pkg)?.optString("name")?.ifBlank { null } ?: installedName(pkg).ifBlank { pkg }

    fun sizeOnDisk(pkg: String): Long {
        val dir = appDir(pkg)
        if (!dir.exists()) return 0
        var total = 0L
        dir.walkTopDown().forEach { if (it.isFile) total += it.length() }
        return total
    }


    fun importFromFile(source: File): Result {
        return try {
            if (!source.exists() || source.length() == 0L) return Result(false, "文件不存在或为空", source.absolutePath)
            val stage = File(root(), ".import_" + System.currentTimeMillis())
            stage.mkdirs()
            unzip(source, stage)
            val manifestFile = File(stage, "manifest.json")
            if (!manifestFile.exists()) {
                stage.deleteRecursively()
                return Result(false, "不是有效的快程序安装包", "压缩包内缺少 manifest.json，请确认选的是 .kqpg 文件")
            }
            val manifest = JSONObject(manifestFile.readText())
            val pkg = manifest.optString("id").trim()
            if (pkg.isEmpty()) {
                stage.deleteRecursively()
                return Result(false, "安装包缺少包名", "manifest.json 里没有 id 字段")
            }
            if (!File(stage, "www").exists() || !File(File(stage, "www"), "index.html").exists()) {
                stage.deleteRecursively()
                return Result(false, "安装包缺少入口页面", "www/index.html 不存在")
            }
            val perms = ArrayList<String>()
            val array = manifest.optJSONArray("permissions")
            if (array != null) for (index in 0 until array.length()) perms.add(array.optString(index))
            val item = App(
                pkg = pkg,
                name = manifest.optString("name", pkg),
                version = manifest.optString("version", "1.0.0"),
                vcode = manifest.optInt("versionCode", 0),
                size = source.length(),
                sha256 = sha256(source),
                url = manifest.optString("homepage", ""),
                category = manifest.optString("category", "其他"),
                desc = manifest.optString("desc", ""),
                perms = perms,
            )
            installStaged(stage, item)
        } catch (e: Throwable) {
            Result(false, "导入失败：" + (e.message ?: e.javaClass.simpleName), e.javaClass.name)
        }
    }

    private fun installStaged(stage: File, item: App): Result {
        val target = appDir(item.pkg)
        target.mkdirs()
        listOf("www", "res").forEach { name ->
            val old = File(target, name)
            if (old.exists()) old.deleteRecursively()
            val from = File(stage, name)
            if (from.exists()) from.renameTo(File(target, name))
        }
        File(stage, "manifest.json").copyTo(File(target, "manifest.json"), overwrite = true)
        dataDir(item.pkg)
        stage.deleteRecursively()
        markInstalled(item)
        return Result(true, "已安装 " + item.name + " " + item.version, "来源：本地导入包")
    }

    fun exportPackage(pkg: String, target: File): Result {
        return try {
            val dir = appDir(pkg)
            if (!dir.exists()) return Result(false, "这个程序还没有安装", pkg)
            ZipOutputStream(target.outputStream().buffered()).use { zip ->
                val base = dir.toPath()
                dir.walkTopDown().forEach { file ->
                    if (!file.isFile) return@forEach
                    val relative = base.relativize(file.toPath()).toString().replace('\\', '/')
                    if (relative.startsWith("data/")) return@forEach
                    zip.putNextEntry(ZipEntry(relative))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            val size = target.length()
            if (size == 0L) return Result(false, "导出失败", "生成的文件是空的")
            Result(true, "已导出 " + title(pkg), NbToolNet.formatBytes(size) + " · " + target.name)
        } catch (e: Throwable) {
            Result(false, "导出失败：" + (e.message ?: e.javaClass.simpleName), e.javaClass.name)
        }
    }

    fun declaredPermissions(pkg: String): List<String> {
        val manifest = manifest(pkg) ?: return emptyList()
        val array = manifest.optJSONArray("permissions") ?: return emptyList()
        val list = ArrayList<String>()
        for (index in 0 until array.length()) list.add(array.optString(index))
        return list
    }

    fun deniedPermissions(pkg: String): Set<String> {
        val raw = prefs.getString("deny_" + pkg, "") ?: ""
        return raw.split(",").filter { it.isNotBlank() }.toSet()
    }

    fun setPermissionDenied(pkg: String, key: String, denied: Boolean) {
        val set = deniedPermissions(pkg).toMutableSet()
        if (denied) set.add(key) else set.remove(key)
        prefs.edit().putString("deny_" + pkg, set.joinToString(",")).apply()
    }

    fun strictPermissions(): Boolean = prefs.getBoolean("strict", true)

    fun setStrictPermissions(value: Boolean) {
        prefs.edit().putBoolean("strict", value).apply()
    }

    fun gate(pkg: String, key: String): String? {
        if (key.isEmpty()) return null
        val declared = declaredPermissions(pkg)
        if (declared.isEmpty()) return null
        if (deniedPermissions(pkg).contains(key)) return "权限 " + key + " 已被你在本机关闭"
        if (!declared.contains(key)) {
            if (!strictPermissions()) return null
            return "程序没有声明权限 " + key + "，已被拦截；可在菜单里把权限模式改为宽松"
        }
        return null
    }

    fun clearCache(): Result {
        var removed = 0
        runCatching {
            app.cacheDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("kq_")) {
                    if (file.delete()) removed += 1
                }
            }
        }
        return Result(true, "已清理 " + removed + " 个临时安装包")
    }
}
