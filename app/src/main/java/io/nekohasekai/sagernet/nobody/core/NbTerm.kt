package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import io.nekohasekai.sagernet.nobody.NbUi
import java.io.InputStream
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
    private var errPump: Thread? = null

    fun running(): Boolean = process?.let { alive(it) } == true

    fun start(listener: Listener): String {
        stop()
        val started = NbPriv.process(context, argv, channel, workDir, env)
            ?: return "无法启动终端进程，请检查运行组件是否正常"
        process = started
        writer = started.outputStream
        val pending = StringBuilder()
        val lock = Any()
        val status = Streams(listener, pending, lock)

        val err = Thread {
            status.pump(started.errorStream)
            status.drain()
        }
        err.isDaemon = true
        errPump = err

        val thread = Thread {
            status.pump(started.inputStream)
            val code = runCatching { started.exitValue() }.getOrDefault(-1)
            runCatching { errPump?.join(400) }
            status.drain()
            NbUi.post {
                val same = process === started
                if (same) {
                    process = null
                    writer = null
                }
                if (same) listener.onExit(code)
            }
        }
        thread.isDaemon = true
        thread.start()
        pump = thread
        err.start()
        return ""
    }

    private inner class Streams(
        private val listener: Listener,
        private val pending: StringBuilder,
        private val lock: Any,
    ) {
        private var lastFlush = 0L

        fun drain() {
            val text = synchronized(lock) {
                if (pending.isEmpty()) return
                val value = pending.toString()
                pending.setLength(0)
                value
            }
            val clean = sanitize(text)
            if (clean.isEmpty()) return
            NbUi.post { listener.onOutput(clean) }
        }

        fun pump(stream: InputStream) {
            runCatching {
                stream.bufferedReader().use { reader ->
                    val block = CharArray(2048)
                    while (true) {
                        val count = reader.read(block)
                        if (count <= 0) break
                        synchronized(lock) { pending.append(block, 0, count) }
                        val now = System.currentTimeMillis()
                        if (now - lastFlush > 70L) {
                            lastFlush = now
                            drain()
                        }
                    }
                }
            }
            drain()
        }
    }

    private fun sanitize(raw: String): String {
        if (raw.isEmpty()) return raw
        var text = raw
        if (text.indexOf('\u001b') >= 0 || text.indexOf('\r') >= 0) {
            val out = StringBuilder(text.length)
            var index = 0
            while (index < text.length) {
                val c = text[index]
                if (c == '\u001b') {
                    val next = if (index + 1 < text.length) text[index + 1] else ' '
                    index += 2
                    if (next == '[') {
                        while (index < text.length && !(text[index] in '@'..'~')) index++
                        index++
                    } else if (next == ']') {
                        while (index < text.length && text[index] != '\u0007') index++
                        index++
                    }
                    continue
                }
                if (c == '\r') {
                    if (index + 1 < text.length && text[index + 1] == '\n') {
                        out.append('\n')
                        index += 2
                    } else {
                        out.append('\n')
                        index++
                    }
                    continue
                }
                out.append(c)
                index++
            }
            text = out.toString()
        }
        if (text.indexOf("\n\n\n") >= 0) {
            while (text.indexOf("\n\n\n") >= 0) text = text.replace("\n\n\n", "\n\n")
        }
        return text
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
        val threads = listOfNotNull(pump, errPump)
        pump = null
        errPump = null
        val self = Thread.currentThread()
        for (thread in threads) {
            if (thread === self) continue
            runCatching { thread.join(300L) }
        }
    }

    private fun alive(p: Process): Boolean = runCatching { p.exitValue(); false }.getOrDefault(true)
}