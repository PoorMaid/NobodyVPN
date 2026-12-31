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
        val uid: Int = 0,
        val updated: Long = 0L,
        val permCount: Int = 0,
        val plugin: Boolean = false,
        val virtual: Boolean = false,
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
        var updated = 0L
        var permCount = 0
        runCatching {
            val detail = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
            version = detail.versionName.orEmpty()
            installed = detail.firstInstallTime
            updated = detail.lastUpdateTime
            permCount = detail.requestedPermissions?.size ?: 0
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
            uid = info.uid,
            updated = updated,
            permCount = permCount,
            plugin = !launchable,
        )
    }

    private val cache = android.util.LruCache<String, Entry>(120)

    fun cached(pkg: String): Entry? = cache.get(pkg)

    fun remember(entry: Entry) {
        cache.put(entry.pkg, entry)
    }

    fun forget() {
        cache.evictAll()
    }

    private fun lite(pm: PackageManager, info: ApplicationInfo, pkg: String, usage: Map<String, Long>): Entry {
        val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(pkg)
        return Entry(
            pkg = pkg,
            label = label,
            version = "",
            size = 0L,
            system = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            installed = 0L,
            apk = info.sourceDir.orEmpty(),
            launchable = false,
            enabled = info.enabled,
            today = usage[pkg] ?: 0L,
            icon = null,
            uid = info.uid,
            updated = 0L,
            permCount = 0,
            plugin = false,
        )
    }

    fun scanLite(
        context: Context,
        usage: Map<String, Long>,
        batch: Int,
        onBatch: (List<Entry>, Int, Int) -> Unit,
        onDone: (Int) -> Unit,
    ) {
        val step = if (batch <= 0) 60 else batch
        val app = context.applicationContext
        NbTask.io {
            val all = infos(app)
            val pm = app.packageManager
            val total = all.size
            val buffer = ArrayList<Entry>(step)
            var done = 0
            for (info in all) {
                val pkg = info.packageName ?: continue
                done++
                val hit = cache.get(pkg)
                buffer.add(hit ?: lite(pm, info, pkg, usage))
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

    fun scanDetail(
        context: Context,
        usage: Map<String, Long>,
        batch: Int,
        onBatch: (List<Entry>) -> Unit,
        onDone: () -> Unit,
    ) {
        val step = if (batch <= 0) 12 else batch
        val app = context.applicationContext
        NbTask.io {
            val all = infos(app)
            val buffer = ArrayList<Entry>(step)
            for (info in all) {
                val pkg = info.packageName ?: continue
                if (cache.get(pkg) != null) continue
                val item = runCatching { entry(app, info, usage) }.getOrNull() ?: continue
                cache.put(pkg, item)
                buffer.add(item)
                if (buffer.size >= step) {
                    val chunk = ArrayList(buffer)
                    buffer.clear()
                    NbUi.post { onBatch(chunk) }
                }
            }
            if (buffer.isNotEmpty()) {
                val chunk = ArrayList(buffer)
                buffer.clear()
                NbUi.post { onBatch(chunk) }
            }
            NbUi.post { onDone() }
        }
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

    data class Detail(
        val pkg: String,
        val label: String,
        val uid: Int,
        val version: String,
        val installed: Long,
        val updated: Long,
        val apkSize: Long,
        val cacheSize: Long,
        val permCount: Int,
        val compCount: Int,
        val componentDetail: Boolean,
        val signature: String,
        val enabled: Boolean,
        val system: Boolean,
        val targetSdk: Int,
        val minSdk: Int,
        val abi: String,
    )

    fun detail(context: Context, pkg: String): Detail? {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS
        val info = runCatching { pm.getPackageInfo(pkg, flags) }.getOrNull() ?: return null
        val app = info.applicationInfo ?: return null
        val label = runCatching { app.loadLabel(pm).toString() }.getOrDefault(pkg)
        var apkSize = runCatching { File(app.sourceDir.orEmpty()).length() }.getOrDefault(0L)
        for (split in runCatching { app.splitSourceDirs }.getOrNull().orEmpty()) {
            apkSize += runCatching { File(split).length() }.getOrDefault(0L)
        }
        val comps = (info.activities?.size ?: 0) + (info.services?.size ?: 0) +
            (info.receivers?.size ?: 0) + (info.providers?.size ?: 0)
        val abi = runCatching {
            NbReflect.invoke(app, "primaryCpuAbi") as? String
        }.getOrNull().orEmpty()
        return Detail(
            pkg = pkg,
            label = label,
            uid = app.uid,
            version = info.versionName.orEmpty(),
            installed = info.firstInstallTime,
            updated = info.lastUpdateTime,
            apkSize = apkSize,
            cacheSize = cacheOf(context, pkg),
            permCount = info.requestedPermissions?.size ?: 0,
            compCount = comps,
            componentDetail = comps > 0,
            signature = signatureOf(context, pkg),
            enabled = app.enabled,
            system = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            targetSdk = app.targetSdkVersion,
            minSdk = if (Build.VERSION.SDK_INT >= 24) app.minSdkVersion else 0,
            abi = abi,
        )
    }

    fun signatureOf(context: Context, pkg: String): String {
        if (Build.VERSION.SDK_INT < 28) return ""
        return runCatching {
            val info = context.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            val sign = info.signingInfo ?: return@runCatching ""
            val cert = if (sign.hasMultipleSigners()) {
                sign.apkContentsSigners?.firstOrNull()
            } else {
                sign.signingCertificateHistory?.firstOrNull()
            } ?: return@runCatching ""
            val bytes = cert.toByteArray()
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            val builder = StringBuilder()
            for (i in 0 until 8) {
                builder.append(String.format(java.util.Locale.US, "%02x", digest[i]))
            }
            builder.toString()
        }.getOrDefault("")
    }

    fun cacheOf(context: Context, pkg: String): Long {
        val script = "du -sk /data/data/" + pkg + "/cache /data/user/0/" + pkg + "/cache 2>/dev/null"
        val result = runCatching { NbPriv.execAny(context, script, 20) }.getOrNull()
        var total = 0L
        var hit = false
        if (result != null && result.output.isNotBlank()) {
            for (line in result.output.lines()) {
                val first = line.trim().split(' ').firstOrNull().orEmpty()
                val value = first.toLongOrNull() ?: continue
                hit = true
                total += value
            }
            if (hit) return total
        }
        val dir = File("/data/data/" + pkg + "/cache")
        if (dir.canRead()) {
            return runCatching { NbStorage.folderSize(dir) }.getOrDefault(-1L)
        }
        val alt = File("/data/user/0/" + pkg + "/cache")
        if (alt.canRead()) {
            return runCatching { NbStorage.folderSize(alt) }.getOrDefault(-1L)
        }
        return -1L
    }

    fun clearCache(context: Context, pkg: String): NbPriv.Result {
        if (NbPriv.firstReady(context) == NbPriv.APP) {
            return NbPriv.Result(false, -1, "清理其他应用的缓存需要 Root、Shizuku 或 Dhizuku 通道", NbPriv.APP)
        }
        val result = NbPriv.execAny(context, "pm clear --cache-only " + pkg, 40)
        if (result.ok) return result
        val fallback = NbPriv.execAny(
            context,
            "rm -rf /data/data/" + pkg + "/cache/* /data/user/0/" + pkg + "/cache/* 2>/dev/null",
            40,
        )
        if (fallback.ok) return NbPriv.Result(true, 0, "已清理 " + pkg + " 的缓存目录", fallback.channel)
        return result
    }

    data class OrphanScan(val ok: Boolean, val list: List<String>, val note: String)

    fun scanOrphans(context: Context): OrphanScan {
        if (NbPriv.firstReady(context) == NbPriv.APP) {
            return OrphanScan(false, emptyList(), "需要 Root、Shizuku 或 Dhizuku 通道")
        }
        val result = runCatching { NbPriv.execAny(context, "ls /data/data 2>&1", 30) }.getOrNull()
            ?: return OrphanScan(false, emptyList(), "执行失败，没有可用通道")
        val text = result.output.trim()
        if (text.contains("Permission denied", true) || text.contains("denied", true)) {
            return OrphanScan(false, emptyList(), "Shizuku 与 Dhizuku 的身份读不到 /data/data，这一项需要 Root 通道")
        }
        if (text.isBlank()) {
            return OrphanScan(true, emptyList(), "没有残留目录")
        }
        val installed = installedViaShell(context)
        val out = ArrayList<String>()
        for (line in result.output.lines()) {
            val name = line.trim()
            if (name.isEmpty() || !name.contains('.')) continue
            if (name.startsWith(".")) continue
            if (installed.contains(name)) continue
            out.add(name)
        }
        out.sort()
        return OrphanScan(true, out, if (out.isEmpty()) "没有残留目录" else "共 " + out.size + " 个残留目录")
    }

    fun installedViaShell(context: Context): Set<String> {
        val out = HashSet<String>()
        val result = runCatching { NbPriv.execAny(context, "pm list packages", 25) }.getOrNull()
        if (result != null && result.output.isNotBlank()) {
            for (line in result.output.lines()) {
                val text = line.trim()
                if (!text.startsWith("package:")) continue
                val name = text.substring(8).trim()
                if (name.isNotEmpty()) out.add(name)
            }
        }
        if (out.isNotEmpty()) return out
        val all = infos(context)
        for (info in all) {
            val name = info.packageName ?: continue
            out.add(name)
        }
        return out
    }

    fun removeOrphan(context: Context, pkg: String): NbPriv.Result {
        if (!pkg.contains('.')) return NbPriv.Result(false, -1, "包名非法", NbPriv.APP)
        if (NbPriv.firstReady(context) == NbPriv.APP) {
            return NbPriv.Result(false, -1, "删除残留数据需要 Root、Shizuku 或 Dhizuku 通道", NbPriv.APP)
        }
        val path = runCatching { NbPriv.execAny(context, "pm path " + pkg, 20) }.getOrNull()
        if (path != null && path.output.contains("package:")) {
            return NbPriv.Result(false, -1, "系统里仍装着 " + pkg + "，拒绝删除，避免误删正在使用应用的数据", NbPriv.APP)
        }
        return NbPriv.execAny(
            context,
            "rm -rf /data/data/" + pkg + " /data/user/0/" + pkg + " 2>/dev/null",
            40,
        )
    }
}
