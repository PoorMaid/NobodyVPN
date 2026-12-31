package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserAppPermBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbAppPerms
import io.nekohasekai.sagernet.nobody.core.NbErr
import io.nekohasekai.sagernet.nobody.core.NbSelect
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import kotlinx.coroutines.Job

class BrowserAppPermActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserAppPermBinding
    private lateinit var adapter: CellAdapter

    private var pkg = ""
    private var label = ""
    private var tab = TAB_PERM
    private var keyword = ""
    private var compKind = ""
    private var compSort = 0
    private var compOnlyDisabled = false
    private var selectBar: NbSelect.Bar? = null
    private val select = NbSelect.State { onSelectChanged() }
    private var perms: List<NbAppPerms.Perm> = emptyList()
    private var ops: List<NbAppPerms.Op> = emptyList()
    private var comps: List<NbAppPerms.Comp> = emptyList()
    private var cells: List<Cell> = emptyList()
    private var token = 0
    private var job: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserAppPermBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        pkg = intent?.getStringExtra(EXTRA_PKG).orEmpty()
        label = intent?.getStringExtra(EXTRA_LABEL).orEmpty()
        if (pkg.isBlank()) {
            NbUi.toast(this, "没有指定应用")
            finish()
            return
        }
        adapter = CellAdapter()
        selectBar = NbSelect.Bar(this)
        binding.apList.layoutManager = LinearLayoutManager(this)
        binding.apList.adapter = adapter
        binding.btnApBack.setOnClickListener { finish() }
        binding.btnApClose.setOnClickListener { finish() }
        binding.btnApMore.setOnClickListener { showMore() }
        binding.btnApGrant.setOnClickListener { confirmGrantAll() }
        binding.apTabPerm.setOnClickListener { switchTab(TAB_PERM) }
        binding.apTabOp.setOnClickListener { switchTab(TAB_OP) }
        binding.apTabComp.setOnClickListener { switchTab(TAB_COMP) }
        binding.apTitle.text = if (label.isBlank()) "权限管理" else "权限管理 · " + label
        loadHeader()
        renderTabs()
        reload()
    }

    override fun onDestroy() {
        job?.cancel()
        selectBar?.hide()
        super.onDestroy()
    }

    private fun loadHeader() {
        val manager = packageManager
        val info = runCatching { manager.getApplicationInfo(pkg, 0) }.getOrNull()
        if (info != null) {
            val name = runCatching { info.loadLabel(manager).toString() }.getOrDefault(label)
            binding.apName.text = name
            binding.apIcon.setImageDrawable(runCatching { info.loadIcon(manager) }.getOrNull())
            if (label.isBlank()) {
                label = name
                binding.apTitle.text = "权限管理 · " + name
            }
        } else {
            binding.apName.text = label.ifBlank { pkg }
        }
        binding.apPkg.text = pkg
        val writable = NbAppPerms.writable(this)
        binding.apChannel.text = if (writable) {
            "可修改 · 当前通道 " + NbAppPerms.channelLabel(this)
        } else {
            "只读 · 没有 Root / Shizuku / Dhizuku 通道，只能查看"
        }
        binding.apChannel.setTextColor(
            if (writable) NbPalette.accent(this) else NbPalette.textSecondary(this),
        )
        binding.btnApGrant.isEnabled = writable
        binding.btnApGrant.alpha = if (writable) 1f else 0.45f
    }

    private fun renderTabs() {
        val accent = NbPalette.accent(this)
        val secondary = NbPalette.textSecondary(this)
        binding.apTabPerm.setTextColor(if (tab == TAB_PERM) accent else secondary)
        binding.apTabOp.setTextColor(if (tab == TAB_OP) accent else secondary)
        binding.apTabComp.setTextColor(if (tab == TAB_COMP) accent else secondary)
    }

    private fun switchTab(next: Int) {
        if (tab == next) return
        tab = next
        if (select.active) select.clear()
        renderTabs()
        compose()
    }

    private fun reload() {
        token++
        val current = token
        job?.cancel()
        binding.apState.text = "正在读取…"
        binding.apEmpty.visibility = View.GONE
        job = NbTask.launchHeavy {
            val readPerms = NbAppPerms.readPerms(this@BrowserAppPermActivity, pkg)
            val readOps = NbAppPerms.readOps(this@BrowserAppPermActivity, pkg)
            val readComps = NbAppPerms.components(this@BrowserAppPermActivity, pkg)
            NbUi.postAlive(this@BrowserAppPermActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (current != token) return@postAlive
                perms = readPerms
                ops = readOps
                comps = readComps
                compose()
            }
        }
    }

    private fun compose() {
        val list = ArrayList<Cell>()
        when (tab) {
            TAB_PERM -> {
                for ((index, perm) in perms.withIndex()) {
                    if (!match(perm.label, perm.name)) continue
                    val effective = effectiveGranted(perm)
                    val marks = StringBuilder()
                    if (perm.special) marks.append("特殊")
                    if (perm.risky) {
                        if (marks.isNotEmpty()) marks.append(" · ")
                        marks.append("敏感")
                    }
                    val title = if (marks.isEmpty()) perm.label else perm.label + "（" + marks + "）"
                    list.add(
                        Cell(
                            kind = KIND_PERM,
                            title = title,
                            sub = perm.name,
                            state = if (effective) "已授予" else "未授予",
                            tone = if (effective) TONE_ON else TONE_OFF,
                            index = index,
                            switched = effective,
                        ),
                    )
                }
            }
            TAB_OP -> {
                for (group in NbAppPerms.OP_GROUPS) {
                    var head = false
                    for ((index, op) in ops.withIndex()) {
                        if (!match(op.label, op.id)) continue
                        if (NbAppPerms.groupOf(op.id) != group) continue
                        if (!head) {
                            head = true
                            list.add(Cell(KIND_HEADER, group, "", "", TONE_NEUTRAL, -1, false, true))
                        }
                        val state = when (op.mode) {
                            "allow" -> "允许"
                            "deny" -> "拒绝"
                            "ignore" -> "忽略"
                            "default" -> "默认"
                            else -> op.mode
                        }
                        list.add(
                            Cell(
                                kind = KIND_OP,
                                title = op.label,
                                sub = op.id + " · " + op.note,
                                state = state,
                                tone = when (op.mode) {
                                    "allow" -> TONE_ON
                                    "deny" -> TONE_OFF
                                    else -> TONE_NEUTRAL
                                },
                                index = index,
                                switched = op.allowed,
                            ),
                        )
                    }
                }
            }
            else -> {
                val kinds = listOf("页面", "服务", "广播接收器", "内容提供器")
                val base = comps.withIndex().filter { row ->
                    match(row.value.short, row.value.name) &&
                        (compKind.isEmpty() || row.value.kind == compKind) &&
                        (!compOnlyDisabled || !row.value.enabled)
                }
                val sorted = when (compSort) {
                    1 -> base.sortedWith(compareBy({ it.value.enabled }, { it.value.short.lowercase() }))
                    2 -> base.sortedWith(compareBy({ kinds.indexOf(it.value.kind) }, { it.value.short.lowercase() }))
                    else -> base.sortedBy { it.value.short.lowercase() }
                }
                if (compKind.isEmpty()) {
                    for (kind in kinds) {
                        val group = sorted.filter { it.value.kind == kind }
                        if (group.isEmpty()) continue
                        list.add(Cell(KIND_HEADER, kind, "", "", TONE_NEUTRAL, -1, false, true, group.size))
                        for ((index, comp) in group) list.add(compCell(index, comp))
                    }
                } else {
                    for ((index, comp) in sorted) list.add(compCell(index, comp))
                }
            }
        }
        cells = list
        adapter.submit(list)
        binding.apEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        binding.apEmpty.text = when {
            list.isNotEmpty() -> ""
            keyword.isNotBlank() -> "没有匹配「" + keyword + "」的条目"
            tab == TAB_PERM -> "这个应用没有声明任何权限"
            tab == TAB_OP -> "读取不到应用操作状态，通常是提权通道不可用"
            else -> "这个应用没有可管理的组件"
        }
        binding.apState.text = summary()
    }

    private fun summary(): String {
        val granted = perms.count { effectiveGranted(it) }
        val allowed = ops.count { it.allowed }
        val deniedComp = comps.count { !it.enabled }
        val head = "权限 " + granted + "/" + perms.size + " 已授予"
        val mid = "应用操作 " + allowed + "/" + ops.size + " 允许"
        val tail = if (deniedComp > 0) "组件 " + deniedComp + " 个已禁用" else "组件全部正常"
        return head + " · " + mid + " · " + tail + if (keyword.isBlank()) "" else " · 过滤「" + keyword + "」"
    }

    private fun match(title: String, sub: String): Boolean {
        if (keyword.isBlank()) return true
        val key = keyword.lowercase()
        return title.lowercase().contains(key) || sub.lowercase().contains(key)
    }

    private fun onCell(cell: Cell) {
        if (cell.header) return
        when (cell.kind) {
            KIND_PERM -> togglePerm(cell)
            KIND_OP -> cycleOp(cell)
            else -> toggleComp(cell)
        }
    }

    private fun effectiveGranted(perm: NbAppPerms.Perm): Boolean {
        if (!perm.special) return perm.granted
        val op = NbAppPerms.opOf(perm.name) ?: return perm.granted
        val found = ops.firstOrNull { it.id == op } ?: return perm.granted
        return found.allowed
    }

    private fun togglePerm(cell: Cell) {
        val perm = perms.getOrNull(cell.index) ?: return
        if (!NbAppPerms.writable(this)) {
            NbUi.toast(this, "需要 Root、Shizuku 或 Dhizuku 通道才能修改权限")
            return
        }
        if (perm.special) {
            val op = NbAppPerms.opOf(perm.name)
            if (op != null && ops.any { it.id == op }) {
                NbUi.toast(this, perm.label + " 由应用操作控制，已切到「应用操作」")
                switchTab(TAB_OP)
                return
            }
            NbUi.toast(this, perm.label + " 是系统保留权限，需要到系统设置里授予")
            return
        }
        val grant = !perm.granted
        NbTask.io {
            val result = NbAppPerms.setPerm(this@BrowserAppPermActivity, pkg, perm.name, grant)
            val after = NbAppPerms.readPerms(this@BrowserAppPermActivity, pkg)
            NbUi.postAlive(this@BrowserAppPermActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (!result.ok) {
                    NbUi.toast(this@BrowserAppPermActivity, "修改失败：" + NbAppPerms.explain(result))
                    return@postAlive
                }
                perms = after
                compose()
                NbUi.toast(this@BrowserAppPermActivity, if (grant) "已授予 " + perm.label else "已收回 " + perm.label)
            }
        }
    }

    private fun cycleOp(cell: Cell) {
        val op = ops.getOrNull(cell.index) ?: return
        if (!NbAppPerms.writable(this)) {
            NbUi.toast(this, "需要 Root、Shizuku 或 Dhizuku 通道才能修改应用操作")
            return
        }
        val next = when (op.mode) {
            "allow" -> "deny"
            "deny" -> "default"
            else -> "allow"
        }
        NbTask.io {
            val result = NbAppPerms.setOp(this@BrowserAppPermActivity, pkg, op.id, next)
            val after = NbAppPerms.readOps(this@BrowserAppPermActivity, pkg)
            NbUi.postAlive(this@BrowserAppPermActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (!result.ok) {
                    NbUi.toast(this@BrowserAppPermActivity, "修改失败：" + NbAppPerms.explain(result))
                    return@postAlive
                }
                ops = after
                compose()
                NbUi.toast(this@BrowserAppPermActivity, op.label + " → " + modeText(next))
            }
        }
    }

    private fun toggleComp(cell: Cell) {
        val comp = comps.getOrNull(cell.index) ?: return
        if (!NbAppPerms.writable(this)) {
            NbUi.toast(this, "需要 Root、Shizuku 或 Dhizuku 通道才能启停组件")
            return
        }
        if (comp.enabled) {
            NbSheet.showConfirm(
                this,
                "禁用组件",
                comp.short + "\n\n禁用后这个" + comp.kind + "会停止响应，相关功能可能失效。系统组件的禁用可能导致应用崩溃，请确认后再操作。",
                "禁用",
                danger = true,
            ) {
                applyComp(comp, false)
            }
        } else {
            applyComp(comp, true)
        }
    }

    private fun applyComp(comp: NbAppPerms.Comp, enable: Boolean) {
        NbTask.io {
            val result = NbAppPerms.setComponent(this@BrowserAppPermActivity, pkg, comp, enable)
            val after = NbAppPerms.components(this@BrowserAppPermActivity, pkg)
            NbUi.postAlive(this@BrowserAppPermActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (!result.ok) {
                    NbUi.toast(this@BrowserAppPermActivity, "操作失败：" + NbAppPerms.explain(result))
                    return@postAlive
                }
                comps = after
                compose()
                NbUi.toast(this@BrowserAppPermActivity, comp.short + (if (enable) " 已启用" else " 已禁用"))
            }
        }
    }

    private fun confirmGrantAll() {
        if (!NbAppPerms.writable(this)) {
            NbUi.toast(this, "需要 Root、Shizuku 或 Dhizuku 通道")
            return
        }
        if (perms.isEmpty() && ops.isEmpty()) {
            NbUi.toast(this, "还没有读取到权限与操作，请稍后重试")
            return
        }
        openGrantPage()
    }

    private fun openGrantPage() {
        val intent = Intent(this, BrowserPermGrantActivity::class.java)
        intent.putExtra(BrowserPermGrantActivity.EXTRA_PKG, pkg)
        intent.putExtra(BrowserPermGrantActivity.EXTRA_LABEL, label)
        runCatching { startActivity(intent) }.onFailure { NbUi.toast(this, "打开失败：" + NbErr.text(it)) }
    }

    private fun runGrantAll() {
        binding.apState.text = "正在授予…"
        NbTask.launchHeavy {
            val report = NbAppPerms.grantAll(this@BrowserAppPermActivity, pkg, perms)
            val afterPerms = NbAppPerms.readPerms(this@BrowserAppPermActivity, pkg)
            val afterOps = NbAppPerms.readOps(this@BrowserAppPermActivity, pkg)
            NbUi.postAlive(this@BrowserAppPermActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                perms = afterPerms
                ops = afterOps
                compose()
                NbSheet.showDetail(
                    this@BrowserAppPermActivity,
                    "授予结果",
                    report,
                    listOf(
                        report,
                        "",
                        "当前状态：" + summary(),
                        "已授予 " + perms.count { it.granted } + " 项权限，允许 " + ops.count { it.allowed } + " 项应用操作",
                        "部分权限是系统保留权限，无法通过 shell 授予，属于正常现象。",
                    ),
                )
            }
        }
    }

    private fun showMore() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("刷新", R.drawable.ic_baseline_refresh_24) { reload() })
        actions.add(NbSheet.Action("按名称过滤", R.drawable.ic_baseline_manage_search_24, detail = if (keyword.isBlank()) "当前显示全部" else "过滤：" + keyword) {
            askKeyword()
        })
        actions.add(
            NbSheet.Action("一键授予全部", R.drawable.ic_baseline_security_24, emphasized = true, detail = "逐条勾选后开始授权") {
                if (!NbAppPerms.writable(this)) {
                    NbUi.toast(this, "需要提权通道")
                } else {
                    openGrantPage()
                }
            },
        )
        actions.add(NbSheet.Action("快速全授（不勾选）", R.drawable.nobody_ic_check, danger = true) {
            confirmQuickGrant()
        })
        actions.add(NbSheet.Action("一键恢复应用操作默认", R.drawable.ic_baseline_refresh_24) {
            if (!NbAppPerms.writable(this)) {
                NbUi.toast(this, "需要提权通道")
            } else {
                NbTask.io {
                    val report = NbAppPerms.revokeOps(this@BrowserAppPermActivity, pkg)
                    val after = NbAppPerms.readOps(this@BrowserAppPermActivity, pkg)
                    NbUi.postAlive(this@BrowserAppPermActivity) {
                        if (isFinishing || isDestroyed) return@postAlive
                        ops = after
                        compose()
                        NbUi.toast(this@BrowserAppPermActivity, report)
                    }
                }
            }
        })
        actions.add(NbSheet.Action("一键收回已授予权限", R.drawable.ic_action_delete, danger = true) {
            if (!NbAppPerms.writable(this)) {
                NbUi.toast(this, "需要提权通道")
            } else {
                NbSheet.showConfirm(
                    this,
                    "收回权限",
                    "会收回 " + pkg + " 当前已授予的全部运行时权限，应用的部分功能会立刻失效。",
                    "收回",
                    danger = true,
                ) {
                    NbTask.io {
                        val report = NbAppPerms.revokeAll(this@BrowserAppPermActivity, pkg, perms)
                        val after = NbAppPerms.readPerms(this@BrowserAppPermActivity, pkg)
                        NbUi.postAlive(this@BrowserAppPermActivity) {
                            if (isFinishing || isDestroyed) return@postAlive
                            perms = after
                            compose()
                            NbUi.toast(this@BrowserAppPermActivity, report)
                        }
                    }
                }
            }
        })
        actions.add(NbSheet.Action("系统应用详情页", R.drawable.ic_baseline_info_24) { openSystemDetail() })
        actions.add(NbSheet.Action("复制包名", R.drawable.ic_nobody_copy) { BrowserClip.copy(this, pkg, "包名") })
        actions.add(NbSheet.Action("组件管理", R.drawable.ic_baseline_layers_24) { switchTab(TAB_COMP) })
        if (tab == TAB_COMP) {
            actions.add(NbSheet.Action("组件类型：全部", R.drawable.ic_baseline_apps_24, section = "组件筛选", checked = compKind.isEmpty(), detail = comps.size.toString() + " 项") {
                compKind = ""
                compose()
            })
            for (kind in listOf("页面", "服务", "广播接收器", "内容提供器")) {
                val count = comps.count { it.kind == kind }
                actions.add(NbSheet.Action("组件类型：" + kind, R.drawable.ic_baseline_layers_24, section = "组件筛选", checked = compKind == kind, detail = count.toString() + " 项") {
                    compKind = kind
                    compose()
                })
            }
            actions.add(NbSheet.Action("排序：名称", R.drawable.ic_baseline_view_list_24, section = "组件排序", checked = compSort == 0) {
                compSort = 0
                compose()
            })
            actions.add(NbSheet.Action("排序：启用状态", R.drawable.ic_baseline_swap_horiz_24, section = "组件排序", checked = compSort == 1) {
                compSort = 1
                compose()
            })
            actions.add(NbSheet.Action("排序：组件类型", R.drawable.ic_baseline_compare_arrows_24, section = "组件排序", checked = compSort == 2) {
                compSort = 2
                compose()
            })
            actions.add(
                NbSheet.Action(
                    "仅显示已禁用组件",
                    R.drawable.ic_baseline_lock_24,
                    section = "组件筛选",
                    checked = compOnlyDisabled,
                    onToggle = { on ->
                        compOnlyDisabled = on
                        compose()
                    },
                    onClick = {
                        compOnlyDisabled = !compOnlyDisabled
                        compose()
                    },
                ),
            )
            actions.add(NbSheet.Action("批量禁用组件", R.drawable.ic_action_delete, section = "组件批量", danger = true, detail = "长按组件行进入多选") {
                if (!NbAppPerms.writable(this)) {
                    NbUi.toast(this, "需要 Root、Shizuku 或 Dhizuku 通道")
                } else {
                    select.enter(null)
                }
            })
        }
        actions.add(NbSheet.Action("提权通道详情", R.drawable.ic_baseline_security_24) {
            runCatching { startActivity(Intent(this, BrowserPrivilegeActivity::class.java)) }
                .onFailure { NbUi.toast(this, "打开失败：" + NbErr.text(it)) }
        })
        NbSheet.showMenu(this, "权限管理", pkg, actions)
    }

    private fun confirmQuickGrant() {
        if (!NbAppPerms.writable(this)) {
            NbUi.toast(this, "需要提权通道")
            return
        }
        NbSheet.showConfirm(
            this,
            "快速全授",
            "会给 " + pkg + " 授予它声明的 " + perms.size + " 项权限，并把 " + ops.size + " 项应用操作设为允许。\n\n这是高权限操作，建议只对可信应用使用。",
            "开始授予",
        ) {
            runGrantAll()
        }
    }

    private fun askKeyword() {
        val input = EditText(this)
        input.setText(keyword)
        input.hint = "输入权限名或组件名的一部分"
        input.textSize = 14f
        input.setPadding(dp(12), dp(10), dp(12), dp(10))
        input.background = getDrawable(R.drawable.bg_nobody_field)
        AlertDialog.Builder(this)
            .setTitle("过滤")
            .setView(input)
            .setNeutralButton("清空") { _, _ ->
                keyword = ""
                compose()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                keyword = input.text.toString().trim()
                compose()
            }
            .show()
    }

    private fun openSystemDetail() {
        val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        intent.data = android.net.Uri.parse("package:" + pkg)
        runCatching { startActivity(intent) }
            .onFailure { NbUi.toast(this, NbErr.text(it)) }
    }

    private fun modeText(mode: String): String = when (mode) {
        "allow" -> "允许"
        "deny" -> "拒绝"
        "ignore" -> "忽略"
        "default" -> "默认"
        else -> mode
    }

    private fun compCell(index: Int, comp: NbAppPerms.Comp): Cell = Cell(
        kind = KIND_COMP,
        title = comp.short.ifBlank { comp.name },
        sub = comp.kind + " · " + comp.name,
        state = if (comp.enabled) "正常" else "已禁用",
        tone = if (comp.enabled) TONE_ON else TONE_OFF,
        index = index,
        switched = comp.enabled,
    )

    private fun keyOf(cell: Cell): String = when (cell.kind) {
        KIND_PERM -> "p" + cell.index
        KIND_OP -> "o" + cell.index
        else -> "c" + cell.index
    }

    private fun pickedCells(): List<Cell> = cells.filter { !it.header && select.has(keyOf(it)) }

    private fun pickedComponents(): List<NbAppPerms.Comp> =
        pickedCells().filter { it.kind == KIND_COMP }.mapNotNull { comps.getOrNull(it.index) }

    private fun onSelectChanged() {
        adapter.notifyDataSetChanged()
        val bar = selectBar ?: return
        if (!select.active) {
            bar.hide()
            return
        }
        val picked = pickedCells()
        val actions = arrayListOf<NbSelect.Act>()
        when (tab) {
            TAB_PERM -> {
                actions.add(NbSelect.Act("授予选中") { batchPerm(picked, true) })
                actions.add(NbSelect.Act("撤销选中", danger = true) { batchPerm(picked, false) })
                actions.add(NbSelect.Act("复制权限名") {
                    BrowserClip.copy(this, picked.joinToString("\n") { it.sub }, "权限名")
                })
            }
            TAB_OP -> {
                actions.add(NbSelect.Act("允许选中") { batchOp(picked, "allow") })
                actions.add(NbSelect.Act("拒绝选中", danger = true) { batchOp(picked, "deny") })
                actions.add(NbSelect.Act("复制操作名") {
                    BrowserClip.copy(this, picked.joinToString("\n") { it.sub }, "操作名")
                })
            }
            else -> {
                actions.add(NbSelect.Act("禁用选中", danger = true) { batchComponent(pickedComponents(), false) })
                actions.add(NbSelect.Act("启用选中") { batchComponent(pickedComponents(), true) })
                actions.add(NbSelect.Act("复制类名") {
                    BrowserClip.copy(this, pickedComponents().joinToString("\n") { it.name }, "组件类名")
                })
            }
        }
        bar.render(
            picked.size,
            cells.count { !it.header },
            actions,
            onAll = { select.selectAll(visibleKeys()) },
            onInvert = { select.invert(visibleKeys()) },
            onCancel = { select.clear() },
        )
    }

    private fun visibleKeys(): List<String> = cells.filter { !it.header }.map { keyOf(it) }

    private fun compKeys(): List<String> {
        val kinds = listOf("页面", "服务", "广播接收器", "内容提供器")
        return comps.withIndex()
            .filter { row ->
                match(row.value.short, row.value.name) &&
                    (compKind.isEmpty() || row.value.kind == compKind) &&
                    (!compOnlyDisabled || !row.value.enabled)
            }
            .sortedWith(
                when (compSort) {
                    1 -> compareBy({ it.value.enabled }, { it.value.short.lowercase() })
                    2 -> compareBy({ kinds.indexOf(it.value.kind) }, { it.value.short.lowercase() })
                    else -> compareBy { it.value.short.lowercase() }
                },
            )
            .map { it.index.toString() }
    }

    private fun batchComponent(list: List<NbAppPerms.Comp>, enable: Boolean) {
        if (list.isEmpty()) {
            NbUi.toast(this, "先选择组件，长按任意一行进入多选")
            return
        }
        if (!NbAppPerms.writable(this)) {
            NbUi.toast(this, "需要 Root、Shizuku 或 Dhizuku 通道")
            return
        }
        val verb = if (enable) "启用" else "禁用"
        val guarded = list.count { !it.enabled && enable } + list.count { it.enabled && !enable }
        NbSheet.showConfirm(
            this,
            verb + "组件",
            "将" + verb + " " + list.size + " 个组件（实际变更 " + guarded + " 个），禁用后可能影响应用部分功能。",
            verb,
            "取消",
            !enable,
        ) {
            NbTask.launchHeavy {
                var ok = 0
                var failed = 0
                for (comp in list) {
                    val outcome = runCatching {
                        NbAppPerms.setComponent(this@BrowserAppPermActivity, pkg, comp, enable)
                    }.getOrNull()
                    if (outcome != null && outcome.ok) ok++ else failed++
                }
                NbUi.postAlive(this@BrowserAppPermActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    select.clear()
                    reload()
                    val tail = if (failed > 0) "，失败 " + failed + " 个" else ""
                    NbUi.toast(this@BrowserAppPermActivity, verb + "完成 " + ok + " 个" + tail)
                }
            }
        }
    }

    private fun batchPerm(list: List<Cell>, grant: Boolean) {
        if (list.isEmpty()) {
            NbUi.toast(this, "先选择权限项，长按任意一行进入多选")
            return
        }
        if (!NbAppPerms.writable(this)) {
            NbUi.toast(this, "需要 Root、Shizuku 或 Dhizuku 通道才能修改权限")
            return
        }
        val real = list.mapNotNull { perms.getOrNull(it.index) }.filter { !it.special }
        if (real.isEmpty()) {
            NbUi.toast(this, "选中的都是系统保留权限，需要到系统设置里逐项授予")
            return
        }
        val verb = if (grant) "授予" else "撤销"
        NbSheet.showConfirm(
            this,
            verb + "权限",
            "将" + verb + " " + real.size + " 项权限，权限变更会立即对应用生效。",
            verb,
            "取消",
            !grant,
        ) {
            NbTask.launchHeavy {
                var ok = 0
                var failed = 0
                for (perm in real) {
                    val outcome = runCatching {
                        NbAppPerms.setPerm(this@BrowserAppPermActivity, pkg, perm.name, grant)
                    }.getOrNull()
                    if (outcome != null && outcome.ok) ok++ else failed++
                }
                NbUi.postAlive(this@BrowserAppPermActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    select.clear()
                    reload()
                    val tail = if (failed > 0) "，失败 " + failed + " 项" else ""
                    NbUi.toast(this@BrowserAppPermActivity, verb + "完成 " + ok + " 项" + tail)
                }
            }
        }
    }

    private fun batchOp(list: List<Cell>, mode: String) {
        if (list.isEmpty()) {
            NbUi.toast(this, "先选择应用操作，长按任意一行进入多选")
            return
        }
        if (!NbAppPerms.writable(this)) {
            NbUi.toast(this, "需要 Root、Shizuku 或 Dhizuku 通道才能修改应用操作")
            return
        }
        val real = list.mapNotNull { ops.getOrNull(it.index) }
        if (real.isEmpty()) return
        val verb = if (mode == "allow") "允许" else "拒绝"
        NbSheet.showConfirm(
            this,
            verb + "应用操作",
            "将" + verb + " " + real.size + " 项应用操作，可能影响应用的部分功能表现。",
            verb,
            "取消",
            mode == "deny",
        ) {
            NbTask.launchHeavy {
                var ok = 0
                var failed = 0
                for (op in real) {
                    val outcome = runCatching {
                        NbAppPerms.setOp(this@BrowserAppPermActivity, pkg, op.id, mode)
                    }.getOrNull()
                    if (outcome != null && outcome.ok) ok++ else failed++
                }
                NbUi.postAlive(this@BrowserAppPermActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    select.clear()
                    reload()
                    val tail = if (failed > 0) "，失败 " + failed + " 项" else ""
                    NbUi.toast(this@BrowserAppPermActivity, verb + "完成 " + ok + " 项" + tail)
                }
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private data class Cell(
        val kind: Int,
        val title: String,
        val sub: String,
        val state: String,
        val tone: Int,
        val index: Int,
        val switched: Boolean,
        val header: Boolean = false,
        val count: Int = 0,
    )

    private inner class CellAdapter : RecyclerView.Adapter<CellAdapter.Holder>() {

        private var items: List<Cell> = emptyList()

        fun submit(list: List<Cell>) {
            items = list
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun getItemViewType(position: Int): Int = if (items[position].header) TYPE_HEADER else TYPE_CELL

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val layout = if (viewType == TYPE_HEADER) R.layout.item_nobody_group else R.layout.item_nobody_perm
            return Holder(LayoutInflater.from(parent.context).inflate(layout, parent, false))
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val cell = items[position]
            if (cell.header) {
                holder.bindHeader(cell.title, cell.count)
                return
            }
            val tone = when (cell.tone) {
                TONE_ON -> COLOR_ON
                TONE_OFF -> COLOR_OFF
                else -> NbPalette.textSecondary(this@BrowserAppPermActivity)
            }
            holder.title?.text = cell.title
            holder.sub?.text = cell.sub
            holder.state?.text = cell.state
            holder.state?.setTextColor(tone)
            holder.flag?.setBackgroundColor(tone)
            val key = keyOf(cell)
            val chosen = select.has(key)
            holder.title?.text = (if (chosen) "✓ " else "") + cell.title
            holder.itemView.setOnClickListener {
                if (select.active) select.toggle(key) else onCell(cell)
            }
            holder.itemView.setOnLongClickListener {
                if (select.active) select.toggle(key) else select.enter(key)
                true
            }
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val flag: View? = view.findViewById(R.id.perm_flag)
            val title: TextView? = view.findViewById(R.id.perm_title)
            val sub: TextView? = view.findViewById(R.id.perm_sub)
            val state: TextView? = view.findViewById(R.id.perm_state)
            val groupTitle: TextView? = view.findViewById(R.id.group_title)
            val groupNote: TextView? = view.findViewById(R.id.group_note)

            fun bindHeader(name: String, count: Int) {
                groupTitle?.text = name
                groupNote?.text = count.toString() + " 项"
            }
        }
    }

    companion object {
        const val EXTRA_PKG = "nobody_perm_pkg"
        const val EXTRA_LABEL = "nobody_perm_label"
        private const val TAB_PERM = 0
        private const val TAB_OP = 1
        private const val TAB_COMP = 2
        private const val KIND_PERM = 0
        private const val KIND_OP = 1
        private const val KIND_COMP = 2
        private const val KIND_HEADER = 3
        private const val TYPE_CELL = 0
        private const val TYPE_HEADER = 1
        private const val TONE_ON = 0
        private const val TONE_OFF = 1
        private const val TONE_NEUTRAL = 2
        private const val COLOR_ON = 0xFF2E7D32.toInt()
        private const val COLOR_OFF = 0xFFC62828.toInt()
    }
}
