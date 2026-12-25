package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.nobody.NobodySubscriptions
import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object NbGuard {

    private const val TICK_MS = 3_000L
    private const val CONNECT_TIMEOUT_MS = 35_000L
    private const val STABLE_MS = 90_000L
    private const val MAX_DROP = 3
    private const val EGRESS_DELAY_MS = 4_000L

    private var job: Job? = null
    private var userStop = true
    private var wasConnected = false
    private var connectedSince = 0L
    private var connectingSince = 0L
    private var drops = 0
    private var lastActionAt = 0L
    private var scopeRef: CoroutineScope? = null
    private var egressChecked = false
    private var egressPending = false

    fun ensureRunning(scope: CoroutineScope) {
        scopeRef = scope
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(TICK_MS)
                try {
                    tick()
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Logs.w(t)
                }
            }
        }
    }

    fun onUserConnect(entity: ProxyEntity) {
        userStop = false
        drops = 0
        wasConnected = false
        connectingSince = 0L
        connectedSince = 0L
        egressChecked = false
        egressPending = false
        lastActionAt = System.currentTimeMillis()
    }

    fun onUserStop() {
        userStop = true
        egressChecked = false
        egressPending = false
        wasConnected = false
        drops = 0
        connectingSince = 0L
        connectedSince = 0L
    }

    fun isArmed(): Boolean = !userStop

    private suspend fun tick() {
        if (userStop) return
        if (!NbPrefs.autoHeal) return
        val now = System.currentTimeMillis()
        val state = DataStore.serviceState
        when {
            state == BaseService.State.Connected -> {
                if (!wasConnected) {
                    wasConnected = true
                    connectedSince = now
                }
                connectingSince = 0L
                if (drops > 0 && now - connectedSince > STABLE_MS) drops = 0
                if (!egressChecked && !egressPending && NbPrefs.egressCheck &&
                    NbPrefs.routeMode != NbRouteMode.DIRECT &&
                    now - connectedSince >= EGRESS_DELAY_MS
                ) {
                    startEgressCheck()
                }
            }
            state == BaseService.State.Connecting -> {
                if (connectingSince == 0L) connectingSince = now
                if (now - connectingSince >= CONNECT_TIMEOUT_MS && now - lastActionAt > CONNECT_TIMEOUT_MS) {
                    recover("连接超时")
                }
            }
            wasConnected -> recover("连接已断开")
        }
    }

    private fun startEgressCheck() {
        egressPending = true
        val host = scopeRef
        if (host == null) {
            egressPending = false
            return
        }
        host.launch(Dispatchers.Default) {
            val result = try {
                NbEgress.check()
            } catch (e: CancellationException) {
                egressPending = false
                throw e
            } catch (t: Throwable) {
                Logs.w(t)
                NbEgress.Result(false, 0L, "", t.javaClass.simpleName)
            } finally {
                egressPending = false
            }
            egressChecked = true
            if (result.ok) {
                NbEventLog.record(NbEgress.describe(result))
                val current = NobodySubscriptions.selectedEntity()
                if (current != null) {
                    try {
                        val ping = if (current.ping > 0) current.ping else result.ms.toInt()
                        val key = NbParser.key(current.requireBean())
                        NbHealthStore.markSuccess(key, ping)
                        NbHealthStore.markEgressOk(key)
                    } catch (t: Throwable) {
                        Logs.w(t)
                    }
                }
                return@launch
            }
            if (userStop) return@launch
            recover("出口不通（" + result.detail + "）")
        }
    }

    private suspend fun recover(reason: String) {
        wasConnected = false
        connectingSince = 0L
        connectedSince = 0L
        egressChecked = false
        egressPending = false
        lastActionAt = System.currentTimeMillis()
        drops++
        val current = NobodySubscriptions.selectedEntity()
        if (current != null) {
            val key = try {
                NbParser.key(current.requireBean())
            } catch (t: Throwable) {
                null
            }
            if (key != null) {
                if (reason.startsWith("出口不通")) {
                    NbHealthStore.markEgressFail(key)
                    NbHealthStore.markFail(key, 2)
                } else {
                    NbHealthStore.markFail(key)
                }
            }
        }
        if (drops > MAX_DROP) {
            NbEventLog.record("$reason · 连续断线，暂停自愈")
            NobodySubscriptions.reportStatus("$reason · 连续多次断线，自动重连已暂停")
            NobodySubscriptions.setPhase(NobodySubscriptions.Phase.DISCONNECTED)
            userStop = true
            return
        }
        val next = NbElector.nextAfterFailure(NbPool.nodes(), current?.id ?: -1L)
        if (next == null) {
            NbEventLog.record("$reason · 无备用节点")
            NobodySubscriptions.reportStatus("$reason · 没有可切换的备用节点")
            NobodySubscriptions.setPhase(NobodySubscriptions.Phase.DISCONNECTED)
            userStop = true
            return
        }
        NbEventLog.record("$reason · 换到 " + next.displayName())
        NobodySubscriptions.reconnectAfterDrop(next, reason)
    }
}
