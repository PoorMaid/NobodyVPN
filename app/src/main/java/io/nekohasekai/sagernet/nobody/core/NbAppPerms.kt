package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager

object NbAppPerms {

    data class Perm(
        val name: String,
        val label: String,
        val granted: Boolean,
        val special: Boolean,
        val risky: Boolean,
    )

    data class Op(
        val id: String,
        val label: String,
        val note: String,
        val mode: String,
    ) {
        val allowed: Boolean get() = mode == "allow"
        val denied: Boolean get() = mode == "deny"
    }

    val OPS: List<Pair<String, String>> = listOf(
        "SYSTEM_ALERT_WINDOW" to "悬浮窗",
        "REQUEST_INSTALL_PACKAGES" to "安装应用",
        "ACCESS_NOTIFICATIONS" to "通知使用权",
        "RUN_IN_BACKGROUND" to "后台运行",
        "RUN_ANY_IN_BACKGROUND" to "后台常驻",
        "WAKE_LOCK" to "保持唤醒",
        "IGNORE_BATTERY_OPTIMIZATIONS" to "忽略电池优化",
        "WRITE_SETTINGS" to "修改系统设置",
        "WRITE_SECURE_SETTINGS" to "修改安全设置",
        "GET_USAGE_STATS" to "使用情况访问",
        "READ_LOGS" to "读取系统日志",
        "READ_CLIPBOARD" to "读取剪贴板",
        "WRITE_CLIPBOARD" to "写入剪贴板",
        "CAMERA" to "相机",
        "RECORD_AUDIO" to "录音",
        "FINE_LOCATION" to "精确位置",
        "COARSE_LOCATION" to "大致位置",
        "READ_CONTACTS" to "读取联系人",
        "READ_SMS" to "读取短信",
        "SEND_SMS" to "发送短信",
        "READ_PHONE_STATE" to "读取通话状态",
        "READ_CALL_LOG" to "读取通话记录",
        "READ_EXTERNAL_STORAGE" to "读取存储",
        "WRITE_EXTERNAL_STORAGE" to "写入存储",
        "POST_NOTIFICATION" to "发送通知",
        "ACTIVATE_VPN" to "VPN 连接",
        "MANAGE_EXTERNAL_STORAGE" to "管理全部文件",
    )

    private val LABELS = mapOf(
        "android.permission.READ_CONTACTS" to "读取联系人",
        "android.permission.WRITE_CONTACTS" to "写入联系人",
        "android.permission.READ_CALL_LOG" to "读取通话记录",
        "android.permission.WRITE_CALL_LOG" to "写入通话记录",
        "android.permission.CALL_PHONE" to "拨打电话",
        "android.permission.READ_PHONE_STATE" to "读取通话状态",
        "android.permission.READ_PHONE_NUMBERS" to "读取本机号码",
        "android.permission.READ_SMS" to "读取短信",
        "android.permission.SEND_SMS" to "发送短信",
        "android.permission.RECEIVE_SMS" to "接收短信",
        "android.permission.CAMERA" to "相机",
        "android.permission.RECORD_AUDIO" to "录音",
        "android.permission.ACCESS_FINE_LOCATION" to "精确位置",
        "android.permission.ACCESS_COARSE_LOCATION" to "大致位置",
        "android.permission.ACCESS_BACKGROUND_LOCATION" to "后台位置",
        "android.permission.READ_EXTERNAL_STORAGE" to "读取存储",
        "android.permission.WRITE_EXTERNAL_STORAGE" to "写入存储",
        "android.permission.MANAGE_EXTERNAL_STORAGE" to "管理全部文件",
        "android.permission.POST_NOTIFICATIONS" to "发送通知",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "安装未知应用",
        "android.permission.SYSTEM_ALERT_WINDOW" to "悬浮窗",
        "android.permission.WRITE_SETTINGS" to "修改系统设置",
        "android.permission.WRITE_SECURE_SETTINGS" to "修改安全设置",
        "android.permission.PACKAGE_USAGE_STATS" to "使用情况访问",
        "android.permission.READ_LOGS" to "读取系统日志",
        "android.permission.GET_ACCOUNTS" to "读取账户",
        "android.permission.BODY_SENSORS" to "身体传感器",
        "android.permission.ANSWER_PHONE_CALLS" to "接听电话",
        "android.permission.FOREGROUND_SERVICE" to "前台服务",
        "android.permission.BLUETOOTH_CONNECT" to "蓝牙连接",
        "android.permission.NEARBY_WIFI_DEVICES" to "附近 Wi-Fi 设备",
        "android.permission.ACTIVITY_RECOGNITION" to "活动识别",
        "android.permission.SCHEDULE_EXACT_ALARM" to "精确闹钟",
    )

    private val RISKY = setOf(
        "android.permission.READ_SMS",
        "android.permission.SEND_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.READ_CALL_LOG",
        "android.permission.WRITE_CALL_LOG",
        "android.permission.CALL_PHONE",
        "android.permission.READ_PHONE_NUMBERS",
        "android.permission.READ_CONTACTS",
        "android.permission.WRITE_CONTACTS",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.CAMERA",
        "android.permission.RECORD_AUDIO",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.BODY_SENSORS",
        "android.permission.GET_ACCOUNTS",
    )

    private val SPECIAL = setOf(
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.WRITE_SETTINGS",
        "android.permission.WRITE_SECURE_SETTINGS",
        "android.permission.PACKAGE_USAGE_STATS",
        "android.permission.READ_LOGS",
        "android.permission.MANAGE_EXTERNAL_STORAGE",
        "android.permission.SCHEDULE_EXACT_ALARM",
    )

    fun writable(context: Context): Boolean = NbPriv.firstReady(context) != NbPriv.APP

    fun channelLabel(context: Context): String = NbPriv.label(NbPriv.firstReady(context))

    val OP_GROUPS: List<String> = listOf(
        "显示与通知",
        "安装与来源",
        "后台与唤醒",
        "系统设置",
        "使用与日志",
        "剪贴板",
        "隐私采集",
        "存储",
        "网络",
    )

    fun groupOf(id: String): String = when (id) {
        "SYSTEM_ALERT_WINDOW", "ACCESS_NOTIFICATIONS" -> "显示与通知"
        "REQUEST_INSTALL_PACKAGES" -> "安装与来源"
        "RUN_IN_BACKGROUND", "RUN_ANY_IN_BACKGROUND", "WAKE_LOCK", "IGNORE_BATTERY_OPTIMIZATIONS" -> "后台与唤醒"
        "WRITE_SETTINGS", "WRITE_SECURE_SETTINGS" -> "系统设置"
        "GET_USAGE_STATS", "READ_LOGS" -> "使用与日志"
        "READ_CLIPBOARD", "WRITE_CLIPBOARD" -> "剪贴板"
        "CAMERA", "RECORD_AUDIO", "FINE_LOCATION", "COARSE_LOCATION", "READ_CONTACTS",
        "READ_SMS", "SEND_SMS", "READ_PHONE_STATE", "READ_CALL_LOG",
        -> "隐私采集"
        "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "MANAGE_EXTERNAL_STORAGE" -> "存储"
        else -> "网络"
    }

    fun isSpecial(name: String): Boolean = SPECIAL.contains(name)

    fun opOf(perm: String): String? = when (perm) {
        "android.permission.PACKAGE_USAGE_STATS" -> "GET_USAGE_STATS"
        "android.permission.SYSTEM_ALERT_WINDOW" -> "SYSTEM_ALERT_WINDOW"
        "android.permission.REQUEST_INSTALL_PACKAGES" -> "REQUEST_INSTALL_PACKAGES"
        "android.permission.WRITE_SETTINGS" -> "WRITE_SETTINGS"
        "android.permission.WRITE_SECURE_SETTINGS" -> "WRITE_SECURE_SETTINGS"
        "android.permission.MANAGE_EXTERNAL_STORAGE" -> "MANAGE_EXTERNAL_STORAGE"
        "android.permission.READ_LOGS" -> "READ_LOGS"
        else -> null
    }

    fun labelOf(name: String): String {
        val mapped = LABELS[name]
        if (mapped != null) return mapped
        val short = name.removePrefix("android.permission.").removePrefix("com.android.permission.")
        return short.replace('_', ' ').lowercase()
    }

    fun readPerms(context: Context, pkg: String): List<Perm> {
        val manager = context.packageManager
        val info = runCatching {
            manager.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
        }.getOrNull() ?: return emptyList()
        val requested = info.requestedPermissions ?: return emptyList()
        val out = ArrayList<Perm>(requested.size)
        for (name in requested) {
            if (name.isNullOrBlank()) continue
            val granted = runCatching {
                manager.checkPermission(name, pkg) == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
            out.add(
                Perm(
                    name = name,
                    label = labelOf(name),
                    granted = granted,
                    special = isSpecial(name),
                    risky = RISKY.contains(name),
                ),
            )
        }
        out.sortWith(
            compareByDescending<Perm> { it.granted }
                .thenByDescending { it.special }
                .thenByDescending { it.risky }
                .thenBy { it.label },
        )
        return out
    }

    fun readOps(context: Context, pkg: String): List<Op> {
        var raw = runCatching { NbPriv.execAny(context, "appops get " + pkg, 30) }.getOrNull()
        if (raw == null || (!raw.ok && raw.output.isBlank())) {
            raw = runCatching { NbPriv.execAny(context, "cmd appops get " + pkg, 30) }.getOrNull()
        }
        if (raw == null) return emptyList()
        val modes = HashMap<String, String>()
        if (raw.output.isNotBlank()) {
            for (line in raw.output.lines()) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                val colon = trimmed.indexOf(':')
                if (colon <= 0) continue
                val id = trimmed.substring(0, colon).trim()
                var mode = trimmed.substring(colon + 1).trim()
                if (mode.isEmpty()) continue
                mode = mode.split(' ')[0].trim()
                modes[id] = mode
            }
        }
        val out = ArrayList<Op>(OPS.size)
        for ((id, label) in OPS) {
            val mode = modes[id] ?: "default"
            out.add(Op(id, label, noteOf(id), mode))
        }
        return out
    }

    fun noteOf(id: String): String = when (id) {
        "SYSTEM_ALERT_WINDOW" -> "在其他应用上层显示"
        "REQUEST_INSTALL_PACKAGES" -> "允许安装其他来源的安装包"
        "ACCESS_NOTIFICATIONS" -> "读取其他应用的通知内容"
        "RUN_IN_BACKGROUND" -> "允许在后台运行"
        "RUN_ANY_IN_BACKGROUND" -> "后台常驻，受厂商策略影响"
        "WAKE_LOCK" -> "阻止系统休眠"
        "IGNORE_BATTERY_OPTIMIZATIONS" -> "不受电池优化限制"
        "WRITE_SETTINGS" -> "改写系统设置项"
        "WRITE_SECURE_SETTINGS" -> "改写安全设置，需要较高特权"
        "GET_USAGE_STATS" -> "读取应用使用记录"
        "READ_LOGS" -> "读取系统日志"
        "READ_CLIPBOARD" -> "读取剪贴板内容"
        "WRITE_CLIPBOARD" -> "写入剪贴板内容"
        "ACTIVATE_VPN" -> "建立 VPN 连接"
        "MANAGE_EXTERNAL_STORAGE" -> "访问全部文件"
        else -> "系统级应用操作"
    }

    data class Comp(
        val name: String,
        val short: String,
        val kind: String,
        val enabled: Boolean,
        val exported: Boolean = false,
        val process: String = "",
        val permission: String = "",
        val filters: Int = 0,
        val launch: Boolean = false,
        val label: String = "",
        val flags: Int = 0,
        val launchMode: Int = 0,
        val orientation: Int = 0,
        val softInput: Int = 0,
        val taskAffinity: String = "",
        val readPermission: String = "",
        val writePermission: String = "",
        val grantUri: Boolean = false,
        val patterns: List<String> = emptyList(),
        val foreground: Int = 0,
        val running: Boolean = false,
        val directBoot: Boolean = false,
        val authority: String = "",
    )

    fun components(context: Context, pkg: String): List<Comp> {
        val out = ArrayList<Comp>(32)
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
        val info = runCatching { context.packageManager.getPackageInfo(pkg, flags) }.getOrNull() ?: return out
        val snapshot = NbCompProbe.snapshot(context, pkg)
        val disabled = snapshot.disabled
        val launcherName: String = runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            intent?.component?.className ?: ""
        }.getOrDefault("")
        fun runningOf(process: String): Boolean {
            if (snapshot.running.isEmpty()) return false
            val target = process.ifBlank { pkg }
            val root = NbCompProbe.processRoot(target)
            if (snapshot.running.contains(root)) return true
            return snapshot.running.any { NbCompProbe.processRoot(it) == root }
        }
        fun labelOf(text: CharSequence?): String = text?.toString().orEmpty().take(60)
        info.activities?.forEach { entry ->
            val process = entry.processName.orEmpty()
            out.add(
                Comp(
                    name = entry.name,
                    short = shortOf(entry.name, pkg),
                    kind = "页面",
                    enabled = !disabled.contains(entry.name),
                    exported = entry.exported,
                    process = process,
                    permission = entry.permission.orEmpty(),
                    filters = 0,
                    launch = entry.name == launcherName,
                    label = labelOf(entry.nonLocalizedLabel),
                    flags = entry.flags,
                    launchMode = entry.launchMode,
                    orientation = entry.screenOrientation,
                    softInput = entry.softInputMode,
                    taskAffinity = entry.taskAffinity.orEmpty(),
                    running = runningOf(process),
                    directBoot = entry.flags and DIRECT_BOOT_AWARE != 0,
                ),
            )
        }
        info.services?.forEach { entry ->
            val process = entry.processName.orEmpty()
            out.add(
                Comp(
                    name = entry.name,
                    short = shortOf(entry.name, pkg),
                    kind = "服务",
                    enabled = !disabled.contains(entry.name),
                    exported = entry.exported,
                    process = process,
                    permission = entry.permission.orEmpty(),
                    filters = 0,
                    label = labelOf(entry.nonLocalizedLabel),
                    flags = entry.flags,
                    foreground = foregroundOf(entry),
                    running = runningOf(process),
                    directBoot = entry.flags and DIRECT_BOOT_AWARE != 0,
                ),
            )
        }
        info.receivers?.forEach { entry ->
            val process = entry.processName.orEmpty()
            out.add(
                Comp(
                    name = entry.name,
                    short = shortOf(entry.name, pkg),
                    kind = "广播接收器",
                    enabled = !disabled.contains(entry.name),
                    exported = entry.exported,
                    process = process,
                    permission = entry.permission.orEmpty(),
                    filters = 0,
                    label = labelOf(entry.nonLocalizedLabel),
                    flags = entry.flags,
                    running = runningOf(process),
                    directBoot = entry.flags and DIRECT_BOOT_AWARE != 0,
                ),
            )
        }
        info.providers?.forEach { entry ->
            val process = entry.processName.orEmpty()
            val patterns = ArrayList<String>()
            entry.uriPermissionPatterns?.forEach { matcher ->
                val text = matcher?.toString().orEmpty().trim()
                if (text.isNotEmpty()) patterns.add(text)
            }
            out.add(
                Comp(
                    name = entry.name,
                    short = shortOf(entry.name, pkg),
                    kind = "内容提供器",
                    enabled = !disabled.contains(entry.name),
                    exported = entry.exported,
                    process = process,
                    permission = entry.readPermission.orEmpty(),
                    filters = 0,
                    label = labelOf(entry.nonLocalizedLabel),
                    flags = entry.flags,
                    readPermission = entry.readPermission.orEmpty(),
                    writePermission = entry.writePermission.orEmpty(),
                    grantUri = entry.grantUriPermissions,
                    patterns = patterns,
                    running = runningOf(process),
                    directBoot = entry.flags and DIRECT_BOOT_AWARE != 0,
                    authority = entry.authority.orEmpty(),
                ),
            )
        }
        return out
    }

    private const val DIRECT_BOOT_AWARE = 0x00001000

    private fun foregroundOf(entry: android.content.pm.ServiceInfo): Int {
        if (android.os.Build.VERSION.SDK_INT < 29) return 0
        return entry.foregroundServiceType
    }

    fun setComponent(context: Context, pkg: String, comp: Comp, enable: Boolean): NbPriv.Result {
        if (!writable(context)) return NbPriv.Result(false, -1, "需要 Root、Shizuku 或 Dhizuku 通道", NbPriv.APP)
        val target = pkg + "/" + comp.short
        if (enable) {
            return NbPriv.execAny(context, "pm enable " + target, 30)
        }
        val soft = NbPriv.execAny(context, "pm disable-user --user 0 " + target, 30)
        if (soft.ok) return soft
        return NbPriv.execAny(context, "pm disable " + target, 30)
    }

    fun componentState(context: Context, pkg: String): Set<String> = disabledComponents(context, pkg)

    private fun disabledComponents(context: Context, pkg: String): Set<String> {
        val result = runCatching { NbPriv.execAny(context, "dumpsys package " + pkg, 45) }.getOrNull()
            ?: return emptySet()
        if (result.output.isBlank()) return emptySet()
        val set = HashSet<String>()
        var inside = false
        for (raw in result.output.lines()) {
            val trimmed = raw.trim()
            if (!inside) {
                if (trimmed.startsWith("disabledComponents:")) inside = true
                continue
            }
            if (trimmed.isEmpty() || !raw.startsWith(" ")) {
                inside = false
                continue
            }
            if (trimmed.contains('/')) set.add(normalizeComponent(trimmed, pkg))
        }
        return set
    }

    private fun normalizeComponent(text: String, pkg: String): String {
        val clean = text.trim().substringBefore(' ')
        val slash = clean.indexOf('/')
        if (slash <= 0) return clean
        val head = clean.substring(0, slash)
        val tail = clean.substring(slash + 1)
        if (tail.startsWith(".")) return head + tail
        if (tail.contains('.')) return tail
        return head + "." + tail
    }

    private fun shortOf(name: String, pkg: String): String {
        if (name.startsWith(pkg + ".")) return name.substring(pkg.length)
        if (name == pkg) return ""
        return name
    }

    fun setOp(context: Context, pkg: String, op: String, mode: String): NbPriv.Result {
        if (!writable(context)) return NbPriv.Result(false, -1, "需要 Root、Shizuku 或 Dhizuku 通道才能修改其他应用", NbPriv.APP)
        val direct = NbPriv.execAny(context, "appops set " + pkg + " " + op + " " + mode, 30)
        if (direct.ok) return direct
        return NbPriv.execAny(context, "cmd appops set " + pkg + " " + op + " " + mode, 30)
    }

    fun setPerm(context: Context, pkg: String, perm: String, grant: Boolean): NbPriv.Result {
        if (!writable(context)) return NbPriv.Result(false, -1, "需要 Root、Shizuku 或 Dhizuku 通道才能修改其他应用", NbPriv.APP)
        val action = if (grant) "grant" else "revoke"
        return NbPriv.execAny(context, "pm " + action + " " + pkg + " " + perm, 30)
    }

    fun explain(result: NbPriv.Result): String {
        val text = result.output.trim()
        if (text.isNotEmpty()) {
            val first = text.lines().firstOrNull { it.isNotBlank() }.orEmpty().trim()
            if (first.isNotEmpty()) return first.take(180)
        }
        if (result.code == 124) return "命令超时（" + NbPriv.label(result.channel) + "），换通道重试"
        if (result.code == 0) return "命令已执行"
        return "退出码 " + result.code + "（" + NbPriv.label(result.channel) + "）"
    }

    fun grantAll(context: Context, pkg: String, perms: List<Perm>): String {
        return grantAll(context, pkg, perms, OPS.map { it.first })
    }

    fun grantAll(context: Context, pkg: String, perms: List<Perm>, ops: List<String>): String {
        if (!writable(context)) return "需要 Root、Shizuku 或 Dhizuku 通道"
        if (perms.isEmpty() && ops.isEmpty()) return "没有选择任何项目"
        val script = StringBuilder()
        script.append("ok=0; bad=0; ")
        for (perm in perms) {
            script.append("pm grant ").append(pkg).append(' ').append(perm.name)
                .append(" >/dev/null 2>&1 && ok=\$((ok+1)) || bad=\$((bad+1)); ")
        }
        for (id in ops) {
            script.append("( appops set ").append(pkg).append(' ').append(id)
                .append(" allow 2>/dev/null || cmd appops set ").append(pkg).append(' ').append(id)
                .append(" allow 2>/dev/null ) && ok=\$((ok+1)) || bad=\$((bad+1)); ")
        }
        script.append("echo GRANTED=\$ok FAILED=\$bad")
        val result = NbPriv.execAny(context, script.toString(), 120)
        val counts = parseCounts(result.output)
        if (counts == null) {
            return "执行结果未知：" + explain(result)
        }
        val okCount = counts[0]
        val badCount = counts[1]
        val head = "成功 " + okCount + " 项，未生效 " + badCount + " 项"
        val note = if (badCount > 0) {
            "\n未生效的通常是系统保留权限或未声明的操作，shell 无法授予，属于正常现象。"
        } else {
            ""
        }
        return head + "（权限 " + perms.size + " 项、应用操作 " + ops.size + " 项）\n通道 " +
            NbPriv.label(result.channel) + note
    }

    fun revokeAll(context: Context, pkg: String, perms: List<Perm>): String {
        if (!writable(context)) return "需要 Root、Shizuku 或 Dhizuku 通道"
        val script = StringBuilder()
        script.append("ok=0; bad=0; ")
        var count = 0
        for (perm in perms) {
            if (!perm.granted) continue
            count++
            script.append("pm revoke ").append(pkg).append(' ').append(perm.name)
                .append(" >/dev/null 2>&1 && ok=\$((ok+1)) || bad=\$((bad+1)); ")
        }
        if (count == 0) return pkg + " 当前没有已授予的运行时权限"
        script.append("echo GRANTED=\$ok FAILED=\$bad")
        val result = NbPriv.execAny(context, script.toString(), 120)
        val counts = parseCounts(result.output)
        if (counts == null) return "执行结果未知：" + explain(result)
        return "已收回 " + counts[0] + " 项权限，未生效 " + counts[1] + " 项"
    }

    fun revokeOps(context: Context, pkg: String): String {
        if (!writable(context)) return "需要 Root、Shizuku 或 Dhizuku 通道"
        val script = StringBuilder()
        script.append("ok=0; bad=0; ")
        for ((id, _) in OPS) {
            script.append("( appops set ").append(pkg).append(' ').append(id)
                .append(" default 2>/dev/null || cmd appops set ").append(pkg).append(' ').append(id)
                .append(" default 2>/dev/null ) && ok=\$((ok+1)) || bad=\$((bad+1)); ")
        }
        script.append("echo GRANTED=\$ok FAILED=\$bad")
        val result = NbPriv.execAny(context, script.toString(), 90)
        val counts = parseCounts(result.output)
        if (counts == null) return "执行结果未知：" + explain(result)
        return "已把应用操作恢复默认，成功 " + counts[0] + " 项，未生效 " + counts[1] + " 项"
    }

    private fun parseCounts(output: String): IntArray? {
        if (output.isBlank()) return null
        var granted = -1
        var failed = -1
        for (line in output.lines()) {
            val text = line.trim()
            if (text.startsWith("GRANTED=")) {
                granted = text.removePrefix("GRANTED=").trim().toIntOrNull() ?: -1
            } else if (text.startsWith("FAILED=")) {
                failed = text.removePrefix("FAILED=").trim().toIntOrNull() ?: -1
            }
        }
        if (granted < 0 || failed < 0) return null
        return intArrayOf(granted, failed)
    }
}
