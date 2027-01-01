package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

object NbCatImages {

    private const val PREFS = "nb_cat"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun known(context: Context, name: String): String = prefs(context).getString("img_" + name, "") ?: ""

    fun remember(context: Context, name: String, url: String) {
        prefs(context).edit().putString("img_" + name, url).apply()
    }

    fun forget(context: Context, name: String) {
        prefs(context).edit().remove("img_" + name).apply()
    }

    fun count(context: Context): Int {
        val all = prefs(context).all
        var total = 0
        for (key in all.keys) {
            if (key.startsWith("img_")) total++
        }
        return total
    }

    fun clear(context: Context) {
        val editor = prefs(context)
        val edit = editor.edit()
        for (key in editor.all.keys) {
            if (key.startsWith("img_")) edit.remove(key)
        }
        edit.apply()
    }

    fun reasonOf(error: Throwable): String = when (error) {
        is UnknownHostException -> "域名解析失败，可能没有联网或被拦截"
        is SocketTimeoutException -> "连接超时，图库没有在限定时间内回应"
        is SSLException -> "证书校验失败，连不上图库"
        is IOException -> error.message?.take(40)?.takeIf { it.isNotBlank() }?.let { "网络读取失败：" + it } ?: "网络读取失败"
        else -> error.javaClass.simpleName + "：" + (error.message ?: "没有给出原因")
    }

    private fun readText(url: String, timeout: Int = 9000): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = timeout
        connection.readTimeout = timeout
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) NobodyVPN")
        connection.setRequestProperty("Accept", "application/json")
        return try {
            val code = connection.responseCode
            if (code != 200) throw IOException("图库返回 " + code)
            val stream = connection.inputStream
            stream.bufferedReader().use { reader ->
                val builder = StringBuilder()
                val buffer = CharArray(2048)
                while (builder.length < 20000) {
                    val size = reader.read(buffer)
                    if (size <= 0) break
                    builder.append(buffer, 0, size)
                }
                builder.toString()
            }
        } finally {
            runCatching { connection.disconnect() }
        }
    }

    class Result(val url: String, val reason: String)

    fun fetch(breed: CatBreed): Result {
        var last = "至少有一条渠道不可用"
        for (source in NbCat.imageSources(breed)) {
            var text = ""
            var failed = ""
            try {
                text = readText(source.url)
            } catch (error: Throwable) {
                failed = reasonOf(error)
            }
            if (failed.isNotEmpty()) {
                last = source.name + "：" + failed
                continue
            }
            if (text.isEmpty()) {
                last = source.name + "：没有返回内容"
                continue
            }
            val url = NbCat.pickImage(text)
            if (url.isBlank()) {
                last = source.name + "：返回内容里没有图片地址"
                continue
            }
            return Result(url, "")
        }
        return Result("", last)
    }
}
