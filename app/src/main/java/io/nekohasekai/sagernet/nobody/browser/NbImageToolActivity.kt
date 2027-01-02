package io.nekohasekai.sagernet.nobody.browser

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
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
import io.nekohasekai.sagernet.nobody.core.NbToolNet
import io.nekohasekai.sagernet.nobody.ui.NbKit
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class NbImageToolActivity : BrowserPageActivity() {

    override val pageTitle: String = "图片处理"

    private var mode = "压缩"
    private var chipRow: LinearLayout? = null
    private var host: LinearLayout? = null
    private var preview: ImageView? = null
    private var info: TextView? = null
    private var loaded: Bitmap? = null
    private var sourceName = ""

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        load(uri)
    }

    override fun onPageCreate() {
        if (intent?.getStringExtra("tool_id") == "watermark") mode = "水印"
        section("图片处理", "压缩与水印都在本机完成，原图不会被修改")
        val scroll = HorizontalScrollView(this)
        scroll.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        scroll.addView(row)
        chipRow = row
        for (item in listOf("压缩", "水印")) {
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
        info = null
        val pickCard = NbKit.card(body)
        val load = NbKit.solidButton(pickCard, "选择图片") {
            try {
                picker.launch(arrayOf("image/*"))
            } catch (e: Throwable) {
                NbUi.toast(this, "无法打开文件选择器")
            }
        }
        load.gravity = Gravity.CENTER
        NbKit.attach(pickCard, load, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val holder = NbKit.card(body)
        val image = ImageView(this)
        image.adjustViewBounds = true
        image.scaleType = ImageView.ScaleType.FIT_CENTER
        holder.addView(image, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(200)))
        preview = image
        val text = TextView(this)
        text.textSize = 13f
        text.setTextColor(NbPalette.textSecondary(this))
        text.setPadding(0, dp(8), 0, 0)
        text.text = "还没有选择图片"
        holder.addView(text, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        info = text
        if (mode == "压缩") renderCompress(body) else renderWatermark(body)
    }

    private fun renderCompress(body: LinearLayout) {
        section("压缩参数", "按目标质量与最长边缩放，导出为 JPEG 或 WebP")
        val form = NbKit.card(body)
        val quality = NbKit.input(this, "图片质量 1 到 100，默认 80", "80")
        form.addView(quality, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val edge = NbKit.input(this, "最长边像素，留空表示不缩放", "")
        form.addView(edge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val formatRow = LinearLayout(this)
        formatRow.orientation = LinearLayout.HORIZONTAL
        val jpeg = NbKit.button(formatRow, "导出 JPEG") { compress(quality.text.toString(), edge.text.toString(), false) }
        val webp = NbKit.button(formatRow, "导出 WebP") { compress(quality.text.toString(), edge.text.toString(), true) }
        val p1 = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        p1.rightMargin = dp(8)
        NbKit.attach(formatRow, jpeg, p1)
        NbKit.attach(formatRow, webp, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        form.addView(formatRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hint("压缩后会保存到相册，同时显示压缩前后体积；图片过大时会先按最长边缩放再编码")
    }

    private fun renderWatermark(body: LinearLayout) {
        section("水印设置", "文字水印会以半透明方式叠加在图片右下角或居中")
        val form = NbKit.card(body)
        val text = NbKit.input(this, "水印文字", "蜥蜴工具箱")
        form.addView(text, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val position = NbKit.input(this, "位置：右下 / 左下 / 居中 / 右上，默认右下", "右下")
        form.addView(position, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val alpha = NbKit.input(this, "不透明度 20 到 100，默认 60", "60")
        form.addView(alpha, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val size = NbKit.input(this, "字号占图片长边的百分比，默认 5", "5")
        form.addView(size, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val go = NbKit.solidButton(form, "生成带水印的图片") {
            watermark(text.text.toString(), position.text.toString(), alpha.text.toString(), size.text.toString())
        }
        go.gravity = Gravity.CENTER
        NbKit.attach(form, go, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hint("水印只写入导出的新文件，原图保持不变")
    }

    private fun load(uri: Uri) {
        sourceName = uri.lastPathSegment ?: "image"
        info?.text = "正在读取图片…"
        NbTask.io {
            val bitmap = try {
                val options = BitmapFactory.Options()
                options.inJustDecodeBounds = true
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                var sample = 1
                while (options.outWidth / sample > 4096 || options.outHeight / sample > 4096) sample *= 2
                val real = BitmapFactory.Options()
                real.inSampleSize = sample
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, real) }
            } catch (e: Throwable) {
                null
            }
            NbUi.postAlive(this@NbImageToolActivity) {
                if (bitmap == null) {
                    info?.text = "读取失败：这个文件无法解码为图片"
                    return@postAlive
                }
                loaded = bitmap
                preview?.setImageBitmap(bitmap)
                info?.text = "尺寸 " + bitmap.width + " × " + bitmap.height + " 像素 · 约 " + NbToolNet.formatBytes((bitmap.byteCount).toLong()) + " 内存占用"
            }
        }
    }

    private fun compress(qualityText: String, edgeText: String, webp: Boolean) {
        val bitmap = loaded
        if (bitmap == null) {
            NbUi.toast(this, "请先选择图片")
            return
        }
        val quality = (qualityText.trim().toIntOrNull() ?: 80).coerceIn(1, 100)
        val edge = edgeText.trim().toIntOrNull()
        NbTask.io {
            var target = bitmap
            if (edge != null && edge > 0) {
                val maxSide = maxOf(bitmap.width, bitmap.height)
                if (maxSide > edge) {
                    val scale = edge.toFloat() / maxSide
                    target = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
                }
            }
            val format = if (webp) Bitmap.CompressFormat.WEBP else Bitmap.CompressFormat.JPEG
            val extension = if (webp) "webp" else "jpg"
            val output = java.io.ByteArrayOutputStream()
            target.compress(format, quality, output)
            val bytes = output.toByteArray()
            val path = saveBytes(bytes, extension)
            if (webp && Build.VERSION.SDK_INT >= 30) {
                runCatching { target.recycle() }
            }
            NbUi.postAlive(this@NbImageToolActivity) {
                if (path == null) {
                    info?.text = "保存失败：无法写入相册，请检查存储空间"
                    return@postAlive
                }
                preview?.setImageBitmap(target)
                info?.text = "已压缩：质量 " + quality + (if (edge != null) " · 最长边 " + edge else " · 未缩放") +
                    "\n输出尺寸 " + target.width + " × " + target.height + " 像素 · 文件 " + NbToolNet.formatBytes(bytes.size.toLong()) +
                    "\n保存位置：" + path
            }
        }
    }

    private fun watermark(textValue: String, positionText: String, alphaText: String, sizeText: String) {
        val bitmap = loaded
        if (bitmap == null) {
            NbUi.toast(this, "请先选择图片")
            return
        }
        val content = textValue.trim()
        if (content.isEmpty()) {
            NbUi.toast(this, "请填写水印文字")
            return
        }
        val alpha = (alphaText.trim().toIntOrNull() ?: 60).coerceIn(20, 100)
        val percent = (sizeText.trim().toDoubleOrNull() ?: 5.0).coerceIn(1.0, 20.0)
        NbTask.io {
            val mutable = bitmap.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(mutable)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = Color.WHITE
            paint.alpha = alpha * 255 / 100
            paint.textSize = (maxOf(mutable.width, mutable.height) * percent / 100.0).toFloat()
            paint.setShadowLayer(paint.textSize * 0.06f, 0f, paint.textSize * 0.03f, Color.BLACK)
            val bounds = Rect()
            paint.getTextBounds(content, 0, content.length, bounds)
            val margin = mutable.width * 0.03f
            val x = when (positionText.trim()) {
                "左下" -> margin
                "居中" -> (mutable.width - bounds.width()) / 2f
                "右上" -> mutable.width - bounds.width() - margin
                else -> mutable.width - bounds.width() - margin
            }
            val y = when (positionText.trim()) {
                "左下" -> mutable.height - margin
                "居中" -> (mutable.height + bounds.height()) / 2f
                "右上" -> margin + bounds.height()
                else -> mutable.height - margin
            }
            canvas.drawText(content, x, y, paint)
            val output = java.io.ByteArrayOutputStream()
            mutable.compress(Bitmap.CompressFormat.JPEG, 92, output)
            val bytes = output.toByteArray()
            val path = saveBytes(bytes, "jpg")
            NbUi.postAlive(this@NbImageToolActivity) {
                if (path == null) {
                    info?.text = "保存失败：无法写入相册"
                    return@postAlive
                }
                preview?.setImageBitmap(mutable)
                info?.text = "水印已生成：位置 " + positionText + " · 不透明度 " + alpha + "%" +
                    "\n文件 " + NbToolNet.formatBytes(bytes.size.toLong()) + "\n保存位置：" + path
            }
        }
    }

    private fun saveBytes(bytes: ByteArray, extension: String): String? {
        val name = "lizard-" + System.currentTimeMillis() + "." + extension
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues()
                values.put(MediaStore.Images.Media.DISPLAY_NAME, name)
                values.put(MediaStore.Images.Media.MIME_TYPE, if (extension == "jpg") "image/jpeg" else "image/webp")
                values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/蜥蜴工具箱")
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                "相册/蜥蜴工具箱/" + name
            } else {
                val dir = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "toolbox")
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, name)
                FileOutputStream(file).use { it.write(bytes) }
                file.absolutePath
            }
        } catch (e: Throwable) {
            null
        }
    }

    private fun rotate() {
        val bitmap = loaded ?: return
        val matrix = Matrix()
        matrix.postRotate(90f)
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        loaded = rotated
        preview?.setImageBitmap(rotated)
    }

    private fun describeScale(): String {
        val bitmap = loaded ?: return "未选择图片"
        val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
        return String.format(Locale.US, "宽高比 %.2f", ratio)
    }
}
