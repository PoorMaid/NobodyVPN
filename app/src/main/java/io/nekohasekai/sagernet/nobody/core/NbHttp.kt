package io.nekohasekai.sagernet.nobody.core

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object NbHttp {

    private val base = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 4, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val lock = Any()

    private val cache = ConcurrentHashMap<String, OkHttpClient>()

    fun of(connectSec: Long, readSec: Long, writeSec: Long = 30L): OkHttpClient {
        val key = connectSec.toString() + "/" + readSec + "/" + writeSec
        cache[key]?.let { return it }
        synchronized(lock) {
            cache[key]?.let { return it }
            val client = base.newBuilder()
                .connectTimeout(connectSec, TimeUnit.SECONDS)
                .readTimeout(readSec, TimeUnit.SECONDS)
                .writeTimeout(writeSec, TimeUnit.SECONDS)
                .build()
            cache[key] = client
            return client
        }
    }

    val text: OkHttpClient get() = of(8, 8, 15)

    val icon: OkHttpClient get() = of(6, 6, 8)

    val api: OkHttpClient get() = of(20, 90, 30)

    val download: OkHttpClient get() = of(15, 30, 30)

    val plain: OkHttpClient get() = of(12, 12, 20)

    fun describe(): String = "共享连接池 8 条 · 派生 " + cache.size + " 组超时"
}