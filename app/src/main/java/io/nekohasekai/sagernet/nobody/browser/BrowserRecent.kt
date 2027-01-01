package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

object BrowserRecent {

    const val LIMIT = 20

    data class Entry(val url: String, val title: String, val group: String)

    fun list(): List<Entry> {
        val raw = BrowserStore.recentClosed
        if (raw.isBlank()) return emptyList()
        val result = ArrayList<Entry>()
        for (line in raw.split("\n")) {
            if (line.isBlank()) continue
            val parts = line.split("\t")
            val url = parts.getOrNull(0).orEmpty()
            if (url.isBlank()) continue
            result.add(Entry(url, parts.getOrNull(1).orEmpty(), parts.getOrNull(2).orEmpty()))
        }
        return result
    }

    fun save(entries: List<Entry>) {
        val builder = StringBuilder()
        for (entry in entries.take(LIMIT)) {
            if (builder.isNotEmpty()) builder.append('\n')
            builder.append(entry.url.replace('\n', ' ')).append('\t')
                .append(entry.title.replace('\n', ' ').replace('\t', ' ')).append('\t')
                .append(entry.group.replace('\n', ' ').replace('\t', ' '))
        }
        BrowserStore.recentClosed = builder.toString()
    }

    fun push(url: String, title: String, group: String) {
        if (url.isBlank() || url == TabStore.TAB_HOME) return
        val entry = Entry(url, title.ifBlank { url }, group)
        val next = ArrayList<Entry>()
        next.add(entry)
        for (old in list()) {
            if (old.url == url) continue
            next.add(old)
        }
        save(next)
    }

    fun take(index: Int): Entry? {
        val entries = list().toMutableList()
        if (index !in entries.indices) return null
        val entry = entries.removeAt(index)
        save(entries)
        return entry
    }

    fun clear() {
        BrowserStore.recentClosed = ""
    }

    fun size(): Int = list().size
}