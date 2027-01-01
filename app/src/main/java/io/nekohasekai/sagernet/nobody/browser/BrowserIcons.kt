package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserDefaults

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbHttp
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object BrowserIcons {

    private val cache = LruCache<String, Bitmap>(64)

    init {
        io.nekohasekai.sagernet.nobody.core.NbMem.registerCache("站点图标", io.nekohasekai.sagernet.nobody.core.NbMem.KIND_IMAGE, cache)
    }

    private val client by lazy {
        NbHttp.icon
    }

    fun host(url: String): String = runCatching { Uri.parse(url).host ?: "" }.getOrElse { "" }

    fun letter(title: String, url: String): String {
        val name = title.trim().ifBlank { host(url) }
        return name.take(1).uppercase().ifBlank { "?" }
    }

    private fun candidates(url: String): List<String> {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return emptyList()
        val scheme = uri.scheme ?: "https"
        val authority = uri.authority ?: return emptyList()
        val host = uri.host ?: return emptyList()
        return listOf(
            "$scheme://$authority/favicon.ico",
            "https://$host/favicon.ico",
            "https://icons.duckduckgo.com/ip3/$host.ico",
        )
    }

    fun load(url: String, icon: ImageView, letter: TextView, verify: (() -> Boolean)? = null) {
        val key = host(url)
        val cached = if (key.isBlank()) null else cache.get(key)
        if (cached != null) {
            bind(icon, letter, cached)
            return
        }
        letter.visibility = TextView.VISIBLE
        icon.visibility = ImageView.GONE
        if (key.isBlank()) return
        NbTask.io {
            var bitmap: Bitmap? = null
            for (candidate in candidates(url)) {
                bitmap = fetch(candidate)
                if (bitmap != null) break
            }
            val result = bitmap
            if (result != null) {
                cache.put(key, result)
                NbUi.post {
                    if (verify != null && !verify()) return@post
                    if (host(url) == key) bind(icon, letter, result)
                }
            }
        }
    }

    private fun bind(icon: ImageView, letter: TextView, bitmap: Bitmap) {
        runCatching {
            val drawable = RoundedBitmapDrawableFactory.create(icon.resources, bitmap)
            drawable.isCircular = true
            icon.setImageDrawable(drawable)
            icon.visibility = ImageView.VISIBLE
            letter.visibility = TextView.GONE
        }
    }

    private fun fetch(url: String): Bitmap? {
        return runCatching {
            val request = Request.Builder().url(url).header("User-Agent", BrowserDefaults.FALLBACK_UA).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body ?: return null
                if (body.contentLength() > 512 * 1024) return null
                val bytes = body.bytes()
                if (bytes.isEmpty()) return null
                val options = BitmapFactory.Options()
                options.inJustDecodeBounds = true
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                val width = options.outWidth
                if (width <= 0) return null
                var sample = 1
                while (width / sample > 128) sample *= 2
                val real = BitmapFactory.Options()
                real.inSampleSize = sample
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, real)
            }
        }.getOrNull()
    }
}