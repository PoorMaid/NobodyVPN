package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserCloud
import io.nekohasekai.sagernet.nobody.data.BrowserFs
import io.nekohasekai.sagernet.nobody.data.BrowserStore
import android.content.Intent
import android.net.Uri
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbToolsBackup
import java.io.File
import io.nekohasekai.sagernet.nobody.core.NbErr

class BrowserBackupActivity : BrowserPageActivity() {

    override val pageTitle = "数据与同步"

    private var loading = false
    private var remotes: List<BrowserCloud.Remote> = emptyList()

    override fun onBarExtra(bar: LinearLayout) {
        val refresh = TextView(this)
        refresh.text = "刷新"
        refresh.textSize = 14f
        refresh.setTextColor(NbPalette.accent(this))
        refresh.setPadding(dp(10), dp(4), dp(6), dp(4))
        refresh.setOnClickListener { loadCloud(true) }
        bar.addView(refresh)
    }

    override fun onPageCreate() {
        render()
        loadCloud(false)
    }

    private fun kindSet(): MutableSet<String> {
        val saved = BrowserStore.syncKinds.split(",").filter { it.isNotBlank() }
        val valid = saved.filter { it in BrowserBackup.allKinds }
        return if (valid.isEmpty()) BrowserBackup.allKinds.toMutableSet() else valid.toMutableSet()
    }

    private fun saveKinds(set: Set<String>) {
        BrowserStore.syncKinds = set.joinToString(",")
    }

    private fun render() {
        pageBody.removeAllViews()
        section("云同步账号", "使用 GitHub 私有仓库保存整机数据，换设备后用同一账号即可还原")
        if (BrowserStore.githubToken.isBlank()) {
            val line = TextView(this)
            line.text = "尚未连接账号"
            line.textSize = 13f
            line.setTextColor(NbPalette.textSecondary(this))
            line.setPadding(dp(2), dp(4), dp(2), dp(6))
            pageBody.addView(line)
            button("连接 GitHub 账号") { askToken() }
            hint("需要个人访问令牌，权限勾选 repo。令牌只保存在本机，不会写入备份包。")
        } else {
            val card = card()
            NbB.row(card, "账号", "仓库 " + BrowserStore.githubRepo, accountText(), null)
            NbB.row(
                card,
                "云端备份",
                "共 " + remotes.size + " 个版本",
                BrowserCloud.sizeText(remotes.sumOf { it.size }),
            )
            button("校验账号与仓库") { loadCloud(true) }
            button("退出登录") {
                NbSheet.showConfirm(this, "退出登录", "将清除本机保存的令牌，云端备份不受影响。", "退出", "取消") {
                    BrowserStore.githubToken = ""
                    BrowserStore.cloudLogin = ""
                    toast("已退出登录")
                    render()
                }
            }
        }

        section("云端备份", "每次备份生成独立版本，可随时还原或删除")
        button("立即备份到云端") { uploadCloud() }
        row("保留份数", "超出后自动清理最早的版本", BrowserStore.cloudKeep.toString() + " 份") { pickKeep() }
        if (loading) {
            hint("正在读取云端备份列表")
        } else if (remotes.isEmpty()) {
            hint(if (BrowserStore.githubToken.isBlank()) "连接账号后可使用云端备份" else "云端暂无备份")
        } else {
            val listCard = card()
            for (item in remotes) {
                NbB.row(
                    listCard,
                    BrowserCloud.timeText(item.at),
                    BrowserCloud.sizeText(item.size) + " · " + item.name,
                    "",
                ) { remoteMenu(item) }
            }
        }

        section("本地备份", "导出的 zip 可保存到任意目录，也可直接分享给其他设备")
        row("导出为 zip 文件", "共 " + kindSet().size + " 项内容", "") { exportLocal() }
        row("从 zip 文件导入", "支持增量合并与完全覆盖", "") { importLocal() }
        row("检查备份包内容", "查看备份时间、包含项目与体积", "") { inspectLocal() }
        switchRow("导入时覆盖本机数据", "关闭时只补充本机缺少的内容", BrowserStore.syncOverwrite) {
            BrowserStore.syncOverwrite = it
        }

        section("备份内容", "网页缓存体积较大，默认不包含")
        val kinds = kindSet()
        row("已选内容", "点击逐项开关", kinds.size.toString() + " / " + BrowserBackup.allKinds.size + " 项") {
            pickKinds()
        }
        row("本机工具台", NbToolsBackup.summarize(this), "随备份同步") { pickKinds() }

        section("数据维护", "清理只影响本机，建议先导出一份备份")
        row("清理本机工具台配置", "远程存储 / 商店源 / 内存白名单", "") { clearTools() }

        section("自动备份")
        switchRow("定时自动备份", "开启后每 6 小时在联网状态下自动上传一次", BrowserStore.autoSync) {
            BrowserStore.autoSync = it
            render()
        }
        row("自动备份状态", "仅在已连接账号时生效", BrowserAutoBackup.describe())
        row("最近一次同步", "本机记录的时间", if (BrowserStore.syncAt <= 0L) "从未同步" else BrowserCloud.timeText(BrowserStore.syncAt))
        row("最近本地导出", "导出为 zip 的时间", if (BrowserStore.syncLocalAt <= 0L) "从未导出" else BrowserCloud.timeText(BrowserStore.syncLocalAt))

        hint("覆盖模式会用备份包里的内容替换本机同类数据，操作前建议先导出一份当前数据。")
    }

    private fun accountText(): String {
        val login = BrowserStore.cloudLogin
        return if (login.isBlank()) "待校验" else "@" + login
    }

    private fun askToken() {
        NbSheet.showInput(
            this,
            "连接 GitHub",
            "粘贴个人访问令牌，权限勾选 repo",
            "",
            "ghp_ 开头的令牌",
            password = true,
        ) { token ->
            val value = token.trim()
            if (value.length < 20) {
                toast("令牌格式不正确")
                return@showInput
            }
            toast("正在校验账号")
            NbTask.io {
                val result = runCatching { BrowserCloud.repoState(value, BrowserStore.githubRepo) }
                NbUi.post {
                    val state = result.getOrNull()
                    if (state == null) {
                        val message = result.exceptionOrNull()?.message ?: "校验失败"
                        NbSheet.showConfirm(this, "连接失败", message, "重试", "取消") { askToken() }
                    } else {
                        BrowserStore.githubToken = value
                        BrowserStore.cloudLogin = state.login
                        toast("已连接 " + state.name)
                        render()
                        loadCloud(true)
                    }
                }
            }
        }
    }

    private fun loadCloud(force: Boolean) {
        if (BrowserStore.githubToken.isBlank()) {
            remotes = emptyList()
            if (force) toast("请先连接 GitHub 账号")
            return
        }
        if (loading) return
        loading = true
        if (force) render()
        NbTask.io {
            val result = runCatching { BrowserCloud.list(BrowserStore.githubToken, BrowserStore.githubRepo) }
            NbUi.post {
                loading = false
                if (isFinishing || isDestroyed) return@post
                val list = result.getOrNull()
                if (list == null) {
                    remotes = emptyList()
                    val message = result.exceptionOrNull()?.message ?: "读取失败"
                    render()
                    if (force) NbSheet.showDetail(this, "云端读取失败", message, listOf("请检查网络、令牌权限与仓库名"))
                } else {
                    remotes = list
                    render()
                }
            }
        }
    }

    private fun pickKeep() {
        val actions = listOf(2, 3, 5, 10, 20).map { value ->
            NbSheet.Action(
                value.toString() + " 份",
                detail = if (value == BrowserStore.cloudKeep) "当前设置" else null,
                checked = value == BrowserStore.cloudKeep,
            ) {
                BrowserStore.cloudKeep = value
                toast("已设置为保留 " + value + " 份")
                render()
            }
        }
        NbSheet.showMenu(this, "保留份数", "超出后自动删除最早的云端备份", actions)
    }

    private fun pickKinds() {
        val current = kindSet()
        val actions = BrowserBackup.allKinds.map { kind ->
            NbSheet.Action(
                BrowserBackup.label(kind),
                checked = current.contains(kind),
                onToggle = { checked ->
                    if (checked) current.add(kind) else current.remove(kind)
                    saveKinds(current)
                },
            ) { }
        }
        NbSheet.showMenu(this, "备份内容", "勾选需要备份与同步的数据", actions)
    }

    private fun remoteMenu(item: BrowserCloud.Remote) {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(
            NbSheet.Action("还原到本机（增量合并）", detail = "只补充本机缺少的内容") {
                restoreRemote(item, false)
            }
        )
        actions.add(
            NbSheet.Action("还原到本机（完全覆盖）", danger = true, detail = "用云端数据替换本机同类数据") {
                NbSheet.showConfirm(
                    this,
                    "完全覆盖",
                    "本机现有的历史、收藏、设置等同类数据会被云端版本替换，确定继续？",
                    "覆盖",
                    "取消",
                ) { restoreRemote(item, true) }
            }
        )
        actions.add(
            NbSheet.Action("下载到本机文件", detail = "保存为 zip，可跨设备传输") {
                downloadRemote(item)
            }
        )
        actions.add(
            NbSheet.Action("删除该备份", danger = true) {
                NbSheet.showConfirm(this, "删除备份", "将删除云端的 " + item.name + "，操作不可撤销。", "删除", "取消", true) {
                    deleteRemote(item)
                }
            }
        )
        NbSheet.showMenu(this, BrowserCloud.timeText(item.at), item.name, actions)
    }

    private fun uploadCloud() {
        if (BrowserStore.githubToken.isBlank()) {
            toast("请先连接 GitHub 账号")
            return
        }
        val kinds = kindSet()
        if (kinds.isEmpty()) {
            toast("请至少选择一项备份内容")
            return
        }
        toast("正在生成备份")
        NbTask.io {
            val temp = File(cacheDir, "cloud-" + System.currentTimeMillis() + ".zip")
            val result = runCatching {
                BrowserBackup.export(this, temp, kinds)
                BrowserCloud.upload(BrowserStore.githubToken, BrowserStore.githubRepo, temp, BrowserStore.cloudKeep)
            }
            temp.delete()
            NbUi.post {
                val remote = result.getOrNull()
                if (remote == null) {
                    val message = result.exceptionOrNull()?.message ?: "上传失败"
                    NbSheet.showConfirm(this, "备份失败", message, "重试", "取消") { uploadCloud() }
                } else {
                    BrowserStore.syncAt = System.currentTimeMillis()
                    toast("已备份 " + BrowserCloud.sizeText(remote.size))
                    loadCloud(true)
                }
            }
        }
    }

    private fun restoreRemote(item: BrowserCloud.Remote, overwrite: Boolean) {
        toast("正在下载备份")
        NbTask.io {
            val temp = File(cacheDir, "restore-" + System.currentTimeMillis() + ".zip")
            val result = runCatching {
                BrowserCloud.download(BrowserStore.githubToken, BrowserStore.githubRepo, item, temp)
                BrowserBackup.import(this, temp, kindSet(), overwrite)
            }
            temp.delete()
            NbUi.post {
                val value = result.getOrNull()
                if (value == null) {
                    val message = result.exceptionOrNull()?.message ?: "还原失败"
                    NbSheet.showConfirm(this, "还原失败", message, "重试", "取消") { restoreRemote(item, overwrite) }
                } else {
                    BrowserStore.syncAt = System.currentTimeMillis()
                    NbSheet.showDetail(
                        this,
                        "还原完成",
                        BrowserCloud.timeText(item.at),
                        listOf(BrowserBackup.describe(value), "部分设置需要重新打开浏览器后生效"),
                    )
                }
            }
        }
    }

    private fun downloadRemote(item: BrowserCloud.Remote) {
        pendingRemote = item
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, item.name)
        }
        runCatching { startActivityForResult(intent, REQ_CLOUD_SAVE) }
            .onFailure { toast("无法打开保存对话框") }
    }

    private fun deleteRemote(item: BrowserCloud.Remote) {
        toast("正在删除")
        NbTask.io {
            val result = runCatching { BrowserCloud.delete(BrowserStore.githubToken, BrowserStore.githubRepo, item) }
            NbUi.post {
                if (result.isSuccess) {
                    toast("已删除")
                    loadCloud(true)
                } else {
                    NbSheet.showConfirm(this, "删除失败", result.exceptionOrNull()?.message ?: "", "重试", "取消") {
                        deleteRemote(item)
                    }
                }
            }
        }
    }

    private fun clearTools() {
        NbSheet.showConfirm(
            this,
            "清理本机工具台配置",
            "将清除远程存储服务器与收藏、应用商店自定义源与访问令牌、内存白名单。清理后无法撤销。",
            "确认清理",
            "取消",
            true,
        ) {
            NbTask.io {
                runCatching { NbToolsBackup.clear(this) }
                NbUi.post {
                    toast("已清理本机工具台配置")
                    render()
                }
            }
        }
    }

    private fun exportLocal() {
        val kinds = kindSet()
        if (kinds.isEmpty()) {
            toast("请至少选择一项备份内容")
            return
        }
        if (BrowserBackup.DATA_TOOLS in kinds && NbToolsBackup.hasSecrets(this)) {
            NbSheet.showConfirm(
                this,
                "导出内容包含密码",
                "本机工具台的远程存储服务器密码会以明文写入备份包，请妥善保管该文件，避免外传。",
                "继续导出",
                "取消",
            ) { reallyExport() }
            return
        }
        reallyExport()
    }

    private fun reallyExport() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, "nobody-" + BrowserCloud.stamp() + ".zip")
        }
        runCatching { startActivityForResult(intent, REQ_EXPORT) }
            .onFailure { toast("无法打开保存对话框") }
    }

    private fun inspectLocal() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        runCatching { startActivityForResult(intent, REQ_INSPECT) }
            .onFailure { toast("无法打开文件选择器") }
    }

    private fun inspectFrom(uri: Uri) {
        toast("正在读取")
        NbTask.io {
            val temp = File(cacheDir, "inspect-" + System.currentTimeMillis() + ".zip")
            val result = runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                BrowserBackup.inspect(temp)
            }
            temp.delete()
            NbUi.post {
                val meta = result.getOrNull()
                if (meta == null) {
                    toast("无法识别该备份包")
                    return@post
                }
                val lines = ArrayList<String>()
                lines.add("备份时间：" + BrowserCloud.timeText(meta.at))
                lines.add("文件条目：" + meta.entries + " 个")
                lines.add("内容体积：" + BrowserFs.sizeText(meta.bytes) + "（不含缓存目录）")
                lines.add("格式版本：" + meta.version)
                lines.add("")
                if (meta.kinds.isEmpty()) {
                    lines.add("未记录包含项目")
                } else {
                    lines.add("包含项目")
                    for (kind in meta.kinds) lines.add("· " + BrowserBackup.label(kind))
                }
                NbSheet.showDetail(this, "备份包内容", "只读取目录信息，不会改动本机数据", lines, null, null)
            }
        }
    }

    private fun importLocal() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        runCatching { startActivityForResult(intent, REQ_IMPORT) }
            .onFailure { toast("无法打开文件选择器") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_EXPORT -> exportTo(uri)
            REQ_IMPORT -> importFrom(uri)
            REQ_CLOUD_SAVE -> saveRemote(uri)
            REQ_INSPECT -> inspectFrom(uri)
        }
    }

    private fun exportTo(uri: Uri) {
        val kinds = kindSet()
        val temp = File(cacheDir, "export.zip")
        NbTask.io {
            val result = runCatching {
                BrowserBackup.export(this, temp, kinds)
                contentResolver.openOutputStream(uri)?.use { output ->
                    temp.inputStream().use { it.copyTo(output) }
                }
                true
            }
            temp.delete()
            NbUi.post {
                if (result.isSuccess) {
                    BrowserStore.syncLocalAt = System.currentTimeMillis()
                    toast("导出完成")
                    render()
                } else {
                    toast("导出失败：" + NbErr.text(result.exceptionOrNull()))
                }
            }
        }
    }

    private fun saveRemote(uri: Uri) {
        val item = pendingRemote ?: return
        toast("正在下载")
        NbTask.io {
            val temp = File(cacheDir, "remote-" + System.currentTimeMillis() + ".zip")
            val result = runCatching {
                BrowserCloud.download(BrowserStore.githubToken, BrowserStore.githubRepo, item, temp)
                contentResolver.openOutputStream(uri)?.use { output ->
                    temp.inputStream().use { it.copyTo(output) }
                }
                true
            }
            temp.delete()
            NbUi.post {
                if (result.isSuccess) toast("已保存到所选位置") else toast("保存失败：" + NbErr.text(result.exceptionOrNull()))
            }
        }
    }

    private fun importFrom(uri: Uri) {
        NbTask.io {
            val probe = runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(8192)
                    val read = input.read(buffer)
                    if (read > 0) String(buffer, 0, read, Charsets.UTF_8) else ""
                }
            }.getOrNull() ?: ""
            if (BrowserBackup.looksLikeBookmarkHtml(probe)) {
                val full = runCatching {
                    contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull() ?: ""
                val added = BrowserBackup.importBookmarkHtml(full)
                NbUi.post {
                    toast(if (added > 0) "已导入书签 " + added + " 条" else "没有可导入的书签链接")
                }
            } else {
                NbUi.post { confirmImport(uri) }
            }
        }
    }

    private fun confirmImport(uri: Uri) {
        val kinds = kindSet()
        if (kinds.isEmpty()) {
            toast("请至少选择一项备份内容")
            return
        }
        if (BrowserStore.syncOverwrite) {
            NbSheet.showConfirm(
                this,
                "覆盖导入",
                "将用包内数据替换本机同类数据，本机原有内容会丢失。",
                "继续",
                "取消",
            ) { runImport(uri, kinds, true) }
        } else {
            runImport(uri, kinds, false)
        }
    }

    private fun runImport(uri: Uri, kinds: Set<String>, overwrite: Boolean) {
        val temp = File(cacheDir, "import.zip")
        NbTask.io {
            val result = runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { input.copyTo(it) }
                }
                BrowserBackup.import(this, temp, kinds, overwrite)
            }
            temp.delete()
            NbUi.post {
                val value = result.getOrNull()
                if (value == null) {
                    toast("导入失败：" + NbErr.text(result.exceptionOrNull()))
                } else {
                    NbSheet.showDetail(
                        this,
                        "导入完成",
                        if (overwrite) "覆盖模式" else "增量合并",
                        listOf(BrowserBackup.describe(value), "部分设置需要重新打开浏览器后生效"),
                    )
                }
            }
        }
    }

    private var pendingRemote: BrowserCloud.Remote? = null

    companion object {
        private const val REQ_EXPORT = 0x4E81
        private const val REQ_IMPORT = 0x4E82
        private const val REQ_CLOUD_SAVE = 0x4E83
        private const val REQ_INSPECT = 0x4E84

        fun open(activity: android.app.Activity) {
            activity.startActivity(Intent(activity, BrowserBackupActivity::class.java))
        }

        fun start(context: android.content.Context) {
            runCatching { context.startActivity(Intent(context, BrowserBackupActivity::class.java)) }
        }
    }
}