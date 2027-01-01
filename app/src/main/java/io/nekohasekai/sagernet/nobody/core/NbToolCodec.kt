package io.nekohasekai.sagernet.nobody.core

import android.util.Base64
import java.math.BigInteger
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object NbToolCodec {

    private const val B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val RADIX_DIGITS = "0123456789abcdefghijklmnopqrstuvwxyz"

    private val morse = mapOf(
        'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".", 'F' to "..-.",
        'G' to "--.", 'H' to "....", 'I' to "..", 'J' to ".---", 'K' to "-.-", 'L' to ".-..",
        'M' to "--", 'N' to "-.", 'O' to "---", 'P' to ".--.", 'Q' to "--.-", 'R' to ".-.",
        'S' to "...", 'T' to "-", 'U' to "..-", 'V' to "...-", 'W' to ".--", 'X' to "-..-",
        'Y' to "-.--", 'Z' to "--..",
        '0' to "-----", '1' to ".----", '2' to "..---", '3' to "...--", '4' to "....-",
        '5' to ".....", '6' to "-....", '7' to "--...", '8' to "---..", '9' to "----.",
        '.' to ".-.-.-", ',' to "--..--", '?' to "..--..", '!' to "-.-.--", '/' to "-..-.",
        '(' to "-.--.", ')' to "-.--.-", '&' to ".-...", ':' to "---...", ';' to "-.-.-.",
        '=' to "-...-", '+' to ".-.-.", '-' to "-....-", '_' to "..--.-", '"' to ".-..-.",
        '$' to "...-..-", '@' to ".--.-.", '\'' to ".----.",
    )

    private val morseReverse = morse.entries.associate { it.value to it.key }

    fun base64Encode(text: String): String =
        Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    fun base64Decode(text: String): String {
        val raw = text.replace(Regex("[\\r\\n\\s]"), "")
        if (raw.isEmpty()) throw IllegalArgumentException("内容为空，没有可解码的数据")
        val bytes = try {
            Base64.decode(raw, Base64.NO_WRAP or Base64.URL_SAFE)
        } catch (e: Throwable) {
            try {
                Base64.decode(raw, Base64.NO_WRAP)
            } catch (t: Throwable) {
                throw IllegalArgumentException("不是合法的 Base64 内容，请检查是否被截断或混入了其他字符")
            }
        }
        return String(bytes, Charsets.UTF_8)
    }

    fun base64UrlEncode(text: String): String =
        Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP or Base64.URL_SAFE)

    fun urlEncode(text: String): String = URLEncoder.encode(text, "UTF-8")

    fun urlDecode(text: String): String = try {
        URLDecoder.decode(text, "UTF-8")
    } catch (e: Throwable) {
        throw IllegalArgumentException("URL 编码格式不正确，例如 %ZZ 这类非法转义")
    }

    fun hexEncode(text: String, upper: Boolean = false, spaced: Boolean = false): String {
        val sb = StringBuilder()
        for (b in text.toByteArray(Charsets.UTF_8)) {
            val v = (b.toInt() and 0xFF).toString(16).padStart(2, '0')
            sb.append(if (upper) v.uppercase() else v)
            if (spaced) sb.append(' ')
        }
        return sb.toString().trim()
    }

    fun hexDecode(text: String): String {
        val cleaned = text.replace(Regex("0[xX]"), "").replace(Regex("[\\s,:;\\-]"), "")
        if (cleaned.isEmpty()) throw IllegalArgumentException("内容为空，没有可解码的数据")
        if (cleaned.length % 2 != 0) throw IllegalArgumentException("十六进制字符个数为奇数（" + cleaned.length + " 个），无法还原成字节")
        val out = ByteArray(cleaned.length / 2)
        for (i in out.indices) {
            val high = Character.digit(cleaned[i * 2], 16)
            val low = Character.digit(cleaned[i * 2 + 1], 16)
            if (high < 0 || low < 0) throw IllegalArgumentException("第 " + (i + 1) + " 个字节不是合法十六进制")
            out[i] = ((high shl 4) or low).toByte()
        }
        return String(out, Charsets.UTF_8)
    }

    fun unicodeEscape(text: String): String {
        val sb = StringBuilder()
        for (c in text) {
            if (c.code in 32..126) sb.append(c) else sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
        }
        return sb.toString()
    }

    fun unicodeUnescape(text: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 5 < text.length && (text[i + 1] == 'u' || text[i + 1] == 'U')) {
                val hex = text.substring(i + 2, i + 6)
                val code = hex.toIntOrNull(16)
                if (code != null) {
                    sb.append(code.toChar())
                    i += 6
                    continue
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    fun base32Encode(text: String): String {
        val data = text.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                sb.append(B32[(buffer shr (bits - 5)) and 0x1F])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(B32[(buffer shl (5 - bits)) and 0x1F])
        while (sb.length % 8 != 0) sb.append('=')
        return sb.toString()
    }

    fun base32Decode(text: String): String {
        val cleaned = text.replace(Regex("[\\s=]"), "").uppercase()
        if (cleaned.isEmpty()) throw IllegalArgumentException("内容为空，没有可解码的数据")
        var buffer = 0
        var bits = 0
        val out = java.io.ByteArrayOutputStream()
        for (c in cleaned) {
            val index = B32.indexOf(c)
            if (index < 0) throw IllegalArgumentException("包含非 Base32 字符：" + c)
            buffer = (buffer shl 5) or index
            bits += 5
            if (bits >= 8) {
                out.write((buffer shr (bits - 8)) and 0xFF)
                bits -= 8
            }
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    fun morseEncode(text: String): String {
        val words = ArrayList<String>()
        for (word in text.trim().split(Regex("\\s+"))) {
            if (word.isEmpty()) continue
            val codes = ArrayList<String>()
            for (c in word.uppercase()) {
                val code = morse[c] ?: throw IllegalArgumentException("字符 " + c + " 没有对应的摩斯码")
                codes.add(code)
            }
            words.add(codes.joinToString(" "))
        }
        return words.joinToString(" / ")
    }

    fun morseDecode(text: String): String {
        val words = ArrayList<String>()
        for (word in text.trim().split(Regex("/"))) {
            val letters = ArrayList<String>()
            for (code in word.trim().split(Regex("\\s+"))) {
                if (code.isEmpty()) continue
                val c = morseReverse[code] ?: throw IllegalArgumentException("“" + code + "”不是标准摩斯码")
                letters.add(c.toString())
            }
            if (letters.isNotEmpty()) words.add(letters.joinToString(""))
        }
        return words.joinToString(" ")
    }

    fun radix(text: String, from: Int, to: Int): String {
        if (from !in 2..36 || to !in 2..36) throw IllegalArgumentException("进制只支持 2 到 36")
        val cleaned = text.trim().lowercase().replace(Regex("[\\s_]"), "")
        if (cleaned.isEmpty()) throw IllegalArgumentException("内容为空")
        val negative = cleaned.startsWith("-")
        val body = if (negative) cleaned.substring(1) else cleaned
        if (body.isEmpty()) throw IllegalArgumentException("内容为空")
        for (c in body) {
            val digit = RADIX_DIGITS.indexOf(c)
            if (digit < 0 || digit >= from) throw IllegalArgumentException("“" + c + "”在 " + from + " 进制里不合法")
        }
        val value = BigInteger(body, from)
        val result = value.toString(to).uppercase()
        return if (negative) "-" + result else result
    }

    fun hash(algo: String, text: String): String {
        val name = when (algo.uppercase()) {
            "MD5" -> "MD5"
            "SHA1", "SHA-1" -> "SHA-1"
            "SHA256", "SHA-256" -> "SHA-256"
            "SHA512", "SHA-512" -> "SHA-512"
            "SHA384", "SHA-384" -> "SHA-384"
            else -> throw IllegalArgumentException("不支持的摘要算法：" + algo)
        }
        val digest = MessageDigest.getInstance(name)
        return hexLower(digest.digest(text.toByteArray(Charsets.UTF_8)))
    }

    fun hmac(algo: String, key: String, text: String): String {
        val name = when (algo.uppercase()) {
            "MD5" -> "HmacMD5"
            "SHA1", "SHA-1" -> "HmacSHA1"
            "SHA256", "SHA-256" -> "HmacSHA256"
            "SHA512", "SHA-512" -> "HmacSHA512"
            else -> throw IllegalArgumentException("不支持的 HMAC 算法：" + algo)
        }
        val mac = Mac.getInstance(name)
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), name))
        return hexLower(mac.doFinal(text.toByteArray(Charsets.UTF_8)))
    }

    fun hexLower(bytes: ByteArray): String {
        val sb = StringBuilder()
        for (b in bytes) {
            sb.append((b.toInt() and 0xFF).toString(16).padStart(2, '0'))
        }
        return sb.toString()
    }

    private fun deriveKey(password: String, salt: ByteArray): ByteArray {
        if (password.isEmpty()) throw IllegalArgumentException("口令不能为空")
        val spec = PBEKeySpec(password.toCharArray(), salt, 100000, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
        return factory.generateSecret(spec).encoded
    }

    fun aesEncrypt(password: String, text: String): String {
        if (text.isEmpty()) throw IllegalArgumentException("待加密内容为空")
        val random = SecureRandom()
        val salt = ByteArray(8).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(deriveKey(password, salt), "AES"), GCMParameterSpec(128, iv))
        val body = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        val all = ByteArray(salt.size + iv.size + body.size)
        System.arraycopy(salt, 0, all, 0, salt.size)
        System.arraycopy(iv, 0, all, salt.size, iv.size)
        System.arraycopy(body, 0, all, salt.size + iv.size, body.size)
        return "NB1:" + Base64.encodeToString(all, Base64.NO_WRAP)
    }

    fun aesDecrypt(password: String, text: String): String {
        val raw = text.trim().let { if (it.startsWith("NB1:")) it.substring(4) else it }
        if (raw.isEmpty()) throw IllegalArgumentException("密文为空")
        val all = try {
            Base64.decode(raw, Base64.NO_WRAP)
        } catch (e: Throwable) {
            throw IllegalArgumentException("密文不是合法的 Base64，请确认完整复制")
        }
        if (all.size <= 20) throw IllegalArgumentException("密文长度不足，可能被截断")
        val salt = all.copyOfRange(0, 8)
        val iv = all.copyOfRange(8, 20)
        val body = all.copyOfRange(20, all.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        return try {
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(deriveKey(password, salt), "AES"), GCMParameterSpec(128, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        } catch (e: Throwable) {
            throw IllegalArgumentException("解密失败：口令不匹配，或密文已损坏")
        }
    }

    fun caesar(text: String, shift: Int): String {
        val n = ((shift % 26) + 26) % 26
        val sb = StringBuilder()
        for (c in text) {
            when {
                c in 'a'..'z' -> sb.append(((c - 'a' + n) % 26 + 'a'.code).toChar())
                c in 'A'..'Z' -> sb.append(((c - 'A' + n) % 26 + 'A'.code).toChar())
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    fun atbash(text: String): String {
        val sb = StringBuilder()
        for (c in text) {
            when {
                c in 'a'..'z' -> sb.append(('z' - (c - 'a')))
                c in 'A'..'Z' -> sb.append(('Z' - (c - 'A')))
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    fun xorCipher(text: String, key: String): String {
        if (key.isEmpty()) throw IllegalArgumentException("异或密钥不能为空")
        val keyBytes = key.toByteArray(Charsets.UTF_8)
        val data = text.toByteArray(Charsets.UTF_8)
        val out = ByteArray(data.size)
        for (i in data.indices) out[i] = (data[i].toInt() xor keyBytes[i % keyBytes.size].toInt()).toByte()
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun xorDecode(text: String, key: String): String {
        if (key.isEmpty()) throw IllegalArgumentException("异或密钥不能为空")
        val data = try {
            Base64.decode(text.trim(), Base64.NO_WRAP)
        } catch (e: Throwable) {
            throw IllegalArgumentException("密文不是合法的 Base64")
        }
        val keyBytes = key.toByteArray(Charsets.UTF_8)
        val out = ByteArray(data.size)
        for (i in data.indices) out[i] = (data[i].toInt() xor keyBytes[i % keyBytes.size].toInt()).toByte()
        return String(out, Charsets.UTF_8)
    }

    fun password(length: Int, upper: Boolean, lower: Boolean, digit: Boolean, symbol: Boolean): String {
        val pools = ArrayList<String>()
        if (upper) pools.add("ABCDEFGHJKLMNPQRSTUVWXYZ")
        if (lower) pools.add("abcdefghijkmnopqrstuvwxyz")
        if (digit) pools.add("23456789")
        if (symbol) pools.add("!@#%*+-=?_.~")
        if (pools.isEmpty()) throw IllegalArgumentException("至少选择一种字符类型")
        val len = length.coerceIn(4, 128)
        val random = SecureRandom()
        val all = pools.joinToString("")
        val chars = ArrayList<Char>()
        for (pool in pools) chars.add(pool[random.nextInt(pool.length)])
        while (chars.size < len) chars.add(all[random.nextInt(all.length)])
        for (i in chars.indices.reversed()) {
            val j = random.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars.toCharArray())
    }

    fun textStats(text: String): String {
        val chars = text.length
        val noSpace = text.replace(Regex("\\s"), "").length
        val han = text.count { it.code in 0x4E00..0x9FFF }
        val letters = text.count { it.isLetter() && it.code !in 0x4E00..0x9FFF }
        val digits = text.count { it.isDigit() }
        val spaces = text.count { it.isWhitespace() }
        val lines = if (text.isEmpty()) 0 else text.split("\n").size
        val words = text.split(Regex("[^\\p{L}\\p{N}_]+")).count { it.isNotEmpty() }
        val bytes = text.toByteArray(Charsets.UTF_8).size
        val sentences = text.split(Regex("[。！？!?.]")).count { it.isNotBlank() }
        val readMinutes = if (han > 0) han / 400.0 else words / 220.0
        return buildString {
            appendLine("总字符数：" + chars)
            appendLine("不含空白字符：" + noSpace)
            appendLine("汉字：" + han)
            appendLine("字母：" + letters + " · 数字：" + digits + " · 空白：" + spaces)
            appendLine("单词数：" + words + " · 句子数：" + sentences)
            appendLine("行数：" + lines)
            appendLine("UTF-8 字节：" + bytes)
            appendLine("预计阅读：" + String.format("%.1f", readMinutes.coerceAtLeast(0.1)) + " 分钟")
            append("摘要耗时口径：中文 400 字/分钟，英文 220 词/分钟")
        }
    }

    fun caseStyles(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("请输入文本")
        val words = trimmed.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        val lower = trimmed.lowercase()
        val upper = trimmed.uppercase()
        val title = lower.split(" ").joinToString(" ") { w -> if (w.isEmpty()) w else w[0].uppercase() + w.substring(1) }
        val camel = if (words.isEmpty()) "" else words[0].lowercase() + words.drop(1).joinToString("") { it.lowercase().replaceFirstChar { c -> c.uppercase() } }
        val pascal = words.joinToString("") { it.lowercase().replaceFirstChar { c -> c.uppercase() } }
        val snake = words.joinToString("_") { it.lowercase() }
        val kebab = words.joinToString("-") { it.lowercase() }
        val constant = words.joinToString("_") { it.uppercase() }
        val dot = words.joinToString(".") { it.lowercase() }
        return buildString {
            appendLine("全小写：" + lower)
            appendLine("全大写：" + upper)
            appendLine("首字母大写：" + title)
            appendLine("驼峰 camelCase：" + camel)
            appendLine("帕斯卡 PascalCase：" + pascal)
            appendLine("下划线 snake_case：" + snake)
            appendLine("中划线 kebab-case：" + kebab)
            appendLine("常量 CONSTANT_CASE：" + constant)
            append("点号 dot.case：" + dot)
        }
    }

    fun lines(text: String, op: String, arg: String): String {
        val rows = text.split("\n").toMutableList()
        val result = when (op) {
            "去空行" -> rows.filter { it.isNotBlank() }
            "去重保序" -> {
                val seen = LinkedHashSet<String>()
                for (r in rows) seen.add(r)
                seen.toList()
            }
            "去重并排序" -> rows.distinct().sorted()
            "升序排序" -> rows.sorted()
            "降序排序" -> rows.sortedDescending()
            "反转行序" -> rows.reversed()
            "加行号" -> rows.mapIndexed { i, r -> (i + 1).toString() + ". " + r }
            "去首尾空格" -> rows.map { it.trim() }
            "去所有空格" -> rows.map { it.replace(" ", "") }
            "加前缀" -> rows.map { arg + it }
            "加后缀" -> rows.map { it + arg }
            "合并为一行" -> listOf(rows.joinToString(if (arg.isEmpty()) " " else arg))
            "按分隔符拆行" -> rows.flatMap { it.split(if (arg.isEmpty()) "," else arg) }
            "随机打乱" -> rows.shuffled()
            else -> throw IllegalArgumentException("不支持的行操作：" + op)
        }
        val text2 = result.joinToString("\n")
        return text2 + "\n\n行数：" + result.size + " · 字符：" + text2.length
    }

    fun json(text: String, pretty: Boolean): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("内容为空")
        val element = try {
            com.google.gson.JsonParser().parse(trimmed)
        } catch (e: Throwable) {
            throw IllegalArgumentException("JSON 语法错误：" + (e.message ?: "无法解析").take(120))
        }
        val builder = com.google.gson.GsonBuilder()
        if (pretty) builder.setPrettyPrinting()
        val out = builder.create().toJson(element)
        return out + "\n\n长度：" + out.length + " 字符"
    }

    fun regex(text: String, pattern: String, replacement: String): String {
        if (pattern.isEmpty()) throw IllegalArgumentException("正则表达式不能为空")
        val regex = try {
            Regex(pattern)
        } catch (e: Throwable) {
            throw IllegalArgumentException("正则表达式无效：" + (e.message ?: "").take(120))
        }
        val matches = regex.findAll(text).toList()
        val replaced = try {
            regex.replace(text, replacement)
        } catch (e: Throwable) {
            throw IllegalArgumentException("替换内容里的分组引用无效：" + (e.message ?: "").take(120))
        }
        return buildString {
            appendLine("匹配次数：" + matches.size)
            if (matches.isNotEmpty()) {
                appendLine("首处位置：" + matches[0].range.first + " - " + matches[0].range.last)
                appendLine("")
                appendLine("替换结果：")
                append(replaced.take(20000))
            } else {
                append("没有匹配到任何内容，检查是否需要转义或开启多行")
            }
        }
    }

    fun escape(text: String, mode: String): String = when (mode) {
        "HTML 转义" -> text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
        "HTML 反转义" -> text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
        "去 HTML 标签" -> text.replace(Regex("<[^>]+>"), "")
        "CSV 加引号" -> text.split("\n").joinToString("\n") { "\"" + it.replace("\"", "\"\"") + "\"" }
        "换行转字面量" -> text.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")
        "字面量转换行" -> text.replace("\\n", "\n").replace("\\r", "\r").replace("\\t", "\t").replace("\\\\", "\\")
        "全角转半角" -> {
            val sb = StringBuilder()
            for (c in text) {
                sb.append(
                    when {
                        c.code == 12288 -> ' '
                        c.code in 65281..65374 -> (c.code - 65248).toChar()
                        else -> c
                    }
                )
            }
            sb.toString()
        }
        "半角转全角" -> {
            val sb = StringBuilder()
            for (c in text) {
                sb.append(
                    when {
                        c == ' ' -> '\u3000'
                        c.code in 33..126 -> (c.code + 65248).toChar()
                        else -> c
                    }
                )
            }
            sb.toString()
        }
        else -> throw IllegalArgumentException("不支持的转换方式：" + mode)
    }

    fun colorInspect(input: String): String {
        val raw = input.trim()
        if (raw.isEmpty()) return NbToolColor.describe(0xFF1E88E5.toInt())
        val color = NbToolColor.parse(raw) ?: throw IllegalArgumentException("无法识别的颜色：" + raw + "，可写 #1E88E5、1e88e5、rgb(30,136,229)、255,0,0")
        return NbToolColor.describe(color)
    }
}

object NbToolColor {

    fun parse(raw: String): Int? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        if (text.startsWith("rgb", true)) {
            val nums = text.replace(Regex("[^0-9.,]"), "").split(Regex("[,.]")).filter { it.isNotEmpty() }
            if (nums.size >= 3) {
                val r = nums[0].toIntOrNull() ?: return null
                val g = nums[1].toIntOrNull() ?: return null
                val b = nums[2].toIntOrNull() ?: return null
                if (r in 0..255 && g in 0..255 && b in 0..255) {
                    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                return null
            }
            return null
        }
        val hex = text.removePrefix("#").removePrefix("0x").removePrefix("0X")
        if (hex.length == 3 && hex.all { it.isLetterOrDigit() }) {
            val r = Character.digit(hex[0], 16)
            val g = Character.digit(hex[1], 16)
            val b = Character.digit(hex[2], 16)
            if (r < 0 || g < 0 || b < 0) return null
            return (0xFF shl 24) or ((r * 17) shl 16) or ((g * 17) shl 8) or (b * 17)
        }
        if (hex.length == 6 || hex.length == 8) {
            return try {
                val value = hex.toLong(16)
                if (hex.length == 6) (0xFF000000 or value).toInt() else value.toInt()
            } catch (e: Throwable) {
                null
            }
        }
        if (text.contains(',')) {
            val parts = text.split(",").map { it.trim() }
            if (parts.size >= 3) {
                val r = parts[0].toIntOrNull() ?: return null
                val g = parts[1].toIntOrNull() ?: return null
                val b = parts[2].toIntOrNull() ?: return null
                if (r in 0..255 && g in 0..255 && b in 0..255) return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return null
    }

    fun hex(color: Int): String = String.format("#%06X", color and 0xFFFFFF)

    private fun channel(color: Int, shift: Int): Int = (color shr shift) and 0xFF

    fun describe(color: Int): String {
        val r = channel(color, 16)
        val g = channel(color, 8)
        val b = channel(color, 0)
        val rf = r / 255.0
        val gf = g / 255.0
        val bf = b / 255.0
        val max = maxOf(rf, gf, bf)
        val min = minOf(rf, gf, bf)
        val lightness = (max + min) / 2.0
        val delta = max - min
        val saturation = if (delta == 0.0) 0.0 else delta / (1.0 - Math.abs(2 * lightness - 1))
        var hue = when {
            delta == 0.0 -> 0.0
            max == rf -> 60.0 * (((gf - bf) / delta) % 6.0)
            max == gf -> 60.0 * (((bf - rf) / delta) + 2.0)
            else -> 60.0 * (((rf - gf) / delta) + 4.0)
        }
        if (hue < 0) hue += 360.0
        val lum = (0.2126 * rf + 0.7152 * gf + 0.0722 * bf)
        val textOn = if (lum > 0.46) "#101418" else "#FFFFFF"
        val sb = StringBuilder()
        sb.appendLine("HEX：" + hex(color))
        sb.appendLine("RGB：" + r + ", " + g + ", " + b)
        sb.appendLine("ARGB：" + String.format("#%08X", color))
        sb.appendLine("HSL：" + String.format("%.0f°, %.0f%%, %.0f%%", hue, saturation * 100, lightness * 100))
        sb.appendLine("HSV：" + String.format("%.0f°, %.0f%%, %.0f%%", hue, if (max == 0.0) 0.0 else delta / max * 100, max * 100))
        sb.appendLine("亮度感知：" + String.format("%.3f", lum) + " · 建议文字色 " + textOn)
        sb.appendLine("明暗判定：" + if (lum > 0.46) "浅色底，使用深色文字" else "深色底，使用浅色文字")
        sb.appendLine("")
        sb.appendLine("同色系衍生：")
        for (step in intArrayOf(-60, -40, -20, 20, 40, 60)) {
            val shifted = shift(color, step)
            sb.appendLine("  " + (if (step > 0) "+" else "") + step + " → " + hex(shifted))
        }
        sb.appendLine("")
        sb.appendLine("透明度：")
        for (alpha in intArrayOf(90, 70, 50, 30, 15)) {
            sb.append("  " + alpha + "% → " + String.format("#%02X%06X", alpha * 255 / 100, color and 0xFFFFFF))
            if (alpha > 15) sb.appendLine()
        }
        return sb.toString()
    }

    fun shift(color: Int, percent: Int): Int {
        val r = channel(color, 16)
        val g = channel(color, 8)
        val b = channel(color, 0)
        fun adjust(v: Int): Int {
            val target = if (percent > 0) 255 else 0
            val ratio = Math.abs(percent) / 100.0
            return (v + (target - v) * ratio).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (adjust(r) shl 16) or (adjust(g) shl 8) or adjust(b)
    }
}
