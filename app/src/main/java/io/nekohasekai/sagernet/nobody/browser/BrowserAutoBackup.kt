package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserCloud

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.net.ConnectivityManager
import io.nekohasekai.sagernet.nobody.core.NbTask
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object BrowserAutoBackup {

    private const val INTERVAL = 6 * 60 * 60 * 1000L

    private val running = AtomicBoolean(false)

    fun kinds(): Set<String> {
        val saved = BrowserStore.syncKinds.split(",").filter { it.isNotBlank() }
        val valid = saved.filter { it in BrowserBackup.allKinds }
        val base = if (valid.isEmpty()) BrowserBackup.allKinds.toSet() else valid.toSet()
        return base - BrowserBackup.DATA_CACHE
    }

    fun due(): Boolean {
        if (!BrowserStore.autoSync) return false
        if (BrowserStore.githubToken.isBlank()) return false
        val last = BrowserStore.syncAt
        if (last <= 0L) return true
        return System.currentTimeMillis() - last >= INTERVAL
    }

    fun online(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)

    fun schedule(context: Context) {
        if (!due()) return
        if (!online(context)) return
        if (!running.compareAndSet(false, true)) return
        val app = context.applicationContext
        NbTask.io {
            val temp = File(app.cacheDir, "auto-" + System.currentTimeMillis() + ".zip")
            runCatching {
                BrowserBackup.export(app, temp, kinds())
                BrowserCloud.upload(BrowserStore.githubToken, BrowserStore.githubRepo, temp, BrowserStore.cloudKeep)
            }.onSuccess {
                BrowserStore.syncAt = System.currentTimeMillis()
            }
            temp.delete()
            running.set(false)
        }
    }

    fun describe(): String {
        if (!BrowserStore.autoSync) return "未开启"
        if (BrowserStore.githubToken.isBlank()) return "未连接账号"
        val last = BrowserStore.syncAt
        if (last <= 0L) return "等待首次备份"
        return "上次 " + BrowserCloud.timeText(last)
    }
}