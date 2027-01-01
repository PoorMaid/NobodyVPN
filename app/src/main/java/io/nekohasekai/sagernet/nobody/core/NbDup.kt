package io.nekohasekai.sagernet.nobody.core

import java.io.File

object NbDup {

    data class Group(val size: Long, val hash: String, val files: List<File>) {
        val waste: Long get() = size * (files.size - 1).coerceAtLeast(0)
        val title: String get() = NbFmt.size(size) + " · " + files.size + " 份 · 可释放 " + NbFmt.size(waste)
    }

    data class Report(
        val groups: List<Group>,
        val scanned: Int,
        val wasted: Long,
        val note: String,
    )

    fun find(
        root: File,
        minSize: Long = 32L * 1024,
        limit: Int = 120_000,
        cancel: () -> Boolean,
        onStep: (String) -> Unit,
    ): Report {
        if (!root.exists()) return Report(emptyList(), 0, 0L, "目录不存在：" + root.absolutePath)
        val bySize = HashMap<Long, MutableList<File>>()
        var scanned = 0
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        var guard = 0
        while (stack.isNotEmpty()) {
            if (cancel()) return Report(emptyList(), scanned, 0L, "已取消")
            guard++
            if (guard > limit) break
            val dir = stack.removeLast()
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                if (cancel()) return Report(emptyList(), scanned, 0L, "已取消")
                val isDir = runCatching { child.isDirectory }.getOrDefault(false)
                if (isDir) {
                    val name = child.name
                    if (name == "Android" && child.absolutePath == "/storage/emulated/0/" + name) continue
                    stack.addLast(child)
                    continue
                }
                scanned++
                val size = runCatching { child.length() }.getOrDefault(0L)
                if (size < minSize) continue
                bySize.getOrPut(size) { ArrayList() }.add(child)
            }
            if (scanned % 400 == 0) onStep("已扫描 " + scanned + " 个文件")
        }
        onStep("已扫描 " + scanned + " 个文件，正在校验内容")
        val groups = ArrayList<Group>()
        var wasted = 0L
        for ((size, files) in bySize) {
            if (files.size < 2) continue
            if (cancel()) return Report(groups, scanned, wasted, "已取消")
            val byHash = HashMap<String, MutableList<File>>()
            for (file in files) {
                if (cancel()) return Report(groups, scanned, wasted, "已取消")
                val hash = NbHash.sha256(file)
                if (hash.isEmpty()) continue
                byHash.getOrPut(hash) { ArrayList() }.add(file)
            }
            for ((hash, same) in byHash) {
                if (same.size < 2) continue
                groups.add(Group(size, hash, same))
                wasted += size * (same.size - 1)
            }
        }
        groups.sortByDescending { it.waste }
        val note = if (groups.isEmpty()) {
            "没有发现内容完全相同的文件（判重依据：大小 + SHA-256）"
        } else {
            "按大小 + SHA-256 判重，共 " + groups.size + " 组重复，可释放 " + NbFmt.size(wasted)
        }
        return Report(groups, scanned, wasted, note)
    }
}
