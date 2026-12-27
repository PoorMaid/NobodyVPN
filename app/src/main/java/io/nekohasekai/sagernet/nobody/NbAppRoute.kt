package io.nekohasekai.sagernet.nobody

import android.content.SharedPreferences
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.nobody.core.NbLog

object NbAppRoute {

    private const val PREFS = "nobody_app_route"
    private const val KEY_MODE = "mode"
    private const val KEY_ALLOWED = "allowed"
    private const val KEY_BYPASSED = "bypassed"
    private const val KEY_FAILED = "failed"
    private const val KEY_AT = "at"

    private fun prefs(): SharedPreferences =
        SagerNet.application.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)

    fun record(
        proxyApps: Boolean,
        bypass: Boolean,
        allowed: List<String>,
        failed: List<String>,
        routeMode: Int = io.nekohasekai.sagernet.nobody.core.NbRouteMode.RULE,
    ) {
        val mode = when {
            routeMode == io.nekohasekai.sagernet.nobody.core.NbRouteMode.DIRECT -> "direct"
            routeMode == io.nekohasekai.sagernet.nobody.core.NbRouteMode.APP_ONLY -> "app_only"
            !proxyApps -> "all"
            bypass -> "bypass"
            else -> "only"
        }
        val allowedText = if (bypass) "" else allowed.joinToString(",")
        val bypassText = if (bypass) allowed.joinToString(",") else ""
        prefs().edit()
            .putString(KEY_MODE, mode)
            .putString(KEY_ALLOWED, allowedText)
            .putString(KEY_BYPASSED, bypassText)
            .putString(KEY_FAILED, failed.joinToString(","))
            .putLong(KEY_AT, System.currentTimeMillis())
            .apply()
        NbLog.add("route", "模式=" + mode + " 列表=" + allowed.size + " 失败=" + failed.size)
    }

    fun recordAll(routeMode: Int = io.nekohasekai.sagernet.nobody.core.NbRouteMode.RULE) {
        val direct = routeMode == io.nekohasekai.sagernet.nobody.core.NbRouteMode.DIRECT
        prefs().edit()
            .putString(KEY_MODE, if (direct) "direct" else "all")
            .putString(KEY_ALLOWED, "")
            .putString(KEY_BYPASSED, "")
            .putString(KEY_FAILED, "")
            .putLong(KEY_AT, System.currentTimeMillis())
            .apply()
        NbLog.add("route", if (direct) "模式=direct 全部应用直连" else "模式=all 全部应用走代理")
    }

    fun mode(): String = prefs().getString(KEY_MODE, "") ?: ""

    fun count(text: String?): Int =
        text.orEmpty().split(",").count { it.isNotBlank() }

    fun summary(): String {
        val mode = mode()
        if (mode.isBlank()) return "还没连接过，没有生效记录"
        val p = prefs()
        val allowed = p.getString(KEY_ALLOWED, null)
        val bypassed = p.getString(KEY_BYPASSED, null)
        val failed = p.getString(KEY_FAILED, null)
        val head = when (mode) {
            "direct" -> "上次生效：直连，全程不走代理"
            "app_only" -> "上次生效：仅本软件走代理"
            "all" -> "上次生效：全部应用走代理"
            "bypass" -> "上次生效：绕过 " + count(bypassed) + " 个应用，其余走代理"
            else -> "上次生效：仅代理 " + count(allowed) + " 个应用"
        }
        val bad = count(failed)
        return if (bad > 0) head + "（" + bad + " 个包名没装上，已跳过）" else head
    }

    fun detail(): String {
        val p = prefs()
        val mode = p.getString(KEY_MODE, "") ?: ""
        if (mode.isBlank()) return "没有记录"
        val allowed = p.getString(KEY_ALLOWED, "").orEmpty()
        val bypassed = p.getString(KEY_BYPASSED, "").orEmpty()
        val failed = p.getString(KEY_FAILED, "").orEmpty()
        val sb = StringBuilder()
        sb.append("模式：").append(
            when (mode) {
                "direct" -> "直连"
                "app_only" -> "仅本软件"
                "all" -> "全部应用"
                "bypass" -> "绕过所选"
                else -> "仅代理所选"
            },
        ).append('\n')
        if (allowed.isNotBlank()) sb.append("允许：").append(allowed.replace(",", "\n")).append('\n')
        if (bypassed.isNotBlank()) sb.append("绕过：").append(bypassed.replace(",", "\n")).append('\n')
        if (failed.isNotBlank()) sb.append("失败：").append(failed.replace(",", "\n")).append('\n')
        return sb.toString().trim()
    }
}