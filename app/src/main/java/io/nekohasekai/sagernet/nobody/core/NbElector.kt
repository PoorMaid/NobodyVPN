package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.database.ProxyEntity

object NbElector {

    private fun alive(entity: ProxyEntity): Boolean = entity.status != NbStatus.DEAD

    fun regionOf(entity: ProxyEntity): String = NbRegion.codeOf(entity.displayName())

    fun lockedIn(nodes: List<ProxyEntity>): ProxyEntity? {
        val id = NbPrefs.lockedId
        if (id == 0L) return null
        val entity = nodes.firstOrNull { it.id == id } ?: return null
        return if (alive(entity)) entity else null
    }

    fun lockedName(nodes: List<ProxyEntity>): String? = lockedIn(nodes)?.displayName()

    fun preferredPool(nodes: List<ProxyEntity>): List<ProxyEntity> {
        val region = NbPrefs.preferRegion
        if (region.isBlank()) return nodes
        val filtered = nodes.filter { regionOf(it) == region }
        return if (filtered.isEmpty()) nodes else filtered
    }

    fun preferRegionActive(nodes: List<ProxyEntity>): Boolean {
        val region = NbPrefs.preferRegion
        if (region.isBlank()) return false
        return nodes.any { regionOf(it) == region }
    }

    private fun rank(entity: ProxyEntity): Long {
        val ping = if (entity.ping > 0) entity.ping.toLong() else 9000L
        val bonus = if (entity.status == NbStatus.AVAILABLE) 0L else 4000L
        return ping + bonus
    }

    suspend fun pickInitial(nodes: List<ProxyEntity>): ProxyEntity? {
        if (nodes.isEmpty()) return null
        lockedIn(nodes)?.let { return it }
        val scope = preferredPool(nodes)
        val lastGood = NbPool.nodeById(NbHealthStore.lastGoodId())
        if (lastGood != null && alive(lastGood) && scope.any { it.id == lastGood.id }) return lastGood
        val favs = scope.filter { alive(it) && NbFavs.isFavorite(it) }
        if (favs.isNotEmpty()) {
            favs.minByOrNull { rank(it) }?.let { return it }
        }
        return scope.filter { alive(it) }
            .minByOrNull { rank(it) }
            ?: scope.firstOrNull()
            ?: nodes.firstOrNull()
    }

    fun candidates(nodes: List<ProxyEntity>, current: ProxyEntity?, limit: Int): List<ProxyEntity> {
        lockedIn(nodes)?.let { locked ->
            return if (locked.id == current?.id) emptyList() else listOf(locked)
        }
        val pool = preferredPool(nodes).filter { alive(it) && it.id != current?.id }
        if (pool.isEmpty()) return emptyList()
        val tested = pool.filter { it.ping > 0 }.sortedBy { it.ping }
        val untested = pool.filter { it.ping <= 0 }.sortedByDescending { it.userOrder }
        return (tested + untested).take(limit)
    }

    fun shouldSwitch(current: ProxyEntity?, candidate: ProxyEntity): Boolean {
        val lockId = NbPrefs.lockedId
        if (lockId != 0L && candidate.id != lockId) return false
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
        lockedIn(nodes)?.let { locked -> if (locked.id != failedId) return locked }
        val scope = preferredPool(nodes)
        return scope.filter { alive(it) && it.id != failedId && it.ping > 0 }
            .minByOrNull { it.ping }
            ?: scope.filter { alive(it) && it.id != failedId }.minByOrNull { rank(it) }
            ?: nodes.filter { alive(it) && it.id != failedId }.minByOrNull { rank(it) }
    }

    fun stability(entity: ProxyEntity): Double {
        val key = runCatching { NbParser.key(entity.requireBean()) }.getOrNull() ?: return 0.0
        val h = NbHealthStore.health(key)
        val total = h.ok + h.fail
        if (total <= 0) return 0.0
        return h.ok.toDouble() / total
    }
}
