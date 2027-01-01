package io.nekohasekai.sagernet.nobody.core

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object NbToolExtra {

    private val random = SecureRandom()

    private val b58Alphabet = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val b85Alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz!#$%&()*+-;<=>?@^_`{|}~"

    fun base58Encode(text: String): String {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.isEmpty()) return ""
        var value = BigInteger(1, bytes)
        val base = BigInteger.valueOf(58)
        val builder = StringBuilder()
        while (value >= base) {
            val index = value.mod(base).toInt()
            builder.append(b58Alphabet[index])
            value = value.divide(base)
        }
        builder.append(b58Alphabet[value.toInt()])
        for (byte in bytes) {
            if (byte.toInt() == 0) builder.append('1') else break
        }
        return builder.reverse().toString()
    }

    fun base58Decode(text: String): String {
        val clean = text.trim()
        if (clean.isEmpty()) return ""
        var value = BigInteger.ZERO
        val base = BigInteger.valueOf(58)
        for (char in clean) {
            val index = b58Alphabet.indexOf(char)
            if (index < 0) throw IllegalArgumentException("Base58 含有非法字符：" + char)
            value = value.multiply(base).add(BigInteger.valueOf(index.toLong()))
        }
        var bytes = value.toByteArray()
        if (bytes.size > 1 && bytes[0].toInt() == 0) bytes = bytes.copyOfRange(1, bytes.size)
        var zeros = 0
        for (char in clean) if (char == '1') zeros += 1 else break
        val output = ByteArray(zeros + bytes.size)
        System.arraycopy(bytes, 0, output, zeros, bytes.size)
        return String(output, Charsets.UTF_8)
    }

    fun base85Encode(text: String): String {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val builder = StringBuilder()
        var index = 0
        while (index < bytes.size) {
            val chunk = ByteArray(4)
            val usable = minOf(4, bytes.size - index)
            System.arraycopy(bytes, index, chunk, 0, usable)
            var value = 0L
            for (slot in 0 until 4) {
                value = (value shl 8) + (chunk[slot].toLong() and 0xFF)
            }
            val digits = CharArray(5)
            var rest = value
            for (slot in 4 downTo 0) {
                digits[slot] = b85Alphabet[(rest % 85).toInt()]
                rest /= 85
            }
            builder.append(String(digits, 0, usable + 1))
            index += usable
        }
        return builder.toString()
    }

    fun base85Decode(text: String): String {
        val clean = text.filter { !it.isWhitespace() }
        val output = java.io.ByteArrayOutputStream()
        var index = 0
        while (index < clean.length) {
            val usable = minOf(5, clean.length - index)
            val chunk = clean.substring(index, index + usable)
            var value = 0L
            val padded = StringBuilder(chunk)
            while (padded.length < 5) padded.append('~')
            for (char in padded) {
                val digit = b85Alphabet.indexOf(char)
                if (digit < 0) throw IllegalArgumentException("Base85 含有非法字符：" + char)
                value = value * 85 + digit
            }
            val bytes = byteArrayOf(
                ((value shr 24) and 0xFF).toByte(),
                ((value shr 16) and 0xFF).toByte(),
                ((value shr 8) and 0xFF).toByte(),
                (value and 0xFF).toByte(),
            )
            output.write(bytes, 0, usable - 1)
            index += usable
        }
        return String(output.toByteArray(), Charsets.UTF_8)
    }

    fun jwt(token: String): String {
        val clean = token.trim().removePrefix("Bearer ").trim()
        val parts = clean.split('.')
        if (parts.size < 2) throw IllegalArgumentException("不是有效的 JWT，应为三段 base64url 用点分隔")
        val header = decodeSegment(parts[0])
        val payload = decodeSegment(parts[1])
        val builder = StringBuilder()
        builder.append("组成：").append(parts.size).append(" 段").append(if (parts.size == 3) "，含签名" else "，无签名").append('\n')
        builder.append("头部  header\n").append(formatJson(header)).append("\n\n")
        builder.append("载荷  payload\n").append(formatJson(payload)).append('\n')
        val payloadObject = runCatching { org.json.JSONObject(payload) }.getOrNull()
        if (payloadObject != null) {
            val now = System.currentTimeMillis() / 1000
            builder.append("\n时间校验\n")
            if (payloadObject.has("iat")) builder.append("签发：").append(timeText(payloadObject.optLong("iat"))).append('\n')
            if (payloadObject.has("nbf")) builder.append("生效：").append(timeText(payloadObject.optLong("nbf"))).append('\n')
            if (payloadObject.has("exp")) {
                val exp = payloadObject.optLong("exp")
                val left = exp - now
                builder.append("过期：").append(timeText(exp)).append(if (left > 0) "（还有 " + humanDuration(left) + "）" else "（已过期 " + humanDuration(-left) + "）").append('\n')
            }
            if (!payloadObject.has("exp") && !payloadObject.has("iat")) builder.append("没有 exp 与 iat 字段\n")
        }
        if (parts.size == 3) {
            builder.append("\n签名段长度：").append(parts[2].length).append(" 字符，本工具不做密钥校验")
        }
        return builder.toString()
    }

    private fun decodeSegment(segment: String): String {
        var text = segment.replace('-', '+').replace('_', '/')
        while (text.length % 4 != 0) text += "="
        return String(android.util.Base64.decode(text, android.util.Base64.DEFAULT), Charsets.UTF_8)
    }

    private fun formatJson(text: String): String = runCatching {
        org.json.JSONObject(text).toString(2)
    }.getOrElse {
        runCatching { org.json.JSONArray(text).toString(2) }.getOrElse { text }
    }

    private fun timeText(seconds: Long): String {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.CHINA)
        return format.format(java.util.Date(seconds * 1000)) + " 北京时间"
    }

    private fun humanDuration(seconds: Long): String {
        val days = seconds / 86400
        val hours = (seconds % 86400) / 3600
        val minutes = (seconds % 3600) / 60
        val builder = StringBuilder()
        if (days > 0) builder.append(days).append(" 天 ")
        if (hours > 0) builder.append(hours).append(" 小时 ")
        if (minutes > 0) builder.append(minutes).append(" 分 ")
        if (builder.isEmpty()) builder.append(seconds).append(" 秒")
        return builder.toString().trim()
    }

    fun uuid(count: String, upper: String): String {
        val total = count.trim().toIntOrNull() ?: 1
        if (total < 1 || total > 100) throw IllegalArgumentException("数量请填 1 到 100")
        val builder = StringBuilder()
        for (index in 0 until total) {
            val bytes = ByteArray(16)
            random.nextBytes(bytes)
            bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x40).toByte()
            bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
            val hex = bytes.joinToString("") { String.format("%02x", it) }
            val text = hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-" + hex.substring(12, 16) + "-" +
                hex.substring(16, 20) + "-" + hex.substring(20, 32)
            builder.append(if (upper == "大写") text.uppercase() else text)
            if (index != total - 1) builder.append('\n')
        }
        return builder.toString() + "\n\n来源：系统 SecureRandom，符合 UUID v4 随机版本"
    }

    fun totp(secret: String, digits: String, period: String): String {
        val key = decodeBase32(secret)
        if (key.isEmpty()) throw IllegalArgumentException("密钥不能为空，请填 Base32 密钥（常见于两步验证）")
        val length = digits.trim().toIntOrNull() ?: 6
        val step = period.trim().toIntOrNull() ?: 30
        if (length !in 4..10) throw IllegalArgumentException("位数请填 4 到 10")
        if (step !in 10..120) throw IllegalArgumentException("周期请填 10 到 120 秒")
        val now = System.currentTimeMillis() / 1000
        val counter = now / step
        val code = hotp(key, counter, length)
        val left = step - (now % step)
        val builder = StringBuilder()
        builder.append("当前口令：").append(code).append('\n')
        builder.append("剩余：").append(left).append(" 秒（周期 ").append(step).append(" 秒）\n\n")
        builder.append("接下来三次\n")
        for (offset in 1..3) {
            builder.append(counter + offset).append(" → ").append(hotp(key, counter + offset, length)).append('\n')
        }
        builder.append("\n算法：HMAC-SHA1 动态截断，与主流验证器一致")
        return builder.toString()
    }

    private fun hotp(key: ByteArray, counter: Long, digits: Int): String {
        val data = ByteArray(8)
        var value = counter
        for (index in 7 downTo 0) {
            data[index] = (value and 0xFF).toByte()
            value = value shr 8
        }
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "HmacSHA1"))
        val hash = mac.doFinal(data)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val modulo = Math.pow(10.0, digits.toDouble()).toInt()
        return String.format("%0" + digits + "d", binary % modulo)
    }

    private fun decodeBase32(text: String): ByteArray {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val clean = text.uppercase().replace(" ", "").replace("-", "").trimEnd('=')
        if (clean.isEmpty()) return ByteArray(0)
        val output = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (char in clean) {
            val index = alphabet.indexOf(char)
            if (index < 0) throw IllegalArgumentException("密钥含有非 Base32 字符：" + char)
            buffer = (buffer shl 5) or index
            bits += 5
            if (bits >= 8) {
                bits -= 8
                output.write((buffer shr bits) and 0xFF)
            }
        }
        return output.toByteArray()
    }

    fun charMap(text: String): String {
        if (text.isEmpty()) throw IllegalArgumentException("请输入要查询的字符")
        val builder = StringBuilder()
        var index = 0
        for (char in text) {
            if (index >= 24) {
                builder.append("…（只列前 24 个字符）")
                break
            }
            val code = char.code
            val bytes = char.toString().toByteArray(Charsets.UTF_8)
            builder.append("字符　").append(char).append('\n')
            builder.append("Unicode　U+").append(String.format("%04X", code)).append("（十进制 ").append(code).append("）\n")
            builder.append("UTF-8　").append(bytes.joinToString(" ") { String.format("%02X", it) }).append('\n')
            builder.append("UTF-16　").append(String.format("%04X", code)).append('\n')
            builder.append("HTML 实体　&#").append(code).append(";\n")
            builder.append("URL 编码　%").append(String.format("%02X", bytes[0]))
            for (slot in 1 until bytes.size) builder.append('%').append(String.format("%02X", bytes[slot]))
            builder.append("\n\n")
            index += 1
        }
        return builder.toString().trim()
    }

    fun urlParts(url: String): String {
        val parser = runCatching { java.net.URI(url.trim()) }.getOrElse {
            throw IllegalArgumentException("地址无法解析：" + (it.message ?: "格式不正确"))
        }
        val builder = StringBuilder()
        builder.append("协议　").append(parser.scheme ?: "（无）").append('\n')
        builder.append("主机　").append(parser.host ?: "（无）").append('\n')
        builder.append("端口　").append(if (parser.port > 0) parser.port.toString() else "默认").append('\n')
        builder.append("路径　").append(parser.path ?: "/").append('\n')
        builder.append("参数　").append(if (parser.rawQuery.isNullOrBlank()) "（无）" else "").append('\n')
        if (!parser.rawQuery.isNullOrBlank()) {
            for (pair in parser.rawQuery.split("&")) {
                if (pair.isBlank()) continue
                val key = pair.substringBefore('=')
                val value = if (pair.contains('=')) pair.substringAfter('=') else ""
                builder.append("　").append(decodeUrl(key)).append(" = ").append(decodeUrl(value)).append('\n')
            }
        }
        builder.append("锚点　").append(parser.rawFragment ?: "（无）").append('\n')
        val query = parser.rawQuery ?: ""
        val trackers = listOf("utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "spm", "from", "share_token")
        val hits = trackers.filter { query.contains(it + "=") }
        if (hits.isNotEmpty()) builder.append("\n可能含推广参数：").append(hits.joinToString("、")).append("，可以删掉后再分享")
        return builder.toString().trim()
    }

    private fun decodeUrl(text: String): String = runCatching {
        java.net.URLDecoder.decode(text, "UTF-8")
    }.getOrDefault(text)

    fun markdown(text: String): String {
        if (text.isBlank()) throw IllegalArgumentException("请输入 Markdown 内容")
        val lines = text.split("\n")
        val builder = StringBuilder()
        var inCode = false
        for (raw in lines) {
            val line = raw
            if (line.trimStart().startsWith("```")) {
                inCode = !inCode
                builder.append("<pre><code>")
                continue
            }
            if (inCode) {
                builder.append(escapeHtml(line)).append('\n')
                continue
            }
            val trimmed = line.trim()
            val out = when {
                trimmed.startsWith("###### ") -> "<h6>" + inline(trimmed.removePrefix("###### ")) + "</h6>"
                trimmed.startsWith("##### ") -> "<h5>" + inline(trimmed.removePrefix("##### ")) + "</h5>"
                trimmed.startsWith("#### ") -> "<h4>" + inline(trimmed.removePrefix("#### ")) + "</h4>"
                trimmed.startsWith("### ") -> "<h3>" + inline(trimmed.removePrefix("### ")) + "</h3>"
                trimmed.startsWith("## ") -> "<h2>" + inline(trimmed.removePrefix("## ")) + "</h2>"
                trimmed.startsWith("# ") -> "<h1>" + inline(trimmed.removePrefix("# ")) + "</h1>"
                trimmed.startsWith("> ") -> "<blockquote>" + inline(trimmed.removePrefix("> ")) + "</blockquote>"
                trimmed == "---" || trimmed == "***" -> "<hr>"
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> "<li>" + inline(trimmed.substring(2)) + "</li>"
                trimmed.matches(Regex("^\\d+\\.\\s+.*")) -> "<li>" + inline(trimmed.replaceFirst(Regex("^\\d+\\.\\s+"), "")) + "</li>"
                trimmed.isEmpty() -> ""
                else -> "<p>" + inline(trimmed) + "</p>"
            }
            builder.append(out).append('\n')
        }
        return builder.toString()
    }

    private fun inline(text: String): String {
        var value = escapeHtml(text)
        value = value.replace(Regex("`([^`]+)`"), "<code>$1</code>")
        value = value.replace(Regex("\\*\\*([^*]+)\\*\\*"), "<strong>$1</strong>")
        value = value.replace(Regex("\\*([^*]+)\\*"), "<em>$1</em>")
        value = value.replace(Regex("!\\[([^\\]]*)\\]\\(([^)]+)\\)"), "<img alt=\"$1\" src=\"$2\">")
        value = value.replace(Regex("\\[([^\\]]+)\\]\\(([^)]+)\\)"), "<a href=\"$2\">$1</a>")
        return value
    }

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    fun csv(text: String, mode: String, delimiter: String): String {
        val split = if (delimiter.isBlank()) "," else delimiter
        val rows = ArrayList<List<String>>()
        var field = StringBuilder()
        var row = ArrayList<String>()
        var quoted = false
        var index = 0
        while (index < text.length) {
            val char = text[index]
            when {
                quoted && char == '"' && index + 1 < text.length && text[index + 1] == '"' -> {
                    field.append('"')
                    index += 1
                }
                char == '"' -> quoted = !quoted
                !quoted && text.startsWith(split, index) -> {
                    row.add(field.toString())
                    field = StringBuilder()
                    index += split.length - 1
                }
                !quoted && (char == '\n' || char == '\r') -> {
                    if (char == '\r' && index + 1 < text.length && text[index + 1] == '\n') index += 1
                    row.add(field.toString())
                    field = StringBuilder()
                    if (row.any { it.isNotBlank() }) rows.add(row)
                    row = ArrayList()
                }
                else -> field.append(char)
            }
            index += 1
        }
        row.add(field.toString())
        if (row.any { it.isNotBlank() }) rows.add(row)
        if (rows.isEmpty()) throw IllegalArgumentException("没有解析到任何一行数据")
        return when (mode) {
            "转 JSON" -> {
                if (rows.size < 2) throw IllegalArgumentException("转 JSON 需要至少一行表头")
                val headers = rows.first()
                val array = org.json.JSONArray()
                for (slot in 1 until rows.size) {
                    val objectItem = org.json.JSONObject()
                    for (cell in headers.indices) {
                        objectItem.put(headers[cell].ifBlank { "列" + (cell + 1) }, rows[slot].getOrElse(cell) { "" })
                    }
                    array.put(objectItem)
                }
                array.toString(2)
            }
            "转 SQL" -> {
                if (rows.size < 2) throw IllegalArgumentException("转 SQL 需要至少一行表头")
                val table = "data_table"
                val headers = rows.first()
                val builder = StringBuilder()
                builder.append("CREATE TABLE IF NOT EXISTS ").append(table).append(" (")
                builder.append(headers.joinToString(", ") { "\"" + it.replace("\"", "") + "\" TEXT" })
                builder.append(");\n")
                for (slot in 1 until rows.size) {
                    builder.append("INSERT INTO ").append(table).append(" VALUES (")
                    builder.append(rows[slot].joinToString(", ") { "'" + it.replace("'", "''") + "'" })
                    builder.append(");\n")
                }
                builder.toString()
            }
            else -> {
                val widths = IntArray(rows.maxOf { it.size })
                for (line in rows) {
                    for (cell in line.indices) widths[cell] = maxOf(widths[cell], displayWidth(line[cell]))
                }
                val builder = StringBuilder()
                builder.append("| ").append(rows.first().mapIndexed { cell, value -> pad(value, widths[cell]) }.joinToString(" | ")).append(" |\n")
                builder.append("|").append(widths.joinToString("|") { "-".repeat(it + 2) }).append("|\n")
                for (slot in 1 until rows.size) {
                    builder.append("| ").append(rows[slot].mapIndexed { cell, value -> pad(value, widths[cell]) }.joinToString(" | ")).append(" |\n")
                }
                builder.append("\n共 ").append(rows.size - 1).append(" 行数据，").append(rows.first().size).append(" 列")
                builder.toString()
            }
        }
    }

    private fun displayWidth(text: String): Int {
        var width = 0
        for (char in text) width += if (char.code in 0x2E80..0x9FFF) 2 else 1
        return width
    }

    private fun pad(text: String, width: Int): String {
        val gap = width - displayWidth(text)
        return text + " ".repeat(maxOf(0, gap))
    }

    fun roman(text: String, mode: String): String {
        if (mode == "数字转罗马") {
            var value = text.trim().toIntOrNull() ?: throw IllegalArgumentException("请输入 1 到 3999 的整数")
            if (value !in 1..3999) throw IllegalArgumentException("只支持 1 到 3999")
            val pairs = listOf(
                1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC",
                50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I",
            )
            val builder = StringBuilder()
            for ((number, symbol) in pairs) {
                while (value >= number) {
                    builder.append(symbol)
                    value -= number
                }
            }
            return builder.toString()
        }
        val clean = text.trim().uppercase()
        if (clean.isEmpty()) throw IllegalArgumentException("请输入罗马数字")
        val values = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)
        var total = 0
        var index = 0
        while (index < clean.length) {
            val char = clean[index]
            val value = values[char] ?: throw IllegalArgumentException("含有非法罗马数字字符：" + char)
            val next = if (index + 1 < clean.length) values[clean[index + 1]] ?: 0 else 0
            total += if (value < next) -value else value
            index += 1
        }
        return total.toString()
    }

    fun bit(text: String, mode: String): String {
        when (mode) {
            "文本转二进制" -> {
                val bytes = text.toByteArray(Charsets.UTF_8)
                return bytes.joinToString(" ") { byte -> String.format("%8s", Integer.toBinaryString(byte.toInt() and 0xFF)).replace(' ', '0') }
            }
            "二进制转文本" -> {
                val clean = text.filter { it == '0' || it == '1' }
                if (clean.length % 8 != 0) throw IllegalArgumentException("二进制位数应为 8 的倍数，当前 " + clean.length + " 位")
                val output = java.io.ByteArrayOutputStream()
                var index = 0
                while (index < clean.length) {
                    output.write(Integer.parseInt(clean.substring(index, index + 8), 2))
                    index += 8
                }
                return String(output.toByteArray(), Charsets.UTF_8)
            }
            "文本转字节" -> {
                val bytes = text.toByteArray(Charsets.UTF_8)
                return bytes.joinToString(" ") { String.format("%02X", it) } + "\n\n共 " + bytes.size + " 字节"
            }
            else -> {
                val clean = text.replace(" ", "").replace("\n", "").replace("0x", "").replace(",", "")
                if (clean.length % 2 != 0) throw IllegalArgumentException("十六进制位数应为偶数")
                val output = java.io.ByteArrayOutputStream()
                var index = 0
                while (index < clean.length) {
                    output.write(clean.substring(index, index + 2).toInt(16))
                    index += 2
                }
                return String(output.toByteArray(), Charsets.UTF_8)
            }
        }
    }

    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { String.format("%02x", it) }
    }
}
