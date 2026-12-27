package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.os.Process

object NbStable {

    data class Step(val title: String, val ok: Boolean, val detail: String)

    private fun commands(context: Context): List<Pair<String, String>> {
        val pkg = context.packageName
        val pid = Process.myPid()
        val list = ArrayList<Pair<String, String>>()
        list.add("加入电池优化白名单" to "dumpsys deviceidle whitelist +" + pkg)
        list.add("放开后台运行限制" to "cmd appops set " + pkg + " RUN_IN_BACKGROUND allow")
        list.add("放开任意后台运行" to "cmd appops set " + pkg + " RUN_ANY_IN_BACKGROUND allow")
        list.add("提高进程存活优先级" to "echo -800 > /proc/" + pid + "/oom_score_adj")
        return list
    }

    fun plan(context: Context): List<Pair<String, String>> = commands(context)

    fun apply(context: Context, channel: Int): List<Step> {
        val result = ArrayList<Step>()
        for ((title, command) in commands(context)) {
            val run = NbPriv.exec(context, command, channel, 12)
            val detail = run.output.trim()
            result.add(Step(title, run.ok, if (detail.isEmpty()) "退出码 " + run.code else detail.take(160)))
        }
        return result
    }

    fun describe(channel: Int): String = when (channel) {
        NbPriv.ROOT -> "Root 通道可完成全部项目，包括进程存活优先级调整"
        NbPriv.SHIZUKU -> "Shizuku 通道可完成白名单与后台限制调整，进程优先级项目需要 Root"
        NbPriv.DHIZUKU -> "Dhizuku 通道可完成部分系统设置，命令支持取决于系统版本"
        else -> "当前未获得提权，只能使用系统自带的后台限制设置"
    }
}
