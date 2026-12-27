package io.nekohasekai.sagernet.nobody.browser

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.webkit.WebView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BrowserCapture {

    private const val MAX_HEIGHT = 20000
    private const val MAX_WIDTH = 1440
    private const val MAX_PIXELS = 12_000_000L
    private const val SLICE_WAIT = 110L

    private val handler = Handler(Looper.getMainLooper())

    class Result(val file: File?, val reason: String, val scaled: Boolean)

    fun longShot(activity: Activity, web: WebView, onDone: (Result) -> Unit) {
        val width = web.width
        val viewport = web.height
        if (width <= 0 || viewport <= 0) {
            onDone(Result(null, "页面尚未渲染完成", false))
            return
        }
        val contentHeight = web.contentHeight
        if (contentHeight <= viewport) {
            onDone(Result(null, "当前页面不足一屏，无需长截图", false))
            return
        }
        val targetHeight = contentHeight.coerceAtMost(MAX_HEIGHT)
        val scale = computeScale(width, targetHeight)
        val outWidth = (width * scale).toInt().coerceAtLeast(1)
        val outHeight = (targetHeight * scale).toInt().coerceAtLeast(1)
        val bitmap = runCatching { Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888) }.getOrNull()
        if (bitmap == null) {
            onDone(Result(null, "内存不足，请关闭部分标签页后重试", false))
            return
        }
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFFFFFFFF.toInt())
        val original = web.scrollY
        val maxScroll = (contentHeight - viewport).coerceAtLeast(0)
        val state = State(web, bitmap, canvas, width, viewport, targetHeight, maxScroll, scale, original, onDone)
        drawSlice(activity, state, 0, true)
    }

    private class State(
        val web: WebView,
        val bitmap: Bitmap,
        val canvas: Canvas,
        val width: Int,
        val viewport: Int,
        val total: Int,
        val maxScroll: Int,
        val scale: Float,
        val original: Int,
        val onDone: (Result) -> Unit,
    ) {
        var offset = 0
        var blankSlices = 0
        var slices = 0
        var pixelMode = false
    }

    private fun drawSlice(activity: Activity, state: State, offset: Int, first: Boolean) {
        if (offset >= state.total) {
            finish(state)
            return
        }
        state.offset = offset
        val scroll = offset.coerceAtMost(state.maxScroll)
        state.web.scrollTo(0, scroll)
        handler.postDelayed({
            if (state.pixelMode) {
                grabScreen(activity, state, offset)
                return@postDelayed
            }
            val slice = runCatching {
                Bitmap.createBitmap(state.width, state.viewport, Bitmap.Config.ARGB_8888)
            }.getOrNull()
            if (slice == null) {
                finish(state)
                return@postDelayed
            }
            val ok = runCatching { state.web.draw(Canvas(slice)) }.isSuccess
            if (!ok || isBlank(slice)) {
                state.blankSlices++
                slice.recycle()
                if (state.blankSlices >= 2 && !state.pixelMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    state.pixelMode = true
                    state.blankSlices = 0
                    state.slices = 0
                    state.canvas.drawColor(0xFFFFFFFF.toInt())
                    drawSlice(activity, state, 0, false)
                    return@postDelayed
                }
                drawSlice(activity, state, offset + state.viewport, false)
                return@postDelayed
            }
            state.blankSlices = 0
            paintSlice(state, slice, offset)
            slice.recycle()
            state.slices++
            drawSlice(activity, state, offset + state.viewport, false)
        }, if (first) 220L else SLICE_WAIT)
    }

    private fun paintSlice(state: State, slice: Bitmap, offset: Int) {
        val top = (offset * state.scale).toInt()
        val height = (state.viewport * state.scale).toInt().coerceAtLeast(1)
        val rect = android.graphics.Rect(0, top, (state.width * state.scale).toInt().coerceAtLeast(1), top + height)
        runCatching { state.canvas.drawBitmap(slice, null, rect, null) }
    }

    private fun grabScreen(activity: Activity, state: State, offset: Int) {
        val location = IntArray(2)
        state.web.getLocationInWindow(location)
        val rect = android.graphics.Rect(
            location[0],
            location[1],
            location[0] + state.web.width,
            location[1] + state.web.height,
        )
        if (rect.width() <= 0 || rect.height() <= 0) {
            finish(state)
            return
        }
        val shot = runCatching {
            Bitmap.createBitmap(rect.width(), rect.height(), Bitmap.Config.ARGB_8888)
        }.getOrNull()
        if (shot == null) {
            finish(state)
            return
        }
        val window = activity.window ?: run {
            shot.recycle()
            finish(state)
            return
        }
        runCatching {
            PixelCopy.request(window, rect, shot, { copyResult ->
                if (copyResult == PixelCopy.SUCCESS && !isBlank(shot)) {
                    paintSlice(state, shot, offset)
                    state.slices++
                } else {
                    state.blankSlices++
                }
                shot.recycle()
                drawSlice(activity, state, offset + state.viewport, false)
            }, handler)
        }.onFailure {
            shot.recycle()
            finish(state)
        }
    }

    private fun finish(state: State) {
        runCatching { state.web.scrollTo(0, state.original) }
        if (state.slices <= 0) {
            state.bitmap.recycle()
            state.onDone(Result(null, "未能抓取页面内容，请稍后重试", false))
            return
        }
        val bitmap = state.bitmap
        val name = "nobody-longshot-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".png"
        val scaled = state.scale < 1f
        Thread {
            val file = save(bitmap, name)
            bitmap.recycle()
            handler.post { state.onDone(Result(file, if (file == null) "保存失败，请检查存储权限" else "", scaled)) }
        }.start()
    }

    private fun computeScale(width: Int, height: Int): Float {
        var scale = 1f
        if (width > MAX_WIDTH) scale = MAX_WIDTH.toFloat() / width
        val pixels = width.toLong() * height
        if (pixels * scale * scale > MAX_PIXELS) {
            val byPixels = kotlin.math.sqrt(MAX_PIXELS.toDouble() / pixels).toFloat()
            if (byPixels < scale) scale = byPixels
        }
        return scale.coerceIn(0.2f, 1f)
    }

    private fun isBlank(bitmap: Bitmap): Boolean {
        val stepX = (bitmap.width / 12).coerceAtLeast(1)
        val stepY = (bitmap.height / 12).coerceAtLeast(1)
        val first = runCatching { bitmap.getPixel(stepX / 2, stepY / 2) }.getOrDefault(0)
        var same = 0
        var total = 0
        var y = stepY / 2
        while (y < bitmap.height) {
            var x = stepX / 2
            while (x < bitmap.width) {
                total++
                if (runCatching { bitmap.getPixel(x, y) }.getOrDefault(0) == first) same++
                x += stepX
            }
            y += stepY
        }
        return total > 0 && same >= total - 1
    }

    private fun save(bitmap: Bitmap, name: String): File? {
        val gallery = runCatching { saveToGallery(bitmap, name) }.getOrDefault(false)
        if (gallery) return File(name)
        return runCatching {
            val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES)
            val target = File(File(dir, "NobodyVPN"), name)
            target.parentFile?.mkdirs()
            target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            target
        }.getOrElse {
            runCatching {
                val fallback = File(android.os.Environment.getExternalStorageDirectory(), "Download/NobodyVPN/" + name)
                fallback.parentFile?.mkdirs()
                fallback.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                fallback
            }.getOrNull()
        }
    }

    private fun saveToGallery(bitmap: Bitmap, name: String): Boolean {
        val context = io.nekohasekai.sagernet.SagerNet.application
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = android.content.ContentValues()
            values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
            values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/png")
            values.put(
                android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                android.os.Environment.DIRECTORY_PICTURES + "/NobodyVPN",
            )
            values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
            val uri = context.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return false
            context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                ?: return false
            values.clear()
            values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            return true
        }
        val dir = File(
            android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES),
            "NobodyVPN",
        )
        if (!dir.exists() && !dir.mkdirs()) return false
        val target = File(dir, name)
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        android.media.MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("image/png"), null)
        return true
    }
}