package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.os.Environment
import io.nekohasekai.sagernet.nobody.core.NbPerm
import java.io.File

object BrowserPaths {

    fun publicDir(context: Context): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "NobodyBrowser")

    fun privateDir(context: Context): File =
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "NobodyBrowser")

    fun usePublic(context: Context): Boolean = NbPerm.storageGranted(context) && !BrowserStore.downloadPrivate

    fun downloadRoot(context: Context): File {
        val target = if (usePublic(context)) publicDir(context) else privateDir(context)
        if (!target.exists()) runCatching { target.mkdirs() }
        return target
    }

    fun downloadRootFor(context: Context, name: String): File {
        val root = downloadRoot(context)
        if (!BrowserStore.downloadClassify) return root
        val ext = name.substringAfterLast('.', "").lowercase()
        val folder = when (ext) {
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "svg" -> "图片"
            "mp4", "mkv", "avi", "mov", "webm", "flv", "ts", "m3u8" -> "视频"
            "mp3", "m4a", "flac", "wav", "ogg", "aac", "opus" -> "音频"
            "apk", "apks", "xapk", "apkm", "aab" -> "安装包"
            "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso" -> "压缩包"
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "epub", "csv" -> "文档"
            else -> "其它"
        }
        val target = File(root, folder)
        if (!target.exists()) runCatching { target.mkdirs() }
        return target
    }

    fun label(context: Context): String {
        val root = downloadRoot(context)
        val mode = if (usePublic(context)) "公共下载目录" else "应用私有目录"
        return mode + " · " + root.absolutePath
    }

    fun alternate(context: Context): File =
        if (usePublic(context)) privateDir(context) else publicDir(context)

    fun explain(context: Context): String {
        return if (usePublic(context)) {
            "已授权文件访问，下载直接落到公共下载目录，其他应用也能看到"
        } else {
            "还没有「所有文件访问权限」，下载先落到应用私有目录；授权后自动改存公共下载目录"
        }
    }
}