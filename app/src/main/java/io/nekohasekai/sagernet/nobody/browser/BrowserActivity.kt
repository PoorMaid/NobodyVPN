package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.SearchEngine
import io.nekohasekai.sagernet.nobody.data.QuickItem
import io.nekohasekai.sagernet.nobody.data.BrowserDefaults
import io.nekohasekai.sagernet.nobody.data.BrowserFs
import io.nekohasekai.sagernet.nobody.data.BrowserStore
import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Bitmap
import android.speech.tts.TextToSpeech
import java.util.Locale
import android.graphics.Canvas
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.recyclerview.widget.GridLayoutManager
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserBinding
import io.nekohasekai.sagernet.nobody.NbGestureActions
import io.nekohasekai.sagernet.nobody.NbGestureEngine
import io.nekohasekai.sagernet.nobody.NbGestureHost
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import io.nekohasekai.sagernet.nobody.core.NbErr

class BrowserActivity : ThemedActivity(), NbGestureHost {

    internal lateinit var binding: ActivityNobodyBrowserBinding
    private lateinit var quickAdapter: QuickAdapter

    internal var currentTitle: String = ""

    private val tabs = ArrayList<String>()
    private var activeIndex = 0
    private var immersive = false
    private var gameMode = false
    private var tts: TextToSpeech? = null
    private var readerOn = false
    internal var incognito = false
    private var tabsBadge: TextView? = null

    private var lastHost: String = ""

    private val gestureEngine by lazy { NbGestureEngine(this) }

    private var renderCrashed = false
    private var sessionRandomUa: String = ""
    private var folderHandled = ""
    private val perm = io.nekohasekai.sagernet.nobody.NbPerm(this)
    private var orientationBeforeFullscreen: Int = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    private var fullscreenOverlay: android.widget.FrameLayout? = null

    private var addrFocusOpen = false
    private var darkSnapshot = false
    private val addrFocusDuration = 220L

    inner class SaveBridge {
        @android.webkit.JavascriptInterface
        fun save(host: String, username: String, password: String) {
            if (!BrowserStore.savePrompt || username.isBlank() || password.isBlank()) return
            NbUi.post {
                if (!NbUi.alive(this@BrowserActivity)) return@post
                if (PasswordStore.find(host)?.password == password) return@post
                MaterialAlertDialogBuilder(this@BrowserActivity)
                    .setTitle("保存账号？")
                    .setMessage(host + "\n" + username)
                    .setNegativeButton("不用", null)
                    .setPositiveButton("保存") { _, _ ->
                        PasswordStore.upsert(
                            Credential(java.util.UUID.randomUUID().toString(), host, username, password)
                        )
                        NbUi.toast(this@BrowserActivity, "已保存到密码管理")
                    }
                    .show()
            }
        }
    }

    private val filePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = fileChooserCallback
        fileChooserCallback = null
        if (callback == null) return@registerForActivityResult
        val data = result.data
        if (result.resultCode != RESULT_OK || data == null) {
            callback.onReceiveValue(null)
            return@registerForActivityResult
        }
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (index in 0 until clip.itemCount) {
                clip.getItemAt(index)?.uri?.let { uris.add(it) }
            }
        }
        data.data?.let { if (uris.isEmpty()) uris.add(it) }
        callback.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
    }

    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null

    private var imageCallback: ((Uri?) -> Unit)? = null

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val callback = imageCallback
        imageCallback = null
        callback?.invoke(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        io.nekohasekai.sagernet.nobody.NbInsets.applyCutoutSides(binding.topBar)
        darkSnapshot = NbPalette.isDark(this)
        setupToolbar()
        tintTopChrome()
        setupWebView()
        setupStartPage()
        applyHomeSkin()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (addrFocusOpen) {
                    closeAddrFocus()
                    return
                }
                goBack()
            }
        })
        renderBottomBar()
        binding.btnScan.setOnClickListener {
            startActivity(Intent(this, BrowserScanActivity::class.java))
        }
        binding.findClose.setOnClickListener { hideFind() }
        binding.findPrev.setOnClickListener { binding.web.findNext(false) }
        binding.findNext.setOnClickListener { binding.web.findNext(true) }
        binding.findInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_GO) {
                binding.web.findAllAsync(binding.findInput.text.toString())
                true
            } else {
                false
            }
        }
        applyOrientation()
        if (BrowserStore.screenProtect) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        BrowserEye.attach(this)
        if (BrowserStore.keepScreenOn) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyPrivacyOnStart()
        if (!io.nekohasekai.sagernet.nobody.core.NbPerm.notifyGranted(this)) {
            binding.root.postDelayed({
                if (!isFinishing && !isDestroyed) io.nekohasekai.sagernet.nobody.core.NbPerm.requestNotify(this)
            }, 900)
        }
        loadTabs()
        RuleEngine.ensureLoaded()
        RuleEngine.bootstrapIfNeeded()
        NbPrivacy.applyWebPolicy(binding.web)
        handleIntent(intent)
        restoreAfterCrash()
        if (intent.getBooleanExtra(EXTRA_EDIT_QUICK, false)) {
            loadHome()
            quickAdapter.editMode = true
            binding.btnEditQuick.text = getString(R.string.nobody_browser_quick_done)
        }
        BrowserLock.show(this) {
            if (!isFinishing) BrowserStartup.show(this)
        }
        runCatching { BrowserAutoBackup.schedule(this) }
    }

    private fun restoreAfterCrash() {
        val pending = BrowserStore.restoreUrl
        if (pending.isBlank()) return
        BrowserStore.restoreUrl = ""
        val current = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
        if (current.isNotBlank() && !current.startsWith("about:")) return
        binding.web.post {
            if (isFinishing) return@post
            binding.web.loadUrl(pending)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::binding.isInitialized) return
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            runCatching { binding.web.freeMemory() }
        }
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            runCatching { binding.web.clearCache(false) }
            AdBlockStats.flush()
        }
    }

    private fun renderBottomBar() {
        val bar = binding.bottomBar
        bar.removeAllViews()
        tabsBadge = null
        io.nekohasekai.sagernet.nobody.data.BrowserStore.ensureBottomQuick()
        val ids = BrowserStore.bottomItems.split(",").map { it.trim() }.filter { it.isNotBlank() }
            .ifEmpty { listOf("home", "tabs", "panel") }
        for (id in ids) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = android.view.Gravity.CENTER
            item.background = io.nekohasekai.sagernet.nobody.NbUi.borderless(this)
            val icon = android.widget.ImageView(this)
            val label = TextView(this)
            label.textSize = 10f
            label.setTextColor(NbPalette.textSecondary(this))
            label.gravity = android.view.Gravity.CENTER
            val iconSize = dp(22)
            when (id) {
                "home" -> {
                    icon.setImageResource(R.drawable.ic_baseline_home_24)
                    label.text = getString(R.string.nobody_browser_home)
                    item.setOnClickListener { loadHome() }
                }
                "tabs" -> {
                    icon.setImageResource(R.drawable.ic_baseline_layers_24)
                    label.text = if (NbPrivacy.isActive()) "隐私" else "标签"
                    item.setOnClickListener { startActivity(Intent(this, BrowserTabsActivity::class.java)) }
                    tabsBadge = label
                }
                "panel", "workbench", "quick" -> {
                    icon.setImageResource(R.drawable.ic_baseline_apps_24)
                    label.text = "工具"
                    item.setOnClickListener { showToolPanel() }
                }
                "menu" -> {
                    icon.setImageResource(R.drawable.ic_baseline_more_vert_24)
                    label.text = "菜单"
                    item.setOnClickListener { showMenu() }
                }
                "refresh" -> {
                    icon.setImageResource(R.drawable.ic_baseline_refresh_24)
                    label.text = "刷新"
                    item.setOnClickListener {
                        if (binding.startPage.visibility == View.VISIBLE) loadHome() else binding.web.reload()
                    }
                }
                "share" -> {
                    icon.setImageResource(R.drawable.ic_baseline_link_24)
                    label.text = "分享"
                    item.setOnClickListener { sharePage() }
                }
                "bookmark" -> {
                    val here = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
                    val marked = here.isNotBlank() && BrowserStore.bookmarks().any { it.url == here }
                    icon.setImageResource(if (marked) R.drawable.ic_nobody_star else R.drawable.ic_nobody_star_outline)
                    label.text = if (marked) "已收藏" else "收藏"
                    item.setOnClickListener { toggleFav() }
                }
                "find" -> {
                    icon.setImageResource(R.drawable.ic_baseline_manage_search_24)
                    label.text = "查找"
                    item.setOnClickListener { showFind() }
                }
                "settings" -> {
                    icon.setImageResource(R.drawable.ic_action_settings)
                    label.text = "设置"
                    item.setOnClickListener { startActivity(Intent(this, BrowserSettingsActivity::class.java)) }
                }
                "back" -> {
                    icon.setImageResource(R.drawable.baseline_arrow_back_24)
                    label.text = "后退"
                    item.setOnClickListener { goBack() }
                }
                "forward" -> {
                    icon.setImageResource(R.drawable.baseline_arrow_forward_24)
                    label.text = "前进"
                    item.setOnClickListener { if (binding.web.canGoForward()) binding.web.goForward() }
                }
                else -> continue
            }
            item.addView(icon, LinearLayout.LayoutParams(iconSize, iconSize))
            val labelParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            labelParams.topMargin = dp(2)
            item.addView(label, labelParams)
            bar.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
    }

    private fun applyPrivacyOnStart() {
        val fresh = NbPrivacy.claimFreshProcess()
        val last = BrowserStore.privacyLastActive
        val mode = BrowserStore.privacyExitMode
        if (fresh && last && mode >= 1) {
            BrowserStore.savePrivacyTabs(emptyList())
            BrowserStore.privacyActiveTab = 0
            NbPrivacy.clearData(binding.web)
            BrowserStore.privacyLastActive = false
        }
        val keep = last && mode == 0
        val resumed = last && mode >= 1 && !fresh
        val want = keep || resumed || BrowserStore.privacyDefaultOn
        if (!want) {
            NbPrivacy.applyWebPolicy(binding.web)
            updatePrivacyChrome()
            return
        }
        if (keep && NbPrivacy.hasPin() && !NbPrivacy.isUnlocked()) {
            binding.root.post {
                if (!isFinishing && !isDestroyed) promptPrivacyPin { enterPrivacySilently() }
            }
            return
        }
        enterPrivacySilently()
    }

    private fun applySiteMute(view: android.webkit.WebView, url: String?) {
        if (url.isNullOrBlank() || !url.startsWith("http")) return
        if (!TabStore.isMuted(url)) return
        view.evaluateJavascript(SITE_MUTE_JS, null)
    }

    private fun enterPrivateFromTabs() {
        if (NbPrivacy.isActive()) {
            loadHome()
            return
        }
        if (NbPrivacy.hasPin()) {
            promptPrivacyPin { enterPrivacySilently(); loadHome() }
        } else {
            enterPrivacySilently()
            loadHome()
        }
    }

    private fun enterPrivacySilently() {
        NbPrivacy.markActive(true)
        incognito = true
        NbPrivacy.applyWebPolicy(binding.web)
        updatePrivacyChrome()
    }

    private fun promptPrivacyPin(onOk: () -> Unit) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(6), dp(20), 0)
        val input = EditText(this)
        input.hint = "输入隐私访问密码"
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        input.setTextColor(NbPalette.textPrimary(this))
        input.setHintTextColor(NbPalette.subOn(this))
        box.addView(input)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("隐私浏览已锁定")
            .setMessage("上次的隐私标签页与数据已保留，验证密码后继续")
            .setView(box)
            .setCancelable(false)
            .setNegativeButton("清除并退出", null)
            .setPositiveButton("继续", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (NbPrivacy.verifyPin(input.text.toString())) {
                    NbPrivacy.markUnlocked()
                    dialog.dismiss()
                    onOk()
                } else {
                    NbUi.toast(this, "密码不正确")
                }
            }
            dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                BrowserStore.savePrivacyTabs(emptyList())
                BrowserStore.privacyActiveTab = 0
                NbPrivacy.clearData(binding.web)
                BrowserStore.privacyLastActive = false
                NbPrivacy.markActive(false)
                incognito = false
                dialog.dismiss()
                updatePrivacyChrome()
            }
        }
        runCatching { dialog.show() }
    }

    private fun setPrivacy(on: Boolean, notify: Boolean) {
        if (NbPrivacy.isActive() == on) {
            incognito = on
            updatePrivacyChrome()
            return
        }
        if (tabs.isNotEmpty()) TabStore.save(tabs, activeIndex)
        NbPrivacy.markActive(on)
        incognito = on
        tabs.clear()
        tabs.addAll(TabStore.load())
        activeIndex = TabStore.activeIndex(tabs.size)
        NbPrivacy.applyWebPolicy(binding.web)
        updatePrivacyChrome()
        renderBottomBar()
        val url = TabStore.urlOf(tabs.getOrNull(activeIndex).orEmpty())
        if (url == TabStore.TAB_HOME || url.isBlank()) loadHome() else binding.web.loadUrl(url)
        if (!on) {
            BrowserStore.privacyLastActive = false
            if (BrowserStore.privacyNoStore) NbPrivacy.clearData(binding.web)
        }
        if (notify) NbUi.toast(this, if (on) "隐私浏览已开启" else "隐私浏览已关闭")
    }

    private fun updatePrivacyChrome() {
        val on = NbPrivacy.isActive()
        val hint = if (on) "隐私浏览 · 输入网址" else getString(R.string.nobody_browser_addr_hint)
        runCatching {
            binding.addrInput.hint = hint
            binding.addrFocusInput.hint = hint
        }
        runCatching {
            val density = resources.displayMetrics.density
            binding.addrBox.background = if (on) {
                android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (NbPalette.isDark(this@BrowserActivity)) 0xFF1D242F.toInt() else 0xFFF2F5FA.toInt())
                    cornerRadius = 13 * density
                    setStroke((1.2f * density).toInt(), NbPalette.accent(this@BrowserActivity))
                }
            } else {
                androidx.core.content.ContextCompat.getDrawable(this@BrowserActivity, R.drawable.bg_nobody_field)
            }
        }
    }

    private fun loadTabs() {
        tabs.clear()
        tabs.addAll(TabStore.load())
        if (!BrowserStore.restoreSession && !NbPrivacy.isActive()) {
            tabs.clear()
            if (BrowserStore.tabZeroNew) tabs.add(TabStore.encode(TabStore.TAB_HOME, ""))
            activeIndex = 0
            loadHome()
            return
        }
        if (tabs.isEmpty()) {
            if (BrowserStore.tabZeroNew) tabs.add(TabStore.encode(TabStore.TAB_HOME, ""))
            activeIndex = 0
            loadHome()
            return
        }
        activeIndex = TabStore.activeIndex(tabs.size)
        val url = TabStore.urlOf(tabs[activeIndex])
        if (url == TabStore.TAB_HOME || url.isBlank()) {
            loadHome()
        } else {
            binding.web.loadUrl(url)
        }
    }

    private fun syncCurrentTab() {
        if (tabs.isEmpty() && BrowserStore.tabZeroNew) {
            tabs.add(TabStore.encode(TabStore.TAB_HOME, ""))
        }
        if (tabs.isEmpty()) {
            TabStore.save(tabs, 0)
            tabsBadge?.text = if (NbPrivacy.isActive()) "隐私 0" else "标签 0"
            return
        }
        if (activeIndex !in tabs.indices) activeIndex = 0
        val url = binding.web.url
        val real = if (url.isNullOrBlank() || binding.startPage.visibility == View.VISIBLE) {
            TabStore.TAB_HOME
        } else {
            url
        }
        tabs[activeIndex] = TabStore.encode(real, currentTitle, TabStore.groupOf(tabs[activeIndex]))
        TabStore.save(tabs, activeIndex)
        tabsBadge?.text = (if (NbPrivacy.isActive()) "隐私 " else "标签 ") + tabs.size
    }

    private fun openTabAt(index: Int) {
        if (index !in tabs.indices) return
        activeIndex = index
        TabStore.save(tabs, activeIndex)
        val url = TabStore.urlOf(tabs[index])
        if (url == TabStore.TAB_HOME || url.isBlank()) {
            loadHome()
        } else {
            binding.web.loadUrl(url)
        }
    }

    private fun newTab() {
        if (tabs.size >= MAX_LIVE_TABS) {
            NbUi.toast(this, "标签已经 " + tabs.size + " 个，先关掉几个再开，避免内存吃紧")
            return
        }
        syncCurrentTab()
        val group = TabStore.groupOf(tabs.getOrNull(activeIndex).orEmpty())
        tabs.add(TabStore.encode(TabStore.TAB_HOME, "", group))
        activeIndex = tabs.size - 1
        TabStore.save(tabs, activeIndex)
        loadHome()
    }

    private var reloadAnim: android.animation.ObjectAnimator? = null

    private fun spinReload(start: Boolean) {
        if (start) {
            if (reloadAnim?.isRunning == true) return
            val anim = android.animation.ObjectAnimator.ofFloat(binding.btnReload, "rotation", 0f, 360f)
            anim.duration = 700L
            anim.repeatCount = android.animation.ValueAnimator.INFINITE
            anim.interpolator = android.view.animation.LinearInterpolator()
            reloadAnim = anim
            anim.start()
        } else {
            reloadAnim?.cancel()
            reloadAnim = null
            binding.btnReload.rotation = 0f
        }
    }

    private fun syncFavIcon() {
        val url = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
        val saved = url.isNotBlank() && BrowserStore.bookmarks().any { it.url == url }
        binding.btnFav.setImageResource(if (saved) R.drawable.ic_nobody_star else R.drawable.ic_nobody_star_outline)
        val tint = if (saved) 0xFFFFC107.toInt() else NbPalette.textSecondary(this)
        binding.btnFav.imageTintList = android.content.res.ColorStateList.valueOf(tint)
    }

    private fun tintTopChrome() {
        runCatching {
            val main = android.content.res.ColorStateList.valueOf(NbPalette.textOn(this))
            val sub = android.content.res.ColorStateList.valueOf(NbPalette.subOn(this))
            binding.btnClose.imageTintList = main
            binding.btnBack.imageTintList = main
            binding.btnForward.imageTintList = main
            binding.btnReload.imageTintList = main
            binding.btnMenu.imageTintList = main
            binding.btnGo.imageTintList = main
            binding.addrExpand.imageTintList = android.content.res.ColorStateList.valueOf(NbPalette.accent(this))
            binding.btnSearch.imageTintList = sub
            binding.searchInput.setTextColor(NbPalette.textOn(this))
            binding.searchInput.setHintTextColor(NbPalette.subOn(this))
            binding.addrInput.setTextColor(NbPalette.textOn(this))
            binding.addrInput.setHintTextColor(NbPalette.subOn(this))
            binding.addrFocusInput.setTextColor(NbPalette.textOn(this))
            binding.addrFocusInput.setHintTextColor(NbPalette.subOn(this))
            syncFavIcon()
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        val wasDark = darkSnapshot
        super.onConfigurationChanged(newConfig)
        val nowDark = NbPalette.isDark(this)
        if (wasDark != nowDark) {
            runCatching { syncCurrentTab() }
            binding.root.post {
                runCatching {
                    if (NbUi.alive(this)) recreate()
                }
            }
            return
        }
        tintTopChrome()
    }

    private fun toggleFav() {
        val url = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
        if (url.isBlank() || url == "about:blank") {
            NbUi.toast(this, "当前没有网页")
            return
        }
        val hit = BrowserStore.bookmarks().firstOrNull { it.url == url }
        if (hit != null) {
            BrowserStore.deleteBookmarks(setOf(hit.id))
            NbUi.toast(this, "已取消收藏")
        } else {
            BrowserStore.addBookmark(currentTitle.ifBlank { url }, url)
            NbUi.toast(this, "已收藏，再点一次取消")
        }
        syncFavIcon()
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener { goBack() }
        binding.btnClose.setOnClickListener { finishBrowser() }
        binding.btnForward.setOnClickListener {
            if (binding.web.canGoForward()) binding.web.goForward()
        }
        binding.btnReload.setOnClickListener {
            val now = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
            if (binding.startPage.visibility == View.VISIBLE || now.isBlank() || now == "about:blank") {
                loadHome()
            } else {
                binding.web.reload()
                spinReload(true)
            }
        }
        binding.btnFav.setOnClickListener { toggleFav() }
        binding.btnGo.setOnClickListener { submitAddress() }
        binding.addrInput.setOnFocusChangeListener { _, _ -> updateGoButton() }
        binding.addrInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {
                updateGoButton()
            }

            override fun afterTextChanged(text: android.text.Editable?) = Unit
        })
        binding.btnMenu.setOnClickListener { showMenu() }
        binding.addrBox.setOnClickListener { openAddrFocus() }
        binding.addrBox.setOnLongClickListener {
            openAddrFocus()
            true
        }
        binding.addrExpand.setOnClickListener { openAddrFocus() }
        binding.addrInput.setOnClickListener { openAddrFocus() }
        binding.addrScrim.setOnClickListener { closeAddrFocus() }
        binding.addrFocusGo.setOnClickListener { submitFocusedAddress() }
        binding.addrFocusInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                submitFocusedAddress()
                true
            } else {
                false
            }
        }
        binding.addrInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                openInput(binding.addrInput.text.toString())
                true
            } else {
                false
            }
        }
        binding.btnEngine.setOnClickListener { showEnginePicker() }
        binding.btnSearch.setOnClickListener {
            openInput(binding.searchInput.text.toString())
        }
        binding.searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                openInput(binding.searchInput.text.toString())
                true
            } else {
                false
            }
        }
        binding.btnEditQuick.setOnClickListener {
            quickAdapter.editMode = !quickAdapter.editMode
            binding.btnEditQuick.text = getString(
                if (quickAdapter.editMode) R.string.nobody_browser_quick_done
                else R.string.nobody_browser_quick_edit
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val web = binding.web
        val settings = web.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadsImagesAutomatically = true
        settings.setSupportZoom(BrowserStore.forceZoom)
        settings.builtInZoomControls = BrowserStore.forceZoom
        settings.displayZoomControls = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.mediaPlaybackRequiresUserGesture = true
        settings.mixedContentMode = when (BrowserStore.mixedContent) {
            1 -> WebSettings.MIXED_CONTENT_NEVER_ALLOW
            2 -> WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            else -> WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        settings.userAgentString = currentUserAgent()
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.blockNetworkImage = BrowserStore.noImage
        settings.setSupportZoom(BrowserStore.forceZoom)
        settings.builtInZoomControls = BrowserStore.forceZoom
        settings.displayZoomControls = false
        settings.textZoom = 100
        if (BrowserStore.allowDebug) {
            WebView.setWebContentsDebuggingEnabled(true)
        }
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.safeBrowsingEnabled = true
            web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
        }
        applyDarkMode()
        applyBarPosition()
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, BrowserStore.thirdPartyCookie)

        web.addJavascriptInterface(SaveBridge(), "NBSave")
        web.addJavascriptInterface(DevBridge(), "NBDev")
        DevtoolsAgent.attach(web)
        BrowserAiTools.host = aiHost
        web.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            if (BrowserStore.sniffEnabled) BrowserSniff.record(url, mimeType)
            startDownload(url, userAgent, contentDisposition, mimeType)
        }
        web.setFindListener { activeMatchOrdinal, matchesCount, _ ->
            binding.findCount.text = if (matchesCount <= 0) "0/0" else "$activeMatchOrdinal/$matchesCount"
        }
        applyZoom(false)
        applyPullRefresh()
        binding.webRefresh.setOnRefreshListener {
            if (!binding.webRefresh.isEnabled) {
                binding.webRefresh.isRefreshing = false
                return@setOnRefreshListener
            }
            val now = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
            if (binding.startPage.visibility == View.VISIBLE || now.isBlank() || now == "about:blank") {
                binding.webRefresh.isRefreshing = false
                loadHome()
            } else {
                binding.web.reload()
            }
        }
        web.setOnScrollChangeListener { _, _, y, _, oldY ->
            if (!BrowserStore.hideToolbar || immersive) return@setOnScrollChangeListener
            if (y - oldY > 28 && y > 220) {
                binding.topBar.visibility = View.GONE
            } else if (oldY - y > 28) {
                binding.topBar.visibility = View.VISIBLE
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                handleRenderCrash()
                return true
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (request.isForMainFrame && guardAiNavigation(url.toString(), request)) return true
                val target = url.host.orEmpty()
                if (request.isForMainFrame && target.isNotBlank() && lastHost.isNotBlank() &&
                    target != lastHost && !SiteOptions.redirect(this@BrowserActivity, lastHost)
                ) {
                    NbUi.toast(this@BrowserActivity, "本站已禁止页面重定向")
                    return true
                }
                return handleUrl(url)
            }

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse? {
                val tapped = BrowserNetTap.intercept(request)
                if (tapped != null) return tapped
                if (request.isForMainFrame) return this@BrowserActivity.serveFromPreview(request)
                if (BrowserStore.devtoolsIntercept) {
                    DevtoolsStore.recordResource(
                        view,
                        request.method,
                        request.url.toString(),
                        request.requestHeaders?.get("Accept").orEmpty(),
                    )
                }
                if (!BrowserStore.adBlock) return null
                if (request.isForMainFrame) return null
                val url = request.url
                val host = url.host ?: return null
                if (!SiteOptions.adblock(this@BrowserActivity, host)) return null
                val pageHost = runCatching { android.net.Uri.parse(view.url.orEmpty()).host.orEmpty() }.getOrDefault("")
                if (sameSite(host, pageHost)) return null
                if (BrowserStore.sniffEnabled) BrowserSniff.record(request.url.toString(), null)
                if (BrowserAdBlock.shouldBlock(host, url.path ?: "")) {
                    AdBlockStats.hit(AdBlockStats.weightOf(request.url.toString()))
                    AdBlockStats.hitHost(host)
                    return WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
                }
                return null
            }

            override fun onReceivedError(
                view: WebView?,
                errorCode: Int,
                description: String?,
                failingUrl: String?,
            ) {
                super.onReceivedError(view, errorCode, description, failingUrl)
                if (view == null || failingUrl == null) return
                if (wwwRetried) return
                if (failingUrl != wwwRetryFrom || wwwRetryTo.isBlank()) return
                if (!BrowserUrl.shouldRetryWithWww(errorCode)) return
                wwwRetried = true
                val target = wwwRetryTo
                NbUi.post {
                    if (isFinishing || isDestroyed) return@post
                    NbUi.toast(this@BrowserActivity, getString(R.string.nobody_browser_www_retry))
                    binding.web.loadUrl(target)
                    binding.addrInput.setText(target)
                }
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                markMode = false
                editMode = false
                if (url != null && url != "about:blank") binding.addrInput.setText(url)
                spinReload(true)
                val host = runCatching { Uri.parse(url ?: "").host ?: "" }.getOrElse { "" }
                if (host.isNotBlank()) {
                    SiteOptions.touchVisit(this@BrowserActivity, host)
                    val siteZoom = SiteOptions.zoom(this@BrowserActivity, host)
                    if (siteZoom > 0) {
                        view.setInitialScale(siteZoom)
                    } else {
                        applyZoom(false)
                    }
                    val desktop = SiteOptions.desktop(this@BrowserActivity, host)
                    val siteUa = SiteOptions.ua(this@BrowserActivity, host)
                    view.settings.userAgentString = when {
                        siteUa.isNotBlank() -> siteUa
                        desktop -> BrowserDefaults.ua.first { !it.mobile }.ua
                        else -> currentUserAgent()
                    }
                    view.settings.blockNetworkImage = !SiteOptions.images(this@BrowserActivity, host)
                    view.settings.javaScriptEnabled = SiteOptions.script(this@BrowserActivity, host)
                    view.settings.domStorageEnabled = SiteOptions.script(this@BrowserActivity, host)
                    view.settings.javaScriptCanOpenWindowsAutomatically = SiteOptions.popup(this@BrowserActivity, host)
                    view.settings.mixedContentMode = if (SiteOptions.bool(this@BrowserActivity, host, "mixed", false)) {
                        WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    } else {
                        when (BrowserStore.mixedContent) {
                            1 -> WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            2 -> WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                            else -> WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        }
                    }
                    view.settings.setSupportMultipleWindows(SiteOptions.popup(this@BrowserActivity, host))
                    CookieManager.getInstance().setAcceptCookie(SiteOptions.cookies(this@BrowserActivity, host))
                }
            }

            override fun onReceivedSslError(view: WebView, handler: android.webkit.SslErrorHandler, error: android.net.http.SslError) {
                if (BrowserStore.ignoreSsl) {
                    val key = when (error.primaryError) {
                        3 -> "untrusted"
                        4 -> "date"
                        5 -> "expired"
                        6 -> "hostname"
                        7 -> "notyet"
                        else -> "invalid"
                    }
                    val allowed = BrowserStore.sslTypes.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    if (allowed.contains(key)) {
                        handler.proceed()
                        return
                    }
                }
                MaterialAlertDialogBuilder(this@BrowserActivity)
                    .setTitle("证书不安全")
                    .setMessage(error.url + "\n\n" + (error.primaryError.toString()))
                    .setNegativeButton("返回") { _, _ -> handler.cancel() }
                    .setPositiveButton("继续访问") { _, _ -> handler.proceed() }
                    .show()
            }

            override fun onPageFinished(view: WebView, url: String?) {
                BrowserAiLive.selfNav = false
                super.onPageFinished(view, url)
                if (url == "about:blank" && binding.startPage.visibility != View.VISIBLE) {
                    this@BrowserActivity.loadHome()
                    return
                }
                if (url != null && url.startsWith("file://")) maybeFolderFallback(url)
                spinReload(false)
                syncFavIcon()
                if (!url.isNullOrBlank() && url.startsWith("http")) {
                    if (NbPrivacy.shouldRecordHistory()) BrowserStore.lastVisit = url
                    io.nekohasekai.sagernet.nobody.core.NbLog.add("page", "加载完成 " + url)
                }
                if (url != null && url != "about:blank") {
                    binding.addrInput.setText(url)
                    if (NbPrivacy.shouldRecordHistory() && url.startsWith("http")) {
                        BrowserStore.recordHistory(currentTitle.ifBlank { url }, url)
                    }
                }
                injectPage(view, url)
                if (url != null && url.startsWith("http")) BrowserAiLocks.replay(view, url)
                applySiteMute(view, url)
                if (url != null && pendingPreviewUrl.isNotBlank() &&
                    BrowserCache.normalize(url) == BrowserCache.normalize(pendingPreviewUrl)
                ) {
                    pendingPreviewUrl = ""
                    this@BrowserActivity.showPreviewBar("正在显示本地缓存，已开始获取最新内容", false)
                } else if (!url.isNullOrBlank()) {
                    this@BrowserActivity.capturePreview(url)
                }
                if (BrowserStore.autoExpand) NbUi.post { BrowserPageOps.expand(view) }
                if (BrowserStore.translateLive && !url.isNullOrBlank() && url.startsWith("http")) {
                    NbUi.post { liveTranslateStep(true) }
                } else if (!url.isNullOrBlank() && url.startsWith("http")) {
                    val host = runCatching { android.net.Uri.parse(url).host }.getOrNull()
                    if (BrowserStore.isAutoTranslateHost(host)) {
                        NbUi.post {
                            if (isFinishing || isDestroyed) return@post
                            BrowserTranslator.start(view, BrowserStore.translateTo, null) { ok, message ->
                                if (!ok) NbUi.toast(this@BrowserActivity, message)
                            }
                        }
                    }
                }
                binding.btnBack.isEnabled = view.canGoBack()
                binding.btnForward.isEnabled = view.canGoForward()
                syncFavIcon()
                syncCurrentTab()
                binding.webRefresh.isRefreshing = false
            }
        }
        installLongPress()
        web.onSelectionAction = { action, text ->
            when (action) {
                "speak" -> speak(text)
                "translate" -> translateText(text)
                "search" -> openInput(text)
                "share" -> {
                    val intent = Intent(Intent.ACTION_SEND)
                    intent.type = "text/plain"
                    intent.putExtra(Intent.EXTRA_TEXT, text)
                    runCatching { startActivity(Intent.createChooser(intent, "分享")) }
                }
                "copy" -> {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("text", text))
                    NbUi.toast(this, "已复制")
                }
                "bigger" -> web.evaluateJavascript(
                    "(function(){var s=getComputedStyle(document.body).fontSize;var n=parseFloat(s)||16;document.body.style.fontSize=(n+2)+'px';return 'ok';})()",
                    null
                )
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message,
            ): Boolean {
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                val popup = WebView(this@BrowserActivity)
                runCatching {
                    popup.settings.javaScriptEnabled = true
                    popup.settings.domStorageEnabled = true
                    popup.settings.userAgentString = currentUserAgent()
                    popup.settings.mediaPlaybackRequiresUserGesture = true
                }
                popup.webViewClient = object : android.webkit.WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                        val target = request.url.toString()
                        if (target.isBlank()) return true
                        binding.web.post { if (!isFinishing) openInNewTab(target) }
                        return true
                    }

                    override fun onPageStarted(v: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                        if (url.isNullOrBlank() || url == "about:blank") return
                        binding.web.post { if (!isFinishing) openInNewTab(url) }
                    }
                }
                transport.webView = popup
                resultMsg.sendToTarget()
                return true
            }

            override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
                if (customView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                val decor = window.decorView as? android.widget.FrameLayout ?: run {
                    callback.onCustomViewHidden()
                    return
                }
                customView = view
                customCallback = callback
                val overlay = android.widget.FrameLayout(this@BrowserActivity)
                overlay.setBackgroundColor(0xFF000000.toInt())
                overlay.addView(
                    view,
                    android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    ),
                )
                decor.addView(
                    overlay,
                    android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    ),
                )
                val exit = android.widget.ImageButton(this@BrowserActivity)
                exit.setImageResource(R.drawable.ic_navigation_close)
                exit.setColorFilter(0xFFFFFFFF.toInt())
                exit.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(0x73000000)
                }
                exit.contentDescription = "退出全屏"
                exit.setOnClickListener { exitFullscreen() }
                overlay.addView(
                    exit,
                    android.widget.FrameLayout.LayoutParams(dp(42), dp(42), android.view.Gravity.TOP or android.view.Gravity.END).apply {
                        topMargin = dp(18)
                        rightMargin = dp(14)
                    },
                )
                fullscreenOverlay = overlay
                if (BrowserStore.fullscreenLandscape) {
                    orientationBeforeFullscreen = requestedOrientation
                    requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                }
            }

            override fun onHideCustomView() {
                val overlay = fullscreenOverlay
                val decor = window.decorView as? android.widget.FrameLayout
                if (overlay != null && decor != null) decor.removeView(overlay)
                fullscreenOverlay = null
                customView = null
                customCallback = null
                restoreOrientation()
            }

            override fun onProgressChanged(view: WebView, newProgress: Int) {
                binding.webProgress.progress = newProgress
                binding.webProgress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
            }

            override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                if (!BrowserStore.consoleEnabled) return true
                BrowserConsole.add(
                    message.messageLevel().name,
                    message.message() ?: "",
                    message.sourceId() ?: "",
                    message.lineNumber(),
                )
                return true
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                currentTitle = title ?: ""
                syncFavIcon()
                if (!title.isNullOrBlank()) binding.addrInput.setText(view.url ?: "")
            }

            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams,
            ): Boolean {
                fileChooserCallback?.onReceiveValue(null)
                fileChooserCallback = callback
                val intent = params.createIntent()
                return try {
                    filePicker.launch(intent)
                    true
                } catch (t: Throwable) {
                    fileChooserCallback = null
                    false
                }
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val host = runCatching { Uri.parse(request.origin.toString()).host ?: "" }.getOrElse { "" }
                val cares = ArrayList<String>()
                if (request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) cares.add(SitePerms.CAMERA)
                if (request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) cares.add(SitePerms.MIC)
                for (key in cares) {
                    if (SitePerms.getFor(this@BrowserActivity, key, host) == SitePerms.DENY) {
                        request.deny()
                        return
                    }
                }
                val needed = ArrayList<String>()
                if (request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
                    needed.add(Manifest.permission.CAMERA)
                }
                if (request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                    needed.add(Manifest.permission.RECORD_AUDIO)
                }
                fun grantNow() {
                    val missing = needed.filter {
                        ContextCompat.checkSelfPermission(this@BrowserActivity, it) != PackageManager.PERMISSION_GRANTED
                    }
                    if (missing.isEmpty()) {
                        runCatching { request.grant(request.resources) }
                        return
                    }
                    perm.askAll(missing) { ok ->
                        if (ok && !isFinishing) {
                            runCatching { request.grant(request.resources) }
                        } else {
                            runCatching { request.deny() }
                            NbUi.toast(this@BrowserActivity, getString(R.string.nobody_browser_permission_denied))
                        }
                    }
                }
                if (cares.isEmpty()) {
                    grantNow()
                    return
                }
                val names = cares.map { SitePerms.nameOf(it) }.distinct().joinToString("、")
                BrowserPermRule.ask(
                    this@BrowserActivity,
                    "网页请求使用" + names,
                    (host.ifBlank { "当前页面" }) + " 想调用" + names + "，选择如何处理：",
                    cares,
                    host,
                    "该网站",
                    onGrant = { grantNow() },
                    onDeny = {
                        runCatching { request.deny() }
                        NbUi.toast(this@BrowserActivity, "已拒绝" + names + "权限")
                    },
                )
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback,
            ) {
                val host = runCatching { Uri.parse(origin).host ?: "" }.getOrElse { "" }
                BrowserPermRule.ask(
                    this@BrowserActivity,
                    getString(R.string.nobody_browser_geo_title),
                    getString(R.string.nobody_browser_geo_message, origin),
                    listOf(SitePerms.LOCATION),
                    host,
                    "该网站",
                    onGrant = { grantLocation(callback, origin) },
                    onDeny = { callback.invoke(origin, false, false) },
                )
            }

            override fun onJsAlert(
                view: WebView,
                url: String?,
                message: String?,
                result: JsResult,
            ): Boolean {
                MaterialAlertDialogBuilder(this@BrowserActivity)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }
        }
    }

    private fun isMediaLink(raw: String): Boolean {
        val clean = raw.lowercase().substringBefore('?')
        return clean.endsWith(".mp4") || clean.endsWith(".m3u8") || clean.endsWith(".webm") ||
            clean.endsWith(".mkv") || clean.endsWith(".ts") || clean.endsWith(".flv") ||
            clean.endsWith(".mp3") || clean.endsWith(".m4a") || clean.endsWith(".flac")
    }

    private fun handleUrl(url: Uri): Boolean {
        val scheme = url.scheme?.lowercase() ?: return false
        if (scheme == "intent") {
            val target = BrowserIntentUrl.parse(url.toString())
            if (target == null) {
                NbUi.toast(this, "链接格式无法识别")
                return true
            }
            val started = runCatching {
                startActivity(target)
                true
            }.getOrDefault(false)
            if (!started) {
                val fallback = BrowserIntentUrl.fallbackUri(url.toString())
                if (fallback != null) {
                    binding.web.loadUrl(fallback.toString())
                } else {
                    NbUi.toast(this, getString(R.string.nobody_browser_no_app))
                }
            }
            return true
        }
        if (scheme == "file") {
            val file = runCatching { java.io.File(url.path.orEmpty()) }.getOrNull()
            if (file != null && file.isDirectory) {
                openFolder(file.absolutePath)
                return true
            }
            return false
        }
        if (scheme == "http" || scheme == "https") {
            if (BrowserStore.videoMode == 1 && isMediaLink(url.toString())) {
                if (BrowserOpen.media(this, url.toString(), BrowserOpen.guessMime(url.toString()))) return true
            }
            if (BrowserStore.httpsOnly && scheme == "http" && !url.host.isNullOrBlank()) {
                runCatching {
                    val https = url.buildUpon().scheme("https").build()
                    binding.web.loadUrl(https.toString())
                }
                return true
            }
            return false
        }
        if (BrowserStore.blockExternal || BrowserStore.disableCustomTabs) {
            NbUi.toast(this, getString(R.string.nobody_browser_external_blocked))
            return true
        }
        val siteHost = lastHost
        if (siteHost.isNotBlank()) {
            when (SitePerms.getFor(this, SitePerms.LINK_APP, siteHost)) {
                SitePerms.DENY -> {
                    NbUi.toast(this, "本站已设为不打开外部应用")
                    return true
                }
                SitePerms.ALLOW -> return openExternal(url)
            }
        }
        if (siteHost.isNotBlank() && SiteOptions.openApp(this, siteHost)) {
            return openExternal(url)
        }
        val appName = runCatching {
            val info = packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, url), 0)
            info?.loadLabel(packageManager)?.toString().orEmpty()
        }.getOrDefault("")
        val label = appName.ifBlank {
            BrowserApps.labelOf(this, url.scheme?.let { schemeHint(it) }.orEmpty()).ifBlank { "外部应用" }
        }
        BrowserPermRule.ask(
            this,
            "「" + label + "」请求打开",
            briefLink(url),
            listOf(SitePerms.LINK_APP),
            siteHost,
            "该网站",
            onSite = { allow ->
                if (siteHost.isNotBlank()) SiteOptions.setOpenApp(this, siteHost, allow)
            },
            onGrant = { openExternal(url) },
            onDeny = { NbUi.toast(this, "已设为不打开外部应用") },
        )
        return true
    }

    private fun briefLink(url: Uri): String {
        val scheme = url.scheme.orEmpty()
        val host = url.host.orEmpty()
        val path = url.path.orEmpty()
        val core = if (host.isNotBlank()) {
            scheme + "://" + host + path
        } else {
            val tail = url.toString().substringAfter("://", "").substringBefore("?").substringBefore("&")
            scheme + "://" + tail.take(48)
        }
        val head = if (core.length > 56) core.take(53) + "…" else core
        val count = url.queryParameterNames.size
        val body = if (count > 0) "要打开 " + head + "\n带 " + count + " 个参数（跟踪参数已折叠）" else "要打开 " + head
        val full = url.toString().length
        return if (full > 120) body + "\n链接总长 " + full + " 字符" else body
    }

    private fun openExternal(url: Uri): Boolean = try {
        startActivity(Intent(Intent.ACTION_VIEW, url))
        true
    } catch (t: Throwable) {
        NbUi.toast(this, getString(R.string.nobody_browser_no_app))
        true
    }

    private fun openFolder(path: String) {
        runCatching {
            startActivity(
                Intent(this, BrowserFilesActivity::class.java)
                    .putExtra(BrowserFilesActivity.EXTRA_PATH, path)
            )
        }.onFailure { NbUi.toast(this, "打不开文件列表") }
    }

    private fun maybeFolderFallback(raw: String) {
        if (!raw.startsWith("file://")) return
        val file = runCatching { java.io.File(Uri.parse(raw).path.orEmpty()) }.getOrNull() ?: return
        if (!file.isDirectory) return
        if (folderHandled == raw) return
        folderHandled = raw
        runCatching { binding.web.goBack() }
        openFolder(file.absolutePath)
    }

    private fun schemeHint(scheme: String): String = when (scheme) {
        "weixin" -> "com.tencent.mm"
        "alipays" -> "com.eg.android.AlipayGphone"
        "taobao" -> "com.taobao.taobao"
        "mailto" -> ""
        else -> ""
    }

    internal fun currentUserAgent(): String {
        val resolved = resolveUserAgent()
        return if (resolved.contains("; wv")) resolved.replace("; wv", "") else resolved
    }

    private fun resolveUserAgent(): String {
        val custom = BrowserStore.uaCustom
        if (custom.isNotBlank()) return custom
        if (BrowserStore.randomUa) {
            if (sessionRandomUa.isEmpty()) {
                sessionRandomUa = (BrowserDefaults.ua.filter { it.mobile }.ifEmpty { BrowserDefaults.ua }).random().ua
            }
            return sessionRandomUa
        }
        val profile = BrowserDefaults.ua.firstOrNull { it.id == BrowserStore.uaId } ?: BrowserDefaults.ua.first()
        return profile.ua
    }

    private fun applyBarPosition() {
        val bar = binding.topBar
        val barLp = bar.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams ?: return
        val progressLp =
            binding.webProgress.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams ?: return
        val unset = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.UNSET
        val parentId = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
        if (BrowserStore.addrBottom) {
            barLp.topToTop = unset
            barLp.bottomToBottom = unset
            barLp.bottomToTop = R.id.bottom_bar
            progressLp.topToBottom = unset
            progressLp.topToTop = parentId
        } else {
            barLp.bottomToTop = unset
            barLp.topToTop = parentId
            progressLp.topToTop = unset
            progressLp.topToBottom = R.id.top_bar
        }
        runCatching {
            bar.layoutParams = barLp
            binding.webProgress.layoutParams = progressLp
        }
    }

    private fun applyDarkMode() {
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(binding.web.settings, BrowserStore.forceDark)
            }
        }
    }

    private val siteSettingsLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) {
            runCatching { binding.web.reload() }
        }

    private var lastWarmUp = 0L

    private fun warmUpFrequentSites() {
        if (!BrowserStore.preload) return
        val now = System.currentTimeMillis()
        if (now - lastWarmUp < 10 * 60 * 1000L) return
        lastWarmUp = now
        if (!io.nekohasekai.sagernet.nobody.core.NbCheckup.isWifi(this)) return
        val ua = currentUserAgent()
        NbTask.io {
            val origins = LinkedHashSet<String>()
            runCatching {
                for (entry in BrowserStore.history().take(60)) {
                    val uri = runCatching { android.net.Uri.parse(entry.url) }.getOrNull() ?: continue
                    val scheme = uri.scheme.orEmpty()
                    if (scheme != "http" && scheme != "https") continue
                    val host = uri.host ?: continue
                    origins.add(scheme + "://" + host + "/")
                    if (origins.size >= 3) break
                }
            }
            for (origin in origins) {
                runCatching {
                    val conn = java.net.URL(origin).openConnection() as java.net.HttpURLConnection
                    conn.requestMethod = "HEAD"
                    conn.connectTimeout = 4000
                    conn.readTimeout = 4000
                    conn.setRequestProperty("User-Agent", ua)
                    conn.responseCode
                    conn.disconnect()
                }
            }
        }
    }

    internal var lastPreviewReload = 0L
    internal var pendingPreviewUrl = ""

    internal var wwwRetryFrom = ""
    internal var wwwRetryTo = ""
    internal var wwwRetried = false

    private val localHtmlLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) loadLocalHtml(uri)
        }

    private fun setupStartPage() {
        quickAdapter = QuickAdapter(
            onOpen = { openUrl(it.url) },
            onEdit = { showQuickDialog(it) },
            onRemove = { removeQuick(it) },
            onAdd = { showQuickDialog(null) },
        )
        binding.quickGrid.layoutManager = GridLayoutManager(this, 4)
        binding.quickGrid.adapter = quickAdapter
        binding.quickGrid.setHasFixedSize(false)
        refreshStartPage()
        binding.startPage.setOnRefreshListener { binding.startPage.isRefreshing = false }
    }

    private fun refreshStartPage() {
        quickAdapter.submit(BrowserStore.quickWithBookmarks())
        binding.btnEngine.text = BrowserStore.engine().name
        applyHomeSkin()
        refreshHomeHint()
        applyHomeThemeView()
    }

    private var homeThemeReady = false
    private var homeThemeCrashed = false
    private var loadedThemeId = ""

    private fun setupHomeThemeView() {
        if (homeThemeReady) return
        val view = binding.homeThemeView
        runCatching {
            view.settings.javaScriptEnabled = true
            view.settings.domStorageEnabled = true
            view.settings.databaseEnabled = true
            view.settings.javaScriptCanOpenWindowsAutomatically = true
            view.settings.allowFileAccess = false
            view.settings.allowContentAccess = false
            view.settings.mediaPlaybackRequiresUserGesture = true
            view.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            view.isVerticalScrollBarEnabled = false
            view.isHorizontalScrollBarEnabled = false
            view.webViewClient = object : android.webkit.WebViewClient() {
                override fun onRenderProcessGone(
                    v: android.webkit.WebView,
                    detail: android.webkit.RenderProcessGoneDetail,
                ): Boolean {
                    homeThemeReady = false
                    loadedThemeId = ""
                    runCatching { (v.parent as? android.view.ViewGroup)?.removeView(v) }
                    runCatching { v.destroy() }
                    runCatching { binding.startNative.visibility = View.VISIBLE }
                    runCatching { binding.homeThemeView.visibility = View.GONE }
                    homeThemeCrashed = true
                    NbUi.toast(this@BrowserActivity, "主页主题渲染崩了，本次先回原生主页")
                    return true
                }

                override fun shouldOverrideUrlLoading(v: android.webkit.WebView, url: String): Boolean =
                    openFromHomeTheme(url)

                override fun shouldOverrideUrlLoading(
                    v: android.webkit.WebView,
                    request: android.webkit.WebResourceRequest,
                ): Boolean = openFromHomeTheme(request.url?.toString().orEmpty())
            }
            view.webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onCreateWindow(
                    v: android.webkit.WebView,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: android.os.Message,
                ): Boolean {
                    val helper = android.webkit.WebView(this@BrowserActivity)
                    helper.webViewClient = object : android.webkit.WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            h: android.webkit.WebView,
                            request: android.webkit.WebResourceRequest,
                        ): Boolean {
                            openFromHomeTheme(request.url?.toString().orEmpty())
                            runCatching { h.destroy() }
                            return true
                        }
                    }
                    (resultMsg.obj as android.webkit.WebView.WebViewTransport).webView = helper
                    resultMsg.sendToTarget()
                    return true
                }
            }
            homeThemeReady = true
        }
    }

    private fun openFromHomeTheme(url: String): Boolean {
        if (url.isBlank() || url == "about:blank") return true
        if (url.startsWith("https://home.local")) return false
        if (url.startsWith("http://") || url.startsWith("https://")) {
            openUrl(url)
            return true
        }
        if (url.startsWith("javascript:")) return false
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
        return true
    }

    private fun applyHomeThemeView() {
        if (homeThemeCrashed) {
            binding.startNative.visibility = View.VISIBLE
            return
        }
        setupHomeThemeView()
        if (!homeThemeReady) return
        val id = BrowserStore.homeThemeId
        val page = NbHomeTheme.page(this)
        if (page.isNullOrBlank()) {
            binding.startNative.visibility = View.VISIBLE
            if (binding.homeThemeView.visibility == View.VISIBLE) {
                binding.homeThemeView.visibility = View.GONE
                runCatching { binding.homeThemeView.loadUrl("about:blank") }
            }
            loadedThemeId = ""
            return
        }
        binding.startNative.visibility = View.GONE
        binding.homeThemeView.visibility = View.VISIBLE
        if (id == loadedThemeId) return
        loadedThemeId = id
        runCatching {
            binding.homeThemeView.loadDataWithBaseURL(
                "https://home.local/",
                page,
                "text/html",
                "utf-8",
                null,
            )
        }
    }

    private fun liveTranslateStep(reset: Boolean) {
        if (!BrowserStore.translateLive) return
        if (reset) BrowserTranslator.startLiveLoop()
    }

    private fun refreshHomeHint() {
        if (!BrowserStore.homeHitokoto) {
            binding.startHint.setText(R.string.nobody_browser_start_hint)
            return
        }
        val cached = BrowserStore.homeHitokotoText
        if (cached.isNotBlank()) binding.startHint.text = cached
        io.nekohasekai.sagernet.nobody.core.NbTask.io {
            val text = runCatching {
                BrowserMedia.fetchText("https://v1.hitokoto.cn/?encode=text&charset=utf-8", 8000)
            }.getOrNull()?.trim()
            if (!text.isNullOrBlank() && text.length < 120) {
                BrowserStore.homeHitokotoText = text
                NbUi.post {
                    if (NbUi.alive(this@BrowserActivity) && binding.startPage.visibility == View.VISIBLE) {
                        binding.startHint.text = text
                    }
                }
            }
        }
    }

    private fun ensureAiChannel() {
        if (!BrowserStore.aiWebEnabled) return
        if (BrowserAi.kind() == BrowserAi.KIND_NONE) return
        if (BrowserAi.kind() == BrowserAi.KIND_API) return
        if (BrowserAiWeb.isReady()) return
        runCatching {
            val root = binding.root
            if (root is android.view.ViewGroup) BrowserAiWeb.attach(root)
        }
    }

    private fun syncAiFab() {
        ensureAiChannel()
        val fab = binding.aiFab
        val available = BrowserAiAgent.available() && !BrowserStore.aiFabHidden
        if (!available) {
            fab.visibility = android.view.View.GONE
            return
        }
        fab.visibility = android.view.View.VISIBLE
        fab.text = if (BrowserAiLive.running) "跑" else "AI"
        fab.contentDescription = if (BrowserAiLive.running) "AI 正在后台执行，点开看进度" else "AI 助手"
        fab.background = io.nekohasekai.sagernet.nobody.ui.NbKit.tintedBackground(
            this,
            io.nekohasekai.sagernet.nobody.NbPalette.accent(this),
            23,
        )
        fab.setTextColor(io.nekohasekai.sagernet.nobody.NbPalette.onAccent(this))
        fab.elevation = dp(6).toFloat()
        fab.setOnClickListener {
            runCatching {
                ensureAiChannel()
                startActivity(Intent(this, BrowserAiAssistantActivity::class.java))
            }.onFailure {
                NbUi.toast(this, "AI 助手暂时不可用")
            }
        }
        var startX = 0f
        var startY = 0f
        var originX = 0f
        var originY = 0f
        var moved = false
        fab.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    originX = view.translationX
                    originY = view.translationY
                    moved = false
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    if (kotlin.math.abs(dx) > dp(6) || kotlin.math.abs(dy) > dp(6)) moved = true
                    view.translationX = (originX + dx).coerceIn(-(view.left).toFloat(), dp(60).toFloat())
                    view.translationY = (originY + dy).coerceIn(-dp(360).toFloat(), dp(60).toFloat())
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    if (!moved) view.performClick()
                    true
                }
                else -> false
            }
        }
    }

    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.S)
    private fun blurBackdrop(view: android.view.View, radiusPx: Float) {
        runCatching {
            view.setRenderEffect(
                android.graphics.RenderEffect.createBlurEffect(
                    radiusPx,
                    radiusPx,
                    android.graphics.Shader.TileMode.CLAMP,
                )
            )
        }
    }

    private fun applyHomeBackdrop() {
        if (!io.nekohasekai.sagernet.nobody.ui.NbAppearance.aurora()) {
            binding.startPage.setBackgroundColor(NbPalette.pageBackground(this))
            return
        }
        if (binding.startPage.background is io.nekohasekai.sagernet.nobody.ui.NbAuroraDrawable) return
        binding.startPage.background = io.nekohasekai.sagernet.nobody.ui.NbAuroraDrawable(this)
    }

    private fun applyBackdropBlur(view: android.view.View) {
        val blur = io.nekohasekai.sagernet.nobody.ui.NbAppearance.glassBlur()
        if (blur <= 0) {
            view.alpha = BrowserStore.homeBgAlpha / 100f
            return
        }
        if (io.nekohasekai.sagernet.nobody.ui.NbAppearance.supportsBlur()) {
            blurBackdrop(view, blur * resources.displayMetrics.density)
            view.alpha = BrowserStore.homeBgAlpha / 100f
        } else {
            view.alpha = (BrowserStore.homeBgAlpha / 100f) * 0.55f
        }
    }

    private fun applyHomeSkin() {
        applyGlass()
        applyHomeBackdrop()
        val bgPath = BrowserStore.homeBg
        if (bgPath.isNotBlank()) {
            val bitmap = runCatching { android.graphics.BitmapFactory.decodeFile(bgPath) }.getOrNull()
            if (bitmap != null && !bitmap.isRecycled) {
                binding.startBg.setImageBitmap(bitmap)
                binding.startBg.visibility = View.VISIBLE
                binding.startBg.alpha = BrowserStore.homeBgAlpha / 100f
                applyBackdropBlur(binding.startBg)
            } else {
                binding.startBg.setImageDrawable(null)
                binding.startBg.visibility = View.GONE
            }
        } else {
            binding.startBg.setImageDrawable(null)
            binding.startBg.visibility = View.GONE
        }
        val logoPath = BrowserStore.homeLogo
        val logoBitmap = if (logoPath.isNotBlank()) {
            runCatching { android.graphics.BitmapFactory.decodeFile(logoPath) }.getOrNull()
        } else {
            null
        }
        if (logoBitmap != null && !logoBitmap.isRecycled) {
            binding.startLogo.setImageBitmap(logoBitmap)
            binding.startLogo.visibility = View.VISIBLE
            val params = binding.startLogo.layoutParams
            params.width = dp(BrowserStore.logoWidth)
            params.height = dp(BrowserStore.logoHeight)
            binding.startLogo.layoutParams = params
            val radius = BrowserStore.logoRadius / 100f * (minOf(BrowserStore.logoWidth, BrowserStore.logoHeight) / 2f)
            binding.startLogo.clipToOutline = true
            binding.startLogo.outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius * resources.displayMetrics.density)
                }
            }
            binding.startLogo.invalidateOutline()
        } else {
            binding.startLogo.setImageResource(R.drawable.ic_nobody_browser_logo)
            binding.startLogo.visibility = View.VISIBLE
            val params = binding.startLogo.layoutParams
            params.width = dp(BrowserStore.logoWidth)
            params.height = dp(BrowserStore.logoHeight)
            binding.startLogo.layoutParams = params
        }
        val strokeColor = if (NbPalette.isNight(this)) 0x3DFFFFFF else 0x3D000000
        val fillColor = if (NbPalette.isNight(this)) {
            android.graphics.Color.argb((255 * BrowserStore.searchAlpha / 100), 255, 255, 255)
        } else {
            android.graphics.Color.argb((255 * BrowserStore.searchAlpha / 100), 0, 0, 0)
        }
        val drawable = android.graphics.drawable.GradientDrawable()
        drawable.shape = android.graphics.drawable.GradientDrawable.RECTANGLE
        drawable.setColor(fillColor)
        drawable.cornerRadius = dp(26).toFloat() * BrowserStore.searchRadius / 50f
        drawable.setStroke(dp(BrowserStore.searchStroke), strokeColor)
        binding.searchRow.background = drawable
        val rowParams = binding.searchRow.layoutParams as ViewGroup.MarginLayoutParams
        val screenWidth = resources.displayMetrics.widthPixels - dp(36)
        rowParams.width = (screenWidth * BrowserStore.searchWidth / 100f).toInt()
        binding.searchRow.layoutParams = rowParams
    }

    private fun applyGlass() {
        val dark = NbPalette.isNight(this)
        binding.topBar.background = glassDrawable(dark, 0.90f, 22, top = true)
        binding.bottomBar.background = glassDrawable(dark, 0.92f, 22, top = false)
    }

    private fun glassDrawable(dark: Boolean, alpha: Float, radiusDp: Int, top: Boolean): android.graphics.drawable.GradientDrawable {
        val base = if (dark) android.graphics.Color.parseColor("#15161A") else android.graphics.Color.parseColor("#F6F7FA")
        val color = android.graphics.Color.argb((255 * alpha).toInt(), android.graphics.Color.red(base), android.graphics.Color.green(base), android.graphics.Color.blue(base))
        val stroke = if (dark) 0x2EFFFFFF else 0x22000000
        val drawable = android.graphics.drawable.GradientDrawable()
        drawable.shape = android.graphics.drawable.GradientDrawable.RECTANGLE
        drawable.setColor(color)
        drawable.setStroke(dp(1), stroke)
        val r = dp(radiusDp).toFloat()
        drawable.cornerRadii = if (top) {
            floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
        } else {
            floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
        return drawable
    }

    private fun pickImage(target: String) {
        imageCallback = { uri ->
            if (uri != null) runCatching {
                val dir = java.io.File(filesDir, "home")
                if (!dir.exists()) dir.mkdirs()
                val file = java.io.File(dir, if (target == "bg") "bg_${System.currentTimeMillis()}.img" else "logo_${System.currentTimeMillis()}.img")
                contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                if (target == "bg") BrowserStore.homeBg = file.absolutePath else BrowserStore.homeLogo = file.absolutePath
                applyHomeSkin()
                NbUi.toast(this, "已应用")
            }.onFailure {
                NbUi.toast(this, "图片读取失败：" + NbErr.text(it))
            }
        }
        runCatching { imagePicker.launch("image/*") }.onFailure {
            imageCallback = null
            NbUi.toast(this, "无法打开图片选择器")
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_PRIVATE, false)) {
            intent.removeExtra(EXTRA_PRIVATE)
            enterPrivateFromTabs()
            return
        }
        val shared = BrowserIntent.resolve(this, intent)
        if (shared != null) {
            consumeTarget(shared)
            return
        }
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
                openInput(text)
            }
            Intent.ACTION_VIEW -> {
                intent.data?.toString()?.let { openInput(it) }
            }
            else -> {
                val snapshot = intent.getStringExtra(EXTRA_READ_LATER)
                if (!snapshot.isNullOrBlank()) {
                    loadReadLaterSnapshot(snapshot)
                    return
                }
                val extra = intent.getStringExtra(EXTRA_URL)
                if (!extra.isNullOrBlank()) openInput(extra)
            }
        }
    }

    private fun consumeTarget(target: BrowserIntent.Target) {
        when (target) {
            is BrowserIntent.Target.Link -> openInput(target.url)
            is BrowserIntent.Target.HtmlInline -> showSharedHtml(target.base, target.doc, target.name)
            is BrowserIntent.Target.HtmlFile -> {
                NbUi.toast(this, "正在读取分享的页面")
                NbTask.io {
                    val doc = BrowserIntent.readText(this, target.uri)
                    NbUi.post {
                        if (isFinishing || isDestroyed) return@post
                        if (doc.isNullOrBlank()) {
                            offerLocalFile(target.uri, target.name)
                        } else {
                            val raw = target.uri.toString()
                            val base = if (raw.contains('/')) raw.substringBeforeLast('/') + "/" else raw
                            showSharedHtml(base, doc, target.name)
                        }
                    }
                }
            }
        }
    }

    private fun offerLocalFile(uri: Uri, name: String) {
        val path = if (uri.scheme == "file") uri.path.orEmpty() else uri.toString()
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("开启所有文件访问权限", R.drawable.ic_action_lock, emphasized = true) {
            if (!BrowserFs.requestAll(this)) NbUi.toast(this, "请在系统设置里为本应用开启文件访问")
        })
        actions.add(NbSheet.Action("用文件管理打开", R.drawable.ic_baseline_rule_folder_24) {
            startActivity(Intent(this, BrowserFilesActivity::class.java).putExtra(BrowserFilesActivity.EXTRA_PATH, path))
        })
        actions.add(NbSheet.Action("直接按文件地址加载", R.drawable.ic_baseline_code_24) { openUrl(uri.toString()) })
        actions.add(NbSheet.Action("复制这个路径", R.drawable.ic_nobody_copy) { copyText(path) })
        NbSheet.showMenu(
            this,
            "打不开分享的本地网页",
            name + "\n系统没给读取权限：先开权限，或让文件管理代读",
            actions,
        )
    }

    private fun showSharedHtml(base: String, doc: String, name: String) {
        val url = if (base.isBlank()) "about:shared" else base
        binding.web.loadDataWithBaseURL(url, doc, "text/html", "utf-8", null)
        binding.addrInput.setText("分享 · " + name)
        BrowserRecent.push("shared:" + name, name, "")
        binding.btnBack.isEnabled = binding.web.canGoBack()
        binding.btnForward.isEnabled = binding.web.canGoForward()
    }

    internal fun openInput(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        if (BrowserIntentUrl.isIntentUrl(text)) {
            val uri = runCatching { Uri.parse(text) }.getOrNull()
            if (uri != null && handleUrl(uri)) return
        }
        val target = normalize(text)
        if (target.startsWith("file://")) {
            val file = runCatching { java.io.File(Uri.parse(target).path.orEmpty()) }.getOrNull()
            if (file != null && file.isDirectory) {
                openFolder(file.absolutePath)
                return
            }
        }
        openUrl(target)
    }

    private fun normalize(text: String): String =
        BrowserUrl.normalize(text, BrowserStore.engine()).url

    private fun searchUrl(text: String): String =
        BrowserStore.engine().template.replace("%s", Uri.encode(text))

    private fun updateGoButton() {
        val ready = binding.addrInput.hasFocus() && binding.addrInput.text?.toString().orEmpty().isNotBlank()
        binding.btnGo.visibility = if (ready) View.VISIBLE else View.GONE
    }

    private fun submitAddress() {
        val text = binding.addrInput.text?.toString().orEmpty().trim()
        if (text.isEmpty()) {
            updateGoButton()
            return
        }
        hideIme()
        binding.addrInput.clearFocus()
        updateGoButton()
        val current = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
        if (text == current) binding.web.reload() else openInput(text)
    }

    private fun hideIme() {
        runCatching {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(binding.addrInput.windowToken, 0)
            imm.hideSoftInputFromWindow(binding.addrFocusInput.windowToken, 0)
        }
    }

    private fun addrHeroDeltas(bar: android.view.View, box: android.view.View): FloatArray {
        if (bar.width <= 0 || bar.height <= 0 || box.width <= 0 || box.height <= 0) {
            return floatArrayOf(0f, -dp(18).toFloat(), 0.92f)
        }
        val barLoc = IntArray(2)
        val boxLoc = IntArray(2)
        bar.getLocationOnScreen(barLoc)
        box.getLocationOnScreen(boxLoc)
        val dx = (boxLoc[0] + box.width / 2f) - (barLoc[0] + bar.width / 2f)
        val dy = (boxLoc[1] + box.height / 2f) - (barLoc[1] + bar.height / 2f)
        val sx = (box.width.toFloat() / bar.width.toFloat()).coerceIn(0.35f, 1f)
        return floatArrayOf(dx, dy, sx)
    }

    private fun openAddrFocus() {
        if (!NbUi.alive(this) || addrFocusOpen) return
        runCatching {
            val source = binding.addrInput.text?.toString().orEmpty()
            binding.addrFocusInput.setText(source)
            binding.addrFocusInput.setSelection(binding.addrFocusInput.text?.length ?: 0)
            binding.addrInput.clearFocus()
            binding.addrScrim.alpha = 0f
            binding.addrScrim.visibility = View.VISIBLE
            binding.addrFocusBar.alpha = 0f
            binding.addrFocusBar.visibility = View.VISIBLE
            addrFocusOpen = true
            binding.addrScrim.animate().alpha(1f).setDuration(addrFocusDuration).start()
            binding.addrFocusBar.post {
                runCatching {
                    if (!NbUi.alive(this)) return@runCatching
                    if (!addrFocusOpen) return@runCatching
                    val deltas = addrHeroDeltas(binding.addrFocusBar, binding.addrBox)
                    binding.addrFocusBar.translationX = deltas[0]
                    binding.addrFocusBar.translationY = deltas[1]
                    binding.addrFocusBar.scaleX = deltas[2]
                    binding.addrFocusBar.scaleY = deltas[2]
                    binding.addrFocusBar.animate()
                        .alpha(1f)
                        .translationX(0f)
                        .translationY(0f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setInterpolator(DecelerateInterpolator())
                        .setDuration(addrFocusDuration + 60L)
                        .start()
                    binding.addrFocusInput.requestFocus()
                    binding.addrFocusInput.postDelayed({
                        runCatching {
                            if (!NbUi.alive(this) || !addrFocusOpen) return@runCatching
                            binding.addrFocusInput.requestFocus()
                            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                            imm.showSoftInput(
                                binding.addrFocusInput,
                                android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT,
                            )
                        }
                    }, 110L)
                }
            }
        }
    }

    private fun closeAddrFocus(commit: Boolean = false, submitted: String? = null) {
        if (!addrFocusOpen) return
        addrFocusOpen = false
        runCatching {
            val picked = if (commit) submitted?.trim().orEmpty() else binding.addrFocusInput.text?.toString().orEmpty()
            binding.addrInput.setText(picked)
            binding.addrFocusInput.clearFocus()
            hideIme()
            binding.addrFocusBar.animate().cancel()
            val deltas = addrHeroDeltas(binding.addrFocusBar, binding.addrBox)
            binding.addrFocusBar.animate()
                .alpha(0f)
                .translationX(deltas[0])
                .translationY(deltas[1])
                .scaleX(deltas[2])
                .scaleY(deltas[2])
                .setInterpolator(DecelerateInterpolator())
                .setDuration(addrFocusDuration)
                .withEndAction {
                    runCatching {
                        if (!NbUi.alive(this)) return@runCatching
                        binding.addrFocusBar.visibility = View.GONE
                        binding.addrFocusBar.translationX = 0f
                        binding.addrFocusBar.translationY = 0f
                        binding.addrFocusBar.scaleX = 1f
                        binding.addrFocusBar.scaleY = 1f
                        binding.addrFocusBar.alpha = 0f
                    }
                }
                .start()
            binding.addrScrim.animate()
                .alpha(0f)
                .setDuration(addrFocusDuration)
                .withEndAction {
                    runCatching {
                        if (!NbUi.alive(this)) return@runCatching
                        binding.addrScrim.visibility = View.GONE
                    }
                }
                .start()
            if (commit && picked.isNotEmpty()) openInput(picked)
        }
    }

    private fun submitFocusedAddress() {
        val text = binding.addrFocusInput.text?.toString().orEmpty().trim()
        if (text.isEmpty()) {
            closeAddrFocus()
            return
        }
        closeAddrFocus(commit = true, submitted = text)
    }

    private fun openLocalHtml() {
        runCatching {
            localHtmlLauncher.launch(arrayOf("text/html", "application/xhtml+xml", "text/plain", "*/*"))
        }.onFailure { NbUi.toast(this, "打不开文件选择器：" + NbErr.text(it)) }
    }

    private fun loadLocalHtml(uri: Uri) {
        NbTask.io {
            val dir = java.io.File(cacheDir, "nb_local")
            if (!dir.exists()) dir.mkdirs()
            val dest = java.io.File(dir, "local_" + System.currentTimeMillis() + ".html")
            val done = runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: false
                dest.length() > 0L
            }.getOrDefault(false)
            NbUi.post {
                if (done) {
                    openUrl("file://" + dest.absolutePath)
                    NbUi.toast(this, getString(R.string.nobody_browser_local_copied))
                } else {
                    NbUi.toast(this, getString(R.string.nobody_browser_local_failed))
                }
            }
        }
    }

    private fun openUrl(url: String) {
        val before = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
        if (before.isBlank() || before == "about:blank") {
            runCatching { binding.web.clearHistory() }
        }
        val wwwCandidate = BrowserUrl.withWww(url)
        wwwRetryFrom = if (wwwCandidate != null) url else ""
        wwwRetryTo = wwwCandidate.orEmpty()
        wwwRetried = false
        binding.startPage.visibility = View.GONE
        binding.webRefresh.visibility = View.VISIBLE
        binding.web.visibility = View.VISIBLE
        val headers = HashMap<String, String>()
        if (BrowserStore.doNotTrack) headers["DNT"] = "1"
        if (BrowserStore.doNotSell) headers["Sec-GPC"] = "1"
        if (headers.isEmpty()) {
            binding.web.loadUrl(url)
        } else {
            binding.web.loadUrl(url, headers)
        }
        binding.addrInput.setText(url)
    }

    private fun loadHome() {
        val custom = BrowserStore.homeUrl.trim()
        val usable = custom.startsWith("http://") || custom.startsWith("https://") || custom.startsWith("file://")
        if (usable) {
            binding.startPage.visibility = View.GONE
            binding.web.visibility = View.VISIBLE
            binding.webRefresh.visibility = View.VISIBLE
            openInput(custom)
            syncCurrentTab()
            return
        }
        binding.web.stopLoading()
        binding.web.loadUrl("about:blank")
        binding.web.post { runCatching { binding.web.clearHistory() } }
        binding.web.visibility = View.GONE
        binding.webRefresh.visibility = View.GONE
        binding.startPage.visibility = View.VISIBLE
        binding.addrInput.setText("")
        binding.searchInput.setText("")
        spinReload(false)
        refreshStartPage()
        if (io.nekohasekai.sagernet.nobody.ui.NbAppearance.motion()) {
            binding.startPage.alpha = 0f
            binding.startPage.animate().alpha(1f).setDuration(200L).start()
        }
        syncCurrentTab()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        binding.topBar.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
        binding.bottomBar.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
    }

    private fun finishBrowser() {
        if (customView != null) exitFullscreen()
        finish()
    }

    private fun grantLocation(callback: GeolocationPermissions.Callback, origin: String) {
        val fine = Manifest.permission.ACCESS_FINE_LOCATION
        if (ContextCompat.checkSelfPermission(this, fine) == PackageManager.PERMISSION_GRANTED) {
            runCatching { callback.invoke(origin, true, false) }
            return
        }
        perm.ask(fine) { ok -> runCatching { callback.invoke(origin, ok, false) } }
    }

    private fun exitFullscreen() {
        val overlay = fullscreenOverlay
        val decor = window.decorView as? android.widget.FrameLayout
        if (overlay != null && decor != null) decor.removeView(overlay)
        fullscreenOverlay = null
        customView = null
        val callback = customCallback
        customCallback = null
        runCatching { callback?.onCustomViewHidden() }
        restoreOrientation()
    }

    private fun restoreOrientation() {
        if (!BrowserStore.fullscreenLandscape) return
        val target = if (orientationBeforeFullscreen == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            orientationBeforeFullscreen
        }
        runCatching { requestedOrientation = target }
        binding.topBar.postDelayed({ runCatching { applyOrientation() } }, 700L)
    }

    private fun applyOrientation() {
        requestedOrientation = when (BrowserStore.orientation) {
            1 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            2 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            3 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR
            else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun goBack() {
        if (customView != null) {
            exitFullscreen()
            return
        }
        if (binding.startPage.visibility == View.VISIBLE) {
            finish()
            return
        }
        val back = runCatching {
            val list = binding.web.copyBackForwardList()
            val index = list.currentIndex
            if (index > 0) list.getItemAtIndex(index - 1)?.url.orEmpty() else ""
        }.getOrDefault("")
        if (back.isNotBlank() && back != "about:blank" && binding.web.canGoBack()) {
            binding.web.goBack()
            return
        }
        runCatching { binding.web.clearHistory() }
        loadHome()
    }

    private fun showEnginePicker() {
        val engines = BrowserStore.engines()
        val actions = ArrayList<NbSheet.Action>()
        for (engine in engines) {
            val mark = if (engine.id == BrowserStore.currentEngineId) "✓  " else "　  "
            actions.add(NbSheet.Action(mark + engine.name) {
                BrowserStore.currentEngineId = engine.id
                refreshStartPage()
            })
        }
        actions.add(NbSheet.Action(getString(R.string.nobody_browser_engine_add)) { showEngineDialog(null) })
        NbSheet.showMenu(this, getString(R.string.nobody_browser_engine_title), null, actions)
    }

    private fun showEngineDialog(existing: SearchEngine?) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 16, 56, 0)
        }
        val name = EditText(this).apply {
            hint = getString(R.string.nobody_browser_engine_name)
            inputType = InputType.TYPE_CLASS_TEXT
            setText(existing?.name ?: "")
            container.addView(this)
        }
        val template = EditText(this).apply {
            hint = getString(R.string.nobody_browser_engine_template)
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            setText(existing?.template ?: "")
            container.addView(this)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) R.string.nobody_browser_engine_add else R.string.nobody_browser_engine_edit)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.nobody_browser_engine_delete) { _, _ ->
                if (existing != null && !existing.builtIn) {
                    BrowserStore.removeEngine(existing.id)
                    refreshStartPage()
                }
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val n = name.text.toString().trim()
                val t = template.text.toString().trim()
                if (existing == null) {
                    val added = BrowserStore.addEngine(n, t)
                    if (added == null) {
                        NbUi.toast(this, getString(R.string.nobody_browser_engine_invalid))
                    }
                } else if (n.isNotEmpty() && t.contains("%s")) {
                    BrowserStore.updateEngine(existing.copy(name = n, template = t))
                } else {
                    NbUi.toast(this, getString(R.string.nobody_browser_engine_invalid))
                }
                refreshStartPage()
            }
            .show()
    }

    private fun showQuickDialog(existing: QuickItem?) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 16, 56, 0)
        }
        val title = EditText(this).apply {
            hint = getString(R.string.nobody_browser_quick_name)
            inputType = InputType.TYPE_CLASS_TEXT
            setText(existing?.title ?: "")
            container.addView(this)
        }
        val url = EditText(this).apply {
            hint = getString(R.string.nobody_browser_quick_url)
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            setText(existing?.url ?: "")
            container.addView(this)
        }
        val icon = EditText(this).apply {
            hint = getString(R.string.nobody_browser_quick_icon)
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            setText(existing?.icon ?: "")
            container.addView(this)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) R.string.nobody_browser_quick_add else R.string.nobody_browser_quick_edit)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = title.text.toString().trim()
                val link = normalizeQuick(url.text.toString().trim())
                if (link.isBlank()) {
                    NbUi.toast(this, getString(R.string.nobody_browser_quick_invalid))
                    return@setPositiveButton
                }
                val list = BrowserStore.quick().toMutableList()
                val item = QuickItem(
                    existing?.id ?: ("q_" + System.currentTimeMillis()),
                    name.ifBlank { BrowserIcons.host(link) },
                    link,
                    icon.text.toString().trim(),
                )
                if (existing == null) list.add(item) else list[list.indexOfFirst { it.id == existing.id }] = item
                BrowserStore.saveQuick(list)
                refreshStartPage()
            }
            .show()
    }

    private fun normalizeQuick(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return ""
        if (text.startsWith("http://") || text.startsWith("https://")) return text
        return "https://$text"
    }

    private fun removeQuick(item: QuickItem) {
        if (item.fromBookmark) {
            NbUi.toast(this, "这是收藏里的站点，请到收藏页移除")
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.nobody_browser_quick_remove))
            .setMessage(item.title)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                BrowserStore.saveQuick(BrowserStore.quick().filter { it.id != item.id })
                refreshStartPage()
            }
            .show()
    }

    private fun startDownload(url: String, userAgent: String, contentDisposition: String, mimeType: String) {
        if (BrowserDownload.isStream(url, mimeType) || mimeType.startsWith("video/") || mimeType.startsWith("audio/")) {
            BrowserVideoDownload.start(this, url, mimeType, userAgent) { NbUi.toast(this, it) }
            return
        }
        val name = NbDownloader.suggestName(url, URLUtil.guessFileName(url, contentDisposition, mimeType), mimeType)
        if (BrowserStore.downloadAskEach) {
            BrowserDownloadSheet.show(this, name, mimeType) { kind, threads, _, finalName ->
                runDownload(url, userAgent, finalName, mimeType, kind, threads)
            }
        } else {
            runDownload(url, userAgent, name, mimeType, BrowserStore.downloaderKind, BrowserStore.downloadThreads)
        }
    }

    private fun runDownload(url: String, userAgent: String, name: String, mimeType: String, kind: Int, threads: Int) {
        when (kind) {
            BrowserStore.DOWNLOAD_BUILTIN -> {
                if (BrowserStore.downloadWifiOnly && !onWifi()) {
                    NbUi.toast(this, "已开启仅 Wi-Fi 下载，当前不是 Wi-Fi")
                    return
                }
                io.nekohasekai.sagernet.nobody.core.NbPerm.requestNotify(this)
                NbDownloader.start(this, url, userAgent, name, threads)
                NbUi.toast(this, "已加入内建下载队列：" + name)
                startActivity(Intent(this, BrowserDownloaderActivity::class.java))
            }
            BrowserStore.DOWNLOAD_EXTERNAL -> {
                if (!openExternalDownload(url, userAgent, name, mimeType)) {
                    enqueueSystemDownload(url, userAgent, name, mimeType)
                }
            }
            else -> enqueueSystemDownload(url, userAgent, name, mimeType)
        }
    }

    private fun onWifi(): Boolean {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun openExternalDownload(url: String, userAgent: String, name: String, mimeType: String): Boolean {
        val pkg = BrowserStore.downloadExternalPkg
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(url), mimeType.ifBlank { "application/octet-stream" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_TITLE, name)
            putExtra("android.intent.extra.TEXT", url)
        }
        if (pkg.isNotBlank()) intent.setPackage(pkg)
        val target = if (pkg.isNotBlank()) intent else Intent.createChooser(intent, "用其他应用下载")
        return runCatching {
            startActivity(target)
            true
        }.getOrElse {
            NbUi.toast(this, "没有可用的外部下载器，改用系统下载")
            false
        }
    }

    private fun enqueueSystemDownload(url: String, userAgent: String, name: String, mimeType: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            NbUi.toast(this, getString(R.string.nobody_browser_download_permission))
            return
        }
        runCatching {
            val request = DownloadManager.Request(Uri.parse(url))
            request.setMimeType(mimeType)
            request.addRequestHeader("User-Agent", userAgent)
            request.setTitle(name)
            request.setNotificationVisibility(
                if (BrowserStore.siteNotify) DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                else DownloadManager.Request.VISIBILITY_VISIBLE
            )
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "NobodyBrowser/$name")
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            NbUi.toast(this, getString(R.string.nobody_browser_download_started, name))
        }.onFailure {
            NbUi.toast(this, getString(R.string.nobody_action_failed, it.message ?: ""))
        }
    }


    private val autoRefreshHandler = io.nekohasekai.sagernet.nobody.NbUi.handler()

    private var autoRefreshSeconds = 0

    private val autoRefreshTask = object : Runnable {
        override fun run() {
            if (autoRefreshSeconds <= 0) return
            runCatching {
                if (binding.startPage.visibility != View.VISIBLE) binding.web.reload()
            }
            autoRefreshHandler.postDelayed(this, autoRefreshSeconds * 1000L)
        }
    }

    private fun startAutoRefreshLoop(notify: Boolean) {
        if (autoRefreshSeconds <= 0) return
        autoRefreshHandler.removeCallbacks(autoRefreshTask)
        autoRefreshHandler.postDelayed(autoRefreshTask, autoRefreshSeconds * 1000L)
        if (notify) NbUi.toast(this, "自动刷新已开启，每 " + autoRefreshLabel() + " 一次")
    }

    private fun stopAutoRefreshLoop() {
        autoRefreshHandler.removeCallbacks(autoRefreshTask)
    }

    private fun autoRefreshLabel(): String =
        if (autoRefreshSeconds >= 60) (autoRefreshSeconds / 60).toString() + " 分钟" else autoRefreshSeconds.toString() + " 秒"

    private fun showAutoRefresh() {
        val labels = arrayOf("关闭", "5 秒", "10 秒", "30 秒", "60 秒", "5 分钟")
        val values = intArrayOf(0, 5, 10, 30, 60, 300)
        val current = values.indexOfFirst { it == autoRefreshSeconds }.coerceAtLeast(0)
        val title = if (autoRefreshSeconds <= 0) "自动刷新：关闭" else "自动刷新：每 " + autoRefreshLabel()
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                autoRefreshSeconds = values[which]
                stopAutoRefreshLoop()
                if (autoRefreshSeconds > 0) startAutoRefreshLoop(true)
                if (autoRefreshSeconds <= 0) NbUi.toast(this, "已关闭自动刷新")
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private val PAGE_LEVEL_SECTION = "书签、历史与下载"

    private val MENU_IDS = listOf(
        "workbench", "autofill", "password", "backup", "account", "bottombar", "home_custom",
        "scripts", "net_tap", "about", "new_tab", "recent", "tabs", "a11y", "refresh", "home",
        "bookmarks", "history", "downloads", "archive", "copy_link",
        "download_page", "find", "zoom", "force_copy", "share", "save_page", "source", "reader",
        "translate", "quick", "immersive", "video_enhance", "window", "site", "shortcut",
        "devtools", "autorefresh", "adblock", "ai", "sniff", "speed", "videodl", "pip", "tap",
        "desktop", "adblock_toggle", "no_image", "privacy_toggle", "clear_history", "back",
        "forward", "settings", "otherapp", "print", "game", "tts", "set_home",
    )

    private data class MenuPage(val title: String, val icon: Int, val detail: String, val ids: List<String>)

    private val MENU_PAGES = listOf(
        MenuPage(
            "账号与数据",
            R.drawable.ic_action_lock,
            "自动填充、密码、导入导出与云同步",
            listOf("autofill", "password", "backup", "account"),
        ),
        MenuPage(
            "界面与显示",
            R.drawable.ic_baseline_layers_24,
            "底部栏、首页、沉浸模式、无图模式与无障碍",
            listOf("bottombar", "home_custom", "immersive", "no_image", "a11y"),
        ),
        MenuPage(
            "站点与增强",
            R.drawable.ic_action_settings,
            "网站设定、桌面快捷方式、广告拦截、抓包改包与窗口",
            listOf("site", "shortcut", "adblock", "tap", "window"),
        ),
        MenuPage(
            "更多功能",
            R.drawable.ic_baseline_apps_24,
            "工具箱、标签页、新标签与关于",
            listOf("workbench", "tabs", "new_tab", "about"),
        ),
    )
    private fun menuActionList(): List<NbSheet.Action> {
        return arrayListOf(
            NbSheet.Action("页面工具", R.drawable.ic_baseline_layers_24) {
                showToolPanel()
            },
            NbSheet.Action("自动填充账号", R.drawable.ic_action_lock) { autofill() },
            NbSheet.Action("密码管理", R.drawable.ic_action_lock) {
                startActivity(Intent(this, BrowserPasswordActivity::class.java))
            },
            NbSheet.Action("导入 / 导出", R.drawable.ic_baseline_save_24) {
                startActivity(Intent(this, BrowserBackupActivity::class.java))
            },
            NbSheet.Action("账号与同步", R.drawable.ic_action_copyright) {
                startActivity(Intent(this, BrowserAccountActivity::class.java))
            },
            NbSheet.Action("底部栏定制", R.drawable.ic_baseline_layers_24) {
                startActivity(Intent(this, BrowserBottomBarActivity::class.java))
            },
            NbSheet.Action("首页定制", R.drawable.ic_baseline_home_24) {
                startActivity(Intent(this, BrowserCustomizeActivity::class.java))
            },
            NbSheet.Action("脚本", R.drawable.ic_baseline_code_24) {
                startActivity(Intent(this, BrowserScriptsActivity::class.java))
            },
            NbSheet.Action("抓包与改包", R.drawable.ic_baseline_security_24) {
                startActivity(Intent(this, BrowserNetTapActivity::class.java))
            },
            NbSheet.Action("关于", R.drawable.ic_action_description) {
                startActivity(Intent(this, BrowserAboutActivity::class.java))
            },
            NbSheet.Action(getString(R.string.nobody_browser_new_tab), R.drawable.ic_baseline_layers_24) {
                newTab()
            },
            NbSheet.Action("恢复关闭的标签（" + BrowserRecent.size() + "）", R.drawable.ic_baseline_layers_24) {
                showRecentClosed()
            },
            NbSheet.Action(getString(R.string.nobody_browser_tabs), R.drawable.ic_baseline_layers_24) {
                startActivity(Intent(this, BrowserTabsActivity::class.java))
            },
            NbSheet.Action("无障碍", R.drawable.ic_action_settings) {
                startActivity(Intent(this, BrowserA11yActivity::class.java))
            },
            NbSheet.Action(getString(R.string.nobody_browser_reload), R.drawable.ic_baseline_refresh_24) {
                if (binding.startPage.visibility == View.VISIBLE) loadHome() else binding.web.reload()
            },
            NbSheet.Action(getString(R.string.nobody_browser_home), R.drawable.ic_baseline_home_24) { loadHome() },
            NbSheet.Action(getString(R.string.nobody_browser_bookmarks), R.drawable.ic_nobody_star) {
                startActivity(
                    Intent(this, BrowserLibraryActivity::class.java)
                        .putExtra(BrowserLibraryActivity.EXTRA_MODE, BrowserLibraryActivity.MODE_BOOKMARKS)
                )
            },
            NbSheet.Action(getString(R.string.nobody_browser_history), R.drawable.ic_action_description) {
                startActivity(
                    Intent(this, BrowserLibraryActivity::class.java)
                        .putExtra(BrowserLibraryActivity.EXTRA_MODE, BrowserLibraryActivity.MODE_HISTORY)
                )
            },
            NbSheet.Action(getString(R.string.nobody_browser_downloads), R.drawable.ic_baseline_download_24) {
                startActivity(Intent(this, BrowserDownloadsActivity::class.java))
            },
            NbSheet.Action(getString(R.string.nobody_browser_save_archive), R.drawable.ic_action_description) {
                saveArchive()
            },
            NbSheet.Action(getString(R.string.nobody_browser_copy_link), R.drawable.ic_baseline_link_24) {
                val url = binding.web.url ?: return@Action
                copyText(url)
            },
            NbSheet.Action(getString(R.string.nobody_browser_download_page), R.drawable.ic_baseline_download_24) {
                val url = binding.web.url ?: return@Action
                startDownload(url, currentUserAgent(), "", "application/octet-stream")
            },
            NbSheet.Action(getString(R.string.nobody_browser_find), R.drawable.ic_baseline_manage_search_24) {
                showFind()
            },
            NbSheet.Action(getString(R.string.nobody_browser_zoom), R.drawable.ic_baseline_manage_search_24) {
                showZoomDialog()
            },
            NbSheet.Action(getString(R.string.nobody_browser_force_copy), R.drawable.ic_action_copyright) {
                forceCopy()
            },
            NbSheet.Action(getString(R.string.nobody_browser_share), R.drawable.ic_baseline_link_24) {
                sharePage()
            },
            NbSheet.Action(getString(R.string.nobody_browser_save_page), R.drawable.ic_baseline_save_24) {
                savePage()
            },
            NbSheet.Action(getString(R.string.nobody_browser_view_source), R.drawable.ic_baseline_code_24) {
                viewSource()
            },
            NbSheet.Action(
                getString(if (readerOn) R.string.nobody_browser_reader_off else R.string.nobody_browser_reader),
                R.drawable.ic_action_description
            ) {
                toggleReader()
            },
            NbSheet.Action(getString(R.string.nobody_browser_translate), R.drawable.ic_baseline_code_24) {
                translatePage()
            },
            NbSheet.Action(getString(R.string.nobody_browser_add_quick), R.drawable.ic_baseline_home_24) {
                addToQuick()
            },
            NbSheet.Action(
                getString(R.string.nobody_browser_immersive) + "：" + onOff(immersive),
                R.drawable.ic_baseline_layers_24
            ) {
                toggleImmersive()
            },
            NbSheet.Action(getString(R.string.nobody_browser_video_enhance), R.drawable.ic_baseline_layers_24) {
                binding.web.evaluateJavascript(VIDEO_ENHANCE_JS, null)
                NbUi.toast(this, getString(R.string.nobody_browser_video_enhanced))
            },
            NbSheet.Action(getString(R.string.nobody_browser_window_manager), R.drawable.ic_baseline_layers_24) {
                startActivity(Intent(this, BrowserTabsActivity::class.java))
            },
            NbSheet.Action(getString(R.string.nobody_browser_site_settings), R.drawable.ic_action_settings) {
                siteSettingsLauncher.launch(BrowserSiteSettingsActivity.intentOf(this, BrowserSiteSettingsActivity.MODE_PERMS, lastHost))
            },
            NbSheet.Action(getString(R.string.nobody_browser_add_home), R.drawable.ic_baseline_home_24) {
                addShortcut()
            },
            NbSheet.Action(getString(R.string.nobody_browser_devtools), R.drawable.ic_baseline_code_24) {
                showDevtools()
            },
            NbSheet.Action("自动刷新", R.drawable.ic_baseline_refresh_24) { showAutoRefresh() },
            NbSheet.Action("广告拦截", R.drawable.ic_baseline_bug_report_24) {
                startActivity(Intent(this, BrowserAdBlockActivity::class.java))
            },
            NbSheet.Action("AI", R.drawable.ic_action_description) {
                startActivity(Intent(this, BrowserAiActivity::class.java))
            },

            NbSheet.Action("资源嗅探", R.drawable.ic_baseline_layers_24) {
                startActivity(Intent(this, BrowserSniffActivity::class.java))
            },
            NbSheet.Action("视频倍速（" + BrowserMedia.speedLabel(BrowserStore.videoSpeed) + "）", R.drawable.ic_baseline_speed_24) {
                showVideoSpeed()
            },
            NbSheet.Action("视频下载", R.drawable.ic_baseline_download_24) {
                showVideoDownload()
            },
            NbSheet.Action("小窗播放", R.drawable.ic_baseline_fullscreen_24) {
                enterPip()
            },
            NbSheet.Action(
                getString(
                    if (desktopEnabled()) R.string.nobody_browser_mobile_site
                    else R.string.nobody_browser_desktop_site
                ),
                R.drawable.ic_nobody_desktop_24,
                checked = desktopEnabled(),
            ) {
                toggleDesktop()
            },
            NbSheet.Action(
                getString(R.string.nobody_browser_adblock) + "：" + onOff(BrowserStore.adBlock),
                R.drawable.ic_baseline_bug_report_24
            ) {
                BrowserStore.adBlock = !BrowserStore.adBlock
                binding.web.reload()
            },
            NbSheet.Action(
                getString(R.string.nobody_browser_no_image) + "：" + onOff(BrowserStore.noImage),
                R.drawable.ic_baseline_layers_24
            ) {
                BrowserStore.noImage = !BrowserStore.noImage
                binding.web.settings.blockNetworkImage = BrowserStore.noImage
                binding.web.reload()
            },
            NbSheet.Action(
                getString(R.string.nobody_browser_privacy) + "：" + onOff(BrowserStore.privacy),
                R.drawable.ic_action_lock
            ) {
                BrowserStore.privacy = !BrowserStore.privacy
                NbUi.toast(
                    this,
                    getString(
                        if (BrowserStore.privacy) R.string.nobody_browser_privacy_on
                        else R.string.nobody_browser_privacy_off
                    )
                )
            },
            NbSheet.Action(getString(R.string.nobody_browser_clear_history), R.drawable.ic_action_description) {
                clearHistoryNow()
            },
            NbSheet.Action(getString(R.string.nobody_browser_back), R.drawable.baseline_arrow_back_24) {
                goBack()
            },
            NbSheet.Action(getString(R.string.nobody_browser_forward), R.drawable.baseline_arrow_forward_24) {
                if (binding.web.canGoForward()) binding.web.goForward()
            },
            NbSheet.Action(getString(R.string.nobody_browser_settings), R.drawable.ic_action_settings) {
                startActivity(Intent(this, BrowserSettingsActivity::class.java))
            },
            NbSheet.Action("其它应用打开", R.drawable.ic_baseline_android_24) { openInOtherApp() },
            NbSheet.Action("打印 / 保存 PDF", R.drawable.ic_baseline_save_24) { printPage() },
            NbSheet.Action(if (gameMode) "退出游戏模式" else "游戏模式", R.drawable.ic_baseline_layers_24) {
                toggleGameMode()
            },
            NbSheet.Action(
                if (BrowserTts.speaking()) "朗读控制" else "朗读网页",
                R.drawable.ic_action_description,
                detail = if (BrowserTts.speaking()) BrowserTts.describe() else "用系统语音朗读正文",
            ) { readPage() },
            NbSheet.Action(
                if (BrowserStore.homeUrl.isBlank()) "设为主页" else "修改主页",
                R.drawable.ic_baseline_home_24,
                detail = if (BrowserStore.homeUrl.isBlank()) "把当前页面设为主页" else BrowserStore.homeUrl,
            ) { homeMenu() },
        )
    }

    private fun menuById(): Map<String, NbSheet.Action> {
        val actions = menuActionList()
        val ids = MENU_IDS
        val map = LinkedHashMap<String, NbSheet.Action>()
        val limit = minOf(ids.size, actions.size)
        for (index in 0 until limit) map[ids[index]] = actions[index]
        return map
    }

    private fun showMenuPage(page: MenuPage) {
        val byId = menuById()
        val items = ArrayList<NbSheet.BoardItem>()
        for (id in page.ids) {
            val action = byId[id] ?: continue
            items.add(
                NbSheet.BoardItem(
                    action.label,
                    action.detail,
                    action.icon,
                    page.title,
                    action.badge ?: if (action.checked == true) "已启用" else null,
                    active = action.checked == true,
                ) { action.onClick() }
            )
        }
        if (items.isEmpty()) {
            NbUi.toast(this, "这个分组暂无可用项")
            return
        }
        NbSheet.showBoard(this, page.title, page.detail, items, searchHint = "搜索功能")
    }

    private fun showMenu() {
        BrowserMenuConfig.migrate()
        val byId = menuById()
        if (byId.isEmpty()) {
            NbSheet.showMenu(
                this,
                getString(R.string.nobody_browser_menu),
                "菜单项尚未就绪，请稍后再试",
                menuActionList(),
                searchable = true,
            )
            return
        }
        val list = ArrayList<NbSheet.Action>()
        list.add(
            NbSheet.Action(getString(R.string.nobody_browser_bookmarks), R.drawable.ic_nobody_star) {
                startActivity(
                    Intent(this, BrowserLibraryActivity::class.java)
                        .putExtra(BrowserLibraryActivity.EXTRA_MODE, BrowserLibraryActivity.MODE_BOOKMARKS)
                )
            }.copy(section = PAGE_LEVEL_SECTION, emphasized = true)
        )
        list.add(
            NbSheet.Action(getString(R.string.nobody_browser_history), R.drawable.ic_action_description) {
                startActivity(
                    Intent(this, BrowserLibraryActivity::class.java)
                        .putExtra(BrowserLibraryActivity.EXTRA_MODE, BrowserLibraryActivity.MODE_HISTORY)
                )
            }.copy(section = PAGE_LEVEL_SECTION, emphasized = true)
        )
        list.add(
            NbSheet.Action(getString(R.string.nobody_browser_downloads), R.drawable.ic_baseline_download_24) {
                startActivity(Intent(this, BrowserDownloadsActivity::class.java))
            }.copy(section = PAGE_LEVEL_SECTION, emphasized = true)
        )
        val pinned = BrowserMenuConfig.mainSelected()
            .filter { it !in BrowserMenuConfig.PAGE_LEVEL }
            .mapNotNull { id -> byId[id] }
        for (action in pinned) {
            list.add(action.copy(section = "常用", emphasized = true))
        }
        list.add(
            NbSheet.Action(
                "隐私",
                R.drawable.ic_action_lock,
                section = "隐私",
                detail = if (NbPrivacy.isActive()) {
                    "隐私浏览已开启 · 清除数据与记录集中在此"
                } else {
                    "隐私浏览、清除数据、清除记录与隐私设置"
                },
            ) {
                showPrivacyPanel()
            }
        )
        for (page in MENU_PAGES) {
            list.add(
                NbSheet.Action(page.title, page.icon, section = "管理", detail = page.detail) {
                    showMenuPage(page)
                }
            )
        }
        list.add(
            NbSheet.Action("浏览器设置", R.drawable.ic_action_settings, section = "设置") {
                openBrowserSettings()
            }
        )
        NbSheet.showMenu(
            this,
            getString(R.string.nobody_browser_menu),
            "书签、历史与下载固定在最上面，收藏本页用右上角五角星；下面按分组进入管理、隐私与设置",
            list,
            searchable = true,
            headerIcon = R.drawable.ic_action_settings,
            headerAction = {
                runCatching { startActivity(Intent(this, BrowserPrivacyModeActivity::class.java)) }
            },
        )
    }

    private fun showPrivacyPanel() {
        val active = NbPrivacy.isActive()
        val items = arrayListOf<NbSheet.BoardItem>()
        items.add(
            NbSheet.BoardItem(
                if (active) "关闭隐私浏览" else "开启隐私浏览",
                if (active) {
                    "退出隐私模式并保留本次会话数据"
                } else {
                    "独立标签组，与普通浏览互不可见"
                },
                R.drawable.ic_action_lock,
                "隐私浏览",
                if (active) "已开启" else null,
            ) { setPrivacy(!active, true) }
        )
        items.add(
            NbSheet.BoardItem(
                "隐私浏览设置",
                "退出方式、锁定密码与数据保留策略",
                R.drawable.ic_action_settings,
                "隐私浏览",
            ) {
                runCatching { startActivity(Intent(this, BrowserPrivacyModeActivity::class.java)) }
            }
        )
        items.add(
            NbSheet.BoardItem(
                "站点 Cookie 与缓存",
                "按站点查看、修改、删除 Cookie，清缓存与站点权限",
                R.drawable.ic_action_description,
                "站点数据",
            ) {
                runCatching { startActivity(Intent(this, NbSiteDataActivity::class.java)) }
            }
        )
        items.add(
            NbSheet.BoardItem(
                "清除浏览记录",
                "清空历史列表，不影响书签与下载",
                R.drawable.ic_action_description,
                "数据清理",
            ) { clearHistoryNow() }
        )
        items.add(
            NbSheet.BoardItem(
                "清除浏览数据",
                "Cookie、缓存、表单与站点数据按范围清理",
                R.drawable.ic_action_delete,
                "数据清理",
            ) { confirmClearData() }
        )
        items.add(
            NbSheet.BoardItem(
                "清除下载记录",
                "只清理下载列表条目，已下载文件保留",
                R.drawable.ic_baseline_download_24,
                "数据清理",
            ) {
                NbDownloader.forgetFinished()
                NbUi.toast(this, "已清理下载记录")
            }
        )
        items.add(
            NbSheet.BoardItem(
                "隐私说明",
                "本地存储、Cookie 与权限使用的完整说明",
                R.drawable.ic_baseline_security_24,
                "数据清理",
            ) {
                NbSheet.showDetail(
                    this,
                    "隐私说明",
                    "隐私浏览与数据清理的范围说明",
                    listOf(
                        "隐私浏览：使用独立标签组与独立 Cookie 存储，退出时按设置清理。",
                        "清除浏览记录：只清空历史条目，书签、下载与已保存页面不受影响。",
                        "清除浏览数据：可选择 Cookie、缓存、表单、站点数据与本地存储。",
                        "所有数据默认保存在应用私有目录，不上传任何服务器。",
                    ),
                )
            }
        )
        NbSheet.showBoard(
            this,
            "隐私",
            if (active) "隐私浏览已开启" else "隐私浏览未开启",
            items,
            searchHint = "搜索隐私操作",
        )
    }

    private fun openBrowserSettings() {
        runCatching {
            startActivity(Intent(this, BrowserSettingsActivity::class.java))
        }.onFailure {
            NbUi.toast(this, "打不开设置页：" + NbErr.text(it))
        }
    }

    private fun onOff(value: Boolean): String =
        getString(if (value) R.string.nobody_on else R.string.nobody_off)

    private fun desktopEnabled(): Boolean {
        if (BrowserStore.uaCustom.isNotBlank()) return !BrowserStore.uaCustom.contains("Mobile") && !BrowserStore.uaCustom.contains("Android")
        return BrowserStore.uaId == "windows" || BrowserStore.uaId == "mac"
    }

    private fun toggleDesktop() {
        val enable = !desktopEnabled()
        BrowserStore.uaCustom = ""
        BrowserStore.randomUa = false
        BrowserStore.uaId = if (enable) "windows" else "android"
        applyDesktopMode(enable)
        NbUi.toast(this, if (enable) "已切换为电脑版网页" else "已恢复手机版网页")
    }

    private fun applyDesktopMode(enable: Boolean) {
        val settings = binding.web.settings
        settings.userAgentString = currentUserAgent()
        runCatching {
            settings.useWideViewPort = enable
            settings.loadWithOverviewMode = enable
            settings.builtInZoomControls = enable
            settings.displayZoomControls = false
            settings.setSupportZoom(enable)
        }
        if (binding.startPage.visibility == View.VISIBLE) return
        val url = binding.web.url.orEmpty()
        val next = if (enable) desktopUrl(url) else url
        if (next.isNotBlank() && !next.startsWith("about:")) binding.web.loadUrl(next) else binding.web.reload()
    }

    private fun desktopUrl(url: String): String {
        val text = url.trim()
        val schemeEnd = text.indexOf("://")
        if (schemeEnd <= 0) return text
        val scheme = text.substring(0, schemeEnd + 3)
        val rest = text.substring(schemeEnd + 3)
        val host = rest.substringBefore('/')
        val path = if (rest.length > host.length) rest.substring(host.length) else ""
        val lower = host.lowercase()
        val fixed = when {
            lower.startsWith("m.") -> host.substring(2)
            lower.startsWith("wap.") -> host.substring(4)
            lower.startsWith("mobile.") -> host.substring(7)
            else -> host
        }
        return scheme + fixed + path
    }

    private fun showFind() {
        if (binding.startPage.visibility == View.VISIBLE) {
            NbUi.toast(this, getString(R.string.nobody_browser_find_hint))
            return
        }
        binding.findBar.visibility = View.VISIBLE
        binding.findInput.requestFocus()
        binding.findInput.postDelayed({
            runCatching {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                imm.showSoftInput(binding.findInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            }
        }, 120)
        val query = binding.findInput.text.toString()
        if (query.isNotBlank()) binding.web.findAllAsync(query)
    }

    private fun hideFind() {
        binding.findBar.visibility = View.GONE
        binding.web.clearMatches()
        binding.findCount.text = ""
        runCatching {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(binding.findInput.windowToken, 0)
        }
    }

    private val aiHost = object : BrowserAiTools.Host {
        override fun openUrl(url: String): String {
            val clean = url.trim()
            if (clean.isBlank()) return "{\"ok\":false,\"error\":\"网址为空\"}"
            BrowserAiLive.selfNav = true
            io.nekohasekai.sagernet.nobody.NbUi.handler().postDelayed({ BrowserAiLive.selfNav = false }, 10000L)
            openInput(clean)
            return "{\"ok\":true,\"target\":\"" + clean.replace("\"", "'").take(200) + "\"}"
        }

        override fun back(): String {
            if (binding.startPage.visibility == View.VISIBLE) return "{\"ok\":true,\"note\":\"已在起始页\"}"
            goBack()
            return "{\"ok\":true}"
        }

        override fun forward(): String {
            if (!binding.web.canGoForward()) return "{\"ok\":false,\"error\":\"没有可前进的页面\"}"
            binding.web.goForward()
            return "{\"ok\":true}"
        }

        override fun reload(): String {
            if (binding.startPage.visibility == View.VISIBLE) loadHome() else binding.web.reload()
            return "{\"ok\":true}"
        }

        override fun newTab(url: String): String {
            this@BrowserActivity.newTab()
            val clean = url.trim()
            if (clean.isNotBlank()) openInput(clean)
            return "{\"ok\":true,\"tabs\":" + tabs.size + "}"
        }

        override fun zoom(percent: Int): String {
            val value = percent.coerceIn(50, 200)
            BrowserStore.zoomPercent = value
            applyZoom(true)
            return "{\"ok\":true,\"zoom\":" + value + "}"
        }

        override fun desktop(on: Boolean): String {
            BrowserStore.uaCustom = ""
            BrowserStore.randomUa = false
            BrowserStore.uaId = if (on) "windows" else "android"
            applyDesktopMode(on)
            return "{\"ok\":true,\"desktop\":" + on + "}"
        }

        override fun switchSetting(key: String, on: Boolean): String {
            when (key) {
                "adblock" -> BrowserStore.adBlock = on
                "no_image" -> {
                    BrowserStore.noImage = on
                    binding.web.settings.blockNetworkImage = on
                }
                "dark" -> BrowserStore.forceDark = on
                "third_cookie" -> {
                    BrowserStore.thirdPartyCookie = on
                    android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(binding.web, on)
                }
                "dnt" -> BrowserStore.doNotTrack = on
                "desktop" -> return desktop(on)
                else -> return "{\"ok\":false,\"error\":\"这个开关不存在，可用 adblock/no_image/dark/third_cookie/dnt/desktop\"}"
            }
            if (BrowserStore.adBlock || key == "adblock") reload()
            return "{\"ok\":true,\"key\":\"" + key + "\",\"on\":" + on + "}"
        }

        override fun downloadPage(): String {
            val url = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
            if (url.isBlank() || url.startsWith("about:")) return "{\"ok\":false,\"error\":\"当前没有可下载的地址\"}"
            downloadCurrentUrl()
            return "{\"ok\":true,\"handled\":true}"
        }

        override fun copy(text: String): String {
            if (text.isBlank()) return "{\"ok\":false,\"error\":\"没有内容可复制\"}"
            copyText(text)
            return "{\"ok\":true,\"chars\":" + text.length + "}"
        }

        override fun cookies(): String {
            val url = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
            if (url.isBlank()) return "{\"ok\":false,\"error\":\"当前没有页面\"}"
            val raw = runCatching { android.webkit.CookieManager.getInstance().getCookie(url) }.getOrNull()
            if (raw.isNullOrBlank()) return "{\"ok\":true,\"cookie\":\"\"}"
            return "{\"ok\":true,\"cookie\":\"" + raw.replace("\"", "'").take(1500) + "\"}"
        }

        override fun pageInfo(): String {
            val web = binding.web
            val url = runCatching { web.url.orEmpty() }.getOrDefault("")
            val title = runCatching { web.title.orEmpty() }.getOrDefault("")
            val info = org.json.JSONObject()
            info.put("ok", true)
            info.put("url", url)
            info.put("title", title.replace("\"", "'"))
            info.put("progress", web.progress)
            info.put("canBack", web.canGoBack())
            info.put("canForward", web.canGoForward())
            info.put("home", binding.startPage.visibility == View.VISIBLE)
            return info.toString()
        }
    }

    private fun applyPullRefresh() {
        val view = binding.webRefresh
        view.isEnabled = BrowserStore.pullRefresh && !editMode
        val zone = BrowserStore.pullRefreshZone
        view.topZonePx = if (zone <= 0) 0 else (zone * resources.displayMetrics.density).toInt()
    }

    private fun togglePullRefresh() {
        BrowserStore.pullRefresh = !BrowserStore.pullRefresh
        applyPullRefresh()
        NbUi.toast(
            this,
            if (BrowserStore.pullRefresh) "下拉刷新已开启，只从页面顶部下拉才触发" else "下拉刷新已关闭，下拉不再刷新页面",
        )
    }

    private fun applyZoom(reload: Boolean) {
        val web = binding.web
        web.settings.useWideViewPort = true
        web.settings.loadWithOverviewMode = BrowserStore.adaptWidth
        web.settings.textZoom = BrowserA11y.textZoom()
        web.setInitialScale(if (BrowserStore.zoomPercent == 100) 0 else BrowserStore.zoomPercent)
        if (reload && binding.startPage.visibility != View.VISIBLE) {
            web.reload()
        }
    }

    private fun showZoomDialog() {
        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(48, 32, 48, 8)
        val label = TextView(this)
        label.text = getString(R.string.nobody_browser_zoom_current, BrowserStore.zoomPercent)
        label.setTextColor(NbPalette.textSecondary(this))
        label.textSize = 13f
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
            override fun onStopTrackingTouch(bar: android.widget.SeekBar?) {
                BrowserStore.zoomPercent = (bar?.progress ?: 50) + 50
                applyZoom(true)
            }
        })
        val adapt = com.google.android.material.switchmaterial.SwitchMaterial(this)
        adapt.text = getString(R.string.nobody_browser_adapt_width)
        adapt.isChecked = BrowserStore.adaptWidth
        adapt.setTextColor(NbPalette.textPrimary(this))
        adapt.setOnCheckedChangeListener { _, checked ->
            BrowserStore.adaptWidth = checked
            applyZoom(true)
        }
        container.addView(adapt)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_zoom)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                BrowserStore.zoomPercent = seek.progress + 50
                BrowserStore.adaptWidth = adapt.isChecked
                applyZoom(true)
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                applyZoom(false)
            }
            .show()
    }

    private fun sharePage() {
        val url = binding.web.url ?: return
        runCatching {
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = "text/plain"
            intent.putExtra(Intent.EXTRA_SUBJECT, currentTitle)
            intent.putExtra(Intent.EXTRA_TEXT, "$currentTitle\n$url")
            startActivity(Intent.createChooser(intent, getString(R.string.nobody_browser_share)))
        }
    }

    private fun savePage() {
        binding.web.evaluateJavascript(
            "(function(){return document.documentElement.outerHTML;})()"
        ) { raw ->
            val html = decodeJsString(raw)
            if (html.isBlank()) {
                NbUi.toast(this, getString(R.string.nobody_browser_save_failed))
                return@evaluateJavascript
            }
            val host = BrowserIcons.host(runCatching { binding.web.url.orEmpty() }.getOrDefault(""))
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
            val name = BrowserSave.unique(this, (if (host.isBlank()) "nobody" else host) + "-" + stamp + ".html")
            runCatching { BrowserSave.text(this, name, "text/html", html) }
                .onSuccess { NbUi.toast(this, getString(R.string.nobody_browser_save_done, name)) }
                .onFailure { NbUi.toast(this, getString(R.string.nobody_browser_save_failed) + "：" + NbErr.text(it)) }
        }
    }

    private fun downloadCurrentUrl() {
        val url = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
        if (url.isBlank() || url.startsWith("about:")) {
            NbUi.toast(this, "当前页面没有可下载的地址")
            return
        }
        if (url.startsWith("data:")) {
            saveInlineUrl(url)
            return
        }
        if (url.startsWith("blob:")) {
            NbUi.toast(this, "该地址由页面临时生成，请改用「扫描页面媒体」或「整页截图」保存")
            return
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            NbUi.toast(this, "只支持下载 http 与 https 链接")
            return
        }
        NbUi.toast(this, "正在识别文件类型…")
        NbTask.io {
            val name = NbDownloader.namingFor(url, BrowserDefaults.FALLBACK_UA)
            NbUi.postAlive(this@BrowserActivity) {
                if (isFinishing || isDestroyed) return@postAlive
                io.nekohasekai.sagernet.nobody.core.NbPerm.requestNotify(this@BrowserActivity)
                NbDownloader.start(
                    this@BrowserActivity,
                    url,
                    BrowserDefaults.FALLBACK_UA,
                    name,
                    BrowserStore.downloadThreads,
                )
                NbUi.toast(this@BrowserActivity, "已加入下载：" + name)
            }
        }
    }

    private fun saveInlineUrl(url: String) {
        runCatching {
            val comma = url.indexOf(',')
            if (comma < 0) throw IllegalStateException("地址格式不正确")
            val header = url.substring(5, comma)
            val mime = header.substringBefore(';').ifBlank { "application/octet-stream" }
            val encoded = header.contains(";base64", true)
            val payload = url.substring(comma + 1)
            val data = if (encoded) {
                android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
            } else {
                java.net.URLDecoder.decode(payload, "UTF-8").toByteArray()
            }
            val host = BrowserIcons.host(runCatching { binding.web.url.orEmpty() }.getOrDefault(""))
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
            val ext = NbDownloader.extForMime(mime)
            val name = BrowserSave.unique(this, (if (host.isBlank()) "inline" else host) + "-" + stamp + ext)
            val saved = BrowserSave.bytes(this, name, mime, data)
            NbUi.toast(this, "已保存：" + saved)
        }.onFailure {
            NbUi.toast(this, "保存失败：" + NbErr.text(it))
        }
    }

    private fun copyText(text: String) {
        BrowserClip.copy(this, text)
        NbUi.toast(this, getString(R.string.nobody_browser_link_copied))
    }

    private fun shareText(text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = "text/plain"
            intent.putExtra(Intent.EXTRA_TEXT, text)
            startActivity(Intent.createChooser(intent, getString(R.string.nobody_browser_share)))
        }
    }

    private fun captureFullPage() {
        val web = binding.web
        if (binding.startPage.visibility == View.VISIBLE || web.url.isNullOrBlank()) {
            NbUi.toast(this, getString(R.string.nobody_browser_capture_no_page))
            return
        }
        NbUi.toast(this, getString(R.string.nobody_browser_capture_start))
        BrowserCapture.longShot(this, web) { result ->
            if (isFinishing || isDestroyed) return@longShot
            val file = result.file
            if (file != null) {
                val text = if (result.reason.isBlank()) {
                    getString(R.string.nobody_browser_capture_done, file.name)
                } else {
                    result.reason + "：" + file.name
                }
                NbUi.toast(this, text)
            } else {
                NbUi.toast(this, if (result.reason.isBlank()) getString(R.string.nobody_browser_capture_save_failed) else result.reason)
            }
        }
    }

    private fun saveArchive() {
        if (binding.startPage.visibility == View.VISIBLE) {
            NbUi.toast(this, getString(R.string.nobody_browser_archive_failed))
            return
        }
        val dir = getExternalFilesDir("archive")
            ?: java.io.File(cacheDir, "archive")
        if (!dir.exists()) dir.mkdirs()
        val name = "nobody-" + System.currentTimeMillis() + ".mht"
        val file = java.io.File(dir, name)
        runCatching {
            binding.web.saveWebArchive(file.absolutePath)
            NbUi.toast(this, getString(R.string.nobody_browser_archive_done, file.absolutePath))
        }.onFailure {
            NbUi.toast(this, getString(R.string.nobody_browser_archive_failed))
        }
    }

    private val downloadReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            if (!BrowserStore.autoOpenPdf) return
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id <= 0) return
            runCatching {
                val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val mime = manager.getMimeTypeForDownloadedFile(id) ?: return
                if (!mime.contains("pdf")) return
                val uri = manager.getUriForDownloadedFile(id) ?: return
                val open = Intent(Intent.ACTION_VIEW)
                open.setDataAndType(uri, "application/pdf")
                open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(open)
            }
        }
    }

    private fun installLongPress() {
        binding.web.setOnLongClickListener {
            val result = binding.web.hitTestResult
            val extra = result.extra
            when (result.type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE,
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                    if (extra.isNullOrBlank()) return@setOnLongClickListener false
                    val linkMap = LinkedHashMap<String, NbSheet.Action>()
                    val linkActions = arrayListOf(
                            NbSheet.Action(getString(R.string.nobody_browser_open_link), R.drawable.ic_baseline_link_24) {
                                openUrl(extra)
                            },
                            NbSheet.Action(getString(R.string.nobody_browser_copy_link), R.drawable.ic_baseline_link_24) {
                                copyText(extra)
                            },
                            NbSheet.Action(getString(R.string.nobody_browser_download_page), R.drawable.ic_baseline_download_24) {
                                startDownload(extra, currentUserAgent(), "", "application/octet-stream")
                            },
                            NbSheet.Action(getString(R.string.nobody_browser_share), R.drawable.ic_baseline_link_24) {
                                shareText(extra)
                            },
                            NbSheet.Action("用其他应用打开", R.drawable.ic_baseline_android_24) {
                                if (!BrowserOpen.other(this, extra, "")) NbUi.toast(this, "没有能打开它的应用")
                            },
                            NbSheet.Action("用外置播放器播", R.drawable.ic_baseline_layers_24) {
                                if (!BrowserOpen.media(this, extra, "")) NbUi.toast(this, "没找到视频播放器")
                            },
                            NbSheet.Action("后台打开", R.drawable.ic_baseline_layers_24) {
                                openInBackground(extra)
                            },
                            NbSheet.Action("新标签打开", R.drawable.ic_baseline_layers_24) {
                                openInNewTab(extra)
                            },
                            NbSheet.Action("复制链接文字", R.drawable.ic_action_copyright) {
                                copyLinkText(extra)
                            },
                            NbSheet.Action("把这个地址做成二维码", R.drawable.ic_baseline_qrcode_24) {
                                BrowserQr.show(this, getString(R.string.nobody_browser_link_actions), extra)
                            },
                            NbSheet.Action("识别二维码", R.drawable.ic_baseline_manage_search_24) {
                                startActivity(Intent(this, BrowserScanActivity::class.java))
                            },
                        )
                    val linkIds = listOf(
                        "open_link", "copy_link", "download_page", "share", "other_app", "player",
                        "background", "new_tab", "copy_link_text", "qr_make", "qr",
                    )
                    if (linkIds.size == linkActions.size) {
                        linkIds.forEachIndexed { index, id -> linkMap[id] = linkActions[index] }
                        val pickedLinks = BrowserMenuConfig.longSelected().mapNotNull { linkMap[it] }
                        if (pickedLinks.isNotEmpty()) {
                            linkActions.clear()
                            linkActions.addAll(pickedLinks)
                        }
                    }
                    NbSheet.showMenu(
                        this,
                        getString(R.string.nobody_browser_link_actions),
                        extra,
                        linkActions,
                    )
                    true
                }
                WebView.HitTestResult.IMAGE_TYPE -> {
                    if (extra.isNullOrBlank()) return@setOnLongClickListener false
                    val imageMap = LinkedHashMap<String, NbSheet.Action>()
                    val imageActions = arrayListOf(
                            NbSheet.Action(getString(R.string.nobody_browser_open_image), R.drawable.ic_baseline_link_24) {
                                openUrl(extra)
                            },
                            NbSheet.Action("以图搜图", R.drawable.ic_baseline_manage_search_24) {
                                reverseSearch(extra)
                            },
                            NbSheet.Action("用外置播放器播", R.drawable.ic_baseline_layers_24) {
                                if (!BrowserOpen.media(this, extra, "")) NbUi.toast(this, "没找到视频播放器")
                            },
                            NbSheet.Action("用其他应用打开", R.drawable.ic_baseline_android_24) {
                                if (!BrowserOpen.other(this, extra, "")) NbUi.toast(this, "没有能打开它的应用")
                            },
                            NbSheet.Action(getString(R.string.nobody_browser_save_image), R.drawable.ic_baseline_download_24) {
                                startDownload(extra, currentUserAgent(), "", "image/*")
                            },
                            NbSheet.Action(getString(R.string.nobody_browser_copy_image), R.drawable.ic_baseline_link_24) {
                                copyText(extra)
                            },
                            NbSheet.Action("页面信息", R.drawable.ic_action_description) {
                                showPageInfo()
                            },
                            NbSheet.Action("自由复制", R.drawable.ic_action_copyright) {
                                forceCopy()
                            },
                            NbSheet.Action(if (markMode) "完成标记广告" else "标记广告", R.drawable.ic_baseline_bug_report_24) {
                                toggleMarkAd()
                            },
                            NbSheet.Action("看图模式", R.drawable.ic_baseline_manage_search_24) {
                                showImageViewer(extra)
                            },
                            NbSheet.Action("分享图片", R.drawable.ic_baseline_link_24) {
                                shareImage(extra)
                            },
                            NbSheet.Action("复制图片", R.drawable.ic_action_copyright) {
                                copyImageBitmap(extra)
                            },
                            NbSheet.Action("下载图片", R.drawable.ic_baseline_download_24) {
                                startDownload(extra, currentUserAgent(), "", "image/*")
                            },
                        )
                    val imageIds = listOf(
                        "open_image", "reverse", "player", "other_app", "save_image", "copy_image",
                        "page_info", "free_copy", "mark_ad", "viewer", "share_image", "copy_bitmap",
                        "download_image",
                    )
                    if (imageIds.size == imageActions.size) {
                        imageIds.forEachIndexed { index, id -> imageMap[id] = imageActions[index] }
                        val pickedImages = BrowserMenuConfig.longSelected().mapNotNull { imageMap[it] }
                        if (pickedImages.isNotEmpty()) {
                            imageActions.clear()
                            imageActions.addAll(pickedImages)
                        }
                    }
                    NbSheet.showMenu(
                        this,
                        getString(R.string.nobody_browser_image_actions),
                        if (extra.startsWith("data:")) null else extra,
                        imageActions,
                    )
                    true
                }
                else -> false
            }
        }
    }

    private fun openInNewTab(url: String) {
        if (url.isBlank()) return
        syncCurrentTab()
        tabs.add(TabStore.encode(url, BrowserIcons.host(url)))
        activeIndex = tabs.size - 1
        TabStore.save(tabs, activeIndex)
        openUrl(url)
    }

    private fun copyLinkText(url: String) {
        val target = BrowserPageOps.quote(url)
        val js = "(function(){var l=document.querySelectorAll('a[href]');for(var i=0;i<l.length;i++){" +
            "var a=l[i];if(a.href===$target){var t=(a.innerText||a.textContent||'').trim();if(t)return t;}}" +
            "return String(window.getSelection());})()"
        binding.web.evaluateJavascript(js) { raw ->
            val text = decodeJsString(raw)
            if (text.isBlank()) {
                NbUi.toast(this, "没取到链接文字，可先选中文字再试")
            } else {
                copyText(text)
            }
        }
    }

    private fun downloadImageToCache(url: String, done: (java.io.File?) -> Unit) {
        io.nekohasekai.sagernet.nobody.core.NbTask.io {
            val file = runCatching {
                val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 25000
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("User-Agent", currentUserAgent())
                conn.setRequestProperty("Referer", binding.web.url ?: url)
                conn.inputStream.use { input ->
                    val out = java.io.File(cacheDir, "nbimg_" + System.currentTimeMillis() + ".bin")
                    out.outputStream().use { input.copyTo(it) }
                    out
                }
            }.getOrNull()
            NbUi.postAlive(this) { done(file) }
        }
    }

    private fun showImageViewer(url: String) {
        val image = android.widget.ImageView(this)
        image.setBackgroundColor(0xFF000000.toInt())
        image.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        val dialog = android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setContentView(image)
        var scale = 1f
        val detector = android.view.ScaleGestureDetector(this, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: android.view.ScaleGestureDetector): Boolean {
                scale = (scale * d.scaleFactor).coerceIn(1f, 6f)
                image.scaleX = scale
                image.scaleY = scale
                return true
            }
        })
        image.setOnClickListener { dialog.dismiss() }
        image.setOnLongClickListener { dialog.dismiss(); true }
        image.setOnTouchListener { view, event ->
            detector.onTouchEvent(event)
            if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) view.performClick()
            true
        }
        dialog.show()
        downloadImageToCache(url) { file ->
            val bitmap = file?.let { android.graphics.BitmapFactory.decodeFile(it.absolutePath) }
            if (bitmap == null) {
                NbUi.toast(this, "这张图加载失败")
                dialog.dismiss()
            } else {
                image.setImageBitmap(bitmap)
            }
        }
    }

    private fun shareImage(url: String) {
        downloadImageToCache(url) { file ->
            if (file == null) {
                NbUi.toast(this, "图片下载失败")
                return@downloadImageToCache
            }
            runCatching {
                val uri = androidx.core.content.FileProvider.getUriForFile(this, packageName + ".cache", file)
                val intent = Intent(Intent.ACTION_SEND)
                intent.type = "image/*"
                intent.putExtra(Intent.EXTRA_STREAM, uri)
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(intent, "分享图片"))
            }.onFailure { NbUi.toast(this, "没有可分享的应用") }
        }
    }

    private fun copyImageBitmap(url: String) {
        downloadImageToCache(url) { file ->
            if (file == null) {
                NbUi.toast(this, "图片下载失败")
                return@downloadImageToCache
            }
            runCatching {
                val uri = androidx.core.content.FileProvider.getUriForFile(this, packageName + ".cache", file)
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newUri(contentResolver, "image", uri))
                NbUi.toast(this, "图片已复制")
            }.onFailure { NbUi.toast(this, "复制失败") }
        }
    }

    private fun openInBackground(url: String) {
        if (url.isBlank()) return
        val tabs = TabStore.load().toMutableList()
        tabs.add(TabStore.encode(url, BrowserIcons.host(url)))
        TabStore.save(tabs, TabStore.activeIndex(tabs.size))
        NbUi.toast(this, "已在后台新标签打开，共 " + tabs.size + " 个")
    }

    private var markMode = false

    private fun showPageInfo() {
        val url = binding.web.url.orEmpty()
        val host = BrowserIcons.host(url)
        val body = StringBuilder()
        body.append("标题：").append(currentTitle.ifBlank { "无" }).append("\n")
        body.append("地址：").append(url).append("\n")
        body.append("域名：").append(host).append("\n")
        body.append("标识：").append(binding.web.settings.userAgentString).append("\n")
        body.append("脚本：").append(if (binding.web.settings.javaScriptEnabled) "允许" else "禁止").append("\n")
        body.append("Cookie：").append(if (CookieManager.getInstance().acceptCookie()) "允许" else "禁止")
        MaterialAlertDialogBuilder(this)
            .setTitle("页面信息")
            .setMessage(body.toString())
            .setPositiveButton("复制") { _, _ -> copyText(body.toString()) }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun toggleMarkAd() {
        if (!markMode) {
            markMode = true
            NbUi.post { binding.web.evaluateJavascript(BrowserPageOps.markAdScript(), null) }
            NbUi.toast(this, "已进入标记模式：轻触页面中需要拦截的广告元素，随后长按选择「完成标记广告」")
            return
        }
        markMode = false
        binding.web.evaluateJavascript(BrowserPageOps.selectorHintScript()) { raw ->
            val selector = parseJsonString(raw)
            if (selector.isBlank()) {
                NbUi.toast(this, "尚未选中元素，请先轻触广告区域")
                return@evaluateJavascript
            }
            val rule = BrowserPageOps.cssForElement(selector)
            val old = RuleStore.custom()
            val merged = if (old.isBlank()) rule else old.trimEnd() + "\n" + rule
            RuleStore.setCustom(merged)
            RuleEngine.reload()
            NbUi.toast(this, "已加入自定义规则：" + selector)
            binding.web.reload()
        }
    }

    private fun parseJsonString(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return runCatching {
            var value: Any? = org.json.JSONTokener(raw).nextValue()
            if (value is String) value = org.json.JSONTokener(value).nextValue()
            value as? String ?: ""
        }.getOrDefault("")
    }

    private fun reverseSearch(imageUrl: String) {
        if (imageUrl.isBlank() || imageUrl.startsWith("data:")) {
            NbUi.toast(this, "这个图片是内嵌的，没法直接拿去搜")
            return
        }
        val list = BrowserReverseImage.active()
        if (list.isEmpty()) {
            NbUi.toast(this, "去「定制菜单 - 以图搜图」里打开几个站点")
            return
        }
        val labels = list.map { it.name }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("以图搜图")
            .setItems(labels) { _, which ->
                val source = list[which]
                openUrl(BrowserReverseImage.buildUri(source, imageUrl))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showFontSize() {
        val sizes = intArrayOf(80, 90, 100, 110, 120, 130, 150, 170, 200)
        val labels = sizes.map { "$it%" }.toTypedArray()
        val current = sizes.indexOfFirst { it >= BrowserStore.zoomPercent }.coerceAtLeast(2)
        MaterialAlertDialogBuilder(this)
            .setTitle("字体大小")
            .setSingleChoiceItems(labels, current) { dialog, which ->
                dialog.dismiss()
                binding.web.settings.textZoom = 100 + (sizes[which] - 100) / 2
                NbUi.toast(this, "字号已调整")
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun autofill() {
        val host = lastHost
        if (host.isBlank()) {
            NbUi.toast(this, "当前页面没有可填充的网站")
            return
        }
        val items = PasswordStore.matches(host)
        if (items.isEmpty()) {
            NbUi.toast(this, "密码管理里没有 " + host + " 的账号")
            return
        }
        val labels = items.map { it.username }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("自动填充")
            .setItems(labels) { _, which ->
                val item = items[which]
                val js = "(function(u,p){var f=document.querySelectorAll('input[type=password]');" +
                    "if(!f.length)return 'no';var pass=f[0];var scope=pass.form||document;" +
                    "var inputs=scope.querySelectorAll('input');var user=null;" +
                    "for(var i=0;i<inputs.length;i++){var t=(inputs[i].type||'').toLowerCase();" +
                    "if(t==='text'||t==='email'||t==='tel'){if(inputs[i].compareDocumentPosition(pass)&4){user=inputs[i];}}}" +
                    "if(user){user.focus();user.value=u;user.dispatchEvent(new Event('input',{bubbles:true}));}" +
                    "pass.focus();pass.value=p;pass.dispatchEvent(new Event('input',{bubbles:true}));return 'ok';})(" +
                    org.json.JSONObject.quote(item.username) + "," + org.json.JSONObject.quote(item.password) + ")"
                binding.web.evaluateJavascript(js) { result ->
                    if (result != null && result.contains("ok")) {
                        NbUi.toast(this, "已填充")
                    } else {
                        NbUi.toast(this, "页面没有密码框，已复制密码")
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("password", item.password))
                    }
                }
            }
            .show()
    }

    private fun injectPage(view: WebView, url: String?) {
        val target = url.orEmpty()
        if (!target.startsWith("http")) return
        val host = runCatching { Uri.parse(target).host ?: "" }.getOrElse { "" }
        lastHost = host
        val js = StringBuilder()
        if (BrowserStore.adBlock && SiteOptions.adblock(this, host)) {
            js.append(BrowserAdBlock.script()).append(';')
        }
        if (BrowserStore.forceZoom) js.append(FORCE_VIEWPORT_JS).append(';')
        if (BrowserStore.videoEnhance) js.append(BrowserMedia.enhanceScript()).append(';')
        if (BrowserStore.adPopupBlock) js.append(BrowserPageOps.popupBlockScript()).append(';')
        if (BrowserStore.darkSite || SiteOptions.bool(this, host, "darkSite", false)) {
            js.append(DARK_SITE_JS).append(';')
        }
        if (BrowserStore.autofill && BrowserStore.savePrompt) js.append(AUTOSAVE_JS).append(';')
        if (!BrowserStore.webRtc) js.append(WEBRTC_JS).append(';')
        if (BrowserFingerprint.enabled()) js.append(BrowserFingerprint.script()).append(';')
        if (BrowserStore.homeCss.isNotBlank()) {
            js.append("(function(){var s=document.getElementById('nb_custom_css');if(!s){s=document.createElement('style');s.id='nb_custom_css';(document.head||document.documentElement).appendChild(s);}s.textContent=")
                .append(org.json.JSONObject.quote(BrowserStore.homeCss))
                .append(";})();")
        }
        if (js.isNotEmpty()) {
            view.evaluateJavascript("(function(){" + js + "})()", null)
        }
        if (BrowserStore.readerHint) {
            view.evaluateJavascript(READER_PROBE_JS) { flag ->
                if (flag?.contains("1") == true) {
                    NbUi.toast(this, "这个页面可以进入阅读模式")
                }
            }
        }
        if (BrowserStore.scriptMaster) ScriptStore.inject(view, target)
        DevtoolsAgent.inject(view)
        applyA11y(view)
    }

    private fun handleRenderCrash() {
        if (renderCrashed) return
        renderCrashed = true
        val url = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
        if (url.isNotBlank() && !url.startsWith("about:")) BrowserStore.restoreUrl = url
        syncCurrentTab()
        NbUi.toast(this, "页面渲染进程崩溃，正在恢复")
        NbUi.post { if (!isFinishing) recreate() }
    }

    private fun applyA11y(view: WebView) {
        BrowserA11y.apply(view)
    }

    private fun homeMenu() {
        val actions = ArrayList<NbSheet.Action>()
        val current = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
        val usable = current.startsWith("http://") || current.startsWith("https://")
        if (usable) {
            actions.add(NbSheet.Action("将当前页面设为主页", emphasized = true, detail = current) {
                BrowserStore.homeUrl = current
                NbUi.toast(this, "已设为主页：" + BrowserIcons.host(current))
            })
        }
        actions.add(NbSheet.Action("输入主页地址", detail = "手动填写一个网址，打开浏览器时直接进入") {
            NbSheet.showInput(
                this,
                "主页地址",
                "留空则恢复内置首页",
                BrowserStore.homeUrl,
                "https://",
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
            }
        })
        if (BrowserStore.homeUrl.isNotBlank()) {
            actions.add(NbSheet.Action("取消自定义主页", danger = true, detail = "回到内置首页") {
                BrowserStore.homeUrl = ""
                NbUi.toast(this, "已恢复内置首页")
            })
        }
        NbSheet.showMenu(
            this,
            "主页",
            if (BrowserStore.homeUrl.isBlank()) "当前为内置首页" else "当前：" + BrowserStore.homeUrl,
            actions,
            searchable = false,
        )
    }

    private fun toggleThirdPartyCookie() {
        val next = !BrowserStore.thirdPartyCookie
        BrowserStore.thirdPartyCookie = next
        runCatching {
            android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(binding.web, next)
        }
        io.nekohasekai.sagernet.nobody.core.NbEventLog.record(if (next) "[隐私] 允许跨站 Cookie" else "[隐私] 拦截跨站 Cookie")
        NbUi.toast(this, if (next) "已允许第三方 Cookie，刷新后生效" else "已拦截第三方 Cookie，刷新后生效")
        if (!next) {
            NbSheet.showConfirm(
                this,
                "需要刷新页面吗",
                "新的 Cookie 策略在下次加载页面时生效，部分站点的登录状态可能失效。",
                "刷新",
                "稍后",
            ) { reloadNow() }
        }
    }

    private fun reloadNow() {
        runCatching { binding.web.reload() }
    }

    private fun readPage() {
        if (BrowserTts.speaking()) {
            ttsMenu()
            return
        }
        binding.web.evaluateJavascript(BrowserTts.SCRIPT_EXTRACT) { raw ->
            val text = runCatching {
                val decoded = if (raw.isNullOrBlank() || raw == "null") "" else {
                    if (raw.startsWith("\"") && raw.endsWith("\"")) {
                        org.json.JSONTokener(raw).nextValue().toString()
                    } else {
                        raw
                    }
                }
                decoded.replace(Regex("\\s+"), " ").trim()
            }.getOrDefault("")
            if (text.isBlank()) {
                NbUi.toast(this, "当前页面没有可朗读的文字")
                return@evaluateJavascript
            }
            val failure = BrowserTts.speak(this, text, currentTitle)
            if (failure != null) {
                NbUi.toast(this, failure)
            } else {
                NbUi.toast(this, "开始朗读 · 语速 " + BrowserStore.ttsRate + "%")
            }
        }
    }

    private fun ttsMenu() {
        val actions = ArrayList<NbSheet.Action>()
        val state = BrowserTts.state()
        if (state == BrowserTts.STATE_SPEAKING) {
            actions.add(NbSheet.Action("暂停朗读", emphasized = true) {
                if (BrowserTts.pause()) NbUi.toast(this, "已暂停") else NbUi.toast(this, "暂停失败")
            })
        }
        if (state == BrowserTts.STATE_PAUSED) {
            actions.add(NbSheet.Action("继续朗读", emphasized = true) {
                if (BrowserTts.resume()) NbUi.toast(this, "继续朗读") else NbUi.toast(this, "没有可继续的内容")
            })
        }
        actions.add(NbSheet.Action("停止朗读", danger = true) {
            BrowserTts.stop()
            NbUi.toast(this, "已停止朗读")
        })
        actions.add(NbSheet.Action("重新朗读本页", detail = "从头开始读当前页面正文") {
            BrowserTts.stop()
            readPage()
        })
        actions.add(NbSheet.Action("朗读设置", detail = "语速、音调与系统语音引擎") {
            showTtsSettings()
        })
        NbSheet.showMenu(this, "语音朗读", BrowserTts.describe(), actions, searchable = false)
    }

    private fun showTtsSettings() {
        val actions = ArrayList<NbSheet.Action>()
        val rates = listOf(60, 80, 100, 120, 150, 180)
        for (rate in rates) {
            actions.add(NbSheet.Action(
                "语速 " + rate + "%",
                checked = BrowserStore.ttsRate == rate,
                detail = if (rate <= 80) "慢速，适合听长文" else if (rate >= 150) "快速" else "标准",
            ) {
                BrowserStore.ttsRate = rate
                NbUi.toast(this, "语速已设为 " + rate + "%")
                if (BrowserTts.state() == BrowserTts.STATE_PAUSED) BrowserTts.resume()
            })
        }
        actions.add(NbSheet.Action("自定义语速", detail = "输入 40 到 220 之间的数值") {
            NbSheet.showInput(
                this,
                "自定义语速",
                "数值越大越快，标准为 100",
                BrowserStore.ttsRate.toString(),
                "例如 130",
                confirm = "保存",
            ) { value ->
                val parsed = value.trim().toIntOrNull()
                if (parsed == null) {
                    NbUi.toast(this, "请输入数字")
                } else {
                    BrowserStore.ttsRate = parsed
                    NbUi.toast(this, "语速已设为 " + BrowserStore.ttsRate + "%")
                }
            }
        })
        actions.add(NbSheet.Action("系统语音设置", detail = "更换语音包、下载离线语音") {
            runCatching {
                startActivity(Intent("com.android.settings.TTS_SETTINGS"))
            }.onFailure {
                runCatching { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
                NbUi.toast(this, "请在系统设置的语音合成中调整")
            }
        })
        NbSheet.showMenu(this, "朗读设置", BrowserTts.describe(), actions, searchable = false)
    }


    private fun showVideoSpeed() {
        val labels = BrowserMedia.speeds.map { BrowserMedia.speedLabel(it) }.toTypedArray()
        val current = BrowserMedia.speeds.indexOfFirst { it == BrowserStore.videoSpeed }
        MaterialAlertDialogBuilder(this)
            .setTitle("视频倍速")
            .setSingleChoiceItems(labels, if (current < 0) 2 else current) { dialog, which ->
                BrowserStore.videoSpeed = BrowserMedia.speeds[which]
                binding.web.evaluateJavascript(BrowserMedia.speedScript(BrowserStore.videoSpeed), null)
                NbUi.toast(this, "已设置为 " + labels[which])
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            NbUi.toast(this, "系统版本过低，不支持小窗播放")
            return
        }
        if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            NbUi.toast(this, "当前系统没有开启小窗播放能力")
            return
        }
        binding.web.evaluateJavascript(BrowserMedia.probeScript()) { raw ->
            val text = raw?.replace("\"", "")?.trim() ?: ""
            if (text == "none" || text.isBlank() || text == "null") {
                NbUi.toast(this, "当前页面没有找到视频")
                return@evaluateJavascript
            }
            val size = text.substringBefore("|")
            val width = size.substringBefore("x").toIntOrNull() ?: 16
            val height = size.substringAfter("x").toIntOrNull() ?: 9
            val ratio = if (width > 0 && height > 0) {
                val value = width.toFloat() / height.toFloat()
                android.util.Rational(
                    if (value > 2.39f) 239 else if (value < 0.42f) 42 else (value * 100).toInt(),
                    100,
                )
            } else {
                android.util.Rational(16, 9)
            }
            binding.web.evaluateJavascript(
                "(function(){var v=document.querySelector('video');if(v){try{v.scrollIntoView({block:'center'});}catch(e){}}})()",
                null,
            )
            binding.topBar.visibility = View.GONE
            binding.bottomBar.visibility = View.GONE
            runCatching {
                val builder = android.app.PictureInPictureParams.Builder().setAspectRatio(ratio)
                if (Build.VERSION.SDK_INT >= 31) builder.setAutoEnterEnabled(true)
                enterPictureInPictureMode(builder.build())
            }.onFailure { NbUi.toast(this, "进入小窗失败：" + NbErr.text(it)) }
        }
    }

    private fun tidyOverlay() {
        runCatching {
            binding.web.evaluateJavascript(BrowserPageOps.overlayCleanScript()) { raw ->
                val hit = raw?.trim()?.replace("\"", "")?.toIntOrNull() ?: 0
                NbUi.toast(this, if (hit > 0) "已隐藏 " + hit + " 个遮挡浮层" else "当前页面没有发现遮挡浮层")
            }
        }
    }

    private fun scanPageMedia() {
        runCatching {
            binding.web.evaluateJavascript(BrowserPageOps.mediaScanScript()) { raw ->
                val list = parseMediaList(raw)
                if (list.isEmpty()) {
                    NbUi.toast(this, "本页没有直接可取的媒体地址，可试试「资源嗅探」")
                    return@evaluateJavascript
                }
                showMediaList(list)
            }
        }
    }

    private data class PageMedia(val url: String, val kind: String)

    private fun parseMediaList(raw: String?): List<PageMedia> {
        if (raw.isNullOrBlank() || raw == "null") return emptyList()
        val json = runCatching { org.json.JSONArray(org.json.JSONTokener(raw).nextValue() as String) }.getOrNull()
            ?: return emptyList()
        val out = ArrayList<PageMedia>()
        for (i in 0 until json.length()) {
            val item = json.optJSONObject(i) ?: continue
            val url = item.optString("u")
            if (url.isBlank()) continue
            out.add(PageMedia(url, item.optString("t").ifBlank { "media" }))
        }
        return out
    }

    private fun showMediaList(list: List<PageMedia>) {
        val actions = ArrayList<NbSheet.Action>()
        for ((index, media) in list.withIndex()) {
            val name = NbFiles.typeLabel(media.url.substringBefore('?').substringAfterLast('/', "媒体")).ifBlank { "媒体" }
            actions.add(NbSheet.Action(
                "第 " + (index + 1) + " 个 · " + name,
                R.drawable.ic_baseline_download_24,
                emphasized = index == 0,
                detail = media.url,
            ) { showMediaAction(media) })
        }
        NbSheet.showMenu(this, "页面媒体", "共 " + list.size + " 条可直接取用的地址", actions, searchable = true)
    }

    private fun showMediaAction(media: PageMedia) {
        val actions = listOf(
            NbSheet.Action("下载到本机", R.drawable.ic_baseline_download_24, emphasized = true) {
                val fileName = NbDownloader.suggestName(media.url, null, null)
                startDownload(media.url, currentUserAgent(), "", NbFiles.mimeOf(fileName))
            },
            NbSheet.Action("复制地址", R.drawable.ic_baseline_link_24) { copyText(media.url) },
            NbSheet.Action("生成二维码", R.drawable.ic_baseline_qrcode_24) {
                BrowserQr.show(this, "媒体地址", media.url)
            },
            NbSheet.Action("用其它应用打开", R.drawable.ic_baseline_android_24) {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(media.url))) }
            },
            NbSheet.Action("在内核中播放", R.drawable.ic_baseline_layers_24) {
                binding.web.loadUrl(media.url)
            },
        )
        NbSheet.showMenu(this, "媒体地址", media.url, actions, searchable = false)
    }

    private fun showVideoDownload() {
        startActivity(Intent(this, BrowserSniffActivity::class.java).putExtra(BrowserSniffActivity.EXTRA_KIND, "媒体"))
    }

    private fun showOrientation() {
        val modes = intArrayOf(
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR,
        )
        val labels = arrayOf("跟随系统", "锁定竖屏", "锁定横屏", "自动旋转")
        MaterialAlertDialogBuilder(this)
            .setTitle("屏幕方向")
            .setItems(labels) { _, which ->
                BrowserStore.orientation = which
                requestedOrientation = modes[which]
            }
            .show()
    }

    private fun showQuickPanel() = showToolPanel()

    private fun showWorkbench() = showToolPanel()

    private fun openSitePermissions() {
        val host = runCatching { android.net.Uri.parse(binding.web.url.orEmpty()).host.orEmpty() }.getOrDefault("")
        if (host.isBlank()) {
            NbUi.toast(this, "先打开一个网页再管理站点权限")
            return
        }
        siteSettingsLauncher.launch(
            BrowserSiteSettingsActivity.intentOf(this, BrowserSiteSettingsActivity.MODE_PERMS, host),
        )
    }

    private fun showToolPanel() {
        val items = arrayListOf<NbSheet.BoardItem>()
        items.add(
            NbSheet.BoardItem(
                "全文搜索",
                "搜功能、开关、说明，直接跳到那个页面并高亮那一行",
                R.drawable.ic_baseline_manage_search_24,
                "搜索",
            ) { BrowserSearchIndex.present(this) }
        )
        items.add(NbSheet.BoardItem("页内查找", "在当前页面中定位文字", R.drawable.ic_baseline_manage_search_24, "搜索") { showFind() })
        items.add(NbSheet.BoardItem("扫一扫", "扫描二维码或条形码，识别结果在本页打开", R.drawable.ic_nobody_scan, "搜索") {
            startActivity(Intent(this, BrowserScanActivity::class.java))
        })
        items.add(NbSheet.BoardItem("返回上一页", "回到本标签的上一个页面", R.drawable.baseline_arrow_back_24, "导航") { goBack() })
        items.add(NbSheet.BoardItem("前进下一页", "回到本标签的下一个页面", R.drawable.baseline_arrow_forward_24, "导航") {
            if (binding.web.canGoForward()) binding.web.goForward()
        })
        items.add(NbSheet.BoardItem(
            "最近关闭",
            "重新打开最近关闭的标签页",
            R.drawable.ic_baseline_layers_24,
            "导航",
            if (BrowserRecent.size() > 0) BrowserRecent.size().toString() else null,
        ) { showRecentClosed() })
        items.add(NbSheet.BoardItem("刷新页面", "重新加载当前页面内容", R.drawable.ic_baseline_refresh_24, "导航") {
            if (binding.startPage.visibility == View.VISIBLE) loadHome() else binding.web.reload()
        })
        items.add(NbSheet.BoardItem("自动刷新", "按间隔重新加载当前页面", R.drawable.ic_baseline_shutter_speed_24, "导航") { showAutoRefresh() })
        items.add(
            NbSheet.BoardItem(
                "下拉刷新",
                if (BrowserStore.pullRefresh) "只从页面顶部区域下拉才刷新，拖动页面元素不会误触" else "已关闭，下拉不再刷新页面",
                R.drawable.ic_baseline_refresh_24,
                "导航",
                onOff(BrowserStore.pullRefresh),
                active = BrowserStore.pullRefresh,
            ) { togglePullRefresh() }
        )

        items.add(NbSheet.BoardItem("翻译本页", "按段落翻译当前页面文字", R.drawable.baseline_translate_24, "页面增强") { translatePage() })
        items.add(NbSheet.BoardItem("恢复原文", "撤销本页译文，还原原始文本", R.drawable.ic_action_copyright, "页面增强") {
            BrowserTranslator.restore(binding.web)
            NbUi.toast(this, "已撤销本页译文")
        })
        items.add(NbSheet.BoardItem(
            if (readerOn) "退出阅读模式" else "阅读模式",
            "去掉广告与导航，仅保留正文",
            R.drawable.ic_action_description,
            "页面增强",
        ) { toggleReader() })
        items.add(
            NbSheet.BoardItem(
                "电脑版网站",
                "点击切换桌面版与手机版标识，开启时磁贴显示主题色",
                R.drawable.ic_nobody_desktop_24,
                "页面增强",
                badge = if (desktopEnabled()) "已启用" else null,
                active = desktopEnabled(),
            ) {
                toggleDesktop()
                showToolPanel()
            },
        )
        items.add(NbSheet.BoardItem("字体大小", "调整网页正文字号", R.drawable.baseline_wrap_text_24, "页面增强") { showFontSize() })
        items.add(NbSheet.BoardItem("页面缩放", "按百分比缩放当前页面", R.drawable.ic_nobody_zoom_24, "页面增强") { showZoomDialog() })
        items.add(NbSheet.BoardItem("屏幕方向", "锁定竖屏、横屏或自动旋转", R.drawable.ic_nobody_rotation_24, "页面增强") { showOrientation() })
        items.add(NbSheet.BoardItem("本页广告拦截", "查看并调整当前站点的拦截规则", R.drawable.ic_baseline_bug_report_24, "页面增强") {
            startActivity(Intent(this, BrowserAdBlockActivity::class.java))
        })
        items.add(NbSheet.BoardItem("页面增强开关", "手势、长按与页面注入的综合开关", R.drawable.ic_action_settings, "页面增强") {
            startActivity(Intent(this, BrowserExtrasActivity::class.java))
        })

        items.add(NbSheet.BoardItem(
            "视频倍速",
            "调整当前页面视频的播放速度",
            R.drawable.ic_baseline_speed_24,
            "媒体",
            BrowserMedia.speedLabel(BrowserStore.videoSpeed),
        ) { showVideoSpeed() })
        items.add(NbSheet.BoardItem("小窗播放", "将当前页面切换到画中画窗口", R.drawable.ic_baseline_fullscreen_24, "媒体") { enterPip() })
        items.add(NbSheet.BoardItem(
            if (BrowserTts.speaking()) "朗读控制" else "朗读网页",
            if (BrowserTts.speaking()) BrowserTts.describe() else "用系统语音朗读当前页面正文，支持暂停与停止",
            R.drawable.ic_action_description,
            "媒体",
        ) { readPage() })
        items.add(NbSheet.BoardItem("视频下载", "解析并保存当前页面中的视频", R.drawable.ic_nobody_file_video, "媒体") { showVideoDownload() })
        items.add(NbSheet.BoardItem("扫描页面媒体", "读取页面里的视频、音频与媒体链接，逐条下载或复制", R.drawable.ic_image_photo, "媒体") { scanPageMedia() })
        items.add(NbSheet.BoardItem("清理遮挡浮层", "隐藏盖住正文的全屏广告层，只处理当前页面", R.drawable.ic_baseline_bug_report_24, "媒体") { tidyOverlay() })

        items.add(NbSheet.BoardItem("整页截图", "将当前完整页面保存为长图", R.drawable.ic_nobody_file_image, "提取与分享") { captureFullPage() })
        items.add(NbSheet.BoardItem("存为稍后读", "保存当前页面供稍后阅读", R.drawable.ic_nobody_star, "提取与分享") {
            val url = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
            if (url.isBlank() || url.startsWith("about:")) {
                NbUi.toast(this, "当前页面无可保存地址")
            } else if (BrowserReadLater.add(url, currentTitle)) {
                captureReadLaterSnapshot(url)
                NbUi.toast(this, "已加入稍后读")
            } else {
                NbUi.toast(this, "该页面已在稍后读列表中")
            }
        })
        items.add(NbSheet.BoardItem("分享本页", "通过系统分享当前页面链接", R.drawable.ic_baseline_link_24, "提取与分享") { sharePage() })
        items.add(NbSheet.BoardItem("本页二维码", "把当前页面地址生成二维码，可保存到相册或直接分享", R.drawable.ic_baseline_qrcode_24, "提取与分享") {
            val url = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
            if (url.isBlank() || url.startsWith("about:")) {
                NbUi.toast(this, "当前页面没有可编码的地址")
            } else {
                BrowserQr.show(this, currentTitle.ifBlank { BrowserIcons.host(url) }, url)
            }
        })
        items.add(NbSheet.BoardItem("复制链接", "将当前页面地址复制到剪贴板", R.drawable.ic_baseline_link_24, "提取与分享") {
            val url = binding.web.url ?: return@BoardItem
            copyText(url)
        })
        items.add(NbSheet.BoardItem("下载本页", "把当前链接当成文件下载，网页、安装包、脚本、无后缀都能下", R.drawable.ic_baseline_download_24, "提取与分享") { downloadCurrentUrl() })
        items.add(NbSheet.BoardItem("保存网页源码", "把当前页面的 HTML 源码另存为文件", R.drawable.ic_baseline_save_24, "提取与分享") { savePage() })
        items.add(NbSheet.BoardItem("打印为 PDF", "生成当前页面的 PDF 文件", R.drawable.ic_baseline_save_24, "提取与分享") { printPage() })
        items.add(NbSheet.BoardItem("用其它应用打开", "将当前链接交由外部应用处理", R.drawable.ic_baseline_android_24, "提取与分享") { openInOtherApp() })

        items.add(NbSheet.BoardItem("文件管理", "浏览与整理本机文件；双链文件、存储管理、全机搜索、远程存储都在这个入口里", R.drawable.ic_baseline_folder_24, "本机") {
            if (BrowserStore.fsDual) {
                startActivity(Intent(this, BrowserDualActivity::class.java))
            } else {
                startActivity(Intent(this, BrowserFilesActivity::class.java))
            }
        })
        items.add(NbSheet.BoardItem("应用管理", "查看已装应用，停用、卸载、清除数据；权限管理、应用商店都在这个入口里", R.drawable.ic_baseline_apps_24, "本机") {
            startActivity(Intent(this, BrowserAppsActivity::class.java))
        })
        items.add(NbSheet.BoardItem("进程与内存", "查看运行中的应用与服务、PSS 与 RSS 占用，五种模式清理内存", R.drawable.ic_baseline_view_list_24, "本机") {
            startActivity(Intent(this, BrowserMemoryActivity::class.java))
        })
        items.add(NbSheet.BoardItem("系统管理", "网络、显示、电源、安装类系统开关，设备操作与 Dhizuku 设备所有者策略", R.drawable.ic_baseline_shutter_speed_24, "本机") {
            startActivity(Intent(this, BrowserSystemActivity::class.java))
        })
        items.add(NbSheet.BoardItem("终端", "命令行工具，可安装 Alpine Linux 环境，支持提权身份执行", R.drawable.ic_baseline_code_24, "本机") {
            startActivity(Intent(this, BrowserTerminalActivity::class.java))
        })
        items.add(NbSheet.BoardItem("提权与权限", "Root、Shizuku、Dhizuku 通道状态与稳定性策略", R.drawable.ic_baseline_security_24, "本机") {
            startActivity(Intent(this, BrowserPrivilegeActivity::class.java))
        })
        items.add(NbSheet.BoardItem("运行状态", "内存、线程、页面内核、下载与存储的结构化看板", R.drawable.ic_baseline_view_list_24, "运行") {
            startActivity(Intent(this, BrowserRuntimeActivity::class.java))
        })
        items.add(NbSheet.BoardItem("内存明细", "逐个进程看 PSS、RSS、前后台与可清理项", R.drawable.ic_baseline_layers_24, "运行") {
            startActivity(Intent(this, BrowserMemoryActivity::class.java))
        })
        items.add(NbSheet.BoardItem("缓存清理", "清网页缓存并回收可释放的图片与页面缓存", R.drawable.ic_baseline_bug_report_24, "运行") {
            runCatching { android.webkit.WebView(this).clearCache(true) }
            io.nekohasekai.sagernet.nobody.core.NbMem.release(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
            NbUi.toast(this, "已清理缓存并回收内存")
        })
        items.add(NbSheet.BoardItem("网站证书", "查看当前站点的证书信息", R.drawable.ic_action_lock, "站点与调试") {
            startActivity(Intent(this, BrowserCertificateActivity::class.java))
        })
        items.add(NbSheet.BoardItem("资源嗅探", "抓取当前页面中的媒体与文件地址", R.drawable.ic_baseline_layers_24, "站点与调试") {
            startActivity(Intent(this, BrowserSniffActivity::class.java))
        })
        items.add(NbSheet.BoardItem(
            "抓包与改包",
            "记录全部请求，重放看回包，改方法头体与回包，拦截停止发包，导入导出 HAR",
            R.drawable.ic_baseline_security_24,
            "站点与调试",
            if (BrowserStore.tapEnabled) "记录中" else null,
            active = BrowserStore.tapEnabled,
        ) { startActivity(Intent(this, BrowserNetTapActivity::class.java)) })
        items.add(NbSheet.BoardItem("开发者工具", "查看控制台、网络与页面源码", R.drawable.ic_baseline_code_24, "站点与调试") { showDevtools() })
        items.add(NbSheet.BoardItem("注入脚本", "管理注入脚本，脚本大全在页面右上角一键进入", R.drawable.ic_baseline_code_24, "站点与调试") {
            startActivity(Intent(this, BrowserScriptsActivity::class.java))
        })
        items.add(NbSheet.BoardItem(
            if (editMode) "关闭编辑模式" else "编辑模式",
            "点元素直接拖动、改字、缩放、透明、删除；可改数值与锁定",
            R.drawable.ic_image_edit,
            "站点与调试",
            if (editMode) "已开启" else null,
            active = editMode,
        ) { showEditPanel() })
        items.add(NbSheet.BoardItem("AI 解读本页", "由模型读取当前页面并执行操作", R.drawable.ic_action_description, "站点与调试") {
            startActivity(Intent(this, BrowserAiAssistantActivity::class.java))
        })
        items.add(NbSheet.BoardItem(
            "站点权限",
            "摄像头、麦克风、定位、剪贴板等站点授权，按站点单独查看与重置",
            R.drawable.ic_action_lock,
            "站点与调试",
        ) { openSitePermissions() })
        items.add(NbSheet.BoardItem(
            "页面信息",
            "当前页面的标题、地址、证书与加载状态",
            R.drawable.ic_baseline_view_list_24,
            "站点与调试",
        ) { showPageInfo() })
        items.add(NbSheet.BoardItem(
            if (BrowserStore.homeUrl.isBlank()) "设为主页" else "修改主页",
            if (BrowserStore.homeUrl.isBlank()) "把当前页面设为打开浏览器时的主页" else "当前主页：" + BrowserStore.homeUrl,
            R.drawable.ic_baseline_home_24,
            "站点与调试",
        ) { homeMenu() })
        items.add(NbSheet.BoardItem(
            "第三方 Cookie",
            if (BrowserStore.thirdPartyCookie) "当前允许跨站 Cookie，点击改为拦截" else "当前已拦截跨站 Cookie，点击改为允许",
            R.drawable.ic_action_lock,
            "站点与调试",
        ) { toggleThirdPartyCookie() })
        items.add(NbSheet.BoardItem(
            getString(R.string.nobody_browser_open_local),
            "打开设备中的本地网页文件",
            R.drawable.ic_baseline_code_24,
            "站点与调试",
        ) { openLocalHtml() })
        items.add(NbSheet.BoardItem("添加到首页", "将当前站点加入首页快捷入口", R.drawable.ic_baseline_home_24, "站点与调试") { addToQuick() })
        items.add(NbSheet.BoardItem(
            if (gameMode) "退出游戏模式" else "游戏模式",
            "屏蔽误触手势，适用于全屏与游戏场景",
            R.drawable.ic_baseline_layers_24,
            "站点与调试",
        ) { toggleGameMode() })
        items.add(NbSheet.BoardItem(
            "网页排版异常？修复显示",
            "样式丢失、图片全裂时，把当前站点的图片、脚本、拦截与混合内容恢复默认并重新加载",
            R.drawable.ic_baseline_refresh_24,
            "站点与调试",
        ) { repairSite() })

        NbSheet.showBoard(
            this,
            "页面工具",
            "点图标直接用，长按看说明；全局设置在菜单里",
            items,
            headerIcon = R.drawable.ic_baseline_layers_24,
            searchHint = "搜工具：翻译、截图、下载、脚本…",
        )
    }

    private var editMode = false

    private fun pageEditable(): Boolean {
        val now = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
        return binding.startPage.visibility != View.VISIBLE && now.isNotBlank() && now != "about:blank"
    }

    private fun withEditApi(after: () -> Unit) {
        val web = binding.web
        io.nekohasekai.sagernet.nobody.core.NbWebEdit.inject(web, this) {
            if (isFinishing || isDestroyed) return@inject
            after()
        }
    }

    private fun toggleEditMode() {
        if (!pageEditable()) {
            NbUi.toast(this, "先打开一个网页再开启编辑模式")
            return
        }
        withEditApi {
            io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "toggle") { result ->
                val on = result?.optBoolean("mode") == true
                editMode = on
                applyPullRefresh()
                NbUi.toast(this, if (on) "编辑模式已开启 · 按住元素即可拖动" else "编辑模式已关闭")
            }
        }
    }

    private fun showEditPanel() {
        if (!pageEditable()) {
            NbUi.toast(this, "先打开一个网页再使用编辑模式")
            return
        }
        val items = ArrayList<NbSheet.BoardItem>()
        items.add(
            NbSheet.BoardItem("使用教程", "六步学会改页面、改数值与锁定", R.drawable.ic_action_description, "编辑") {
                NbSheet.showDetail(
                    this,
                    "网页编辑模式",
                    "点一次开启，再点一次关闭，改动只在本页有效",
                    listOf(
                        "第一步 开启编辑模式：当前页面所有可改元素出现绿色虚线框，点一下选中，选中框变实线。",
                        "第二步 选中的元素下方出现工具条：拖动、改文字、放大、缩小、透明、删除、改属性、改样式、上移下移一层、还原。",
                        "第三步 拖动：按住元素直接拖到新位置，按钮、卡片、广告层都能挪；删除后同层自动补齐。",
                        "第四步 改文字：选中元素后点「改文字」，填新内容即可，正文、标题、按钮文案都支持。",
                        "第五步 改数值：进「页面数据台」，全局变量、对象属性、本地存储与会话存储都会列出来，点条目可改值、改值并锁定、解除锁定。",
                        "第六步 锁定：锁定后页面脚本再改写这个值也会被固定住，用来保持金币、属性、等级不被回写。",
                        "字符判定：有些游戏用字符串判断状态，例如 owned 写成 1 或 true，直接在数据台里把字符串改成目标值即可生效。",
                        "网络联动：页面脚本发出的请求可在「网络拦截」里查看、改上行内容、按地址改回包，也能直接停止发包。",
                        "整页生效：改完不必重开页面，点击页面空白处取消选中即可继续操作；撤销上一次改动在面板最下方。",
                    ),
                )
            }
        )
        items.add(
            NbSheet.BoardItem(
                if (editMode) "关闭编辑模式" else "开启编辑模式",
                "页面元素出现虚线框，可拖动、改字、缩放、透明、删除",
                R.drawable.ic_image_edit,
                "编辑",
                if (editMode) "已开启" else null,
                active = editMode,
            ) { toggleEditMode() }
        )
        items.add(
            NbSheet.BoardItem("标记全部元素", "给页面所有元素加虚线框，看清哪些能改", R.drawable.ic_baseline_layers_24, "编辑") {
                withEditApi {
                    io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "boxes") { result ->
                        val count = result?.optInt("count") ?: 0
                        NbUi.toast(this, "已标记 " + count + " 个元素")
                    }
                }
            }
        )
        items.add(
            NbSheet.BoardItem("选中元素", "按 CSS 选择器或文字内容定位元素", R.drawable.ic_baseline_manage_search_24, "编辑") {
                NbSheet.showInput(this, "选中元素", "选择器如 #app .card，或直接写页面上的一段文字", "", "输入后回车", onSave = { text ->
                    if (text.isBlank()) return@showInput
                    withEditApi {
                        val args = org.json.JSONObject()
                        if (text.trim().startsWith("#") || text.trim().startsWith(".") || text.contains(">")) {
                            args.put("sel", text.trim())
                        } else {
                            args.put("text", text.trim())
                        }
                        io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "select", args) { result ->
                            val desc = result?.optString("desc").orEmpty()
                            NbUi.toast(this, if (result?.optBoolean("ok") == true) "已选中 " + desc else "没找到这个元素")
                            if (result?.optBoolean("ok") == true) editMode = true
                        }
                    }
                })
            }
        )
        items.add(
            NbSheet.BoardItem("文字批量替换", "整页替换文字，广告位、标题、按钮文案都能改", R.drawable.ic_action_description, "编辑") {
                NbSheet.showInput(this, "替换文字", "先填要查找的文字，下一步填新内容", "", "查找内容", onSave = { find ->
                    if (find.isEmpty()) return@showInput
                    withEditApi {
                        val args = org.json.JSONObject()
                        args.put("find", find)
                        io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "replace", args) { probe ->
                            val hit = probe?.optInt("count") ?: 0
                            NbUi.toast(this, "找到 " + hit + " 处，准备替换")
                            NbSheet.showInput(this, "替换为", "留空表示删除这些文字", "", "新文字", onSave = { repl ->
                                val args2 = org.json.JSONObject()
                                args2.put("find", find)
                                args2.put("repl", repl)
                                args2.put("scope", "all")
                                withEditApi {
                                    io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "replace", args2) { done ->
                                        val n = done?.optInt("count") ?: 0
                                        NbUi.toast(this, "已替换 " + n + " 处")
                                    }
                                }
                            })
                        }
                    }
                })
            }
        )
        items.add(
            NbSheet.BoardItem("页面数据台", "扫描网页里的数值与字符，改值、锁定值，适用于 H5 游戏", R.drawable.ic_baseline_view_list_24, "数据") {
                showDataPanel()
            }
        )
        items.add(
            NbSheet.BoardItem("网络拦截", "记录上下行请求，改包体、改回包、停止发包", R.drawable.nobody_ic_sync, "网络") {
                showNetPanel()
            }
        )
        items.add(
            NbSheet.BoardItem("执行 JS", "在页面里直接跑一段脚本", R.drawable.ic_baseline_code_24, "调试") {
                NbSheet.showInput(this, "执行 JS", "在页面上下文执行，返回结果会显示出来", "", "例如 document.title", multiline = true, onSave = { code ->
                    if (code.isBlank()) return@showInput
                    withEditApi {
                        val args = org.json.JSONObject()
                        args.put("code", code)
                        args.put("max", 4000)
                        io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "eval", args) { result ->
                            val ok = result?.optBoolean("ok") == true
                            val text = if (ok) result?.optString("value").orEmpty() else result?.optString("err").orEmpty()
                            NbSheet.showDetail(this, "执行结果", if (ok) "成功" else "失败", listOf(text.ifBlank { "（空）" }))
                        }
                    }
                })
            }
        )
        items.add(
            NbSheet.BoardItem("撤销上一次改动", "回退最近一次元素改动", R.drawable.baseline_undo_24, "调试") {
                withEditApi {
                    io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "undo") { result ->
                        NbUi.toast(this, if (result?.optBoolean("ok") == true) "已撤销" else "没有可撤销的改动")
                    }
                }
            }
        )
        items.add(
            NbSheet.BoardItem("刷新并清空改动", "重新加载页面，所有改动消失", R.drawable.ic_baseline_refresh_24, "调试") {
                editMode = false
                binding.web.reload()
            }
        )
        NbSheet.showBoard(
            this,
            "编辑模式",
            "点页面元素直接改；数据台可改数值与锁定，网络可改包",
            items,
            headerIcon = R.drawable.ic_image_edit,
            searchHint = "搜功能：拖动、改字、数值、锁定、拦截",
        )
    }

    private fun showDataPanel() {
        withEditApi {
            val args = org.json.JSONObject()
            args.put("limit", 400)
            io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "nums", args) { result ->
                val list = result?.optJSONArray("list")
                if (list == null || list.length() == 0) {
                    NbUi.toast(this, "没扫到可改的数据，可先执行 JS 手动定位")
                    return@call
                }
                val all = ArrayList<org.json.JSONObject>()
                for (i in 0 until list.length()) {
                    list.optJSONObject(i)?.let { all.add(it) }
                }
                val groups = LinkedHashMap<String, MutableList<org.json.JSONObject>>()
                for (item in all) {
                    val path = item.optString("path")
                    val head = when {
                        path.startsWith("localStorage::") -> "本地存储"
                        path.startsWith("sessionStorage::") -> "会话存储"
                        path.contains('.') -> "对象 " + path.substringBefore('.')
                        else -> "全局变量"
                    }
                    groups.getOrPut(head) { ArrayList() }.add(item)
                }
                val items = ArrayList<NbSheet.BoardItem>()
                for ((group, rows) in groups) {
                    for (item in rows.take(120)) {
                        val path = item.optString("path")
                        val value = item.opt("value")
                        val kind = item.optString("kind")
                        val isLocked = item.optBoolean("locked")
                        items.add(
                            NbSheet.BoardItem(
                                path,
                                (if (kind == "str") "字符 · " else "数值 · ") + value.toString(),
                                if (isLocked) R.drawable.ic_action_lock else R.drawable.ic_nobody_edit_24,
                                group,
                                if (isLocked) "已锁定" else null,
                                active = isLocked,
                            ) { editDataValue(path, value.toString(), isLocked) }
                        )
                    }
                }
                if (items.isEmpty()) {
                    NbUi.toast(this, "没扫到可改的数据")
                    return@call
                }
                NbSheet.showBoard(
                    this,
                    "页面数据台",
                    "共 " + all.size + " 项 · 点一项改值或锁定",
                    items,
                    headerIcon = R.drawable.ic_baseline_view_list_24,
                    searchHint = "搜变量名：金币、等级、hp",
                )
            }
        }
    }

    private fun editDataValue(path: String, current: String, isLocked: Boolean) {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action("改值", detail = "当前：" + current) {
            NbSheet.showInput(this, path, "输入新值，数字或字符串都行", current, "新值", onSave = { text ->
                val args = org.json.JSONObject()
                args.put("path", path)
                args.put("value", coerceValue(text))
                withEditApi {
                    io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "set", args) { result ->
                        NbUi.toast(this, if (result?.optBoolean("ok") == true) "已改值并写回页面" else "写入失败，可能变量是只读的")
                    }
                }
            })
        })
        actions.add(NbSheet.Action("改值并锁定", detail = "页面自己刷新也改不回去") {
            NbSheet.showInput(this, path, "锁定后页面赋值会被忽略", current, "锁定值", onSave = { text ->
                val value = coerceValue(text)
                val args = org.json.JSONObject()
                args.put("path", path)
                args.put("value", value)
                withEditApi {
                    io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "set", args) {
                        io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "lock", args) { result ->
                            NbUi.toast(this, if (result?.optBoolean("ok") == true) "已锁定为 " + text else "锁定失败")
                        }
                    }
                }
            })
        })
        if (isLocked) {
            actions.add(NbSheet.Action("解除锁定", danger = true) {
                val args = org.json.JSONObject()
                args.put("path", path)
                withEditApi {
                    io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "unlock", args) { result ->
                        NbUi.toast(this, if (result?.optBoolean("ok") == true) "已解除锁定" else "这条不是锁定状态")
                    }
                }
            })
        }
        actions.add(NbSheet.Action("复制变量名") {
            copyText(path)
            NbUi.toast(this, "已复制")
        })
        NbSheet.showMenu(this, path, "数值与字符都能改，锁定后用 set 也会被忽略", actions)
    }

    private fun coerceValue(text: String): Any {
        val clean = text.trim()
        val numeric = clean.isNotEmpty() &&
            clean.count { it == '.' } <= 1 &&
            clean.all { it.isDigit() || it == '-' || it == '.' }
        if (!numeric) return text
        val num = clean.toDoubleOrNull() ?: return text
        return if (clean.contains('.')) num else num.toLong()
    }

    private fun showNetPanel() {
        val items = ArrayList<NbSheet.BoardItem>()
        items.add(NbSheet.BoardItem("开始记录请求", "打开页面后所有上下行请求都会进日志", R.drawable.nobody_ic_sync, "拦截") {
            withEditApi {
                val args = org.json.JSONObject()
                args.put("on", true)
                io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "net", args) { result ->
                    NbUi.toast(this, if (result?.optBoolean("ok") == true) "已开始记录" else "启动失败")
                }
            }
        })
        items.add(NbSheet.BoardItem("查看请求日志", "看最近的上下行内容，含回包片段", R.drawable.ic_baseline_view_list_24, "拦截") {
            withEditApi {
                io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "netlog") { result ->
                    val list = result?.optJSONArray("list")
                    if (list == null || list.length() == 0) {
                        NbUi.toast(this, "还没有记录，先开启记录再刷新页面")
                        return@call
                    }
                    val lines = ArrayList<String>()
                    for (i in list.length() - 1 downTo 0) {
                        val o = list.optJSONObject(i) ?: continue
                        val head = o.optString("method") + " " + o.optString("url")
                        lines.add(head)
                        val body = o.optString("body")
                        if (body.isNotBlank()) lines.add("  上行：" + body.take(300))
                        val resp = o.optString("resp")
                        if (resp.isNotBlank()) lines.add("  下行：" + resp.take(300))
                        val status = o.optString("status")
                        if (status.isNotBlank()) lines.add("  状态：" + status)
                    }
                    NbSheet.showDetail(this, "请求日志", list.length().toString() + " 条", lines.take(240))
                }
            }
        })
        items.add(NbSheet.BoardItem("停止发包", "开启后所有请求直接被拦下，不发往服务器", R.drawable.ic_baseline_bug_report_24, "拦截") {
            withEditApi {
                val args = org.json.JSONObject()
                args.put("drop", true)
                io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "netdrop", args) { result ->
                    NbUi.toast(this, if (result?.optBoolean("drop") == true) "已停止发包" else "操作失败")
                }
            }
        })
        items.add(NbSheet.BoardItem("恢复发包", "关掉拦截，请求正常发出去", R.drawable.ic_baseline_refresh_24, "拦截") {
            withEditApi {
                val args = org.json.JSONObject()
                args.put("drop", false)
                io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "netdrop", args) {
                    NbUi.toast(this, "已恢复发包")
                }
            }
        })
        items.add(NbSheet.BoardItem("添加改包规则", "按 URL 关键字改上行内容或替换回包里的文字", R.drawable.ic_nobody_edit_24, "改包") {
            NbSheet.showInput(this, "改包 · URL 关键字", "例如 api/quest 或 /user/info", "", "关键字", onSave = { key ->
                if (key.isBlank()) return@showInput
                NbSheet.showInput(this, "改包 · 查找内容", "回包里要替换掉的内容，留空表示只改上行", "", "查找", onSave = { find ->
                    NbSheet.showInput(this, "改包 · 替换为", "命中后替换成这段；上行会作为新包体发送", "", "替换内容", onSave = { repl ->
                        val args = org.json.JSONObject()
                        args.put("key", key)
                        if (find.isNotBlank()) args.put("find", find)
                        args.put("replace", repl)
                        withEditApi {
                            io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "netrule", args) { result ->
                                NbUi.toast(this, "规则已生效，共 " + (result?.optInt("rules") ?: 0) + " 条")
                            }
                        }
                    })
                })
            })
        })
        items.add(NbSheet.BoardItem("清空改包规则", "停用全部规则，回到原始请求", R.drawable.ic_action_delete, "改包", "") {
            withEditApi {
                io.nekohasekai.sagernet.nobody.core.NbWebEdit.call(binding.web, "netrulesclear") {
                    NbUi.toast(this, "规则已清空")
                }
            }
        })
        NbSheet.showBoard(this, "网络拦截", "改上行、改回包、停止发包，全部在页面内完成", items, headerIcon = R.drawable.nobody_ic_sync)
    }

    private var dialogRef: androidx.appcompat.app.AlertDialog? = null

    private fun dp(value: Int): Int = NbB.dp(this, value)

    private fun speak(text: String) {
        val failure = BrowserTts.speak(this, text, currentTitle)
        if (failure != null) NbUi.toast(this, failure)
    }

    private fun pickTranslateTarget(onPick: (String) -> Unit) {
        val codes = BrowserTranslate.targets.map { it.first }
        val labels = BrowserTranslate.targets.map { it.second }.toTypedArray()
        val current = codes.indexOf(BrowserStore.translateTo).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_browser_translate_target)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                BrowserStore.translateTo = codes[which]
                dialog.dismiss()
                onPick(codes[which])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun translateText(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        pickTranslateTarget { to ->
            NbUi.toast(this, getString(R.string.nobody_browser_translating))
            io.nekohasekai.sagernet.nobody.core.NbTask.io {
                val result = BrowserTranslate.translateBatchOrNull(listOf(clean), to)
                NbUi.post {
                    if (result == null) {
                        NbUi.toast(this@BrowserActivity, getString(R.string.nobody_browser_translate_failed))
                        return@post
                    }
                    MaterialAlertDialogBuilder(this@BrowserActivity)
                        .setTitle(R.string.nobody_browser_translate_result)
                        .setMessage(result.firstOrNull().orEmpty())
                        .setPositiveButton(android.R.string.ok, null)
                        .setNeutralButton(R.string.nobody_browser_tts) { _, _ -> speak(clean) }
                        .show()
                }
            }
        }
    }

    private fun translatePage() {
        if (binding.startPage.visibility == View.VISIBLE) {
            NbUi.toast(this, "先打开一个网页再翻译")
            return
        }
        startActivity(
            Intent(this, BrowserTranslateActivity::class.java)
                .putExtra(BrowserTranslateActivity.EXTRA_URL, binding.web.url.orEmpty())
                .putExtra(BrowserTranslateActivity.EXTRA_TITLE, currentTitle)
        )
    }

    private fun legacyTranslatePage() {
        if (binding.startPage.visibility == View.VISIBLE) return
        pickTranslateTarget { to ->
            NbUi.toast(this, getString(R.string.nobody_browser_translating))
            binding.web.evaluateJavascript(TRANSLATE_COLLECT_JS) { raw ->
                val texts = parseJsonArray(raw)
                if (texts.isEmpty()) {
                    NbUi.toast(this, getString(R.string.nobody_browser_translate_nothing))
                    return@evaluateJavascript
                }
                io.nekohasekai.sagernet.nobody.core.NbTask.launchHeavy {
                    val translated = BrowserTranslate.translateAll(texts, to)
                    NbUi.post {
                        if (translated == null) {
                            NbUi.toast(this@BrowserActivity, getString(R.string.nobody_browser_translate_failed))
                            return@post
                        }
                        val json = org.json.JSONArray(translated).toString()
                        binding.web.evaluateJavascript("(function(arr){" + TRANSLATE_APPLY_JS + "})($json)", null)
                        NbUi.toast(
                            this@BrowserActivity,
                            getString(R.string.nobody_browser_translated_to, BrowserTranslate.targetLabel(to)),
                        )
                    }
                }
            }
        }
    }

    private fun parseJsonArray(raw: String?): List<String> {
        if (raw.isNullOrBlank() || raw == "null") return emptyList()
        return runCatching {
            var value: Any? = org.json.JSONTokener(raw).nextValue()
            if (value is String) value = org.json.JSONTokener(value).nextValue()
            val array = value as? org.json.JSONArray ?: return emptyList()
            val out = ArrayList<String>()
            for (i in 0 until array.length()) {
                val item = array.opt(i)
                if (item is String) out.add(item)
            }
            out
        }.getOrElse { emptyList() }
    }

    private fun toggleReader() {
        if (binding.startPage.visibility == View.VISIBLE) return
        readerOn = !readerOn
        if (readerOn) {
            binding.web.evaluateJavascript(BrowserReader.script()) { raw ->
                if (raw?.contains("fail") == true) {
                    readerOn = false
                    NbUi.toast(this, getString(R.string.nobody_browser_reader_failed))
                } else {
                    NbUi.toast(this, getString(R.string.nobody_browser_reader))
                }
            }
        } else {
            binding.web.reload()
        }
    }

    private fun openInOtherApp() {
        if (binding.startPage.visibility == View.VISIBLE) {
            NbUi.toast(this, "先打开一个网页")
            return
        }
        val url = binding.web.url
        if (url.isNullOrBlank()) {
            NbUi.toast(this, "当前没有可打开的链接")
            return
        }
        runCatching {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "其它应用打开"))
        }.onFailure { NbUi.toast(this, "没有可用的其它应用") }
    }

    private fun printPage() {
        if (binding.startPage.visibility == View.VISIBLE) {
            NbUi.toast(this, "先打开一个网页")
            return
        }
        runCatching {
            val manager = getSystemService(Context.PRINT_SERVICE) as android.print.PrintManager
            val adapter = binding.web.createPrintDocumentAdapter(currentTitle.ifBlank { "网页" })
            val attrs = android.print.PrintAttributes.Builder()
                .setMediaSize(android.print.PrintAttributes.MediaSize.ISO_A4)
                .build()
            manager.print(currentTitle.ifBlank { "网页" }, adapter, attrs)
            NbUi.toast(this, "已打开打印面板，可另存为 PDF")
        }.onFailure { NbUi.toast(this, "当前页面不支持打印") }
    }

    private fun sameSite(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        val left = a.lowercase()
        val right = b.lowercase()
        if (left == right) return true
        return domainOf(left) == domainOf(right)
    }

    private fun domainOf(host: String): String {
        val parts = host.split('.')
        if (parts.size <= 2) return host
        val tail = parts[parts.size - 2]
        val last = parts[parts.size - 1]
        if (tail.length <= 3 && last.length == 2) return parts.drop(parts.size - 3).joinToString(".")
        return tail + "." + last
    }

    private fun repairSite() {
        val raw = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
        val host = runCatching { android.net.Uri.parse(raw).host.orEmpty() }.getOrDefault("")
        if (host.isBlank() || raw.startsWith("file:") || raw == "about:blank") {
            NbUi.toast(this, "先打开一个网页，再修复显示")
            return
        }
        val before = listOf(
            "图片 " + if (SiteOptions.images(this, host)) "加载" else "拦截",
            "脚本 " + if (SiteOptions.script(this, host)) "允许" else "禁止",
            "本站拦截 " + if (SiteOptions.adblock(this, host)) "开启" else "关闭",
            "全局无图 " + if (BrowserStore.noImage) "开启" else "关闭",
            "混合内容 " + when (BrowserStore.mixedContent) {
                1 -> "禁止"
                2 -> "全部允许"
                else -> "兼容模式"
            },
        )
        SiteOptions.setImages(this, host, true)
        SiteOptions.setScript(this, host, true)
        SiteOptions.setAdblock(this, host, false)
        SiteOptions.setBool(this, host, "mixed", true)
        SiteOptions.setDesktop(this, host, false)
        SiteOptions.setUa(this, host, "")
        SiteOptions.setZoom(this, host, 0)
        val settings = binding.web.settings
        settings.blockNetworkImage = false
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.loadsImagesAutomatically = true
        settings.userAgentString = currentUserAgent()
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        runCatching { binding.web.clearCache(true) }
        binding.web.reload()
        NbSheet.showDetail(
            this,
            "已修复显示",
            host,
            before + listOf(
                "已改为：图片加载、脚本允许、本站拦截关闭、混合内容全部允许、默认手机标识",
                "已清空网页缓存并按不读缓存重新加载，加载完若仍错乱，再点一次或长按刷新",
                "若依旧错乱，说明是该站对当前网页内核不兼容，与设备内核版本有关",
            ),
        )
    }

    private fun toggleGameMode() {
        gameMode = !gameMode
        binding.topBar.visibility = if (gameMode) View.GONE else View.VISIBLE
        binding.bottomBar.visibility = if (gameMode) View.GONE else View.VISIBLE
        if (gameMode) {
            runCatching {
                window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
            }
        } else {
            applyStatusBar()
            binding.bottomBar.visibility = View.VISIBLE
        }
        NbUi.toast(this, if (gameMode) "游戏模式已开，连按返回键退出" else "游戏模式已关")
    }

    private fun confirmClearData() {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("清除浏览数据")
            .setItems(
                arrayOf("缓存", "Cookie", "浏览历史", "表单与密码记忆", "全部清掉")
            ) { _, which ->
                when (which) {
                    0 -> {
                        binding.web.clearCache(true)
                        NbUi.toast(this, "缓存已清")
                    }
                    1 -> {
                        android.webkit.CookieManager.getInstance().removeAllCookies(null)
                        android.webkit.CookieManager.getInstance().flush()
                        NbUi.toast(this, "Cookie 已清")
                    }
                    2 -> clearHistoryNow()
                    3 -> {
                        android.webkit.WebViewDatabase.getInstance(this).clearFormData()
                        android.webkit.WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
                        NbUi.toast(this, "表单与密码记忆已清")
                    }
                    else -> {
                        binding.web.clearCache(true)
                        binding.web.clearFormData()
                        binding.web.clearHistory()
                        android.webkit.CookieManager.getInstance().removeAllCookies(null)
                        android.webkit.CookieManager.getInstance().flush()
                        android.webkit.WebStorage.getInstance().deleteAllData()
                        android.webkit.WebViewDatabase.getInstance(this).clearFormData()
                        android.webkit.WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
                        BrowserStore.clearHistoryBefore(System.currentTimeMillis() + 1000)
                        NbUi.toast(this, "浏览数据已全部清掉")
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun toggleImmersive() {
        immersive = !immersive
        binding.topBar.visibility = if (immersive) View.GONE else View.VISIBLE
        binding.findBar.visibility = View.GONE
        if (immersive) {
            runCatching {
                window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
            }
        } else {
            applyStatusBar()
        }
        NbUi.toast(
            this,
            getString(if (immersive) R.string.nobody_browser_immersive_on else R.string.nobody_browser_immersive_off)
        )
    }

    private fun addShortcut() {
        val url = binding.web.url ?: return
        val title = currentTitle.ifBlank { BrowserIcons.host(url) }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = getSystemService(android.content.pm.ShortcutManager::class.java)
                val shortcut = android.content.pm.ShortcutInfo.Builder(this, "nb_" + System.currentTimeMillis())
                    .setShortLabel(title.take(10))
                    .setLongLabel(title)
                    .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.mipmap.ic_launcher))
                    .setIntent(
                        Intent(this, BrowserActivity::class.java)
                            .setAction(Intent.ACTION_VIEW)
                            .putExtra(EXTRA_URL, url)
                    )
                    .build()
                manager?.requestPinShortcut(shortcut, null)
            } else {
                val intent = Intent("com.android.launcher.action.INSTALL_SHORTCUT")
                intent.putExtra(Intent.EXTRA_SHORTCUT_NAME, title)
                intent.putExtra(
                    Intent.EXTRA_SHORTCUT_INTENT,
                    Intent(this, BrowserActivity::class.java).putExtra(EXTRA_URL, url)
                )
                intent.putExtra(
                    Intent.EXTRA_SHORTCUT_ICON_RESOURCE,
                    Intent.ShortcutIconResource.fromContext(this, R.mipmap.ic_launcher)
                )
                sendBroadcast(intent)
            }
            NbUi.toast(this, getString(R.string.nobody_browser_add_home_done))
        }.onFailure {
            NbUi.toast(this, getString(R.string.nobody_action_failed, it.message ?: ""))
        }
    }

    private fun addToQuick() {
        val url = binding.web.url ?: return
        val title = currentTitle.ifBlank { BrowserIcons.host(url) }
        val list = BrowserStore.quick().toMutableList()
        if (list.any { it.url == url }) {
            NbUi.toast(this, getString(R.string.nobody_browser_quick_exists))
            return
        }
        list.add(QuickItem(System.currentTimeMillis().toString(), title, url, ""))
        BrowserStore.saveQuick(list)
        refreshStartPage()
        NbUi.toast(this, getString(R.string.nobody_browser_add_quick_done))
    }

    private fun showConsole() {
        val entries = BrowserConsole.list()
        val builder = android.widget.ScrollView(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(28, 20, 28, 20)
        builder.addView(box)
        if (entries.isEmpty()) {
            val empty = TextView(this)
            empty.text = "还没有日志。打开网页后，网页的 console 输出和脚本错误会记录在这里。"
            empty.textSize = 12f
            empty.setTextColor(NbPalette.textSecondary(this))
            box.addView(empty)
        }
        val formatter = java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        for (item in entries.takeLast(120)) {
            val view = TextView(this)
            view.text = formatter.format(java.util.Date(item.at)) + "  [" + item.level + "]  " + item.message
            view.textSize = 11f
            view.typeface = android.graphics.Typeface.MONOSPACE
            view.setTextColor(
                when (item.level) {
                    "ERROR" -> NbPalette.danger(this)
                    "WARNING" -> 0xFFE0A030.toInt()
                    else -> NbPalette.textSecondary(this)
                }
            )
            view.setPadding(0, 4, 0, 4)
            box.addView(view)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("控制台（" + entries.size + "）")
            .setView(builder)
            .setNeutralButton("清空") { _, _ -> BrowserConsole.clear() }
            .setNegativeButton("关闭", null)
            .setPositiveButton("复制") { _, _ -> copyText(BrowserConsole.dump()) }
            .show()
    }

    private fun showDevtools() {
        val url = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
        val intent = Intent(this, BrowserDevtoolsActivity::class.java)
            .putExtra(BrowserDevtoolsActivity.EXTRA_URL, url)
            .putExtra(BrowserDevtoolsActivity.EXTRA_TITLE, currentTitle)
        startActivity(intent)
    }

    private fun clearHistoryNow() {
        BrowserStore.clearHistoryBefore(System.currentTimeMillis() + 1000)
        NbUi.toast(this, getString(R.string.nobody_browser_history_cleared))
    }

    private fun decodeJsString(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return runCatching {
            val trimmed = raw.removePrefix("\"").removeSuffix("\"")
            val unescaped = trimmed
                .replace("\\u003c", "<")
                .replace("\\u003e", ">")
                .replace("\\u0026", "&")
                .replace("\\n", "\n")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
            unescaped
        }.getOrElse { "" }
    }

    private fun viewSource() {
        val url = binding.web.url ?: return
        NbUi.toast(this@BrowserActivity, getString(R.string.nobody_browser_loading))
        io.nekohasekai.sagernet.nobody.core.NbTask.io {
            val text = runCatching {
                val client = io.nekohasekai.sagernet.nobody.core.NbHttp.plain
                val request = okhttp3.Request.Builder()
                    .url(url)
                    .header("User-Agent", currentUserAgent())
                    .build()
                client.newCall(request).execute().use { response ->
                    response.body?.string() ?: ""
                }
            }.getOrElse { "" }
            NbUi.post {
                if (text.isBlank()) {
                    NbUi.toast(this@BrowserActivity, getString(R.string.nobody_browser_source_failed))
                    return@post
                }
                val view = TextView(this@BrowserActivity)
                view.text = if (text.length > 200_000) text.substring(0, 200_000) else text
                view.textSize = 11f
                view.setTextIsSelectable(true)
                view.setPadding(32, 24, 32, 24)
                view.setTextColor(NbPalette.textPrimary(this@BrowserActivity))
                val scroll = android.widget.ScrollView(this@BrowserActivity)
                scroll.addView(view)
                MaterialAlertDialogBuilder(this@BrowserActivity)
                    .setTitle(R.string.nobody_browser_view_source)
                    .setView(scroll)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
        }
    }

    private fun forceCopy() {
        val script = "(function(){var s=document.createElement('style');s.innerHTML='*{-webkit-user-select:text!important;user-select:text!important}';document.head.appendChild(s);document.oncopy=null;document.oncontextmenu=null;document.onselectstart=null;document.ondragstart=null;return 'ok';})()"
        binding.web.evaluateJavascript(script) {
            NbUi.toast(this, getString(R.string.nobody_browser_force_copy_done))
        }
    }

    override fun onResume() {
        super.onResume()
        BrowserAiLive.onState = { syncAiFab() }
        syncAiFab()
        applyPullRefresh()
        startAutoRefreshLoop(false)
        runCatching {
            registerReceiver(
                downloadReceiver,
                android.content.IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
            )
        }
        refreshStartPage()
        syncFavIcon()
        applyDarkMode()
        applyStatusBar()
        applyBarPosition()
        applyPullRefresh()
        binding.web.settings.userAgentString = currentUserAgent()
        if (BrowserStore.bgVideo) runCatching { binding.web.onResume() }
        warmUpFrequentSites()
        val stored = TabStore.load()
        val storedActive = TabStore.activeIndex(stored.size)
        if (stored != tabs) {
            tabs.clear()
            tabs.addAll(stored)
            if (tabs.isEmpty() && BrowserStore.tabZeroNew) {
                tabs.add(TabStore.encode(TabStore.TAB_HOME, ""))
            }
            activeIndex = activeIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
            if (tabs.isEmpty()) loadHome()
        }
        if (storedActive != activeIndex && storedActive in tabs.indices) {
            openTabAt(storedActive)
        }
    }

    private fun applyStatusBar() {
        runCatching {
            if (BrowserStore.hideStatus) {
                window.decorView.systemUiVisibility =
                    View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            } else {
                window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
            }
            if (BrowserStore.maxRefresh && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val display = windowManager.defaultDisplay
                val modes = display.supportedModes
                if (modes.isNotEmpty()) {
                    val best = modes.maxByOrNull { it.refreshRate } ?: modes[0]
                    window.attributes = window.attributes.apply {
                        preferredDisplayModeId = best.modeId
                    }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        stopAutoRefreshLoop()
        AdBlockStats.flush()
        runCatching { unregisterReceiver(downloadReceiver) }
        CookieManager.getInstance().flush()
        if (!BrowserStore.bgVideo) runCatching { binding.web.onPause() }
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (gestureEngine.onTouch(ev)) return true
        return super.dispatchTouchEvent(ev)
    }

    override fun gestureContext(): Context = this

    override fun gestureAction(id: String): Boolean {
        when (id) {
            NbGestureActions.NONE -> return false
            NbGestureActions.BACK -> {
                if (!binding.web.canGoBack()) return false
                runCatching { binding.web.goBack() }
                return true
            }
            NbGestureActions.FORWARD -> {
                if (!binding.web.canGoForward()) return false
                runCatching { binding.web.goForward() }
                return true
            }
            NbGestureActions.NEW_TAB -> {
                newTab()
                return true
            }
            NbGestureActions.CLOSE_TAB -> {
                closeCurrentTab()
                return true
            }
            NbGestureActions.RELOAD -> {
                if (binding.startPage.visibility == View.VISIBLE) loadHome() else binding.web.reload()
                return true
            }
            NbGestureActions.MENU -> {
                showMenu()
                return true
            }
            NbGestureActions.QUICK -> {
                showQuickPanel()
                return true
            }
            NbGestureActions.WORKBENCH -> {
                showWorkbench()
                return true
            }
            NbGestureActions.TABS -> {
                startActivity(Intent(this, BrowserTabsActivity::class.java))
                return true
            }
            NbGestureActions.RECENT -> {
                showRecentClosed()
                return true
            }
            NbGestureActions.SCROLL_TOP -> {
                runCatching { binding.web.scrollTo(0, 0) }
                return true
            }
            NbGestureActions.SCROLL_BOTTOM -> {
                val bottom = runCatching {
                    (binding.web.contentHeight * binding.web.scale).toInt()
                }.getOrDefault(0)
                runCatching { binding.web.scrollTo(0, bottom) }
                return true
            }
        }
        return false
    }

    private fun guardAiNavigation(target: String, request: WebResourceRequest): Boolean {
        if (!BrowserAiLive.running || BrowserAiLive.selfNav) return false
        if (android.os.Build.VERSION.SDK_INT < 24) return false
        if (!request.hasGesture()) return false
        val current = runCatching { binding.web.url.orEmpty() }.getOrDefault("")
        if (current.isBlank() || target == current) return false
        if (target.startsWith("about:") || target.startsWith("javascript:")) return false
        val actions = arrayListOf(
            NbSheet.Action("在新标签页打开", detail = "当前页留着，AI 继续在原页面工作") {
                openInNewTab(target)
            },
            NbSheet.Action("就在当前页跳转", detail = "AI 会收到页面已切走的消息，必要时自己重新打开") {
                BrowserAiLive.note("用户从 AI 正在工作的页面跳转到了 " + target)
                openInput(target)
            },
            NbSheet.Action("取消这次跳转", detail = "留在当前页面") { },
        )
        NbSheet.showMenu(
            this,
            "AI 正在这个页面工作",
            "离开当前页会打断 AI，建议在新标签页打开这条链接",
            actions,
        )
        return true
    }

    internal fun closeCurrentTab() {
        if (tabs.isEmpty()) return
        if (activeIndex !in tabs.indices) return
        if (BrowserAiLive.running) {
            NbSheet.showConfirm(
                this,
                "AI 正在工作",
                "这个页面正是 AI 正在操作的页面，关闭后它就没有页面可动了。确认关闭？",
                "关闭页面",
                "保留",
                true,
                null,
            ) {
                BrowserAiLive.note("用户关闭了 AI 正在操作的页面")
                closeCurrentTabNow()
            }
            return
        }
        closeCurrentTabNow()
    }

    private fun closeCurrentTabNow() {
        if (tabs.isEmpty()) return
        if (activeIndex !in tabs.indices) return
        val removed = tabs.removeAt(activeIndex)
        if (removed != TabStore.TAB_HOME && NbPrivacy.shouldRecordHistory()) {
            BrowserRecent.push(TabStore.urlOf(removed), TabStore.titleOf(removed), TabStore.groupOf(removed))
        }
        if (tabs.isEmpty()) {
            if (BrowserStore.tabZeroNew) {
                tabs.add(TabStore.encode(TabStore.TAB_HOME, ""))
                activeIndex = 0
                TabStore.save(tabs, 0)
                loadHome()
                return
            }
            TabStore.save(tabs, 0)
            finish()
            return
        }
        activeIndex = activeIndex.coerceIn(0, tabs.size - 1)
        TabStore.save(tabs, activeIndex)
        openTabAt(activeIndex)
        tabsBadge?.text = (if (NbPrivacy.isActive()) "隐私 " else "标签 ") + tabs.size
    }

    internal fun showRecentClosed() {
        val entries = BrowserRecent.list()
        if (entries.isEmpty()) {
            NbUi.toast(this, "还没有关闭过的标签")
            return
        }
        val actions = ArrayList<NbSheet.Action>()
        for ((index, entry) in entries.withIndex()) {
            actions.add(
                NbSheet.Action(entry.title.ifBlank { entry.url }, R.drawable.ic_baseline_layers_24) {
                    restoreRecent(entry.url, entry.title, entry.group)
                }
            )
        }
        NbSheet.showMenu(
            this,
            "最近关闭",
            entries.size.toString() + " 条",
            actions,
            searchable = true,
            headerAction = {
                BrowserRecent.clear()
                NbUi.toast(this, "已清空")
            },
        )
    }

    private fun restoreRecent(url: String, title: String, group: String) {
        if (tabs.size >= MAX_LIVE_TABS) {
            NbUi.toast(this, "标签已达上限，先关掉几个")
            return
        }
        tabs.add(TabStore.encode(url, title, group))
        activeIndex = tabs.size - 1
        TabStore.save(tabs, activeIndex)
        binding.web.loadUrl(url)
        tabsBadge?.text = (if (NbPrivacy.isActive()) "隐私 " else "标签 ") + tabs.size
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onDestroy() {
        addrFocusOpen = false
        if (isFinishing && NbPrivacy.isActive()) {
            if (tabs.isNotEmpty()) TabStore.save(tabs, activeIndex)
            if (BrowserStore.privacyExitMode == 2) {
                BrowserStore.savePrivacyTabs(emptyList())
                BrowserStore.privacyActiveTab = 0
                NbPrivacy.clearData(binding.web)
                NbPrivacy.markActive(false)
            }
        }
        if (BrowserStore.clearOnExit && !(incognito && BrowserStore.keepIncognito)) {
            runCatching {
                android.webkit.CookieManager.getInstance().removeAllCookies(null)
                android.webkit.CookieManager.getInstance().flush()
                android.webkit.WebStorage.getInstance().deleteAllData()
                binding.web.clearCache(true)
                binding.web.clearFormData()
                binding.web.clearHistory()
            }
        }
        stopAutoRefreshLoop()
        runCatching { BrowserTranslator.stopLive() }
        runCatching { binding.web.let { DevtoolsAgent.detach(it) } }
        if (BrowserAiTools.host === aiHost) BrowserAiTools.host = null
        BrowserAiLive.onState = null
        if (BrowserAiLive.running) BrowserAiLive.note("浏览器页面被关闭，当前没有可操作的页面")
        if (!BrowserAiLive.running) {
            runCatching { BrowserAiAgent.cancel() }
            runCatching { BrowserAiWeb.detach() }
        }
        gestureEngine.release()
        runCatching {
            binding.web.stopLoading()
            binding.web.loadUrl("about:blank")
            binding.web.destroy()
        }
        runCatching { tts?.shutdown() }
        runCatching { BrowserTts.stop() }
        super.onDestroy()
    }

    companion object {

        private const val MAX_LIVE_TABS = 24

        private const val MAX_CAPTURE_HEIGHT = 16000

        private const val TRANSLATE_COLLECT_JS = "(function(){var els=[];var all=document.querySelectorAll('p,h1,h2,h3,h4,h5,h6,li,td,th,div,span,a');for(var i=0;i<all.length;i++){var e=all[i];if(e.children.length>0)continue;var t=e.innerText||'';t=t.trim();if(t.length<2)continue;if(!/[a-zA-Z\u00C0-\u024F]/.test(t))continue;els.push(e);if(els.length>=120)break;}window.__nbTrans=els;var out=[];for(var j=0;j<els.length;j++){out.push(els[j].innerText);}return JSON.stringify(out);})()"

        private const val READER_PROBE_JS = "(function(){return document.querySelector('article,main,[role=main]')?'1':'0';})()"

        private const val DARK_SITE_JS = "(function(){if(window.__nbDark)return;window.__nbDark=1;var s=document.createElement('style');s.id='nb_dark_site';s.textContent='html{filter:invert(1) hue-rotate(180deg)!important;background:#fff!important}img,video,picture,canvas,svg,iframe,embed,object{filter:invert(1) hue-rotate(180deg)!important}';document.documentElement.appendChild(s);})()"

        private const val FORCE_VIEWPORT_JS = "(function(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head&&document.head.appendChild(m);}if(m)m.content='width=device-width, initial-scale=1, maximum-scale=5, minimum-scale=0.5, user-scalable=yes';})()"

        private const val WEBRTC_JS = "(function(){try{if(window.RTCPeerConnection){window.RTCPeerConnection=function(){throw new Error('webrtc disabled');};window.webkitRTCPeerConnection=window.RTCPeerConnection;}}catch(e){}})()"

        private const val VIDEO_ENHANCE_JS = "(function(){var vs=document.querySelectorAll('video');for(var i=0;i<vs.length;i++){var v=vs[i];v.setAttribute('playsinline','');v.style.maxWidth='100%';v.style.background='#000';}return 'ok';})()"

        private const val TRANSLATE_APPLY_JS = "var els=window.__nbTrans||[];for(var i=0;i<els.length&&i<arr.length;i++){if(arr[i])els[i].innerText=arr[i];}return 'ok';"
        const val EXTRA_URL = "nobody_browser_url"

        const val EXTRA_EDIT_QUICK = "nobody_browser_edit_quick"

        const val EXTRA_READ_LATER = "nobody_browser_read_later"

        const val EXTRA_PRIVATE = "nobody_browser_private"

        private const val SITE_MUTE_JS =
            "(function(){try{" +
                "var mute=function(m){try{m.muted=true;m.volume=0;}catch(e){}};" +
                "var all=document.querySelectorAll('video,audio');for(var i=0;i<all.length;i++)mute(all[i]);" +
                "var obs=new MutationObserver(function(ms){for(var j=0;j<ms.length;j++){var n=ms[j];" +
                "if(n.addedNodes){for(var k=0;k<n.addedNodes.length;k++){var t=n.addedNodes[k];" +
                "if(t.tagName==='VIDEO'||t.tagName==='AUDIO')mute(t);" +
                "else if(t.querySelectorAll){var in2=t.querySelectorAll('video,audio');for(var q=0;q<in2.length;q++)mute(in2[q]);}}}});" +
                "obs.observe(document.documentElement,{childList:true,subtree:true});" +
                "document.addEventListener('play',function(e){if(e.target&&e.target.tagName)mute(e.target);},true);" +
                "var p=HTMLMediaElement.prototype.play;HTMLMediaElement.prototype.play=function(){mute(this);return p.apply(this,arguments);};" +
                "}catch(e){}})();"

        private const val AUTOSAVE_JS = "(function(){if(window.__nbSaveHooked)return;window.__nbSaveHooked=true;" +
            "document.addEventListener('submit',function(e){try{var f=e.target;if(!f||!f.querySelector)return;" +
            "var p=f.querySelector('input[type=password]');if(!p||!p.value)return;var u='';" +
            "var inputs=f.querySelectorAll('input');for(var i=0;i<inputs.length;i++){var t=(inputs[i].type||'').toLowerCase();" +
            "if(t==='text'||t==='email'||t==='tel'){u=inputs[i].value;break;}}" +
            "if(u&&window.NBSave){window.NBSave.save(location.hostname,u,p.value);}}catch(err){}},true);})()"

        fun open(context: Context, url: String? = null) {
            val intent = Intent(context, BrowserActivity::class.java)
            if (!url.isNullOrBlank()) intent.putExtra(EXTRA_URL, url)
            if (!(context is android.app.Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}