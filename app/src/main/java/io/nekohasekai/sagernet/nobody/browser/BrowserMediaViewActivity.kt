package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.MediaController
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class BrowserMediaViewActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PATH = "nobody_path"

        fun openImage(context: Context, file: File) = open(context, file)

        fun openMedia(context: Context, file: File) = open(context, file)

        private fun open(context: Context, file: File) {
            val intent = Intent(context, BrowserMediaViewActivity::class.java).apply {
                putExtra(EXTRA_PATH, file.absolutePath)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
            } catch (e: Throwable) {
                NbUi.toast(context, "无法打开文件预览")
            }
        }
    }

    private lateinit var image: NbZoomImageView
    private lateinit var video: VideoView
    private lateinit var title: android.widget.TextView
    private var file: File? = null
    private var changed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_nobody_media_view)
        val path = intent.getStringExtra(EXTRA_PATH).orEmpty()
        val target = File(path)
        file = target
        image = findViewById(R.id.media_image)
        video = findViewById(R.id.media_video)
        title = findViewById(R.id.media_title)
        title.text = target.name
        findViewById<View>(R.id.media_back).setOnClickListener { finishWithResult() }
        findViewById<View>(R.id.media_share).setOnClickListener { NbFiles.share(this, target) }
        findViewById<View>(R.id.media_more).setOnClickListener { showMore() }
        if (!target.exists()) {
            NbUi.toast(this, "文件不存在或已被移动")
            finish()
            return
        }
        if (NbFiles.isVideo(target.name) || NbFiles.isAudio(target.name)) {
            playVideo(target)
        } else {
            showImage(target)
        }
    }

    private fun showImage(target: File) {
        image.visibility = View.VISIBLE
        NbTask.scope.launch(Dispatchers.IO) {
            val bitmap = decode(target)
            NbUi.postAlive(this@BrowserMediaViewActivity) {
                if (isFinishing || isDestroyed) {
                    bitmap?.recycle()
                    return@postAlive
                }
                if (bitmap == null) {
                    NbUi.toast(this@BrowserMediaViewActivity, "无法解析该图片，可尝试用其他应用打开")
                } else {
                    image.showImage(bitmap)
                }
            }
        }
    }

    private fun decode(target: File): Bitmap? = try {
        val probe = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(target.absolutePath, probe)
        val longest = maxOf(probe.outWidth, probe.outHeight)
        var sample = 1
        while (longest / sample > 2048) sample *= 2
        BitmapFactory.decodeFile(target.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (e: Throwable) {
        null
    }

    private fun playVideo(target: File) {
        video.visibility = View.VISIBLE
        val controller = MediaController(this)
        controller.setAnchorView(video)
        video.setMediaController(controller)
        video.setVideoPath(target.absolutePath)
        video.setOnPreparedListener { player ->
            player.isLooping = false
            runCatching { video.start() }
        }
        video.setOnErrorListener { _, _, _ ->
            NbUi.toast(this, "内建播放器无法播放该格式，可改用其他应用打开")
            true
        }
    }

    private fun showMore() {
        val target = file ?: return
        val actions = arrayListOf(
            NbSheet.Action("用其他应用打开") { NbFiles.openExternal(this, target) },
            NbSheet.Action(getString(R.string.nobody_browser_share)) {
                NbFiles.share(this, target)
            },
            NbSheet.Action(getString(R.string.nobody_browser_rename)) { rename(target) },
            NbSheet.Action("文件信息") {
                val size = if (target.exists()) NbFiles.sizeText(target.length()) else "未知"
                NbSheet.showDetail(
                    this,
                    target.name,
                    NbFiles.typeLabel(target.name),
                    listOf(
                        "类型： " + NbFiles.typeLabel(target.name),
                        "大小： " + size,
                        "路径： " + target.absolutePath,
                    ),
                    null,
                    null,
                )
            },
            NbSheet.Action(getString(R.string.nobody_browser_delete), 0, danger = true) {
                deleteFile(target)
            },
        )
        NbSheet.showMenu(this, target.name, NbFiles.typeLabel(target.name), actions)
    }

    private fun rename(target: File) {
        val input = NbKit.input(this, "输入新的文件名", target.name)
        MaterialAlertDialogBuilder(this)
            .setTitle("重命名")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val dest = NbFiles.rename(target, input.text.toString())
                if (dest == null) {
                    NbUi.toast(this, "重命名失败，名称已存在或含非法字符")
                } else {
                    file = dest
                    title.text = dest.name
                    changed = true
                    NbUi.toast(this, "已重命名为 " + dest.name)
                }
            }
            .show()
    }

    private fun deleteFile(target: File) {
        NbKit.confirm(this, "删除文件", "将永久删除 " + target.name + "，此操作不可撤销。", "删除", danger = true) {
            val ok = NbFiles.delete(target)
            NbUi.toast(this, if (ok) "已删除" else "删除失败")
            if (ok) {
                changed = true
                finishWithResult()
            }
        }
    }

    private fun finishWithResult() {
        setResult(if (changed) RESULT_OK else RESULT_CANCELED)
        finish()
    }

    override fun onBackPressed() {
        finishWithResult()
    }

    override fun onPause() {
        super.onPause()
        runCatching { if (video.isPlaying) video.pause() }
    }

    override fun onDestroy() {
        runCatching { video.stopPlayback() }
        super.onDestroy()
    }
}