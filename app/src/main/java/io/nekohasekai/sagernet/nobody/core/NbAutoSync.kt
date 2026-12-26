package io.nekohasekai.sagernet.nobody.core

import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.nobody.NobodySubscriptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

object NbAutoSync {

    private const val TICK_MS = 5L * 60L * 1000L

    private var job: Job? = null

    @Volatile
    private var lastRunAt = 0L

    fun start() {
        if (job?.isActive == true) return
        job = NbTask.launchHeavy {
            while (isActive) {
                try {
                    tick()
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Logs.w(t)
                }
                delay(TICK_MS)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    fun lastRun(): Long = lastRunAt

    suspend fun tick(force: Boolean = false) {
        coroutineContext.ensureActive()
        if (!NbPrefs.autoSync && !force) return
        if (NbPrefs.syncWifiOnly && !NbCheckup.isWifi(app)) return
        if (NbSources.staleSources().isEmpty()) return
        lastRunAt = System.currentTimeMillis()
        NobodySubscriptions.autoSyncIfStale()
    }
}