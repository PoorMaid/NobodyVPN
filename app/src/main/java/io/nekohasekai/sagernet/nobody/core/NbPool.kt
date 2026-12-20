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

    suspend fun merge(beans: List<AbstractBean>): Int = withContext(Dispatchers.IO) {
        if (beans.isEmpty()) return@withContext 0
        val g = group(true) ?: return@withContext 0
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
        var capacity = NbConfig.MAX_POOL - existing.size
        for (bean in NbParser.dedup(beans)) {
            if (capacity <= 0) break
            val key = NbParser.key(bean)
            if (!keys.add(key)) continue
            if (NbHealthStore.isDead(key)) continue
            val entity = ProxyEntity(groupId = g.id, userOrder = order)
            try {
                entity.putBean(bean)
            } catch (e: Throwable) {
                continue
            }
            entity.status = NbStatus.UNKNOWN
            toInsert.add(entity)
            order++
            capacity--
        }
        if (toInsert.isNotEmpty()) {
            try {
                SagerDatabase.proxyDao.insert(toInsert)
            } catch (e: Exception) {
                Logs.w(e)
                return@withContext 0
            }
        }
        toInsert.size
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
