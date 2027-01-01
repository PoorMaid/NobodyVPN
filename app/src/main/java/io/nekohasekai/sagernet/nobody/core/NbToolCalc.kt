package io.nekohasekai.sagernet.nobody.core

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object NbToolCalc {

    private val functions = setOf("sqrt", "abs", "sin", "cos", "tan", "asin", "acos", "atan", "ln", "log", "log2", "exp", "floor", "ceil", "round", "min", "max", "pow")

    fun expression(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) throw IllegalArgumentException("请输入算式，例如 (12+8)*3/4 或 sqrt(2)+sin(30)")
        val parser = ExprParser(text)
        val value = parser.parse()
        val sb = StringBuilder()
        sb.appendLine("结果：" + format(value))
        sb.appendLine("输入：" + text)
        sb.appendLine("")
        sb.appendLine("支持的运算：+ - * / % ^ ( ) 以及 sqrt abs sin cos tan asin acos atan ln log log2 exp floor ceil round min max pow")
        sb.append("三角函数按角度计算")
        return sb.toString()
    }

    fun format(value: Double): String {
        if (value.isNaN() || value.isInfinite()) throw IllegalArgumentException("结果无意义（例如除以零）")
        if (value == Math.floor(value) && Math.abs(value) < 1e15) return value.toLong().toString()
        val text = String.format(Locale.US, "%.10f", value)
        return text.trimEnd('0').trimEnd('.')
    }

    private class ExprParser(val text: String) {
        var index = 0
        fun parse(): Double {
            val value = parseAdd()
            skipSpace()
            if (index < text.length) throw IllegalArgumentException("多余的内容：" + text.substring(index).take(20))
            return value
        }
        fun skipSpace() {
            while (index < text.length && text[index].isWhitespace()) index++
        }
        fun parseAdd(): Double {
            var value = parseMul()
            while (true) {
                skipSpace()
                if (index >= text.length) return value
                val c = text[index]
                if (c == '+') {
                    index++
                    value += parseMul()
                } else if (c == '-') {
                    index++
                    value -= parseMul()
                } else if (c == '%') {
                    index++
                    val right = parseMul()
                    if (right == 0.0) throw IllegalArgumentException("取余的除数为零")
                    value %= right
                } else {
                    return value
                }
            }
        }
        fun parseMul(): Double {
            var value = parsePow()
            while (true) {
                skipSpace()
                if (index >= text.length) return value
                val c = text[index]
                if (c == '*') {
                    index++
                    value *= parsePow()
                } else if (c == '/') {
                    index++
                    val right = parsePow()
                    if (right == 0.0) throw IllegalArgumentException("除数为零")
                    value /= right
                } else {
                    return value
                }
            }
        }
        fun parsePow(): Double {
            val base = parseUnary()
            skipSpace()
            if (index < text.length && text[index] == '^') {
                index++
                return Math.pow(base, parsePow())
            }
            return base
        }
        fun parseUnary(): Double {
            skipSpace()
            if (index < text.length && text[index] == '-') {
                index++
                return -parseUnary()
            }
            if (index < text.length && text[index] == '+') {
                index++
                return parseUnary()
            }
            return parseAtom()
        }
        fun parseAtom(): Double {
            skipSpace()
            if (index >= text.length) throw IllegalArgumentException("算式不完整")
            val c = text[index]
            if (c == '(') {
                index++
                val value = parseAdd()
                skipSpace()
                if (index >= text.length || text[index] != ')') throw IllegalArgumentException("括号没有闭合")
                index++
                return value
            }
            if (c.isLetter()) {
                val start = index
                while (index < text.length && (text[index].isLetterOrDigit() || text[index] == '_')) index++
                val name = text.substring(start, index).lowercase()
                skipSpace()
                if (index < text.length && text[index] == '(') {
                    if (name !in functions) throw IllegalArgumentException("不支持的函数：" + name)
                    index++
                    val args = ArrayList<Double>()
                    skipSpace()
                    if (index < text.length && text[index] == ')') {
                        index++
                    } else {
                        while (true) {
                            args.add(parseAdd())
                            skipSpace()
                            if (index >= text.length) throw IllegalArgumentException("函数括号没有闭合")
                            if (text[index] == ',') {
                                index++
                                continue
                            }
                            if (text[index] == ')') {
                                index++
                                break
                            }
                            throw IllegalArgumentException("函数参数之间缺少逗号")
                        }
                    }
                    return callFunction(name, args)
                }
                return when (name) {
                    "pi" -> Math.PI
                    "e" -> Math.E
                    else -> throw IllegalArgumentException("未知的名称：" + name)
                }
            }
            val start = index
            if (c == '.') index++
            while (index < text.length && (text[index].isDigit() || text[index] == '.')) index++
            if (index < text.length && (text[index] == 'e' || text[index] == 'E')) {
                index++
                if (index < text.length && (text[index] == '+' || text[index] == '-')) index++
                while (index < text.length && text[index].isDigit()) index++
            }
            val number = text.substring(start, index)
            return number.toDoubleOrNull() ?: throw IllegalArgumentException("无法识别的内容：" + number.take(12))
        }
        fun callFunction(name: String, args: List<Double>): Double {
            fun one(): Double {
                if (args.size != 1) throw IllegalArgumentException(name + " 需要 1 个参数")
                return args[0]
            }
            return when (name) {
                "sqrt" -> {
                    val v = one()
                    if (v < 0) throw IllegalArgumentException("开方参数为负数")
                    Math.sqrt(v)
                }
                "abs" -> Math.abs(one())
                "sin" -> Math.sin(Math.toRadians(one()))
                "cos" -> Math.cos(Math.toRadians(one()))
                "tan" -> Math.tan(Math.toRadians(one()))
                "asin" -> Math.toDegrees(Math.asin(one()))
                "acos" -> Math.toDegrees(Math.acos(one()))
                "atan" -> Math.toDegrees(Math.atan(one()))
                "ln" -> Math.log(one())
                "log" -> Math.log10(one())
                "log2" -> Math.log(one()) / Math.log(2.0)
                "exp" -> Math.exp(one())
                "floor" -> Math.floor(one())
                "ceil" -> Math.ceil(one())
                "round" -> Math.round(one()).toDouble()
                "min" -> {
                    if (args.isEmpty()) throw IllegalArgumentException("min 需要至少 1 个参数")
                    args.min()
                }
                "max" -> {
                    if (args.isEmpty()) throw IllegalArgumentException("max 需要至少 1 个参数")
                    args.max()
                }
                "pow" -> {
                    if (args.size != 2) throw IllegalArgumentException("pow 需要 2 个参数")
                    Math.pow(args[0], args[1])
                }
                else -> throw IllegalArgumentException("不支持的函数：" + name)
            }
        }
    }

    private val unitGroups: LinkedHashMap<String, LinkedHashMap<String, Double>> = linkedMapOf(
        "长度" to linkedMapOf(
            "毫米" to 0.001, "厘米" to 0.01, "分米" to 0.1, "米" to 1.0, "千米" to 1000.0,
            "英寸" to 0.0254, "英尺" to 0.3048, "码" to 0.9144, "英里" to 1609.344,
            "海里" to 1852.0, "市里" to 500.0, "市尺" to 1.0 / 3.0, "光年" to 9.4607e15,
        ),
        "重量" to linkedMapOf(
            "毫克" to 1e-6, "克" to 0.001, "千克" to 1.0, "吨" to 1000.0, "市斤" to 0.5,
            "市两" to 0.05, "克拉" to 0.0002, "盎司" to 0.0283495, "磅" to 0.45359237,
            "英石" to 6.35029318,
        ),
        "面积" to linkedMapOf(
            "平方厘米" to 0.0001, "平方米" to 1.0, "平方千米" to 1e6, "公顷" to 10000.0,
            "亩" to 666.6667, "平方英尺" to 0.09290304, "英亩" to 4046.8564, "平方英里" to 2589988.11,
        ),
        "体积" to linkedMapOf(
            "毫升" to 1e-6, "升" to 0.001, "立方厘米" to 1e-6, "立方米" to 1.0,
            "美制加仑" to 0.00378541, "美制品脱" to 0.000473176,
        ),
        "速度" to linkedMapOf(
            "米每秒" to 1.0, "千米每小时" to 0.2777778, "英里每小时" to 0.44704,
            "节" to 0.5144444, "马赫" to 343.0,
        ),
        "数据" to linkedMapOf(
            "位" to 0.125, "字节" to 1.0, "千字节" to 1024.0, "兆字节" to 1048576.0,
            "吉字节" to 1073741824.0, "太字节" to 1099511627776.0,
        ),
        "时间" to linkedMapOf(
            "毫秒" to 0.001, "秒" to 1.0, "分钟" to 60.0, "小时" to 3600.0, "天" to 86400.0,
            "周" to 604800.0, "月" to 2629800.0, "年" to 31557600.0,
        ),
        "压力" to linkedMapOf(
            "帕斯卡" to 1.0, "千帕" to 1000.0, "巴" to 100000.0, "标准大气压" to 101325.0,
            "毫米汞柱" to 133.322, "磅每平方英寸" to 6894.757,
        ),
        "功率" to linkedMapOf("瓦" to 1.0, "千瓦" to 1000.0, "马力" to 735.49875),
        "能量" to linkedMapOf("焦耳" to 1.0, "千焦" to 1000.0, "卡" to 4.184, "千卡" to 4184.0, "千瓦时" to 3600000.0),
        "角度" to linkedMapOf("度" to 1.0, "弧度" to 57.2957795, "角分" to 1.0 / 60.0, "角秒" to 1.0 / 3600.0),
        "温度" to linkedMapOf("摄氏度" to 1.0, "华氏度" to 1.0, "开尔文" to 1.0),
    )

    fun unitGroupNames(): List<String> = unitGroups.keys.toList()

    fun unitNames(group: String): List<String> = unitGroups[group]?.keys?.toList() ?: emptyList()

    fun unitList(): String {
        val sb = StringBuilder()
        for ((group, items) in unitGroups) {
            sb.appendLine(group + "：" + items.keys.joinToString("、"))
        }
        return sb.toString().trim()
    }

    fun convertUnit(group: String, value: Double, from: String, to: String): String {
        val units = unitGroups[group] ?: throw IllegalArgumentException("没有这个类别：" + group)
        if (from !in units) throw IllegalArgumentException(group + " 里没有单位“" + from + "”，可选：" + units.keys.joinToString("、"))
        if (to !in units) throw IllegalArgumentException(group + " 里没有单位“" + to + "”，可选：" + units.keys.joinToString("、"))
        val result = if (group == "温度") {
            val celsius = when (from) {
                "摄氏度" -> value
                "华氏度" -> (value - 32.0) * 5.0 / 9.0
                else -> value - 273.15
            }
            when (to) {
                "摄氏度" -> celsius
                "华氏度" -> celsius * 9.0 / 5.0 + 32.0
                else -> celsius + 273.15
            }
        } else {
            value * units[from]!! / units[to]!!
        }
        val sb = StringBuilder()
        sb.appendLine("换算结果：" + format(result) + " " + to)
        sb.appendLine("原始值：" + format(value) + " " + from)
        sb.appendLine("换算系数：1 " + from + " = " + format(units[from]!! / units[to]!!) + " " + to)
        return sb.toString()
    }

    fun loan(amount: Double, annualRate: Double, months: Int, mode: String): String {
        if (amount <= 0) throw IllegalArgumentException("贷款金额必须大于 0")
        if (months <= 0) throw IllegalArgumentException("期数必须大于 0")
        if (annualRate < 0) throw IllegalArgumentException("年利率不能为负")
        val rate = annualRate / 100.0 / 12.0
        val sb = StringBuilder()
        sb.appendLine("还款方式：" + mode)
        sb.appendLine("本金：" + money(amount) + " · 期数：" + months + " 个月 · 年利率：" + format(annualRate) + "%")
        sb.appendLine("")
        if (mode == "等额本息") {
            val monthly = if (rate == 0.0) amount / months else amount * rate * Math.pow(1 + rate, months.toDouble()) / (Math.pow(1 + rate, months.toDouble()) - 1)
            val total = monthly * months
            sb.appendLine("每月月供：" + money(monthly))
            sb.appendLine("利息总额：" + money(total - amount))
            sb.appendLine("还款总额：" + money(total))
            val firstInterest = amount * rate
            sb.appendLine("首月利息：" + money(firstInterest) + " · 首月本金：" + money(monthly - firstInterest))
        } else {
            val principalPart = amount / months
            var remaining = amount
            var totalInterest = 0.0
            var firstTotal = 0.0
            var lastTotal = 0.0
            for (i in 1..months) {
                val interest = remaining * rate
                totalInterest += interest
                val pay = principalPart + interest
                if (i == 1) firstTotal = pay
                if (i == months) lastTotal = pay
                remaining -= principalPart
            }
            sb.appendLine("每月本金：" + money(principalPart))
            sb.appendLine("首月月供：" + money(firstTotal) + "（含利息 " + money(amount * rate) + "）")
            sb.appendLine("末月月供：" + money(lastTotal))
            sb.appendLine("利息总额：" + money(totalInterest))
            sb.appendLine("还款总额：" + money(amount + totalInterest))
        }
        sb.appendLine("")
        sb.append("说明：按月计息，未考虑提前还款、手续费与浮动利率")
        return sb.toString()
    }

    fun deposit(principal: Double, annualRate: Double, years: Double, mode: String): String {
        if (principal <= 0) throw IllegalArgumentException("本金必须大于 0")
        if (years <= 0) throw IllegalArgumentException("年限必须大于 0")
        val rate = annualRate / 100.0
        val simple = principal * (1 + rate * years)
        val compound = principal * Math.pow(1 + rate, years)
        val sb = StringBuilder()
        sb.appendLine("本金：" + money(principal) + " · 年利率：" + format(annualRate) + "% · 年限：" + format(years) + " 年")
        sb.appendLine("")
        sb.appendLine("单利到期本息：" + money(simple) + "（利息 " + money(simple - principal) + "）")
        sb.appendLine("复利到期本息：" + money(compound) + "（利息 " + money(compound - principal) + "）")
        val chosen = if (mode == "复利") compound else simple
        sb.appendLine("")
        sb.appendLine("按当前选择（" + mode + "）到期：" + money(chosen))
        sb.append("对比差额：" + money(compound - simple))
        return sb.toString()
    }

    fun bmi(heightCm: Double, weightKg: Double): String {
        if (heightCm <= 0 || heightCm > 260) throw IllegalArgumentException("身高请填 100 到 260 厘米之间")
        if (weightKg <= 0 || weightKg > 400) throw IllegalArgumentException("体重请填 20 到 400 千克之间")
        val meters = heightCm / 100.0
        val bmi = weightKg / (meters * meters)
        val level = when {
            bmi < 18.5 -> "偏瘦"
            bmi < 24.0 -> "正常"
            bmi < 28.0 -> "超重"
            else -> "肥胖"
        }
        val standard = 22.0 * meters * meters
        val low = 18.5 * meters * meters
        val high = 23.9 * meters * meters
        val sb = StringBuilder()
        sb.appendLine("BMI：" + String.format(Locale.US, "%.1f", bmi))
        sb.appendLine("判定：" + level + "（中国成人标准 18.5–23.9）")
        sb.appendLine("理想体重范围：" + String.format(Locale.US, "%.1f", low) + " – " + String.format(Locale.US, "%.1f", high) + " 千克")
        sb.appendLine("标准体重（BMI 22）：" + String.format(Locale.US, "%.1f", standard) + " 千克")
        val diff = weightKg - standard
        sb.appendLine(if (diff > 0) "距离标准体重：多 " + String.format(Locale.US, "%.1f", diff) + " 千克" else "距离标准体重：少 " + String.format(Locale.US, "%.1f", -diff) + " 千克")
        sb.append("说明：BMI 不区分肌肉与脂肪，仅作粗略参考")
        return sb.toString()
    }

    fun money(value: Double): String = String.format(Locale.US, "%,.2f", value) + " 元"

    private val datePatterns = listOf(
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd", "yyyy/MM/dd HH:mm:ss",
        "yyyy/MM/dd", "yyyyMMdd", "yyyy年M月d日", "MM-dd HH:mm", "HH:mm:ss", "HH:mm",
    )

    fun parseDate(raw: String): Date {
        val text = raw.trim()
        if (text.isEmpty()) throw IllegalArgumentException("日期为空")
        for (pattern in datePatterns) {
            val format = SimpleDateFormat(pattern, Locale.CHINA)
            format.isLenient = false
            val parsed = try {
                format.parse(text)
            } catch (e: Throwable) {
                null
            }
            if (parsed != null) return parsed
        }
        throw IllegalArgumentException("无法识别日期：" + text + "，请写成 2026-01-01、2026/01/01 15:30 或 20260101")
    }

    fun timestamp(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) throw IllegalArgumentException("请输入时间戳或日期")
        val sb = StringBuilder()
        val now = System.currentTimeMillis()
        if (text.matches(Regex("-?\\d{1,18}"))) {
            var value = text.toLong()
            if (text.length <= 10) value *= 1000L
            val date = Date(value)
            sb.appendLine("时间戳：" + value)
            sb.appendLine("本机时间：" + stamp(date, 0))
            sb.appendLine("北京时间：" + stamp(date, 480))
            sb.appendLine("UTC：" + stamp(date, 0))
            sb.appendLine("距今：" + ago(now - value))
        } else {
            val date = parseDate(text)
            sb.appendLine("日期：" + text)
            sb.appendLine("秒级时间戳：" + date.time / 1000)
            sb.appendLine("毫秒时间戳：" + date.time)
            sb.appendLine("北京时间：" + stamp(date, 480))
            sb.appendLine("距今：" + ago(now - date.time))
            val calendar = Calendar.getInstance()
            calendar.time = date
            sb.appendLine("星期：" + weekName(calendar.get(Calendar.DAY_OF_WEEK)))
            sb.appendLine("一年中的第 " + calendar.get(Calendar.DAY_OF_YEAR) + " 天")
        }
        sb.appendLine("")
        sb.append("当前时间戳：" + (System.currentTimeMillis() / 1000) + " 秒 / " + System.currentTimeMillis() + " 毫秒")
        return sb.toString()
    }

    private fun stamp(date: Date, offsetMinutes: Int): String {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
        val hours = Math.abs(offsetMinutes) / 60
        val sign = if (offsetMinutes >= 0) "+" else "-"
        format.timeZone = TimeZone.getTimeZone("GMT" + sign + String.format(Locale.US, "%02d", hours) + ":00")
        return format.format(date)
    }

    fun ago(delta: Long): String {
        val abs = Math.abs(delta)
        val suffix = if (delta >= 0) "前" else "后"
        val text = when {
            abs < 60_000L -> (abs / 1000).toString() + " 秒"
            abs < 3_600_000L -> (abs / 60_000).toString() + " 分钟"
            abs < 86_400_000L -> (abs / 3_600_000).toString() + " 小时"
            abs < 2_592_000_000L -> (abs / 86_400_000).toString() + " 天"
            else -> (abs / 2_592_000_000L).toString() + " 个月"
        }
        return text + suffix
    }

    private fun weekName(day: Int): String = when (day) {
        Calendar.MONDAY -> "星期一"
        Calendar.TUESDAY -> "星期二"
        Calendar.WEDNESDAY -> "星期三"
        Calendar.THURSDAY -> "星期四"
        Calendar.FRIDAY -> "星期五"
        Calendar.SATURDAY -> "星期六"
        else -> "星期日"
    }

    fun dateDiff(startText: String, endText: String, addDaysText: String): String {
        val start = parseDate(startText)
        val sb = StringBuilder()
        sb.appendLine("起始日期：" + SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(start))
        if (endText.isNotBlank()) {
            val end = parseDate(endText)
            val diff = (end.time - start.time) / 86_400_000L
            sb.appendLine("结束日期：" + SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(end))
            sb.appendLine("相差天数：" + Math.abs(diff) + " 天" + if (diff < 0) "（结束早于起始）" else "")
            sb.appendLine("相差周数：" + String.format(Locale.US, "%.1f", Math.abs(diff) / 7.0) + " 周")
            sb.appendLine("含首尾共：" + (Math.abs(diff) + 1) + " 天")
        }
        if (addDaysText.isNotBlank()) {
            val days = addDaysText.trim().toLongOrNull() ?: throw IllegalArgumentException("加减天数请填整数，例如 30 或 -15")
            val calendar = Calendar.getInstance()
            calendar.time = start
            calendar.add(Calendar.DAY_OF_YEAR, days.toInt())
            val target = calendar.time
            sb.appendLine("")
            sb.appendLine((if (days >= 0) "往后 " else "往前 ") + Math.abs(days) + " 天：" + SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(target))
            sb.appendLine("星期：" + weekName(calendar.get(Calendar.DAY_OF_WEEK)))
        }
        sb.appendLine("")
        sb.appendLine("今天：" + SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date()) + " " + weekName(Calendar.getInstance().get(Calendar.DAY_OF_WEEK)))
        val daysToYearEnd = (parseDate((Calendar.getInstance().get(Calendar.YEAR)).toString() + "-12-31").time - parseDate(SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())).time) / 86_400_000L
        sb.append("距今年结束还有 " + daysToYearEnd + " 天")
        return sb.toString()
    }

    fun worldClock(): String {
        val zones = listOf(
            "北京" to "Asia/Shanghai", "东京" to "Asia/Tokyo", "首尔" to "Asia/Seoul",
            "新加坡" to "Asia/Singapore", "曼谷" to "Asia/Bangkok", "迪拜" to "Asia/Dubai",
            "莫斯科" to "Europe/Moscow", "伦敦" to "Europe/London", "巴黎" to "Europe/Paris",
            "柏林" to "Europe/Berlin", "罗马" to "Europe/Rome", "开罗" to "Africa/Cairo",
            "内罗毕" to "Africa/Nairobi", "纽约" to "America/New_York", "芝加哥" to "America/Chicago",
            "丹佛" to "America/Denver", "洛杉矶" to "America/Los_Angeles",
            "圣保罗" to "America/Sao_Paulo", "布宜诺斯艾利斯" to "America/Argentina/Buenos_Aires",
            "悉尼" to "Australia/Sydney", "奥克兰" to "Pacific/Auckland", "檀香山" to "Pacific/Honolulu",
        )
        val sb = StringBuilder()
        val beijing = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        sb.appendLine("北京时间：" + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(beijing.time))
        sb.appendLine("")
        val now = System.currentTimeMillis()
        for ((name, zone) in zones) {
            val format = SimpleDateFormat("HH:mm", Locale.CHINA)
            format.timeZone = TimeZone.getTimeZone(zone)
            val formatDate = SimpleDateFormat("MM-dd", Locale.CHINA)
            formatDate.timeZone = TimeZone.getTimeZone(zone)
            val offsetHours = TimeZone.getTimeZone(zone).getOffset(now) / 3_600_000
            val diff = offsetHours - 8
            val tail = when {
                diff == 0 -> "同时区"
                diff > 0 -> "早 " + diff + " 小时"
                else -> "晚 " + (-diff) + " 小时"
            }
            sb.appendLine(name + "：" + format.format(Date(now)) + " · " + formatDate.format(Date(now)) + " · UTC" + (if (offsetHours >= 0) "+" else "") + offsetHours + "（" + tail + "）")
        }
        sb.append("合计 " + zones.size + " 个时区，时间来自系统时区库")
        return sb.toString()
    }

    private val signs = listOf(
        Triple("摩羯座", 12 to 22, 1 to 19), Triple("水瓶座", 1 to 20, 2 to 18),
        Triple("双鱼座", 2 to 19, 3 to 20), Triple("白羊座", 3 to 21, 4 to 19),
        Triple("金牛座", 4 to 20, 5 to 20), Triple("双子座", 5 to 21, 6 to 21),
        Triple("巨蟹座", 6 to 22, 7 to 22), Triple("狮子座", 7 to 23, 8 to 22),
        Triple("处女座", 8 to 23, 9 to 22), Triple("天秤座", 9 to 23, 10 to 23),
        Triple("天蝎座", 10 to 24, 11 to 22), Triple("射手座", 11 to 23, 12 to 21),
    )

    private val signText = mapOf(
        "白羊座" to "行动力强，喜欢直接给答案，遇到慢节奏容易失去耐心",
        "金牛座" to "看重稳定的手感与实在的收获，决定前会把成本算清楚",
        "双子座" to "信息量大、反应快，喜欢把不同观点并排放在一起看",
        "巨蟹座" to "对氛围敏感，先照顾情绪再谈事情，习惯把熟悉的人放在前面",
        "狮子座" to "需要被看见，擅长在关键时刻把场面撑起来",
        "处女座" to "细节控，习惯先检查再交付，容易对自己要求过高",
        "天秤座" to "喜欢平衡与体面，做决定前会反复权衡各方感受",
        "天蝎座" to "观察深、记得久，一旦确认目标就很少回头",
        "射手座" to "追求广度与自由，讨厌被细碎的规则缠住",
        "摩羯座" to "目标清晰、耐受力好，习惯用长期进度衡量自己",
        "水瓶座" to "思路跳脱，喜欢从系统层面重新设计问题",
        "双鱼座" to "共情能力强，容易被氛围与故事打动",
    )

    fun zodiac(dateText: String): String {
        val calendar = Calendar.getInstance()
        calendar.time = if (dateText.isBlank()) Date() else parseDate(dateText)
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        var name = "摩羯座"
        for (sign in signs) {
            val start = sign.second
            val end = sign.third
            val inRange = if (start.first <= end.first) {
                (month == start.first && day >= start.second) || (month == end.first && day <= end.second) || (month > start.first && month < end.first)
            } else {
                (month == start.first && day >= start.second) || (month == end.first && day <= end.second)
            }
            if (inRange) {
                name = sign.first
                break
            }
        }
        val sb = StringBuilder()
        sb.appendLine("日期：" + SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(calendar.time))
        sb.appendLine("星座：" + name)
        sb.appendLine("关键词：" + (signText[name] ?: ""))
        sb.appendLine("")
        val seed = (month * 31 + day) * 7 + name.length
        val luck = 60 + seed % 41
        val colors = listOf("靛蓝", "雾灰", "暖橙", "苔绿", "米白", "酒红", "月白")
        val numbers = listOf(1, 3, 5, 7, 9, 11, 13, 17, 21, 23, 29)
        sb.appendLine("今日参考指数：" + luck + " / 100（本机离线生成，仅供娱乐）")
        sb.appendLine("幸运色：" + colors[seed % colors.size])
        sb.appendLine("幸运数：" + numbers[seed % numbers.size])
        sb.appendLine("")
        sb.append("说明：星座内容为娱乐向文本，不构成任何建议")
        return sb.toString()
    }

    fun randomInt(minText: String, maxText: String): String {
        val min = minText.trim().toLongOrNull() ?: 0L
        val max = maxText.trim().toLongOrNull() ?: 100L
        val low = minOf(min, max)
        val high = maxOf(min, max)
        if (high - low > Int.MAX_VALUE) throw IllegalArgumentException("区间过大")
        val random = java.security.SecureRandom()
        val value = low + random.nextInt((high - low + 1).toInt()).toLong()
        return "区间：" + low + " – " + high + "\n随机结果：" + value
    }

    fun dice(sides: Int, count: Int): String {
        val s = sides.coerceIn(2, 100)
        val n = count.coerceIn(1, 20)
        val random = java.security.SecureRandom()
        val values = (1..n).map { 1 + random.nextInt(s) }
        return "掷 " + n + " 枚 " + s + " 面骰：\n结果：" + values.joinToString("、") + "\n合计：" + values.sum()
    }

    fun coin(times: Int): String {
        val n = times.coerceIn(1, 20)
        val random = java.security.SecureRandom()
        val values = (1..n).map { if (random.nextBoolean()) "正" else "反" }
        val heads = values.count { it == "正" }
        return "抛 " + n + " 次：\n" + values.joinToString(" ") + "\n正面 " + heads + " 次 · 反面 " + (n - heads) + " 次"
    }

    fun draw(namesText: String, countText: String): String {
        val names = namesText.split(Regex("[\\n,，;；\\s]+")).filter { it.isNotBlank() }
        if (names.isEmpty()) throw IllegalArgumentException("请填写候选项，每行一个")
        val count = (countText.trim().toIntOrNull() ?: 1).coerceIn(1, names.size)
        val picked = names.shuffled().take(count)
        val sb = StringBuilder()
        sb.appendLine("候选项：" + names.size + " 个")
        sb.appendLine("抽取 " + count + " 个：")
        picked.forEachIndexed { index, item -> sb.appendLine("  " + (index + 1) + ". " + item) }
        return sb.toString().trimEnd()
    }
}
