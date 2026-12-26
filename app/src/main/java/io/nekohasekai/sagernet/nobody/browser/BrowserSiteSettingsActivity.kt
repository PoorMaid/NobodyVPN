package io.nekohasekai.sagernet.nobody.browser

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
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(binding.root)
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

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
        for (site in sites) {
            val parts = arrayListOf<String>()
            if (site.cookies > 0) parts.add(getString(R.string.nobody_browser_cookie_count, site.cookies))
            if (site.size > 0) parts.add(BrowserSiteData.format(site.size))
            if (!site.secure) parts.add("http")
            row(site.host, parts.joinToString(" · ")) {
                MaterialAlertDialogBuilder(this)
                    .setTitle(site.host)
                    .setMessage(getString(R.string.nobody_browser_site_clear_confirm))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        BrowserSiteData.clear(site.host)
                        NbUi.toast(this, getString(R.string.nobody_browser_site_cleared))
                        renderSites(filter)
                    }
                    .show()
            }
        }
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_PERMS = "perms"
        const val MODE_LIST = "list"

        fun open(context: android.content.Context, mode: String) {
            val intent = android.content.Intent(context, BrowserSiteSettingsActivity::class.java)
            intent.putExtra(EXTRA_MODE, mode)
            if (context !is android.app.Activity) intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}