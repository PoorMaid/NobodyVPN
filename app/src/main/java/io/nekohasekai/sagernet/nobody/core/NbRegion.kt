package io.nekohasekai.sagernet.nobody.core

object NbRegion {

    private val names = linkedMapOf(
        "HK" to "香港", "TW" to "台湾", "JP" to "日本", "KR" to "韩国",
        "SG" to "新加坡", "US" to "美国", "GB" to "英国", "DE" to "德国",
        "FR" to "法国", "NL" to "荷兰", "CA" to "加拿大", "AU" to "澳大利亚",
        "RU" to "俄罗斯", "TR" to "土耳其", "IN" to "印度", "TH" to "泰国",
        "VN" to "越南", "MY" to "马来西亚", "PH" to "菲律宾", "ID" to "印尼",
        "AE" to "阿联酋", "CH" to "瑞士", "SE" to "瑞典", "FI" to "芬兰",
        "IT" to "意大利", "ES" to "西班牙", "BR" to "巴西", "AR" to "阿根廷",
        "CN" to "中国",
    )

    private val keywords = linkedMapOf(
        "HK" to arrayOf("香港", "hong kong", "hongkong", "hk"),
        "TW" to arrayOf("台湾", "台灣", "taiwan", "tw"),
        "JP" to arrayOf("日本", "东京", "大阪", "japan", "tokyo", "osaka", "jp"),
        "KR" to arrayOf("韩国", "韓國", "首尔", "korea", "seoul", "kr"),
        "SG" to arrayOf("新加坡", "狮城", "singapore", "sg"),
        "US" to arrayOf("美国", "美國", "洛杉矶", "硅谷", "西雅图", "纽约", "united states", "usa", "america", "los angeles", "seattle", "us"),
        "GB" to arrayOf("英国", "伦敦", "united kingdom", "london", "uk"),
        "DE" to arrayOf("德国", "德國", "法兰克福", "germany", "frankfurt", "de"),
        "FR" to arrayOf("法国", "巴黎", "france", "paris"),
        "NL" to arrayOf("荷兰", "阿姆斯特丹", "netherlands", "amsterdam"),
        "CA" to arrayOf("加拿大", "多伦多", "canada", "toronto"),
        "AU" to arrayOf("澳大利亚", "澳洲", "悉尼", "australia", "sydney"),
        "RU" to arrayOf("俄罗斯", "莫斯科", "russia", "moscow"),
        "TR" to arrayOf("土耳其", "turkey"),
        "IN" to arrayOf("印度", "india"),
        "TH" to arrayOf("泰国", "曼谷", "thailand", "bangkok"),
        "VN" to arrayOf("越南", "vietnam"),
        "MY" to arrayOf("马来西亚", "吉隆坡", "malaysia"),
        "PH" to arrayOf("菲律宾", "philippines"),
        "ID" to arrayOf("印尼", "印度尼西亚", "indonesia"),
        "AE" to arrayOf("阿联酋", "迪拜", "emirates", "dubai"),
        "CH" to arrayOf("瑞士", "switzerland", "zurich"),
        "SE" to arrayOf("瑞典", "sweden"),
        "FI" to arrayOf("芬兰", "finland"),
        "IT" to arrayOf("意大利", "italy", "milan"),
        "ES" to arrayOf("西班牙", "spain", "madrid"),
        "BR" to arrayOf("巴西", "brazil"),
        "AR" to arrayOf("阿根廷", "argentina"),
        "CN" to arrayOf("中国", "北京", "上海", "深圳", "广州", "china", "beijing", "shanghai"),
    )

    const val OTHER = "ZZ"

    private const val CACHE_LIMIT = 3000
    private val cache = object : LinkedHashMap<String, String>(512, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > CACHE_LIMIT
    }

    @Synchronized
    fun codeOf(name: String): String {
        cache[name]?.let { return it }
        val code = detect(name)
        cache[name] = code
        return code
    }

    private fun detect(name: String): String {
        if (name.isBlank()) return OTHER
        val lower = name.lowercase()
        for ((code, words) in keywords) {
            for (word in words) {
                if (word.all { it.code < 128 }) {
                    if (containsToken(lower, word)) return code
                } else if (lower.contains(word)) {
                    return code
                }
            }
        }
        return OTHER
    }

    private fun containsToken(text: String, token: String): Boolean {
        var index = text.indexOf(token)
        while (index >= 0) {
            val before = if (index == 0) ' ' else text[index - 1]
            val afterIndex = index + token.length
            val after = if (afterIndex >= text.length) ' ' else text[afterIndex]
            val beforeOk = !before.isLetterOrDigit()
            val afterOk = !after.isLetterOrDigit()
            if (beforeOk && afterOk) return true
            index = text.indexOf(token, index + 1)
        }
        return false
    }

    fun label(code: String): String {
        if (code == OTHER) return "其他/未识别"
        val zh = names[code] ?: return code
        return zh + " " + code
    }

    fun order(code: String): Int {
        val keys = names.keys.toList()
        val index = keys.indexOf(code)
        return if (index < 0) Int.MAX_VALUE else index
    }
}