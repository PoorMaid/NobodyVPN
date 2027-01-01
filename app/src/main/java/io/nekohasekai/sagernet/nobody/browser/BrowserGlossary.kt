package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

object BrowserGlossary {

    data class Entry(val source: String, val target: String)

    fun entries(): List<Entry> {
        val raw = BrowserStore.translateGlossary
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .mapNotNull { line ->
                val index = line.indexOf('=')
                if (index <= 0) return@mapNotNull null
                val source = line.substring(0, index).trim()
                val target = line.substring(index + 1).trim()
                if (source.isEmpty()) null else Entry(source, target)
            }
            .distinctBy { it.source.lowercase() }
            .toList()
    }

    fun count(): Int = entries().size

    fun protect(text: String): Pair<String, List<String>> {
        val list = entries()
        if (list.isEmpty() || text.isBlank()) return text to emptyList()
        var working = text
        val tokens = ArrayList<String>()
        for (entry in list) {
            val pattern = if (entry.source.any { it.code < 128 }) {
                Regex("(?<![A-Za-z0-9])" + Regex.escape(entry.source) + "(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
            } else {
                Regex(Regex.escape(entry.source))
            }
            if (!pattern.containsMatchIn(working)) continue
            val token = "[[NB" + tokens.size + "]]"
            tokens.add(entry.target.ifBlank { entry.source })
            working = pattern.replace(working, token)
        }
        return working to tokens
    }

    fun restore(text: String, tokens: List<String>): String {
        if (tokens.isEmpty()) return text
        var working = text
        for (index in tokens.indices) {
            working = working
                .replace("[[NB" + index + "]]", tokens[index])
                .replace("[[ NB" + index + " ]]", tokens[index])
                .replace("[NB" + index + "]", tokens[index])
        }
        return working
    }
}