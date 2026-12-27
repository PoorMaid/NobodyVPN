package io.nekohasekai.sagernet.nobody.browser

import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbPerm
import io.nekohasekai.sagernet.nobody.core.NbPriv
import io.nekohasekai.sagernet.nobody.core.NbStable
import io.nekohasekai.sagernet.nobody.core.NbTask

class BrowserPrivilegeActivity : BrowserPageActivity() {

    override val pageTitle = "提权与权限"

    private var busy = false

    override fun onBarExtra(bar: LinearLayout) {
        val refresh = TextView(this)
        refresh.text = "刷新"
        refresh.textSize = 14f
        refresh.setTextColor(NbPalette.accent(this))
        refresh.setPadding(dp(10), dp(4), dp(6), dp(4))
        refresh.setOnClickListener { load() }
        bar.addView(refresh)
    }

    override fun onPageCreate() {
        load()
    }

    override fun onResume() {
        super.onResume()
        if (!busy) load()
    }

    private fun load() {
        busy = true
        NbTask.io {
            NbPriv.warmUp(this@BrowserPrivilegeActivity)
            val status = NbPriv.status(this@BrowserPrivilegeActivity)
            val diag = NbPriv.diag(this@BrowserPrivilegeActivity)
            NbUi.post {
                busy = false
                if (isFinishing || isDestroyed) return@post
                render(status, diag)
            }
        }
    }

    private fun shizukuValue(status: NbPriv.Status): String = when {
        !status.shizukuInstalled && !status.shizukuAlive -> "未安装"
        !status.shizukuAlive -> "服务未连接"
        !status.shizukuGranted -> "待授权"
        else -> "可用"
    }

    private fun dhizukuValue(status: NbPriv.Status): String = when {
        !status.dhizukuInstalled && !status.dhizukuReady -> "未安装"
        !status.dhizukuReady -> "服务未连接"
        !status.dhizukuGranted -> "待授权"
        else -> "可用"
    }

    private fun render(status: NbPriv.Status, diag: List<String>) {
        pageBody.removeAllViews()
        section("通道状态", "提权通道用于连接稳定性、文件读写、应用管理与终端命令")
        val stateCard = card()
        row("当前通道", "所有特权操作默认使用的身份", NbPriv.label(status.best))
        row("Root", "超级用户授权", if (status.root) "可用" else "不可用")
        row(
            "Shizuku",
            "以 shell 身份执行系统命令" + if (status.shizukuRoute.isBlank()) "" else "（" + status.shizukuRoute + "）",
            shizukuValue(status)
        ) {
            shizukuMenu(status)
        }
        row(
            "Dhizuku",
            "以设备所有者身份执行系统设置" + if (status.dhizukuRoute.isBlank()) "" else "（" + status.dhizukuRoute + "）",
            dhizukuValue(status)
        ) {
            dhizukuMenu(status)
        }

        section("授权操作")
        button("申请 Shizuku 授权") {
            NbTask.io { NbPriv.warmUp(this) }
            NbPriv.requestShizuku(this) { ok, message ->
                toast(message)
                load()
            }
        }
        button("申请 Dhizuku 授权") {
            NbPriv.requestDhizuku(this) { ok, message ->
                toast(message)
                load()
            }
        }
        button("打开 Shizuku") { NbPriv.openApp(this, NbPriv.PKG_SHEVERY, NbPriv.PKG_SHIZUKU) }
        button("打开 Dhizuku") { NbPriv.openApp(this, NbPriv.PKG_DHIZUKU) }

        section("连接稳定性", "通过特权通道调整系统对本应用的后台限制，减少连接被系统回收造成的掉线")
        hint(NbStable.describe(status.best))
        button("应用稳定性策略") { applyStable(status.best) }
        row("查看将执行的命令", "共 " + NbStable.plan(this).size + " 项") {
            NbSheet.showDetail(
                this,
                "稳定性策略命令",
                NbPriv.label(status.best) + " 通道",
                NbStable.plan(this).map { it.first + "：" + it.second }
            )
        }

        section("常规权限")
        row("存储访问", "读写公共目录与 SD 卡", if (NbPerm.storageGranted(this)) "已授权" else "未授权") {
            NbPerm.requestStorage(this)
        }
        row("通知", "连接状态、当前节点与实时流量显示在通知栏", if (NbPerm.notifyGranted(this)) "已授权" else "未授权") {
            notifyMenu()
        }
        row("使用情况", "应用管理中的今日用量统计", if (NbPerm.usageGranted(this)) "已授权" else "未授权") {
            NbPerm.requestUsage(this)
        }

        section("能力范围", "获得提权后，以下模块会自动优先使用特权通道")
        hint("文件管理：访问与写入普通权限无法到达的目录，包括 SD 卡与系统目录")
        hint("应用管理：停用、启用、卸载、清除数据等操作不再依赖系统的应用管理权限")
        hint("终端：以 Root、Shizuku 或 Dhizuku 身份执行命令，并运行 Linux 环境")

        section("诊断")
        button("查看诊断信息") {
            NbSheet.showDetail(this, "诊断信息", NbPriv.label(status.best), diag)
        }
    }

    private fun notifyMenu() {
        val granted = NbPerm.notifyGranted(this)
        val actions = ArrayList<NbSheet.Action>()
        if (!granted) {
            actions.add(NbSheet.Action("申请通知权限", emphasized = true, detail = "系统弹窗中允许即可，通知栏会显示连接与流量") {
                NbPerm.resetNotifyPrompt(this)
                if (!NbPerm.requestNotify(this)) toast("系统版本低于 Android 13，无需单独授权")
            })
        }
        actions.add(NbSheet.Action("打开系统通知设置", detail = "调整通知渠道、重要性、锁屏显示与声音") {
            NbPerm.openNotifySettings(this)
        })
        actions.add(NbSheet.Action("通知栏显示内容", detail = "连接状态、当前节点名称与上下行速率") {
            NbSheet.showDetail(
                this,
                "通知栏显示内容",
                if (granted) "当前已授权" else "当前未授权，授权后自动显示",
                listOf(
                    "连接状态：已连接、正在连接、已断开",
                    "当前节点：所选节点或订阅名称",
                    "实时流量：上行与下行速率，随连接状态刷新",
                    "快捷操作：通知内可直接断开或重连",
                    "被系统省电策略限制时，通知可能延后刷新",
                ),
            )
        })
        NbSheet.showMenu(this, "通知", if (granted) "已授权" else "未授权", actions, searchable = false)
    }

    private fun shizukuMenu(status: NbPriv.Status) {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action("申请授权") {
            NbPriv.requestShizuku(this) { ok, message ->
                toast(message)
                load()
            }
        })
        actions.add(NbSheet.Action("打开 Shizuku", detail = "在应用管理里给本应用打勾") {
            NbPriv.openApp(this, NbPriv.PKG_SHEVERY, NbPriv.PKG_SHIZUKU)
        })
        actions.add(NbSheet.Action("重新绑定服务", detail = "重新走官方 binder 与直连握手") {
            NbTask.io {
                NbPriv.warmUp(this@BrowserPrivilegeActivity)
                load()
            }
        })
        NbSheet.showMenu(this, "Shizuku", shizukuValue(status), actions)
    }

    private fun dhizukuMenu(status: NbPriv.Status) {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action("申请授权") {
            NbPriv.requestDhizuku(this) { ok, message ->
                toast(message)
                load()
            }
        })
        actions.add(NbSheet.Action("打开 Dhizuku") { NbPriv.openApp(this, NbPriv.PKG_DHIZUKU) })
        NbSheet.showMenu(this, "Dhizuku", dhizukuValue(status), actions)
    }

    private fun applyStable(channel: Int) {
        if (channel == NbPriv.APP) {
            toast("尚未获得提权，请先完成 Root 或 Shizuku 授权")
            return
        }
        toast("正在应用稳定性策略")
        NbTask.io {
            val steps = NbStable.apply(this@BrowserPrivilegeActivity, channel)
            val lines = steps.map { (if (it.ok) "成功  " else "失败  ") + it.title + "：" + it.detail }
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                NbSheet.showDetail(this, "稳定性策略结果", NbPriv.label(channel), lines)
            }
        }
    }

    companion object {
        fun start(context: android.content.Context) {
            runCatching {
                context.startActivity(android.content.Intent(context, BrowserPrivilegeActivity::class.java))
            }
        }
    }
}
