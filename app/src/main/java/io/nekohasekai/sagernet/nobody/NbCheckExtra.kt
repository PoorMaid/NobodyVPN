package io.nekohasekai.sagernet.nobody

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import io.nekohasekai.sagernet.nobody.core.NbCheckup
import io.nekohasekai.sagernet.nobody.core.NbHttp
import io.nekohasekai.sagernet.nobody.games.NbGameSites
import io.nekohasekai.sagernet.nobody.music.NbMusicStore
import io.nekohasekai.sagernet.nobody.vod.NbVodOnline

object NbCheckExtra {

    private fun item(title: String, level: NbCheckup.Level, detail: String) = NbCheckup.Item(title, level, detail)

    private fun webViewCore(context: Context): String {
        val pkg = runCatching {
            if (Build.VERSION.SDK_INT >= 26) android.webkit.WebView.getCurrentWebViewPackage() else null
        }.getOrNull()
        if (pkg != null) return pkg.packageName + " " + pkg.versionName
        val agent = runCatching {
            android.webkit.WebView(context).settings.userAgentString
        }.getOrNull() ?: return "读取失败"
        val marker = agent.indexOf("Chrome/")
        if (marker < 0) return agent.take(60)
        val tail = agent.substring(marker)
        val end = tail.indexOfAny(charArrayOf(' ', ')'))
        return if (end > 0) "内核 " + tail.substring(0, end).replace("Chrome/", "Chromium ") else "未知"
    }

    fun extras(context: Context): List<NbCheckup.Item> {
        val items = ArrayList<NbCheckup.Item>()
        items += item("浏览器内核", NbCheckup.Level.OK, webViewCore(context))

        val overlay = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
        items += if (overlay) {
            item("悬浮窗权限", NbCheckup.Level.OK, "已开启，桌面歌词与悬浮播放卡片可用")
        } else {
            item("悬浮窗权限", NbCheckup.Level.WARN, "未开启，桌面歌词与悬浮播放卡片显示不出来；在系统设置里允许本应用显示在其他应用上层")
        }

        val allFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { android.os.Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
        items += if (allFiles) {
            item("共享存储访问", NbCheckup.Level.OK, "可读写手机公共目录，快程序与文件管理能直接读文件")
        } else {
            item("共享存储访问", NbCheckup.Level.WARN, "缺少所有文件访问，快程序里的文件管家会读不到手机文件")
        }

        val music = runCatching { NbMusicStore.sources(context).size }.getOrDefault(0)
        items += item("音乐音源", if (music > 0) NbCheckup.Level.OK else NbCheckup.Level.WARN, music.toString() + " 个音源可用")

        val vod = runCatching { NbVodOnline.merged(context).size }.getOrDefault(0)
        items += item("影视采集源", if (vod > 0) NbCheckup.Level.OK else NbCheckup.Level.WARN, vod.toString() + " 个采集源可用")

        val games = runCatching { NbGameSites.total(context) }.getOrDefault(0)
        items += if (games > 0) {
            item(
                "小游戏站点",
                NbCheckup.Level.OK,
                games.toString() + " 个站点，清单来源：" + (if (NbGameSites.cached(context).isNotBlank()) "在线" else "内置"),
            )
        } else {
            item("小游戏站点", NbCheckup.Level.WARN, "站点清单为空，可到小游戏页更新在线清单")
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
            when (error) {
                is java.net.UnknownHostException -> "域名解析失败，网络可能被劫持"
                is java.net.SocketTimeoutException -> "连接超时"
                is javax.net.ssl.SSLException -> "证书校验失败，网络可能被劫持"
                else -> "连接失败：" + (error.message ?: error.javaClass.simpleName)
            }
        }
    }

    suspend fun online(context: Context): List<NbCheckup.Item> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val items = ArrayList<NbCheckup.Item>()
            val vod = probe("https://poormaid.github.io/NobodyVPN/data/vod-sources.json")
            items += item("影视源清单", if (vod.startsWith("可用")) NbCheckup.Level.OK else NbCheckup.Level.WARN, vod)
            val games = probe("https://poormaid.github.io/NobodyVPN/data/games-sites.json")
            items += item("游戏站点清单", if (games.startsWith("可用")) NbCheckup.Level.OK else NbCheckup.Level.WARN, games)
            val music = probe("https://poormaid.github.io/NobodyVPN/data/music-sources.json")
            items += item("在线音源清单", if (music.startsWith("可用")) NbCheckup.Level.OK else NbCheckup.Level.WARN, music)
            val library = probe("https://search.kuwo.cn/r.s?all=test&ft=music&itemset=web_2013&client=kt&pn=0&rn=1&rformat=json&encoding=utf8")
            items += item("曲库连通", if (library.startsWith("可用")) NbCheckup.Level.OK else NbCheckup.Level.WARN, library)
            items
        }
}
