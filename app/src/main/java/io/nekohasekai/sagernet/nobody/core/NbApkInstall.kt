package io.nekohasekai.sagernet.nobody.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.nekohasekai.sagernet.nobody.NbUi
import java.io.File

object NbApkInstall {

    data class Outcome(val ok: Boolean, val channel: String, val message: String)

    fun channelName(channel: Int): String = when (channel) {
        NbPriv.ROOT -> "Root"
        NbPriv.SHIZUKU -> "Shizuku"
        NbPriv.DHIZUKU -> "Dhizuku"
        else -> "系统安装器"
    }

    fun best(context: Context): Int = NbPriv.firstProcessChannel(context)

    fun canSilent(context: Context): Boolean = best(context) != NbPriv.APP

    fun describe(context: Context): String {
        val channel = best(context)
        return if (channel == NbPriv.APP) "系统安装器（未检测到提权通道）" else channelName(channel) + " 静默安装"
    }

    fun silent(context: Context, file: File): Outcome {
        val channel = best(context)
        if (channel == NbPriv.APP) return Outcome(false, "系统安装器", "没有可用的提权通道")
        if (!file.isFile || file.length() < 1024L) return Outcome(false, channelName(channel), "安装包不存在或内容异常")
        val label = channelName(channel)
        val remote = "/data/local/tmp/nb_" + System.currentTimeMillis() + ".apk"
        val push = NbPriv.exec(
            context,
            "cp \"" + file.absolutePath + "\" " + remote + " && chmod 644 " + remote,
            channel,
            60,
        )
        if (!push.ok) {
            return Outcome(false, label, "复制安装包到临时目录失败：" + push.output.trim().take(90))
        }
        val result = NbPriv.exec(
            context,
            "pm install -r -d " + remote + " 2>&1; rm -f " + remote,
            channel,
            240,
        )
        val text = result.output.trim()
        val failed = text.contains("Failure", true) || text.contains("Exception", true) || text.contains("Error", true)
        val success = text.contains("Success", true) && !failed
        return if (success) {
            Outcome(true, label, "已通过 " + label + " 静默安装完成")
        } else {
            Outcome(false, label, text.take(200).ifBlank { label + " 静默安装无返回结果" })
        }
    }

    fun system(activity: Activity, file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(activity, activity.packageName + ".cache", file)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(intent)
        }.onFailure {
            NbUi.toast(activity, "启动系统安装器失败：" + (it.message ?: it.javaClass.simpleName))
        }
    }

    fun install(activity: Activity, file: File, onDone: (Outcome) -> Unit) {
        val channel = best(activity)
        if (channel == NbPriv.APP) {
            system(activity, file)
            onDone(Outcome(true, "系统安装器", "已交给系统安装器"))
            return
        }
        NbTask.io {
            val outcome = silent(activity, file)
            NbUi.postAlive(activity) {
                if (!outcome.ok) system(activity, file)
                onDone(outcome)
            }
        }
    }
}
