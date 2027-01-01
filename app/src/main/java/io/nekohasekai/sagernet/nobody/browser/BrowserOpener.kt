package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserFs

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import java.io.File

object BrowserOpener {

    data class Target(val label: String, val packageName: String, val className: String, val system: Boolean)

    fun extensionOf(file: File): String =
        if (file.name.contains('.')) file.name.substringAfterLast('.').lowercase() else ""

    fun candidates(context: Context, file: File): List<Target> {
        val kind = BrowserFs.kindOf(file.name, false)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uriOf(context, file), BrowserFs.mimeOf(kind))
        val list = runCatching { context.packageManager.queryIntentActivities(intent, 0) }.getOrNull().orEmpty()
        val out = ArrayList<Target>()
        for (info in list) {
            val activity = info.activityInfo ?: continue
            val label = runCatching { activity.loadLabel(context.packageManager).toString() }
                .getOrDefault(activity.packageName)
            val system = (activity.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
            out.add(Target(label, activity.packageName, activity.name, system))
        }
        out.sortWith(compareByDescending<Target> { !it.system }.thenBy { it.label })
        return out.distinctBy { it.packageName + "/" + it.className }
    }

    private fun uriOf(context: Context, file: File): Uri? = runCatching {
        FileProvider.getUriForFile(context, context.packageName + ".cache", file)
    }.getOrNull()

    fun openWith(context: Context, file: File, target: Target): Boolean {
        val uri = uriOf(context, file) ?: return false
        val kind = BrowserFs.kindOf(file.name, false)
        val intent = Intent(Intent.ACTION_VIEW)
        intent.setDataAndType(uri, BrowserFs.mimeOf(kind))
        intent.component = ComponentName(target.packageName, target.className)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openUriWith(context: Context, uri: Uri, mime: String, target: Target): Boolean {
        val intent = Intent(Intent.ACTION_VIEW)
        intent.setDataAndType(uri, mime)
        intent.component = ComponentName(target.packageName, target.className)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openDefault(context: Context, file: File): Boolean {
        val ext = extensionOf(file)
        val saved = BrowserStore.openDefaultFor(ext) ?: return false
        val parts = saved.split("/")
        if (parts.size < 2) return false
        return openWith(context, file, Target(parts[0], parts[0], parts[1], false))
    }

    fun setDefault(context: Context, file: File, target: Target) {
        BrowserStore.setOpenDefault(extensionOf(file), target.packageName + "/" + target.className)
        NbUi.toast(context, "已将 " + target.label + " 设为该类型文件的默认打开应用")
    }

    fun clearDefault(context: Context, file: File) {
        val ext = extensionOf(file)
        if (BrowserStore.openDefaultFor(ext) == null) {
            NbUi.toast(context, "该类型当前没有设置默认应用")
            return
        }
        BrowserStore.setOpenDefault(ext, null)
        NbUi.toast(context, "已清除该类型的默认应用")
    }

    fun shareTo(context: Context, file: File, mime: String) {
        val uri = uriOf(context, file) ?: return
        val intent = Intent(Intent.ACTION_SEND)
        intent.type = mime
        intent.putExtra(Intent.EXTRA_STREAM, uri)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(Intent.createChooser(intent, "分享")) }
    }

    fun playVideo(context: Context, file: File) {
        shareTo(context, file, "video/*")
    }

    fun systemDefaultSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val ok = runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:" + context.packageName)),
            )
            true
        }.getOrDefault(false)
    }

    fun chooseOpener(activity: android.app.Activity, file: File, title: String = "打开方式") {
        val targets = candidates(activity, file)
        if (targets.isEmpty()) {
            NbUi.toast(activity, "未找到可打开该文件的应用")
            return
        }
        val actions = arrayListOf<NbSheet.Action>()
        val saved = BrowserStore.openDefaultFor(extensionOf(file))
        for (target in targets) {
            val marker = if (saved == target.packageName + "/" + target.className) " · 默认" else ""
            actions.add(
                NbSheet.Action(target.label, R.drawable.ic_nobody_open_in_new_24, detail = target.packageName + marker) {
                    if (!openWith(activity, file, target)) {
                        NbUi.toast(activity, "该应用拒绝了打开请求")
                    }
                },
            )
        }
        actions.add(NbSheet.Action("设为默认打开方式", R.drawable.ic_nobody_star) {
            val picker = arrayListOf<NbSheet.Action>()
            for (target in targets) {
                picker.add(NbSheet.Action(target.label, R.drawable.ic_nobody_star, detail = target.packageName) {
                    setDefault(activity, file, target)
                })
            }
            NbSheet.showMenu(activity, "设为默认打开方式", extensionOf(file) + " 类型文件", picker)
        })
        actions.add(NbSheet.Action("清除默认打开方式", R.drawable.ic_nobody_delete) { clearDefault(activity, file) })
        actions.add(NbSheet.Action("系统默认应用设置", R.drawable.ic_action_settings) {
            if (!systemDefaultSettings(activity)) NbUi.toast(activity, "当前系统没有提供默认应用设置页")
        })
        NbSheet.showMenu(activity, title, file.name, actions)
    }

    fun toastShort(context: Context, text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }
}
