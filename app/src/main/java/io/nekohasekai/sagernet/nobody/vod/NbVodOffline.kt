package io.nekohasekai.sagernet.nobody.vod

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.core.NbHttp
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbUi
import io.nekohasekai.sagernet.nobody.data.BrowserPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object NbVodOffline {

    const val RUNNING = 0
    const val DONE = 1
    const val FAILED = 2
    const val CANCELED = 3

    private const val CHANNEL = "nb_vod_offline"
    private const val NOTIFY_ID = 2001

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    data class Task(
        val id: Long,
        val name: String,
        val url: String,
        val path: String,
        val segments: Int,
        val done: Int,
        val bytes: Long,
        val status: Int,
        val error: String,
        val at: Long,
    )

    private class Slot(
        val id: Long,
        val name: String,
        val url: String,
        val path: String,
        var segments: Int = 0,
        var done: Int = 0,
        var bytes: Long = 0L,
        var status: Int = RUNNING,
        var error: String = "",
        val at: Long = System.currentTimeMillis(),
        val canceled: AtomicBoolean = AtomicBoolean(false),
    ) {
        fun toTask(): Task = Task(id, name, url, path, segments, done, bytes, status, error, at)
    }

    private val slots = Collections.synchronizedMap(LinkedHashMap<Long, Slot>())
    private val listeners = Collections.synchronizedSet(LinkedHashSet<() -> Unit>())

    private fun prefs(context: Context) =
        context.getSharedPreferences("nb_vod_offline", Context.MODE_PRIVATE)

    fun tasks(): List<Task> = synchronized(slots) { slots.values.map { it.toTask() }.sortedByDescending { it.at } }

    fun task(id: Long): Task? = synchronized(slots) { slots[id]?.toTask() }

    fun observe(block: () -> Unit) {
        listeners.add(block)
    }

    fun forget(block: () -> Unit) {
        listeners.remove(block)
    }

    private fun notifyChange() {
        val snapshot = synchronized(listeners) { listeners.toList() }
        for (item in snapshot) NbUi.post { runCatching { item() } }
    }

    fun dir(context: Context): File = BrowserPaths.downloadRootFor(context, "nobody.ts")

    fun storageHint(context: Context): String = BrowserPaths.label(context)

    data class Start(val ok: Boolean, val message: String, val task: Task?)

    fun start(context: Context, name: String, url: String): Start {
        val clean = url.trim()
        if (!clean.startsWith("http")) {
            return Start(false, "地址不是 http 或 https，无法缓存", null)
        }
        val title = name.trim().ifEmpty { "未命名影片" }
        val target = BrowserPaths.downloadRootFor(context, "nobody.ts")
        if (!target.exists() && !target.mkdirs()) {
            return Start(false, "缓存目录创建失败：" + target.absolutePath, null)
        }
        val slot = Slot(
            id = System.currentTimeMillis(),
            name = title,
            url = clean,
            path = File(target, safeName(title) + ".ts").absolutePath,
        )
        synchronized(slots) { slots[slot.id] = slot }
        persist(context)
        notifyChange()
        ensureChannel(context)
        NbTask.io { run(context, slot) }
        return Start(true, "已开始缓存，进度在通知栏和缓存管理里看", slot.toTask())
    }

    fun cancel(id: Long) {
        val slot = synchronized(slots) { slots[id] } ?: return
        slot.canceled.set(true)
    }

    fun remove(context: Context, id: Long) {
        val slot = synchronized(slots) { slots.remove(id) } ?: return
        slot.canceled.set(true)
        runCatching { File(slot.path).delete() }
        runCatching { File(slot.path + ".part").delete() }
        persist(context)
        notifyChange()
    }

    fun clearFinished(context: Context) {
        val removed = ArrayList<Slot>()
        synchronized(slots) {
            val ids = slots.values.filter { it.status != RUNNING }.map { it.id }
            for (id in ids) slots.remove(id)?.let { removed.add(it) }
        }
        for (slot in removed) runCatching { File(slot.path).delete() }
        persist(context)
        notifyChange()
    }

    private fun safeName(name: String): String {
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), " ").trim()
        val compact = cleaned.replace(Regex("\\s+"), " ")
        return if (compact.isEmpty()) "影视缓存" else compact.take(60)
    }

    private fun persist(context: Context) {
        val array = JSONArray()
        for (task in tasks().take(80)) {
            val item = JSONObject()
            item.put("id", task.id)
            item.put("name", task.name)
            item.put("url", task.url)
            item.put("path", task.path)
            item.put("segments", task.segments)
            item.put("done", task.done)
            item.put("bytes", task.bytes)
            item.put("status", task.status)
            item.put("error", task.error)
            item.put("at", task.at)
            array.put(item)
        }
        prefs(context).edit().putString("tasks", array.toString()).apply()
    }

    fun restore(context: Context) {
        if (slots.isNotEmpty()) return
        val raw = prefs(context).getString("tasks", "") ?: return
        if (raw.isBlank()) return
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return
        synchronized(slots) {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optLong("id")
                if (id <= 0L) continue
                val slot = Slot(
                    id = id,
                    name = item.optString("name"),
                    url = item.optString("url"),
                    path = item.optString("path"),
                    segments = item.optInt("segments"),
                    done = item.optInt("done"),
                    bytes = item.optLong("bytes"),
                    status = item.optInt("status", DONE),
                    error = item.optString("error"),
                    at = item.optLong("at"),
                )
                if (slot.status == RUNNING) {
                    slot.status = FAILED
                    slot.error = "上次缓存没有完成，应用被关掉了，重新点一次即可继续"
                }
                slots[id] = slot
            }
        }
        notifyChange()
    }

    private suspend fun run(context: Context, slot: Slot) {
        val temp = File(slot.path + ".part")
        runCatching { temp.mkdirs() }
        try {
            val text = fetchText(slot.url, 15)
            var playlist = text
            var baseUrl = slot.url
            val variant = pickVariant(text)
            if (variant != null) {
                baseUrl = resolve(slot.url, variant)
                playlist = fetchText(baseUrl, 15)
            }
            val segments = parseSegments(playlist)
            if (segments.isEmpty()) {
                directDownload(context, slot)
                return
            }
            val keyInfo = parseKey(playlist, baseUrl)
            val keyBytes = keyInfo?.let { info ->
                runCatching { fetchBytes(info.uri, 15) }.getOrNull()?.takeIf { it.size == 16 }
            }
            slot.segments = segments.size
            notifyChange()
            updateNotice(context, slot)
            val semaphore = Semaphore(4)
            val errors = java.util.concurrent.ConcurrentLinkedQueue<String>()
            coroutineScope {
                val jobs = segments.mapIndexed { index, segment ->
                    async(Dispatchers.IO) {
                        if (slot.canceled.get()) return@async
                        semaphore.withPermit {
                            if (slot.canceled.get()) return@withPermit
                            runCatching {
                                val target = File(temp, String.format("seg_%05d.ts", index))
                                if (!target.exists() || target.length() <= 0L) {
                                    val url = resolve(baseUrl, segment)
                                    val raw = fetchBytes(url, 20)
                                    val data = if (keyBytes != null) decrypt(raw, keyBytes, keyInfo?.iv, index) else raw
                                    FileOutputStream(target).use { output -> output.write(data) }
                                }
                                synchronized(slot) {
                                    slot.done += 1
                                    slot.bytes += target.length()
                                }
                                notifyChange()
                                updateNotice(context, slot)
                            }.onFailure { error ->
                                errors.add("第 " + (index + 1) + " 段失败：" + reason(error))
                            }
                        }
                    }
                }
                jobs.awaitAll()
            }
            if (slot.canceled.get()) {
                slot.status = CANCELED
                slot.error = "已取消"
                finish(context, slot)
                temp.deleteRecursively()
                return
            }
            if (errors.isNotEmpty()) {
                slot.status = FAILED
                slot.error = errors.peek() + "（共 " + errors.size + " 段失败）"
                finish(context, slot)
                temp.deleteRecursively()
                return
            }
            merge(slot, temp, segments.size)
            temp.deleteRecursively()
            if (slot.status == DONE) {
                scan(context, File(slot.path))
            }
        } catch (error: Throwable) {
            slot.status = FAILED
            slot.error = reason(error)
            finish(context, slot)
            runCatching { temp.deleteRecursively() }
        }
    }

    private fun merge(slot: Slot, temp: File, total: Int) {
        val target = File(slot.path)
        runCatching { target.delete() }
        val buffer = ByteArray(256 * 1024)
        FileOutputStream(target).use { output ->
            for (index in 0 until total) {
                if (slot.canceled.get()) return
                val part = File(temp, String.format("seg_%05d.ts", index))
                if (!part.exists()) {
                    slot.status = FAILED
                    slot.error = "第 " + (index + 1) + " 段缺失，缓存不完整"
                    finish(null, slot)
                    return
                }
                part.inputStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                }
            }
            output.flush()
        }
        if (target.length() <= 0L) {
            slot.status = FAILED
            slot.error = "合并后文件是空的，可能源只给了加密分片"
            finish(null, slot)
            return
        }
        slot.bytes = target.length()
        slot.done = total
        slot.status = DONE
        slot.error = ""
        finish(null, slot)
    }

    private fun directDownload(context: Context, slot: Slot) {
        val target = File(slot.path)
        val request = Request.Builder().url(slot.url).header("User-Agent", UA).build()
        NbHttp.of(10, 25, 20).newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP " + response.code)
            val body = response.body ?: throw IllegalStateException("响应为空")
            val length = body.contentLength()
            slot.segments = if (length > 0) 1 else 0
            FileOutputStream(target).use { output ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(256 * 1024)
                    var total = 0L
                    while (true) {
                        if (slot.canceled.get()) break
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        total += read
                        slot.bytes = total
                        if (length > 0) slot.done = ((total * 100) / length).toInt()
                        notifyChange()
                        updateNotice(context, slot)
                    }
                }
            }
        }
        val file = File(slot.path)
        if (slot.canceled.get()) {
            file.delete()
            slot.status = CANCELED
            slot.error = "已取消"
        } else if (file.length() <= 0L) {
            slot.status = FAILED
            slot.error = "下载下来是空文件，源站可能拒绝了请求"
        } else {
            slot.status = DONE
            slot.done = slot.segments
            slot.error = ""
            scan(context, file)
        }
        finish(context, slot)
    }

    private fun finish(context: Context?, slot: Slot) {
        persist(context ?: io.nekohasekai.sagernet.ktx.app)
        notifyChange()
        if (context != null) updateNotice(context, slot)
        else runCatching { NotificationManagerCompat.from(io.nekohasekai.sagernet.ktx.app).cancel(NOTIFY_ID) }
    }

    private fun scan(context: Context, file: File) {
        runCatching {
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null)
        }
    }

    private fun pickVariant(text: String): String? {
        if (!text.contains("#EXT-X-STREAM-INF")) return null
        val lines = text.split("\n")
        var bestBandwidth = -1L
        var bestUrl: String? = null
        var index = 0
        while (index < lines.size) {
            val line = lines[index].trim()
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val bandwidth = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                var next = index + 1
                while (next < lines.size && (lines[next].isBlank() || lines[next].startsWith("#"))) next += 1
                if (next < lines.size) {
                    val target = lines[next].trim()
                    if (target.isNotEmpty() && bandwidth >= bestBandwidth) {
                        bestBandwidth = bandwidth
                        bestUrl = target
                    }
                    index = next
                }
            }
            index += 1
        }
        return bestUrl
    }

    private fun parseSegments(text: String): List<String> {
        val out = ArrayList<String>()
        for (raw in text.split("\n")) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            out.add(line)
        }
        return out
    }

    private class KeyInfo(val uri: String, val iv: ByteArray?)

    private fun parseKey(text: String, baseUrl: String): KeyInfo? {
        for (raw in text.split("\n")) {
            val line = raw.trim()
            if (!line.startsWith("#EXT-X-KEY")) continue
            if (!line.contains("METHOD=AES-128")) continue
            val uri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.get(1) ?: return null
            val iv = Regex("IV=0x([0-9A-Fa-f]+)").find(line)?.groupValues?.get(1)?.let { hexToBytes(it) }
            return KeyInfo(resolve(baseUrl, uri), iv)
        }
        return null
    }

    private fun hexToBytes(hex: String): ByteArray? {
        val clean = hex.trim()
        if (clean.isEmpty() || clean.length % 2 != 0) return null
        return runCatching {
            ByteArray(clean.length / 2) { index ->
                clean.substring(index * 2, index * 2 + 2).toInt(16).toByte()
            }
        }.getOrNull()
    }

    private fun decrypt(data: ByteArray, keyBytes: ByteArray, ivGiven: ByteArray?, index: Int): ByteArray {
        if (data.size < 16) return data
        val iv = ivGiven ?: ByteArray(16).also { bytes ->
            var value = index.toLong()
            for (position in 15 downTo 0) {
                bytes[position] = (value and 0xFF).toByte()
                value = value shr 8
            }
        }
        return runCatching {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(iv))
            cipher.doFinal(data)
        }.getOrElse { data }
    }

    private fun resolve(baseUrl: String, ref: String): String {
        val target = ref.trim()
        if (target.startsWith("http://") || target.startsWith("https://")) return target
        return runCatching { java.net.URI(baseUrl).resolve(target).toString() }.getOrElse { target }
    }

    private fun fetchText(url: String, timeout: Int): String {
        val request = Request.Builder().url(url).header("User-Agent", UA).build()
        NbHttp.of(9, timeout.toLong(), 20).newCall(request).execute().use { response ->
            val body = response.body?.string() ?: throw IllegalStateException("响应为空")
            if (!response.isSuccessful) throw IllegalStateException("HTTP " + response.code + "：" + body.take(80))
            return body
        }
    }

    private fun fetchBytes(url: String, timeout: Int): ByteArray {
        val request = Request.Builder().url(url).header("User-Agent", UA).build()
        NbHttp.of(9, timeout.toLong(), 20).newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP " + response.code)
            return response.body?.bytes() ?: throw IllegalStateException("响应为空")
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(CHANNEL, "影视缓存", NotificationManager.IMPORTANCE_LOW).apply {
            description = "把在线播放的影片缓存到本机的进度"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun updateNotice(context: Context, slot: Slot) {
        if (slot.status == DONE || slot.status == FAILED || slot.status == CANCELED) {
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIFY_ID) }
            return
        }
        val total = slot.segments.coerceAtLeast(1)
        val percent = if (slot.segments > 0) ((slot.done * 100) / total) else 0
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_nb_vod)
            .setContentTitle("正在缓存 " + slot.name)
            .setContentText(slot.done.toString() + " / " + slot.segments + " 段 · 已存 " + io.nekohasekai.sagernet.nobody.core.NbFmt.size(slot.bytes))
            .setProgress(100, percent.coerceIn(0, 100), slot.segments == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFY_ID, builder.build()) }
    }

    private fun reason(error: Throwable): String {
        val message = error.message ?: ""
        val name = error.javaClass.simpleName
        return when {
            message.contains("ENOSPC", true) || message.contains("No space left", true) -> "本机存储空间不够，先清一点空间"
            message.contains("Unable to resolve host", true) || message.contains("UnknownHost") -> "域名解析失败，可能被网络拦截"
            message.contains("timeout", true) || name.contains("Timeout") -> "连接超时，源站太慢"
            name == "ConnectException" -> "连不上片源服务器"
            name == "SSLException" -> "证书校验失败"
            message.isNotEmpty() -> message.take(120)
            else -> name
        }
    }
}
