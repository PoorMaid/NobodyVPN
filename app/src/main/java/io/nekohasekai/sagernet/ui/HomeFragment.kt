package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.FragmentNobodyHomeBinding
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.nobody.NobodyLog
import io.nekohasekai.sagernet.nobody.NobodySubscriptions
import io.nekohasekai.sagernet.nobody.core.NbPool
import io.nekohasekai.sagernet.nobody.core.NbUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeFragment : Fragment() {

    private var _binding: FragmentNobodyHomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentNobodyHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        NobodyLog.checkpoint("HomeFragment.onViewCreated")
        binding.version.text = getString(R.string.app_name) + "  v" + BuildConfig.VERSION_NAME

        binding.version.setOnClickListener { checkUpdate() }
        binding.statusCard.setOnClickListener {
            (activity as? MainActivity)?.openConnect()
        }
        binding.statusCard.setOnLongClickListener {
            showUsageDialog()
            true
        }
        NobodySubscriptions.addListener(listener)

        binding.rowWebsite.setOnClickListener {
            openExternal("https://nobady.bbroot.com")
        }
        binding.rowGithub.setOnClickListener {
            openExternal("https://github.com/PoorMaid/NobodyVPN")
        }
        binding.rowEmail.setOnClickListener {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:tyxypoor@outlook.com")
            }
            try {
                startActivity(intent)
            } catch (e: Exception) {
                io.nekohasekai.sagernet.nobody.NbUi.toastLong(requireContext(), "tyxypoor@outlook.com")
            }
        }
        binding.btnNekobox.setOnClickListener {
            openExternal("https://github.com/MatsuriDayo/NekoBoxForAndroid")
        }
        binding.btnAntilost.setOnClickListener {
            startActivity(Intent(requireContext(), AntiLostActivity::class.java))
        }
        updateLogButton()
        refreshCard()
        binding.btnNobodyLog.setOnClickListener {
            try {
                NobodyLog.checkpoint("btnNobodyLog clicked")
                if (NobodyLog.isEnabled()) {
                    NobodyLog.stop()
                    io.nekohasekai.sagernet.nobody.NbUi.toast(context, R.string.nobody_log_stopped)
                } else {
                    NobodyLog.init(requireContext().filesDir)
                    NobodyLog.start()
                    NobodyLog.i("UI", "log enabled by user")
                    io.nekohasekai.sagernet.nobody.NbUi.toast(context, R.string.nobody_log_started)
                }
                updateLogButton()
            } catch (e: Throwable) {
                NobodyLog.checkpoint("btnNobodyLog ERROR: ${e.javaClass.simpleName}: ${e.message}")
                io.nekohasekai.sagernet.nobody.NbUi.toastLong(context, "日志出错: ${e.message}")
            }
        }
    }

    override fun onResume() {
        super.onResume()
        _binding?.let { refreshCard() }
    }

    private val usageHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private val usageTick = object : Runnable {
        override fun run() {
            if (_binding == null) return
            refreshCard()
            usageHandler.postDelayed(this, 2_000L)
        }
    }

    override fun onStart() {
        super.onStart()
        usageHandler.removeCallbacks(usageTick)
        usageHandler.postDelayed(usageTick, 2_000L)
    }

    override fun onStop() {
        usageHandler.removeCallbacks(usageTick)
        super.onStop()
    }

    override fun onDestroyView() {
        NobodySubscriptions.removeListener(listener)
        _binding = null
        super.onDestroyView()
    }

    private val listener = object : NobodySubscriptions.Listener {
        override fun onPhase(phase: NobodySubscriptions.Phase) {
            val root = _binding?.root ?: return
            root.post { refreshCard() }
        }

        override fun onStatus(text: String) {
            val root = _binding?.root ?: return
            root.post { refreshCard() }
        }

        override fun onList() {
            val root = _binding?.root ?: return
            root.post { refreshCard() }
        }

        override fun onStats(stats: io.nekohasekai.sagernet.nobody.core.PoolStats) {
            val root = _binding?.root ?: return
            root.post { renderCard(stats) }
        }
    }

    private fun refreshCard() {
        lifecycleScope.launch {
            val stats = try {
                withContext(Dispatchers.IO) { NbPool.stats(DataStore.selectedProxy) }
            } catch (e: Throwable) {
                null
            }
            if (stats != null) renderCard(stats)
        }
    }

    private fun renderCard(stats: io.nekohasekai.sagernet.nobody.core.PoolStats) {
        val binding = _binding ?: return
        val connected = DataStore.serviceState.canStop
        binding.cardStatus.text = when {
            connected && NobodySubscriptions.phase == NobodySubscriptions.Phase.CONNECTED ->
                getString(R.string.nobody_home_card_connected)
            connected -> getString(R.string.nobody_home_card_connecting)
            else -> getString(R.string.nobody_home_card_idle)
        }
        binding.cardNode.text = if (stats.currentName != null) {
            if (stats.currentPing > 0) {
                getString(R.string.nobody_home_card_node, stats.currentName, stats.currentPing)
            } else {
                getString(R.string.nobody_home_card_node_plain, stats.currentName)
            }
        } else {
            getString(R.string.nobody_home_card_no_node)
        }
        val usage = io.nekohasekai.sagernet.nobody.core.NbUsage.snapshot()
        binding.cardExtra.text = getString(
            R.string.nobody_home_card_pool,
            stats.alive,
            stats.unknown,
            stats.dead,
        ) + "\n" + getString(
            R.string.nobody_usage_line,
            io.nekohasekai.sagernet.nobody.core.NbUsage.format(usage.up),
            io.nekohasekai.sagernet.nobody.core.NbUsage.format(usage.down),
        )
    }

    private fun showUsageDialog() {
        val host = context ?: return
        val usage = io.nekohasekai.sagernet.nobody.core.NbUsage.snapshot()
        val message = getString(
            R.string.nobody_usage_today,
            io.nekohasekai.sagernet.nobody.core.NbUsage.format(usage.up),
            io.nekohasekai.sagernet.nobody.core.NbUsage.format(usage.down),
            io.nekohasekai.sagernet.nobody.core.NbUsage.formatDuration(usage.seconds),
        ) + "\n" + getString(
            R.string.nobody_usage_total,
            io.nekohasekai.sagernet.nobody.core.NbUsage.format(usage.totalUp),
            io.nekohasekai.sagernet.nobody.core.NbUsage.format(usage.totalDown),
        )
        com.google.android.material.dialog.MaterialAlertDialogBuilder(host)
            .setTitle(R.string.nobody_usage_title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.nobody_usage_reset) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    io.nekohasekai.sagernet.nobody.core.NbUsage.clear()
                    io.nekohasekai.sagernet.nobody.NbUi.toast(host, R.string.nobody_usage_reset_done)
                    refreshCard()
                }
            }
            .show()
    }

    private fun checkUpdate() {
        val host = context ?: return
        io.nekohasekai.sagernet.nobody.NbUi.toast(host, R.string.nobody_update_checking)
        viewLifecycleOwner.lifecycleScope.launch {
            if (!isAdded) return@launch
            val latest = NbUpdate.check()
            if (!isAdded) return@launch
            val ctx = host
            when {
                latest == null -> io.nekohasekai.sagernet.nobody.NbUi.toast(ctx, R.string.nobody_update_failed)
                NbUpdate.isNewer(latest.version) -> {
                    com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                        .setTitle(getString(R.string.nobody_update_found, latest.version))
                        .setMessage(getString(R.string.nobody_update_current, NbUpdate.currentVersion()))
                        .setPositiveButton(R.string.nobody_update_open) { _, _ ->
                            latest.url.takeIf { it.isNotBlank() }?.let { openExternal(it) }
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                }
                else -> io.nekohasekai.sagernet.nobody.NbUi.toast(ctx, R.string.nobody_update_latest)
            }
        }
    }

    private fun updateLogButton() {
        binding.btnNobodyLog.text = getString(
            if (NobodyLog.isEnabled()) R.string.nobody_log_disable else R.string.nobody_log_enable
        )
    }

    private fun openExternal(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (e: Exception) {
            io.nekohasekai.sagernet.nobody.NbUi.toastLong(requireContext(), url)
        }
    }

}
