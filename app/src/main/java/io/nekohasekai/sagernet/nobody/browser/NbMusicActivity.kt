package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.music.NbFloat
import io.nekohasekai.sagernet.nobody.music.NbFloatService
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbImg
import io.nekohasekai.sagernet.nobody.music.NbMusic
import io.nekohasekai.sagernet.nobody.music.NbMusicFetch
import io.nekohasekai.sagernet.nobody.music.NbMusicService
import io.nekohasekai.sagernet.nobody.music.NbMusicState
import io.nekohasekai.sagernet.nobody.music.NbMusicOnline
import io.nekohasekai.sagernet.nobody.music.NbMusicStore
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbMusicActivity : BrowserPageActivity() {

    override val pageTitle: String = "音乐播放器"

    private var hero: FrameLayout? = null
    private var heroCover: ImageView? = null
    private var heroTitle: TextView? = null
    private var heroArtist: TextView? = null
    private var heroBadge: TextView? = null
    private var stateLabel: TextView? = null
    private var speedLabel: TextView? = null
    private var sleepLabel: TextView? = null
    private var heroLyric: TextView? = null
    private var seek: SeekBar? = null
    private var timeLabel: TextView? = null
    private var playButton: TextView? = null
    private var floatChip: TextView? = null
    private var lyricChip: TextView? = null
    private var downloadChip: TextView? = null
    private var listHost: LinearLayout? = null
    private var statusLabel: TextView? = null
    private var chipsHost: LinearLayout? = null
    private var keywordInput: EditText? = null
    private var songs: List<NbMusic.Song> = emptyList()
    private var source = "热歌榜"
    private var loading = false
    private var heroCoverKey = ""
    private var localBusy = false

    private val listener: (String) -> Unit = { refreshHero() }

    override fun onBarExtra(bar: LinearLayout) {
        val manage = TextView(this)
        manage.text = "音源"
        manage.textSize = 13f
        manage.setTextColor(NbPalette.textSecondary(this))
        manage.setPadding(dp(8), dp(2), dp(4), dp(2))
        manage.setOnClickListener { openSources() }
        bar.addView(manage)
        val help = TextView(this)
        help.text = "说明"
        help.textSize = 13f
        help.setTextColor(NbPalette.textSecondary(this))
        help.setPadding(dp(8), dp(2), dp(4), dp(2))
        help.setOnClickListener { showHelp() }
        bar.addView(help)
    }

    override fun onPageCreate() {
        buildHero()
        buildTools()
        buildChips()
        val label = TextView(this)
        label.textSize = 12.5f
        label.setTextColor(NbPalette.textSecondary(this))
        label.setPadding(dp(2), dp(8), dp(2), dp(6))
        pageBody.addView(label)
        statusLabel = label
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        pageBody.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        listHost = host
        NbMusicState.subscribe(listener)
        paintChips()
        refreshHero()
        tick()
        restoreLast()
        loadChart("16", "热歌榜")
        hint("在线曲库实时取流不落盘；本地音乐直接读本机文件；歌词与封面按需联网取，取不到会写明原因")
    }

    private fun buildHero() {
        val frame = FrameLayout(this)
        frame.setPadding(0, 0, 0, 0)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(10)
        pageBody.addView(frame, params)
        hero = frame

        val inner = LinearLayout(this)
        inner.orientation = LinearLayout.VERTICAL
        inner.setPadding(dp(16), dp(16), dp(16), dp(14))
        val scrim = GradientDrawable()
        scrim.cornerRadius = dp(20).toFloat()
        scrim.setColor(Color.argb(205, 12, 14, 18))
        inner.background = scrim
        frame.addView(inner, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val cover = ImageView(this)
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        val coverBg = GradientDrawable()
        coverBg.cornerRadius = dp(14).toFloat()
        coverBg.setColor(Color.argb(255, 40, 44, 52))
        cover.background = coverBg
        head.addView(cover, LinearLayout.LayoutParams(dp(64), dp(64)))
        heroCover = cover
        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(dp(12), 0, 0, 0)
        val title = TextView(this)
        title.text = "还没有开始播放"
        title.textSize = 17f
        title.maxLines = 2
        title.setTextColor(Color.WHITE)
        texts.addView(title)
        heroTitle = title
        val artist = TextView(this)
        artist.text = "搜一首歌，或从榜单里点一首"
        artist.textSize = 12f
        artist.maxLines = 1
        artist.setTextColor(Color.argb(190, 255, 255, 255))
        artist.setPadding(0, dp(4), 0, 0)
        texts.addView(artist)
        heroArtist = artist
        head.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val badge = TextView(this)
        badge.textSize = 10.5f
        badge.setTextColor(Color.argb(220, 255, 255, 255))
        badge.gravity = Gravity.CENTER
        badge.setPadding(dp(8), dp(4), dp(8), dp(4))
        val badgeBg = GradientDrawable()
        badgeBg.cornerRadius = dp(8).toFloat()
        badgeBg.setColor(Color.argb(60, 255, 255, 255))
        badge.background = badgeBg
        head.addView(badge)
        heroBadge = badge
        inner.addView(head)

        val lyric = TextView(this)
        lyric.text = "歌词会在这里跟着进度滚动"
        lyric.textSize = 14f
        lyric.gravity = Gravity.CENTER
        lyric.maxLines = 3
        lyric.setTextColor(Color.argb(235, 255, 255, 255))
        lyric.setPadding(0, dp(14), 0, dp(6))
        lyric.minHeight = dp(58)
        lyric.setOnClickListener { showLyricSheet() }
        inner.addView(lyric)
        heroLyric = lyric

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
        inner.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val times = LinearLayout(this)
        times.orientation = LinearLayout.HORIZONTAL
        val position = TextView(this)
        position.text = "0:00 / 0:00"
        position.textSize = 11f
        position.setTextColor(Color.argb(170, 255, 255, 255))
        times.addView(position, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        timeLabel = position
        val state = TextView(this)
        state.text = "就绪"
        state.textSize = 11f
        state.setTextColor(Color.argb(170, 255, 255, 255))
        times.addView(state)
        inner.addView(times)
        stateLabel = state

        val controls = LinearLayout(this)
        controls.orientation = LinearLayout.HORIZONTAL
        controls.setPadding(0, dp(12), 0, 0)
        val prev = ghostChip("上一首")
        val play = accentChip("播放")
        playButton = play
        val next = ghostChip("下一首")
        val stop = ghostChip("停止")
        prev.setOnClickListener { NbMusicService.prev(this) }
        play.setOnClickListener { toggle() }
        next.setOnClickListener { NbMusicService.next(this) }
        stop.setOnClickListener { NbMusicService.stop(this) }
        controls.addView(prev, weightParams(0))
        controls.addView(play, weightParams(8))
        controls.addView(next, weightParams(8))
        controls.addView(stop, weightParams(0))
        inner.addView(controls)

        val extras = LinearLayout(this)
        extras.orientation = LinearLayout.HORIZONTAL
        extras.setPadding(0, dp(8), 0, 0)
        val lyricButton = ghostChip("歌词")
        val desktop = ghostChip("桌面歌词")
        lyricChip = desktop
        val floatButton = ghostChip("悬浮卡片")
        floatChip = floatButton
        lyricButton.setOnClickListener { showLyricSheet() }
        desktop.setOnClickListener { toggleDesktopLyric() }
        floatButton.setOnClickListener { toggleFloatCard() }
        extras.addView(lyricButton, weightParams(8))
        extras.addView(desktop, weightParams(8))
        extras.addView(floatButton, weightParams(0))
        inner.addView(extras)

        val extras2 = LinearLayout(this)
        extras2.orientation = LinearLayout.HORIZONTAL
        extras2.setPadding(0, dp(8), 0, 0)
        val speedChip = ghostChip("倍速")
        speedLabel = speedChip
        val sleepChip = ghostChip("定时关闭")
        sleepLabel = sleepChip
        val queueChip = ghostChip("播放队列")
        val sources = ghostChip("音源管理")
        speedChip.setOnClickListener { chooseSpeed() }
        sleepChip.setOnClickListener { chooseSleep() }
        queueChip.setOnClickListener { showQueue() }
        sources.setOnClickListener { openSources() }
        extras2.addView(speedChip, weightParams(8))
        extras2.addView(sleepChip, weightParams(8))
        extras2.addView(queueChip, weightParams(8))
        extras2.addView(sources, weightParams(0))
        inner.addView(extras2)

        val extras3 = LinearLayout(this)
        extras3.orientation = LinearLayout.HORIZONTAL
        extras3.setPadding(0, dp(8), 0, 0)
        val downloadNow = accentChip("下载当前")
        downloadChip = downloadNow
        val downloadAllChip = ghostChip("下载全部")
        val folderChip = ghostChip("下载目录")
        downloadNow.setOnClickListener { downloadCurrent() }
        downloadAllChip.setOnClickListener { downloadAll() }
        folderChip.setOnClickListener { showDownloadFolder() }
        extras3.addView(downloadNow, weightParams(8))
        extras3.addView(downloadAllChip, weightParams(8))
        extras3.addView(folderChip, weightParams(0))
        inner.addView(extras3)
    }

    private fun weightParams(right: Int): LinearLayout.LayoutParams {
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        params.rightMargin = dp(right)
        return params
    }

    private fun ghostChip(label: String): TextView {
        val view = TextView(this)
        view.text = label
        view.textSize = 12.5f
        view.gravity = Gravity.CENTER
        view.setTextColor(Color.WHITE)
        view.setPadding(dp(6), dp(10), dp(6), dp(10))
        val background = GradientDrawable()
        background.cornerRadius = dp(12).toFloat()
        background.setColor(Color.argb(46, 255, 255, 255))
        view.background = background
        return view
    }

    private fun accentChip(label: String): TextView {
        val view = TextView(this)
        view.text = label
        view.textSize = 13f
        view.gravity = Gravity.CENTER
        view.setTextColor(NbPalette.onAccent(this))
        view.setPadding(dp(6), dp(10), dp(6), dp(10))
        val background = GradientDrawable()
        background.cornerRadius = dp(12).toFloat()
        background.setColor(NbPalette.accent(this))
        view.background = background
        return view
    }

    private fun buildTools() {
        val card = NbKit.card(pageBody)
        val input = NbKit.input(this, "搜歌名、歌手或专辑", "")
        input.setSingleLine(true)
        keywordInput = input
        card.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(8), 0, 0)
        val go = NbKit.solidButton(row, "搜索") {
            val keyword = input.text.toString().trim()
            if (keyword.isEmpty()) NbUi.toast(this, "先输入关键词") else doSearch(keyword)
        }
        NbKit.attach(row, go, weightParams(8))
        val local = NbKit.button(row, "本地音乐") { loadLocal() }
        NbKit.attach(row, local, weightParams(8))
        val more = NbKit.button(row, "更多") { moreMenu() }
        NbKit.attach(row, more, weightParams(0))
        card.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun buildChips() {
        val scroll = HorizontalScrollView(this)
        scroll.isHorizontalScrollBarEnabled = false
        scroll.setPadding(0, dp(6), 0, dp(2))
        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        scroll.addView(chips)
        chipsHost = chips
        pageBody.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun sourceNames(): List<String> =
        listOf("正在播放", "搜索结果", "热歌榜", "新歌榜", "飙升榜", "本地音乐")

    private fun paintChips() {
        val host = chipsHost ?: return
        host.removeAllViews()
        for (name in sourceNames()) {
            val chip = TextView(this)
            chip.text = name
            chip.textSize = 12.5f
            chip.gravity = Gravity.CENTER
            chip.setPadding(dp(13), dp(7), dp(13), dp(7))
            val active = name == source
            chip.setTextColor(if (active) NbPalette.onAccent(this) else NbPalette.textPrimary(this))
            chip.background = NbKit.tintedBackground(
                this,
                if (active) NbPalette.accent(this) else NbPalette.accentSoft(this),
                12,
            )
            chip.alpha = if (active) 1f else 0.78f
            chip.setOnClickListener { selectSource(name) }
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.rightMargin = dp(8)
            host.addView(chip, params)
        }
    }

    private fun selectSource(name: String) {
        when (name) {
            "正在播放" -> {
                source = name
                paintChips()
                render()
            }
            "搜索结果" -> {
                source = name
                songs = NbMusic.results()
                paintChips()
                render()
            }
            "本地音乐" -> loadLocal()
            else -> {
                val chart = NbMusic.charts.firstOrNull { it.name == name } ?: return
                loadChart(chart.id, chart.name)
            }
        }
    }

    private fun moreMenu() {
        val actions = ArrayList<NbSheet.Action>()
        for (chart in NbMusic.charts) {
            actions.add(NbSheet.Action(label = chart.name, detail = "在线榜单 50 首") {
                loadChart(chart.id, chart.name)
            })
        }
        actions.add(NbSheet.Action(label = "本地音乐", detail = "扫描本机音频文件") { loadLocal() })
        actions.add(NbSheet.Action(label = "音源管理", detail = "启用、导入、导出音乐源") { openSources() })
        actions.add(NbSheet.Action(label = "在线音源", detail = "当前 " + NbMusicOnline.count(this) + " 条在线音源 · " + NbMusicOnline.stamp(this), emphasized = true) { showOnlineSources() })
        actions.add(NbSheet.Action(label = "桌面歌词", detail = "需要悬浮窗权限，跟随进度逐句显示") { toggleDesktopLyric() })
        actions.add(NbSheet.Action(label = "悬浮播放卡片", detail = "桌面小卡片，可拖动、可暂停切歌") { toggleFloatCard() })
        actions.add(NbSheet.Action(label = "显示专辑封面", detail = if (NbMusicStore.coverEnabled) "已开启" else "已关闭", checked = NbMusicStore.coverEnabled) {
            NbMusicStore.coverEnabled = !NbMusicStore.coverEnabled
            heroCover?.setImageDrawable(null)
            heroCoverKey = ""
            refreshHero()
            NbUi.toast(this, if (NbMusicStore.coverEnabled) "已开启封面" else "已关闭封面，节省流量")
        })
        actions.add(NbSheet.Action(label = "倍速播放", detail = speedText(NbMusicState.speed)) { chooseSpeed() })
        actions.add(NbSheet.Action(label = "睡眠定时", detail = sleepText()) { chooseSleep() })
        actions.add(NbSheet.Action(label = "播放队列", detail = "共 " + NbMusicState.queue.size + " 首 · 可跳转") { showQueue() })
        actions.add(NbSheet.Action(label = "歌词字号", detail = NbMusicStore.lyricSize.toString() + " 号") { chooseLyricSize() })
        actions.add(NbSheet.Action(label = "清理封面缓存", detail = NbImg.describe(this)) {
            NbImg.clear(this)
            NbUi.toast(this, "封面缓存已清理")
        })
        NbSheet.showMenu(this, "音乐播放器", "功能与设置", actions, searchable = false)
    }

    private fun speedText(value: Float): String {
        val text = if (value == value.toInt().toFloat()) value.toInt().toString() else value.toString()
        return text + "×" + (if (value == 1f) " · 原速" else "")
    }

    private fun sleepText(): String {
        val until = NbMusicState.sleepUntil
        if (until <= 0L) return "未开启"
        val left = ((until - System.currentTimeMillis()) / 60000L).toInt()
        return if (left <= 0) "即将停止" else "还剩 " + left + " 分钟"
    }

    private fun chooseSpeed() {
        val values = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
        val current = NbMusicState.speed
        val actions = values.map { value ->
            NbSheet.Action(
                label = speedText(value),
                detail = if (kotlin.math.abs(value - current) < 0.01f) "当前" else "只改速度，不改音调",
                checked = kotlin.math.abs(value - current) < 0.01f,
            ) {
                NbMusicService.speed(this, value)
                refreshHero()
            }
        }
        NbSheet.showMenu(this, "倍速播放", "系统 6.0 及以上支持实时变速", actions, searchable = false)
    }

    private fun chooseSleep() {
        val options = listOf(0, 15, 30, 60, 90)
        val actions = options.map { minutes ->
            NbSheet.Action(
                label = if (minutes == 0) "关闭定时" else minutes.toString() + " 分钟后暂停",
                detail = if (minutes == 0) "取消已经设好的定时" else "到点自动暂停，不会退出播放器",
                danger = minutes == 0,
            ) {
                NbMusicService.sleep(this, minutes)
                refreshHero()
            }
        }
        NbSheet.showMenu(this, "睡眠定时", "到点自动暂停，" + sleepText(), actions, searchable = false)
    }

    private fun showQueue() {
        val queue = NbMusicState.queue
        if (queue.isEmpty()) {
            NbUi.toast(this, "队列是空的，先搜一首或从榜单点一首")
            return
        }
        val actions = ArrayList<NbSheet.Action>()
        for (index in queue.indices) {
            val song = queue[index]
            val current = index == NbMusicState.index
            actions.add(
                NbSheet.Action(
                    label = (index + 1).toString() + ". " + song.name,
                    detail = song.subtitle + (if (current) " · 正在播放" else ""),
                    checked = current,
                ) {
                    NbMusicService.play(this, song, queue, index)
                    refreshHero()
                },
            )
        }
        NbSheet.showMenu(this, "播放队列", "共 " + queue.size + " 首 · 点一下跳过去播", actions, searchable = true)
    }

    private fun chooseLyricSize() {
        val sizes = listOf(13, 15, 16, 18, 20, 22, 25)
        val actions = sizes.map { size ->
            NbSheet.Action(label = size.toString() + " 号", detail = if (size == NbMusicStore.lyricSize) "当前" else "桌面歌词与播放页同步", checked = size == NbMusicStore.lyricSize) {
                NbMusicStore.lyricSize = size
                refreshHero()
                if (NbMusicStore.desktopLyric) NbFloat.start(this)
                NbUi.toast(this, "歌词字号已设为 " + size)
            }
        }
        NbSheet.showMenu(this, "歌词字号", "只影响歌词显示，不影响其它界面", actions, searchable = false)
    }

    private fun loadChart(id: String, name: String) {
        if (loading) return
        loading = true
        source = name
        paintChips()
        setStatus("正在加载" + name + "…")
        NbTask.io {
            val result = NbMusic.loadChart(id)
            NbUi.postAlive(this) {
                loading = false
                songs = result.first
                setStatus(result.second)
                render()
            }
        }
    }

    private fun doSearch(keyword: String) {
        if (loading) return
        loading = true
        source = "搜索结果"
        paintChips()
        setStatus("正在搜「" + keyword + "」…")
        NbTask.io {
            val result = NbMusic.search(this, keyword)
            NbUi.postAlive(this) {
                loading = false
                songs = result.songs
                setStatus(result.message)
                render()
            }
        }
    }

    private fun loadLocal() {
        if (localBusy) return
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
            androidx.core.app.ActivityCompat.requestPermissions(this, arrayOf(permission), REQ_AUDIO)
            NbUi.toast(this, "先允许读取音频，再点一次「本地音乐」")
            return
        }
        localBusy = true
        source = "本地音乐"
        paintChips()
        setStatus("正在扫描本机音乐…")
        NbTask.io {
            val result = NbMusic.localSongs(this)
            NbUi.postAlive(this) {
                localBusy = false
                songs = result.first
                setStatus(result.second)
                render()
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_AUDIO) return
        val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        if (granted) {
            loadLocal()
        } else {
            setStatus("没有音频读取权限，本地音乐列不出来；可以去系统设置里补授权")
        }
    }

    private fun setStatus(text: String) {
        statusLabel?.text = text
    }

    private fun restoreLast() {
        val saved = NbMusicStore.loadQueue()
        if (saved.first.isEmpty()) return
        NbMusicState.queue = saved.first
        NbMusicState.index = saved.second.coerceIn(0, saved.first.size - 1)
        NbMusicState.song = saved.first[NbMusicState.index]
        NbMusicState.durationMs = (NbMusicState.song?.durationSec ?: 0) * 1000L
        NbMusicState.positionMs = saved.third
        NbMusicState.message = "上次听到这里，点播放继续"
        refreshHero()
        heroCoverKey = ""
        setStatus("上次播放：" + (NbMusicState.song?.name ?: "") + "，点播放继续")
        render()
    }

    private fun toggle() {
        if (NbMusicState.song == null) {
            val first = songs.firstOrNull()
            if (first == null) {
                NbUi.toast(this, "先选一首歌")
                return
            }
            playAt(0)
            return
        }
        if (NbMusicState.prepared) {
            NbMusicService.toggle(this)
        } else {
            NbMusicService.resume(this, NbMusicState.positionMs)
        }
        refreshHero()
    }

    private fun playAt(index: Int) {
        val target = songs.getOrNull(index) ?: return
        NbMusicState.queue = songs
        NbMusicState.index = index
        NbMusicService.play(this, target, songs, index)
        setStatus("正在解析 " + target.name + " …")
        refreshHero()
    }

    private fun render() {
        val host = listHost ?: return
        host.removeAllViews()
        if (source == "正在播放") {
            val current = NbMusicState.song
            if (current == null) {
                NbB.empty(host, "还没有开始播放", "在「热歌榜」里点一首，或先搜索关键词")
            } else {
                NbB.section(host, "正在播放", NbMusicState.message.ifBlank { "就绪" })
                addRow(host, current, -1)
            }
            return
        }
        if (songs.isEmpty()) {
            val keyword = when (source) {
                "本地音乐" -> "把歌曲放进手机的「音乐」文件夹，再点一次「本地音乐」"
                "搜索结果" -> "换个关键词试试，或在音源管理里多开一个源"
                else -> "点上面的榜单，或直接搜索"
            }
            NbB.empty(host, "这里还没有内容", keyword)
            return
        }
        NbB.section(host, source, songs.size.toString() + " 首，点一下即播")
        songs.forEachIndexed { index, song -> addRow(host, song, index) }
    }

    private fun addRow(host: LinearLayout, song: NbMusic.Song, index: Int) {
        val card = NbKit.card(host)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val cover = ImageView(this)
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        val coverBg = GradientDrawable()
        coverBg.cornerRadius = dp(12).toFloat()
        coverBg.setColor(NbPalette.accentSoft(this))
        cover.background = coverBg
        row.addView(cover, LinearLayout.LayoutParams(dp(46), dp(46)))
        if (NbMusicStore.coverEnabled) {
            if (song.cover.startsWith("content://")) {
                runCatching { cover.setImageURI(android.net.Uri.parse(song.cover)) }
            }
        }
        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(dp(12), 0, dp(8), 0)
        val title = TextView(this)
        title.text = song.name
        title.textSize = 14.5f
        title.maxLines = 1
        title.setTextColor(if (index >= 0 && index == NbMusicState.index && song.key == NbMusicState.song?.key) NbPalette.accent(this) else NbPalette.textPrimary(this))
        texts.addView(title)
        val sub = TextView(this)
        sub.text = song.subtitle
        sub.textSize = 11.5f
        sub.maxLines = 1
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(3), 0, 0)
        texts.addView(sub)
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val duration = TextView(this)
        duration.text = NbMusic.formatDuration(song.durationSec)
        duration.textSize = 11.5f
        duration.setTextColor(NbPalette.textSecondary(this))
        row.addView(duration)
        card.addView(row)
        card.setOnClickListener {
            if (index >= 0) {
                playAt(index)
            } else if (NbMusicState.prepared) {
                toggle()
            } else {
                NbMusicService.resume(this, NbMusicState.positionMs)
            }
        }
        card.setOnLongClickListener {
            val actions = ArrayList<NbSheet.Action>()
            actions.add(
                NbSheet.Action(label = "立即播放", emphasized = true) {
                    if (index >= 0) playAt(index) else NbMusicService.resume(this, 0L)
                }
            )
            actions.add(
                NbSheet.Action(label = "查看歌词") {
                    NbUi.toast(this, "正在取歌词…")
                    NbTask.io {
                        val result = NbMusic.lyric(song)
                        NbUi.postAlive(this) { showLyricLines(song, result.first, result.second) }
                    }
                }
            )
            if (!song.isLocal) {
                actions.add(
                    NbSheet.Action(
                        label = "下载这首",
                        detail = "存到 音乐/NobodyVPN，整首 mp3 与同名歌词",
                    ) {
                        downloadSong(song)
                    }
                )
            }
            actions.add(
                NbSheet.Action(label = "加入播放队列") {
                    val queue = NbMusicState.queue.toMutableList()
                    if (queue.none { it.key == song.key }) {
                        queue.add(song)
                        NbMusicState.queue = queue
                        NbMusicService.sendQueue(this, queue)
                        NbUi.toast(this, "已加入队列，共 " + queue.size + " 首")
                    } else {
                        NbUi.toast(this, "队列里已经有这首")
                    }
                }
            )
            actions.add(
                NbSheet.Action(
                    label = "在律动轨道里听这首",
                    detail = "跳进音游，用它的多源曲库整首取歌并现场生成谱面",
                ) {
                    if (song.isLocal && song.localPath.isBlank()) {
                        NbUi.toast(this, "这首没有可用的本地路径")
                    } else {
                        NbGameActivity.openPage(
                            this,
                            NbGameActivity.gameUrl("site/beatline.html", song.name + " " + song.artist),
                        )
                    }
                }
            )
            actions.add(
                NbSheet.Action(label = "复制歌名", detail = song.name + " - " + song.artist) {
                    copyText(song.name + " " + song.artist)
                }
            )
            if (song.isLocal) {
                actions.add(
                    NbSheet.Action(label = "复制文件路径", detail = song.localPath.take(60)) {
                        copyText(song.localPath)
                    }
                )
            }
            NbSheet.showMenu(this, song.name, song.subtitle, actions, searchable = false)
            true
        }
    }

    private fun copyText(text: String) {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        manager.setPrimaryClip(android.content.ClipData.newPlainText("music", text))
        NbUi.toast(this, "已复制")
    }

    private fun downloadCurrent() {
        val song = NbMusicState.song
        if (song == null) {
            NbUi.toast(this, "先播一首，或者长按列表里的歌选「下载这首」")
            return
        }
        downloadSong(song)
    }

    private fun downloadSong(song: NbMusic.Song) {
        if (song.isLocal) {
            NbUi.toast(this, "这首本来就是本地文件")
            return
        }
        if (NbMusicFetch.busy(song.key)) {
            NbUi.toast(this, "这首正在下载")
            return
        }
        downloadChip?.text = "下载 0%"
        setStatus("正在准备下载 " + song.name + " …")
        NbTask.io {
            val result = NbMusicFetch.download(this, song) { done, total ->
                val percent = if (total > 0) (done * 100L / total).toInt() else 0
                NbUi.postAlive(this) {
                    downloadChip?.text = if (percent > 0) "下载 " + percent + "%" else "下载中"
                    setStatus(
                        "正在下载 " + song.name + " · " + sizeText(done) +
                            if (total > 0) " / " + sizeText(total) else "",
                    )
                }
            }
            NbUi.postAlive(this) {
                downloadChip?.text = "下载当前"
                if (result.first != null) {
                    setStatus(result.second)
                } else {
                    setStatus("下载失败：" + result.second)
                }
            }
        }
    }

    private fun downloadAll() {
        val list = if (source == "正在播放") listOfNotNull(NbMusicState.song) else songs
        if (list.isEmpty()) {
            NbUi.toast(this, "这个列表里还没有歌")
            return
        }
        val targets = list.filter { !it.isLocal }.take(60)
        if (targets.isEmpty()) {
            NbUi.toast(this, "列表里都是本地文件")
            return
        }
        downloadChip?.text = "下载 0/" + targets.size
        var ok = 0
        var failed = 0
        NbTask.io {
            for ((index, song) in targets.withIndex()) {
                NbUi.postAlive(this) {
                    downloadChip?.text = "下载 " + index + "/" + targets.size
                    setStatus("正在下载 " + song.name + "（" + (index + 1) + "/" + targets.size + "）")
                }
                val result = NbMusicFetch.download(this, song) { done, total ->
                    val percent = if (total > 0) (done * 100L / total).toInt() else 0
                    NbUi.postAlive(this) {
                        downloadChip?.text = (index + 1).toString() + "/" + targets.size + " · " + percent + "%"
                    }
                }
                if (result.first != null) ok++ else failed++
            }
            NbUi.postAlive(this) {
                downloadChip?.text = "下载当前"
                setStatus("批量下载完成：成功 " + ok + " 首，失败 " + failed + " 首，保存在 音乐/NobodyVPN")
            }
        }
    }

    private fun showDownloadFolder() {
        val dir = NbMusicFetch.folder(this)
        val actions = ArrayList<NbSheet.Action>()
        actions.add(
            NbSheet.Action(label = "复制保存路径", detail = dir.absolutePath) {
                copyText(dir.absolutePath)
            }
        )
        val files = dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: emptyList()
        actions.add(
            NbSheet.Action(label = "已下载列表", detail = files.size.toString() + " 个文件") {
                showDownloaded(files)
            }
        )
        NbSheet.showMenu(this, "下载目录", dir.absolutePath, actions, searchable = false)
    }

    private fun showDownloaded(files: List<java.io.File>) {
        if (files.isEmpty()) {
            NbUi.toast(this, "还没有下载过歌曲")
            return
        }
        val actions = ArrayList<NbSheet.Action>()
        for (file in files.take(40)) {
            actions.add(
                NbSheet.Action(label = file.name, detail = sizeText(file.length())) {
                    copyText(file.absolutePath)
                }
            )
        }
        NbSheet.showMenu(this, "已下载 " + files.size + " 个文件", "点一项复制它的完整路径", actions, searchable = true)
    }

    private fun sizeText(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.2f GB", bytes / 1073741824.0)
        bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
        bytes >= 1024L -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
        else -> bytes.toString() + " B"
    }

    private fun refreshHero() {
        val song = NbMusicState.song
        heroTitle?.text = song?.name ?: "还没有开始播放"
        heroArtist?.text = when {
            song == null -> "搜一首歌，或从榜单里点一首"
            else -> song.subtitle
        }
        heroBadge?.text = when {
            song == null -> "空闲"
            song.isLocal -> "本地"
            else -> "在线"
        }
        stateLabel?.text = if (NbMusicState.message.isBlank()) "就绪" else NbMusicState.message
        playButton?.text = if (NbMusicState.playing) "暂停" else "播放"
        speedLabel?.text = "倍速 " + speedText(NbMusicState.speed)
        sleepLabel?.text = if (NbMusicState.sleepUntil > 0L) "定时 " + sleepText() else "定时关闭"
        lyricChip?.alpha = if (NbMusicStore.desktopLyric) 1f else 0.75f
        floatChip?.alpha = if (NbMusicStore.floatCard) 1f else 0.75f
        paintProgress()
        paintLyric()
        paintCover(song)
        paintHeroBackground()
    }

    private fun paintCover(song: NbMusic.Song?) {
        val view = heroCover ?: return
        if (!NbMusicStore.coverEnabled) {
            view.setImageDrawable(null)
            return
        }
        val bitmap = NbMusicState.coverBitmap
        if (bitmap != null && !bitmap.isRecycled) {
            view.setImageDrawable(NbImg.rounded(this, bitmap, 14, false))
            return
        }
        val url = when {
            song == null -> ""
            song.cover.isNotBlank() -> song.cover
            else -> NbMusicState.coverUrl
        }
        if (url.isBlank()) {
            view.setImageDrawable(null)
            return
        }
        if (song != null && song.isLocal && song.cover.startsWith("content://")) {
            runCatching { view.setImageURI(android.net.Uri.parse(song.cover)) }
            return
        }
        if (heroCoverKey != url) {
            heroCoverKey = url
            NbImg.into(this, view, url, 14, false, NbPalette.accentSoft(this))
        }
    }

    private fun paintHeroBackground() {
        val frame = hero ?: return
        val bitmap = NbMusicState.coverBitmap
        val fallback = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(NbPalette.accentSoft(this), NbPalette.accent(this)),
        )
        fallback.cornerRadius = dp(20).toFloat()
        if (bitmap == null || bitmap.isRecycled || !NbMusicStore.coverEnabled) {
            frame.background = fallback
            return
        }
        val blurred = runCatching { NbImg.blurred(bitmap, 12) }.getOrNull()
        if (blurred == null) {
            frame.background = fallback
            return
        }
        frame.background = NbImg.rounded(this, blurred, 20, false)
    }

    private fun paintLyric() {
        val view = heroLyric ?: return
        val lines = NbMusicState.lines
        if (lines.isEmpty()) {
            view.text = when {
                NbMusicState.song == null -> "歌词会在这里跟着进度滚动"
                NbMusicState.lyricBusy -> "歌词加载中…"
                NbMusicState.lyricError.isNotBlank() -> "没有歌词：" + NbMusicState.lyricError.take(26)
                else -> "这首暂时没有歌词"
            }
            return
        }
        val index = NbMusicState.lineIndex
        val current = if (index in lines.indices) lines[index].text else ""
        val next = if (index + 1 in lines.indices) lines[index + 1].text else ""
        view.text = if (next.isBlank()) current else current + "\n" + next
        view.alpha = 1f
    }

    private fun paintProgress() {
        val duration = NbMusicState.durationMs
        if (duration > 0) {
            val ratio = (NbMusicState.positionMs * 1000 / duration).toInt().coerceIn(0, 1000)
            val bar = seek ?: return
            if (bar.isPressed) return
            bar.progress = ratio
            timeLabel?.text = NbMusic.formatMs(NbMusicState.positionMs) + " / " + NbMusic.formatMs(duration)
        } else {
            timeLabel?.text = "0:00 / 0:00"
        }
    }

    private var ticker: Runnable? = null
    private val tickHandler = Handler(Looper.getMainLooper())

    private fun tick() {
        val runnable = object : Runnable {
            override fun run() {
                paintProgress()
                paintLyric()
                tickHandler.postDelayed(this, 500L)
            }
        }
        ticker = runnable
        tickHandler.postDelayed(runnable, 500L)
    }

    private fun showOnlineSources() {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action(label = "更新在线音源", detail = "从官方清单拉取最新音源，失败会写明原因", emphasized = true) {
            Thread {
                val result = NbMusicOnline.refresh(this)
                runOnUiThread {
                    if (result.ok) {
                        NbUi.toast(this, "已更新 " + result.count + " 条在线音源")
                        refreshSources()
                    } else {
                        NbUi.toast(this, result.reason)
                    }
                }
            }.start()
        })
        actions.add(NbSheet.Action(label = "清空在线音源", detail = "只保留本机自己添加的音源") {
            NbMusicOnline.clear(this)
            refreshSources()
            NbUi.toast(this, "已清空在线音源")
        })
        NbSheet.showMenu(this, "在线音源", "官方清单随站点更新，软件不用重新安装", actions)
    }

    private fun refreshSources() {
        NbUi.toast(this, "音源已更新，下一次搜索就用新音源")
    }

    private fun toggleDesktopLyric() {
        val target = !NbMusicStore.desktopLyric
        if (target && !NbFloat.canDraw(this)) {
            NbFloat.request(this)
            NbUi.toast(this, "桌面歌词要「显示在其他应用上层」权限，授权后回来再点一次")
            return
        }
        NbMusicStore.desktopLyric = target
        NbFloat.sync(this)
        refreshHero()
        NbUi.toast(this, if (target) "桌面歌词已开启，可以拖动，点一下关闭" else "桌面歌词已关闭")
    }

    private fun toggleFloatCard() {
        val target = !NbMusicStore.floatCard
        if (target && !NbFloat.canDraw(this)) {
            NbFloat.request(this)
            NbUi.toast(this, "悬浮卡片要「显示在其他应用上层」权限，授权后回来再点一次")
            return
        }
        NbMusicStore.floatCard = target
        NbFloat.sync(this)
        refreshHero()
        NbUi.toast(this, if (target) "悬浮播放卡片已开启，可拖动、可切歌" else "悬浮播放卡片已关闭")
    }

    private fun showLyricSheet() {
        val song = NbMusicState.song
        if (song == null) {
            NbUi.toast(this, "还没有播放歌曲")
            return
        }
        if (NbMusicState.lines.isNotEmpty()) {
            showLyricLines(song, NbMusicState.lines, NbMusicState.lyricError)
            return
        }
        NbUi.toast(this, "正在取歌词…")
        NbTask.io {
            val result = NbMusic.lyric(song)
            NbUi.postAlive(this) {
                NbMusicState.lines = result.first
                NbMusicState.lyricError = result.second
                showLyricLines(song, result.first, result.second)
            }
        }
    }

    private fun showLyricLines(song: NbMusic.Song, lines: List<NbMusic.Line>, error: String) {
        if (lines.isEmpty()) {
            NbSheet.showDetail(
                this,
                "歌词",
                song.name,
                listOf(error.ifBlank { "这首没有提供歌词，换一首试试" }, "本地音乐可以放一份同名 .lrc，会自动读取"),
            )
            return
        }
        val rows = lines.map { line ->
            String.format(java.util.Locale.US, "%d:%02d  %s", line.timeMs / 60000, (line.timeMs % 60000) / 1000, line.text)
        }
        NbSheet.showDetail(this, "歌词", song.name + " · " + lines.size + " 行", rows, onCopy = {
            copyText(lines.joinToString("\n") { it.text })
        })
    }

    private fun openSources() {
        runCatching { startActivity(Intent(this, NbMusicSourceActivity::class.java)) }
            .onFailure { NbUi.toast(this, "打不开音源管理：" + (it.message ?: "未知原因")) }
    }

    private fun showHelp() {
        NbSheet.showDetail(
            this,
            "音乐播放器",
            "在线曲库 + 本地音乐 + 自定义音源",
            listOf(
                "在线搜索会同时并发查询你启用的每个音源，结果按歌名去重合并，状态行会写明每个源各出了几首、哪个源出错。",
                "播放走系统播放器，切到后台仍在播，通知栏可上一首、暂停、下一首、停止，通知里会带专辑封面。",
                "专辑封面按歌名去别的公开曲库匹配，匹配不到会如实写明，不占本地体积；不要封面可在「更多」里关掉。",
                "歌词逐句跟随进度显示在播放卡片里；桌面歌词要「显示在其他应用上层」权限，授权后可以拖动、点一下关闭。",
                "悬浮播放卡片是桌面小窗，可拖动、上一首、暂停、下一首、开关桌面歌词与关闭。",
                "本地音乐直接读取手机里的音频文件，同目录放一份同名 .lrc 就能显示歌词。",
                "音源管理里可以启用、停用、导入、导出音乐源；自定义源按 JSON 模板接入，接口返回直链音频即可播放。",
                "音频只在播放时实时取流，不落盘缓存，只有封面会缓存在本机，占用可以在「更多」里看到并清理。",
            ),
        )
    }

    override fun onResume() {
        super.onResume()
        refreshHero()
    }

    override fun onDestroy() {
        NbMusicState.unsubscribe(listener)
        ticker?.let { tickHandler.removeCallbacks(it) }
        super.onDestroy()
    }

    companion object {
        private const val REQ_AUDIO = 0x4D55

        fun open(context: Context) {
            runCatching { context.startActivity(Intent(context, NbMusicActivity::class.java)) }
                .onFailure { NbUi.toast(context, "无法打开音乐播放器") }
        }
    }
}
