package io.nekohasekai.sagernet.nobody.browser

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import java.io.File
import java.io.FileOutputStream

object BrowserQr {

    private const val SIZE = 720

    fun make(text: String, size: Int = SIZE): Bitmap? {
        val content = text.trim()
        if (content.isEmpty()) return null
        return runCatching {
            val hints = HashMap<EncodeHintType, Any>()
            hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
            hints[EncodeHintType.ERROR_CORRECTION] = ErrorCorrectionLevel.M
            hints[EncodeHintType.MARGIN] = 1
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
            val pixels = IntArray(size * size)
            for (y in 0 until size) {
                for (x in 0 until size) {
                    pixels[y * size + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, size, 0, 0, size, size)
            }
        }.getOrNull()
    }

    fun save(context: Context, bitmap: Bitmap, title: String): String {
        val name = "qr-" + System.currentTimeMillis() + ".png"
        val display = title.ifBlank { "二维码" }.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(24)
        return runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues()
                values.put(MediaStore.Images.Media.DISPLAY_NAME, display + "-" + name)
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/NobodyVPN")
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return "保存失败"
                context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                "已保存到相册 Pictures/NobodyVPN"
            } else {
                val dir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir,
                    "NobodyVPN",
                )
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, display + "-" + name)
                FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                "已保存到 " + file.absolutePath
            }
        }.getOrElse { "保存失败" }
    }

    fun share(context: Context, bitmap: Bitmap, text: String) {
        runCatching {
            val dir = File(context.cacheDir, "qr")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, "qr-" + System.currentTimeMillis() + ".png")
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".cache", file)
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = "image/png"
            intent.putExtra(Intent.EXTRA_STREAM, uri)
            if (text.isNotBlank()) intent.putExtra(Intent.EXTRA_TEXT, text)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val chooser = Intent.createChooser(intent, "分享二维码")
            if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        }.onFailure { NbUi.toast(context, "分享失败") }
    }

    fun show(activity: android.app.Activity, title: String, text: String) {
        val content = text.trim()
        if (content.isEmpty()) {
            NbUi.toast(activity, "没有可生成的地址")
            return
        }
        val bitmap = make(content)
        if (bitmap == null) {
            NbUi.toast(activity, "地址过长或无法编码，换个短一些的链接试试")
            return
        }
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val wrap = LinearLayout(activity)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.gravity = Gravity.CENTER_HORIZONTAL
        wrap.setPadding(dp(18), dp(14), dp(18), dp(4))
        val frame = FrameLayout(activity)
        frame.setBackgroundColor(Color.WHITE)
        val image = ImageView(activity)
        image.setImageBitmap(bitmap)
        image.adjustViewBounds = true
        image.scaleType = ImageView.ScaleType.FIT_CENTER
        frame.addView(image, FrameLayout.LayoutParams(dp(220), dp(220)))
        wrap.addView(frame, LinearLayout.LayoutParams(dp(220), dp(220)))
        val url = TextView(activity)
        url.text = content
        url.setTextColor(NbPalette.textSecondary(activity))
        url.textSize = 11.5f
        url.maxLines = 3
        url.gravity = Gravity.CENTER
        url.setPadding(dp(2), dp(12), dp(2), 0)
        url.setOnClickListener {
            BrowserClip.copy(activity, content)
            NbUi.toast(activity, "已复制链接")
        }
        wrap.addView(url, LinearLayout.LayoutParams(dp(250), LinearLayout.LayoutParams.WRAP_CONTENT))
        var dialog: AlertDialog? = null
        dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(title.ifBlank { "二维码" })
            .setView(wrap)
            .setNegativeButton("关闭", null)
            .setNeutralButton("分享") { _, _ -> share(activity, bitmap, content) }
            .setPositiveButton("保存") { _, _ -> NbUi.toast(activity, save(activity, bitmap, title)) }
            .show()
        listOf("保存", "分享").forEach { label ->
            dialog?.getButton(if (label == "保存") AlertDialog.BUTTON_POSITIVE else AlertDialog.BUTTON_NEUTRAL)
                ?.setText(label)
        }
    }
}