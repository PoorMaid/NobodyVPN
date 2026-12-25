package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object NbEgress {

    const val MODE_204 = "http://www.gstatic.com/generate_204"
    const val MODE_204_ALT = "http://connectivitycheck.platform.hicloud.com/generate_204"
    const val MODE_204_CN = "http://connect.rom.miui.com/generate_204"

    data class Result(
        val ok: Boolean,
        val ms: Long,
        val target: String,
        val detail: String,
    )

    private fun defaults(): List<String> {
        val custom = NbPrefs.egressUrl.trim()
        val list = ArrayList<String>(4)
        if (custom.isNotEmpty()) list.add(custom)
        list.add(MODE_204)
        list.add(MODE_204_ALT)
        list.add(MODE_204_CN)
        return list.distinct()
    }

    suspend fun check(
        timeoutMs: Int = NbPrefs.egressTimeoutMs,
        targets: List<String> = defaults(),
    ): Result = withContext(Dispatchers.IO) {
        var lastDetail = "无可用校验地址"
        var lastTarget = targets.firstOrNull() ?: MODE_204
        for (target in targets) {
            lastTarget = target
            val started = System.currentTimeMillis()
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(target).openConnection() as HttpURLConnection).apply {
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "NobodyVPN-egress/1")
                    setRequestProperty("Cache-Control", "no-cache")
                    setRequestProperty("Connection", "close")
                }
                val code = conn.responseCode
                val cost = System.currentTimeMillis() - started
                if (code in 200..399) {
                    return@withContext Result(true, cost, target, "HTTP " + code)
                }
                lastDetail = "HTTP " + code
            } catch (t: Throwable) {
                if (t is InterruptedException) throw t
                lastDetail = t.javaClass.simpleName + ": " + (t.message ?: "")
                Logs.w(t)
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        Result(false, 0L, lastTarget, lastDetail)
    }

    fun describe(result: Result): String {
        return if (result.ok) {
            "出口正常 · " + result.ms + "ms · " + short(result.target)
        } else {
            "出口不通 · " + result.detail + " · " + short(result.target)
        }
    }

    private fun short(url: String): String {
        return try {
            URL(url).host ?: url
        } catch (t: Throwable) {
            url
        }
    }

    fun line(): String {
        if (!NbPrefs.egressCheck) return "关闭"
        val custom = NbPrefs.egressUrl.trim()
        return "开启 · " + (if (custom.isEmpty()) "内置三地址轮询" else short(custom) + " 优先")
    }
}
