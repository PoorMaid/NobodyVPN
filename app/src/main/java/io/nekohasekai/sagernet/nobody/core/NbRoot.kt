package io.nekohasekai.sagernet.nobody.core

import java.util.concurrent.TimeUnit

object NbRoot {

    @Volatile
    private var probed = false

    @Volatile
    private var granted = false

    fun available(): Boolean {
        if (probed) return granted
        synchronized(this) {
            if (probed) return granted
            granted = runCatching {
                val out = run("id", 5)
                out.contains("uid=0")
            }.getOrDefault(false)
            probed = true
            return granted
        }
    }

    fun run(command: String, timeout: Long = 8): String {
        val variants = arrayOf(
            arrayOf("su", "-c", command),
            arrayOf("su", "0", "sh", "-c", command),
            arrayOf("su", "-c", "sh -c " + quote(command)),
        )
        for (argv in variants) {
            val text = attempt(argv, timeout)
            if (text != null) return text
        }
        return ""
    }

    fun exec(command: String, timeout: Long = 8): Boolean = run(command, timeout).isNotEmpty()

    fun reset() {
        probed = false
        granted = false
    }

    private fun attempt(argv: Array<String>, timeout: Long): String? {
        var process: Process? = null
        return runCatching {
            val builder = ProcessBuilder(*argv)
            builder.redirectErrorStream(true)
            process = builder.start()
            val text = process!!.inputStream.bufferedReader().use { it.readText() }
            val done = process!!.waitFor(timeout, TimeUnit.SECONDS)
            if (!done) {
                runCatching { process!!.destroy() }
                null
            } else {
                text
            }
        }.getOrNull()
    }

    private fun quote(text: String): String = "\"" + text.replace("\"", "\\\"") + "\""
}