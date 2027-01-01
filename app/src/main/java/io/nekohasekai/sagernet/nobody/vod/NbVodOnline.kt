package io.nekohasekai.sagernet.nobody.vod

import android.content.Context
import io.nekohasekai.sagernet.nobody.core.NbHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

object NbVodOnline {

    const val REMOTE = "https://poormaid.github.io/NobodyVPN/data/vod-sources.json"

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    private fun prefs(context: Context) =
        context.getSharedPreferences("nb_vod_online", Context.MODE_PRIVATE)

    fun updatedAt(context: Context): Long = prefs(context).getLong("at", 0L)

    fun stamp(context: Context): String {
        val at = updatedAt(context)
        if (at <= 0L) return "从未更新，当前使用内置清单"
        val text = runCatching {
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA)
                .format(java.util.Date(at))
        }.getOrNull() ?: "未知"
        val minutes = ((System.currentTimeMillis() - at) / 60000L).toInt()
        val ago = when {
            minutes < 1 -> "刚刚"
            minutes < 60 -> minutes.toString() + " 分钟前"
            minutes < 1440 -> (minutes / 60).toString() + " 小时前"
            else -> (minutes / 1440).toString() + " 天前"
        }
        return text + "（" + ago + "）"
    }

    fun online(context: Context): List<NbVod.Source> = parse(prefs(context).getString("body", "") ?: "")

    fun parse(text: String): List<NbVod.Source> {
        if (text.isBlank()) return emptyList()
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("sources") ?: return emptyList()
        val list = ArrayList<NbVod.Source>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name").trim()
            val api = item.optString("api").trim()
            if (name.isEmpty() || !api.startsWith("http")) continue
            list.add(NbVod.Source(name, api))
        }
        return list
    }

    fun merged(context: Context): List<NbVod.Source> {
        val out = ArrayList<NbVod.Source>()
        val seen = HashSet<String>()
        for (source in NbVod.bundled(context) + online(context) + NbVod.custom(context)) {
            val key = source.api.trimEnd('/')
            if (!seen.add(key)) continue
            out.add(source)
        }
        return out
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    data class Refresh(val ok: Boolean, val count: Int, val message: String)

    suspend fun refresh(context: Context, url: String = REMOTE): Refresh = withContext(Dispatchers.IO) {
        val text = runCatching { fetch(url, 15) }.getOrElse {
            return@withContext Refresh(false, 0, "清单下载失败：" + reason(it))
        }
        val list = parse(text)
        if (list.isEmpty()) {
            return@withContext Refresh(false, 0, "清单格式不正确，没有解析到任何源")
        }
        prefs(context).edit()
            .putString("body", text)
            .putLong("at", System.currentTimeMillis())
            .apply()
        Refresh(true, list.size, "清单已更新，共 " + list.size + " 个源")
    }

    data class Health(
        val name: String,
        val api: String,
        val ok: Boolean,
        val latency: Int,
        val message: String,
        val count: Int,
    )

    suspend fun probe(source: NbVod.Source, keyword: String = ""): Health = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val base = source.api.trimEnd('/')
        val url = if (keyword.isBlank()) {
            base + "?ac=list"
        } else {
            base + "?ac=detail&wd=" + URLEncoder.encode(keyword, "UTF-8")
        }
        val result = runCatching {
            val body = fetch(url, 12)
            val latency = (System.currentTimeMillis() - started).toInt()
            val root = JSONObject(body)
            val list = root.optJSONArray("list")
            val count = list?.length() ?: 0
            if (count == 0 && root.optJSONArray("class") == null) {
                Health(source.name, source.api, false, latency, "接口通了但没有返回影片数据", 0)
            } else {
                Health(source.name, source.api, true, latency, "可用", count)
            }
        }
        result.getOrElse {
            Health(source.name, source.api, false, (System.currentTimeMillis() - started).toInt(), reason(it), 0)
        }
    }

    suspend fun probeAll(sources: List<NbVod.Source>): List<Health> = coroutineScope {
        sources.map { source -> async(Dispatchers.IO) { probe(source) } }.awaitAll()
    }

    private fun reason(error: Throwable): String {
        val name = error.javaClass.simpleName
        val message = error.message ?: ""
        return when {
            message.contains("Unable to resolve host") || message.contains("UnknownHost") -> "域名解析失败，可能被网络拦截"
            message.contains("timeout", true) || name.contains("Timeout") -> "连接超时，源站响应太慢或不可达"
            message.contains("SSL", true) || message.contains("certificate", true) -> "证书校验失败"
            name == "ConnectException" -> "连不上源站"
            message.isNotEmpty() -> message.take(120)
            else -> name
        }
    }

    private fun fetch(url: String, timeout: Int): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "application/json, text/plain, */*")
            .build()
        NbHttp.of(9, timeout.toLong(), 15).newCall(request).execute().use { response ->
            val body = response.body?.string() ?: throw IllegalStateException("响应为空")
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP " + response.code + "：" + body.take(120))
            }
            return body
        }
    }
}
