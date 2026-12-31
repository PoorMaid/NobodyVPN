package io.nekohasekai.sagernet.nobody.core

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicInteger

object NbPools {

    fun fixed(name: String, size: Int): ExecutorService {
        val count = size.coerceIn(1, 16)
        return Executors.newFixedThreadPool(count, factory(name))
    }

    fun factory(name: String): ThreadFactory {
        val seq = AtomicInteger(0)
        return ThreadFactory { runnable ->
            Thread(runnable, name + "-" + seq.incrementAndGet()).apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY
            }
        }
    }

    fun <T> parallel(items: List<T>, limit: Int, name: String, block: (T) -> Unit) {
        if (items.isEmpty()) return
        if (items.size == 1) {
            runCatching { block(items[0]) }
            return
        }
        val pool = fixed(name, minOf(items.size, limit))
        try {
            val latch = java.util.concurrent.CountDownLatch(items.size)
            for (item in items) {
                runCatching {
                    pool.execute {
                        try {
                            block(item)
                        } finally {
                            latch.countDown()
                        }
                    }
                }.onFailure { latch.countDown() }
            }
            latch.await()
        } finally {
            pool.shutdownNow()
        }
    }
}
