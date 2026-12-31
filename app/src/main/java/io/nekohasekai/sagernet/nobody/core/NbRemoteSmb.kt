package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.nobody.core.NbRemote.Entry
import jcifs.CIFSContext
import jcifs.config.PropertyConfiguration
import jcifs.context.BaseContext
import jcifs.smb.NtlmPasswordAuthenticator
import jcifs.smb.SmbFile
import java.io.File
import java.util.Properties

class NbRemoteSmb(private val config: NbRemote.Config) : NbRemote.Client {

    private var context: CIFSContext? = null

    override val home: String get() = "/"

    private fun ensure(): CIFSContext {
        context?.let { return it }
        val props = Properties()
        props["jcifs.smb.client.minVersion"] = "SMB202"
        props["jcifs.smb.client.maxVersion"] = "SMB311"
        props["jcifs.smb.client.responseTimeout"] = "20000"
        props["jcifs.smb.client.connTimeout"] = "15000"
        props["jcifs.smb.client.soTimeout"] = "35000"
        val base = BaseContext(PropertyConfiguration(props))
        val credentials = NtlmPasswordAuthenticator(config.domain, config.user, config.pass)
        val created = base.withCredentials(credentials)
        context = created
        return created
    }

    private fun root(): String {
        val share = config.share.trim().trim('/')
        val port = config.port
        val host = if (port > 0 && port != 445) config.host + ":" + port else config.host
        return if (share.isEmpty()) "smb://" + host + "/" else "smb://" + host + "/" + share + "/"
    }

    private fun urlOf(path: String): String {
        val clean = NbRemote.normalize(path)
        return root() + clean.trimStart('/')
    }

    override fun list(path: String): List<Entry> {
        val client = ensure()
        val target = NbRemote.normalize(path)
        val url = urlOf(target)
        val folderUrl = if (url.endsWith("/")) url else url + "/"
        val folder = runCatching { SmbFile(folderUrl, client) }.getOrElse {
            throw NbRemote.Error("地址不合法：" + (it.message ?: folderUrl))
        }
        val children = runCatching { folder.listFiles() }.getOrElse {
            throw NbRemote.Error("读取目录失败：" + (it.message ?: "未知错误"))
        }
        if (children == null) throw NbRemote.Error("读取目录失败：服务器没有返回内容")
        val out = ArrayList<Entry>()
        for (child in children) {
            val name = child.name.trimEnd('/')
            if (name.isEmpty() || name == "." || name == "..") continue
            val isFolder = runCatching { child.isDirectory }.getOrDefault(false)
            out.add(
                Entry(
                    name = name,
                    path = NbRemote.join(target, name),
                    folder = isFolder,
                    size = if (isFolder) 0L else runCatching { child.length() }.getOrDefault(0L),
                    time = runCatching { child.lastModified() }.getOrDefault(0L),
                ),
            )
        }
        return NbRemote.sort(out)
    }

    override fun download(path: String, target: File, onProgress: (Long, Long) -> Unit) {
        val client = ensure()
        val file = SmbFile(urlOf(path), client)
        if (!file.exists()) throw NbRemote.Error("文件不存在")
        val total = runCatching { file.length() }.getOrDefault(-1L)
        target.parentFile?.mkdirs()
        file.getInputStream().use { source ->
            target.outputStream().use { sink ->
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
        }
    }

    override fun upload(file: File, path: String, onProgress: (Long, Long) -> Unit) {
        val client = ensure()
        val remote = SmbFile(urlOf(path), client)
        remote.getOutputStream().use { sink ->
            file.inputStream().use { source ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val read = source.read(buffer)
                    if (read <= 0) break
                    sink.write(buffer, 0, read)
                }
                sink.flush()
            }
        }
        onProgress(file.length(), file.length())
    }

    override fun mkdir(path: String) {
        val client = ensure()
        val url = urlOf(path)
        val remote = SmbFile(if (url.endsWith("/")) url else url + "/", client)
        runCatching { remote.mkdir() }.getOrElse {
            throw NbRemote.Error("创建目录失败：" + (it.message ?: "未知错误"))
        }
    }

    override fun delete(path: String, folder: Boolean) {
        val client = ensure()
        val url = urlOf(path)
        val remote = SmbFile(if (folder && !url.endsWith("/")) url + "/" else url, client)
        runCatching { remote.delete() }.getOrElse {
            throw NbRemote.Error("删除失败：" + (it.message ?: "未知错误"))
        }
    }

    override fun rename(from: String, to: String) {
        val client = ensure()
        val source = SmbFile(urlOf(from), client)
        val target = SmbFile(urlOf(to), client)
        runCatching { source.renameTo(target) }.getOrElse {
            throw NbRemote.Error("重命名失败：" + (it.message ?: "未知错误"))
        }
    }

    override fun close() {
        runCatching { context?.close() }
        context = null
    }
}
