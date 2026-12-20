package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.database.ProxyEntity

object NbElector {

    private fun alive(entity: ProxyEntity): Boolean = entity.status != NbStatus.DEAD

    private fun rank(entity: ProxyEntity): Long {
        val ping = if (entity.ping > 0) entity.ping.toLong() else 9000L
        val bonus = if (entity.status == NbStatus.AVAILABLE) 0L else 4000L
        return ping + bonus
    }

    suspend fun pickInitial(nodes: List<ProxyEntity>): ProxyEntity? {
        if (nodes.isEmpty()) return null
        val lastGood = NbPool.nodeById(NbHealthStore.lastGoodId())
        if (lastGood != null && alive(lastGood) && nodes.any { it.id == lastGood.id }) return lastGood
        val favs = nodes.filter { alive(it) && NbFavs.isFavorite(it) }
        if (favs.isNotEmpty()) {
            favs.minByOrNull { rank(it) }?.let { return it }
        }
        return nodes.filter { alive(it) }
            .minByOrNull { rank(it) }
            ?: nodes.firstOrNull()
    }

    fun candidates(nodes: List<ProxyEntity>, current: ProxyEntity?, limit: Int): List<ProxyEntity> {
        val pool = nodes.filter { alive(it) && it.id != current?.id }
        if (pool.isEmpty()) return emptyList()
        val tested = pool.filter { it.ping > 0 }.sortedBy { it.ping }
        val untested = pool.filter { it.ping <= 0 }.sortedByDescending { it.userOrder }
        return (tested + untested).take(limit)
    }

    fun shouldSwitch(current: ProxyEntity?, candidate: ProxyEntity): Boolean {
        if (candidate.status != NbStatus.AVAILABLE) return false
        if (candidate.ping <= 0) return false
        if (current == null) return true
        if (!alive(current)) return true
        if (current.ping <= 0) return true
        val key = runCatching { NbParser.key(candidate.requireBean()) }.getOrNull() ?: return false
        val h = NbHealthStore.health(key)
        if (h.ok < NbConfig.SWITCH_MIN_OK) return false
        return candidate.ping <= (current.ping * NbConfig.SWITCH_RATIO).toInt()
    }

    fun nextAfterFailure(nodes: List<ProxyEntity>, failedId: Long): ProxyEntity? {
        return nodes.filter { alive(it) && it.id != failedId && it.ping > 0 }
            .minByOrNull { it.ping }
            ?: nodes.filter { alive(it) && it.id != failedId }.minByOrNull { rank(it) }
    }
}
