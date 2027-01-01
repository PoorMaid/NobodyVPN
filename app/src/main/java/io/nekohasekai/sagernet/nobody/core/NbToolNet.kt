package io.nekohasekai.sagernet.nobody.core

import com.google.gson.JsonParser
import okhttp3.Request
import java.net.InetAddress
import java.util.Locale

object NbToolNet {

    private fun get(url: String, timeout: Int = 12): String {
        val client = NbHttp.of(timeout.toLong(), timeout.toLong(), timeout.toLong())
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "NobodyVPN-Toolkit")
            .header("Accept", "application/json,text/plain,*/*")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalArgumentException("请求失败：HTTP " + response.code + "（" + url + "）")
            val body = response.body ?: throw IllegalArgumentException("服务器没有返回内容")
            val text = body.string()
            if (text.isBlank()) throw IllegalArgumentException("服务器返回了空内容")
            return text
        }
    }

    fun rate(amount: Double, from: String, to: String): String {
        if (amount <= 0) throw IllegalArgumentException("金额必须大于 0")
        if (from == to) {
            return "换算结果：" + NbToolCalc.format(amount) + " " + to + "\n源与目标相同，无需换算"
        }
        val errors = ArrayList<String>()
        var result: Double? = null
        try {
            val json = JsonParser().parse(get("https://api.frankfurter.app/latest?from=" + from + "&to=" + to)).asJsonObject
            val rates = json.getAsJsonObject("rates")
            if (rates.has(to)) result = rates.get(to).asDouble
            else errors.add("frankfurter 不支持该货币对")
        } catch (e: Throwable) {
            errors.add("frankfurter：" + (e.message ?: e.javaClass.simpleName).take(80))
        }
        if (result == null) {
            try {
                val json = JsonParser().parse(get("https://open.er-api.com/v6/latest/" + from)).asJsonObject
                val rates = json.getAsJsonObject("rates")
                if (rates.has(to)) result = rates.get(to).asDouble
                else errors.add("er-api 不支持该货币对")
            } catch (e: Throwable) {
                errors.add("er-api：" + (e.message ?: e.javaClass.simpleName).take(80))
            }
        }
        val rate = result ?: throw IllegalArgumentException("汇率获取失败，请检查网络后重试。\n" + errors.joinToString("\n"))
        val sb = StringBuilder()
        sb.appendLine("换算结果：" + NbToolCalc.format(amount * rate) + " " + to)
        sb.appendLine("原始金额：" + NbToolCalc.format(amount) + " " + from)
        sb.appendLine("参考汇率：1 " + from + " = " + NbToolCalc.format(rate) + " " + to)
        sb.appendLine("反向汇率：1 " + to + " = " + NbToolCalc.format(1.0 / rate) + " " + from)
        sb.append("来源：公开汇率接口，仅供参考，实际以银行牌价为准")
        return sb.toString()
    }

    fun ip(host: String): String {
        val sb = StringBuilder()
        if (host.isNotBlank()) {
            try {
                val addresses = InetAddress.getAllByName(host)
                sb.appendLine("域名解析：" + host)
                for (address in addresses) {
                    sb.appendLine("  " + address.hostAddress + (if (address is java.net.Inet6Address) "（IPv6）" else "（IPv4）"))
                }
            } catch (e: Throwable) {
                sb.appendLine("域名解析失败：" + (e.message ?: "无法连接 DNS").take(80))
            }
            sb.appendLine("")
        }
        val errors = ArrayList<String>()
        var done = false
        try {
            val text = get("http://ip-api.com/json/?lang=zh-CN&fields=status,country,regionName,city,isp,org,as,query,timezone")
            val json = JsonParser().parse(text).asJsonObject
            val status = if (json.has("status")) json.get("status").asString else "fail"
            if (status == "success") {
                sb.appendLine("公网 IP：" + json.get("query").asString)
                sb.appendLine("归属地：" + json.get("country").asString + " " + json.get("regionName").asString + " " + json.get("city").asString)
                if (json.has("isp")) sb.appendLine("运营商：" + json.get("isp").asString)
                if (json.has("as")) sb.appendLine("自治域：" + json.get("as").asString)
                if (json.has("timezone")) sb.appendLine("时区：" + json.get("timezone").asString)
                done = true
            } else {
                errors.add("ip-api 返回失败状态")
            }
        } catch (e: Throwable) {
            errors.add("ip-api：" + (e.message ?: e.javaClass.simpleName).take(80))
        }
        if (!done) {
            try {
                val text = get("https://api.ipify.org?format=json")
                val json = JsonParser().parse(text).asJsonObject
                sb.appendLine("公网 IP：" + json.get("ip").asString)
                sb.appendLine("归属地：接口未返回，可稍后重试")
                done = true
            } catch (e: Throwable) {
                errors.add("ipify：" + (e.message ?: e.javaClass.simpleName).take(80))
            }
        }
        if (!done) {
            throw IllegalArgumentException("公网 IP 获取失败，请检查网络。\n" + errors.joinToString("\n"))
        }
        sb.appendLine("")
        sb.append("说明：查询结果来自第三方公开接口，归属地仅供参考")
        return sb.toString()
    }

    fun localAddresses(): String {
        val sb = StringBuilder()
        try {
            val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val item = interfaces.nextElement()
                if (!item.isUp || item.isLoopback) continue
                for (address in item.inetAddresses) {
                    if (address.isLoopbackAddress) continue
                    val host = address.hostAddress ?: continue
                    if (host.contains(':')) continue
                    sb.appendLine(item.name + "：" + host)
                }
            }
        } catch (e: Throwable) {
            return "读取网卡失败：" + (e.message ?: "")
        }
        val text = sb.toString().trim()
        if (text.isEmpty()) return "当前没有可用的局域网地址，请检查是否已连接 Wi-Fi"
        return text
    }

    fun localAddressList(): List<String> {
        val result = ArrayList<String>()
        try {
            val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val item = interfaces.nextElement()
                if (!item.isUp || item.isLoopback) continue
                for (address in item.inetAddresses) {
                    if (address.isLoopbackAddress) continue
                    val host = address.hostAddress ?: continue
                    if (host.contains(':')) continue
                    if (!result.contains(host)) result.add(host)
                }
            }
        } catch (e: Throwable) {
            return result
        }
        return result
    }

    fun formatBytes(bytes: Long): String = when {
        bytes >= 1073741824L -> String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
        bytes >= 1048576L -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
        bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> bytes.toString() + " B"
    }
}
