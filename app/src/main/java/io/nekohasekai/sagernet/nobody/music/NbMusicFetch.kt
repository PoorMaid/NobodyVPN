package io.nekohasekai.sagernet.nobody.music

import android.content.Context
import android.os.Environment
import io.nekohasekai.sagernet.nobody.core.NbHttp
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

object NbMusicFetch {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    private val running = ConcurrentHashMap<String, Boolean>()

    fun folder(context: Context): File {
        val public = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "NobodyVPN")
        if (ready(public)) return public
        val own = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "下载")
        return if (ready(own)) own else own
    }

    fun busy(key: String): Boolean = running.containsKey(key)

    fun cancel(key: String) {
        running.remove(key)
    }

    private fun ready(dir: File): Boolean {
        if (!dir.exists() && !dir.mkdirs()) return false
        return dir.canWrite()
    }

    suspend fun download(
        context: Context,
        song: NbMusic.Song,
        onProgress: (Long, Long) -> Unit,
    ): Pair<File?, String> {
        if (running.containsKey(song.key)) return null to "这首正在下载"
        val play = NbMusic.resolveBest(song)
        if (!play.ok) return null to play.error.ifBlank { "这首取不到音频地址" }
        if (play.path.isNotBlank()) return null to "这首本身就是本地文件，不需要再下载"
        val url = play.url
        if (url.isBlank()) return null to "这首取不到音频地址"
        running[song.key] = true
        try {
            val builder = Request.Builder().url(url).header("User-Agent", UA)
            if (url.contains("126.net") || url.contains("163.com")) {
                builder.header("Referer", "https://music.163.com/")
            }
            val response = NbHttp.download.newCall(builder.build()).execute()
            response.use { reply ->
                if (!reply.isSuccessful) return null to ("下载失败：HTTP " + reply.code)
                val mime = reply.header("Content-Type").orEmpty().lowercase()
                if (mime.contains("text/html") || mime.contains("json") || mime.contains("xml")) {
                    return null to "接口这次没有返回音频，换一首或换源再试"
                }
                val total = reply.body?.contentLength() ?: -1L
                if (total in 1..2047) return null to "返回内容太小，不是完整音频"
                val name = fileName(song, url, mime)
                val dir = folder(context)
                val target = unique(dir, name)
                val body = reply.body ?: return null to "没有返回内容"
                var received = 0L
                var mark = 0L
                FileOutputStream(target).use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (!running.containsKey(song.key)) {
                                output.close()
                                target.delete()
                                return null to "已取消下载"
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            received += read
                            val now = System.currentTimeMillis()
                            if (now - mark > 320L) {
                                mark = now
                                onProgress(received, total)
                            }
                        }
                    }
                }
                if (received <= 0L) {
                    target.delete()
                    return null to "没有收到音频数据"
                }
                onProgress(received, if (total > 0) total else received)
                saveLyric(dir, target, song)
                return target to ("已保存到 " + target.absolutePath)
            }
        } catch (error: Throwable) {
            return null to (error.message ?: error.javaClass.simpleName)
        } finally {
            running.remove(song.key)
        }
    }

    private fun saveLyric(dir: File, audio: File, song: NbMusic.Song) {
        runCatching {
            val lyric = NbMusic.lyric(song)
            val lines = lyric.first
            if (lines.isEmpty()) return
            val builder = StringBuilder()
            for (line in lines) {
                builder.append("[").append(stamp(line.timeMs)).append("]").append(line.text).append("\n")
            }
            val lrc = File(dir, audio.nameWithoutExtension + ".lrc")
            lrc.writeText(builder.toString(), Charsets.UTF_8)
        }
    }

    private fun stamp(ms: Long): String {
        val total = ms.coerceAtLeast(0L)
        val minute = total / 60000
        val second = (total % 60000) / 1000
        val cent = (total % 1000) / 10
        return two(minute) + ":" + two(second) + "." + two(cent)
    }

    private fun two(value: Long): String = if (value < 10) "0" + value else value.toString()

    private fun unique(dir: File, name: String): File {
        val base = File(dir, name)
        if (!base.exists()) return base
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val tail = if (dot > 0) name.substring(dot) else ""
        var index = 2
        while (index < 500) {
            val next = File(dir, stem + " (" + index + ")" + tail)
            if (!next.exists()) return next
            index++
        }
        return File(dir, System.currentTimeMillis().toString() + tail)
    }

    private fun fileName(song: NbMusic.Song, url: String, mime: String): String {
        val base = buildString {
            append(clean(song.name))
            if (song.artist.isNotBlank()) {
                append(" - ")
                append(clean(song.artist))
            }
        }.ifBlank { "music-" + System.currentTimeMillis() }
        return base + extension(url, mime)
    }

    private fun clean(text: String): String {
        val builder = StringBuilder()
        for (ch in text) {
            when {
                ch == '/' || ch == '\\' || ch == ':' || ch == '*' || ch == '?' || ch == '"' ||
                    ch == '<' || ch == '>' || ch == '|' || ch == '\n' || ch == '\r' || ch == '\t' -> builder.append(' ')
                else -> builder.append(ch)
            }
        }
        return builder.toString().trim().take(80)
    }

    private fun extension(url: String, mime: String): String {
        val path = url.substringBefore('?').lowercase()
        for (ext in listOf("mp3", "flac", "m4a", "aac", "ogg", "wav")) {
            if (path.endsWith("." + ext)) return "." + ext
        }
        return when {
            mime.contains("flac") -> ".flac"
            mime.contains("mp4") || mime.contains("m4a") || mime.contains("aac") -> ".m4a"
            mime.contains("ogg") -> ".ogg"
            mime.contains("wav") -> ".wav"
            else -> ".mp3"
        }
    }
}
