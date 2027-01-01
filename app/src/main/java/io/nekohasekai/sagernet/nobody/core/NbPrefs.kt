package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.content.SharedPreferences
import io.nekohasekai.sagernet.ktx.app

object NbPrefs {

    private const val PREF = "nobody_prefs_v1"
    private const val KEY_AUTO_IMPROVE = "auto_improve"
    private const val KEY_AUTO_HEAL = "auto_heal"
    private const val KEY_FILTER = "list_filter"
    private const val KEY_LAST_CLEAN = "last_clean_at"
    private const val KEY_SORT = "sort_mode"
    private const val KEY_AUTO_CONNECT = "auto_connect_last"
    private const val KEY_ROUTE_MODE = "route_mode"
    private const val KEY_SYNC_HOURS = "sync_hours"
    private const val KEY_SYNC_WIFI_ONLY = "sync_wifi_only"
    private const val KEY_PROBE_TIMEOUT = "probe_timeout_ms"
    private const val KEY_PROBE_CONCURRENCY = "probe_concurrency"
    private const val KEY_PROBE_URL = "probe_url"
    private const val KEY_REGION = "region_filter"
    private const val KEY_BOOT_CONNECT = "boot_connect"
    private const val KEY_PREFER_REGION = "prefer_region"
    private const val KEY_SOURCE_FILTER = "source_filter"
    private const val KEY_TAG_FILTER = "tag_filter"
    private const val KEY_EGRESS_CHECK = "egress_check"
    private const val KEY_EGRESS_URL = "egress_url"
    private const val KEY_EGRESS_TIMEOUT = "egress_timeout"
    private const val KEY_MAX_PING = "max_ping_filter"
    private const val KEY_NODE_VIEW = "node_view_mode"
    private const val KEY_LOCKED_ID = "locked_proxy_id"
    private const val KEY_SYNC_VIA_PROXY = "sync_via_proxy"
    private const val KEY_AUTO_SYNC = "auto_sync"
    private const val KEY_TERM_HISTORY = "term_history"
    private const val KEY_TERM_FONT = "term_font_sp"
    private const val KEY_TERM_KEYS = "term_keys_show"
    private const val KEY_TERM_SCROLL = "term_auto_scroll"
    private const val KEY_TERM_CHANNEL_BROWSER = "term_default_channel_browser"

    const val FILTER_ALL = 0
    const val FILTER_FAV = 1
    const val FILTER_ALIVE = 2
    const val FILTER_DEAD = 3

    const val SORT_PING = 0
    const val SORT_NAME = 1
    const val SORT_FAV = 2
    const val SORT_STABLE = 3

    private val prefs: SharedPreferences by lazy {
        app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }

    var autoImprove: Boolean
        get() = prefs.getBoolean(KEY_AUTO_IMPROVE, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_IMPROVE, value).apply()

    var autoHeal: Boolean
        get() = prefs.getBoolean(KEY_AUTO_HEAL, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_HEAL, value).apply()

    var listFilter: Int
        get() = prefs.getInt(KEY_FILTER, FILTER_ALL)
        set(value) = prefs.edit().putInt(KEY_FILTER, value).apply()

    var syncViaProxy: Boolean
        get() = prefs.getBoolean(KEY_SYNC_VIA_PROXY, true)
        set(value) = prefs.edit().putBoolean(KEY_SYNC_VIA_PROXY, value).apply()

    var nodeViewMode: Int
        get() = prefs.getInt(KEY_NODE_VIEW, 0).coerceIn(0, 2)
        set(value) = prefs.edit().putInt(KEY_NODE_VIEW, value.coerceIn(0, 2)).apply()

    var maxPingFilter: Int
        get() = prefs.getInt(KEY_MAX_PING, 0)
        set(value) = prefs.edit().putInt(KEY_MAX_PING, value.coerceAtLeast(0)).apply()

    var lockedId: Long
        get() = prefs.getLong(KEY_LOCKED_ID, 0L)
        set(value) = prefs.edit().putLong(KEY_LOCKED_ID, if (value <= 0L) 0L else value).apply()

    var lastCleanAt: Long
        get() = prefs.getLong(KEY_LAST_CLEAN, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_CLEAN, value).apply()

    var sortMode: Int
        get() = prefs.getInt(KEY_SORT, SORT_PING)
        set(value) = prefs.edit().putInt(KEY_SORT, value).apply()

    var autoConnect: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CONNECT, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_CONNECT, value).apply()

    var routeMode: Int
        get() = prefs.getInt(KEY_ROUTE_MODE, 0)
        set(value) = prefs.edit().putInt(KEY_ROUTE_MODE, value.coerceIn(0, 3)).apply()

    var regionFilter: String
        get() = prefs.getString(KEY_REGION, "") ?: ""
        set(value) = prefs.edit().putString(KEY_REGION, value).apply()

    var egressCheck: Boolean
        get() = prefs.getBoolean(KEY_EGRESS_CHECK, true)
        set(value) = prefs.edit().putBoolean(KEY_EGRESS_CHECK, value).apply()

    var egressUrl: String
        get() = prefs.getString(KEY_EGRESS_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_EGRESS_URL, value.trim()).apply()

    var egressTimeoutMs: Int
        get() = prefs.getInt(KEY_EGRESS_TIMEOUT, 6000)
        set(value) = prefs.edit().putInt(KEY_EGRESS_TIMEOUT, value.coerceIn(2000, 20000)).apply()

    var tagFilter: String
        get() = prefs.getString(KEY_TAG_FILTER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TAG_FILTER, value).apply()

    var sourceFilter: String
        get() = prefs.getString(KEY_SOURCE_FILTER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SOURCE_FILTER, value).apply()

    var preferRegion: String
        get() = prefs.getString(KEY_PREFER_REGION, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PREFER_REGION, value).apply()

    var bootConnect: Boolean
        get() = prefs.getBoolean(KEY_BOOT_CONNECT, false)
        set(value) = prefs.edit().putBoolean(KEY_BOOT_CONNECT, value).apply()

    var probeTimeoutMs: Int
        get() = prefs.getInt(KEY_PROBE_TIMEOUT, 5000)
        set(value) = prefs.edit().putInt(KEY_PROBE_TIMEOUT, value.coerceIn(2000, 30000)).apply()

    var probeConcurrency: Int
        get() = prefs.getInt(KEY_PROBE_CONCURRENCY, 5)
        set(value) = prefs.edit().putInt(KEY_PROBE_CONCURRENCY, value.coerceIn(1, 32)).apply()

    var probeUrl: String
        get() = prefs.getString(KEY_PROBE_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PROBE_URL, value).apply()

    var autoSync: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SYNC, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_SYNC, value).apply()

    var syncWifiOnly: Boolean
        get() = prefs.getBoolean(KEY_SYNC_WIFI_ONLY, false)
        set(value) = prefs.edit().putBoolean(KEY_SYNC_WIFI_ONLY, value).apply()

    var syncHours: Int
        get() = prefs.getInt(KEY_SYNC_HOURS, 6)
        set(value) = prefs.edit().putInt(KEY_SYNC_HOURS, value.coerceIn(1, 72)).apply()

    var termHistory: List<String>
        get() {
            val raw = prefs.getString(KEY_TERM_HISTORY, "") ?: ""
            if (raw.isBlank()) return emptyList()
            return runCatching {
                val arr = org.json.JSONArray(raw)
                val out = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) {
                    val v = arr.getString(i)
                    if (v.isNotBlank()) out.add(v)
                }
                out
            }.getOrDefault(emptyList())
        }
        set(value) {
            val capped = value.takeLast(50)
            val arr = org.json.JSONArray()
            capped.forEach { arr.put(it) }
            prefs.edit().putString(KEY_TERM_HISTORY, arr.toString()).apply()
        }

    var termFont: Int
        get() = prefs.getInt(KEY_TERM_FONT, 13)
        set(value) = prefs.edit().putInt(KEY_TERM_FONT, value.coerceIn(9, 22)).apply()

    var termKeys: Boolean
        get() = prefs.getBoolean(KEY_TERM_KEYS, true)
        set(value) = prefs.edit().putBoolean(KEY_TERM_KEYS, value).apply()

    var termAutoScroll: Boolean
        get() = prefs.getBoolean(KEY_TERM_SCROLL, true)
        set(value) = prefs.edit().putBoolean(KEY_TERM_SCROLL, value).apply()

    var termChannel: Int
        get() = prefs.getInt(KEY_TERM_CHANNEL_BROWSER, 0)
        set(value) = prefs.edit().putInt(KEY_TERM_CHANNEL_BROWSER, value).apply()

    var termEnv: String
        get() = prefs.getString("nb_term_env", "") ?: ""
        set(value) = prefs.edit().putString("nb_term_env", value).apply()
}
