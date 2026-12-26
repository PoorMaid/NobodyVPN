package io.nekohasekai.sagernet.nobody.browser

import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object BrowserSync {

    private const val API = "https://api.github.com"
    private const val FILE = "nobody-browser-backup.zip"

    class SyncException(message: String) : Exception(message)

    private fun open(path: String, method: String, token: String): HttpURLConnection {
        val connection = URL(API + path).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 20000
        connection.readTimeout = 30000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("Authorization", "Bearer " + token)
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        connection.setRequestProperty("User-Agent", "NobodyVPN-Browser")
        return connection
    }

    private fun read(connection: HttpURLConnection): String {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) {
            val message = runCatching { JSONObject(body).optString("message") }.getOrNull()
            throw SyncException("GitHub 返回 $code" + if (message.isNullOrBlank()) "" else "：$message")
        }
        return body
    }

    fun login(token: String): String {
        if (token.isBlank()) throw SyncException("请先填写 GitHub 令牌")
        val connection = open("/user", "GET", token)
        val body = read(connection)
        return JSONObject(body).optString("login")
    }

    fun ensureRepo(token: String, name: String): String {
        val login = login(token)
        val check = open("/repos/$login/$name", "GET", token)
        val code = check.responseCode
        if (code == 200) return login
        if (code != 404) {
            read(check)
            return login
        }
        val create = open("/user/repos", "POST", token)
        create.doOutput = true
        create.setRequestProperty("Content-Type", "application/json")
        val payload = JSONObject()
            .put("name", name)
            .put("private", true)
            .put("description", "NobodyVPN 浏览器数据备份（自动创建）")
            .put("auto_init", false)
            .toString()
        create.outputStream.use { it.write(payload.toByteArray()) }
        read(create)
        return login
    }

    private fun remoteSha(token: String, owner: String, repo: String): String? {
        val connection = open("/repos/$owner/$repo/contents/$FILE", "GET", token)
        if (connection.responseCode == 404) return null
        val body = read(connection)
        return JSONObject(body).optString("sha").takeIf { it.isNotBlank() }
    }

    fun upload(token: String, repo: String, zip: File): Int {
        if (zip.length() > BrowserLimits.SYNC_PAYLOAD) {
            throw SyncException("备份包超过 " + (BrowserLimits.SYNC_PAYLOAD / 1024 / 1024) + " MB，建议在「同步内容」里关掉网页缓存后重试")
        }
        val owner = ensureRepo(token, repo)
        val sha = remoteSha(token, owner, repo)
        val content = Base64.encodeToString(zip.readBytes(), Base64.NO_WRAP)
        val connection = open("/repos/$owner/$repo/contents/$FILE", "PUT", token)
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        val payload = JSONObject()
            .put("message", "backup " + System.currentTimeMillis())
            .put("content", content)
        if (!sha.isNullOrBlank()) payload.put("sha", sha)
        connection.outputStream.use { it.write(payload.toString().toByteArray()) }
        read(connection)
        return zip.length().toInt()
    }

    fun download(token: String, repo: String, target: File): File {
        val owner = login(token)
        val connection = open("/repos/$owner/$repo/contents/$FILE", "GET", token)
        if (connection.responseCode == 404) throw SyncException("云端还没有备份文件")
        val body = read(connection)
        val json = JSONObject(body)
        val size = json.optLong("size", 0L)
        if (size > BrowserLimits.SYNC_PAYLOAD) throw SyncException("云端备份过大，无法在本机安全还原")
        val content = json.optString("content").replace("\n", "")
        if (content.isBlank()) throw SyncException("云端备份为空")
        val bytes = Base64.decode(content, Base64.DEFAULT)
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
        return target
    }
}
