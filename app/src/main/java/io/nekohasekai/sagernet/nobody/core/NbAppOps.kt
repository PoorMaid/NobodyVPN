package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

object NbAppOps {

    data class Outcome(val ok: Boolean, val channel: Int, val detail: String)

    fun isEnabled(context: Context, pkg: String): Boolean = readEnabled(context, pkg) ?: true

    fun readEnabled(context: Context, pkg: String): Boolean? = runCatching {
        val info = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getApplicationInfo(pkg, 0)
        }
        info.enabled
    }.getOrNull()

    fun installed(context: Context, pkg: String): Boolean = readEnabled(context, pkg) != null

    fun setEnabled(context: Context, pkg: String, enable: Boolean): Outcome {
        if (pkg.isBlank()) return Outcome(false, NbPriv.APP, "包名为空")
        val before = readEnabled(context, pkg) ?: return Outcome(false, NbPriv.APP, "系统读不到这个包，可能已被卸载或不在当前用户下")
        if (before == enable) {
            return Outcome(true, NbPriv.APP, if (enable) "本来就处于启用状态" else "本来就处于停用状态")
        }
        val command = if (enable) {
            "pm enable --user 0 " + NbPriv.quote(pkg)
        } else {
            "pm disable-user --user 0 " + NbPriv.quote(pkg)
        }
        var tried = NbPriv.APP
        var reason = "没有可用的特权通道"
        for (channel in intArrayOf(NbPriv.ROOT, NbPriv.SHIZUKU, NbPriv.DHIZUKU)) {
            if (!NbPriv.channelReady(context, channel)) continue
            tried = channel
            val result = NbPriv.exec(context, command, channel, 20)
            if (settled(context, pkg, enable)) {
                return Outcome(true, channel, NbPriv.label(channel) + " 执行成功")
            }
            reason = describe(result)
        }
        if (tried == NbPriv.APP) {
            return Outcome(false, NbPriv.APP, reason)
        }
        return Outcome(false, tried, reason)
    }

    private fun settled(context: Context, pkg: String, enable: Boolean): Boolean {
        repeat(8) {
            if (readEnabled(context, pkg) == enable) return true
            runCatching { Thread.sleep(200L) }
        }
        return readEnabled(context, pkg) == enable
    }

    fun describe(result: NbPriv.Result): String {
        val text = result.output.trim()
        val head = when {
            text.contains("Permission Denial", true) -> "被系统拒绝：缺少特权"
            text.contains("Unknown package", true) || text.contains("not found", true) -> "系统里找不到这个包"
            text.contains("cannot", true) || text.contains("failed", true) -> "系统拒绝该操作"
            text.isBlank() && result.code == 0 -> "命令返回成功，但系统状态没有变化"
            text.isBlank() -> "命令没有输出"
            else -> text
        }
        val tail = if (result.code > 0) "（code " + result.code + "）" else ""
        return head.lineSequence().take(2).joinToString(" ").take(160) + tail
    }
}