package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import java.io.File

object NbLinuxLibs {

    const val TALLOC = "libtalloc.so.2"
    const val SHMEM = "libandroid-shmem.so"
    const val TALLOC_ALIAS = "libtalloc.so"

    private val REQUIRED = arrayOf(TALLOC, SHMEM)

    private fun base(context: Context): File = File(context.filesDir, "linux")

    fun dir(context: Context): File = File(base(context), "lib")

    private fun nativeDir(context: Context): File = File(context.applicationInfo.nativeLibraryDir)

    fun ensure(context: Context): String {
        val target = dir(context)
        val report = StringBuilder()
        runCatching { if (!target.exists()) target.mkdirs() }
        val source = nativeDir(context)
        for (name in REQUIRED) {
            val dst = File(target, name)
            if (dst.exists() && dst.length() > 0L) {
                dst.setReadable(true, false)
                report.append(name).append(":就绪 ")
                continue
            }
            if (fromAssets(context, "linuxlib/arm64/" + name, dst)) {
                report.append(name).append(":解包 ")
                continue
            }
            val alias = if (name == TALLOC) TALLOC_ALIAS else name
            report.append(name).append(if (copy(source, alias, dst)) ":解包 " else ":缺失 ")
        }
        syncAlias(target)
        return report.toString().trim()
    }

    fun ready(context: Context): Boolean {
        val target = dir(context)
        return File(target, TALLOC).length() > 0L && File(target, SHMEM).length() > 0L
    }

    fun repair(context: Context): String {
        runCatching {
            val target = dir(context)
            File(target, TALLOC).delete()
            File(target, SHMEM).delete()
            File(target, TALLOC_ALIAS).delete()
        }
        return ensure(context)
    }

    fun ldPath(context: Context): String =
        dir(context).absolutePath + ":" + nativeDir(context).absolutePath

    fun preload(context: Context): String {
        val target = dir(context)
        return File(target, TALLOC).absolutePath + ":" + File(target, SHMEM).absolutePath
    }

    fun diagnose(context: Context): String {
        ensure(context)
        val target = dir(context)
        val lines = ArrayList<String>()
        lines.add(
            "proot " + (if (File(nativeDir(context), "libproot.so").exists()) "在" else "缺") +
                " · loader " + (if (File(nativeDir(context), "libproot_loader.so").exists()) "在" else "缺")
        )
        lines.add("依赖库 " + (target.list()?.sorted()?.joinToString(" ") ?: "无"))
        lines.add("库路径 " + target.absolutePath)
        val listing = runCatching {
            val process = ProcessBuilder("/system/bin/sh", "-c", "ls -l " + NbPriv.quote(target.absolutePath))
                .redirectErrorStream(true)
                .start()
            process.inputStream.bufferedReader().use { it.readText() }.trim()
        }.getOrDefault("")
        if (listing.isNotEmpty()) lines.add(listing)
        lines.add("原生目录 " + nativeDir(context).absolutePath)
        return lines.joinToString("\n")
    }

    private fun syncAlias(target: File) {
        val source = File(target, TALLOC)
        if (source.length() <= 0L) return
        val alias = File(target, TALLOC_ALIAS)
        if (alias.length() == source.length()) return
        runCatching {
            source.inputStream().use { input -> alias.outputStream().use { output -> input.copyTo(output) } }
            alias.setReadable(true, false)
        }
    }

    private fun fromAssets(context: Context, path: String, dst: File): Boolean = runCatching {
        context.assets.open(path).use { input ->
            dst.outputStream().use { output -> input.copyTo(output) }
        }
        dst.setReadable(true, false)
        dst.length() > 0L
    }.getOrDefault(false)

    private fun copy(sourceDir: File, sourceName: String, dst: File): Boolean = runCatching {
        val source = File(sourceDir, sourceName)
        if (!source.exists() || source.length() <= 0L) return@runCatching false
        source.inputStream().use { input -> dst.outputStream().use { output -> input.copyTo(output) } }
        dst.setReadable(true, false)
        true
    }.getOrDefault(false)
}
