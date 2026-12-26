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
        Task(it.id, it.url, it.name, it.path, it.total, it.doneRef.get(), it.status, it.error, it.at)
    }

    fun observe(block: () -> Unit) {
        if (!listeners.contains(block)) listeners.add(block)
    }

    fun forget(block: () -> Unit) {
        listeners.remove(block)
    }

    private fun notifyChange(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotice < 350L) return
        lastNotice = now
        for (block in listeners) runCatching { block() }
    }

    fun suggestName(url: String, suggested: String?, mime: String?): String {
        val base = suggested?.takeIf { it.isNotBlank() }
            ?: android.webkit.URLUtil.guessFileName(url, null, mime)
        return base.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "download.bin" }
    }

    fun start(context: Context, url: String, userAgent: String, name: String, threads: Int): Task {
        val app = context.applicationContext
        val safeName = uniqueName(dir(app), name)
        val target = File(dir(app), safeName)
        val slot = Slot(seq.incrementAndGet(), url, safeName, target.absolutePath)
        slots.add(0, slot)
        notifyChange(true)
        jobs[slot.id] = NbTask.scope.launch(Dispatchers.IO) {
            runCatching { run(app, slot, userAgent, threads.coerceIn(1, 8)) }
                .onFailure {
                    if (slot.status != CANCELED) {
                        slot.status = FAILED
                        slot.error = it.message ?: it.javaClass.simpleName
                    }
                }
            jobs.remove(slot.id)
            notifyChange(true)
        }
        return tasks().first { it.id == slot.id }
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
        slot.status = RUNNING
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
        deliver(app, slot)
    }

    private fun deliver(app: Context, slot: Slot) {
        if (!BrowserStore.askSavePath) return
        runCatching {
            val saved = BrowserSaveDir.deliver(app, File(slot.path))
            if (!saved.isNullOrBlank()) {
                io.nekohasekai.sagernet.nobody.NbUi.post {
                    io.nekohasekai.sagernet.nobody.NbUi.toast(app, "已复制到 " + saved)
                }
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
                                notifyChange()
                            }
                        }
                    })
                }
                for (future in futures) runCatching { future.get() }
            } finally {
                pool.shutdownNow()
            }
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