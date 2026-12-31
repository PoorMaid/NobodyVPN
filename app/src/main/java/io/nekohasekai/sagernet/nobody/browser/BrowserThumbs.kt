package io.nekohasekai.sagernet.nobody.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import java.io.File

object BrowserThumbs {

    private val cache = LruCache<String, Bitmap>(48)

    init {
        io.nekohasekai.sagernet.nobody.core.NbMem.registerCache("文件缩略图", io.nekohasekai.sagernet.nobody.core.NbMem.KIND_IMAGE, cache)
    }

    fun cached(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }

    fun load(view: ImageView, file: File, sizePx: Int, fallback: Int) {
        val key = file.absolutePath + "@" + file.length() + "@" + sizePx
        view.tag = key
        val hit = cache.get(key)
        if (hit != null) {
            view.setImageBitmap(hit)
            return
        }
        view.setImageResource(fallback)
        NbTask.io {
            val bitmap = decode(file, sizePx)
            if (bitmap == null) return@io
            cache.put(key, bitmap)
            NbUi.post {
                if (view.tag == key) view.setImageBitmap(bitmap)
            }
        }
    }

    fun loadUri(view: ImageView, key: String, sizePx: Int, fallback: Int, opener: () -> Bitmap?) {
        view.tag = key
        val hit = cache.get(key)
        if (hit != null) {
            view.setImageBitmap(hit)
            return
        }
        view.setImageResource(fallback)
        NbTask.io {
            val bitmap = runCatching { opener() }.getOrNull() ?: return@io
            cache.put(key, bitmap)
            NbUi.post {
                if (view.tag == key) view.setImageBitmap(bitmap)
            }
        }
    }

    fun decode(file: File, sizePx: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        var width = bounds.outWidth
        var height = bounds.outHeight
        while (width / sample > sizePx * 2 && height / sample > sizePx * 2) sample *= 2
        val options = BitmapFactory.Options()
        options.inSampleSize = sample
        options.inPreferredConfig = Bitmap.Config.RGB_565
        BitmapFactory.decodeFile(file.absolutePath, options)
    }.getOrNull()

    fun decodeStream(stream: java.io.InputStream, sizePx: Int): Bitmap? = runCatching {
        val options = BitmapFactory.Options()
        options.inSampleSize = 4
        options.inPreferredConfig = Bitmap.Config.RGB_565
        BitmapFactory.decodeStream(stream, null, options)
    }.getOrNull()

    fun clear() {
        cache.evictAll()
    }
}
