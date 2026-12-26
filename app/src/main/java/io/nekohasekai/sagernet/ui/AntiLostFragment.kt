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
    }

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
