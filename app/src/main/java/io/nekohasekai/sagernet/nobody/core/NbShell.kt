package io.nekohasekai.sagernet.nobody.core

import java.io.File
import java.util.concurrent.TimeUnit

object NbShell {

    data class Result(
        val code: Int,
        val output: String,
    ) {
        val ok: Boolean get() = code == 0
    }

    fun run(command: String, timeoutSeconds: Long = 20, workDir: File? = null, root: Boolean = false): Result {
        val argv = if (root && NbRoot.available()) {
            arrayOf("su", "-c", command)
        } else {
            arrayOf("/system/bin/sh", "-c", command)
        }
        return try {
            val builder = ProcessBuilder(*argv).redirectErrorStream(true)
            if (workDir != null && workDir.isDirectory) builder.directory(workDir)
            val process = builder.start()
            val text = StringBuilder()
            process.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(4096)
                val deadline = System.currentTimeMillis() + timeoutSeconds * 1000L
                while (true) {
                    val count = reader.read(buffer)
                    if (count <= 0) break
                    text.append(buffer, 0, count)
                    if (text.length > 200_000) break
                    if (System.currentTimeMillis() > deadline) break
                }
            }
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                runCatching { process.destroy() }
                Result(-1, text.toString() + "\n[超时终止]")
            } else {
                Result(process.exitValue(), text.toString())
            }
        } catch (error: Throwable) {
            Result(-1, error.message ?: error.javaClass.simpleName)
        }
    }

    fun runFile(path: String, timeoutSeconds: Long = 20, root: Boolean = false): Result =
        run("sh " + quote(path), timeoutSeconds, File(path).parentFile, root)

    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    fun listDir(path: String): List<Pair<String, Boolean>> {
        val dir = File(path)
        val files = runCatching { dir.listFiles() }.getOrNull().orEmpty()
        return files.map { it.name to it.isDirectory }
    }
}
