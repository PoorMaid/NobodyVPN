package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File

class BrowserScanActivity : ThemedActivity() {

    private lateinit var root: LinearLayout
    private lateinit var preview: ImageView
    private lateinit var resultText: TextView
    private var cameraFile: File? = null
    private val perm = io.nekohasekai.sagernet.nobody.NbPerm(this)

    private val gallery = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) decodeFromUri(uri)
    }

    private val camera = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val file = cameraFile
        if (result.resultCode != RESULT_OK || file == null || !file.exists()) return@registerForActivityResult
        decode(file)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.setPadding(dp(20), dp(16), dp(20), dp(24))
        setContentView(root)
        io.nekohasekai.sagernet.nobody.NbGlass.apply(root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(root, top = true, bottom = true)

        val bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER_VERTICAL
        val back = TextView(this)
        back.text = "←"
        back.textSize = 22f
        back.setTextColor(NbPalette.textPrimary(this))
        back.setPadding(dp(4), dp(4), dp(14), dp(4))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val title = TextView(this)
        title.text = "扫一扫"
        title.textSize = 18f
        title.setTextColor(NbPalette.textPrimary(this))
        bar.addView(title)
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        preview = ImageView(this)
        preview.scaleType = ImageView.ScaleType.FIT_CENTER
        preview.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
        preview.setImageResource(io.nekohasekai.sagernet.R.drawable.ic_nobody_scan)
        root.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(240)).apply { topMargin = dp(12) })

        resultText = TextView(this)
        resultText.text = "拍照或选择一张包含二维码的图片"
        resultText.textSize = 12.5f
        resultText.setTextColor(NbPalette.textSecondary(this))
        resultText.gravity = Gravity.CENTER
        resultText.setPadding(0, dp(12), 0, dp(12))
        root.addView(resultText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        button("拍照扫描") {
            perm.ask(android.Manifest.permission.CAMERA) { granted ->
                if (granted) shoot() else NbUi.toast(this, "未获得相机权限，可从相册选择")
            }
        }
        button("从相册选择") { runCatching { gallery.launch("image/*") } }
        button("手动输入链接") { manual() }
    }

    private fun dp(value: Int): Int = NbB.dp(this, value)

    private fun button(text: String, action: () -> Unit) {
        val view = MaterialButton(this)
        view.text = text
        view.textSize = 14f
        view.setOnClickListener { action() }
        rootAdd(view)
    }

    private fun rootAdd(view: android.view.View) {
        root.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) })
    }

    private fun shoot() {
        val file = File(cacheDir, "scan_" + System.currentTimeMillis() + ".jpg")
        cameraFile = file
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        val uri = androidx.core.content.FileProvider.getUriForFile(
            this,
            packageName + ".cache",
            file,
        )
        intent.putExtra(MediaStore.EXTRA_OUTPUT, uri)
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching {
            if (intent.resolveActivity(packageManager) == null) throw IllegalStateException("no camera app")
            camera.launch(intent)
        }.onFailure {
            NbUi.toast(this, "这台机器没有可用相机，改用相册选择")
            runCatching { gallery.launch("image/*") }
        }
    }

    private fun decodeFromUri(uri: Uri) {
        NbTask.io {
            val bitmap = runCatching {
                contentResolver.openInputStream(uri)?.use { loadBitmap(it.readBytes()) }
            }.getOrNull()
            NbUi.post {
                if (bitmap == null) {
                    NbUi.toast(this, "图片读取失败")
                } else {
                    preview.setImageBitmap(bitmap)
                    decodeBitmap(bitmap)
                }
            }
        }
    }

    private fun decode(file: File) {
        NbTask.io {
            val bitmap = runCatching { loadBitmap(file.readBytes()) }.getOrNull()
            NbUi.post {
                if (bitmap != null) {
                    preview.setImageBitmap(bitmap)
                    decodeBitmap(bitmap)
                } else {
                    NbUi.toast(this, "照片读取失败")
                }
            }
        }
    }

    private fun loadBitmap(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val options = BitmapFactory.Options()
        options.inSampleSize = sampleFor(bounds.outWidth, bounds.outHeight)
        options.inPreferredConfig = Bitmap.Config.ARGB_8888
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (bitmap != null) return bitmap
        options.inSampleSize = 1
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun sampleFor(width: Int, height: Int): Int {
        var sample = 1
        var edge = maxOf(width, height)
        while (edge / sample > 2600) sample *= 2
        return sample
    }

    private fun decodeBitmap(bitmap: Bitmap) {
        resultText.setTextColor(NbPalette.textSecondary(this))
        resultText.text = "正在识别…"
        NbTask.io {
            val text = runCatching { QrDecoder.decode(bitmap) }.getOrNull()
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                if (text.isNullOrBlank()) {
                    resultText.text = "没有识别到二维码，可以裁剪到只剩二维码再试"
                    resultText.setTextColor(NbPalette.danger(this))
                } else {
                    showResult(text)
                }
            }
        }
    }

    private fun showResult(text: String) {
        resultText.setTextColor(NbPalette.accent(this))
        resultText.text = text
        MaterialAlertDialogBuilder(this)
            .setTitle("识别结果")
            .setMessage(text)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton("复制") { _, _ ->
                val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("scan", text))
                NbUi.toast(this, "已复制")
            }
            .setPositiveButton("访问") { _, _ ->
                BrowserActivity.open(this, text)
                finish()
            }
            .show()
    }

    private fun manual() {
        val input = EditText(this)
        input.hint = "https://"
        input.inputType = InputType.TYPE_TEXT_VARIATION_URI
        MaterialAlertDialogBuilder(this)
            .setTitle("输入链接")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("访问") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    BrowserActivity.open(this, text)
                    finish()
                }
            }
            .show()
    }
}
