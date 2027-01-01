package io.nekohasekai.sagernet.nobody.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbAppRoute
import io.nekohasekai.sagernet.nobody.games.NbGameSites
import io.nekohasekai.sagernet.nobody.music.NbMusicStore
import io.nekohasekai.sagernet.nobody.vod.NbVodOnline
import io.nekohasekai.sagernet.database.DataStore

object NbCheckup {

    enum class Level { OK, WARN, BAD }

    data class Item(val title: String, val level: Level, val detail: String)

    fun isWifi(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    suspend fun run(context: Context): List<Item> {
        val items = ArrayList<Item>()

        val notifyGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        items += if (notifyGranted) {
            Item(context.getString(R.string.nobody_check_notify), Level.OK, context.getString(R.string.nobody_check_ok))
        } else {
            Item(
                context.getString(R.string.nobody_check_notify),
                Level.WARN,
                context.getString(R.string.nobody_check_notify_hint),
            )
        }

        val exempt = NbKeepAlive.batteryExempt(context)
        val restricted = NbKeepAlive.backgroundRestricted(context)
        items += when {
            restricted -> Item(
                context.getString(R.string.nobody_check_battery),
                Level.BAD,
                context.getString(R.string.nobody_battery_restricted_msg),
            )
            !exempt -> Item(
                context.getString(R.string.nobody_check_battery),
                Level.WARN,
                context.getString(R.string.nobody_battery_msg),
            )
            else -> Item(context.getString(R.string.nobody_check_battery), Level.OK, context.getString(R.string.nobody_check_ok))
        }

        val service = DataStore.serviceState
        items += if (service.canStop) {
            Item(
                context.getString(R.string.nobody_check_service),
                Level.OK,
                context.getString(R.string.nobody_check_service_on, service.name),
            )
        } else {
            Item(
                context.getString(R.string.nobody_check_service),
                Level.WARN,
                context.getString(R.string.nobody_check_service_off),
            )
        }

        val stats = NbPool.stats(DataStore.selectedProxy)
        items += when {
            stats.total == 0 -> Item(
                context.getString(R.string.nobody_check_pool),
                Level.BAD,
                context.getString(R.string.nobody_check_pool_empty),
            )
            stats.alive == 0 -> Item(
                context.getString(R.string.nobody_check_pool),
                Level.WARN,
                context.getString(R.string.nobody_check_pool_unstable, stats.unknown, stats.dead),
            )
            else -> Item(
                context.getString(R.string.nobody_check_pool),
                Level.OK,
                context.getString(R.string.nobody_check_pool_detail, stats.alive, stats.total),
            )
        }

        val stale = NbSources.staleSources().size
        val enabled = NbSources.enabledSources().size
        items += when {
            enabled == 0 -> Item(
                context.getString(R.string.nobody_check_subscription),
                Level.WARN,
                context.getString(R.string.nobody_check_subscription_off),
            )
            stale == enabled -> Item(
                context.getString(R.string.nobody_check_subscription),
                Level.WARN,
                context.getString(R.string.nobody_check_subscription_stale, stale),
            )
            else -> Item(
                context.getString(R.string.nobody_check_subscription),
                Level.OK,
                context.getString(R.string.nobody_check_subscription_detail, enabled - stale, enabled),
            )
        }

        val appliedRoute = NbAppRoute.summary()
        val routeMatched = NbRoute.matchesApplied()
        items += Item(
            context.getString(R.string.nobody_check_route),
            if (NbAppRoute.mode().isBlank() || routeMatched) Level.OK else Level.WARN,
            NbRouteMode.label(NbPrefs.routeMode) + " · " + appliedRoute +
                if (NbAppRoute.mode().isBlank() || routeMatched) "" else " · " + context.getString(R.string.nobody_check_route_stale),
        )

        items += Item(
            context.getString(R.string.nobody_check_egress),
            if (NbPrefs.egressCheck) Level.OK else Level.WARN,
            if (NbEgress.last == null) NbEgress.line() else NbEgress.line() + " · " + NbEgress.summary(),
        )

        val egressBad = NbHealthStore.egressBadCount()
        items += Item(
            context.getString(R.string.nobody_check_egress_bad),
            if (egressBad > 0) Level.WARN else Level.OK,
            if (egressBad > 0) {
                context.getString(R.string.nobody_check_egress_bad_detail, egressBad)
            } else {
                context.getString(R.string.nobody_check_ok)
            },
        )

        items += if (NbGuard.isArmed()) {
            Item(
                context.getString(R.string.nobody_check_guard),
                if (NbPrefs.autoHeal) Level.OK else Level.WARN,
                context.getString(
                    R.string.nobody_check_guard_detail,
                    if (NbPrefs.autoHeal) context.getString(R.string.nobody_on) else context.getString(R.string.nobody_off),
                    if (NbPrefs.autoImprove) context.getString(R.string.nobody_on) else context.getString(R.string.nobody_off),
                ),
            )
        } else {
            Item(
                context.getString(R.string.nobody_check_guard),
                Level.WARN,
                context.getString(R.string.nobody_check_guard_idle),
            )
        }

        val usage = NbUsage.snapshot()
        items += Item(
            context.getString(R.string.nobody_check_usage),
            Level.OK,
            context.getString(
                R.string.nobody_check_usage_detail,
                NbUsage.format(usage.up),
                NbUsage.format(usage.down),
                NbUsage.formatDuration(usage.seconds),
            ),
        )

        return items
    }

    private fun webViewCore(context: Context): String {
        val pkg = runCatching {
            if (Build.VERSION.SDK_INT >= 26) {
                android.webkit.WebView.getCurrentWebViewPackage()
            } else {
                null
            }
        }.getOrNull()
        if (pkg != null) return pkg.packageName + " " + pkg.versionName
        val fallback = runCatching {
            android.webkit.WebView(context).settings.userAgentString
        }.getOrNull() ?: return "读取失败"
        val marker = fallback.indexOf("Chrome/")
        if (marker < 0) return fallback.take(60)
        val tail = fallback.substring(marker)
        val end = tail.indexOfAny(charArrayOf(' ', ')'))
        return if (end > 0) "内核 " + tail.substring(0, end).replace("Chrome/", "Chromium ") else "未知"
    }

    fun extras(context: Context): List<Item> {
        val items = ArrayList<Item>()
        val core = webViewCore(context)
        items += Item("浏览器内核", Level.OK, core)

        val overlay = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
        items += if (overlay) {
            Item("悬浮窗权限", Level.OK, "已开启，桌面歌词与悬浮播放卡片可用")
        } else {
            Item("悬浮窗权限", Level.WARN, "未开启，桌面歌词与悬浮播放卡片不能显示；到系统设置里允许本应用显示在其他应用上层")
        }

        val allFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { android.os.Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
        items += if (allFiles) {
            Item("共享存储访问", Level.OK, "可读写手机公共目录，快程序与文件管理能直接读文件")
        } else {
            Item("共享存储访问", Level.WARN, "缺少所有文件访问，快程序里的文件管家会读不到手机文件")
        }

        val music = runCatching { NbMusicStore.sources(context).size }.getOrDefault(0)
        items += Item("音乐音源", if (music > 0) Level.OK else Level.WARN, music.toString() + " 个音源可用")

        val vod = runCatching { NbVodOnline.merged(context).size }.getOrDefault(0)
        items += Item("影视采集源", if (vod > 0) Level.OK else Level.WARN, vod.toString() + " 个采集源可用")

        val games = runCatching { NbGameSites.total(context) }.getOrDefault(0)
        items += if (games > 0) {
            Item("小游戏站点", Level.OK, games.toString() + " 个站点，清单来源：" + (if (NbGameSites.cached(context).isNotBlank()) "在线" else "内置"))
        } else {
            Item("小游戏站点", Level.WARN, "站点清单为空，可到小游戏页更新在线清单")
        }
        return items
    }

    private fun probe(url: String): String {
        val request = runCatching {
            okhttp3.Request.Builder().url(url).header("User-Agent", "NobodyVPN").build()
        }.getOrNull() ?: return "地址无效"
        return runCatching {
            NbHttp.of(6, 8).newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val length = response.body?.contentLength() ?: -1L
                    "可用（HTTP " + response.code + (if (length > 0) "，" + length + " 字节" else "") + "）"
                } else {
                    "返回 HTTP " + response.code
                }
            }
        }.getOrElse { error ->
            if (error is java.net.UnknownHostException) "域名解析失败" else "连接失败：" + (error.message ?: error.javaClass.simpleName)
        }
    }

    suspend fun online(context: Context): List<Item> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val items = ArrayList<Item>()
        val vodUrl = "https://poormaid.github.io/NobodyVPN/data/vod-sources.json"
        val gameUrl = "https://poormaid.github.io/NobodyVPN/data/games-sites.json"
        val vodText = probe(vodUrl)
        items += Item("影视源清单", if (vodText.startsWith("可用")) Level.OK else Level.WARN, vodText)
        val gameText = probe(gameUrl)
        items += Item("游戏站点清单", if (gameText.startsWith("可用")) Level.OK else Level.WARN, gameText)
        items += Item("音源连通", Level.OK, probe("https://search.kuwo.cn/r.s?all=test&ft=music&itemset=web_2013&client=kt&pn=0&rn=1&rformat=json&encoding=utf8"))
        items
    }

    fun render(items: List<Item>): String {
        val builder = StringBuilder()
        for (item in items) {
            val mark = when (item.level) {
                Level.OK -> "✅"
                Level.WARN -> "⚠️"
                Level.BAD -> "❌"
            }
            builder.append(mark).append(" ").append(item.title).append("：").append(item.detail).append("\n")
        }
        return builder.toString().trim()
    }

    fun needsAttention(items: List<Item>): Int = items.count { it.level != Level.OK }
}
