package io.nekohasekai.sagernet.nobody.core

object NbQuery {

    class Rule(private val include: List<String>, private val exclude: List<String>) {

        val isEmpty: Boolean
            get() = include.isEmpty() && exclude.isEmpty()

        fun hit(name: String): Boolean {
            if (isEmpty) return true
            val text = name.lowercase()
            for (word in exclude) if (wildcard(text, word)) return false
            for (word in include) if (!wildcard(text, word)) return false
            return true
        }
    }

    fun parse(text: String): Rule {
        val include = ArrayList<String>(4)
        val exclude = ArrayList<String>(4)
        for (raw in text.split(' ', '\t', '\n', ',', ';')) {
            val token = raw.trim().lowercase()
            if (token.isEmpty()) continue
            if (token.length > 1 && token.startsWith("-")) {
                val body = token.substring(1).trim()
                if (body.isEmpty()) continue
                exclude.add(wrap(body))
            } else {
                include.add(wrap(token))
            }
        }
        return Rule(include, exclude)
    }

    fun match(name: String, pattern: String): Boolean = parse(pattern).hit(name)

    private fun wrap(word: String): String =
        if (word.contains('*') || word.contains('?')) {
            if (word.startsWith("*") && word.endsWith("*") && word.length > 1) word else "*" + word + "*"
        } else {
            "*" + word + "*"
        }

    fun wildcard(text: String, rule: String): Boolean {
        var ti = 0
        var ri = 0
        var star = -1
        var mark = 0
        while (ti < text.length) {
            if (ri < rule.length && (rule[ri] == text[ti] || rule[ri] == '?')) {
                ti++
                ri++
            } else if (ri < rule.length && rule[ri] == '*') {
                star = ri
                mark = ti
                ri++
            } else if (star >= 0) {
                ri = star + 1
                mark++
                ti = mark
            } else {
                return false
            }
        }
        while (ri < rule.length && rule[ri] == '*') ri++
        return ri == rule.length
    }
}
