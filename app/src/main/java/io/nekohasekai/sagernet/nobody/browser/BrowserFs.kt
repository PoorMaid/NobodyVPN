package io.nekohasekai.sagernet.nobody.browser

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import io.nekohasekai.sagernet.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BrowserFs {

    enum class Kind { FOLDER, HTML, IMAGE, VIDEO, AUDIO, TEXT, APK, ARCHIVE, OTHER }

    data class Entry(
        val file: File,
        val name: String,
        val folder: Boolean,
        val size: Long,
        val time: Long,
        val kind: Kind,
        val docUri: String? = null,
        val section: Boolean = false,
    ) {
        val key: String get() = docUri ?: file.absolutePath
        val saf: Boolean get() = docUri != null
    }

    val htmlExt = setOf("html", "htm", "xhtml", "shtml", "mht", "mhtml")
    val imageExt = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg", "ico")
    val videoExt = setOf("mp4", "mkv", "webm", "avi", "mov", "flv", "ts", "m3u8", "3gp")
    val audioExt = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "amr")
    val textExt = setOf("txt", "md", "json", "xml", "csv", "log", "yml", "yaml", "ini", "conf", "js", "css", "kt", "java", "py", "sh", "properties", "prop", "cfg", "toml", "gradle", "sql", "html")
    val scriptExt = setOf("sh", "bash", "zsh")
    val archiveExt = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")

    private val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    private val dayFormat = SimpleDateFormat("MM-dd", Locale.getDefault())

    fun kindOf(name: String, folder: Boolean): Kind {
        if (folder) return Kind.FOLDER
        val ext = if (name.contains('.')) name.substringAfterLast('.').lowercase() else ""
        return when {
            htmlExt.contains(ext) -> Kind.HTML
            imageExt.contains(ext) -> Kind.IMAGE
            videoExt.contains(ext) -> Kind.VIDEO
            audioExt.contains(ext) -> Kind.AUDIO
            ext == "apk" || ext == "apks" || ext == "xapk" -> Kind.APK
            textExt.contains(ext) -> Kind.TEXT
            archiveExt.contains(ext) -> Kind.ARCHIVE
            else -> Kind.OTHER
        }
    }

    fun ratioColor(kind: Kind): Int = when (kind) {
        Kind.FOLDER -> 0xFF5C6BC0.toInt()
        Kind.HTML -> 0xFF29B6F6.toInt()
        Kind.IMAGE -> 0xFF26A69A.toInt()
        Kind.VIDEO -> 0xFFEF6C00.toInt()
        Kind.AUDIO -> 0xFF7E57C2.toInt()
        Kind.TEXT -> 0xFF42A5F5.toInt()
        Kind.APK -> 0xFF66BB6A.toInt()
        Kind.ARCHIVE -> 0xFFAB47BC.toInt()
        Kind.OTHER -> 0xFF78909C.toInt()
    }

    fun iconOf(kind: Kind): Int = when (kind) {
        Kind.FOLDER -> R.drawable.ic_baseline_folder_24
        Kind.HTML -> R.drawable.ic_baseline_code_24
        Kind.IMAGE -> R.drawable.ic_nobody_file_image
        Kind.VIDEO -> R.drawable.ic_nobody_file_video
        Kind.AUDIO -> R.drawable.ic_nobody_file_audio
        Kind.TEXT -> R.drawable.ic_action_description
        Kind.APK -> R.drawable.ic_nobody_file_apk
        Kind.ARCHIVE -> R.drawable.ic_nobody_file_generic
        Kind.OTHER -> R.drawable.ic_nobody_file_generic
    }

    fun kindLabel(kind: Kind): String = when (kind) {
        Kind.FOLDER -> "文件夹"
        Kind.HTML -> "网页"
        Kind.IMAGE -> "图片"
        Kind.VIDEO -> "视频"
        Kind.AUDIO -> "音频"
        Kind.TEXT -> "文本"
        Kind.APK -> "安装包"
        Kind.ARCHIVE -> "压缩包"
        Kind.OTHER -> "文件"
    }

    fun mimeOf(kind: Kind): String = when (kind) {
        Kind.HTML -> "text/html"
        Kind.IMAGE -> "image/*"
        Kind.VIDEO -> "video/*"
        Kind.AUDIO -> "audio/*"
        Kind.TEXT -> "text/plain"
        Kind.APK -> "application/vnd.android.package-archive"
        Kind.ARCHIVE -> "application/octet-stream"
        else -> "*/*"
    }

    @Volatile
    var lastError = ""

    fun takeError(): String {
        val text = lastError
        lastError = ""
        return text
    }

    fun list(dir: File, showHidden: Boolean, query: String): List<Entry> {
        val rule = io.nekohasekai.sagernet.nobody.core.NbQuery.parse(query)
        var entries = directEntries(dir)
        if (entries == null) entries = privilegedEntries(dir)
        val out = ArrayList<Entry>(entries.size)
        for (item in entries) {
            if (!showHidden && item.name.startsWith(".")) continue
            if (!rule.hit(item.name)) continue
            out.add(item)
        }
        out.sortWith(compareByDescending<Entry> { it.folder }.thenBy { it.name.lowercase() })
        return out
    }

    fun escalatedList(dir: File): Boolean = directEntries(dir) == null && privilegedEntries(dir).isNotEmpty()

    private fun directEntries(dir: File): List<Entry>? {
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return null
        val out = ArrayList<Entry>(files.size)
        for (file in files) {
            val folder = file.isDirectory
            out.add(
                Entry(
                    file = file,
                    name = file.name,
                    folder = folder,
                    size = if (folder) 0 else runCatching { file.length() }.getOrDefault(0L),
                    time = runCatching { file.lastModified() }.getOrDefault(0L),
                    kind = kindOf(file.name, folder),
                ),
            )
        }
        return out
    }

    private fun privilegedEntries(dir: File): List<Entry> {
        val path = shellQuote(dir.absolutePath)
        val result = io.nekohasekai.sagernet.nobody.core.NbPriv.execAny(app, "ls -1Ap " + path, 20)
        if (!result.ok && result.output.isBlank()) {
            lastError = "读取 " + dir.absolutePath + " 失败 · " + io.nekohasekai.sagernet.nobody.core.NbPriv.label(result.channel) +
                " 通道退出码 " + result.code + " · 需要提权或该目录无访问权限"
            return emptyList()
        }
        lastError = ""
        val base = dir.absolutePath
        val out = ArrayList<Entry>()
        for (line in result.output.lineSequence()) {
            val raw = line.trim()
            if (raw.isEmpty() || raw.startsWith("ls:") || raw == "./" || raw == "../") continue
            val folder = raw.endsWith("/")
            val name = if (folder) raw.dropLast(1) else raw
            val file = File(base, name)
            val detail = entryDetail(file)
            out.add(
                Entry(
                    file = file,
                    name = name,
                    folder = folder,
                    size = if (folder) 0 else detail.first,
                    time = detail.second,
                    kind = kindOf(name, folder),
                ),
            )
        }
        return out
    }

    private fun entryDetail(file: File): Pair<Long, Long> {
        val result = io.nekohasekai.sagernet.nobody.core.NbPriv.execAny(
            app,
            "stat -c '%s|%Y' " + shellQuote(file.absolutePath),
            10,
        )
        if (!result.ok) return 0L to 0L
        val text = result.output.trim()
        val size = text.substringBefore("|").toLongOrNull() ?: 0L
        val time = text.substringAfter("|", "").trim().toLongOrNull() ?: 0L
        return size to (time * 1000L)
    }

    fun searchDeep(dir: File, query: String, limit: Int = 400): List<Entry> {
        val rule = io.nekohasekai.sagernet.nobody.core.NbQuery.parse(query)
        if (rule.isEmpty) return emptyList()
        val out = ArrayList<Entry>()
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        var guard = 0
        while (stack.isNotEmpty() && out.size < limit && guard < 20000) {
            guard++
            val current = stack.removeLast()
            val children = runCatching { current.listFiles() }.getOrNull() ?: continue
            for (file in children) {
                if (file.name.startsWith(".")) continue
                val folder = file.isDirectory
                if (rule.hit(file.name)) {
                    out.add(
                        Entry(
                            file = file,
                            name = file.name,
                            folder = folder,
                            size = if (folder) 0 else runCatching { file.length() }.getOrDefault(0L),
                            time = runCatching { file.lastModified() }.getOrDefault(0L),
                            kind = kindOf(file.name, folder),
                        ),
                    )
                }
                if (folder) stack.addLast(file)
            }
        }
        out.sortWith(compareByDescending<Entry> { it.folder }.thenBy { it.name.lowercase() })
        return out
    }

    fun sizeText(bytes: Long): String = io.nekohasekai.sagernet.nobody.core.NbFmt.size(bytes)

    fun extensionOf(file: File): String =
        if (file.name.contains('.')) file.name.substringAfterLast('.').lowercase() else ""

    fun folderSize(dir: File): Long {
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        var guard = 0
        while (stack.isNotEmpty() && guard < 20000) {
            guard++
            val current = stack.removeLast()
            val children = runCatching { current.listFiles() }.getOrNull() ?: continue
            for (file in children) {
                if (file.isDirectory) stack.addLast(file) else total += runCatching { file.length() }.getOrDefault(0L)
            }
        }
        return total
    }

    private val stampFormat = SimpleDateFormat("yy-MM-dd HH:mm", Locale.getDefault())

    fun stamp(time: Long): String {
        if (time <= 0L) return ""
        return stampFormat.format(Date(time))
    }

    fun timeText(time: Long): String {
        if (time <= 0L) return ""
        val date = Date(time)
        val now = System.currentTimeMillis()
        return if (now - time < 12L * 3600L * 1000L) dayFormat.format(date) else timeFormat.format(date)
    }

    fun allAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        }
        return context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun requestAll(activity: Activity): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return runCatching {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                intent.data = Uri.parse("package:" + activity.packageName)
                activity.startActivity(intent)
                true
            }.getOrElse {
                runCatching {
                    activity.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    true
                }.getOrDefault(false)
            }
        }
        val missing = ArrayList<String>()
        if (activity.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            missing.add(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        if (activity.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            missing.add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (missing.isEmpty()) {
            io.nekohasekai.sagernet.nobody.NbUi.toast(activity, "存储权限已经给了，仍然读不到就说明系统版本受限")
            return false
        }
        return runCatching {
            activity.requestPermissions(missing.toTypedArray(), 0x4b51)
            true
        }.getOrDefault(false)
    }

    fun roots(context: Context): List<Pair<String, File>> {
        val out = ArrayList<Pair<String, File>>()
        val primary = Environment.getExternalStorageDirectory()
        out.add("内部存储" to primary)
        out.add("下载" to File(primary, Environment.DIRECTORY_DOWNLOADS))
        out.add("文档" to File(primary, Environment.DIRECTORY_DOCUMENTS))
        out.add("图片" to File(primary, Environment.DIRECTORY_PICTURES))
        out.add("视频" to File(primary, Environment.DIRECTORY_MOVIES))
        out.add("音乐" to File(primary, Environment.DIRECTORY_MUSIC))
        out.add("相机" to File(primary, Environment.DIRECTORY_DCIM))
        val external = runCatching { context.getExternalFilesDirs(null) }.getOrNull().orEmpty()
        for (dir in external) {
            if (dir == null) continue
            val storage = storageRootOf(dir) ?: continue
            if (storage.absolutePath == primary.absolutePath) continue
            val label = "存储卡 " + (storage.name.ifBlank { "外置" })
            if (out.none { it.second.absolutePath == storage.absolutePath }) out.add(label to storage)
        }
        out.add("本应用" to (context.getExternalFilesDir(null) ?: context.filesDir))
        return out
    }

    private fun storageRootOf(dir: File): File? {
        var current: File? = dir
        var guard = 0
        while (current != null && guard < 12) {
            guard++
            val parent = current.parentFile
            if (parent == null) return null
            if (parent.absolutePath == "/storage" || parent.absolutePath == "/mnt") return current
            if (current.name.equals("Android", true)) return parent
            current = parent
        }
        return null
    }

    fun share(context: Context, files: List<File>) {
        if (files.isEmpty()) return
        val uris = ArrayList<Uri>()
        for (file in files) {
            val uri = uriOf(context, file) ?: continue
            uris.add(uri)
        }
        if (uris.isEmpty()) {
            io.nekohasekai.sagernet.nobody.NbUi.toast(context, "没有可分享的文件")
            return
        }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeOf(kindOf(files.first().name, files.first().isDirectory))
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(Intent.createChooser(intent, "分享文件")) }
    }

    fun openWith(context: Context, file: File): Boolean {
        val uri = uriOf(context, file) ?: return false
        val kind = kindOf(file.name, false)
        val intent = Intent(Intent.ACTION_VIEW)
        intent.setDataAndType(uri, mimeOf(kind))
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (kind == Kind.APK) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun uriOf(context: Context, file: File): Uri? = runCatching {
        FileProvider.getUriForFile(context, context.packageName + ".cache", file)
    }.getOrNull()

    fun fileUriOf(file: File): String = "file://" + file.absolutePath

    fun copyInto(source: File, targetDir: File): File? {
        val target = File(targetDir, uniqueName(targetDir, source.name))
        return if (copyTree(source, target)) target else null
    }

    fun copyTree(source: File, target: File): Boolean {
        if (!source.exists()) return false
        if (source.absolutePath == target.absolutePath) return true
        if (source.isDirectory) {
            val direct = runCatching {
                target.mkdirs()
                source.copyRecursively(target, overwrite = true)
                sameTree(source, target)
            }.getOrDefault(false)
            if (direct) return true
            delete(target)
            runCatching { target.mkdirs() }
            io.nekohasekai.sagernet.nobody.core.NbPriv.execAny(
                app,
                "cp -a " + shellQuote(source.absolutePath) + "/. " + shellQuote(target.absolutePath) + "/",
                600,
            )
            return sameTree(source, target)
        }
        val direct = runCatching {
            source.inputStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output, 1 shl 16) }
            }
            target.length() == source.length()
        }.getOrDefault(false)
        if (direct) return true
        io.nekohasekai.sagernet.nobody.core.NbPriv.execAny(
            app,
            "cp -a " + shellQuote(source.absolutePath) + " " + shellQuote(target.absolutePath),
            600,
        )
        return target.isFile && target.length() == source.length()
    }

    fun moveInto(source: File, targetDir: File): File? {
        if (!source.exists()) return null
        val target = File(targetDir, uniqueName(targetDir, source.name))
        if (source.absolutePath == target.absolutePath) return source
        val before = treeMap(source)
        val renamed = runCatching { source.renameTo(target) }.getOrDefault(false)
        if (renamed && !source.exists() && target.exists() && sameMap(before, treeMap(target))) return target
        if (renamed && target.exists()) delete(target)
        val moved = io.nekohasekai.sagernet.nobody.core.NbPriv.execAny(
            app,
            "mv " + shellQuote(source.absolutePath) + " " + shellQuote(target.absolutePath),
            600,
        )
        if (moved.ok && !source.exists() && target.exists() && sameMap(before, treeMap(target))) return target
        if (!copyTree(source, target)) {
            delete(target)
            return null
        }
        if (!sameMap(before, treeMap(target))) {
            delete(target)
            return null
        }
        delete(source)
        return target
    }

    fun treeMap(root: File): Map<String, Long> {
        val out = HashMap<String, Long>()
        if (!root.exists()) return out
        if (root.isFile) {
            out["."] = runCatching { root.length() }.getOrDefault(0L)
            return out
        }
        out["."] = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        var guard = 0
        while (stack.isNotEmpty()) {
            guard++
            if (guard > 200_000) break
            val dir = stack.removeLast()
            val list = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (item in list) {
                val relative = item.absolutePath.removePrefix(root.absolutePath).trimStart('/')
                val isDir = runCatching { item.isDirectory }.getOrDefault(false)
                if (isDir) {
                    out[relative] = 0L
                    stack.addLast(item)
                } else {
                    out[relative] = runCatching { item.length() }.getOrDefault(0L)
                }
            }
        }
        return out
    }

    fun sameTree(source: File, target: File): Boolean = sameMap(treeMap(source), treeMap(target))

    fun sameMap(source: Map<String, Long>, target: Map<String, Long>): Boolean {
        if (source.size != target.size) return false
        for ((key, value) in source) {
            if (target[key] != value) return false
        }
        return true
    }

    fun delete(file: File): Boolean {
        if (trashEnabled() && !isTrashPath(file)) {
            if (moveToTrash(file)) return true
        }
        return deleteDirect(file)
    }

    fun deleteDirect(file: File): Boolean {
        val ok = runCatching { file.deleteRecursively() }.getOrDefault(false)
        if (ok) return true
        io.nekohasekai.sagernet.nobody.core.NbPriv.execAny(app, "rm -rf " + shellQuote(file.absolutePath), 120)
        return !file.exists() && !privilegedExists(file)
    }

    fun privilegedExists(file: File): Boolean {
        val result = io.nekohasekai.sagernet.nobody.core.NbPriv.execAny(
            app,
            "ls -d " + shellQuote(file.absolutePath),
            10,
        )
        return result.ok && result.output.contains(file.name)
    }

    fun trashDir(): File = File(Environment.getExternalStorageDirectory(), ".nobody_trash")

    fun trashEnabled(): Boolean = BrowserStore.trashEnabled

    private fun isTrashPath(file: File): Boolean = file.absolutePath.startsWith(trashDir().absolutePath)

    data class TrashEntry(
        val id: String,
        val file: File,
        val origin: String,
        val time: Long,
        val size: Long,
        val folder: Boolean,
    ) {
        val name: String get() = file.name.substringAfter('_')
    }

    fun moveToTrash(file: File): Boolean {
        val dir = trashDir()
        if (!dir.isDirectory && !dir.mkdirs()) {
            io.nekohasekai.sagernet.nobody.core.NbPriv.execAny(app, "mkdir -p " + shellQuote(dir.absolutePath), 30)
        }
        if (!dir.isDirectory) return false
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val base = stamp + "_" + file.name
        var target = File(dir, base)
        var index = 1
        while (target.exists()) {
            target = File(dir, base + "-" + index)
            index++
        }
        if (!copyTree(file, target)) return false
        if (!sameTree(file, target)) {
            delete(target)
            return false
        }
        delete(file)
        if (file.exists()) return false
        writeTrashMeta(target, file.absolutePath, file.isDirectory)
        return true
    }

    private fun writeTrashMeta(target: File, origin: String, folder: Boolean) {
        runCatching {
            val meta = File(target.parentFile, target.name + ".nbmeta")
            meta.writeText(origin + "\n" + (if (folder) "1" else "0") + "\n" + System.currentTimeMillis())
        }
    }

    fun trashEntries(): List<TrashEntry> {
        val dir = trashDir()
        val list = runCatching { dir.listFiles() }.getOrNull().orEmpty()
        val out = ArrayList<TrashEntry>()
        for (item in list) {
            if (item.name.endsWith(".nbmeta")) continue
            if (!item.exists()) continue
            val meta = File(dir, item.name + ".nbmeta")
            val lines = runCatching { meta.readLines() }.getOrNull().orEmpty()
            val origin = lines.getOrNull(0).orEmpty()
            val folder = lines.getOrNull(1) == "1"
            val time = lines.getOrNull(2)?.toLongOrNull() ?: runCatching { item.lastModified() }.getOrDefault(0L)
            val size = if (folder) runCatching { io.nekohasekai.sagernet.nobody.core.NbStorage.folderSize(item) }.getOrDefault(0L)
            else runCatching { item.length() }.getOrDefault(0L)
            out.add(TrashEntry(item.name, item, origin, time, size, folder))
        }
        out.sortByDescending { it.time }
        return out
    }

    fun restoreTrash(entry: TrashEntry): Boolean {
        val origin = entry.origin
        if (origin.isBlank()) return false
        val parent = File(origin).parentFile ?: return false
        if (!parent.isDirectory && !parent.mkdirs()) return false
        val target = File(parent, File(origin).name)
        if (target.exists()) return false
        val moved = runCatching { entry.file.renameTo(target) }.getOrDefault(false)
        val ok = moved || copyTree(entry.file, target)
        if (!ok || !target.exists()) return false
        if (entry.file.exists()) delete(entry.file)
        runCatching { File(entry.file.parentFile, entry.file.name + ".nbmeta").delete() }
        return true
    }

    fun eraseTrash(entry: TrashEntry): Boolean {
        val ok = delete(entry.file)
        runCatching { File(entry.file.parentFile, entry.file.name + ".nbmeta").delete() }
        return ok
    }

    fun clearTrash(): Int {
        var count = 0
        for (entry in trashEntries()) {
            if (eraseTrash(entry)) count++
        }
        return count
    }

    fun uniqueName(dir: File, name: String): String {
        if (!File(dir, name).exists()) return name
        val base: String
        val ext: String
        if (name.contains('.') && !name.startsWith(".")) {
            base = name.substringBeforeLast('.')
            ext = "." + name.substringAfterLast('.')
        } else {
            base = name
            ext = ""
        }
        var index = 1
        while (index < 500) {
            val candidate = base + " (" + index + ")" + ext
            if (!File(dir, candidate).exists()) return candidate
            index++
        }
        return base + "_" + System.currentTimeMillis() + ext
    }

    fun shellQuote(path: String): String = "'" + path.replace("'", "'\\''") + "'"

    fun parentOf(dir: File): File? {
        val parent = dir.parentFile ?: return null
        if (dir.absolutePath == Environment.getExternalStorageDirectory().absolutePath) return null
        return parent
    }

    fun writableHint(context: Context, dir: File): String? {
        if (allAllowed(context)) return null
        if (io.nekohasekai.sagernet.nobody.core.NbPriv.escalated(context)) return null
        val path = dir.absolutePath
        if (!path.startsWith("/storage")) return null
        return "需要「所有文件访问权限」才能修改共享存储，点上方授权；也可以在提权与权限中启用 Root 或 Shizuku 通道"
    }

    private val app: Context
        get() = io.nekohasekai.sagernet.SagerNet.application
}