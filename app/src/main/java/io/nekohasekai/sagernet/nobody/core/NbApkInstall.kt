package io.nekohasekai.sagernet.nobody.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.browser.BrowserStore
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

object NbApkInstall {

    data class Outcome(val ok: Boolean, val channel: String, val message: String)

    private val INSTALLER_X = arrayOf(
        "com.rosan.installer.x.revived",
        "com.rosan.installer.x",
        "com.rosan.installer.revivemod",
        "com.rosan.installer",
        "com.rosan.installer.debug",
    )

    fun channelName(channel: Int): String = when (channel) {
        NbPriv.ROOT -> "Root"
        NbPriv.SHIZUKU -> "Shizuku"
        NbPriv.DHIZUKU -> "Dhizuku"
        else -> "系统安装器"
    }

    fun best(context: Context): Int = NbPriv.firstProcessChannel(context)

    fun canSilent(context: Context): Boolean = best(context) != NbPriv.APP

    fun installerX(context: Context): String? {
        for (pkg in INSTALLER_X) {
            val found = runCatching {
                context.packageManager.getLaunchIntentForPackage(pkg) != null
            }.getOrDefault(false)
            if (found) return pkg
        }
        return null
    }

    fun mode(): String = BrowserStore.apkInstallMode

    fun describe(context: Context): String {
        val channel = best(context)
        val x = installerX(context)
        val dhizuku = NbDhizukuInstall.ready(context)
        return when (mode()) {
            "system" -> "系统安装器"
            "installerx" -> if (x == null) "未检测到 InstallerX，将用系统安装器" else "InstallerX 接管（" + x + "）"
            "dhizuku" -> NbDhizukuInstall.status(context) + "，将按 Dhizuku 会话安装"
            "silent" -> when {
                channel != NbPriv.APP -> channelName(channel) + " 静默安装"
                dhizuku -> "Dhizuku 会话安装"
                else -> "没有提权通道，将交给系统安装器"
            }
            else -> when {
                channel != NbPriv.APP -> channelName(channel) + " 静默安装"
                dhizuku -> "Dhizuku 会话安装"
                x != null -> "InstallerX 接管（" + x + "）"
                else -> "系统安装器（未检测到提权通道与 InstallerX）"
            }
        }
    }

    fun install(activity: Activity, file: File, onDone: (Outcome) -> Unit) {
        if (!file.isFile || file.length() < 1024L) {
            onDone(Outcome(false, "安装器", "安装包不存在或内容异常"))
            return
        }
        val channel = best(activity)
        val x = installerX(activity)
        val dhizuku = NbDhizukuInstall.ready(activity)
        val plan = when (mode()) {
            "system" -> "system"
            "installerx" -> if (x != null) "installerx" else "system"
            "dhizuku" -> if (dhizuku) "dhizuku" else if (x != null) "installerx" else "system"
            "silent" -> when {
                channel != NbPriv.APP -> "silent"
                dhizuku -> "dhizuku"
                x != null -> "installerx"
                else -> "system"
            }
            else -> when {
                channel != NbPriv.APP -> "silent"
                dhizuku -> "dhizuku"
                x != null -> "installerx"
                else -> "system"
            }
        }
        if (plan == "installerx") {
            val ok = handOff(activity, file, x.orEmpty())
            if (ok) {
                onDone(Outcome(true, "InstallerX", "已交给 InstallerX 安装，进度在它的界面里"))
            } else {
                system(activity, file)
                onDone(Outcome(true, "系统安装器", "交给 InstallerX 失败，已转系统安装器"))
            }
            return
        }
        if (plan == "system") {
            system(activity, file)
            onDone(Outcome(true, "系统安装器", "已交给系统安装器"))
            return
        }
        if (plan == "dhizuku") {
            NbTask.io {
                val outcome = NbDhizukuInstall.install(activity, file)
                NbUi.postAlive(activity) {
                    if (outcome.ok) {
                        onDone(outcome)
                        return@postAlive
                    }
                    val delegated = x != null && handOff(activity, file, x)
                    if (!delegated) system(activity, file)
                    onDone(
                        Outcome(
                            false,
                            outcome.channel,
                            outcome.message + "\n已转交" + (if (delegated) "InstallerX" else "系统安装器"),
                        ),
                    )
                }
            }
            return
        }
        NbTask.io {
            val outcome = silent(activity, file)
            NbUi.postAlive(activity) {
                if (outcome.ok) {
                    onDone(outcome)
                    return@postAlive
                }
                val delegated = x != null && handOff(activity, file, x)
                if (!delegated) system(activity, file)
                onDone(
                    Outcome(
                        false,
                        outcome.channel,
                        outcome.message + "\n已转交" + (if (delegated) "InstallerX" else "系统安装器"),
                    ),
                )
            }
        }
    }

    fun silent(context: Context, file: File): Outcome {
        val channel = best(context)
        if (channel == NbPriv.APP) return Outcome(false, "系统安装器", "没有可用的提权通道")
        val label = channelName(channel)
        val splits = splitsOf(context, file)
        if (splits.isEmpty()) return Outcome(false, label, "安装包内容异常，读不到可安装的分片")
        val total = splits.sumOf { it.second.length() }
        val create = pm(context, channel, arrayOf("pm", "install-create", "-r", "-d", "-S", total.toString()), null, 90)
        val session = Regex("\\[(\\d+)]").find(create.second)?.groupValues?.get(1)
        if (session == null) return fallbackInstall(context, file, channel, label, create.second)
        var failedName = ""
        var failedText = ""
        var failed = false
        for ((name, part) in splits) {
            val size = part.length()
            val write = pm(
                context,
                channel,
                arrayOf("pm", "install-write", "-S", size.toString(), session, name, "-"),
                part,
                300,
            )
            if (write.first != 0) {
                failed = true
                failedName = name
                failedText = write.second
                break
            }
        }
        if (failed) {
            pm(context, channel, arrayOf("pm", "install-abandon", session), null, 60)
            return Outcome(
                false,
                label,
                "写入分片 " + failedName + " 失败：" + failedText.trim().take(160),
            )
        }
        val commit = pm(context, channel, arrayOf("pm", "install-commit", session), null, 300)
        val text = commit.second.trim()
        val success = commit.first == 0 && text.contains("Success", true) && !text.contains("Failure", true)
        if (success) {
            return Outcome(true, label, "已通过 " + label + " 静默安装完成（" + splits.size + " 个分片）")
        }
        return Outcome(false, label, text.take(200).ifBlank { label + " 静默安装无返回结果" })
    }

    private fun fallbackInstall(
        context: Context,
        file: File,
        channel: Int,
        label: String,
        note: String,
    ): Outcome {
        val remote = "/data/local/tmp/nb_" + System.currentTimeMillis() + ".apk"
        val push = NbPriv.exec(
            context,
            "cp \"" + file.absolutePath + "\" " + remote + " && chmod 644 " + remote,
            channel,
            90,
        )
        if (!push.ok) {
            return Outcome(false, label, "静默通道不可用：" + note.trim().take(140))
        }
        val result = NbPriv.exec(context, "pm install -r -d " + remote + " 2>&1; rm -f " + remote, channel, 300)
        val text = result.output.trim()
        val failed = text.contains("Failure", true) || text.contains("Exception", true) || text.contains("Error", true)
        val success = text.contains("Success", true) && !failed
        return if (success) {
            Outcome(true, label, "已通过 " + label + " 静默安装完成")
        } else {
            Outcome(false, label, text.take(200).ifBlank { note.trim().take(160).ifBlank { "静默安装失败" } })
        }
    }

    private fun splitsOf(context: Context, file: File): List<Pair<String, File>> {
        val name = file.name.lowercase()
        val bundle = name.endsWith(".apks") || name.endsWith(".xapk") || name.endsWith(".zip")
        if (!bundle) return listOf("base" to file)
        val folder = File(context.cacheDir, "install/" + System.currentTimeMillis())
        if (!folder.isDirectory && !folder.mkdirs()) return emptyList()
        val out = ArrayList<Pair<String, File>>()
        runCatching {
            ZipFile(file).use { zip ->
                for (entry in zip.entries()) {
                    val entryName = entry.name
                    if (entry.isDirectory) continue
                    if (!entryName.lowercase().endsWith(".apk")) continue
                    val simple = entryName.substringAfterLast('/')
                    val target = File(folder, simple)
                    zip.getInputStream(entry).use { input ->
                        target.outputStream().use { sink -> input.copyTo(sink, 64 * 1024) }
                    }
                    val split = simple.removeSuffix(".apk")
                    out.add((if (split.equals("base", true)) "base" else split) to target)
                }
            }
        }.onFailure { return emptyList() }
        return out
    }

    private fun pm(
        context: Context,
        channel: Int,
        argv: Array<String>,
        stdin: File?,
        seconds: Int,
    ): Pair<Int, String> {
        val process = NbPriv.process(context, argv, channel) ?: return -1 to "无法启动 shell 进程"
        if (stdin != null) {
            runCatching {
                process.outputStream.use { sink ->
                    stdin.inputStream().use { input -> input.copyTo(sink, 64 * 1024) }
                }
            }
        }
        val text = runCatching {
            process.inputStream.bufferedReader().use { it.readText() }
        }.getOrDefault("")
        val finished = runCatching { process.waitFor(seconds.toLong(), TimeUnit.SECONDS) }.getOrDefault(false)
        if (!finished) {
            runCatching { process.destroy() }
            return -1 to text.ifBlank { "命令超时没有返回" }
        }
        return runCatching { process.exitValue() }.getOrDefault(-1) to text
    }

    private fun handOff(activity: Activity, file: File, pkg: String): Boolean {
        if (pkg.isBlank()) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(activity, activity.packageName + ".cache", file)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                .setPackage(pkg)
            activity.startActivity(intent)
            true
        }.getOrDefault(false)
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
}
