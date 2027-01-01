package io.nekohasekai.sagernet.nobody.browser

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbToolNet
import io.nekohasekai.sagernet.nobody.ui.NbKit
import java.io.File
import java.io.FileOutputStream

class NbPhotoLabActivity : BrowserPageActivity() {

    override val pageTitle: String = "暗房"

    private data class Preset(
        val name: String,
        val saturation: Float,
        val contrast: Float,
        val brightness: Float,
        val hue: Float,
        val sepia: Boolean = false,
    )

    private val presets = listOf(
        Preset("原图", 1f, 1f, 0f, 0f),
        Preset("黑白", 0f, 1.08f, 0f, 0f),
        Preset("胶片", 0.9f, 1.12f, 6f, 0f, sepia = true),
        Preset("冷调", 1.1f, 1.05f, -4f, 18f),
        Preset("暖调", 1.15f, 1.04f, 4f, -16f),
        Preset("高对比", 1.2f, 1.28f, -6f, 0f),
        Preset("柔光", 1.05f, 0.9f, 14f, 0f),
        Preset("夜色", 0.75f, 1.18f, -18f, 24f),
    )

    private var source: Bitmap? = null
    private var preview: ImageView? = null
    private var infoView: TextView? = null
    private var presetIndex = 0
    private var brightness = 0
    private var contrast = 0
    private var saturation = 0
    private var rotation = 0
    private var mirrored = false
    private var saving = false
    private var previewBitmap: Bitmap? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val previewTask = Runnable { buildPreview() }

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) load(uri)
    }

    override fun onBarExtra(bar: LinearLayout) {
        val help = TextView(this)
        help.text = "说明"
        help.textSize = 13f
        help.setTextColor(NbPalette.textSecondary(this))
        help.setPadding(dp(8), dp(2), dp(4), dp(2))
        help.setOnClickListener {
            NbSheet.showDetail(
                this,
                "暗房",
                "本机处理 · 不上传",
                listOf(
                    "选一张图，套滤镜、调亮度对比饱和度，再旋转镜像，最后导出到相册。",
                    "所有运算都在本机完成，图片不会上传到任何服务器。",
                    "导出为 JPEG，质量 92，保存在相册的「蜥蜴工具箱」目录。",
                    "原图不会被修改，导出是新文件。",
                ),
            )
        }
        bar.addView(help)
    }

    override fun onPageCreate() {
        section("暗房", "本机完成调色与导出，图片不上传")
        val card = NbKit.card(pageBody)
        val previewView = ImageView(this)
        previewView.adjustViewBounds = true
        previewView.setBackgroundColor(if (NbPalette.isNight(this)) 0xFF161A20.toInt() else 0xFFEDEFF3.toInt())
        previewView.minimumHeight = dp(180)
        preview = previewView
        card.addView(
            previewView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220)),
        )
        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        val pick = NbKit.solidButton(buttons, "选择图片") { picker.launch(arrayOf("image/*")) }
        val save = NbKit.solidButton(buttons, "导出到相册") { export() }
        NbKit.attachAt(buttons, pick, 1f, 8)
        NbKit.attachAt(buttons, save, 1f, 0)
        card.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val info = TextView(this)
        info.text = "还没有选择图片"
        info.textSize = 11.5f
        info.setTextColor(NbPalette.textSecondary(this))
        info.setPadding(0, dp(8), 0, 0)
        infoView = info
        card.addView(info)

        val presetCard = NbKit.card(pageBody)
        val presetTitle = TextView(this)
        presetTitle.text = "滤镜"
        presetTitle.textSize = 13.5f
        presetTitle.setTextColor(NbPalette.textPrimary(this))
        presetCard.addView(presetTitle)
        val presetRow = LinearLayout(this)
        presetRow.orientation = LinearLayout.HORIZONTAL
        presetRow.setPadding(0, dp(8), 0, 0)
        val presetChips = ArrayList<TextView>()
        for ((index, preset) in presets.withIndex()) {
            val chip = TextView(this)
            chip.text = preset.name
            chip.textSize = 12.5f
            chip.setPadding(dp(11), dp(6), dp(11), dp(6))
            chip.gravity = Gravity.CENTER
            chip.setOnClickListener {
                presetIndex = index
                paintChips(presetChips)
                schedulePreview()
            }
            presetChips.add(chip)
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.rightMargin = dp(6)
            presetRow.addView(chip, params)
        }
        presetCard.addView(presetRow)
        paintChips(presetChips)

        val adjustCard = NbKit.card(pageBody)
        addSlider(adjustCard, "亮度", -100, 100, brightness) { value ->
            brightness = value
            schedulePreview()
        }
        addSlider(adjustCard, "对比度", -100, 100, contrast) { value ->
            contrast = value
            schedulePreview()
        }
        addSlider(adjustCard, "饱和度", -100, 100, saturation) { value ->
            saturation = value
            schedulePreview()
        }
        addSlider(adjustCard, "色相偏移", -180, 180, 0) { value ->
            hueShift = value
            schedulePreview()
        }
        val tools = LinearLayout(this)
        tools.orientation = LinearLayout.HORIZONTAL
        val rotate = NbKit.solidButton(tools, "旋转 90°") {
            rotation = (rotation + 90) % 360
            schedulePreview()
        }
        val mirror = NbKit.solidButton(tools, "左右镜像") {
            mirrored = !mirrored
            schedulePreview()
        }
        val reset = NbKit.solidButton(tools, "复位") {
            presetIndex = 0
            brightness = 0
            contrast = 0
            saturation = 0
            hueShift = 0
            rotation = 0
            mirrored = false
            paintChips(presetChips)
            schedulePreview()
        }
        NbKit.attachAt(tools, rotate, 1f, 6)
        NbKit.attachAt(tools, mirror, 1f, 6)
        NbKit.attachAt(tools, reset, 1f, 0)
        adjustCard.addView(tools, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hint("调整会实时预览；导出时按最大 2400 像素长边重新计算，兼顾清晰度与体积")
    }

    private var hueShift = 0

    private fun addSlider(card: LinearLayout, label: String, min: Int, max: Int, start: Int, onChange: (Int) -> Unit) {
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.setPadding(0, dp(6), 0, 0)
        val name = TextView(this)
        name.text = label
        name.textSize = 12.5f
        name.setTextColor(NbPalette.textPrimary(this))
        head.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val value = TextView(this)
        value.text = start.toString()
        value.textSize = 12f
        value.setTextColor(NbPalette.textSecondary(this))
        head.addView(value)
        card.addView(head)
        val bar = SeekBar(this)
        bar.max = max - min
        bar.progress = start - min
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val current = min + progress
                value.text = current.toString()
                if (fromUser) onChange(current)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        card.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun paintChips(chips: List<TextView>) {
        chips.forEachIndexed { index, chip ->
            val active = index == presetIndex
            chip.setTextColor(if (active) NbPalette.onAccent(this) else NbPalette.textPrimary(this))
            chip.background = if (active) {
                NbKit.tintedBackground(this, NbPalette.accent(this), 12)
            } else {
                NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
            }
            chip.alpha = if (active) 1f else 0.72f
        }
    }

    private fun load(uri: Uri) {
        NbTask.io {
            val loaded = runCatching {
                contentResolver.openInputStream(uri)?.use { input -> BitmapFactory.decodeStream(input) }
            }.getOrNull()
            NbUi.postAlive(this) {
                if (loaded == null) {
                    NbUi.toast(this, "这张图读不出来，换一张试试")
                    infoView?.text = "读取失败：文件可能已损坏或不是图片"
                    return@postAlive
                }
                val scaled = shrink(loaded)
                val old = source
                source = scaled
                if (old != null && old !== scaled && !old.isRecycled) old.recycle()
                presetIndex = 0
                brightness = 0
                contrast = 0
                saturation = 0
                hueShift = 0
                rotation = 0
                mirrored = false
                infoView?.text = "已载入 " + scaled.width + " × " + scaled.height + " · " + NbToolNet.formatBytes((scaled.width * scaled.height * 4).toLong())
                applyPreview()
            }
        }
    }

    private fun shrink(bitmap: Bitmap): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= 2400) return bitmap
        val ratio = 2400f / longest
        val target = Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).toInt(), (bitmap.height * ratio).toInt(), true)
        if (target !== bitmap) bitmap.recycle()
        return target
    }

    private fun matrix(): ColorMatrix {
        val preset = presets[presetIndex]
        val saturationValue = (preset.saturation + saturation / 100f).coerceIn(0f, 3f)
        val contrastValue = (preset.contrast + contrast / 100f).coerceIn(0.1f, 3f)
        val brightnessValue = (preset.brightness + brightness * 2.4f).coerceIn(-255f, 255f)
        val sat = ColorMatrix()
        sat.setSaturation(saturationValue)
        val con = ColorMatrix()
        val translate = 128f * (1f - contrastValue)
        con.set(
            floatArrayOf(
                contrastValue, 0f, 0f, 0f, translate,
                0f, contrastValue, 0f, 0f, translate,
                0f, 0f, contrastValue, 0f, translate,
                0f, 0f, 0f, 1f, 0f,
            )
        )
        sat.postConcat(con)
        if (brightnessValue != 0f) {
            val bri = ColorMatrix()
            bri.set(
                floatArrayOf(
                    1f, 0f, 0f, 0f, brightnessValue,
                    0f, 1f, 0f, 0f, brightnessValue,
                    0f, 0f, 1f, 0f, brightnessValue,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
            sat.postConcat(bri)
        }
        val hue = preset.hue + hueShift
        if (hue != 0f) {
            val hueMatrix = ColorMatrix()
            hueMatrix.setRotate(0, hue)
            sat.postConcat(hueMatrix)
        }
        if (preset.sepia) {
            val sepia = ColorMatrix(
                floatArrayOf(
                    0.393f, 0.769f, 0.189f, 0f, 0f,
                    0.349f, 0.686f, 0.168f, 0f, 0f,
                    0.272f, 0.534f, 0.131f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
            sat.postConcat(sepia)
        }
        return sat
    }

    private fun render(): Bitmap? {
        val base = source ?: return null
        val filter = ColorMatrixColorFilter(matrix())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter = filter
        val transformed = transform(base) ?: return null
        val output = Bitmap.createBitmap(transformed.width, transformed.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawBitmap(transformed, 0f, 0f, paint)
        if (transformed !== base) transformed.recycle()
        return output
    }

    private fun transform(base: Bitmap): Bitmap? {
        if (rotation == 0 && !mirrored) return base
        val matrix = Matrix()
        if (mirrored) matrix.postScale(-1f, 1f)
        matrix.postRotate(rotation.toFloat())
        return runCatching {
            Bitmap.createBitmap(base, 0, 0, base.width, base.height, matrix, true)
        }.getOrNull()
    }

    private fun schedulePreview() {
        handler.removeCallbacks(previewTask)
        handler.postDelayed(previewTask, 120L)
    }

    private fun buildPreview() {
        val view = preview ?: return
        val base = source ?: return
        val filter = ColorMatrixColorFilter(matrix())
        val transformed = transform(base) ?: return
        val output = Bitmap.createBitmap(transformed.width, transformed.height, Bitmap.Config.ARGB_8888)
        Canvas(output).drawBitmap(transformed, 0f, 0f, Paint().apply { colorFilter = filter })
        if (transformed !== base) transformed.recycle()
        val previous = previewBitmap
        previewBitmap = output
        view.setImageBitmap(output)
        if (previous != null && previous !== output && !previous.isRecycled) previous.recycle()
    }

    private fun applyPreview() {
        handler.removeCallbacks(previewTask)
        buildPreview()
    }

    private fun export() {
        if (saving) return
        if (source == null) {
            NbUi.toast(this, "先选一张图片")
            return
        }
        saving = true
        NbTask.io {
            val output = render()
            val path = if (output == null) null else save(output)
            output?.recycle()
            NbUi.postAlive(this) {
                saving = false
                if (path == null) {
                    NbUi.toast(this, "导出失败：存储不可写")
                } else {
                    NbSheet.showDetail(this, "已导出", "图片保存在相册", listOf("位置：" + path, "格式：JPEG · 质量 92", "滤镜：" + presets[presetIndex].name))
                }
            }
        }
    }

    private fun save(bitmap: Bitmap): String? {
        val name = "lizard-darkroom-" + System.currentTimeMillis() + ".jpg"
        return runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues()
                values.put(MediaStore.Images.Media.DISPLAY_NAME, name)
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/蜥蜴工具箱")
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                "相册/蜥蜴工具箱/" + name
            } else {
                val dir = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "toolbox")
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, name)
                FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                file.absolutePath
            }
        }.getOrNull()
    }

    override fun onDestroy() {
        handler.removeCallbacks(previewTask)
        val kept = previewBitmap
        previewBitmap = null
        if (kept != null && !kept.isRecycled) kept.recycle()
        val base = source
        source = null
        if (base != null && !base.isRecycled) base.recycle()
        super.onDestroy()
    }

    companion object {
        fun open(context: Context) {
            runCatching { context.startActivity(Intent(context, NbPhotoLabActivity::class.java)) }
                .onFailure { NbUi.toast(context, "无法打开暗房") }
        }
    }
}
