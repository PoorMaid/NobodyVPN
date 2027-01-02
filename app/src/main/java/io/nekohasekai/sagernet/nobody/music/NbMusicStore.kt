package io.nekohasekai.sagernet.nobody.music

import android.content.Context
import io.nekohasekai.sagernet.ktx.app
import org.json.JSONArray
import org.json.JSONObject

data class MusicSource(
    val id: String,
    val name: String,
    val kind: String,
    val enabled: Boolean = true,
    val searchUrl: String = "",
    val listPath: String = "",
    val nameKey: String = "name",
    val artistKey: String = "artist",
    val albumKey: String = "album",
    val urlKey: String = "url",
    val durationKey: String = "duration",
    val coverKey: String = "cover",
    val engine: String = "",
) {
    val isKuwo: Boolean get() = kind == "kuwo"
    val isWy: Boolean get() = kind == "wy"
    val isJson: Boolean get() = kind == "json"
    val isGds: Boolean get() = kind == "gds"
    val isMeting: Boolean get() = kind == "meting"

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("kind", kind)
        .put("enabled", enabled)
        .put("search", searchUrl)
        .put("list", listPath)
        .put("name_key", nameKey)
        .put("artist_key", artistKey)
        .put("album_key", albumKey)
        .put("url_key", urlKey)
        .put("duration_key", durationKey)
        .put("cover_key", coverKey)
        .put("source", engine)
}

object NbMusicStore {

    const val KIND_KUWO = "kuwo"
    const val KIND_WY = "wy"
    const val KIND_GDS = "gds"
    const val KIND_AUDIUS = "audius"
    const val KIND_METING = "meting"
    const val KIND_JSON = "json"
    const val KIND_LOCAL = "local"

    private const val PREF = "nb_music_v2"
    private const val KEY_SOURCES = "sources"
    private const val KEY_COVER = "cover_on"
    private const val KEY_FLOAT = "float_card"
    private const val KEY_DESKTOP_LYRIC = "desktop_lyric"
    private const val KEY_LYRIC_SIZE = "lyric_size"
    private const val KEY_QUEUE = "queue"
    private const val KEY_INDEX = "index"
    private const val KEY_POSITION = "position"
    private const val KEY_SHOW_LIST = "show_list"

    private fun prefs(context: Context) = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    val builtin: MusicSource = MusicSource(
        id = "kuwo",
        name = "默认曲库",
        kind = KIND_KUWO,
        enabled = true,
        searchUrl = NbMusic.KUWO_SEARCH,
    )

    val builtinWy: MusicSource = MusicSource(
        id = KIND_WY,
        name = "网易曲库",
        kind = KIND_WY,
        enabled = true,
        searchUrl = "https://music.163.com/api/search/get?s={kw}&type=1&limit={limit}&offset=0",
    )

    val builtinGdsWy: MusicSource = MusicSource(
        id = "gds-netease",
        name = "聚音·网易云",
        kind = KIND_GDS,
        enabled = false,
        searchUrl = NbMusic.GDS_API,
        engine = "netease",
    )

    val builtinGdsJoox: MusicSource = MusicSource(
        id = "gds-joox",
        name = "聚音·JOOX",
        kind = KIND_GDS,
        enabled = false,
        searchUrl = NbMusic.GDS_API,
        engine = "joox",
    )

    val builtinMetingWy: MusicSource = MusicSource(
        id = "meting-netease",
        name = "云曲库·网易 320K",
        kind = KIND_METING,
        enabled = true,
        searchUrl = NbMusic.METING,
        engine = "netease",
    )

    val builtinMetingKugou: MusicSource = MusicSource(
        id = "meting-kugou",
        name = "云曲库·酷狗",
        kind = KIND_METING,
        enabled = false,
        searchUrl = NbMusic.METING,
        engine = "kugou",
    )

    val builtinMetingMigu: MusicSource = MusicSource(
        id = "meting-migu",
        name = "云曲库·咪咕",
        kind = KIND_METING,
        enabled = false,
        searchUrl = NbMusic.METING,
        engine = "migu",
    )

    val builtinAudius: MusicSource = MusicSource(
        id = "audius",
        name = "Audius 免费曲库",
        kind = KIND_AUDIUS,
        enabled = true,
        searchUrl = "https://api.audius.co",
    )

    fun sources(context: Context): List<MusicSource> {
        val raw = prefs(context).getString(KEY_SOURCES, "") ?: ""
        val list = ArrayList<MusicSource>()
        if (raw.isNotBlank()) {
            val parsed = runCatching { JSONObject(raw).optJSONArray("sources") }.getOrNull()
            if (parsed != null) {
                for (index in 0 until parsed.length()) {
                    val item = parsed.optJSONObject(index) ?: continue
                    val id = item.optString("id").ifBlank { "src" + index }
                    val kind = item.optString("kind").ifBlank { KIND_JSON }
                    val name = item.optString("name").ifBlank { if (kind == KIND_KUWO) "默认曲库" else id }
                    list.add(
                        MusicSource(
                            id = id,
                            name = name,
                            kind = kind,
                            enabled = item.optBoolean("enabled", true),
                            searchUrl = item.optString("search").ifBlank { if (kind == KIND_KUWO) NbMusic.KUWO_SEARCH else "" },
                            listPath = item.optString("list"),
                            nameKey = item.optString("name_key", item.optString("name_key", "name")),
                            artistKey = item.optString("artist_key", "artist"),
                            albumKey = item.optString("album_key", "album"),
                            urlKey = item.optString("url_key", "url"),
                            durationKey = item.optString("duration_key", "duration"),
                            coverKey = item.optString("cover_key", "cover"),
                            engine = item.optString("source"),
                        )
                    )
                }
            }
        }
        if (list.none { it.kind == KIND_KUWO }) list.add(builtin)
        if (list.none { it.id == KIND_WY }) list.add(builtinWy)
        if (list.none { it.engine == "netease" && it.isGds }) list.add(0, builtinGdsWy)
        if (list.none { it.engine == "joox" && it.isGds }) list.add(1, builtinGdsJoox)
        if (list.none { it.kind == KIND_AUDIUS }) list.add(builtinAudius)
        if (list.none { it.isMeting && it.engine == "netease" }) list.add(builtinMetingWy)
        if (list.none { it.isMeting && it.engine == "kugou" }) list.add(builtinMetingKugou)
        if (list.none { it.isMeting && it.engine == "migu" }) list.add(builtinMetingMigu)
        migrateDefaultsV8(context, list)
        list.addAll(NbMusicOnline.extras(context, list))
        val ordered = ArrayList<MusicSource>()
        for (item in list) if (item.isMeting && item.enabled) ordered.add(item)
        for (item in list) if (!item.isMeting && !item.isGds) ordered.add(item)
        for (item in list) if (item.isMeting && !item.enabled) ordered.add(item)
        for (item in list) if (item.isGds) ordered.add(item)
        return ordered
    }

    private const val KEY_DEFAULTS_V8 = "defaults_v8_meting"

    private fun migrateDefaultsV8(context: Context, list: ArrayList<MusicSource>) {
        val store = prefs(context)
        if (store.getBoolean(KEY_DEFAULTS_V8, false)) return
        for (index in list.indices) {
            val item = list[index]
            if (item.isGds && item.enabled) list[index] = item.copy(enabled = false)
        }
        val array = JSONArray()
        for (item in list) array.put(item.toJson())
        store.edit()
            .putString(KEY_SOURCES, JSONObject().put("sources", array).toString())
            .putBoolean(KEY_DEFAULTS_V8, true)
            .apply()
    }

    fun save(context: Context, list: List<MusicSource>) {
        val array = JSONArray()
        for (item in list) array.put(item.toJson())
        prefs(context).edit().putString(KEY_SOURCES, JSONObject().put("sources", array).toString()).apply()
    }

    fun active(context: Context): List<MusicSource> = sources(context).filter { it.enabled }

    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        val list = sources(context).map { if (it.id == id) it.copy(enabled = enabled) else it }
        save(context, list)
    }

    fun remove(context: Context, id: String) {
        val list = sources(context).filter { it.id != id || it.kind == KIND_KUWO || it.kind == KIND_WY }
        save(context, list)
    }

    fun upsert(context: Context, source: MusicSource) {
        val list = sources(context).toMutableList()
        val index = list.indexOfFirst { it.id == source.id }
        if (index >= 0) list[index] = source else list.add(source)
        save(context, list)
    }

    fun parseImport(text: String): Pair<List<MusicSource>, String> {
        val body = text.trim()
        if (body.isEmpty()) return emptyList<MusicSource>() to "内容为空"
        val array = when {
            body.startsWith("[") -> runCatching { JSONArray(body) }.getOrNull()
            body.startsWith("{") -> runCatching { JSONObject(body) }.getOrNull()?.let {
                it.optJSONArray("sources") ?: it.optJSONArray("list") ?: it.optJSONArray("data")
            }
            else -> null
        } ?: return emptyList<MusicSource>() to "不是合法的源配置，需要 JSON 数组或含 sources 字段的对象"
        val out = ArrayList<MusicSource>()
        val problems = ArrayList<String>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val kind = item.optString("kind").ifBlank { KIND_JSON }
            val search = item.optString("search").ifBlank { item.optString("searchUrl") }
            val name = item.optString("name").ifBlank { item.optString("title") }
            if (kind == KIND_JSON && !search.startsWith("http")) {
                problems.add("第 " + (index + 1) + " 个源缺少 search 地址")
                continue
            }
            val id = item.optString("id").ifBlank { "src_" + System.currentTimeMillis().toString(36) + "_" + index }
            out.add(
                MusicSource(
                    id = id,
                    name = name.ifBlank { if (kind == KIND_KUWO) "默认曲库" else "自定义源 " + (index + 1) },
                    kind = kind,
                    enabled = item.optBoolean("enabled", true),
                    searchUrl = search,
                    listPath = item.optString("list").ifBlank { item.optString("listPath") },
                    nameKey = item.optString("nameKey", item.optString("name_key", "name")),
                    artistKey = item.optString("artistKey", item.optString("artist_key", "artist")),
                    albumKey = item.optString("albumKey", item.optString("album_key", "album")),
                    urlKey = item.optString("urlKey", item.optString("url_key", "url")),
                    durationKey = item.optString("durationKey", item.optString("duration_key", "duration")),
                    coverKey = item.optString("coverKey", item.optString("cover_key", "cover")),
                )
            )
        }
        if (out.isEmpty()) return emptyList<MusicSource>() to (problems.firstOrNull() ?: "没有可用的源")
        return out to "解析到 " + out.size + " 个源"
    }

    fun sample(): String {
        val item = JSONObject()
            .put("id", "my_source")
            .put("name", "我的音乐源")
            .put("kind", "json")
            .put("search", "https://example.com/api/search?kw={kw}&limit={limit}")
            .put("list", "data.list")
            .put("nameKey", "name")
            .put("artistKey", "artist")
            .put("albumKey", "album")
            .put("urlKey", "url")
            .put("durationKey", "duration")
            .put("coverKey", "cover")
        return JSONObject().put("sources", JSONArray().put(item)).toString(2)
    }

    fun parseImportExport(list: List<MusicSource>): String {
        val array = JSONArray()
        for (item in list) {
            val json = item.toJson()
            json.put("nameKey", item.nameKey)
            json.put("artistKey", item.artistKey)
            json.put("albumKey", item.albumKey)
            json.put("urlKey", item.urlKey)
            json.put("durationKey", item.durationKey)
            json.put("coverKey", item.coverKey)
            json.remove("name_key")
            json.remove("artist_key")
            json.remove("album_key")
            json.remove("url_key")
            json.remove("duration_key")
            json.remove("cover_key")
            array.put(json)
        }
        return JSONObject().put("sources", array).toString(2)
    }

    var coverEnabled: Boolean
        get() = prefs(app).getBoolean(KEY_COVER, true)
        set(value) = prefs(app).edit().putBoolean(KEY_COVER, value).apply()

    var floatCard: Boolean
        get() = prefs(app).getBoolean(KEY_FLOAT, false)
        set(value) = prefs(app).edit().putBoolean(KEY_FLOAT, value).apply()

    var desktopLyric: Boolean
        get() = prefs(app).getBoolean(KEY_DESKTOP_LYRIC, false)
        set(value) = prefs(app).edit().putBoolean(KEY_DESKTOP_LYRIC, value).apply()

    var lyricSize: Int
        get() = prefs(app).getInt(KEY_LYRIC_SIZE, 16)
        set(value) = prefs(app).edit().putInt(KEY_LYRIC_SIZE, value.coerceIn(12, 28)).apply()

    var showList: Boolean
        get() = prefs(app).getBoolean(KEY_SHOW_LIST, true)
        set(value) = prefs(app).edit().putBoolean(KEY_SHOW_LIST, value).apply()

    fun saveQueue(songs: List<NbMusic.Song>, index: Int, positionMs: Long) {
        if (songs.isEmpty()) {
            prefs(app).edit().remove(KEY_QUEUE).apply()
            return
        }
        val array = JSONArray()
        for (song in songs.take(200)) array.put(song.toJson())
        prefs(app).edit()
            .putString(KEY_QUEUE, array.toString())
            .putInt(KEY_INDEX, index)
            .putLong(KEY_POSITION, positionMs)
            .apply()
    }

    fun loadQueue(): Triple<List<NbMusic.Song>, Int, Long> {
        val raw = prefs(app).getString(KEY_QUEUE, "") ?: ""
        if (raw.isBlank()) return Triple(emptyList(), 0, 0L)
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return Triple(emptyList(), 0, 0L)
        val songs = ArrayList<NbMusic.Song>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            songs.add(NbMusic.Song.fromJson(item))
        }
        return Triple(songs, prefs(app).getInt(KEY_INDEX, 0), prefs(app).getLong(KEY_POSITION, 0L))
    }

    fun clearQueue() {
        prefs(app).edit().remove(KEY_QUEUE).apply()
    }
}
