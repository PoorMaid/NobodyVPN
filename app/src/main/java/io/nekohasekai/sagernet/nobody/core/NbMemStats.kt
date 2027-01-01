package io.nekohasekai.sagernet.nobody.core

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import java.io.File
import java.util.Locale

object NbMemStats {

    data class Ram(
        val total: Long,
        val available: Long,
        val free: Long,
        val cached: Long,
        val swapTotal: Long,
        val swapFree: Long,
        val threshold: Long,
        val low: Boolean,
    ) {
        val used: Long get() = (total - available).coerceAtLeast(0L)
        val swapUsed: Long get() = (swapTotal - swapFree).coerceAtLeast(0L)
    }

    data class Proc(
        val pid: Int,
        val pkg: String,
        val label: String,
        val pss: Long,
        val rss: Long,
        val system: Boolean,
        val foreground: Boolean,
        val service: Boolean,
        val protected: Boolean,
        val uid: Int = -1,
        val vsz: Long = 0L,
    ) {
        val size: Long get() = if (pss > 0L) pss else rss
        val user: String
            get() = when {
                uid == 0 -> "root"
                uid == 1000 -> "system"
                uid == 2000 -> "shell"
                uid < 0 -> "—"
                uid < 10000 -> uid.toString()
                else -> "u" + (uid % 100000)
            }
    }

    data class Snapshot(
        val ram: Ram,
        val procs: List<Proc>,
        val withPss: Boolean,
        val channel: Int,
        val note: String,
        val diag: List<String> = emptyList(),
        val elapsed: Long = 0L,
    )

    data class CleanReport(
        val mode: String,
        val killed: Int,
        val skipped: Int,
        val freedCache: Long,
        val detail: String,
    )

    const val MODE_SOFT = 0
    const val MODE_STANDARD = 1
    const val MODE_DEEP = 2
    const val MODE_EXTREME = 3
    const val MODE_FOREGROUND = 4

    val MODES: List<Pair<Int, String>> = listOf(
        MODE_SOFT to "温和清理",
        MODE_STANDARD to "标准清理",
        MODE_DEEP to "深度清理",
        MODE_EXTREME to "极限清理",
        MODE_FOREGROUND to "前台清理",
    )

    private const val PREF = "nb_mem_guard"
    private const val KEY_WHITE = "white_list"

    private val ALWAYS_KEEP = setOf(
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.bluetooth",
        "com.android.providers.settings",
        "com.android.providers.contacts",
        "com.android.providers.media",
        "com.android.providers.telephony",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.launcher3",
        "com.android.inputmethod.latin",
        "com.google.android.inputmethod.latin",
        "moe.shizuku.privileged.api",
        "com.rosan.dhizuku",
        "com.termux",
    )

    private val KEEP_KEY = listOf(
        "launcher",
        "systemui",
        "inputmethod",
        "keyboard",
        "providers.",
        "packageinstaller",
        "permissioncontroller",
        "telecom",
        "telephony",
        "bluetooth",
        "shizuku",
        "dhizuku",
    )

    fun modeNote(mode: Int): String = when (mode) {
        MODE_SOFT -> "只清自身缓存，并结束长期挂在后台的普通服务，最温和"
        MODE_STANDARD -> "清缓存并结束后台普通应用，保留前台、前台服务与系统核心"
        MODE_DEEP -> "在标准清理之上强制结束后台进程，需要 Root、Shizuku 或 Dhizuku 通道"
        MODE_EXTREME -> "除前台、白名单与系统核心外全部结束，释放最多，通知可能延迟"
        else -> "只结束后台普通进程，不动前台与前台服务，切换应用时最安全"
    }

    fun ram(): Ram {
        val total = procValue("MemTotal")
        val free = procValue("MemFree")
        val available = procValue("MemAvailable")
        val cached = procValue("Cached") + procValue("Buffers")
        val swapTotal = procValue("SwapTotal")
        val swapFree = procValue("SwapFree")
        if (total <= 0L) return Ram(0L, 0L, 0L, 0L, swapTotal, swapFree, 0L, false)
        val usable = if (available > 0L) available else free + cached
        return Ram(
            total = total,
            available = usable.coerceAtMost(total),
            free = free,
            cached = cached,
            swapTotal = swapTotal,
            swapFree = swapFree,
            threshold = total / 12,
            low = usable < total / 12,
        )
    }

    fun ramOf(context: Context): Ram {
        val base = ram()
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        runCatching { manager?.getMemoryInfo(info) }
        if (info.totalMem <= 0L) return base
        val totalKb = info.totalMem / 1024L
        val availableKb = if (info.availMem > 0L) info.availMem / 1024L else base.available
        return Ram(
            total = totalKb,
            available = availableKb.coerceAtMost(totalKb),
            free = base.free,
            cached = base.cached,
            swapTotal = base.swapTotal,
            swapFree = base.swapFree,
            threshold = info.threshold / 1024L,
            low = info.lowMemory,
        )
    }

    private fun procValue(key: String): Long {
        return runCatching {
            val file = File("/proc/meminfo")
            if (!file.canRead()) return@runCatching 0L
            for (line in file.readLines()) {
                if (!line.startsWith(key + ":")) continue
                val number = line.removePrefix(key + ":").trim().split(' ').firstOrNull().orEmpty()
                return@runCatching number.toLongOrNull() ?: 0L
            }
            0L
        }.getOrDefault(0L)
    }

    fun snapshot(context: Context, withPss: Boolean): Snapshot {
        val started = System.currentTimeMillis()
        val diag = ArrayList<String>(12)
        val ram = ramOf(context)
        diag.add("内存 · 共 " + sizeText(ram.total) + " · 可用 " + sizeText(ram.available) + " · " +
            (System.currentTimeMillis() - started) + "ms")
        val channel = NbPriv.firstReady(context)
        diag.add("通道 · " + NbPriv.label(channel))
        val self = context.packageName
        val white = whitelist(context)
        val shell = if (channel == NbPriv.APP) emptyList() else scanShell(context, channel, diag)
        val native = if (shell.isEmpty()) scanNative(self, white, diag) else emptyList()
        val running = runCatching {
            (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.runningAppProcesses
        }.getOrNull().orEmpty()
        diag.add("系统接口 · " + running.size + " 条")
        val base = if (shell.isNotEmpty()) shell else native
        val merged = mergeProcs(base, running, self, white)
        if (merged.isEmpty()) {
            val sole = selfProc(context, ram)
            val reason = if (shell.isEmpty() && native.isEmpty() && running.isEmpty()) {
                "这台设备把 /proc 与进程清单都收紧了，当前身份看不到任何进程条目"
            } else {
                "系统没有返回可识别的进程"
            }
            diag.add("结果 · 0 条")
            return Snapshot(
                ram, listOf(sole), false, channel,
                reason + " · 点右上角诊断可看每一步结果", diag,
                System.currentTimeMillis() - started,
            )
        }
        val pids = ArrayList<Int>(merged.size)
        for (item in merged) if (item.uid >= 10000 || item.pkg == self) pids.add(item.pid)
        val wanted = if (withPss) pids.take(200) else emptyList()
        val sizes = if (wanted.isEmpty()) emptyMap() else readSizes(context, wanted, channel, diag)
        val readable = sizes.isNotEmpty()
        val out = ArrayList<Proc>(merged.size)
        for (item in merged) {
            val pair = sizes[item.pid]
            val pss = pair?.first ?: 0L
            out.add(item.copy(pss = pss, rss = if (item.rss > 0L) item.rss else (pair?.second ?: 0L)))
        }
        out.sortWith(
            compareBy<Proc> { if (it.foreground) 0 else if (!it.system) 1 else 2 }
                .thenByDescending { it.size }
                .thenBy { it.label },
        )
        val note = when {
            readable -> "PSS 口径 · 读到 " + sizes.size + " 个进程内存"
            withPss && channel == NbPriv.APP -> "RSS 口径（PSS 需要提权通道）· 共 " + out.size + " 个进程"
            else -> "共 " + out.size + " 个进程"
        }
        val source = when {
            shell.isNotEmpty() -> " · " + NbPriv.label(channel) + " 身份扫描 /proc"
            native.isNotEmpty() -> " · 直读 /proc（仅本应用可见）"
            else -> " · 系统进程接口"
        }
        val tail = if (channel == NbPriv.APP) " · 结束进程需要 Root 或 Shizuku" else " · " + NbPriv.label(channel) + " 通道就绪"
        return Snapshot(
            ram, out, readable, channel, note + source + tail, diag,
            System.currentTimeMillis() - started,
        )
    }

    private fun readUid(pid: Int): Int {
        return runCatching {
            val file = File("/proc/" + pid + "/status")
            if (!file.canRead()) return@runCatching -1
            for (line in file.readLines()) {
                if (!line.startsWith("Uid:")) continue
                return@runCatching line.removePrefix("Uid:").trim().split('\t', ' ')
                    .firstOrNull { it.isNotBlank() }?.toIntOrNull() ?: -1
            }
            -1
        }.getOrDefault(-1)
    }

    private fun scanShell(context: Context, channel: Int, diag: MutableList<String>): List<Proc> {
        val started = System.currentTimeMillis()
        val script = StringBuilder()
        script.append("for d in /proc/[0-9]*; do p=\${d##*/}; ")
        script.append("n=\$(tr '\\0' ' ' < \$d/cmdline 2>/dev/null | cut -c1-72); ")
        script.append("s=\$(cat \$d/statm 2>/dev/null); ")
        script.append("u=\$(awk '/^Uid:/{print \$2; exit}' \$d/status 2>/dev/null); ")
        script.append("v=\$(echo \$s | cut -d' ' -f1); r=\$(echo \$s | cut -d' ' -f2); ")
        script.append("echo \"P:\$p|\${u:-x}|\${v:-0}|\${r:-0}|\$n\"; done")
        val result = NbPriv.exec(context, script.toString(), channel, 25, "/")
        if (!result.ok && result.output.isBlank()) {
            diag.add("提权扫描 · " + NbPriv.label(channel) + " 无输出（exit " + result.code + "）")
            NbProbeLog.add("scan", NbPriv.label(channel), System.currentTimeMillis() - started, false, "无输出 exit " + result.code)
            return emptyList()
        }
        val self = context.packageName
        val white = whitelist(context)
        val out = ArrayList<Proc>(256)
        for (line in result.output.lineSequence()) {
            val text = line.trim()
            if (!text.startsWith("P:")) continue
            val parts = text.substring(2).split('|')
            if (parts.size < 5) continue
            val pid = parts[0].toIntOrNull() ?: continue
            if (pid <= 0) continue
            val uid = parts[1].toIntOrNull() ?: -1
            val vsz = (parts[2].toLongOrNull() ?: 0L) * 4L
            val rss = (parts[3].toLongOrNull() ?: 0L) * 4L
            val name = parts[4].trim().replace('\u0000', ' ')
            val label = name.ifBlank { "pid " + pid }
            val head = label.substringBefore(' ')
            val kernelThread = name.isBlank()
            val system = kernelThread || head.startsWith("/") || SYS_NAMES.contains(head) ||
                head.startsWith("android.hardware.") || head.startsWith("kworker") ||
                head.startsWith("irq/") || head.startsWith("jbd2") || uid == 1000 || uid == 0
            val pkg = if (!system && head.contains('.')) head.substringBefore(':') else ""
            out.add(
                Proc(
                    pid = pid,
                    pkg = pkg,
                    label = if (kernelThread) "[" + pid + "]" else label,
                    pss = 0L,
                    rss = rss,
                    system = system,
                    foreground = pkg == self,
                    service = false,
                    protected = isProtected(pkg, head, self, white) || uid == 0 || kernelThread,
                    uid = uid,
                    vsz = vsz,
                ),
            )
        }
        diag.add(
            "提权扫描 · " + NbPriv.label(channel) + " · " + out.size + " 个 · " +
                (System.currentTimeMillis() - started) + "ms"
        )
        NbProbeLog.add("scan", NbPriv.label(channel), System.currentTimeMillis() - started, out.isNotEmpty(), "读到 " + out.size + " 个进程")
        return out
    }

    private fun readCmdline(pid: Int): String {
        return runCatching {
            val file = File("/proc/" + pid + "/cmdline")
            if (!file.canRead()) return@runCatching ""
            val bytes = file.readBytes()
            if (bytes.isEmpty()) return@runCatching ""
            var end = 0
            while (end < bytes.size && bytes[end] != 0.toByte()) end++
            String(bytes, 0, end, Charsets.UTF_8).trim()
        }.getOrDefault("")
    }

    private fun scanNative(self: String, white: Set<String>, diag: MutableList<String>): List<Proc> {
        val started = System.currentTimeMillis()
        val dirs = runCatching { File("/proc").listFiles() }.getOrNull().orEmpty()
        var total = 0
        var denied = 0
        val out = ArrayList<Proc>(192)
        for (dir in dirs) {
            if (!dir.isDirectory) continue
            val pid = dir.name.toIntOrNull() ?: continue
            if (pid <= 0) continue
            total++
            val raw = readCmdline(pid)
            if (raw.isBlank()) {
                denied++
                continue
            }
            val label = raw.replace('\u0000', ' ').trim().take(72)
            val head = label.substringBefore(' ')
            val system = head.startsWith("/") || SYS_NAMES.contains(head) ||
                head.startsWith("android.hardware.") || head.startsWith("kworker") ||
                head.startsWith("irq/") || head.startsWith("jbd2")
            val pkg = if (system || !head.contains('.')) "" else head.substringBefore(':')
            val rss = runCatching {
                val text = File("/proc/" + pid + "/statm").readText().trim()
                (text.split(' ').getOrNull(1)?.toLongOrNull() ?: 0L) * 4L
            }.getOrDefault(0L)
            out.add(
                Proc(
                    pid = pid,
                    pkg = pkg,
                    label = label,
                    pss = 0L,
                    rss = rss,
                    system = system,
                    foreground = pkg == self,
                    service = false,
                    protected = isProtected(pkg, head, self, white),
                    uid = readUid(pid),
                    vsz = 0L,
                ),
            )
        }
        diag.add(
            "直读 /proc · 目录 " + total + " · 可读 " + out.size + " · 无权限 " + denied +
                " · " + (System.currentTimeMillis() - started) + "ms"
        )
        NbProbeLog.add("scan", "直读 /proc", System.currentTimeMillis() - started, out.isNotEmpty(), "读到 " + out.size + " 个进程，受限 " + denied)
        return out
    }

    private fun mergeProcs(
        native: List<Proc>,
        running: List<ActivityManager.RunningAppProcessInfo>,
        self: String,
        white: Set<String>,
    ): List<Proc> {
        val flags = SystemFlag(running.associateBy { it.pid })
        val map = LinkedHashMap<Int, Proc>(native.size + running.size)
        for (item in native) map[item.pid] = item
        for (info in running) {
            val name = info.processName.orEmpty()
            if (name.isEmpty()) continue
            val pkg = info.pkgList?.firstOrNull().orEmpty().ifBlank { name.substringBefore(':') }
            val base = map[info.pid]
            val foreground = info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
            val service = info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE
            if (base == null) {
                map[info.pid] = Proc(
                    pid = info.pid,
                    pkg = pkg,
                    label = name,
                    pss = 0L,
                    rss = 0L,
                    system = flags.of(pkg),
                    foreground = foreground,
                    service = service,
                    protected = isProtected(pkg, name, self, white),
                )
            } else {
                map[info.pid] = base.copy(
                    pkg = if (base.pkg.isBlank()) pkg else base.pkg,
                    foreground = foreground || base.foreground,
                    service = service,
                    protected = isProtected(pkg, name, self, white),
                )
            }
        }
        return map.values.toList()
    }

    private class SystemFlag(private val map: Map<Int, ActivityManager.RunningAppProcessInfo>) {
        fun of(pkg: String): Boolean {
            if (pkg.startsWith("android") || pkg.startsWith("com.android.")) return true
            for (info in map.values) {
                val list = info.pkgList ?: continue
                for (name in list) if (name == pkg) return false
            }
            return false
        }
    }

    fun selfProc(context: Context, ram: Ram): Proc {
        val pid = android.os.Process.myPid()
        val rss = runCatching {
            val statm = File("/proc/self/statm")
            if (!statm.canRead()) return@runCatching 0L
            val pages = statm.readText().trim().split(' ').getOrNull(1)?.toLongOrNull() ?: 0L
            pages * 4096L
        }.getOrDefault(0L)
        return Proc(
            pid = pid,
            pkg = context.packageName,
            label = context.packageName + "（当前应用）",
            pss = rss,
            rss = rss,
            system = false,
            foreground = true,
            service = false,
            protected = true,
        )
    }

    fun hintOf(channel: Int): String = when (channel) {
        NbPriv.ROOT -> " · Root 通道已就绪，完整清单在提权中心重新检测后再看"
        NbPriv.SHIZUKU -> " · Shizuku 通道已就绪，完整清单在提权中心重新检测后再看"
        NbPriv.DHIZUKU -> " · Dhizuku 授权不覆盖进程清单接口，需要在提权中心启用 Shizuku"
        else -> " · 在提权中心启用 Shizuku 即可列出整机进程"
    }

    fun readSizes(context: Context, pids: List<Int>): Map<Int, Pair<Long, Long>> =
        readSizes(context, pids, NbPriv.firstProcessChannel(context), ArrayList())

    fun readSizes(
        context: Context,
        pids: List<Int>,
        channel: Int,
        diag: MutableList<String>,
    ): Map<Int, Pair<Long, Long>> {
        if (pids.isEmpty()) return emptyMap()
        val started = System.currentTimeMillis()
        val out = HashMap<Int, Pair<Long, Long>>(pids.size)
        if (channel == NbPriv.APP) {
            for (pid in pids) {
                if (pid != android.os.Process.myPid()) continue
                val pss = runCatching {
                    val text = File("/proc/self/smaps_rollup").readText()
                    text.lineSequence().firstOrNull { it.startsWith("Pss:") }
                        ?.removePrefix("Pss:")?.trim()?.split(' ')?.firstOrNull()?.toLongOrNull() ?: 0L
                }.getOrDefault(0L)
                if (pss > 0L) out[pid] = Pair(pss, 0L)
            }
            diag.add("PSS · 应用身份只能读自身 · " + (System.currentTimeMillis() - started) + "ms")
            return out
        }
        val chunk = 40
        var index = 0
        while (index < pids.size) {
            if (System.currentTimeMillis() - started > 9000L) {
                diag.add("PSS · 读取超时，已读 " + out.size + " 个")
                break
            }
            val part = pids.subList(index, minOf(index + chunk, pids.size))
            index += chunk
            val script = StringBuilder()
            for (pid in part) {
                script.append("a=\$(awk '/^Pss:/{print \$2; exit}' /proc/").append(pid)
                    .append("/smaps_rollup 2>/dev/null); ")
                script.append("b=\$(awk '{print \$2; exit}' /proc/").append(pid).append("/statm 2>/dev/null); ")
                script.append("echo \"").append(pid).append("=\${a:-0}:\${b:-0}\"; ")
            }
            val result = NbPriv.exec(context, script.toString(), channel, 12)
            if (!result.ok && result.output.isBlank()) {
                diag.add("PSS · " + NbPriv.label(channel) + " 返回空（exit " + result.code + "）")
                break
            }
            for (line in result.output.lines()) {
                val text = line.trim()
                val eq = text.indexOf('=')
                if (eq <= 0) continue
                val pid = text.substring(0, eq).toIntOrNull() ?: continue
                val body = text.substring(eq + 1)
                val colon = body.indexOf(':')
                if (colon < 0) continue
                val pssKb = body.substring(0, colon).trim().toLongOrNull() ?: 0L
                val pages = body.substring(colon + 1).trim().toLongOrNull() ?: 0L
                out[pid] = Pair(pssKb, pages * 4L)
            }
        }
        diag.add("PSS · 读到 " + out.size + " 个 · " + (System.currentTimeMillis() - started) + "ms")
        return out
    }

    private fun isProtected(pkg: String, name: String, self: String, white: Set<String>): Boolean {
        if (pkg == self || name == self) return true
        if (pkg.isNotBlank() && white.contains(pkg)) return true
        if (ALWAYS_KEEP.contains(pkg)) return true
        if (name.contains("system_server")) return true
        val head = name.substringBefore(':')
        if (ALWAYS_KEEP.contains(head)) return true
        for (key in KEEP_KEY) {
            if (pkg.isNotBlank() && pkg.contains(key)) return true
            if (head.contains(key)) return true
        }
        return false
    }

    fun whitelist(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val raw = prefs.getStringSet(KEY_WHITE, null) ?: return emptySet()
        return HashSet(raw)
    }

    fun restoreWhitelist(context: Context, packages: Set<String>): Int {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val clean = LinkedHashSet<String>()
        for (item in packages) {
            val name = item.trim()
            if (name.isNotEmpty()) clean.add(name)
        }
        prefs.edit().putStringSet(KEY_WHITE, clean).commit()
        return clean.size
    }

    fun toggleWhite(context: Context, pkg: String): Boolean {
        if (pkg.isBlank()) return false
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val set = HashSet(prefs.getStringSet(KEY_WHITE, null) ?: emptySet())
        val added = if (set.contains(pkg)) {
            set.remove(pkg)
            false
        } else {
            set.add(pkg)
            true
        }
        prefs.edit().putStringSet(KEY_WHITE, set).apply()
        return added
    }


    private val SYS_NAMES = setOf(
        "init", "kthreadd", "zygote", "zygote64", "system_server", "surfaceflinger",
        "servicemanager", "vold", "logd", "ueventd", "healthd", "hwservicemanager",
        "lmkd", "netd", "installd", "keystore", "media", "audioserver", "cameraserver",
        "drmserver", "gatekeeperd", "mediaserver", "storaged", "thermalservice",
        "traced", "tombstoned", "wificond", "bpfloader", "console", "adbd", "debuggerd",
    )

    fun killPid(context: Context, pid: Int): NbPriv.Result {
        if (pid <= 0) return NbPriv.Result(false, -1, "进程号无效", NbPriv.APP)
        val channel = NbPriv.firstProcessChannel(context)
        if (channel == NbPriv.APP) {
            return NbPriv.Result(false, -1, "强制结束进程需要 Root 或 Shizuku 通道", NbPriv.APP)
        }
        return NbPriv.exec(context, "kill -9 " + pid, channel, 12)
    }

    fun killBackground(context: Context, pkg: String): Boolean {
        if (pkg.isBlank()) return false
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return false
        return runCatching { manager.killBackgroundProcesses(pkg) }.isSuccess
    }

    fun forceStop(context: Context, pkg: String): NbPriv.Result {
        if (pkg.isBlank()) return NbPriv.Result(false, -1, "包名为空", NbPriv.APP)
        val reflected = runCatching {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return@runCatching false
            manager.javaClass.getMethod("forceStopPackage", String::class.java).invoke(manager, pkg)
            true
        }.getOrDefault(false)
        if (reflected) return NbPriv.Result(true, 0, "已结束 " + pkg, NbPriv.APP)
        if (NbPriv.firstReady(context) == NbPriv.APP) {
            return NbPriv.Result(false, -1, "结束其他应用需要 Root、Shizuku 或 Dhizuku 通道", NbPriv.APP)
        }
        return NbPriv.execAny(context, "am force-stop " + pkg, 25)
    }

    fun clean(context: Context, mode: Int, procs: List<Proc>): CleanReport {
        val freed = NbMem.trim(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN).toLong()
        if (mode == MODE_SOFT) {
            var killed = 0
            var skipped = 0
            for (proc in procs) {
                if (proc.foreground || proc.protected || proc.pkg.isBlank() || !proc.service) {
                    skipped++
                    continue
                }
                if (killBackground(context, proc.pkg)) killed++ else skipped++
            }
            return CleanReport(
                labelOf(mode),
                killed,
                skipped,
                freed,
                "温和模式只清自身缓存与常驻后台的普通服务",
            )
        }
        val channel = NbPriv.firstReady(context)
        val canForce = channel != NbPriv.APP
        var killed = 0
        var skipped = 0
        val logs = ArrayList<String>(6)
        for (proc in procs) {
            if (proc.pkg.isBlank() || proc.protected || proc.foreground) {
                skipped++
                continue
            }
            if (proc.system && mode != MODE_EXTREME) {
                skipped++
                continue
            }
            if (mode == MODE_FOREGROUND && proc.service) {
                skipped++
                continue
            }
            val soft = killBackground(context, proc.pkg)
            var hard = false
            if (canForce && mode != MODE_SOFT) {
                hard = forceStop(context, proc.pkg).ok
            }
            if (soft || hard) {
                killed++
                if (logs.size < 6) logs.add(proc.pkg + if (hard) "（强制）" else "（后台）")
            } else {
                skipped++
            }
        }
        val tail = if (!canForce && mode >= MODE_DEEP) "，强制结束需要提权通道" else ""
        val detail = if (logs.isEmpty()) {
            "没有可结束的后台进程，只完成了缓存清理" + tail
        } else {
            "已结束 " + logs.joinToString("、") + (if (logs.size >= 6) " 等" else "") + tail
        }
        return CleanReport(labelOf(mode), killed, skipped, freed, detail)
    }

    fun labelOf(mode: Int): String {
        for ((id, name) in MODES) {
            if (id == mode) return name
        }
        return "清理"
    }

    fun sizeText(kb: Long): String {
        if (kb <= 0L) return "—"
        if (kb < 1024L) return kb.toString() + " KB"
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun freeText(context: Context): String {
        val ram = ramOf(context)
        if (ram.total <= 0L) return "读取不到内存信息"
        return "可用 " + sizeText(ram.available)
    }

    fun threadCount(): Int {
        return runCatching {
            for (line in File("/proc/self/status").readLines()) {
                if (!line.startsWith("Threads:")) continue
                return@runCatching line.removePrefix("Threads:").trim().toIntOrNull() ?: 0
            }
            0
        }.getOrDefault(0)
    }

    fun apiHint(): String = "系统 " + Build.VERSION.RELEASE + "（API " + Build.VERSION.SDK_INT + "）"
}
