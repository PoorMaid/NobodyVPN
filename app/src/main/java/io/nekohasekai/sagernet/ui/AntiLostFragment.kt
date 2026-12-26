package io.nekohasekai.sagernet.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyAntilostBinding
import io.nekohasekai.sagernet.nobody.NbUi

class AntiLostFragment : androidx.fragment.app.Fragment() {

    private var _binding: ActivityNobodyAntilostBinding? = null
    private val binding get() = _binding ?: throw IllegalStateException("AntiLostFragment view is gone")

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = ActivityNobodyAntilostBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        io.nekohasekai.sagernet.nobody.NbGlass.apply(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = false)
        binding.toolbar.title = getString(R.string.nobody_antilost_title)
        binding.toolbar.navigationIcon = null

        binding.btnDirectApk.setOnClickListener { openUrl("https://1phone.cc.cd/morevpn/") }
        binding.btnPrivado.setOnClickListener { openUrl("https://privadovpn.com") }
        binding.btnProton.setOnClickListener { openUrl("https://protonvpn.com") }
        binding.btnWarp.setOnClickListener { openUrl("https://one.one.one.one") }
        binding.btnWindscribe.setOnClickListener { openUrl("https://windscribe.com") }
        binding.btnHideme.setOnClickListener { openUrl("https://hide.me/en/") }
        binding.btnTunnelbear.setOnClickListener { openUrl("https://www.tunnelbear.com") }
        binding.btnSpeedify.setOnClickListener { openUrl("https://speedify.com") }
        binding.btnNekoboxDl.setOnClickListener { openUrl("https://github.com/MatsuriDayo/NekoBoxForAndroid/releases") }
        binding.btnV2rayng.setOnClickListener { openUrl("https://github.com/2dust/v2rayNG/releases") }
        binding.btnClashMeta.setOnClickListener { openUrl("https://github.com/MetaCubeX/ClashMetaForAndroid/releases") }
        binding.btnSingbox.setOnClickListener { openUrl("https://github.com/SagerNet/sing-box/releases") }
        binding.linkEndgfw.setOnClickListener { openUrl("https://end-gfw.com") }
        binding.btnFmt1.setOnClickListener {
            copyToClipboard("https://raw.githubusercontent.com/hello-world-1989/cn-news/main/end-gfw-free")
        }
        binding.btnFmt2.setOnClickListener {
            copyToClipboard("https://raw.githubusercontent.com/hello-world-1989/cn-news/main/clash-free.yaml")
        }
        renderSources()
    }

    private fun renderSources() {
        binding.sourceList.removeAllViews()
        val sources = io.nekohasekai.sagernet.nobody.core.NbSources.all()
        val active = sources.filter { io.nekohasekai.sagernet.nobody.core.NbSources.isEnabled(it.id) }
        val rest = sources.filterNot { io.nekohasekai.sagernet.nobody.core.NbSources.isEnabled(it.id) }
        if (active.isNotEmpty()) {
            binding.sourceList.addView(groupTitle("默认开启 · 点一下复制链接"))
            active.forEach { binding.sourceList.addView(sourceRow(it)) }
        }
        if (rest.isNotEmpty()) {
            binding.sourceList.addView(groupTitle("备用与其它 · 长按可加入订阅"))
            rest.forEach { binding.sourceList.addView(sourceRow(it)) }
        }
    }

    private fun groupTitle(text: String): android.view.View {
        val view = android.widget.TextView(requireContext())
        view.text = text
        view.textSize = 11f
        view.setTextColor(io.nekohasekai.sagernet.nobody.NbPalette.textSecondary(requireContext()))
        view.setPadding(dp(4), dp(12), dp(4), dp(2))
        return view
    }

    private fun sourceRow(source: io.nekohasekai.sagernet.nobody.core.NbSource): android.view.View {
        val context = requireContext()
        val row = android.widget.LinearLayout(context)
        row.orientation = android.widget.LinearLayout.VERTICAL
        row.setPadding(dp(12), dp(10), dp(12), dp(10))
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = dp(12).toFloat()
        bg.setColor(io.nekohasekai.sagernet.nobody.NbGlass.fill(context))
        bg.setStroke(dp(1), io.nekohasekai.sagernet.nobody.NbGlass.stroke(context))
        row.background = bg
        val params = android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
        )
        params.topMargin = dp(7)
        row.layoutParams = params

        val title = android.widget.TextView(context)
        title.text = source.name + if (io.nekohasekai.sagernet.nobody.core.NbSources.isEnabled(source.id)) "  · 已启用" else ""
        title.setTextColor(io.nekohasekai.sagernet.nobody.NbPalette.textPrimary(context))
        title.textSize = 13.5f
        row.addView(title)

        val note = android.widget.TextView(context)
        note.text = source.note
        note.setTextColor(io.nekohasekai.sagernet.nobody.NbPalette.textSecondary(context))
        note.textSize = 11f
        row.addView(note)

        val url = android.widget.TextView(context)
        url.text = source.url
        url.setTextColor(io.nekohasekai.sagernet.nobody.NbPalette.textSecondary(context))
        url.textSize = 10f
        url.maxLines = 1
        url.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        url.setPadding(0, dp(3), 0, 0)
        row.addView(url)

        row.setOnClickListener {
            copyToClipboard(source.url)
        }
        row.setOnLongClickListener {
            showSourceMenu(source)
            true
        }
        return row
    }

    private fun showSourceMenu(source: io.nekohasekai.sagernet.nobody.core.NbSource) {
        val enabled = io.nekohasekai.sagernet.nobody.core.NbSources.isEnabled(source.id)
        val items = arrayListOf("复制订阅链接")
        items.add(if (enabled) "从订阅源里关掉" else "加入订阅源并启用")
        items.add("在浏览器打开看内容")
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle(source.name)
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> copyToClipboard(source.url)
                    1 -> {
                        io.nekohasekai.sagernet.nobody.core.NbSources.setEnabled(source.id, !enabled)
                        renderSources()
                        NbUi.toast(requireContext(), if (enabled) "已从订阅源关掉" else "已加入订阅源")
                    }
                    else -> openUrl(source.url)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            NbUi.toastLong(requireContext(), url)
        }
    }

    private fun copyToClipboard(text: String) {
        val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("subscription", text))
        NbUi.toast(requireContext(), getString(R.string.nobody_sub_copied))
    }
}
