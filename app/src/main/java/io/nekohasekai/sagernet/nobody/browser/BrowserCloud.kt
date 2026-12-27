package io.nekohasekai.sagernet.nobody.browser

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BrowserCloud {

    private const val API = "https://api.github.com"
    private const val DIR = "backups"
    private const val PREFIX = "nobody-"

    const val DEFAULT_REPO = "nobody-browser-backup"

    private const val LIMIT_DOWNLOAD = 32L * 1024 * 1024
    const val KEEP_MIN = 2
    const val KEEP_MAX = 20

    class CloudException(message: String) : Exception(message)

    data class Account(
        val login: String,
        val name: String,
        val avatar: String,
        val repo: String,
        val repoSize: Long,
    )

    data class Remote(
        val name: String,
        val path: String,
        val size: Long,
        val sha: String,
        val at: Long,
    )

    private fun open(path: String, method: String, token: String): HttpURLConnection {
        val connection = URL(API + path).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 20000
        connection.readTimeout = 40000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("Authorization", "Bearer " + token)
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        connection.setRequestProperty("User-Agent", "NobodyVPN")
        return connection
    }

    private fun send(connection: HttpURLConnection, body: String?): String {
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) {
            val message = runCatching { JSONObject(text).optString("message") }.getOrNull()
            throw CloudException(hint(code, message))
        }
        return text
    }

    private fun sendStream(connection: HttpURLConnection, body: (java.io.OutputStream) -> Unit): String {
        connection.doOutput = true
        connection.setChunkedStreamingMode(64 * 1024)
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { output -> body(output) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) {
            val message = runCatching { JSONObject(text).optString("message") }.getOrNull()
            throw CloudException(hint(code, message))
        }
        return text
    }

    private fun hint(code: Int, message: String?): String = when (code) {
        401 -> "令牌无效或已过期，请重新生成"
        403 -> "权限不足或触发频率限制，请确认令牌勾选了 repo 权限"
        404 -> "仓库或文件不存在"
        409 -> "云端仓库状态冲突，请稍后重试"
        422 -> "云端拒绝该操作，请检查仓库名是否合法"
        else -> "GitHub 返回 $code" + if (message.isNullOrBlank()) "" else "：" + message
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun encodePath(path: String): String = path.split("/").joinToString("/") { encode(it) }

    fun account(token: String): Account {
        if (token.isBlank()) throw CloudException("请先填写 GitHub 访问令牌")
        val body = send(open("/user", "GET", token), null)
        val json = JSONObject(body)
        val login = json.optString("login")
        if (login.isBlank()) throw CloudException("无法读取账号信息")
        return Account(
            login = login,
            name = json.optString("name").ifBlank { login },
            avatar = json.optString("avatar_url"),
            repo = DIR,
            repoSize = 0L,
        )
    }

    fun repoState(token: String, repo: String): Account {
        val base = account(token)
        val name = repo.trim().ifBlank { DEFAULT_REPO }
        val check = open("/repos/" + base.login + "/" + name, "GET", token)
        val code = check.responseCode
        var size = 0L
        if (code == 200) {
            val json = JSONObject(send(check, null))
            size = json.optLong("size", 0L) * 1024L
        } else if (code == 404) {
            val create = open("/user/repos", "POST", token)
            val payload = JSONObject()
                .put("name", name)
                .put("private", true)
                .put("description", "NobodyVPN 数据备份")
                .put("auto_init", true)
            send(create, payload.toString())
        } else {
            send(check, null)
        }
        return Account(base.login, base.name, base.avatar, name, size)
    }

    private fun pathOf(repo: String, login: String): String = "/repos/" + login + "/" + repo

    fun list(token: String, repo: String): List<Remote> {
        val login = account(token).login
        val name = repo.trim().ifBlank { DEFAULT_REPO }
        val connection = open(pathOf(name, login) + "/contents/" + DIR, "GET", token)
        if (connection.responseCode == 404) return emptyList()
        val body = send(connection, null)
        val array = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Remote>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            if (item.optString("type") != "file") continue
            val fileName = item.optString("name")
            if (!fileName.endsWith(".zip")) continue
            out.add(
                Remote(
                    name = fileName,
                    path = item.optString("path"),
                    size = item.optLong("size", 0L),
                    sha = item.optString("sha"),
                    at = timeOf(fileName),
                )
            )
        }
        return out.sortedByDescending { it.at }
    }

    fun timeOf(fileName: String): Long {
        val raw = fileName.removePrefix(PREFIX).removeSuffix(".zip")
        val pattern = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
        return runCatching { pattern.parse(raw)?.time ?: 0L }.getOrElse { 0L }
    }

    fun stamp(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

    fun upload(token: String, repo: String, zip: File, keep: Int): Remote {
        if (!zip.exists() || zip.length() <= 0L) throw CloudException("备份文件为空")
        if (zip.length() > BrowserLimits.SYNC_PAYLOAD) {
            throw CloudException(
                "备份包超过 " + (BrowserLimits.SYNC_PAYLOAD / 1024 / 1024) + " MB，请在同步内容里关闭网页缓存后重试"
            )
        }
        val state = repoState(token, repo)
        val fileName = PREFIX + stamp() + ".zip"
        val encoded = File(zip.parentFile, zip.name + ".b64")
        runCatching {
            encoded.outputStream().buffered().use { raw ->
                android.util.Base64OutputStream(raw, Base64.NO_WRAP).use { encoder ->
                    zip.inputStream().buffered().use { it.copyTo(encoder) }
                }
            }
        }.onFailure {
            encoded.delete()
            throw CloudException("备份文件编码失败")
        }
        val connection = open(pathOf(state.repo, state.login) + "/contents/" + DIR + "/" + encode(fileName), "PUT", token)
        runCatching {
            sendStream(connection) { output ->
                output.write(("{\"message\":\"backup " + fileName + "\",\"content\":\"").toByteArray())
                encoded.inputStream().buffered().use { it.copyTo(output) }
                output.write("\"}".toByteArray())
            }
        }.onFailure {
            encoded.delete()
            throw it
        }
        encoded.delete()
        prune(token, state.repo, keep)
        return Remote(fileName, DIR + "/" + fileName, zip.length(), "", System.currentTimeMillis())
    }

    fun download(token: String, repo: String, item: Remote, target: File): File {
        val login = account(token).login
        val name = repo.trim().ifBlank { DEFAULT_REPO }
        val connection = open(pathOf(name, login) + "/contents/" + encodePath(item.path), "GET", token)
        val body = send(connection, null)
        val json = JSONObject(body)
        if (json.optLong("size", 0L) > LIMIT_DOWNLOAD) {
            throw CloudException("云端备份超过 " + (LIMIT_DOWNLOAD / 1024 / 1024) + " MB，无法在本机安全还原")
        }
        val content = json.optString("content").replace("\n", "")
        if (content.isBlank()) throw CloudException("云端备份内容为空")
        val bytes = Base64.decode(content, Base64.DEFAULT)
        if (bytes.isEmpty()) throw CloudException("云端备份内容为空")
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
        return target
    }

    fun delete(token: String, repo: String, item: Remote) {
        val login = account(token).login
        val name = repo.trim().ifBlank { DEFAULT_REPO }
        val connection = open(pathOf(name, login) + "/contents/" + encodePath(item.path), "DELETE", token)
        val payload = JSONObject()
            .put("message", "delete " + item.name)
            .put("sha", item.sha)
        send(connection, payload.toString())
    }

    fun prune(token: String, repo: String, keep: Int) {
        val limit = keep.coerceIn(KEEP_MIN, KEEP_MAX)
        val items = list(token, repo)
        if (items.size <= limit) return
        for (item in items.drop(limit)) {
            runCatching { delete(token, repo, item) }
        }
    }

    fun sizeText(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024 && index < units.size - 1) {
            value /= 1024
            index++
        }
        return if (index == 0) bytes.toString() + " B" else String.format(Locale.getDefault(), "%.1f %s", value, units[index])
    }

    fun timeText(at: Long): String {
        if (at <= 0L) return "未知时间"
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(at))
    }
}