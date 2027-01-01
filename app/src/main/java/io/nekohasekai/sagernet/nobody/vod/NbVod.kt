package io.nekohasekai.sagernet.nobody.vod

import io.nekohasekai.sagernet.nobody.core.NbHttp

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

object NbVod {

    private const val UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    data class Source(val name: String, val api: String)

    data class Item(
        val sourceName: String,
        val api: String,
        val id: String,
        val name: String,
        val remarks: String,
        val year: String,
        val area: String,
        val typeName: String,
        val pic: String,
    )

    data class Episode(val name: String, val url: String)

    data class PlaySource(val name: String, val episodes: List<Episode>)

    data class Detail(
        val sourceName: String,
        val api: String,
        val id: String,
        val name: String,
        val pic: String,
        val intro: String,
        val remarks: String,
        val year: String,
        val area: String,
        val typeName: String,
        val director: String,
        val actors: String,
        val plays: List<PlaySource>,
        val missing: String,
    )

    private const val KEY_CUSTOM = "vod_custom_sources"

    private fun prefs(context: Context) = context.getSharedPreferences("nb_vod", Context.MODE_PRIVATE)

    fun bundled(context: Context): List<Source> = runCatching {
        val text = context.assets.open("vod/sources.json").bufferedReader().use { it.readText() }
        val arr = JSONObject(text).optJSONArray("sources") ?: return emptyList()
        val list = ArrayList<Source>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name")
            val api = item.optString("api")
            if (name.isBlank() || api.isBlank()) continue
            list.add(Source(name, api))
        }
        list
    }.getOrElse { emptyList() }

    fun custom(context: Context): List<Source> {
        val raw = prefs(context).getString(KEY_CUSTOM, "") ?: ""
        if (raw.isBlank()) return emptyList()
        val list = ArrayList<Source>()
        for (line in raw.split("\n")) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val sep = trimmed.indexOf('|')
            if (sep <= 0) {
                list.add(Source(hostOf(trimmed), trimmed))
            } else {
                list.add(Source(trimmed.substring(0, sep).trim(), trimmed.substring(sep + 1).trim()))
            }
        }
        return list.filter { it.api.startsWith("http") }
    }

    fun addCustom(context: Context, name: String, api: String): Boolean {
        val target = api.trim()
        if (!target.startsWith("http")) return false
        val exists = (bundled(context) + custom(context)).any { it.api == target }
        if (exists) return false
        val label = if (name.isBlank()) hostOf(target) else name.trim()
        val raw = prefs(context).getString(KEY_CUSTOM, "") ?: ""
        val next = if (raw.isBlank()) label + "|" + target else raw + "\n" + label + "|" + target
        prefs(context).edit().putString(KEY_CUSTOM, next).apply()
        return true
    }

    fun removeCustom(context: Context, api: String) {
        val keep = custom(context).filter { it.api != api }
        val raw = keep.joinToString("\n") { it.name + "|" + it.api }
        prefs(context).edit().putString(KEY_CUSTOM, raw).apply()
    }

    fun sources(context: Context): List<Source> = NbVodOnline.merged(context)

    private fun hostOf(url: String): String = runCatching {
        val host = java.net.URI(url).host ?: url
        host.removePrefix("www.")
    }.getOrElse { url }

    private fun request(url: String, timeout: Int): String {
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

    suspend fun search(keyword: String, sources: List<Source>, timeout: Int = 12): List<Item> = coroutineScope {
        val jobs = sources.map { source -> async(Dispatchers.IO) { searchOne(source, keyword, timeout) } }
        jobs.awaitAll().flatten()
    }

    private fun searchOne(source: Source, keyword: String, timeout: Int): List<Item> {
        val url = source.api.trimEnd('/') + "?ac=detail&wd=" + URLEncoder.encode(keyword, "UTF-8")
        val body = runCatching { request(url, timeout) }.getOrElse { return emptyList() }
        val list = runCatching { JSONObject(body).optJSONArray("list") }.getOrNull() ?: return emptyList()
        val out = ArrayList<Item>()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val id = item.optString("vod_id")
            val name = item.optString("vod_name")
            if (id.isBlank() || name.isBlank()) continue
            out.add(
                Item(
                    sourceName = source.name,
                    api = source.api,
                    id = id,
                    name = name,
                    remarks = item.optString("vod_remarks"),
                    year = item.optString("vod_year"),
                    area = item.optString("vod_area"),
                    typeName = item.optString("type_name"),
                    pic = item.optString("vod_pic"),
                ),
            )
        }
        return out
    }

    suspend fun detail(item: Item, timeout: Int = 15): Detail = withDetail(item, timeout)

    private suspend fun withDetail(item: Item, timeout: Int): Detail = coroutineScope {
        async(Dispatchers.IO) {
            val url = item.api.trimEnd('/') + "?ac=detail&ids=" + URLEncoder.encode(item.id, "UTF-8")
            val body = request(url, timeout)
            val root = JSONObject(body)
            val list = root.optJSONArray("list") ?: throw IllegalStateException("接口没有返回详情数据")
            val vod = list.optJSONObject(0) ?: throw IllegalStateException("这一条已被源站删除")
            val raw = vod.optString("vod_play_url")
            val from = vod.optString("vod_play_from").split("\$\$\$")
            val plays = parsePlays(raw, from)
            Detail(
                sourceName = item.sourceName,
                api = item.api,
                id = item.id,
                name = vod.optString("vod_name", item.name),
                pic = vod.optString("vod_pic", item.pic),
                intro = clean(vod.optString("vod_content")),
                remarks = vod.optString("vod_remarks", item.remarks),
                year = vod.optString("vod_year", item.year),
                area = vod.optString("vod_area", item.area),
                typeName = vod.optString("type_name", item.typeName),
                director = clean(vod.optString("vod_director")),
                actors = clean(vod.optString("vod_actor")).take(200),
                plays = plays,
                missing = if (plays.isEmpty()) "这个源没有给出可直连的播放地址（多半是只放了网页分享页），可以换别的源再试" else "",
            )
        }.await()
    }

    private fun parsePlays(raw: String, from: List<String>): List<PlaySource> {
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<PlaySource>()
        val groups = raw.split("\$\$\$")
        for (index in groups.indices) {
            val group = groups[index]
            if (group.isBlank()) continue
            val episodes = ArrayList<Episode>()
            for (line in group.split("#")) {
                val entry = line.trim()
                if (entry.isEmpty()) continue
                val sep = entry.indexOf('$')
                if (sep <= 0) continue
                val name = entry.substring(0, sep).trim()
                val link = entry.substring(sep + 1).trim()
                if (!link.startsWith("http")) continue
                episodes.add(Episode(if (name.isBlank()) "第 " + (episodes.size + 1) + " 集" else name, link))
            }
            if (episodes.isEmpty()) continue
            val label = from.getOrNull(index)?.trim()?.takeIf { it.isNotEmpty() }
            out.add(PlaySource(if (label == null) "线路 " + (out.size + 1) else label, episodes))
        }
        return out
    }

    fun playable(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains(".flv") || lower.contains(".mkv")
    }

    private fun clean(text: String): String {
        if (text.isBlank()) return ""
        val noTag = text.replace(Regex("<[^>]+>"), " ")
        return noTag.replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
