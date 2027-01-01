package io.nekohasekai.sagernet.nobody.music

import io.nekohasekai.sagernet.nobody.core.NbTask
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.core.NbImg
import io.nekohasekai.sagernet.nobody.NbUi
import java.util.Collections

object NbMusicState {

    @Volatile var song: NbMusic.Song? = null
    @Volatile var queue: List<NbMusic.Song> = emptyList()
    @Volatile var index: Int = 0
    @Volatile var playing: Boolean = false
    @Volatile var prepared: Boolean = false
    @Volatile var positionMs: Long = 0L
    @Volatile var durationMs: Long = 0L
    @Volatile var message: String = ""
    @Volatile var coverUrl: String = ""
    @Volatile var coverBitmap: Bitmap? = null
    @Volatile var coverError: String = ""
    @Volatile var lines: List<NbMusic.Line> = emptyList()
    @Volatile var lyricError: String = ""
    @Volatile var lyricBusy: Boolean = false
    @Volatile var speed: Float = 1f
    @Volatile var sleepUntil: Long = 0L

    val lineIndex: Int get() = NbMusic.lineIndex(lines, positionMs)

    val currentLine: String
        get() {
            val linesNow = lines
            val indexNow = lineIndex
            if (indexNow < 0 || indexNow >= linesNow.size) return ""
            return linesNow[indexNow].text
        }

    private val listeners = Collections.synchronizedSet(LinkedHashSet<(String) -> Unit>())

    fun subscribe(listener: (String) -> Unit) {
        listeners.add(listener)
    }

    fun unsubscribe(listener: (String) -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyAll(kind: String) {
        val snapshot = synchronized(listeners) { listeners.toList() }
        for (item in snapshot) NbUi.post { runCatching { item(kind) } }
    }

    fun publish(text: String) {
        message = text
        notifyAll("message")
    }

    fun touch() = notifyAll("state")

    fun reset() {
        song = null
        queue = emptyList()
        index = 0
        playing = false
        prepared = false
        positionMs = 0L
        durationMs = 0L
        coverUrl = ""
        coverBitmap = null
        coverError = ""
        lines = emptyList()
        lyricError = ""
        notifyAll("state")
    }
}

class NbMusicService : Service() {

    private var player: MediaPlayer? = null
    private var sleepUntil = 0L
    private var foreground = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            checkSleep()
            val current = player
            if (current != null && NbMusicState.prepared) {
                NbMusicState.positionMs = runCatching { current.currentPosition.toLong() }.getOrDefault(0L)
                NbMusicState.touch()
            }
            handler.postDelayed(this, 400L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: return START_STICKY
        if (action != ACTION_STOP) raise()
        when (action) {
            ACTION_PLAY -> {
                val song = songOf(intent) ?: return START_STICKY
                val index = intent.getIntExtra(EXTRA_INDEX, 0)
                if (NbMusicState.queue.isEmpty()) NbMusicState.queue = listOf(song)
                NbMusicState.index = index
                open(song, intent.getLongExtra(EXTRA_SEEK, 0L))
            }
            ACTION_QUEUE -> {
                val queue = queueOf(intent)
                if (queue.isNotEmpty()) NbMusicState.queue = queue
            }
            ACTION_TOGGLE -> toggle()
            ACTION_NEXT -> step(1)
            ACTION_PREV -> step(-1)
            ACTION_SEEK -> seekTo(intent.getLongExtra(EXTRA_POSITION, 0L))
            ACTION_SPEED -> setSpeed(intent.getFloatExtra(EXTRA_SPEED, 1f))
            ACTION_SLEEP -> setSleep(intent.getIntExtra(EXTRA_MINUTES, 0))
            ACTION_STOP -> stopAll()
        }
        return START_STICKY
    }

    private fun songOf(intent: Intent): NbMusic.Song? {
        val id = intent.getStringExtra(EXTRA_ID) ?: return null
        return NbMusic.Song(
            id = id,
            sourceId = intent.getStringExtra(EXTRA_SOURCE).orEmpty(),
            name = intent.getStringExtra(EXTRA_NAME).orEmpty(),
            artist = intent.getStringExtra(EXTRA_ARTIST).orEmpty(),
            album = intent.getStringExtra(EXTRA_ALBUM).orEmpty(),
            durationSec = intent.getIntExtra(EXTRA_DURATION, 0),
            cover = intent.getStringExtra(EXTRA_COVER).orEmpty(),
            directUrl = intent.getStringExtra(EXTRA_URL).orEmpty(),
            localPath = intent.getStringExtra(EXTRA_PATH).orEmpty(),
        )
    }

    private fun queueOf(intent: Intent): List<NbMusic.Song> {
        val raw = intent.getStringExtra(EXTRA_QUEUE_JSON).orEmpty()
        if (raw.isBlank()) return emptyList()
        val array = runCatching { org.json.JSONArray(raw) }.getOrNull() ?: return emptyList()
        val list = ArrayList<NbMusic.Song>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            list.add(NbMusic.Song.fromJson(item))
        }
        return list
    }

    private fun open(song: NbMusic.Song, seekToMs: Long) {
        NbMusicState.song = song
        NbMusicState.playing = false
        NbMusicState.prepared = false
        NbMusicState.positionMs = seekToMs.coerceAtLeast(0L)
        NbMusicState.durationMs = (song.durationSec * 1000L).coerceAtLeast(0L)
        NbMusicState.coverUrl = ""
        NbMusicState.coverBitmap = null
        NbMusicState.coverError = ""
        NbMusicState.lines = emptyList()
        NbMusicState.lyricError = ""
        NbMusicState.publish("正在准备 " + song.name + " …")
        NbMusicState.touch()
        release()
        loadCover(song)
        loadLyric(song)
        val thread = Thread {
            val play = NbMusic.resolveBest(song)
            if (!play.ok) {
                NbMusicState.publish(play.error.ifBlank { "拿不到播放地址" })
                NbMusicState.playing = false
                NbMusicState.touch()
                raise()
                return@Thread
            }
            val created = runCatching { MediaPlayer() }.getOrNull()
            if (created == null) {
                NbMusicState.publish("无法创建播放器")
                NbMusicState.touch()
                return@Thread
            }
            player = created
            runCatching {
                when {
                    play.path.isNotBlank() -> created.setDataSource(play.path)
                    play.url.startsWith("content://") -> created.setDataSource(this, Uri.parse(play.url))
                    else -> created.setDataSource(play.url)
                }
                created.setOnPreparedListener {
                    NbMusicState.prepared = true
                    NbMusicState.durationMs = it.duration.toLong().coerceAtLeast(1L)
                    if (seekToMs > 0) runCatching { it.seekTo(seekToMs.toInt()) }
                    it.start()
                    applySpeedTo(it, NbMusicState.speed)
                    NbMusicState.playing = true
                    NbMusicState.publish("正在播放")
                    NbMusicState.touch()
                    handler.removeCallbacks(ticker)
                    handler.post(ticker)
                    raise()
                    remember()
                }
                created.setOnCompletionListener {
                    NbMusicState.playing = false
                    NbMusicState.publish("播放结束")
                    NbMusicState.touch()
                    stepInternal(1, true)
                }
                created.setOnErrorListener { _, what, extra ->
                    NbMusicState.playing = false
                    NbMusicState.prepared = false
                    NbMusicState.publish(describeError(what, extra))
                    NbMusicState.touch()
                    raise()
                    true
                }
                created.prepareAsync()
            }.onFailure {
                NbMusicState.publish("播放失败：" + (it.message ?: it.javaClass.simpleName))
                NbMusicState.touch()
                release()
            }
        }
        thread.isDaemon = true
        thread.start()
        raise()
    }

    private fun applySpeedTo(target: MediaPlayer, value: Float) {
        if (Build.VERSION.SDK_INT < 23) return
        if (value == 1f) return
        runCatching {
            val params = target.playbackParams
            params.speed = value
            target.playbackParams = params
        }
    }

    private fun setSpeed(value: Float) {
        val target = value.coerceIn(0.5f, 3f)
        NbMusicState.speed = target
        val current = player
        if (current == null || !NbMusicState.prepared) {
            NbMusicState.publish("倍速将设为 " + target + "×，下次播放生效")
            NbMusicState.touch()
            return
        }
        if (Build.VERSION.SDK_INT < 23) {
            NbMusicState.publish("系统版本低于 6.0，不支持倍速播放")
            NbMusicState.touch()
            return
        }
        val result = runCatching {
            val params = current.playbackParams
            params.speed = target
            current.playbackParams = params
        }
        if (result.isSuccess) {
            NbMusicState.publish("倍速 " + target + "×")
        } else {
            NbMusicState.publish("倍速设置失败：" + (result.exceptionOrNull()?.message ?: "系统解码器不支持"))
        }
        NbMusicState.touch()
    }

    private fun setSleep(minutes: Int) {
        if (minutes <= 0) {
            sleepUntil = 0L
            NbMusicState.sleepUntil = 0L
            NbMusicState.publish("已取消睡眠定时")
            NbMusicState.touch()
            raise()
            return
        }
        sleepUntil = System.currentTimeMillis() + minutes * 60000L
        NbMusicState.sleepUntil = sleepUntil
        NbMusicState.publish("将在 " + minutes + " 分钟后自动暂停")
        NbMusicState.touch()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        raise()
    }

    private fun checkSleep() {
        if (sleepUntil <= 0L) return
        if (System.currentTimeMillis() < sleepUntil) return
        sleepUntil = 0L
        NbMusicState.sleepUntil = 0L
        runCatching { player?.pause() }
        NbMusicState.playing = false
        NbMusicState.publish("睡眠定时到点，已暂停播放")
        NbMusicState.touch()
        raise()
    }

    private fun describeError(what: Int, extra: Int): String {
        val detail = when (extra) {
            MediaPlayer.MEDIA_ERROR_IO -> "读取音频失败，可能是网络不通或地址失效"
            MediaPlayer.MEDIA_ERROR_MALFORMED -> "音频格式不被系统解码器支持"
            MediaPlayer.MEDIA_ERROR_UNSUPPORTED -> "系统解码器不支持这种编码"
            MediaPlayer.MEDIA_ERROR_TIMED_OUT -> "连接超时，换个源或稍后重试"
            else -> "解码或网络异常（错误码 " + what + "/" + extra + "）"
        }
        return "播放出错：" + detail
    }

    private fun loadCover(song: NbMusic.Song) {
        if (!NbMusicStore.coverEnabled) return
        if (song.cover.isNotBlank()) {
            NbMusicState.coverUrl = song.cover
            NbMusicState.touch()
            decodeCover(song.cover)
            return
        }
        val thread = Thread {
            val resolved = NbMusic.cover(song)
            if (resolved.first.isNotBlank()) {
                NbMusicState.coverUrl = resolved.first
                NbMusicState.touch()
                decodeCover(resolved.first)
                raise()
            } else {
                NbMusicState.coverError = resolved.second
                NbMusicState.touch()
            }
        }
        thread.isDaemon = true
        thread.start()
    }

    private fun decodeCover(url: String) {
        val cached = NbImg.cached(url) ?: NbImg.fromDisk(this, url)
        if (cached != null) {
            NbMusicState.coverBitmap = cached
            NbMusicState.touch()
            raise()
            return
        }
        NbTask.io {
            val bitmap = runCatching { NbImg.download(this, url) }.getOrNull()
            if (bitmap != null) {
                NbImg.store(this, url, bitmap)
                NbMusicState.coverBitmap = bitmap
                NbMusicState.touch()
                raise()
            }
        }
    }

    private fun loadLyric(song: NbMusic.Song) {
        NbMusicState.lyricBusy = true
        NbTask.io {
            val result = NbMusic.lyric(song)
            NbMusicState.lines = result.first
            NbMusicState.lyricError = result.second
            NbMusicState.lyricBusy = false
            NbMusicState.touch()
        }
    }

    private fun remember() {
        val song = NbMusicState.song ?: return
        val queue = NbMusicState.queue.ifEmpty { listOf(song) }
        NbMusicStore.saveQueue(queue, NbMusicState.index, NbMusicState.positionMs)
    }

    private fun toggle() {
        val current = player ?: run {
            NbMusicState.publish("还没有开始播放")
            return
        }
        if (!NbMusicState.prepared) return
        if (current.isPlaying) {
            current.pause()
            NbMusicState.playing = false
            NbMusicState.publish("已暂停")
        } else {
            current.start()
            NbMusicState.playing = true
            NbMusicState.publish("继续播放")
        }
        NbMusicState.touch()
        raise()
    }

    private fun seekTo(position: Long) {
        val current = player ?: return
        if (!NbMusicState.prepared) return
        val target = position.coerceAtLeast(0L)
        runCatching { current.seekTo(target.toInt()) }
        NbMusicState.positionMs = target
        NbMusicState.touch()
    }

    private fun step(delta: Int) {
        stepInternal(delta, false)
    }

    private fun stepInternal(delta: Int, auto: Boolean) {
        val queue = NbMusicState.queue
        if (queue.isEmpty()) {
            if (auto) {
                NbMusicState.playing = false
                NbMusicState.touch()
            }
            return
        }
        val next = NbMusicState.index + delta
        if (next < 0 || next >= queue.size) {
            NbMusicState.publish("已经是" + (if (delta > 0) "最后一首" else "第一首"))
            if (auto) {
                NbMusicState.playing = false
                NbMusicState.touch()
            }
            return
        }
        NbMusicState.index = next
        open(queue[next], 0L)
    }

    private fun stopAll() {
        release()
        NbMusicService.stopFloat(this)
        NbMusicStore.saveQueue(emptyList(), 0, 0L)
        NbMusicState.reset()
        NbMusicState.publish("已停止")
        stopForegroundCompat()
        stopSelf()
    }

    private fun release() {
        handler.removeCallbacks(ticker)
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
    }

    private fun raise() {
        val notification = build()
        if (!foreground) {
            runCatching { startForeground(ID, notification) }
            foreground = true
        } else {
            runCatching { androidx.core.app.NotificationManagerCompat.from(this).notify(ID, notification) }
        }
    }

    private fun stopForegroundCompat() {
        if (foreground) {
            runCatching { stopForeground(true) }
            foreground = false
        }
        runCatching { androidx.core.app.NotificationManagerCompat.from(this).cancel(ID) }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(CHANNEL, "音乐播放", NotificationManager.IMPORTANCE_LOW).apply {
                description = "音乐播放器在后台播放时的状态与控制"
                setShowBadge(false)
            }
            manager?.createNotificationChannel(channel)
        }
    }

    private fun build(): android.app.Notification {
        val song = NbMusicState.song
        val title = song?.name ?: "音乐播放器"
        val subtitle = song?.subtitle ?: "准备播放"
        val open = PendingIntent.getActivity(
            this,
            1,
            Intent().setClassName(packageName, "io.nekohasekai.sagernet.nobody.browser.NbMusicActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            pendingFlags(),
        )
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_nb_music)
            .setContentTitle(title)
            .setContentText(subtitle + " · " + NbMusicState.message)
            .setContentIntent(open)
            .setOngoing(NbMusicState.playing)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(R.drawable.ic_nb_music, "上一首", serviceIntent(ACTION_PREV, 2))
            .addAction(R.drawable.ic_nb_music, if (NbMusicState.playing) "暂停" else "播放", serviceIntent(ACTION_TOGGLE, 3))
            .addAction(R.drawable.ic_nb_music, "下一首", serviceIntent(ACTION_NEXT, 4))
            .addAction(R.drawable.ic_nb_music, "停止", serviceIntent(ACTION_STOP, 5))
        val cover = NbMusicState.coverBitmap
        if (cover != null && !cover.isRecycled) runCatching { builder.setLargeIcon(cover) }
        if (NbMusicState.lines.isNotEmpty()) {
            val line = NbMusicState.currentLine
            if (line.isNotBlank()) builder.setSubText(line.take(60))
        }
        return builder.build()
    }

    private fun serviceIntent(action: String, code: Int): PendingIntent {
        val intent = Intent(this, NbMusicService::class.java).setAction(action)
        return PendingIntent.getService(this, code, intent, pendingFlags())
    }

    private fun pendingFlags(): Int =
        if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        else PendingIntent.FLAG_UPDATE_CURRENT

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        release()
        stopForegroundCompat()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "nb_music"
        const val ID = 1001
        const val ACTION_PLAY = "io.nekohasekai.sagernet.nobody.music.PLAY"
        const val ACTION_TOGGLE = "io.nekohasekai.sagernet.nobody.music.TOGGLE"
        const val ACTION_NEXT = "io.nekohasekai.sagernet.nobody.music.NEXT"
        const val ACTION_PREV = "io.nekohasekai.sagernet.nobody.music.PREV"
        const val ACTION_SEEK = "io.nekohasekai.sagernet.nobody.music.SEEK"
        const val ACTION_STOP = "io.nekohasekai.sagernet.nobody.music.STOP"
        const val ACTION_QUEUE = "io.nekohasekai.sagernet.nobody.music.QUEUE"
        const val ACTION_SPEED = "io.nekohasekai.sagernet.nobody.music.SPEED"
        const val ACTION_SLEEP = "io.nekohasekai.sagernet.nobody.music.SLEEP"
        const val EXTRA_ID = "id"
        const val EXTRA_SOURCE = "source"
        const val EXTRA_NAME = "name"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_ALBUM = "album"
        const val EXTRA_DURATION = "duration"
        const val EXTRA_COVER = "cover"
        const val EXTRA_URL = "url"
        const val EXTRA_PATH = "path"
        const val EXTRA_INDEX = "index"
        const val EXTRA_SEEK = "seek"
        const val EXTRA_QUEUE_JSON = "queue_json"
        const val EXTRA_POSITION = "position"
        const val EXTRA_SPEED = "speed"
        const val EXTRA_MINUTES = "minutes"

        fun start(context: Context, intent: Intent) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
            }
        }

        fun play(context: Context, song: NbMusic.Song, queue: List<NbMusic.Song>, index: Int) {
            NbMusicState.queue = queue.ifEmpty { listOf(song) }
            NbMusicState.index = index.coerceAtLeast(0)
            val intent = Intent(context, NbMusicService::class.java)
            intent.action = ACTION_PLAY
            intent.putExtra(EXTRA_ID, song.id)
            intent.putExtra(EXTRA_SOURCE, song.sourceId)
            intent.putExtra(EXTRA_NAME, song.name)
            intent.putExtra(EXTRA_ARTIST, song.artist)
            intent.putExtra(EXTRA_ALBUM, song.album)
            intent.putExtra(EXTRA_DURATION, song.durationSec)
            intent.putExtra(EXTRA_COVER, song.cover)
            intent.putExtra(EXTRA_URL, song.directUrl)
            intent.putExtra(EXTRA_PATH, song.localPath)
            intent.putExtra(EXTRA_INDEX, index)
            start(context, intent)
        }

        fun resume(context: Context, positionMs: Long) {
            val song = NbMusicState.song ?: return
            val intent = Intent(context, NbMusicService::class.java)
            intent.action = ACTION_PLAY
            intent.putExtra(EXTRA_ID, song.id)
            intent.putExtra(EXTRA_SOURCE, song.sourceId)
            intent.putExtra(EXTRA_NAME, song.name)
            intent.putExtra(EXTRA_ARTIST, song.artist)
            intent.putExtra(EXTRA_ALBUM, song.album)
            intent.putExtra(EXTRA_DURATION, song.durationSec)
            intent.putExtra(EXTRA_COVER, song.cover)
            intent.putExtra(EXTRA_URL, song.directUrl)
            intent.putExtra(EXTRA_PATH, song.localPath)
            intent.putExtra(EXTRA_INDEX, NbMusicState.index)
            intent.putExtra(EXTRA_SEEK, positionMs)
            start(context, intent)
        }

        fun sendQueue(context: Context, queue: List<NbMusic.Song>) {
            if (queue.isEmpty()) return
            val array = org.json.JSONArray()
            for (song in queue.take(200)) array.put(song.toJson())
            val intent = Intent(context, NbMusicService::class.java)
            intent.action = ACTION_QUEUE
            intent.putExtra(EXTRA_QUEUE_JSON, array.toString())
            start(context, intent)
        }

        fun toggle(context: Context) {
            start(context, Intent(context, NbMusicService::class.java).setAction(ACTION_TOGGLE))
        }

        fun next(context: Context) {
            start(context, Intent(context, NbMusicService::class.java).setAction(ACTION_NEXT))
        }

        fun prev(context: Context) {
            start(context, Intent(context, NbMusicService::class.java).setAction(ACTION_PREV))
        }

        fun seek(context: Context, positionMs: Long) {
            val intent = Intent(context, NbMusicService::class.java).setAction(ACTION_SEEK)
            intent.putExtra(EXTRA_POSITION, positionMs)
            start(context, intent)
        }

        fun speed(context: Context, value: Float) {
            val intent = Intent(context, NbMusicService::class.java).setAction(ACTION_SPEED)
            intent.putExtra(EXTRA_SPEED, value)
            start(context, intent)
        }

        fun sleep(context: Context, minutes: Int) {
            val intent = Intent(context, NbMusicService::class.java).setAction(ACTION_SLEEP)
            intent.putExtra(EXTRA_MINUTES, minutes)
            start(context, intent)
        }

        fun stop(context: Context) {
            start(context, Intent(context, NbMusicService::class.java).setAction(ACTION_STOP))
        }

        fun stopFloat(context: Context) {
            runCatching { NbFloat.stop(context) }
        }
    }
}
