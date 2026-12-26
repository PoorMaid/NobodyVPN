package io.nekohasekai.sagernet.nobody.browser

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
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.ui.ThemedActivity

class BrowserActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserBinding
    private lateinit var quickAdapter: QuickAdapter

    private var currentTitle: String = ""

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(binding.root)
        setupToolbar()
        setupWebView()
        setupStartPage()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goBack()
            }
        })
        handleIntent(intent)
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener { goBack() }
        binding.btnForward.setOnClickListener {
            if (binding.web.canGoForward()) binding.web.goForward()
        }
        binding.btnReload.setOnClickListener {
            if (binding.startPage.visibility == View.VISIBLE) {
                loadHome()
            } else {
                binding.web.reload()
            }
        }
        binding.btnMenu.setOnClickListener { showMenu() }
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
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.mediaPlaybackRequiresUserGesture = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.userAgentString = currentUserAgent()
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.safeBrowsingEnabled = true
        }
        applyDarkMode()
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)

        web.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            startDownload(url, userAgent, contentDisposition, mimeType)
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                return handleUrl(url)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (url != null) binding.addrInput.setText(url)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                if (url != null) {
                    binding.addrInput.setText(url)
                    if (BrowserStore.browserProxy && url.startsWith("http")) {
                        BrowserStore.recordHistory(currentTitle.ifBlank { url }, url)
                    }
                }
                binding.btnBack.isEnabled = view.canGoBack()
                binding.btnForward.isEnabled = view.canGoForward()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                binding.webProgress.progress = newProgress
                binding.webProgress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                currentTitle = title ?: ""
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
                val needed = ArrayList<String>()
                if (request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
                    needed.add(Manifest.permission.CAMERA)
                }
                if (request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                    needed.add(Manifest.permission.RECORD_AUDIO)
                }
                val missing = needed.filter {
                    ContextCompat.checkSelfPermission(this@BrowserActivity, it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isEmpty()) {
                    request.grant(request.resources)
                } else {
                    request.deny()
                    NbUi.toast(this@BrowserActivity, getString(R.string.nobody_browser_permission_denied))
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback,
            ) {
                MaterialAlertDialogBuilder(this@BrowserActivity)
                    .setTitle(R.string.nobody_browser_geo_title)
                    .setMessage(getString(R.string.nobody_browser_geo_message, origin))
                    .setNegativeButton(android.R.string.cancel) { _, _ -> callback.invoke(origin, false, false) }
                    .setPositiveButton(android.R.string.ok) { _, _ -> callback.invoke(origin, true, false) }
                    .show()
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

    private fun handleUrl(url: Uri): Boolean {
        val scheme = url.scheme?.lowercase() ?: return false
        if (scheme == "http" || scheme == "https") return false
        return try {
            startActivity(Intent(Intent.ACTION_VIEW, url))
            true
        } catch (t: Throwable) {
            NbUi.toast(this, getString(R.string.nobody_browser_no_app))
            true
        }
    }

    private fun currentUserAgent(): String {
        val custom = BrowserStore.uaCustom
        if (custom.isNotBlank()) return custom
        val profile = BrowserDefaults.ua.firstOrNull { it.id == BrowserStore.uaId } ?: BrowserDefaults.ua.first()
        return profile.ua
    }

    private fun applyDarkMode() {
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(binding.web.settings, BrowserStore.forceDark)
            }
        }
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
        quickAdapter.submit(BrowserStore.quick())
        binding.btnEngine.text = BrowserStore.engine().name
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
                openInput(text)
            }
            Intent.ACTION_VIEW -> {
                intent.data?.toString()?.let { openInput(it) }
            }
            else -> {
                val extra = intent.getStringExtra(EXTRA_URL)
                if (!extra.isNullOrBlank()) openInput(extra)
            }
        }
    }

    private fun openInput(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        val target = normalize(text)
        openUrl(target)
    }

    private fun normalize(text: String): String {
        val lower = text.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("file://")) {
            return text
        }
        if (text.contains(" ") || !text.contains(".")) {
            return searchUrl(text)
        }
        return "https://$text"
    }

    private fun searchUrl(text: String): String {
        val engine = BrowserStore.engine()
        return engine.template.replace("%s", Uri.encode(text))
    }

    private fun openUrl(url: String) {
        binding.startPage.visibility = View.GONE
        binding.web.visibility = View.VISIBLE
        binding.web.loadUrl(url)
        binding.addrInput.setText(url)
    }

    private fun loadHome() {
        binding.web.stopLoading()
        binding.web.loadUrl("about:blank")
        binding.web.visibility = View.GONE
        binding.startPage.visibility = View.VISIBLE
        binding.addrInput.setText("")
        binding.searchInput.setText("")
        refreshStartPage()
    }

    private fun goBack() {
        if (binding.startPage.visibility == View.VISIBLE) {
            finish()
            return
        }
        if (binding.web.canGoBack()) {
            binding.web.goBack()
        } else {
            loadHome()
        }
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
        val name = URLUtil.guessFileName(url, contentDisposition, mimeType)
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
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            NbUi.toast(this, getString(R.string.nobody_browser_download_started, name))
        }.onFailure {
            NbUi.toast(this, getString(R.string.nobody_action_failed, it.message ?: ""))
        }
    }

    private fun showMenu() {
        val actions = arrayListOf(
            NbSheet.Action(getString(R.string.nobody_browser_reload), R.drawable.ic_baseline_refresh_24) {
                if (binding.startPage.visibility == View.VISIBLE) loadHome() else binding.web.reload()
            },
            NbSheet.Action(getString(R.string.nobody_browser_home), R.drawable.ic_baseline_home_24) { loadHome() },
            NbSheet.Action(getString(R.string.nobody_browser_bookmark_this), R.drawable.ic_baseline_favorite_24) {
                val url = binding.web.url ?: return@Action
                val ok = BrowserStore.addBookmark(currentTitle, url)
                NbUi.toast(
                    this,
                    getString(if (ok) R.string.nobody_browser_bookmark_added else R.string.nobody_browser_bookmark_exists)
                )
            },
            NbSheet.Action(getString(R.string.nobody_browser_bookmarks), R.drawable.ic_nobody_star) {
                startActivity(Intent(this, BrowserLibraryActivity::class.java).putExtra(BrowserLibraryActivity.EXTRA_MODE, BrowserLibraryActivity.MODE_BOOKMARKS))
            },
            NbSheet.Action(getString(R.string.nobody_browser_history), R.drawable.ic_action_description) {
                startActivity(Intent(this, BrowserLibraryActivity::class.java).putExtra(BrowserLibraryActivity.EXTRA_MODE, BrowserLibraryActivity.MODE_HISTORY))
            },
            NbSheet.Action(getString(R.string.nobody_browser_downloads), R.drawable.ic_baseline_download_24) {
                runCatching {
                    startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
                }
            },
            NbSheet.Action(getString(R.string.nobody_browser_force_copy), R.drawable.ic_action_copyright) {
                forceCopy()
            },
            NbSheet.Action(getString(R.string.nobody_browser_settings), R.drawable.ic_action_settings) {
                startActivity(Intent(this, BrowserSettingsActivity::class.java))
            },
        )
        NbSheet.showMenu(this, getString(R.string.nobody_browser_menu), currentTitle.ifBlank { null }, actions)
    }

    private fun forceCopy() {
        val script = "(function(){var s=document.createElement('style');s.innerHTML='*{-webkit-user-select:text!important;user-select:text!important}';document.head.appendChild(s);document.oncopy=null;document.oncontextmenu=null;document.onselectstart=null;document.ondragstart=null;return 'ok';})()"
        binding.web.evaluateJavascript(script) {
            NbUi.toast(this, getString(R.string.nobody_browser_force_copy_done))
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStartPage()
        applyDarkMode()
        binding.web.settings.userAgentString = currentUserAgent()
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onDestroy() {
        runCatching {
            binding.web.stopLoading()
            binding.web.loadUrl("about:blank")
            binding.web.destroy()
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "nobody_browser_url"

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