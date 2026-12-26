package io.nekohasekai.sagernet.nobody.core

import java.io.File
import java.util.Locale

object NbFmt {

    private val UNITS = arrayOf("B", "KB", "MB", "GB", "TB")

    fun size(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024.0 && index < UNITS.size - 1) {
            value /= 1024.0
            index++
        }
        if (index == 0) return bytes.toString() + " B"
        val digits = if (index >= 3 || value >= 100.0) 1 else 2
        return String.format(Locale.US, "%." + digits + "f %s", value, UNITS[index])
    }

    fun compactSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024.0 && index < UNITS.size - 1) {
            value /= 1024.0
            index++
        }
        if (index == 0) return bytes.toString() + " B"
        return String.format(Locale.US, "%.1f %s", value, UNITS[index])
    }

    fun dirSize(dir: File): Long {
        val files = dir.listFiles() ?: return 0L
        var total = 0L
        for (file in files) {
            total += if (file.isDirectory) dirSize(file) else file.length()
        }
        return total
    }

    fun count(value: Int): String {
        if (value < 1000) return value.toString()
        if (value < 1000000) return String.format(Locale.US, "%.1f 千", value / 1000.0)
        return String.format(Locale.US, "%.1f 万", value / 10000.0)
    }
}