package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import io.nekohasekai.sagernet.nobody.NbUi
import java.io.File

object NbFiles {

    private val cache = object : LruCache<String, Bitmap>(48) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    init {
        io.nekohasekai.sagernet.nobody.core.NbMem.registerCache("文件预览图", io.nekohasekai.sagernet.nobody.core.NbMem.KIND_IMAGE, cache)
    }

    private val imageExt = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif")
    private val videoExt = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "ts", "flv", "3gp", "wmv")
    private val audioExt = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma", "amr")
    private val textExt = setOf("txt", "log", "json", "xml", "html", "htm", "css", "js", "md", "csv", "ini", "yaml", "yml")

    fun ext(name: String): String = name.substringAfterLast('.', "").lowercase()

    fun isImage(name: String): Boolean = ext(name) in imageExt

    fun isVideo(name: String): Boolean = ext(name) in videoExt

    fun isAudio(name: String): Boolean = ext(name) in audioExt

    fun isApk(name: String): Boolean = ext(name) == "apk"

    fun isText(name: String): Boolean = ext(name) in textExt

    fun isMedia(name: String): Boolean = isImage(name) || isVideo(name)

    fun typeIcon(name: String): Int = when {
        isImage(name) -> io.nekohasekai.sagernet.R.drawable.ic_nobody_file_image
        isVideo(name) -> io.nekohasekai.sagernet.R.drawable.ic_nobody_file_video
        isAudio(name) -> io.nekohasekai.sagernet.R.drawable.ic_nobody_file_audio
        isApk(name) -> io.nekohasekai.sagernet.R.drawable.ic_nobody_file_apk
        else -> io.nekohasekai.sagernet.R.drawable.ic_nobody_file_generic
    }

    fun typeLabel(name: String): String = when {
        isImage(name) -> "图片"
        isVideo(name) -> "视频"
        isAudio(name) -> "音频"
        isApk(name) -> "安装包"
        ext(name) == "zip" || ext(name) == "rar" || ext(name) == "7z" || ext(name) == "tar" || ext(name) == "gz" -> "压缩包"
        isText(name) -> "文本"
        else -> "文件"
    }

    fun mimeOf(name: String): String = when {
        isImage(name) -> "image/*"
        isVideo(name) -> "video/*"
        isAudio(name) -> "audio/*"
        isApk(name) -> "application/vnd.android.package-archive"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext(name)) ?: "*/*"
    }

    fun uriOf(context: Context, file: File): Uri? = try {
        FileProvider.getUriForFile(context, context.packageName + ".cache", file)
    } catch (e: Throwable) {
        null
    }

    fun open(context: Context, file: File) {
        if (!file.exists()) {
            NbUi.toast(context, "文件不存在或已被移动")
            return
        }
        when {
            isImage(file.name) -> BrowserMediaViewActivity.openImage(context, file)
            isVideo(file.name) || isAudio(file.name) -> BrowserMediaViewActivity.openMedia(context, file)
            isApk(file.name) -> install(context, file)
            else -> openExternal(context, file)
        }
    }

    fun openExternal(context: Context, file: File) {
        val uri = uriOf(context, file)
        if (uri == null) {
            NbUi.toast(context, "无法生成文件访问地址")
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeOf(file.name))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: Throwable) {
            NbUi.toast(context, "没有可打开该文件的应用")
        }
    }

    fun install(context: Context, file: File) {
        val uri = uriOf(context, file)
        if (uri == null) {
            NbUi.toast(context, "无法生成安装包访问地址")
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: Throwable) {
            NbUi.toast(context, "无法启动安装程序，请检查是否允许安装未知来源应用")
        }
    }

    fun share(context: Context, file: File) {
        val uri = uriOf(context, file)
        if (uri == null) {
            NbUi.toast(context, "无法生成分享地址")
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeOf(file.name)
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "分享文件"))
        } catch (e: Throwable) {
            NbUi.toast(context, "没有可用的分享目标")
        }
    }

    fun delete(file: File): Boolean = try {
        if (file.exists()) file.delete() else false
    } catch (e: Throwable) {
        false
    }

    fun rename(file: File, target: String): File? {
        val name = clean(target)
        if (name.isEmpty()) return null
        val dest = File(file.parentFile, name)
        if (dest.absolutePath == file.absolutePath) return file
        if (dest.exists()) return null
        return try {
            if (file.renameTo(dest)) dest else null
        } catch (e: Throwable) {
            null
        }
    }

    fun clean(name: String): String =
        name.trim().replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").take(120).trim()

    fun sibling(file: File, suffix: String): File {
        val dot = file.name.lastIndexOf('.')
        val stem = if (dot > 0) file.name.substring(0, dot) else file.name
        val tail = if (dot > 0) file.name.substring(dot) else ""
        return File(file.parentFile, stem + suffix + tail)
    }

    fun sizeText(bytes: Long): String = io.nekohasekai.sagernet.nobody.core.NbFmt.compactSize(bytes)

    fun thumbnail(file: File, sizePx: Int): Bitmap? {
        val key = file.absolutePath + ":" + file.lastModified() + ":" + sizePx
        cache.get(key)?.let { return it }
        val bitmap = when {
            isImage(file.name) -> imageThumb(file, sizePx)
            isVideo(file.name) -> videoThumb(file, sizePx)
            else -> null
        } ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    private fun imageThumb(file: File, sizePx: Int): Bitmap? = try {
        val probe = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, probe)
        val shortest = minOf(probe.outWidth, probe.outHeight)
        var sample = 1
        while (shortest / sample > sizePx * 2) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts)
        if (raw == null) null else scale(raw, sizePx)
    } catch (e: Throwable) {
        null
    }

    private fun videoThumb(file: File, sizePx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            if (frame == null) null else scale(frame, sizePx)
        } catch (e: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scale(source: Bitmap, sizePx: Int): Bitmap {
        val shortest = minOf(source.width, source.height)
        if (shortest <= sizePx) return source
        val ratio = sizePx.toFloat() / shortest
        val target = Bitmap.createScaledBitmap(
            source,
            (source.width * ratio).toInt().coerceAtLeast(1),
            (source.height * ratio).toInt().coerceAtLeast(1),
            true,
        )
        if (target != source) source.recycle()
        return target
    }

    fun openFolder(context: Context, dir: File) {
        if (!dir.exists()) dir.mkdirs()
        val uri = try {
            FileProvider.getUriForFile(context, context.packageName + ".cache", dir)
        } catch (e: Throwable) {
            null
        }
        if (uri == null) {
            NbUi.toast(context, "无法打开该目录")
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "resource/folder")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: Throwable) {
            NbUi.toast(context, "设备中没有可浏览文件夹的应用")
        }
    }
}