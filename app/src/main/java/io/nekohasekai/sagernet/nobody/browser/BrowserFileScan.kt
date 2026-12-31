package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.os.Environment
import java.io.File

object BrowserFileScan {

    private val SKIP_NAMES = setOf(
        "android/data",
        "android/obb",
        "android/media",
    )

    data class Query(
        val roots: List<File>,
        val kinds: Set<BrowserFs.Kind> = emptySet(),
        val exts: Set<String> = emptySet(),
        val keyword: String = "",
        val exclude: String = "",
        val minSize: Long = 0L,
        val limit: Int = 2000,
        val maxNodes: Long = 300_000L,
    )

    data class Result(val entries: List<BrowserFs.Entry>, val scanned: Long, val truncated: Boolean)

    data class Group(val kind: BrowserFs.Kind, val bytes: Long, val count: Int, val top: List<File>)

    fun deviceRoots(): List<File> {
        val out = ArrayList<File>(2)
        val primary = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        if (primary != null) out.add(primary)
        return out
    }

    fun removableRoots(context: Context): List<File> {
        val out = ArrayList<File>(2)
        val primary = runCatching { Environment.getExternalStorageDirectory().absolutePath }.getOrDefault("")
        val dirs = runCatching { context.getExternalFilesDirs(null) }.getOrNull() ?: return out
        for (dir in dirs) {
            if (dir == null) continue
            val path = dir.absolutePath
            val cut = path.indexOf("/Android/data/")
            if (cut <= 0) continue
            val root = path.substring(0, cut)
            if (root == primary) continue
            if (out.any { it.absolutePath == root }) continue
            out.add(File(root))
        }
        if (out.isEmpty()) {
            val storage = File("/storage")
            val children = runCatching { storage.listFiles() }.getOrNull() ?: emptyArray()
            for (child in children) {
                val name = child.name
                if (name == "emulated" || name == "self" || name == primary.substringAfterLast('/')) continue
                if (name.length < 4) continue
                if (!runCatching { child.isDirectory }.getOrDefault(false)) continue
                if (!runCatching { child.canRead() }.getOrDefault(false)) continue
                out.add(child)
            }
        }
        return out
    }

    fun scopeLabel(roots: List<File>): String {
        if (roots.isEmpty()) return "未选择范围"
        return roots.joinToString("、") { it.absolutePath }
    }

    fun scan(
        query: Query,
        isCancelled: () -> Boolean = { false },
        onStep: (Long, Int) -> Unit = { _, _ -> },
    ): Result {
        val hits = ArrayList<BrowserFs.Entry>(256)
        var scanned = 0L
        var truncated = false
        val keyword = query.keyword.trim().lowercase()
        val exclude = query.exclude.trim().lowercase()
        val kinds = query.kinds
        val exts = query.exts
        for (root in query.roots) {
            if (isCancelled()) break
            if (!runCatching { root.exists() }.getOrDefault(false)) continue
            val stack = ArrayDeque<File>()
            val depths = ArrayDeque<Int>()
            stack.addLast(root)
            depths.addLast(0)
            while (stack.isNotEmpty()) {
                if (isCancelled()) break
                if (scanned >= query.maxNodes) {
                    truncated = true
                    break
                }
                val dir = stack.removeLast()
                val depth = depths.removeLast()
                if (depth > 16) continue
                val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
                for (child in children) {
                    if (isCancelled()) break
                    scanned++
                    val name = child.name
                    if (name.startsWith(".")) continue
                    val lower = name.lowercase()
                    if (depth <= 2 && (lower == "data" || lower == "obb" || lower == "media")) {
                        val parent = runCatching { dir.name.lowercase() }.getOrDefault("")
                        if (parent == "android") continue
                    }
                    val isFolder = runCatching { child.isDirectory }.getOrDefault(false)
                    if (isFolder) {
                        stack.addLast(child)
                        depths.addLast(depth + 1)
                        continue
                    }
                    val kind = BrowserFs.kindOf(name, false)
                    val ext = if (lower.contains('.')) lower.substringAfterLast('.') else ""
                    if (exts.isNotEmpty()) {
                        if (!exts.contains(ext)) continue
                    } else if (kinds.isNotEmpty() && !kinds.contains(kind)) {
                        continue
                    }
                    if (keyword.isNotEmpty() && !matchName(lower, keyword)) continue
                    if (exclude.isNotEmpty() && matchName(lower, exclude)) continue
                    val size = runCatching { child.length() }.getOrDefault(0L)
                    if (query.minSize > 0L && size < query.minSize) continue
                    hits.add(
                        BrowserFs.Entry(
                            file = child,
                            name = name,
                            folder = false,
                            size = size,
                            time = runCatching { child.lastModified() }.getOrDefault(0L),
                            kind = kind,
                        ),
                    )
                    if (hits.size >= query.limit) {
                        truncated = true
                        break
                    }
                }
                if (truncated) break
                if (scanned % 400L == 0L) onStep(scanned, hits.size)
            }
            if (truncated) break
        }
        onStep(scanned, hits.size)
        val sorted = hits.sortedWith(
            compareByDescending<BrowserFs.Entry> { it.size }.thenBy { it.name.lowercase() },
        )
        return Result(sorted, scanned, truncated)
    }

    fun matchName(name: String, pattern: String): Boolean {
        val rule = pattern.trim().lowercase()
        if (rule.isEmpty()) return true
        if (!rule.contains('*') && !rule.contains('?')) return name.contains(rule)
        val padded = if (rule.startsWith("*") && rule.endsWith("*")) rule else "*" + rule + "*"
        return wildcard(name, padded)
    }

    private fun wildcard(text: String, rule: String): Boolean {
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

    fun classify(
        root: File,
        isCancelled: () -> Boolean = { false },
        onStep: (Long) -> Unit = {},
    ): List<Group> {
        val bytes = LinkedHashMap<BrowserFs.Kind, Long>()
        val counts = LinkedHashMap<BrowserFs.Kind, Int>()
        val tops = LinkedHashMap<BrowserFs.Kind, ArrayList<File>>()
        val stack = ArrayDeque<File>()
        val depths = ArrayDeque<Int>()
        stack.addLast(root)
        depths.addLast(0)
        var scanned = 0L
        while (stack.isNotEmpty()) {
            if (isCancelled()) break
            val dir = stack.removeLast()
            val depth = depths.removeLast()
            if (depth > 16) continue
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                scanned++
                val name = child.name
                if (name.startsWith(".")) continue
                val lower = name.lowercase()
                if (depth <= 2 && (lower == "data" || lower == "obb" || lower == "media")) {
                    val parent = runCatching { dir.name.lowercase() }.getOrDefault("")
                    if (parent == "android") continue
                }
                if (runCatching { child.isDirectory }.getOrDefault(false)) {
                    stack.addLast(child)
                    depths.addLast(depth + 1)
                    continue
                }
                val size = runCatching { child.length() }.getOrDefault(0L)
                if (size <= 0L) continue
                val kind = BrowserFs.kindOf(name, false)
                bytes[kind] = (bytes[kind] ?: 0L) + size
                counts[kind] = (counts[kind] ?: 0) + 1
                val top = tops.getOrPut(kind) { ArrayList(8) }
                top.add(child)
                if (top.size > 24) {
                    top.sortByDescending { runCatching { it.length() }.getOrDefault(0L) }
                    while (top.size > 12) top.removeAt(top.size - 1)
                }
            }
            if (scanned % 800L == 0L) onStep(scanned)
        }
        val out = ArrayList<Group>()
        for (entry in bytes.entries) {
            val top = tops[entry.key] ?: ArrayList()
            top.sortByDescending { runCatching { it.length() }.getOrDefault(0L) }
            out.add(Group(entry.key, entry.value, counts[entry.key] ?: 0, top.take(12)))
        }
        out.sortByDescending { it.bytes }
        return out
    }

    fun freeSpace(root: File): Long = runCatching { root.usableSpace }.getOrDefault(0L)

    fun totalSpace(root: File): Long = runCatching { root.totalSpace }.getOrDefault(0L)

    fun bigFiles(root: File, minSize: Long, limit: Int = 30): List<File> {
        val result = scan(
            Query(roots = listOf(root), minSize = minSize, limit = limit, maxNodes = 400_000L),
        )
        return result.entries.map { it.file }
    }

    fun skipName(name: String): Boolean {
        val lower = name.lowercase()
        return SKIP_NAMES.any { lower == it }
    }
}
