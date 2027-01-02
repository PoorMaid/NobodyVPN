package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.vod.NbVod
import io.nekohasekai.sagernet.nobody.vod.NbVodOffline
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbVodDetailActivity : BrowserPageActivity() {

    override val pageTitle: String = "影视详情"

    private var item: NbVod.Item? = null
    private var loaded: NbVod.Detail? = null
    private var bodyHost: LinearLayout? = null

    override fun onBarExtra(bar: LinearLayout) {
        val more = TextView(this)
        more.text = "菜单"
        more.textSize = 13f
        more.setTextColor(NbPalette.textSecondary(this))
        more.setPadding(dp(8), dp(2), dp(4), dp(2))
        more.setOnClickListener { showMenu() }
        bar.addView(more)
    }

    override fun onPageCreate() {
        item = readItem()
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        bodyHost = host
        pageBody.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val target = item
        if (target == null) {
            NbKit.empty(host, "参数丢失", "退回列表重新点一次")
            return
        }
        NbKit.loading(host, "正在读取详情与播放地址…")
        NbTask.io {
            val result = runCatching { NbVod.detail(target) }
            NbUi.postAlive(this) {
                host.removeAllViews()
                result.onSuccess { render(it) }.onFailure {
                    NbKit.empty(host, "详情读取失败", it.message ?: "网络不可用")
                    hint("可以退回列表换一个源再试")
                }
            }
        }
    }

    private fun render(detail: NbVod.Detail) {
        loaded = detail
        val host = bodyHost ?: return
        val head = LinearLayout(this)
        head.orientation = LinearLayout.VERTICAL
        head.setPadding(dp(14), dp(12), dp(14), dp(12))
        head.background = NbKit.cardBackground(this)
        val name = TextView(this)
        name.text = detail.name
        name.textSize = 17f
        name.setTextColor(NbPalette.textPrimary(this))
        head.addView(name)
        val meta = ArrayList<String>()
        if (detail.remarks.isNotBlank()) meta.add("状态 " + detail.remarks)
        if (detail.year.isNotBlank()) meta.add(detail.year)
        if (detail.area.isNotBlank()) meta.add(detail.area)
        if (detail.typeName.isNotBlank()) meta.add(detail.typeName)
        meta.add("源 " + detail.sourceName)
        val sub = TextView(this)
        sub.text = meta.joinToString(" · ")
        sub.textSize = 12f
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(6), 0, dp(6))
        head.addView(sub)
        if (detail.director.isNotBlank()) head.addView(line("导演：" + detail.director))
        if (detail.actors.isNotBlank()) head.addView(line("主演：" + detail.actors))
        if (detail.intro.isNotBlank()) {
            val intro = TextView(this)
            intro.text = detail.intro.take(400)
            intro.textSize = 12.5f
            intro.setTextColor(NbPalette.textSecondary(this))
            intro.setPadding(0, dp(6), 0, 0)
            head.addView(intro)
        }
        host.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (detail.plays.isEmpty()) {
            val emptyText = TextView(this)
            emptyText.text = if (detail.missing.isBlank()) "这个源没有给出可播地址" else detail.missing
            emptyText.textSize = 12.5f
            emptyText.setTextColor(NbPalette.danger(this))
            emptyText.setPadding(dp(4), dp(12), dp(4), dp(4))
            host.addView(emptyText)
            val back = NbKit.solidButton(host, "换一个源再搜") { finish() }
            val backParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            backParams.topMargin = dp(10)
            NbKit.attach(host, back, backParams)
            return
        }
        for (play in detail.plays) {
            val title = TextView(this)
            title.text = play.name + " · " + play.episodes.size + " 集"
            title.textSize = 13.5f
            title.setTextColor(NbPalette.textPrimary(this))
            title.setPadding(dp(4), dp(14), dp(4), dp(8))
            host.addView(title)
            val perRow = 4
            var row: LinearLayout? = null
            for (index in play.episodes.indices) {
                val episode = play.episodes[index]
                if (index % perRow == 0) {
                    val lineRow = LinearLayout(this)
                    lineRow.orientation = LinearLayout.HORIZONTAL
                    lineRow.setPadding(0, 0, 0, dp(6))
                    row = lineRow
                    host.addView(lineRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                }
                val cell = TextView(this)
                cell.text = episode.name
                cell.textSize = 12.5f
                cell.gravity = Gravity.CENTER
                cell.setPadding(dp(6), dp(9), dp(6), dp(9))
                cell.setTextColor(NbPalette.textPrimary(this))
                cell.background = NbKit.tintedBackground(this, NbPalette.accentSoft(this), 10)
                cell.isSingleLine = true
                cell.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                cell.setOnClickListener { playEpisode(detail, episode, play.name) }
                cell.setOnLongClickListener {
                    episodeMenu(detail, episode, play.name)
                    true
                }
                val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                params.rightMargin = dp(6)
                row?.addView(cell, params)
            }
        }
        hint("点集数直接播放；播放失败会写明原因，可回来换线路或换源")
    }

    private fun line(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 12f
        view.setTextColor(NbPalette.textSecondary(this))
        view.setPadding(0, dp(2), 0, 0)
        return view
    }

    private fun playEpisode(detail: NbVod.Detail, episode: NbVod.Episode, lineName: String) {
        if (!NbVod.playable(episode.url)) {
            val actions = ArrayList<NbSheet.Action>()
            actions.add(NbSheet.Action(label = "用内置浏览器打开", detail = episode.url) { BrowserActivity.open(this, episode.url) })
            actions.add(NbSheet.Action(label = "分享到外部浏览器", detail = "交给系统浏览器或其他应用") {
                runCatching {
                    startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_VIEW, android.net.Uri.parse(episode.url)),
                            "外部浏览器打开",
                        ),
                    )
                }.onFailure { NbUi.toast(this, "没有可用的外部浏览器") }
            })
            actions.add(NbSheet.Action(label = "复制地址") {
                runCatching {
                    val clip = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clip.setPrimaryClip(android.content.ClipData.newPlainText("url", episode.url))
                }
                NbUi.toast(this, "已复制地址")
            })
            NbSheet.showMenu(this, "这条是网页播放页", "不是直链，交给浏览器打开", actions)
            return
        }
        NbPlayerActivity.open(this, episode.url, detail.name + " · " + episode.name, detail.api)
    }

    private fun episodeMenu(detail: NbVod.Detail, episode: NbVod.Episode, lineName: String) {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action(label = "直接播放", detail = "在线看，不占本机空间") {
            playEpisode(detail, episode, lineName)
        })
        actions.add(NbSheet.Action(label = "缓存到本机", detail = "整集分片下载，断网也能看") {
            if (!NbVod.playable(episode.url)) {
                NbUi.toast(this, "这一集没有直链地址，缓存需要 m3u8 或 mp4 直链")
            } else {
                val title = detail.name + " · " + episode.name
                NbSheet.showConfirm(
                    this,
                    "缓存到本机",
                    "会把这一集的分片下载到本机的视频目录，文件只存在你自己的设备上。",
                    "开始缓存",
                ) {
                    val result = NbVodOffline.start(this, title, episode.url)
                    NbUi.toast(this, result.message)
                    if (result.ok) NbVodCacheActivity.open(this)
                }
            }
        })
        actions.add(NbSheet.Action(label = "复制地址", detail = episode.url.take(80)) {
            runCatching {
                val clip = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clip.setPrimaryClip(android.content.ClipData.newPlainText("url", episode.url))
            }
            NbUi.toast(this, "已复制地址")
        })
        actions.add(NbSheet.Action(label = "用浏览器打开", detail = "交给内置浏览器") {
            BrowserActivity.open(this, episode.url)
        })
        NbSheet.showMenu(this, episode.name, lineName + " · " + detail.name, actions)
    }

    private fun showMenu() {
        val detail = loaded
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action(label = "重新读取详情", detail = "播放地址失效时用") { recreatePage() })
        if (detail != null) {
            actions.add(NbSheet.Action(label = "复制播放地址", detail = "当前第一集的直链") {
                val url = detail.plays.firstOrNull()?.episodes?.firstOrNull()?.url
                if (url.isNullOrBlank()) {
                    NbUi.toast(this, "这个源没有直链地址")
                } else {
                    runCatching {
                        val clip = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clip.setPrimaryClip(android.content.ClipData.newPlainText("url", url))
                    }
                    NbUi.toast(this, "已复制")
                }
            })
            actions.add(NbSheet.Action(label = "在浏览器里搜索本片", detail = detail.name) {
                BrowserActivity.open(this, "https://www.bing.com/search?q=" + android.net.Uri.encode(detail.name + " 在线观看"))
            })
        }
        actions.add(NbSheet.Action(label = "关于版权", detail = "只做索引，不转存内容") {
            NbSheet.showDetail(
                this,
                "关于这些源",
                "第三方公开接口索引",
                listOf(
                    "本页只是把第三方公开采集接口返回的片名、简介与播放地址展示出来，应用本身不存储、不转存、不分发任何影片文件。",
                    "能看不能看取决于那个源当前是否正常，与本源失效无关，换源即可。",
                    "本应用提供「把在线播放的分片缓存到本机」的可选功能，缓存只落在你自己的设备里，不上传、不分享、不内置任何影片文件。",
                    "如果某个源的内容涉及侵权，请在源站处理；本应用不提供任何影片的分发渠道。",
                ),
            )
        })
        NbSheet.showMenu(this, "影视详情", "换源、复制地址或浏览器打开", actions)
    }

    private fun recreatePage() {
        val host = bodyHost ?: return
        val target = item ?: return
        host.removeAllViews()
        NbKit.loading(host, "正在重新读取…")
        NbTask.io {
            val result = runCatching { NbVod.detail(target) }
            NbUi.postAlive(this) {
                host.removeAllViews()
                result.onSuccess { render(it) }.onFailure {
                    NbKit.empty(host, "详情读取失败", it.message ?: "网络不可用")
                }
            }
        }
    }

    private fun readItem(): NbVod.Item? {
        val api = intent.getStringExtra(EXTRA_API) ?: return null
        val id = intent.getStringExtra(EXTRA_ID) ?: return null
        return NbVod.Item(
            sourceName = intent.getStringExtra(EXTRA_SOURCE).orEmpty(),
            api = api,
            id = id,
            name = intent.getStringExtra(EXTRA_NAME).orEmpty(),
            remarks = intent.getStringExtra(EXTRA_REMARKS).orEmpty(),
            year = intent.getStringExtra(EXTRA_YEAR).orEmpty(),
            area = intent.getStringExtra(EXTRA_AREA).orEmpty(),
            typeName = intent.getStringExtra(EXTRA_TYPE).orEmpty(),
            pic = intent.getStringExtra(EXTRA_PIC).orEmpty(),
        )
    }

    companion object {
        private const val EXTRA_SOURCE = "vod_source"
        private const val EXTRA_API = "vod_api"
        private const val EXTRA_ID = "vod_id"
        private const val EXTRA_NAME = "vod_name"
        private const val EXTRA_REMARKS = "vod_remarks"
        private const val EXTRA_YEAR = "vod_year"
        private const val EXTRA_AREA = "vod_area"
        private const val EXTRA_TYPE = "vod_type"
        private const val EXTRA_PIC = "vod_pic"

        fun open(context: Context, item: NbVod.Item) {
            val intent = Intent(context, NbVodDetailActivity::class.java)
            intent.putExtra(EXTRA_SOURCE, item.sourceName)
            intent.putExtra(EXTRA_API, item.api)
            intent.putExtra(EXTRA_ID, item.id)
            intent.putExtra(EXTRA_NAME, item.name)
            intent.putExtra(EXTRA_REMARKS, item.remarks)
            intent.putExtra(EXTRA_YEAR, item.year)
            intent.putExtra(EXTRA_AREA, item.area)
            intent.putExtra(EXTRA_TYPE, item.typeName)
            intent.putExtra(EXTRA_PIC, item.pic)
            if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }.onFailure { NbUi.toast(context, "无法打开详情") }
        }
    }
}
