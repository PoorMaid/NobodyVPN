package io.nekohasekai.sagernet.nobody.core

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

object NbArchive {

    enum class Format(
        val id: String,
        val label: String,
        val ext: String,
        val many: Boolean,
        val password: Boolean,
        val level: Boolean,
        val hint: String,
    ) {
        ZIP("zip", "ZIP", "zip", true, true, true, "通用格式，支持 AES-256 密码与压缩等级"),
        SEVEN_Z("7z", "7Z", "7z", true, false, false, "压缩率最高，使用 LZMA2，不支持密码"),
        TAR("tar", "TAR", "tar", true, false, false, "仅打包不压缩，速度最快"),
        TAR_GZ("targz", "TAR.GZ", "tar.gz", true, false, false, "Linux 通用打包格式"),
        TAR_BZ2("tarbz2", "TAR.BZ2", "tar.bz2", true, false, false, "比 GZ 更小，压缩较慢"),
        TAR_XZ("tarxz", "TAR.XZ", "tar.xz", true, false, false, "体积最小，耗时最长"),
        GZ("gz", "GZ 单文件", "gz", false, false, false, "只对单个文件生效"),
    }

    data class Level(val value: Int, val label: String, val hint: String)

    val levels: List<Level> = listOf(
        Level(0, "仅存储", "不压缩，速度最快"),
        Level(1, "最快", "牺牲体积换取速度"),
        Level(5, "标准", "速度与体积均衡"),
        Level(9, "极限", "体积最小，耗时最长"),
    )

    data class Options(val format: Format, val level: Int, val password: String)

    data class Step(val done: Int, val total: Int, val name: String)

    data class Outcome(val ok: Boolean, val message: String, val count: Int)

    class Cancelled : Exception("已取消")

    fun formatOf(name: String): Format? {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".tar.gz") -> Format.TAR_GZ
            lower.endsWith(".tgz") -> Format.TAR_GZ
            lower.endsWith(".tar.bz2") -> Format.TAR_BZ2
            lower.endsWith(".tbz2") -> Format.TAR_BZ2
            lower.endsWith(".tar.xz") -> Format.TAR_XZ
            lower.endsWith(".txz") -> Format.TAR_XZ
            lower.endsWith(".tar") -> Format.TAR
            lower.endsWith(".7z") -> Format.SEVEN_Z
            lower.endsWith(".zip") -> Format.ZIP
            lower.endsWith(".gz") -> Format.GZ
            lower.endsWith(".bz2") -> Format.TAR_BZ2
            lower.endsWith(".xz") -> Format.TAR_XZ
            else -> null
        }
    }

    fun isArchive(file: File): Boolean = !file.isDirectory && formatOf(file.name) != null

    fun levelLabel(value: Int): String = levels.firstOrNull { it.value == value }?.label ?: "标准"

    fun suggestName(sources: List<File>, format: Format): String {
        val base = when {
            sources.size == 1 && sources[0].isDirectory -> sources[0].name
            sources.size == 1 -> sources[0].name.substringBeforeLast('.', sources[0].name)
            else -> "打包_" + sources.size + "项"
        }
        return base + "." + format.ext
    }

    private data class Item(val name: String, val file: File, val dir: Boolean, val size: Long)

    private fun collect(sources: List<File>): List<Item> {
        val out = ArrayList<Item>()
        for (source in sources) {
            if (source.isDirectory) {
                out.add(Item(source.name + "/", source, true, 0L))
                val base = source.absolutePath.length + 1
                source.walkTopDown().drop(1).forEach { child ->
                    val rel = child.absolutePath.substring(base)
                    val isDir = child.isDirectory
                    out.add(
                        Item(
                            source.name + "/" + rel.replace('\\', '/') + if (isDir) "/" else "",
                            child,
                            isDir,
                            if (isDir) 0L else runCatching { child.length() }.getOrDefault(0L),
                        ),
                    )
                }
            } else if (source.isFile) {
                out.add(Item(source.name, source, false, runCatching { source.length() }.getOrDefault(0L)))
            }
        }
        return out
    }

    fun compress(
        sources: List<File>,
        target: File,
        options: Options,
        cancel: () -> Boolean,
        onStep: (Step) -> Unit,
    ): Outcome {
        if (sources.isEmpty()) return Outcome(false, "没有选择要打包的内容", 0)
        if (options.format == Format.GZ && sources.size != 1) {
            return Outcome(false, "GZ 只能打包单个文件", 0)
        }
        val items = collect(sources)
        if (items.isEmpty()) return Outcome(false, "没有可打包的文件", 0)
        target.parentFile?.let { if (!it.isDirectory) it.mkdirs() }
        return try {
            val count = when (options.format) {
                Format.ZIP -> writeZip(items, target, options, cancel, onStep)
                Format.SEVEN_Z -> writeSevenZ(items, target, cancel, onStep)
                Format.TAR -> writeTar(items, target, 0, cancel, onStep)
                Format.TAR_GZ -> writeTar(items, target, 1, cancel, onStep)
                Format.TAR_BZ2 -> writeTar(items, target, 2, cancel, onStep)
                Format.TAR_XZ -> writeTar(items, target, 3, cancel, onStep)
                Format.GZ -> writeGz(items, target, cancel, onStep)
            }
            if (!target.isFile || target.length() <= 0L) {
                Outcome(false, "压缩包写入为空，请检查剩余空间", count)
            } else {
                Outcome(true, "", count)
            }
        } catch (e: Cancelled) {
            runCatching { target.delete() }
            Outcome(false, "已取消", 0)
        } catch (e: Throwable) {
            runCatching { target.delete() }
            Outcome(false, "压缩失败：" + NbErr.text(e), 0)
        }
    }

    private fun writeZip(
        items: List<Item>,
        target: File,
        options: Options,
        cancel: () -> Boolean,
        onStep: (Step) -> Unit,
    ): Int {
        val zip = net.lingala.zip4j.ZipFile(target)
        if (options.password.isNotBlank()) zip.setPassword(options.password.toCharArray())
        var count = 0
        for (item in items) {
            if (cancel()) throw Cancelled()
            if (item.dir) continue
            val params = net.lingala.zip4j.model.ZipParameters()
            params.fileNameInZip = item.name
            if (options.level == 0) {
                params.compressionMethod = net.lingala.zip4j.model.enums.CompressionMethod.STORE
            } else {
                params.compressionMethod = net.lingala.zip4j.model.enums.CompressionMethod.DEFLATE
                params.compressionLevel = when {
                    options.level <= 1 -> net.lingala.zip4j.model.enums.CompressionLevel.FASTEST
                    options.level >= 9 -> net.lingala.zip4j.model.enums.CompressionLevel.MAXIMUM
                    else -> net.lingala.zip4j.model.enums.CompressionLevel.NORMAL
                }
            }
            if (options.password.isNotBlank()) {
                params.isEncryptFiles = true
                params.encryptionMethod = net.lingala.zip4j.model.enums.EncryptionMethod.AES
                params.aesKeyStrength = net.lingala.zip4j.model.enums.AesKeyStrength.KEY_STRENGTH_256
            }
            item.file.inputStream().use { input -> zip.addStream(input, params) }
            count++
            onStep(Step(count, items.size, item.name))
        }
        return count
    }

    private fun writeSevenZ(items: List<Item>, target: File, cancel: () -> Boolean, onStep: (Step) -> Unit): Int {
        var count = 0
        SevenZOutputFile(target).use { out ->
            for (item in items) {
                if (cancel()) throw Cancelled()
                val entry = SevenZArchiveEntry()
                entry.name = if (item.dir) item.name else item.name
                entry.isDirectory = item.dir
                if (!item.dir) entry.size = item.size
                out.putArchiveEntry(entry)
                if (!item.dir) {
                    item.file.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            if (cancel()) throw Cancelled()
                            out.write(buffer, 0, read)
                        }
                    }
                }
                out.closeArchiveEntry()
                count++
                onStep(Step(count, items.size, item.name))
            }
        }
        return count
    }

    private fun writeTar(
        items: List<Item>,
        target: File,
        kind: Int,
        cancel: () -> Boolean,
        onStep: (Step) -> Unit,
    ): Int {
        val raw = BufferedOutputStream(FileOutputStream(target))
        val stream = when (kind) {
            1 -> GzipCompressorOutputStream(raw)
            2 -> BZip2CompressorOutputStream(raw)
            3 -> XZCompressorOutputStream(raw)
            else -> raw
        }
        var count = 0
        TarArchiveOutputStream(stream).use { tar ->
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            for (item in items) {
                if (cancel()) throw Cancelled()
                val entry = if (item.dir) {
                    TarArchiveEntry(item.name)
                } else {
                    TarArchiveEntry(item.file, item.name)
                }
                tar.putArchiveEntry(entry)
                if (!item.dir) item.file.inputStream().use { it.copyTo(tar) }
                tar.closeArchiveEntry()
                count++
                onStep(Step(count, items.size, item.name))
            }
        }
        return count
    }

    private fun writeGz(items: List<Item>, target: File, cancel: () -> Boolean, onStep: (Step) -> Unit): Int {
        val item = items.firstOrNull { !it.dir } ?: return 0
        if (cancel()) throw Cancelled()
        GzipCompressorOutputStream(BufferedOutputStream(FileOutputStream(target))).use { out ->
            item.file.inputStream().use { it.copyTo(out) }
        }
        onStep(Step(1, 1, item.name))
        return 1
    }

    private fun safeTarget(root: File, name: String): File? {
        val clean = name.replace('\\', '/').trimStart('/')
        if (clean.isEmpty()) return null
        val out = File(root, clean)
        val base = runCatching { root.canonicalPath }.getOrElse { root.absolutePath }
        val path = runCatching { out.canonicalPath }.getOrElse { out.absolutePath }
        if (path != base && !path.startsWith(base + File.separator)) return null
        return out
    }

    fun extract(
        archive: File,
        dest: File,
        password: String,
        cancel: () -> Boolean,
        onStep: (Step) -> Unit,
    ): Outcome {
        val format = formatOf(archive.name) ?: return Outcome(false, "不是可识别的压缩包格式", 0)
        if (!archive.isFile) return Outcome(false, "压缩包不存在", 0)
        if (!dest.isDirectory && !dest.mkdirs()) return Outcome(false, "无法创建目标目录", 0)
        return try {
            val count = when (format) {
                Format.ZIP -> extractZip(archive, dest, password, cancel, onStep)
                Format.SEVEN_Z -> extractSevenZ(archive, dest, password, cancel, onStep)
                Format.TAR -> extractTar(archive, dest, 0, cancel, onStep)
                Format.TAR_GZ -> extractTar(archive, dest, 1, cancel, onStep)
                Format.TAR_BZ2 -> extractTar(archive, dest, 2, cancel, onStep)
                Format.TAR_XZ -> extractTar(archive, dest, 3, cancel, onStep)
                Format.GZ -> extractGz(archive, dest, cancel, onStep)
            }
            Outcome(true, "", count)
        } catch (e: Cancelled) {
            Outcome(false, "已取消", 0)
        } catch (e: Throwable) {
            Outcome(false, "解压失败：" + NbErr.text(e), 0)
        }
    }

    private fun extractZip(
        archive: File,
        dest: File,
        password: String,
        cancel: () -> Boolean,
        onStep: (Step) -> Unit,
    ): Int {
        val zip = net.lingala.zip4j.ZipFile(archive)
        if (zip.isEncrypted) {
            if (password.isBlank()) throw IllegalStateException("该压缩包已加密，请先填写密码")
            zip.setPassword(password.toCharArray())
        }
        val headers = zip.fileHeaders
        var count = 0
        for (header in headers) {
            if (cancel()) throw Cancelled()
            val out = safeTarget(dest, header.fileName) ?: continue
            if (header.isDirectory) {
                out.mkdirs()
            } else {
                out.parentFile?.mkdirs()
                zip.extractFile(header, out.absolutePath)
                count++
            }
            onStep(Step(count, headers.size, header.fileName))
        }
        return count
    }

    private fun extractSevenZ(
        archive: File,
        dest: File,
        password: String,
        cancel: () -> Boolean,
        onStep: (Step) -> Unit,
    ): Int {
        val builder = SevenZFile.builder().setFile(archive)
        if (password.isNotBlank()) builder.setPassword(password.toCharArray())
        var count = 0
        builder.get().use { file ->
            while (true) {
                if (cancel()) throw Cancelled()
                val entry = file.nextEntry ?: break
                val out = safeTarget(dest, entry.name) ?: continue
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { target ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = file.read(buffer)
                            if (read <= 0) break
                            if (cancel()) throw Cancelled()
                            target.write(buffer, 0, read)
                        }
                    }
                    count++
                }
                onStep(Step(count, -1, entry.name))
            }
        }
        return count
    }

    private fun extractTar(
        archive: File,
        dest: File,
        kind: Int,
        cancel: () -> Boolean,
        onStep: (Step) -> Unit,
    ): Int {
        val raw: InputStream = archive.inputStream()
        val stream: InputStream = when (kind) {
            1 -> GzipCompressorInputStream(raw)
            2 -> BZip2CompressorInputStream(raw)
            3 -> XZCompressorInputStream(raw)
            else -> raw
        }
        var count = 0
        TarArchiveInputStream(stream).use { tar ->
            while (true) {
                if (cancel()) throw Cancelled()
                val entry = tar.nextEntry ?: break
                val name = entry.name
                val out = safeTarget(dest, name) ?: continue
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { target -> tar.copyTo(target) }
                    count++
                }
                onStep(Step(count, -1, name))
            }
        }
        return count
    }

    private fun extractGz(archive: File, dest: File, cancel: () -> Boolean, onStep: (Step) -> Unit): Int {
        if (cancel()) throw Cancelled()
        val name = archive.name.removeSuffix(".gz").removeSuffix(".GZ").ifBlank { archive.name + ".out" }
        val out = safeTarget(dest, name) ?: return 0
        GzipCompressorInputStream(archive.inputStream()).use { input ->
            out.outputStream().use { target -> input.copyTo(target) }
        }
        onStep(Step(1, 1, name))
        return 1
    }

    fun uniqueArchive(parent: File, name: String): File {
        var target = File(parent, name)
        if (!target.exists()) return target
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (target.exists() && index < 500) {
            target = File(parent, base + "(" + index + ")" + ext)
            index++
        }
        return target
    }
}
