package io.nekohasekai.sagernet.nobody.music

import io.nekohasekai.sagernet.nobody.core.NbImg

import io.nekohasekai.sagernet.nobody.music.NbMusicService

import io.nekohasekai.sagernet.nobody.music.NbMusicStore

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbUi

object NbFloat {

    fun canDraw(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 23) Settings.canDrawOverlays(context) else true

    fun request(context: Context): Boolean {
        if (canDraw(context)) return true
        if (Build.VERSION.SDK_INT < 23) return true
        return runCatching {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrElse {
            NbUi.toast(context, "打不开悬浮窗授权页，请手动到系统设置里给本应用「显示在其他应用上层」权限")
            false
        }
    }

    fun start(context: Context) {
        runCatching {
            val intent = Intent(context, NbFloatService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }
    }

    fun stop(context: Context) {
        runCatching { context.stopService(Intent(context, NbFloatService::class.java)) }
    }

    fun sync(context: Context) {
        val wanted = NbMusicStore.floatCard || NbMusicStore.desktopLyric
        if (wanted && canDraw(context)) start(context) else stop(context)
    }
}

class NbFloatService : Service() {

    private var manager: WindowManager? = null
    private var card: View? = null
    private var lyric: View? = null
    private var cardParams: WindowManager.LayoutParams? = null
    private var lyricParams: WindowManager.LayoutParams? = null
    private var cardTitle: TextView? = null
    private var cardSub: TextView? = null
    private var cardPlay: TextView? = null
    private var cardCover: ImageView? = null
    private var lyricText: TextView? = null
    private var handler: android.os.Handler? = null

    private val listener: (String) -> Unit = { _ -> schedule() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        manager = getSystemService(WINDOW_SERVICE) as? WindowManager
        handler = android.os.Handler(android.os.Looper.getMainLooper())
        NbMusicState.subscribe(listener)
        startForegroundSafe()
        rebuild()
    }

    private fun startForegroundSafe() {
        if (Build.VERSION.SDK_INT < 26) return
        runCatching {
            val channel = android.app.NotificationChannel(
                "nb_float",
                "悬浮播放",
                android.app.NotificationManager.IMPORTANCE_MIN,
            ).apply { setShowBadge(false) }
            (getSystemService(android.app.NotificationManager::class.java))?.createNotificationChannel(channel)
            val notification = androidx.core.app.NotificationCompat.Builder(this, "nb_float")
                .setSmallIcon(io.nekohasekai.sagernet.R.drawable.ic_nb_music)
                .setContentTitle("悬浮播放已开启")
                .setContentText("桌面歌词与悬浮播放卡片")
                .setOngoing(true)
                .build()
            startForeground(1002, notification)
        }
    }

    private fun schedule() {
        val handlerNow = handler ?: return
        handlerNow.removeCallbacks(refresh)
        handlerNow.postDelayed(refresh, 260L)
    }

    private val refresh = Runnable { rebuild() }

    private fun rebuild() {
        val wantCard = NbMusicStore.floatCard
        val wantLyric = NbMusicStore.desktopLyric
        if (!NbFloat.canDraw(this)) {
            NbMusicStore.floatCard = false
            NbMusicStore.desktopLyric = false
            stopSelf()
            return
        }
        if (!wantCard && !wantLyric) {
            stopSelf()
            return
        }
        if (wantCard) ensureCard() else removeCard()
        if (wantLyric) ensureLyric() else removeLyric()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private fun ensureCard() {
        val wm = manager ?: return
        val existing = card
        if (existing == null) {
            val view = buildCard()
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                android.graphics.PixelFormat.TRANSLUCENT,
            )
            params.gravity = Gravity.BOTTOM or Gravity.START
            params.x = dp(14)
            params.y = dp(120)
            runCatching { wm.addView(view, params) }.onFailure {
                NbUi.toast(this, "悬浮卡片加不上：" + (it.message ?: "系统拒绝了悬浮窗"))
                NbMusicStore.floatCard = false
                return
            }
            card = view
            cardParams = params
            drag(view, params) { runCatching { manager?.updateViewLayout(view, params) } }
        }
        syncCard()
    }

    private fun removeCard() {
        val view = card ?: return
        runCatching { manager?.removeView(view) }
        card = null
        cardParams = null
        cardTitle = null
        cardSub = null
        cardPlay = null
        cardCover = null
    }

    private fun removeLyric() {
        val view = lyric ?: return
        runCatching { manager?.removeView(view) }
        lyric = null
        lyricParams = null
        lyricText = null
    }

    private fun ensureLyric() {
        val wm = manager ?: return
        if (lyric == null) {
            val container = FrameLayout(this)
            val text = TextView(this)
            text.textSize = NbMusicStore.lyricSize.toFloat()
            text.setTextColor(Color.WHITE)
            text.gravity = Gravity.CENTER
            text.setShadowLayer(6f, 0f, 1f, Color.BLACK)
            text.setPadding(dp(10), dp(6), dp(10), dp(6))
            container.addView(text, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            container.setBackgroundColor(Color.argb(96, 0, 0, 0))
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                android.graphics.PixelFormat.TRANSLUCENT,
            )
            params.gravity = Gravity.BOTTOM
            params.y = dp(56)
            container.setOnClickListener {
                NbMusicStore.desktopLyric = false
                removeLyric()
                if (!NbMusicStore.floatCard) stopSelf()
            }
            drag(container, params) { manager?.updateViewLayout(container, params) }
            runCatching { wm.addView(container, params) }.onFailure {
                NbUi.toast(this, "桌面歌词加不上：" + (it.message ?: "系统拒绝了悬浮窗"))
                NbMusicStore.desktopLyric = false
                return
            }
            lyric = container
            lyricParams = params
            lyricText = text
        }
        val target = lyricText ?: return
        val line = NbMusicState.currentLine
        target.text = when {
            line.isNotBlank() -> line
            NbMusicState.lyricBusy -> "歌词加载中…"
            NbMusicState.lyricError.isNotBlank() -> "没有歌词：" + NbMusicState.lyricError.take(30)
            NbMusicState.song == null -> "还没有播放，点一下关闭桌面歌词"
            else -> "等待歌词…"
        }
    }

    private fun buildCard(): View {
        val wrapper = LinearLayout(this)
        wrapper.orientation = LinearLayout.VERTICAL
        val background = GradientDrawable()
        background.cornerRadius = dp(18).toFloat()
        background.setColor(Color.argb(226, 22, 24, 28))
        background.setStroke(dp(1), Color.argb(60, 255, 255, 255))
        wrapper.background = background
        wrapper.setPadding(dp(12), dp(10), dp(12), dp(10))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val cover = ImageView(this)
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        val coverBg = GradientDrawable()
        coverBg.cornerRadius = dp(10).toFloat()
        coverBg.setColor(Color.argb(255, 46, 50, 58))
        cover.background = coverBg
        head.addView(cover, LinearLayout.LayoutParams(dp(42), dp(42)))
        cardCover = cover
        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(dp(10), 0, dp(10), 0)
        val title = TextView(this)
        title.textSize = 13.5f
        title.setTextColor(Color.WHITE)
        title.maxLines = 1
        texts.addView(title)
        cardTitle = title
        val sub = TextView(this)
        sub.textSize = 11f
        sub.setTextColor(Color.argb(190, 255, 255, 255))
        sub.maxLines = 1
        texts.addView(sub)
        cardSub = sub
        head.addView(texts, LinearLayout.LayoutParams(dp(150), LinearLayout.LayoutParams.WRAP_CONTENT))
        wrapper.addView(head)

        val controls = LinearLayout(this)
        controls.orientation = LinearLayout.HORIZONTAL
        controls.setPadding(0, dp(8), 0, 0)
        val prev = chip("上一首")
        val play = chip("播放")
        cardPlay = play
        val next = chip("下一首")
        val lyricButton = chip("歌词")
        val close = chip("关闭")
        prev.setOnClickListener { NbMusicService.prev(this) }
        play.setOnClickListener { NbMusicService.toggle(this) }
        next.setOnClickListener { NbMusicService.next(this) }
        lyricButton.setOnClickListener {
            val target = !NbMusicStore.desktopLyric
            if (target && !NbFloat.canDraw(this)) {
                NbFloat.request(this)
                return@setOnClickListener
            }
            NbMusicStore.desktopLyric = target
            if (target) ensureLyric() else removeLyric()
            NbUi.toast(this, if (target) "桌面歌词已开启" else "桌面歌词已关闭")
        }
        close.setOnClickListener {
            NbMusicStore.floatCard = false
            NbMusicStore.desktopLyric = false
            removeCard()
            removeLyric()
            stopSelf()
        }
        controls.addView(prev, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(play, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(next, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(lyricButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(close, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        wrapper.addView(controls)
        return wrapper
    }

    private fun chip(label: String): TextView {
        val view = TextView(this)
        view.text = label
        view.textSize = 11.5f
        view.gravity = Gravity.CENTER
        view.setTextColor(Color.WHITE)
        view.setPadding(dp(4), dp(6), dp(4), dp(6))
        val background = GradientDrawable()
        background.cornerRadius = dp(10).toFloat()
        background.setColor(Color.argb(48, 255, 255, 255))
        view.background = background
        return view
    }

    private fun drag(view: View, params: WindowManager.LayoutParams?, update: () -> Unit) {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = 0f
        val slop = dp(6).toFloat()
        view.setOnTouchListener { _, event ->
            val layout = params ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = layout.x
                    startY = layout.y
                    moved = 0f
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    moved = maxOf(moved, kotlin.math.abs(dx) + kotlin.math.abs(dy))
                    layout.x = startX + dx.toInt()
                    layout.y = startY - dy.toInt()
                    update()
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved <= slop) runCatching { view.performClick() }
                    true
                }
                else -> true
            }
        }
    }

    private fun syncCard() {
        val song = NbMusicState.song
        cardTitle?.text = song?.name ?: "还没有播放"
        cardSub?.text = when {
            song == null -> "在音乐播放器里选一首"
            NbMusicState.message.isNotBlank() -> NbMusicState.message.take(28)
            else -> song.subtitle.take(28)
        }
        cardPlay?.text = if (NbMusicState.playing) "暂停" else "播放"
        val cover = cardCover
        if (cover != null) {
            val bitmap = NbMusicState.coverBitmap
            if (bitmap != null && !bitmap.isRecycled) {
                cover.setImageBitmap(bitmap)
            } else {
                val url = NbMusicState.coverUrl
                if (url.isNotBlank()) NbImg.into(this, cover, url, 10) else cover.setImageDrawable(null)
            }
        }
    }

    override fun onDestroy() {
        NbMusicState.unsubscribe(listener)
        handler?.removeCallbacks(refresh)
        removeCard()
        removeLyric()
        super.onDestroy()
    }
}
