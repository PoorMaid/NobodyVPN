package io.nekohasekai.sagernet.nobody.core

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

object NbTask {

    private val counter = AtomicInteger(0)

    private fun newPool(prefix: String, size: Int) = Executors.newFixedThreadPool(size) { runnable ->
        Thread(runnable, "$prefix-${counter.incrementAndGet()}").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val light = newPool("nobody", 3)
    private val heavy = newPool("nobody-heavy", 2)
    private val rules = newPool("nobody-rules", 1)

    private val lightActive = AtomicInteger(0)
    private val heavyActive = AtomicInteger(0)
    private val rulesActive = AtomicInteger(0)

    private val guard = CoroutineExceptionHandler { _, error ->
        runCatching {
            io.nekohasekai.sagernet.nobody.core.NbEventLog.record(
                "[后台异常] " + (error.javaClass.simpleName + ": " + (error.message ?: "" )).take(200)
            )
        }
        runCatching { android.util.Log.w("NobodyTask", "后台任务异常", error) }
    }

    val scope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + guard + light + CoroutineName("nobody"))
    }

    val heavyScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + guard + heavy + CoroutineName("nobody-heavy"))
    }

    val rulesScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + guard + rules + CoroutineName("nobody-rules"))
    }

    fun launch(block: suspend CoroutineScope.() -> Unit): Job = track(scope.launch(block = block), lightActive)

    fun io(block: suspend () -> Unit): Job = track(scope.launch { block() }, lightActive)

    fun launchHeavy(block: suspend CoroutineScope.() -> Unit): Job =
        track(heavyScope.launch(block = block), heavyActive)

    fun launchRules(block: suspend CoroutineScope.() -> Unit): Job =
        track(rulesScope.launch(block = block), rulesActive)

    private fun track(job: Job, gauge: AtomicInteger): Job {
        gauge.incrementAndGet()
        job.invokeOnCompletion { gauge.decrementAndGet() }
        return job
    }

    fun snapshot(): String {
        return "轻通道 3 线程 · 活跃 " + lightActive.get() +
            " / 重通道 2 线程 · 活跃 " + heavyActive.get() +
            " / 规则通道 1 线程 · 活跃 " + rulesActive.get()
    }
}