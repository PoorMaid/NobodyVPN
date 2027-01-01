package io.nekohasekai.sagernet.nobody.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.content.ContextCompat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbAppRoute
import io.nekohasekai.sagernet.database.DataStore

object NbCheckup {

    enum class Level { OK, WARN, BAD }

    data class Item(val title: String, val level: Level, val detail: String)

    fun isWifi(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    suspend fun run(context: Context): List<Item> {
        val items = ArrayList<Item>()

        val notifyGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        items += if (notifyGranted) {
            Item(context.getString(R.string.nobody_check_notify), Level.OK, context.getString(R.string.nobody_check_ok))
        } else {
            Item(
                context.getString(R.string.nobody_check_notify),
                Level.WARN,
                context.getString(R.string.nobody_check_notify_hint),
            )
        }

        val exempt = NbKeepAlive.batteryExempt(context)
        val restricted = NbKeepAlive.backgroundRestricted(context)
        items += when {
            restricted -> Item(
                context.getString(R.string.nobody_check_battery),
                Level.BAD,
                context.getString(R.string.nobody_battery_restricted_msg),
            )
            !exempt -> Item(
                context.getString(R.string.nobody_check_battery),
                Level.WARN,
                context.getString(R.string.nobody_battery_msg),
            )
            else -> Item(context.getString(R.string.nobody_check_battery), Level.OK, context.getString(R.string.nobody_check_ok))
        }

        val service = DataStore.serviceState
        items += if (service.canStop) {
            Item(
                context.getString(R.string.nobody_check_service),
                Level.OK,
                context.getString(R.string.nobody_check_service_on, service.name),
            )
        } else {
            Item(
                context.getString(R.string.nobody_check_service),
                Level.WARN,
                context.getString(R.string.nobody_check_service_off),
            )
        }

        val stats = NbPool.stats(DataStore.selectedProxy)
        items += when {
            stats.total == 0 -> Item(
                context.getString(R.string.nobody_check_pool),
                Level.BAD,
                context.getString(R.string.nobody_check_pool_empty),
            )
            stats.alive == 0 -> Item(
                context.getString(R.string.nobody_check_pool),
                Level.WARN,
                context.getString(R.string.nobody_check_pool_unstable, stats.unknown, stats.dead),
            )
            else -> Item(
                context.getString(R.string.nobody_check_pool),
                Level.OK,
                context.getString(R.string.nobody_check_pool_detail, stats.alive, stats.total),
            )
        }

        val stale = NbSources.staleSources().size
        val enabled = NbSources.enabledSources().size
        items += when {
            enabled == 0 -> Item(
                context.getString(R.string.nobody_check_subscription),
                Level.WARN,
                context.getString(R.string.nobody_check_subscription_off),
            )
            stale == enabled -> Item(
                context.getString(R.string.nobody_check_subscription),
                Level.WARN,
                context.getString(R.string.nobody_check_subscription_stale, stale),
            )
            else -> Item(
                context.getString(R.string.nobody_check_subscription),
                Level.OK,
                context.getString(R.string.nobody_check_subscription_detail, enabled - stale, enabled),
            )
        }

        val appliedRoute = NbAppRoute.summary()
        val routeMatched = NbRoute.matchesApplied()
        items += Item(
            context.getString(R.string.nobody_check_route),
            if (NbAppRoute.mode().isBlank() || routeMatched) Level.OK else Level.WARN,
            NbRouteMode.label(NbPrefs.routeMode) + " · " + appliedRoute +
                if (NbAppRoute.mode().isBlank() || routeMatched) "" else " · " + context.getString(R.string.nobody_check_route_stale),
        )

        items += Item(
            context.getString(R.string.nobody_check_egress),
            if (NbPrefs.egressCheck) Level.OK else Level.WARN,
            if (NbEgress.last == null) NbEgress.line() else NbEgress.line() + " · " + NbEgress.summary(),
        )

        val egressBad = NbHealthStore.egressBadCount()
        items += Item(
            context.getString(R.string.nobody_check_egress_bad),
            if (egressBad > 0) Level.WARN else Level.OK,
            if (egressBad > 0) {
                context.getString(R.string.nobody_check_egress_bad_detail, egressBad)
            } else {
                context.getString(R.string.nobody_check_ok)
            },
        )

        items += if (NbGuard.isArmed()) {
            Item(
                context.getString(R.string.nobody_check_guard),
                if (NbPrefs.autoHeal) Level.OK else Level.WARN,
                context.getString(
                    R.string.nobody_check_guard_detail,
                    if (NbPrefs.autoHeal) context.getString(R.string.nobody_on) else context.getString(R.string.nobody_off),
                    if (NbPrefs.autoImprove) context.getString(R.string.nobody_on) else context.getString(R.string.nobody_off),
                ),
            )
        } else {
            Item(
                context.getString(R.string.nobody_check_guard),
                Level.WARN,
                context.getString(R.string.nobody_check_guard_idle),
            )
        }

        val usage = NbUsage.snapshot()
        items += Item(
            context.getString(R.string.nobody_check_usage),
            Level.OK,
            context.getString(
                R.string.nobody_check_usage_detail,
                NbUsage.format(usage.up),
                NbUsage.format(usage.down),
                NbUsage.formatDuration(usage.seconds),
            ),
        )

        return items
    }

    fun render(items: List<Item>): String {
        val builder = StringBuilder()
        for (item in items) {
            val mark = when (item.level) {
                Level.OK -> "✅"
                Level.WARN -> "⚠️"
                Level.BAD -> "❌"
            }
            builder.append(mark).append(" ").append(item.title).append("：").append(item.detail).append("\n")
        }
        return builder.toString().trim()
    }

    fun needsAttention(items: List<Item>): Int = items.count { it.level != Level.OK }
}
