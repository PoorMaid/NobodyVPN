package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.FragmentNobodyHomeBinding
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.NobodyLog
import io.nekohasekai.sagernet.nobody.NobodySubscriptions
import io.nekohasekai.sagernet.nobody.core.NbHome
import io.nekohasekai.sagernet.nobody.core.NbPool
import io.nekohasekai.sagernet.nobody.core.NbSession
import io.nekohasekai.sagernet.nobody.core.NbSources
import io.nekohasekai.sagernet.nobody.core.NbUpdate
import io.nekohasekai.sagernet.nobody.core.NbUsage
import io.nekohasekai.sagernet.nobody.core.PoolStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeFragment : Fragment() {

    private var _binding: FragmentNobodyHomeBinding? = null
    private val binding get() = _binding

    private var rendering = false
    private var lastRefreshAt = 0L
    private var lastModel: NbHome.Model? = null

    private val usageHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private val usageTick = object : Runnable {
        override fun run() {
            if (_binding == null) return
            refresh()
            usageHandler.postDelayed(this, 2_000L)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentNobodyHomeBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        NobodyLog.checkpoint("HomeFragment.onViewCreated")
        val b = _binding ?: return
        io.nekohasekai.sagernet.nobody.NbGlass.apply(b.root)
        b.version.text = getString(R.string.app_name) + "  v" + BuildConfig.VERSION_NAME
        b.version.setOnClickListener { checkUpdate() }

        b.statusCard.setOnClickListener {
            (activity as? MainActivity)?.openConnect()
        }
        b.statusCard.setOnLongClickListener {
            showStatusMenu()
            true
        }
        b.cardSession.setOnClickListener {
            (activity as? MainActivity)?.openConnect()
        }
        b.cardSession.setOnLongClickListener {
            showUsageDialog()
            true
        }

        b.btnPrimary.setOnClickListener { onPrimary() }
        b.btnNext.setOnClickListener {
            (activity as? MainActivity)?.openServers()
        }
        b.btnRefresh.setOnClickListener {
            NobodySubscriptions.fullRefresh(true)
            NbUi.toast(requireContext(), R.string.nobody_home_refresh_started)
        }
        b.btnRefresh.setOnLongClickListener {
            startActivity(Intent(requireContext(), io.nekohasekai.sagernet.nobody.SourceManagerActivity::class.java))
            true
        }

        b.cardStable.setOnClickListener {
            startActivity(
                Intent(
                    requireContext(),
                    io.nekohasekai.sagernet.nobody.browser.BrowserPrivilegeActivity::class.java,
                )
            )
        }
        b.cardTerminal.setOnClickListener {
            startActivity(
                Intent(
                    requireContext(),
                    io.nekohasekai.sagernet.nobody.browser.BrowserTerminalActivity::class.java,
                )
            )
        }
        b.cardToolkit.setOnClickListener {
            startActivity(
                Intent(
                    requireContext(),
                    io.nekohasekai.sagernet.nobody.browser.NbToolboxActivity::class.java,
                )
            )
        }
        b.rowBrowser.setOnClickListener {
            io.nekohasekai.sagernet.nobody.browser.BrowserActivity.open(requireContext())
        }
        b.rowWebsite.setOnClickListener { openExternal("https://nobady.bbroot.com") }
        b.rowGithub.setOnClickListener { openExternal("https://github.com/PoorMaid/NobodyVPN") }
        b.rowEmail.setOnClickListener {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:tyxypoor@outlook.com")
            }
            try {
                startActivity(intent)
            } catch (e: Exception) {
                NbUi.toastLong(requireContext(), "tyxypoor@outlook.com")
            }
        }
        b.btnNekobox.setOnClickListener { openExternal("https://github.com/MatsuriDayo/NekoBoxForAndroid") }
        b.btnAntilost.setOnClickListener {
            val main = activity as? MainActivity
            if (main != null) main.openKeepAlive()
            else startActivity(Intent(requireContext(), AntiLostActivity::class.java))
        }

        updateLogButton()
        NobodySubscriptions.addListener(listener)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) refresh()
        refreshChannels()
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
        usageHandler.removeCallbacks(usageTick)
        NobodySubscriptions.removeListener(listener)
        _binding = null
        super.onDestroyView()
    }

    private fun ui(block: () -> Unit) {
        val root = _binding?.root ?: return
        root.post { if (_binding != null) runCatching { block() } }
    }

    private val listener = object : NobodySubscriptions.Listener {
        override fun onPhase(phase: NobodySubscriptions.Phase) {
            ui { refresh() }
        }

        override fun onStatus(text: String) {
            ui { refresh() }
        }

        override fun onList() {
            ui { refresh() }
        }

        override fun onStats(stats: PoolStats) {
            ui { bind(stats) }
        }
    }

    private fun refreshChannels() {
        val b = _binding ?: return
        val app = b.root.context.applicationContext
        io.nekohasekai.sagernet.nobody.core.NbTask.io {
            val status = io.nekohasekai.sagernet.nobody.core.NbPriv.status(app)
            val linux = io.nekohasekai.sagernet.nobody.core.NbLinux.installed(app)
            io.nekohasekai.sagernet.nobody.NbUi.post {
                val current = _binding ?: return@post
                current.stableLine.text = if (status.escalated) {
                    io.nekohasekai.sagernet.nobody.core.NbPriv.label(status.best) + " · 已授权"
                } else {
                    "未授权 · 查看提权"
                }
                current.terminalLine.text = if (linux) "Alpine Linux 就绪" else "命令行与 Linux 环境"
            }
        }
    }

    private fun refresh() {
        if (_binding == null || rendering) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastRefreshAt < 1_200L && lastModel != null) return
        lastRefreshAt = now
        rendering = true
        lifecycleScope.launch {
            val stats = try {
                withContext(Dispatchers.IO) { NbPool.stats(DataStore.selectedProxy) }
            } catch (e: Throwable) {
                null
            }
            rendering = false
            if (_binding == null) return@launch
            if (stats != null) bind(stats)
        }
    }

    private fun bind(stats: PoolStats) {
        val b = _binding ?: return
        val phase = NobodySubscriptions.phase
        val model = NbHome.compose(
            b.root.context,
            stats,
            NbSession.snapshot(),
            NbUsage.snapshot(),
            NbSources.enabledSources().size,
            phase == NobodySubscriptions.Phase.CONNECTED,
            phase == NobodySubscriptions.Phase.CONNECTING,
        )
        lastModel = model
        b.cardStatus.text = model.status
        b.cardNode.text = model.nodeLine
        b.cardExtra.text = model.poolLine
        b.sessionLine.text = model.sessionLine
        b.sourceLine.text = model.sourceLine
        if (b.btnPrimary.text.toString() != model.primaryLabel) {
            b.btnPrimary.text = model.primaryLabel
        }
        b.btnPrimary.isEnabled = model.primaryKind != NbHome.Kind.WAITING
    }

    private fun onPrimary() {
        val b = _binding ?: return
        when (lastModel?.primaryKind ?: NbHome.Kind.CONNECT) {
            NbHome.Kind.DISCONNECT -> {
                NobodySubscriptions.stop()
                NbUi.toast(requireContext(), R.string.nobody_home_disconnected)
                refresh()
            }
            NbHome.Kind.WAITING -> Unit
            NbHome.Kind.CONNECT -> {
                b.btnPrimary.isEnabled = false
                viewLifecycleOwner.lifecycleScope.launch {
                    val node = try {
                        NobodySubscriptions.connectBest()
                    } catch (e: Throwable) {
                        null
                    }
                    if (_binding == null) return@launch
                    if (node == null) {
                        NbUi.toast(requireContext(), R.string.nobody_home_connect_none)
                        (activity as? MainActivity)?.openServers()
                    } else {
                        NbUi.toast(requireContext(), getString(R.string.nobody_home_connect_done, node.displayName()))
                    }
                    refresh()
                }
            }
        }
    }

    private fun showStatusMenu() {
        val model = lastModel ?: return
        val host = context ?: return
        NbSheet.showMenu(
            requireActivity(),
            getString(R.string.nobody_home_menu_title),
            model.status,
            listOf(
                NbSheet.Action(getString(R.string.nobody_home_menu_detail), R.drawable.ic_nobody_label) {
                    showUsageDialog()
                },
                NbSheet.Action(getString(R.string.nobody_home_menu_servers), R.drawable.ic_nobody_label) {
                    (activity as? MainActivity)?.openServers()
                },
                NbSheet.Action(getString(R.string.nobody_home_menu_copy), R.drawable.ic_nobody_copy) {
                    val text = listOf(model.status, model.nodeLine, model.poolLine, model.sessionLine, model.sourceLine)
                        .joinToString("\n")
                    val cm = host.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("nobody", text))
                    NbUi.toast(host, R.string.nobody_home_copied)
                },
            ),
        )
    }

    private fun showUsageDialog() {
        val host = context ?: return
        val usage = NbUsage.snapshot()
        val session = NbSession.snapshot()
        val message = getString(
            R.string.nobody_usage_today,
            NbUsage.format(usage.up),
            NbUsage.format(usage.down),
            NbUsage.formatDuration(usage.seconds),
        ) + "\n" + getString(
            R.string.nobody_usage_total,
            NbUsage.format(usage.totalUp),
            NbUsage.format(usage.totalDown),
        ) + "\n\n" + getString(
            R.string.nobody_home_session_line,
            NbUsage.formatDuration(session.seconds),
            NbUsage.format(session.up),
            NbUsage.format(session.down),
            session.connects,
        )
        com.google.android.material.dialog.MaterialAlertDialogBuilder(host)
            .setTitle(R.string.nobody_usage_title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.nobody_usage_reset) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    NbUsage.clear()
                    NbUi.toast(host, R.string.nobody_usage_reset_done)
                    refresh()
                }
            }
            .show()
    }

    private fun checkUpdate() {
        val host = context ?: return
        NbUi.toast(host, R.string.nobody_update_checking)
        viewLifecycleOwner.lifecycleScope.launch {
            if (!isAdded) return@launch
            val latest = NbUpdate.check()
            if (!isAdded) return@launch
            when {
                latest == null -> NbUi.toast(host, R.string.nobody_update_failed)
                NbUpdate.isNewer(latest.version) -> {
                    com.google.android.material.dialog.MaterialAlertDialogBuilder(host)
                        .setTitle(getString(R.string.nobody_update_found, latest.version))
                        .setMessage(getString(R.string.nobody_update_current, NbUpdate.currentVersion()))
                        .setPositiveButton(R.string.nobody_update_open) { _, _ ->
                            latest.url.takeIf { it.isNotBlank() }?.let { openExternal(it) }
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                }
                else -> NbUi.toast(host, R.string.nobody_update_latest)
            }
        }
    }

    private fun updateLogButton() {
        val b = _binding ?: return
        b.btnNobodyLog.text = getString(
            if (NobodyLog.isEnabled()) R.string.nobody_log_disable else R.string.nobody_log_enable
        )
        b.btnNobodyLog.setOnClickListener {
            try {
                NobodyLog.checkpoint("btnNobodyLog clicked")
                if (NobodyLog.isEnabled()) {
                    NobodyLog.stop()
                    NbUi.toast(context, R.string.nobody_log_stopped)
                } else {
                    NobodyLog.init(requireContext().filesDir)
                    NobodyLog.start()
                    NobodyLog.i("UI", "log enabled by user")
                    NbUi.toast(context, R.string.nobody_log_started)
                }
                updateLogButton()
            } catch (e: Throwable) {
                NobodyLog.checkpoint("btnNobodyLog ERROR: ${e.javaClass.simpleName}: ${e.message}")
                NbUi.toastLong(context, "日志出错: ${e.message}")
            }
        }
    }

    private fun openExternal(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (e: Exception) {
            NbUi.toastLong(requireContext(), url)
        }
    }
}