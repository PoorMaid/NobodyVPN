package io.nekohasekai.sagernet.nobody.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.nobody.core.NbHttp
import io.nekohasekai.sagernet.nobody.core.NbMain
import io.nekohasekai.sagernet.nobody.core.NbPools
import okhttp3.Request
import java.io.File

object BrowserStoreIcon {

    private val memory = LruCache<String, Bitmap>(72)
    private val loading = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val pool = NbPools.fixed("nb-store-icon", 3)

    fun apply(image: ImageView, letter: TextView, url: String) {
        letter.visibility = View.VISIBLE
        image.visibility = View.GONE
        image.tag = url
        if (url.isBlank()) return
        val hit = memory.get(url)
        if (hit != null) {
            show(image, letter, url, hit)
            return
        }
        val disk = diskFile(url)
        if (disk.isFile && disk.length() > 0) {
            val bitmap = runCatching { BitmapFactory.decodeFile(disk.absolutePath) }.getOrNull()
            if (bitmap != null) {
                memory.put(url, bitmap)
                show(image, letter, url, bitmap)
                return
            }
        }
        if (loading.putIfAbsent(url, true) != null) return
        pool.execute {
            val bitmap = runCatching { fetch(disk, url) }.getOrNull()
            loading.remove(url)
            if (bitmap == null) return@execute
            memory.put(url, bitmap)
            NbMain.post { show(image, letter, url, bitmap) }
        }
    }

    private fun show(image: ImageView, letter: TextView, url: String, bitmap: Bitmap) {
        if (image.tag != url) return
        image.setImageBitmap(bitmap)
        image.visibility = View.VISIBLE
        letter.visibility = View.GONE
    }

    @SuppressLint("SetTextI18n")
    private fun fetch(target: File, url: String): Bitmap? {
        for (candidate in candidates(url)) {
            val body = runCatching { download(candidate) }.getOrNull() ?: continue
            val bitmap = BitmapFactory.decodeByteArray(body, 0, body.size) ?: continue
            runCatching {
                target.parentFile?.mkdirs()
                target.writeBytes(body)
            }
            return bitmap
        }
        return null
    }

    private fun download(url: String): ByteArray? {
        val request = Request.Builder().url(url).header("User-Agent", "NobodyVPN-Store").build()
        return NbHttp.api.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.bytes()
        }
    }

    private fun candidates(url: String): List<String> {
        val list = ArrayList<String>()
        if (url.contains("github.com") && !url.contains("ghproxy") && !url.contains("gh-proxy")) {
            list.add("https://ghproxy.net/" + url)
            list.add("https://gh-proxy.com/" + url)
        }
        list.add(url)
        return list
    }

    private fun diskFile(url: String): File {
        val root = File(SagerNet.application.cacheDir, "store-icon")
        if (!root.isDirectory) root.mkdirs()
        val name = Integer.toHexString(url.hashCode()) + "-" + url.length + ".png"
        return File(root, name)
    }

    fun clear() {
        memory.evictAll()
        runCatching { File(SagerNet.application.cacheDir, "store-icon").deleteRecursively() }
    }
}
