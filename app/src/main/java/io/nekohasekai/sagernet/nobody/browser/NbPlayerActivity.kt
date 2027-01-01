package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.ui.ThemedActivity

@OptIn(UnstableApi::class)
class NbPlayerActivity : ThemedActivity() {

    private var player: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var errorView: TextView? = null
    private var titleView: TextView? = null

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this)
        root.setBackgroundColor(0xFF000000.toInt())
        setContentView(root)
        val view = PlayerView(this)
        view.setBackgroundColor(0xFF000000.toInt())
        view.useController = true
        playerView = view
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(10), dp(10), dp(10), dp(6))
        val back = TextView(this)
        back.text = "←"
        back.textSize = 22f
        back.setTextColor(0xFFFFFFFF.toInt())
        back.setPadding(dp(8), dp(2), dp(14), dp(2))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val title = TextView(this)
        title.text = "正在播放"
        title.textSize = 14f
        title.setTextColor(0xFFFFFFFF.toInt())
        title.isSingleLine = true
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        titleView = title
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val more = TextView(this)
        more.text = "⋯"
        more.textSize = 20f
        more.setTextColor(0xFFFFFFFF.toInt())
        more.setPadding(dp(10), dp(2), dp(6), dp(2))
        more.setOnClickListener { showMenu() }
        bar.addView(more)
        root.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.TOP })

        val error = TextView(this)
        error.textSize = 12.5f
        error.setTextColor(0xFFFF8A80.toInt())
        error.setPadding(dp(14), dp(8), dp(14), dp(8))
        error.visibility = View.GONE
        errorView = error
        root.addView(error, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.BOTTOM })

        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val name = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val referer = intent.getStringExtra(EXTRA_REFERER).orEmpty()
        if (name.isNotBlank()) title.text = name
        if (url.isBlank()) {
            showError("没有拿到播放地址，退回上一页重新选一集")
            return
        }
        start(url, referer)
    }

    private fun start(url: String, referer: String) {
        release()
        errorView?.visibility = View.GONE
        val dataSource = DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12000)
            .setReadTimeoutMs(15000)
            .setDefaultRequestProperties(
                buildMap {
                    put("Referer", if (referer.isBlank()) "https://www.baidu.com/" else referer)
                    put("Accept", "*/*")
                },
            )
        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .build()
        player = exo
        playerView?.player = exo
        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                showError(describe(error))
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) NbUi.toast(this@NbPlayerActivity, "播放结束")
            }
        })
        runCatching {
            exo.setMediaItem(MediaItem.fromUri(url))
            exo.prepare()
            exo.playWhenReady = true
        }.onFailure { showError("播放器初始化失败：" + (it.message ?: it.javaClass.simpleName)) }
    }

    private fun describe(error: PlaybackException): String {
        val code = when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "源返回了错误状态码"
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "地址不存在或已失效"
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "连不上源服务器"
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "连接源服务器超时"
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> "这个格式播放器解不了"
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> "本机解码器初始化失败"
            PlaybackException.ERROR_CODE_DECODING_FAILED -> "解码失败"
            PlaybackException.ERROR_CODE_UNSPECIFIED -> "播放器未指明的错误"
            else -> "错误码 " + error.errorCode
        }
        val cause = error.cause?.message
        return code + (if (cause.isNullOrBlank()) "" else "：" + cause)
    }

    private fun showError(message: String) {
        errorView?.text = message + "\n可以换线路、换源重试，或把地址交给浏览器打开"
        errorView?.visibility = View.VISIBLE
        NbUi.toast(this, message)
    }

    private fun showMenu() {
        val actions = ArrayList<io.nekohasekai.sagernet.nobody.NbSheet.Action>()
        actions.add(io.nekohasekai.sagernet.nobody.NbSheet.Action(label = "重新加载", detail = "播放中断时用") {
            val url = intent.getStringExtra(EXTRA_URL).orEmpty()
            if (url.isNotBlank()) start(url, intent.getStringExtra(EXTRA_REFERER).orEmpty())
        })
        actions.add(io.nekohasekai.sagernet.nobody.NbSheet.Action(label = "用内置浏览器打开", detail = "播放器解不了时交给网页播放器") {
            val url = intent.getStringExtra(EXTRA_URL).orEmpty()
            if (url.isNotBlank()) BrowserActivity.open(this, url)
        })
        actions.add(io.nekohasekai.sagernet.nobody.NbSheet.Action(label = "分享到外部浏览器") {
            val url = intent.getStringExtra(EXTRA_URL).orEmpty()
            runCatching {
                startActivity(
                    Intent.createChooser(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)), "外部浏览器打开"),
                )
            }.onFailure { NbUi.toast(this, "没有可用的外部浏览器") }
        })
        actions.add(io.nekohasekai.sagernet.nobody.NbSheet.Action(label = "复制播放地址") {
            val url = intent.getStringExtra(EXTRA_URL).orEmpty()
            runCatching {
                val clip = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clip.setPrimaryClip(android.content.ClipData.newPlainText("url", url))
            }
            NbUi.toast(this, "已复制")
        })
        actions.add(
            io.nekohasekai.sagernet.nobody.NbSheet.Action(label = "声音与画面异常怎么办", detail = "常见问题的处理顺序") {
                io.nekohasekai.sagernet.nobody.NbSheet.showDetail(
                    this,
                    "播放排错",
                    "按顺序试一遍",
                    listOf(
                        "先换一条线路，同一个源通常有两条以上线路，编码不一样。",
                        "再换一个源：不同源给的清晰度和编码都不同，有的源用 H.265，本机可能没有硬解。",
                        "还是不行就用「用内置浏览器打开」，网页播放器走的解码路径与原生播放器不同。",
                        "如果提示地址失效，说明源刚更新过库，退回列表重新搜一次即可拿到新地址。",
                    ),
                )
            },
        )
        io.nekohasekai.sagernet.nobody.NbSheet.showMenu(this, "播放器", "换源、浏览器打开或复制地址", actions)
    }

    override fun onPause() {
        super.onPause()
        player?.pause()
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    private fun release() {
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
        playerView?.player = null
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val EXTRA_URL = "player_url"
        private const val EXTRA_TITLE = "player_title"
        private const val EXTRA_REFERER = "player_referer"
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

        fun open(context: Context, url: String, title: String, referer: String = "") {
            if (url.isBlank()) {
                NbUi.toast(context, "没有可播放的地址")
                return
            }
            val intent = Intent(context, NbPlayerActivity::class.java)
            intent.putExtra(EXTRA_URL, url)
            intent.putExtra(EXTRA_TITLE, title)
            intent.putExtra(EXTRA_REFERER, referer)
            if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }.onFailure { NbUi.toast(context, "无法打开播放器") }
        }
    }
}
