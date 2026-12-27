package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.GroupType
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.readableMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object NbPool {

    suspend fun group(create: Boolean = true): ProxyGroup? = withContext(Dispatchers.IO) {
        val groups = try {
            SagerDatabase.groupDao.subscriptions()
        } catch (e: Exception) {
            Logs.w(e)
            emptyList()
        }
        val existing = groups.firstOrNull { it.name == NbConfig.MAIN_GROUP }
        if (existing != null) {
            if (existing.type != GroupType.BASIC) {
                existing.type = GroupType.BASIC
                existing.subscription = null
                SagerDatabase.groupDao.updateGroup(existing)
            }
            return@withContext existing
        }
        val basic = SagerDatabase.groupDao.allGroups().firstOrNull { it.name == NbConfig.MAIN_GROUP }
        if (basic != null) return@withContext basic
        if (!create) return@withContext null
        try {
            GroupManager.createGroup(
                ProxyGroup(
                    name = NbConfig.MAIN_GROUP,
                    type = GroupType.BASIC,
                )
            )
        } catch (e: Exception) {
            Logs.w(e)
            null
        }
    }

    suspend fun nodes(): List<ProxyEntity> = withContext(Dispatchers.IO) {
        val g = group(false) ?: return@withContext emptyList()
        try {
            SagerDatabase.proxyDao.getByGroup(g.id)
        } catch (e: Exception) {
            Logs.w(e)
            emptyList()
        }
    }

    suspend fun nodeById(id: Long): ProxyEntity? = withContext(Dispatchers.IO) {
        if (id <= 0) return@withContext null
        try {
            SagerDatabase.proxyDao.getById(id)
        } catch (e: Exception) {
            null
        }
    }

    data class MergeStat(
        val added: Int = 0,
        val duplicate: Int = 0,
        val blocked: Int = 0,
        val invalid: Int = 0,
        val capped: Boolean = false,
    ) {
        fun receipt(): String {
            val parts = ArrayList<String>(4)
            parts.add("新增 " + added)
            if (duplicate > 0) parts.add("重复 " + duplicate)
            if (blocked > 0) parts.add("失效跳过 " + blocked)
            if (invalid > 0) parts.add("无法解析 " + invalid)
            if (capped) parts.add("已达上限")
            return parts.joinToString(" · ")
        }

        companion object {
            val EMPTY = MergeStat()
        }
    }

    suspend fun merge(beans: List<AbstractBean>): Int = mergeStat(beans).added

    suspend fun mergeStat(beans: List<AbstractBean>, sourceId: String? = null): MergeStat = withContext(Dispatchers.IO) {
        if (beans.isEmpty()) return@withContext MergeStat.EMPTY
        val g = group(true) ?: return@withContext MergeStat.EMPTY
        val existing = try {
            SagerDatabase.proxyDao.getByGroup(g.id)
        } catch (e: Exception) {
            emptyList()
        }
        val keys = HashSet<String>(existing.size * 2)
        for (e in existing) {
            try {
                keys.add(NbParser.key(e.requireBean()))
            } catch (t: Throwable) {
            }
        }
        var order = try {
            SagerDatabase.proxyDao.nextOrder(g.id) ?: 1L
        } catch (e: Exception) {
            1L
        }
        val toInsert = ArrayList<ProxyEntity>()
        val insertedKeys = ArrayList<String>(toInsert.size)
        var capacity = NbConfig.MAX_POOL - existing.size
        var duplicate = 0
        var blocked = 0
        var invalid = 0
        var capped = false
        for (bean in NbParser.dedup(beans)) {
            if (capacity <= 0) {
                capped = true
                break
            }
            val key = NbParser.key(bean)
            if (!keys.add(key)) {
                duplicate++
                continue
            }
            if (NbHealthStore.isDead(key)) {
                blocked++
                continue
            }
            val entity = ProxyEntity(groupId = g.id, userOrder = order)
            try {
                entity.putBean(bean)
            } catch (e: Throwable) {
                invalid++
                continue
            }
            entity.status = NbStatus.UNKNOWN
            toInsert.add(entity)
            insertedKeys.add(key)
            order++
            capacity--
        }
        if (toInsert.isNotEmpty()) {
            try {
                SagerDatabase.proxyDao.insert(toInsert)
            } catch (e: Exception) {
                Logs.w(e)
                return@withContext MergeStat(invalid = invalid, capped = capped)
            }
        }
        if (sourceId != null && toInsert.isNotEmpty()) {
            NbSourceMap.assign(insertedKeys, sourceId)
        }
        MergeStat(toInsert.size, duplicate, blocked, invalid, capped)
    }

    suspend fun applyOutcomes(outcomes: List<ProbeOutcome>) = withContext(Dispatchers.IO) {
        if (outcomes.isEmpty()) return@withContext
        val byId = outcomes.associateBy { it.id }
        val entities = try {
            SagerDatabase.proxyDao.getEntities(byId.keys.toList())
        } catch (e: Exception) {
            Logs.w(e)
            return@withContext
        }
        val changed = ArrayList<ProxyEntity>(entities.size)
        for (e in entities) {
            val outcome = byId[e.id] ?: continue
            e.ping = outcome.ping
            e.status = if (outcome.alive) NbStatus.AVAILABLE else NbStatus.DEAD
            changed.add(e)
        }
        if (changed.isNotEmpty()) {
            try {
                SagerDatabase.proxyDao.updateProxy(changed)
            } catch (e: Exception) {
                Logs.w(e)
            }
        }
    }

    suspend fun updateNode(entity: ProxyEntity) = withContext(Dispatchers.IO) {
        try {
            SagerDatabase.proxyDao.updateProxy(entity)
        } catch (e: Exception) {
            Logs.w(e)
        }
    }

    suspend fun prune() = withContext(Dispatchers.IO) {
        val g = group(false) ?: return@withContext
        val all = try {
            SagerDatabase.proxyDao.getByGroup(g.id)
        } catch (e: Exception) {
            return@withContext
        }
        if (all.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        val toDelete = ArrayList<ProxyEntity>()
        val keepKeys = HashSet<String>(all.size * 2)
        for (e in all) {
            val key = try {
                NbParser.key(e.requireBean())
            } catch (t: Throwable) {
                continue
            }
            val h = NbHealthStore.health(key)
            if (e.status == NbStatus.DEAD && h.lastTestAt > 0 && now - h.lastTestAt > NbConfig.DEAD_RETENTION_MS) {
                toDelete.add(e)
                continue
            }
            keepKeys.add(key)
        }
        val alive = all.filter { it !in toDelete }
        val overflow = alive.size - NbConfig.MAX_POOL
        if (overflow > 0) {
            alive.sortedWith(
                compareBy(
                    { it.status != NbStatus.DEAD },
                    { if (it.ping > 0) it.ping else Int.MAX_VALUE },
                )
            ).take(overflow).forEach { toDelete.add(it) }
        }
        if (toDelete.isNotEmpty()) {
            try {
                SagerDatabase.proxyDao.deleteProxy(toDelete)
            } catch (e: Exception) {
                Logs.w(e)
            }
        }
        NbHealthStore.prune(keepKeys)
        NbSourceMap.prune(keepKeys)
        NbTags.prune(keepKeys)
    }

    suspend fun backfillOwners(): Int = withContext(Dispatchers.IO) {
        val lookup = HashMap<String, String>()
        for (source in NbSources.all()) {
            val text = try {
                NbFetcher.cachedText(source.id)
            } catch (e: Exception) {
                null
            } ?: continue
            val beans = try {
                NbParser.parse(text)
            } catch (e: Throwable) {
                continue
            }
            for (bean in beans) {
                val key = try {
                    NbParser.key(bean)
                } catch (t: Throwable) {
                    continue
                }
                if (!lookup.containsKey(key)) lookup[key] = source.id
            }
        }
        if (lookup.isEmpty()) return@withContext 0
        val grouped = HashMap<String, ArrayList<String>>()
        for (entity in nodes()) {
            val key = try {
                NbParser.key(entity.requireBean())
            } catch (t: Throwable) {
                continue
            }
            if (NbSourceMap.sourceOf(key) != null) continue
            val owner = lookup[key] ?: continue
            grouped.getOrPut(owner) { ArrayList() }.add(key)
        }
        var assigned = 0
        for ((owner, keys) in grouped) {
            NbSourceMap.assign(keys, owner)
            assigned += keys.size
        }
        assigned
    }

    suspend fun deleteBySource(sourceId: String): Int = withContext(Dispatchers.IO) {
        if (sourceId.isEmpty()) return@withContext 0
        val keys = NbSourceMap.keysOf(sourceId).toHashSet()
        if (keys.isEmpty()) return@withContext 0
        val all = try {
            nodes()
        } catch (e: Exception) {
            return@withContext 0
        }
        val targets = all.filter { entity ->
            val key = try {
                NbParser.key(entity.requireBean())
            } catch (t: Throwable) {
                null
            }
            key != null && keys.contains(key)
        }
        if (targets.isEmpty()) {
            NbSourceMap.removeSource(sourceId)
            return@withContext 0
        }
        for (entity in targets) {
            if (NbFavs.isFavorite(entity)) NbFavs.toggle(entity)
        }
        try {
            SagerDatabase.proxyDao.deleteProxy(targets)
        } catch (e: Exception) {
            Logs.w(e)
            return@withContext 0
        }
        NbSourceMap.removeSource(sourceId)
        targets.size
    }

    suspend fun delete(entity: ProxyEntity): Boolean = withContext(Dispatchers.IO) {
        try {
            SagerDatabase.proxyDao.deleteProxy(listOf(entity))
            true
        } catch (e: Exception) {
            Logs.w(e)
            false
        }
    }

    suspend fun deleteAll(list: List<ProxyEntity>): Int = withContext(Dispatchers.IO) {
        if (list.isEmpty()) return@withContext 0
        try {
            SagerDatabase.proxyDao.deleteProxy(list)
            list.size
        } catch (e: Exception) {
            Logs.w(e)
            0
        }
    }

    suspend fun deleteByKeys(keys: Set<String>): Int = withContext(Dispatchers.IO) {
        if (keys.isEmpty()) return@withContext 0
        val g = group(false) ?: return@withContext 0
        val all = try {
            SagerDatabase.proxyDao.getByGroup(g.id)
        } catch (e: Exception) {
            Logs.w(e)
            return@withContext 0
        }
        val victims = all.filter { entity ->
            val key = runCatching { NbParser.key(entity.requireBean()) }.getOrNull()
            key != null && key in keys
        }
        if (victims.isEmpty()) return@withContext 0
        for (entity in victims) {
            if (NbFavs.isFavorite(entity)) NbFavs.toggle(entity)
        }
        try {
            SagerDatabase.proxyDao.deleteProxy(victims)
            NbSourceMap.prune(victims.mapNotNull { runCatching { NbParser.key(it.requireBean()) }.getOrNull() }.toSet())
        } catch (e: Exception) {
            Logs.w(e)
            return@withContext 0
        }
        victims.size
    }

    suspend fun dropDead(): Int = withContext(Dispatchers.IO) {
        val g = group(false) ?: return@withContext 0
        val all = try {
            SagerDatabase.proxyDao.getByGroup(g.id)
        } catch (e: Exception) {
            Logs.w(e)
            return@withContext 0
        }
        val dead = all.filter { it.status == NbStatus.DEAD }
        if (dead.isEmpty()) return@withContext 0
        try {
            SagerDatabase.proxyDao.deleteProxy(dead)
        } catch (e: Exception) {
            Logs.w(e)
            return@withContext 0
        }
        dead.size
    }

    suspend fun stats(currentId: Long): PoolStats = withContext(Dispatchers.IO) {
        val list = nodes()
        var alive = 0
        var unknown = 0
        var dead = 0
        var currentName: String? = null
        var currentPing = 0
        for (e in list) {
            when (e.status) {
                NbStatus.AVAILABLE -> alive++
                NbStatus.DEAD -> dead++
                else -> unknown++
            }
            if (e.id == currentId) {
                currentName = e.displayName()
                currentPing = e.ping
            }
        }
        PoolStats(
            total = list.size,
            alive = alive,
            unknown = unknown,
            dead = dead,
            currentName = currentName,
            currentPing = currentPing,
            lastProbeAt = NbHealthStore.lastProbeAt,
        )
    }

    fun statsLine(stats: PoolStats, connectedName: String?): String {
        val name = stats.currentName ?: connectedName
        val builder = StringBuilder()
        builder.append("共 ").append(stats.total).append(" 个")
        if (stats.alive > 0) builder.append(" · 可用 ").append(stats.alive)
        if (stats.unknown > 0) builder.append(" · 待测 ").append(stats.unknown)
        if (stats.dead > 0) builder.append(" · 失效 ").append(stats.dead)
        if (!name.isNullOrBlank()) {
            builder.append("\n当前: ").append(name)
            if (stats.currentPing > 0) builder.append(" ").append(stats.currentPing).append("ms")
        }
        return builder.toString()
    }

    fun readableError(e: Throwable): String = e.readableMessage
}
