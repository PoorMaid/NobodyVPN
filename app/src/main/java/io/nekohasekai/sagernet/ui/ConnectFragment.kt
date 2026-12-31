package io.nekohasekai.sagernet.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.databinding.FragmentNobodyConnectBinding
import io.nekohasekai.sagernet.nobody.AppProxyActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbSceneSheet
import io.nekohasekai.sagernet.nobody.NobodySubscriptions
import io.nekohasekai.sagernet.nobody.NobodyTheme
import io.nekohasekai.sagernet.nobody.core.NbPrefs
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ServerListActivity
import io.nekohasekai.sagernet.nobody.SourceManagerActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.nekohasekai.sagernet.nobody.core.NbErr

class ConnectFragment : Fragment() {

    private var _binding: FragmentNobodyConnectBinding? = null
    private val binding get() = _binding!!

    private var connectedAt = 0L
    private var lastTx = 0L
    private var lastRx = 0L

    private val vpnPermission =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                SagerNet.startService()
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentNobodyConnectBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        io.nekohasekai.sagernet.nobody.NbGlass.apply(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(binding.root)
        NobodySubscriptions.addListener(listener)

        binding.btnConnect.setOnClickListener {
            onBigButton()
        }
        attachPressFeedback()
        binding.batteryWarn.setOnClickListener {
            showBatteryDialog()
        }
        binding.btnTheme.setOnClickListener {
            NobodyTheme.showPicker(requireActivity())
        }
        binding.rowServerList.setOnClickListener {
            val main = activity as? MainActivity
            if (main != null) main.openServers()
            else startActivity(Intent(requireContext(), ServerListActivity::class.java))
        }
        binding.rowNetPulse.setOnClickListener {
            goNetPulse()
        }
        binding.rowNetPulse.setOnLongClickListener {
            runCatching {
                val cm = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("nobody", NET_PULSE_URL))
            }
            io.nekohasekai.sagernet.nobody.NbUi.toast(context, getString(R.string.nobody_node_copied))
            true
        }
        binding.btnAppProxy.setOnClickListener {
            startActivity(Intent(requireContext(), AppProxyActivity::class.java))
        }
        binding.btnSources.setOnClickListener {
            startActivity(Intent(requireContext(), SourceManagerActivity::class.java))
        }
        binding.btnBest.setOnClickListener {
            connectBest()
        }
        binding.modeText.setOnClickListener {
            showQuickSettings()
        }
        binding.egressText.setOnClickListener { runEgressManual() }
        binding.egressText.setOnLongClickListener {
            io.nekohasekai.sagernet.nobody.EgressSheet.show(requireActivity())
            true
        }
        binding.routeText.setOnClickListener {
            showRouteModeDialog()
        }
        binding.currentServer.setOnClickListener {
            val main = activity as? MainActivity
            if (main != null) main.openServers()
            else startActivity(Intent(requireContext(), ServerListActivity::class.java))
        }
        binding.currentServer.setOnLongClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val entity = NobodySubscriptions.selectedEntity()
                if (entity == null) {
                    io.nekohasekai.sagernet.nobody.NbUi.toast(context, getString(R.string.nobody_none_selected))
                } else {
                    val text = entity.displayName() + "\n" + entity.displayAddress()
                    runCatching {
                        val cm = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("nobody", text))
                    }
                    io.nekohasekai.sagernet.nobody.NbUi.toast(context, getString(R.string.nobody_node_copied))
                }
            }
            true
        }

        if (NobodyTheme.migrateIfNeeded(requireContext())) {
            requireActivity().recreate()
            return
        }
        NobodySubscriptions.syncPhaseFromService()
        renderPhase(NobodySubscriptions.phase)
        refreshServerInfo()
        view.post { refreshStats() }
        updateBatteryWarn()
        NobodySubscriptions.autoSyncIfStale()
        if (NbPrefs.autoConnect && !DataStore.serviceState.canStop) {
            view.post { connectBest(silent = true) }
        }
    }

    override fun onResume() {
        super.onResume()
        _binding?.let {
            updateBatteryWarn()
            updateModeText()
        }
    }

    private fun showRouteModeDialog() {
        val route = io.nekohasekai.sagernet.nobody.core.NbRoute
        val entries = route.entries(requireContext())
        val current = route.current()
        val actions = ArrayList<io.nekohasekai.sagernet.nobody.NbSheet.Action>(entries.size)
        for (entry in entries) {
            actions.add(
                io.nekohasekai.sagernet.nobody.NbSheet.Action(
                    label = entry.title,
                    icon = entry.icon,
                    detail = entry.detail,
                    badge = if (entry.mode == current) getString(R.string.nobody_route_current_tag) else null,
                ) { applyRouteMode(entry.mode) },
            )
        }
        val subtitle = getString(R.string.nobody_route_sheet_sub, route.describe(requireContext())) + "\n" + route.applied()
        io.nekohasekai.sagernet.nobody.NbSheet.showMenu(
            requireActivity(),
            getString(R.string.nobody_route_title),
            subtitle,
            actions,
        )
    }

    private fun applyRouteMode(mode: Int) {
        val route = io.nekohasekai.sagernet.nobody.core.NbRoute
        val label = route.label(mode)
        val wasConnected = DataStore.serviceState.canStop
        route.setMode(mode, rebuild = false)
        updateModeText()
        if (!wasConnected) {
            io.nekohasekai.sagernet.nobody.NbUi.toast(
                requireContext(),
                getString(R.string.nobody_route_applied, label) + "，" + getString(R.string.nobody_route_none_applied),
            )
            return
        }
        io.nekohasekai.sagernet.nobody.NbUi.toast(requireContext(), getString(R.string.nobody_route_reloading, label))
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { route.rebuild() }
                .onSuccess {
                    io.nekohasekai.sagernet.nobody.core.NbEventLog.record("分流模式重建隧道: " + label)
                    if (isAdded) {
                        io.nekohasekai.sagernet.nobody.NbUi.toast(
                            requireContext(),
                            getString(R.string.nobody_route_applied, label) + "，" + getString(R.string.nobody_route_tunnel_rebuilt),
                        )
                        updateModeText()
                    }
                }
                .onFailure {
                    if (isAdded) {
                        io.nekohasekai.sagernet.nobody.NbUi.toast(
                            requireContext(),
                            getString(R.string.nobody_action_failed, it.message ?: ""),
                        )
                    }
                }
        }
    }

    private fun showQuickSettings() {
        val labels = arrayOf(
            getString(R.string.nobody_auto_heal),
            getString(R.string.nobody_auto_improve),
            getString(R.string.nobody_auto_connect),
            getString(R.string.nobody_auto_sync),
            getString(R.string.nobody_boot_connect),
        )
        val checked = booleanArrayOf(
            NbPrefs.autoHeal,
            NbPrefs.autoImprove,
            NbPrefs.autoConnect,
            NbPrefs.autoSync,
            NbPrefs.bootConnect,
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.nobody_quick_settings)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                NbPrefs.autoHeal = checked[0]
                val improve = checked[1]
                if (improve != NbPrefs.autoImprove) {
                    NbPrefs.autoImprove = improve
                    if (improve) NobodySubscriptions.startAutoImprove()
                    else NobodySubscriptions.stopAutoImprove()
                }
                NbPrefs.autoConnect = checked[2]
                NbPrefs.autoSync = checked[3]
                if (checked[3]) io.nekohasekai.sagernet.nobody.core.NbAutoSync.start()
                applyBootConnect(checked[4])
                updateModeText()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun applyBootConnect(enable: Boolean) {
        NbPrefs.bootConnect = enable
        runCatching {
            io.nekohasekai.sagernet.BootReceiver.enabled = enable
            DataStore.configurationStore.putBoolean(io.nekohasekai.sagernet.Key.PERSIST_ACROSS_REBOOT, enable)
        }
        io.nekohasekai.sagernet.nobody.NbUi.toast(
            context,
            getString(if (enable) R.string.nobody_boot_connect_on else R.string.nobody_boot_connect_off),
        )
    }

    private fun connectBest(silent: Boolean = false) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val best = NobodySubscriptions.connectBest()
                if (best == null) {
                    if (!silent) {
                        io.nekohasekai.sagernet.nobody.NbUi.toast(context, getString(R.string.nobody_best_none))
                    }
                    return@launch
                }
                if (!silent) NobodySubscriptions.reportStatus(best.displayName())
            } catch (e: Throwable) {
                if (!silent) {
                    io.nekohasekai.sagernet.nobody.NbUi.toastLong(
                        context,
                        getString(R.string.nobody_action_failed, e.message ?: e.javaClass.simpleName),
                    )
                }
            }
        }
    }

    private var egressNeutralColor = 0

    private fun updateEgressText() {
        val core = io.nekohasekai.sagernet.nobody.core.NbEgress
        val connected = DataStore.serviceState == BaseService.State.Connected
        if (egressNeutralColor == 0) egressNeutralColor = binding.egressText.currentTextColor
        binding.egressText.text = if (connected) {
            getString(R.string.nobody_egress_line, core.summary())
        } else {
            getString(R.string.nobody_egress_line_idle)
        }
        val bad = connected && core.last != null && core.last?.ok == false
        binding.egressText.setTextColor(if (bad) io.nekohasekai.sagernet.nobody.NbPalette.danger(requireContext()) else egressNeutralColor)
    }

    private fun runEgressManual() {
        if (DataStore.serviceState != BaseService.State.Connected) {
            io.nekohasekai.sagernet.nobody.NbUi.toast(context, getString(R.string.nobody_egress_need_connect))
            return
        }
        binding.egressText.text = getString(R.string.nobody_egress_testing2)
        viewLifecycleOwner.lifecycleScope.launch {
            val core = io.nekohasekai.sagernet.nobody.core.NbEgress
            val result = runCatching { core.check() }.getOrElse {
                io.nekohasekai.sagernet.nobody.core.NbEgress.Result(false, 0L, "", it.javaClass.simpleName)
            }
            updateEgressText()
            io.nekohasekai.sagernet.nobody.core.NbEventLog.record(core.describe(result))
            io.nekohasekai.sagernet.nobody.NbUi.toastLong(context, core.describe(result))
        }
    }

    private fun updateModeText() {
        val on = getString(R.string.nobody_on)
        val off = getString(R.string.nobody_off)
        binding.modeText.text = getString(
            R.string.nobody_mode_line,
            if (NbPrefs.autoHeal) on else off,
            if (NbPrefs.autoImprove) on else off,
        )
        val scene = NbSceneSheet.statusLine()
        val prefer = NbPrefs.preferRegion
        val route = io.nekohasekai.sagernet.nobody.core.NbRoute
        val appliedTag = if (DataStore.serviceState.canStop && route.matchesApplied()) " · " + getString(R.string.nobody_route_current_tag) else ""
        binding.routeText.text = getString(
            R.string.nobody_route_line,
            route.label(NbPrefs.routeMode) + appliedTag,
        ) + if (prefer.isBlank()) "" else " · " + getString(
            R.string.nobody_prefer_region_line,
            io.nekohasekai.sagernet.nobody.core.NbRegion.label(prefer),
        ) + scene
        updateEgressText()
    }

    private fun isIgnoringBatteryOptimizations(): Boolean =
        io.nekohasekai.sagernet.nobody.core.NbKeepAlive.batteryExempt(requireContext())

    private fun isBackgroundRestricted(): Boolean =
        io.nekohasekai.sagernet.nobody.core.NbKeepAlive.backgroundRestricted(requireContext())

    private fun updateBatteryWarn() {
        val exempt = isIgnoringBatteryOptimizations()
        val restricted = isBackgroundRestricted()
        binding.batteryWarn.visibility = if (exempt && !restricted) View.GONE else View.VISIBLE
        binding.batteryText.text = getString(
            if (restricted) R.string.nobody_restricted_warn else R.string.nobody_battery_warn
        )
    }

    private fun showBatteryDialog() {
        val message = if (isBackgroundRestricted()) {
            getString(R.string.nobody_battery_msg) + "\n\n" + getString(R.string.nobody_battery_restricted_msg)
        } else {
            getString(R.string.nobody_battery_msg)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.nobody_battery_title)
            .setMessage(message)
            .setPositiveButton(R.string.nobody_battery_grant) { _, _ -> requestBatteryExemption() }
            .setNeutralButton(R.string.nobody_battery_settings) { _, _ -> openBatterySettings() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openBatterySettings() {
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: Exception) {
                binding.statusText.text = getString(R.string.nobody_battery_warn)
            }
        }
    }

    private fun requestBatteryExemption() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            intent.data = Uri.parse("package:" + requireContext().packageName)
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                binding.statusText.text = getString(R.string.nobody_battery_warn)
            }
        }
    }

    private fun onBigButton() {
        val phase = NobodySubscriptions.phase
        val busy = phase == NobodySubscriptions.Phase.CONNECTED ||
            phase == NobodySubscriptions.Phase.CONNECTING ||
            phase == NobodySubscriptions.Phase.INIT ||
            phase == NobodySubscriptions.Phase.TESTING
        if (busy) {
            if (phase == NobodySubscriptions.Phase.CONNECTED) {
                com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.nobody_disconnect)
                    .setMessage(R.string.nobody_disconnect_confirm)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok) { _, _ -> doStop() }
                    .show()
            } else {
                doStop()
            }
            return
        }
        if (DataStore.serviceState == BaseService.State.Connected || DataStore.serviceState.canStop) {
            doStop()
            return
        }
        startFullFlow()
    }

    private fun doStop() {
        SagerNet.stopService()
        NobodySubscriptions.stop()
        NobodySubscriptions.setPhase(NobodySubscriptions.Phase.DISCONNECTED)
        renderPhase(NobodySubscriptions.Phase.DISCONNECTED)
        io.nekohasekai.sagernet.nobody.NbUi.toast(context, getString(R.string.nobody_stopped))
    }

    private fun refreshStats() {
        NbTask.io {
            runCatching { NobodySubscriptions.publishStats() }
        }
    }

    private fun startFullFlow() {
        NobodySubscriptions.fullRefresh(force = true)
    }

    private var pulseAnim: android.animation.AnimatorSet? = null

    private var glowAnim: android.animation.ValueAnimator? = null

    private fun startPulse() {
        val binding = _binding ?: return
        if (pulseAnim?.isRunning == true) return
        if (NobodySubscriptions.phase != NobodySubscriptions.Phase.CONNECTED) return
        val view = binding.pulseRing
        val scaleX = android.animation.ObjectAnimator.ofFloat(view, "scaleX", 1f, 1.32f)
        val scaleY = android.animation.ObjectAnimator.ofFloat(view, "scaleY", 1f, 1.32f)
        val fade = android.animation.ObjectAnimator.ofFloat(view, "alpha", 0.5f, 0f)
        val set = android.animation.AnimatorSet()
        set.playTogether(scaleX, scaleY, fade)
        set.duration = 1700L
        set.interpolator = android.view.animation.DecelerateInterpolator()
        set.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (pulseAnim === set && NobodySubscriptions.phase == NobodySubscriptions.Phase.CONNECTED) {
                    set.start()
                }
            }
        })
        pulseAnim = set
        set.start()
    }

    private fun startGlow() {
        val binding = _binding ?: return
        if (glowAnim?.isRunning == true) return
        val view = binding.glowRing
        val anim = android.animation.ValueAnimator.ofFloat(0.18f, 0.55f)
        anim.duration = 2200L
        anim.repeatMode = android.animation.ValueAnimator.REVERSE
        anim.repeatCount = android.animation.ValueAnimator.INFINITE
        anim.addUpdateListener { view.alpha = it.animatedValue as Float }
        glowAnim = anim
        anim.start()
    }

    private fun stopGlow() {
        glowAnim?.cancel()
        glowAnim = null
        _binding?.glowRing?.alpha = 0.25f
    }

    private fun stopPulse() {
        pulseAnim?.cancel()
        pulseAnim = null
        _binding?.pulseRing?.let {
            it.alpha = 0f
            it.scaleX = 1f
            it.scaleY = 1f
        }
    }

    private fun goNetPulse() {
        val intent = Intent(requireContext(), io.nekohasekai.sagernet.nobody.browser.BrowserActivity::class.java)
            .putExtra(io.nekohasekai.sagernet.nobody.browser.BrowserActivity.EXTRA_URL, NET_PULSE_URL)
        runCatching { startActivity(intent) }.onFailure {
            io.nekohasekai.sagernet.nobody.NbUi.toast(context, "打不开浏览器：" + NbErr.text(it))
        }
    }

    private fun attachPressFeedback() {
        val binding = _binding ?: return
        binding.btnConnect.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start()
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            }
            false
        }
    }

    private fun startSpin() {
        val anim = AnimationUtils.loadAnimation(requireContext(), R.anim.nobody_arc_rotate)
        binding.connectIcon.startAnimation(anim)
    }

    private fun stopSpin() {
        binding.connectIcon.clearAnimation()
    }

    private fun renderPhase(phase: NobodySubscriptions.Phase) {
        val binding = _binding ?: return
        when (phase) {
            NobodySubscriptions.Phase.CONNECTED -> {
                connectedAt = System.currentTimeMillis()
                stopSpin()
                binding.statusText.text = getString(R.string.nobody_connected)
                binding.connectLabel.text = getString(R.string.nobody_disconnect)
                binding.connectIcon.setImageResource(R.drawable.nobody_ic_check)
                binding.btnConnect.setBackgroundResource(R.drawable.nobody_circle_bg_on)
                startPulse()
                startGlow()
            }
            NobodySubscriptions.Phase.CONNECTING -> {
                startSpin()
                binding.statusText.text = getString(R.string.nobody_connecting)
                binding.connectLabel.text = getString(R.string.nobody_initializing)
                binding.connectIcon.setImageResource(R.drawable.nobody_ic_sync)
                binding.btnConnect.setBackgroundResource(R.drawable.nobody_circle_bg_loading)
                stopPulse()
                startGlow()
            }
            NobodySubscriptions.Phase.INIT, NobodySubscriptions.Phase.TESTING -> {
                startSpin()
                binding.statusText.text = getString(R.string.nobody_praying)
                binding.connectLabel.text = getString(R.string.nobody_initializing)
                binding.connectIcon.setImageResource(R.drawable.nobody_ic_sync)
                binding.btnConnect.setBackgroundResource(R.drawable.nobody_circle_bg_loading)
            }
            else -> {
                stopPulse()
                stopGlow()
                connectedAt = 0L
                io.nekohasekai.sagernet.nobody.core.NbUsage.flush()
                stopSpin()
                binding.statusText.text = getString(R.string.nobody_not_connected)
                binding.connectLabel.text = getString(R.string.nobody_connect_start)
                binding.connectIcon.setImageResource(R.drawable.nobody_ic_power)
                binding.btnConnect.setBackgroundResource(R.drawable.nobody_circle_bg_off)
            }
        }
        binding.progress.visibility =
            if (phase == NobodySubscriptions.Phase.INIT || phase == NobodySubscriptions.Phase.TESTING ||
                phase == NobodySubscriptions.Phase.CONNECTING
            )
                View.VISIBLE else View.GONE
        refreshServerInfo()
    }

    private fun refreshServerInfo() {
        NbTask.launch {
            val servers = NobodySubscriptions.allServers()
            val selected = NobodySubscriptions.selectedEntity()
            withContext(Dispatchers.Main) {
                _binding ?: return@withContext
                binding.serverCount.text = getString(R.string.nobody_servers_unit, servers.size)
                renderInfoText(selected)
                refreshStats()
            }
        }
    }

    private fun renderInfoText(selected: Any?) {
        val entity = selected as? io.nekohasekai.sagernet.database.ProxyEntity
        val phase = NobodySubscriptions.phase
        val connected = phase == NobodySubscriptions.Phase.CONNECTED ||
            phase == NobodySubscriptions.Phase.CONNECTING
        when {
            entity == null -> binding.currentServer.text = getString(R.string.nobody_none_selected)
            connected -> binding.currentServer.text = getString(R.string.nobody_current_server_prefix) +
                entity.displayName() +
                if (entity.ping > 0) " · " + entity.ping + " ms" else ""
            else -> binding.currentServer.text = getString(R.string.nobody_none_selected)
        }
        renderSpeed(lastTx, lastRx)
    }

    private fun renderSpeed(tx: Long, rx: Long) {
        val b = _binding ?: return
        val connected = NobodySubscriptions.phase == NobodySubscriptions.Phase.CONNECTED
        b.speedText.text = if (connected) {
            getString(R.string.nobody_speed_now, formatSpeed(tx), formatSpeed(rx))
        } else {
            getString(R.string.nobody_speed_idle)
        }
        val session = io.nekohasekai.sagernet.nobody.core.NbSession.snapshot()
        b.speedSession.text = if (session.connects > 0) {
            getString(
                R.string.nobody_connect_session,
                io.nekohasekai.sagernet.nobody.core.NbUsage.format(session.up),
                io.nekohasekai.sagernet.nobody.core.NbUsage.format(session.down),
                io.nekohasekai.sagernet.nobody.core.NbUsage.formatDuration(session.seconds),
            )
        } else {
            getString(R.string.nobody_speed_session_idle)
        }
    }

    fun onServiceStateChanged(state: BaseService.State) {
        if (_binding == null) return
        NobodySubscriptions.syncPhaseFromService()
        renderPhase(NobodySubscriptions.phase)
        renderSpeed(lastTx, lastRx)
        if (_binding != null) updateEgressText()
    }

    fun onSpeedUpdate(tx: Long, rx: Long) {
        lastTx = tx
        lastRx = rx
        renderSpeed(tx, rx)
    }

    private fun formatDuration(ms: Long): String {
        val total = if (ms > 0) ms / 1000 else 0
        return String.format("%02d:%02d", total / 60, total % 60)
    }

    private fun formatSpeed(bps: Long): String {
        return when {
            bps >= 1024 * 1024 -> String.format("%.1f MB/s", bps / 1024.0 / 1024.0)
            bps >= 1024 -> String.format("%.1f KB/s", bps / 1024.0)
            else -> bps.toString() + " B/s"
        }
    }

    override fun onDestroyView() {
        stopPulse()
        stopGlow()
        io.nekohasekai.sagernet.nobody.core.NbUsage.flush()
        super.onDestroyView()
        connectedAt = 0L
        NobodySubscriptions.removeListener(listener)
        _binding = null
    }

    private val listener = object : NobodySubscriptions.Listener {
        override fun onPhase(phase: NobodySubscriptions.Phase) {
            val root = _binding?.root ?: return
            root.post { renderPhase(phase) }
        }

        override fun onStatus(text: String) {
            val root = _binding?.root ?: return
            root.post {
                val b = _binding ?: return@post
                b.serverCount.text = text
            }
        }

        override fun onList() {
            val root = _binding?.root ?: return
            root.post { refreshServerInfo() }
        }

        override fun onStats(stats: io.nekohasekai.sagernet.nobody.core.PoolStats) {
            val root = _binding?.root ?: return
            root.post {
                val b = _binding ?: return@post
                b.serverCount.text = NobodySubscriptions.statsLine(stats)
            }
        }
    }

    private companion object {

        const val NET_PULSE_URL = "https://jwze.github.io/net-pulse/"
    }
}
