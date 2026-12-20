package io.nekohasekai.sagernet.nobody.core

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import moe.matsuri.nb4a.utils.JavaUtil.gson

object NbRouteMode {

    const val RULE = 0
    const val GLOBAL = 1
    const val DIRECT = 2

    private const val TAG_PROXY = "proxy"
    private const val TAG_DIRECT = "direct"

    fun sanitize(mode: Int): Int = when (mode) {
        GLOBAL, DIRECT -> mode
        else -> RULE
    }

    fun isActive(): Boolean = sanitize(NbPrefs.routeMode) != RULE

    fun label(mode: Int): String = when (sanitize(mode)) {
        GLOBAL -> "全局代理"
        DIRECT -> "直连"
        else -> "规则分流"
    }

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

    fun apply(configJson: String, forTest: Boolean): String {
        if (forTest) return configJson
        val mode = sanitize(NbPrefs.routeMode)
        if (mode == RULE) return configJson
        return try {
            val root = JsonParser.parseString(configJson).asJsonObject
            val route = root.getAsJsonObject("route")
            if (route != null) {
                val kept = JsonArray()
                route.getAsJsonArray("rules")?.forEach { element ->
                    if (element.isJsonObject && mustKeep(element.asJsonObject)) kept.add(element)
                }
                route.add("rules", kept)
                route.addProperty("final", if (mode == GLOBAL) TAG_PROXY else TAG_DIRECT)
                if (mode == GLOBAL) {
                    route.remove("rule_set")
                }
            }
            if (mode == DIRECT) {
                root.getAsJsonObject("dns")?.addProperty("final", "dns-direct")
            }
            gson.toJson(root)
        } catch (e: Throwable) {
            configJson
        }
    }
}
