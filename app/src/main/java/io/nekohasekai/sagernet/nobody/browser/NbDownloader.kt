package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.os.Environment
import io.nekohasekai.sagernet.nobody.core.NbTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

object NbDownloader {

    const val RUNNING = 0
    const val DONE = 1
    const val FAILED = 2
    const val CANCELED = 3
    const val WAITING = 4

    data class Task(
        val id: Long,
        val url: String,
        val name: String,
        val path: String,
        val totalBytes: Long,
        val doneBytes: Long,
        val status: Int,
        val error: String,
        val at: Long,
        val speed: Long,
        val tries: Int,
    )

    private class Slot(
        val id: Long,
        val url: String,
        val name: String,
        val path: String,
        var total: Long = 0L,
        val doneRef: AtomicLong = AtomicLong(0L),
        var status: Int = WAITING,
        var error: String = "",
        val at: Long = System.currentTimeMillis(),
        @Volatile var speed: Long = 0L,
        @Volatile var lastDone: Long = 0L,
        @Volatile var lastAt: Long = System.currentTimeMillis(),
        @Volatile var tries: Int = 0,
    )

    private val slots = CopyOnWriteArrayList<Slot>()
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val seq = AtomicLong(System.currentTimeMillis())
    private var lastNotice = 0L

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun dir(context: Context): File {
        val root = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val file = File(root, "NobodyBrowser")
        if (!file.exists()) file.mkdirs()
        return file
    }

    fun tasks(): List<Task> = slots.map {
        Task(it.id, it.url, it.name, it.path, it.total, it.doneRef.get(), it.status, it.error, it.at, it.speed, it.tries)
    }

    fun task(id: Long): Task? = tasks().firstOrNull { it.id == id }

    fun observe(block: () -> Unit) {
        if (!listeners.contains(block)) listeners.add(block)
    }

    fun forget(block: () -> Unit) {
        listeners.remove(block)
    }

    private fun notifyChange(force: Boolean = false) {
        val now = System.currentTimeMillis()
        sampleSpeed(now)
        if (!force && now - lastNotice < 350L) return
        lastNotice = now
        for (block in listeners) runCatching { block() }
    }

    private fun sampleSpeed(now: Long) {
        for (slot in slots) {
            if (slot.status != RUNNING) {
                slot.speed = 0L
                slot.lastDone = slot.doneRef.get()
                slot.lastAt = now
                continue
            }
            val done = slot.doneRef.get()
            val span = now - slot.lastAt
            if (span >= 700L) {
                slot.speed = (done - slot.lastDone) * 1000L / span
                slot.lastDone = done
                slot.lastAt = now
            }
        }
    }

    private val gateLock = Object()
    private var runningCount = 0

    private fun acquireGate(slot: Slot) {
        synchronized(gateLock) {
            while (slot.status != CANCELED && runningCount >= BrowserStore.downloadConcurrent) {
                gateLock.wait(300L)
            }
            runningCount++
        }
    }

    private fun releaseGate() {
        synchronized(gateLock) {
            if (runningCount > 0) runningCount--
            gateLock.notifyAll()
        }
    }

    private object Limiter {
        private var windowAt = System.currentTimeMillis()
        private var windowBytes = 0L

        fun consume(bytes: Int) {
            val limit = BrowserStore.downloadLimitKbps
            if (limit <= 0) return
            val budget = limit.toLong() * 1024L
            windowBytes += bytes
            val now = System.currentTimeMillis()
            val span = now - windowAt
            if (span < 1000L) return
            val over = windowBytes - budget * span / 1000L
            if (over > 0) {
                val waitMs = (over * 1000L / budget).coerceAtMost(1000L)
                runCatching { Thread.sleep(waitMs) }
            }
            windowAt = System.currentTimeMillis()
            windowBytes = 0L
        }
    }

    fun dirFor(context: Context, name: String): File {
        val root = dir(context)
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
        if (!target.exists()) target.mkdirs()
        return target
    }

    fun suggestName(url: String, suggested: String?, mime: String?): String {
        val base = suggested?.takeIf { it.isNotBlank() }
            ?: android.webkit.URLUtil.guessFileName(url, null, mime)
        return base.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "download.bin" }
    }

    fun start(context: Context, url: String, userAgent: String, name: String, threads: Int): Task {
        val app = context.applicationContext
        val folder = dirFor(app, name)
        val safeName = uniqueName(folder, name)
        val target = File(folder, safeName)
        val slot = Slot(seq.incrementAndGet(), url, safeName, target.absolutePath)
        slots.add(0, slot)
        notifyChange(true)
        jobs[slot.id] = NbTask.scope.launch(Dispatchers.IO) {
            runWithRetry(app, slot, userAgent, threads.coerceIn(1, 8))
            jobs.remove(slot.id)
            notifyChange(true)
        }
        return tasks().first { it.id == slot.id }
    }

    private suspend fun runWithRetry(app: Context, slot: Slot, userAgent: String, threads: Int) {
        val maxRetry = BrowserStore.downloadAutoRetry
        var attempt = 0
        while (true) {
            val failure = runCatching { run(app, slot, userAgent, threads) }.exceptionOrNull()
            if (failure == null || slot.status == CANCELED || slot.status == DONE) return
            if (attempt >= maxRetry) {
                slot.status = FAILED
                slot.error = failure.message ?: failure.javaClass.simpleName
                notifyChange(true)
                return
            }
            attempt++
            slot.tries = attempt
            slot.status = WAITING
            slot.error = ""
            slot.doneRef.set(0L)
            notifyChange(true)
            runCatching { File(slot.path).delete() }
            kotlinx.coroutines.delay(1500L * attempt)
            if (slot.status == CANCELED) return
        }
    }

    fun cancel(id: Long) {
        val slot = slots.firstOrNull { it.id == id } ?: return
        slot.status = CANCELED
        jobs[id]?.cancel()
        jobs.remove(id)
        runCatching { File(slot.path).delete() }
        notifyChange(true)
    }

    fun retry(context: Context, id: Long, userAgent: String, threads: Int): Task? {
        val slot = slots.firstOrNull { it.id == id } ?: return null
        slots.remove(slot)
        return start(context, slot.url, userAgent, slot.name, threads)
    }

    fun remove(id: Long) {
        val slot = slots.firstOrNull { it.id == id } ?: return
        cancel(id)
        slots.remove(slot)
        notifyChange(true)
    }

    fun clearFinished() {
        slots.removeAll { it.status == DONE || it.status == FAILED || it.status == CANCELED }
        notifyChange(true)
    }

    fun open(context: Context, task: Task) {
        val file = File(task.path)
        if (!file.exists()) {
            io.nekohasekai.sagernet.nobody.NbUi.toast(context, "文件已经不在了")
            return
        }
        runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                context.packageName + ".cache",
                file,
            )
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeOf(file.name))
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            io.nekohasekai.sagernet.nobody.NbUi.toast(context, "没有可以打开这个文件的应用")
        }
    }

    fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "apk" -> "application/vnd.android.package-archive"
        "zip" -> "application/zip"
        "pdf" -> "application/pdf"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "txt" -> "text/plain"
        "json" -> "application/json"
        "html", "htm" -> "text/html"
        else -> "application/octet-stream"
    }

    private fun uniqueName(dir: File, name: String): String {
        val file = File(dir, name)
        if (!file.exists()) return name
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (index < 999) {
            val candidate = stem + "(" + index + ")" + ext
            if (!File(dir, candidate).exists()) return candidate
            index++
        }
        return stem + "_" + System.currentTimeMillis() + ext
    }

    private suspend fun run(app: Context, slot: Slot, userAgent: String, threads: Int) {
        acquireGate(slot)
        try {
            runLocked(app, slot, userAgent, threads)
        } finally {
            releaseGate()
        }
    }

    private suspend fun runLocked(app: Context, slot: Slot, userAgent: String, threads: Int) {
        slot.status = RUNNING
        slot.lastAt = System.currentTimeMillis()
        slot.lastDone = slot.doneRef.get()
        notifyChange(true)
        val probe = client.newCall(
            Request.Builder().url(slot.url).header("User-Agent", userAgent).build()
        ).execute()
        probe.use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP " + response.code)
            val body = response.body ?: throw IllegalStateException("空响应")
            val total = body.contentLength()
            val rangeable = response.header("Accept-Ranges")?.contains("bytes", true) == true && total > 0
            slot.total = if (total > 0) total else 0L
            val target = File(slot.path)
            val pieces = if (rangeable && total > 512 * 1024) threads.coerceAtLeast(1) else 1
            if (pieces <= 1) {
                downloadSingle(slot, body.byteStream(), target)
            } else {
                body.close()
                downloadParts(slot, userAgent, total, pieces, target)
            }
        }
        if (slot.status == CANCELED) return
        slot.status = DONE
        if (slot.total > 0) slot.doneRef.set(slot.total)
        notifyChange(true)
        scanMedia(app, File(slot.path))
        deliver(app, slot)
    }

    private fun scanMedia(app: Context, file: File) {
        if (!file.exists()) return
        runCatching {
            android.media.MediaScannerConnection.scanFile(app, arrayOf(file.absolutePath), null, null)
        }
    }

    private fun deliver(app: Context, slot: Slot) {
        if (BrowserStore.askSavePath) {
            runCatching {
                val saved = BrowserSaveDir.deliver(app, File(slot.path))
                if (!saved.isNullOrBlank()) {
                    io.nekohasekai.sagernet.nobody.NbUi.post {
                        io.nekohasekai.sagernet.nobody.NbUi.toast(app, "已复制到 " + saved)
                    }
                }
            }
        }
        when (BrowserStore.downloadDoneAction) {
            1 -> io.nekohasekai.sagernet.nobody.NbUi.post {
                runCatching { open(app, tasks().firstOrNull { it.id == slot.id } ?: return@post) }
            }
            2 -> io.nekohasekai.sagernet.nobody.NbUi.post {
                runCatching { BrowserReadLater.add(slot.url, slot.name) }
                io.nekohasekai.sagernet.nobody.NbUi.toast(app, "已加入稍后读")
            }
        }
    }

    private fun downloadSingle(slot: Slot, input: java.io.InputStream, target: File) {
        target.parentFile?.mkdirs()
        java.io.FileOutputStream(target).use { output ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                if (slot.status == CANCELED) return
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                slot.doneRef.addAndGet(read.toLong())
                Limiter.consume(read)
                notifyChange()
            }
        }
    }

    private fun downloadParts(slot: Slot, userAgent: String, total: Long, pieces: Int, target: File) {
        target.parentFile?.mkdirs()
        RandomAccessFile(target, "rw").use { raf ->
            raf.setLength(total)
            val channel = raf.channel
            val pool = Executors.newFixedThreadPool(pieces)
            try {
                val partSize = total / pieces
                val futures = ArrayList<java.util.concurrent.Future<*>>()
                for (index in 0 until pieces) {
                    val start = index * partSize
                    val end = if (index == pieces - 1) total - 1 else (start + partSize - 1)
                    futures.add(pool.submit {
                        if (slot.status == CANCELED) return@submit
                        val request = Request.Builder()
                            .url(slot.url)
                            .header("User-Agent", userAgent)
                            .header("Range", "bytes=" + start + "-" + end)
                            .build()
                        client.newCall(request).execute().use { response ->
                            if (response.code != 206) {
                                throw IllegalStateException("服务器拒绝分段下载 HTTP " + response.code)
                            }
                            val stream = response.body?.byteStream() ?: return@use
                            var position = start
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                if (slot.status == CANCELED) return@use
                                val read = stream.read(buffer)
                                if (read <= 0) break
                                channel.write(ByteBuffer.wrap(buffer, 0, read), position)
                                position += read
                                slot.doneRef.addAndGet(read.toLong())
                                Limiter.consume(read)
                                notifyChange()
                            }
                        }
                    })
                }
                var failure: Throwable? = null
                for (future in futures) {
                    runCatching { future.get() }.onFailure { error ->
                        if (failure == null) failure = error.cause ?: error
                    }
                }
                failure?.let { throw it }
            } finally {
                pool.shutdownNow()
            }
        }
        val written = target.length()
        if (written != total) {
            throw IllegalStateException("文件大小校验失败 " + written + " / " + total)
        }
    }

    suspend fun prepareWifiGuard(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!BrowserStore.downloadWifiOnly) return@withContext true
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val network = manager.activeNetwork ?: return@withContext false
        val caps = manager.getNetworkCapabilities(network) ?: return@withContext false
        caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
    }
}