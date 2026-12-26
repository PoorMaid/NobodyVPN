package io.nekohasekai.sagernet.nobody.browser

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer

object QrDecoder {

    private const val MAX_EDGE = 1600
    private const val MIN_EDGE = 520

    private val formats = listOf(
        BarcodeFormat.QR_CODE,
        BarcodeFormat.DATA_MATRIX,
        BarcodeFormat.AZTEC,
        BarcodeFormat.PDF_417,
        BarcodeFormat.CODE_128,
        BarcodeFormat.CODE_39,
        BarcodeFormat.EAN_13,
        BarcodeFormat.EAN_8,
        BarcodeFormat.UPC_A,
        BarcodeFormat.ITF,
        BarcodeFormat.CODABAR,
    )

    fun decode(source: Bitmap): String? {
        val base = scale(source)
        if (base == null) return null
        val variants = ArrayList<Bitmap>()
        variants.add(base)
        runCatching { variants.add(contrast(base, 1.6f)) }
        runCatching { variants.add(rotate(base, 90f)) }
        runCatching { variants.add(rotate(base, 270f)) }
        runCatching { variants.add(rotate(base, 180f)) }
        runCatching { variants.add(crop(base, 0.72f)) }
        if (base.width < MIN_EDGE || base.height < MIN_EDGE) {
            runCatching { variants.add(enlarge(base)) }
        }
        runCatching { variants.add(invert(base)) }
        for (candidate in variants) {
            val hit = runCatching { tryDecode(candidate) }.getOrNull()
            if (candidate !== base) candidate.recycle()
            if (!hit.isNullOrBlank()) return hit
        }
        return null
    }

    private fun tryDecode(bitmap: Bitmap): String? {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 8 || height < 8) return null
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        val hints = HashMap<DecodeHintType, Any>()
        hints[DecodeHintType.POSSIBLE_FORMATS] = formats
        hints[DecodeHintType.TRY_HARDER] = true
        hints[DecodeHintType.CHARACTER_SET] = "UTF-8"
        val hybrid = runCatching {
            MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)), hints)
        }.getOrNull()
        if (hybrid != null) return hybrid.text
        return runCatching {
            MultiFormatReader().decode(BinaryBitmap(GlobalHistogramBinarizer(source)), hints)
        }.getOrNull()?.text
    }

    private fun scale(bitmap: Bitmap): Bitmap? {
        val edge = maxOf(bitmap.width, bitmap.height)
        if (edge <= MAX_EDGE) return bitmap
        val ratio = MAX_EDGE.toFloat() / edge
        return runCatching {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        }.getOrNull()
    }

    private fun enlarge(bitmap: Bitmap): Bitmap {
        val edge = maxOf(bitmap.width, bitmap.height)
        val ratio = if (edge <= 0) 1f else (MIN_EDGE.toFloat() / edge).coerceIn(1f, 2.4f)
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true,
        )
    }

    private fun rotate(bitmap: Bitmap, degrees: Float): Bitmap {
        val matrix = Matrix()
        matrix.postRotate(degrees)
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun crop(bitmap: Bitmap, ratio: Float): Bitmap {
        val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        val x = (bitmap.width - width) / 2
        val y = (bitmap.height - height) / 2
        return Bitmap.createBitmap(bitmap, x, y, width, height)
    }

    private fun contrast(bitmap: Bitmap, gain: Float): Bitmap {
        val matrix = ColorMatrix()
        val translate = (-0.5f * gain + 0.5f) * 255f
        matrix.set(
            floatArrayOf(
                gain, 0f, 0f, 0f, translate,
                0f, gain, 0f, 0f, translate,
                0f, 0f, gain, 0f, translate,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        return render(bitmap, matrix)
    }

    private fun invert(bitmap: Bitmap): Bitmap {
        val matrix = ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        return render(bitmap, matrix)
    }

    private fun render(bitmap: Bitmap, matrix: ColorMatrix): Bitmap {
        val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        return output
    }
}