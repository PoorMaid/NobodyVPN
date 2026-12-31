package io.nekohasekai.sagernet.nobody.core

import android.os.Handler
import android.os.Looper

object NbMain {

    private val handler = Handler(Looper.getMainLooper())

    fun handler(): Handler = handler

    fun isMain(): Boolean = Looper.myLooper() == Looper.getMainLooper()

    fun post(block: () -> Unit) {
        if (isMain()) {
            block()
        } else {
            handler.post(block)
        }
    }

    fun postSafe(block: () -> Unit) {
        val task = Runnable { runCatching { block() } }
        if (isMain()) {
            task.run()
        } else {
            handler.post(task)
        }
    }

    fun postDelayed(delayMillis: Long, block: () -> Unit) {
        handler.postDelayed({ runCatching { block() } }, delayMillis)
    }
}
