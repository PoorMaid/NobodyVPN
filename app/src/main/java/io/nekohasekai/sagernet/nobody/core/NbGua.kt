package io.nekohasekai.sagernet.nobody.core

import kotlin.random.Random

class GuaLine(val value: Int) {

    val yang: Boolean get() = value == 7 || value == 9
    val moving: Boolean get() = value == 6 || value == 9

    val label: String get() = when (value) {
        6 -> "老阴"
        7 -> "少阳"
        8 -> "少阴"
        else -> "老阳"
    }

    val mark: String get() = if (yang) "━━━━━━" else "━━━  ━━━"

    fun changed(): GuaLine = when (value) {
        6 -> GuaLine(7)
        9 -> GuaLine(8)
        else -> GuaLine(value)
    }
}

class GuaResult(
    val lines: List<GuaLine>,
    val name: String,
    val upper: String,
    val lower: String,
    val changedName: String?,
    val changedUpper: String?,
    val changedLower: String?
) {

    val movingCount: Int get() = lines.count { it.moving }

    fun report(): List<String> {
        val builder = ArrayList<String>()
        builder.add("本卦 " + name + "（上" + upper + " 下" + lower + "）")
        builder.add("动爻 " + lines.count { it.moving } + " 个" + (if (lines.isEmpty()) "" else ""))
        builder.add("")
        for (index in lines.indices.reversed()) {
            val line = lines[index]
            builder.add("第 " + (index + 1) + " 爻  " + line.mark + "  " + line.label + (if (line.moving) "  ← 动" else ""))
        }
        builder.add("")
        if (changedName != null) {
            builder.add("变卦 " + changedName + "（上" + (changedUpper ?: "") + " 下" + (changedLower ?: "") + "）")
            builder.add("动爻由阳转阴或由阴转阳，得到变卦，用于观察事情的发展方向")
        } else {
            builder.add("六爻皆静，没有动爻，以本卦卦象为主")
        }
        return builder
    }
}

object NbGua {

    private val trigramNames = listOf("坤", "震", "坎", "兑", "艮", "离", "巽", "乾")

    private val names: List<List<String>> = listOf(
        listOf("坤为地", "地雷复", "地水师", "地泽临", "地山谦", "地火明夷", "地风升", "地天泰"),
        listOf("雷地豫", "震为雷", "雷水解", "雷泽归妹", "雷山小过", "雷火丰", "雷风恒", "雷天大壮"),
        listOf("水地比", "水雷屯", "坎为水", "水泽节", "水山蹇", "水火既济", "水风井", "水天需"),
        listOf("泽地萃", "泽雷随", "泽水困", "兑为泽", "泽山咸", "泽火革", "泽风大过", "泽天夬"),
        listOf("山地剥", "山雷颐", "山水蒙", "山泽损", "艮为山", "山火贲", "山风蛊", "山天大畜"),
        listOf("火地晋", "火雷噬嗑", "火水未济", "火泽睽", "火山旅", "离为火", "火风鼎", "火天大有"),
        listOf("风地观", "风雷益", "风水涣", "风泽中孚", "风山渐", "风火家人", "巽为风", "风天小畜"),
        listOf("天地否", "天雷无妄", "天水讼", "天泽履", "天山遁", "天火同人", "天风姤", "乾为天")
    )

    fun cast(): GuaResult = cast(Random.Default)

    fun cast(random: Random): GuaResult {
        val lines = (0 until 6).map { yao(random) }
        return build(lines)
    }

    fun build(lines: List<GuaLine>): GuaResult {
        val lowerIndex = trigramIndex(lines[0], lines[1], lines[2])
        val upperIndex = trigramIndex(lines[3], lines[4], lines[5])
        val changed = lines.map { if (it.moving) it.changed() else it }
        var changedUpper: Int? = null
        var changedLower: Int? = null
        var changedName: String? = null
        if (lines.any { it.moving }) {
            changedLower = trigramIndex(changed[0], changed[1], changed[2])
            changedUpper = trigramIndex(changed[3], changed[4], changed[5])
            changedName = names[changedUpper][changedLower]
        }
        return GuaResult(
            lines,
            names[upperIndex][lowerIndex],
            trigramNames[upperIndex],
            trigramNames[lowerIndex],
            changedName,
            changedUpper?.let { trigramNames[it] },
            changedLower?.let { trigramNames[it] }
        )
    }

    private fun trigramIndex(a: GuaLine, b: GuaLine, c: GuaLine): Int {
        var value = 0
        if (a.yang) value = value or 1
        if (b.yang) value = value or 2
        if (c.yang) value = value or 4
        return value
    }

    private fun yao(random: Random): GuaLine {
        var sum = 0
        for (i in 0 until 3) {
            sum += if (random.nextBoolean()) 3 else 2
        }
        return GuaLine(sum)
    }

    fun trigrams(): List<Pair<String, String>> = listOf(
        "乾" to "☰ 三连，纯阳，象天",
        "兑" to "☱ 上缺，象泽",
        "离" to "☲ 中虚，象火",
        "震" to "☳ 仰盂，象雷",
        "巽" to "☴ 下断，象风",
        "坎" to "☵ 中满，象水",
        "艮" to "☶ 覆碗，象山",
        "坤" to "☷ 六断，纯阴，象地"
    )
}
