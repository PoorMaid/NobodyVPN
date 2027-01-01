package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.os.Build
import android.os.Environment
import io.nekohasekai.sagernet.ktx.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

object NbKqStore {

    const val INDEX_URL = "https://nobady.bbroot.com/kq/index.json"
    const val PKG_BASE = "https://nobady.bbroot.com/kq/pkgs/"
    const val ASSET_INDEX = "kq/index.json"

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
                val request = Request.Builder().url(INDEX_URL)
                    .header("User-Agent", NbWebHost.UA)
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
            val request = Request.Builder().url(item.url).header("User-Agent", NbWebHost.UA).build()
            NbHttp.download.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("下载失败，HTTP " + response.code)
                val body = response.body ?: throw IllegalStateException("下载内容为空")
                temp.delete()
                FileOutputStream(temp).use { output -> body.byteStream().copyTo(output) }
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
