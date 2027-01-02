package io.nekohasekai.sagernet.nobody.music

import io.nekohasekai.sagernet.nobody.core.NbHttp
import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

object NbMusic {

    const val KUWO_SEARCH =
        "https://search.kuwo.cn/r.s?all=%s&ft=music&itemset=web_2013&client=kt&pn=0&rn=%d&rformat=json&encoding=utf8"
    private const val KUWO_CHART =
        "https://kbangserver.kuwo.cn/ksong.s?from=pc&fmt=json&pn=0&rn=%d&type=bang&data=content&id=%s&show_copyright_off=1&pcmp4=1&isbang=1"
    private const val KUWO_RESOLVE =
        "https://antiserver.kuwo.cn/anti.s?type=convert_url&format=mp3&response=url&rid=MUSIC_%s"
    private const val KUWO_LYRIC = "https://www.kuwo.cn/openapi/v1/www/lyric/getlyric?musicId=%s&httpsStatus=1"
    private const val QQ_SEARCH =
        "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?p=1&n=5&w=%s&format=json&cr=1&new_json=1"
    private const val WY_SEARCH = "https://music.163.com/api/search/get?s={kw}&type=1&limit={limit}&offset=0"
    private const val WY_SONG = "https://music.163.com/song/media/outer/url?id=%s.mp3"
    private const val WY_LYRIC = "https://music.163.com/api/song/lyric?id=%s&lv=1&kv=1&tv=-1"
    private const val QQ_COVER = "https://y.qq.com/music/photo_new/T002R300x300M000%s.jpg"
    const val GDS_API = "https://music-api.gdstudio.xyz/api.php"
    const val METING = "https://api.qijieya.cn/meting/"
    private const val ITUNES_SEARCH = "https://itunes.apple.com/search?term=%s&limit=3&media=music&entity=song"

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    data class Song(
        val id: String,
        val sourceId: String,
        val name: String,
        val artist: String,
        val album: String,
        val durationSec: Int,
        val cover: String = "",
        val directUrl: String = "",
        val localPath: String = "",
        val picId: String = "",
    ) {
        val subtitle: String
            get() = when {
                artist.isBlank() && album.isBlank() -> if (localPath.isNotBlank()) "本地文件" else "未知来源"
                artist.isBlank() -> album
                album.isBlank() -> artist
                else -> artist + " · " + album
            }

        val isLocal: Boolean get() = localPath.isNotBlank() || sourceId == "local"

        val key: String get() = sourceId + "::" + id

        fun toJson(): JSONObject = JSONObject()
            .put("id", id)
            .put("src", sourceId)
            .put("name", name)
            .put("artist", artist)
            .put("album", album)
            .put("dur", durationSec)
            .put("cover", cover)
            .put("url", directUrl)
            .put("path", localPath)
            .put("pic", picId)

        companion object {
            fun fromJson(json: JSONObject): Song = Song(
                id = json.optString("id"),
                sourceId = json.optString("src"),
                name = json.optString("name"),
                artist = json.optString("artist"),
                album = json.optString("album"),
                durationSec = json.optInt("dur"),
                cover = json.optString("cover"),
                directUrl = json.optString("url"),
                localPath = json.optString("path"),
                picId = json.optString("pic"),
            )
        }
    }

    data class Chart(val id: String, val name: String)

    data class Line(val timeMs: Long, val text: String)

    data class SearchResult(val songs: List<Song>, val message: String, val costMs: Long)

    data class Pick(val url: String, val error: String, val kbps: Int = 0, val bytes: Long = 0L)

    data class Play(val url: String, val path: String, val error: String) {
        val ok: Boolean get() = error.isBlank() && (url.isNotBlank() || path.isNotBlank())
    }

    val charts: List<Chart> = listOf(
        Chart("16", "热歌榜"),
        Chart("17", "新歌榜"),
        Chart("93", "飙升榜"),
    )

    private fun request(url: String, timeout: Long = 15L, accept: String = "application/json, text/plain, */*"): String {
        val builder = Request.Builder().url(url).header("User-Agent", UA).header("Accept", accept)
        if (url.contains("kuwo.cn")) builder.header("Referer", "https://www.kuwo.cn/")
        if (url.contains("qq.com")) builder.header("Referer", "https://y.qq.com/")
        if (url.contains("163.com")) builder.header("Referer", "https://music.163.com/")
        NbHttp.of(9, timeout, 15).newCall(builder.build()).execute().use { response ->
            val body = response.body?.string() ?: throw IllegalStateException("响应为空")
            if (!response.isSuccessful) throw IllegalStateException("HTTP " + response.code + "：" + body.take(100))
            return body
        }
    }

    private fun normalizeName(text: String): String {
        val plain = StringBuilder()
        var depth = 0
        for (ch in text) {
            when (ch) {
                '(', '（', '[', '【' -> depth += 1
                ')', '）', ']', '】' -> if (depth > 0) depth -= 1
                else -> if (depth == 0 && (ch.isLetterOrDigit() || ch.code > 0x2E80)) plain.append(ch)
            }
        }
        return plain.toString().lowercase()
    }

    private fun scoreOf(song: Song, key: String): Int {
        val target = normalizeName(key)
        val name = normalizeName(song.name)
        var score = 0
        if (name == target) score += 100
        if (name.contains(target) || target.contains(name)) score += 40
        if (target.isNotBlank() && normalizeName(song.artist).contains(target)) score += 25
        if (song.durationSec >= 150) score += 20
        if (song.durationSec >= 240) score += 10
        if (song.durationSec in 1..59) score -= 200
        return score
    }

    private fun cleanAndRank(list: List<Song>, key: String): List<Song> {
        val map = LinkedHashMap<String, Song>()
        for (song in list) {
            if (song.durationSec in 1..59) continue
            val slot = normalizeName(song.name) + "|" + normalizeName(song.artist)
            val old = map[slot]
            if (old == null || song.durationSec > old.durationSec) map[slot] = song
        }
        return map.values.sortedWith(
            compareByDescending<Song> { scoreOf(it, key) }.thenByDescending { it.durationSec },
        )
    }

    private val coolUntil = HashMap<String, Long>()

    suspend fun search(context: Context, keyword: String, limit: Int = 30): SearchResult {
        val key = keyword.trim()
        if (key.isEmpty()) return SearchResult(emptyList(), "请输入歌名、歌手或专辑", 0L)
        val all = NbMusicStore.active(context).filter { it.kind != NbMusicStore.KIND_LOCAL }
        if (all.isEmpty()) return SearchResult(emptyList(), "没有启用的音乐源，去「音乐源管理」里打开或导入一个", 0L)
        val now = System.currentTimeMillis()
        val sources = ArrayList<MusicSource>()
        var skipped = 0
        for (item in all) {
            val until = coolUntil[item.id] ?: 0L
            if (until > now) skipped += 1 else sources.add(item)
        }
        if (sources.isEmpty()) {
            coolUntil.clear()
            sources.addAll(all)
            skipped = 0
        }
        val started = System.currentTimeMillis()
        val results = runCatching {
            coroutineScope {
                sources.map { source ->
                    async(Dispatchers.IO) { runCatching { searchOne(source, key, limit) } }
                }.awaitAll()
            }
        }.getOrElse { emptyList() }
        val songs = ArrayList<Song>()
        val seen = HashSet<String>()
        val alternates = HashMap<String, ArrayList<Song>>()
        val problems = ArrayList<String>()
        val names = ArrayList<String>()
        for (index in sources.indices) {
            val source = sources[index]
            val outcome = results.getOrNull(index)
            val payload = outcome?.getOrNull()
            if (payload == null) {
                val error = outcome?.exceptionOrNull()
                problems.add(source.name + " " + shortProblem(error))
                if (isHardFailure(error)) coolUntil[source.id] = System.currentTimeMillis() + 600000L
                continue
            }
            var added = 0
            for (song in cleanAndRank(payload, key)) {
                val slot = normalizeName(song.name) + "|" + normalizeName(song.artist)
                if (seen.add(song.name + "|" + song.artist)) {
                    songs.add(song)
                    added += 1
                } else {
                    val list = alternates.getOrPut(slot) { ArrayList() }
                    if (list.size < 4 && list.none { it.key == song.key }) list.add(song)
                }
            }
            names.add(source.name + " " + added + " 首")
        }
        lastResult = songs
        lastAlternates = alternates
        val cost = System.currentTimeMillis() - started
        val head = if (songs.isEmpty()) "没有搜到「" + key + "」" else "找到 " + songs.size + " 首"
        val parts = ArrayList<String>()
        parts.addAll(names)
        parts.addAll(problems)
        if (skipped > 0) parts.add("另有 " + skipped + " 个源暂时不可用，已自动跳过")
        val detail = parts.joinToString("；")
        return SearchResult(songs, (head + "，来自 " + sources.size + " 个源：" + detail).trim(), cost)
    }

    private fun isHardFailure(error: Throwable?): Boolean {
        if (error == null) return false
        val text = error.message ?: return false
        val code = Regex("HTTP\\s*(\\d{3})").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        if (code >= 500 || code == 429 || code == 403) return true
        return text.contains("timeout", true) || text.contains("超时") || text.contains("无法连接")
    }

    private fun shortProblem(error: Throwable?): String {
        val raw = error?.message ?: "请求失败"
        val code = Regex("HTTP\\s*(\\d{3})").find(raw)?.groupValues?.get(1)
        if (code != null) return "暂不可用（HTTP " + code + "）"
        if (raw.contains("timeout", true) || raw.contains("超时")) return "暂时超时"
        var text = raw
        val cuts = arrayListOf("聚音接口读取失败：", "接口返回异常内容", "响应为空")
        for (cut in cuts) text = text.replace(cut, "")
        text = text.replace("\n", " ").trim()
        if (text.isEmpty()) text = "暂不可用"
        return text.take(32)
    }

    private fun searchOne(source: MusicSource, keyword: String, limit: Int): List<Song> {
        val encoded = URLEncoder.encode(keyword, "UTF-8")
        return when (source.kind) {
            NbMusicStore.KIND_KUWO -> {
                val template = source.searchUrl.ifBlank { KUWO_SEARCH }
                val url = if (template.contains("%s")) {
                    String.format(template, encoded, limit)
                } else {
                    template.replace("{kw}", encoded).replace("{keyword}", encoded)
                        .replace("{limit}", limit.toString()).replace("{n}", limit.toString())
                }
                parseKuwoSearch(request(url), source.id).take(limit)
            }
            NbMusicStore.KIND_WY -> {
                val template = source.searchUrl.ifBlank { WY_SEARCH }
                val url = template.replace("{kw}", encoded).replace("{keyword}", encoded)
                    .replace("{limit}", limit.toString()).replace("{n}", limit.toString())
                    .replace("%s", encoded).replace("%d", limit.toString())
                parseWySearch(request(url), source.id).take(limit)
            }
            NbMusicStore.KIND_GDS -> {
                val engine = engineOf(source)
                val perPage = maxOf(10, limit / 2)
                val collected = ArrayList<Song>()
                for (page in 1..2) {
                    val url = GDS_API + "?types=search&source=" + engine +
                        "&name=" + encoded + "&count=" + perPage + "&pages=" + page
                    val outcome = runCatching { gdsText(url) }
                    val text = outcome.getOrNull()
                    if (text == null) {
                        if (collected.isEmpty()) throw (outcome.exceptionOrNull() ?: IllegalStateException("接口没有返回内容"))
                        else return collected.take(limit)
                    }
                    val batch = parseGdsSearch(text, source, perPage)
                    if (batch.isEmpty()) return collected.take(limit)
                    collected.addAll(batch)
                }
                collected.take(limit)
            }
            NbMusicStore.KIND_AUDIUS -> {
                val url = AUDIUS + "/v1/tracks/search?query=" + encoded +
                    "&app_name=" + AUDIUS_APP + "&limit=" + limit
                val target = normalizeName(keyword)
                parseAudiusSearch(request(url, 15L), source.id)
                    .filter { song ->
                        val title = normalizeName(song.name)
                        val artist = normalizeName(song.artist)
                        if (target.isEmpty()) return@filter true
                        if (title.contains(target) || target.contains(title) || artist.contains(target)) return@filter true
                        if (title.isBlank()) return@filter false
                        var hit = 0
                        for (index in target.indices) {
                            if (index + 1 < target.length && title.contains(target.substring(index, index + 2))) hit += 1
                        }
                        hit * 6 >= target.length
                    }
                    .take(limit)
            }
            NbMusicStore.KIND_METING -> {
                val server = engineOf(source)
                val url = METING + "?server=" + server + "&type=search&id=" + encoded
                parseMetingSearch(request(url, 15L), source.id, server).take(limit)
            }
            NbMusicStore.KIND_JSON -> {
                val template = source.searchUrl
                if (template.isBlank()) return emptyList()
                val url = template.replace("{kw}", encoded).replace("{keyword}", encoded)
                    .replace("{limit}", limit.toString()).replace("{n}", limit.toString())
                parseGeneric(request(url), source).take(limit)
            }
            else -> emptyList()
        }
    }

    private var lastResult: List<Song> = emptyList()

    private var lastAlternates: Map<String, List<Song>> = emptyMap()

    fun results(): List<Song> = lastResult

    fun loadChart(id: String, limit: Int = 50): Pair<List<Song>, String> {
        val url = String.format(KUWO_CHART, limit, id)
        val text = runCatching { request(url) }.getOrElse {
            return emptyList<Song>() to ("榜单加载失败：" + (it.message ?: it.javaClass.simpleName))
        }
        val songs = parseKuwoChart(text)
        lastResult = songs
        if (songs.isEmpty()) return emptyList<Song>() to "这个榜单暂时没有返回内容"
        return songs to ("已加载 " + songs.size + " 首")
    }

    fun resolve(song: Song): Play {
        if (song.localPath.isNotBlank()) return Play("", song.localPath, "")
        if (song.sourceId.startsWith("meting-")) {
            val pick = metingPick(song)
            if (pick.url.isBlank()) return Play("", "", pick.error.ifBlank { "这首暂时取不到音频" })
            return Play(pick.url, "", "")
        }
        if (song.directUrl.startsWith("http") || song.directUrl.startsWith("content://")) {
            return Play(song.directUrl, "", "")
        }
        if (song.sourceId == "local") {
            if (song.id.startsWith("content://")) return Play(song.id, "", "")
            if (song.id.startsWith("/")) return Play("", song.id, "")
        }
        val pick = candidateUrl(song)
        if (pick.url.isBlank()) {
            return Play("", "", pick.error.ifBlank { "这首暂时拿不到可播放地址，可能已下架或有版权限制" })
        }
        val issue = qualityIssue(pick.url, song.durationSec, pick.kbps, pick.bytes)
        if (issue.isNotEmpty()) return Play("", "", issue)
        return Play(pick.url, "", "")
    }

    fun resolveBest(song: Song): Play {
        val first = resolve(song)
        if (first.ok) return first
        val target = normalizeName(song.name)
        if (target.isBlank()) return first
        val slot = target + "|" + normalizeName(song.artist)
        for (other in lastAlternates[slot] ?: emptyList()) {
            if (other.key == song.key) continue
            val next = resolve(other)
            if (next.ok) return next
        }
        var tried = 0
        for (other in lastResult) {
            if (other.key == song.key) continue
            if (other.durationSec in 1..59) continue
            if (normalizeName(other.name) != target) continue
            tried += 1
            if (tried > 5) break
            val next = resolve(other)
            if (next.ok) return next
        }
        return first
    }

    fun lyric(song: Song): Pair<List<Line>, String> {
        if (song.isLocal) return localLyric(song)
        if (song.id.isBlank()) return emptyList<Line>() to "这首没有可用于取歌词的编号"
        if (song.sourceId == NbMusicStore.KIND_AUDIUS) return emptyList<Line>() to "Audius 免费曲库本身不带歌词"
        if (song.sourceId == NbMusicStore.KIND_WY) return wyLyric(song)
        if (song.sourceId.startsWith("meting-")) return metingLyric(song)
        if (isGdsId(song.sourceId)) return gdsLyric(song)
        val text = runCatching { request(String.format(KUWO_LYRIC, song.id), 12L) }.getOrElse {
            return emptyList<Line>() to ("歌词获取失败：" + (it.message ?: it.javaClass.simpleName))
        }
        val lines = runCatching {
            val json = JSONObject(text)
            val data = json.optJSONObject("data") ?: return emptyList<Line>() to "这个源没有提供歌词"
            val list = data.optJSONArray("lrclist") ?: return emptyList<Line>() to "这个源没有提供歌词"
            val out = ArrayList<Line>()
            for (index in 0 until list.length()) {
                val item = list.optJSONObject(index) ?: continue
                val time = item.optString("time").toDoubleOrNull() ?: continue
                val body = item.optString("lineLyric").trim()
                if (body.isEmpty()) continue
                out.add(Line((time * 1000).toLong(), body))
            }
            out
        }.getOrElse { emptyList<Line>() }
        if (lines.isEmpty()) return emptyList<Line>() to "这首没有返回歌词，换一首试试"
        return lines to ""
    }

    private fun localLyric(song: Song): Pair<List<Line>, String> {
        val audio = java.io.File(if (song.localPath.isNotBlank()) song.localPath else song.id)
        val folder = audio.parentFile ?: return embeddedLyric(song)
        val base = audio.name.substringBeforeLast('.')
        val file = listOf(java.io.File(folder, base + ".lrc"), java.io.File(folder, base + ".LRC"))
            .firstOrNull { it.isFile } ?: return embeddedLyric(song)
        val text = runCatching { file.readText() }.getOrNull() ?: return emptyList<Line>() to "本地歌词文件读取失败"
        val out = ArrayList<Line>()
        val regex = Regex("\\[(\\d{1,2}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\](.*)")
        for (raw in text.lines()) {
            val match = regex.find(raw) ?: continue
            val minute = match.groupValues[1].toLongOrNull() ?: 0L
            val second = match.groupValues[2].toLongOrNull() ?: 0L
            val fraction = match.groupValues[3]
            val milli = when {
                fraction.isEmpty() -> 0L
                fraction.length == 1 -> fraction.toLong() * 100
                fraction.length == 2 -> fraction.toLong() * 10
                else -> fraction.take(3).toLong()
            }
            val body = match.groupValues[4].trim()
            if (body.isEmpty()) continue
            out.add(Line(minute * 60000 + second * 1000 + milli, body))
        }
        out.sortBy { it.timeMs }
        return if (out.isEmpty()) emptyList<Line>() to "本地歌词文件里没有时间轴" else out to ""
    }

    private fun parseLrc(text: String): List<Line> {
        val out = ArrayList<Line>()
        for (raw in text.split("\n")) {
            val body = raw.trim()
            if (body.isEmpty() || !body.startsWith("[")) continue
            var rest = body
            while (rest.startsWith("[")) {
                val close = rest.indexOf("]")
                if (close <= 0) break
                val stamp = rest.substring(1, close)
                rest = rest.substring(close + 1).trim()
                val parts = stamp.split(":")
                if (parts.size < 2) continue
                val minute = parts[0].toLongOrNull() ?: continue
                val secondText = parts[1]
                val dot = secondText.indexOf('.')
                val second = if (dot >= 0) secondText.substring(0, dot).toLongOrNull() ?: continue
                else secondText.toLongOrNull() ?: continue
                val fraction = if (dot >= 0) secondText.substring(dot + 1) else ""
                val milli = when {
                    fraction.isEmpty() -> 0L
                    fraction.length == 1 -> fraction.toLong() * 100
                    fraction.length == 2 -> fraction.toLong() * 10
                    else -> fraction.take(3).toLong()
                }
                if (rest.isNotEmpty()) out.add(Line(minute * 60000 + second * 1000 + milli, rest))
            }
        }
        out.sortBy { it.timeMs }
        return out
    }

    private fun gdsLyric(song: Song): Pair<List<Line>, String> {
        val engine = engineOfSong(song.sourceId)
        val url = GDS_API + "?types=lyric&source=" + engine + "&id=" + song.id
        val text = runCatching { gdsText(url) }.getOrElse {
            return emptyList<Line>() to gdsReason(it)
        }
        val lrc = runCatching { JSONObject(text.trim()).optString("lyric") }.getOrDefault("")
        if (lrc.isBlank()) return emptyList<Line>() to "这个源没有提供歌词，换一首试试"
        val lines = parseLrc(lrc)
        if (lines.isEmpty()) return emptyList<Line>() to "歌词没有时间轴，暂时无法滚动显示"
        return lines to ""
    }

    private fun gdsCover(song: Song): String {
        if (song.picId.isBlank()) return ""
        val engine = engineOfSong(song.sourceId)
        val url = GDS_API + "?types=pic&source=" + engine + "&id=" + song.picId + "&size=300"
        val text = runCatching { gdsText(url, 10L) }.getOrElse { return "" }
        return runCatching { JSONObject(text.trim()).optString("url").trim() }.getOrDefault("")
    }

    private fun embeddedLyric(song: Song): Pair<List<Line>, String> {
        val path = if (song.localPath.isNotBlank()) song.localPath else song.id
        if (!path.startsWith("/")) return emptyList<Line>() to "同目录没有同名 .lrc，文件里也没有内嵌歌词"
        val text = NbTag.read(path).lyric
        if (text.isBlank()) return emptyList<Line>() to "同目录没有同名 .lrc，文件里也没有内嵌歌词"
        val timed = parseLrc(text)
        if (timed.isNotEmpty()) return timed to ""
        val raw = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (raw.isEmpty()) return emptyList<Line>() to "内嵌歌词内容为空"
        val total = if (song.durationSec > 30) song.durationSec * 1000L else 240000L
        val out = ArrayList<Line>()
        for (index in raw.indices) out.add(Line(total * index / raw.size, raw[index]))
        return out to ""
    }

    private fun localCover(song: Song): String {
        val path = if (song.localPath.isNotBlank()) song.localPath else song.id
        if (!path.startsWith("/")) return ""
        val memoryKey = "tag:" + path
        coverCache[memoryKey]?.let { if (it.isNotBlank()) return it }
        val bytes = NbTag.read(path).cover ?: return ""
        val dir = java.io.File(io.nekohasekai.sagernet.ktx.app.cacheDir, "nbcover")
        if (!dir.isDirectory && !dir.mkdirs()) return ""
        val file = java.io.File(dir, Integer.toHexString((path + bytes.size).hashCode()) + ".img")
        if (!file.isFile || file.length() <= 0L) {
            val written = runCatching { file.outputStream().use { it.write(bytes) } }.isSuccess
            if (!written) return ""
        }
        val url = "file://" + file.absolutePath
        coverCache[memoryKey] = url
        return url
    }

    private val coverCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun cover(song: Song): Pair<String, String> {
        if (song.isLocal) {
            val embedded = localCover(song)
            if (embedded.isNotBlank()) return embedded to ""
        }
        if (song.cover.startsWith("http") || song.cover.startsWith("content://")) return song.cover to ""
        val cacheKey = song.name + "|" + song.artist
        coverCache[cacheKey]?.let { if (it.isNotBlank()) return it to "" else return "" to "没有找到这一首的专辑封面" }
        if (isGdsId(song.sourceId) && song.picId.isNotBlank()) {
            val direct = gdsCover(song)
            if (direct.isNotBlank()) {
                coverCache[cacheKey] = direct
                return direct to ""
            }
        }
        val keyword = (song.name + " " + song.artist).trim()
        if (keyword.isEmpty()) return "" to "缺少歌名，无法查找封面"
        val text = runCatching { request(String.format(QQ_SEARCH, URLEncoder.encode(keyword, "UTF-8")), 10L) }
            .getOrElse { return "" to ("封面查找失败：" + (it.message ?: it.javaClass.simpleName)) }
        val mid = runCatching {
            val json = JSONObject(text)
            val list = json.optJSONObject("data")?.optJSONObject("song")?.optJSONArray("list")
                ?: return "" to "封面接口没有返回内容"
            if (list.length() == 0) return "" to "没有找到这一首的专辑封面"
            var best = ""
            val target = song.name.replace(" ", "").lowercase()
            for (index in 0 until list.length()) {
                val item = list.optJSONObject(index) ?: continue
                val title = item.optString("title", item.optString("name")).replace(" ", "").lowercase()
                val album = item.optJSONObject("album") ?: continue
                val candidate = album.optString("mid")
                if (candidate.isBlank()) continue
                if (best.isBlank()) best = candidate
                if (title.contains(target) || target.contains(title)) {
                    best = candidate
                    break
                }
            }
            best
        }.getOrElse { "" }
        if (mid.isNotBlank()) {
            val url = String.format(QQ_COVER, mid)
            coverCache[cacheKey] = url
            return url to ""
        }
        val fallback = itunesCover(song, keyword)
        coverCache[cacheKey] = fallback
        if (fallback.isBlank()) return "" to "曲库和备用图库都没有这一首的封面"
        return fallback to ""
    }

    private fun itunesCover(song: NbMusic.Song, keyword: String): String {
        val text = runCatching { request(String.format(ITUNES_SEARCH, URLEncoder.encode(keyword, "UTF-8")), 10L) }
            .getOrElse { return "" }
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return ""
        val list = json.optJSONArray("results") ?: return ""
        if (list.length() == 0) return ""
        val target = song.name.replace(" ", "").lowercase()
        for (index in 0 until list.length()) {
            val item = list.optJSONObject(index) ?: continue
            val art = item.optString("artworkUrl100").ifBlank { item.optString("artworkUrl60") }
            if (art.isBlank()) continue
            val name = item.optString("trackName").replace(" ", "").lowercase()
            if (name.contains(target) || target.contains(name)) return art.replace("100x100", "600x600")
            if (index == 0) return art.replace("100x100", "600x600")
        }
        return ""
    }

    fun localSongs(context: Context, limit: Int = 600): Pair<List<Song>, String> {
        val collection = if (android.os.Build.VERSION.SDK_INT >= 29) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.ALBUM_ID,
        )
        val songs = ArrayList<Song>()
        try {
            context.contentResolver.query(
                collection,
                projection,
                MediaStore.Audio.Media.IS_MUSIC + " != 0",
                null,
                MediaStore.Audio.Media.TITLE + " ASC",
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val titleIndex = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistIndex = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumIndex = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val durationIndex = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val dataIndex = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val albumIdIndex = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                while (cursor.moveToNext() && songs.size < limit) {
                    val id = if (idIndex >= 0) cursor.getLong(idIndex) else 0L
                    val path = if (dataIndex >= 0) cursor.getString(dataIndex).orEmpty() else ""
                    val title = (if (titleIndex >= 0) cursor.getString(titleIndex) else "").orEmpty()
                        .ifBlank { java.io.File(path).nameWithoutExtension }
                    val artist = (if (artistIndex >= 0) cursor.getString(artistIndex) else "").orEmpty()
                        .replace("<unknown>", "未知歌手")
                    val album = (if (albumIndex >= 0) cursor.getString(albumIndex) else "").orEmpty()
                    val duration = if (durationIndex >= 0) cursor.getLong(durationIndex) else 0L
                    val albumId = if (albumIdIndex >= 0) cursor.getLong(albumIdIndex) else 0L
                    val uri = ContentUris.withAppendedId(collection, id).toString()
                    val cover = if (albumId > 0) "content://media/external/audio/albumart/" + albumId else ""
                    songs.add(
                        Song(
                            id = uri,
                            sourceId = "local",
                            name = title,
                            artist = artist,
                            album = album,
                            durationSec = (duration / 1000).toInt(),
                            cover = cover,
                            localPath = path,
                        )
                    )
                }
            }
        } catch (e: SecurityException) {
            return emptyList<Song>() to "还没有读取音频的权限，去系统设置里给本应用「音乐和音频」权限后再试"
        } catch (e: Throwable) {
            return emptyList<Song>() to ("本地音乐读取失败：" + (e.message ?: e.javaClass.simpleName))
        }
        if (songs.isEmpty()) return emptyList<Song>() to "本机没有扫描到音乐文件，把歌曲放进「音乐」文件夹后再刷新"
        return songs to ("本机音乐 " + songs.size + " 首")
    }

    private fun wyLyric(song: Song): Pair<List<Line>, String> {
        val text = runCatching { request(String.format(WY_LYRIC, song.id), 12L) }.getOrElse {
            return emptyList<Line>() to ("歌词获取失败：" + (it.message ?: it.javaClass.simpleName))
        }
        val lrc = runCatching { JSONObject(text).optJSONObject("lrc")?.optString("lyric") ?: "" }.getOrDefault("")
        if (lrc.isBlank()) return emptyList<Line>() to "这个源没有提供歌词，换一首试试"
        val out = ArrayList<Line>()
        for (line in lrc.split("\n")) {
            val body = line.trim()
            if (body.isEmpty() || !body.startsWith("[")) continue
            val close = body.indexOf("]")
            if (close <= 0) continue
            val stamp = body.substring(1, close)
            val content = body.substring(close + 1).trim()
            if (content.isEmpty()) continue
            val parts = stamp.split(":")
            if (parts.size < 2) continue
            val minute = parts[0].toDoubleOrNull() ?: continue
            val second = parts[1].toDoubleOrNull() ?: continue
            out.add(Line(((minute * 60 + second) * 1000).toLong(), content))
        }
        if (out.isEmpty()) return emptyList<Line>() to "歌词是空行，换一首试试"
        return out to ""
    }


    private fun stripPhpNotice(text: String): String {
        val start = text.indexOf('[')
        val obj = text.indexOf('{')
        return when {
            start >= 0 && (obj < 0 || start < obj) -> text.substring(start)
            obj >= 0 -> text.substring(obj)
            else -> text.trim()
        }
    }

    private fun queryValue(url: String, key: String): String {
        val marker = key + "="
        var index = url.indexOf(marker)
        if (index < 0) {
            val alt = url.indexOf("&" + marker)
            if (alt < 0) {
                val plain = url.indexOf("?" + marker)
                if (plain < 0) return ""
                index = plain + 1
            } else {
                index = alt + 1
            }
        }
        val from = index + marker.length
        var to = url.indexOf('&', from)
        if (to < 0) to = url.length
        return url.substring(from, to).trim()
    }

    private fun parseMetingSearch(text: String, sourceId: String, server: String): List<Song> {
        val body = stripPhpNotice(text).trim()
        if (!body.startsWith("[")) return emptyList()
        val array = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Song>()
        val seen = HashSet<String>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val name = item.optString("name").trim()
            val id = queryValue(item.optString("url"), "id")
            if (name.isEmpty() || id.isEmpty() || !seen.add(id)) continue
            val pic = item.optString("pic").trim()
            val direct = METING + "?server=" + server + "&type=url&id=" + id + "&br=320"
            out.add(
                Song(
                    id = id,
                    sourceId = sourceId,
                    name = name,
                    artist = item.optString("artist").trim().replace("&nbsp;", " "),
                    album = "",
                    durationSec = 0,
                    cover = pic,
                    directUrl = direct,
                    picId = queryValue(pic, "id"),
                )
            )
        }
        return out
    }

    private fun metingLyric(song: Song): Pair<List<Line>, String> {
        val server = song.sourceId.removePrefix("meting-").ifBlank { "netease" }
        val url = METING + "?server=" + server + "&type=lrc&id=" + song.id
        val text = runCatching { request(url, 12L, "text/plain, */*") }.getOrElse {
            return emptyList<Line>() to ("歌词获取失败：" + shortProblem(it))
        }
        val lrc = stripPhpNotice(text).trim()
        if (lrc.isEmpty()) return emptyList<Line>() to "这一首没有歌词，换一首试试"
        val lines = parseLrc(lrc)
        if (lines.isEmpty()) return emptyList<Line>() to "歌词没有时间轴，暂时无法滚动显示"
        return lines to ""
    }

    private fun parseWySearch(text: String, sourceId: String): List<Song> {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val result = root.optJSONObject("result") ?: return emptyList()
        val songs = result.optJSONArray("songs") ?: return emptyList()
        val out = ArrayList<Song>()
        for (index in 0 until songs.length()) {
            val item = songs.optJSONObject(index) ?: continue
            val id = item.optLong("id").toString()
            val name = item.optString("name").trim()
            if (id == "0" || name.isEmpty()) continue
            val artists = item.optJSONArray("artists")
            val names = ArrayList<String>()
            if (artists != null) {
                for (i in 0 until artists.length()) {
                    val one = artists.optJSONObject(i) ?: continue
                    val artist = one.optString("name").trim()
                    if (artist.isNotEmpty()) names.add(artist)
                }
            }
            val album = item.optJSONObject("album")
            out.add(
                Song(
                    id = id,
                    sourceId = sourceId,
                    name = name,
                    artist = names.joinToString("/"),
                    album = album?.optString("name") ?: "",
                    durationSec = (item.optLong("duration") / 1000L).toInt(),
                )
            )
        }
        return out
    }

    private fun metingPick(song: Song): Pick {
        if (song.id.isBlank()) return Pick("", "这首没有可用于解析的编号")
        val server = song.sourceId.removePrefix("meting-").ifBlank { "netease" }
        val url = METING + "?server=" + server + "&type=url&id=" + song.id + "&br=320"
        val builder = okhttp3.Request.Builder().url(url)
            .header("User-Agent", UA)
            .header("Range", "bytes=0-2047")
        return runCatching {
            NbHttp.of(9, 20L, 15).newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use Pick("", "云曲库暂时取不到这一首（HTTP " + response.code + "），换一首试试")
                }
                val type = (response.header("Content-Type") ?: "").lowercase()
                val audio = type.contains("audio") || type.contains("mpeg") || type.contains("octet-stream")
                if (!audio) {
                    Pick("", "这一首在云曲库里没有开放播放，换一首或换用其他源试试")
                } else {
                    Pick(url, "")
                }
            }
        }.getOrElse { Pick("", "云曲库连接失败：" + shortProblem(it)) }
    }

    private fun candidateUrl(song: Song): Pick {
        if (song.sourceId.startsWith("meting-") && song.directUrl.isBlank()) {
            val server = song.sourceId.removePrefix("meting-").ifBlank { "netease" }
            if (song.id.isBlank()) return Pick("", "这首没有可用于解析的编号")
            return Pick(METING + "?server=" + server + "&type=url&id=" + song.id + "&br=320", "")
        }
        if (song.sourceId == NbMusicStore.KIND_WY) {
            return Pick(String.format(WY_SONG, song.id), "")
        }
        if (isGdsId(song.sourceId)) {
            return gdsPick(song)
        }
        if (song.sourceId == NbMusicStore.KIND_AUDIUS) {
            if (song.id.isBlank()) return Pick("", "这首没有曲目编号")
            return Pick(AUDIUS + "/v1/tracks/" + song.id + "/stream?app_name=" + AUDIUS_APP, "")
        }
        val text = runCatching { request(String.format(KUWO_RESOLVE, song.id), 12L, "text/plain, */*") }.getOrElse {
            return Pick("", "解析播放地址失败：" + (it.message ?: it.javaClass.simpleName))
        }
        val trimmed = text.trim()
        return if (trimmed.startsWith("http")) Pick(trimmed, "") else Pick("", "")
    }

    private fun isGdsId(sourceId: String): Boolean = sourceId.startsWith("gds-")

    private const val AUDIUS = "https://api.audius.co"
    private const val AUDIUS_APP = "NobodyVPN"

    private fun engineOf(source: MusicSource): String {
        val declared = source.engine.trim()
        if (declared.isNotEmpty()) return declared
        val fromId = source.id.substringAfter("gds-", "").trim()
        return if (fromId.isEmpty()) "netease" else fromId
    }

    private fun engineOfSong(sourceId: String): String {
        val fromId = sourceId.substringAfter("gds-", "").trim()
        return if (fromId.isEmpty()) "netease" else fromId
    }

    private val gdsLock = Any()
    private var gdsLast = 0L

    private fun gdsText(url: String, timeout: Long = 12L): String {
        var last: Throwable? = null
        for (attempt in 1..3) {
            synchronized(gdsLock) {
                val gap = System.currentTimeMillis() - gdsLast
                if (gap < 650L) runCatching { Thread.sleep(650L - gap) }
                gdsLast = System.currentTimeMillis()
            }
            val outcome = runCatching { request(url, timeout) }
            val body = outcome.getOrNull()
            if (body != null) {
                val trimmed = body.trim()
                if (trimmed.isNotEmpty() && !trimmed.contains("error code") && !trimmed.startsWith("<")) {
                    return body
                }
                last = IllegalStateException("接口返回异常内容")
            } else {
                last = outcome.exceptionOrNull()
            }
            runCatching { Thread.sleep(700L * attempt) }
        }
        throw IllegalStateException(gdsReason(last ?: IllegalStateException("接口没有返回内容")))
    }

    private fun gdsReason(error: Throwable): String {
        val text = error.message ?: error.javaClass.simpleName
        return if (text.contains("1015") || text.contains("403")) {
            "聚音接口限流，已自动退避，稍等几秒再搜"
        } else if (text.contains("521") || text.contains("502") || text.contains("503")) {
            "聚音接口暂时不可用（HTTP 5xx），已自动退避，稍后再试或换用其他源"
        } else {
            "聚音接口读取失败：" + text.take(60)
        }
    }

    private fun gdsPick(song: Song): Pick {
        val engine = engineOfSong(song.sourceId)
        val url = GDS_API + "?types=url&source=" + engine + "&id=" + song.id + "&br=320"
        val text = runCatching { gdsText(url) }.getOrElse {
            return Pick("", gdsReason(it))
        }
        val json = runCatching { JSONObject(text.trim()) }.getOrNull()
            ?: return Pick("", "聚音接口返回的不是有效地址，换一首或换个源试试")
        val direct = json.optString("url").trim()
        if (direct.isEmpty()) return Pick("", "这首在聚音里没有可用地址，通常是有版权限制，换一首试试")
        return Pick(direct, "", json.optInt("br"), json.optLong("size"))
    }

    private fun parseGdsSearch(text: String, source: MusicSource, limit: Int): List<Song> {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("{")) return emptyList()
        val array = runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Song>()
        val seen = HashSet<String>()
        for (index in 0 until array.length()) {
            if (out.size >= limit) break
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("url_id").ifBlank { item.optString("id") }.trim()
            if (id.isEmpty() || !seen.add(id)) continue
            val name = item.optString("name").trim()
            if (name.isEmpty()) continue
            val artists = ArrayList<String>()
            val arrayArtists = item.optJSONArray("artist")
            if (arrayArtists != null) {
                for (position in 0 until arrayArtists.length()) {
                    val one = arrayArtists.optString(position).trim()
                    if (one.isNotEmpty()) artists.add(one)
                }
            }
            if (artists.isEmpty()) {
                val single = item.optString("artist").trim()
                if (single.isNotEmpty()) artists.add(single)
            }
            out.add(
                Song(
                    id = id,
                    sourceId = source.id,
                    name = name,
                    artist = artists.joinToString("/"),
                    album = item.optString("album").trim(),
                    durationSec = 0,
                    picId = item.optString("pic_id").trim(),
                )
            )
        }
        return out
    }

    private fun qualityIssue(url: String, durationSec: Int, kbps: Int = 0, bytes: Long = 0L): String {
        if (durationSec in 1..59) return "这首只有 " + durationSec + " 秒，是试听片段，不是完整歌曲"
        if (bytes > 0L) {
            if (bytes < 420000L) return "这个音源只给了 " + (bytes / 1024) + " KB 的试听片段，不是完整歌曲"
            if (kbps > 0 && kbps < 96) return "这个音源给的是 " + kbps + " kbps 的低码率试听文件，不是完整歌曲"
            return ""
        }
        val length = runCatching {
            val builder = okhttp3.Request.Builder().url(url).head()
            if (url.contains("kuwo.cn")) builder.header("Referer", "https://www.kuwo.cn/")
            if (url.contains("163.com")) builder.header("Referer", "https://music.163.com/")
            builder.header("User-Agent", UA)
            NbHttp.of(8, 12, 12).newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) -1L else response.body?.contentLength() ?: -1L
            }
        }.getOrElse { -1L }
        if (length <= 0L) return ""
        if (length < 420000L) return "这个音源只给了 " + (length / 1024) + " KB 的试听片段，不是完整歌曲"
        if (durationSec >= 60) {
            val kbps = length * 8 / durationSec / 1000
            if (kbps < 48) return "这个音源给的是 " + kbps + " kbps 的低码率试听文件，不是完整歌曲"
        }
        return ""
    }

    private fun parseAudiusSearch(text: String, sourceId: String): List<Song> {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val data = root.optJSONArray("data") ?: return emptyList()
        val out = ArrayList<Song>()
        for (index in 0 until data.length()) {
            val item = data.optJSONObject(index) ?: continue
            val id = item.optString("id").trim()
            val title = item.optString("title").trim()
            if (id.isEmpty() || title.isEmpty()) continue
            if (item.has("is_streamable") && !item.optBoolean("is_streamable", true)) continue
            val user = item.optJSONObject("user")
            val artist = (user?.optString("name") ?: "").trim().ifBlank { "Audius" }
            val artwork = item.optJSONObject("artwork")
            val cover = (artwork?.optString("480x480") ?: artwork?.optString("150x150") ?: "").trim()
            out.add(
                Song(
                    id = id,
                    sourceId = sourceId,
                    name = title,
                    artist = artist,
                    album = item.optString("genre").trim().ifBlank { "Audius" },
                    durationSec = item.optInt("duration", 0),
                    cover = cover,
                )
            )
        }
        return out
    }

    private fun parseKuwoSearch(text: String, sourceId: String): List<Song> {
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
                    id = rid,
                    sourceId = sourceId,
                    name = name,
                    artist = field(chunk, "ARTIST"),
                    album = field(chunk, "ALBUM"),
                    durationSec = field(chunk, "DURATION").toIntOrNull() ?: 0,
                )
            )
        }
        return out
    }

    private fun parseKuwoChart(text: String): List<Song> {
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
                    id = rid,
                    sourceId = "kuwo",
                    name = name,
                    artist = item.optString("artist"),
                    album = item.optString("album"),
                    durationSec = item.optString("duration").toIntOrNull() ?: 0,
                )
            )
        }
        return out
    }

    private fun parseGeneric(text: String, source: MusicSource): List<Song> {
        val trimmed = text.trim()
        val root = when {
            trimmed.startsWith("[") -> runCatching { JSONObject().put("list", JSONArray(trimmed)) }.getOrNull()
            else -> runCatching { JSONObject(trimmed) }.getOrNull()
        } ?: return emptyList()
        val container: JSONArray? = when {
            source.listPath.isBlank() -> root.optJSONArray("list") ?: root.optJSONArray("data")
            else -> walk(root, source.listPath) as? JSONArray
        }
        if (container == null) return emptyList()
        val out = ArrayList<Song>()
        for (index in 0 until container.length()) {
            val item = container.optJSONObject(index) ?: continue
            val name = read(item, source.nameKey)
            val url = read(item, source.urlKey)
            if (name.isBlank() && url.isBlank()) continue
            out.add(
                Song(
                    id = url.ifBlank { source.id + "_" + index },
                    sourceId = source.id,
                    name = name.ifBlank { "未命名" },
                    artist = read(item, source.artistKey),
                    album = read(item, source.albumKey),
                    durationSec = read(item, source.durationKey).toIntOrNull() ?: 0,
                    cover = read(item, source.coverKey),
                    directUrl = url,
                )
            )
        }
        return out
    }

    private fun walk(node: Any?, path: String): Any? {
        var current: Any? = node
        for (part in path.split('.')) {
            if (part.isBlank()) continue
            current = when (val value = current) {
                is JSONObject -> value.opt(part)
                is JSONArray -> part.toIntOrNull()?.let { index -> if (index in 0 until value.length()) value.opt(index) else null }
                else -> null
            }
            if (current == null) return null
        }
        return current
    }

    private fun read(item: JSONObject, key: String): String {
        if (key.isBlank()) return ""
        val direct = item.opt(key)
        if (direct != null && direct !is JSONObject && direct !is JSONArray) {
            val text = direct.toString()
            if (text.isNotBlank() && text != "null") return text
        }
        if (key.contains('.')) {
            val nested = walk(item, key)
            if (nested is String && nested.isNotBlank()) return nested
            if (nested != null && nested !is JSONObject && nested !is JSONArray) return nested.toString()
        }
        return ""
    }

    private fun field(chunk: String, key: String): String {
        val head = "'" + key + "':'"
        val start = chunk.indexOf(head)
        if (start < 0) return ""
        val from = start + head.length
        val end = chunk.indexOf('\'', from)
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
        text = text.replace("\\u0026", "&").replace("&nbsp;", " ").replace("\\/", "/")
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

    fun formatMs(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        return String.format(java.util.Locale.US, "%d:%02d", total / 60, total % 60)
    }

    fun lineIndex(lines: List<Line>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var result = -1
        for (index in lines.indices) {
            if (lines[index].timeMs <= positionMs + 150) result = index else break
        }
        return result
    }

    fun openable(context: Context, path: String): Boolean {
        if (path.isBlank()) return false
        if (path.startsWith("content://")) return true
        return java.io.File(path).isFile
    }
}
