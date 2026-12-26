package io.nekohasekai.sagernet.nobody.core

object NbStatus {
    const val UNKNOWN = 0
    const val AVAILABLE = 1
    const val DEAD = 2
}

object NbConfig {
    const val MAIN_GROUP = "Nobody-主池"
    const val MAX_POOL = 1200
    const val DEAD_THRESHOLD = 3
    const val FALLBACK_PROBE_URL = "https://cp.cloudflare.com/generate_204"
    const val DEAD_COOLDOWN_MS = 12L * 60L * 60L * 1000L
    const val DEAD_RETENTION_MS = 7L * 24L * 60L * 60L * 1000L
    const val EGRESS_BAD_WINDOW_MS = 30L * 60L * 1000L
    const val SOURCE_FRESH_MS = 6L * 60L * 60L * 1000L
    const val SOURCE_MIN_INTERVAL_MS = 15L * 60L * 1000L
    const val SOURCE_CACHE_KEEP_MS = 7L * 24L * 60L * 60L * 1000L
    const val FETCH_TIMEOUT_MS = 9_000L
    const val FETCH_SOURCE_BUDGET_MS = 22_000L
    const val FETCH_MAX_MIRRORS = 3
    const val PROBE_CONCURRENCY = 6
    const val PROBE_BATCH = 12
    const val PROBE_BATCH_GAP_MS = 200L
    const val QUICK_PLAN = 16
    const val IMPROVE_PLAN = 80
    const val IMPROVE_BUDGET_MS = 90_000L
    const val SWITCH_RATIO = 0.75f
    const val SWITCH_MIN_OK = 2
    const val AUTO_IMPROVE_INTERVAL_MS = 15L * 60L * 1000L
}

data class NodeHealth(
    var ok: Int = 0,
    var fail: Int = 0,
    var lastPing: Int = 0,
    var lastTestAt: Long = 0L,
    var lastOkAt: Long = 0L,
    var deadUntil: Long = 0L,
    var egressFail: Int = 0,
    var egressOkAt: Long = 0L,
    var egressFailAt: Long = 0L,
) {
    val isDead: Boolean get() = deadUntil > System.currentTimeMillis()

    val egressBad: Boolean
        get() {
            if (egressFail <= 0 || egressFailAt <= 0L) return false
            if (egressOkAt >= egressFailAt) return false
            return System.currentTimeMillis() - egressFailAt < NbConfig.EGRESS_BAD_WINDOW_MS
        }
}

data class ProbeOutcome(
    val id: Long,
    val name: String,
    val alive: Boolean,
    val ping: Int,
)

data class PoolStats(
    val total: Int = 0,
    val alive: Int = 0,
    val unknown: Int = 0,
    val dead: Int = 0,
    val currentName: String? = null,
    val currentPing: Int = 0,
    val lastProbeAt: Long = 0L,
)

data class SourceHealth(
    val lastOkAt: Long = 0L,
    val lastTryAt: Long = 0L,
    val failCount: Int = 0,
    val nodeCount: Int = 0,
    val lastError: String? = null,
) {
    val backoffUntil: Long
        get() = when {
            failCount <= 0 -> 0L
            failCount == 1 -> lastTryAt + NbConfig.SOURCE_MIN_INTERVAL_MS
            failCount == 2 -> lastTryAt + 60L * 60L * 1000L
            else -> lastTryAt + 6L * 60L * 60L * 1000L
        }
}
