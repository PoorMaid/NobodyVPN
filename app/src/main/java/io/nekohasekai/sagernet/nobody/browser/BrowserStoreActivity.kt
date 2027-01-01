package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserStoreBinding
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbApkInstall
import io.nekohasekai.sagernet.nobody.core.NbDhizukuInstall
import io.nekohasekai.sagernet.nobody.core.NbPriv
import io.nekohasekai.sagernet.nobody.core.NbAppStore
import io.nekohasekai.sagernet.nobody.core.NbFmt
import io.nekohasekai.sagernet.nobody.core.NbHttp
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbTextGuard
import io.nekohasekai.sagernet.ui.ThemedActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale

class BrowserStoreActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserStoreBinding
    private val all = ArrayList<NbAppStore.Item>()
    private val filtered = ArrayList<NbAppStore.Item>()
    private val shown = ArrayList<NbAppStore.Item>()
    private var pageSize = 24
    private val states = HashMap<String, String>()
    private var adapter: StoreAdapter? = null
    private var job: Job? = null
    private var token = 0
    private var query = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserStoreBinding.inflate(layoutInflater)
        setContentView(binding.root)
        NbInsets.apply(binding.root, top = true, bottom = true)
        binding.btnStBack.setOnClickListener { finish() }
        binding.btnStRefresh.setOnClickListener { load(true) }
        binding.btnStMore.setOnClickListener { showMore() }
        binding.stTitle.text = "应用商店"
        adapter = StoreAdapter()
        binding.stList.layoutManager = LinearLayoutManager(this)
        binding.stList.adapter = adapter
        NbTextGuard.attach(binding.stSearch) { text ->
            query = text
            applyFilter()
        }
        binding.stList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(list: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                val manager = list.layoutManager as? LinearLayoutManager ?: return
                if (manager.findLastVisibleItemPosition() >= shown.size - 4) appendPage()
            }
        })
        load(false)
    }

    private fun appendPage() {
        if (shown.size >= filtered.size) return
        val from = shown.size
        val to = (from + pageSize).coerceAtMost(filtered.size)
        shown.addAll(filtered.subList(from, to))
        adapter?.notifyItemRangeInserted(from, to - from)
    }

    private fun load(notify: Boolean) {
        token++
        val current = token
        job?.cancel()
        if (notify) NbAppStore.clearMemo()
        binding.stStatus.text = "正在读取各仓库的最新发布…"
        job = NbTask.io {
            NbAppStore.restore(this@BrowserStoreActivity)
            val sources = NbAppStore.sources(this@BrowserStoreActivity)
            val key = NbAppStore.token(this@BrowserStoreActivity)
            val collected = ArrayList<NbAppStore.Item>()
            val errors = ArrayList<String>()
            val gate = Semaphore(6)
            coroutineScope {
                val tasks = sources.map { source ->
                    async {
                        gate.withPermit { NbAppStore.fetch(source, key) }
                    }
                }
                for (task in tasks) {
                    val result = task.await()
                    if (result.ok) {
                        collected.addAll(result.items)
                    } else if (errors.size < 4) {
                        errors.add(result.message)
                    }
                }
            }
            NbAppStore.persist(this@BrowserStoreActivity)
            if (current != token) return@io
            NbUi.post {
                if (current != token) return@post
                all.clear()
                all.addAll(collected)
                states.clear()
                applyFilter()
                binding.stStatus.text = if (collected.isEmpty()) {
                    "没有取到可下载的安装包" + (if (errors.isEmpty()) "" else " · " + errors.joinToString(" / "))
                } else {
                    "共 " + collected.size + " 个应用 · " + sources.size + " 个仓库 · 已显示 " + shown.size + " 个" +
                        (if (errors.isEmpty()) "" else " · " + errors.size + " 个仓库暂无安装包")
                }
                if (notify) NbUi.toast(this@BrowserStoreActivity, "已刷新发布列表")
            }
        }
    }

    private fun applyFilter() {
        filtered.clear()
        filtered.addAll(NbAppStore.search(all, query))
        shown.clear()
        shown.addAll(filtered.take(pageSize))
        adapter?.notifyDataSetChanged()
        runCatching { binding.stList.scrollToPosition(0) }
        if (filtered.isEmpty() && all.isNotEmpty()) {
            binding.stStatus.text = "没有匹配「" + query + "」的安装包"
        } else if (filtered.size > shown.size) {
            binding.stStatus.text = "共 " + all.size + " 个应用 · 已显示 " + shown.size + " 个，继续下滑加载更多" +
                " · 安装：" + NbApkInstall.describe(this)
        }
    }

    private fun showMore() {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action("添加 GitHub 仓库", R.drawable.ic_baseline_link_24, detail = "支持 owner/repo 或完整链接") {
            addSource()
        })
        actions.add(NbSheet.Action("管理自定义仓库", R.drawable.ic_baseline_view_list_24, detail = "查看并移除已添加的仓库") {
            manageSources()
        })
        actions.add(NbSheet.Action("填写 GitHub 访问令牌", R.drawable.ic_baseline_lock_24, detail = "只提高接口限额，不填也能用") {
            editToken()
        })
        actions.add(
            NbSheet.Action(
                "安装方式",
                R.drawable.ic_baseline_security_24,
                detail = NbApkInstall.describe(this),
            ) {
                chooseInstallMode()
            },
        )
        actions.add(NbSheet.Action("刷新发布列表", R.drawable.ic_baseline_refresh_24) { load(true) })
        actions.add(NbSheet.Action("应用管理", R.drawable.ic_baseline_apps_24) {
            startActivity(android.content.Intent(this, BrowserAppsActivity::class.java))
        })
        NbSheet.showMenu(this, "应用商店", "按仓库聚合最新发布 · 安装方式：" + NbApkInstall.describe(this), actions)
    }

    private fun chooseInstallMode() {
        val labels = arrayOf(
            "自动（提权优先，其次 Dhizuku，再 InstallerX，最后系统）",
            "只用静默安装",
            "只用 Dhizuku 会话",
            "只用 InstallerX",
            "只用系统安装器",
        )
        val keys = arrayOf("auto", "silent", "dhizuku", "installerx", "system")
        val actions = ArrayList<NbSheet.Action>()
        for (i in labels.indices) {
            val key = keys[i]
            val checked = NbApkInstall.mode() == key
            val note = when (key) {
                "auto" -> "有 Root、Shizuku 走 pm 会话静默；否则用 Dhizuku 会话；再不行交给 InstallerX；最后系统安装器"
                "silent" -> "只走 Root、Shizuku 的 pm 会话，失败才转交其它通道"
                "dhizuku" -> if (!NbDhizukuInstall.installed(this)) "本机没有检测到 Dhizuku" else NbDhizukuInstall.status(this) + "，" + NbDhizukuInstall.stage(this) + "，点按可打开 Dhizuku 授权"
                "installerx" -> if (NbApkInstall.installerX(this) == null) "本机没有检测到 InstallerX" else "交给 " + NbApkInstall.installerX(this)
                else -> "系统包安装界面，需要手动确认"
            }
            actions.add(
                NbSheet.Action(
                    labels[i],
                    if (checked) R.drawable.ic_nobody_verified else R.drawable.ic_baseline_security_24,
                    detail = note,
                    checked = checked,
                ) {
                    BrowserStore.apkInstallMode = key
                    if (key == "dhizuku" && !NbDhizukuInstall.granted(this)) NbDhizukuInstall.openManager(this)
                    NbUi.toast(this, "安装方式已切换为" + labels[i])
                },
            )
        }
        NbSheet.showMenu(this, "安装方式", "当前：" + NbApkInstall.describe(this), actions)
    }

    private fun addSource() {
        NbSheet.showInput(this, "添加 GitHub 仓库", "仓库需要有公开发布并附带 apk 资产", "", "owner/repo", false, false, "添加") { text ->
            val outcome = NbAppStore.addSource(this, text, "")
            if (outcome.first) {
                NbUi.toast(this, "已添加 " + outcome.second)
                load(false)
            } else {
                NbUi.toast(this, outcome.second)
            }
        }
    }

    private fun manageSources() {
        val list = NbAppStore.customSources(this)
        if (list.isEmpty()) {
            NbUi.toast(this, "还没有自定义仓库，内置仓库不能移除")
            return
        }
        val actions = ArrayList<NbSheet.Action>()
        for (source in list) {
            actions.add(NbSheet.Action(source.label, R.drawable.ic_action_delete, danger = true, detail = source.repo) {
                if (NbAppStore.removeSource(this, source.repo)) {
                    NbUi.toast(this, "已移除 " + source.repo)
                    load(false)
                } else {
                    NbUi.toast(this, "移除失败")
                }
            })
        }
        NbSheet.showMenu(this, "自定义仓库", "点一项即可移除，内置仓库不受影响", actions)
    }

    private fun editToken() {
        NbSheet.showInput(
            this,
            "GitHub 访问令牌",
            "令牌只保存在本机，用于把接口限额从每小时 60 次提高到 5000 次",
            NbAppStore.token(this),
            "留空表示不使用令牌",
            true,
            false,
            "保存",
        ) { text ->
            NbAppStore.setToken(this, text)
            NbUi.toast(this, if (text.trim().isEmpty()) "已清除令牌" else "令牌已保存")
            load(false)
        }
    }

    private fun showItem(item: NbAppStore.Item) {
        val actions = ArrayList<NbSheet.Action>()
        val installed = NbAppStore.versionOf(this, item.repo)
        val variants = if (item.variants.isEmpty()) {
            listOf(NbAppStore.Variant(item.asset, item.size, item.url, item.abi))
        } else {
            item.variants
        }
        if (variants.size == 1) {
            val only = variants.first()
            actions.add(NbSheet.Action("下载并安装", R.drawable.ic_baseline_download_24, detail = NbFmt.size(only.size) + " · " + only.abi) {
                download(item, only)
            })
        } else {
            for (variant in variants) {
                actions.add(
                    NbSheet.Action(
                        variant.abi + " 变体",
                        R.drawable.ic_baseline_download_24,
                        detail = variant.asset + " · " + NbFmt.size(variant.size),
                    ) {
                        download(item, variant)
                    },
                )
            }
        }
        actions.add(NbSheet.Action("复制主包链接", R.drawable.ic_baseline_link_24, detail = "共 " + variants.size + " 个可用资产") {
            BrowserClip.copy(this, item.url, item.asset)
            NbUi.toast(this, "下载链接已复制")
        })
        actions.add(NbSheet.Action("打开发布页", R.drawable.ic_nobody_open_in_new_24, detail = "在内置浏览器中查看该版本") {
            val page = item.url.replace("/releases/download/", "/releases/tag/").substringBeforeLast('/')
            startActivity(
                android.content.Intent(this, BrowserActivity::class.java)
                    .putExtra(BrowserActivity.EXTRA_URL, page),
            )
        })
        if (item.notes.isNotBlank()) {
            actions.add(NbSheet.Action("查看更新说明", R.drawable.ic_action_description, detail = item.notes.take(40)) {
                NbSheet.showDetail(
                    this,
                    item.name + " " + item.tag,
                    "更新说明",
                    item.notes.take(4000).lines(),
                    null,
                    null,
                )
            })
        }
        val head = item.repoLabel + " · " + item.tag +
            (if (variants.size > 1) " · " + variants.size + " 个资产" else " · 单包") +
            (if (installed.isNotEmpty()) " · 已装 " + installed else "")
        NbSheet.showMenu(this, item.name, head, actions)
    }

    private fun download(item: NbAppStore.Item, variant: NbAppStore.Variant) {
        val key = variant.url
        if (states[key]?.startsWith("下载") == true) {
            NbUi.toast(this, "这个安装包正在下载")
            return
        }
        states[key] = "下载 0%"
        refreshRow(key)
        NbTask.io {
            val dir = File(this@BrowserStoreActivity.cacheDir, "store")
            dir.mkdirs()
            val target = File(dir, variant.asset)
            val request = Request.Builder().url(variant.url).header("User-Agent", "NobodyVPN-Store").build()
            val failure = runCatching {
                NbHttp.download.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use "服务器返回 " + response.code
                    val body = response.body ?: return@use "没有响应内容"
                    val total = body.contentLength()
                    body.byteStream().use { input ->
                        FileOutputStream(target).use { output ->
                            val buffer = ByteArray(1 shl 16)
                            var written = 0L
                            var last = -1
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                written += read
                                if (total > 0) {
                                    val percent = (written * 100 / total).toInt()
                                    if (percent != last) {
                                        last = percent
                                        states[key] = "下载 " + percent + "%"
                                        NbUi.post { refreshRow(key) }
                                    }
                                }
                            }
                        }
                    }
                    ""
                }
            }.getOrElse { it.message ?: it.javaClass.simpleName }
            NbUi.post {
                if (failure.isEmpty()) {
                    states[key] = "已下载 · 点开安装"
                    refreshRow(key)
                    if (target.length() < 1024L) {
                        NbUi.toast(this@BrowserStoreActivity, "下载内容过小，可能不是安装包")
                        states[key] = "文件异常"
                        refreshRow(key)
                    } else {
                        val info = runCatching {
                            packageManager.getPackageArchiveInfo(target.absolutePath, 0)
                        }.getOrNull()
                        if (info != null) {
                            NbAppStore.rememberPackage(this@BrowserStoreActivity, item.repo, info.packageName)
                            val now = info.versionName.orEmpty()
                            val installed = runCatching {
                                packageManager.getPackageInfo(info.packageName, 0).versionName.orEmpty()
                            }.getOrNull()
                            states[key] = if (installed != null) {
                                if (installed == now) "已装 " + installed + " · 同版本" else "已装 " + installed + " · 包内 " + now
                            } else {
                                "未安装 · " + now
                            }
                            refreshRow(key)
                        }
                        states[key] = "安装中 · " + NbApkInstall.describe(this@BrowserStoreActivity)
                        refreshRow(key)
                        NbApkInstall.install(this@BrowserStoreActivity, target) { outcome ->
                            states[key] = if (outcome.ok) "已安装 · " + outcome.channel else "安装失败 · 点开重试"
                            refreshRow(key)
                            NbUi.toast(this@BrowserStoreActivity, outcome.message)
                        }
                    }
                } else {
                    states[key] = "下载失败 · " + failure
                    refreshRow(key)
                    NbUi.toast(this@BrowserStoreActivity, "下载失败：" + failure.take(60))
                }
            }
        }
    }

    private fun refreshRow(key: String) {
        val index = shown.indexOfFirst { it.url == key }
        if (index >= 0) adapter?.notifyItemChanged(index)
    }

    private fun stateOf(item: NbAppStore.Item): String {
        val custom = states[item.url]
        if (custom != null) return custom
        val installed = NbAppStore.versionOf(this, item.repo)
        val head = NbFmt.size(item.size) + " · " + item.abi + " · " + timeText(item.publishedAt)
        return if (installed.isNotEmpty()) head + " · 已装 " + installed else head
    }

    private fun timeText(at: Long): String {
        if (at <= 0L) return "时间未知"
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date(at))
    }

    private inner class StoreAdapter : RecyclerView.Adapter<StoreAdapter.Holder>() {

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val letter: TextView = view.findViewById(R.id.st_item_letter)
            val icon: android.widget.ImageView = view.findViewById(R.id.st_item_icon)
            val title: TextView = view.findViewById(R.id.st_item_title)
            val desc: TextView = view.findViewById(R.id.st_item_desc)
            val state: TextView = view.findViewById(R.id.st_item_state)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_nobody_store_app, parent, false))

        override fun getItemCount(): Int = shown.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = shown[position]
            holder.letter.text = item.repoLabel.take(1).uppercase()
            BrowserStoreIcon.apply(holder.icon, holder.letter, item.icon)
            holder.title.text = item.repoLabel
            holder.desc.text = item.name + " · " + item.owner + " · " + item.asset
            holder.state.text = stateOf(item)
            holder.itemView.setOnClickListener { showItem(item) }
            holder.itemView.setOnLongClickListener {
                BrowserClip.copy(this@BrowserStoreActivity, item.url, item.asset)
                NbUi.toast(this@BrowserStoreActivity, "下载链接已复制")
                true
            }
        }
    }
}
