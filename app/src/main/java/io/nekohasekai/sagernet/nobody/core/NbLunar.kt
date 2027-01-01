package io.nekohasekai.sagernet.nobody.core

import android.os.Build
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object NbLunar {

    private val stems = arrayOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸")
    private val branches = arrayOf("子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥")
    private val animals = arrayOf("鼠", "牛", "虎", "兔", "龙", "蛇", "马", "羊", "猴", "鸡", "狗", "猪")
    private val monthNames = arrayOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊")
    private val dayTens = arrayOf("初", "十", "廿", "三")
    private val dayUnits = arrayOf("十", "一", "二", "三", "四", "五", "六", "七", "八", "九")

    private val terms = arrayOf(
        "小寒", "大寒", "立春", "雨水", "惊蛰", "春分", "清明", "谷雨",
        "立夏", "小满", "芒种", "夏至", "小暑", "大暑", "立秋", "处暑",
        "白露", "秋分", "寒露", "霜降", "立冬", "小雪", "大雪", "冬至",
    )

    private val termMinutes = intArrayOf(
        0, 21208, 42467, 63836, 85337, 107014, 128867, 150921,
        173149, 195551, 218072, 240693, 263343, 285989, 308563, 331033,
        353350, 375494, 397447, 419210, 440795, 462224, 483532, 504758,
    )

    fun supported(): Boolean = Build.VERSION.SDK_INT >= 24

    fun solarToLunar(dateText: String): String {
        if (!supported()) throw IllegalArgumentException("农历换算需要 Android 7.0 及以上系统，当前系统为 " + Build.VERSION.RELEASE)
        val date = if (dateText.isBlank()) Date() else NbToolCalc.parseDate(dateText)
        val lunar = lunarOf(date)
        val sb = StringBuilder()
        sb.appendLine("公历：" + SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(date) + " " + weekday(date))
        sb.appendLine("农历：" + lunar.stemBranch + "年 " + lunar.monthName + "月" + lunar.dayName)
        sb.appendLine("生肖：" + lunar.animal + " · 干支：" + lunar.stemBranch + "（" + lunar.cycle + "）")
        if (lunar.leap) sb.appendLine("提示：该月为闰月")
        val term = termOf(date)
        if (term != null) sb.appendLine("节气：今天是 " + term)
        sb.appendLine("")
        sb.appendLine("季节参考：" + lunar.season)
        val nextTerm = nextTerm(date)
        sb.appendLine("下一个节气：" + nextTerm)
        sb.appendLine("")
        sb.append("说明：农历与干支按系统内置的 ICU 中国历法换算，节气为常用近似算法")
        return sb.toString()
    }

    class Lunar(
        val year: Int,
        val month: Int,
        val day: Int,
        val leap: Boolean,
        val monthName: String,
        val dayName: String,
        val stemBranch: String,
        val animal: String,
        val cycle: String,
        val season: String,
    )

    fun lunarOf(date: Date): Lunar {
        val cc = android.icu.util.ChineseCalendar()
        cc.time = date
        val month = cc.get(android.icu.util.Calendar.MONTH) + 1
        val day = cc.get(android.icu.util.Calendar.DAY_OF_MONTH)
        val leap = cc.get(android.icu.util.ChineseCalendar.IS_LEAP_MONTH) == 1
        val calendar = Calendar.getInstance()
        calendar.time = date
        val gregorianYear = calendar.get(Calendar.YEAR)
        val newYear = lunarNewYear(gregorianYear)
        val lunarYear = if (date.before(newYear)) gregorianYear - 1 else gregorianYear
        val index = ((lunarYear - 4) % 60 + 60) % 60
        val stem = stems[index % 10]
        val branch = branches[index % 12]
        val animal = animals[index % 12]
        val monthName = (if (leap) "闰" else "") + monthNames[(month - 1).coerceIn(0, 11)]
        val dayName = dayText(day)
        val season = when (month) {
            1, 2, 3 -> "春季（寅卯辰月）"
            4, 5, 6 -> "夏季（巳午未月）"
            7, 8, 9 -> "秋季（申酉戌月）"
            else -> "冬季（亥子丑月）"
        }
        return Lunar(
            lunarYear, month, day, leap, monthName, dayName,
            stem + branch, animal, "六十甲子第 " + (index + 1) + " 位", season,
        )
    }

    private fun lunarNewYear(year: Int): Date {
        val cc = android.icu.util.ChineseCalendar()
        val calendar = Calendar.getInstance()
        calendar.clear()
        calendar.set(year, Calendar.JANUARY, 20, 12, 0, 0)
        var probe = calendar.time
        for (i in 0..45) {
            cc.time = probe
            val month = cc.get(android.icu.util.Calendar.MONTH) + 1
            val day = cc.get(android.icu.util.Calendar.DAY_OF_MONTH)
            val leap = cc.get(android.icu.util.ChineseCalendar.IS_LEAP_MONTH) == 1
            if (month == 1 && day == 1 && !leap) return probe
            calendar.add(Calendar.DAY_OF_YEAR, 1)
            probe = calendar.time
        }
        calendar.clear()
        calendar.set(year, Calendar.FEBRUARY, 4, 0, 0, 0)
        return calendar.time
    }

    private fun dayText(day: Int): String {
        if (day == 10) return "初十"
        if (day == 20) return "二十"
        if (day == 30) return "三十"
        val ten = day / 10
        val unit = day % 10
        if (unit == 0) return dayTens[ten] + "十"
        return dayTens[ten] + dayUnits[unit]
    }

    private fun weekday(date: Date): String {
        val calendar = Calendar.getInstance()
        calendar.time = date
        return when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "星期一"
            Calendar.TUESDAY -> "星期二"
            Calendar.WEDNESDAY -> "星期三"
            Calendar.THURSDAY -> "星期四"
            Calendar.FRIDAY -> "星期五"
            Calendar.SATURDAY -> "星期六"
            else -> "星期日"
        }
    }

    fun termDates(year: Int): List<Pair<String, Date>> {
        val base = Calendar.getInstance(TimeZone.getTimeZone("GMT+8"))
        base.clear()
        base.set(1900, Calendar.JANUARY, 6, 2, 5, 0)
        val baseMillis = base.timeInMillis
        val result = ArrayList<Pair<String, Date>>()
        for (i in terms.indices) {
            val minutes = 525948.76 * (year - 1900) + termMinutes[i]
            val millis = baseMillis + (minutes * 60_000L).toLong()
            result.add(terms[i] to Date(millis))
        }
        return result
    }

    fun termOf(date: Date): String? {
        val calendar = Calendar.getInstance()
        calendar.time = date
        val year = calendar.get(Calendar.YEAR)
        val dayStart = startOfDay(date)
        for ((name, at) in termDates(year)) {
            if (startOfDay(at) == dayStart) return name
        }
        return null
    }

    fun nextTerm(date: Date): String {
        val calendar = Calendar.getInstance()
        calendar.time = date
        var year = calendar.get(Calendar.YEAR)
        var best: Pair<String, Date>? = null
        val candidates = ArrayList<Pair<String, Date>>()
        candidates.addAll(termDates(year))
        candidates.addAll(termDates(year + 1))
        for (item in candidates) {
            if (item.second.after(date)) {
                if (best == null || item.second.before(best.second)) best = item
            }
        }
        val found = best ?: return "无法计算"
        val diff = (startOfDay(found.second) - startOfDay(date)) / 86_400_000L
        val format = SimpleDateFormat("M月d日", Locale.CHINA)
        return found.first + "（" + format.format(found.second) + "，" + (if (diff <= 0) "今天" else diff.toString() + " 天后") + "）"
    }

    fun allTerms(year: Int): String {
        val sb = StringBuilder()
        sb.appendLine(year.toString() + " 年二十四节气（北京时间）：")
        for ((name, at) in termDates(year)) {
            sb.appendLine(name + "：" + SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(at))
        }
        sb.append("节气时刻为常用近似算法，与权威历书可能有几分钟到十几分钟差异")
        return sb.toString()
    }

    private fun startOfDay(date: Date): Long {
        val calendar = Calendar.getInstance()
        calendar.time = date
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }
}
