package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import io.nekohasekai.sagernet.nobody.core.NbErr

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

    @Volatile
    var last: Result? = null
        private set

    @Volatile
    var lastAt: Long = 0L
        private set

    fun reset() {
        last = null
        lastAt = 0L
    }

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
                    val ok = Result(true, cost, target, "HTTP " + code)
                    remember(ok)
                    return@withContext ok
                }
                lastDetail = "HTTP " + code
            } catch (t: Throwable) {
                if (t is InterruptedException) throw t
                lastDetail = t.javaClass.simpleName + ": " + NbErr.text(t)
                Logs.w(t)
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        val bad = Result(false, 0L, lastTarget, lastDetail)
        remember(bad)
        return@withContext bad
    }

    private fun remember(result: Result) {
        last = result
        lastAt = System.currentTimeMillis()
    }

    fun summary(): String {
        val r = last ?: return "未校验"
        val whenText = android.text.format.DateFormat.format("HH:mm", lastAt).toString()
        return if (r.ok) {
            "通 " + r.ms + "ms · " + whenText
        } else {
            "不通 · " + r.detail + " · " + whenText
        }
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
