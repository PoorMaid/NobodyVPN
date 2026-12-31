package io.nekohasekai.sagernet.nobody.core

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import io.nekohasekai.sagernet.nobody.core.NbRemote.Entry
import java.io.File
import java.util.Properties

class NbRemoteSftp(private val config: NbRemote.Config) : NbRemote.Client {

    private var session: Session? = null
    private var channel: ChannelSftp? = null

    override var home: String = "/"
        private set

    private fun ensure(): ChannelSftp {
        channel?.let { if (it.isConnected) return it }
        close()
        val port = if (config.port > 0) config.port else 22
        val jsch = JSch()
        val session = jsch.getSession(config.user.ifBlank { "root" }, config.host, port)
        if (config.pass.isNotEmpty()) session.setPassword(config.pass)
        val props = Properties()
        props["StrictHostKeyChecking"] = "no"
        props["PreferredAuthentications"] = "password,keyboard-interactive,publickey"
        props["ServerAliveInterval"] = "15"
        session.setConfig(props)
        session.timeout = 15000
        session.connect(15000)
        val channel = session.openChannel("sftp") as ChannelSftp
        channel.connect(15000)
        this.session = session
        this.channel = channel
        home = runCatching { NbRemote.normalize(channel.pwd()) }.getOrDefault("/")
        return channel
    }

    override fun list(path: String): List<Entry> {
        val client = ensure()
        val target = NbRemote.normalize(path)
        val list = runCatching { client.ls(target) }.getOrElse {
            throw NbRemote.Error("读取目录失败：" + (it.message ?: "未知错误"))
        }
        val out = ArrayList<Entry>()
        for (item in list) {
            val entry = item as? ChannelSftp.LsEntry ?: continue
            val name = entry.filename
            if (name == "." || name == "..") continue
            val attrs = entry.attrs
            out.add(
                Entry(
                    name = name,
                    path = NbRemote.join(target, name),
                    folder = attrs.isDir,
                    size = attrs.size,
                    time = attrs.mTime.toLong() * 1000L,
                ),
            )
        }
        return NbRemote.sort(out)
    }

    override fun download(path: String, target: File, onProgress: (Long, Long) -> Unit) {
        val client = ensure()
        val total = runCatching { client.stat(path).size.toLong() }.getOrDefault(-1L)
        target.parentFile?.mkdirs()
        val source = runCatching { client.get(path) }.getOrElse {
            throw NbRemote.Error("下载失败：" + (it.message ?: "未知错误"))
        }
        target.outputStream().use { sink ->
            val buffer = ByteArray(1 shl 16)
            var written = 0L
            var mark = 0L
            source.use {
                while (true) {
                    val read = it.read(buffer)
                    if (read <= 0) break
                    sink.write(buffer, 0, read)
                    written += read
                    if (written - mark > 262144L) {
                        mark = written
                        onProgress(written, total)
                    }
                }
            }
            sink.flush()
            onProgress(written, if (total > 0) total else written)
        }
    }

    override fun upload(file: File, path: String, onProgress: (Long, Long) -> Unit) {
        val client = ensure()
        val size = file.length()
        file.inputStream().use { source ->
            runCatching { client.put(source, path) }.getOrElse {
                throw NbRemote.Error("上传失败：" + (it.message ?: "未知错误"))
            }
        }
        onProgress(size, size)
    }

    override fun mkdir(path: String) {
        val client = ensure()
        runCatching { client.mkdir(path) }.getOrElse {
            throw NbRemote.Error("创建目录失败：" + (it.message ?: "未知错误"))
        }
    }

    override fun delete(path: String, folder: Boolean) {
        val client = ensure()
        if (folder) {
            val children = runCatching { client.ls(path) }.getOrNull()
            if (children != null && children.size > 2) throw NbRemote.Error("目录不是空的，请先清空内容")
            runCatching { client.rmdir(path) }.getOrElse {
                throw NbRemote.Error("删除目录失败：" + (it.message ?: "未知错误"))
            }
        } else {
            runCatching { client.rm(path) }.getOrElse {
                throw NbRemote.Error("删除失败：" + (it.message ?: "未知错误"))
            }
        }
    }

    override fun rename(from: String, to: String) {
        val client = ensure()
        runCatching { client.rename(from, to) }.getOrElse {
            throw NbRemote.Error("重命名失败：" + (it.message ?: "未知错误"))
        }
    }

    override fun close() {
        runCatching { channel?.disconnect() }
        runCatching { session?.disconnect() }
        channel = null
        session = null
    }
}
