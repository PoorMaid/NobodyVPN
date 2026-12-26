package io.nekohasekai.sagernet.nobody.browser

import org.json.JSONArray

object BrowserReadLater {

    private const val LIMIT = 200

    data class Item(val url: String, val title: String, val at: Long)

    fun list(): List<Item> {
        val raw = BrowserStore.readLater
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val items = ArrayList<Item>(array.length())
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                val url = obj.optString("url")
                if (url.isBlank()) continue
                items.add(Item(url, obj.optString("title"), obj.optLong("at")))
            }
            items
        }.getOrDefault(emptyList())
    }

    fun add(url: String, title: String): Boolean {
        if (url.isBlank() || url.startsWith("about:")) return false
        val items = list().toMutableList()
        if (items.any { it.url == url }) return false
        items.add(0, Item(url, title.ifBlank { url }, System.currentTimeMillis()))
        while (items.size > LIMIT) items.removeAt(items.size - 1)
        save(items)
        return true
    }

    fun remove(url: String) {
        val items = list().filterNot { it.url == url }
        save(items)
    }

    fun clear() {
        BrowserStore.readLater = ""
    }

    private fun save(items: List<Item>) {
        val array = JSONArray()
        for (item in items) {
            val obj = org.json.JSONObject()
            obj.put("url", item.url)
            obj.put("title", item.title)
            obj.put("at", item.at)
            array.put(obj)
        }
        BrowserStore.readLater = array.toString()
    }
}