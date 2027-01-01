package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserDefaults

import io.nekohasekai.sagernet.nobody.data.BrowserPaths

import io.nekohasekai.sagernet.nobody.data.BrowserFs

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.os.Environment
import io.nekohasekai.sagernet.nobody.core.NbDownloadNotify
import io.nekohasekai.sagernet.nobody.core.NbPools
import io.nekohasekai.sagernet.nobody.core.NbTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.nekohasekai.sagernet.nobody.core.NbErr
import io.nekohasekai.sagernet.nobody.core.NbHttp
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
    const val PAUSED = 5

    private val UUID_PATTERN =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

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
        val userAgent: String = "",
        val threads: Int = 0,
        val pieces: Int = 0,
        val verify: String = "",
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
        @Volatile var userAgent: String = "",
        @Volatile var threads: Int = 0,
        @Volatile var pieces: Int = 0,
        @Volatile var verify: String = "",
    )

    private val slots = CopyOnWriteArrayList<Slot>()
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val seq = AtomicLong(System.currentTimeMillis())
    @Volatile private var restored = false
    private var lastNotice = 0L
    private var lastSave = 0L

    private val client by lazy {
        NbHttp.download
    }

    fun dir(context: Context): File = BrowserPaths.downloadRoot(context)

    fun tasks(): List<Task> = slots.map {
        Task(
            it.id, it.url, it.name, it.path, it.total, it.doneRef.get(), it.status,
            it.error, it.at, it.speed, it.tries, it.userAgent, it.threads, it.pieces, it.verify,
        )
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
        if (force || now - lastSave >= 2500L) persist()
        updateNotice()
    }

    private fun updateNotice() {
        var running = 0
        var done = 0L
        var total = 0L
        var name = ""
        for (slot in slots) {
            if (slot.status == RUNNING) {
                running++
                done += slot.doneRef.get()
                total += slot.total
                if (name.isEmpty()) name = slot.name
            }
        }
        if (running > 0) {
            NbDownloadNotify.progress(running, done, total, name)
        } else {
            NbDownloadNotify.cancel()
        }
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

    fun dirFor(context: Context, name: String): File = BrowserPaths.downloadRootFor(context, name)

    fun suggestName(url: String, suggested: String?, mime: String?): String {
        val base = suggested?.takeIf { it.isNotBlank() }
            ?: android.webkit.URLUtil.guessFileName(url, null, mime)
        val cleaned = base.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "download.bin" }
        val dot = cleaned.lastIndexOf('.')
        val stem = if (dot > 0) cleaned.substring(0, dot) else cleaned
        val tail = if (dot > 0) cleaned.substring(dot) else ""
        if (!UUID_PATTERN.matches(stem)) return cleaned
        val host = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")
            .removePrefix("www.")
            .ifBlank { "download" }
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        return host + "-" + stamp + tail
    }

    fun namingFor(url: String, userAgent: String): String {
        val path = runCatching { java.net.URI(url).path.orEmpty() }.getOrDefault("")
        val tail = path.substringAfterLast('/', "").trim()
        var mime = ""
        var headerName = ""
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Range", "bytes=0-0")
                .build()
            client.newCall(request).execute().use { response ->
                mime = response.header("Content-Type")?.substringBefore(';')?.trim().orEmpty()
                headerName = dispositionName(response.header("Content-Disposition").orEmpty())
            }
        }
        var name = headerName
        if (name.isBlank() && tail.isNotBlank() && tail.contains('.')) name = tail
        if (name.isBlank()) {
            val host = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")
                .removePrefix("www.")
                .ifBlank { "download" }
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                .format(java.util.Date())
            name = host + "-" + stamp + extForMime(mime, path)
        }
        return suggestName(url, name, mime.ifBlank { null })
    }

    private fun dispositionName(value: String): String {
        if (value.isBlank()) return ""
        val encoded = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(value)
        if (encoded != null) {
            return runCatching {
                java.net.URLDecoder.decode(encoded.groupValues[1].trim(), "UTF-8")
            }.getOrDefault("")
        }
        val plain = Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(value)
        return plain?.groupValues?.get(1)?.trim().orEmpty()
    }

    fun extForMime(mime: String, path: String = ""): String {
        val value = mime.lowercase()
        return when {
            value.startsWith("text/html") -> ".html"
            value.contains("xhtml") -> ".xhtml"
            value.contains("javascript") || value.contains("ecmascript") -> ".js"
            value == "application/json" || value == "text/json" -> ".json"
            value == "text/css" -> ".css"
            value == "text/plain" -> ".txt"
            value == "application/xml" || value == "text/xml" -> ".xml"
            value.contains("android.package") -> ".apk"
            value == "application/pdf" -> ".pdf"
            value.contains("x-7z") -> ".7z"
            value.contains("x-rar") -> ".rar"
            value.contains("zip") -> ".zip"
            value.contains("gzip") -> ".gz"
            value.contains("x-tar") -> ".tar"
            value == "image/jpeg" -> ".jpg"
            value == "image/png" -> ".png"
            value == "image/webp" -> ".webp"
            value == "image/gif" -> ".gif"
            value == "image/svg+xml" -> ".svg"
            value == "video/mp4" -> ".mp4"
            value == "video/webm" -> ".webm"
            value == "video/x-matroska" -> ".mkv"
            value == "audio/mpeg" -> ".mp3"
            value == "audio/mp4" -> ".m4a"
            value.contains("mpegurl") -> ".m3u8"
            path.endsWith(".m3u8", true) -> ".m3u8"
            else -> ""
        }
    }

    fun start(context: Context, url: String, userAgent: String, name: String, threads: Int): Task {
        val app = context.applicationContext
        val folder = dirFor(app, name)
        val safeName = uniqueName(folder, name)
        val target = File(folder, safeName)
        val slot = Slot(seq.incrementAndGet(), url, safeName, target.absolutePath)
        slot.userAgent = userAgent
        slot.threads = threads.coerceIn(1, 8)
        slots.add(0, slot)
        notifyChange(true)
        launchSlot(app, slot)
        return tasks().first { it.id == slot.id }
    }

    private fun launchSlot(app: Context, slot: Slot) {
        jobs[slot.id]?.cancel()
        jobs[slot.id] = NbTask.scope.launch(Dispatchers.IO) {
            runWithRetry(app, slot, slot.userAgent, slot.threads.coerceIn(1, 8))
            jobs.remove(slot.id)
            notifyChange(true)
        }
    }

    fun pause(id: Long) {
        val slot = slots.firstOrNull { it.id == id } ?: return
        if (slot.status != RUNNING && slot.status != WAITING) return
        slot.status = PAUSED
        slot.speed = 0L
        jobs[id]?.cancel()
        jobs.remove(id)
        persist(true)
        notifyChange(true)
    }

    fun pauseAll() {
        for (slot in slots) {
            if (slot.status == RUNNING || slot.status == WAITING) {
                slot.status = PAUSED
                slot.speed = 0L
                jobs[slot.id]?.cancel()
                jobs.remove(slot.id)
            }
        }
        persist(true)
        notifyChange(true)
    }

    fun resume(context: Context, id: Long): Task? {
        val slot = slots.firstOrNull { it.id == id } ?: return null
        if (slot.status == DONE || slot.status == RUNNING) return task(id)
        if (slot.userAgent.isBlank()) slot.userAgent = BrowserDefaults.FALLBACK_UA
        if (slot.threads <= 0) slot.threads = BrowserStore.downloadThreads.coerceIn(1, 8)
        val file = File(slot.path)
        if (file.exists() && file.length() > 0L && slot.doneRef.get() <= 0L) {
            slot.doneRef.set(file.length())
        }
        slot.error = ""
        slot.status = WAITING
        notifyChange(true)
        launchSlot(context.applicationContext ?: context, slot)
        return task(id)
    }

    fun resumeAll(context: Context) {
        for (slot in slots.toList()) {
            if (slot.status == PAUSED) resume(context, slot.id)
        }
    }

    fun storeFile(context: Context): File = File(context.filesDir, "nb_download_tasks.json")

    private fun persist(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastSave < 2500L) return
        lastSave = now
        runCatching {
            val array = org.json.JSONArray()
            for (slot in slots) {
                if (slot.status == CANCELED) continue
                val item = org.json.JSONObject()
                item.put("id", slot.id)
                item.put("url", slot.url)
                item.put("name", slot.name)
                item.put("path", slot.path)
                item.put("total", slot.total)
                item.put("done", slot.doneRef.get())
                item.put("status", slot.status)
                item.put("error", slot.error)
                item.put("at", slot.at)
                item.put("ua", slot.userAgent)
                item.put("threads", slot.threads)
                item.put("pieces", slot.pieces)
                item.put("verify", slot.verify)
                array.put(item)
            }
            val file = storeFile(io.nekohasekai.sagernet.SagerNet.application)
            file.parentFile?.mkdirs()
            val temp = File(file.absolutePath + ".tmp")
            temp.writeText(array.toString())
            if (file.exists()) file.delete()
            temp.renameTo(file)
        }
    }

    @Synchronized
    fun restore(context: Context) {
        if (restored) return
        restored = true
        runCatching {
            val file = storeFile(context)
            if (!file.exists()) return@runCatching
            val array = org.json.JSONArray(file.readText())
            val loaded = ArrayList<Slot>(array.length())
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val url = item.optString("url")
                val path = item.optString("path")
                if (url.isBlank() || path.isBlank()) continue
                val status = item.optInt("status", PAUSED)
                val restoredId = item.optLong("id", 0L)
                if (restoredId >= seq.get()) seq.set(restoredId + 1)
                val slot = Slot(
                    if (restoredId > 0L) restoredId else seq.incrementAndGet(),
                    url,
                    item.optString("name"),
                    path,
                )
                slot.total = item.optLong("total", 0L)
                slot.userAgent = item.optString("ua", BrowserDefaults.FALLBACK_UA)
                slot.threads = item.optInt("threads", BrowserStore.downloadThreads.coerceIn(1, 8))
                slot.pieces = item.optInt("pieces", 1)
                slot.error = item.optString("error", "")
                slot.verify = item.optString("verify", "")
                val file2 = File(path)
                val mergedBytes = if (file2.exists()) file2.length() else 0L
                val partBytes = if (slot.pieces > 1) partsBytes(file2, slot.pieces) else 0L
                val completeFile = mergedBytes > 0L && (slot.total <= 0L || mergedBytes >= slot.total)
                val onDisk = if (completeFile) mergedBytes else maxOf(mergedBytes, partBytes)
                slot.doneRef.set(if (onDisk > 0L) onDisk else item.optLong("done", 0L))
                slot.status = if (status == DONE) DONE else PAUSED
                if (slot.total > 0L && slot.doneRef.get() >= slot.total) slot.status = DONE
                loaded.add(slot)
            }
            loaded.sortByDescending { it.at }
            val trimmed = if (loaded.size > 60) ArrayList(loaded.subList(0, 60)) else loaded
            slots.addAll(trimmed)
            if (loaded.isNotEmpty()) notifyChange(true)
        }
    }

    fun flush() {
        persist(true)
    }

    fun forgetFinished() {
        slots.removeAll { it.status == DONE || it.status == CANCELED }
        persist(true)
    }

    private suspend fun runWithRetry(app: Context, slot: Slot, userAgent: String, threads: Int) {
        val maxRetry = BrowserStore.downloadAutoRetry
        var attempt = 0
        while (true) {
            val failure = runCatching { run(app, slot, userAgent, threads) }.exceptionOrNull()
            if (failure == null || slot.status == CANCELED || slot.status == PAUSED || slot.status == DONE) return
            if (attempt >= maxRetry) {
                slot.status = FAILED
                slot.error = NbErr.text(failure)
                persist(true)
                notifyChange(true)
                NbDownloadNotify.result(slot.name, false, slot.error)
                return
            }
            attempt++
            slot.tries = attempt
            slot.status = WAITING
            slot.error = ""
            notifyChange(true)
            kotlinx.coroutines.delay(1500L * attempt)
            if (slot.status == CANCELED || slot.status == PAUSED) return
        }
    }

    fun cancel(id: Long) {
        val slot = slots.firstOrNull { it.id == id } ?: return
        slot.status = CANCELED
        jobs[id]?.cancel()
        jobs.remove(id)
        val target = File(slot.path)
        runCatching { target.delete() }
        clearParts(target, slot.pieces)
        persist(true)
        notifyChange(true)
    }

    fun retry(context: Context, id: Long, userAgent: String, threads: Int): Task? {
        val slot = slots.firstOrNull { it.id == id } ?: return null
        slots.remove(slot)
        runCatching { File(slot.path).delete() }
        persist(true)
        return start(context, slot.url, userAgent, slot.name, threads)
    }

    fun remove(id: Long) {
        val slot = slots.firstOrNull { it.id == id } ?: return
        cancel(id)
        slots.remove(slot)
        persist(true)
        notifyChange(true)
    }

    fun clearFinished() {
        slots.removeAll { it.status == DONE || it.status == FAILED || it.status == CANCELED }
        persist(true)
        notifyChange(true)
    }

    fun removeFile(context: Context, id: Long) {
        val slot = slots.firstOrNull { it.id == id } ?: return
        val target = File(slot.path)
        runCatching { if (target.exists()) target.delete() }
        clearParts(target, slot.pieces)
        remove(id)
    }

    fun open(context: Context, task: Task) {
        NbFiles.open(context, File(task.path))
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
        val target = File(slot.path)
        val aligned = if (target.exists() && target.length() > 0L) target.length() else 0L
        if (slot.pieces <= 1 && aligned > 0L && (slot.total <= 0L || aligned <= slot.total)) {
            if (aligned != slot.doneRef.get()) slot.doneRef.set(aligned)
        }
        val partial = slot.doneRef.get()
        if (partial > 0L && slot.pieces > 1 && slot.total > 0L && partsBytes(target, slot.pieces) > 0L) {
            downloadParts(slot, userAgent, slot.total, slot.pieces, target)
            if (slot.status == PAUSED || slot.status == CANCELED) return
            complete(app, slot)
            return
        }
        if (partial > 0L && slot.pieces <= 1 && target.exists() && target.length() > 0L) {
            val finished = continuePartial(slot, userAgent, target.length())
            if (slot.status == PAUSED || slot.status == CANCELED) return
            if (finished) {
                val written = target.length()
                if (slot.total > 0L && written < slot.total) {
                    throw IllegalStateException("文件大小校验失败 " + written + " / " + slot.total)
                }
                complete(app, slot)
                return
            }
            runCatching { target.delete() }
            slot.doneRef.set(0L)
            slot.total = 0L
        }
        val probe = client.newCall(
            Request.Builder().url(slot.url).header("User-Agent", userAgent).build()
        ).execute()
        probe.use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP " + response.code)
            val body = response.body ?: throw IllegalStateException("空响应")
            val total = body.contentLength()
            val rangeable = response.header("Accept-Ranges")?.contains("bytes", true) == true && total > 0
            slot.total = if (total > 0) total else 0L
            val pieces = if (rangeable && total > 512 * 1024) threads.coerceAtLeast(1) else 1
            if (pieces <= 1) {
                val previous = if (slot.pieces > 1) slot.pieces else 0
                slot.pieces = 1
                slot.doneRef.set(0L)
                clearParts(target, previous)
                downloadSingle(slot, body.byteStream(), target)
            } else {
                body.close()
                downloadParts(slot, userAgent, total, pieces, target)
            }
        }
        complete(app, slot)
    }

    private fun complete(app: Context, slot: Slot) {
        if (slot.status == PAUSED || slot.status == CANCELED) return
        val file = File(slot.path)
        slot.verify = verifyFile(file, slot.total)
        if (slot.verify.startsWith("损坏") || slot.verify.startsWith("大小不符") || slot.verify == "文件缺失") {
            slot.status = FAILED
            slot.error = slot.verify
            persist(true)
            notifyChange(true)
            NbDownloadNotify.result(slot.name, false, slot.verify)
            return
        }
        slot.status = DONE
        if (slot.total > 0) slot.doneRef.set(slot.total)
        persist(true)
        notifyChange(true)
        NbDownloadNotify.result(slot.name, true, slot.verify)
        scanMedia(app, file)
        deliver(app, slot)
    }

    private fun verifyFile(file: File, total: Long): String {
        if (!file.exists()) return "文件缺失"
        val length = file.length()
        if (length <= 0L) return "文件为空"
        if (total > 0L && length != total) return "大小不符 " + length + "/" + total
        val ext = file.name.substringAfterLast('.', "").lowercase()
        if (ext == "zip" || ext == "apk" || ext == "xapk" || ext == "jar" || ext == "apks") {
            val entries = runCatching { java.util.zip.ZipFile(file).use { it.size() } }.getOrNull()
                ?: return "损坏：压缩结构无法解析"
            if (entries <= 0) return "损坏：压缩包没有条目"
            return "校验通过 · " + entries + " 个条目 · " + BrowserFs.sizeText(length)
        }
        return "校验通过 · " + BrowserFs.sizeText(length)
    }

    private fun continuePartial(slot: Slot, userAgent: String, offset: Long): Boolean {
        val request = Request.Builder()
            .url(slot.url)
            .header("User-Agent", userAgent)
            .header("Range", "bytes=" + offset + "-")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 416 && offset > 0L) return true
            val append = response.code == 206
            if (!append && !response.isSuccessful) return false
            val span = response.header("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull() ?: -1L
            if (span > 0L) {
                slot.total = span
            } else if (append) {
                val length = response.body?.contentLength() ?: -1L
                if (length > 0L) slot.total = offset + length
            } else {
                slot.total = response.body?.contentLength() ?: 0L
            }
            if (!append) slot.doneRef.set(0L)
            val stream = response.body?.byteStream() ?: return false
            val target = File(slot.path)
            target.parentFile?.mkdirs()
            java.io.FileOutputStream(target, append).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    if (slot.status == PAUSED || slot.status == CANCELED) {
                        output.flush()
                        return true
                    }
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    slot.doneRef.addAndGet(read.toLong())
                    Limiter.consume(read)
                    notifyChange()
                }
                output.flush()
            }
            if (slot.total > 0L && target.length() < slot.total) return false
        }
        return true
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
                if (slot.status == CANCELED || slot.status == PAUSED) return
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                slot.doneRef.addAndGet(read.toLong())
                Limiter.consume(read)
                notifyChange()
            }
        }
    }

    private fun partOf(target: File, index: Int, pieces: Int): File =
        File(target.absolutePath + ".nbpart" + index + "-" + pieces)

    private fun partsBytes(target: File, pieces: Int): Long {
        var sum = 0L
        for (index in 0 until pieces) {
            val part = partOf(target, index, pieces)
            if (part.exists()) sum += part.length()
        }
        return sum
    }

    private fun clearParts(target: File, pieces: Int) {
        if (pieces <= 0) return
        for (index in 0 until pieces) runCatching { partOf(target, index, pieces).delete() }
    }

    private fun downloadParts(slot: Slot, userAgent: String, total: Long, pieces: Int, target: File) {
        target.parentFile?.mkdirs()
        slot.pieces = pieces
        slot.doneRef.set(partsBytes(target, pieces))
        notifyChange(true)
        val pool = NbPools.fixed("nb-dl-part", pieces)
        try {
            val partSize = total / pieces
            val futures = ArrayList<java.util.concurrent.Future<*>>()
            for (index in 0 until pieces) {
                val start = index * partSize
                val end = if (index == pieces - 1) total - 1 else (start + partSize - 1)
                futures.add(pool.submit { runPart(slot, userAgent, index, pieces, start, end, target) })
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
        if (slot.status == PAUSED || slot.status == CANCELED) return
        if (!mergeParts(pieces, target)) {
            throw IllegalStateException("分段文件合并失败，请重新下载")
        }
        if (target.length() != total) {
            throw IllegalStateException("文件大小校验失败 " + target.length() + " / " + total)
        }
    }

    private fun runPart(
        slot: Slot,
        userAgent: String,
        index: Int,
        pieces: Int,
        start: Long,
        end: Long,
        target: File,
    ) {
        if (slot.status == PAUSED || slot.status == CANCELED) return
        val part = partOf(target, index, pieces)
        val want = end - start + 1L
        val have = if (part.exists()) part.length() else 0L
        if (have >= want) return
        val from = start + have
        val request = Request.Builder()
            .url(slot.url)
            .header("User-Agent", userAgent)
            .header("Range", "bytes=" + from + "-" + end)
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code != 206) {
                throw IllegalStateException("服务器拒绝分段下载 HTTP " + response.code)
            }
            val stream = response.body?.byteStream() ?: throw IllegalStateException("空响应")
            java.io.FileOutputStream(part, have > 0L).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    if (slot.status == PAUSED || slot.status == CANCELED) {
                        output.flush()
                        return
                    }
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    slot.doneRef.addAndGet(read.toLong())
                    Limiter.consume(read)
                    notifyChange()
                }
                output.flush()
            }
        }
    }

    private fun mergeParts(pieces: Int, target: File): Boolean {
        val ok = runCatching {
            java.io.FileOutputStream(target, false).use { out ->
                for (index in 0 until pieces) {
                    val part = partOf(target, index, pieces)
                    if (!part.exists()) throw IllegalStateException("分段文件缺失 " + part.name)
                    part.inputStream().use { input -> input.copyTo(out, 128 * 1024) }
                }
                out.flush()
            }
        }.isSuccess
        if (ok) clearParts(target, pieces)
        return ok
    }

    suspend fun prepareWifiGuard(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!BrowserStore.downloadWifiOnly) return@withContext true
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val network = manager.activeNetwork ?: return@withContext false
        val caps = manager.getNetworkCapabilities(network) ?: return@withContext false
        caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
    }
}