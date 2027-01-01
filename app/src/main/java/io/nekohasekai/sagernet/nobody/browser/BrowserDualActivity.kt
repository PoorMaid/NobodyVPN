package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserDualBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbStoreBar
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbArchive
import io.nekohasekai.sagernet.nobody.core.NbErr
import io.nekohasekai.sagernet.nobody.core.NbPerm
import io.nekohasekai.sagernet.nobody.core.NbStorage
import io.nekohasekai.sagernet.nobody.core.NbSelect
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File
import kotlinx.coroutines.Job

class BrowserDualActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserDualBinding
    private lateinit var top: Pane
    private lateinit var bottom: Pane
    private var axis = 0
    private var selectBar: NbSelect.Bar? = null
    private var activePane: Pane? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserDualBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        binding.btnDlBack.setOnClickListener { finish() }
        binding.btnDlClose.setOnClickListener { finish() }
        val asked = intent?.getIntExtra(EXTRA_AXIS, -1) ?: -1
        axis = if (asked >= 0) asked else getSharedPreferences("nb_dual", MODE_PRIVATE).getInt("axis", 0)
        applyAxis()
        binding.btnDlAxis.setOnClickListener { toggleAxis() }
        binding.btnDlSwap.setOnClickListener { swapPanes() }
        binding.btnDlMore.setOnClickListener { showMore() }
        selectBar = NbSelect.Bar(this)
        top = Pane(binding.dlTopPath, binding.dlTopList, binding.dlTopTag, binding.dlTopRefresh)
        bottom = Pane(binding.dlBottomPath, binding.dlBottomList, binding.dlBottomTag, binding.dlBottomRefresh)
        binding.dlTopPath.setOnClickListener {
            markActive(top)
            choose(top, "上栏选择目录")
        }
        binding.dlBottomPath.setOnClickListener {
            markActive(bottom)
            choose(bottom, "下栏选择目录")
        }
        binding.dlTopUp.setOnClickListener {
            markActive(top)
            up(top)
        }
        binding.dlBottomUp.setOnClickListener {
            markActive(bottom)
            up(bottom)
        }
        binding.btnDlTbUp.setOnClickListener { up(currentPane()) }
        binding.btnDlTbHome.setOnClickListener { goHome(currentPane()) }
        binding.btnDlTbNew.setOnClickListener { newMenu(currentPane()) }
        binding.btnDlTbAll.setOnClickListener { selectAllIn(currentPane()) }
        binding.btnDlTbSort.setOnClickListener { showSort() }
        binding.btnDlTbRefreshA.setOnClickListener { refreshPane(top) }
        binding.btnDlTbRefreshB.setOnClickListener { refreshPane(bottom) }
        markActive(top)
        if (!NbPerm.storageGranted(this)) NbPerm.requestStorage(this)
        val presetTop = intent?.getStringExtra(EXTRA_TOP).orEmpty()
        val presetBottom = intent?.getStringExtra(EXTRA_BOTTOM).orEmpty()
        val start = resolveStart(presetTop, BrowserStore.fsDualTop, FALLBACK_TOP)
        val peer = resolveStart(presetBottom, BrowserStore.fsDualBottom, FALLBACK_BOTTOM)
        top.open(start)
        bottom.open(if (peer.absolutePath == start.absolutePath) fallbackPeer(start) else peer)
    }

    override fun onDestroy() {
        selectBar?.hide()
        top.close()
        bottom.close()
        super.onDestroy()
    }

    override fun onPause() {
        BrowserStore.fsDualTop = top.dir?.absolutePath.orEmpty()
        BrowserStore.fsDualBottom = bottom.dir?.absolutePath.orEmpty()
        super.onPause()
    }

    private fun resolveStart(preset: String, saved: String, fallback: String): File {
        val candidates = listOf(preset, saved, BrowserFileScan.deviceRoots().firstOrNull()?.absolutePath.orEmpty(), fallback)
        for (path in candidates) {
            if (path.isBlank()) continue
            val file = File(path)
            if (runCatching { file.isDirectory }.getOrDefault(false)) return file
        }
        return File(fallback)
    }

    private fun fallbackPeer(start: File): File {
        val download = File(start, "Download")
        if (runCatching { download.isDirectory }.getOrDefault(false)) return download
        val parent = BrowserFs.parentOf(start)
        return parent ?: start
    }

    private fun swapPanes() {
        val first = top.dir
        val second = bottom.dir
        if (first == null || second == null) return
        top.open(second)
        bottom.open(first)
        NbUi.toast(this, "已交换两窗格")
    }

    private fun currentPane(): Pane = activePane ?: top

    private fun markActive(pane: Pane) {
        activePane = pane
        top.setActive(pane === top)
        bottom.setActive(pane === bottom)
        binding.dlTbHint.text = "活动：" + (if (pane === top) (if (axis == 0) "左栏" else "上栏") else (if (axis == 0) "右栏" else "下栏"))
    }

    private fun axisName(index: Int): String = if (axis == 0) {
        if (index == 0) "左列" else "右列"
    } else {
        if (index == 0) "上列" else "下列"
    }

    private fun refreshPane(pane: Pane) {
        markActive(pane)
        pane.refreshNow()
        val label = if (pane === top) {
            if (axis == 0) "左栏" else "上栏"
        } else {
            if (axis == 0) "右栏" else "下栏"
        }
        NbUi.toast(this, "正在刷新" + label)
    }

    private fun goHome(pane: Pane) {
        val target = BrowserFileScan.deviceRoots().firstOrNull() ?: return
        pane.open(target)
        markActive(pane)
    }

    private fun newMenu(pane: Pane) {
        markActive(pane)
        NbSheet.showMenu(
            this,
            "新建",
            pane.dir?.absolutePath.orEmpty(),
            arrayListOf(
                NbSheet.Action("新建文件夹", R.drawable.ic_baseline_folder_24) { newFolder(pane) },
                NbSheet.Action("新建文本文件", R.drawable.ic_action_description) { newText(pane) },
            ),
        )
    }

    private fun selectAllIn(pane: Pane) {
        markActive(pane)
        val all = pane.listed().filter { !it.section }
        if (all.isEmpty()) {
            NbUi.toast(this, "当前目录没有可选项")
            return
        }
        if (pane.select.active) {
            pane.select.clear()
        } else {
            pane.select.selectAll(all.map { it.key })
        }
    }

    private fun showSort() {
        val pane = currentPane()
        markActive(pane)
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("按名称", R.drawable.ic_baseline_view_list_24, section = "排序方式", checked = BrowserStore.fsSort == BrowserFilesActivity.SORT_NAME) {
            applySort(BrowserFilesActivity.SORT_NAME)
        })
        actions.add(NbSheet.Action("按大小", R.drawable.ic_baseline_view_list_24, checked = BrowserStore.fsSort == BrowserFilesActivity.SORT_SIZE) {
            applySort(BrowserFilesActivity.SORT_SIZE)
        })
        actions.add(NbSheet.Action("按修改时间", R.drawable.ic_baseline_view_list_24, checked = BrowserStore.fsSort == BrowserFilesActivity.SORT_TIME) {
            applySort(BrowserFilesActivity.SORT_TIME)
        })
        actions.add(NbSheet.Action("按类型", R.drawable.ic_baseline_view_list_24, checked = BrowserStore.fsSort == BrowserDualActivity.SORT_KIND) {
            applySort(BrowserDualActivity.SORT_KIND)
        })
        actions.add(
            NbSheet.Action(
                "显示隐藏文件",
                R.drawable.ic_baseline_visibility_24,
                section = "显示",
                checked = BrowserStore.fsShowHidden,
                onToggle = { on ->
                    BrowserStore.fsShowHidden = on
                    top.reload()
                    bottom.reload()
                },
            ) {},
        )
        NbSheet.showMenu(this, "排序与视图", sortLabel() + " · " + (if (BrowserStore.fsShowHidden) "显示隐藏文件" else "隐藏文件已过滤"), actions)
    }

    private fun applySort(mode: Int) {
        BrowserStore.fsSort = mode
        top.reload()
        bottom.reload()
        NbUi.toast(this, "已切换为" + sortLabel())
    }

    private fun sortLabel(): String = when (BrowserStore.fsSort) {
        BrowserFilesActivity.SORT_SIZE -> "按大小"
        BrowserFilesActivity.SORT_TIME -> "按修改时间"
        SORT_KIND -> "按类型"
        else -> "按名称"
    }

    private fun up(pane: Pane) {
        val dir = pane.dir ?: return
        val parent = BrowserFs.parentOf(dir)
        if (parent == null || parent.absolutePath == dir.absolutePath) {
            NbUi.toast(this, "已经是最顶层目录")
            return
        }
        pane.open(parent)
    }

    private fun choose(pane: Pane, title: String) {
        val actions = ArrayList<NbSheet.Action>()
        val current = pane.dir?.absolutePath.orEmpty()
        for (root in BrowserFileScan.deviceRoots() + BrowserFileScan.removableRoots(this)) {
            val label = when {
                root.absolutePath == "/storage/emulated/0" -> "内部存储"
                root.absolutePath == "/" -> "根目录"
                else -> root.name
            }
            val used = NbStorage.capacity(root) - NbStorage.free(root)
            val detail = root.absolutePath + " · " + NbStorage.label(used, NbStorage.capacity(root))
            actions.add(
                NbSheet.Action(
                    label,
                    R.drawable.ic_baseline_folder_24,
                    detail = detail,
                    checked = root.absolutePath == current,
                ) {
                    pane.open(root)
                },
            )
        }
        val history = BrowserStore.fsHistory().take(10)
        for (path in history) {
            if (path.isBlank()) continue
            val file = File(path)
            if (!runCatching { file.isDirectory }.getOrDefault(false)) continue
            actions.add(
                NbSheet.Action(
                    file.name.ifBlank { path },
                    R.drawable.ic_baseline_view_list_24,
                    section = "访问过的目录",
                    detail = path,
                    checked = path == current,
                ) {
                    pane.open(file)
                },
            )
        }
        actions.add(NbSheet.Action("输入目录路径", R.drawable.ic_baseline_link_24, section = "其它", detail = "手动输入绝对路径") {
            askPath(pane)
        })
        actions.add(NbSheet.Action(
            "刷新本窗格",
            R.drawable.ic_baseline_refresh_24,
            section = "刷新",
            detail = "只重新扫描当前窗格所在目录",
        ) { refreshPane(pane) })
        val other = if (pane === top) bottom else top
        val otherName = if (other === top) axisName(0) else axisName(1)
        actions.add(NbSheet.Action(
            "刷新" + otherName,
            R.drawable.ic_baseline_refresh_24,
            section = "刷新",
            detail = other.dir?.absolutePath ?: "另一窗格未选择目录",
        ) { refreshPane(other) })
        actions.add(NbSheet.Action("同时刷新两窗格", R.drawable.ic_baseline_refresh_24, section = "刷新") {
            refreshPane(top)
            refreshPane(bottom)
        })
        actions.add(NbSheet.Action("与另一窗格交换", R.drawable.ic_baseline_swap_horiz_24, section = "其它") { swapPanes() })
        NbSheet.showMenu(this, title, "当前：" + (current.ifBlank { "未选择" }), actions, searchable = true)
    }

    private fun askPath(pane: Pane) {
        val input = EditText(this)
        input.setText(pane.dir?.absolutePath.orEmpty())
        input.textSize = 14f
        input.setPadding(dp(12), dp(10), dp(12), dp(10))
        input.background = getDrawable(R.drawable.bg_nobody_field)
        AlertDialog.Builder(this)
            .setTitle("输入目录路径")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val path = input.text.toString().trim()
                if (path.isBlank()) return@setPositiveButton
                val file = File(path)
                if (!runCatching { file.isDirectory }.getOrDefault(false)) {
                    NbUi.toast(this, "该路径不存在或不可读")
                    return@setPositiveButton
                }
                pane.open(file)
            }
            .show()
    }

    private fun applyAxis() {
        val panes = binding.dualPanes
        val topPane = binding.dualPaneTop
        val bottomPane = binding.dualPaneBottom
        val divider = binding.dualDivider
        if (axis == 0) {
            panes.orientation = LinearLayout.HORIZONTAL
            topPane.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            bottomPane.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            divider.layoutParams = LinearLayout.LayoutParams(dp(1), LinearLayout.LayoutParams.MATCH_PARENT)
        } else {
            panes.orientation = LinearLayout.VERTICAL
            topPane.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            bottomPane.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            divider.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        }
        binding.btnDlTbRefreshA.text = if (axis == 0) "↻左" else "↻上"
        binding.btnDlTbRefreshB.text = if (axis == 0) "↻右" else "↻下"
        binding.dlTopTag.text = if (axis == 0) "左" else "上"
        binding.dlBottomTag.text = if (axis == 0) "右" else "下"
    }

    private fun toggleAxis() {
        axis = if (axis == 0) 1 else 0
        getSharedPreferences("nb_dual", MODE_PRIVATE).edit().putInt("axis", axis).apply()
        applyAxis()
        NbUi.toast(this, if (axis == 0) "已切换为左右两栏" else "已切换为上下两栏")
    }

    private fun showMore() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(
            NbSheet.Action("排列方式 · 当前" + (if (axis == 0) "左右" else "上下"), R.drawable.ic_baseline_swap_horiz_24) {
                toggleAxis()
            },
        )
        actions.add(NbSheet.Action("排序与视图 · 当前" + sortLabel(), R.drawable.ic_baseline_view_list_24) { showSort() })
        actions.add(NbSheet.Action("清空两栏多选", R.drawable.ic_nobody_verified) {
            top.select.clear()
            bottom.select.clear()
            NbUi.toast(this, "已清空选择")
        })
        actions.add(NbSheet.Action("新建文件夹", R.drawable.ic_baseline_folder_24) { newFolder(currentPane()) })
        actions.add(NbSheet.Action("新建文本文件", R.drawable.ic_action_description) { newText(currentPane()) })
        actions.add(NbSheet.Action("全部位置", R.drawable.ic_baseline_home_24) {
            startActivity(Intent(this, BrowserFilesActivity::class.java))
        })
        actions.add(NbSheet.Action("在此检索", R.drawable.ic_baseline_manage_search_24) {
            val dir = top.dir
            if (dir == null) {
                NbUi.toast(this, "主窗格还没有目录")
            } else {
                startActivity(
                    Intent(this, BrowserSearchActivity::class.java)
                        .putExtra(BrowserSearchActivity.EXTRA_ROOT, dir.absolutePath),
                )
            }
        })
        actions.add(NbSheet.Action("存储管理", R.drawable.ic_baseline_rule_folder_24) {
            startActivity(
                Intent(this, BrowserStorageActivity::class.java)
                    .putExtra(BrowserStorageActivity.EXTRA_ROOT, top.dir?.absolutePath.orEmpty()),
            )
        })
        actions.add(
            NbSheet.Action(
                "显示隐藏文件",
                R.drawable.ic_baseline_visibility_24,
                checked = BrowserStore.fsShowHidden,
                onToggle = { on ->
                    BrowserStore.fsShowHidden = on
                    top.reload()
                    bottom.reload()
                },
            ) {},
        )
        actions.add(
            NbSheet.Action(
                "双链文件模式",
                R.drawable.ic_baseline_compare_arrows_24,
                checked = BrowserStore.fsDual,
                onToggle = { on ->
                    BrowserStore.fsDual = on
                    NbUi.toast(this, if (on) "已开启，下次进入文件管理直接双窗格" else "已关闭，恢复单栏浏览")
                },
            ) {},
        )
        actions.add(NbSheet.Action("文件访问权限", R.drawable.ic_action_lock) {
            if (!NbPerm.requestStorage(this)) NbUi.toast(this, "请在系统设置里授予存储权限")
        })
        NbSheet.showMenu(
            this,
            "双链文件模式",
            (top.dir?.absolutePath.orEmpty()) + " ⇄ " + (bottom.dir?.absolutePath.orEmpty()),
            actions,
        )
    }

    private fun newFolder(pane: Pane) {
        val dir = pane.dir ?: return
        val input = EditText(this)
        input.hint = "文件夹名称"
        input.textSize = 14f
        input.setPadding(dp(12), dp(10), dp(12), dp(10))
        input.background = getDrawable(R.drawable.bg_nobody_field)
        AlertDialog.Builder(this)
            .setTitle("在 " + dir.name + " 中新建文件夹")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                val target = File(dir, name)
                if (target.exists()) {
                    NbUi.toast(this, "同名文件夹已存在")
                    return@setPositiveButton
                }
                if (target.mkdirs()) {
                    NbUi.toast(this, "已创建 " + name)
                    pane.reload()
                } else {
                    NbUi.toast(this, "创建失败，可能没有写入权限")
                }
            }
            .show()
    }

    private fun newText(pane: Pane) {
        val dir = pane.dir ?: return
        val input = EditText(this)
        input.hint = "文件名，例如 note.txt"
        input.textSize = 14f
        input.setPadding(dp(12), dp(10), dp(12), dp(10))
        input.background = getDrawable(R.drawable.bg_nobody_field)
        AlertDialog.Builder(this)
            .setTitle("在 " + dir.name + " 中新建文本")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                var name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                if (!name.contains('.')) name = name + ".txt"
                val target = File(dir, name)
                val done = runCatching { target.createNewFile() }.getOrDefault(false)
                if (done) {
                    NbUi.toast(this, "已创建 " + name)
                    pane.reload()
                } else {
                    NbUi.toast(this, "创建失败，可能同名或没有权限")
                }
            }
            .show()
    }

    private fun openEntry(pane: Pane, entry: BrowserFs.Entry) {
        if (entry.folder) {
            pane.open(entry.file)
            return
        }
        runCatching { NbFiles.open(this, entry.file) }
            .onFailure { NbUi.toast(this, NbErr.text(it)) }
    }

    private fun showEntryMenu(pane: Pane, entry: BrowserFs.Entry) {
        val peer = if (pane === top) bottom else top
        val peerDir = peer.dir
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("打开", R.drawable.ic_baseline_folder_24) { openEntry(pane, entry) })
        if (!entry.folder) {
            actions.add(NbSheet.Action("用其它应用打开") { NbFiles.openExternal(this, entry.file) })
            if (entry.kind == BrowserFs.Kind.APK) {
                actions.add(NbSheet.Action("安装应用") { NbFiles.install(this, entry.file) })
            }
        }
        if (peerDir != null && peerDir.absolutePath != entry.file.parentFile?.absolutePath) {
            actions.add(
                NbSheet.Action(
                    "发送到对侧（复制）",
                    R.drawable.ic_baseline_compare_arrows_24,
                    emphasized = true,
                    detail = peerDir.absolutePath,
                ) { transfer(pane, entry, peerDir, false) },
            )
            actions.add(
                NbSheet.Action("发送到对侧（移动）", R.drawable.ic_baseline_compare_arrows_24, detail = peerDir.absolutePath) {
                    transfer(pane, entry, peerDir, true)
                },
            )
        }
        actions.add(NbSheet.Action("打开所在文件夹", R.drawable.ic_baseline_folder_24) {
            runCatching { NbFiles.openFolder(this, entry.file.parentFile ?: entry.file) }
        })
        actions.add(NbSheet.Action("分享", R.drawable.ic_social_share) { BrowserFs.share(this, listOf(entry.file)) })
        if (NbArchive.isArchive(entry.file)) {
            actions.add(
                NbSheet.Action("解压到当前目录", R.drawable.ic_baseline_folder_24, emphasized = true, detail = NbArchive.formatOf(entry.file.name)?.label.orEmpty()) {
                    openArchive(null, entry.file)
                },
            )
        }
        actions.add(NbSheet.Action("打包压缩…", R.drawable.ic_baseline_save_24, detail = "含子目录整树，可选格式与密码") {
            openArchive(listOf(entry.file), null)
        })
        actions.add(NbSheet.Action("重命名") { rename(pane, entry.file) })
        if (entry.folder) {
            actions.add(NbSheet.Action("作为主窗格打开") { top.open(entry.file) })
            actions.add(NbSheet.Action("作为对侧打开") { bottom.open(entry.file) })
        }
        actions.add(NbSheet.Action("复制路径") {
            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("path", entry.file.absolutePath))
            NbUi.toast(this, "路径已复制")
        })
        actions.add(NbSheet.Action("属性", R.drawable.ic_baseline_info_24) { showInfo(entry) })
        actions.add(NbSheet.Action("删除", 0, danger = true) {
            if (NbFiles.delete(entry.file)) {
                NbUi.toast(this, "已删除")
                pane.reload()
                peer.reload()
            } else {
                NbUi.toast(this, "删除失败，可能没有权限")
            }
        })
        NbSheet.showMenu(this, entry.name, BrowserFs.sizeText(entry.size) + " · " + BrowserFs.kindLabel(entry.kind), actions)
    }

    private fun transfer(pane: Pane, entry: BrowserFs.Entry, target: File, move: Boolean) {
        val peer = if (pane === top) bottom else top
        NbTask.io {
            val result = if (move) BrowserFs.moveInto(entry.file, target) else BrowserFs.copyInto(entry.file, target)
            NbUi.postAlive(this@BrowserDualActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                if (result == null) {
                    NbUi.toast(
                        this@BrowserDualActivity,
                        if (move) "移动失败：目标已存在同名项或没有写权限" else "复制失败：目标已存在同名项或没有写权限",
                    )
                } else {
                    NbUi.toast(
                        this@BrowserDualActivity,
                        (if (move) "已移动 " else "已复制 ") + entry.name + " → " + target.name,
                    )
                    pane.reload()
                    peer.reload()
                }
            }
        }
    }

    private fun rename(pane: Pane, file: File) {
        val input = EditText(this)
        input.setText(file.name)
        input.textSize = 14f
        input.setPadding(dp(12), dp(10), dp(12), dp(10))
        input.background = getDrawable(R.drawable.bg_nobody_field)
        AlertDialog.Builder(this)
            .setTitle("重命名")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val target = NbFiles.rename(file, input.text.toString())
                if (target == null) {
                    NbUi.toast(this, "重命名失败，名称已存在或含非法字符")
                } else {
                    NbUi.toast(this, "已重命名为 " + target.name)
                    pane.select.clear()
                    pane.reload()
                }
            }
            .show()
    }

    private fun showInfo(entry: BrowserFs.Entry) {
        val file = entry.file
        val lines = arrayListOf<String>()
        lines.add("名称： " + entry.name)
        lines.add("类型： " + if (entry.folder) "文件夹" else BrowserFs.kindLabel(entry.kind))
        lines.add("大小： " + BrowserFs.sizeText(entry.size))
        lines.add("修改： " + BrowserFs.timeText(entry.time))
        lines.add("目录： " + file.parentFile?.absolutePath.orEmpty())
        lines.add("路径： " + file.absolutePath)
        NbSheet.showDetail(this, entry.name, BrowserFs.kindLabel(entry.kind), lines)
    }

    private fun peerOf(pane: Pane): Pane = if (pane === top) bottom else top

    private fun onPaneSelect(pane: Pane) {
        val bar = selectBar ?: return
        if (!pane.select.active) {
            if (activePane === pane) {
                bar.hide()
                activePane = null
            }
            return
        }
        activePane = pane
        if (pane === top) bottom.select.clear() else top.select.clear()
        val all = pane.listed().filter { !it.section }
        val picked = all.filter { pane.select.has(it.key) }
        val peer = peerOf(pane)
        val actions = arrayListOf<NbSelect.Act>()
        actions.add(NbSelect.Act("复制到对侧") { transfer(pane, picked, false) })
        actions.add(NbSelect.Act("移动到对侧") { transfer(pane, picked, true) })
        actions.add(NbSelect.Act("分享") {
            val files = picked.filter { !it.folder }.map { it.file }
            if (files.isEmpty()) NbUi.toast(this, "文件夹请使用复制或移动") else BrowserFs.share(this, files)
        })
        if (picked.size == 1) {
            val only = picked[0]
            actions.add(NbSelect.Act("重命名") {
                rename(pane, only.file)
            })
            actions.add(NbSelect.Act("属性") {
                showInfo(only)
            })
        }
        if (picked.isNotEmpty()) {
            actions.add(NbSelect.Act("打包压缩") {
                pane.select.clear()
                openArchive(picked.map { it.file }, null)
            })
            actions.add(NbSelect.Act("复制路径") {
                val text = picked.joinToString("\n") { it.file.absolutePath }
                copyText(text)
            })
        }
        actions.add(NbSelect.Act("删除", danger = true) { deletePicked(pane, picked) })
        bar.render(
            picked.size,
            all.size,
            actions,
            onAll = { pane.select.selectAll(all.map { it.key }) },
            onInvert = { pane.select.invert(all.map { it.key }) },
            onCancel = { pane.select.clear() },
        )
    }

    private fun transfer(pane: Pane, picked: List<BrowserFs.Entry>, move: Boolean) {
        if (picked.isEmpty()) {
            NbUi.toast(this, "先选择文件")
            return
        }
        val peer = peerOf(pane)
        val target = peer.target()
        if (target == null) {
            NbUi.toast(this, "对侧窗格还没有打开目录")
            return
        }
        NbTask.io {
            var ok = 0
            var failed = 0
            for (entry in picked) {
                val done = if (move) {
                    BrowserFs.moveInto(entry.file, target)
                } else {
                    BrowserFs.copyInto(entry.file, target)
                }
                if (done == null) failed++ else ok++
            }
            NbUi.postAlive(this@BrowserDualActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                pane.select.clear()
                peer.reload()
                pane.reload()
                val tail = if (failed > 0) "，失败 " + failed + " 项" else ""
                NbUi.toast(this@BrowserDualActivity, (if (move) "已移动 " else "已复制 ") + ok + " 项" + tail)
            }
        }
    }

    private fun deletePicked(pane: Pane, picked: List<BrowserFs.Entry>) {
        if (picked.isEmpty()) {
            NbUi.toast(this, "先选择文件")
            return
        }
        val names = picked.take(8).joinToString("、") { it.name }
        val tail = if (picked.size > 8) " 等 " + picked.size + " 项" else ""
        NbSheet.showConfirm(this, "删除确认", "将删除：" + names + tail, "删除", "取消", danger = true) {
            NbTask.io {
                var ok = 0
                var failed = 0
                for (entry in picked) {
                    if (BrowserFs.delete(entry.file)) ok++ else failed++
                }
                NbUi.postAlive(this@BrowserDualActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    pane.select.clear()
                    pane.reload()
                    peerOf(pane).reload()
                    val extra = if (failed > 0) "，失败 " + failed + " 项" else ""
                    NbUi.toast(this@BrowserDualActivity, "已删除 " + ok + " 项" + extra)
                }
            }
        }
    }

    private fun openArchive(sources: List<File>?, archive: File?) {
        val intent = Intent(this, BrowserArchiveActivity::class.java)
        if (archive != null) {
            intent.putExtra(BrowserArchiveActivity.EXTRA_ARCHIVE, archive.absolutePath)
        } else if (sources != null) {
            val paths = ArrayList<String>(sources.size)
            for (file in sources) paths.add(file.absolutePath)
            intent.putStringArrayListExtra(BrowserArchiveActivity.EXTRA_SOURCES, paths)
        } else {
            return
        }
        startActivity(intent)
    }

    private fun copyText(text: String) {
        val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("nobody", text))
        NbUi.toast(this, "已复制到剪贴板")
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private inner class Pane(
        private val pathView: TextView,
        private val listView: RecyclerView,
        private val tagView: TextView,
        private val refresh: androidx.swiperefreshlayout.widget.SwipeRefreshLayout,
    ) {
        private var isActive = false
        var dir: File? = null
            private set
        private var entries: List<BrowserFs.Entry> = emptyList()
        private var sizes: Map<String, Long> = emptyMap()
        private var total = 0L
        private var token = 0
        private var job: Job? = null
        private var statsJob: Job? = null
        private val adapter = PaneAdapter()

        val select = NbSelect.State {
            activePane = this
            this@BrowserDualActivity.onPaneSelect(this)
        }

        fun setActive(active: Boolean) {
            isActive = active
            tagView.setTextColor(if (active) NbPalette.accent(this@BrowserDualActivity) else NbPalette.textSecondary(this@BrowserDualActivity))
            tagView.text = (if (this === top) (if (axis == 0) "左" else "上") else (if (axis == 0) "右" else "下")) + if (active) " •" else ""
            paths(sizes, total)
        }

        fun touch() {
            this@BrowserDualActivity.markActive(this)
        }

        fun listed(): List<BrowserFs.Entry> = entries

        fun target(): File? = dir

        init {
            listView.layoutManager = LinearLayoutManager(this@BrowserDualActivity)
            listView.adapter = adapter
            refresh.setOnRefreshListener { reload() }
        }

        fun open(target: File) {
            val current = dir
            if (current != null && current.absolutePath != target.absolutePath) {
                sizes = emptyMap()
                total = 0L
            }
            dir = target
            pathView.text = target.absolutePath
            reload()
        }

        fun refreshNow() {
            if (dir == null) return
            refresh.isRefreshing = true
            reload()
        }

        fun reload() {
            val base = dir
            if (base == null) {
                refresh.isRefreshing = false
                return
            }
            token++
            val local = token
            job?.cancel()
            job = NbTask.io {
                val list = BrowserFs.list(base, BrowserStore.fsShowHidden, "")
                val sorted = sortOf(list)
                val fsError = BrowserFs.takeError()
                NbUi.postAlive(this@BrowserDualActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    if (local != token) return@postAlive
                    if (sorted.isEmpty() && fsError.isNotBlank()) NbUi.toast(this@BrowserDualActivity, fsError)
                    entries = sorted
                    adapter.submit(sorted, sizes, total)
                    paths(sizes, total)
                    if (refresh.isRefreshing) refresh.isRefreshing = false
                }
            }
            statsJob?.cancel()
            statsJob = NbTask.io {
                val map = NbStorage.childrenSizes(base) { child -> !BrowserStore.fsShowHidden && child.name.startsWith(".") }
                val sum = NbStorage.total(map)
                NbUi.postAlive(this@BrowserDualActivity) {
                    if (isFinishing || isDestroyed) return@postAlive
                    if (local != token) return@postAlive
                    sizes = map
                    total = sum
                    adapter.submit(entries, sizes, total)
                    paths(sizes, total)
                    if (refresh.isRefreshing) refresh.isRefreshing = false
                }
            }
        }

        private fun sortOf(list: List<BrowserFs.Entry>): List<BrowserFs.Entry> = when (BrowserStore.fsSort) {
            BrowserFilesActivity.SORT_SIZE -> list.sortedWith(
                compareByDescending<BrowserFs.Entry> { it.folder }.thenByDescending { it.size }.thenBy { it.name.lowercase() },
            )
            BrowserFilesActivity.SORT_TIME -> list.sortedWith(
                compareByDescending<BrowserFs.Entry> { it.folder }.thenByDescending { it.time }.thenBy { it.name.lowercase() },
            )
            BrowserDualActivity.SORT_KIND -> list.sortedWith(
                compareByDescending<BrowserFs.Entry> { it.folder }.thenBy { it.kind.ordinal }.thenBy { it.name.lowercase() },
            )
            else -> list.sortedWith(compareByDescending<BrowserFs.Entry> { it.folder }.thenBy { it.name.lowercase() })
        }

        private fun paths(map: Map<String, Long>, sum: Long) {
            val base = dir ?: return
            val capacity = NbStorage.capacity(base)
            val free = NbStorage.free(base)
            val used = (capacity - free).coerceAtLeast(0L)
            val folders = entries.count { it.folder && !it.section }
            val files = entries.count { !it.folder && !it.section }
            val head = (if (isActive) "● " else "") + base.absolutePath
            val counts = "文件夹 " + folders + " · 文件 " + files
            val volume = NbStorage.label(used, capacity) + " · 可用 " + BrowserFs.sizeText(free)
            val tail = if (sum > 0L) " · 本目录 " + BrowserFs.sizeText(sum) else ""
            pathView.text = head + "\n" + counts + " · " + volume + tail
        }

        fun close() {
            job?.cancel()
            statsJob?.cancel()
        }

        private inner class PaneAdapter : RecyclerView.Adapter<PaneAdapter.Holder>() {

            private var items: List<BrowserFs.Entry> = emptyList()
            private var ratioMap: Map<String, Long> = emptyMap()
            private var ratioTotal = 0L

            fun submit(list: List<BrowserFs.Entry>, map: Map<String, Long>, sum: Long) {
                items = list
                ratioMap = map
                ratioTotal = sum
                notifyDataSetChanged()
            }

            override fun getItemCount(): Int = items.size

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
                val view = LayoutInflater.from(parent.context).inflate(R.layout.item_nobody_file, parent, false)
                return Holder(view)
            }

            override fun onBindViewHolder(holder: Holder, position: Int) {
                val entry = items[position]
                holder.name.text = entry.name
                when {
                    entry.kind == BrowserFs.Kind.IMAGE -> {
                        holder.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                        BrowserThumbs.load(holder.icon, entry.file, dp(88), R.drawable.ic_nobody_file_image)
                    }
                    entry.kind == BrowserFs.Kind.APK -> {
                        holder.icon.scaleType = ImageView.ScaleType.FIT_CENTER
                        BrowserThumbs.loadApk(holder.icon, entry.file, dp(88), R.drawable.ic_nobody_file_apk)
                    }
                    else -> {
                        holder.icon.scaleType = ImageView.ScaleType.FIT_CENTER
                        holder.icon.setImageResource(BrowserFs.iconOf(entry.kind))
                    }
                }
                val own = ratioMap[entry.name] ?: entry.size
                val ratio = NbStorage.percent(own, ratioTotal)
                val parts = ArrayList<String>(4)
                if (entry.folder) {
                    parts.add("文件夹")
                    if (own > 0L) parts.add(BrowserFs.sizeText(own))
                } else {
                    parts.add(BrowserFs.kindLabel(entry.kind))
                    parts.add(BrowserFs.sizeText(own))
                }
                val stamp = BrowserFs.stamp(entry.time)
                if (stamp.isNotBlank()) parts.add(stamp)
                if (ratioTotal > 0L && !entry.section && own > 0L) parts.add((ratio * 100).toInt().toString() + "%")
                holder.meta.text = parts.joinToString("  ")
                val picked = select.has(entry.key)
                if (picked) {
                    holder.itemView.setBackgroundColor(NbPalette.accentSoft(this@BrowserDualActivity))
                } else {
                    holder.itemView.setBackgroundResource(R.drawable.bg_nobody_row)
                }
                holder.check.visibility = if (select.active && !entry.section) View.VISIBLE else View.GONE
                if (holder.check.visibility == View.VISIBLE) {
                    holder.check.setImageResource(R.drawable.nobody_ic_check)
                    holder.check.background = if (picked) {
                        androidx.core.content.ContextCompat.getDrawable(this@BrowserDualActivity, R.drawable.nobody_circle_bg_on)
                    } else {
                        androidx.core.content.ContextCompat.getDrawable(this@BrowserDualActivity, R.drawable.nobody_circle_bg_off)
                    }
                }
                if (ratioTotal > 0L && !entry.section) {
                    holder.ratio.visibility = View.VISIBLE
                    holder.ratio.setRatio(
                        ratio,
                        BrowserFs.ratioColor(entry.kind),
                        if (NbPalette.isDark(this@BrowserDualActivity)) 0x33FFFFFF else 0x22000000,
                    )
                } else {
                    holder.ratio.visibility = View.GONE
                }
                holder.more.setOnClickListener { showEntryMenu(this@Pane, entry) }
                holder.itemView.setOnClickListener {
                    if (entry.section) return@setOnClickListener
                    touch()
                    if (select.active) select.toggle(entry.key) else openEntry(this@Pane, entry)
                }
                holder.itemView.setOnLongClickListener {
                    if (entry.section) return@setOnLongClickListener false
                    touch()
                    if (select.active) select.toggle(entry.key) else select.enter(entry.key)
                    true
                }
            }

            inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
                val icon: ImageView = view.findViewById(R.id.file_icon)
                val name: TextView = view.findViewById(R.id.file_name)
                val meta: TextView = view.findViewById(R.id.file_meta)
                val check: ImageView = view.findViewById(R.id.file_check)
                val more: View = view.findViewById(R.id.file_more)
                val ratio: NbStoreBar = view.findViewById(R.id.file_ratio)
            }
        }
    }

    companion object {
        const val EXTRA_TOP = "nobody_dual_top"
        const val EXTRA_BOTTOM = "nobody_dual_bottom"
        const val EXTRA_AXIS = "nobody_dual_axis"
        const val SORT_KIND = 3
        private const val FALLBACK_TOP = "/storage/emulated/0"
        private const val FALLBACK_BOTTOM = "/storage/emulated/0/Download"
    }
}
