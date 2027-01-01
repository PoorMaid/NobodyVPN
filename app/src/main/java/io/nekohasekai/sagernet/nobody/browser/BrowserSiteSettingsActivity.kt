package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserDefaults

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserSitesBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.ui.ThemedActivity

class BrowserSiteSettingsActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserSitesBinding

    private val modeList by lazy { intent.getStringExtra(EXTRA_MODE) == MODE_LIST }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserSitesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        binding.sitesBack.setOnClickListener { finish() }
        if (modeList) {
            binding.sitesTitle.setText(R.string.nobody_browser_all_sites)
            binding.sitesSearch.visibility = android.view.View.VISIBLE
            binding.sitesSearch.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    renderSites(s?.toString() ?: "")
                }

                override fun afterTextChanged(s: Editable?) {}
            })
            renderSites("")
        } else {
            renderPerms()
        }
    }

    private fun dp(value: Int): Int = NbB.dp(this, value)

    private fun section(title: String) {
        val view = TextView(this)
        view.text = title
        view.setTextColor(NbPalette.accent(this))
        view.textSize = 12f
        view.letterSpacing = 0.08f
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.topMargin = dp(18)
        params.bottomMargin = dp(4)
        binding.sitesContainer.addView(view, params)
    }

    private fun row(title: String, subtitle: String?, onClick: (() -> Unit)?) {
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
        if (onClick != null) root.setOnClickListener { onClick() }
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.topMargin = dp(8)
        binding.sitesContainer.addView(root, params)
    }

    private fun renderPerms() {
        binding.sitesContainer.removeAllViews()
        val host = intent.getStringExtra(EXTRA_HOST) ?: ""
        if (host.isNotBlank()) {
            section("站点信息")
            row(host, "当前网站", null)
            val cookie = runCatching { android.webkit.CookieManager.getInstance().getCookie("https://" + host) }.getOrNull()
            val cookieCount = if (cookie.isNullOrBlank()) 0 else cookie.split(";").count { it.contains("=") }
            row("Cookie 和网站数据", cookieCount.toString() + " 项 Cookie") {
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Cookie 和网站数据")
                    .setMessage("清除后该网站需要重新登录。")
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton("清除") { _, _ ->
                        runCatching {
                            val manager = android.webkit.CookieManager.getInstance()
                            for (scheme in arrayOf("https", "http")) {
                                val raw = manager.getCookie(scheme + "://" + host) ?: continue
                                for (pair in raw.split(";")) {
                                    val name = pair.substringBefore("=").trim()
                                    if (name.isBlank()) continue
                                    manager.setCookie(scheme + "://" + host, name + "=; Path=/; Max-Age=0")
                                    manager.setCookie(scheme + "://" + host, name + "=; Path=/; Max-Age=0; Domain=" + host)
                                }
                                manager.setCookie(scheme + "://" + host, "nb_purge=; Path=/; Max-Age=0")
                            }
                            manager.flush()
                            android.webkit.WebStorage.getInstance().deleteOrigin("https://" + host)
                            android.webkit.WebStorage.getInstance().deleteOrigin("http://" + host)
                            SiteOptions.remove(this, host)
                        }
                        NbUi.toast(this, "已清除")
                        renderPerms()
                    }
                    .show()
            }
            val last = SiteOptions.lastVisit(this, host)
            row(
                "上次访问时间",
                if (last <= 0L) "没有记录" else java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(last)),
                null,
            )
            section("本站设置")
            row("桌面版网站", if (SiteOptions.desktop(this, host)) "已开启" else "已关闭") {
                SiteOptions.setDesktop(this, host, !SiteOptions.desktop(this, host))
                renderPerms()
            }
            row("本站缩放", if (SiteOptions.zoom(this, host) <= 0) "跟随全局" else SiteOptions.zoom(this, host).toString() + "%") {
                val options = arrayOf("跟随全局", "50%", "75%", "100%", "125%", "150%", "200%")
                val values = intArrayOf(0, 50, 75, 100, 125, 150, 200)
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("本站缩放")
                    .setItems(options) { _, which ->
                        SiteOptions.setZoom(this, host, values[which])
                        renderPerms()
                    }
                    .show()
            }
            row("本站广告拦截", if (SiteOptions.adblock(this, host)) "已开启" else "已关闭") {
                SiteOptions.setAdblock(this, host, !SiteOptions.adblock(this, host))
                renderPerms()
            }
            row("本站显示图片", if (SiteOptions.images(this, host)) "已开启" else "已关闭") {
                SiteOptions.setImages(this, host, !SiteOptions.images(this, host))
                renderPerms()
            }
            row("本站 JavaScript", if (SiteOptions.script(this, host)) "允许" else "禁止") {
                SiteOptions.setScript(this, host, !SiteOptions.script(this, host))
                renderPerms()
            }
            row("本站 Cookies", if (SiteOptions.cookies(this, host)) "允许" else "禁止") {
                SiteOptions.setCookies(this, host, !SiteOptions.cookies(this, host))
                renderPerms()
            }
            row("弹出式窗口", if (SiteOptions.popup(this, host)) "允许" else "禁止") {
                SiteOptions.setPopup(this, host, !SiteOptions.popup(this, host))
                renderPerms()
            }
            row("页面重定向", if (SiteOptions.redirect(this, host)) "允许" else "禁止") {
                SiteOptions.setRedirect(this, host, !SiteOptions.redirect(this, host))
                renderPerms()
            }
            row("打开应用", if (SiteOptions.openApp(this, host)) "直接打开" else "优先询问") {
                SiteOptions.setOpenApp(this, host, !SiteOptions.openApp(this, host))
                renderPerms()
            }
            row("本站深色增强", if (SiteOptions.bool(this, host, "darkSite", false)) "已开启" else "跟随全局") {
                SiteOptions.setBool(this, host, "darkSite", !SiteOptions.bool(this, host, "darkSite", false))
                renderPerms()
            }
            row("返回不重载", if (SiteOptions.backKeep(this, host)) "打开" else "关闭") {
                SiteOptions.setBackKeep(this, host, !SiteOptions.backKeep(this, host))
                renderPerms()
            }
            row(
                "本站浏览器标识",
                SiteOptions.ua(this, host).ifBlank { "跟随全局" }.let { if (it.length > 28) it.take(28) + "…" else it },
            ) { editSiteUa(host) }
        }
        section(getString(R.string.nobody_browser_all_sites))
        row(getString(R.string.nobody_browser_all_sites), getString(R.string.nobody_browser_all_sites_desc)) {
            startActivity(android.content.Intent(this, BrowserSiteSettingsActivity::class.java).putExtra(EXTRA_MODE, MODE_LIST))
        }
        section(getString(R.string.nobody_browser_permissions))
        for (key in SitePerms.keys) {
            val label = permTitle(key)
            row(label, SitePerms.label(this, SitePerms.get(this, key))) {
                showPermPicker(key, label)
            }
        }
        val hint = TextView(this)
        hint.text = getString(R.string.nobody_browser_permission_hint)
        hint.setTextColor(NbPalette.textSecondary(this))
        hint.textSize = 12f
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.topMargin = dp(12)
        binding.sitesContainer.addView(hint, params)
    }

    private fun editSiteUa(host: String) {
        val options = arrayListOf("跟随全局", "Android 手机", "电脑 Chrome", "iPhone Safari", "自定义")
        MaterialAlertDialogBuilder(this)
            .setTitle("本站浏览器标识")
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> SiteOptions.setUa(this, host, "")
                    1 -> SiteOptions.setUa(this, host, BrowserDefaults.ua.firstOrNull { it.id == "android" }?.ua.orEmpty())
                    2 -> SiteOptions.setUa(this, host, BrowserDefaults.ua.firstOrNull { it.id == "windows" }?.ua.orEmpty())
                    3 -> SiteOptions.setUa(this, host, BrowserDefaults.ua.firstOrNull { it.id == "iphone" }?.ua.orEmpty())
                    else -> showCustomUa(host)
                }
                renderPerms()
                NbUi.toast(this, "刷新网页后生效")
            }
            .show()
    }

    private fun showCustomUa(host: String) {
        val input = EditText(this)
        input.setText(SiteOptions.ua(this, host))
        input.hint = "Mozilla/5.0 ..."
        input.setTextColor(NbPalette.textPrimary(this))
        input.setHintTextColor(NbPalette.textSecondary(this))
        input.textSize = 12.5f
        input.minLines = 2
        input.maxLines = 4
        MaterialAlertDialogBuilder(this)
            .setTitle("自定义浏览器标识")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("保存") { _, _ ->
                SiteOptions.setUa(this, host, input.text.toString().trim())
                renderPerms()
            }
            .show()
    }

    private fun permTitle(key: String): String = when (key) {
        SitePerms.LOCATION -> getString(R.string.nobody_browser_perm_location)
        SitePerms.CAMERA -> getString(R.string.nobody_browser_perm_camera)
        SitePerms.MIC -> getString(R.string.nobody_browser_perm_mic)
        SitePerms.NOTIFY -> getString(R.string.nobody_browser_perm_notify)
        SitePerms.EMBED -> getString(R.string.nobody_browser_perm_embed)
        SitePerms.MOTION -> getString(R.string.nobody_browser_perm_motion)
        SitePerms.NFC -> getString(R.string.nobody_browser_perm_nfc)
        SitePerms.USB -> getString(R.string.nobody_browser_perm_usb)
        SitePerms.SERIAL -> getString(R.string.nobody_browser_perm_serial)
        SitePerms.FILE_EDIT -> getString(R.string.nobody_browser_perm_file)
        SitePerms.CLIPBOARD -> getString(R.string.nobody_browser_perm_clipboard)
        SitePerms.VR -> getString(R.string.nobody_browser_perm_vr)
        SitePerms.AR -> getString(R.string.nobody_browser_perm_ar)
        SitePerms.LINK_APP -> "打开外部应用"
        SitePerms.POPUP -> "弹出窗口"
        else -> getString(R.string.nobody_browser_perm_usage)
    }

    private fun showPermPicker(key: String, title: String) {
        val current = SitePerms.get(this, key)
        val actions = arrayListOf(
            NbSheet.Action(getString(R.string.nobody_browser_perm_ask)) {
                SitePerms.set(this, key, SitePerms.ASK); renderPerms()
            },
            NbSheet.Action(getString(R.string.nobody_browser_perm_allow)) {
                SitePerms.set(this, key, SitePerms.ALLOW); renderPerms()
            },
            NbSheet.Action(getString(R.string.nobody_browser_perm_deny)) {
                SitePerms.set(this, key, SitePerms.DENY); renderPerms()
            },
        )
        NbSheet.showMenu(this, title, SitePerms.label(this, current), actions)
    }

    private fun renderSites(filter: String) {
        binding.sitesContainer.removeAllViews()
        val sites = BrowserSiteData.list().filter {
            filter.isBlank() || it.host.contains(filter, true)
        }
        if (sites.isEmpty()) {
            val empty = TextView(this)
            empty.text = getString(R.string.nobody_browser_empty)
            empty.setTextColor(NbPalette.textSecondary(this))
            empty.textSize = 13f
            binding.sitesContainer.addView(empty)
            return
        }
        val formatter = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
        for (site in sites) {
            val parts = arrayListOf<String>()
            parts.add(if (site.secure) "https" else "http")
            if (site.cookies > 0) parts.add(getString(R.string.nobody_browser_cookie_count, site.cookies))
            if (site.size > 0) parts.add(BrowserSiteData.format(site.size))
            val last = SiteOptions.lastVisit(this, site.host)
            if (last > 0L) parts.add("上次 " + formatter.format(java.util.Date(last)))
            row(site.host, parts.joinToString(" · ")) {
                MaterialAlertDialogBuilder(this)
                    .setTitle(site.host)
                    .setItems(arrayOf("站点设置", "清除该站数据")) { _, which ->
                        if (which == 0) {
                            startActivity(
                                android.content.Intent(this, BrowserSiteSettingsActivity::class.java)
                                    .putExtra(EXTRA_MODE, MODE_PERMS)
                                    .putExtra(EXTRA_HOST, site.host),
                            )
                        } else {
                            BrowserSiteData.clear(site.host)
                            SiteOptions.remove(this, site.host)
                            NbUi.toast(this, getString(R.string.nobody_browser_site_cleared))
                            renderSites(filter)
                        }
                    }
                    .show()
            }
        }
    }

    companion object {

        const val EXTRA_HOST = "nobody_site_host"
        const val EXTRA_MODE = "mode"
        const val MODE_PERMS = "perms"
        const val MODE_LIST = "list"

        fun intentOf(context: android.content.Context, mode: String, host: String = ""): android.content.Intent {
            val intent = android.content.Intent(context, BrowserSiteSettingsActivity::class.java)
            intent.putExtra(EXTRA_MODE, mode)
            if (host.isNotBlank()) intent.putExtra(EXTRA_HOST, host)
            return intent
        }

        fun open(context: android.content.Context, mode: String, host: String = "") {
            val intent = intentOf(context, mode, host)
            if (context !is android.app.Activity) intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}