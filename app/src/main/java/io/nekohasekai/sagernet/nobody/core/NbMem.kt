package io.nekohasekai.sagernet.nobody.core

import android.content.ComponentCallbacks2
import android.util.LruCache

object NbMem {

    const val KIND_IMAGE = 0
    const val KIND_TEXT = 1
    const val KIND_OTHER = 2

    private class Holder(val kind: Int, val clear: () -> Int)

    private val holders = LinkedHashMap<String, Holder>()

    @Synchronized
    fun register(name: String, kind: Int, clear: () -> Int) {
        holders[name] = Holder(kind, clear)
    }

    fun registerCache(name: String, kind: Int, cache: LruCache<*, *>) {
        register(name, kind) {
            val size = cache.size()
            cache.evictAll()
            size
        }
    }

    fun trim(level: Int): Int {
        val everything = level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        val imagesOnly = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        if (!everything && !imagesOnly) return 0
        var freed = 0
        val entries = synchronized(this) { ArrayList(holders.entries) }
        for (entry in entries) {
            val holder = entry.value
            if (!everything && holder.kind != KIND_IMAGE) continue
            freed += runCatching { holder.clear() }.getOrDefault(0)
        }
        return freed
    }

    fun gc() {
        runCatching { System.gc() }
    }

    fun heapUsed(): Long {
        val runtime = Runtime.getRuntime()
        return runtime.totalMemory() - runtime.freeMemory()
    }

    fun heapMax(): Long = Runtime.getRuntime().maxMemory()

    fun heapUsedText(): String = NbFmt.size(heapUsed()) + " / " + NbFmt.size(heapMax())

    fun heapPercent(): Int {
        val max = heapMax()
        if (max <= 0L) return 0
        return ((heapUsed() * 100L) / max).toInt().coerceIn(0, 100)
    }

    fun nativeText(): String = runCatching {
        NbFmt.size(android.os.Debug.getNativeHeapAllocatedSize())
    }.getOrDefault("未知")

    fun threadCount(): Int = runCatching { Thread.activeCount() }.getOrDefault(0)

    fun cacheNames(): List<String> = synchronized(this) { holders.keys.toList() }

    fun report(): List<String> {
        val lines = ArrayList<String>()
        lines.add("堆内存：" + heapUsedText() + " · 已用 " + heapPercent() + "%")
        lines.add("原生内存：" + nativeText())
        lines.add("存活线程：" + threadCount() + " 个")
        lines.add("后台任务：" + NbTask.snapshot())
        val names = cacheNames()
        lines.add("可回收缓存：" + if (names.isEmpty()) "没有登记" else names.joinToString(" / "))
        if (heapPercent() >= 92) {
            lines.add("结论：内存已经接近上限，建议清理一次缓存或关掉多余标签页")
        } else if (heapPercent() >= 80) {
            lines.add("结论：内存占用偏高，属于可接受范围，清理缓存能立刻降下来")
        } else {
            lines.add("结论：内存余量充足")
        }
        return lines
    }

    fun release(level: Int): String {
        val freed = trim(level)
        gc()
        return "已释放 " + freed + " 条缓存 · 现在占用 " + heapUsedText()
    }
}
