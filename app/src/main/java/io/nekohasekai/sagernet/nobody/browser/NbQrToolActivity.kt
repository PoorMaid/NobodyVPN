package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbQrToolActivity : BrowserPageActivity() {

    override val pageTitle: String = "二维码"

    private var mode = "生成"
    private var chipRow: LinearLayout? = null
    private var host: LinearLayout? = null
    private var preview: ImageView? = null
    private var resultView: TextView? = null
    private var current: Bitmap? = null

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        decode(uri)
    }

    override fun onPageCreate() {
        if (intent?.getStringExtra("tool_id") == "qrscan") mode = "识别"
        section("二维码", "本机生成与识别，图片不会上传")
        val scroll = HorizontalScrollView(this)
        scroll.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        scroll.addView(row)
        chipRow = row
        for (item in listOf("生成", "识别")) {
            val chip = TextView(this)
            chip.text = item
            chip.textSize = 13f
            chip.setPadding(dp(12), dp(7), dp(12), dp(7))
            chip.gravity = Gravity.CENTER
            chip.tag = item
            chip.setOnClickListener {
                mode = item
                paintChips()
                render()
            }
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.rightMargin = dp(8)
            row.addView(chip, params)
        }
        pageBody.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        host = body
        pageBody.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        paintChips()
        render()
    }

    private fun paintChips() {
        val row = chipRow ?: return
        for (index in 0 until row.childCount) {
            val chip = row.getChildAt(index) as? TextView ?: continue
            val label = chip.tag as? String ?: continue
            val active = label == mode
            chip.setTextColor(if (active) NbPalette.onAccent(this) else NbPalette.textPrimary(this))
            chip.background = if (active) {
                NbKit.tintedBackground(this, NbPalette.accent(this), 12)
            } else {
                NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
            }
        }
    }

    private fun render() {
        val body = host ?: return
        body.removeAllViews()
        preview = null
        resultView = null
        current = null
        if (mode == "生成") renderGenerate(body) else renderScan(body)
    }

    private fun renderGenerate(body: LinearLayout) {
        val input = NbKit.input(this, "要写入二维码的文字或链接", "https://")
        input.minLines = 3
        input.setSingleLine(false)
        val card = NbKit.card(body)
        card.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        val make = NbKit.solidButton(actions, "生成二维码") {
            val text = input.text.toString().trim()
            if (text.isEmpty()) {
                NbUi.toast(this, "请先填写内容")
                return@solidButton
            }
            val bitmap = BrowserQr.make(text, 720)
            if (bitmap == null) {
                NbUi.toast(this, "生成失败，内容可能过长")
                return@solidButton
            }
            current = bitmap
            preview?.setImageBitmap(bitmap)
            resultView?.text = "内容长度：" + text.length + " 字符\n尺寸：720 × 720 像素\n纠错等级：M"
        }
        val save = NbKit.button(actions, "保存到相册") {
            val bitmap = current
            if (bitmap == null) {
                NbUi.toast(this, "请先生成二维码")
                return@button
            }
            val path = BrowserQr.save(this, bitmap, "蜥蜴工具箱二维码")
            NbUi.toast(this, if (path.startsWith("失败")) path else "已保存：" + path)
        }
        val share = NbKit.button(actions, "分享图片") {
            val bitmap = current
            if (bitmap == null) {
                NbUi.toast(this, "请先生成二维码")
                return@button
            }
            shareBitmap(bitmap)
        }
        val p1 = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f)
        p1.rightMargin = dp(8)
        actions.addView(make, p1)
        NbKit.attach(actions, save, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val holder = NbKit.card(body)
        val image = ImageView(this)
        image.adjustViewBounds = true
        image.scaleType = ImageView.ScaleType.FIT_CENTER
        holder.addView(image, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(240)))
        preview = image
        val text = TextView(this)
        text.textSize = 13f
        text.setTextColor(NbPalette.textSecondary(this))
        text.setPadding(0, dp(8), 0, 0)
        text.text = "填写内容后点生成，二维码会显示在下方"
        holder.addView(text, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        resultView = text
        hint("二维码内容完全在本机编码，不会经过任何服务器")
    }

    private fun renderScan(body: LinearLayout) {
        val card = NbKit.card(body)
        val pick = NbKit.solidButton(card, "从相册或文件选择图片") {
            try {
                picker.launch(arrayOf("image/*"))
            } catch (e: Throwable) {
                NbUi.toast(this, "无法打开文件选择器")
            }
        }
        pick.gravity = Gravity.CENTER
        NbKit.attach(card, pick, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val holder = NbKit.card(body)
        val image = ImageView(this)
        image.adjustViewBounds = true
        image.scaleType = ImageView.ScaleType.FIT_CENTER
        holder.addView(image, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220)))
        preview = image
        val result = TextView(this)
        result.textSize = 14f
        result.setTextIsSelectable(true)
        result.setTextColor(NbPalette.textPrimary(this))
        result.setPadding(0, dp(8), 0, 0)
        result.text = "支持二维码、DataMatrix、Aztec、PDF417、Code128、EAN 等常见格式"
        holder.addView(result, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        resultView = result
        val actions = NbKit.card(body)
        NbB.row(actions, "打开识别到的链接", "识别成功后可一键访问") {
            val text = resultView?.text?.toString() ?: ""
            val start = text.indexOf("识别结果：")
            if (start < 0) {
                NbUi.toast(this, "还没有识别到内容")
                return@row
            }
            val content = text.substring(start + 5).trim()
            if (content.startsWith("http://") || content.startsWith("https://")) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(content)))
                } catch (e: Throwable) {
                    NbUi.toast(this, "没有可打开该链接的应用")
                }
            } else {
                NbUi.toast(this, "内容不是网页链接，可以长按结果复制")
            }
        }
        NbB.row(actions, "复制识别结果", null) {
            val text = resultView?.text?.toString() ?: ""
            val start = text.indexOf("识别结果：")
            if (start < 0) {
                NbUi.toast(this, "还没有识别到内容")
                return@row
            }
            val manager = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            manager.setPrimaryClip(android.content.ClipData.newPlainText("二维码内容", text.substring(start + 5).trim()))
            NbUi.toast(this, "已复制")
        }
        hint("识别在本机完成，图片不会被上传；模糊或倾斜的图片可能识别失败，可以换一张更清晰的图重试")
    }

    private fun decode(uri: Uri) {
        resultView?.text = "正在识别…"
        NbTask.io {
            val bitmap = try {
                openImage(uri)
            } catch (e: Throwable) {
                null
            }
            if (bitmap == null) {
                NbUi.postAlive(this@NbQrToolActivity) {
                    preview?.setImageDrawable(null)
                    resultView?.text = "图片读取失败：无法解码该文件，可能不是图片或文件已损坏"
                }
                return@io
            }
            val content = QrDecoder.decode(bitmap)
            NbUi.postAlive(this@NbQrToolActivity) {
                preview?.setImageBitmap(bitmap)
                resultView?.text = if (content.isNullOrBlank()) {
                    "识别失败：没有在这张图片里找到有效的码。可以裁剪到码附近，或换一张更清晰的图"
                } else {
                    "识别结果：" + content
                }
            }
        }
    }

    private fun openImage(uri: Uri): Bitmap? {
        val options = BitmapFactory.Options()
        options.inJustDecodeBounds = true
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        var sample = 1
        while (options.outWidth / sample > 2400 || options.outHeight / sample > 2400) sample *= 2
        val decodeOptions = BitmapFactory.Options()
        decodeOptions.inSampleSize = sample
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOptions) }
    }

    private fun shareBitmap(bitmap: Bitmap) {
        try {
            val dir = java.io.File(cacheDir, "qr")
            if (!dir.exists()) dir.mkdirs()
            val file = java.io.File(dir, "qr-" + System.currentTimeMillis() + ".png")
            java.io.FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            val uri = androidx.core.content.FileProvider.getUriForFile(this, packageName + ".cache", file)
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = "image/png"
            intent.putExtra(Intent.EXTRA_STREAM, uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, "分享二维码"))
        } catch (e: Throwable) {
            NbUi.toast(this, "分享失败：" + (e.message ?: e.javaClass.simpleName))
        }
    }
}
