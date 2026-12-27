package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import io.nekohasekai.sagernet.nobody.NbUi
import java.io.OutputStream

class NbTermSession(
    private val context: Context,
    private val argv: Array<String>,
    private val env: Array<String>,
    var channel: Int,
    private val workDir: String = "/",
) {

    interface Listener {
        fun onOutput(text: String)
        fun onExit(code: Int)
    }

    private var process: Process? = null
    private var writer: OutputStream? = null
    private var pump: Thread? = null
    private val buffer = StringBuilder()

    fun running(): Boolean = process?.let { alive(it) } == true

    fun start(listener: Listener): String {
        stop()
        val started = NbPriv.process(context, argv, channel, workDir, env)
            ?: return "无法通过" + NbPriv.label(channel) + "启动终端"
        process = started
        writer = started.outputStream
        val thread = Thread {
            val pending = StringBuilder()
            var lastFlush = 0L
            runCatching {
                started.inputStream.bufferedReader().use { reader ->
                    val block = CharArray(2048)
                    while (true) {
                        val count = reader.read(block)
                        if (count <= 0) break
                        synchronized(pending) { pending.append(block, 0, count) }
                        val now = System.currentTimeMillis()
                        if (now - lastFlush > 60L) {
                            lastFlush = now
                            flush(pending, listener)
                        }
                    }
                }
            }
            flush(pending, listener)
            val code = runCatching { started.exitValue() }.getOrDefault(-1)
            NbUi.post {
                if (process === started) {
                    process = null
                    writer = null
                }
                listener.onExit(code)
            }
        }
        thread.isDaemon = true
        thread.start()
        pump = thread
        return ""
    }

    private fun flush(pending: StringBuilder, listener: Listener) {
        val text = synchronized(pending) {
            if (pending.isEmpty()) return
            val value = pending.toString()
            pending.setLength(0)
            value
        }
        NbUi.post { listener.onOutput(text) }
    }

    fun send(line: String) {
        sendRaw(line + "\n")
    }

    fun sendRaw(text: String) {
        val stream = writer ?: return
        runCatching {
            stream.write(text.toByteArray())
            stream.flush()
        }
    }

    fun stop() {
        val current = process
        process = null
        writer = null
        runCatching { current?.outputStream?.close() }
        runCatching { current?.destroy() }
        pump = null
    }

    private fun alive(p: Process): Boolean = runCatching { p.exitValue(); false }.getOrDefault(true)
}
