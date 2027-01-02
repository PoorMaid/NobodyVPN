package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.LruCache
import android.widget.ImageView
import androidx.core.graphics.drawable.RoundedBitmapDrawable
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import io.nekohasekai.sagernet.nobody.NbUi
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

object NbImg {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    private const val DISK_LIMIT = 48L * 1024 * 1024

    private val memory: LruCache<String, Bitmap> by lazy {
        val max = (Runtime.getRuntime().maxMemory() / 1024 / 6).toInt().coerceIn(2048, 65536)
        object : LruCache<String, Bitmap>(max) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
        }
    }

    private val pending = java.util.concurrent.ConcurrentHashMap<String, MutableList<(Bitmap?) -> Unit>>()

    private fun cacheDir(context: Context): File {
        val dir = File(context.cacheDir, "nbimg")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun keyOf(url: String): String = try {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        digest.joinToString("") { String.format("%02x", it) }.take(40)
    } catch (e: Throwable) {
        Integer.toHexString(url.hashCode())
    }

    private fun disk(context: Context, url: String): File = File(cacheDir(context), keyOf(url) + ".img")

    fun cached(url: String): Bitmap? = memory.get(url)

    fun fromDisk(context: Context, url: String): Bitmap? {
        val file = disk(context, url)
        if (!file.isFile || file.length() <= 0L) return null
        val bitmap = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        if (bitmap == null) {
            runCatching { file.delete() }
            return null
        }
        memory.put(url, bitmap)
        return bitmap
    }

    fun store(context: Context, url: String, bitmap: Bitmap) {
        memory.put(url, bitmap)
        NbTask.io {
            runCatching {
                val file = disk(context, url)
                file.outputStream().use { stream -> bitmap.compress(Bitmap.CompressFormat.JPEG, 88, stream) }
                trim(context)
            }
        }
    }

    private fun trim(context: Context) {
        val dir = cacheDir(context)
        val files = dir.listFiles() ?: return
        var total = 0L
        for (file in files) total += file.length()
        if (total <= DISK_LIMIT) return
        files.sortBy { it.lastModified() }
        for (file in files) {
            if (total <= DISK_LIMIT / 2) break
            total -= file.length()
            runCatching { file.delete() }
        }
    }

    private fun localBitmap(context: Context, address: String, limit: Int = 1400): Bitmap? {
        val path = when {
            address.startsWith("file://") -> address.removePrefix("file://")
            address.startsWith("file:") -> address.removePrefix("file:")
            else -> address
        }
        val bytes = if (address.startsWith("content://")) {
            runCatching {
                context.contentResolver.openInputStream(android.net.Uri.parse(address))?.use { it.readBytes() }
            }.getOrNull()
        } else {
            runCatching { File(path).readBytes() }.getOrNull()
        } ?: return null
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sample > limit) sample *= 2
        val decode = BitmapFactory.Options()
        decode.inSampleSize = sample
        decode.inPreferredConfig = Bitmap.Config.RGB_565
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decode) }.getOrNull()
    }

    private fun isLocalAddress(url: String): Boolean =
        url.startsWith("file:") || url.startsWith("content://") || url.startsWith("/")

    fun download(context: Context, url: String, timeout: Long = 12L): Bitmap? {
        if (url.isBlank()) return null
        if (isLocalAddress(url)) return localBitmap(context, url)
        val request = Request.Builder().url(url)
            .header("User-Agent", UA)
            .header("Accept", "image/avif,image/webp,image/*,*/*;q=0.8")
            .build()
        NbHttp.of(8, timeout, 10).newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP " + response.code)
            val bytes = response.body?.bytes() ?: throw IllegalStateException("图片响应为空")
            if (bytes.isEmpty()) throw IllegalStateException("图片内容为空")
            val options = BitmapFactory.Options()
            options.inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            var sample = 1
            val longest = maxOf(options.outWidth, options.outHeight)
            while (longest / sample > 1400) sample *= 2
            val decode = BitmapFactory.Options()
            decode.inSampleSize = sample
            decode.inPreferredConfig = Bitmap.Config.RGB_565
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decode)
        }
    }

    fun load(
        context: Context,
        url: String?,
        placeholder: Drawable? = null,
        radiusDp: Int = 0,
        circle: Boolean = false,
        onDone: ((Bitmap?) -> Unit)? = null,
    ): Bitmap? {
        val target = url?.trim().orEmpty()
        if (target.isEmpty()) {
            onDone?.invoke(null)
            return null
        }
        cached(target)?.let {
            onDone?.invoke(it)
            return it
        }
        fromDisk(context, target)?.let {
            onDone?.invoke(it)
            return it
        }
        if (isLocalAddress(target)) {
            val bitmap = localBitmap(context, target)
            if (bitmap != null) store(context, target, bitmap)
            onDone?.invoke(bitmap)
            return bitmap
        }
        val app = context.applicationContext
        NbTask.io {
            val bitmap = runCatching { download(app, target) }.getOrNull()
            if (bitmap != null) store(app, target, bitmap)
            NbUi.post { onDone?.invoke(bitmap) }
        }
        return null
    }

    fun into(
        context: Context,
        view: ImageView,
        url: String?,
        radiusDp: Int = 12,
        circle: Boolean = false,
        placeholderColor: Int = 0,
    ) {
        if (placeholderColor != 0) {
            val background = GradientDrawable()
            background.cornerRadius = dip(context, if (circle) 999 else radiusDp).toFloat()
            background.setColor(placeholderColor)
            if (circle) background.shape = GradientDrawable.OVAL
            view.background = background
        }
        val apply: (Bitmap?) -> Unit = { bitmap ->
            if (bitmap == null) {
                if (placeholderColor == 0) view.setImageDrawable(null)
            } else {
                view.setImageDrawable(rounded(context, bitmap, radiusDp, circle))
            }
        }
        val key = url?.trim().orEmpty()
        val ready = cached(key) ?: fromDisk(context, key)
        if (ready != null) {
            apply(ready)
            return
        }
        if (key.isEmpty()) {
            apply(null)
            return
        }
        synchronized(pending) {
            pending.getOrPut(key) { ArrayList() }.add(apply)
        }
        val app = context.applicationContext
        NbTask.io {
            val bitmap = runCatching { download(app, key) }.getOrNull()
            if (bitmap != null) store(app, key, bitmap)
            NbUi.post {
                val queue = pending.remove(key) ?: return@post
                for (item in queue) runCatching { item(bitmap) }
            }
        }
    }

    fun rounded(context: Context, bitmap: Bitmap, radiusDp: Int, circle: Boolean): RoundedBitmapDrawable {
        val drawable = RoundedBitmapDrawableFactory.create(context.resources, bitmap)
        drawable.setAntiAlias(true)
        if (circle) {
            drawable.isCircular = true
        } else if (radiusDp > 0) {
            drawable.cornerRadius = dip(context, radiusDp).toFloat()
        }
        return drawable
    }

    fun blurred(bitmap: Bitmap, scale: Int = 10): Bitmap {
        val smallWidth = (bitmap.width / scale).coerceAtLeast(1)
        val smallHeight = (bitmap.height / scale).coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(bitmap, smallWidth, smallHeight, true)
        val blurred = Bitmap.createScaledBitmap(small, bitmap.width.coerceAtLeast(1), bitmap.height.coerceAtLeast(1), true)
        if (blurred != small && !small.isRecycled) small.recycle()
        return blurred
    }

    fun gradient(context: Context, from: Int, to: Int, height: Int): Drawable {
        val paint = Paint()
        paint.shader = LinearGradient(0f, 0f, 0f, height.coerceAtLeast(1).toFloat(), from, to, Shader.TileMode.CLAMP)
        val drawable = object : Drawable() {
            override fun draw(canvas: Canvas) {
                canvas.drawRect(bounds, paint)
            }

            override fun setAlpha(alpha: Int) {
                paint.alpha = alpha
            }

            override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
                paint.colorFilter = colorFilter
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
        }
        return drawable
    }

    fun clear(context: Context) {
        memory.evictAll()
        val dir = cacheDir(context)
        dir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    fun sizeOf(context: Context): Long {
        var total = 0L
        cacheDir(context).listFiles()?.forEach { total += it.length() }
        return total
    }

    fun dip(context: Context, value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    fun describe(context: Context): String {
        val size = sizeOf(context)
        val human = when {
            size >= 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f MB", size / 1048576.0)
            size >= 1024 -> (size / 1024).toString() + " KB"
            else -> size.toString() + " B"
        }
        return "图片缓存 " + human + " · 内存 " + (memory.size() / 1024) + " MB"
    }
}
