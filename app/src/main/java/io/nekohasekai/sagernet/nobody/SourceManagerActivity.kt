package io.nekohasekai.sagernet.nobody

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodySourcesBinding
import io.nekohasekai.sagernet.databinding.ItemNobodySourceBinding
import io.nekohasekai.sagernet.ktx.readableMessage
import io.nekohasekai.sagernet.nobody.core.NbFetcher
import io.nekohasekai.sagernet.nobody.core.NbParser
import io.nekohasekai.sagernet.nobody.core.NbPool
import io.nekohasekai.sagernet.nobody.core.NbSource
import io.nekohasekai.sagernet.nobody.core.NbSources
import io.nekohasekai.sagernet.nobody.core.SourceHealth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SourceManagerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityNobodySourcesBinding
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityNobodySourcesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnAdd.setOnClickListener { showAddDialog() }
        binding.btnClear.setOnClickListener { clearCache() }
        binding.btnSync.setOnClickListener { syncAll() }
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        binding.container.removeAllViews()
        val sources = NbSources.all()
        val inflater = LayoutInflater.from(this)
        for (source in sources) {
            val row = ItemNobodySourceBinding.inflate(inflater, binding.container, false)
            row.sourceName.text = source.name
            row.sourceUrl.text = source.url
            row.sourceState.text = describe(NbSources.stateOf(source.id))
            row.sourceSwitch.isChecked = NbSources.isEnabled(source.id)
            row.sourceSwitch.setOnCheckedChangeListener { _, checked ->
                NbSources.setEnabled(source.id, checked)
            }
            if (!source.builtIn) {
                row.root.setOnLongClickListener {
                    confirmDelete(source)
                    true
                }
            }
            binding.container.addView(row.root)
        }
    }

    private fun describe(state: SourceHealth): String {
        if (state.lastOkAt <= 0L && state.lastTryAt <= 0L) return getString(R.string.nobody_sources_state_never)
        if (state.failCount > 0) {
            val time = timeFormat.format(Date(state.lastTryAt))
            return getString(
                R.string.nobody_sources_state_fail,
                time,
                state.lastError ?: "unknown",
            )
        }
        val time = timeFormat.format(Date(state.lastOkAt))
        return getString(R.string.nobody_sources_state_ok, time, state.nodeCount)
    }

    private fun showAddDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
        }
        val nameInput = EditText(this).apply {
            hint = getString(R.string.nobody_sources_add_name)
            inputType = InputType.TYPE_CLASS_TEXT
            container.addView(this)
        }
        val urlInput = EditText(this).apply {
            hint = getString(R.string.nobody_sources_add_url)
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            container.addView(this)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_sources_add)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val source = NbSources.addCustom(nameInput.text.toString(), urlInput.text.toString())
                if (source == null) {
                    toast(getString(R.string.nobody_sources_add_invalid))
                } else {
                    render()
                    syncOne(source)
                }
            }
            .show()
    }

    private fun confirmDelete(source: NbSource) {
        MaterialAlertDialogBuilder(this)
            .setTitle(source.name)
            .setMessage(R.string.nobody_sources_delete_confirm)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.nobody_sources_delete) { _, _ ->
                NbSources.removeCustom(source.id)
                NbFetcher.clearCache(source.id)
                render()
            }
            .show()
    }

    private fun clearCache() {
        NbFetcher.clearCache()
        toast(getString(R.string.nobody_sources_cache_cleared))
    }

    private fun syncOne(source: NbSource) {
        lifecycleScope.launch {
            binding.toolbar.subtitle = getString(R.string.nobody_syncing)
            withContext(Dispatchers.IO) {
                try {
                    val result = NbFetcher.fetch(source, true)
                    if (result.text != null) {
                        val beans = NbParser.parse(result.text)
                        NbPool.merge(beans)
                        NbPool.prune()
                    }
                } catch (e: Throwable) {
                    toast(e.readableMessage)
                }
            }
            binding.toolbar.subtitle = null
            NobodySubscriptions.publishStats()
            render()
        }
    }

    private fun syncAll() {
        lifecycleScope.launch {
            binding.btnSync.isEnabled = false
            binding.toolbar.subtitle = getString(R.string.nobody_syncing)
            var merged = 0
            withContext(Dispatchers.IO) {
                for (source in NbSources.enabledSources()) {
                    try {
                        val result = NbFetcher.fetch(source, true)
                        if (result.text != null) {
                            merged += NbPool.merge(NbParser.parse(result.text))
                        }
                    } catch (e: Throwable) {
                        toast(e.readableMessage)
                    }
                }
                NbPool.prune()
            }
            binding.btnSync.isEnabled = true
            binding.toolbar.subtitle = getString(R.string.nobody_sources_sync_done, merged)
            NobodySubscriptions.publishStats()
            render()
        }
    }

    private fun toast(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }
}
