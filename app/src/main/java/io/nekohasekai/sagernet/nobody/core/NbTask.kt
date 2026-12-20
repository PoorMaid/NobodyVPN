package io.nekohasekai.sagernet.nobody.core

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

    private val dispatcher by lazy {
        Executors.newFixedThreadPool(3) { runnable ->
            Thread(runnable, "nobody-bg-${counter.incrementAndGet()}").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }

    val scope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + dispatcher + CoroutineName("nobody"))
    }

    fun launch(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(block = block)

    fun io(block: suspend () -> Unit): Job = scope.launch { block() }
}
