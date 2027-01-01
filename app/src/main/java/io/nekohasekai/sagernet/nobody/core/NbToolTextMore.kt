package io.nekohasekai.sagernet.nobody.core

import android.icu.text.Transliterator

object NbToolTextMore {

    fun pinyin(text: String, tone: String): String {
        if (text.isBlank()) throw IllegalArgumentException("请输入要转换的汉字")
        if (android.os.Build.VERSION.SDK_INT < 24) throw IllegalStateException("拼音转换依赖系统 ICU 组件，需要 Android 7 及以上")
        val id = if (tone == "带声调") "Han-Latin" else "Han-Latin/Names; Latin-ASCII"
        val transliterator = runCatching { Transliterator.getInstance(id) }.getOrElse {
            throw IllegalStateException("本机系统缺少拼音转换组件")
        }
        val converted = transliterator.transliterate(text)
        val normalized = converted.replace("\u0304", "").replace("\u0301", "").replace("\u030C", "").replace("\u0300", "")
        val builder = StringBuilder()
        for (char in normalized) {
            if (char.code in 0x4E00..0x9FFF) {
                builder.append(char)
            } else {
                builder.append(char)
            }
        }
        val result = builder.toString().trim()
        return result + "\n\n说明：按系统 ICU 转换规则输出，多音字按常见读音处理"
    }

    fun zhConvert(text: String, mode: String): String {
        if (text.isBlank()) throw IllegalArgumentException("请输入要转换的内容")
        if (android.os.Build.VERSION.SDK_INT < 24) throw IllegalStateException("简繁转换依赖系统 ICU 组件，需要 Android 7 及以上")
        val id = if (mode == "简体转繁体") "Simplified-Traditional" else "Traditional-Simplified"
        val transliterator = runCatching { Transliterator.getInstance(id) }.getOrElse {
            throw IllegalStateException("本机系统缺少简繁转换组件")
        }
        return transliterator.transliterate(text)
    }

    fun diff(left: String, right: String): String {
        if (left.isEmpty() && right.isEmpty()) throw IllegalArgumentException("两段文本都是空的")
        val leftLines = left.split("\n")
        val rightLines = right.split("\n")
        val table = Array(leftLines.size + 1) { IntArray(rightLines.size + 1) }
        for (i in leftLines.indices.reversed()) {
            for (j in rightLines.indices.reversed()) {
                table[i][j] = if (leftLines[i] == rightLines[j]) table[i + 1][j + 1] + 1 else maxOf(table[i + 1][j], table[i][j + 1])
            }
        }
        val output = StringBuilder()
        var added = 0
        var removed = 0
        var same = 0
        var i = 0
        var j = 0
        while (i < leftLines.size && j < rightLines.size) {
            when {
                leftLines[i] == rightLines[j] -> {
                    output.append("  ").append(leftLines[i]).append('\n')
                    same += 1
                    i += 1
                    j += 1
                }
                table[i + 1][j] >= table[i][j + 1] -> {
                    output.append("- ").append(leftLines[i]).append('\n')
                    removed += 1
                    i += 1
                }
                else -> {
                    output.append("+ ").append(rightLines[j]).append('\n')
                    added += 1
                    j += 1
                }
            }
        }
        while (i < leftLines.size) {
            output.append("- ").append(leftLines[i]).append('\n')
            removed += 1
            i += 1
        }
        while (j < rightLines.size) {
            output.append("+ ").append(rightLines[j]).append('\n')
            added += 1
            j += 1
        }
        val total = maxOf(leftLines.size, rightLines.size)
        val ratio = if (total == 0) 100.0 else same * 100.0 / total
        return output.toString().trimEnd() + "\n\n相同 " + same + " 行 · 新增 " + added + " 行 · 删除 " + removed + " 行 · 相似度 " + String.format("%.1f", ratio) + "%"
    }

    fun wordFreq(text: String, limit: String): String {
        if (text.isBlank()) throw IllegalArgumentException("请输入要统计的文本")
        val top = limit.trim().toIntOrNull() ?: 30
        if (top < 1 || top > 200) throw IllegalArgumentException("条数请填 1 到 200")
        val words = ArrayList<String>()
        val latin = Regex("[A-Za-z0-9_'’-]{2,}")
        latin.findAll(text).forEach { words.add(it.value.lowercase()) }
        val han = Regex("[\\u4e00-\\u9fff]{2,8}")
        han.findAll(text).forEach { match ->
            val chunk = match.value
            var index = 0
            while (index < chunk.length) {
                val size = minOf(2, chunk.length - index)
                if (size == 2) words.add(chunk.substring(index, index + 2))
                index += 1
            }
        }
        if (words.isEmpty()) throw IllegalArgumentException("没有提取到有效词语")
        val counts = LinkedHashMap<String, Int>()
        for (word in words) counts[word] = (counts[word] ?: 0) + 1
        val sorted = counts.entries.sortedByDescending { it.value }.take(top)
        val builder = StringBuilder()
        builder.append("词条　次数　占比\n")
        val total = words.size
        for ((word, count) in sorted) {
            builder.append(word).append("　").append(count).append("　").append(String.format("%.1f", count * 100.0 / total)).append("%\n")
        }
        builder.append("\n共 ").append(total).append(" 个词条，").append(counts.size).append(" 种不同，英文按单词、中文按相邻二字统计")
        return builder.toString()
    }

    fun slug(text: String, mode: String): String {
        val clean = text.trim()
        if (clean.isEmpty()) throw IllegalArgumentException("请输入要转换的文本")
        val ascii = runCatching {
            Transliterator.getInstance("Han-Latin; Latin-ASCII").transliterate(clean)
        }.getOrDefault(clean)
        val lowered = ascii.lowercase()
        val result = when (mode) {
            "下划线" -> lowered.replace(Regex("[^a-z0-9\\u4e00-\\u9fff]+"), "_").trim('_')
            "驼峰" -> {
                val parts = lowered.split(Regex("[^a-z0-9\\u4e00-\\u9fff]+")).filter { it.isNotBlank() }
                if (parts.isEmpty()) "" else parts.first() + parts.drop(1).joinToString("") { it.replaceFirstChar { c -> c.uppercaseChar() } }
            }
            "帕斯卡" -> lowered.split(Regex("[^a-z0-9\\u4e00-\\u9fff]+")).filter { it.isNotBlank() }
                .joinToString("") { it.replaceFirstChar { c -> c.uppercaseChar() } }
            else -> lowered.replace(Regex("[^a-z0-9\\u4e00-\\u9fff]+"), "-").trim('-')
        }
        if (result.isBlank()) throw IllegalArgumentException("转换后为空，请换一段文字")
        return result + "\n\n长度 " + result.length + " 个字符，可用于网址、文件名或变量名"
    }

    fun similar(left: String, right: String): String {
        if (left.isEmpty() && right.isEmpty()) throw IllegalArgumentException("两段文本都是空的")
        val distance = editDistance(left, right)
        val total = maxOf(left.length, right.length)
        val ratio = if (total == 0) 100.0 else (1 - distance.toDouble() / total) * 100
        return "编辑距离：" + distance + "\n相似度：" + String.format("%.2f", ratio) + "%\n长度：" + left.length + " 与 " + right.length
    }

    private fun editDistance(left: String, right: String): Int {
        val previous = IntArray(right.length + 1) { it }
        val current = IntArray(right.length + 1)
        for (i in 1..left.length) {
            current[0] = i
            for (j in 1..right.length) {
                val cost = if (left[i - 1] == right[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            System.arraycopy(current, 0, previous, 0, current.size)
        }
        return previous[right.length]
    }
}
