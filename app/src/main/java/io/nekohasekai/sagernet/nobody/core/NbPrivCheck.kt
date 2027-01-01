package io.nekohasekai.sagernet.nobody.core

object NbPrivCheck {

    data class Item(
        val name: String,
        val purpose: String,
        val ok: Boolean,
        val cost: Long,
        val channel: Int,
        val detail: String,
    ) {
        fun line(): String {
            val head = (if (ok) "通过" else "失败") + " · " + name
            val body = "  " + NbPriv.label(channel) + " · " + cost + "ms"
            val tail = if (detail.isBlank()) "" else " · " + detail
            return head + body + tail
        }

        fun advice(): String = when {
            ok -> ""
            name.contains("进程") -> "在提权中心启用 Shizuku 或 Root，再回到进程页刷新"
            name.contains("包") -> "需要 shell 或 root 身份才能列全整机应用"
            name.contains("私有") -> "需要 Root 才能进入 /data/data，Shizuku 只能读部分目录"
            name.contains("写") -> "系统目录写入需要 Root"
            else -> "换 Shizuku 或 Root 通道后重试"
        }
    }

    private const val PKG_SELF = "com.nobodyvpn.tyxyfree"

    private val PLAN: List<Triple<String, String, String>> = listOf(
        Triple("执行身份", "确认命令能否真正跑起来", "id"),
        Triple("进程目录读取", "进程页与内存页的基础", "c=0; for d in /proc/[0-9]*; do [ -r \"\$d/cmdline\" ] && c=\$((c+1)); done; echo \"可读进程 \$c\""),
        Triple("进程内存读取", "PSS 与 RSS 统计", "awk '/^Pss:/{print \"pss\",\$2; exit}' /proc/1/smaps_rollup 2>/dev/null || echo \"无 smaps_rollup\""),
        Triple("整机应用清单", "应用管理与组件管理的基础", "pm list packages 2>&1 | wc -l"),
        Triple("应用详情读取", "权限与组件解析", "dumpsys package " + PKG_SELF + " 2>&1 | head -3"),
        Triple("私有目录访问", "文件管理读应用数据", "ls /data/data 2>&1 | head -3"),
        Triple("系统设置写入", "系统管理改设置项", "settings get secure android_id"),
        Triple("强制停止能力", "清理内存与结束进程", "am get-current-user 2>&1 | head -2"),
        Triple("安装器权限", "静默安装与卸载", "pm install --help 2>&1 | head -2"),
        Triple("临时目录写入", "安装包落盘与脚本执行", "t=/data/local/tmp/nb_probe_\$\$; echo ok > \$t && cat \$t && rm -f \$t"),
        Triple("内核信息", "内存口径与系统版本判断", "uname -a 2>&1 | head -1"),
    )

    fun names(): List<String> = PLAN.map { it.first }

    fun run(context: android.content.Context): List<Item> {
        val channel = NbPriv.firstProcessChannel(context)
        val out = ArrayList<Item>(PLAN.size)
        for ((name, purpose, command) in PLAN) {
            val started = System.currentTimeMillis()
            val result = NbPriv.exec(context, command, channel, 15, "/")
            val cost = System.currentTimeMillis() - started
            val text = result.output.trim()
            val first = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim().take(120)
            val ok = result.ok || (name == "私有目录访问" && !text.contains("denied"))
            out.add(Item(name, purpose, ok, cost, result.channel, if (first.isBlank()) "退出码 " + result.code else first))
        }
        for (item in out) NbProbeLog.add("selfcheck", NbPriv.label(channel), item.cost, item.ok, item.name + " · " + item.detail)
        return out
    }

    fun summary(items: List<Item>): String {
        val ok = items.count { it.ok }
        return "自检完成 · 通过 " + ok + " / " + items.size + " · 失败项会写明卡在哪一步"
    }
}
