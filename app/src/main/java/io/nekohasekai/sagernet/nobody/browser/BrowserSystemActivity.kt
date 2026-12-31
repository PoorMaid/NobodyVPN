package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserSystemBinding
import io.nekohasekai.sagernet.databinding.ItemNobodySystemSwitchBinding
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbAppsScan
import io.nekohasekai.sagernet.nobody.core.NbPriv
import io.nekohasekai.sagernet.nobody.core.NbSystemOps
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity

class BrowserSystemActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserSystemBinding
    private val holders = LinkedHashMap<String, ItemNobodySystemSwitchBinding>()
    private var busyKey: String? = null
    private var version = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserSystemBinding.inflate(layoutInflater)
        setContentView(binding.root)
        NbInsets.apply(binding.root, top = true, bottom = true)
        binding.btnSysBack.setOnClickListener { finish() }
        binding.btnSysRefresh.setOnClickListener { refresh(true) }
        binding.btnSysMore.setOnClickListener { showMore() }
        binding.sysTitle.text = "系统管理"
        buildRows()
        refresh(false)
    }

    override fun onResume() {
        super.onResume()
        io.nekohasekai.sagernet.nobody.core.NbDpm.forget()
        refresh(false)
    }

    private fun buildRows() {
        binding.sysContainer.removeAllViews()
        holders.clear()
        val items = NbSystemOps.items()
        for (group in listOf(
            NbSystemOps.NET,
            NbSystemOps.SHOW,
            NbSystemOps.POWER,
            NbSystemOps.SETTING,
            NbSystemOps.INSTALL,
            NbSystemOps.POLICY,
        )) {
            val rows = items.filter { it.group == group }
            if (rows.isEmpty()) continue
            binding.sysContainer.addView(groupTitle(group))
            for (item in rows) {
                val holder = ItemNobodySystemSwitchBinding.inflate(layoutInflater, binding.sysContainer, false)
                holder.sysRowTitle.text = item.label
                holder.sysRowDesc.text = item.desc
                holder.root.tag = item
                if (!item.hasState) {
                    holder.sysRowSwitch.visibility = View.GONE
                    holder.sysRowState.visibility = View.VISIBLE
                    holder.sysRowState.text = if (item.group == NbSystemOps.POLICY) {
                        "点击下发或解除 · " + NbSystemOps.channelOf(item)
                    } else {
                        "点击下发或解除 · " + NbSystemOps.channelOf(item)
                    }
                    holder.root.setOnClickListener { showPolicyAction(item) }
                    binding.sysContainer.addView(holder.root)
                    holders[item.key] = holder
                    continue
                }
                val tooLow = item.minSdk > 0 && Build.VERSION.SDK_INT < item.minSdk
                if (tooLow) {
                    holder.sysRowSwitch.visibility = View.GONE
                    holder.sysRowState.visibility = View.VISIBLE
                    holder.sysRowState.text = "需要 Android " + item.minSdk + " 及以上"
                } else {
                    holder.sysRowSwitch.setOnCheckedChangeListener { _, checked ->
                        val bound = holder.root.tag as? NbSystemOps.Item ?: return@setOnCheckedChangeListener
                        if (!holder.sysRowSwitch.isPressed) return@setOnCheckedChangeListener
                        apply(bound, checked, holder)
                    }
                }
                binding.sysContainer.addView(holder.root)
                holders[item.key] = holder
            }
        }

        binding.sysContainer.addView(groupTitle(NbSystemOps.ACTION))
        for (action in NbSystemOps.actions()) {
            val holder = ItemNobodySystemSwitchBinding.inflate(layoutInflater, binding.sysContainer, false)
            holder.sysRowTitle.text = action.second
            holder.sysRowDesc.text = action.third
            holder.sysRowSwitch.visibility = View.GONE
            holder.root.setOnClickListener { runAction(action.first, action.second) }
            binding.sysContainer.addView(holder.root)
        }

        binding.sysContainer.addView(groupTitle(NbSystemOps.SECURITY))
        for (guard in NbSystemOps.guards()) {
            val holder = ItemNobodySystemSwitchBinding.inflate(layoutInflater, binding.sysContainer, false)
            holder.sysRowTitle.text = guard.second.substringBefore('·').trim()
            holder.sysRowDesc.text = guard.second.substringAfter('·', "").trim()
            holder.sysRowSwitch.visibility = View.GONE
            holder.sysRowState.visibility = View.VISIBLE
            holder.sysRowState.text = "设备所有者的密码与锁定要求"
            holder.root.setOnClickListener { showGuard(guard.first, guard.second) }
            binding.sysContainer.addView(holder.root)
        }

        binding.sysContainer.addView(groupTitle(NbSystemOps.APPGOV))
        for (gov in NbSystemOps.governance()) {
            val holder = ItemNobodySystemSwitchBinding.inflate(layoutInflater, binding.sysContainer, false)
            holder.sysRowTitle.text = gov.label
            holder.sysRowDesc.text = gov.desc
            holder.sysRowSwitch.visibility = View.GONE
            holder.sysRowState.visibility = View.VISIBLE
            holder.sysRowState.text = "点击选择目标应用后执行"
            holder.root.setOnClickListener { showGovern(gov) }
            binding.sysContainer.addView(holder.root)
        }

        binding.sysContainer.addView(groupTitle(NbSystemOps.DHIZUKU))
        for (policy in NbSystemOps.dhizukuPolicies()) {
            val holder = ItemNobodySystemSwitchBinding.inflate(layoutInflater, binding.sysContainer, false)
            holder.sysRowTitle.text = policy.second.substringBefore('：')
            holder.sysRowDesc.text = policy.second.substringAfter('：')
            holder.sysRowSwitch.visibility = View.GONE
            holder.sysRowState.visibility = View.VISIBLE
            holder.sysRowState.text = "需要 Dhizuku 成为设备所有者后下发"
            holder.root.setOnClickListener { showPolicy(policy.second) }
            binding.sysContainer.addView(holder.root)
        }
    }

    private fun showPolicyAction(item: NbSystemOps.Item) {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(
            NbSheet.Action("下发策略", R.drawable.ic_baseline_security_24, emphasized = true, detail = item.desc) {
                applyPolicy(item, true)
            },
        )
        actions.add(NbSheet.Action("解除策略", R.drawable.ic_baseline_refresh_24) { applyPolicy(item, false) })
        actions.add(
            NbSheet.Action("通道说明", R.drawable.ic_baseline_info_24, detail = NbSystemOps.policyChannel(this)) {
                NbSheet.showDetail(
                    this,
                    "设备策略通道",
                    "Dhizuku 与设备所有者的能力边界",
                    listOf(
                        "设备策略只能由设备所有者下发，Dhizuku 接管设备所有者后由本应用代理执行。",
                        "Root 与 Shizuku 无法替代这些策略，但可以执行 pm、settings、svc 一类的命令。",
                        "下发后立即生效，部分项在重启后仍然保留，解除时同样走设备所有者通道。",
                    ),
                )
            },
        )
        NbSheet.showMenu(this, item.label, item.desc, actions)
    }

    private fun applyPolicy(item: NbSystemOps.Item, enable: Boolean) {
        busyKey = item.key
        NbTask.io {
            val result = NbSystemOps.set(this@BrowserSystemActivity, item, enable)
            NbUi.post {
                busyKey = null
                if (result.ok) {
                    NbUi.toast(
                        this@BrowserSystemActivity,
                        item.label + (if (enable) " 已下发" else " 已解除") + "（" + NbPriv.label(result.channel) + "）",
                    )
                } else {
                    NbUi.toast(
                        this@BrowserSystemActivity,
                        item.label + " 未生效：" + result.output.trim().ifBlank { "通道无权限" }.take(90),
                    )
                }
            }
        }
    }

    private fun showNumeric() {
        val actions = ArrayList<NbSheet.Action>()
        for (row in NbSystemOps.numericActions()) {
            actions.add(
                NbSheet.Action(row.second, R.drawable.ic_baseline_manage_search_24, detail = row.third) {
                    NbSheet.showInput(this, row.second, row.third, "", "输入数值") { text ->
                        NbTask.io {
                            val result = NbSystemOps.numeric(this@BrowserSystemActivity, row.first, text)
                            NbUi.post {
                                if (result.ok) {
                                    NbUi.toast(this@BrowserSystemActivity, row.second + " 已更新")
                                } else {
                                    NbUi.toast(
                                        this@BrowserSystemActivity,
                                        row.second + " 失败：" + result.output.trim().ifBlank { "通道无权限" }.take(80),
                                    )
                                }
                            }
                        }
                    }
                },
            )
        }
        NbSheet.showMenu(this, "数值设置", "输入后立即下发，并可通过回读确认", actions)
    }

    private fun showUsers() {
        NbTask.io {
            val text = NbSystemOps.users(this@BrowserSystemActivity)
            NbUi.post {
                val actions = ArrayList<NbSheet.Action>()
                actions.add(
                    NbSheet.Action("新建用户", R.drawable.ic_baseline_apps_24) {
                        NbSheet.showInput(this, "新建用户", "输入新用户名，创建后可在用户列表查看", "", "用户名") { name ->
                            runUser("createUser", name)
                        }
                    },
                )
                actions.add(
                    NbSheet.Action("切换用户", R.drawable.ic_baseline_compare_arrows_24) {
                        NbSheet.showInput(this, "切换用户", "输入用户编号，例如 10", "", "编号") { id ->
                            runUser("switchUser", id)
                        }
                    },
                )
                actions.add(
                    NbSheet.Action("删除用户", R.drawable.ic_action_delete, danger = true, detail = "只能删除非当前用户") {
                        NbSheet.showInput(this, "删除用户", "输入要删除的用户编号", "", "编号") { id ->
                            runUser("removeUser", id)
                        }
                    },
                )
                NbSheet.showDetail(this, "用户与账户", "当前创建的用户列表", text.split("\n"), null, null)
                NbSheet.showMenu(this, "用户管理", text, actions)
            }
        }
    }

    private fun runUser(key: String, argument: String) {
        NbTask.io {
            val result = NbSystemOps.userAction(this@BrowserSystemActivity, key, argument)
            NbUi.post {
                if (result.ok) {
                    NbUi.toast(this@BrowserSystemActivity, "已执行（" + NbPriv.label(result.channel) + "）")
                    showUsers()
                } else {
                    NbUi.toast(
                        this@BrowserSystemActivity,
                        "执行失败：" + result.output.trim().ifBlank { "通道无权限" }.take(80),
                    )
                }
            }
        }
    }

    private fun groupTitle(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 13f
        view.setTextColor(NbPalette.textSecondary(this))
        view.setPadding(dip(4), dip(10), dip(4), dip(6))
        return view
    }

    private fun dip(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun refresh(notify: Boolean) {
        version++
        val token = version
        val items = NbSystemOps.items()
        NbTask.io {
            val values = NbSystemOps.readAll(this@BrowserSystemActivity)
            val state = NbSystemOps.state(this@BrowserSystemActivity)
            if (token != version) return@io
            NbUi.post {
                if (token != version) return@post
                binding.sysStateChannel.text = "当前通道：" + state.channel
                binding.sysStateOwner.text = "设备所有者：" + state.owner +
                    (if (state.ownerPackage.isNotEmpty()) "（" + state.ownerPackage + "）" else "")
                binding.sysStateNote.text = state.note
                for (item in items) {
                    val holder = holders[item.key] ?: continue
                    if (item.minSdk > 0 && Build.VERSION.SDK_INT < item.minSdk) continue
                    render(holder, values[item.key])
                }
            }
            NbUi.post {
                if (token != version) return@post
                if (notify) NbUi.toast(this@BrowserSystemActivity, "已重新读取系统状态")
            }
        }
    }

    private fun render(holder: ItemNobodySystemSwitchBinding, on: Boolean?) {
        holder.sysRowSwitch.setOnCheckedChangeListener(null)
        holder.sysRowSwitch.isChecked = on == true
        holder.sysRowSwitch.setOnCheckedChangeListener { _, checked ->
            val bound = holder.root.tag as? NbSystemOps.Item ?: return@setOnCheckedChangeListener
            if (!holder.sysRowSwitch.isPressed) return@setOnCheckedChangeListener
            apply(bound, checked, holder)
        }
        holder.sysRowState.visibility = if (on == null) View.VISIBLE else View.GONE
        if (on == null) {
            holder.sysRowState.text = "读不到当前状态，可先在「提权与权限」启用通道"
        }
    }

    private fun apply(item: NbSystemOps.Item, enable: Boolean, holder: ItemNobodySystemSwitchBinding) {
        val running = busyKey
        if (running != null) {
            NbUi.toast(this, "上一项还在执行，请稍候")
            render(holder, !enable)
            return
        }
        busyKey = item.key
        holder.sysRowState.visibility = View.VISIBLE
        holder.sysRowState.text = "正在执行…"
        NbTask.io {
            val result = NbSystemOps.set(this@BrowserSystemActivity, item, enable)
            val real = NbSystemOps.read(this@BrowserSystemActivity, item)
            NbUi.post {
                busyKey = null
                if (real == null) {
                    holder.sysRowState.visibility = View.VISIBLE
                    holder.sysRowState.text = "命令已下发，但读不到回读值，请回桌面手动确认"
                } else if (real != enable) {
                    holder.sysRowState.visibility = View.VISIBLE
                    holder.sysRowState.text = "系统值仍是" + (if (real) "开启" else "关闭") + "，命令可能被系统拦截"
                } else {
                    holder.sysRowState.visibility = View.GONE
                }
                render(holder, real ?: enable)
                if (!result.ok) {
                    NbUi.toast(
                        this@BrowserSystemActivity,
                        NbPriv.label(result.channel) + " 通道执行失败：" + result.output.trim().ifBlank { "无输出" }.take(80),
                    )
                }
            }
        }
    }

    private fun runAction(key: String, title: String) {
        if (key == "reboot" || key == "poweroff") {
            NbSheet.showConfirm(this, title, "该操作会立即中断当前所有任务，确认继续？", "确认", "取消", danger = true) {
                executeAction(key, title)
            }
            return
        }
        executeAction(key, title)
    }

    private fun executeAction(key: String, title: String) {
        NbTask.io {
            val result = NbSystemOps.action(this@BrowserSystemActivity, key)
            NbUi.post {
                if (result.ok) {
                    NbUi.toast(this@BrowserSystemActivity, title + " 已执行")
                } else {
                    NbUi.toast(
                        this@BrowserSystemActivity,
                        title + " 失败：" + result.output.trim().ifBlank { "通道无权限" }.take(80),
                    )
                }
            }
        }
    }

    private fun showPolicy(detail: String) {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action("查看提权与权限", R.drawable.ic_baseline_security_24) {
            startActivity(Intent(this, BrowserPrivilegeActivity::class.java))
        })
        if (NbSystemOps.dhizukuEntry(this)) {
            actions.add(NbSheet.Action("打开 Dhizuku", R.drawable.ic_baseline_android_24) {
                runCatching { startActivity(packageManager.getLaunchIntentForPackage("com.rosan.dhizuku")) }
            })
        }
        NbSheet.showMenu(this, "设备所有者策略", detail, actions)
    }


    private fun showGuard(key: String, text: String) {
        val title = text.substringBefore('·').trim()
        val detail = text.substringAfter('·', "").trim()
        if (key == "wipe") return
        NbSheet.showConfirm(this, title, detail.ifBlank { "该策略会立即下发到整机" }, "下发", "取消", false) {
            NbTask.io {
                val result = NbSystemOps.guard(this@BrowserSystemActivity, key)
                NbUi.post {
                    if (result.ok) {
                        NbUi.toast(this@BrowserSystemActivity, title + " 已下发")
                    } else {
                        NbUi.toast(
                            this@BrowserSystemActivity,
                            title + " 未生效：" + result.output.trim().ifBlank { "通道无权限" }.take(90),
                        )
                    }
                }
            }
        }
    }

    private fun showGovern(gov: NbSystemOps.Gov) {
        val collected = ArrayList<NbAppsScan.Label>()
        NbAppsScan.scanLabels(this, 120, packageName, { chunk, _, _ ->
            collected.addAll(chunk)
        }, {
            val actions = ArrayList<NbSheet.Action>()
            actions.add(
                NbSheet.Action("手动输入包名", R.drawable.ic_baseline_code_24, emphasized = true, detail = "读不到应用列表时可直接输入包名") {
                    NbSheet.showInput(this, gov.label, "输入目标应用包名，例如 com.example.app", "", "包名") { pkg ->
                        askGovern(gov, pkg.trim())
                    }
                },
            )
            for (label in collected.sortedBy { it.label.lowercase() }.take(120)) {
                actions.add(NbSheet.Action(label.label, R.drawable.ic_baseline_android_24, detail = label.pkg) {
                    askGovern(gov, label.pkg)
                })
            }
            NbSheet.showMenu(this, gov.label, gov.desc, actions)
        })
    }

    private fun askGovern(gov: NbSystemOps.Gov, pkg: String) {
        if (pkg.isBlank()) {
            NbUi.toast(this, "请先选择目标应用")
            return
        }
        if (gov.danger) {
            NbSheet.showConfirm(this, gov.label, gov.desc + "\n目标应用：" + pkg, "继续", "取消", true) {
                executeGovern(gov, pkg)
            }
            return
        }
        executeGovern(gov, pkg)
    }

    private fun executeGovern(gov: NbSystemOps.Gov, pkg: String) {
        NbTask.io {
            val result = NbSystemOps.govern(this@BrowserSystemActivity, pkg, gov.key)
            NbUi.post {
                if (result.ok) {
                    NbUi.toast(
                        this@BrowserSystemActivity,
                        gov.label + " 已完成（" + NbPriv.label(result.channel) + "）",
                    )
                } else {
                    NbUi.toast(
                        this@BrowserSystemActivity,
                        gov.label + " 未生效：" + result.output.trim().ifBlank { "通道无权限" }.take(90),
                    )
                }
            }
        }
    }

    private fun showMore() {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action("重新读取全部状态", R.drawable.ic_baseline_refresh_24) { refresh(true) })
        actions.add(NbSheet.Action("提权与权限", R.drawable.ic_baseline_security_24) {
            startActivity(Intent(this, BrowserPrivilegeActivity::class.java))
        })
        actions.add(NbSheet.Action("应用管理", R.drawable.ic_baseline_apps_24) {
            startActivity(Intent(this, BrowserAppsActivity::class.java))
        })
        actions.add(NbSheet.Action("进程与内存", R.drawable.ic_baseline_view_list_24) {
            startActivity(Intent(this, BrowserMemoryActivity::class.java))
        })
        actions.add(NbSheet.Action("数值设置", R.drawable.ic_baseline_manage_search_24, detail = "屏幕超时、亮度、字体缩放与动画速度") {
            showNumeric()
        })
        actions.add(NbSheet.Action("用户管理", R.drawable.ic_baseline_apps_24, detail = "查看用户列表，创建、切换与删除用户") {
            showUsers()
        })
        actions.add(NbSheet.Action("恢复出厂设置", R.drawable.ic_action_delete, danger = true, detail = "清除整机全部数据，执行后无法恢复") {
            NbSheet.showConfirm(this, "恢复出厂设置", "该操作会立即清空整机全部数据并重启，且无法撤销。确认继续？", "仍然继续", "取消", true) {
                NbTask.io {
                    val result = NbSystemOps.wipe(this@BrowserSystemActivity)
                    NbUi.post {
                        if (result.ok) {
                            NbUi.toast(this@BrowserSystemActivity, "恢复出厂指令已下发")
                        } else {
                            NbUi.toast(
                                this@BrowserSystemActivity,
                                "未生效：" + result.output.trim().ifBlank { "需要 Dhizuku 设备所有者" }.take(90),
                            )
                        }
                    }
                }
            }
        })
        actions.add(NbSheet.Action("复制诊断信息", R.drawable.ic_baseline_info_24) {
            val state = NbSystemOps.state(this)
            BrowserClip.copy(
                this,
                "通道=" + state.channel + " 所有者=" + state.owner + " 包=" + state.ownerPackage +
                    " Dhizuku=" + (if (state.dhizukuInstalled) "已安装" else "未安装") + " 说明=" + state.note,
                "系统状态",
            )
            NbUi.toast(this, "系统状态已复制")
        })
        NbSheet.showMenu(this, "系统管理", "全部操作都会真实执行并按回读结果确认", actions)
    }
}
