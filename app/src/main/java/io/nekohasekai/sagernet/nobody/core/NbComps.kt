package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.nobody.browser.BrowserFs
import org.json.JSONArray

object NbComps {

    val kinds = listOf("页面", "服务", "广播接收器", "内容提供器")

    private val trackerHints = listOf(
        "tracker", "analytics", "adservice", "advert", "adsdk", "statistic", "metrics",
        "reporter", "crashlytics", "bugly", "umeng", "firebase", "telemetry", "beacon",
        "pixel", "collector", "attribution", "appsflyer", "adjust", "sensors", "growingio",
        "mixpanel", "amplitude", "countly", "umtracker", "apm", "logging",
    )

    private const val PREF = "nobody_comp_rules"

    private val prefs: SharedPreferences by lazy { app.getSharedPreferences(PREF, Context.MODE_PRIVATE) }

    fun isTracker(name: String): Boolean {
        val lower = name.lowercase()
        return trackerHints.any { lower.contains(it) }
    }

    fun trackerCount(comps: List<NbAppPerms.Comp>): Int = comps.count { isTracker(it.name) }

    fun exportedCount(comps: List<NbAppPerms.Comp>): Int = comps.count { it.exported }

    data class Filter(
        val kind: String = "",
        val onlyDisabled: Boolean = false,
        val onlyExported: Boolean = false,
        val onlyTracker: Boolean = false,
        val sort: Int = 0,
        val onlyCustomProcess: Boolean = false,
        val onlyRunning: Boolean = false,
        val onlyUnprotected: Boolean = false,
        val process: String = "",
        val pkg: String = "",
    )

    fun sortLabel(sort: Int): String = when (sort) {
        1 -> "按启用状态"
        2 -> "按组件类型"
        3 -> "追踪组件优先"
        4 -> "按导出状态"
        5 -> "按进程分组"
        6 -> "按运行状态"
        else -> "按组件名称"
    }

    fun sortEntries(): List<String> = listOf(
        sortLabel(0), sortLabel(1), sortLabel(2), sortLabel(3), sortLabel(4), sortLabel(5), sortLabel(6),
    )

    fun isUnprotected(comp: NbAppPerms.Comp): Boolean = comp.exported && comp.permission.isBlank() &&
        comp.readPermission.isBlank() && comp.writePermission.isBlank()

    fun customProcess(comp: NbAppPerms.Comp, pkg: String): Boolean =
        comp.process.isNotBlank() && comp.process != pkg && comp.process != comp.name

    fun arrange(list: List<NbAppPerms.Comp>, filter: Filter): List<NbAppPerms.Comp> {
        val matched = list.filter { comp ->
            (filter.kind.isEmpty() || comp.kind == filter.kind) &&
                (filter.process.isEmpty() || comp.process == filter.process) &&
                (!filter.onlyDisabled || !comp.enabled) &&
                (!filter.onlyExported || comp.exported) &&
                (!filter.onlyTracker || isTracker(comp.name)) &&
                (!filter.onlyCustomProcess || customProcess(comp, filter.pkg)) &&
                (!filter.onlyRunning || comp.running) &&
                (!filter.onlyUnprotected || isUnprotected(comp))
        }
        val comparator = when (filter.sort) {
            1 -> compareBy<NbAppPerms.Comp>({ it.enabled }, { it.short.lowercase() })
            2 -> compareBy({ kinds.indexOf(it.kind) }, { it.short.lowercase() })
            3 -> compareBy({ if (isTracker(it.name)) 0 else 1 }, { it.short.lowercase() })
            4 -> compareBy({ if (it.exported) 0 else 1 }, { it.short.lowercase() })
            5 -> compareBy({ it.process.lowercase() }, { it.short.lowercase() })
            6 -> compareBy({ if (it.running) 0 else 1 }, { it.short.lowercase() })
            else -> compareBy { it.short.lowercase() }
        }
        return matched.sortedWith(comparator)
    }

    fun setMany(context: Context, pkg: String, list: List<NbAppPerms.Comp>, enable: Boolean): Pair<Int, Int> {
        if (list.isEmpty()) return 0 to 0
        if (!NbAppPerms.writable(context)) return 0 to list.size
        val script = StringBuilder("ok=0; bad=0; ")
        for (comp in list) {
            val target = pkg + "/" + comp.short
            if (enable) {
                script.append("pm enable ").append(target)
                    .append(" >/dev/null 2>&1 && ok=\$((ok+1)) || bad=\$((bad+1)); ")
            } else {
                script.append("( pm disable-user --user 0 ").append(target)
                    .append(" >/dev/null 2>&1 || pm disable ").append(target)
                    .append(" >/dev/null 2>&1 ) && ok=\$((ok+1)) || bad=\$((bad+1)); ")
            }
        }
        script.append("echo COMPS=\$ok/\$bad")
        val result = NbPriv.execAny(context, script.toString(), 120)
        var ok = 0
        var bad = list.size
        for (line in result.output.lines()) {
            val text = line.trim()
            if (text.startsWith("COMPS=")) {
                val body = text.removePrefix("COMPS=")
                val parts = body.split('/')
                ok = parts.getOrNull(0)?.toIntOrNull() ?: 0
                bad = parts.getOrNull(1)?.toIntOrNull() ?: (list.size - ok)
            }
        }
        remember(context, pkg, list, enable, ok > 0)
        return ok to bad
    }

    fun restoreDefault(context: Context, pkg: String, current: List<NbAppPerms.Comp>): Int {
        val names = remembered(context, pkg)
        if (names.isEmpty()) return 0
        val targets = current.filter { names.contains(it.name) && !it.enabled }
        if (targets.isEmpty()) {
            forget(context, pkg)
            return 0
        }
        if (!NbAppPerms.writable(context)) return -1
        val script = StringBuilder("ok=0; bad=0; ")
        for (comp in targets) {
            script.append("pm enable ").append(pkg).append('/').append(comp.short)
                .append(" >/dev/null 2>&1 && ok=\$((ok+1)) || bad=\$((bad+1)); ")
        }
        script.append("echo COMPS=\$ok/\$bad")
        val result = NbPriv.execAny(context, script.toString(), 90)
        var ok = 0
        for (line in result.output.lines()) {
            val text = line.trim()
            if (text.startsWith("COMPS=")) {
                ok = text.removePrefix("COMPS=").split('/').firstOrNull()?.toIntOrNull() ?: 0
            }
        }
        forget(context, pkg)
        return ok
    }

    fun remembered(context: Context, pkg: String): Set<String> {
        val raw = prefs.getString(key(pkg), null) ?: return emptySet()
        return try {
            val arr = JSONArray(raw)
            val set = HashSet<String>(arr.length())
            for (i in 0 until arr.length()) set.add(arr.getString(i))
            set
        } catch (e: Exception) {
            emptySet()
        }
    }

    fun rememberedCount(context: Context, pkg: String): Int = remembered(context, pkg).size

    fun rememberNames(context: Context, pkg: String, names: List<String>, disabled: Boolean) {
        if (names.isEmpty()) return
        val set = remembered(context, pkg).toMutableSet()
        for (name in names) {
            if (disabled) set.add(name) else set.remove(name)
        }
        store(context, pkg, set)
    }

    private fun remember(context: Context, pkg: String, list: List<NbAppPerms.Comp>, enable: Boolean, applied: Boolean) {
        if (!applied) return
        rememberNames(context, pkg, list.map { it.name }, !enable)
    }

    private fun store(context: Context, pkg: String, set: Set<String>) {
        if (set.isEmpty()) {
            prefs.edit().remove(key(pkg)).apply()
        } else {
            val arr = JSONArray()
            set.sorted().forEach { arr.put(it) }
            prefs.edit().putString(key(pkg), arr.toString()).apply()
        }
    }

    fun forget(context: Context, pkg: String) {
        prefs.edit().remove(key(pkg)).apply()
    }

    private fun key(pkg: String): String = "pkg_" + pkg

    private const val IFW_DIR = "/data/system/ifw"

    fun ifwSupported(): Boolean = NbPriv.rootAvailable()

    fun ifwFile(pkg: String): String = IFW_DIR + "/" + pkg + ".xml"

    fun ifwRules(context: Context, pkg: String): String {
        if (!ifwSupported()) return ""
        val result = NbPriv.exec(context, "cat " + ifwFile(pkg) + " 2>/dev/null", NbPriv.ROOT, 30)
        return if (result.ok) result.output else ""
    }

    fun ifwBlockedCount(context: Context, pkg: String): Int =
        Regex("<component-filter").findAll(ifwRules(context, pkg)).count()

    fun ifwWrite(context: Context, pkg: String, comps: List<NbAppPerms.Comp>): NbPriv.Result {
        if (!ifwSupported()) return NbPriv.Result(false, -1, "IFW 规则需要 Root 通道", NbPriv.ROOT)
        val usable = comps.filter { it.kind != "内容提供器" }
        if (usable.isEmpty()) return NbPriv.Result(false, -1, "内容提供器不支持 IFW，请改用禁用组件", NbPriv.ROOT)
        val xml = ifwXml(pkg, usable)
        val encoded = android.util.Base64.encodeToString(xml.toByteArray(), android.util.Base64.NO_WRAP)
        val script = "mkdir -p " + IFW_DIR + "; echo " + encoded + " | base64 -d > " + ifwFile(pkg) +
            "; chmod 666 " + ifwFile(pkg) + "; echo written"
        return NbPriv.exec(context, script, NbPriv.ROOT, 60)
    }

    fun ifwClear(context: Context, pkg: String): NbPriv.Result {
        if (!ifwSupported()) return NbPriv.Result(false, -1, "IFW 规则需要 Root 通道", NbPriv.ROOT)
        return NbPriv.exec(context, "rm -f " + ifwFile(pkg) + "; echo cleared", NbPriv.ROOT, 30)
    }

    fun ifwXml(pkg: String, comps: List<NbAppPerms.Comp>): String {
        val activities = StringBuilder()
        val services = StringBuilder()
        val receivers = StringBuilder()
        for (comp in comps) {
            val line = "  <component-filter name=\"" + pkg + "/" + comp.name + "\"/>\n"
            when (comp.kind) {
                "页面" -> activities.append(line)
                "服务" -> services.append(line)
                "广播接收器" -> receivers.append(line)
            }
        }
        val builder = StringBuilder()
        builder.append("<rules>\n")
        if (activities.isNotEmpty()) builder.append("<activity block=\"true\" log=\"false\">\n").append(activities).append("</activity>\n")
        if (services.isNotEmpty()) builder.append("<service block=\"true\" log=\"false\">\n").append(services).append("</service>\n")
        if (receivers.isNotEmpty()) builder.append("<broadcast block=\"true\" log=\"false\">\n").append(receivers).append("</broadcast>\n")
        builder.append("</rules>")
        return builder.toString()
    }

    fun csv(pkg: String, label: String, comps: List<NbAppPerms.Comp>): String {
        val out = StringBuilder()
        out.append("包名,").append(pkg).append('\n')
        out.append("应用,").append(label).append('\n')
        out.append("导出时间,").append(BrowserFs.stamp(System.currentTimeMillis())).append('\n')
        out.append("合计,").append(comps.size).append(" 个组件\n\n")
        out.append("类型,类名,标签,启用,导出,可启动,追踪,运行中,进程,权限,启动模式,方向,授权名,URI授权,风险,过滤器\n")
        for (comp in comps) {
            out.append(comp.kind).append(',')
                .append(escape(comp.name)).append(',')
                .append(escape(comp.label)).append(',')
                .append(if (comp.enabled) "启用" else "禁用").append(',')
                .append(if (comp.exported) "是" else "否").append(',')
                .append(if (comp.launch) "是" else "否").append(',')
                .append(if (isTracker(comp.name)) "是" else "否").append(',')
                .append(if (comp.running) "是" else "否").append(',')
                .append(escape(comp.process)).append(',')
                .append(escape(comp.permission)).append(',')
                .append(escape(launchModeName(comp.launchMode))).append(',')
                .append(escape(orientationText(comp.orientation))).append(',')
                .append(escape(comp.authority)).append(',')
                .append(if (comp.grantUri) "是" else "否").append(',')
                .append(if (isUnprotected(comp)) "导出无权限" else "").append(',')
                .append(comp.filters).append('\n')
        }
        return out.toString()
    }

    fun json(pkg: String, label: String, comps: List<NbAppPerms.Comp>): String {
        val root = org.json.JSONObject()
        root.put("package", pkg)
        root.put("label", label)
        root.put("exportedAt", BrowserFs.stamp(System.currentTimeMillis()))
        root.put("total", comps.size)
        val array = org.json.JSONArray()
        for (comp in comps) {
            val item = org.json.JSONObject()
            item.put("kind", comp.kind)
            item.put("name", comp.name)
            item.put("label", comp.label)
            item.put("enabled", comp.enabled)
            item.put("exported", comp.exported)
            item.put("launchable", comp.launch)
            item.put("tracker", isTracker(comp.name))
            item.put("running", comp.running)
            item.put("process", comp.process)
            item.put("permission", comp.permission)
            item.put("directBoot", comp.directBoot)
            item.put("flags", comp.flags)
            item.put("launchMode", launchModeName(comp.launchMode))
            item.put("orientation", orientationText(comp.orientation))
            item.put("softInput", softInputText(comp.softInput))
            item.put("taskAffinity", comp.taskAffinity)
            item.put("authority", comp.authority)
            item.put("readPermission", comp.readPermission)
            item.put("writePermission", comp.writePermission)
            item.put("grantUri", comp.grantUri)
            item.put("unprotected", isUnprotected(comp))
            val patterns = org.json.JSONArray()
            comp.patterns.forEach { patterns.put(it) }
            item.put("patterns", patterns)
            item.put("manifest", manifestSnippet(comp))
            array.put(item)
        }
        root.put("components", array)
        return root.toString(2)
    }

    private fun escape(text: String): String {
        if (text.isBlank()) return ""
        if (text.contains(',') || text.contains('"')) {
            return "\"" + text.replace("\"", "\"\"") + "\""
        }
        return text
    }

    fun detail(comp: NbAppPerms.Comp): List<String> {
        val lines = ArrayList<String>(20)
        lines.add("类型：" + comp.kind)
        lines.add("类名：" + comp.name)
        if (comp.label.isNotBlank() && comp.label != comp.short) lines.add("标签：" + comp.label)
        lines.add("状态：" + if (comp.enabled) "启用" else "已禁用")
        if (comp.running) lines.add("运行：该组件的进程当前在运行")
        lines.add("导出：" + if (comp.exported) "对外可见，其他应用能直接调用" else "仅同包可见")
        if (comp.launch) lines.add("入口：该组件带 LAUNCHER，可以直接启动界面")
        if (isTracker(comp.name)) lines.add("追踪：名称命中广告或统计关键字，属于疑似追踪组件")
        if (comp.process.isNotBlank()) lines.add("进程：" + comp.process)
        if (comp.directBoot) lines.add("直启：Direct Boot 感知，锁屏未解锁时也能被拉起")
        if (comp.permission.isNotBlank()) lines.add("权限要求：" + comp.permission)
        when (comp.kind) {
            "页面" -> {
                lines.add("启动模式：" + launchModeText(comp.launchMode))
                lines.add("屏幕方向：" + orientationText(comp.orientation))
                lines.add("软键盘：" + softInputText(comp.softInput))
                if (comp.taskAffinity.isNotBlank()) lines.add("任务栈：" + comp.taskAffinity)
            }
            "服务" -> {
                lines.add("前台类型：" + foregroundText(comp.foreground))
            }
            "内容提供器" -> {
                if (comp.authority.isNotBlank()) lines.add("授权名：" + comp.authority)
                lines.add("URI 授权：" + if (comp.grantUri) "允许授予临时 URI 权限" else "不授予临时 URI 权限")
                lines.add("读取权限：" + comp.readPermission.ifBlank { "无" })
                lines.add("写入权限：" + comp.writePermission.ifBlank { "无" })
                if (comp.patterns.isNotEmpty()) {
                    lines.add("URI 路径：" + comp.patterns.take(8).joinToString("，"))
                }
            }
            else -> {
                lines.add("过滤器：" + comp.filters + " 组")
            }
        }
        lines.add("标志位：0x" + Integer.toHexString(comp.flags))
        if (isUnprotected(comp)) lines.add("风险：导出且无权限限制，任何应用都能直接调用")
        lines.add("")
        lines.add("Manifest 片段")
        manifestSnippet(comp).split('\n').forEach { lines.add("  " + it) }
        return lines
    }

    fun manifestSnippet(comp: NbAppPerms.Comp): String {
        val tag = when (comp.kind) {
            "页面" -> "activity"
            "服务" -> "service"
            "内容提供器" -> "provider"
            else -> "receiver"
        }
        val builder = StringBuilder()
        builder.append("<").append(tag).append(" android:name=\"").append(comp.name).append("\"")
        if (comp.exported) builder.append("\n    android:exported=\"true\"")
        if (comp.process.isNotBlank()) builder.append("\n    android:process=\"").append(comp.process).append("\"")
        if (comp.permission.isNotBlank()) builder.append("\n    android:permission=\"").append(comp.permission).append("\"")
        if (comp.directBoot) builder.append("\n    android:directBootAware=\"true\"")
        when (comp.kind) {
            "页面" -> {
                if (comp.launchMode > 0) builder.append("\n    android:launchMode=\"").append(launchModeName(comp.launchMode)).append("\"")
                if (comp.orientation != 0) builder.append("\n    android:screenOrientation=\"").append(orientationText(comp.orientation)).append("\"")
                if (comp.taskAffinity.isNotBlank()) builder.append("\n    android:taskAffinity=\"").append(comp.taskAffinity).append("\"")
            }
            "内容提供器" -> {
                if (comp.authority.isNotBlank()) builder.append("\n    android:authorities=\"").append(comp.authority).append("\"")
                if (comp.readPermission.isNotBlank()) builder.append("\n    android:readPermission=\"").append(comp.readPermission).append("\"")
                if (comp.writePermission.isNotBlank()) builder.append("\n    android:writePermission=\"").append(comp.writePermission).append("\"")
                if (comp.grantUri) builder.append("\n    android:grantUriPermissions=\"true\"")
            }
            "服务" -> {
                if (comp.foreground > 0) builder.append("\n    android:foregroundServiceType=\"").append(foregroundText(comp.foreground)).append("\"")
            }
        }
        builder.append(" />")
        return builder.toString()
    }

    fun launchModeName(mode: Int): String = when (mode) {
        1 -> "singleTop"
        2 -> "singleTask"
        3 -> "singleInstance"
        else -> "standard"
    }

    fun launchModeText(mode: Int): String = when (mode) {
        1 -> "singleTop · 栈顶复用"
        2 -> "singleTask · 独立任务栈"
        3 -> "singleInstance · 独占任务栈"
        else -> "standard · 每次新建"
    }

    fun orientationText(mode: Int): String = when (mode) {
        1 -> "竖屏"
        2 -> "横屏"
        3 -> "跟随用户"
        4 -> "跟随传感器"
        5 -> "跟随传感器，可上下翻转"
        6 -> "跟随传感器，可左右翻转"
        7 -> "跟随传感器，全向"
        8 -> "锁定当前方向"
        9 -> "反向竖屏"
        10 -> "反向横屏"
        11 -> "跟随用户，可翻转"
        12 -> "全屏锁定"
        13 -> "全传感器"
        else -> "未指定"
    }

    fun softInputText(mode: Int): String {
        val state = when (mode and 0x0f) {
            1 -> "不调整"
            2 -> "隐藏"
            3 -> "显示"
            4 -> "根据内容"
            5 -> "可见时调整大小"
            else -> "未指定"
        }
        val pan = if (mode and 0x10 != 0) " · 平移" else ""
        val resize = if (mode and 0x20 != 0) " · 缩放" else ""
        return state + pan + resize
    }

    fun foregroundText(type: Int): String {
        if (type <= 0) return "无前台类型"
        val names = ArrayList<String>()
        if (type and 1 != 0) names.add("数据同步")
        if (type and 2 != 0) names.add("媒体播放")
        if (type and 8 != 0) names.add("定位")
        if (type and 16 != 0) names.add("通话")
        if (type and 32 != 0) names.add("摄像头")
        if (type and 64 != 0) names.add("麦克风")
        if (type and 128 != 0) names.add("屏幕")
        if (type and 256 != 0) names.add("连接受限")
        if (names.isEmpty()) names.add("0x" + Integer.toHexString(type))
        return names.joinToString("、")
    }

    fun groups(comps: List<NbAppPerms.Comp>, pkg: String): List<Pair<String, Int>> {
        val map = LinkedHashMap<String, Int>()
        for (comp in comps) {
            val key = comp.process.ifBlank { pkg }
            map[key] = (map[key] ?: 0) + 1
        }
        return map.entries.map { it.key to it.value }.sortedByDescending { it.second }
    }

    fun launch(context: Context, pkg: String, comp: NbAppPerms.Comp): Boolean {
        if (comp.kind != "页面") return false
        val intent = Intent()
        intent.setClassName(pkg, comp.name)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
