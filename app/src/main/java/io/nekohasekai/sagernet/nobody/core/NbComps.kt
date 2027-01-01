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
    )

    fun sortLabel(sort: Int): String = when (sort) {
        1 -> "按启用状态"
        2 -> "按组件类型"
        3 -> "追踪组件优先"
        4 -> "按导出状态"
        else -> "按组件名称"
    }

    fun arrange(list: List<NbAppPerms.Comp>, filter: Filter): List<NbAppPerms.Comp> {
        val matched = list.filter { comp ->
            (filter.kind.isEmpty() || comp.kind == filter.kind) &&
                (!filter.onlyDisabled || !comp.enabled) &&
                (!filter.onlyExported || comp.exported) &&
                (!filter.onlyTracker || isTracker(comp.name))
        }
        val comparator = when (filter.sort) {
            1 -> compareBy<NbAppPerms.Comp>({ it.enabled }, { it.short.lowercase() })
            2 -> compareBy({ kinds.indexOf(it.kind) }, { it.short.lowercase() })
            3 -> compareBy({ if (isTracker(it.name)) 0 else 1 }, { it.short.lowercase() })
            4 -> compareBy({ if (it.exported) 0 else 1 }, { it.short.lowercase() })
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
        out.append("类型,类名,启用,导出,可启动,追踪,进程,权限,过滤器\n")
        for (comp in comps) {
            out.append(comp.kind).append(',')
                .append(escape(comp.name)).append(',')
                .append(if (comp.enabled) "启用" else "禁用").append(',')
                .append(if (comp.exported) "是" else "否").append(',')
                .append(if (comp.launch) "是" else "否").append(',')
                .append(if (isTracker(comp.name)) "是" else "否").append(',')
                .append(escape(comp.process)).append(',')
                .append(escape(comp.permission)).append(',')
                .append(comp.filters).append('\n')
        }
        return out.toString()
    }

    private fun escape(text: String): String {
        if (text.isBlank()) return ""
        if (text.contains(',') || text.contains('"')) {
            return "\"" + text.replace("\"", "\"\"") + "\""
        }
        return text
    }

    fun detail(comp: NbAppPerms.Comp): List<String> {
        val lines = ArrayList<String>(8)
        lines.add("类型：" + comp.kind)
        lines.add("类名：" + comp.name)
        lines.add("简称：" + comp.short)
        lines.add("状态：" + if (comp.enabled) "启用" else "已禁用")
        lines.add("导出：" + if (comp.exported) "对外可见，其他应用能直接调用" else "仅同包可见")
        if (comp.launch) lines.add("入口：该组件带 LAUNCHER，可以直接启动界面")
        if (isTracker(comp.name)) lines.add("追踪：名称命中广告或统计关键字，属于疑似追踪组件")
        if (comp.process.isNotBlank()) lines.add("进程：" + comp.process)
        if (comp.permission.isNotBlank()) lines.add("权限要求：" + comp.permission)
        lines.add("过滤器：" + comp.filters + " 组")
        return lines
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
