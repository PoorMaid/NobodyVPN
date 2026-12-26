package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import io.nekohasekai.sagernet.R

object NbHome {

    enum class Kind { CONNECT, DISCONNECT, WAITING }

    data class Model(
        val status: String,
        val nodeLine: String,
        val poolLine: String,
        val sessionLine: String,
        val sourceLine: String,
        val primaryLabel: String,
        val primaryKind: Kind,
    )

    fun compose(
        ctx: Context,
        stats: PoolStats,
        session: NbSession.Snapshot,
        usage: NbUsage.Snapshot,
        sourceCount: Int,
        connected: Boolean,
        waiting: Boolean,
    ): Model {
        val status = when {
            connected -> ctx.getString(R.string.nobody_home_card_connected)
            waiting -> ctx.getString(R.string.nobody_home_card_connecting)
            else -> ctx.getString(R.string.nobody_home_card_idle)
        }
        val nodeLine = when {
            stats.currentName == null -> ctx.getString(R.string.nobody_home_card_no_node)
            stats.currentPing > 0 -> ctx.getString(R.string.nobody_home_card_node, stats.currentName, stats.currentPing)
            else -> ctx.getString(R.string.nobody_home_card_node_plain, stats.currentName)
        }
        val poolLine = ctx.getString(R.string.nobody_home_card_pool, stats.alive, stats.unknown, stats.dead) +
            "\n" + ctx.getString(
                R.string.nobody_usage_line,
                NbUsage.format(usage.up),
                NbUsage.format(usage.down),
            )
        val sessionLine = if (session.connects <= 0) {
            ctx.getString(R.string.nobody_home_session_idle)
        } else {
            ctx.getString(
                R.string.nobody_home_session_line,
                NbUsage.formatDuration(session.seconds),
                NbUsage.format(session.up),
                NbUsage.format(session.down),
                session.connects,
            )
        }
        val probe = if (stats.lastProbeAt <= 0L) {
            ctx.getString(R.string.nobody_home_probe_never)
        } else {
            ago(ctx, System.currentTimeMillis(), stats.lastProbeAt)
        }
        val lastSyncAt = NbSources.all().map { NbSources.stateOf(it.id).lastOkAt }.maxOrNull() ?: 0L
        val syncTail = if (lastSyncAt <= 0L) {
            ""
        } else {
            " · " + ctx.getString(R.string.nobody_home_last_sync, ago(ctx, System.currentTimeMillis(), lastSyncAt))
        }
        val sourceLine = ctx.getString(
            R.string.nobody_home_sources_line,
            sourceCount,
            stats.total,
            probe,
        ) + syncTail
        val kind = when {
            waiting -> Kind.WAITING
            connected -> Kind.DISCONNECT
            else -> Kind.CONNECT
        }
        val primaryLabel = when (kind) {
            Kind.WAITING -> ctx.getString(R.string.nobody_home_primary_waiting)
            Kind.DISCONNECT -> ctx.getString(R.string.nobody_home_primary_disconnect)
            Kind.CONNECT -> ctx.getString(R.string.nobody_home_primary_connect)
        }
        return Model(status, nodeLine, poolLine, sessionLine, sourceLine, primaryLabel, kind)
    }

    fun ago(ctx: Context, now: Long, at: Long): String {
        val delta = now - at
        if (delta < 0L || delta < 60_000L) return ctx.getString(R.string.nobody_home_ago_just)
        val minutes = delta / 60_000L
        if (minutes < 60L) return ctx.getString(R.string.nobody_home_ago_min, minutes)
        val hours = minutes / 60L
        if (hours < 24L) return ctx.getString(R.string.nobody_home_ago_hour, hours.toInt())
        return ctx.getString(R.string.nobody_home_ago_day, (hours / 24L).toInt())
    }
}