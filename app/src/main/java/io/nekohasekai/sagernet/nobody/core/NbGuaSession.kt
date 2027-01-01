package io.nekohasekai.sagernet.nobody.core

object NbGuaSession {

    val positions = listOf("初爻", "二爻", "三爻", "四爻", "五爻", "上爻")

    private val values = ArrayList<Int>()

    fun snapshot(): List<Int> = values.toList()

    fun count(): Int = values.size

    fun full(): Boolean = values.size >= 6

    fun add(value: Int): String {
        if (values.size >= 6) return "六爻已经录满，先清空再重新录入"
        values.add(if (value in 6..9) value else 7)
        return ""
    }

    fun undo(): String {
        if (values.isEmpty()) return "还没有录入任何一爻"
        values.removeAt(values.size - 1)
        return ""
    }

    fun set(index: Int, value: Int): String {
        if (index !in values.indices) return "该爻不存在"
        values[index] = if (value in 6..9) value else 7
        return ""
    }

    fun clear() {
        values.clear()
    }

    fun load(lines: List<Int>) {
        values.clear()
        for (value in lines.take(6)) values.add(if (value in 6..9) value else 7)
    }

    fun lines(): List<GuaLine> = values.map { GuaLine(it) }

    fun result(): GuaResult? {
        if (values.size != 6) return null
        return runCatching { NbGua.build(lines()) }.getOrNull()
    }

    fun failure(): String {
        if (values.size != 6) return ""
        return runCatching { NbGua.build(lines()) }.exceptionOrNull()?.let {
            it.javaClass.simpleName + "：" + (it.message ?: "没有给出原因")
        }.orEmpty()
    }

    fun random(): String {
        val cast = runCatching { NbGua.cast() }.getOrNull() ?: return "起卦计算失败"
        values.clear()
        for (line in cast.lines) values.add(line.value)
        return ""
    }

    fun positionName(index: Int): String = positions.getOrElse(index) { "第 " + (index + 1) + " 爻" }

    fun lineName(value: Int, index: Int): String {
        val yang = value == 7 || value == 9
        val head = when (index) {
            0 -> "初"
            5 -> "上"
            else -> (index + 1).toString()
        }
        return head + (if (yang) "九" else "六")
    }

    fun valueLabel(value: Int): String = when (value) {
        6 -> "老阴 · 动"
        7 -> "少阳 · 静"
        8 -> "少阴 · 静"
        else -> "老阳 · 动"
    }

    fun valueDetail(value: Int): String = when (value) {
        6 -> "三背，阴极生阳，是动爻"
        7 -> "一正两背，阳爻不动"
        8 -> "两正一背，阴爻不动"
        else -> "三正，阳极生阴，是动爻"
    }

    fun advice(result: GuaResult): List<String> {
        val lines = ArrayList<String>()
        lines.add("本卦 " + result.name + "，上卦 " + result.upper + "，下卦 " + result.lower)
        if (result.movingCount == 0) {
            lines.add("六爻皆静，事情按当前走势推进，以本卦卦义为主")
        } else {
            lines.add("动爻 " + result.movingCount + " 个，动则生变，本卦看现状，变卦看走向")
        }
        if (result.changedName != null) {
            lines.add("变卦 " + result.changedName + "，上卦 " + (result.changedUpper ?: "") + "，下卦 " + (result.changedLower ?: ""))
        }
        lines.add("")
        for (index in result.lines.indices) {
            val line = result.lines[index]
            lines.add(
                positionName(index) + " " + lineName(line.value, index) + "　" + line.mark + "　" +
                    valueLabel(line.value) + (if (line.moving) "　← 动爻起变化的关键位置" else "")
            )
        }
        return lines
    }
}
