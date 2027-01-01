package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbMusic
import io.nekohasekai.sagernet.nobody.core.NbMusicService
import io.nekohasekai.sagernet.nobody.core.NbMusicState
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbMusicActivity : BrowserPageActivity() {

    override val pageTitle: String = "音乐播放器"

    private var listHost: LinearLayout? = null
    private var nowTitle: TextView? = null
    private var nowSub: TextView? = null
    private var nowState: TextView? = null
    private var seek: SeekBar? = null
    private var timeLabel: TextView? = null
    private var playButton: TextView? = null
    private var songs: List<NbMusic.Song> = emptyList()
    private var source = "热歌榜"
    private var loading = false
    private var sourceChips: List<TextView> = emptyList()

    override fun onBarExtra(bar: LinearLayout) {
        val more = TextView(this)
        more.text = "说明"
        more.textSize = 13f
        more.setTextColor(NbPalette.textSecondary(this))
        more.setPadding(dp(8), dp(2), dp(4), dp(2))
        more.setOnClickListener {
            NbSheet.showDetail(
                this,
                "音乐播放器",
                "在线曲库 · 后台播放",
                listOf(
                    "曲库来自公开在线接口，搜索与榜单都能直接播，不需要登录。",
                    "播放走系统播放器，切到后台仍在播，通知栏可上一首、暂停、下一首、停止。",
                    "歌词来自同一曲库，点「歌词」可看逐行时间轴。",
                    "拿不到播放地址时说明这首有版权或地区限制，会直接写明原因，不会静默失败。",
                    "音频只在播放时实时取流，不落盘缓存。",
                    "进度条可拖动定位；切歌会沿用当前榜单或搜索结果作为播放队列。",
                ),
            )
        }
        bar.addView(more)
    }

    override fun onPageCreate() {
        section("音乐播放器", "搜索歌名、歌手或直接听榜单；后台播放，通知栏可控制")
        buildNow()
        buildSearch()
        val chipsScroll = HorizontalScrollView(this)
        chipsScroll.isHorizontalScrollBarEnabled = false
        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        chipsScroll.addView(chips)
        pageBody.addView(chipsScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val names = listOf("正在播放") + NbMusic.charts.map { it.name } + listOf("搜索结果")
        val built = ArrayList<TextView>()
        for (name in names) {
            val chip = TextView(this)
            chip.text = name
            chip.textSize = 13f
            chip.setPadding(dp(12), dp(7), dp(12), dp(7))
            chip.gravity = Gravity.CENTER
            chip.setTextColor(NbPalette.textPrimary(this))
            chip.background = NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
            chip.setOnClickListener { selectSource(name) }
            built.add(chip)
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.rightMargin = dp(8)
            chips.addView(chip, params)
        }
        sourceChips = built
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        listHost = host
        pageBody.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        NbMusicState.listener = { refreshNow() }
        refreshNow()
        paintSourceChips()
        hint("音频实时取流不落盘；拿不到播放地址时会写明版权或地区限制的原因")
        loadChart("16", "热歌榜")
        tick()
    }

    private fun buildNow() {
        val card = NbKit.card(pageBody)
        val title = TextView(this)
        title.text = "还没有开始播放"
        title.textSize = 15f
        title.setTextColor(NbPalette.textPrimary(this))
        card.addView(title)
        nowTitle = title
        val sub = TextView(this)
        sub.text = "点下面的榜单或搜索后选一首"
        sub.textSize = 12f
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(4), 0, dp(6))
        card.addView(sub)
        nowSub = sub
        val bar = SeekBar(this)
        bar.max = 1000
        bar.progress = 0
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) = Unit
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                val duration = NbMusicState.durationMs
                if (duration <= 0) return
                NbMusicService.seek(this@NbMusicActivity, duration * (seekBar?.progress ?: 0) / 1000)
            }
        })
        seek = bar
        card.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val prev = NbKit.solidButton(row, "上一首") { NbMusicService.prev(this) }
        val play = NbKit.solidButton(row, "播放") { toggle() }
        playButton = play
        val next = NbKit.solidButton(row, "下一首") { NbMusicService.next(this) }
        val stop = NbKit.solidButton(row, "停止") { NbMusicService.stop(this) }
        NbKit.attachAt(row, prev, 1f, 6)
        NbKit.attachAt(row, play, 1f, 6)
        NbKit.attachAt(row, next, 1f, 6)
        NbKit.attachAt(row, stop, 1f, 0)
        card.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val second = LinearLayout(this)
        second.orientation = LinearLayout.HORIZONTAL
        val time = TextView(this)
        time.text = "0:00 / 0:00"
        time.textSize = 11.5f
        time.setTextColor(NbPalette.textSecondary(this))
        timeLabel = time
        second.addView(time, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val lyric = NbKit.solidButton(second, "歌词") { showLyric() }
        NbKit.attachAt(second, lyric, 0.5f, 0)
        card.addView(second, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val state = TextView(this)
        state.text = "就绪"
        state.textSize = 11.5f
        state.setTextColor(NbPalette.textSecondary(this))
        state.setPadding(0, dp(6), 0, 0)
        nowState = state
        card.addView(state)
    }

    private fun buildSearch() {
        val card = NbKit.card(pageBody)
        val input = NbKit.input(this, "搜歌名、歌手或专辑", "")
        input.setSingleLine(true)
        card.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val go = NbKit.solidButton(row, "搜索") {
            val keyword = input.text.toString().trim()
            if (keyword.isEmpty()) NbUi.toast(this, "先输入关键词") else doSearch(keyword)
        }
        val hot = NbKit.solidButton(row, "热门榜单") { loadChart("16", "热歌榜") }
        NbKit.attachAt(row, go, 1f, 8)
        NbKit.attachAt(row, hot, 0.8f, 0)
        card.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun paintSourceChips() {
        for (chip in sourceChips) {
            val active = chip.text.toString() == source
            chip.setTextColor(if (active) NbPalette.onAccent(this) else NbPalette.textPrimary(this))
            chip.background = if (active) {
                NbKit.tintedBackground(this, NbPalette.accent(this), 12)
            } else {
                NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
            }
            chip.alpha = if (active) 1f else 0.72f
        }
    }

    private fun selectSource(name: String) {
        when (name) {
            "正在播放" -> {
                source = name
                paintSourceChips()
                render()
            }
            "搜索结果" -> {
                source = name
                songs = NbMusic.results()
                paintSourceChips()
                render()
            }
            else -> {
                val chart = NbMusic.charts.firstOrNull { it.name == name }
                if (chart != null) loadChart(chart.id, chart.name)
            }
        }
    }

    private fun loadChart(id: String, name: String) {
        if (loading) return
        loading = true
        source = name
        paintSourceChips()
        setState("正在加载" + name + "…")
        NbTask.io {
            val result = NbMusic.loadChart(id)
            val list = NbMusic.results()
            NbUi.postAlive(this) {
                loading = false
                songs = list
                setState(result.second)
                render()
            }
        }
    }

    private fun doSearch(keyword: String) {
        if (loading) return
        loading = true
        source = "搜索结果"
        paintSourceChips()
        setState("正在搜索「" + keyword + "」…")
        NbTask.io {
            val result = NbMusic.search(keyword)
            val list = NbMusic.results()
            NbUi.postAlive(this) {
                loading = false
                songs = list
                setState(result.second)
                render()
            }
        }
    }

    private fun setState(text: String) {
        nowState?.text = text
    }

    private fun render() {
        val host = listHost ?: return
        host.removeAllViews()
        if (source == "正在播放") {
            val current = NbMusicState.song
            if (current == null) {
                NbB.empty(host, "还没有开始播放", "在「热歌榜」里点一首，或先搜索关键词")
            } else {
                NbB.section(host, "正在播放", if (NbMusicState.message.isBlank()) "就绪" else NbMusicState.message)
                addRow(host, current, -1)
            }
            return
        }
        if (songs.isEmpty()) {
            NbB.empty(host, "这里还没有内容", "换个关键词，或点上面的榜单")
            return
        }
        NbB.section(host, source, songs.size.toString() + " 首，点一下即播")
        songs.forEachIndexed { index, song -> addRow(host, song, index) }
    }

    private fun addRow(host: LinearLayout, song: NbMusic.Song, index: Int) {
        val card = NbKit.card(host)
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val title = TextView(this)
        title.text = song.name
        title.textSize = 14.5f
        title.setTextColor(NbPalette.textPrimary(this))
        head.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val duration = TextView(this)
        duration.text = NbMusic.formatDuration(song.duration)
        duration.textSize = 11.5f
        duration.setTextColor(NbPalette.textSecondary(this))
        head.addView(duration)
        card.addView(head)
        val sub = TextView(this)
        sub.text = song.subtitle
        sub.textSize = 11.5f
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(4), 0, 0)
        card.addView(sub)
        card.setOnClickListener {
            if (source == "正在播放") {
                toggle()
            } else {
                NbMusicState.queue = songs
                NbMusicService.play(this, song, songs, index)
                setState("正在解析 " + song.name + " …")
                refreshNow()
            }
        }
        card.setOnLongClickListener {
            val actions = ArrayList<NbSheet.Action>()
            actions.add(NbSheet.Action(label = "立即播放", emphasized = true) {
                NbMusicState.queue = songs
                NbMusicService.play(this, song, songs, index)
            })
            actions.add(NbSheet.Action(label = "查看歌词") {
                NbUi.toast(this, "正在取歌词…")
                NbTask.io {
                    val data = NbMusic.lyric(song.rid)
                    NbUi.postAlive(this) { showLyricLines(data) }
                }
            })
            actions.add(NbSheet.Action(label = "复制歌名", detail = song.name + " - " + song.artist) {
                val manager = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                manager.setPrimaryClip(android.content.ClipData.newPlainText("song", song.name + " " + song.artist))
                NbUi.toast(this, "已复制")
            })
            NbSheet.showMenu(this, song.name, song.subtitle, actions, searchable = false)
            true
        }
    }

    private fun toggle() {
        if (NbMusicState.song == null) {
            val first = songs.firstOrNull()
            if (first == null) {
                NbUi.toast(this, "先选一首歌")
                return
            }
            NbMusicState.queue = songs
            NbMusicService.play(this, first, songs, 0)
        } else {
            NbMusicService.toggle(this)
        }
        refreshNow()
    }

    private fun showLyric() {
        val current = NbMusicState.song
        if (current == null) {
            NbUi.toast(this, "还没有播放歌曲")
            return
        }
        NbUi.toast(this, "正在取歌词…")
        NbTask.io {
            val data = NbMusic.lyric(current.rid)
            NbUi.postAlive(this) { showLyricLines(data) }
        }
    }

    private fun showLyricLines(data: List<NbMusic.Line>) {
        if (data.isEmpty()) {
            NbSheet.showDetail(this, "歌词", "这首没有返回歌词", listOf("曲库对这首没有提供歌词，换一首试试", "也可以点歌曲长按菜单里的「查看歌词」再看一次"))
            return
        }
        val lines = data.map { line ->
            val minute = line.timeMs / 60000
            val second = (line.timeMs % 60000) / 1000
            String.format(java.util.Locale.US, "%d:%02d  %s", minute, second, line.text)
        }
        NbSheet.showDetail(this, "歌词", data.size.toString() + " 行 · 按时间轴排列", lines)
    }

    private fun refreshNow() {
        val current = NbMusicState.song
        nowTitle?.text = current?.name ?: "还没有开始播放"
        nowSub?.text = current?.subtitle ?: "点下面的榜单或搜索后选一首"
        nowState?.text = if (NbMusicState.message.isBlank()) "就绪" else NbMusicState.message
        playButton?.text = if (NbMusicState.playing) "暂停" else "播放"
        paintProgress()
    }

    private fun paintProgress() {
        val duration = NbMusicState.durationMs
        if (duration > 0) {
            seek?.progress = (NbMusicState.positionMs * 1000 / duration).toInt().coerceIn(0, 1000)
            timeLabel?.text = format(NbMusicState.positionMs) + " / " + format(duration)
        } else {
            timeLabel?.text = "0:00 / 0:00"
        }
    }

    private fun tick() {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val runnable = object : Runnable {
            override fun run() {
                paintProgress()
                if (playButton?.text != (if (NbMusicState.playing) "暂停" else "播放")) {
                    playButton?.text = if (NbMusicState.playing) "暂停" else "播放"
                }
                handler.postDelayed(this, 500L)
            }
        }
        handler.postDelayed(runnable, 500L)
    }

    private fun format(ms: Long): String {
        val total = ms / 1000
        return String.format(java.util.Locale.US, "%d:%02d", total / 60, total % 60)
    }

    override fun onDestroy() {
        NbMusicState.listener = null
        super.onDestroy()
    }

    companion object {
        fun open(context: Context) {
            runCatching { context.startActivity(Intent(context, NbMusicActivity::class.java)) }
                .onFailure { NbUi.toast(context, "无法打开音乐播放器") }
        }
    }
}
