package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.fmt.trojan.TrojanBean
import io.nekohasekai.sagernet.fmt.v2ray.StandardV2RayBean
import io.nekohasekai.sagernet.group.RawUpdater
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.readableMessage

object NbParser {

    suspend fun parse(text: String): List<AbstractBean> {
        return try {
            RawUpdater.parseRaw(text) ?: emptyList()
        } catch (e: Throwable) {
            Logs.d("parse failed: ${e.readableMessage}")
            emptyList()
        }
    }

    fun key(bean: AbstractBean): String {
        val sb = StringBuilder()
        sb.append(bean.javaClass.simpleName).append("://")
        sb.append(bean.serverAddress).append(":").append(bean.serverPort)
        when (bean) {
            is StandardV2RayBean -> {
                if (!bean.uuid.isNullOrBlank()) sb.append("#").append(bean.uuid)
            }
            is TrojanBean -> {
                if (!bean.password.isNullOrBlank()) sb.append("#").append(bean.password)
            }
            is ShadowsocksBean -> {
                if (!bean.password.isNullOrBlank()) sb.append("#").append(bean.method).append("#").append(bean.password)
            }
            is HysteriaBean -> {
                if (!bean.authPayload.isNullOrBlank()) sb.append("#").append(bean.authPayload)
            }
            else -> {
                if (!bean.name.isNullOrBlank()) sb.append("#").append(bean.name)
            }
        }
        return sb.toString()
    }

    fun dedup(beans: List<AbstractBean>): List<AbstractBean> {
        val seen = HashSet<String>(beans.size)
        val out = ArrayList<AbstractBean>(beans.size)
        for (bean in beans) {
            val key = key(bean)
            if (seen.add(key)) out.add(bean)
        }
        return out
    }
}
