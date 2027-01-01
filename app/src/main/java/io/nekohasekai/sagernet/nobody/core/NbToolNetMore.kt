package io.nekohasekai.sagernet.nobody.core

import okhttp3.Request
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

object NbToolNetMore {

    fun ping(host: String, port: String): String {
        val target = host.trim()
        if (target.isEmpty()) throw IllegalArgumentException("请填域名或 IP")
        val portNumber = port.trim().toIntOrNull() ?: 443
        if (portNumber !in 1..65535) throw IllegalArgumentException("端口应在 1 到 65535")
        val builder = StringBuilder()
        val startedResolve = System.currentTimeMillis()
        val addresses = runCatching { InetAddress.getAllByName(target) }.getOrElse {
            throw IllegalStateException("域名解析失败：" + (it.message ?: "无法解析"))
        }
        val resolveCost = System.currentTimeMillis() - startedResolve
        builder.append("目标　").append(target).append(':').append(portNumber).append('\n')
        builder.append("解析耗时　").append(resolveCost).append(" 毫秒\n")
        builder.append("解析结果\n")
        for (address in addresses.take(4)) {
            builder.append("　").append(address.hostAddress).append('\n')
        }
        builder.append("\n连接测试\n")
        var success = 0
        var totalCost = 0L
        for (index in 1..3) {
            val begin = System.currentTimeMillis()
            val ok = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(addresses.first(), portNumber), 5000)
                    true
                }
            }.getOrDefault(false)
            val cost = System.currentTimeMillis() - begin
            if (ok) {
                success += 1
                totalCost += cost
                builder.append("第 ").append(index).append(" 次　成功　").append(cost).append(" 毫秒\n")
            } else {
                builder.append("第 ").append(index).append(" 次　失败　").append(cost).append(" 毫秒（超时或被拒绝）\n")
            }
        }
        if (success > 0) {
            builder.append("\n成功率 ").append(success * 100 / 3).append("%　平均 ").append(totalCost / success).append(" 毫秒")
        } else {
            builder.append("\n三次都连不上：端口可能没开、被防火墙拦住，或者网络本身不通")
        }
        return builder.toString()
    }

    fun dns(host: String, mode: String): String {
        val target = host.trim()
        if (target.isEmpty()) throw IllegalArgumentException("请填域名或 IP")
        val builder = StringBuilder()
        if (mode == "反查") {
            val address = runCatching { InetAddress.getByName(target) }.getOrElse {
                throw IllegalStateException("无法解析该地址：" + (it.message ?: "格式不正确"))
            }
            val name = runCatching { address.canonicalHostName }.getOrNull() ?: address.hostName
            builder.append("地址　").append(address.hostAddress).append('\n')
            builder.append("反查结果　").append(name).append('\n')
            builder.append("\n反查结果依赖运营商 DNS 是否配置了 PTR 记录")
            return builder.toString()
        }
        val started = System.currentTimeMillis()
        val addresses = runCatching { InetAddress.getAllByName(target) }.getOrElse {
            throw IllegalStateException("解析失败：" + (it.message ?: "域名不存在或网络不可用"))
        }
        val cost = System.currentTimeMillis() - started
        builder.append("域名　").append(target).append('\n')
        builder.append("耗时　").append(cost).append(" 毫秒\n\n")
        val v4 = ArrayList<String>()
        val v6 = ArrayList<String>()
        for (address in addresses) {
            val text = address.hostAddress ?: continue
            if (text.contains(':')) v6.add(text) else v4.add(text)
        }
        builder.append("IPv4（").append(v4.size).append(" 条）\n")
        if (v4.isEmpty()) builder.append("　没有\n") else for (item in v4) builder.append("　").append(item).append('\n')
        builder.append("\nIPv6（").append(v6.size).append(" 条）\n")
        if (v6.isEmpty()) builder.append("　没有\n") else for (item in v6.take(6)) builder.append("　").append(item).append('\n')
        builder.append("\n由系统解析器返回，结果受本机 DNS 与缓存影响")
        return builder.toString()
    }

    fun http(url: String, method: String): String {
        val target = url.trim()
        if (!target.startsWith("http://") && !target.startsWith("https://")) throw IllegalArgumentException("地址请以 http:// 或 https:// 开头")
        val builder = Request.Builder().url(target).header("User-Agent", NbWebHost.UA)
        val request = if (method == "HEAD") builder.head().build() else builder.get().build()
        val started = System.currentTimeMillis()
        NbHttp.plain.newCall(request).execute().use { response ->
            val cost = System.currentTimeMillis() - started
            val body = if (method == "HEAD") "" else (response.body?.string() ?: "")
            val out = StringBuilder()
            out.append("状态　").append(response.code).append(' ').append(response.message).append('\n')
            out.append("耗时　").append(cost).append(" 毫秒\n")
            out.append("协议　").append(response.protocol.name).append('\n')
            out.append("体积　").append(NbToolNet.formatBytes(body.toByteArray().size.toLong())).append('\n')
            out.append("地址　").append(response.request.url).append("\n\n")
            out.append("响应头\n")
            for ((name, value) in response.headers) {
                out.append("　").append(name).append(": ").append(value).append('\n')
            }
            if (body.isNotBlank()) {
                out.append("\n正文前 1200 字\n")
                out.append(body.take(1200))
            }
            return out.toString()
        }
    }

    fun speed(sizeMb: String): String {
        val size = sizeMb.trim().toIntOrNull() ?: 10
        if (size !in 1..50) throw IllegalArgumentException("测试体积请填 1 到 50 MB")
        val bytes = size * 1024L * 1024L
        val url = "https://speed.cloudflare.com/__down?bytes=" + bytes
        val request = Request.Builder().url(url).header("User-Agent", NbWebHost.UA).build()
        val started = System.currentTimeMillis()
        var received = 0L
        val samples = ArrayList<Double>()
        NbHttp.download.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("测速节点返回 HTTP " + response.code)
            val stream = response.body?.byteStream() ?: throw IllegalStateException("测速节点没有返回内容")
            val buffer = ByteArray(64 * 1024)
            var lastMark = started
            var lastBytes = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                received += read
                val now = System.currentTimeMillis()
                if (now - lastMark >= 500) {
                    val speed = (received - lastBytes) * 8.0 / ((now - lastMark) / 1000.0) / 1_000_000
                    samples.add(speed)
                    lastMark = now
                    lastBytes = received
                }
                if (received >= bytes) break
            }
        }
        val cost = System.currentTimeMillis() - started
        val average = if (cost > 0) received * 8.0 / (cost / 1000.0) / 1_000_000 else 0.0
        val peak = samples.maxOrNull() ?: average
        val low = samples.minOrNull() ?: average
        return buildString {
            append("测试体积　").append(NbToolNet.formatBytes(received)).append('\n')
            append("总耗时　").append(cost).append(" 毫秒\n")
            append("平均速率　").append(String.format("%.2f", average)).append(" Mbps\n")
            append("峰值速率　").append(String.format("%.2f", peak)).append(" Mbps\n")
            append("最低速率　").append(String.format("%.2f", low)).append(" Mbps\n")
            append("采样次数　").append(samples.size).append("\n\n")
            append("节点：Cloudflare 测速端点，结果受当前线路与代理影响，只作参考")
        }
    }
}
