package io.nekohasekai.sagernet.nobody.core

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager
import io.nekohasekai.sagernet.nobody.core.NbRemote.Entry

class NbRemoteFtp(
    private val config: NbRemote.Config,
    private val explicitTls: Boolean,
) : NbRemote.Client {

    private var control: Socket? = null
    private var input: BufferedInputStream? = null
    private var output: BufferedOutputStream? = null
    private var secure = false

    override var home: String = "/"
        private set

    override fun list(path: String): List<Entry> {
        ensure()
        val target = NbRemote.normalize(path)
        val modern = runCatching { listing(target, true) }
        if (modern.isSuccess) return NbRemote.sort(modern.getOrDefault(emptyList()))
        val classic = runCatching { listing(target, false) }.getOrElse {
            throw NbRemote.Error("读取目录失败：" + (it.message ?: "未知错误"))
        }
        return NbRemote.sort(classic)
    }

    private fun listing(path: String, modern: Boolean): List<Entry> {
        navigate(path)
        val socket = passive()
        val reply = command(if (modern) "MLSD" else "LIST -a")
        if (!reply.startsWith("1")) {
            socket.close()
            throw NbRemote.Error("目录列表被拒绝：" + reply.trim().lineSequence().firstOrNull().orEmpty())
        }
        val text = readData(socket)
        finishData(socket)
        val out = ArrayList<Entry>()
        val base = NbRemote.normalize(path)
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val entry = if (modern) parseMlsd(line, base) else parseList(line, base)
            if (entry != null) out.add(entry)
        }
        return out
    }

    private fun parseMlsd(line: String, base: String): Entry? {
        val space = line.indexOf(' ')
        if (space <= 0) return null
        val facts = line.substring(0, space)
        val name = line.substring(space + 1).trim()
        if (name.isEmpty() || name == "." || name == "..") return null
        var folder = false
        var size = 0L
        var time = 0L
        for (fact in facts.split(';')) {
            if (fact.isEmpty()) continue
            val key = fact.substringBefore('=').lowercase()
            val value = fact.substringAfter('=', "")
            when (key) {
                "type" -> folder = value.equals("dir", true) || value.equals("cdir", true)
                "size" -> size = value.toLongOrNull() ?: 0L
                "modify" -> time = parseMlsdTime(value)
            }
        }
        return NbRemote.Entry(name, NbRemote.join(base, name), folder, size, time)
    }

    private fun parseMlsdTime(text: String): Long {
        if (text.length < 14) return 0L
        return runCatching {
            val format = SimpleDateFormat("yyyyMMddHHmmss", Locale.US)
            format.parse(text.substring(0, 14))?.time ?: 0L
        }.getOrDefault(0L)
    }

    private fun parseList(line: String, base: String): Entry? {
        val parts = line.trim().split(Regex("\\s+"), limit = 9)
        if (parts.size < 9) return null
        val perm = parts[0]
        if (perm.isEmpty()) return null
        val kind = perm[0]
        if (kind != '-' && kind != 'd' && kind != 'l') return null
        val raw = parts[8]
        if (raw == "." || raw == "..") return null
        val name = raw.trimEnd('/')
        if (name.isEmpty()) return null
        val size = parts[4].toLongOrNull() ?: 0L
        val folder = kind == 'd'
        return NbRemote.Entry(name, NbRemote.join(base, name), folder, size, 0L)
    }

    override fun download(path: String, target: File, onProgress: (Long, Long) -> Unit) {
        ensure()
        val total = runCatching { sizeOf(path) }.getOrDefault(-1L)
        val socket = passive()
        val reply = command("RETR " + path)
        if (!reply.startsWith("1")) {
            socket.close()
            throw NbRemote.Error("下载被拒绝：" + reply.trim().lineSequence().firstOrNull().orEmpty())
        }
        socket.soTimeout = 30000
        val source = dataStream(socket)
        target.parentFile?.mkdirs()
        target.outputStream().use { sink -> copy(source, sink, total, onProgress) }
        runCatching { source.close() }
        finishData(socket)
    }

    override fun upload(file: File, path: String, onProgress: (Long, Long) -> Unit) {
        ensure()
        val socket = passive()
        val reply = command("STOR " + path)
        if (!reply.startsWith("1")) {
            socket.close()
            throw NbRemote.Error("上传被拒绝：" + reply.trim().lineSequence().firstOrNull().orEmpty())
        }
        val sink = dataSink(socket)
        file.inputStream().use { source -> copy(source, sink, file.length(), onProgress) }
        runCatching { sink.close() }
        finishData(socket)
    }

    override fun mkdir(path: String) {
        ensure()
        val reply = command("MKD " + path)
        if (!reply.startsWith("2")) throw NbRemote.Error("创建目录失败：" + reply.trim().lineSequence().firstOrNull().orEmpty())
    }

    override fun delete(path: String, folder: Boolean) {
        ensure()
        val reply = command((if (folder) "RMD " else "DELE ") + path)
        if (!reply.startsWith("2")) throw NbRemote.Error("删除失败：" + reply.trim().lineSequence().firstOrNull().orEmpty())
    }

    override fun rename(from: String, to: String) {
        ensure()
        val first = command("RNFR " + from)
        if (!first.startsWith("3")) throw NbRemote.Error("重命名被拒绝：" + first.trim().lineSequence().firstOrNull().orEmpty())
        val second = command("RNTO " + to)
        if (!second.startsWith("2")) throw NbRemote.Error("重命名失败：" + second.trim().lineSequence().firstOrNull().orEmpty())
    }

    override fun close() {
        runCatching { command("QUIT") }
        runCatching { control?.close() }
        control = null
        input = null
        output = null
    }

    private fun ensure() {
        if (control == null) connect()
    }

    private fun connect() {
        val port = if (config.port > 0) config.port else 21
        val raw = Socket()
        raw.connect(InetSocketAddress(config.host, port), 15000)
        raw.tcpNoDelay = true
        raw.soTimeout = 25000
        var reader = BufferedInputStream(raw.getInputStream())
        var writer = BufferedOutputStream(raw.getOutputStream())
        control = raw
        input = reader
        output = writer
        val welcome = readReply()
        if (!welcome.startsWith("2")) throw NbRemote.Error("服务器拒绝连接：" + welcome.trim().lineSequence().firstOrNull().orEmpty())
        if (explicitTls) {
            val reply = command("AUTH TLS")
            if (!reply.startsWith("2")) throw NbRemote.Error("服务器不支持 FTPS：" + reply.trim().lineSequence().firstOrNull().orEmpty())
            val context = SSLContext.getInstance("TLS")
            context.init(null, arrayOf(trustAll()), SecureRandom())
            val socket = (context.socketFactory as SSLSocketFactory)
                .createSocket(raw, config.host, raw.port, true) as SSLSocket
            socket.startHandshake()
            reader = BufferedInputStream(socket.getInputStream())
            writer = BufferedOutputStream(socket.getOutputStream())
            control = socket
            input = reader
            output = writer
            secure = true
            command("PBSZ 0")
            command("PROT P")
        }
        login()
        command("TYPE I")
        runCatching { command("OPTS UTF8 ON") }
        home = runCatching { pwd() }.getOrDefault("/")
    }

    private fun pwd(): String {
        val reply = command("PWD")
        val start = reply.indexOf('"')
        val end = reply.lastIndexOf('"')
        if (start >= 0 && end > start) return NbRemote.normalize(reply.substring(start + 1, end))
        return "/"
    }

    private fun login() {
        if (config.user.isBlank()) {
            val reply = command("USER anonymous")
            if (reply.startsWith("3")) command("PASS nobody@nobody.local")
            return
        }
        val user = command("USER " + config.user)
        if (user.startsWith("3")) {
            val pass = command("PASS " + config.pass)
            if (!pass.startsWith("2")) throw NbRemote.Error("登录失败：" + pass.trim().lineSequence().firstOrNull().orEmpty())
        } else if (!user.startsWith("2")) {
            throw NbRemote.Error("用户名被拒绝：" + user.trim().lineSequence().firstOrNull().orEmpty())
        }
    }

    private fun navigate(path: String) {
        val target = NbRemote.normalize(path)
        val reply = command("CWD " + target)
        if (!reply.startsWith("2")) throw NbRemote.Error("无法进入目录：" + target)
    }

    private fun sizeOf(path: String): Long {
        val reply = command("SIZE " + path)
        if (!reply.startsWith("2")) return -1L
        val value = reply.trim().lineSequence().firstOrNull().orEmpty().substringAfter(' ').trim()
        return value.toLongOrNull() ?: -1L
    }

    private fun passive(): Socket {
        val reply = command("PASV")
        if (!reply.startsWith("2")) throw NbRemote.Error("服务器不支持被动模式：" + reply.trim().lineSequence().firstOrNull().orEmpty())
        val start = reply.indexOf('(')
        val end = reply.indexOf(')')
        if (start < 0 || end <= start) throw NbRemote.Error("被动模式地址解析失败")
        val numbers = reply.substring(start + 1, end).split(',').mapNotNull { it.trim().toIntOrNull() }
        if (numbers.size < 6) throw NbRemote.Error("被动模式地址不完整")
        var host = numbers[0].toString() + "." + numbers[1] + "." + numbers[2] + "." + numbers[3]
        if (host.startsWith("0.")) host = config.host
        val port = numbers[4] * 256 + numbers[5]
        val socket = Socket()
        socket.connect(InetSocketAddress(host, port), 15000)
        socket.soTimeout = 25000
        socket.tcpNoDelay = true
        return socket
    }

    private fun wrap(socket: Socket): SSLSocket {
        val context = SSLContext.getInstance("TLS")
        context.init(null, arrayOf(trustAll()), SecureRandom())
        val ssl = (context.socketFactory as SSLSocketFactory)
            .createSocket(socket, config.host, socket.port, true) as SSLSocket
        ssl.startHandshake()
        return ssl
    }

    private fun dataStream(socket: Socket): InputStream {
        if (!secure) return BufferedInputStream(socket.getInputStream())
        return BufferedInputStream(wrap(socket).getInputStream())
    }

    private fun dataSink(socket: Socket): OutputStream {
        if (!secure) return BufferedOutputStream(socket.getOutputStream())
        return BufferedOutputStream(wrap(socket).getOutputStream())
    }

    private fun copy(source: InputStream, sink: OutputStream, total: Long, onProgress: (Long, Long) -> Unit) {
        val buffer = ByteArray(1 shl 16)
        var written = 0L
        var mark = 0L
        while (true) {
            val read = source.read(buffer)
            if (read <= 0) break
            sink.write(buffer, 0, read)
            written += read
            if (written - mark > 262144L) {
                mark = written
                onProgress(written, total)
            }
        }
        sink.flush()
        onProgress(written, if (total > 0) total else written)
    }

    private fun readData(socket: Socket): String {
        val builder = StringBuilder()
        dataStream(socket).use { stream ->
            val reader = stream.bufferedReader(Charsets.UTF_8)
            while (true) {
                val line = reader.readLine() ?: break
                builder.append(line).append('\n')
            }
        }
        return builder.toString()
    }

    private fun finishData(socket: Socket) {
        runCatching { socket.close() }
        runCatching { readReply() }
    }

    private fun command(text: String): String {
        val writer = output ?: throw NbRemote.Error("连接已断开")
        writer.write((text + "\r\n").toByteArray(Charsets.UTF_8))
        writer.flush()
        return readReply()
    }

    private fun readReply(): String {
        val reader = input ?: throw NbRemote.Error("连接已断开")
        val builder = StringBuilder()
        val first = readLine(reader) ?: throw NbRemote.Error("服务器没有响应")
        builder.append(first)
        if (first.length >= 4 && first[3] == '-') {
            val code = first.substring(0, 3)
            while (true) {
                val next = readLine(reader) ?: break
                builder.append('\n').append(next)
                if (next.startsWith(code + " ")) break
            }
        }
        return builder.toString()
    }

    private fun readLine(reader: InputStream): String? {
        val builder = StringBuilder()
        while (true) {
            val value = runCatching { reader.read() }.getOrDefault(-1)
            if (value < 0) return if (builder.isEmpty()) null else builder.toString()
            if (value == '\n'.code) break
            if (value == '\r'.code) continue
            builder.append(value.toChar())
            if (builder.length > 8192) break
        }
        return builder.toString()
    }

    private fun trustAll(): X509TrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}
