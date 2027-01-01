package io.nekohasekai.sagernet.nobody.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import io.nekohasekai.sagernet.nobody.NbUi

class NbInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_ID, -1)
        val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME).orEmpty()
        val ok = status == PackageInstaller.STATUS_SUCCESS
        val text = when {
            ok -> "安装完成" + if (pkg.isBlank()) "" else "：" + pkg
            status == PackageInstaller.STATUS_PENDING_USER_ACTION -> "等待用户确认"
            else -> "安装失败" + if (message.isBlank()) "" else "：" + message.take(120)
        }
        NbLog.add("install", "Dhizuku 会话 " + id + " " + name + " " + text)
        runCatching { NbUi.toast(context, "Dhizuku " + text) }
    }

    companion object {
        const val EXTRA_ID = "nb_install_session"
        const val EXTRA_NAME = "nb_install_name"
    }
}
