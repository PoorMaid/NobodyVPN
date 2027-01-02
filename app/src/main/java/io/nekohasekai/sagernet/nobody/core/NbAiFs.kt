package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object NbAiFs {

    const val DIR = "ai_space"
    private const val MAX_FILE = 4 * 1024 * 1024

    @Volatile private var seeded = false

    fun root(context: Context): File {
        val base = File(context.applicationContext.filesDir, DIR)
        if (!base.exists()) base.mkdirs()
        if (!seeded) {
            seeded = true
            runCatching { seed(context.applicationContext, base) }
        }
        return base
    }

    private fun seed(context: Context, base: File) {
        val assets = context.assets
        copy(assets, DIR, base)
    }

    fun seedMissing(context: Context): String {
        val base = root(context)
        val assets = context.assets
        copy(assets, DIR, base)
        return "种子文件已补齐：" + items(context, "").size + " 项"
    }

    fun wipe(context: Context): String {
        val base = root(context)
        var count = 0
        for (file in runCatching { base.listFiles() }.getOrNull().orEmpty()) {
            if (runCatching { file.deleteRecursively() }.getOrDefault(false)) count++
        }
        return "已清空 " + count + " 项"
    }

    private fun copy(assets: android.content.res.AssetManager, path: String, base: File) {
        val children = runCatching { assets.list(path)?.toList().orEmpty() }.getOrDefault(emptyList())
        if (children.isEmpty()) {
            val target = File(base, path.removePrefix(DIR).removePrefix("/"))
            if (target.exists() || target.isDirectory) return
            runCatching {
                target.parentFile?.mkdirs()
                assets.open(path).use { input -> target.outputStream().use { input.copyTo(it) } }
            }
            return
        }
        for (child in children) copy(assets, if (path.isEmpty()) child else path + "/" + child, base)
    }

    fun resolve(context: Context, raw: String): File? {
        val base = root(context)
        val clean = raw.trim().replace('\\', '/').removePrefix("/")
        if (clean.contains("..")) return null
        val target = if (clean.isBlank()) base else File(base, clean)
        val rootPath = runCatching { base.canonicalPath }.getOrNull() ?: return null
        val path = runCatching { target.canonicalPath }.getOrNull() ?: return null
        if (path != rootPath && !path.startsWith(rootPath + File.separator)) return null
        return target
    }

    fun relative(context: Context, file: File): String {
        val base = root(context).absolutePath
        val path = file.absolutePath
        return if (path == base) "" else path.removePrefix(base).removePrefix("/")
    }

    fun list(context: Context, path: String): String {
        val dir = resolve(context, path) ?: return "路径不合法"
        if (!dir.exists()) return "目录不存在：" + path
        if (!dir.isDirectory) return "不是目录：" + path
        val files = runCatching { dir.listFiles() }.getOrNull().orEmpty()
            .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        if (files.isEmpty()) return "（空目录）"
        val builder = StringBuilder()
        for (file in files) {
            if (file.isDirectory) {
                val count = runCatching { file.listFiles()?.size ?: 0 }.getOrDefault(0)
                builder.append("d ").append(file.name).append("/ · ").append(count).append(" 项\n")
            } else {
                builder.append("f ").append(file.name).append(" · ").append(size(file.length())).append("\n")
            }
        }
        return builder.toString().trim()
    }

    fun items(context: Context, path: String): List<Pair<String, Boolean>> {
        val dir = resolve(context, path) ?: return emptyList()
        if (!dir.isDirectory) return emptyList()
        return runCatching { dir.listFiles() }.getOrNull().orEmpty()
            .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
            .map { it.name to it.isDirectory }
    }

    fun tree(context: Context, depth: Int = 3): String {        val base = root(context)
        val builder = StringBuilder()
        walk(base, base, builder, 0, depth.coerceIn(1, 6))
        return if (builder.isEmpty()) "（空目录）" else builder.toString().trim()
    }

    private fun walk(base: File, dir: File, builder: StringBuilder, level: Int, depth: Int) {
        if (level > depth) return
        val files = runCatching { dir.listFiles() }.getOrNull().orEmpty()
            .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        for (file in files) {
            val pad = "  ".repeat(level)
            val rel = relative(base, file)
            if (file.isDirectory) {
                builder.append(pad).append(rel).append("/\n")
                walk(base, file, builder, level + 1, depth)
            } else {
                builder.append(pad).append(rel).append(" · ").append(size(file.length())).append("\n")
            }
        }
    }

    private fun relative(base: File, file: File): String =
        file.absolutePath.removePrefix(base.absolutePath).removePrefix("/")

    fun read(context: Context, path: String, from: Int = 1, to: Int = 0): String {
        val file = resolve(context, path) ?: return "路径不合法"
        if (!file.exists()) return "文件不存在：" + path
        if (file.isDirectory) return "这是目录，用 fs_list 看内容"
        if (file.length() > MAX_FILE) return "文件超过 4 MB，先用 sh 处理或分段读"
        val lines = runCatching { file.readLines() }.getOrDefault(emptyList())
        val start = (from.coerceAtLeast(1)) - 1
        if (start >= lines.size) return "文件只有 " + lines.size + " 行"
        val end = if (to <= 0) minOf(lines.size, start + 400) else minOf(lines.size, to)
        val builder = StringBuilder()
        builder.append(path).append(" · 共 ").append(lines.size).append(" 行，本次 ")
            .append(start + 1).append("-").append(end).append("\n")
        for (index in start until end) {
            builder.append(index + 1).append(": ").append(lines[index]).append("\n")
        }
        return builder.toString().trimEnd()
    }

    fun write(context: Context, path: String, text: String, append: Boolean): String {
        val file = resolve(context, path) ?: return "路径不合法"
        if (text.length > MAX_FILE) return "内容超过 4 MB，拒绝写入"
        if (file.isDirectory) return "这是目录，不能写文件"
        runCatching {
            file.parentFile?.mkdirs()
            if (append && file.exists()) file.appendText(text) else file.writeText(text)
        }.onFailure { return "写入失败：" + (it.message ?: "未知原因") }
        return (if (append) "已追加到 " else "已写入 ") + path + " · " + size(file.length())
    }

    fun replace(context: Context, path: String, find: String, repl: String): String {
        if (find.isEmpty()) return "要替换的内容不能为空"
        val file = resolve(context, path) ?: return "路径不合法"
        if (!file.exists() || file.isDirectory) return "文件不存在：" + path
        val source = runCatching { file.readText() }.getOrNull() ?: return "读取失败"
        var count = 0
        var index = source.indexOf(find)
        while (index >= 0) {
            count++
            index = source.indexOf(find, index + find.length)
        }
        if (count == 0) return "没有找到要替换的内容"
        val next = source.replace(find, repl)
        runCatching { file.writeText(next) }.onFailure { return "写入失败：" + (it.message ?: "未知原因") }
        return "已替换 " + count + " 处 · " + path
    }

    fun delete(context: Context, path: String): String {
        val file = resolve(context, path) ?: return "路径不合法"
        if (file.absolutePath == root(context).absolutePath) return "不能删除 AI 空间根目录"
        if (!file.exists()) return "不存在：" + path
        val ok = runCatching { file.deleteRecursively() }.getOrDefault(false)
        return if (ok) "已删除 " + path else "删除失败：" + path
    }

    fun mkdir(context: Context, path: String): String {
        val file = resolve(context, path) ?: return "路径不合法"
        if (file.exists()) return if (file.isDirectory) "目录已存在" else "同名文件已存在"
        val ok = runCatching { file.mkdirs() }.getOrDefault(false)
        return if (ok) "已创建目录 " + path else "创建失败：" + path
    }

    fun move(context: Context, from: String, to: String): String {
        val src = resolve(context, from) ?: return "源路径不合法"
        val dst = resolve(context, to) ?: return "目标路径不合法"
        if (!src.exists()) return "源不存在：" + from
        val target = if (dst.isDirectory) File(dst, src.name) else dst
        target.parentFile?.mkdirs()
        val ok = runCatching { src.renameTo(target) }.getOrDefault(false)
        if (ok) return "已移动到 " + relative(context, target)
        val copied = runCatching { src.copyRecursively(target, overwrite = true) }.getOrNull()
        if (copied == null) return "移动失败"
        runCatching { src.deleteRecursively() }
        return "已移动到 " + relative(context, target)
    }

    fun grep(context: Context, path: String, pattern: String, limit: Int = 60): String {
        if (pattern.isEmpty()) return "要搜索的内容不能为空"
        val base = resolve(context, path) ?: return "路径不合法"
        if (!base.exists()) return "路径不存在"
        val files = ArrayList<File>()
        if (base.isDirectory) {
            runCatching { base.walkTopDown().filter { it.isFile && it.length() < MAX_FILE }.take(400) }
                .getOrDefault(emptySequence()).forEach { files.add(it) }
        } else {
            files.add(base)
        }
        val builder = StringBuilder()
        var hits = 0
        for (file in files) {
            val lines = runCatching { file.readLines() }.getOrNull() ?: continue
            for ((index, line) in lines.withIndex()) {
                if (!line.contains(pattern)) continue
                builder.append(relative(context, file)).append(":").append(index + 1).append(": ")
                    .append(line.trim().take(160)).append("\n")
                hits++
                if (hits >= limit) break
            }
            if (hits >= limit) break
        }
        return if (hits == 0) "没有匹配" else builder.toString().trimEnd()
    }

    fun size(bytes: Long): String {
        if (bytes < 1024) return bytes.toString() + " B"
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        return String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
    }

    fun usage(context: Context): String {
        val base = root(context)
        var total = 0L
        var count = 0
        runCatching {
            base.walkTopDown().forEach { file ->
                if (file.isFile) {
                    total += file.length()
                    count++
                }
            }
        }
        return count.toString() + " 个文件 · " + size(total) + " · 位置 " + base.absolutePath
    }

    fun memoryBrief(context: Context, limit: Int = 1500): String {
        val dir = resolve(context, "memory") ?: return ""
        if (!dir.isDirectory) return ""
        val builder = StringBuilder()
        val files = runCatching { dir.listFiles() }.getOrNull().orEmpty()
            .filter { it.isFile && it.extension.lowercase() == "md" }
            .sortedBy { it.name }
        for (file in files) {
            val lines = runCatching { file.readLines() }.getOrNull() ?: continue
            val body = lines.take(24).joinToString("\n").trim()
            if (body.isEmpty()) continue
            builder.append("【").append(file.nameWithoutExtension).append("】\n").append(body).append("\n")
            if (builder.length > limit) break
        }
        return builder.toString().take(limit).trim()
    }

    fun sessionSave(context: Context, task: String, ok: Boolean, result: String, tail: String) {
        val builder = StringBuilder()
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        builder.append("时间：").append(stamp).append("\n")
        builder.append("任务：").append(task.take(600)).append("\n")
        builder.append("结果：").append(if (ok) "完成" else "未完成").append("\n")
        builder.append("结论：").append(result.take(1200)).append("\n")
        if (tail.isNotBlank()) builder.append("最后几步：\n").append(tail.take(1200)).append("\n")
        write(context, "session/last.md", builder.toString(), false)
    }

    fun sessionRead(context: Context): String {
        val file = resolve(context, "session/last.md") ?: return ""
        if (!file.exists()) return ""
        return runCatching { file.readText().take(1500) }.getOrDefault("")
    }

    fun dialogAppend(context: Context, task: String, answer: String) {
        if (task.isBlank() && answer.isBlank()) return
        val stamp = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date())
        val builder = StringBuilder()
        builder.append("[").append(stamp).append("] 用户：").append(task.trim().take(300)).append("\n")
        builder.append("[").append(stamp).append("] 助手：").append(answer.trim().take(500)).append("\n\n")
        write(context, "memory/dialog.md", builder.toString(), true)
    }

    fun dialogBrief(context: Context, limit: Int = 2400): String {
        val file = resolve(context, "memory/dialog.md") ?: return ""
        if (!file.exists()) return ""
        val text = runCatching { file.readText() }.getOrDefault("")
        if (text.isBlank()) return ""
        return if (text.length <= limit) text.trim() else text.substring(text.length - limit).trim()
    }

    fun dialogClear(context: Context): String {
        val file = resolve(context, "memory/dialog.md") ?: return "找不到对话记录"
        if (!file.exists()) return "没有对话记录"
        return delete(context, "memory/dialog.md")
    }

    fun helpIndex(context: Context): String {
        val dir = resolve(context, "help") ?: return ""
        val files = runCatching { dir.listFiles() }.getOrNull().orEmpty()
            .filter { it.isFile }
            .sortedBy { it.name }
        val builder = StringBuilder()
        builder.append("AI 空间目录树：\n").append(tree(context, 2)).append("\n\n教程索引（用 fs_read 读全文）：\n")
        for (file in files) {
            val first = runCatching { file.readLines().firstOrNull { it.isNotBlank() } }.getOrNull().orEmpty()
            builder.append("- help/").append(file.name).append(" · ").append(first.take(60)).append("\n")
        }
        return builder.toString().trim()
    }
}
