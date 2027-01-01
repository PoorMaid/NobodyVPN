package io.nekohasekai.sagernet.nobody.core

import java.io.File
import java.security.MessageDigest

object NbHash {

    fun sha256(file: File): String = digest(file, "SHA-256")

    fun md5(file: File): String = digest(file, "MD5")

    private fun digest(file: File, algorithm: String): String {
        if (!file.isFile) return ""
        return runCatching {
            val md = MessageDigest.getInstance(algorithm)
            file.inputStream().use { input ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    md.update(buffer, 0, read)
                }
            }
            val bytes = md.digest()
            val builder = StringBuilder(bytes.size * 2)
            for (byte in bytes) {
                val value = byte.toInt() and 0xFF
                if (value < 0x10) builder.append('0')
                builder.append(Integer.toHexString(value))
            }
            builder.toString()
        }.getOrDefault("")
    }

    fun short(text: String, head: Int = 16): String {
        if (text.isEmpty()) return "不可读"
        return if (text.length <= head) text else text.substring(0, head) + "…"
    }
}
