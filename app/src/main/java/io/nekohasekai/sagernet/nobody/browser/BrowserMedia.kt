package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import io.nekohasekai.sagernet.nobody.core.NbErr

object BrowserDownload {

    fun enqueue(context: android.content.Context, url: String, mime: String?, userAgent: String = ""): String {
        val name = "nobody-" + System.currentTimeMillis() + "." + BrowserMedia.guessExtension(url, mime)
        val request = android.app.DownloadManager.Request(android.net.Uri.parse(url))
        request.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        request.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, name)
        if (userAgent.isNotBlank()) request.addRequestHeader("User-Agent", userAgent)
        val manager = context.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
        manager.enqueue(request)
        return name
    }

    fun isStream(url: String, mime: String?): Boolean =
        url.contains(".m3u8") || url.contains(".mpd") || mime?.contains("mpegurl") == true

    fun streamTarget(context: android.content.Context): java.io.File {
        val dir = context.getExternalFilesDir("downloads") ?: java.io.File(context.cacheDir, "downloads")
        if (!dir.exists()) dir.mkdirs()
        return java.io.File(dir, "nobody-video-" + System.currentTimeMillis() + ".ts")
    }
}

object BrowserVideoDownload {

    fun start(
        context: android.content.Context,
        url: String,
        mime: String?,
        userAgent: String = "",
        onNotice: (String) -> Unit,
    ) {
        if (BrowserDownload.isStream(url, mime)) {
            val target = BrowserDownload.streamTarget(context)
            onNotice("开始下载流媒体，完成后会提示")
            NbTask.launchHeavy {
                var lastTick = 0L
                val ok = runCatching {
                    BrowserMedia.downloadHls(url, target) { done, total ->
                        val now = System.currentTimeMillis()
                        if ((done == total || done % 10 == 0) && now - lastTick > 1500L) {
                            lastTick = now
                            NbUi.post { onNotice("下载中 " + done + "/" + total) }
                        }
                    }
                }.getOrDefault(false)
                NbUi.post {
                    if (ok) onNotice("已保存：" + target.absolutePath)
                    else {
                        runCatching { target.delete() }
                        onNotice("这个流媒体地址取不到分片，请改用网页自带的下载按钮")
                    }
                }
            }
            return
        }
        runCatching {
            onNotice("已加入下载：" + BrowserDownload.enqueue(context, url, mime, userAgent))
        }.onFailure { onNotice("下载失败：" + NbErr.text(it)) }
    }
}

object BrowserMedia {

    val speeds = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f)

    fun speedLabel(value: Float): String = if (value == value.toInt().toFloat()) value.toInt().toString() + "×" else value.toString() + "×"

    fun enhanceScript(): String = """
        (function(){
          var rate=${BrowserStore.videoSpeed};
          var vs=document.querySelectorAll('video');
          for(var i=0;i<vs.length;i++){
            var v=vs[i];
            try{
              v.setAttribute('playsinline','');
              v.setAttribute('webkit-playsinline','');
              v.controls=true;
              v.style.maxWidth='100%';
              v.style.background='#000';
              if(rate>0){v.playbackRate=rate;}
            }catch(e){}
          }
          if(!window.__nb_video_hook){
            window.__nb_video_hook=true;
            document.addEventListener('play',function(e){
              var t=e.target;
              if(t&&t.tagName==='VIDEO'&&${BrowserStore.videoSpeed}>0){try{t.playbackRate=${BrowserStore.videoSpeed};}catch(err){}}
            },true);
          }
          return vs.length;
        })()
    """.trimIndent()

    fun speedScript(rate: Float): String = """
        (function(){
          var vs=document.querySelectorAll('video');
          for(var i=0;i<vs.length;i++){try{vs[i].playbackRate=$rate;}catch(e){}}
          return vs.length;
        })()
    """.trimIndent()

    fun probeScript(): String = """
        (function(){
          var vs=document.querySelectorAll('video');
          var best=null;
          for(var i=0;i<vs.length;i++){var v=vs[i];if(!best||(!v.paused&&best.paused))best=v;}
          if(!best)return 'none';
          return Math.round(best.videoWidth||0)+'x'+Math.round(best.videoHeight||0)+'|'+(best.paused?'0':'1');
        })()
    """.trimIndent()

    fun fetchText(url: String, timeout: Int = 15000): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = timeout
        connection.readTimeout = timeout
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) NobodyVPN-Browser")
        return try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            runCatching { connection.disconnect() }
        }
    }

    private fun resolve(base: String, link: String): String {
        if (link.startsWith("http")) return link
        return runCatching { URL(URL(base), link).toString() }.getOrElse { link }
    }

    fun downloadHls(url: String, target: File, onProgress: (Int, Int) -> Unit): Boolean {
        var playlist = fetchText(url)
        if (!playlist.contains("#EXTM3U")) return false
        if (playlist.contains("#EXT-X-STREAM-INF")) {
            val variant = playlist.lines().map { it.trim() }
                .firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return false
            return downloadHls(resolve(url, variant), target, onProgress)
        }
        val segments = playlist.lines().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
        if (segments.isEmpty()) return false
        target.parentFile?.mkdirs()
        var done = 0
        target.outputStream().buffered().use { output ->
            for (segment in segments) {
                val absolute = resolve(url, segment)
                val connection = URL(absolute).openConnection() as HttpURLConnection
                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) NobodyVPN-Browser")
                try {
                    connection.inputStream.use { input -> input.copyTo(output, 64 * 1024) }
                } finally {
                    runCatching { connection.disconnect() }
                }
                done++
                onProgress(done, segments.size)
            }
        }
        return done > 0
    }

    fun guessExtension(url: String, mime: String?): String {
        val clean = url.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('.', "").lowercase()
        if (ext.isNotBlank() && ext.length <= 5) return ext
        return when {
            mime?.contains("mp4") == true -> "mp4"
            mime?.contains("mpegurl") == true -> "m3u8"
            mime?.contains("webm") == true -> "webm"
            else -> "mp4"
        }
    }
}