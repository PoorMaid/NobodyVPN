package io.nekohasekai.sagernet.nobody.data

import io.nekohasekai.sagernet.ktx.app
import com.google.gson.Gson

data class SearchEngine(
    val id: String,
    val name: String,
    val template: String,
    val builtIn: Boolean = false,
)

data class QuickItem(
    val id: String,
    val title: String,
    val url: String,
    val icon: String = "",
    val fromBookmark: Boolean = false,
)

data class HistoryEntry(
    val id: String,
    val title: String,
    val url: String,
    val at: Long,
)

data class BookmarkGroup(
    val id: String,
    val name: String,
)

data class BookmarkEntry(
    val id: String,
    val title: String,
    val url: String,
    val groupId: String,
    val at: Long,
)

data class UaProfile(
    val id: String,
    val name: String,
    val ua: String,
    val mobile: Boolean,
)

data class AiHistoryEntry(
    val id: String,
    val task: String,
    val result: String,
    val ok: Boolean,
    val at: Long,
)

object BrowserDefaults {

    const val DEFAULT_ENGINE = "bing"

    const val GROUP_DEFAULT = "g_default"

    val engines: List<SearchEngine> = listOf(
        SearchEngine("google", "Google", "https://www.google.com/search?q=%s", true),
        SearchEngine("bing", "Bing", "https://www.bing.com/search?q=%s", true),
        SearchEngine("bingcn", "Bing 国内版", "https://cn.bing.com/search?q=%s", true),
        SearchEngine("baidu", "百度", "https://www.baidu.com/s?wd=%s", true),
        SearchEngine("sogou", "搜狗", "https://www.sogou.com/web?query=%s", true),
        SearchEngine("so360", "360 搜索", "https://www.so.com/s?q=%s", true),
        SearchEngine("shenma", "神马", "https://m.sm.cn/s?q=%s", true),
        SearchEngine("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=%s", true),
        SearchEngine("yandex", "Yandex", "https://yandex.com/search/?text=%s", true),
        SearchEngine("brave", "Brave", "https://search.brave.com/search?q=%s", true),
        SearchEngine("startpage", "Startpage", "https://www.startpage.com/sp/search?query=%s", true),
        SearchEngine("qwant", "Qwant", "https://www.qwant.com/?q=%s", true),
        SearchEngine("mojeek", "Mojeek", "https://www.mojeek.com/search?q=%s", true),
        SearchEngine("ecosia", "Ecosia", "https://www.ecosia.org/search?q=%s", true),
        SearchEngine("yahoo", "Yahoo", "https://search.yahoo.com/search?p=%s", true),
        SearchEngine("naver", "Naver", "https://search.naver.com/search.naver?query=%s", true),
        SearchEngine("github", "GitHub", "https://github.com/search?q=%s", true),
        SearchEngine("stackoverflow", "Stack Overflow", "https://stackoverflow.com/search?q=%s", true),
        SearchEngine("wikipedia", "维基百科", "https://zh.wikipedia.org/wiki/Special:Search?search=%s", true),
        SearchEngine("wikipedia-en", "Wikipedia", "https://en.wikipedia.org/wiki/Special:Search?search=%s", true),
        SearchEngine("youtube", "YouTube", "https://www.youtube.com/results?search_query=%s", true),
        SearchEngine("x", "X", "https://x.com/search?q=%s", true),
        SearchEngine("zhihu", "知乎", "https://www.zhihu.com/search?type=content&q=%s", true),
        SearchEngine("weibo", "微博", "https://s.weibo.com/weibo?q=%s", true),
        SearchEngine("bilibili", "哔哩哔哩", "https://search.bilibili.com/all?keyword=%s", true),
        SearchEngine("taobao", "淘宝", "https://s.taobao.com/search?q=%s", true),
        SearchEngine("jd", "京东", "https://search.jd.com/Search?keyword=%s", true),
        SearchEngine("douban", "豆瓣", "https://www.douban.com/search?q=%s", true),
        SearchEngine("tieba", "贴吧", "https://tieba.baidu.com/f/search/res?qw=%s", true),
        SearchEngine("magnet", "磁力链接", "https://www.bing.com/search?q=%s", true),
    )

    val seedQuick: List<QuickItem> = listOf(
        QuickItem("q_poki", "Poki 游戏", "https://poki.com"),
        QuickItem("q_dist", "版本分发站", "https://poormaid.github.io/NobodyVPN/"),
    )

    val quick: List<QuickItem> = listOf(
        QuickItem("q_douyin", "抖音", "https://www.douyin.com"),
        QuickItem("q_kuaishou", "快手", "https://www.kuaishou.com"),
        QuickItem("q_bilibili", "哔哩哔哩", "https://www.bilibili.com"),
        QuickItem("q_github", "GitHub", "https://github.com"),
        QuickItem("q_poki", "Poki 游戏", "https://poki.com"),
        QuickItem("q_dist", "版本分发站", "https://poormaid.github.io/NobodyVPN/"),
        QuickItem("q_home", "官网", "https://nobady.bbroot.com"),
    )

    val ua: List<UaProfile> = listOf(
        UaProfile(
            "android", "Android 手机",
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36",
            true
        ),
        UaProfile(
            "iphone", "iPhone",
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.2 Mobile/15E148 Safari/604.1",
            true
        ),
        UaProfile(
            "ipad", "iPad",
            "Mozilla/5.0 (iPad; CPU OS 17_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.2 Mobile/15E148 Safari/604.1",
            true
        ),
        UaProfile(
            "windows", "Windows 桌面",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
            false
        ),
        UaProfile(
            "mac", "macOS",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
            false
        ),
    )

    const val AI_WEB_URL = "https://chagpt.ai"

    const val FALLBACK_UA =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
}

object BrowserStore {

    private const val PREF = "nobody_browser_v1"
    private const val KEY_ENGINES = "engines"
    private const val KEY_ENGINE = "engine_id"
    private const val KEY_QUICK = "quick"

    private const val KEY_QUICK_SEEDED = "quick_seeded_v1"

    private const val KEY_QUICK_TAKE_BOOKMARKS = "quick_take_bookmarks"
    private const val KEY_HISTORY = "history"
    private const val KEY_AI_HISTORY = "ai_history"
    private const val AI_HISTORY_LIMIT = 30
    private const val KEY_GROUPS = "groups"
    private const val KEY_BOOKMARKS = "bookmarks"
    private const val KEY_UA = "ua_id"
    private const val KEY_UA_CUSTOM = "ua_custom"
    private const val KEY_FORCE_DARK = "force_dark"
    private const val KEY_BROWSER_PROXY = "browser_proxy"
    private const val KEY_AD_BLOCK = "ad_block"
    private const val KEY_NO_IMAGE = "no_image"
    private const val KEY_PRIVACY = "privacy"
    private const val KEY_ASK_SAVE = "ask_save"
    private const val KEY_AUTO_PDF = "auto_pdf"
    private const val KEY_EXTERNAL_DL = "external_dl"
    private const val KEY_TABS = "tabs"
    private const val KEY_ACTIVE_TAB = "active_tab"
    private const val KEY_RESTORE = "restore_session"
    private const val KEY_TAB_ZERO_NEW = "tab_zero_new"
    private const val KEY_TAB_MODE = "tab_mode"
    private const val KEY_CLOSE_UNDO = "close_undo"
    private const val KEY_ZOOM = "zoom_percent"
    private const val KEY_ADAPT = "adapt_width"
    private const val KEY_THIRD_COOKIE = "third_cookie"
    private const val KEY_HOME_URL = "home_url"
    private const val KEY_TTS_RATE = "tts_rate"
    private const val KEY_TTS_PITCH = "tts_pitch"
    private const val KEY_DNT = "dnt"
    private const val KEY_HTTPS_ONLY = "https_only"
    private const val KEY_ADDR_BOTTOM = "addr_bottom"
    private const val KEY_HIDE_STATUS = "hide_status"
    private const val KEY_MAX_REFRESH = "max_refresh"
    private const val KEY_KEEP_INCOGNITO = "keep_incognito"
    private const val KEY_BLOCK_EXTERNAL = "block_external"
    private const val KEY_BG_VIDEO = "bg_video"
    private const val KEY_GESTURE_BACK = "gesture_back"
    private const val KEY_HIDE_TOOLBAR = "hide_toolbar"
    private const val KEY_PULL_REFRESH = "pull_refresh"
    private const val KEY_PULL_ZONE = "pull_refresh_zone"
    private const val KEY_PRELOAD = "preload"
    private const val KEY_DARK_SITE = "dark_site"
    private const val KEY_TAB_GROUP_NAMES = "tab_group_names"
    private const val KEY_TAB_GROUP_FOLDED = "tab_group_folded"
    private const val KEY_TAB_GROUP_COLORS = "tab_group_colors"
    private const val KEY_TAB_PINNED = "tab_pinned"
    private const val KEY_FS_SORT = "fs_sort"
    private const val KEY_FS_HIDDEN = "fs_show_hidden"
    private const val KEY_FS_DUAL = "fs_dual"
    private const val KEY_FS_DUAL_TOP = "fs_dual_top"
    private const val KEY_FS_DUAL_BOTTOM = "fs_dual_bottom"
    private const val KEY_FS_DUAL_AXIS = "fs_dual_axis"
    private const val KEY_ST_ROOT = "st_root"
    private const val KEY_FS_FAV = "fs_favourites"
    private const val KEY_FS_HISTORY = "fs_history"
    private const val KEY_FS_TREES = "fs_trees"
    private const val KEY_OPEN_DEFAULT = "open_defaults"
    private const val KEY_DOWNLOAD_PRIVATE = "download_private"
    private const val KEY_MUTED_HOSTS = "muted_hosts"
    private const val KEY_RECENT_CLOSED = "recent_closed"
    private const val KEY_LAST_VISIT = "last_visit"
    private const val KEY_GLASS_ALPHA = "glass_alpha"
    private const val KEY_GLASS_BLUR = "glass_blur"
    private const val KEY_CARD_RADIUS = "card_radius"
    private const val KEY_AURORA = "aurora_bg"
    private const val KEY_MOTION = "motion_fx"
    private const val KEY_GESTURE_ENABLED = "gesture_enabled"
    private const val KEY_APK_MODE = "apk_install_mode"
    private const val KEY_TRASH = "trash_enabled"
    private const val KEY_GESTURE_LEFT = "gesture_left_width"
    private const val KEY_GESTURE_RIGHT = "gesture_right_width"
    private const val KEY_GESTURE_LEFT_ACTION = "gesture_left_action"
    private const val KEY_GESTURE_RIGHT_ACTION = "gesture_right_action"
    private const val KEY_GESTURE_TWO_ACTION = "gesture_two_action"
    private const val KEY_GESTURE_LONG_ACTION = "gesture_long_action"

    private const val HISTORY_LIMIT = 3000

    private val prefs by lazy { app.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE) }
    private val gson = Gson()

    init {
        if (!prefs.getBoolean("ai_power_v1", false)) {
            prefs.edit()
                .putBoolean("ai_power_v1", true)
                .putBoolean("ai_allow_dom", true)
                .putBoolean("ai_full_power", true)
                .putBoolean("ai_allow_script", true)
                .putBoolean("ai_allow_nav", true)
                .putBoolean("ai_allow_settings", true)
                .putBoolean("ai_allow_clipboard", true)
                .putBoolean("ai_confirm_writes", false)
                .apply()
        }
    }

    var currentEngineId: String
        get() = prefs.getString(KEY_ENGINE, BrowserDefaults.DEFAULT_ENGINE) ?: BrowserDefaults.DEFAULT_ENGINE
        set(value) = prefs.edit().putString(KEY_ENGINE, value).apply()

    var uaId: String
        get() = prefs.getString(KEY_UA, "android") ?: "android"
        set(value) = prefs.edit().putString(KEY_UA, value).apply()

    var uaCustom: String
        get() = prefs.getString(KEY_UA_CUSTOM, "") ?: ""
        set(value) = prefs.edit().putString(KEY_UA_CUSTOM, value).apply()

    var forceDark: Boolean
        get() = prefs.getBoolean(KEY_FORCE_DARK, false)
        set(value) = prefs.edit().putBoolean(KEY_FORCE_DARK, value).apply()

    var browserProxy: Boolean
        get() = prefs.getBoolean(KEY_BROWSER_PROXY, true)
        set(value) = prefs.edit().putBoolean(KEY_BROWSER_PROXY, value).apply()

    var adBlock: Boolean
        get() = prefs.getBoolean(KEY_AD_BLOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_AD_BLOCK, value).apply()

    var adPopupBlock: Boolean
        get() = prefs.getBoolean("ad_popup_block", true)
        set(value) = prefs.edit().putBoolean("ad_popup_block", value).apply()

    var noImage: Boolean
        get() = prefs.getBoolean(KEY_NO_IMAGE, false)
        set(value) = prefs.edit().putBoolean(KEY_NO_IMAGE, value).apply()

    var privacy: Boolean
        get() = prefs.getBoolean(KEY_PRIVACY, false)
        set(value) = prefs.edit().putBoolean(KEY_PRIVACY, value).apply()

    var askSavePath: Boolean
        get() = prefs.getBoolean(KEY_ASK_SAVE, false)
        set(value) = prefs.edit().putBoolean(KEY_ASK_SAVE, value).apply()

    var autoOpenPdf: Boolean
        get() = prefs.getBoolean(KEY_AUTO_PDF, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_PDF, value).apply()

    var apkInstallMode: String
        get() = prefs.getString(KEY_APK_MODE, "auto") ?: "auto"
        set(value) = prefs.edit().putString(KEY_APK_MODE, value).apply()

    var trashEnabled: Boolean
        get() = prefs.getBoolean(KEY_TRASH, true)
        set(value) = prefs.edit().putBoolean(KEY_TRASH, value).apply()

    var externalDownload: Boolean
        get() = prefs.getBoolean(KEY_EXTERNAL_DL, false)
        set(value) = prefs.edit().putBoolean(KEY_EXTERNAL_DL, value).apply()

    var downloaderKind: Int
        get() = prefs.getInt(
            "download_kind",
            if (prefs.getBoolean(KEY_EXTERNAL_DL, false)) DOWNLOAD_EXTERNAL else DOWNLOAD_SYSTEM,
        )
        set(value) = prefs.edit().putInt("download_kind", value.coerceIn(0, 2)).apply()

    var downloadAskEach: Boolean
        get() = prefs.getBoolean("download_ask", true)
        set(value) = prefs.edit().putBoolean("download_ask", value).apply()

    var downloadThreads: Int
        get() = prefs.getInt("download_threads", 4).coerceIn(1, 32)
        set(value) = prefs.edit().putInt("download_threads", value.coerceIn(1, 32)).apply()

    var videoMode: Int
        get() = prefs.getInt("video_mode", 0).coerceIn(0, 1)
        set(value) = prefs.edit().putInt("video_mode", value.coerceIn(0, 1)).apply()

    var downloadExternalPkg: String
        get() = prefs.getString("download_external_pkg", "") ?: ""
        set(value) = prefs.edit().putString("download_external_pkg", value.trim()).apply()

    var downloadWifiOnly: Boolean
        get() = prefs.getBoolean("download_wifi_only", false)
        set(value) = prefs.edit().putBoolean("download_wifi_only", value).apply()

    var downloadConcurrent: Int
        get() = prefs.getInt("download_concurrent", 2).coerceIn(1, 16)
        set(value) = prefs.edit().putInt("download_concurrent", value.coerceIn(1, 16)).apply()

    var downloadLimitKbps: Int
        get() = prefs.getInt("download_limit", 0)
        set(value) = prefs.edit().putInt("download_limit", value.coerceIn(0, 20480)).apply()

    var downloadClassify: Boolean
        get() = prefs.getBoolean("download_classify", true)
        set(value) = prefs.edit().putBoolean("download_classify", value).apply()

    var downloadDoneAction: Int
        get() = prefs.getInt("download_done_action", 0)
        set(value) = prefs.edit().putInt("download_done_action", value.coerceIn(0, 2)).apply()

    var downloadAutoRetry: Int
        get() = prefs.getInt("download_auto_retry", 2)
        set(value) = prefs.edit().putInt("download_auto_retry", value.coerceIn(0, 5)).apply()

    var restoreSession: Boolean
        get() = prefs.getBoolean(KEY_RESTORE, true)
        set(value) = prefs.edit().putBoolean(KEY_RESTORE, value).apply()

    var tabZeroNew: Boolean
        get() = prefs.getBoolean(KEY_TAB_ZERO_NEW, true)
        set(value) = prefs.edit().putBoolean(KEY_TAB_ZERO_NEW, value).apply()

    var tabMode: String
        get() = prefs.getString(KEY_TAB_MODE, "grid") ?: "grid"
        set(value) = prefs.edit().putString(KEY_TAB_MODE, value).apply()

    var downloadPrivate: Boolean
        get() = prefs.getBoolean(KEY_DOWNLOAD_PRIVATE, false)
        set(value) = prefs.edit().putBoolean(KEY_DOWNLOAD_PRIVATE, value).apply()

    var fsSort: Int
        get() = prefs.getInt(KEY_FS_SORT, 0)
        set(value) = prefs.edit().putInt(KEY_FS_SORT, value).apply()

    var fsShowHidden: Boolean
        get() = prefs.getBoolean(KEY_FS_HIDDEN, false)
        set(value) = prefs.edit().putBoolean(KEY_FS_HIDDEN, value).apply()

    var fsDual: Boolean
        get() = prefs.getBoolean(KEY_FS_DUAL, false)
        set(value) = prefs.edit().putBoolean(KEY_FS_DUAL, value).apply()

    var fsDualTop: String
        get() = prefs.getString(KEY_FS_DUAL_TOP, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_FS_DUAL_TOP, value).apply()

    var fsDualBottom: String
        get() = prefs.getString(KEY_FS_DUAL_BOTTOM, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_FS_DUAL_BOTTOM, value).apply()

    var fsDualAxis: Int
        get() = prefs.getInt(KEY_FS_DUAL_AXIS, 0)
        set(value) = prefs.edit().putInt(KEY_FS_DUAL_AXIS, value).apply()

    var stRoot: String
        get() = prefs.getString(KEY_ST_ROOT, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_ST_ROOT, value).apply()

    fun fsFavourites(): List<String> {
        val raw = prefs.getString(KEY_FS_FAV, "").orEmpty()
        return raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun addFsFavourite(path: String) {
        val list = fsFavourites().toMutableList()
        if (list.contains(path)) return
        list.add(0, path)
        while (list.size > 40) list.removeAt(list.size - 1)
        prefs.edit().putString(KEY_FS_FAV, list.joinToString("\n")).apply()
    }

    fun removeFsFavourite(path: String) {
        val list = fsFavourites().filter { it != path }
        prefs.edit().putString(KEY_FS_FAV, list.joinToString("\n")).apply()
    }

    fun clearFsFavourites() {
        prefs.edit().putString(KEY_FS_FAV, "").apply()
    }

    fun fsHistory(): List<String> {
        val raw = prefs.getString(KEY_FS_HISTORY, "").orEmpty()
        return raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun addFsHistory(path: String) {
        if (path.isBlank()) return
        val list = fsHistory().toMutableList()
        list.remove(path)
        list.add(0, path)
        while (list.size > 24) list.removeAt(list.size - 1)
        prefs.edit().putString(KEY_FS_HISTORY, list.joinToString("\n")).apply()
    }

    fun clearFsHistory() {
        prefs.edit().putString(KEY_FS_HISTORY, "").apply()
    }

    fun fsTrees(): List<String> {
        val raw = prefs.getString(KEY_FS_TREES, "").orEmpty()
        return raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun saveFsTrees(list: List<String>) {
        prefs.edit().putString(KEY_FS_TREES, list.joinToString("\n")).apply()
    }

    fun openDefaults(): Map<String, String> {
        val raw = prefs.getString(KEY_OPEN_DEFAULT, "").orEmpty()
        val out = HashMap<String, String>()
        for (part in raw.split(";")) {
            if (part.isBlank()) continue
            val key = part.substringBefore("=").trim()
            val value = part.substringAfter("=", "").trim()
            if (key.isNotEmpty() && value.isNotEmpty()) out[key] = value
        }
        return out
    }

    fun openDefaultFor(ext: String): String? {
        if (ext.isBlank()) return null
        return openDefaults()[ext.lowercase()]
    }

    fun setOpenDefault(ext: String, component: String?) {
        if (ext.isBlank()) return
        val map = HashMap(openDefaults())
        if (component.isNullOrBlank()) map.remove(ext.lowercase()) else map[ext.lowercase()] = component
        val text = map.entries.joinToString(";") { it.key + "=" + it.value }
        prefs.edit().putString(KEY_OPEN_DEFAULT, text).apply()
    }

    var closeUndo: Boolean
        get() = prefs.getBoolean(KEY_CLOSE_UNDO, true)
        set(value) = prefs.edit().putBoolean(KEY_CLOSE_UNDO, value).apply()

    var zoomPercent: Int
        get() = prefs.getInt(KEY_ZOOM, 100)
        set(value) = prefs.edit().putInt(KEY_ZOOM, value.coerceIn(50, 200)).apply()

    var adaptWidth: Boolean
        get() = prefs.getBoolean(KEY_ADAPT, true)
        set(value) = prefs.edit().putBoolean(KEY_ADAPT, value).apply()

    var thirdPartyCookie: Boolean
        get() = prefs.getBoolean(KEY_THIRD_COOKIE, true)
        set(value) = prefs.edit().putBoolean(KEY_THIRD_COOKIE, value).apply()

    var homeUrl: String
        get() = prefs.getString(KEY_HOME_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_HOME_URL, value.trim()).apply()

    var ttsRate: Int
        get() = prefs.getInt(KEY_TTS_RATE, 100)
        set(value) = prefs.edit().putInt(KEY_TTS_RATE, value.coerceIn(40, 220)).apply()

    var ttsPitch: Int
        get() = prefs.getInt(KEY_TTS_PITCH, 100)
        set(value) = prefs.edit().putInt(KEY_TTS_PITCH, value.coerceIn(50, 200)).apply()

    var doNotTrack: Boolean
        get() = prefs.getBoolean(KEY_DNT, false)
        set(value) = prefs.edit().putBoolean(KEY_DNT, value).apply()

    var httpsOnly: Boolean
        get() = prefs.getBoolean(KEY_HTTPS_ONLY, false)
        set(value) = prefs.edit().putBoolean(KEY_HTTPS_ONLY, value).apply()

    var addrBottom: Boolean
        get() = prefs.getBoolean(KEY_ADDR_BOTTOM, false)
        set(value) = prefs.edit().putBoolean(KEY_ADDR_BOTTOM, value).apply()

    var hideStatus: Boolean
        get() = prefs.getBoolean(KEY_HIDE_STATUS, false)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_STATUS, value).apply()

    var maxRefresh: Boolean
        get() = prefs.getBoolean(KEY_MAX_REFRESH, false)
        set(value) = prefs.edit().putBoolean(KEY_MAX_REFRESH, value).apply()

    var keepIncognito: Boolean
        get() = prefs.getBoolean(KEY_KEEP_INCOGNITO, false)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_INCOGNITO, value).apply()

    var blockExternal: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_EXTERNAL, false)
        set(value) = prefs.edit().putBoolean(KEY_BLOCK_EXTERNAL, value).apply()

    var bgVideo: Boolean
        get() = prefs.getBoolean(KEY_BG_VIDEO, true)
        set(value) = prefs.edit().putBoolean(KEY_BG_VIDEO, value).apply()

    var gestureBack: Boolean
        get() = prefs.getBoolean(KEY_GESTURE_BACK, true)
        set(value) = prefs.edit().putBoolean(KEY_GESTURE_BACK, value).apply()

    var hideToolbar: Boolean
        get() = prefs.getBoolean(KEY_HIDE_TOOLBAR, false)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_TOOLBAR, value).apply()

    var pullRefresh: Boolean
        get() = prefs.getBoolean(KEY_PULL_REFRESH, true)
        set(value) = prefs.edit().putBoolean(KEY_PULL_REFRESH, value).apply()

    var pullRefreshZone: Int
        get() = prefs.getInt(KEY_PULL_ZONE, 200)
        set(value) = prefs.edit().putInt(KEY_PULL_ZONE, value).apply()

    var preload: Boolean
        get() = prefs.getBoolean(KEY_PRELOAD, false)
        set(value) = prefs.edit().putBoolean(KEY_PRELOAD, value).apply()

    var darkSite: Boolean
        get() = prefs.getBoolean(KEY_DARK_SITE, false)
        set(value) = prefs.edit().putBoolean(KEY_DARK_SITE, value).apply()

    var homeBg: String
        get() = prefs.getString("home_bg", "") ?: ""
        set(value) = prefs.edit().putString("home_bg", value).apply()

    var homeBgAlpha: Int
        get() = prefs.getInt("home_bg_alpha", 100)
        set(value) = prefs.edit().putInt("home_bg_alpha", value.coerceIn(0, 100)).apply()

    var homeLogo: String
        get() = prefs.getString("home_logo", "") ?: ""
        set(value) = prefs.edit().putString("home_logo", value).apply()

    var logoWidth: Int
        get() = prefs.getInt("logo_width", 72)
        set(value) = prefs.edit().putInt("logo_width", value.coerceIn(16, 320)).apply()

    var logoHeight: Int
        get() = prefs.getInt("logo_height", 72)
        set(value) = prefs.edit().putInt("logo_height", value.coerceIn(16, 320)).apply()

    var logoRadius: Int
        get() = prefs.getInt("logo_radius", 0)
        set(value) = prefs.edit().putInt("logo_radius", value.coerceIn(0, 100)).apply()

    var searchRadius: Int
        get() = prefs.getInt("search_radius", 50)
        set(value) = prefs.edit().putInt("search_radius", value.coerceIn(0, 100)).apply()

    var searchAlpha: Int
        get() = prefs.getInt("search_alpha", 10)
        set(value) = prefs.edit().putInt("search_alpha", value.coerceIn(0, 100)).apply()

    var searchStroke: Int
        get() = prefs.getInt("search_stroke", 1)
        set(value) = prefs.edit().putInt("search_stroke", value.coerceIn(0, 8)).apply()

    var searchWidth: Int
        get() = prefs.getInt("search_width", 100)
        set(value) = prefs.edit().putInt("search_width", value.coerceIn(40, 100)).apply()

    var homeCss: String
        get() = prefs.getString("home_css", "") ?: ""
        set(value) = prefs.edit().putString("home_css", value).apply()

    var forceZoom: Boolean
        get() = prefs.getBoolean("force_zoom", true)
        set(value) = prefs.edit().putBoolean("force_zoom", value).apply()

    var allowDebug: Boolean
        get() = prefs.getBoolean("allow_debug", false)
        set(value) = prefs.edit().putBoolean("allow_debug", value).apply()

    var disableCustomTabs: Boolean
        get() = prefs.getBoolean("disable_custom_tabs", false)
        set(value) = prefs.edit().putBoolean("disable_custom_tabs", value).apply()

    var ignoreSsl: Boolean
        get() = prefs.getBoolean("ignore_ssl", false)
        set(value) = prefs.edit().putBoolean("ignore_ssl", value).apply()

    var sslTypes: String
        get() = prefs.getString("ssl_types", "untrusted,date,expired") ?: ""
        set(value) = prefs.edit().putString("ssl_types", value).apply()

    var webRtc: Boolean
        get() = prefs.getBoolean("webrtc", true)
        set(value) = prefs.edit().putBoolean("webrtc", value).apply()

    var doNotSell: Boolean
        get() = prefs.getBoolean("do_not_sell", false)
        set(value) = prefs.edit().putBoolean("do_not_sell", value).apply()

    private val MAX_TABS = 32

    fun tabs(): List<String> =
        prefs.getString(KEY_TABS, "")?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()

    fun saveTabs(tabs: List<String>) {
        val clean = tabs.filter { it.isNotBlank() }.take(MAX_TABS)
        prefs.edit().putString(KEY_TABS, clean.joinToString("\n")).apply()
    }

    var tabGroupNames: String
        get() = prefs.getString(KEY_TAB_GROUP_NAMES, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TAB_GROUP_NAMES, value).apply()

    var tabGroupFolded: String
        get() = prefs.getString(KEY_TAB_GROUP_FOLDED, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TAB_GROUP_FOLDED, value).apply()

    var tabGroupColors: String
        get() = prefs.getString(KEY_TAB_GROUP_COLORS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TAB_GROUP_COLORS, value).apply()

    var tabPinned: String
        get() = prefs.getString(KEY_TAB_PINNED, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TAB_PINNED, value).apply()

    var mutedHosts: String
        get() = prefs.getString(KEY_MUTED_HOSTS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MUTED_HOSTS, value).apply()

    var glassAlpha: Int
        get() = prefs.getInt(KEY_GLASS_ALPHA, 62)
        set(value) = prefs.edit().putInt(KEY_GLASS_ALPHA, value.coerceIn(0, 100)).apply()

    var glassBlur: Int
        get() = prefs.getInt(KEY_GLASS_BLUR, 0)
        set(value) = prefs.edit().putInt(KEY_GLASS_BLUR, value.coerceIn(0, 25)).apply()

    var cardRadius: Int
        get() = prefs.getInt(KEY_CARD_RADIUS, 18)
        set(value) = prefs.edit().putInt(KEY_CARD_RADIUS, value.coerceIn(6, 30)).apply()

    var auroraBg: Boolean
        get() = prefs.getBoolean(KEY_AURORA, true)
        set(value) = prefs.edit().putBoolean(KEY_AURORA, value).apply()

    var motionFx: Boolean
        get() = prefs.getBoolean(KEY_MOTION, true)
        set(value) = prefs.edit().putBoolean(KEY_MOTION, value).apply()

    var lastVisit: String
        get() = prefs.getString(KEY_LAST_VISIT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_VISIT, value).apply()

    var recentClosed: String
        get() = prefs.getString(KEY_RECENT_CLOSED, "") ?: ""
        set(value) = prefs.edit().putString(KEY_RECENT_CLOSED, value).apply()

    var gestureEnabled: Boolean
        get() = prefs.getBoolean(KEY_GESTURE_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_GESTURE_ENABLED, value).apply()

    var gestureLeftWidth: Int
        get() = prefs.getInt(KEY_GESTURE_LEFT, 16)
        set(value) = prefs.edit().putInt(KEY_GESTURE_LEFT, value.coerceIn(0, 64)).apply()

    var gestureRightWidth: Int
        get() = prefs.getInt(KEY_GESTURE_RIGHT, 0)
        set(value) = prefs.edit().putInt(KEY_GESTURE_RIGHT, value.coerceIn(0, 64)).apply()

    var gestureLeftAction: String
        get() = prefs.getString(KEY_GESTURE_LEFT_ACTION, "back") ?: "back"
        set(value) = prefs.edit().putString(KEY_GESTURE_LEFT_ACTION, value).apply()

    var gestureRightAction: String
        get() = prefs.getString(KEY_GESTURE_RIGHT_ACTION, "forward") ?: "forward"
        set(value) = prefs.edit().putString(KEY_GESTURE_RIGHT_ACTION, value).apply()

    var gestureTwoAction: String
        get() = prefs.getString(KEY_GESTURE_TWO_ACTION, "none") ?: "none"
        set(value) = prefs.edit().putString(KEY_GESTURE_TWO_ACTION, value).apply()

    var gestureLongAction: String
        get() = prefs.getString(KEY_GESTURE_LONG_ACTION, "none") ?: "none"
        set(value) = prefs.edit().putString(KEY_GESTURE_LONG_ACTION, value).apply()

    var activeTab: Int
        get() = prefs.getInt(KEY_ACTIVE_TAB, 0)
        set(value) = prefs.edit().putInt(KEY_ACTIVE_TAB, value).apply()


    var bottomItems: String
        get() = prefs.getString("bottom_items", "home,tabs,workbench,quick") ?: "home,tabs,workbench,quick"
        set(value) = prefs.edit().putString("bottom_items", value).apply()

    var showZoomInMenu: Boolean
        get() = prefs.getBoolean("show_zoom_menu", true)
        set(value) = prefs.edit().putBoolean("show_zoom_menu", value).apply()

    var startupEnabled: Boolean
        get() = prefs.getBoolean("startup_enabled", false)
        set(value) = prefs.edit().putBoolean("startup_enabled", value).apply()

    var startupImage: String
        get() = prefs.getString("startup_image", "") ?: ""
        set(value) = prefs.edit().putString("startup_image", value).apply()

    var startupDuration: Int
        get() = prefs.getInt("startup_duration", 3)
        set(value) = prefs.edit().putInt("startup_duration", value.coerceIn(1, 10)).apply()

    var startupStretch: Boolean
        get() = prefs.getBoolean("startup_stretch", false)
        set(value) = prefs.edit().putBoolean("startup_stretch", value).apply()

    var startupBorder: Int
        get() = prefs.getInt("startup_border", 0xFF000000.toInt())
        set(value) = prefs.edit().putInt("startup_border", value).apply()

    var startupMusic: String
        get() = prefs.getString("startup_music", "") ?: ""
        set(value) = prefs.edit().putString("startup_music", value).apply()

    var startupHintType: Int
        get() = prefs.getInt("startup_hint_type", 0)
        set(value) = prefs.edit().putInt("startup_hint_type", value).apply()

    var startupHintText: String
        get() = prefs.getString("startup_hint_text", "") ?: ""
        set(value) = prefs.edit().putString("startup_hint_text", value).apply()

    var startupHitokotoType: String
        get() = prefs.getString("startup_hitokoto_type", "a") ?: "a"
        set(value) = prefs.edit().putString("startup_hitokoto_type", value).apply()

    var lockEnabled: Boolean
        get() = prefs.getBoolean("lock_enabled", false)
        set(value) = prefs.edit().putBoolean("lock_enabled", value).apply()

    var lockHash: String
        get() = prefs.getString("lock_hash", "") ?: ""
        set(value) = prefs.edit().putString("lock_hash", value).apply()

    var lockSalt: String
        get() = prefs.getString("lock_salt", "") ?: ""
        set(value) = prefs.edit().putString("lock_salt", value).apply()

    var eyeEnabled: Boolean
        get() = prefs.getBoolean("eye_enabled", false)
        set(value) = prefs.edit().putBoolean("eye_enabled", value).apply()

    var eyeStrength: Int
        get() = prefs.getInt("eye_strength", 30)
        set(value) = prefs.edit().putInt("eye_strength", value.coerceIn(0, 100)).apply()

    var screenProtect: Boolean
        get() = prefs.getBoolean("screen_protect", false)
        set(value) = prefs.edit().putBoolean("screen_protect", value).apply()

    var randomUa: Boolean
        get() = prefs.getBoolean("random_ua", false)
        set(value) = prefs.edit().putBoolean("random_ua", value).apply()

    var scriptLibSource: String
        get() = prefs.getString("script_lib_source", "") ?: ""
        set(value) = prefs.edit().putString("script_lib_source", value).apply()

    var homeThemeId: String
        get() = prefs.getString("home_theme_id", "") ?: ""
        set(value) = prefs.edit().putString("home_theme_id", value).apply()

    var presetId: String
        get() = prefs.getString("preset_id", "") ?: ""
        set(value) = prefs.edit().putString("preset_id", value).apply()

    var scriptLibMirror: String
        get() = prefs.getString("script_lib_mirror", "") ?: ""
        set(value) = prefs.edit().putString("script_lib_mirror", value).apply()

    var scriptLibLastGood: String
        get() = prefs.getString("script_lib_last_good", "") ?: ""
        set(value) = prefs.edit().putString("script_lib_last_good", value).apply()

    var videoEnhance: Boolean
        get() = prefs.getBoolean("video_enhance", true)
        set(value) = prefs.edit().putBoolean("video_enhance", value).apply()

    var videoSpeed: Float
        get() = prefs.getFloat("video_speed", 1f)
        set(value) = prefs.edit().putFloat("video_speed", value.coerceIn(0.25f, 4f)).apply()

    var sniffEnabled: Boolean
        get() = prefs.getBoolean("sniff_enabled", true)
        set(value) = prefs.edit().putBoolean("sniff_enabled", value).apply()

    var devtoolsIntercept: Boolean
        get() = prefs.getBoolean("devtools_intercept", false)
        set(value) = prefs.edit().putBoolean("devtools_intercept", value).apply()

    var tapEnabled: Boolean
        get() = prefs.getBoolean("tap_enabled", false)
        set(value) = prefs.edit().putBoolean("tap_enabled", value).apply()

    var tapBlockAll: Boolean
        get() = prefs.getBoolean("tap_block_all", false)
        set(value) = prefs.edit().putBoolean("tap_block_all", value).apply()

    var tapBlock: String
        get() = prefs.getString("tap_block", "").orEmpty()
        set(value) = prefs.edit().putString("tap_block", value).apply()

    var tapRules: String
        get() = prefs.getString("tap_rules", "").orEmpty()
        set(value) = prefs.edit().putString("tap_rules", value).apply()

    fun ensureBottomQuick() {
        val current = bottomItems.split(",").map { it.trim() }.filter { it.isNotBlank() }
        if (current.isEmpty()) {
            bottomItems = "home,tabs,panel"
            prefs.edit().putBoolean("bottom_quick_v1", true).apply()
            return
        }
        val migrated = ArrayList<String>()
        for (id in current) {
            val mapped = if (id == "workbench" || id == "quick") "panel" else id
            if (mapped !in migrated) migrated.add(mapped)
        }
        val joined = migrated.joinToString(",")
        if (joined != current.joinToString(",")) bottomItems = joined
        prefs.edit().putBoolean("bottom_quick_v1", true).apply()
    }

    var privacyDefaultOn: Boolean
        get() = prefs.getBoolean("privacy_default_on", false)
        set(value) = prefs.edit().putBoolean("privacy_default_on", value).apply()

    var privacyNoStore: Boolean
        get() = prefs.getBoolean("privacy_no_store", true)
        set(value) = prefs.edit().putBoolean("privacy_no_store", value).apply()

    var privacyExitMode: Int
        get() = prefs.getInt("privacy_exit_mode", 1).coerceIn(0, 2)
        set(value) = prefs.edit().putInt("privacy_exit_mode", value.coerceIn(0, 2)).apply()

    var privacyPin: String
        get() = prefs.getString("privacy_pin", "") ?: ""
        set(value) = prefs.edit().putString("privacy_pin", value).apply()

    var privacyTabs: String
        get() = prefs.getString("privacy_tabs", "") ?: ""
        set(value) = prefs.edit().putString("privacy_tabs", value).apply()

    var privacyLastActive: Boolean
        get() = prefs.getBoolean("privacy_last_active", false)
        set(value) = prefs.edit().putBoolean("privacy_last_active", value).apply()

    var privacyActiveTab: Int
        get() = prefs.getInt("privacy_active_tab", 0)
        set(value) = prefs.edit().putInt("privacy_active_tab", value).apply()

    fun privacyTabList(): List<String> =
        privacyTabs.split("\n").filter { it.isNotBlank() }

    fun savePrivacyTabs(tabs: List<String>) {
        val clean = tabs.filter { it.isNotBlank() }.take(MAX_TABS)
        prefs.edit().putString("privacy_tabs", clean.joinToString("\n")).apply()
    }

    var clearOnExit: Boolean
        get() = prefs.getBoolean("clear_on_exit", false)
        set(value) = prefs.edit().putBoolean("clear_on_exit", value).apply()

    var translateTo: String
        get() = prefs.getString("translate_to", "zh-Hans") ?: "zh-Hans"
        set(value) = prefs.edit().putString("translate_to", value).apply()

    var adblockBuiltin: Boolean
        get() = prefs.getBoolean("adblock_builtin", true)
        set(value) = prefs.edit().putBoolean("adblock_builtin", value).apply()

    var autoExpand: Boolean
        get() = prefs.getBoolean("auto_expand", false)
        set(value) = prefs.edit().putBoolean("auto_expand", value).apply()

    var ruleAutoDays: Int
        get() = prefs.getInt("rule_auto_days", 1)
        set(value) = prefs.edit().putInt("rule_auto_days", value).apply()

    var adblockCount: Int
        get() = prefs.getInt("adblock_count", 0)
        set(value) = prefs.edit().putInt("adblock_count", value).apply()

    var adblockBytes: Long
        get() = prefs.getLong("adblock_bytes", 0L)
        set(value) = prefs.edit().putLong("adblock_bytes", value).apply()

    var previewCache: Boolean
        get() = prefs.getBoolean("preview_cache", false)
        set(value) = prefs.edit().putBoolean("preview_cache", value).apply()

    var previewAutoRefresh: Boolean
        get() = prefs.getBoolean("preview_auto_refresh", true)
        set(value) = prefs.edit().putBoolean("preview_auto_refresh", value).apply()

    var previewLimitMb: Int
        get() = prefs.getInt("preview_limit_mb", 64)
        set(value) = prefs.edit().putInt("preview_limit_mb", value.coerceIn(8, 512)).apply()

    var downloadTreeUri: String
        get() = prefs.getString("download_tree_uri", "") ?: ""
        set(value) = prefs.edit().putString("download_tree_uri", value).apply()

    var readLater: String
        get() = prefs.getString("read_later", "") ?: ""
        set(value) = prefs.edit().putString("read_later", value).apply()

    var restoreUrl: String
        get() = prefs.getString("restore_url", "") ?: ""
        set(value) = prefs.edit().putString("restore_url", value).apply()

    var adblockHosts: String
        get() = prefs.getString("adblock_hosts", "") ?: ""
        set(value) = prefs.edit().putString("adblock_hosts", value).apply()


    var translateGlossary: String
        get() = prefs.getString("translate_glossary", "") ?: ""
        set(value) = prefs.edit().putString("translate_glossary", value).apply()

    var fpCanvas: Boolean
        get() = prefs.getBoolean("fp_canvas", false)
        set(value) = prefs.edit().putBoolean("fp_canvas", value).apply()

    var fpWebgl: Boolean
        get() = prefs.getBoolean("fp_webgl", false)
        set(value) = prefs.edit().putBoolean("fp_webgl", value).apply()

    var fpAudio: Boolean
        get() = prefs.getBoolean("fp_audio", false)
        set(value) = prefs.edit().putBoolean("fp_audio", value).apply()

    var fpTimezone: Boolean
        get() = prefs.getBoolean("fp_timezone", false)
        set(value) = prefs.edit().putBoolean("fp_timezone", value).apply()

    var fpRects: Boolean
        get() = prefs.getBoolean("fp_rects", false)
        set(value) = prefs.edit().putBoolean("fp_rects", value).apply()

    var mixedContent: Int
        get() = prefs.getInt("mixed_content", 0)
        set(value) = prefs.edit().putInt("mixed_content", value.coerceIn(0, 2)).apply()

    var aiConfirmWrites: Boolean
        get() = prefs.getBoolean("ai_confirm_writes", false)
        set(value) = prefs.edit().putBoolean("ai_confirm_writes", value).apply()

    var aiProvider: String
        get() = prefs.getString("ai_provider", "builtin")?.takeIf { it.isNotBlank() } ?: "builtin"
        set(value) = prefs.edit().putString("ai_provider", value).apply()

    var aiBaseUrl: String
        get() = prefs.getString("ai_base_url", "") ?: ""
        set(value) = prefs.edit().putString("ai_base_url", value).apply()

    var aiKey: String
        get() = prefs.getString("ai_key", "") ?: ""
        set(value) = prefs.edit().putString("ai_key", value).apply()

    var aiModel: String
        get() = prefs.getString("ai_model", "") ?: ""
        set(value) = prefs.edit().putString("ai_model", value).apply()

    var aiPrompt: String
        get() = prefs.getString("ai_prompt", "") ?: ""
        set(value) = prefs.edit().putString("ai_prompt", value).apply()

    var aiWebEnabled: Boolean
        get() = prefs.getBoolean("ai_web_enabled", true)
        set(value) = prefs.edit().putBoolean("ai_web_enabled", value).apply()

    var aiExperimental: Boolean
        get() = prefs.getBoolean("ai_experimental", false)
        set(value) = prefs.edit().putBoolean("ai_experimental", value).apply()

    var aiFabHidden: Boolean
        get() = !aiFabVisible
        set(value) {
            aiFabVisible = !value
        }

    var aiFabVisible: Boolean
        get() = prefs.getBoolean("ai_fab_visible_v2", false)
        set(value) = prefs.edit().putBoolean("ai_fab_visible_v2", value).apply()

    var aiWebUrl: String
        get() = prefs.getString("ai_web_url", "")?.takeIf { it.isNotBlank() } ?: BrowserDefaults.AI_WEB_URL
        set(value) = prefs.edit().putString("ai_web_url", value).apply()

    var aiWebFallbacks: String
        get() = prefs.getString("ai_web_fallbacks", "")?.takeIf { it.isNotBlank() }
            ?: "https://gpt.me/zh/chat\nhttps://chagpt.ai/zh/chat\nhttps://nokeep.ai/chat?lang=zh"
        set(value) = prefs.edit().putString("ai_web_fallbacks", value.trim()).apply()

    var aiStepLimit: Boolean
        get() = prefs.getBoolean("ai_step_limit", false)
        set(value) = prefs.edit().putBoolean("ai_step_limit", value).apply()

    var aiSearchEngine: String
        get() = prefs.getString("ai_search_engine", "").orEmpty().ifBlank { "bing" }
        set(value) = prefs.edit().putString("ai_search_engine", value.trim()).apply()

    var aiSearchCustom: String
        get() = prefs.getString("ai_search_custom", "").orEmpty()
        set(value) = prefs.edit().putString("ai_search_custom", value.trim()).apply()

    var aiLocks: String
        get() = prefs.getString("ai_locks", "").orEmpty().ifBlank { "[]" }
        set(value) = prefs.edit().putString("ai_locks", value).apply()

    var aiHttpEnabled: Boolean
        get() = prefs.getBoolean("ai_http_enabled", true)
        set(value) = prefs.edit().putBoolean("ai_http_enabled", value).apply()

    var aiEngines: String
        get() = prefs.getString("ai_engines", "").orEmpty()
        set(value) = prefs.edit().putString("ai_engines", value.trim()).apply()

    var aiWebManual: String
        get() = prefs.getString("ai_web_manual", "").orEmpty()
        set(value) = prefs.edit().putString("ai_web_manual", value.trim()).apply()

    var aiWebAutoFallback: Boolean
        get() = prefs.getBoolean("ai_web_auto_fallback", true)
        set(value) = prefs.edit().putBoolean("ai_web_auto_fallback", value).apply()

    var aiAllowDom: Boolean
        get() = prefs.getBoolean("ai_allow_dom", true)
        set(value) = prefs.edit().putBoolean("ai_allow_dom", value).apply()

    var aiFullPower: Boolean
        get() = prefs.getBoolean("ai_full_power", true)
        set(value) = prefs.edit().putBoolean("ai_full_power", value).apply()

    var aiAllowScript: Boolean
        get() = prefs.getBoolean("ai_allow_script", true)
        set(value) = prefs.edit().putBoolean("ai_allow_script", value).apply()

    var aiAllowNav: Boolean
        get() = prefs.getBoolean("ai_allow_nav", true)
        set(value) = prefs.edit().putBoolean("ai_allow_nav", value).apply()

    var aiAllowSettings: Boolean
        get() = prefs.getBoolean("ai_allow_settings", true)
        set(value) = prefs.edit().putBoolean("ai_allow_settings", value).apply()

    var aiAllowClipboard: Boolean
        get() = prefs.getBoolean("ai_allow_clipboard", true)
        set(value) = prefs.edit().putBoolean("ai_allow_clipboard", value).apply()

    var translateEngine: String
        get() = prefs.getString("translate_engine", "smart") ?: "smart"
        set(value) = prefs.edit().putString("translate_engine", value).apply()

    var translateLocalMode: String
        get() = prefs.getString("translate_local_mode", "off") ?: "off"
        set(value) = prefs.edit().putString("translate_local_mode", value).apply()

    var translateLive: Boolean
        get() = prefs.getBoolean("translate_live", false)
        set(value) = prefs.edit().putBoolean("translate_live", value).apply()

    var menuMainVersion: Int
        get() = prefs.getInt("menu_main_ver", 0)
        set(value) = prefs.edit().putInt("menu_main_ver", value).apply()

    var translateFrom: String
        get() = prefs.getString("translate_from", "auto") ?: "auto"
        set(value) = prefs.edit().putString("translate_from", value).apply()

    var translateSkipSame: Boolean
        get() = prefs.getBoolean("translate_skip_same", true)
        set(value) = prefs.edit().putBoolean("translate_skip_same", value).apply()

    var translateAutoHosts: String
        get() = prefs.getString("translate_auto_hosts", "") ?: ""
        set(value) = prefs.edit().putString("translate_auto_hosts", value).apply()

    fun autoTranslateHosts(): MutableSet<String> {
        val set = linkedSetOf<String>()
        translateAutoHosts.split(",").forEach { if (it.isNotBlank()) set.add(it.trim()) }
        return set
    }

    fun isAutoTranslateHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        return autoTranslateHosts().contains(host)
    }

    fun setAutoTranslateHost(host: String?, on: Boolean) {
        if (host.isNullOrBlank()) return
        val set = autoTranslateHosts()
        if (on) set.add(host) else set.remove(host)
        translateAutoHosts = set.joinToString(",")
    }

    var externalPlayerPkg: String
        get() = prefs.getString("external_player_pkg", "") ?: ""
        set(value) = prefs.edit().putString("external_player_pkg", value).apply()

    var reverseSources: String
        get() = prefs.getString("reverse_sources", "") ?: ""
        set(value) = prefs.edit().putString("reverse_sources", value).apply()

    var menuMain: String
        get() = prefs.getString("menu_main", "") ?: ""
        set(value) = prefs.edit().putString("menu_main", value).apply()

    var menuLong: String
        get() = prefs.getString("menu_long", "") ?: ""
        set(value) = prefs.edit().putString("menu_long", value).apply()

    var homeHitokoto: Boolean
        get() = prefs.getBoolean("home_hitokoto", true)
        set(value) = prefs.edit().putBoolean("home_hitokoto", value).apply()

    var homeHitokotoText: String
        get() = prefs.getString("home_hitokoto_text", "") ?: ""
        set(value) = prefs.edit().putString("home_hitokoto_text", value).apply()

    var consoleEnabled: Boolean
        get() = prefs.getBoolean("console_enabled", true)
        set(value) = prefs.edit().putBoolean("console_enabled", value).apply()

    var scriptMaster: Boolean
        get() = prefs.getBoolean("script_master", true)
        set(value) = prefs.edit().putBoolean("script_master", value).apply()

    var fullscreenLandscape: Boolean
        get() = prefs.getBoolean("fullscreen_landscape", true)
        set(value) = prefs.edit().putBoolean("fullscreen_landscape", value).apply()

    var orientation: Int
        get() = prefs.getInt("orientation_mode", 0)
        set(value) = prefs.edit().putInt("orientation_mode", value).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean("keep_screen_on", false)
        set(value) = prefs.edit().putBoolean("keep_screen_on", value).apply()

    var readerHint: Boolean
        get() = prefs.getBoolean("reader_hint", false)
        set(value) = prefs.edit().putBoolean("reader_hint", value).apply()

    var profileName: String
        get() = prefs.getString("profile_name", "") ?: ""
        set(value) = prefs.edit().putString("profile_name", value).apply()

    var profileEmail: String
        get() = prefs.getString("profile_email", "") ?: ""
        set(value) = prefs.edit().putString("profile_email", value).apply()

    var profileAvatar: String
        get() = prefs.getString("profile_avatar", "") ?: ""
        set(value) = prefs.edit().putString("profile_avatar", value).apply()

    var autoSync: Boolean
        get() = prefs.getBoolean("auto_sync", false)
        set(value) = prefs.edit().putBoolean("auto_sync", value).apply()

    const val SYNC_KINDS = "history,bookmarks,quick,settings,scripts,cookies,cache,device,ai,sites,vpn,themes,tools"

    var syncKinds: String
        get() = prefs.getString("sync_kinds", SYNC_KINDS) ?: ""
        set(value) = prefs.edit().putString("sync_kinds", value).apply()

    var autofill: Boolean
        get() = prefs.getBoolean("autofill", true)
        set(value) = prefs.edit().putBoolean("autofill", value).apply()

    var savePrompt: Boolean
        get() = prefs.getBoolean("save_prompt", true)
        set(value) = prefs.edit().putBoolean("save_prompt", value).apply()

    var siteNotify: Boolean
        get() = prefs.getBoolean("site_notify", true)
        set(value) = prefs.edit().putBoolean("site_notify", value).apply()

    var language: String
        get() = prefs.getString("language", "system") ?: "system"
        set(value) = prefs.edit().putString("language", value).apply()

    var a11yFontScale: Int
        get() = prefs.getInt("a11y_font_scale", 100)
        set(value) = prefs.edit().putInt("a11y_font_scale", value.coerceIn(70, 200)).apply()

    var a11yHighContrast: Boolean
        get() = prefs.getBoolean("a11y_high_contrast", false)
        set(value) = prefs.edit().putBoolean("a11y_high_contrast", value).apply()

    var a11yReduceMotion: Boolean
        get() = prefs.getBoolean("a11y_reduce_motion", false)
        set(value) = prefs.edit().putBoolean("a11y_reduce_motion", value).apply()

    var a11yBoldText: Boolean
        get() = prefs.getBoolean("a11y_bold", false)
        set(value) = prefs.edit().putBoolean("a11y_bold", value).apply()

    var githubToken: String
        get() = prefs.getString("github_token", "") ?: ""
        set(value) = prefs.edit().putString("github_token", value).apply()

    var githubRepo: String
        get() = prefs.getString("github_repo", "nobody-browser-backup") ?: "nobody-browser-backup"
        set(value) = prefs.edit().putString("github_repo", value).apply()

    var syncAt: Long
        get() = prefs.getLong("sync_at", 0L)
        set(value) = prefs.edit().putLong("sync_at", value).apply()

    var syncLocalAt: Long
        get() = prefs.getLong("sync_local_at", 0L)
        set(value) = prefs.edit().putLong("sync_local_at", value).apply()

    var cloudKeep: Int
        get() = prefs.getInt("cloud_keep", 5).coerceIn(BrowserCloud.KEEP_MIN, BrowserCloud.KEEP_MAX)
        set(value) = prefs.edit().putInt("cloud_keep", value.coerceIn(BrowserCloud.KEEP_MIN, BrowserCloud.KEEP_MAX)).apply()

    var syncOverwrite: Boolean
        get() = prefs.getBoolean("sync_overwrite", false)
        set(value) = prefs.edit().putBoolean("sync_overwrite", value).apply()

    var cloudLogin: String
        get() = prefs.getString("cloud_login", "") ?: ""
        set(value) = prefs.edit().putString("cloud_login", value).apply()

    var pendingTabsRestore: Boolean
        get() = prefs.getBoolean("pending_tabs_restore", false)
        set(value) = prefs.edit().putBoolean("pending_tabs_restore", value).apply()

    fun snapshot(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        prefs.all.forEach { (key, value) ->
            if (key == "github_token") return@forEach
            if (value is String) out[key] = "s:" + value
            if (value is Boolean) out[key] = "b:" + value
            if (value is Int) out[key] = "i:" + value
            if (value is Long) out[key] = "l:" + value
        }
        return out
    }

    fun restore(map: Map<String, String>, overwrite: Boolean) {
        val editor = prefs.edit()
        map.forEach { (key, raw) ->
            if (key == "github_token") return@forEach
            if (!overwrite && prefs.contains(key)) return@forEach
            val value = raw.substringAfter(":", "")
            when {
                raw.startsWith("s:") -> editor.putString(key, value)
                raw.startsWith("b:") -> editor.putBoolean(key, value.toBoolean())
                raw.startsWith("i:") -> value.toIntOrNull()?.let { editor.putInt(key, it) }
                raw.startsWith("l:") -> value.toLongOrNull()?.let { editor.putLong(key, it) }
            }
        }
        editor.apply()
    }

    fun downloadDir(): String =
        android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).absolutePath

    fun engines(): List<SearchEngine> {
        val raw = prefs.getString(KEY_ENGINES, null) ?: return BrowserDefaults.engines
        return runCatching {
            val arr = gson.fromJson(raw, Array<SearchEngine>::class.java)?.toList()
            if (arr.isNullOrEmpty()) BrowserDefaults.engines else arr
        }.getOrElse { BrowserDefaults.engines }
    }

    fun saveEngines(list: List<SearchEngine>) {
        prefs.edit().putString(KEY_ENGINES, gson.toJson(list)).apply()
    }

    fun engine(id: String = currentEngineId): SearchEngine {
        val list = engines()
        return list.firstOrNull { it.id == id }
            ?: list.firstOrNull { it.id == BrowserDefaults.DEFAULT_ENGINE }
            ?: list.first()
    }

    fun addEngine(name: String, template: String): SearchEngine? {
        val trimmed = name.trim()
        val url = template.trim()
        if (trimmed.isEmpty() || !url.contains("%s")) return null
        val item = SearchEngine("e_" + System.currentTimeMillis(), trimmed, url, false)
        saveEngines(engines() + item)
        return item
    }

    fun updateEngine(item: SearchEngine) {
        saveEngines(engines().map { if (it.id == item.id) item else it })
    }

    fun removeEngine(id: String) {
        saveEngines(engines().filter { it.id != id })
        if (currentEngineId == id) currentEngineId = "google"
    }

    fun quick(): List<QuickItem> {
        val raw = prefs.getString(KEY_QUICK, null)
        val list = if (raw == null) {
            BrowserDefaults.quick
        } else {
            runCatching {
                val arr = gson.fromJson(raw, Array<QuickItem>::class.java)?.toList()
                if (arr.isNullOrEmpty()) BrowserDefaults.quick else arr
            }.getOrElse { BrowserDefaults.quick }
        }
        return seedQuick(list)
    }

    private fun seedQuick(list: List<QuickItem>): List<QuickItem> {
        if (prefs.getBoolean(KEY_QUICK_SEEDED, false)) return list
        prefs.edit().putBoolean(KEY_QUICK_SEEDED, true).apply()
        val have = list.map { it.url.trim().trimEnd('/').lowercase() }.toHashSet()
        val add = BrowserDefaults.seedQuick.filter { it.url.trim().trimEnd('/').lowercase() !in have }
        if (add.isEmpty()) return list
        val merged = list + add
        runCatching { saveQuick(merged) }
        return merged
    }

    var quickTakeBookmarks: Boolean
        get() = prefs.getBoolean(KEY_QUICK_TAKE_BOOKMARKS, false)
        set(value) = prefs.edit().putBoolean(KEY_QUICK_TAKE_BOOKMARKS, value).apply()

    fun quickWithBookmarks(limit: Int = 8): List<QuickItem> {
        val base = quick()
        if (!quickTakeBookmarks) return base
        val seen = base.map { it.url.trim().trimEnd('/') }.toHashSet()
        val extra = ArrayList<QuickItem>()
        for (entry in bookmarks()) {
            val url = entry.url.trim()
            val key = url.trimEnd('/')
            if (key.isBlank() || key in seen) continue
            seen.add(key)
            extra.add(QuickItem("bm-" + entry.id, entry.title.ifBlank { url }, url, "", true))
            if (extra.size >= limit) break
        }
        return base + extra
    }

    fun saveQuick(list: List<QuickItem>) {
        prefs.edit().putString(KEY_QUICK, gson.toJson(list)).apply()
    }

    fun resetQuick() = prefs.edit().remove(KEY_QUICK).apply()

    fun history(): List<HistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            gson.fromJson(raw, Array<HistoryEntry>::class.java)?.toList() ?: emptyList()
        }.getOrElse { emptyList() }
    }

    fun recordHistory(title: String, url: String) {
        if (url.isBlank() || url.startsWith("about:")) return
        val list = history().toMutableList()
        val now = System.currentTimeMillis()
        val first = list.firstOrNull()
        if (first != null && first.url == url && now - first.at < 60_000L) {
            list[0] = first.copy(title = title.ifBlank { first.title }, at = now)
        } else {
            list.add(0, HistoryEntry("h_" + now + "_" + (1000..9999).random(), title, url, now))
        }
        while (list.size > HISTORY_LIMIT) list.removeAt(list.size - 1)
        prefs.edit().putString(KEY_HISTORY, gson.toJson(list)).apply()
    }

    fun deleteHistory(ids: Set<String>) {
        if (ids.isEmpty()) return
        saveHistory(history().filter { it.id !in ids })
    }

    fun clearHistoryBefore(before: Long) {
        saveHistory(history().filter { it.at >= before })
    }

    fun saveHistory(list: List<HistoryEntry>) {
        prefs.edit().putString(KEY_HISTORY, gson.toJson(list.take(BrowserLimits.HISTORY))).apply()
    }

    fun aiHistory(): List<AiHistoryEntry> {
        val raw = prefs.getString(KEY_AI_HISTORY, null) ?: return emptyList()
        return runCatching {
            gson.fromJson(raw, Array<AiHistoryEntry>::class.java)?.toList() ?: emptyList()
        }.getOrElse { emptyList() }
    }

    fun addAiHistory(task: String, result: String, ok: Boolean) {
        if (task.isBlank()) return
        val list = aiHistory().toMutableList()
        val item = AiHistoryEntry(
            "ai_" + System.currentTimeMillis() + "_" + (1000..9999).random(),
            task,
            result,
            ok,
            System.currentTimeMillis(),
        )
        list.add(0, item)
        while (list.size > AI_HISTORY_LIMIT) list.removeAt(list.size - 1)
        prefs.edit().putString(KEY_AI_HISTORY, gson.toJson(list)).apply()
    }

    fun deleteAiHistory(ids: Set<String>) {
        if (ids.isEmpty()) return
        saveAiHistory(aiHistory().filter { it.id !in ids })
    }

    fun clearAiHistory() {
        prefs.edit().remove(KEY_AI_HISTORY).apply()
    }

    fun replaceAiHistory(list: List<AiHistoryEntry>) {
        saveAiHistory(list.take(AI_HISTORY_LIMIT))
    }

    fun aiConfig(): Map<String, String> = mapOf(
        "provider" to aiProvider,
        "baseUrl" to aiBaseUrl,
        "key" to aiKey,
        "model" to aiModel,
        "prompt" to aiPrompt,
        "webUrl" to aiWebUrl,
        "allowDom" to aiAllowDom.toString(),
        "webEnabled" to aiWebEnabled.toString(),
    )

    fun restoreAiConfig(map: Map<String, String>, overwrite: Boolean) {
        if (overwrite || aiProvider.isBlank()) aiProvider = map["provider"] ?: aiProvider
        if (overwrite || aiBaseUrl.isBlank()) aiBaseUrl = map["baseUrl"] ?: aiBaseUrl
        if (overwrite || aiKey.isBlank()) aiKey = map["key"] ?: aiKey
        if (overwrite || aiModel.isBlank()) aiModel = map["model"] ?: aiModel
        if (overwrite || aiPrompt.isBlank()) aiPrompt = map["prompt"] ?: aiPrompt
        if (overwrite || aiWebUrl.isBlank()) aiWebUrl = map["webUrl"] ?: aiWebUrl
        aiAllowDom = map["allowDom"]?.toBoolean() ?: aiAllowDom
        aiWebEnabled = map["webEnabled"]?.toBoolean() ?: aiWebEnabled
    }

    private fun saveAiHistory(list: List<AiHistoryEntry>) {
        prefs.edit().putString(KEY_AI_HISTORY, gson.toJson(list.take(AI_HISTORY_LIMIT))).apply()
    }

    fun groups(): List<BookmarkGroup> {
        val raw = prefs.getString(KEY_GROUPS, null)
        val list = runCatching {
            gson.fromJson(raw, Array<BookmarkGroup>::class.java)?.toList()
        }.getOrNull()
        if (list.isNullOrEmpty()) {
            val base = listOf(BookmarkGroup(BrowserDefaults.GROUP_DEFAULT, "默认分组"))
            saveGroups(base)
            return base
        }
        return list
    }

    fun saveGroups(list: List<BookmarkGroup>) {
        prefs.edit().putString(KEY_GROUPS, gson.toJson(list)).apply()
    }

    fun addGroup(name: String): BookmarkGroup? {
        val n = name.trim()
        if (n.isEmpty()) return null
        val item = BookmarkGroup("g_" + System.currentTimeMillis(), n)
        saveGroups(groups() + item)
        return item
    }

    fun renameGroup(id: String, name: String) {
        saveGroups(groups().map { if (it.id == id) it.copy(name = name) else it })
    }

    fun removeGroup(id: String) {
        if (id == BrowserDefaults.GROUP_DEFAULT) return
        saveGroups(groups().filter { it.id != id })
        saveBookmarks(bookmarks().filter { it.groupId != id })
    }

    fun bookmarks(): List<BookmarkEntry> {
        val raw = prefs.getString(KEY_BOOKMARKS, null) ?: return emptyList()
        return runCatching {
            gson.fromJson(raw, Array<BookmarkEntry>::class.java)?.toList() ?: emptyList()
        }.getOrElse { emptyList() }
    }

    fun saveBookmarks(list: List<BookmarkEntry>) {
        prefs.edit().putString(KEY_BOOKMARKS, gson.toJson(list)).apply()
    }

    fun addBookmark(title: String, url: String, groupId: String = BrowserDefaults.GROUP_DEFAULT): Boolean {
        if (url.isBlank()) return false
        val list = bookmarks()
        if (list.any { it.url == url && it.groupId == groupId }) return false
        val item = BookmarkEntry(
            "b_" + System.currentTimeMillis(),
            title.ifBlank { url },
            url,
            groupId,
            System.currentTimeMillis(),
        )
        saveBookmarks(listOf(item) + list)
        return true
    }

    fun deleteBookmarks(ids: Set<String>) {
        if (ids.isEmpty()) return
        saveBookmarks(bookmarks().filter { it.id !in ids })
    }

    fun moveBookmarks(ids: Set<String>, groupId: String) {
        if (ids.isEmpty()) return
        saveBookmarks(bookmarks().map { if (it.id in ids) it.copy(groupId = groupId) else it })
    }

    data class ExportPayload(
        val history: List<HistoryEntry>,
        val groups: List<BookmarkGroup>,
        val bookmarks: List<BookmarkEntry>,
    )

    fun exportJson(): String = gson.toJson(
        ExportPayload(history(), groups(), bookmarks())
    )

    fun importJson(raw: String, merge: Boolean): Boolean {
        return runCatching {
            val payload = gson.fromJson(raw, ExportPayload::class.java) ?: return false
            if (merge) {
                val oldHistory = history()
                val mergedHistory = (payload.history + oldHistory)
                    .distinctBy { it.id }
                    .sortedByDescending { it.at }
                saveHistory(mergedHistory)
                val oldGroups = groups()
                val groupMap = HashMap<String, String>()
                val newGroups = oldGroups.toMutableList()
                for (group in payload.groups ?: emptyList()) {
                    val exist = oldGroups.firstOrNull { it.name == group.name }
                    if (exist != null) {
                        groupMap[group.id] = exist.id
                    } else {
                        newGroups.add(group)
                        groupMap[group.id] = group.id
                    }
                }
                saveGroups(newGroups)
                val oldBookmarks = bookmarks()
                val incoming = (payload.bookmarks ?: emptyList()).map {
                    it.copy(groupId = groupMap[it.groupId] ?: BrowserDefaults.GROUP_DEFAULT)
                }
                saveBookmarks((incoming + oldBookmarks).distinctBy { it.id })
            } else {
                saveHistory(payload.history ?: emptyList())
                val groups = payload.groups?.takeIf { it.isNotEmpty() }
                    ?: listOf(BookmarkGroup(BrowserDefaults.GROUP_DEFAULT, "默认分组"))
                saveGroups(groups)
                saveBookmarks(payload.bookmarks ?: emptyList())
            }
            true
        }.getOrElse { false }
    }

    const val DOWNLOAD_BUILTIN = 0
    const val DOWNLOAD_SYSTEM = 1
    const val DOWNLOAD_EXTERNAL = 2
}