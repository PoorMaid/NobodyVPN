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
        refresh(false)
    }

    private fun buildRows() {
        binding.sysContainer.removeAllViews()
        holders.clear()
        val items = NbSystemOps.items()
        for (group in listOf(NbSystemOps.NET, NbSystemOps.SHOW, NbSystemOps.POWER, NbSystemOps.INSTALL)) {
            val rows = items.filter { it.group == group }
            if (rows.isEmpty()) continue
            binding.sysContainer.addView(groupTitle(group))
            for (item in rows) {
                val holder = ItemNobodySystemSwitchBinding.inflate(layoutInflater, binding.sysContainer, false)
                holder.sysRowTitle.text = item.label
                holder.sysRowDesc.text = item.desc
                holder.root.tag = item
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
            val state = NbSystemOps.state(this@BrowserSystemActivity)
            if (token != version) return@io
            NbUi.post {
                if (token != version) return@post
                binding.sysStateChannel.text = "当前通道：" + state.channel
                binding.sysStateOwner.text = "设备所有者：" + state.owner +
                    (if (state.ownerPackage.isNotEmpty()) "（" + state.ownerPackage + "）" else "")
                binding.sysStateNote.text = state.note
            }
            for (item in items) {
                val on = NbSystemOps.read(this@BrowserSystemActivity, item)
                if (token != version) return@io
                NbUi.post {
                    if (token != version) return@post
                    val holder = holders[item.key] ?: return@post
                    if (item.minSdk > 0 && Build.VERSION.SDK_INT < item.minSdk) return@post
                    render(holder, on)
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
            holder.sysRowState.text = "当前通道读不到这项状态，可先到「提权与权限」启用 Root、Shizuku 或 Dhizuku"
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
