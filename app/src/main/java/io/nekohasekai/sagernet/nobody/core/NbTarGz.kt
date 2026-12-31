package io.nekohasekai.sagernet.nobody.core

import android.system.Os
import android.system.OsConstants
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

object NbTarGz {

    private const val BLOCK = 512
    private const val MAX_ENTRIES = 400_000
    private const val MAX_NAME = 4096

    data class Report(
        val ok: Boolean,
        val entries: Int,
        val files: Int,
        val dirs: Int,
        val links: Int,
        val linksFallback: Int,
        val skipped: Int,
        val bytes: Long,
        val message: String,
    ) {
        fun summary(): String = buildString {
            append("条目 ").append(entries)
            append(" · 文件 ").append(files)
            append(" · 目录 ").append(dirs)
            append(" · 链接 ").append(links)
            if (linksFallback > 0) append("（其中复制落地 ").append(linksFallback).append("）")
            if (skipped > 0) append(" · 跳过 ").append(skipped)
            append(" · 写入 ").append(NbFmt.size(bytes))
        }
    }

    fun extract(
        archive: File,
        root: File,
        isCancelled: () -> Boolean = { false },
        onStep: (Int, Long, String) -> Unit = { _, _, _ -> },
    ): Report {
        var entries = 0
        var files = 0
        var dirs = 0
        var links = 0
        var fallback = 0
        var skipped = 0
        var bytes = 0L
        var message = ""

        val input: InputStream = runCatching {
            BufferedInputStream(GZIPInputStream(archive.inputStream(), 1 shl 16), 1 shl 16)
        }.getOrElse {
            return Report(false, 0, 0, 0, 0, 0, 0, 0L, "这不是可解压的 gzip 包：" + (it.message ?: it.javaClass.simpleName))
        }

        input.use { stream ->
            val header = ByteArray(BLOCK)
            var pendingName: String? = null
            var pendingLink: String? = null
            var pendingSize = -1L
            var pendingMode = -1L

            while (true) {
                if (isCancelled()) {
                    message = "已取消解包"
                    break
                }
                if (entries >= MAX_ENTRIES) {
                    message = "条目数超过上限，可能是异常压缩包"
                    break
                }
                val read = readBlock(stream, header)
                if (read == 0) {
                    message = "压缩包提前结束：已解出 " + entries + " 项后没有结束标记，包可能不完整"
                    break
                }
                if (read < 0) {
                    message = "读取压缩包失败：数据块不足 512 字节"
                    break
                }
                if (isZeroBlock(header)) break

                val check = checksum(header)
                val stored = octal(header, 148, 8)
                if (check >= 0 && stored >= 0 && check != stored) {
                    message = "第 " + (entries + 1) + " 项校验和不匹配（包头损坏或格式不支持）"
                    break
                }

                val size = if (pendingSize >= 0) pendingSize else octal(header, 124, 12)
                val type = header[156].toInt().toChar()
                var name = pendingName ?: cString(header, 0, 100)
                val prefix = cString(header, 345, 155)
                if (pendingName == null && prefix.isNotEmpty()) name = prefix + "/" + name
                var link = pendingLink ?: cString(header, 157, 100)
                val mode = if (pendingMode >= 0) pendingMode else octal(header, 100, 8)

                pendingName = null
                pendingLink = null
                pendingSize = -1L
                pendingMode = -1L

                if (type == 'L' || type == 'K') {
                    val data = readData(stream, size)
                    if (data == null) {
                        message = "读取长文件名记录失败"
                        break
                    }
                    val text = data.toString(Charsets.UTF_8).trimEnd('\u0000')
                    if (type == 'L') pendingName = text else pendingLink = text
                    continue
                }
                if (type == 'x' || type == 'g' || type == 'X') {
                    val data = readData(stream, size)
                    if (data == null) {
                        message = "读取扩展属性记录失败"
                        break
                    }
                    val map = pax(data)
                    map["path"]?.let { pendingName = it }
                    map["linkpath"]?.let { pendingLink = it }
                    map["size"]?.toLongOrNull()?.let { pendingSize = it }
                    continue
                }

                entries++
                val relative = sanitize(name)
                if (relative.isEmpty()) {
                    skipped++
                    skipData(stream, size)
                    continue
                }
                val target = File(root, relative)
                when (type) {
                    '5' -> {
                        if (!target.isDirectory) {
                            if (target.exists()) target.delete()
                            target.mkdirs()
                        }
                        dirs++
                        applyMode(target, mode)
                        skipData(stream, size)
                    }
                    '1' -> {
                        val from = sanitize(link)
                        val source = if (from.isEmpty()) null else File(root, from)
                        ensureParent(target)
                        val placed = if (source != null) linkFile(source, target) else false
                        if (placed) {
                            links++
                        } else if (source != null && copyFile(source, target)) {
                            fallback++
                            files++
                        } else {
                            skipped++
                        }
                        skipData(stream, size)
                    }
                    '2' -> {
                        ensureParent(target)
                        if (target.exists()) target.delete()
                        val placed = symlink(link, target)
                        if (placed) {
                            links++
                        } else if (copyLinkTarget(root, link, target)) {
                            fallback++
                            files++
                        } else {
                            skipped++
                        }
                        skipData(stream, size)
                    }
                    '0', '7', '\u0000' -> {
                        ensureParent(target)
                        if (target.isDirectory) target.deleteRecursively()
                        if (size > 0L) {
                            val wrote = streamTo(stream, target, size)
                            if (wrote < 0) {
                                message = "写入失败：" + relative + " · " + lastIo
                                return@use
                            }
                            bytes += wrote
                        } else {
                            runCatching { target.createNewFile() }
                        }
                        files++
                        applyMode(target, mode)
                    }
                    '3', '4', '6' -> {
                        skipped++
                        skipData(stream, size)
                    }
                    else -> {
                        skipped++
                        skipData(stream, size)
                    }
                }
                if (entries % 32 == 0) onStep(entries, bytes, relative.take(48))
            }
        }

        val ok = message.isEmpty()
        return Report(ok, entries, files, dirs, links, fallback, skipped, bytes, message)
    }

    @Volatile
    var lastIo: String = ""

    fun inspect(archive: File, limit: Int = 12): String {
        val sb = StringBuilder()
        val input = runCatching {
            BufferedInputStream(GZIPInputStream(archive.inputStream(), 1 shl 16), 1 shl 16)
        }.getOrElse { return "无法读取：" + (it.message ?: "未知错误") }
        input.use { stream ->
            val header = ByteArray(BLOCK)
            var count = 0
            while (count < limit) {
                if (readBlock(stream, header) <= 0) break
                if (isZeroBlock(header)) break
                val size = octal(header, 124, 12).coerceAtLeast(0L)
                val type = header[156].toInt().toChar()
                if (type == 'L' || type == 'K' || type == 'x' || type == 'g') {
                    skipData(stream, size)
                    continue
                }
                if (count > 0) sb.append(" / ")
                sb.append(sanitize(cString(header, 0, 100)))
                count++
                skipData(stream, size)
            }
        }
        return if (sb.isEmpty()) "包内没有可读条目" else sb.toString()
    }

    private fun readBlock(stream: InputStream, header: ByteArray): Int {
        var offset = 0
        while (offset < BLOCK) {
            val n = runCatching { stream.read(header, offset, BLOCK - offset) }.getOrDefault(-1)
            if (n < 0) return if (offset == 0) 0 else -1
            if (n == 0) continue
            offset += n
        }
        return offset
    }

    private fun isZeroBlock(header: ByteArray): Boolean {
        for (byte in header) if (byte != 0.toByte()) return false
        return true
    }

    private fun checksum(header: ByteArray): Long {
        var sum = 0L
        for (index in header.indices) {
            sum += if (index in 148..155) 32 else (header[index].toLong() and 0xFF)
        }
        return sum
    }

    private fun octal(field: ByteArray, offset: Int, length: Int): Long {
        val first = field[offset].toLong() and 0xFF
        if (first and 0x80L != 0L) {
            var value = first and 0x7FL
            for (index in 1 until length) value = (value shl 8) or (field[offset + index].toLong() and 0xFF)
            return value
        }
        var value = 0L
        for (index in 0 until length) {
            val c = field[offset + index].toInt() and 0xFF
            if (c == 0 || c == ' '.code || c == 0x0A) continue
            if (c < '0'.code || c > '7'.code) continue
            value = value * 8 + (c - '0'.code)
        }
        return value
    }

    private fun cString(field: ByteArray, offset: Int, length: Int): String {
        var end = offset
        while (end < offset + length && field[end] != 0.toByte()) end++
        if (end == offset) return ""
        return String(field, offset, end - offset, Charsets.UTF_8).trim()
    }

    private fun readData(stream: InputStream, size: Long): ByteArray? {
        if (size <= 0L) return ByteArray(0)
        if (size > 1024L * 1024L) {
            skipData(stream, size)
            return ByteArray(0)
        }
        val data = ByteArray(size.toInt())
        var offset = 0
        while (offset < data.size) {
            val n = runCatching { stream.read(data, offset, data.size - offset) }.getOrDefault(-1)
            if (n <= 0) return null
            offset += n
        }
        val pad = (BLOCK - size % BLOCK) % BLOCK
        if (pad > 0) skipFully(stream, pad)
        return data
    }

    private fun skipData(stream: InputStream, size: Long) {
        if (size <= 0L) return
        val pad = (BLOCK - size % BLOCK) % BLOCK
        skipFully(stream, size + pad)
    }

    private fun skipFully(stream: InputStream, count: Long) {
        var left = count
        val buffer = ByteArray(8192)
        while (left > 0) {
            val n = runCatching { stream.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt()) }.getOrDefault(-1)
            if (n <= 0) return
            left -= n
        }
    }

    private fun streamTo(stream: InputStream, target: File, size: Long): Long {
        var wrote = 0L
        return try {
            FileOutputStream(target).use { output ->
                val buffer = ByteArray(1 shl 16)
                var left = size
                while (left > 0) {
                    val n = stream.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                    if (n <= 0) {
                        lastIo = "包内数据不足，期望 " + size + " 字节，实收 " + wrote
                        return -1L
                    }
                    output.write(buffer, 0, n)
                    left -= n
                    wrote += n
                }
            }
            val pad = (BLOCK - size % BLOCK) % BLOCK
            if (pad > 0) skipFully(stream, pad)
            wrote
        } catch (error: Throwable) {
            lastIo = error.message ?: error.javaClass.simpleName
            -1L
        }
    }

    private fun sanitize(name: String): String {
        if (name.length > MAX_NAME) return ""
        var value = name.replace('\\', '/')
        while (value.startsWith("./")) value = value.substring(2)
        while (value.startsWith("/")) value = value.substring(1)
        if (value == "." || value == "./" || value.isEmpty()) return ""
        val parts = value.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty()) return ""
        for (part in parts) if (part == "..") return ""
        return parts.joinToString("/")
    }

    private fun ensureParent(target: File) {
        val parent = target.parentFile ?: return
        if (!parent.isDirectory) parent.mkdirs()
    }

    private fun applyMode(target: File, mode: Long) {
        if (mode < 0L) return
        val bits = (mode and 0xFFFL).toInt()
        val done = runCatching {
            Os.chmod(target.absolutePath, bits)
            true
        }.getOrDefault(false)
        if (done) return
        runCatching {
            target.setReadable(bits and 0b100100100 != 0, false)
            target.setWritable(bits and 0b010010010 != 0, false)
            target.setExecutable(bits and 0b001001001 != 0, false)
        }
    }

    private fun symlink(source: String, target: File): Boolean {
        if (source.isEmpty()) return false
        return runCatching {
            if (target.exists()) target.delete()
            Os.symlink(source, target.absolutePath)
            true
        }.getOrElse {
            lastIo = "symlink " + (it.message ?: it.javaClass.simpleName)
            false
        }
    }

    private fun linkFile(source: File, target: File): Boolean {
        if (!source.exists()) return false
        return runCatching {
            if (target.exists()) target.delete()
            Os.link(source.absolutePath, target.absolutePath)
            true
        }.getOrElse { false }
    }

    private fun copyLinkTarget(root: File, link: String, target: File): Boolean {
        val relative = sanitize(link)
        if (relative.isEmpty()) return false
        val source = File(root, relative)
        if (!source.exists() || !source.isFile) return false
        return copyFile(source, target)
    }

    private fun copyFile(source: File, target: File): Boolean {
        return runCatching {
            ensureParent(target)
            if (target.exists()) target.delete()
            source.inputStream().use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output, 1 shl 16) }
            }
            runCatching {
                Os.chmod(target.absolutePath, OsConstants.S_IRWXU or OsConstants.S_IRGRP or OsConstants.S_IXGRP or OsConstants.S_IROTH or OsConstants.S_IXOTH)
            }
            true
        }.getOrElse {
            lastIo = "复制 " + source.name + " 失败：" + (it.message ?: it.javaClass.simpleName)
            false
        }
    }

    private fun pax(data: ByteArray): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        var index = 0
        while (index < data.size) {
            val space = indexOf(data, index, ' ')
            if (space <= index) break
            val length = String(data, index, space - index, Charsets.US_ASCII).toIntOrNull() ?: break
            if (length <= 0 || index + length > data.size) break
            val bodyLength = (index + length - space - 2).coerceAtLeast(0)
            if (bodyLength <= 0) break
            val body = String(data, space + 1, bodyLength, Charsets.UTF_8)
            val eq = body.indexOf('=')
            if (eq > 0) map[body.substring(0, eq)] = body.substring(eq + 1)
            index += length
        }
        return map
    }

    private fun indexOf(data: ByteArray, from: Int, ch: Char): Int {
        for (index in from until data.size) if (data[index] == ch.code.toByte()) return index
        return -1
    }
}
