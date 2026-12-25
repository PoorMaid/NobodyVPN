package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.readableMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import libcore.Libcore
import moe.matsuri.nb4a.utils.Util
import java.io.File

object NbFetcher {

    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"

    data class Result(
        val source: NbSource,
        val text: String?,
        val fromCache: Boolean,
        val error: String?,
    )

    private val cacheDir: File by lazy {
        File(app.filesDir, "nobody_sources").apply { if (!exists()) mkdirs() }
    }

    private fun cacheFile(id: String) = File(cacheDir, "$id.txt")

    fun cachedText(id: String): String? {
        val f = cacheFile(id)
        if (!f.exists()) return null
        if (System.currentTimeMillis() - f.lastModified() > NbConfig.SOURCE_CACHE_KEEP_MS) return null
        return try {
            f.readText()
        } catch (e: Exception) {
            null
        }
    }

    private fun saveCache(id: String, text: String) {
        try {
            cacheFile(id).writeText(text)
        } catch (e: Exception) {
            Logs.w(e)
        }
    }

    fun clearCache(id: String? = null) {
        try {
            if (id == null) cacheDir.listFiles()?.forEach { it.delete() } else cacheFile(id).delete()
        } catch (e: Exception) {
            Logs.w(e)
        }
    }

    fun mirrorsOf(url: String): List<String> {
        val out = ArrayList<String>(4)
        out.add(url)
        val raw = url.substringAfter("raw.githubusercontent.com/", "")
        if (raw.isNotEmpty()) {
            val segs = raw.split("/").filter { it.isNotBlank() }
            if (segs.size >= 4) {
                val owner = segs[0]
                val repo = segs[1]
                var index = 2
                var ref = segs[index]
                if (ref == "refs" && segs.size >= 5) {
                    ref = segs[3]
                    index = 4
                } else {
                    index = 3
                }
                val path = segs.drop(index).joinToString("/")
                if (path.isNotEmpty()) {
                    out.add("https://cdn.jsdelivr.net/gh/$owner/$repo@$ref/$path")
                }
            }
            out.add("https://ghproxy.net/$url")
            out.add("https://gh-proxy.com/$url")
        } else if (url.startsWith("https://github.com/")) {
            val rawUrl = githubBlobToRaw(url)
            if (rawUrl != null) {
                out.add(rawUrl)
                out.addAll(mirrorsOf(rawUrl).drop(1))
            }
        }
        return out.distinct()
    }

    private fun githubBlobToRaw(url: String): String? {
        val segs = url.removePrefix("https://github.com/").split("/").filter { it.isNotBlank() }
        if (segs.size < 5 || segs[2] != "blob") return null
        val owner = segs[0]
        val repo = segs[1]
        val ref = segs[3]
        val path = segs.drop(4).joinToString("/")
        return "https://raw.githubusercontent.com/$owner/$repo/$ref/$path"
    }

    private suspend fun fetchOnce(url: String, timeoutMs: Long): String? {
        return withTimeoutOrNull(timeoutMs.coerceIn(1_500L, NbConfig.FETCH_TIMEOUT_MS)) {
            withContext(Dispatchers.IO) {
                try {
                    val response = Libcore.newHttpClient().apply {
                        tryH3Direct()
                    }.newRequest().apply {
                        setURL(url)
                        setUserAgent(UA)
                    }.execute()
                    val body = Util.getStringBox(response.contentString)
                    if (body.isBlank()) null else body
                } catch (e: Throwable) {
                    Logs.d("fetch failed: $url ${e.readableMessage}")
                    null
                }
            }
        }
    }

    suspend fun fetch(source: NbSource, force: Boolean = false): Result {
        val cached = cachedText(source.id)
        if (!force && NbSources.isFresh(source.id) && cached != null) {
            return Result(source, cached, true, null)
        }
        if (!force && NbSources.inBackoff(source.id)) {
            if (cached != null) return Result(source, cached, true, "源冷却中，使用缓存")
            return Result(source, null, false, "源冷却中，请稍后再试")
        }
        var lastError = "未知错误"
        val deadline = System.currentTimeMillis() + NbConfig.FETCH_SOURCE_BUDGET_MS
        var tried = 0
        for (mirror in mirrorsOf(source.url)) {
            if (tried >= NbConfig.FETCH_MAX_MIRRORS) break
            val left = deadline - System.currentTimeMillis()
            if (left < 1_200L) {
                lastError = "等待超时，已跳过剩余镜像"
                break
            }
            tried++
            val body = fetchOnce(mirror, left)
            if (body != null) {
                saveCache(source.id, body)
                val count = try {
                    NbParser.parse(body).size
                } catch (e: Exception) {
                    0
                }
                NbSources.markFetchOk(source.id, count)
                return Result(source, body, mirror != source.url, null)
            }
            lastError = "拉取失败: " + mirror.substringAfter("//").take(60)
        }
        NbSources.markFetchFail(source.id, lastError)
        if (cached != null) return Result(source, cached, true, "$lastError，已用本地缓存")
        return Result(source, null, false, lastError)
    }
}
