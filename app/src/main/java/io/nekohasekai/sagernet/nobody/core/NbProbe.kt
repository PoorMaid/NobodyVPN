package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.bg.proto.UrlTest
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

object NbProbe {

    enum class Mode(val label: String) {
        TCPING("TCPing"),
        URL("URL Test"),
        GOOGLE("Google"),
    }

    const val GOOGLE_PROBE_URL = "https://www.google.com/generate_204"

    private fun concurrency(): Int = NbPrefs.probeConcurrency.coerceIn(1, 32)

    fun tcpPing(entity: ProxyEntity, timeout: Int): Int {
        val bean = runCatching { entity.requireBean() }.getOrNull() ?: return -1
        val host = bean.serverAddress
        val port = bean.serverPort ?: 0
        if (host.isNullOrBlank() || port <= 0) return -1
        val started = System.currentTimeMillis()
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeout)
            }
            (System.currentTimeMillis() - started).toInt().coerceAtLeast(1)
        } catch (e: Throwable) {
            -1
        }
    }

    private suspend fun urlProbe(entity: ProxyEntity, timeout: Int): Int {
        val first = try {
            UrlTest(timeout).doTest(entity)
        } catch (e: Throwable) {
            Logs.d("probe failed: ${e.message}")
            -1
        }
        if (first >= 0) return first
        return try {
            UrlTest(timeout, NbConfig.FALLBACK_PROBE_URL).doTest(entity)
        } catch (e: Throwable) {
            Logs.d("probe retry failed: ${e.message}")
            -1
        }
    }

    private suspend fun googleProbe(entity: ProxyEntity, timeout: Int): Int {
        val result = try {
            UrlTest(timeout, GOOGLE_PROBE_URL).doTest(entity)
        } catch (e: Throwable) {
            Logs.d("google probe failed: ${e.message}")
            -1
        }
        if (result >= 0) return result
        return try {
            UrlTest(timeout, "https://www.google.com/generate_204").doTest(entity)
        } catch (e: Throwable) {
            -1
        }
    }

    suspend fun test(
        list: List<ProxyEntity>,
        budgetMs: Long = 0L,
        mode: Mode = Mode.URL,
        onItem: ((ProbeOutcome) -> Unit)? = null,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ): List<ProbeOutcome> {
        if (list.isEmpty()) return emptyList()
        val startedAt = System.currentTimeMillis()
        val outcomes = Collections.synchronizedList(ArrayList<ProbeOutcome>(list.size))
        val sem = Semaphore(concurrency())
        val done = AtomicInteger(0)
        val total = list.size
        for (batch in list.chunked(NbConfig.PROBE_BATCH)) {
            if (budgetMs > 0L && System.currentTimeMillis() - startedAt > budgetMs) break
            coroutineScope {
                batch.map { entity ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            if (budgetMs > 0L && System.currentTimeMillis() - startedAt > budgetMs) return@withPermit
                            val timeout = NbPrefs.probeTimeoutMs
                            val delayMs = when (mode) {
                                Mode.TCPING -> tcpPing(entity, timeout)
                                Mode.GOOGLE -> googleProbe(entity, timeout)
                                else -> urlProbe(entity, timeout)
                            }
                            val alive = delayMs >= 0
                            val ping = if (alive) delayMs.coerceAtLeast(1) else 0
                            val key = runCatching { NbParser.key(entity.requireBean()) }.getOrNull()
                            if (key != null) {
                                if (alive) NbHealthStore.markSuccess(key, ping) else NbHealthStore.markFail(key)
                            }
                            entity.ping = ping
                            entity.status = if (alive) NbStatus.AVAILABLE else NbStatus.DEAD
                            val outcome = ProbeOutcome(entity.id, entity.displayName(), alive, ping)
                            outcomes.add(outcome)
                            runCatching { onItem?.invoke(outcome) }
                            val current = done.incrementAndGet()
                            if (current == total || current % 2 == 0) onProgress?.invoke(current, total)
                        }
                    }
                }.awaitAll()
            }
            if (batch.size >= NbConfig.PROBE_BATCH) delay(NbConfig.PROBE_BATCH_GAP_MS)
        }
        NbHealthStore.lastProbeAt = System.currentTimeMillis()
        NbHealthStore.flush()
        val result = outcomes.toList()
        NbPool.applyOutcomes(result)
        return result
    }

    fun quickPlan(nodes: List<ProxyEntity>, current: ProxyEntity?, limit: Int = NbConfig.QUICK_PLAN): List<ProxyEntity> {
        val plan = ArrayList<ProxyEntity>(limit + 1)
        if (current != null) plan.add(current)
        for (candidate in NbElector.candidates(nodes, current, limit)) {
            if (plan.size >= limit + 1) break
            plan.add(candidate)
        }
        return plan
    }

    fun deepPlan(nodes: List<ProxyEntity>, current: ProxyEntity?, limit: Int = NbConfig.IMPROVE_PLAN): List<ProxyEntity> {
        val plan = ArrayList<ProxyEntity>(limit)
        if (current != null) plan.add(current)
        val rest = nodes.filter { it.id != current?.id }
            .sortedWith(
                compareBy(
                    { it.status == NbStatus.DEAD },
                    { if (it.ping > 0) it.ping else Int.MAX_VALUE },
                    { it.userOrder },
                )
            )
        for (entity in rest) {
            if (plan.size >= limit) break
            plan.add(entity)
        }
        return plan
    }
}
