package io.nekohasekai.sagernet.nobody.browser

import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbToolNet
import io.nekohasekai.sagernet.nobody.ui.NbKit
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

class NbLanActivity : BrowserPageActivity() {

    override val pageTitle: String = "局域网互传"

    private var server: ServerSocket? = null
    private var running = false
    private var statusView: TextView? = null
    private var listHost: LinearLayout? = null
    private var urlView: TextView? = null

    private val port = 8899

    private val shareDir: File
        get() {
            val base = getExternalFilesDir(null) ?: filesDir
            val dir = File(base, "lan_share")
            if (!dir.exists()) dir.mkdirs()
            return dir
        }

    override fun onPageCreate() {
        section("局域网互传", "同一 Wi-Fi 下的电脑或手机用浏览器访问下方地址，即可上传与下载文件")
        val card = NbKit.card(pageBody)
        val status = TextView(this)
        status.text = "服务未启动"
        status.textSize = 14f
        status.setTextColor(NbPalette.textSecondary(this))
        card.addView(status)
        statusView = status
        val url = TextView(this)
        url.textSize = 15f
        url.setTextColor(NbPalette.accent(this))
        url.setTextIsSelectable(true)
        url.setPadding(0, dp(8), 0, 0)
        card.addView(url)
        urlView = url
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        val toggle = NbKit.solidButton(actions, "启动服务") { toggle() }
        val refresh = NbKit.button(actions, "刷新文件") { rebuildList() }
        val p1 = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f)
        p1.rightMargin = dp(8)
        actions.addView(toggle, p1)
        NbKit.attach(actions, refresh, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val addresses = NbToolNet.localAddressList()
        section("本机地址", if (addresses.isEmpty()) "没有检测到局域网地址，请确认已连接 Wi-Fi" else null)
        val addressCard = NbKit.card(pageBody)
        if (addresses.isEmpty()) {
            NbB.row(addressCard, "未检测到可用地址", "可连接热点后重试")
        } else {
            for (item in addresses) {
                NbB.row(addressCard, "http://" + item + ":" + port, "在电脑浏览器中打开此地址")
            }
        }
        section("已共享文件", "上传的文件保存在手机私有目录，删除后可释放空间")
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        pageBody.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        listHost = list
        rebuildList()
        hint("互传只在局域网内进行，不经过任何服务器；页面使用明文 HTTP，请只在可信任的网络中开启")
    }

    private fun rebuildList() {
        val host = listHost ?: return
        host.removeAllViews()
        val files = shareDir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (files.isEmpty()) {
            val empty = TextView(this)
            empty.text = "还没有文件，从电脑浏览器上传后会出现在这里"
            empty.textSize = 14f
            empty.setTextColor(NbPalette.textSecondary(this))
            empty.setPadding(dp(4), dp(12), dp(4), dp(12))
            host.addView(empty)
            return
        }
        for (file in files) {
            val card = NbKit.card(host)
            NbB.row(card, file.name, NbToolNet.formatBytes(file.length()) + " · " + android.text.format.DateFormat.format("MM-dd HH:mm", file.lastModified()), null) {
                NbUi.toast(this, "在电脑端打开共享地址即可下载该文件")
            }
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            val del = NbKit.button(row, "删除", true) {
                deleteFile(file)
            }
            val p = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            NbKit.attach(row, del, p)
            card.addView(row)
        }
    }

    private fun deleteFile(file: File) {
        io.nekohasekai.sagernet.nobody.NbSheet.showConfirm(this, "删除文件", file.name, "删除", "取消", danger = true) {
            if (file.delete()) {
                NbUi.toast(this, "已删除")
                rebuildList()
            } else {
                NbUi.toast(this, "删除失败：文件可能被占用")
            }
        }
    }

    private fun toggle() {
        if (running) stopServer() else startServer()
    }

    private fun startServer() {
        try {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(port))
            server = socket
            running = true
            statusView?.text = "服务运行中 · 端口 " + port
            statusView?.setTextColor(NbPalette.ok(this))
            val addresses = NbToolNet.localAddressList()
            urlView?.text = if (addresses.isEmpty()) "未检测到地址" else "http://" + addresses.first() + ":" + port
            NbTask.io {
                while (running) {
                    val client = try {
                        socket.accept()
                    } catch (e: Throwable) {
                        break
                    }
                    Thread {
                        try {
                            handle(client)
                        } catch (e: Throwable) {
                        } finally {
                            runCatching { client.close() }
                        }
                    }.start()
                }
            }
        } catch (e: Throwable) {
            running = false
            statusView?.text = "启动失败：" + (e.message ?: e.javaClass.simpleName)
            statusView?.setTextColor(NbPalette.danger(this))
        }
    }

    private fun stopServer() {
        running = false
        val socket = server
        server = null
        try {
            socket?.close()
        } catch (e: Throwable) {
        }
        statusView?.text = "服务已停止"
        statusView?.setTextColor(NbPalette.textSecondary(this))
        urlView?.text = ""
    }

    private fun handle(client: Socket) {
        client.soTimeout = 20000
        val input = client.getInputStream()
        val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
        val requestLine = reader.readLine() ?: return
        val parts = requestLine.split(" ")
        if (parts.size < 2) {
            respond(client.getOutputStream(), 400, "text/plain", "bad request".toByteArray())
            return
        }
        val method = parts[0]
        val path = parts[1]
        var contentLength = 0L
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            if (line.lowercase().startsWith("content-length:")) {
                contentLength = line.substring(line.indexOf(':') + 1).trim().toLongOrNull() ?: 0L
            }
        }
        when {
            method == "GET" && (path == "/" || path.startsWith("/index")) -> {
                respond(client.getOutputStream(), 200, "text/html; charset=utf-8", page().toByteArray(Charsets.UTF_8))
            }
            method == "GET" && path == "/list" -> {
                respond(client.getOutputStream(), 200, "application/json; charset=utf-8", listJson().toByteArray(Charsets.UTF_8))
            }
            method == "GET" && path.startsWith("/f/") -> {
                val name = decode(path.removePrefix("/f/"))
                val file = File(shareDir, name)
                if (!file.exists() || !file.canonicalPath.startsWith(shareDir.canonicalPath)) {
                    respond(client.getOutputStream(), 404, "text/plain; charset=utf-8", "文件不存在".toByteArray(Charsets.UTF_8))
                    return
                }
                client.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: " + file.length() + "\r\nContent-Disposition: attachment; filename=\"" + file.name + "\"\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                FileInputStream(file).use { stream ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        client.getOutputStream().write(buffer, 0, read)
                    }
                }
                client.getOutputStream().flush()
                rebuildOnUi()
            }
            method == "PUT" && path.startsWith("/upload") -> {
                val query = path.substringAfter("?", "")
                val name = decode(query.split("&").firstOrNull { it.startsWith("name=") }?.removePrefix("name=") ?: "upload.bin")
                val safeName = name.replace("/", "_").replace("\\", "_")
                val target = File(shareDir, safeName)
                var remaining = contentLength
                val output = java.io.FileOutputStream(target)
                val buffer = ByteArray(64 * 1024)
                while (remaining > 0) {
                    val want = minOf(remaining, buffer.size.toLong()).toInt()
                    val read = input.read(buffer, 0, want)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    remaining -= read
                }
                output.flush()
                output.close()
                respond(client.getOutputStream(), 200, "application/json; charset=utf-8", "{\"ok\":true}".toByteArray())
                rebuildOnUi()
            }
            method == "DELETE" && path.startsWith("/f/") -> {
                val name = decode(path.removePrefix("/f/"))
                val file = File(shareDir, name)
                val ok = file.exists() && file.delete()
                respond(client.getOutputStream(), 200, "application/json; charset=utf-8", ("{\"ok\":" + ok + "}").toByteArray())
                rebuildOnUi()
            }
            else -> respond(client.getOutputStream(), 404, "text/plain; charset=utf-8", "未找到".toByteArray(Charsets.UTF_8))
        }
    }

    private fun decode(text: String): String = try {
        URLDecoder.decode(text, "UTF-8")
    } catch (e: Throwable) {
        text
    }

    private fun rebuildOnUi() {
        NbUi.postAlive(this) { rebuildList() }
    }

    private fun respond(output: OutputStream, code: Int, type: String, body: ByteArray) {
        val header = "HTTP/1.1 " + code + " " + (if (code == 200) "OK" else "Error") +
            "\r\nContent-Type: " + type + "\r\nContent-Length: " + body.size + "\r\nConnection: close\r\n\r\n"
        output.write(header.toByteArray(Charsets.US_ASCII))
        output.write(body)
        output.flush()
    }

    private fun listJson(): String {
        val files = shareDir.listFiles() ?: return "[]"
        return files.joinToString(",", "[", "]") { file ->
            "{\"name\":\"" + file.name.replace("\"", "") + "\",\"size\":" + file.length() + ",\"time\":" + file.lastModified() + "}"
        }
    }

    private fun page(): String {
        val files = shareDir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        val builder = StringBuilder()
        builder.append("<!doctype html><html lang=\"zh\"><head><meta charset=\"utf-8\">")
        builder.append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
        builder.append("<title>蜥蜴工具箱 · 局域网互传</title><style>")
        builder.append("body{font-family:system-ui,sans-serif;margin:0;padding:24px;background:#0f1115;color:#e8eaed}")
        builder.append("h1{font-size:20px;margin:0 0 4px}p{color:#9aa0a6;font-size:13px;margin:0 0 20px}")
        builder.append(".card{background:#181b21;border:1px solid #262a33;border-radius:14px;padding:16px;margin-bottom:14px}")
        builder.append("input[type=file]{width:100%;color:#e8eaed}button{margin-top:12px;background:#3b82f6;color:#fff;border:0;border-radius:10px;padding:10px 18px;font-size:14px}")
        builder.append("a{color:#7ab7ff;text-decoration:none}.row{display:flex;justify-content:space-between;align-items:center;padding:10px 0;border-bottom:1px solid #22262e}")
        builder.append(".row:last-child{border-bottom:0}.size{color:#9aa0a6;font-size:12px}#msg{font-size:13px;color:#34d399;margin-top:10px}")
        builder.append("</style></head><body><h1>蜥蜴工具箱 · 局域网互传</h1>")
        builder.append("<p>同一 Wi-Fi 下可直接上传与下载，文件保存在手机本机</p>")
        builder.append("<div class=\"card\"><input id=\"f\" type=\"file\" multiple><button onclick=\"up()\">上传到手机</button><div id=\"msg\"></div></div>")
        builder.append("<div class=\"card\">")
        if (files.isEmpty()) {
            builder.append("<p>手机端还没有文件</p>")
        } else {
            for (file in files) {
                builder.append("<div class=\"row\"><a href=\"/f/").append(encode(file.name)).append("\">")
                    .append(file.name.replace("<", "&lt;")).append("</a><span class=\"size\">")
                    .append(NbToolNet.formatBytes(file.length())).append("</span></div>")
            }
        }
        builder.append("</div><script>")
        builder.append("async function up(){const f=document.getElementById('f').files;if(!f.length){document.getElementById('msg').textContent='请先选择文件';return}")
        builder.append("for(const file of f){document.getElementById('msg').textContent='正在上传 '+file.name;")
        builder.append("await fetch('/upload?name='+encodeURIComponent(file.name),{method:'PUT',body:file});}")
        builder.append("document.getElementById('msg').textContent='上传完成';setTimeout(()=>location.reload(),600)}")
        builder.append("</script></body></html>")
        return builder.toString()
    }

    private fun encode(name: String): String = try {
        java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")
    } catch (e: Throwable) {
        name
    }

    override fun onDestroy() {
        stopServer()
        super.onDestroy()
    }
}
