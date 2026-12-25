package io.nekohasekai.sagernet.nobody.core

object NbSession {

    data class Snapshot(
        val active: Boolean,
        val seconds: Long,
        val up: Long,
        val down: Long,
        val connects: Int,
    )

    private val lock = Any()

    private var active = false
    private var startedAt = 0L
    private var elapsed = 0L
    private var baseUp = 0L
    private var baseDown = 0L
    private var frozenUp = 0L
    private var frozenDown = 0L
    private var connects = 0

    fun sync(connected: Boolean) {
        synchronized(lock) {
            if (connected) open() else close()
        }
    }

    fun snapshot(): Snapshot = synchronized(lock) {
        val now = System.currentTimeMillis()
        val usage = NbUsage.snapshot()
        val liveUp = if (active) (usage.totalUp - baseUp).coerceAtLeast(0L) else 0L
        val liveDown = if (active) (usage.totalDown - baseDown).coerceAtLeast(0L) else 0L
        val liveSeconds = if (active) (now - startedAt) / 1000L else 0L
        Snapshot(
            active = active,
            seconds = elapsed + liveSeconds,
            up = frozenUp + liveUp,
            down = frozenDown + liveDown,
            connects = connects,
        )
    }

    private fun open() {
        if (active) return
        val usage = NbUsage.snapshot()
        active = true
        startedAt = System.currentTimeMillis()
        baseUp = usage.totalUp
        baseDown = usage.totalDown
        connects += 1
    }

    private fun close() {
        if (!active) return
        val now = System.currentTimeMillis()
        val usage = NbUsage.snapshot()
        elapsed += (now - startedAt) / 1000L
        frozenUp += (usage.totalUp - baseUp).coerceAtLeast(0L)
        frozenDown += (usage.totalDown - baseDown).coerceAtLeast(0L)
        active = false
    }
}