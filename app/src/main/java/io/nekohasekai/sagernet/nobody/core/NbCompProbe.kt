package io.nekohasekai.sagernet.nobody.core

import android.content.Context

object NbCompProbe {

    class Snapshot(
        val disabled: Set<String>,
        val running: Set<String>,
        val channel: String,
    )

    private var cached: Snapshot? = null
    private var cachedAt = 0L
    private var cachedPkg = ""
    private var cachedKey = ""

    fun snapshot(context: Context, pkg: String, fresh: Boolean = false): Snapshot {
        val key = pkg
        val now = System.currentTimeMillis()
        if (!fresh) {
            val hit = cached
            if (hit != null && cachedPkg == pkg && cachedKey == key && now - cachedAt < 4000L) return hit
        }
        val result = runCatching { NbPriv.execAny(context, script(pkg), 45) }.getOrNull()
        val disabled = HashSet<String>()
        val running = HashSet<String>()
        var channel = "普通"
        if (result != null) {
            channel = NbPriv.label(result.channel)
            var section = 0
            var inDisabled = false
            for (raw in result.output.lines()) {
                val trimmed = raw.trim()
                if (trimmed == SEP) {
                    section = 1
                    inDisabled = false
                    continue
                }
                if (section == 0) {
                    if (!inDisabled) {
                        if (trimmed.startsWith("disabledComponents:")) inDisabled = true
                        continue
                    }
                    if (trimmed.isEmpty() || !raw.startsWith(" ")) {
                        inDisabled = false
                        continue
                    }
                    if (trimmed.contains('/')) disabled.add(normalize(trimmed, pkg))
                } else {
                    collectRunning(trimmed, running)
                }
            }
        }
        val snapshot = Snapshot(disabled, running, channel)
        cached = snapshot
        cachedPkg = pkg
        cachedKey = key
        cachedAt = now
        return snapshot
    }

    fun invalidate() {
        cached = null
        cachedAt = 0L
        cachedPkg = ""
        cachedKey = ""
    }

    fun processRoot(name: String): String {
        val clean = name.trim()
        if (clean.isEmpty()) return ""
        return clean.substringBefore(':')
    }

    fun runningOf(context: Context, pkg: String, process: String): Boolean {
        val snapshot = snapshot(context, pkg)
        if (snapshot.running.isEmpty()) return false
        if (snapshot.running.contains(pkg)) return true
        val target = process.ifBlank { pkg }
        val root = processRoot(target)
        if (snapshot.running.contains(root)) return true
        for (name in snapshot.running) {
            if (name == target) return true
            if (processRoot(name) == root) return true
        }
        return false
    }

    private const val SEP = "NB-SEP-7C1F"

    private fun script(pkg: String): String {
        val builder = StringBuilder()
        builder.append("dumpsys package ").append(pkg).append(" 2>/dev/null; echo ").append(SEP).append("; ")
        builder.append("for d in /proc/[0-9]*; do ")
        builder.append("n=\$(tr '\\0' ' ' < \$d/cmdline 2>/dev/null | cut -d' ' -f1); ")
        builder.append("[ -n \"\$n\" ] && echo \"N:\$n\"; done")
        return builder.toString()
    }

    private fun normalize(text: String, pkg: String): String {
        val clean = text.trim().substringBefore(' ')
        val slash = clean.indexOf('/')
        if (slash <= 0) return clean
        val head = clean.substring(0, slash)
        val tail = clean.substring(slash + 1)
        if (tail.startsWith(".")) return head + tail
        if (tail.contains('.')) return tail
        return head + "." + tail
    }

    private fun collectRunning(line: String, out: MutableSet<String>) {
        if (!line.startsWith("N:")) return
        val name = line.substring(2).trim()
        if (name.isEmpty()) return
        if (name.startsWith("/")) return
        val head = name.substringBefore(' ')
        if (head.isEmpty() || !head.contains('.')) return
        out.add(head)
    }
}
