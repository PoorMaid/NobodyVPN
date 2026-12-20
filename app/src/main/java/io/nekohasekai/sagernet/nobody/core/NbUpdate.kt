package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.ktx.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object NbUpdate {

    private const val API = "https://api.github.com/repos/PoorMaid/NobodyVPN/releases/latest"

    data class Latest(val version: String, val url: String, val notes: String?)

    suspend fun check(): Latest? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "NobodyVPN/" + BuildConfig.VERSION_NAME)
            }
            if (conn.responseCode != 200) return@withContext null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim().removePrefix("v")
            if (tag.isEmpty()) return@withContext null
            Latest(
                version = tag.substringBefore("-"),
                url = json.optString("html_url", ""),
                notes = json.optString("name", null),
            )
        } catch (e: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun isNewer(latest: String, current: String = BuildConfig.VERSION_NAME): Boolean {
        val a = latest.split('.').map { it.toIntOrNull() ?: 0 }
        val b = current.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun currentVersion(): String = BuildConfig.VERSION_NAME

    fun appLabel(): String = app.packageName
}
