package io.nekohasekai.sagernet.nobody.core

import java.io.File

object NbShell {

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

    fun quote(value: String): String = NbPriv.quote(value)

    fun listDir(path: String): List<Pair<String, Boolean>> {
        val dir = File(path)
        val files = runCatching { dir.listFiles() }.getOrNull().orEmpty()
        return files.map { it.name to it.isDirectory }
    }

    private val app: android.content.Context
        get() = io.nekohasekai.sagernet.SagerNet.application
}
