package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.nobody.NbAppRoute

object NbRoute {

    data class Entry(
        val mode: Int,
        val title: String,
        val detail: String,
        val icon: Int,
    )

    data class Plan(
        val mode: Int,
        val selfOnly: Boolean,
        val ignoreAppList: Boolean,
        val appListActive: Boolean,
        val bypass: Boolean,
    )

    fun entries(context: Context): List<Entry> = listOf(
        Entry(
            NbRouteMode.RULE,
            context.getString(R.string.nobody_route_rule),
            context.getString(R.string.nobody_route_rule_detail),
            R.drawable.ic_baseline_multiple_stop_24,
        ),
        Entry(
            NbRouteMode.GLOBAL,
            context.getString(R.string.nobody_route_global),
            context.getString(R.string.nobody_route_global_detail),
            R.drawable.ic_baseline_domain_24,
        ),
        Entry(
            NbRouteMode.APP_ONLY,
            context.getString(R.string.nobody_route_app_only),
            context.getString(R.string.nobody_route_app_only_detail),
            R.drawable.ic_nobody_browser_logo,
        ),
        Entry(
            NbRouteMode.DIRECT,
            context.getString(R.string.nobody_route_direct),
            context.getString(R.string.nobody_route_direct_detail),
            R.drawable.ic_baseline_link_24,
        ),
    )

    fun label(mode: Int): String = NbRouteMode.label(mode)

    fun current(): Int = NbRouteMode.sanitize(NbPrefs.routeMode)

    fun setMode(mode: Int, rebuild: Boolean = true) {
        NbPrefs.routeMode = NbRouteMode.sanitize(mode)
        NbEventLog.record("分流模式切换为 " + label(mode))
        NbLog.add("route", "分流模式=" + label(mode))
        if (!rebuild) return
        if (!DataStore.serviceState.canStop) return
        runCatching { SagerNet.reloadRoute() }
            .onSuccess { NbEventLog.record("分流模式重建隧道: " + label(mode)) }
    }

    fun rebuild() {
        if (!DataStore.serviceState.canStop) return
        runCatching { SagerNet.reloadRoute() }
    }

    fun plan(): Plan {
        val mode = current()
        val selfOnly = mode == NbRouteMode.APP_ONLY
        val ignoreAppList = selfOnly
        val appListActive = !ignoreAppList && DataStore.proxyApps
        return Plan(
            mode = mode,
            selfOnly = selfOnly,
            ignoreAppList = ignoreAppList,
            appListActive = appListActive,
            bypass = appListActive && DataStore.bypass,
        )
    }

    fun describe(context: Context): String = when (current()) {
        NbRouteMode.GLOBAL -> context.getString(R.string.nobody_route_desc_global)
        NbRouteMode.APP_ONLY -> context.getString(R.string.nobody_route_desc_app_only)
        NbRouteMode.DIRECT -> context.getString(R.string.nobody_route_desc_direct)
        else -> context.getString(R.string.nobody_route_desc_rule)
    }

    fun warnings(context: Context): List<String> {
        val list = ArrayList<String>(2)
        val mode = current()
        if (mode == NbRouteMode.APP_ONLY && DataStore.proxyApps) {
            list.add(context.getString(R.string.nobody_route_warn_app_only_overrides))
        }
        if (mode == NbRouteMode.DIRECT && DataStore.proxyApps) {
            list.add(context.getString(R.string.nobody_route_warn_direct_ignores_list))
        }
        if (DataStore.proxyApps && DataStore.individual.isBlank()) {
            list.add(context.getString(R.string.nobody_route_warn_empty_list))
        }
        if (DataStore.proxyApps && DataStore.bypass && DataStore.individual.isBlank()) {
            list.add(context.getString(R.string.nobody_route_warn_bypass_empty))
        }
        return list
    }

    fun applied(): String = NbAppRoute.summary()

    fun appliedMode(): String = NbAppRoute.mode()

    fun matchesApplied(): Boolean {
        val applied = NbAppRoute.mode()
        if (applied.isBlank()) return false
        val expect = when (current()) {
            NbRouteMode.DIRECT -> "direct"
            NbRouteMode.APP_ONLY -> "app_only"
            else -> if (DataStore.proxyApps) {
                if (DataStore.bypass) "bypass" else "only"
            } else {
                "all"
            }
        }
        return applied == expect
    }
}