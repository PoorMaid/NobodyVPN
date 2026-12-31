package io.nekohasekai.sagernet.nobody.core

import java.io.File
import java.util.concurrent.ConcurrentHashMap

object NbStorage {

    private const val MAX_NODES = 200_000
    private const val MAX_DEPTH = 24
    private const val CACHE_TTL = 5 * 60 * 1000L

    private class Record(val bytes: Long, val at: Long, val stamp: Long)

    private val cache = ConcurrentHashMap<String, Record>()

    init {
        NbMem.register("存储统计", NbMem.KIND_OTHER) {
            val count = cache.size
            cache.clear()
            count
        }
    }

    fun forget() {
        cache.clear()
    }

    fun folderSize(dir: File): Long = folderSize(dir, false)

    fun folderSize(dir: File, force: Boolean): Long {
        val key = dir.absolutePath
        val stamp = runCatching { dir.lastModified() }.getOrDefault(0L)
        if (!force) {
            cache[key]?.let { if (it.stamp == stamp && System.currentTimeMillis() - it.at < CACHE_TTL) return it.bytes }
        }
        val bytes = walk(dir)
        cache[key] = Record(bytes, System.currentTimeMillis(), stamp)
        return bytes
    }

    private fun walk(root: File): Long {
        var total = 0L
        var nodes = 0
        val stack = ArrayDeque<File>()
        val depths = ArrayDeque<Int>()
        stack.addLast(root)
        depths.addLast(0)
        while (stack.isNotEmpty()) {
            if (nodes >= MAX_NODES) break
            val current = stack.removeLast()
            val depth = depths.removeLast()
            if (depth > MAX_DEPTH) continue
            val children = runCatching { current.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                nodes++
                if (nodes >= MAX_NODES) break
                if (runCatching { child.isDirectory }.getOrDefault(false)) {
                    stack.addLast(child)
                    depths.addLast(depth + 1)
                } else {
                    total += runCatching { child.length() }.getOrDefault(0L)
                }
            }
        }
        return total
    }

    fun childrenSizes(parent: File, force: Boolean = false, skip: (File) -> Boolean = { false }): Map<String, Long> {
        val direct = runCatching { parent.listFiles() }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, Long>(direct.size)
        for (child in direct) {
            if (skip(child)) continue
            val size = if (runCatching { child.isDirectory }.getOrDefault(false)) {
                folderSize(child, force)
            } else {
                runCatching { child.length() }.getOrDefault(0L)
            }
            out[child.name] = size
        }
        return out
    }

    fun total(map: Map<String, Long>): Long {
        var sum = 0L
        for (value in map.values) sum += value
        return sum
    }

    fun free(target: File): Long = runCatching { target.usableSpace }.getOrDefault(0L)

    fun capacity(target: File): Long = runCatching { target.totalSpace }.getOrDefault(0L)

    fun percent(part: Long, whole: Long): Float {
        if (whole <= 0L) return 0f
        return (part.toDouble() / whole.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    fun label(part: Long, whole: Long): String {
        if (whole <= 0L) return "0%"
        val value = part * 1000L / whole
        if (value < 1L) return "不足 0.1%"
        return String.format(java.util.Locale.US, "%.1f%%", value / 10.0)
    }

    data class Bucket(val label: String, val kind: Int, val bytes: Long, val count: Int)

    fun scanTree(root: File, limit: Long = 400_000L, onStep: ((String) -> Unit)? = null): List<File> {
        val out = ArrayList<File>()
        val stack = ArrayDeque<File>()
        val depths = ArrayDeque<Int>()
        stack.addLast(root)
        depths.addLast(0)
        var nodes = 0L
        while (stack.isNotEmpty() && nodes < limit) {
            val current = stack.removeLast()
            val depth = depths.removeLast()
            if (depth > MAX_DEPTH) continue
            val children = runCatching { current.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                nodes++
                out.add(child)
                if (runCatching { child.isDirectory }.getOrDefault(false)) {
                    stack.addLast(child)
                    depths.addLast(depth + 1)
                }
                if (nodes % 500L == 0L) onStep?.invoke(child.absolutePath)
            }
        }
        return out
    }
}
