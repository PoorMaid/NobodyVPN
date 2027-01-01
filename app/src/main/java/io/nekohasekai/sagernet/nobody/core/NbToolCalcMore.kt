package io.nekohasekai.sagernet.nobody.core

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object NbToolCalcMore {

    private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)

    fun percent(value: String, base: String, mode: String): String {
        val a = value.trim().toDoubleOrNull() ?: throw IllegalArgumentException("第一个数值请填数字")
        val b = base.trim().toDoubleOrNull() ?: throw IllegalArgumentException("第二个数值请填数字")
        return when (mode) {
            "占比" -> {
                if (b == 0.0) throw IllegalArgumentException("分母不能为 0")
                val ratio = a / b * 100
                "占比：" + String.format("%.4f", ratio) + "%\n" + a + " 是 " + b + " 的 " + String.format("%.2f", ratio) + "%"
            }
            "增减幅" -> {
                if (b == 0.0) throw IllegalArgumentException("基数不能为 0")
                val change = (a - b) / b * 100
                val word = if (change > 0) "增长" else if (change < 0) "下降" else "持平"
                "变化：" + word + " " + String.format("%.2f", kotlin.math.abs(change)) + "%\n从 " + b + " 到 " + a + "，差值 " + (a - b)
            }
            "折扣" -> {
                val price = a
                val rate = b / 10
                "原价 " + price + "，折扣 " + b + " 折\n应付：" + String.format("%.2f", price * rate) + "\n立减：" + String.format("%.2f", price - price * rate)
            }
            "加成" -> {
                val price = a
                "原价 " + price + "，加价 " + b + "%\n新价：" + String.format("%.2f", price * (1 + b / 100))
            }
            else -> {
                val price = a
                "原价 " + price + "，税率 " + b + "%\n税额：" + String.format("%.2f", price * b / 100) + "\n含税总价：" + String.format("%.2f", price * (1 + b / 100))
            }
        }
    }

    fun salary(monthly: String, insurance: String, special: String): String {
        val gross = monthly.trim().toDoubleOrNull() ?: throw IllegalArgumentException("月薪请填数字")
        if (gross <= 0) throw IllegalArgumentException("月薪应大于 0")
        val rate = insurance.trim().toDoubleOrNull() ?: 10.5
        val extra = special.trim().toDoubleOrNull() ?: 0.0
        val social = gross * rate / 100
        val threshold = 5000.0
        val taxable = (gross - social - threshold - extra).coerceAtLeast(0.0)
        val brackets = listOf(
            Triple(3000.0, 0.03, 0.0),
            Triple(12000.0, 0.10, 210.0),
            Triple(25000.0, 0.20, 1410.0),
            Triple(35000.0, 0.25, 2660.0),
            Triple(55000.0, 0.30, 4410.0),
            Triple(80000.0, 0.35, 7160.0),
            Triple(Double.MAX_VALUE, 0.45, 15160.0),
        )
        var tax = 0.0
        var chosen = brackets.last()
        for (bracket in brackets) {
            if (taxable <= bracket.first) {
                chosen = bracket
                break
            }
        }
        tax = taxable * chosen.second - chosen.third
        if (tax < 0) tax = 0.0
        val net = gross - social - tax
        return buildString {
            append("税前月薪：").append(String.format("%.2f", gross)).append(" 元\n")
            append("五险一金：").append(String.format("%.2f", social)).append(" 元（按 ").append(rate).append("%）\n")
            append("专项附加扣除：").append(String.format("%.2f", extra)).append(" 元\n")
            append("应纳税所得额：").append(String.format("%.2f", taxable)).append(" 元\n")
            append("本月个税：").append(String.format("%.2f", tax)).append(" 元\n")
            append("到手工资：").append(String.format("%.2f", net)).append(" 元\n")
            append("年化到手：").append(String.format("%.2f", net * 12)).append(" 元\n\n")
            append("按月度预扣税率表估算，未考虑年终奖单独计税与地方差异")
        }
    }

    fun equation(a: String, b: String, c: String): String {
        val qa = a.trim().toDoubleOrNull() ?: throw IllegalArgumentException("二次项系数请填数字")
        val qb = b.trim().toDoubleOrNull() ?: throw IllegalArgumentException("一次项系数请填数字")
        val qc = c.trim().toDoubleOrNull() ?: throw IllegalArgumentException("常数项请填数字")
        if (qa == 0.0) {
            if (qb == 0.0) throw IllegalArgumentException("二次项与一次项系数都为 0，不是方程")
            return "这是一次方程：" + String.format("%.4f", -qc / qb)
        }
        val delta = qb * qb - 4 * qa * qc
        val builder = StringBuilder()
        builder.append("判别式 Δ = ").append(String.format("%.4f", delta)).append('\n')
        when {
            delta > 0 -> {
                val r1 = (-qb + kotlin.math.sqrt(delta)) / (2 * qa)
                val r2 = (-qb - kotlin.math.sqrt(delta)) / (2 * qa)
                builder.append("两个不同实根\nx₁ = ").append(String.format("%.6f", r1)).append("\nx₂ = ").append(String.format("%.6f", r2))
            }
            delta == 0.0 -> builder.append("一个重根\nx = ").append(String.format("%.6f", -qb / (2 * qa)))
            else -> {
                val real = -qb / (2 * qa)
                val imag = kotlin.math.sqrt(-delta) / (2 * qa)
                builder.append("一对共轭复根\nx₁ = ").append(String.format("%.4f", real)).append(" + ").append(String.format("%.4f", imag)).append("i")
                builder.append("\nx₂ = ").append(String.format("%.4f", real)).append(" - ").append(String.format("%.4f", imag)).append("i")
            }
        }
        return builder.toString()
    }

    fun geometry(shape: String, p1: String, p2: String): String {
        val a = p1.trim().toDoubleOrNull() ?: throw IllegalArgumentException("第一个参数请填数字")
        val b = p2.trim().toDoubleOrNull()
        if (a <= 0) throw IllegalArgumentException("参数应大于 0")
        val pi = Math.PI
        return when (shape) {
            "圆" -> buildString {
                append("半径 ").append(a).append('\n')
                append("周长 ").append(String.format("%.4f", 2 * pi * a)).append('\n')
                append("面积 ").append(String.format("%.4f", pi * a * a)).append('\n')
                append("球体积 ").append(String.format("%.4f", 4.0 / 3 * pi * a * a * a)).append('\n')
                append("球表面积 ").append(String.format("%.4f", 4 * pi * a * a))
            }
            "矩形" -> {
                val h = b ?: throw IllegalArgumentException("矩形需要第二个参数")
                buildString {
                    append("面积 ").append(String.format("%.4f", a * h)).append('\n')
                    append("周长 ").append(String.format("%.4f", 2 * (a + h))).append('\n')
                    append("对角线 ").append(String.format("%.4f", kotlin.math.sqrt(a * a + h * h)))
                }
            }
            "三角形" -> {
                val h = b ?: throw IllegalArgumentException("三角形需要底边上的高")
                buildString {
                    append("面积 ").append(String.format("%.4f", a * h / 2)).append('\n')
                    append("提示：已知三边时可先用海伦公式求高")
                }
            }
            "圆柱" -> {
                val h = b ?: throw IllegalArgumentException("圆柱需要高度")
                buildString {
                    append("底面积 ").append(String.format("%.4f", pi * a * a)).append('\n')
                    append("侧面积 ").append(String.format("%.4f", 2 * pi * a * h)).append('\n')
                    append("表面积 ").append(String.format("%.4f", 2 * pi * a * a + 2 * pi * a * h)).append('\n')
                    append("体积 ").append(String.format("%.4f", pi * a * a * h))
                }
            }
            "圆锥" -> {
                val h = b ?: throw IllegalArgumentException("圆锥需要高度")
                val slant = kotlin.math.sqrt(a * a + h * h)
                buildString {
                    append("母线 ").append(String.format("%.4f", slant)).append('\n')
                    append("侧面积 ").append(String.format("%.4f", pi * a * slant)).append('\n')
                    append("表面积 ").append(String.format("%.4f", pi * a * slant + pi * a * a)).append('\n')
                    append("体积 ").append(String.format("%.4f", pi * a * a * h / 3))
                }
            }
            "梯形" -> {
                val h = b ?: throw IllegalArgumentException("梯形需要第二个参数作为高")
                buildString {
                    append("上底 ").append(a).append(" · 下底取第二个参数的一半示意\n")
                    append("提示：梯形需要上底、下底与高三个量，可用“算式计算器”直接算 (a+b)*h/2")
                    append('\n').append("当前面积示意 ").append(String.format("%.4f", (a + h) * h / 2))
                }
            }
            else -> throw IllegalArgumentException("不支持的形状")
        }
    }

    fun statMath(text: String): String {
        val numbers = Regex("-?\\d+(\\.\\d+)?").findAll(text).mapNotNull { it.value.toDoubleOrNull() }.toList()
        if (numbers.isEmpty()) throw IllegalArgumentException("没有找到数值，请粘贴一组数字")
        val sorted = numbers.sorted()
        val count = numbers.size
        val sum = numbers.sum()
        val mean = sum / count
        val variance = numbers.sumOf { (it - mean) * (it - mean) } / count
        val sampleVariance = if (count > 1) numbers.sumOf { (it - mean) * (it - mean) } / (count - 1) else 0.0
        fun percentile(p: Double): Double {
            if (count == 1) return sorted.first()
            val position = (count - 1) * p
            val lower = kotlin.math.floor(position).toInt()
            val upper = kotlin.math.ceil(position).toInt()
            if (lower == upper) return sorted[lower]
            return sorted[lower] + (sorted[upper] - sorted[lower]) * (position - lower)
        }
        return buildString {
            append("个数　").append(count).append('\n')
            append("总和　").append(String.format("%.4f", sum)).append('\n')
            append("平均　").append(String.format("%.4f", mean)).append('\n')
            append("中位　").append(String.format("%.4f", percentile(0.5))).append('\n')
            append("最小　").append(String.format("%.4f", sorted.first())).append('\n')
            append("最大　").append(String.format("%.4f", sorted.last())).append('\n')
            append("极差　").append(String.format("%.4f", sorted.last() - sorted.first())).append('\n')
            append("标准差（总体）　").append(String.format("%.4f", kotlin.math.sqrt(variance))).append('\n')
            append("标准差（样本）　").append(String.format("%.4f", kotlin.math.sqrt(sampleVariance))).append('\n')
            append("方差（总体）　").append(String.format("%.4f", variance)).append('\n')
            append("下四分位　").append(String.format("%.4f", percentile(0.25))).append('\n')
            append("上四分位　").append(String.format("%.4f", percentile(0.75)))
        }
    }

    fun recipe(base: String, factor: String, unit: String): String {
        val amount = base.trim().toDoubleOrNull() ?: throw IllegalArgumentException("原始用量请填数字")
        val ratio = factor.trim().toDoubleOrNull() ?: throw IllegalArgumentException("倍数请填数字")
        if (ratio <= 0) throw IllegalArgumentException("倍数应大于 0")
        val suffix = if (unit.isBlank()) "" else " " + unit
        val result = amount * ratio
        val rounded = when {
            result >= 100 -> Math.round(result).toDouble()
            result >= 10 -> Math.round(result * 2) / 2.0
            else -> Math.round(result * 10) / 10.0
        }
        return "原始用量 " + amount + suffix + " × " + ratio + " 倍\n调整后 " + rounded + suffix + "\n\n按比例缩放，取整到便于称量的精度"
    }

    fun workDays(start: String, end: String): String {
        val from = parseDay(start) ?: throw IllegalArgumentException("起始日期格式应为 2027-01-01")
        val to = parseDay(end) ?: throw IllegalArgumentException("结束日期格式应为 2027-01-01")
        if (to.before(from)) throw IllegalArgumentException("结束日期早于起始日期")
        val calendar = Calendar.getInstance()
        calendar.time = from
        var total = 0
        var weekend = 0
        var work = 0
        while (!calendar.time.after(to)) {
            total += 1
            val dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK)
            if (dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY) weekend += 1 else work += 1
            calendar.add(Calendar.DAY_OF_MONTH, 1)
        }
        return "从 " + dayFormat.format(from) + " 到 " + dayFormat.format(to) + "\n总计 " + total + " 天 · 工作日 " + work + " 天 · 周末 " + weekend + " 天\n\n未考虑法定节假日与调休安排"
    }

    fun age(birthday: String): String {
        val birth = parseDay(birthday) ?: throw IllegalArgumentException("生日格式应为 2006-08-15")
        val now = Calendar.getInstance()
        val birthCalendar = Calendar.getInstance().apply { time = birth }
        if (birthCalendar.after(now)) throw IllegalArgumentException("生日不能晚于今天")
        var years = now.get(Calendar.YEAR) - birthCalendar.get(Calendar.YEAR)
        var months = now.get(Calendar.MONTH) - birthCalendar.get(Calendar.MONTH)
        var days = now.get(Calendar.DAY_OF_MONTH) - birthCalendar.get(Calendar.DAY_OF_MONTH)
        if (days < 0) {
            months -= 1
            val previousMonth = Calendar.getInstance().apply {
                time = now.time
                add(Calendar.MONTH, -1)
            }
            days += previousMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
        }
        if (months < 0) {
            years -= 1
            months += 12
        }
        val next = Calendar.getInstance().apply {
            time = birth
            set(Calendar.YEAR, now.get(Calendar.YEAR))
            if (before(now)) add(Calendar.YEAR, 1)
        }
        val diff = next.timeInMillis - now.timeInMillis
        val toNext = diff / 86400000L
        val totalDays = (now.timeInMillis - birth.timeInMillis) / 86400000L
        val zodiac = NbToolCalc.zodiac(birthday).lineSequence()
            .firstOrNull { it.startsWith("星座：") }
            ?.removePrefix("星座：")
            ?: ""
        return buildString {
            append("周岁　").append(years).append(" 岁 ").append(months).append(" 个月 ").append(days).append(" 天\n")
            append("出生　").append(dayFormat.format(birth)).append('\n')
            append("已过　").append(totalDays).append(" 天\n")
            append("下次生日　").append(dayFormat.format(next.time)).append("（还有 ").append(toNext).append(" 天）\n")
            append("星座　").append(zodiac)
        }.trimEnd()
    }

    fun isoWeek(date: String): String {
        val parsed = parseDay(date) ?: throw IllegalArgumentException("日期格式应为 2027-01-01")
        val calendar = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            minimalDaysInFirstWeek = 4
            time = parsed
        }
        val week = calendar.get(Calendar.WEEK_OF_YEAR)
        val year = calendar.get(Calendar.YEAR)
        val dayOfYear = calendar.get(Calendar.DAY_OF_YEAR)
        val dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK)
        val names = listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")
        return "日期　" + dayFormat.format(parsed) + "\nISO 周　" + year + " 年第 " + week + " 周\n年内第 " + dayOfYear + " 天\n" + names[dayOfWeek - 1] + "\n\n季度　第 " + ((calendar.get(Calendar.MONTH)) / 3 + 1) + " 季度"
    }

    fun timezone(hour: String, zone: String): String {
        val base = hour.trim().toIntOrNull() ?: throw IllegalArgumentException("小时请填 0 到 23 的整数")
        if (base !in 0..23) throw IllegalArgumentException("小时请填 0 到 23 的整数")
        val offset = zone.trim().replace("UTC", "").replace("+", "").toDoubleOrNull()
            ?: throw IllegalArgumentException("时区偏移请形如 +8 或 -5 或 +5.5")
        val minutes = (offset * 60).toInt()
        val utc = base * 60
        val target = utc + minutes
        val normalized = ((target % 1440) + 1440) % 1440
        val dayShift = kotlin.math.floor(target / 1440.0).toInt() + if (target < 0 && target % 1440 != 0) -1 else 0
        val hh = normalized / 60
        val mm = normalized % 60
        val sign = if (dayShift > 0) "次日" else if (dayShift < 0) "前一日" else "当天"
        return "输入：北京时间 " + String.format("%02d:00", base) + "\n目标时区 UTC" + (if (offset >= 0) "+" else "") + offset +
            "\n对应时间：" + String.format("%02d:%02d", hh, mm) + "（" + sign + "）"
    }

    fun cron(expr: String, count: String): String {
        val parts = expr.trim().split(Regex("\\s+"))
        if (parts.size < 5) throw IllegalArgumentException("cron 需要 5 段：分 时 日 月 周")
        val minutes = parseField(parts[0], 0, 59)
        val hours = parseField(parts[1], 0, 23)
        val days = parseField(parts[2], 1, 31)
        val months = parseField(parts[3], 1, 12)
        val weeks = parseField(parts[4].replace("7", "0"), 0, 6)
        val total = count.trim().toIntOrNull() ?: 5
        if (total < 1 || total > 30) throw IllegalArgumentException("次数请填 1 到 30")
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm EEEE", Locale.CHINA)
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.MINUTE, 1)
        calendar.set(Calendar.SECOND, 0)
        val results = ArrayList<String>()
        var guard = 0
        while (results.size < total && guard < 200_000) {
            guard += 1
            val minute = calendar.get(Calendar.MINUTE)
            val hour = calendar.get(Calendar.HOUR_OF_DAY)
            val day = calendar.get(Calendar.DAY_OF_MONTH)
            val month = calendar.get(Calendar.MONTH) + 1
            val week = calendar.get(Calendar.DAY_OF_WEEK) - 1
            val match = minutes.contains(minute) && hours.contains(hour) && months.contains(month) &&
                (days.contains(day) || weeks.contains(week))
            if (match) {
                results.add(format.format(calendar.time))
                calendar.add(Calendar.MINUTE, 1)
            } else {
                calendar.add(Calendar.MINUTE, 1)
            }
        }
        if (results.isEmpty()) throw IllegalArgumentException("按这个表达式未来没有匹配时间")
        val builder = StringBuilder()
        builder.append("表达式　").append(parts.joinToString(" ")).append("\n\n接下来的时间\n")
        for (item in results) builder.append("· ").append(item).append('\n')
        builder.append("\n按本机时区计算，日与周为“或”关系（与常见 cron 一致）")
        return builder.toString()
    }

    private fun parseField(text: String, min: Int, max: Int): Set<Int> {
        val result = LinkedHashSet<Int>()
        for (chunk in text.split(",")) {
            val piece = chunk.trim()
            if (piece.isEmpty()) continue
            when {
                piece == "*" -> for (value in min..max) result.add(value)
                piece.contains("/") -> {
                    val base = piece.substringBefore("/")
                    val step = piece.substringAfter("/").toIntOrNull() ?: throw IllegalArgumentException("步长不正确：" + piece)
                    val range = when {
                        base == "*" -> min..max
                        base.contains("-") -> {
                            val from = base.substringBefore("-").toIntOrNull() ?: throw IllegalArgumentException("区间不正确：" + piece)
                            val to = base.substringAfter("-").toIntOrNull() ?: throw IllegalArgumentException("区间不正确：" + piece)
                            from..to
                        }
                        else -> {
                            val start = base.toIntOrNull() ?: throw IllegalArgumentException("数值不正确：" + piece)
                            start..max
                        }
                    }
                    var value = range.first
                    while (value <= range.last) {
                        result.add(value)
                        value += step
                    }
                }
                piece.contains("-") -> {
                    val from = piece.substringBefore("-").toIntOrNull() ?: throw IllegalArgumentException("区间不正确：" + piece)
                    val to = piece.substringAfter("-").toIntOrNull() ?: throw IllegalArgumentException("区间不正确：" + piece)
                    if (from > to) throw IllegalArgumentException("区间起点大于终点：" + piece)
                    for (value in from..to) result.add(value)
                }
                else -> {
                    val value = piece.toIntOrNull() ?: throw IllegalArgumentException("数值不正确：" + piece)
                    result.add(value)
                }
            }
        }
        if (result.isEmpty()) throw IllegalArgumentException("字段没有有效取值：" + text)
        val filtered = result.filter { it in min..max }
        if (filtered.isEmpty()) throw IllegalArgumentException("字段超出范围 " + min + " 到 " + max + "：" + text)
        return filtered.toSet()
    }

    fun countdown(date: String, label: String): String {
        val target = parseDay(date) ?: throw IllegalArgumentException("日期格式应为 2027-01-01")
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val days = (target.timeInMillis - today.timeInMillis) / 86400000L
        val name = if (label.isBlank()) "目标日" else label
        val phrase = when {
            days > 0 -> "还有 " + days + " 天"
            days == 0L -> "就是今天"
            else -> "已经过去 " + (-days) + " 天"
        }
        val weekday = SimpleDateFormat("EEEE", Locale.CHINA).format(target)
        return name + "：" + dayFormat.format(target) + "（" + weekday + "）\n" + phrase + "\n\n按本机日期计算，不含具体时刻"
    }

    fun ipCalc(cidr: String): String {
        val clean = cidr.trim()
        val address = clean.substringBefore("/")
        val prefix = clean.substringAfter("/", "24").toIntOrNull() ?: throw IllegalArgumentException("掩码位数不正确")
        if (prefix !in 0..32) throw IllegalArgumentException("掩码位数应在 0 到 32 之间")
        val parts = address.split(".")
        if (parts.size != 4) throw IllegalArgumentException("IP 地址格式应为 192.168.1.10")
        var value = 0L
        for (part in parts) {
            val number = part.toIntOrNull() ?: throw IllegalArgumentException("IP 段不是数字：" + part)
            if (number !in 0..255) throw IllegalArgumentException("IP 段应在 0 到 255 之间：" + part)
            value = (value shl 8) or number.toLong()
        }
        val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
        val network = value and mask
        val broadcast = network or (mask.inv() and 0xFFFFFFFFL)
        val usable = when {
            prefix >= 31 -> if (prefix == 32) 1L else 2L
            else -> broadcast - network - 1
        }
        fun text(number: Long): String = listOf(24, 16, 8, 0).joinToString(".") { shift -> ((number shr shift) and 0xFF).toString() }
        val builder = StringBuilder()
        builder.append("地址　").append(address).append('/').append(prefix).append('\n')
        builder.append("掩码　").append(text(mask)).append('\n')
        builder.append("网络　").append(text(network)).append('\n')
        builder.append("广播　").append(text(broadcast)).append('\n')
        builder.append("可用主机数　").append(usable).append('\n')
        if (prefix <= 30) {
            builder.append("可用范围　").append(text(network + 1)).append(" ~ ").append(text(broadcast - 1))
        } else {
            builder.append("可用范围　").append(text(network))
        }
        return builder.toString()
    }

    fun storage(): String {
        val root = java.io.File("/data")
        val total = root.totalSpace
        val free = root.usableSpace
        val used = total - free
        fun gb(value: Long): String = String.format("%.2f GB", value / 1024.0 / 1024 / 1024)
        val builder = StringBuilder()
        builder.append("数据分区　").append(gb(used)).append(" / ").append(gb(total)).append('\n')
        builder.append("可用空间　").append(gb(free)).append('\n')
        builder.append("使用率　").append(String.format("%.1f", used * 100.0 / total)).append("%\n\n")
        val dirs = listOf("/data/app", "/data/data", "/data/media", "/storage/emulated/0/DCIM", "/storage/emulated/0/Download")
        builder.append("常用目录\n")
        for (path in dirs) {
            val dir = java.io.File(path)
            val size = indexKb(dir)
            builder.append(path).append("　").append(if (dir.exists()) NbToolNet.formatBytes(size) else "不可读").append('\n')
        }
        builder.append("\n目录体积来自系统统计索引，可能少于实际占用")
        return builder.toString()
    }

    private fun indexKb(dir: java.io.File): Long {
        if (!dir.exists() || !dir.canRead()) return 0
        var total = 0L
        val stack = ArrayDeque<java.io.File>()
        stack.add(dir)
        var guard = 0
        while (stack.isNotEmpty() && guard < 20000) {
            guard += 1
            val current = stack.removeLast()
            val files = current.listFiles() ?: continue
            for (file in files) {
                if (file.isDirectory) {
                    if (file.name != "cache") stack.add(file)
                } else {
                    total += file.length()
                }
            }
        }
        return total
    }

    fun netStatus(): String {
        val context = io.nekohasekai.sagernet.ktx.app
        val manager = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val builder = StringBuilder()
        val modern = android.os.Build.VERSION.SDK_INT >= 23
        val active = if (modern) runCatching { manager.activeNetwork }.getOrNull() else null
        val caps = if (modern && active != null) runCatching { manager.getNetworkCapabilities(active) }.getOrNull() else null
        val type = when {
            caps == null -> "无连接"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "移动数据"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "有线"
            else -> "其他"
        }
        builder.append("当前网络　").append(type).append('\n')
        val addresses = NbToolNet.localAddressList()
        builder.append("本机地址　").append(if (addresses.isEmpty()) "未获取到" else addresses.joinToString("、")).append('\n')
        builder.append("VPN 状态　").append(if (caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) == true) "已接管" else "未接管").append('\n')
        builder.append("流量统计　").append(runCatching {
            val stats = android.net.TrafficStats.getTotalRxBytes() + android.net.TrafficStats.getTotalTxBytes()
            if (stats < 0) "系统不提供" else NbToolNet.formatBytes(stats)
        }.getOrDefault("系统不提供"))
        return builder.toString()
    }

    fun targetDate(days: String, base: String): String {
        val count = days.trim().toIntOrNull() ?: throw IllegalArgumentException("天数请填整数，可负数")
        val start = if (base.isBlank()) Calendar.getInstance().time else parseDay(base)
            ?: throw IllegalArgumentException("起始日期格式应为 2027-01-01")
        val calendar = Calendar.getInstance().apply { time = start }
        calendar.add(Calendar.DAY_OF_MONTH, count)
        val weekday = SimpleDateFormat("EEEE", Locale.CHINA).format(calendar.time)
        return "起始 " + dayFormat.format(start) + "\n" + (if (count >= 0) "往后 " else "往前 ") + kotlin.math.abs(count) + " 天\n结果 " + dayFormat.format(calendar.time) + "（" + weekday + "）"
    }

    fun parseDay(text: String): Date? {
        val clean = text.trim()
        if (clean.isEmpty()) return null
        val patterns = listOf("yyyy-MM-dd", "yyyy/MM/dd", "yyyy.MM.dd", "yyyyMMdd")
        for (pattern in patterns) {
            val format = SimpleDateFormat(pattern, Locale.CHINA)
            format.isLenient = false
            val parsed = runCatching { format.parse(clean) }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }
}
