package io.nekohasekai.sagernet.nobody.core

import java.io.File

object NbShell {

    const val LINUX = -7

    fun linuxVisible(path: String): Boolean =
        path.startsWith("/sdcard/") || path.startsWith("/storage/") || path.startsWith("/data/media/")

    data class Result(
        val code: Int,
        val output: String,
    ) {
        val ok: Boolean get() = code == 0
    }

    fun run(command: String, timeoutSeconds: Long = 20, workDir: File? = null, root: Boolean = false): Result {
        val dir = workDir?.absolutePath ?: "/"
        val channel = when {
            root && NbPriv.rootAvailable() -> NbPriv.ROOT
            else -> NbPriv.firstReady(app)
        }
        val result = NbPriv.exec(app, command, channel, timeoutSeconds.toInt(), dir)
        val text = if (result.code == 124) result.output + System.lineSeparator() + "[超时终止]" else result.output
        return Result(if (result.ok) 0 else result.code, text)
    }

    fun runChannel(context: android.content.Context, command: String, channel: Int, timeoutSeconds: Int = 20, workDir: String = "/"): Result {
        val result = NbPriv.exec(context, command, channel, timeoutSeconds, workDir)
        val text = if (result.code == 124) result.output + System.lineSeparator() + "[超时终止]" else result.output
        return Result(if (result.ok) 0 else result.code, text)
    }

    fun runFile(path: String, timeoutSeconds: Long = 20, root: Boolean = false): Result =
        run("sh " + quote(path), timeoutSeconds, File(path).parentFile, root)

    data class ScriptRun(val code: Int, val output: String, val channel: Int, val note: String) {
        val ok: Boolean get() = code == 0
    }

    fun runFileIn(context: android.content.Context, path: String, channel: Int, timeoutSeconds: Int = 90): ScriptRun {
        if (channel == LINUX) {
            if (!NbLinux.installed(context)) {
                return ScriptRun(-1, "", LINUX, "Alpine Linux 环境还没安装，先在终端里装好环境")
            }
            if (!linuxVisible(path)) {
                return ScriptRun(-1, "", LINUX, "Linux 环境只能看到 /sdcard 与 /storage，请先把脚本复制到共享目录再执行")
            }
            val parent = File(path).parentFile?.absolutePath ?: "/"
            val result = NbLinux.execIn(context, "cd " + quote(parent) + " && sh " + quote(path), timeoutSeconds)
            return ScriptRun(result.code, finish(result), LINUX, "")
        }
        val request = if (channel == NbPriv.APP) {
            "sh " + quote(path)
        } else {
            "cd " + quote(File(path).parentFile?.absolutePath ?: "/") + " && sh " + quote(path)
        }
        val workDir = if (channel == NbPriv.APP) (File(path).parentFile?.absolutePath ?: "/") else "/"
        if (channel != NbPriv.APP && !NbPriv.probeProcess(context, channel)) {
            val fallback = NbPriv.firstProcessChannel(context)
            val note = if (channel == NbPriv.DHIZUKU) {
                "Dhizuku 只给系统 API 权限，无法启动脚本进程，已改用" + NbPriv.label(fallback)
            } else {
                NbPriv.label(channel) + " 不可用，已改用" + NbPriv.label(fallback)
            }
            val result = NbPriv.exec(context, request, fallback, timeoutSeconds, workDir)
            return ScriptRun(result.code, finish(result), fallback, note)
        }
        val result = NbPriv.exec(context, request, channel, timeoutSeconds, workDir)
        return ScriptRun(result.code, finish(result), channel, "")
    }

    private fun finish(result: NbPriv.Result): String =
        if (result.code == 124) result.output + System.lineSeparator() + "[超时终止]" else result.output

    fun quote(value: String): String = NbPriv.quote(value)

    fun listDir(path: String): List<Pair<String, Boolean>> {
        val dir = File(path)
        val files = runCatching { dir.listFiles() }.getOrNull().orEmpty()
        return files.map { it.name to it.isDirectory }
    }

    private val app: android.content.Context
        get() = io.nekohasekai.sagernet.SagerNet.application
}
