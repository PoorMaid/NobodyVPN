package io.nekohasekai.sagernet.nobody

import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.nobody.core.NbCheckup
import io.nekohasekai.sagernet.nobody.core.NbConfig
import io.nekohasekai.sagernet.nobody.core.NbEventLog
import io.nekohasekai.sagernet.nobody.core.NbSession
import io.nekohasekai.sagernet.nobody.core.NbElector
import io.nekohasekai.sagernet.nobody.core.NbFavs
import io.nekohasekai.sagernet.nobody.core.NbFetcher
import io.nekohasekai.sagernet.nobody.core.NbGuard
import io.nekohasekai.sagernet.nobody.core.NbHealthStore
import io.nekohasekai.sagernet.nobody.core.NbParser
import io.nekohasekai.sagernet.nobody.core.NbPool
import io.nekohasekai.sagernet.nobody.core.NbPrefs
import io.nekohasekai.sagernet.nobody.core.NbProbe
import io.nekohasekai.sagernet.nobody.core.NbSources
import io.nekohasekai.sagernet.nobody.core.NbStatus
import io.nekohasekai.sagernet.nobody.core.NbSync
import io.nekohasekai.sagernet.nobody.core.PoolStats
import io.nekohasekai.sagernet.nobody.core.ProbeOutcome
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.readableMessage
import io.nekohasekai.sagernet.ktx.runOnMainDispatcher
import kotlinx.coroutines.CancellationException
import io.nekohasekai.sagernet.nobody.core.NbTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object NobodySubscriptions {

    const val MAIN_GROUP_NAME = NbConfig.MAIN_GROUP
    const val GROUP_1_NAME = "Nobody-订阅"

    const val STATUS_UNKNOWN = NbStatus.UNKNOWN
    const val STATUS_AVAILABLE = NbStatus.AVAILABLE
    const val STATUS_DEAD = NbStatus.DEAD

    enum class Phase { IDLE, INIT, TESTING, CONNECTING, CONNECTED, DISCONNECTED }

    interface Listener {
        fun onPhase(phase: Phase) {}
        fun onStatus(text: String) {}
        fun onList() {}
        fun onStats(stats: PoolStats) {}
    }

    var phase: Phase = Phase.IDLE
        private set

    private val listeners = java.util.concurrent.CopyOnWriteArrayList<Listener>()

    private val scope = NbTask.scope
    private var running: Job? = null
    private var autoJob: Job? = null
    private val flowToken = java.util.concurrent.atomic.AtomicInteger(0)

    fun addListener(listener: Listener) {
        if (!listeners.contains(listener)) listeners.add(listener)
        listener.onPhase(phase)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun dispatchPhase(p: Phase) {
        runOnMainDispatcher {
            for (listener in listeners) listener.onPhase(p)
        }
    }

    fun setPhase(p: Phase) {
        phase = p
        NbSession.sync(p == Phase.CONNECTED)
        dispatchPhase(p)
    }

    private fun setStatus(text: String) {
        statusText = text
        runOnMainDispatcher {
            for (listener in listeners) listener.onStatus(text)
        }
    }

    fun reportStatus(text: String) = setStatus(text)

    fun notifyListChanged() {
        notifyList()
    }

    private fun notifyList() {
        runOnMainDispatcher {
            for (listener in listeners) listener.onList()
        }
    }

    suspend fun publishStats() {
        val stats = NbPool.stats(DataStore.selectedProxy)
        runOnMainDispatcher {
            for (listener in listeners) listener.onStats(stats)
        }
    }

    private var statusText: String = ""

    fun lastStatus(): String = statusText

    suspend fun stats(): PoolStats = NbPool.stats(DataStore.selectedProxy)

    fun statsLine(stats: PoolStats): String {
        val builder = StringBuilder()
        builder.append(stats.total).append(" 个节点")
        if (stats.alive > 0) builder.append(" · 可用 ").append(stats.alive)
        if (stats.unknown > 0) builder.append(" · 待测 ").append(stats.unknown)
        if (stats.dead > 0) builder.append(" · 失效 ").append(stats.dead)
        return builder.toString()
    }

    private suspend fun syncSources(force: Boolean, reason: String = ""): Int {
        val sources = if (force) NbSources.enabledSources() else NbSources.staleSources()
        if (sources.isEmpty()) return 0
        var merged = 0
        for ((index, source) in sources.withIndex()) {
            setStatus("${reason}拉取 ${source.name} (${index + 1}/${sources.size})")
            val result = try {
                NbFetcher.fetch(source, force)
            } catch (e: Throwable) {
                Logs.w(e)
                null
            }
            if (result?.text != null) {
                val beans = NbParser.parse(result.text)
                if (beans.isNotEmpty()) merged += NbPool.mergeStat(beans, source.id).added
            }
            if (result?.error != null) Logs.d("source ${source.id}: ${result.error}")
            if (result?.text == null && NbSources.autoOffIfNeeded(source.id)) {
                setStatus("订阅源「" + source.name + "」连续失败，已自动停用")
            }
        }
        if (merged > 0) {
            NbPool.prune()
            notifyList()
        }
        return merged
    }

    private suspend fun connectNode(entity: ProxyEntity, startService: Boolean) {
        NbHealthStore.setLastGoodId(entity.id)
        if (startService) {
            switchAndConnect(entity)
        } else {
            switchTo(entity)
        }
    }

    private suspend fun optimizeOnce(forceNetwork: Boolean, budgetMs: Long) {
        if (forceNetwork || NbSources.staleSources().isNotEmpty()) {
            syncSources(false, "后台同步: ")
        }
        val nodes = NbPool.nodes()
        if (nodes.isEmpty()) return
        var current = selectedEntity()
        val plan = NbProbe.quickPlan(nodes, current)
        setStatus("快速探测 ${plan.size} 个节点…")
        val first = NbProbe.test(plan) { done, total -> setStatus("测速 $done/$total") }
        notifyList()
        publishStats()
        val bestFirst = first.filter { it.alive }.minByOrNull { it.ping }
        if (bestFirst != null) {
            val candidate = NbPool.nodeById(bestFirst.id)
            current = selectedEntity()
            if (candidate != null && NbElector.shouldSwitch(current, candidate)) {
                setStatus("切换到更快的节点: " + candidate.displayName())
                connectNode(candidate, startService = !DataStore.serviceState.started)
            }
        }
        val leftBudget = budgetMs - NbConfig.IMPROVE_BUDGET_MS / 2
        if (leftBudget <= 0L) return
        val tested = HashSet<Long>(first.map { it.id })
        val rest = NbProbe.deepPlan(NbPool.nodes(), selectedEntity(), NbConfig.IMPROVE_PLAN)
            .filter { it.id !in tested }
        if (rest.isEmpty()) return
        setStatus("后台深度探测 ${rest.size} 个…")
        val deep = NbProbe.test(rest, leftBudget) { done, total -> setStatus("深度测速 $done/$total") }
        notifyList()
        publishStats()
        val bestDeep = deep.filter { it.alive }.minByOrNull { it.ping }
        if (bestDeep != null) {
            val candidate = NbPool.nodeById(bestDeep.id)
            current = selectedEntity()
            if (candidate != null && NbElector.shouldSwitch(current, candidate)) {
                setStatus("切换最优节点: " + candidate.displayName())
                connectNode(candidate, startService = !DataStore.serviceState.started)
            }
        }
    }

    fun fullRefresh(force: Boolean = false) {
        val active = running
        if (active?.isActive == true) {
            if (!force) return
            active.cancel()
        }
        val token = flowToken.incrementAndGet()
        setPhase(Phase.INIT)
        running = scope.launch(Dispatchers.Default) {
            try {
                runConnectFlow(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logs.w(e)
                if (token == flowToken.get()) {
                    setStatus("连接流程失败：" + e.readableMessage)
                    setPhase(Phase.DISCONNECTED)
                }
            }
        }
    }

    private fun stale(token: Int): Boolean = token != flowToken.get()

    private suspend fun runConnectFlow(token: Int): ProxyEntity? {
        if (stale(token)) return null
        setPhase(Phase.INIT)
        setStatus("正在更新全部订阅源…")
        val synced = runCatching { syncSources(true, "更新 ") }.getOrDefault(0)
        if (stale(token)) return null
        setStatus("订阅已同步，新增 " + synced + " 条记录，正在合并节点池…")
        NbPool.prune()
        notifyList()
        publishStats()
        var nodes = NbPool.nodes()
        if (nodes.isEmpty()) {
            setStatus("节点池为空，请先在订阅源页添加订阅并更新")
            setPhase(Phase.DISCONNECTED)
            return null
        }
        setPhase(Phase.TESTING)
        val plan = NbProbe.deepPlan(nodes, null, NbConfig.MAX_POOL)
        setStatus("正在检测 " + plan.size + " 个节点的真实可用性…")
        val outcomes = NbProbe.test(plan, 0L) { done, total ->
            if (!stale(token)) setStatus("正在检测 " + done + "/" + total)
        }
        if (stale(token)) return null
        NbPool.applyOutcomes(outcomes)
        val dropped = applyHealth(outcomes)
        notifyList()
        publishStats()
        if (dropped > 0) {
            setStatus("已移除连续失效节点 " + dropped + " 个")
            NbEventLog.record("连接前清理连续失效节点 " + dropped + " 个")
        }
        if (stale(token)) return null
        nodes = NbPool.nodes()
        val best = chooseBest(nodes, outcomes)
        if (best == null) {
            setStatus("本轮未检测到可用节点，建议更换订阅源")
            setPhase(Phase.DISCONNECTED)
            return null
        }
        if (stale(token)) return null
        setStatus("连接 " + best.displayName())
        running = null
        connectNode(best, startService = true)
        if (phase == Phase.TESTING || phase == Phase.INIT) setPhase(Phase.CONNECTING)
        return best
    }

    private suspend fun applyHealth(outcomes: List<ProbeOutcome>): Int {
        val aliveCount = outcomes.count { it.alive }
        val dropKeys = HashSet<String>()
        for (outcome in outcomes) {
            val node = NbPool.nodeById(outcome.id) ?: continue
            val key = runCatching { NbParser.key(node.requireBean()) }.getOrNull() ?: continue
            if (outcome.alive) {
                NbHealthStore.markSuccess(key, outcome.ping)
            } else {
                NbHealthStore.markFail(key)
                if (NbHealthStore.health(key).fail >= NbConfig.DEAD_THRESHOLD) dropKeys.add(key)
            }
        }
        NbHealthStore.flush()
        if (dropKeys.isEmpty()) return 0
        if (aliveCount == 0) {
            NbEventLog.record("本轮全部节点探测失败，已跳过自动清理，避免网络异常导致误删")
            return 0
        }
        return runCatching { NbPool.deleteByKeys(dropKeys) }.getOrDefault(0)
    }

    private suspend fun chooseBest(nodes: List<ProxyEntity>, outcomes: List<ProbeOutcome>): ProxyEntity? {
        val lockId = NbPrefs.lockedId
        if (lockId != 0L) {
            val locked = NbPool.nodeById(lockId)
            if (locked != null && locked.status != NbStatus.DEAD) return locked
        }
        val aliveIds = outcomes.filter { it.alive }.map { it.id }.toSet()
        val alive = nodes.filter { it.id in aliveIds && it.status != NbStatus.DEAD }
        if (alive.isEmpty()) return null
        val fastest = alive.minByOrNull { if (it.ping > 0) it.ping else Int.MAX_VALUE } ?: return null
        val lastGood = NbPool.nodeById(NbHealthStore.lastGoodId())
        if (lastGood != null && lastGood.id in aliveIds && lastGood.ping > 0 &&
            lastGood.ping <= fastest.ping * 13 / 10
        ) {
            return lastGood
        }
        return fastest
    }

    fun deepRefresh() {
        val token = flowToken.incrementAndGet()
        running?.cancel()
        setPhase(Phase.TESTING)
        scope.launch(Dispatchers.Default) {
            try {
                if (stale(token)) return@launch
                setStatus("深度刷新: 全量同步订阅…")
                syncSources(true, "深度同步: ")
                val nodes = NbPool.nodes()
                if (nodes.isEmpty()) {
                    setStatus("订阅里没有解析到节点")
                    setPhase(Phase.DISCONNECTED)
                    return@launch
                }
                setStatus("清理与去重 ${nodes.size} 个节点…")
                NbPool.prune()
                notifyList()
                val plan = NbProbe.deepPlan(NbPool.nodes(), selectedEntity(), NbConfig.MAX_POOL)
                setStatus("深度测速 ${plan.size} 个节点…")
                val outcomes = NbProbe.test(plan, 0L) { done, total ->
                    if (!stale(token)) setStatus("深度测速 $done/$total")
                }
                if (stale(token)) return@launch
                notifyList()
                publishStats()
                if (stale(token)) return@launch
                val best = outcomes.filter { it.alive }.minByOrNull { it.ping }
                if (best != null) {
                    val candidate = NbPool.nodeById(best.id)
                    if (candidate != null && NbElector.shouldSwitch(selectedEntity(), candidate)) {
                        setStatus("已切到最优节点: " + candidate.displayName())
                        connectNode(candidate, startService = !DataStore.serviceState.started)
                    }
                } else {
                    setStatus("本轮没有探测到可用节点")
                }
                if (phase == Phase.TESTING) setPhase(Phase.CONNECTING)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logs.w(e)
                setStatus("深度刷新失败: " + e.readableMessage)
                setPhase(Phase.DISCONNECTED)
            }
        }
    }

    fun startAutoImprove() {
        if (!NbPrefs.autoImprove) return
        if (autoJob?.isActive == true) return
        autoJob = NbTask.launchHeavy {
            while (isActive) {
                delay(NbConfig.AUTO_IMPROVE_INTERVAL_MS)
                if (phase != Phase.CONNECTED) continue
                try {
                    val current = selectedEntity()
                    val nodes = NbPool.nodes()
                    if (current == null) continue
                    val key = runCatching { NbParser.key(current.requireBean()) }.getOrNull()
                    if (key != null && NbHealthStore.isDead(key)) {
                        val next = NbElector.nextAfterFailure(nodes, current.id)
                        if (next != null) {
                            setStatus("当前节点失效，切换到 " + next.displayName())
                            connectNode(next, startService = false)
                        }
                        continue
                    }
                    if (System.currentTimeMillis() - NbPrefs.lastCleanAt > 24L * 60L * 60L * 1000L) {
                        NbPrefs.lastCleanAt = System.currentTimeMillis()
                        val removed = NbPool.dropDead()
                        if (removed > 0) {
                            NbEventLog.record("每日清理失效节点 $removed 个")
                            notifyList()
                        }
                    }
                    val plan = NbProbe.quickPlan(nodes, current, 8)
                    val outcomes = NbProbe.test(plan)
                    val best = outcomes.filter { it.alive }.minByOrNull { it.ping }
                    if (best != null) {
                        val candidate = NbPool.nodeById(best.id)
                        if (candidate != null && NbElector.shouldSwitch(current, candidate)) {
                            setStatus("自动切到更快的节点: " + candidate.displayName())
                            connectNode(candidate, startService = false)
                        }
                    }
                    publishStats()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Logs.w(e)
                }
            }
        }
    }

    fun stopAutoImprove() {
        autoJob?.cancel()
        autoJob = null
    }

    private fun cancelBackgroundWork() {
        running?.cancel()
        running = null
        autoJob?.cancel()
        autoJob = null
        runCatching { DataStore.runningTest = false }
    }

    suspend fun testUrlBatch(
        list: List<ProxyEntity>,
        mode: NbProbe.Mode = NbProbe.Mode.URL,
    ): List<UrlTestResult> {
        val total = list.size
        val counter = java.util.concurrent.atomic.AtomicInteger(0)
        val outcomes = NbProbe.test(
            list,
            mode = mode,
            onItem = { item ->
                val done = counter.incrementAndGet()
                val tail = if (item.alive) " ${item.ping}ms" else " 失败"
                setStatus(mode.label + " $done/$total · ${item.name}$tail")
            },
            onProgress = { done, all -> setStatus(mode.label + " $done/$all") },
        )
        notifyList()
        publishStats()
        val byId = outcomes.associateBy { it.id }
        return list.mapNotNull { entity ->
            val outcome = byId[entity.id] ?: return@mapNotNull null
            UrlTestResult(entity, outcome.alive)
        }
    }

    data class UrlTestResult(val e: ProxyEntity, val alive: Boolean)

    suspend fun connectBest(): ProxyEntity? {
        val lockId = NbPrefs.lockedId
        if (lockId != 0L) {
            val locked = NbPool.nodeById(lockId)
            if (locked != null && locked.status != NbStatus.DEAD) {
                switchAndConnect(locked)
                return locked
            }
        }
        return runConnectFlow(flowToken.incrementAndGet())
    }

    suspend fun pickBest(groupId: Long?): ProxyEntity? {
        val nodes = if (groupId != null) NbPool.nodes().filter { it.groupId == groupId } else NbPool.nodes()
        return NbElector.pickInitial(nodes)
    }

    suspend fun dedupAll() {
        NbPool.prune()
        notifyList()
    }

    suspend fun switchAndConnect(entity: ProxyEntity) {
        flowToken.incrementAndGet()
        cancelBackgroundWork()
        if (DataStore.selectedProxy == entity.id && DataStore.serviceState.canStop) {
            NbUi.toast(io.nekohasekai.sagernet.ktx.app, io.nekohasekai.sagernet.ktx.app.getString(io.nekohasekai.sagernet.R.string.nobody_same_node, entity.displayName()))
            NbGuard.onUserConnect(entity)
            startAutoImprove()
            publishStats()
            return
        }
        setPhase(Phase.CONNECTING)
        NbHealthStore.setLastGoodId(entity.id)
        DataStore.selectedProxy = entity.id
        DataStore.selectedGroup = entity.groupId
        ProfileManager.postUpdate(entity)
        NbGuard.onUserConnect(entity)
        NbGuard.ensureRunning(scope)
        startAutoImprove()
        if (DataStore.serviceState.canStop) {
            SagerNet.reloadService()
        } else {
            SagerNet.startService()
        }
        publishStats()
    }

    suspend fun switchTo(entity: ProxyEntity) {
        NbHealthStore.setLastGoodId(entity.id)
        DataStore.selectedProxy = entity.id
        DataStore.selectedGroup = entity.groupId
        ProfileManager.postUpdate(entity)
        NbGuard.ensureRunning(scope)
        if (DataStore.serviceState.canStop) {
            SagerNet.reloadService()
        }
        publishStats()
    }

    suspend fun reconnectAfterDrop(entity: ProxyEntity, reason: String) {
        setPhase(Phase.CONNECTING)
        setStatus("$reason，正在换节点: " + entity.displayName())
        NbHealthStore.setLastGoodId(entity.id)
        DataStore.selectedProxy = entity.id
        DataStore.selectedGroup = entity.groupId
        ProfileManager.postUpdate(entity)
        NbGuard.ensureRunning(scope)
        if (DataStore.serviceState.canStop) {
            SagerNet.reloadService()
        } else {
            SagerNet.startService()
        }
        publishStats()
    }

    fun autoSyncIfStale() {
        NbTask.launchHeavy {
            try {
                if (NbSync.isBusy()) return@launchHeavy
                if (NbPrefs.syncWifiOnly && !NbCheckup.isWifi(app)) return@launchHeavy
                if (NbSources.staleSources().isEmpty()) return@launchHeavy
                val merged = syncSources(false, "自动同步: ")
                if (merged > 0) {
                    publishStats()
                    setStatus("已自动更新订阅，新增 $merged 个节点")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logs.w(e)
            }
        }
    }

    suspend fun reloadForAppProxyChanged() {
        if (DataStore.serviceState.canStop) {
            SagerNet.reloadRoute()
        }
    }

    fun stop() {
        flowToken.incrementAndGet()
        running?.cancel()
        running = null
        stopAutoImprove()
        NbGuard.onUserStop()
        SagerNet.stopService()
        setPhase(Phase.DISCONNECTED)
    }

    suspend fun allServers(): List<ProxyEntity> = NbPool.nodes()

    suspend fun selectedEntity(): ProxyEntity? {
        val id = DataStore.selectedProxy
        if (id <= 0) return null
        return NbPool.nodeById(id)
    }

    suspend fun allServersSorted(): List<ProxyEntity> {
        val list = NbPool.nodes().toMutableList()
        list.sortWith(compareBy({ it.status == STATUS_DEAD }, { if (it.ping > 0) it.ping else Int.MAX_VALUE }))
        return list
    }

    fun syncPhaseFromService() {
        if (DataStore.serviceState.connected) {
            setPhase(Phase.CONNECTED)
            NbGuard.ensureRunning(scope)
            startAutoImprove()
        } else if (!DataStore.serviceState.started) {
            if (phase == Phase.CONNECTED || phase == Phase.CONNECTING) setPhase(Phase.DISCONNECTED)
            stopAutoImprove()
        }
    }
}
