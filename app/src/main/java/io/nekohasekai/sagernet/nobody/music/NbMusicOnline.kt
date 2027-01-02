package io.nekohasekai.sagernet.nobody.music

import android.content.Context
import io.nekohasekai.sagernet.nobody.core.NbHttp
import org.json.JSONObject

object NbMusicOnline {

    const val REMOTE = "https://poormaid.github.io/NobodyVPN/data/music-sources.json"

    private const val PREF = "nb_music_online"

    data class Apply(val ok: Boolean, val count: Int, val reason: String)

    private fun prefs(context: Context) = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun cached(context: Context): String = prefs(context).getString("body", "") ?: ""

    fun updatedAt(context: Context): Long = prefs(context).getLong("at", 0L)

    fun stamp(context: Context): String {
        val at = updatedAt(context)
        if (at <= 0L) return "从未更新，当前使用内置音源"
        return runCatching {
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA)
                .format(java.util.Date(at))
        }.getOrNull() ?: "未知"
    }

    fun parse(text: String): List<MusicSource> {
        if (text.isBlank()) return emptyList()
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val array = root.optJSONArray("sources") ?: return emptyList()
        val out = ArrayList<MusicSource>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id").trim()
            if (id.isBlank()) continue
            val kind = item.optString("kind").ifBlank { NbMusicStore.KIND_KUWO }
            out.add(
                MusicSource(
                    id = id,
                    name = item.optString("name").ifBlank { id },
                    kind = kind,
                    enabled = item.optBoolean("enabled", true),
                    searchUrl = item.optString("search"),
                    listPath = item.optString("list"),
                    nameKey = item.optString("name_key", "name"),
                    artistKey = item.optString("artist_key", "artist"),
                    albumKey = item.optString("album_key", "album"),
                    urlKey = item.optString("url_key", "url"),
                    durationKey = item.optString("duration_key", "duration"),
                    coverKey = item.optString("cover_key", "cover"),
                    engine = item.optString("source"),
                )
            )
        }
        return out
    }

    fun extras(context: Context, existing: List<MusicSource>): List<MusicSource> {
        val known = existing.map { it.id }.toSet()
        return parse(cached(context)).filter { it.id !in known }
    }

    fun count(context: Context): Int = parse(cached(context)).size

    fun refresh(context: Context): Apply {
        val request = runCatching {
            okhttp3.Request.Builder().url(REMOTE)
                .header("User-Agent", "NobodyVPN")
                .build()
        }.getOrNull() ?: return Apply(false, 0, "在线音源地址无效")
        val response = runCatching {
            NbHttp.of(8, 10).newCall(request).execute()
        }.getOrElse { error ->
            val reason = when (error) {
                is java.net.UnknownHostException -> "域名解析失败，网络可能被劫持"
                is java.net.SocketTimeoutException -> "连接超时，稍后重试"
                is javax.net.ssl.SSLException -> "证书校验失败，网络可能被劫持"
                else -> "网络读取失败：" + (error.message ?: error.javaClass.simpleName)
            }
            return Apply(false, 0, reason)
        }
        response.use {
            if (!it.isSuccessful) return Apply(false, 0, "服务器返回 HTTP " + it.code)
            val body = runCatching { it.body?.string() }.getOrNull() ?: ""
            if (body.isBlank()) return Apply(false, 0, "服务器返回内容为空")
            val parsed = parse(body)
            if (parsed.isEmpty()) return Apply(false, 0, "在线音源格式不对，已保留原有音源")
            prefs(context).edit().putString("body", body).putLong("at", System.currentTimeMillis()).apply()
            return Apply(true, parsed.size, "")
        }
    }

    fun clear(context: Context) {
        prefs(context).edit().remove("body").remove("at").apply()
    }
}
