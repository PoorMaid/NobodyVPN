package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.SearchEngine
import io.nekohasekai.sagernet.nobody.data.BrowserDefaults
import io.nekohasekai.sagernet.nobody.data.BrowserPaths
import io.nekohasekai.sagernet.nobody.data.BrowserStore
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserSettingsBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbPrefs
import io.nekohasekai.sagernet.ui.ThemedActivity
import io.nekohasekai.sagernet.nobody.core.NbErr

class BrowserSettingsActivity : ThemedActivity() {

    private val group: String by lazy { intent.getStringExtra(EXTRA_GROUP).orEmpty() }

    private fun renderIndex() {
        active = true
        section("search", "搜索")
        row("搜索功能与设置", "输入开关名或功能名，直达对应页面并高亮那一行", null) {
            BrowserSearchIndex.present(this@BrowserSettingsActivity)
        }
        active = true
        section("index", "设置分类")
        entry(GENERAL, "通用", "账户、默认浏览器、搜索引擎、主页、浏览习惯")
        entry(PRIVACY, "隐私与安全", "隐私开关、清除浏览数据、站点数据")
        entry(MEDIA, "下载与媒体", "下载目录、外置播放器、视频增强与倍速")
        entry(PRO, "高级", "内核调试、强制缩放、忽略证书、实验开关")
        entry(SCRIPT, "脚本与定制", "用户脚本、脚本库、主题背景、工具栏与菜单")
        entry(ACCOUNT, "账号与关于", "同步、无障碍、语言、关于与协议")
        active = true
        section("checkup", "自检")
        row("体检中心", "拦截、规则、订阅、隐私、翻译与 AI 一次查完", null) {
            startActivity(Intent(this@BrowserSettingsActivity, BrowserCheckupActivity::class.java))
        }
        active = true
        hintLine("每个分类都是独立子页面，返回即可切换。")
    }

    private fun entry(key: String, title: String, desc: String) {
        active = true
        row(title, desc) {
            startActivity(Intent(this@BrowserSettingsActivity, BrowserSettingsActivity::class.java).putExtra(EXTRA_GROUP, key))
        }
        active = true
    }

    private fun hintLine(text: String) {
        active = true
        val view = TextView(this)
        view.text = text
        view.textSize = 12f
        view.setTextColor(NbPalette.textSecondary(this))
        view.setPadding(dp(4), dp(12), dp(4), dp(4))
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        binding.settingsContainer.addView(view, params)
    }

    private lateinit var binding: ActivityNobodyBrowserSettingsBinding

    private var missRow: TextView? = null
    private var pendingFocus: String = ""
    private var focusNotified = false

    private fun showTermFont() {
        val options = intArrayOf(11, 12, 13, 14, 16, 18, 20)
        val actions = ArrayList<NbSheet.Action>()
        for (size in options) {
            actions.add(NbSheet.Action(
                size.toString() + "sp",
                detail = if (size == NbPrefs.termFont) "当前使用" else "",
                emphasized = size == NbPrefs.termFont,
            ) {
                NbPrefs.termFont = size
                render()
            })
        }
        NbSheet.showMenu(this, "终端字号", "太大或太小都会影响阅读", actions)
    }

    private fun showFontSize() {
        val sizes = intArrayOf(80, 90, 100, 110, 120, 130, 150, 170, 200)
        val labels = sizes.map { "$it%" }.toTypedArray()
        val current = sizes.indexOfFirst { it >= BrowserStore.zoomPercent }.coerceAtLeast(2)
        MaterialAlertDialogBuilder(this)
            .setTitle("字体大小")
            .setSingleChoiceItems(labels, current) { dialog, which ->
                dialog.dismiss()
                BrowserStore.zoomPercent = sizes[which]
                NbUi.toast(this, "字号已存为 " + sizes[which] + "%，重进网页即生效")
                render()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showGestureSettings() {
        val items = arrayOf(
            "强制缩放：" + onOffText(BrowserStore.forceZoom),
            "视频手势与倍速：" + onOffText(BrowserStore.videoEnhance),
            "底部栏定制",
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("操作设定")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> BrowserStore.forceZoom = !BrowserStore.forceZoom
                    1 -> BrowserStore.videoEnhance = !BrowserStore.videoEnhance
                    else -> {
                        startActivity(Intent(this, BrowserBottomBarActivity::class.java))
                        return@setItems
                    }
                }
                render()
                showGestureSettings()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun onOffText(value: Boolean): String = if (value) "开" else "关"

    private val treePicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) {
            BrowserStore.askSavePath = false
            BrowserStore.downloadTreeUri = ""
        } else {
            BrowserSaveDir.takePermission(this, uri)
            BrowserStore.downloadTreeUri = uri.toString()
            BrowserStore.askSavePath = true
        }
        render()
    }

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(BrowserStore.exportJson().toByteArray())
            }
            NbUi.toast(this, getString(R.string.nobody_browser_export_done))
        }.onFailure {
            NbUi.toast(this, getString(R.string.nobody_action_failed, it.message ?: ""))
        }
    }

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val raw = runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        if (raw.isNullOrBlank()) {
            NbUi.toast(this, getString(R.string.nobody_browser_import_failed))
            return@registerForActivityResult
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_import)
            .setMessage(R.string.nobody_browser_import_mode)
            .setNegativeButton(R.string.nobody_browser_import_merge) { _, _ -> doImport(raw, true) }
            .setPositiveButton(R.string.nobody_browser_import_replace) { _, _ -> doImport(raw, false) }
            .show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        binding.btnSettingsBack.setOnClickListener { finish() }
        binding.settingsSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filter(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        pendingFocus = NbFocus.word(intent)
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun showHomeSetting() {
        NbSheet.showInput(
            this,
            "主页地址",
            "留空则使用内置首页；填写后打开浏览器直接进入该网址",
            BrowserStore.homeUrl,
            "例如 https://www.example.com",
            confirm = "保存",
        ) { value ->
            val trimmed = value.trim()
            if (trimmed.isEmpty()) {
                BrowserStore.homeUrl = ""
                NbUi.toast(this, "已恢复内置首页")
            } else {
                val normalized = if (trimmed.startsWith("http")) trimmed else "https://" + trimmed
                BrowserStore.homeUrl = normalized
                NbUi.toast(this, "主页已设为 " + BrowserIcons.host(normalized))
            }
            render()
        }
    }

    private fun showTtsSetting() {
        val actions = ArrayList<NbSheet.Action>()
        for (rate in listOf(60, 80, 100, 120, 150, 180)) {
            actions.add(NbSheet.Action(
                "语速 " + rate + "%",
                checked = BrowserStore.ttsRate == rate,
                detail = if (rate <= 80) "偏慢，适合长文" else if (rate >= 150) "偏快" else "标准",
            ) {
                BrowserStore.ttsRate = rate
                NbUi.toast(this, "语速已设为 " + rate + "%")
            })
        }
        actions.add(NbSheet.Action("自定义语速", detail = "40 到 220 之间") {
            NbSheet.showInput(this, "自定义语速", "标准为 100", BrowserStore.ttsRate.toString(), "130") { value ->
                val parsed = value.trim().toIntOrNull()
                if (parsed == null) {
                    NbUi.toast(this, "请输入数字")
                } else {
                    BrowserStore.ttsRate = parsed
                    NbUi.toast(this, "语速已设为 " + BrowserStore.ttsRate + "%")
                }
            }
        })
        actions.add(NbSheet.Action("停止朗读", danger = true) {
            BrowserTts.stop()
            NbUi.toast(this, "已停止朗读")
        })
        actions.add(NbSheet.Action("系统语音设置", detail = "更换语音包、下载离线语音") {
            runCatching { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
            NbUi.toast(this, "若未打开，请在系统设置的语音合成中调整")
        })
        NbSheet.showMenu(this, "语音朗读", BrowserTts.describe(), actions, searchable = false)
    }

    private fun render() {
        val box = binding.settingsContainer
        box.removeAllViews()
        active = true
        if (group.isBlank()) {
            renderIndex()
            afterRender()
            return
        }
        section(GENERAL, "账户")
        row("个人资料", if (BrowserStore.profileName.isBlank()) "未设置" else BrowserStore.profileName) {
            startActivity(Intent(this, BrowserAccountActivity::class.java))
        }
        row("云同步", if (BrowserStore.githubToken.isBlank()) "未连接账号" else "已连接：" + (BrowserStore.cloudLogin.ifBlank { "GitHub" })) {
            startActivity(Intent(this, BrowserBackupActivity::class.java))
        }

        section(GENERAL, "浏览")
        row("增强功能", "启动图、启动音乐、隐私锁、护眼、截屏防护") {
            startActivity(Intent(this, BrowserExtrasActivity::class.java))
        }
        row("脚本大全", "公开脚本库，一键安装") {
            startActivity(Intent(this, BrowserScriptLibActivity::class.java))
        }
        row("资源嗅探", "收集页面里的图片、音视频和文件地址") {
            startActivity(Intent(this, BrowserSniffActivity::class.java))
        }
        row("扫一扫", "拍照 / 相册识别二维码") {
            startActivity(Intent(this, BrowserScanActivity::class.java))
        }

        switchRow(
            getString(R.string.nobody_browser_force_dark),
            getString(R.string.nobody_browser_force_dark_desc),
            BrowserStore.forceDark,
        ) { checked ->
            BrowserStore.forceDark = checked
        }
        row(
            getString(R.string.nobody_browser_use_proxy),
            "分应用代理里勾选本应用即可让浏览器走代理（轻触前往）",
        ) {
            runCatching {
                startActivity(Intent(this, io.nekohasekai.sagernet.nobody.AppProxyActivity::class.java))
            }.onFailure {
                NbUi.toast(this, "打不开分应用代理页：" + NbErr.text(it))
            }
        }
        switchRow(
            getString(R.string.nobody_browser_adblock),
            getString(R.string.nobody_browser_adblock_desc),
            BrowserStore.adBlock,
        ) { checked ->
            BrowserStore.adBlock = checked
        }
        row(
            "主页",
            "打开浏览器时进入的页面，可填任意网址，留空为内置首页",
            if (BrowserStore.homeUrl.isBlank()) "内置首页" else BrowserIcons.host(BrowserStore.homeUrl),
        ) { showHomeSetting() }
        row(
            "语音朗读",
            "朗读网页正文，可调语速与音调、随时暂停或停止",
            BrowserTts.describe(),
        ) { showTtsSetting() }
        row("定制菜单", "决定主菜单显示哪些项、按什么顺序排") {
            startActivity(Intent(this, BrowserMenuActivity::class.java).putExtra(BrowserMenuActivity.EXTRA_TAB, 0))
        }
        row("定制长按菜单", "长按链接或图片时弹出哪些操作") {
            startActivity(Intent(this, BrowserMenuActivity::class.java).putExtra(BrowserMenuActivity.EXTRA_TAB, 1))
        }
        switchRow(
            "退出时清除数据",
            "退出浏览器时自动清缓存、Cookie 与网页存储",
            BrowserStore.clearOnExit,
        ) { checked -> BrowserStore.clearOnExit = checked }
        switchRow(
            "无痕会话退出保留",
            "开启后退出时不清除无痕会话的 Cookie 与缓存",
            BrowserStore.keepIncognito,
        ) { checked -> BrowserStore.keepIncognito = checked }
        row(
            "字体大小",
            "网页正文字号，跟着无障碍缩放一起算",
            BrowserA11y.textZoom().toString() + "%",
        ) { showFontSize() }
        row(
            "操作设定",
            "手势、缩放、快捷方式与功能键",
            "缩放 · 手势 · 底栏",
        ) { showGestureSettings() }
        row("以图搜图", "长按图片搜图时用哪些站点", BrowserReverseImage.active().size.toString() + " 个站点") {
            startActivity(Intent(this, BrowserMenuActivity::class.java).putExtra(BrowserMenuActivity.EXTRA_TAB, 2))
        }
        row("广告拦截设置", "拦截统计、内建规则、自定义规则、规则订阅、自动展开全文") {
            startActivity(Intent(this, BrowserAdBlockActivity::class.java))
        }
        row("网页翻译", "选目标语言、整页翻译、持续翻译开关") {
            startActivity(Intent(this, BrowserTranslateActivity::class.java))
        }
        row(
            "AI 设置",
            "选服务提供商、填密钥与提示词，用来总结和解读网页",
            if (BrowserAi.ready()) BrowserAi.providerName() else "未配置",
        ) {
            startActivity(Intent(this, BrowserAiActivity::class.java))
        }
        row(
            "AI 助手",
            "让 AI 读页面、点按钮、填表单（实验性）",
            if (BrowserAiAgent.available()) "可用" else "没通道",
        ) {
            startActivity(Intent(this, BrowserAiAssistantActivity::class.java))
        }
        switchRow(
            "内置免费通道",
            "没有密钥也能用：后台开隐藏网页替你提问",
            BrowserStore.aiWebEnabled,
        ) { checked ->
            BrowserStore.aiWebEnabled = checked
            render()
        }
        switchRow(
            "启用实验性 AI",
            "总开关：开启后显示悬浮入口，可在任意页面唤起 AI 助手",
            BrowserStore.aiExperimental,
        ) { checked ->
            BrowserStore.aiExperimental = checked
            render()
        }
        switchRow(
            "显示 AI 悬浮球",
            "默认关闭；打开后网页右下角出现悬浮球，不影响工作台里的 AI 助手",
            BrowserStore.aiFabVisible,
        ) { checked ->
            BrowserStore.aiFabVisible = checked
        }

        switchRow(
            "允许 AI 操作页面",
            "打开后 AI 才能点击与输入，关着只能读",
            BrowserStore.aiAllowDom,
        ) { checked ->
            BrowserStore.aiAllowDom = checked
        }
        row("内置站点地址", "站点改版失效时换一个同类站点", BrowserStore.aiWebUrl) {
            showAiWebUrl()
        }
        switchRow(
            getString(R.string.nobody_browser_no_image),
            getString(R.string.nobody_browser_no_image_desc),
            BrowserStore.noImage,
        ) { checked ->
            BrowserStore.noImage = checked
        }
        switchRow(
            getString(R.string.nobody_browser_privacy),
            getString(R.string.nobody_browser_privacy_desc),
            BrowserStore.privacy,
        ) { checked ->
            BrowserStore.privacy = checked
        }
        row(
            getString(R.string.nobody_browser_engine_manage),
            BrowserStore.engine().name,
        ) { showEngines() }
        row(
            getString(R.string.nobody_browser_identify),
            currentUaName(),
        ) { showUaPicker() }
        row(
            "浏览器标识例外网站",
            "给特定站点单独指定标识，其余站点仍跟全局",
            uaExceptionCount().toString() + " 个",
        ) { showUaExceptions() }

        section(GENERAL, getString(R.string.nobody_browser_section_habit))
        switchRow(
            getString(R.string.nobody_browser_restore_session),
            getString(R.string.nobody_browser_restore_session_desc),
            BrowserStore.restoreSession,
        ) { checked -> BrowserStore.restoreSession = checked }
        switchRow(
            getString(R.string.nobody_browser_tab_zero_new),
            getString(R.string.nobody_browser_tab_zero_new_desc),
            BrowserStore.tabZeroNew,
        ) { checked -> BrowserStore.tabZeroNew = checked }
        switchRow(
            getString(R.string.nobody_browser_tab_mode),
            getString(if (BrowserStore.tabMode == "grid") R.string.nobody_browser_tab_mode_grid else R.string.nobody_browser_tab_mode_list),
            BrowserStore.tabMode == "grid",
        ) { checked -> BrowserStore.tabMode = if (checked) "grid" else "list" }
        switchRow(
            getString(R.string.nobody_browser_close_undo),
            null,
            BrowserStore.closeUndo,
        ) { checked -> BrowserStore.closeUndo = checked }
        switchRow(
            getString(R.string.nobody_browser_bg_video),
            getString(R.string.nobody_browser_bg_video_desc),
            BrowserStore.bgVideo,
        ) { checked -> BrowserStore.bgVideo = checked }
        switchRow(
            getString(R.string.nobody_browser_block_external),
            getString(R.string.nobody_browser_block_external_desc),
            BrowserStore.blockExternal,
        ) { checked -> BrowserStore.blockExternal = checked }
        switchRow(
            getString(R.string.nobody_browser_hide_toolbar),
            getString(R.string.nobody_browser_hide_toolbar_desc),
            BrowserStore.hideToolbar,
        ) { checked -> BrowserStore.hideToolbar = checked }
        switchRow(
            "地址栏放到底部",
            "单手更容易够到，底栏仍然在下面",
            BrowserStore.addrBottom,
        ) { checked ->
            BrowserStore.addrBottom = checked
            render()
        }
        switchRow(
            "左边缘滑动返回",
            "从屏幕左边缘向右滑，返回上一页",
            BrowserStore.gestureBack,
        ) { checked -> BrowserStore.gestureBack = checked }
        switchRow(
            "下拉刷新",
            "页面顶部下拉刷新当前网页；编辑模式开启时自动停用，避免抢走拖动",
            BrowserStore.pullRefresh,
        ) { checked -> BrowserStore.pullRefresh = checked }
        row(
            "下拉刷新触发区域",
            "只有从这块区域开始下拉才会刷新，页面里拖动元素不会误触",
            pullZoneLabel(),
        ) { pickPullZone() }
        switchRow(
            getString(R.string.nobody_browser_hide_status),
            null,
            BrowserStore.hideStatus,
        ) { checked -> BrowserStore.hideStatus = checked }
        switchRow(
            getString(R.string.nobody_browser_max_refresh),
            getString(R.string.nobody_browser_max_refresh_desc),
            BrowserStore.maxRefresh,
        ) { checked -> BrowserStore.maxRefresh = checked }
        row(getString(R.string.nobody_browser_zoom), getString(R.string.nobody_browser_zoom_current, BrowserStore.zoomPercent)) {
            showZoomPick()
        }
        switchRow(
            getString(R.string.nobody_browser_adapt_width),
            getString(R.string.nobody_browser_adapt_width_desc),
            BrowserStore.adaptWidth,
        ) { checked -> BrowserStore.adaptWidth = checked }

        section(PRIVACY, getString(R.string.nobody_browser_section_privacy))
        switchRow(
            "允许第三方 Cookie",
            "关闭后拦截跨站 Cookie，减少跟踪；部分站点的第三方登录会失效，重新加载页面后生效",
            BrowserStore.thirdPartyCookie,
        ) { checked ->
            BrowserStore.thirdPartyCookie = checked
            NbUi.toast(this, if (checked) "已允许第三方 Cookie" else "已拦截第三方 Cookie，重新加载页面后生效")
        }
        switchRow(
            getString(R.string.nobody_browser_dnt),
            null,
            BrowserStore.doNotTrack,
        ) { checked -> BrowserStore.doNotTrack = checked }
        switchRow(
            getString(R.string.nobody_browser_https_only),
            getString(R.string.nobody_browser_https_only_desc),
            BrowserStore.httpsOnly,
        ) { checked -> BrowserStore.httpsOnly = checked }
        switchRow(
            getString(R.string.nobody_browser_preload),
            getString(R.string.nobody_browser_preload_desc),
            BrowserStore.preload,
        ) { checked -> BrowserStore.preload = checked }
        switchRow(
            getString(R.string.nobody_browser_dark_site),
            getString(R.string.nobody_browser_dark_site_desc),
            BrowserStore.forceDark,
        ) { checked -> BrowserStore.forceDark = checked }
        switchRow(
            "禁用 WebRTC",
            "防止网站通过 WebRTC 获取真实 IP",
            !BrowserStore.webRtc,
        ) { checked -> BrowserStore.webRtc = !checked }
        row(
            "指纹防护",
            "Canvas、WebGL、音频、时区、元素位置逐项可开关",
            if (BrowserFingerprint.enabled()) "已启用 " + BrowserFingerprint.count() + " 项" else "全部关闭",
        ) {
            startActivity(Intent(this, BrowserFingerprintActivity::class.java))
        }
        row("混合内容策略", mixedContentLabel() + "（轻触切换）") {
            pickMixedContent()
        }
        switchRow(
            "不出售或分享数据",
            "向网站发送 Global Privacy Control 请求（实验性）",
            BrowserStore.doNotSell,
        ) { checked -> BrowserStore.doNotSell = checked }
        row(getString(R.string.nobody_browser_privacy_terms), null) {
            NbUi.toast(this, getString(R.string.nobody_browser_settings_footer))
        }

        section(PRIVACY, "内容")
        row("书签", "收藏的网页，菜单里也可以直接打开") {
            startActivity(
                Intent(this, BrowserLibraryActivity::class.java)
                    .putExtra(BrowserLibraryActivity.EXTRA_MODE, BrowserLibraryActivity.MODE_BOOKMARKS)
            )
        }
        row("历史记录", "按时间看访问过的页面") {
            startActivity(
                Intent(this, BrowserLibraryActivity::class.java)
                    .putExtra(BrowserLibraryActivity.EXTRA_MODE, BrowserLibraryActivity.MODE_HISTORY)
            )
        }
        row("稍后读", "存下来的页面，带离线正文") {
            startActivity(Intent(this, BrowserReadLaterActivity::class.java))
        }
        row("下载记录", "系统下载管理器里的文件") {
            startActivity(Intent(this, BrowserDownloadsActivity::class.java))
        }

        section(PRIVACY, getString(R.string.nobody_browser_section_data))
        row(getString(R.string.nobody_browser_clear_title), getString(R.string.nobody_browser_clear_desc)) { showClear() }
        row(getString(R.string.nobody_browser_site_settings), getString(R.string.nobody_browser_site_data_desc)) {
            BrowserSiteSettingsActivity.open(this, BrowserSiteSettingsActivity.MODE_PERMS)
        }
        row(getString(R.string.nobody_browser_all_sites), getString(R.string.nobody_browser_all_sites_desc)) {
            BrowserSiteSettingsActivity.open(this, BrowserSiteSettingsActivity.MODE_LIST)
        }
        row(getString(R.string.nobody_browser_cache_size), cacheText()) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.nobody_browser_cache_size)
                .setMessage(R.string.nobody_browser_clear_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    android.webkit.WebView(this).clearCache(true)
                    NbUi.toast(this, getString(R.string.nobody_browser_cache_cleared))
                    render()
                }
                .show()
        }
        row(getString(R.string.nobody_browser_default_browser), null) {
            runCatching {
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            }.onFailure {
                runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))) }
            }
        }
        row(getString(R.string.nobody_browser_export), getString(R.string.nobody_browser_export_desc)) {
            runCatching { exportLauncher.launch("nobody-browser-backup.json") }
        }
        row(getString(R.string.nobody_browser_import), getString(R.string.nobody_browser_import_desc)) {
            runCatching { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
        }
        row(getString(R.string.nobody_browser_quick_reset), getString(R.string.nobody_browser_quick_reset_desc)) {
            BrowserStore.resetQuick()
            NbUi.toast(this, getString(R.string.nobody_browser_quick_reset_done))
        }
        section(MEDIA, getString(R.string.nobody_browser_section_download))
        row(getString(R.string.nobody_browser_download_dir), BrowserPaths.explain(this)) {
            val actions = arrayListOf<NbSheet.Action>()
            actions.add(NbSheet.Action(
                if (io.nekohasekai.sagernet.nobody.core.NbPerm.storageGranted(this)) "重新查看权限" else "申请所有文件访问权限",
                R.drawable.ic_action_lock,
                emphasized = !io.nekohasekai.sagernet.nobody.core.NbPerm.storageGranted(this),
            ) {
                io.nekohasekai.sagernet.nobody.core.NbPerm.requestStorage(this)
            })
            actions.add(NbSheet.Action(
                if (BrowserStore.downloadPrivate) "改回自动（有权限就存公共目录）" else "强制存到应用私有目录",
                R.drawable.ic_baseline_rule_folder_24,
            ) {
                BrowserStore.downloadPrivate = !BrowserStore.downloadPrivate
                render()
                NbUi.toast(this, BrowserPaths.label(this))
            })
            actions.add(NbSheet.Action("用文件管理打开这个目录", R.drawable.ic_baseline_code_24) {
                val dir = BrowserPaths.downloadRoot(this)
                startActivity(android.content.Intent(this, BrowserFilesActivity::class.java)
                    .putExtra(BrowserFilesActivity.EXTRA_PATH, dir.absolutePath))
            })
            actions.add(NbSheet.Action("复制目录路径", R.drawable.ic_nobody_copy) {
                BrowserClip.copy(this, BrowserPaths.downloadRoot(this).absolutePath, "下载目录")
            })
            NbSheet.showMenu(this, "下载内容保存位置", BrowserPaths.label(this), actions)
        }
        row(
            "通知权限",
            if (io.nekohasekai.sagernet.nobody.core.NbPerm.notifyGranted(this)) {
                "已授权，下载完成与连接状态会正常提醒"
            } else {
                "未授权，下载完成与部分提醒不会显示，点这里申请"
            },
        ) {
            if (io.nekohasekai.sagernet.nobody.core.NbPerm.notifyGranted(this)) {
                NbUi.toast(this, "通知权限已开启")
            } else if (!io.nekohasekai.sagernet.nobody.core.NbPerm.requestNotify(this)) {
                NbUi.toast(this, "这台系统没有可申请的通知权限")
            }
        }
        switchRow(
            getString(R.string.nobody_browser_ask_save_path),
            savePathDesc(),
            BrowserStore.askSavePath,
        ) { checked ->
            if (!checked) {
                BrowserStore.askSavePath = false
                BrowserStore.downloadTreeUri = ""
                render()
            } else if (BrowserSaveDir.pickedUri() == null) {
                BrowserStore.askSavePath = false
                treePicker.launch(null)
            } else {
                BrowserStore.askSavePath = true
                render()
            }
        }
        section(GENERAL, "缓存预览")
        switchRow(
            "缓存优先预览",
            "访问过的页面优先使用本地副本快速呈现，随后覆盖为最新内容",
            BrowserStore.previewCache,
        ) { checked ->
            BrowserStore.previewCache = checked
            render()
        }
        if (BrowserStore.previewCache) {
            switchRow(
                "自动覆盖最新内容",
                "本地预览后拿到新内容自动刷新；关闭则弹提示由你决定",
                BrowserStore.previewAutoRefresh,
            ) { checked ->
                BrowserStore.previewAutoRefresh = checked
                render()
            }
            row("缓存上限", BrowserStore.previewLimitMb.toString() + " MB（轻触调整）") {
                pickPreviewLimit()
            }
            row(
                "已用缓存",
                io.nekohasekai.sagernet.nobody.core.NbFmt.size(BrowserCache.size(this)) +
                    " · " + BrowserCache.count(this) + " 个页面",
            ) {}
            row(
                "命中与节省",
                BrowserCache.hits(this).toString() + " 次 · " +
                    io.nekohasekai.sagernet.nobody.core.NbFmt.size(BrowserCache.savedBytes(this)),
            ) {}
            row("清空预览缓存", "删除全部本地页面副本，不影响 Cookie 与登录") {
                BrowserCache.clear(this)
                render()
                NbUi.toast(this, "预览缓存已清空")
            }
        }
        row("存放目录", BrowserSaveDir.describe(this).ifBlank { "未选择（轻触选择）" }) {
            if (BrowserStore.askSavePath || BrowserStore.downloadTreeUri.isNotBlank()) {
                treePicker.launch(null)
            } else {
                NbUi.toast(this, "请先打开「下载前询问保存位置」")
            }
        }
        switchRow(
            getString(R.string.nobody_browser_auto_pdf),
            getString(R.string.nobody_browser_auto_pdf_desc),
            BrowserStore.autoOpenPdf,
        ) { checked -> BrowserStore.autoOpenPdf = checked }
        row("下载方式", downloaderLabel() + "（轻触切换）") {
            pickDownloader()
        }
        row("内建分片线程数", BrowserStore.downloadThreads.toString() + " 线程（轻触调整）") {
            pickThreads()
        }
        switchRow("每次下载都询问", "关闭后直接按上面的默认方式下载", BrowserStore.downloadAskEach) {
            BrowserStore.downloadAskEach = it
        }
        switchRow("仅 Wi-Fi 下载", "移动数据下不启动内建下载", BrowserStore.downloadWifiOnly) {
            BrowserStore.downloadWifiOnly = it
        }
        row(
            "外部下载器",
            "从手机里已安装的下载类应用里选，选完下载就交给它",
            BrowserStore.downloadExternalPkg.ifBlank { "每次弹出选择" }.let { pkg ->
                if (pkg == "每次弹出选择") pkg else BrowserApps.labelOf(this, BrowserStore.downloadExternalPkg)
            },
        ) { pickDownloaderApp() }
        row(
            "网页视频播放方式",
            videoModeDesc(),
            if (BrowserStore.videoMode == 0) "浏览器内核内播放" else "本机外置播放器",
        ) { pickVideoMode() }
        if (BrowserStore.videoMode == 1) {
            row(
                "外置视频播放器",
                "视频交给指定播放器打开，支持投屏与硬解",
                BrowserStore.externalPlayerPkg.ifBlank { "跟随系统分享" }.let { pkg ->
                    if (pkg == "跟随系统分享") pkg else BrowserApps.labelOf(this, BrowserStore.externalPlayerPkg)
                },
            ) { pickPlayerApp() }
        }
        row("下载中心", "内建任务与系统下载统一查看：进度、速度、重试、打开") {
            startActivity(Intent(this, BrowserDownloadsActivity::class.java))
        }
        row("内建下载文件", "查看已下载文件：预览、播放、安装、分享、重命名、删除") {
            startActivity(Intent(this, BrowserDownloaderActivity::class.java))
        }
        row("同时下载任务数", BrowserStore.downloadConcurrent.toString() + " 个任务（轻触调整）") {
            pickConcurrent()
        }
        row("下载限速", limitLabel() + "（轻触调整）") {
            pickLimit()
        }
        switchRow("按类型分目录", "图片、视频、音频、安装包、压缩包、文档自动分文件夹", BrowserStore.downloadClassify) {
            BrowserStore.downloadClassify = it
        }
        row("完成后动作", doneActionLabel() + "（轻触切换）") {
            pickDoneAction()
        }
        row("失败自动重试", BrowserStore.downloadAutoRetry.toString() + " 次（轻触调整）") {
            pickRetry()
        }

        section(PRO, "高级")
        switchRow("强制缩放", "允许对任意网页双指与控件缩放", BrowserStore.forceZoom) {
            BrowserStore.forceZoom = it
        }
        switchRow("允许调试网页", "开启 WebView 远程调试", BrowserStore.allowDebug) {
            BrowserStore.allowDebug = it
            android.webkit.WebView.setWebContentsDebuggingEnabled(it)
        }
        switchRow(
            "忽略 SSL 证书警告",
            "请小心，忽略证书警告可能让连接不安全",
            BrowserStore.ignoreSsl,
        ) { checked -> confirmSsl(checked) }
        if (BrowserStore.ignoreSsl) {
            row("忽略 SSL 的具体类型", sslText()) { showSslTypes() }
        }

        section(PRO, "终端")
        switchRow("快捷键条", "显示 CTRL、方向键、TAB、ESC 与粘贴按钮", NbPrefs.termKeys) { checked ->
            NbPrefs.termKeys = checked
        }
        switchRow("输出自动滚动", "命令输出后自动跟到最新一行", NbPrefs.termAutoScroll) { checked ->
            NbPrefs.termAutoScroll = checked
        }
        row("终端字号", "当前 " + NbPrefs.termFont + "sp，影响输出与输入框", NbPrefs.termFont.toString() + "sp") {
            showTermFont()
        }
        row("Linux 环境与工具", "装 Python、SSH、Java，管理根文件系统", null) {
            BrowserLinuxActivity.start(this)
        }

        section(SCRIPT, "脚本")
        row("脚本管理", "新建、下载、导入、编辑用户脚本") {
            startActivity(Intent(this, BrowserScriptsActivity::class.java))
        }

        section(SCRIPT, "定制")
        row("首页定制", "图标、搜索框、背景、主页收藏、自定义 CSS") {
            startActivity(Intent(this, BrowserCustomizeActivity::class.java))
        }

        section(ACCOUNT, "账号与数据")
        switchRow("自动填充账号", "登录页可一键填充已保存密码", BrowserStore.autofill) {
            BrowserStore.autofill = it
        }
        switchRow("保存密码提示", "提交登录表单时询问是否保存", BrowserStore.savePrompt) {
            BrowserStore.savePrompt = it
        }
        row("密码管理", PasswordStore.list().size.toString() + " 个账号") {
            startActivity(Intent(this, BrowserPasswordActivity::class.java))
        }
        row("云资源", "浏览器主页、个性化预设与脚本库，均带备用镜像", "共 3 类") {
            startActivity(Intent(this, BrowserFeedActivity::class.java))
        }
        row("数据与同步", "云端多版本备份、本地 zip 导入导出、连接配置备份") {
            startActivity(Intent(this, BrowserBackupActivity::class.java))
        }
        row("账号与资料", "昵称、邮箱、头像与登录状态") {
            startActivity(Intent(this, BrowserAccountActivity::class.java))
        }
        row("底部栏定制", "长按拖动调整顺序") {
            startActivity(Intent(this, BrowserBottomBarActivity::class.java))
        }

        section(MEDIA, "媒体与视频")
        switchRow("视频增强", "全屏铺满、记住倍速、自动重设播放速率", BrowserStore.videoEnhance) {
            BrowserStore.videoEnhance = it
        }
        row("默认倍速", BrowserMedia.speedLabel(BrowserStore.videoSpeed)) {
            val labels = BrowserMedia.speeds.map { BrowserMedia.speedLabel(it) }.toTypedArray()
            val index = BrowserMedia.speeds.indexOfFirst { it == BrowserStore.videoSpeed }
            MaterialAlertDialogBuilder(this)
                .setTitle("默认倍速")
                .setSingleChoiceItems(labels, if (index < 0) 2 else index) { dialog, which ->
                    BrowserStore.videoSpeed = BrowserMedia.speeds[which]
                    render()
                    dialog.dismiss()
                }
                .show()
        }
        switchRow("全屏视频自动横屏", "网页全屏播放时自动转到横屏，退出恢复", BrowserStore.fullscreenLandscape) {
            BrowserStore.fullscreenLandscape = it
        }
        row("小窗播放", "在网页菜单里使用，需要系统支持画中画") {
            MaterialAlertDialogBuilder(this)
                .setTitle("小窗播放")
                .setMessage("打开视频页面后，点右下角菜单 → 小窗播放，正在播放的视频会缩成悬浮窗。部分系统需要先在系统设置里允许本应用显示在其他应用上层。")
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
        row("屏幕方向", arrayOf("跟随系统", "锁定竖屏", "锁定横屏", "自动旋转")[BrowserStore.orientation.coerceIn(0, 3)]) {
            MaterialAlertDialogBuilder(this)
                .setTitle("屏幕方向")
                .setSingleChoiceItems(arrayOf("跟随系统", "锁定竖屏", "锁定横屏", "自动旋转"), BrowserStore.orientation) { dialog, which ->
                    BrowserStore.orientation = which
                    render()
                    dialog.dismiss()
                }
                .show()
        }

        section(PRO, "功能开关")
        switchRow("用户脚本", "关闭后所有脚本停止注入，脚本本身不会被删除", BrowserStore.scriptMaster) {
            BrowserStore.scriptMaster = it
        }
        switchRow("资源嗅探", "关闭后不再记录页面里的图片、音视频地址", BrowserStore.sniffEnabled) {
            BrowserStore.sniffEnabled = it
        }
        switchRow("控制台日志", "关闭后不再收集网页 console 与脚本错误", BrowserStore.consoleEnabled) {
            BrowserStore.consoleEnabled = it
        }

        section(ACCOUNT, "手势与操作")
        row("手势设置", BrowserGestureActivity.summary()) {
            startActivity(Intent(this, BrowserGestureActivity::class.java))
        }
        switchRow("边缘手势", "屏幕边缘滑动触发返回、前进等动作", BrowserStore.gestureEnabled) {
            BrowserStore.gestureEnabled = it
        }
        row("外观与动效", "主题色、圆角、玻璃透明度、波粒背景、动画") {
            startActivity(Intent(this, BrowserAppearanceActivity::class.java))
        }
        row("隐私看板", "看这个站点带了哪些第三方、占了多少存储") {
            startActivity(Intent(this, BrowserPrivacyActivity::class.java))
        }

        section(ACCOUNT, "无障碍与语言")
        row("无障碍设置", "默认缩放、预览、简化视图") {
            startActivity(Intent(this, BrowserA11yActivity::class.java))
        }
        row("字体缩放", BrowserStore.a11yFontScale.toString() + "%") { showFontScale() }
        switchRow("高对比度", "提升网页文字与背景对比", BrowserStore.a11yHighContrast) {
            BrowserStore.a11yHighContrast = it
        }
        switchRow("粗体文字", "网页文字加粗显示", BrowserStore.a11yBoldText) {
            BrowserStore.a11yBoldText = it
        }
        switchRow("减少动画", "关闭网页动画与平滑滚动", BrowserStore.a11yReduceMotion) {
            BrowserStore.a11yReduceMotion = it
        }
        switchRow("网站通知", "允许网页下载完成等通知", BrowserStore.siteNotify) {
            BrowserStore.siteNotify = it
        }
        row("语言", languageText()) { showLanguage() }

        section(ACCOUNT, getString(R.string.nobody_browser_section_about))
        row("关于浏览器", null) {
            startActivity(Intent(this, BrowserAboutActivity::class.java))
        }
        val hint = TextView(this)
        hint.text = getString(R.string.nobody_browser_settings_footer)
        hint.setTextColor(NbPalette.textSecondary(this))
        hint.textSize = 12f
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.topMargin = dp(8)
        box.addView(hint, params)
    }

    private fun pickPreviewLimit() {
        val values = arrayOf(16, 32, 64, 128, 256, 512)
        val labels = values.map { it.toString() + " MB" }.toTypedArray()
        val current = values.indexOf(BrowserStore.previewLimitMb).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle("预览缓存上限")
            .setSingleChoiceItems(labels, current) { dialog, which ->
                BrowserStore.previewLimitMb = values[which]
                dialog.dismiss()
                render()
            }
            .show()
    }

    private fun savePathDesc(): String {
        val picked = BrowserSaveDir.describe(this)
        return if (BrowserStore.askSavePath && picked.isNotBlank()) {
            "下载完成后复制到 $picked"
        } else {
            getString(R.string.nobody_browser_ask_save_path_desc)
        }
    }

    private fun languageText(): String = when (BrowserStore.language) {
        "zh" -> "简体中文"
        "en" -> "English"
        else -> "跟随系统"
    }

    private fun showLanguage() {
        val labels = arrayOf("跟随系统", "简体中文", "English")
        val codes = arrayOf("system", "zh", "en")
        val current = codes.indexOf(BrowserStore.language).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle("语言")
            .setSingleChoiceItems(labels, current) { dialog, which ->
                BrowserStore.language = codes[which]
                dialog.dismiss()
                applyLanguage()
            }
            .show()
    }

    private fun applyLanguage() {
        io.nekohasekai.sagernet.nobody.NbLocale.applyNow()
        recreate()
    }

    private fun showFontScale() {
        val seek = android.widget.SeekBar(this)
        seek.max = 130
        seek.progress = BrowserStore.a11yFontScale - 70
        val label = TextView(this)
        label.text = BrowserStore.a11yFontScale.toString() + "%"
        label.setTextColor(NbPalette.textSecondary(this))
        val wrapper = LinearLayout(this)
        wrapper.orientation = LinearLayout.VERTICAL
        wrapper.setPadding(dp(24), dp(12), dp(24), 0)
        wrapper.addView(label)
        wrapper.addView(seek)
        seek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                label.text = (70 + progress).toString() + "%"
            }
            override fun onStartTrackingTouch(bar: android.widget.SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: android.widget.SeekBar?) = Unit
        })
        MaterialAlertDialogBuilder(this)
            .setTitle("字体缩放")
            .setView(wrapper)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("保存") { _, _ ->
                BrowserStore.a11yFontScale = 70 + seek.progress
                render()
            }
            .show()
    }

    private fun sslText(): String {
        val keys = BrowserStore.sslTypes.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val labels = keys.map {
            when (it) {
                "untrusted" -> "证书不受信任"
                "date" -> "证书日期无效"
                "expired" -> "证书已过期"
                "hostname" -> "证书域名不匹配"
                "notyet" -> "证书尚未生效"
                else -> "证书无效"
            }
        }
        return if (labels.isEmpty()) "未选择" else labels.joinToString("、")
    }

    private fun confirmSsl(checked: Boolean) {
        if (!checked) {
            BrowserStore.ignoreSsl = false
            render()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("忽略 SSL 证书警告")
            .setMessage(
                "SSL 证书用于验证网站身份和加密连接。一旦忽略 SSL 警告，与网站的连接可能不安全，" +
                    "传输的数据可能被人窃取，伪造证书的人可以打开它。"
            )
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                BrowserStore.ignoreSsl = false
                render()
            }
            .setPositiveButton("确定") { _, _ ->
                BrowserStore.ignoreSsl = true
                render()
            }
            .show()
    }

    private fun showSslTypes() {
        val keys = arrayOf("untrusted", "date", "expired", "hostname", "notyet", "invalid")
        val labels = arrayOf("证书不受信任", "证书日期无效", "证书已过期", "证书域名与网站域名不匹配", "证书尚未生效", "证书无效")
        val current = BrowserStore.sslTypes.split(",").map { it.trim() }.toMutableList()
        val checked = BooleanArray(keys.size) { current.contains(keys[it]) }
        MaterialAlertDialogBuilder(this)
            .setTitle("忽略 SSL 证书警告")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("确定") { _, _ ->
                val picked = keys.filterIndexed { index, _ -> checked[index] }
                BrowserStore.sslTypes = picked.joinToString(",")
                render()
            }
            .show()
    }

    private fun showZoomPick() {
        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(48, 32, 48, 8)
        val label = TextView(this)
        label.text = getString(R.string.nobody_browser_zoom_current, BrowserStore.zoomPercent)
        label.setTextColor(NbPalette.textSecondary(this))
        container.addView(label)
        val seek = android.widget.SeekBar(this)
        seek.max = 150
        seek.progress = BrowserStore.zoomPercent - 50
        container.addView(seek)
        seek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                label.text = getString(R.string.nobody_browser_zoom_current, progress + 50)
            }

            override fun onStartTrackingTouch(bar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(bar: android.widget.SeekBar?) {}
        })
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_zoom)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                BrowserStore.zoomPercent = seek.progress + 50
                render()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun filter(query: String) {
        val q = query.trim()
        val container = binding.settingsContainer
        var shown = 0
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child === missRow) continue
            val tag = child.tag as? String
            if (tag == null) {
                child.visibility = if (q.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
            } else {
                val hit = q.isEmpty() || foldText(tag).contains(foldText(q))
                child.visibility = if (hit) android.view.View.VISIBLE else android.view.View.GONE
                if (hit && !q.isEmpty()) shown++
            }
        }
        if (q.isEmpty()) {
            missRow?.visibility = android.view.View.GONE
            return
        }
        val row = missRow
        if (row == null) {
            if (shown == 0) NbUi.toast(this, "本页没有「" + q + "」，试试顶部的全站搜索")
            return
        }
        row.text = "本页没有「" + q + "」 · 点这里在全站搜索并直达"
        row.visibility = if (shown == 0) android.view.View.VISIBLE else android.view.View.GONE
    }

    private fun rowTag(title: String, subtitle: String?, value: String?): String {
        val parts = ArrayList<String>()
        parts.add(title)
        if (!subtitle.isNullOrBlank()) parts.add(subtitle)
        if (!value.isNullOrBlank()) parts.add(value)
        return parts.joinToString(" | ")
    }

    private fun foldText(text: String): String =
        text.lowercase().replace(Regex("[\\s·:：,，。.、/|_\\-（）()\\[\\]【】]"), "")

    private fun afterRender() {
        ensureMissRow()
        val word = pendingFocus
        if (word.isNotBlank()) {
            NbFocus.apply(this, binding.settingsContainer, binding.settingsScroll, word, !focusNotified)
            focusNotified = true
        }
        runCatching {
            BrowserSearchIndex.register(pageLabel(), this::class.java, group.ifBlank { null })
            val texts = ArrayList<String>()
            val container = binding.settingsContainer
            for (i in 0 until container.childCount) {
                val tag = container.getChildAt(i).tag as? String
                if (!tag.isNullOrBlank()) texts.add(tag)
            }
            BrowserSearchIndex.record(pageLabel(), texts)
        }
    }

    private fun pageLabel(): String {
        if (group.isBlank()) return "浏览器设置"
        return "浏览器设置 · " + groupTitle(group)
    }

    private fun groupTitle(key: String): String = when (key) {
        GENERAL -> "通用"
        PRIVACY -> "隐私与安全"
        MEDIA -> "下载与媒体"
        PRO -> "高级"
        SCRIPT -> "脚本与定制"
        ACCOUNT -> "账号与关于"
        else -> "通用"
    }

    private fun ensureMissRow() {
        if (missRow != null) return
        val view = TextView(this)
        view.textSize = 13f
        view.setTextColor(NbPalette.accent(this))
        view.setPadding(dp(14), dp(14), dp(14), dp(14))
        view.gravity = Gravity.CENTER
        view.visibility = android.view.View.GONE
        view.setOnClickListener {
            val query = binding.settingsSearch.text?.toString().orEmpty().trim()
            if (query.isNotEmpty()) BrowserSearchIndex.showHits(this, query)
        }
        binding.settingsContainer.addView(view)
        missRow = view
    }

    private fun cacheText(): String {
        val dir = cacheDir
        var size = 0L
        runCatching {
            dir.walkTopDown().forEach { file -> if (file.isFile) size += file.length() }
        }
        return BrowserSiteData.format(size)
    }


    private fun pullZoneLabel(): String = when (BrowserStore.pullRefreshZone) {
        0 -> "整个屏幕（旧行为）"
        120 -> "顶部 120dp"
        320 -> "顶部 320dp"
        else -> "顶部 200dp"
    }

    private fun pickPullZone() {
        val values = listOf(120, 200, 320, 0)
        val choices = listOf(
            NbSheet.Choice("顶部 120dp", "最严，只有贴着页面最顶上一小段下拉才刷新"),
            NbSheet.Choice("顶部 200dp", "推荐。约两指高，够得着又不会和页面拖动打架"),
            NbSheet.Choice("顶部 320dp", "宽松，屏幕上方三分之一都可以下拉刷新"),
            NbSheet.Choice("整个屏幕", "旧行为，任意位置都能下拉刷新，容易误触"),
        )
        val current = values.indexOf(BrowserStore.pullRefreshZone).let { if (it < 0) 1 else it }
        NbSheet.showChoice(this, "下拉刷新触发区域", "决定从多高开始下拉才算刷新", choices, current) { index ->
            BrowserStore.pullRefreshZone = values[index]
            render()
        }
    }

    private fun downloaderLabel(): String = when (BrowserStore.downloaderKind) {
        BrowserStore.DOWNLOAD_BUILTIN -> "内建下载器"
        BrowserStore.DOWNLOAD_EXTERNAL -> "外部下载器"
        else -> "系统下载器"
    }

    private fun pickDownloader() {
        val choices = listOf(
            NbSheet.Choice("内建下载器", "多线程分片下载，支持限速、排队与失败重试"),
            NbSheet.Choice("系统下载器", "交给 Android 系统下载，通知栏显示进度"),
            NbSheet.Choice("外部下载器", "由已安装的下载应用接管，例如 ADM、迅雷"),
        )
        NbSheet.showChoice(this, "下载方式", "新建下载任务时默认使用的方式", choices, BrowserStore.downloaderKind.coerceIn(0, 2)) { index ->
            BrowserStore.downloaderKind = index
            render()
        }
    }

    private fun limitLabel(): String {
        val limit = BrowserStore.downloadLimitKbps
        return if (limit <= 0) "不限速" else limit.toString() + " KB/s"
    }

    private fun doneActionLabel(): String = when (BrowserStore.downloadDoneAction) {
        1 -> "完成后自动打开"
        2 -> "完成后加入稍后读"
        else -> "完成后只通知"
    }

    private fun videoModeDesc(): String =
        if (BrowserStore.videoMode == 0) {
            "网页中的视频直接在页面里播放，全屏与画中画均在浏览器内完成"
        } else {
            "网页中的视频交给本机播放器打开，可投屏与硬件解码"
        }

    private fun pickVideoMode() {
        val choices = listOf(
            NbSheet.Choice("浏览器内核内播放", "推荐。视频在页面内直接播放，支持全屏与悬浮窗，不离开浏览器"),
            NbSheet.Choice("本机外置播放器", "把视频地址交给本机播放器，适合需要投屏、硬解或内核解码不了的格式"),
        )
        NbSheet.showChoice(this, "网页视频播放方式", "决定网页视频默认在哪里播放", choices, BrowserStore.videoMode) { index ->
            BrowserStore.videoMode = index
            render()
        }
    }

    private fun pickConcurrent() {
        NbSheet.showNumber(
            this,
            "同时下载任务数",
            "同时进行的下载任务上限，超出后自动排队；数值越大越占带宽",
            BrowserStore.downloadConcurrent,
            1,
            16,
            " 个",
            listOf(1, 2, 3, 4, 6, 8),
        ) { value ->
            BrowserStore.downloadConcurrent = value
            render()
        }
    }

    private fun pickLimit() {
        NbSheet.showNumber(
            this,
            "下载限速",
            "单位 KB/s，填 0 表示不限速；限速对全部内建下载任务生效",
            BrowserStore.downloadLimitKbps,
            0,
            51200,
            " KB/s",
            listOf(0, 256, 512, 1024, 4096, 8192),
        ) { value ->
            BrowserStore.downloadLimitKbps = value
            render()
        }
    }

    private fun pickDoneAction() {
        val choices = listOf(
            NbSheet.Choice("完成后仅通知", "保持通知栏提示，不打断当前操作"),
            NbSheet.Choice("完成后自动打开", "下载结束立即用系统默认应用打开文件"),
            NbSheet.Choice("完成后加入稍后读", "把文件链接加入稍后读列表，稍后再处理"),
        )
        NbSheet.showChoice(this, "下载完成后动作", "批量下载时建议选择仅通知", choices, BrowserStore.downloadDoneAction) { index ->
            BrowserStore.downloadDoneAction = index
            render()
        }
    }

    private fun pickRetry() {
        NbSheet.showNumber(
            this,
            "失败自动重试",
            "下载失败后自动重试的次数，每次重试间隔递增",
            BrowserStore.downloadAutoRetry,
            0,
            9,
            " 次",
            listOf(0, 1, 2, 3, 5),
        ) { value ->
            BrowserStore.downloadAutoRetry = value
            render()
        }
    }

    private fun mixedContentLabel(): String = when (BrowserStore.mixedContent) {
        1 -> "全部阻止"
        2 -> "全部允许"
        else -> "兼容模式"
    }

    private fun pickMixedContent() {
        val values = arrayOf("兼容模式（推荐）", "全部阻止", "全部允许")
        MaterialAlertDialogBuilder(this)
            .setTitle("混合内容策略")
            .setSingleChoiceItems(values, BrowserStore.mixedContent) { dialog, which ->
                BrowserStore.mixedContent = which
                dialog.dismiss()
                render()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun pickThreads() {
        NbSheet.showNumber(
            this,
            "内建分片线程数",
            "单个文件拆成几段并行下载；服务器不支持分段时自动回退为单线程",
            BrowserStore.downloadThreads,
            1,
            32,
            " 线程",
            listOf(1, 4, 8, 12, 16, 24),
        ) { value ->
            BrowserStore.downloadThreads = value
            render()
        }
    }

    private fun pickDownloaderApp() {
        val apps = BrowserApps.downloaders(this)
        if (apps.isEmpty()) {
            NbUi.toast(this, "没检测到能接下载的应用，可以手动填包名")
            pickExternalPackage()
            return
        }
        val labels = ArrayList<String>()
        labels.add("每次弹出选择")
        labels.add("内建下载器（多线程）")
        apps.forEach { labels.add(it.label + if (it.system) " · 系统" else "") }
        MaterialAlertDialogBuilder(this)
            .setTitle("选择外部下载器（已检测 " + apps.size + " 个）")
            .setItems(labels.toTypedArray()) { dialog, which ->
                when (which) {
                    0 -> {
                        BrowserStore.downloadExternalPkg = ""
                        NbUi.toast(this, "下载时每次都会弹应用选择")
                    }
                    1 -> {
                        BrowserStore.downloaderKind = BrowserStore.DOWNLOAD_BUILTIN
                        NbUi.toast(this, "改用内建下载器")
                    }
                    else -> {
                        val app = apps[which - 2]
                        BrowserStore.downloadExternalPkg = app.pkg
                        BrowserStore.downloaderKind = BrowserStore.DOWNLOAD_EXTERNAL
                        NbUi.toast(this, "下载交给 " + app.label)
                    }
                }
                dialog.dismiss()
                render()
            }
            .setNeutralButton("手动填包名") { _, _ -> pickExternalPackage() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun pickPlayerApp() {
        val apps = BrowserApps.players(this)
        if (apps.isEmpty()) {
            NbUi.toast(this, "没检测到视频播放器，先装一个再回来选")
            return
        }
        val labels = ArrayList<String>()
        labels.add("跟随系统分享")
        apps.forEach { labels.add(it.label + if (it.system) " · 系统" else "") }
        val current = apps.indexOfFirst { it.pkg == BrowserStore.externalPlayerPkg }
        MaterialAlertDialogBuilder(this)
            .setTitle("选择外置视频播放器（已检测 " + apps.size + " 个）")
            .setSingleChoiceItems(labels.toTypedArray(), current + 1) { dialog, which ->
                if (which == 0) {
                    BrowserStore.externalPlayerPkg = ""
                    NbUi.toast(this, "跟随时系统分享打开")
                } else {
                    val app = apps[which - 1]
                    BrowserStore.externalPlayerPkg = app.pkg
                    NbUi.toast(this, "视频交给 " + app.label)
                }
                dialog.dismiss()
                render()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun pickExternalPackage() {
        val input = EditText(this)
        input.hint = "com.example.downloader"
        input.setText(BrowserStore.downloadExternalPkg)
        input.inputType = InputType.TYPE_TEXT_VARIATION_URI
        MaterialAlertDialogBuilder(this)
            .setTitle("外部下载器包名")
            .setMessage("填写要接管的 App 包名，留空则每次弹出应用选择。")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                BrowserStore.downloadExternalPkg = input.text.toString()
                render()
            }
            .show()
    }

    private fun dp(value: Int): Int = NbB.dp(this, value)

    private fun uaExceptionHosts(): List<String> =
        SiteOptions.hosts(this).filter { SiteOptions.ua(this, it).isNotBlank() }

    private fun uaExceptionCount(): Int = uaExceptionHosts().size

    private fun showUaExceptions() {
        val hosts = uaExceptionHosts()
        val labels = hosts.map { host -> host + "  ·  " + SiteOptions.ua(this, host).take(32) }.toTypedArray()
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("浏览器标识例外网站")
            .setNeutralButton("添加例外") { _, _ -> addUaException() }
            .setNegativeButton(android.R.string.cancel, null)
        if (labels.isEmpty()) {
            builder.setMessage("还没有例外网站。添加后，该站点会用你指定的标识打开，其它站点不受影响。")
        } else {
            builder.setItems(labels) { _, which ->
                val host = hosts[which]
                MaterialAlertDialogBuilder(this)
                    .setTitle(host)
                    .setMessage("当前标识：\n" + SiteOptions.ua(this, host))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton("删除例外") { _, _ ->
                        SiteOptions.setUa(this, host, "")
                        render()
                        NbUi.toast(this, "已删除")
                    }
                    .show()
            }
        }
        builder.show()
    }

    private fun addUaException() {
        val input = EditText(this)
        input.hint = "example.com"
        input.inputType = InputType.TYPE_TEXT_VARIATION_URI
        input.setTextColor(NbPalette.textPrimary(this))
        input.setHintTextColor(NbPalette.textSecondary(this))
        MaterialAlertDialogBuilder(this)
            .setTitle("添加例外网站")
            .setMessage("填域名，不用带 http:// 和路径。")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("下一步") { _, _ ->
                val host = input.text.toString().trim()
                    .removePrefix("http://").removePrefix("https://").substringBefore('/').lowercase()
                if (host.isBlank()) {
                    NbUi.toast(this, "域名不能为空")
                    return@setPositiveButton
                }
                pickUaForHost(host)
            }
            .show()
    }

    private fun pickUaForHost(host: String) {
        val names = BrowserDefaults.ua.map { it.name }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(host + " 用哪个标识")
            .setItems(names) { _, which ->
                SiteOptions.setUa(this, host, BrowserDefaults.ua[which].ua)
                render()
                NbUi.toast(this, "已添加例外，刷新该站点生效")
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun currentUaName(): String {
        if (BrowserStore.uaCustom.isNotBlank()) return getString(R.string.nobody_browser_ua_custom_value)
        return BrowserDefaults.ua.firstOrNull { it.id == BrowserStore.uaId }?.name ?: "Android"
    }

    private var active = true

    private fun section(key: String, title: String) {
        active = group.isBlank() || group == key
        if (!active) return
        val view = TextView(this)
        view.text = title
        view.setTextColor(NbPalette.accent(this))
        view.textSize = 12f
        view.letterSpacing = 0.08f
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.topMargin = dp(18)
        params.bottomMargin = dp(4)
        binding.settingsContainer.addView(view, params)
    }

    private fun row(title: String, subtitle: String?, value: String?, onClick: () -> Unit) {
        if (!active) return
        val root = LinearLayout(this)
        root.orientation = LinearLayout.HORIZONTAL
        root.gravity = Gravity.CENTER_VERTICAL
        root.setPadding(dp(14), dp(12), dp(14), dp(12))
        root.background = getDrawable(R.drawable.bg_nobody_row)
        val text = LinearLayout(this)
        text.orientation = LinearLayout.VERTICAL
        val name = TextView(this)
        name.text = title
        name.setTextColor(NbPalette.textPrimary(this))
        name.textSize = 15f
        text.addView(name)
        if (!subtitle.isNullOrBlank()) {
            val sub = TextView(this)
            sub.text = subtitle
            sub.setTextColor(NbPalette.textSecondary(this))
            sub.textSize = 12f
            text.addView(sub)
        }
        root.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (!value.isNullOrBlank()) {
            val badge = TextView(this)
            badge.text = value
            badge.setTextColor(NbPalette.accent(this))
            badge.textSize = 12.5f
            badge.maxLines = 1
            badge.setPadding(dp(6), 0, dp(2), 0)
            root.addView(badge)
        }
        root.setOnClickListener { onClick() }
        root.tag = rowTag(title, subtitle, value)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.topMargin = dp(8)
        binding.settingsContainer.addView(root, params)
    }

    private fun row(title: String, subtitle: String?, onClick: () -> Unit) {
        if (!active) return
        val root = LinearLayout(this)
        root.orientation = LinearLayout.HORIZONTAL
        root.gravity = Gravity.CENTER_VERTICAL
        root.setPadding(dp(14), dp(12), dp(14), dp(12))
        root.background = getDrawable(R.drawable.bg_nobody_row)
        val text = LinearLayout(this)
        text.orientation = LinearLayout.VERTICAL
        val name = TextView(this)
        name.text = title
        name.setTextColor(NbPalette.textPrimary(this))
        name.textSize = 15f
        text.addView(name)
        if (!subtitle.isNullOrBlank()) {
            val sub = TextView(this)
            sub.text = subtitle
            sub.setTextColor(NbPalette.textSecondary(this))
            sub.textSize = 12f
            text.addView(sub)
        }
        root.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.setOnClickListener { onClick() }
        root.tag = rowTag(title, subtitle, value)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.topMargin = dp(8)
        binding.settingsContainer.addView(root, params)
    }

    private fun switchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
        if (!active) return
        val root = LinearLayout(this)
        root.orientation = LinearLayout.HORIZONTAL
        root.gravity = Gravity.CENTER_VERTICAL
        root.setPadding(dp(14), dp(10), dp(10), dp(10))
        root.background = getDrawable(R.drawable.bg_nobody_row)
        val text = LinearLayout(this)
        text.orientation = LinearLayout.VERTICAL
        val name = TextView(this)
        name.text = title
        name.setTextColor(NbPalette.textPrimary(this))
        name.textSize = 15f
        text.addView(name)
        if (!subtitle.isNullOrBlank()) {
            val sub = TextView(this)
            sub.text = subtitle
            sub.setTextColor(NbPalette.textSecondary(this))
            sub.textSize = 12f
            text.addView(sub)
        }
        root.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val switch = SwitchMaterial(this)
        switch.isChecked = checked
        switch.setOnCheckedChangeListener { _, value -> onChange(value) }
        root.addView(switch)
        root.tag = rowTag(title, subtitle, null)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.topMargin = dp(8)
        binding.settingsContainer.addView(root, params)
    }

    private fun showAiWebUrl() {
        val box = android.widget.EditText(this)
        box.setText(BrowserStore.aiWebUrl)
        box.setSingleLine(true)
        box.setPadding(NbB.dp(this, 16), NbB.dp(this, 12), NbB.dp(this, 16), NbB.dp(this, 12))
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("内置站点地址")
            .setMessage("填一个能直接对话的 AI 网页地址")
            .setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val text = box.text.toString().trim()
                if (text.isBlank()) return@setPositiveButton
                BrowserStore.aiWebUrl = if (text.startsWith("http")) text else "https://" + text
                render()
            }
            .show()
    }

    private fun showEngines() {
        val engines = BrowserStore.engines()
        val names = engines.map { if (it.builtIn) it.name else it.name + "（自定义）" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_engine_manage)
            .setItems(names) { _, which ->
                val engine = engines[which]
                MaterialAlertDialogBuilder(this)
                    .setTitle(engine.name)
                    .setItems(arrayOf(getString(R.string.nobody_browser_engine_use), getString(R.string.nobody_browser_engine_edit))) { _, pick ->
                        if (pick == 0) {
                            BrowserStore.currentEngineId = engine.id
                            render()
                        } else {
                            editEngine(engine)
                        }
                    }
                    .show()
            }
            .setNeutralButton(R.string.nobody_browser_engine_add) { _, _ -> editEngine(null) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun editEngine(existing: SearchEngine?) {
        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(dp(20), dp(8), dp(20), 0)
        val name = EditText(this)
        name.hint = getString(R.string.nobody_browser_engine_name)
        name.inputType = InputType.TYPE_CLASS_TEXT
        name.setText(existing?.name ?: "")
        container.addView(name)
        val template = EditText(this)
        template.hint = getString(R.string.nobody_browser_engine_template)
        template.inputType = InputType.TYPE_TEXT_VARIATION_URI
        template.setText(existing?.template ?: "")
        container.addView(template)
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) R.string.nobody_browser_engine_add else R.string.nobody_browser_engine_edit)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val n = name.text.toString().trim()
                val t = template.text.toString().trim()
                if (existing == null) {
                    if (BrowserStore.addEngine(n, t) == null) {
                        NbUi.toast(this, getString(R.string.nobody_browser_engine_invalid))
                    }
                } else if (n.isNotEmpty() && t.contains("%s")) {
                    BrowserStore.updateEngine(existing.copy(name = n, template = t))
                } else {
                    NbUi.toast(this, getString(R.string.nobody_browser_engine_invalid))
                }
                render()
            }
        if (existing != null && !existing.builtIn) {
            builder.setNeutralButton(R.string.nobody_browser_delete) { _, _ ->
                BrowserStore.removeEngine(existing.id)
                render()
            }
        }
        builder.show()
    }

    private fun showUaPicker() {
        val names = BrowserDefaults.ua.map { it.name }.toMutableList()
        names.add(getString(R.string.nobody_browser_ua_custom))
        val current = BrowserDefaults.ua.indexOfFirst { it.id == BrowserStore.uaId }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_identify)
            .setSingleChoiceItems(names.toTypedArray(), if (BrowserStore.uaCustom.isNotBlank()) names.size - 1 else current) { dialog, which ->
                dialog.dismiss()
                if (which >= BrowserDefaults.ua.size) {
                    showCustomUa()
                } else {
                    BrowserStore.uaId = BrowserDefaults.ua[which].id
                    BrowserStore.uaCustom = ""
                    render()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showCustomUa() {
        val input = EditText(this)
        input.setText(BrowserStore.uaCustom)
        input.hint = BrowserDefaults.FALLBACK_UA
        input.inputType = InputType.TYPE_CLASS_TEXT
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_ua_custom)
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                BrowserStore.uaCustom = input.text.toString().trim()
                render()
            }
            .show()
    }

    private fun showClear() {
        val labels = arrayOf(
            getString(R.string.nobody_browser_clear_10m),
            getString(R.string.nobody_browser_clear_30m),
            getString(R.string.nobody_browser_clear_1h),
            getString(R.string.nobody_browser_clear_1d),
            getString(R.string.nobody_browser_clear_all),
        )
        val spans = longArrayOf(10 * 60_000L, 30 * 60_000L, 60 * 60_000L, 24 * 60 * 60_000L, -1L)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_clear_title)
            .setMessage(R.string.nobody_browser_clear_message)
            .setItems(labels) { _, which ->
                val span = spans[which]
                if (span < 0) {
                    BrowserStore.saveHistory(emptyList())
                } else {
                    BrowserStore.clearHistoryBefore(System.currentTimeMillis() - span)
                }
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
                WebView(this).apply {
                    clearCache(true)
                    clearFormData()
                    clearHistory()
                    destroy()
                }
                NbUi.toast(this, getString(R.string.nobody_browser_cleared))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showSiteData() {
        val hosts = BrowserStore.history()
            .map { BrowserIcons.host(it.url) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(200)
        if (hosts.isEmpty()) {
            NbUi.toast(this, getString(R.string.nobody_browser_site_data_empty))
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_site_data)
            .setItems(hosts.toTypedArray()) { _, which ->
                clearSite(hosts[which])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun clearSite(host: String) {
        runCatching {
            val manager = CookieManager.getInstance()
            val cookies = manager.getCookie("https://$host") ?: ""
            for (pair in cookies.split(";")) {
                val name = pair.substringBefore("=").trim()
                if (name.isEmpty()) continue
                manager.setCookie("https://$host", "$name=; Max-Age=0; Path=/")
            }
            manager.flush()
        }
        NbUi.toast(this, getString(R.string.nobody_browser_site_cleared, host))
    }

    private fun doImport(raw: String, merge: Boolean) {
        val ok = BrowserStore.importJson(raw, merge)
        NbUi.toast(
            this,
            getString(if (ok) R.string.nobody_browser_import_done else R.string.nobody_browser_import_failed)
        )
        render()
    }

    companion object {
        const val EXTRA_GROUP = "group"
        private const val GENERAL = "general"
        private const val PRIVACY = "privacy"
        private const val MEDIA = "media"
        private const val PRO = "pro"
        private const val SCRIPT = "script"
        private const val ACCOUNT = "account"
    }
}