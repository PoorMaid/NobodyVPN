package io.nekohasekai.sagernet.nobody.list

import android.content.Context
import android.text.format.DateFormat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.fmt.TypeMap
import io.nekohasekai.sagernet.nobody.NobodySubscriptions
import io.nekohasekai.sagernet.nobody.core.NbHealthStore
import io.nekohasekai.sagernet.nobody.core.NbSources
import io.nekohasekai.sagernet.nobody.core.NbSourceMap
import io.nekohasekai.sagernet.nobody.core.NbTags
import moe.matsuri.nb4a.utils.toBytesString

object NodeTexts {

    fun protocolName(type: Int): String = TypeMap.reversed[type] ?: "-"

    fun statusLabel(context: Context, status: Int): String = when (status) {
        NobodySubscriptions.STATUS_AVAILABLE -> context.getString(R.string.nobody_filter_alive)
        NobodySubscriptions.STATUS_DEAD -> context.getString(R.string.nobody_dead)
        else -> context.getString(R.string.nobody_status_unknown)
    }

    fun sourceLabel(context: Context, id: String): String {
        if (id.isEmpty()) return context.getString(R.string.nobody_filter_source_gone)
        if (id == NbSourceMap.MANUAL) return context.getString(R.string.nobody_filter_source_manual)
        return NbSources.all().firstOrNull { it.id == id }?.name
            ?: context.getString(R.string.nobody_filter_source_gone)
    }

    fun sourceName(context: Context, entity: ProxyEntity): String =
        sourceLabel(context, NodeQuery.sourceOf(entity))

    fun healthLine(context: Context, entity: ProxyEntity): String {
        val key = NodeQuery.keyOf(entity) ?: return context.getString(R.string.nobody_health_none)
        val h = NbHealthStore.health(key)
        val total = h.ok + h.fail
        if (total <= 0) return context.getString(R.string.nobody_health_none)
        return context.getString(R.string.nobody_health_line, h.ok * 100 / total, h.ok, h.fail)
    }

    fun egressLine(context: Context, entity: ProxyEntity): String {
        val key = NodeQuery.keyOf(entity) ?: return context.getString(R.string.nobody_egress_never)
        val h = NbHealthStore.health(key)
        if (h.egressBad) {
            val time = DateFormat.format("HH:mm", h.egressFailAt).toString()
            return context.getString(R.string.nobody_egress_fail_line, time, h.egressFail)
        }
        if (h.egressOkAt > 0L) {
            val time = DateFormat.format("HH:mm", h.egressOkAt).toString()
            return context.getString(R.string.nobody_egress_ok_line, time)
        }
        return context.getString(R.string.nobody_egress_never)
    }

    fun tagLine(context: Context, entity: ProxyEntity): String {
        val key = NodeQuery.keyOf(entity) ?: return context.getString(R.string.nobody_tag_empty_line)
        val tags = NbTags.tagsOf(key)
        if (tags.isEmpty()) return context.getString(R.string.nobody_tag_empty_line)
        return context.getString(R.string.nobody_tag_line, NbTags.label(tags))
    }

    fun listSubtitle(context: Context, entity: ProxyEntity): String {
        val parts = ArrayList<String>(3)
        parts.add(protocolName(entity.type))
        parts.add(statusLabel(context, entity.status))
        if (entity.ping > 0) parts.add(entity.ping.toString() + "ms")
        return parts.joinToString(" · ")
    }

    fun menuSubtitle(context: Context, entity: ProxyEntity): String = listSubtitle(context, entity)

    fun detailTitle(context: Context, entity: ProxyEntity): String {
        val ping = if (entity.ping > 0) entity.ping.toString() + "ms" else "--"
        val body = context.getString(
            R.string.nobody_node_detail_body,
            protocolName(entity.type),
            runCatching { entity.requireBean().displayAddress() }.getOrElse { entity.displayAddress() },
            statusLabel(context, entity.status),
            ping,
            entity.tx.toBytesString(),
            entity.rx.toBytesString(),
        )
        val lines = ArrayList<String>()
        lines.addAll(body.split("\n"))
        lines.add(healthLine(context, entity))
        lines.add(egressLine(context, entity))
        lines.add(tagLine(context, entity))
        lines.add(context.getString(R.string.nobody_node_source, sourceName(context, entity)))
        return lines.joinToString("\n")
    }
}
