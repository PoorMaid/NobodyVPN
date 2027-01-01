package io.nekohasekai.sagernet.nobody.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbUi

object NbMusicState {

    @Volatile var song: NbMusic.Song? = null
    @Volatile var queue: List<NbMusic.Song> = emptyList()
    @Volatile var index: Int = 0
    @Volatile var playing: Boolean = false
    @Volatile var prepared: Boolean = false
    @Volatile var positionMs: Long = 0L
    @Volatile var durationMs: Long = 0L
    @Volatile var message: String = ""

    var listener: (() -> Unit)? = null

    fun publish(text: String) {
        message = text
        val target = listener
        if (target != null) NbUi.post { target() }
    }

    fun reset() {
        song = null
        queue = emptyList()
        index = 0
        playing = false
        prepared = false
        positionMs = 0L
        durationMs = 0L
    }
}

class NbMusicService : Service() {

    private var player: MediaPlayer? = null
    private var foreground = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            val current = player
            if (current != null && NbMusicState.prepared) {
                NbMusicState.positionMs = runCatching { current.currentPosition.toLong() }.getOrDefault(0L)
            }
            handler.postDelayed(this, 500L)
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
                val rid = intent.getStringExtra(EXTRA_RID) ?: return START_STICKY
                val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
                val artist = intent.getStringExtra(EXTRA_ARTIST).orEmpty()
                val album = intent.getStringExtra(EXTRA_ALBUM).orEmpty()
                val duration = intent.getIntExtra(EXTRA_DURATION, 0)
                val index = intent.getIntExtra(EXTRA_INDEX, 0)
                play(NbMusic.Song(rid, name, artist, album, duration), index, intent.getStringArrayListExtra(EXTRA_QUEUE).orEmpty())
            }
            ACTION_TOGGLE -> toggle()
            ACTION_NEXT -> step(1)
            ACTION_PREV -> step(-1)
            ACTION_SEEK -> seekTo(intent.getLongExtra(EXTRA_POSITION, 0L))
            ACTION_STOP -> stopAll()
        }
        return START_STICKY
    }

    private fun play(song: NbMusic.Song, index: Int, queue: List<String>) {
        NbMusicState.song = song
        NbMusicState.index = index
        NbMusicState.playing = false
        NbMusicState.prepared = false
        NbMusicState.positionMs = 0L
        NbMusicState.durationMs = song.duration * 1000L
        NbMusicState.publish("正在解析播放地址…")
        release()
        val thread = Thread {
            val resolved = NbMusic.resolve(song.rid)
            val url = resolved.first
            if (url.isEmpty()) {
                NbMusicState.publish(if (resolved.second.isBlank()) "解析失败" else resolved.second)
                stopForegroundCompat()
                return@Thread
            }
            val created = runCatching { MediaPlayer() }.getOrNull()
            if (created == null) {
                NbMusicState.publish("无法创建播放器")
                return@Thread
            }
            player = created
            runCatching {
                created.setDataSource(url)
                created.setOnPreparedListener {
                    NbMusicState.prepared = true
                    NbMusicState.durationMs = it.duration.toLong()
                    it.start()
                    NbMusicState.playing = true
                    NbMusicState.publish("正在播放")
                    handler.removeCallbacks(ticker)
                    handler.post(ticker)
                    raise()
                }
                created.setOnCompletionListener {
                    NbMusicState.playing = false
                    NbMusicState.publish("播放结束")
                    stepInternal(1)
                }
                created.setOnErrorListener { _, what, extra ->
                    NbMusicState.playing = false
                    NbMusicState.publish("播放出错：" + what + " / " + extra)
                    true
                }
                created.prepareAsync()
            }.onFailure {
                NbMusicState.publish("播放失败：" + (it.message ?: it.javaClass.simpleName))
                release()
            }
        }
        thread.isDaemon = true
        thread.start()
        raise()
    }

    private fun toggle() {
        val current = player ?: return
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
        raise()
    }

    private fun seekTo(position: Long) {
        val current = player ?: return
        if (!NbMusicState.prepared) return
        val target = position.coerceAtLeast(0L)
        runCatching { current.seekTo(target.toInt()) }
        NbMusicState.positionMs = target
    }

    private fun step(delta: Int) {
        stepInternal(delta)
    }

    private fun stepInternal(delta: Int) {
        val queue = NbMusicState.queue
        if (queue.isEmpty()) return
        val next = NbMusicState.index + delta
        if (next < 0 || next >= queue.size) {
            NbMusicState.publish("已经是" + (if (delta > 0) "最后一首" else "第一首"))
            return
        }
        val song = queue[next]
        NbMusicState.index = next
        startSelfPlay(song)
    }

    private fun startSelfPlay(song: NbMusic.Song) {
        val intent = Intent(this, NbMusicService::class.java)
        intent.action = ACTION_PLAY
        intent.putExtra(EXTRA_RID, song.rid)
        intent.putExtra(EXTRA_NAME, song.name)
        intent.putExtra(EXTRA_ARTIST, song.artist)
        intent.putExtra(EXTRA_ALBUM, song.album)
        intent.putExtra(EXTRA_DURATION, song.duration)
        intent.putExtra(EXTRA_INDEX, NbMusicState.index)
        play(song, NbMusicState.index, emptyList())
    }

    private fun stopAll() {
        release()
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
            startForeground(ID, notification)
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
            .setSmallIcon(R.drawable.ic_baseline_download_24)
            .setContentTitle(title)
            .setContentText(subtitle + " · " + NbMusicState.message)
            .setContentIntent(open)
            .setOngoing(NbMusicState.playing)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, "上一首", serviceIntent(ACTION_PREV, 2))
            .addAction(0, if (NbMusicState.playing) "暂停" else "播放", serviceIntent(ACTION_TOGGLE, 3))
            .addAction(0, "下一首", serviceIntent(ACTION_NEXT, 4))
            .addAction(0, "停止", serviceIntent(ACTION_STOP, 5))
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
        const val EXTRA_RID = "rid"
        const val EXTRA_NAME = "name"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_ALBUM = "album"
        const val EXTRA_DURATION = "duration"
        const val EXTRA_INDEX = "index"
        const val EXTRA_QUEUE = "queue"
        const val EXTRA_POSITION = "position"

        fun start(context: Context, intent: Intent) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
            }
        }

        fun play(context: Context, song: NbMusic.Song, queue: List<NbMusic.Song>, index: Int) {
            NbMusicState.queue = queue
            NbMusicState.index = index
            val intent = Intent(context, NbMusicService::class.java)
            intent.action = ACTION_PLAY
            intent.putExtra(EXTRA_RID, song.rid)
            intent.putExtra(EXTRA_NAME, song.name)
            intent.putExtra(EXTRA_ARTIST, song.artist)
            intent.putExtra(EXTRA_ALBUM, song.album)
            intent.putExtra(EXTRA_DURATION, song.duration)
            intent.putExtra(EXTRA_INDEX, index)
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

        fun stop(context: Context) {
            start(context, Intent(context, NbMusicService::class.java).setAction(ACTION_STOP))
        }
    }
}
