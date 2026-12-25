package io.nekohasekai.sagernet.nobody.core

import android.os.Build
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.nobody.NobodySubscriptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object NbDiag {

    private val format = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())

    private fun versionName(): String = try {
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        info.versionName ?: "?"
    } catch (e: Throwable) {
        "?"
    }

    private fun sourceLine(id: String, name: String): String {
        val state = NbSources.stateOf(id)
        return when {
            state.lastOkAt <= 0L && state.lastTryAt <= 0L -> "  $name: 尚未同步"
            state.failCount > 0 -> "  $name: 失败 ${state.failCount} 次 · " +
                format.format(Date(state.lastTryAt)) + " · " + (state.lastError ?: "unknown")
            else -> "  $name: 成功 " + format.format(Date(state.lastOkAt)) + " · " + state.nodeCount + " 个节点"
        }
    }

    private suspend fun lockedLine(): String {
        val id = NbPrefs.lockedId
        if (id == 0L) return "未锁定"
        val entity = runCatching {
            NobodySubscriptions.allServersSorted().firstOrNull { it.id == id }
        }.getOrNull()
        return if (entity == null) "已失效（id=$id）" else entity.displayName()
    }

    private fun lastCrashLine(): String? = runCatching {
        val dir = app.getExternalFilesDir(null) ?: app.cacheDir
        val file = java.io.File(dir, "nobody_crash.log")
        if (!file.exists()) return null
        val text = file.readText()
        if (text.isBlank()) return null
        val block = text.substringAfterLast("[CRASH]", "").trim()
        if (block.isEmpty()) return null
        block.lineSequence().take(2).joinToString(" | ").take(160)
    }.getOrNull()

    suspend fun report(): String {
        val builder = StringBuilder()
        builder.append("NobodyVPN ").append(versionName()).append("\n")
        builder.append("设备: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
            .append(" · Android ").append(Build.VERSION.RELEASE)
            .append(" · SDK ").append(Build.VERSION.SDK_INT).append("\n")
        builder.append("服务状态: ").append(DataStore.serviceState.name)
            .append(" · 会话阶段: ").append(NobodySubscriptions.phase.name).append("\n")
        builder.append("守护: ").append(if (NbGuard.isArmed()) "待命" else "未启动")
            .append(" · 断线自愈: ").append(if (NbPrefs.autoHeal) "开" else "关")
            .append(" · 自动择优: ").append(if (NbPrefs.autoImprove) "开" else "关").append("\n")
        builder.append("启动自动连接: ").append(if (NbPrefs.autoConnect) "开" else "关").append("\n")
        builder.append("线程: ").append(NbTask.snapshot()).append("\n")
        builder.append("测速: 超时 ").append(NbPrefs.probeTimeoutMs / 1000).append("s")
            .append(" · 并发 ").append(NbPrefs.probeConcurrency)
            .append(" · 地址 ").append(NbPrefs.probeUrl.ifBlank { io.nekohasekai.sagernet.database.DataStore.connectionTestURL })
            .append("\n")
        builder.append("DNS: 远程 ").append(io.nekohasekai.sagernet.database.DataStore.remoteDns)
            .append(" · 本地 ").append(io.nekohasekai.sagernet.database.DataStore.directDns).append("\n")
        val owner = NbSourceMap.countBySource()
        builder.append("来源归属: ").append(owner.size).append(" 个来源 · 手动 ")
            .append(owner[NbSourceMap.MANUAL] ?: 0).append("\n")
        builder.append("出口失败节点: ").append(NbHealthStore.egressBadCount()).append("\n")
        builder.append("场景: ").append(NbScene.currentName() ?: "未保存").append("\n")
        builder.append("连接校验: ").append(NbEgress.line()).append("\n")
        builder.append("锁定节点: ").append(lockedLine()).append("\n")
        lastCrashLine()?.let { builder.append("上次崩溃: ").append(it).append("\n") }
        builder.append("优先地区: ")
            .append(NbPrefs.preferRegion.ifBlank { "未设置" }).append("\n")
        builder.append("分流模式: ").append(NbRouteMode.label(NbPrefs.routeMode))
            .append(" · 订阅更新间隔: ").append(NbPrefs.syncHours).append("小时\n")
        run {
            val usage = NbUsage.snapshot()
            builder.append("今日流量: ↑").append(NbUsage.format(usage.up))
                .append(" ↓").append(NbUsage.format(usage.down))
                .append(" · 连接 ").append(NbUsage.formatDuration(usage.seconds)).append("\n")
        }
        builder.append("列表排序: ").append(
            when (NbPrefs.sortMode) {
                NbPrefs.SORT_NAME -> "名称"
                NbPrefs.SORT_FAV -> "收藏优先"
                else -> "延迟优先"
            }
        ).append("\n")

        val current = NobodySubscriptions.selectedEntity()
        if (current == null) {
            builder.append("当前节点: 无\n")
        } else {
            builder.append("当前节点: ").append(current.displayName())
            if (current.ping > 0) builder.append(" · ").append(current.ping).append("ms")
            builder.append(" · 状态 ").append(current.status).append("\n")
        }

        val stats = NbPool.stats(DataStore.selectedProxy)
        builder.append("节点池: 共 ").append(stats.total)
            .append(" · 可用 ").append(stats.alive)
            .append(" · 待测 ").append(stats.unknown)
            .append(" · 失效 ").append(stats.dead).append("\n")
        builder.append("收藏: ").append(NbFavs.count()).append(" 个\n")
        if (stats.lastProbeAt > 0) {
            builder.append("上次测速: ").append(format.format(Date(stats.lastProbeAt))).append("\n")
        }
        builder.append("最近状态: ").append(NobodySubscriptions.lastStatus().ifBlank { "-" }).append("\n")

        builder.append("线程: 后台池 3 路 · nobody 线程 ")
            .append(Thread.getAllStackTraces().keys.count { it.name.startsWith("nobody") })
            .append(" 个 · 进程线程 ").append(Thread.activeCount()).append("\n")

        builder.append("订阅源:\n")
        for (source in NbSources.all()) {
            builder.append(sourceLine(source.id, source.name)).append("\n")
        }

        val events = NbEventLog.recent(12)
        builder.append("最近掉线与自愈:\n")
        if (events.isEmpty()) {
            builder.append("  暂无记录\n")
        } else {
            for (line in events) builder.append("  ").append(line).append("\n")
        }
        return builder.toString().trimEnd()
    }
}
