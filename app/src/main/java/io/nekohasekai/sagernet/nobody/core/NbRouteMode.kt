package io.nekohasekai.sagernet.nobody.core

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import moe.matsuri.nb4a.utils.JavaUtil.gson

object NbRouteMode {

    const val RULE = 0
    const val GLOBAL = 1
    const val DIRECT = 2
    const val APP_ONLY = 3

    private const val TAG_PROXY = "proxy"
    private const val TAG_DIRECT = "direct"

    fun sanitize(mode: Int): Int = when (mode) {
        GLOBAL, DIRECT, APP_ONLY -> mode
        else -> RULE
    }

    fun isActive(): Boolean = sanitize(NbPrefs.routeMode) != RULE

    fun label(mode: Int): String = when (sanitize(mode)) {
        GLOBAL -> "全局代理"
        DIRECT -> "直连"
        APP_ONLY -> "仅本软件"
        else -> "规则分流"
    }

    private fun appPackages(): List<String> = runCatching {
        listOf(io.nekohasekai.sagernet.SagerNet.application.packageName)
    }.getOrElse { listOf("com.nobodyvpn.tyxyfree") }

    private fun mustKeep(rule: JsonObject): Boolean {
        val action = rule.get("action")?.takeIf { it.isJsonPrimitive }?.asString
        if (action == "hijack-dns") return true
        val protocol = rule.getAsJsonArray("protocol")?.mapNotNull {
            if (it.isJsonPrimitive) it.asString else null
        }
        if (protocol != null && protocol.contains("dns")) return true
        val port = rule.getAsJsonArray("port")?.mapNotNull {
            if (it.isJsonPrimitive) it.asInt else null
        }
        if (port != null && port.contains(53)) return true
        if (action == "reject") {
            val cidr = rule.getAsJsonArray("ip_cidr")?.mapNotNull {
                if (it.isJsonPrimitive) it.asString else null
            }
            if (cidr != null && cidr.any { it.startsWith("224.") || it.startsWith("ff00") }) return true
        }
        return false
    }

    private fun outboundTags(root: JsonObject): Set<String> = runCatching {
        root.getAsJsonArray("outbounds")?.mapNotNull { element ->
            if (element.isJsonObject) element.asJsonObject.get("tag")?.takeIf { it.isJsonPrimitive }?.asString else null
        }?.toSet() ?: emptySet()
    }.getOrElse { emptySet() }

    private fun pickTag(tags: Set<String>, vararg candidates: String): String? =
        candidates.firstOrNull { tags.contains(it) }

    private fun dnsTags(root: JsonObject): Set<String> = runCatching {
        root.getAsJsonObject("dns")?.getAsJsonArray("servers")?.mapNotNull { element ->
            if (element.isJsonObject) element.asJsonObject.get("tag")?.takeIf { it.isJsonPrimitive }?.asString else null
        }?.toSet() ?: emptySet()
    }.getOrElse { emptySet() }

    fun apply(configJson: String, forTest: Boolean): String {
        if (forTest) return configJson
        val mode = sanitize(NbPrefs.routeMode)
        if (mode == RULE) return configJson
        return try {
            val root = JsonParser.parseString(configJson).asJsonObject
            val route = root.getAsJsonObject("route") ?: return configJson
            val tags = outboundTags(root)
            val proxyTag = pickTag(tags, TAG_PROXY, "select")
            if (proxyTag == null) {
                NbLog.add("route", "配置缺少 proxy 出站，分流模式未生效")
                return configJson
            }
            val directTag = pickTag(tags, TAG_DIRECT, "bypass") ?: TAG_DIRECT
            val kept = JsonArray()
            route.getAsJsonArray("rules")?.forEach { element ->
                if (element.isJsonObject && mustKeep(element.asJsonObject)) kept.add(element)
            }
            when (mode) {
                GLOBAL -> {
                    route.add("rules", kept)
                    route.addProperty("final", proxyTag)
                    val dns = root.getAsJsonObject("dns")
                    if (dns != null && dnsTags(root).contains("dns-remote")) {
                        dns.addProperty("final", "dns-remote")
                        dns.add("rules", JsonArray())
                    }
                }
                DIRECT -> {
                    route.add("rules", kept)
                    route.addProperty("final", directTag)
                    val dns = root.getAsJsonObject("dns")
                    if (dns != null && dnsTags(root).contains("dns-direct")) {
                        dns.addProperty("final", "dns-direct")
                    }
                }
                APP_ONLY -> {
                    val appRule = JsonObject()
                    val packages = JsonArray()
                    appPackages().forEach { packages.add(it) }
                    appRule.add("package_name", packages)
                    appRule.addProperty("outbound", proxyTag)
                    val rules = JsonArray()
                    rules.add(appRule)
                    kept.forEach { rules.add(it) }
                    route.add("rules", rules)
                    route.addProperty("final", directTag)
                }
            }
            gson.toJson(root)
        } catch (e: Throwable) {
            NbLog.add("route", "分流配置生成失败：" + (e.message ?: e.javaClass.simpleName))
            configJson
        }
    }
}