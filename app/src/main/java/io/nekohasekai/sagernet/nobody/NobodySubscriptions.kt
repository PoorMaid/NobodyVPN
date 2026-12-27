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
        running = scope.launch(Dispatchers.Default) {
            try {
                setPhase(Phase.INIT)
                setStatus("读取本地节点池…")
                var nodes = NbPool.nodes()
                publishStats()
                var picked = NbElector.pickInitial(nodes)
                if (picked == null) {
                    setStatus("节点池为空，正在拉取订阅…")
                    syncSources(true)
                    nodes = NbPool.nodes()
                    picked = NbElector.pickInitial(nodes)
                }
                if (picked == null) {
                    setStatus("没有可用节点，请到订阅源页检查")
                    setPhase(Phase.DISCONNECTED)
                    return@launch
                }
                setStatus("连接 " + picked.displayName())
                connectNode(picked, startService = true)
                setPhase(Phase.TESTING)
                optimizeOnce(forceNetwork = force, budgetMs = NbConfig.IMPROVE_BUDGET_MS)
                notifyList()
                publishStats()
                if (phase == Phase.TESTING) setPhase(Phase.CONNECTING)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logs.w(e)
                setStatus("刷新失败: " + e.readableMessage)
                setPhase(Phase.DISCONNECTED)
            }
        }
    }

    fun deepRefresh() {
        running?.cancel()
        scope.launch(Dispatchers.Default) {
            try {
                setPhase(Phase.TESTING)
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
                val outcomes = NbProbe.test(plan, 0L) { done, total -> setStatus("深度测速 $done/$total") }
                notifyList()
                publishStats()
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
        val best = pickBest(null) ?: return null
        switchAndConnect(best)
        return best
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
