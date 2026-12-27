package io.nekohasekai.sagernet.nobody.core

object NbLog {

    data class Item(val at: Long, val tag: String, val msg: String)

    private const val LIMIT = 500

    private val lock = Any()

    private val items = ArrayList<Item>()

    fun add(tag: String, msg: String) {
        val clean = msg.replace('\n', ' ').take(600)
        synchronized(lock) {
            items.add(Item(System.currentTimeMillis(), tag, clean))
            while (items.size > LIMIT) items.removeAt(0)
        }
    }

    fun list(): List<Item> = synchronized(lock) { ArrayList(items) }

    fun text(limit: Int = LIMIT): String {
        val source = list().takeLast(limit)
        if (source.isEmpty()) return "(暂无日志)"
        val format = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.getDefault())
        val builder = StringBuilder()
        for (item in source) {
            builder.append(format.format(java.util.Date(item.at)))
                .append(" [").append(item.tag).append("] ")
                .append(item.msg).append('\n')
        }
        return builder.toString()
    }

    fun clear() {
        synchronized(lock) { items.clear() }
    }
}