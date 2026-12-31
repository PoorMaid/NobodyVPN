package io.nekohasekai.sagernet.nobody.core

import android.util.Xml
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Locale
import io.nekohasekai.sagernet.nobody.core.NbRemote.Entry

class NbRemoteDav(private val config: NbRemote.Config) : NbRemote.Client {

    private val base = NbRemote.normalize(config.path.ifBlank { "/" })
    private val origin: String = run {
        val scheme = if (config.port == 80) "http" else "https"
        val port = config.port
        val text = if (port > 0 && port != 80 && port != 443) ":" + port else ""
        scheme + "://" + config.host + text
    }

    override val home: String get() = "/"

    private fun urlOf(path: String): String {
        val clean = NbRemote.normalize(path)
        val prefix = if (base == "/") "" else base
        val full = if (clean == "/") {
            if (prefix.isEmpty()) "/" else prefix
        } else {
            prefix + clean
        }
        return origin + full
    }

    private fun builder(url: String): Request.Builder {
        val builder = Request.Builder().url(url)
        if (config.user.isNotEmpty()) {
            builder.header("Authorization", Credentials.basic(config.user, config.pass))
        }
        builder.header("User-Agent", "NobodyVPN-WebDAV")
        return builder
    }

    override fun list(path: String): List<Entry> {
        val target = NbRemote.normalize(path)
        val body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<d:propfind xmlns:d=\"DAV:\"><d:prop>" +
            "<d:resourcetype/><d:getcontentlength/><d:getlastmodified/>" +
            "</d:prop></d:propfind>"
        val request = builder(urlOf(target))
            .method("PROPFIND", body.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .header("Depth", "1")
            .build()
        return NbHttp.api.newCall(request).execute().use { response ->
            if (response.code == 401) throw NbRemote.Error("用户名或密码不正确")
            if (!response.isSuccessful) throw NbRemote.Error("服务器返回 " + response.code)
            val text = response.body?.string().orEmpty()
            val entries = parse(text, target)
            NbRemote.sort(entries)
        }
    }

    private fun parse(text: String, path: String): List<Entry> {
        val out = ArrayList<Entry>()
        val parser = Xml.newPullParser()
        parser.setInput(text.reader())
        var event = parser.eventType
        var inResponse = false
        var field = ""
        var href = ""
        var size = 0L
        var time = 0L
        var collection = false
        val self = decodePath(urlOf(path).trimEnd('/'))
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.lowercase().substringAfter(':')
                    if (name == "response") {
                        inResponse = true
                        field = ""
                        href = ""
                        size = 0L
                        time = 0L
                        collection = false
                    } else if (inResponse) {
                        if (name == "collection") {
                            collection = true
                        } else {
                            field = name
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inResponse) {
                        val text2 = parser.text.orEmpty()
                        when (field) {
                            "href" -> href += text2.trim()
                            "getcontentlength" -> size = text2.trim().toLongOrNull() ?: size
                            "getlastmodified" -> time = parseTime(text2.trim())
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name.lowercase().substringAfter(':')
                    if (name == "response") {
                        inResponse = false
                        val trimmed = href.trim().trimEnd('/')
                        if (trimmed.isNotEmpty() && trimmed != self) {
                            val entry = entryOf(trimmed, size, time, collection)
                            if (entry != null) out.add(entry)
                        }
                        href = ""
                    } else if (inResponse && name != "collection") {
                        field = ""
                    }
                }
            }
            event = parser.next()
        }
        return out
    }

    private fun entryOf(href: String, size: Long, time: Long, collection: Boolean): Entry? {
        var path = href
        if (path.startsWith(origin)) path = path.substring(origin.length)
        path = decodePath(path)
        val clean = NbRemote.normalize(path)
        val name = NbRemote.nameOf(clean)
        if (name.isEmpty()) return null
        val basePath = if (base == "/") "/" else base
        val relative = if (clean.startsWith(basePath)) {
            val rest = clean.substring(basePath.length)
            if (rest.isEmpty()) "/" else rest
        } else {
            clean
        }
        return Entry(name, relative, collection, size, time)
    }

    private fun decodePath(text: String): String =
        runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text)

    private fun parseTime(text: String): Long {
        if (text.isEmpty()) return 0L
        return runCatching {
            val format = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
            format.parse(text)?.time ?: 0L
        }.getOrDefault(0L)
    }

    override fun download(path: String, target: File, onProgress: (Long, Long) -> Unit) {
        val request = builder(urlOf(path)).get().build()
        NbHttp.download.newCall(request).execute().use { response ->
            if (response.code == 401) throw NbRemote.Error("用户名或密码不正确")
            if (!response.isSuccessful) throw NbRemote.Error("服务器返回 " + response.code)
            val body = response.body ?: throw NbRemote.Error("没有响应内容")
            val total = body.contentLength()
            target.parentFile?.mkdirs()
            body.byteStream().use { source ->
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
    }

    override fun upload(file: File, path: String, onProgress: (Long, Long) -> Unit) {
        val request = builder(urlOf(path)).put(file.asRequestBody(null)).build()
        NbHttp.download.newCall(request).execute().use { response ->
            if (response.code == 401) throw NbRemote.Error("用户名或密码不正确")
            if (!response.isSuccessful) throw NbRemote.Error("服务器返回 " + response.code)
            onProgress(file.length(), file.length())
        }
    }

    override fun mkdir(path: String) {
        val request = builder(urlOf(path)).method("MKCOL", null).build()
        NbHttp.api.newCall(request).execute().use { response ->
            if (response.code == 405) return
            if (response.code == 401) throw NbRemote.Error("用户名或密码不正确")
            if (!response.isSuccessful) throw NbRemote.Error("创建目录失败：服务器返回 " + response.code)
        }
    }

    override fun delete(path: String, folder: Boolean) {
        val request = builder(urlOf(path)).delete().build()
        NbHttp.api.newCall(request).execute().use { response ->
            if (response.code == 401) throw NbRemote.Error("用户名或密码不正确")
            if (!response.isSuccessful) throw NbRemote.Error("删除失败：服务器返回 " + response.code)
        }
    }

    override fun rename(from: String, to: String) {
        val request = builder(urlOf(from))
            .method("MOVE", null)
            .header("Destination", urlOf(to))
            .header("Overwrite", "T")
            .build()
        NbHttp.api.newCall(request).execute().use { response ->
            if (response.code == 401) throw NbRemote.Error("用户名或密码不正确")
            if (!response.isSuccessful) throw NbRemote.Error("重命名失败：服务器返回 " + response.code)
        }
    }

    override fun close() = Unit
}
