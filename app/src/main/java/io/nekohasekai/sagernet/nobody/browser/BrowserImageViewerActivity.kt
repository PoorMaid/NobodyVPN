package io.nekohasekai.sagernet.nobody.browser

import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserImageBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File

class BrowserImageViewerActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserImageBinding
    private var files: List<File> = emptyList()
    private var index = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserImageBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        val single = intent?.getStringExtra(EXTRA_PATH).orEmpty()
        val list = intent?.getStringExtra(EXTRA_LIST).orEmpty()
        files = if (list.isNotBlank()) {
            list.split("\n").map { File(it) }.filter { it.isFile }
        } else {
            listOfNotNull(single.takeIf { it.isNotBlank() }?.let { File(it) })
        }
        if (files.isEmpty()) {
            finish()
            return
        }
        index = files.indexOfFirst { it.absolutePath == single }.coerceAtLeast(0)
        binding.btnImageClose.setOnClickListener { finish() }
        binding.btnImageMore.setOnClickListener { showMore() }
        binding.btnImagePrev.setOnClickListener { step(-1) }
        binding.btnImageNext.setOnClickListener { step(1) }
        binding.imageView.onSwipe = { direction -> step(direction) }
        binding.btnImageShare.setOnClickListener { share() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })
        show()
    }

    private fun step(direction: Int) {
        if (files.size <= 1) return
        index = (index + direction + files.size) % files.size
        show()
    }

    private fun show() {
        val file = files[index]
        binding.imageTitle.text = file.name
        binding.imageMeta.text = if (files.size > 1) {
            (index + 1).toString() + " / " + files.size + " · " + BrowserFs.sizeText(file.length())
        } else {
            BrowserFs.sizeText(file.length())
        }
        binding.imageBar.visibility = if (files.size > 1) View.VISIBLE else View.GONE
        binding.imageProgress.visibility = View.VISIBLE
        NbTask.io {
            val bitmap = BrowserThumbs.decode(file, 2400)
            NbUi.post {
                binding.imageProgress.visibility = View.GONE
                if (bitmap == null) {
                    NbUi.toast(this, "无法解码这张图片")
                    return@post
                }
                binding.imageView.setBitmap(bitmap)
            }
        }
    }

    private fun share() {
        val file = files.getOrNull(index) ?: return
        BrowserFs.share(this, listOf(file))
    }

    private fun showMore() {
        val file = files.getOrNull(index) ?: return
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("分享", R.drawable.ic_social_share) { share() })
        actions.add(NbSheet.Action("用其他应用打开", R.drawable.ic_nobody_open_in_new_24) {
            BrowserOpener.chooseOpener(this, file)
        })
        actions.add(NbSheet.Action("适应屏幕", R.drawable.ic_baseline_fullscreen_24) { binding.imageView.reset() })
        actions.add(NbSheet.Action("查看属性", R.drawable.ic_baseline_info_24) { showInfo(file) })
        actions.add(NbSheet.Action("删除", R.drawable.ic_nobody_delete, danger = true) {
            NbSheet.showConfirm(this, "删除图片", file.name, "删除") {
                NbTask.io {
                    val ok = BrowserFs.delete(file)
                    NbUi.post {
                        if (ok) {
                            NbUi.toast(this, "已删除")
                            files = files.filter { it.absolutePath != file.absolutePath }
                            if (files.isEmpty()) finish() else {
                                index = index.coerceAtMost(files.size - 1)
                                show()
                            }
                        } else {
                            NbUi.toast(this, "删除失败，请检查存储权限")
                        }
                    }
                }
            }
        })
        NbSheet.showMenu(this, file.name, "图片预览", actions)
    }

    private fun showInfo(file: File) {
        NbTask.io {
            val options = android.graphics.BitmapFactory.Options()
            options.inJustDecodeBounds = true
            android.graphics.BitmapFactory.decodeFile(file.absolutePath, options)
            val lines = ArrayList<String>()
            lines.add("路径：" + file.absolutePath)
            if (options.outWidth > 0) lines.add("分辨率：" + options.outWidth + " × " + options.outHeight)
            lines.add("大小：" + BrowserFs.sizeText(file.length()))
            lines.add("修改时间：" + BrowserFs.timeText(file.lastModified()))
            NbUi.post {
                NbSheet.showDetail(this, file.name, "图片信息", lines)
            }
        }
    }

    companion object {
        const val EXTRA_PATH = "nobody_image_path"
        const val EXTRA_LIST = "nobody_image_list"
    }
}
