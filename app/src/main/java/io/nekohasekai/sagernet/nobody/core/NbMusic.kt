package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.nobody.browser.BrowserMedia
import org.json.JSONObject

object NbMusic {

    data class Song(
        val rid: String,
        val name: String,
        val artist: String,
        val album: String,
        val duration: Int,
    ) {
        val subtitle: String get() = if (artist.isBlank()) album else artist + (if (album.isBlank()) "" else " · " + album)
    }

    data class Chart(val id: String, val name: String)

    data class Line(val timeMs: Long, val text: String)

    val charts: List<Chart> = listOf(
        Chart("16", "热歌榜"),
        Chart("17", "新歌榜"),
        Chart("93", "飙升榜"),
    )

    private const val SEARCH = "https://search.kuwo.cn/r.s?all=%s&ft=music&itemset=web_2013&client=kt&pn=0&rn=%d&rformat=json&encoding=utf8"
    private const val CHART = "https://kbangserver.kuwo.cn/ksong.s?from=pc&fmt=json&pn=0&rn=%d&type=bang&data=content&id=%s&show_copyright_off=1&pcmp4=1&isbang=1"
    private const val RESOLVE = "https://antiserver.kuwo.cn/anti.s?type=convert_url&format=mp3&response=url&rid=MUSIC_%s"
    private const val LYRIC = "https://www.kuwo.cn/openapi/v1/www/lyric/getlyric?musicId=%s&httpsStatus=1"

    fun search(keyword: String, limit: Int = 30): Pair<Boolean, String> {
        val key = keyword.trim()
        if (key.isEmpty()) return false to "请输入歌名、歌手或专辑"
        val url = String.format(SEARCH, java.net.URLEncoder.encode(key, "UTF-8"), limit)
        val text = runCatching { BrowserMedia.fetchText(url, 15000) }.getOrElse {
            return false to "搜索失败：" + (it.message ?: it.javaClass.simpleName)
        }
        val songs = parseAbslist(text)
        lastResult = songs
        if (songs.isEmpty()) return false to "没有搜到结果，换一个关键词再试"
        return true to "找到 " + songs.size + " 首"
    }

    private var lastResult: List<Song> = emptyList()

    fun results(): List<Song> = lastResult

    fun loadChart(id: String, limit: Int = 50): Pair<Boolean, String> {
        val url = String.format(CHART, limit, id)
        val text = runCatching { BrowserMedia.fetchText(url, 15000) }.getOrElse {
            return false to "榜单加载失败：" + (it.message ?: it.javaClass.simpleName)
        }
        val songs = parseChart(text)
        lastResult = songs
        if (songs.isEmpty()) return false to "这个榜单暂时没有返回内容"
        return true to "已加载 " + songs.size + " 首"
    }

    fun resolve(rid: String): Pair<String, String> {
        val text = runCatching { BrowserMedia.fetchText(String.format(RESOLVE, rid), 15000) }.getOrElse {
            return "" to ("解析播放地址失败：" + (it.message ?: it.javaClass.simpleName))
        }
        val trimmed = text.trim()
        if (trimmed.startsWith("http")) return trimmed to ""
        return "" to "这首暂时拿不到可播放地址，可能已下架或有版权限制"
    }

    fun lyric(rid: String): List<Line> {
        val text = runCatching { BrowserMedia.fetchText(String.format(LYRIC, rid), 12000) }.getOrNull() ?: return emptyList()
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val data = json.optJSONObject("data") ?: return emptyList()
        val list = data.optJSONArray("lrclist") ?: return emptyList()
        val lines = ArrayList<Line>()
        for (index in 0 until list.length()) {
            val item = list.optJSONObject(index) ?: continue
            val raw = item.optString("time").toDoubleOrNull() ?: continue
            val text2 = item.optString("lineLyric").trim()
            if (text2.isEmpty()) continue
            lines.add(Line((raw * 1000).toLong(), text2))
        }
        return lines
    }

    private fun parseAbslist(text: String): List<Song> {
        val marker = "'abslist':["
        val start = text.indexOf(marker)
        if (start < 0) return emptyList()
        val body = text.substring(start + marker.length)
        val chunks = body.split("},{")
        val out = ArrayList<Song>()
        val seen = HashSet<String>()
        for (chunk in chunks) {
            val rid = field(chunk, "MUSICRID").removePrefix("MUSIC_")
            if (rid.isEmpty() || !seen.add(rid)) continue
            val name = field(chunk, "NAME")
            if (name.isEmpty()) continue
            out.add(
                Song(
                    rid,
                    name,
                    field(chunk, "ARTIST"),
                    field(chunk, "ALBUM"),
                    field(chunk, "DURATION").toIntOrNull() ?: 0,
                )
            )
        }
        return out
    }

    private fun parseChart(text: String): List<Song> {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val list = json.optJSONArray("musiclist") ?: return emptyList()
        val out = ArrayList<Song>()
        val seen = HashSet<String>()
        for (index in 0 until list.length()) {
            val item = list.optJSONObject(index) ?: continue
            val rid = item.optString("id")
            if (rid.isEmpty() || !seen.add(rid)) continue
            val name = item.optString("name")
            if (name.isEmpty()) continue
            out.add(
                Song(
                    rid,
                    name,
                    item.optString("artist"),
                    item.optString("album"),
                    item.optString("duration").toIntOrNull() ?: 0,
                )
            )
        }
        return out
    }

    private fun field(chunk: String, key: String): String {
        val head = "'" + key + "':'"
        val start = chunk.indexOf(head)
        if (start < 0) return ""
        val from = start + head.length
        val end = chunk.indexOf("'", from)
        if (end < 0) return ""
        return clean(chunk.substring(from, end))
    }

    private fun clean(raw: String): String {
        var text = raw
        var guard = 0
        while (text.contains("\\\\") && guard < 6) {
            text = text.replace("\\\\", "\\")
            guard += 1
        }
        text = text.replace("\\u0026", "&").replace("&nbsp;", " ")
        val regex = Regex("\\\\u([0-9a-fA-F]{4})")
        text = regex.replace(text) { match ->
            runCatching { match.groupValues[1].toInt(16).toChar().toString() }.getOrDefault("")
        }
        return text.trim()
    }

    fun formatDuration(seconds: Int): String {
        if (seconds <= 0) return "--:--"
        val minute = seconds / 60
        val second = seconds % 60
        return String.format(java.util.Locale.US, "%d:%02d", minute, second)
    }
}
