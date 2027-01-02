package io.nekohasekai.sagernet.nobody.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet

object NbKqNotify {

    private const val CHANNEL = "nb_kq"
    private var channelReady = false

    private fun context(): Context? = runCatching { SagerNet.application }.getOrNull()

    private fun ensure(context: Context) {
        if (channelReady) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(CHANNEL, "快程序通知", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "快程序发起的提醒与结果通知"
                setShowBadge(true)
            }
            manager?.createNotificationChannel(channel)
        }
        channelReady = true
    }

    fun notify(context: Context, title: String, text: String, event: String = "", pkg: String = ""): Boolean {
        if (!NbPerm.notifyGranted(context)) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        ensure(context)
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_baseline_download_24)
            .setContentTitle(title.ifBlank { "快程序" })
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        val tap = Intent(context, io.nekohasekai.sagernet.nobody.browser.NbKqRunActivity::class.java)
            .putExtra("pkg", pkg)
            .putExtra("nb_kq_event", event)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        } else {
            android.app.PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pending = runCatching {
            android.app.PendingIntent.getActivity(context, (pkg.hashCode() and 0x00FFFFFF), tap, flags)
        }.getOrNull()
        if (pending != null) builder.setContentIntent(pending)
        return runCatching {
            NotificationManagerCompat.from(context).notify((System.currentTimeMillis() % 100000).toInt(), builder.build())
            true
        }.getOrDefault(false)
    }

    fun viaApp(title: String, text: String): Boolean {
        val context = context() ?: return false
        return notify(context, title, text)
    }
}
