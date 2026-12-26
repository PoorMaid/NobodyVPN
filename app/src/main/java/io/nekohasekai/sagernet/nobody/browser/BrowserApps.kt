package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri

object BrowserApps {

    data class AppEntry(val pkg: String, val label: String, val system: Boolean)

    private const val SAMPLE = "https://example.com/file.bin"

    private fun query(context: Context, action: String, mime: String, data: String?): List<ResolveInfo> {
        val intent = Intent(action).addCategory(Intent.CATEGORY_DEFAULT)
        if (data != null) {
            intent.setDataAndType(Uri.parse(data), mime)
        } else {
            intent.type = mime
        }
        val flags = if (android.os.Build.VERSION.SDK_INT >= 23) {
            PackageManager.MATCH_DEFAULT_ONLY
        } else {
            0
        }
        return runCatching { context.packageManager.queryIntentActivities(intent, flags) }.getOrElse { emptyList() }
    }

    private fun collect(context: Context, list: List<ResolveInfo>): List<AppEntry> {
        val seen = HashSet<String>()
        val out = ArrayList<AppEntry>()
        val self = context.packageName
        for (info in list) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == self) continue
            if (!seen.add(pkg)) continue
            val label = runCatching {
                info.loadLabel(context.packageManager).toString()
            }.getOrElse { pkg }
            val system = runCatching {
                (context.packageManager.getApplicationInfo(pkg, 0).flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
            }.getOrDefault(false)
            out.add(AppEntry(pkg, label, system))
        }
        return out.sortedBy { it.label.lowercase() }
    }

    fun downloaders(context: Context): List<AppEntry> {
        val base = ArrayList<ResolveInfo>()
        base.addAll(query(context, Intent.ACTION_VIEW, "application/octet-stream", SAMPLE))
        base.addAll(query(context, Intent.ACTION_VIEW, "application/octet-stream", null))
        base.addAll(query(context, Intent.ACTION_SEND, "application/octet-stream", null))
        val filtered = base.filter { info ->
            val pkg = info.activityInfo?.packageName.orEmpty()
            pkg.isNotBlank() && pkg != context.packageName
        }
        val list = collect(context, filtered)
        return list.filter { !it.pkg.contains("android.provider") }
    }

    fun players(context: Context): List<AppEntry> {
        val base = ArrayList<ResolveInfo>()
        base.addAll(query(context, Intent.ACTION_VIEW, "video/*", "https://example.com/a.mp4"))
        base.addAll(query(context, Intent.ACTION_VIEW, "video/*", null))
        base.addAll(query(context, Intent.ACTION_SEND, "video/*", null))
        val filtered = base.filter { info ->
            val pkg = info.activityInfo?.packageName.orEmpty()
            pkg.isNotBlank() && pkg != context.packageName
        }
        return collect(context, filtered)
    }

    fun labelOf(context: Context, pkg: String): String {
        if (pkg.isBlank()) return ""
        return runCatching {
            val info = context.packageManager.getApplicationInfo(pkg, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrElse { pkg }
    }

    fun installed(context: Context, pkg: String): Boolean {
        if (pkg.isBlank()) return false
        return runCatching {
            context.packageManager.getApplicationInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }
}