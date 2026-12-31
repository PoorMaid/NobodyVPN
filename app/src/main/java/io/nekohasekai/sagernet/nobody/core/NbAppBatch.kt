package io.nekohasekai.sagernet.nobody.core

import android.content.Context

object NbAppBatch {

    data class Report(
        val action: String,
        val ok: Int,
        val failed: Int,
        val freed: Long,
        val notes: List<String>,
    ) {
        fun summary(): String {
            val builder = StringBuilder()
            builder.append(action).append("：成功 ").append(ok).append(" · 失败 ").append(failed)
            if (freed > 0L) builder.append(" · 释放约 ").append(sizeText(freed))
            return builder.toString()
        }

        fun lines(): List<String> {
            val out = ArrayList<String>(notes.size + 2)
            out.add(action + "成功 " + ok + " 个")
            out.add(action + "失败 " + failed + " 个")
            if (freed > 0L) out.add("释放空间约 " + sizeText(freed))
            out.addAll(notes)
            return out
        }
    }

    fun sizeText(bytes: Long): String {
        if (bytes < 1024L) return bytes.toString() + " B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble() / 1024.0
        var index = 0
        while (value >= 1024.0 && index < units.size - 1) {
            value /= 1024.0
            index++
        }
        return String.format(java.util.Locale.US, "%.1f", value) + " " + units[index]
    }

    fun enable(context: Context, items: List<NbAppsScan.Entry>, enable: Boolean): Report {
        val label = if (enable) "启用" else "停用"
        var ok = 0
        var failed = 0
        val notes = ArrayList<String>()
        for (item in items) {
            if (item.pkg == context.packageName) {
                failed++
                if (notes.size < 5) notes.add(item.label + "：不能操作自身")
                continue
            }
            val outcome = runCatching { NbAppOps.setEnabled(context, item.pkg, enable) }.getOrNull()
            if (outcome != null && outcome.ok) {
                ok++
            } else {
                failed++
                if (notes.size < 5) notes.add(item.label + "：" + (outcome?.detail ?: "执行失败"))
            }
        }
        return Report(label, ok, failed, 0L, notes)
    }

    fun forceStop(context: Context, items: List<NbAppsScan.Entry>): Report {
        if (NbPriv.firstReady(context) == NbPriv.APP) {
            return Report("结束运行", 0, items.size, 0L, listOf("需要 Root、Shizuku 或 Dhizuku 通道"))
        }
        var ok = 0
        var failed = 0
        val notes = ArrayList<String>()
        for (item in items) {
            if (item.pkg == context.packageName) {
                failed++
                if (notes.size < 5) notes.add(item.label + "：不能结束自身")
                continue
            }
            val result = NbPriv.execAny(context, "am force-stop " + item.pkg, 20)
            if (result.ok) {
                ok++
            } else {
                failed++
                if (notes.size < 5) notes.add(item.label + "：" + NbAppPerms.explain(result))
            }
        }
        return Report("结束运行", ok, failed, 0L, notes)
    }

    fun clearCache(context: Context, items: List<NbAppsScan.Entry>): Report {
        var ok = 0
        var failed = 0
        var freed = 0L
        val notes = ArrayList<String>()
        for (item in items) {
            val size = runCatching { NbAppsScan.cacheOf(context, item.pkg) }.getOrDefault(-1L)
            val result = runCatching { NbAppsScan.clearCache(context, item.pkg) }.getOrNull()
            if (result != null && result.ok) {
                ok++
                if (size > 0L) freed += size
            } else {
                failed++
                if (notes.size < 5) notes.add(item.label + "：" + (result?.let { NbAppPerms.explain(it) } ?: "执行失败"))
            }
        }
        return Report("清理缓存", ok, failed, freed, notes)
    }

    fun uninstall(context: Context, items: List<NbAppsScan.Entry>): Report {
        var ok = 0
        var failed = 0
        val notes = ArrayList<String>()
        for (item in items) {
            if (item.pkg == context.packageName) {
                failed++
                if (notes.size < 5) notes.add(item.label + "：不能卸载自身")
                continue
            }
            if (item.system) {
                failed++
                if (notes.size < 5) notes.add(item.label + "：系统应用，普通身份无法卸载")
                continue
            }
            val result = NbPriv.execAny(context, "pm uninstall " + item.pkg, 40)
            if (result.ok && !result.output.contains("Failure", true)) {
                ok++
            } else {
                failed++
                if (notes.size < 5) notes.add(item.label + "：" + NbAppPerms.explain(result))
            }
        }
        return Report("卸载", ok, failed, 0L, notes)
    }
}
