package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import java.io.File

object NbRish {

    private const val DEX_NAME = "rish_shizuku.dex"
    private const val SCRIPT_NAME = "rish"

    fun dir(context: Context): File = File(context.filesDir, "term")

    private fun dex(context: Context): File = File(dir(context), DEX_NAME)

    private fun script(context: Context): File = File(dir(context), SCRIPT_NAME)

    fun ready(context: Context): Boolean = dex(context).isFile && script(context).isFile

    fun ensure(context: Context): File? {
        val root = dir(context)
        if (!root.isDirectory && !root.mkdirs()) return null
        val target = dex(context)
        if (!target.isFile || target.length() <= 0L) {
            val copied = runCatching {
                context.assets.open(DEX_NAME).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
                true
            }.getOrDefault(false)
            if (!copied) return null
        }
        runCatching { target.setReadOnly() }
        val shell = script(context)
        if (!shell.isFile || shell.length() <= 0L) {
            val body = buildString {
                append("#!/system/bin/sh\n")
                append("export RISH_APPLICATION_ID=\"").append(context.packageName).append("\"\n")
                append("DEX=\"").append(target.absolutePath).append("\"\n")
                append("unset LD_LIBRARY_PATH\n")
                append("/system/bin/app_process -Djava.class.path=\"\$DEX\" /system/bin --nice-name=rish ")
                append("rikka.shizuku.shell.ShizukuShellLoader \"\$@\"\n")
            }
            val saved = runCatching {
                shell.writeText(body)
                shell.setExecutable(true, false)
                true
            }.getOrDefault(false)
            if (!saved) return null
        }
        return shell
    }

    fun process(context: Context, argv: Array<String>, workDir: String, env: Array<String>): Process? {
        if (argv.isEmpty()) return null
        val shell = ensure(context) ?: return null
        val joined = StringBuilder()
        if (workDir != "/") joined.append("cd ").append(quote(workDir)).append(" && ")
        else joined.append("cd / && ")
        for (item in env) joined.append("export ").append(item).append("; ")
        for ((index, item) in argv.withIndex()) {
            if (index > 0) joined.append(' ')
            joined.append(quote(item))
        }
        return runCatching {
            ProcessBuilder("/system/bin/sh", shell.absolutePath, "-c", joined.toString())
                .redirectErrorStream(true)
                .start()
        }.getOrNull()
    }

    private fun quote(value: String): String {
        if (value.isEmpty()) return "''"
        if (value.none { it.isWhitespace() || it in "'\"\\$`&|;<>()*?[]{}~!#" }) return value
        return "'" + value.replace("'", "'\\''") + "'"
    }
}
