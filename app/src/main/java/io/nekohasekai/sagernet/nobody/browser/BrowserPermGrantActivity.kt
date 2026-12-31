package io.nekohasekai.sagernet.nobody.browser

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserPermGrantBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbAppPerms
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import kotlinx.coroutines.Job

class BrowserPermGrantActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserPermGrantBinding
    private lateinit var adapter: GrantAdapter

    private var pkg = ""
    private var label = ""
    private val perms = ArrayList<NbAppPerms.Perm>()
    private val ops = ArrayList<NbAppPerms.Op>()
    private val items = ArrayList<Item>()
    private var token = 0
    private var job: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserPermGrantBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        pkg = intent?.getStringExtra(EXTRA_PKG).orEmpty()
        label = intent?.getStringExtra(EXTRA_LABEL).orEmpty()
        if (pkg.isBlank()) {
            NbUi.toast(this, "没有指定应用")
            finish()
            return
        }
        adapter = GrantAdapter()
        binding.pgList.layoutManager = LinearLayoutManager(this)
        binding.pgList.adapter = adapter
        binding.btnPgBack.setOnClickListener { finish() }
        binding.btnPgAll.setOnClickListener { toggleAll() }
        binding.btnPgGo.setOnClickListener { startGrant() }
        binding.pgTitle.text = if (label.isBlank()) "一键授予" else "一键授予 · " + label
        binding.pgSub.text = "默认勾选尚未生效的项目；修改其他应用的权限需要 Root、Shizuku 或 Dhizuku 通道"
        load()
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }

    private fun load() {
        token++
        val current = token
        job?.cancel()
        binding.pgState.visibility = View.VISIBLE
        binding.pgState.text = "正在读取…"
        job = NbTask.launchHeavy {
            val readPerms = NbAppPerms.readPerms(this@BrowserPermGrantActivity, pkg)
            val readOps = NbAppPerms.readOps(this@BrowserPermGrantActivity, pkg)
            NbUi.postAlive(this@BrowserPermGrantActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (current != token) return@postAlive
                perms.clear()
                perms.addAll(readPerms)
                ops.clear()
                ops.addAll(readOps)
                rebuild()
            }
        }
    }

    private fun rebuild() {
        items.clear()
        for (perm in perms) {
            if (perm.special) continue
            val marks = ArrayList<String>(2)
            if (perm.risky) marks.add("敏感")
            val suffix = if (marks.isEmpty()) "" else "（" + marks.joinToString(" · ") + "）"
            items.add(
                Item(
                    kind = KIND_PERM,
                    title = perm.label + suffix,
                    sub = perm.name,
                    key = perm.name,
                    checked = !perm.granted,
                ),
            )
        }
        for (op in ops) {
            items.add(
                Item(
                    kind = KIND_OP,
                    title = op.label,
                    sub = op.id + " · " + op.note,
                    key = op.id,
                    checked = !op.allowed,
                ),
            )
        }
        adapter.submit(items)
        binding.pgState.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        binding.pgState.text = "读取不到权限与操作，通常是提权通道不可用"
        updateCount()
    }

    private fun updateCount() {
        val checkedPerm = items.count { it.kind == KIND_PERM && it.checked }
        val checkedOp = items.count { it.kind == KIND_OP && it.checked }
        val all = items.count { it.checked }
        binding.btnPgAll.text = if (all == items.size && items.isNotEmpty()) "全不选" else "全选"
        binding.pgSub.text = "已选 " + all + " 项（权限 " + checkedPerm + "、应用操作 " + checkedOp +
            "），共 " + items.size + " 项"
    }

    private fun toggleAll() {
        val allChecked = items.isNotEmpty() && items.all { it.checked }
        for (item in items) {
            item.checked = !allChecked
        }
        adapter.notifyDataSetChanged()
        updateCount()
    }

    private fun startGrant() {
        if (!NbAppPerms.writable(this)) {
            NbUi.toast(this, "需要 Root、Shizuku 或 Dhizuku 通道才能授予其他应用的权限")
            return
        }
        val chosenPerms = ArrayList<NbAppPerms.Perm>()
        val chosenOps = ArrayList<String>()
        for (item in items) {
            if (!item.checked) continue
            if (item.kind == KIND_PERM) {
                val perm = perms.firstOrNull { it.name == item.key }
                if (perm != null && !perm.granted) chosenPerms.add(perm)
            } else {
                val op = ops.firstOrNull { it.id == item.key }
                if (op != null && !op.allowed) chosenOps.add(op.id)
            }
        }
        if (items.isEmpty()) {
            NbUi.toast(this, "还没有读取到权限与操作，请稍后重试")
            return
        }
        if (chosenPerms.isEmpty() && chosenOps.isEmpty()) {
            NbUi.toast(this, "所选项目都已经是生效状态")
            return
        }
        binding.btnPgGo.isEnabled = false
        binding.btnPgGo.alpha = 0.5f
        binding.pgSub.text = "正在授权，请稍候…"
        job = NbTask.launchHeavy {
            val report = NbAppPerms.grantAll(this@BrowserPermGrantActivity, pkg, chosenPerms, chosenOps)
            val afterPerms = NbAppPerms.readPerms(this@BrowserPermGrantActivity, pkg)
            val afterOps = NbAppPerms.readOps(this@BrowserPermGrantActivity, pkg)
            NbUi.postAlive(this@BrowserPermGrantActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                binding.btnPgGo.isEnabled = true
                binding.btnPgGo.alpha = 1f
                perms.clear()
                perms.addAll(afterPerms)
                ops.clear()
                ops.addAll(afterOps)
                rebuild()
                NbSheet.showDetail(
                    this@BrowserPermGrantActivity,
                    "授权结果",
                    label.ifBlank { pkg },
                    listOf(
                        report,
                        "",
                        "当前已授予权限 " + perms.count { it.granted } + " / " + perms.size + " 项",
                        "当前允许的应用操作 " + ops.count { it.allowed } + " / " + ops.size + " 项",
                        "系统保留权限无法通过 shell 授予，未生效属于正常现象。",
                    ),
                )
            }
        }
    }

    private data class Item(
        val kind: Int,
        val title: String,
        val sub: String,
        val key: String,
        var checked: Boolean,
    )

    private fun onToggle(position: Int) {
        val item = items.getOrNull(position) ?: return
        item.checked = !item.checked
        adapter.notifyItemChanged(position)
        updateCount()
    }

    private inner class GrantAdapter : RecyclerView.Adapter<GrantAdapter.Holder>() {

        private var data: List<Item> = emptyList()

        fun submit(list: List<Item>) {
            data = list
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = data.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_nobody_grant, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = data[position]
            holder.title.text = item.title
            holder.sub.text = item.sub
            val accent = NbPalette.accent(this@BrowserPermGrantActivity)
            val secondary = NbPalette.textSecondary(this@BrowserPermGrantActivity)
            holder.check.text = if (item.checked) "✓" else ""
            holder.check.setTextColor(if (item.checked) accent else secondary)
            holder.flag.setBackgroundColor(if (item.checked) accent else secondary)
            holder.itemView.setOnClickListener { onToggle(position) }
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val flag: View = view.findViewById(R.id.grant_flag)
            val title: TextView = view.findViewById(R.id.grant_title)
            val sub: TextView = view.findViewById(R.id.grant_sub)
            val check: TextView = view.findViewById(R.id.grant_check)
        }
    }

    companion object {
        const val EXTRA_PKG = "nobody_grant_pkg"
        const val EXTRA_LABEL = "nobody_grant_label"
        private const val KIND_PERM = 0
        private const val KIND_OP = 1
    }
}
