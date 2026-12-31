package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import io.nekohasekai.sagernet.nobody.NbUi
import java.io.File

object NbAppsScan {

    data class Entry(
        val pkg: String,
        val label: String,
        val version: String,
        val size: Long,
        val system: Boolean,
        val installed: Long,
        val apk: String,
        val launchable: Boolean,
        val enabled: Boolean,
        val today: Long = 0L,
        val icon: Drawable? = null,
    )

    data class Limit(val limited: Boolean, val reason: String, val hint: String)

    private const val LOW_COUNT = 30

    fun limit(context: Context): Limit {
        val all = infos(context)
        if (Build.VERSION.SDK_INT < 30) return Limit(false, "", "")
        if (all.size >= LOW_COUNT) return Limit(false, "", "")
        val self = context.packageName
        val foundSelf = all.any { it.packageName == self }
        if (!foundSelf) {
            return Limit(true, "系统一个应用都没给读", "包可见性被系统拒绝，升级到最新版本后重新打开本页")
        }
        return Limit(
            true,
            "只读到 " + all.size + " 个应用，其余被系统隐藏",
            "在系统设置里给本应用开启应用列表相关权限，或升级系统后再试",
        )
    }

    fun infos(context: Context): List<ApplicationInfo> {
        val flags = if (Build.VERSION.SDK_INT >= 24) PackageManager.MATCH_DISABLED_COMPONENTS else 0
        return runCatching { context.packageManager.getInstalledApplications(flags) }.getOrNull().orEmpty()
    }

    fun entry(context: Context, info: ApplicationInfo, usage: Map<String, Long>): Entry? {
        val pkg = info.packageName ?: return null
        val pm = context.packageManager
        val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(pkg)
        var version = ""
        var installed = 0L
        runCatching {
            val detail = pm.getPackageInfo(pkg, 0)
            version = detail.versionName.orEmpty()
            installed = detail.firstInstallTime
        }
        val apk = info.sourceDir.orEmpty()
        var size = runCatching { File(apk).length() }.getOrDefault(0L)
        for (split in runCatching { info.splitSourceDirs }.getOrNull().orEmpty()) {
            size += runCatching { File(split).length() }.getOrDefault(0L)
        }
        val system = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val launchable = runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        val icon = runCatching { pm.getApplicationIcon(info) }.getOrNull()
        return Entry(
            pkg = pkg,
            label = label,
            version = version,
            size = size,
            system = system,
            installed = installed,
            apk = apk,
            launchable = launchable,
            enabled = info.enabled,
            today = usage[pkg] ?: 0L,
            icon = icon,
        )
    }

    data class Label(val pkg: String, val label: String)

    fun scanLabels(
        context: Context,
        batch: Int,
        skip: String,
        onBatch: (List<Label>, Int, Int) -> Unit,
        onDone: (Int) -> Unit,
    ) {
        val step = if (batch <= 0) 50 else batch
        val app = context.applicationContext
        NbTask.io {
            val all = infos(app)
            val pm = app.packageManager
            val total = all.size
            val buffer = ArrayList<Label>(step)
            var done = 0
            for (info in all) {
                val pkg = info.packageName ?: continue
                done++
                if (pkg == skip) continue
                val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
                buffer.add(Label(pkg, label))
                if (buffer.size >= step) {
                    val chunk = ArrayList(buffer)
                    buffer.clear()
                    val at = done
                    NbUi.post { onBatch(chunk, at, total) }
                }
            }
            if (buffer.isNotEmpty()) {
                val chunk = ArrayList(buffer)
                buffer.clear()
                val at = done
                NbUi.post { onBatch(chunk, at, total) }
            }
            NbUi.post { onDone(total) }
        }
    }

    fun scan(
        context: Context,
        usage: Map<String, Long>,
        batch: Int,
        onBatch: (List<Entry>, Int, Int) -> Unit,
        onDone: (Int) -> Unit,
    ) {
        val step = if (batch <= 0) 24 else batch
        val app = context.applicationContext
        NbTask.io {
            val all = infos(app)
            val total = all.size
            val buffer = ArrayList<Entry>(step)
            var done = 0
            for (info in all) {
                val item = runCatching { entry(app, info, usage) }.getOrNull()
                if (item != null) buffer.add(item)
                done++
                if (buffer.size >= step) {
                    val chunk = ArrayList(buffer)
                    buffer.clear()
                    val at = done
                    NbUi.post { onBatch(chunk, at, total) }
                }
            }
            if (buffer.isNotEmpty()) {
                val chunk = ArrayList(buffer)
                buffer.clear()
                val at = done
                NbUi.post { onBatch(chunk, at, total) }
            }
            NbUi.post { onDone(total) }
        }
    }
}
