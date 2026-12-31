package io.nekohasekai.sagernet.nobody.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet

object NbDownloadNotify {

    private const val CHANNEL = "nb_download"
    private const val ID_PROGRESS = 0x4E90
    private const val ID_RESULT = 0x4E91

    private var channelReady = false
    private var lastAt = 0L

    private fun context(): Context? = runCatching { SagerNet.application }.getOrNull()

    private fun ensure(context: Context) {
        if (channelReady) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(CHANNEL, "文件下载", NotificationManager.IMPORTANCE_LOW).apply {
                description = "下载进度与下载结果提示"
                setShowBadge(false)
                enableVibration(false)
            }
            manager?.createNotificationChannel(channel)
        }
        channelReady = true
    }

    fun canNotify(context: Context): Boolean {
        if (!NbPerm.notifyGranted(context)) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun builder(context: Context): NotificationCompat.Builder =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_baseline_download_24)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

    fun progress(running: Int, done: Long, total: Long, name: String) {
        val context = context() ?: return
        if (!canNotify(context)) return
        val now = System.currentTimeMillis()
        if (now - lastAt < 1000L) return
        lastAt = now
        ensure(context)
        val builder = builder(context)
            .setContentTitle(if (running > 1) "正在下载 " + running + " 个任务" else "正在下载")
            .setOngoing(true)
        if (total > 0L) {
            val percent = ((done * 100L) / total).toInt().coerceIn(0, 100)
            builder.setContentText(name + " · " + percent + "% · " + NbFmt.size(done) + " / " + NbFmt.size(total))
            builder.setProgress(100, percent, false)
        } else {
            builder.setContentText(name)
            builder.setProgress(0, 0, true)
        }
        runCatching { NotificationManagerCompat.from(context).notify(ID_PROGRESS, builder.build()) }
    }

    fun result(name: String, ok: Boolean, message: String) {
        val context = context() ?: return
        if (!canNotify(context)) return
        ensure(context)
        val builder = builder(context)
            .setContentTitle(if (ok) "下载完成" else "下载失败")
            .setContentText(if (ok) name else name + (if (message.isBlank()) "" else " · " + message))
            .setOngoing(false)
            .setAutoCancel(true)
        runCatching { NotificationManagerCompat.from(context).notify(ID_RESULT, builder.build()) }
    }

    fun cancel() {
        val context = context() ?: return
        runCatching { NotificationManagerCompat.from(context).cancel(ID_PROGRESS) }
    }
}
