package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object NbToolExec {

    fun run(tool: NbToolkit.Tool, values: Map<String, String>, context: Context?): String {
        fun text(key: String): String = values[key] ?: ""
        fun body(): String = values["body"] ?: ""
        fun need(key: String, label: String): Double =
            text(key).trim().toDoubleOrNull() ?: throw IllegalArgumentException(label + "请填数字")
        return when (tool.id) {
            "b64" -> if (text("mode") == "编码") NbToolCodec.base64Encode(body()) else NbToolCodec.base64Decode(body())
            "url" -> if (text("mode") == "编码") NbToolCodec.urlEncode(body()) else NbToolCodec.urlDecode(body())
            "hex" -> if (text("mode") == "文本转十六进制") NbToolCodec.hexEncode(body()) else NbToolCodec.hexDecode(body())
            "uni" -> if (text("mode") == "转义") NbToolCodec.unicodeEscape(body()) else NbToolCodec.unicodeUnescape(body())
            "b32" -> if (text("mode") == "编码") NbToolCodec.base32Encode(body()) else NbToolCodec.base32Decode(body())
            "b58" -> if (text("mode") == "编码") NbToolExtra.base58Encode(body()) else NbToolExtra.base58Decode(body())
            "b85" -> if (text("mode") == "编码") NbToolExtra.base85Encode(body()) else NbToolExtra.base85Decode(body())
            "morse" -> if (text("mode") == "编码") NbToolCodec.morseEncode(body()) else NbToolCodec.morseDecode(body())
            "radix" -> NbToolCodec.radix(text("value"), text("from").toIntOrNull() ?: 10, text("to").toIntOrNull() ?: 16)
            "bit" -> NbToolExtra.bit(body(), text("mode"))
            "hash" -> NbToolCodec.hash(text("algo"), body())
            "hmac" -> NbToolCodec.hmac(text("algo"), text("key"), body())
            "aes" -> if (text("mode") == "加密") NbToolCodec.aesEncrypt(text("pwd"), body()) else NbToolCodec.aesDecrypt(text("pwd"), body())
            "jwt" -> NbToolExtra.jwt(body())
            "totp" -> NbToolExtra.totp(text("secret"), text("digits"), text("period"))
            "charmap" -> NbToolExtra.charMap(body())
            "classic" -> when (text("mode")) {
                "凯撒移位" -> {
                    val shift = text("key").trim().toIntOrNull() ?: throw IllegalArgumentException("凯撒移位请填 1 到 25 的整数")
                    NbToolCodec.caesar(body(), shift) + "\n\n反向解密：填入相反位移即可还原"
                }
                "ROT13" -> NbToolCodec.caesar(body(), 13)
                "Atbash" -> NbToolCodec.atbash(body())
                "异或加密" -> NbToolCodec.xorCipher(body(), text("key"))
                else -> NbToolCodec.xorDecode(body(), text("key"))
            }
            "pwd" -> {
                val len = text("len").trim().toIntOrNull() ?: 16
                val charset = text("charset")
                val upper = charset == "全部" || charset == "字母加数字" || charset == "仅字母"
                val lower = charset != "仅数字"
                val digit = charset != "仅字母"
                val symbol = charset == "全部"
                NbToolCodec.password(len, upper, lower, digit, symbol) +
                    "\n\n长度：" + len + " · 字符集：" + charset + " · 随机源：系统 SecureRandom"
            }
            "strength" -> strength(body())

            "stats" -> NbToolCodec.textStats(body())
            "style" -> NbToolCodec.caseStyles(body())
            "slug" -> NbToolTextMore.slug(body(), text("mode"))
            "lines" -> NbToolCodec.lines(body(), text("op"), text("arg"))
            "wrap" -> wrap(body(), text("mode"), text("width"))
            "json" -> NbToolCodec.json(body(), text("mode") == "美化")
            "csv" -> NbToolExtra.csv(body(), text("mode"), text("delimiter"))
            "regex" -> NbToolCodec.regex(body(), text("pattern"), text("replacement"))
            "escape" -> NbToolCodec.escape(body(), text("mode"))
            "pinyin" -> NbToolTextMore.pinyin(body(), text("tone"))
            "zhconv" -> NbToolTextMore.zhConvert(body(), text("mode"))
            "diff" -> NbToolTextMore.diff(text("left"), text("right"))
            "wordfreq" -> NbToolTextMore.wordFreq(body(), text("limit"))
            "similar" -> NbToolTextMore.similar(text("left"), text("right"))
            "md" -> NbToolExtra.markdown(body())

            "units" -> NbToolCalc.convertUnit(text("cat"), need("value", "数值"), text("from").trim(), text("to").trim())
            "expr" -> NbToolCalc.expression(body())
            "percent" -> NbToolCalcMore.percent(text("value"), text("base"), text("mode"))
            "salary" -> NbToolCalcMore.salary(text("monthly"), text("insurance"), text("special"))
            "loan" -> NbToolCalc.loan(need("amount", "贷款金额"), need("rate", "年利率"), text("months").trim().toIntOrNull() ?: throw IllegalArgumentException("期数请填整数月数"), text("mode"))
            "deposit" -> NbToolCalc.deposit(need("amount", "本金"), need("rate", "年利率"), need("years", "年限"), text("mode"))
            "recipe" -> NbToolCalcMore.recipe(text("base"), text("factor"), text("unit"))
            "bmi" -> NbToolCalc.bmi(need("height", "身高"), need("weight", "体重"))
            "equation" -> NbToolCalcMore.equation(text("a"), text("b"), text("c"))
            "geometry" -> NbToolCalcMore.geometry(text("shape"), text("p1"), text("p2"))
            "statmath" -> NbToolCalcMore.statMath(body())
            "rate" -> NbToolNet.rate(need("amount", "金额"), text("from"), text("to"))

            "ts" -> NbToolCalc.timestamp(body())
            "datecalc" -> NbToolCalc.dateDiff(text("start"), text("end"), text("add"))
            "target" -> NbToolCalcMore.targetDate(text("days"), text("base"))
            "workdays" -> NbToolCalcMore.workDays(text("start"), text("end"))
            "age" -> NbToolCalcMore.age(body())
            "isoweek" -> NbToolCalcMore.isoWeek(body().ifBlank { today() })
            "countdown" -> NbToolCalcMore.countdown(text("date"), text("label"))
            "tz" -> NbToolCalcMore.timezone(text("hour"), text("zone"))
            "world" -> NbToolCalc.worldClock()
            "lunar" -> NbLunar.solarToLunar(body())
            "zodiac" -> NbToolCalc.zodiac(body())
            "cron" -> NbToolCalcMore.cron(body(), text("count"))

            "storage" -> NbToolCalcMore.storage()
            "netstatus" -> NbToolCalcMore.netStatus()

            "netip" -> NbToolNet.ip(text("host").trim())
            "dns" -> NbToolNetMore.dns(text("host"), text("mode"))
            "ping" -> NbToolNetMore.ping(text("host"), text("port"))
            "http" -> NbToolNetMore.http(text("url"), text("method"))
            "speed" -> NbToolNetMore.speed(text("size"))
            "ipcalc" -> NbToolCalcMore.ipCalc(body())

            "periodic" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            "formula" -> NbToolFun.formula(text("group"))
            "constants" -> NbToolFun.constants()
            "gua" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            "cat" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            "roman" -> NbToolExtra.roman(body(), text("mode"))
            "random" -> when (text("mode")) {
                "随机整数" -> NbToolCalc.randomInt(text("a"), text("b"))
                "掷骰子" -> NbToolCalc.dice(text("a").trim().toIntOrNull() ?: 6, text("b").trim().toIntOrNull() ?: 1)
                "抛硬币" -> NbToolCalc.coin(text("a").trim().toIntOrNull() ?: 1)
                else -> NbToolCalc.draw(text("a"), text("b"))
            }

            "color" -> NbToolCodec.colorInspect(body())
            "note" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            "devinfo" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            "sensor" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            "timer" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            "qrgen" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            "qrscan" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            "imgzip" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            "watermark" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            "lan" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            "fastapp" -> throw IllegalArgumentException("该工具需要在专用页面中打开")
            else -> {
                if (tool.isWeb) {
                    if (context == null) throw IllegalArgumentException("缺少上下文，无法打开网页服务")
                    io.nekohasekai.sagernet.nobody.browser.NbWebToolActivity.open(context, tool.title, tool.url)
                }
                throw IllegalArgumentException("该工具需要在专用页面中打开")
            }
        }
    }

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())

    private fun strength(input: String): String {
        val text = input
        if (text.isEmpty()) throw IllegalArgumentException("请先输入口令")
        var pool = 0
        if (text.any { it in 'a'..'z' }) pool += 26
        if (text.any { it in 'A'..'Z' }) pool += 26
        if (text.any { it in '0'..'9' }) pool += 10
        if (text.any { !it.isLetterOrDigit() }) pool += 33
        val entropy = if (pool == 0) 0.0 else text.length * (kotlin.math.ln(pool.toDouble()) / kotlin.math.ln(2.0))
        val guesses = Math.pow(2.0, entropy)
        val perSecond = 1_000_000_000.0
        val seconds = guesses / perSecond
        fun human(value: Double): String = when {
            value < 1 -> "瞬间"
            value < 60 -> String.format("%.0f 秒", value)
            value < 3600 -> String.format("%.0f 分钟", value / 60)
            value < 86400 -> String.format("%.1f 小时", value / 3600)
            value < 31536000 -> String.format("%.0f 天", value / 86400)
            value < 31536000.0 * 1000 -> String.format("%.0f 年", value / 31536000)
            else -> String.format("%.0f 千年", value / 31536000 / 1000)
        }
        val level = when {
            entropy >= 80 -> "很强"
            entropy >= 60 -> "强"
            entropy >= 40 -> "中等"
            entropy >= 25 -> "偏弱"
            else -> "很弱"
        }
        val weak = ArrayList<String>()
        if (text.length < 12) weak.add("长度不足 12 位")
        if (!text.any { it in 'A'..'Z' }) weak.add("缺少大写字母")
        if (!text.any { it in '0'..'9' }) weak.add("缺少数字")
        if (!text.any { !it.isLetterOrDigit() }) weak.add("缺少符号")
        if (Regex("(.)\\1{2,}").containsMatchIn(text)) weak.add("存在连续重复字符")
        if (text.lowercase() in listOf("password", "123456", "qwerty", "admin", "abc123")) weak.add("属于常见弱口令")
        return buildString {
            append("长度　").append(text.length).append(" 位\n")
            append("字符池　").append(pool).append(" 种\n")
            append("熵值　").append(String.format("%.1f", entropy)).append(" 比特\n")
            append("强度　").append(level).append('\n')
            append("按每秒 10 亿次离线爆破估算，需 ").append(human(seconds)).append("\n\n")
            if (weak.isEmpty()) {
                append("没有发现明显问题")
            } else {
                append("改进建议\n")
                for (item in weak) append("· ").append(item).append('\n')
            }
            append("\n只在本机计算，口令不会离开设备")
        }
    }

    private fun wrap(input: String, mode: String, widthText: String): String {
        if (input.isBlank()) throw IllegalArgumentException("请先输入内容")
        val width = widthText.trim().toIntOrNull() ?: 28
        if (width !in 8..120) throw IllegalArgumentException("每行字数请在 8 到 120 之间")
        return when (mode) {
            "合并段落" -> {
                val paragraphs = input.replace("\r\n", "\n").split(Regex("\\n\\s*\\n"))
                paragraphs.joinToString("\n\n") { block ->
                    block.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.joinToString("")
                }.trim()
            }
            "去多余空行" -> input.replace("\r\n", "\n").replace(Regex("\\n{3,}"), "\n\n").trim()
            else -> {
                val builder = StringBuilder()
                for (paragraph in input.replace("\r\n", "\n").split("\n")) {
                    val line = paragraph.trim()
                    if (line.isEmpty()) {
                        builder.append('\n')
                        continue
                    }
                    var current = 0
                    for (char in line) {
                        builder.append(char)
                        current += if (char.code > 255) 2 else 1
                        if (current >= width) {
                            builder.append('\n')
                            current = 0
                        }
                    }
                    if (current > 0) builder.append('\n')
                }
                builder.toString().trim()
            }
        }
    }
}
