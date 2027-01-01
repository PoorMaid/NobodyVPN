package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserDefaults

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.graphics.Typeface
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbHttp
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

class BrowserCertificateActivity : BrowserPageActivity() {

    override val pageTitle: String = "网站证书"

    private val hostState = ArrayList<android.widget.LinearLayout>()

    override fun onPageCreate() {
        val url = BrowserStore.lastVisit.ifBlank { "https://www.bing.com" }
        val host = BrowserIcons.host(url)
        section("当前站点", if (host.isBlank()) url else host)
        val box = card()
        val state = TextView(this)
        state.text = "正在读取证书…"
        state.textSize = 13f
        state.setTextColor(NbPalette.textSecondary(this))
        box.addView(state)
        load(host, state, box)
        hint("指纹用于确认站点身份，与官方公布值不一致时请勿输入敏感信息。")
    }

    private fun load(host: String, state: TextView, box: android.widget.LinearLayout) {
        if (host.isBlank()) {
            state.text = "当前没有可检查的站点"
            return
        }
        NbTask.io {
            val result = runCatching {
                val client = NbHttp.plain
                val request = Request.Builder()
                    .url("https://" + host)
                    .head()
                    .header("User-Agent", BrowserDefaults.FALLBACK_UA)
                    .build()
                client.newCall(request).execute().use { response ->
                    response.handshake?.peerCertificates?.firstOrNull() as? X509Certificate
                }
            }.getOrNull()
            NbUi.post {
                if (!NbUi.alive(this@BrowserCertificateActivity)) return@post
                if (result == null) {
                    state.text = "未能读取证书，站点可能未启用 HTTPS 或网络不可达"
                    state.setTextColor(NbPalette.danger(this@BrowserCertificateActivity))
                    return@post
                }
                state.text = "证书有效，链路加密正常"
                state.setTextColor(NbPalette.textPrimary(this@BrowserCertificateActivity))
                fill(result, box)
            }
        }
    }

    private fun fill(cert: X509Certificate, box: android.widget.LinearLayout) {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val days = runCatching {
            ((cert.notAfter.time - System.currentTimeMillis()) / 86400000L)
        }.getOrDefault(0L)
        addRow(box, "主体", cert.subjectDN.name)
        addRow(box, "颁发者", cert.issuerDN.name)
        addRow(box, "有效期", format.format(cert.notBefore) + " 至 " + format.format(cert.notAfter))
        addRow(box, "剩余天数", if (days > 0) days.toString() + " 天" else "已过期")
        addRow(box, "签名算法", cert.sigAlgName)
        addRow(box, "公钥算法", cert.publicKey.algorithm)
        val sha256 = runCatching {
            MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                .joinToString(":") { String.format("%02X", it) }
        }.getOrDefault("")
        addRow(box, "SHA-256 指纹", sha256)
        if (sha256.isNotBlank()) {
            row("复制指纹", "粘贴到证书校验工具里比对") {
                val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("sha256", sha256))
                hint("指纹已复制")
            }
        }
    }

    private fun addRow(parent: android.widget.LinearLayout, title: String, value: String) {
        val label = TextView(this)
        label.text = title
        label.textSize = 11.5f
        label.setTextColor(NbPalette.textSecondary(this))
        label.setPadding(0, dp(8), 0, 0)
        parent.addView(label)
        val text = TextView(this)
        text.text = value
        text.textSize = 12.5f
        text.typeface = Typeface.MONOSPACE
        text.setTextColor(NbPalette.textPrimary(this))
        text.setTextIsSelectable(true)
        parent.addView(text)
        hostState.add(parent)
    }
}