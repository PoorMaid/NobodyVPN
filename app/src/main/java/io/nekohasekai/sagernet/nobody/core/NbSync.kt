package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.nobody.NobodySubscriptions
import kotlinx.coroutines.delay

object NbSync {

    data class Outcome(
        val added: Int,
        val failed: Map<String, String>,
        val proxyRetried: Int,
        val proxyFixed: Int,
        val restarted: Boolean,
    )

    private val busy = java.util.concurrent.atomic.AtomicBoolean(false)

    fun isBusy(): Boolean = busy.get()

    suspend fun syncAll(
        onProgress: ((done: Int, total: Int, name: String, added: Int) -> Unit)? = null,
        onStage: ((text: String) -> Unit)? = null,
    ): Outcome {
        if (!busy.compareAndSet(false, true)) {
            return Outcome(0, mapOf("busy" to "sync already running"), 0, 0, false)
        }
        try {
            return syncAllLocked(onProgress, onStage)
        } finally {
            busy.set(false)
        }
    }

    private suspend fun syncAllLocked(
        onProgress: ((done: Int, total: Int, name: String, added: Int) -> Unit)? = null,
        onStage: ((text: String) -> Unit)? = null,
    ): Outcome {
        val sources = NbSources.enabledSources()
        val total = sources.size
        var added = 0
        var done = 0
        val failed = LinkedHashMap<String, String>()

        for (source in sources) {
            done++
            onProgress?.invoke(done, total, source.name, added)
            val reason = pull(source, force = true) { added += it }
            if (reason != null) failed[source.name] = reason
        }

        var proxyRetried = 0
        var proxyFixed = 0
        var restarted = false

        if (failed.isNotEmpty() && NbPrefs.syncViaProxy) {
            val pending = sources.filter { failed.containsKey(it.name) }
            proxyRetried = pending.size
            val alreadyConnected = NobodySubscriptions.phase == NobodySubscriptions.Phase.CONNECTED
            onStage?.invoke("直连失败 " + pending.size + " 个源，准备走代理重试…")
            if (alreadyConnected || ensureConnected(onStage)) {
                restarted = !alreadyConnected
                onStage?.invoke("已连上节点，重试失败源…")
                retry(pending, failed) { added += it; proxyFixed += 1 }
            }
            if (failed.isNotEmpty()) {
                onStage?.invoke("换一个可用节点再试…")
                if (switchToAnother()) {
                    val again = sources.filter { failed.containsKey(it.name) }
                    retry(again, failed) { added += it; proxyFixed += 1 }
                }
            }
        }

        runCatching { NbPool.prune() }
        return Outcome(added, failed, proxyRetried, proxyFixed, restarted)
    }

    private suspend fun retry(
        list: List<NbSource>,
        failed: MutableMap<String, String>,
        onAdded: (Int) -> Unit,
    ) {
        for (source in list) {
            val reason = pull(source, force = true, onAdded = onAdded)
            if (reason == null) failed.remove(source.name) else failed[source.name] = reason
        }
    }

    private suspend fun pull(
        source: NbSource,
        force: Boolean,
        onAdded: (Int) -> Unit,
    ): String? {
        var reason: String? = null
        runCatching {
            val result = NbFetcher.fetch(source, force)
            val text = result.text
            if (text != null) {
                val beans = NbParser.parse(text)
                val stat = NbPool.mergeStat(beans, source.id)
                if (stat.added > 0) onAdded(stat.added)
            } else {
                reason = result.error ?: "内容为空"
            }
        }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
            reason = it.message ?: it.javaClass.simpleName
        }
        return reason
    }

    private suspend fun ensureConnected(onStage: ((String) -> Unit)? = null): Boolean {
        if (NobodySubscriptions.phase == NobodySubscriptions.Phase.CONNECTED) return false
        onStage?.invoke("正在自动连接一个能用的节点…")
        val node = runCatching { NobodySubscriptions.connectBest() }.getOrNull() ?: return false
        if (node.id <= 0L) return false
        return awaitConnected(12_000L)
    }

    private suspend fun switchToAnother(): Boolean {
        val list = runCatching { NobodySubscriptions.allServersSorted() }.getOrDefault(emptyList())
        val current = DataStore.selectedProxy
        val next = list.firstOrNull { it.id != current && it.status == NbStatus.AVAILABLE }
            ?: list.firstOrNull { it.id != current }
            ?: return false
        runCatching { NobodySubscriptions.switchAndConnect(next) }.onFailure { return false }
        return awaitConnected(12_000L)
    }

    private suspend fun awaitConnected(timeoutMs: Long): Boolean {
        val startedAt = System.currentTimeMillis()
        while (System.currentTimeMillis() - startedAt < timeoutMs) {
            if (NobodySubscriptions.phase == NobodySubscriptions.Phase.CONNECTED) return true
            delay(400L)
        }
        return NobodySubscriptions.phase == NobodySubscriptions.Phase.CONNECTED
    }
}