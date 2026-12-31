package io.nekohasekai.sagernet.nobody.core

import java.io.File
import java.io.RandomAccessFile

object NbElf {

    private const val PT_LOAD = 1
    private const val PT_DYNAMIC = 2
    private const val DT_NULL = 0L
    private const val DT_NEEDED = 1L
    private const val DT_STRTAB = 5L
    private const val DT_SONAME = 14L
    private const val EM_AARCH64 = 183
    private const val EM_ARM = 40

    data class Info(
        val bits: Int,
        val machine: Int,
        val size: Long,
        val needed: List<String>,
        val soname: String,
    ) {
        val archName: String get() = archName(machine)
        val arm64: Boolean get() = bits == 64 && machine == EM_AARCH64
    }

    fun archName(machine: Int): String = when (machine) {
        EM_AARCH64 -> "arm64"
        EM_ARM -> "arm"
        3 -> "x86"
        62 -> "x86_64"
        else -> "机器码 " + machine
    }

    fun inspect(file: File): Info? {
        if (!file.exists() || file.length() < 64L) return null
        return runCatching {
            RandomAccessFile(file, "r").use { handle -> parse(handle, file.length()) }
        }.getOrNull()
    }

    private fun parse(handle: RandomAccessFile, size: Long): Info? {
        val ident = ByteArray(16)
        handle.seek(0)
        handle.readFully(ident)
        if (ident[0] != 0x7f.toByte() || ident[1] != 'E'.code.toByte()) return null
        if (ident[2] != 'L'.code.toByte() || ident[3] != 'F'.code.toByte()) return null
        val bits = if (ident[4] == 2.toByte()) 64 else 32
        if (ident[5] != 1.toByte()) return null
        val machine = u16(handle, 18L)
        val phOff: Long
        val phEnt: Int
        val phNum: Int
        if (bits == 64) {
            phOff = u64(handle, 32L)
            phEnt = u16(handle, 54L)
            phNum = u16(handle, 56L)
        } else {
            phOff = u32(handle, 28L)
            phEnt = u16(handle, 42L)
            phNum = u16(handle, 44L)
        }
        if (phOff <= 0L || phOff >= size || phEnt <= 0 || phNum <= 0 || phNum > 512) return null
        val loads = ArrayList<LongArray>()
        var dynOff = -1L
        var dynSize = 0L
        for (index in 0 until phNum) {
            val base = phOff + index.toLong() * phEnt
            if (base + phEnt > size) break
            val type = u32(handle, base)
            val offset: Long
            val vaddr: Long
            val fileSize: Long
            if (bits == 64) {
                offset = u64(handle, base + 8)
                vaddr = u64(handle, base + 16)
                fileSize = u64(handle, base + 32)
            } else {
                offset = u32(handle, base + 4)
                vaddr = u32(handle, base + 8)
                fileSize = u32(handle, base + 16)
            }
            if (type == PT_LOAD.toLong()) loads.add(longArrayOf(offset, vaddr, fileSize))
            if (type == PT_DYNAMIC.toLong()) {
                dynOff = offset
                dynSize = fileSize
            }
        }
        if (dynOff < 0L || dynOff >= size) return Info(bits, machine, size, emptyList(), "")
        val entrySize = if (bits == 64) 16L else 8L
        val count = (dynSize / entrySize).toInt().coerceIn(0, 4096)
        val neededOffsets = ArrayList<Long>()
        var strTab = -1L
        var sonameOffset = -1L
        for (index in 0 until count) {
            val base = dynOff + index * entrySize
            if (base + entrySize > size) break
            val tag: Long
            val value: Long
            if (bits == 64) {
                tag = u64(handle, base)
                value = u64(handle, base + 8)
            } else {
                tag = u32(handle, base)
                value = u32(handle, base + 4)
            }
            if (tag == DT_NULL) break
            when (tag) {
                DT_NEEDED -> neededOffsets.add(value)
                DT_STRTAB -> strTab = value
                DT_SONAME -> sonameOffset = value
            }
        }
        if (strTab < 0L || loads.isEmpty()) return Info(bits, machine, size, emptyList(), "")
        var strFileOffset = -1L
        var strLimit = 0L
        for (segment in loads) {
            val start = segment[1]
            val end = start + segment[2]
            if (strTab >= start && strTab < end) {
                strFileOffset = segment[0] + (strTab - start)
                strLimit = segment[2] - (strTab - start)
                break
            }
        }
        if (strFileOffset < 0L || strFileOffset >= size) return Info(bits, machine, size, emptyList(), "")
        val capped = strLimit.coerceIn(0L, 65536L).toInt()
        val table = ByteArray(capped)
        handle.seek(strFileOffset)
        val read = runCatching { handle.read(table) }.getOrDefault(0)
        val needed = ArrayList<String>()
        for (offset in neededOffsets) {
            val text = readString(table, read, offset)
            if (text.isNotEmpty()) needed.add(text)
        }
        val soname = readString(table, read, sonameOffset)
        return Info(bits, machine, size, needed, soname)
    }

    private fun readString(table: ByteArray, length: Int, offset: Long): String {
        if (offset < 0L || offset >= length.toLong()) return ""
        var index = offset.toInt()
        val builder = StringBuilder()
        while (index < length && table[index] != 0.toByte() && builder.length < 96) {
            builder.append(table[index].toInt().and(0xff).toChar())
            index++
        }
        return builder.toString()
    }

    fun missing(file: File, dirs: List<File>): List<String> {
        val info = inspect(file) ?: return listOf("无法解析该文件")
        return info.needed.filter { name ->
            dirs.none { dir -> File(dir, name).length() > 0L }
        }
    }

    private fun u16(handle: RandomAccessFile, at: Long): Int {
        handle.seek(at)
        val low = handle.read()
        val high = handle.read()
        if (low < 0 || high < 0) return 0
        return (high shl 8) or low
    }

    private fun u32(handle: RandomAccessFile, at: Long): Long {
        handle.seek(at)
        var value = 0L
        for (index in 0 until 4) {
            val byte = handle.read()
            if (byte < 0) return value
            value = value or (byte.toLong() shl (index * 8))
        }
        return value
    }

    private fun u64(handle: RandomAccessFile, at: Long): Long {
        handle.seek(at)
        var value = 0L
        for (index in 0 until 8) {
            val byte = handle.read()
            if (byte < 0) return value
            value = value or (byte.toLong() shl (index * 8))
        }
        return value
    }
}
