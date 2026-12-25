package io.nekohasekai.sagernet.nobody

import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.core.NbEgress
import io.nekohasekai.sagernet.nobody.core.NbEventLog
import io.nekohasekai.sagernet.nobody.core.NbPrefs
import kotlinx.coroutines.launch

object EgressSheet {

    fun show(activity: FragmentActivity) {
        if (!NbUi.alive(activity)) return
        val container = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val density = activity.resources.displayMetrics.density
        fun toast(text: String) {
            NbUi.toastLong(activity, text)
        }
        fun row(label: String, value: () -> String, onClick: () -> Unit): LinearLayout {
            return LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((density * 20).toInt(), (density * 16).toInt(), (density * 20).toInt(), (density * 16).toInt())
                setBackgroundResource(android.R.drawable.list_selector_background)
                addView(TextView(activity).apply {
                    text = label
                    textSize = 16f
                })
                addView(TextView(activity).apply {
                    text = value()
                    textSize = 13f
                    gravity = Gravity.END
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                setOnClickListener { onClick() }
            }
        }
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.nobody_egress_settings)
            .setView(ScrollView(activity).apply { addView(container) })
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        container.addView(row(
            activity.getString(R.string.nobody_egress_check),
            { if (NbPrefs.egressCheck) activity.getString(R.string.nobody_on) else activity.getString(R.string.nobody_off) },
        ) {
            NbPrefs.egressCheck = !NbPrefs.egressCheck
            dialog.dismiss()
            show(activity)
        })
        container.addView(row(
            activity.getString(R.string.nobody_egress_timeout),
            { activity.getString(R.string.nobody_probe_timeout_value, NbPrefs.egressTimeoutMs / 1000) },
        ) {
            val options = intArrayOf(3000, 5000, 6000, 8000, 12000)
            val labels = options.map { activity.getString(R.string.nobody_probe_timeout_value, it / 1000) }.toTypedArray()
            val index = options.indexOf(NbPrefs.egressTimeoutMs).let { if (it < 0) 2 else it }
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.nobody_egress_timeout)
                .setSingleChoiceItems(labels, index) { d, which ->
                    d.dismiss()
                    NbPrefs.egressTimeoutMs = options[which]
                    dialog.dismiss()
                    show(activity)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        })
        container.addView(row(
            activity.getString(R.string.nobody_egress_url),
            { NbPrefs.egressUrl.ifBlank { activity.getString(R.string.nobody_egress_url_default) } },
        ) {
            val input = EditText(activity).apply {
                setText(NbPrefs.egressUrl)
                hint = NbEgress.MODE_204
                setSingleLine(true)
            }
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.nobody_egress_url)
                .setView(input)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    NbPrefs.egressUrl = input.text.toString()
                    dialog.dismiss()
                    show(activity)
                }
                .setNeutralButton(R.string.nobody_egress_url_default) { _, _ ->
                    NbPrefs.egressUrl = ""
                    dialog.dismiss()
                    show(activity)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        })
        container.addView(row(
            activity.getString(R.string.nobody_egress_test),
            { NbEgress.summary() },
        ) {
            toast(activity.getString(R.string.nobody_egress_testing))
            activity.lifecycleScope.launch {
                val result = runCatching { NbEgress.check() }.getOrElse {
                    NbEgress.Result(false, 0L, "", it.javaClass.simpleName)
                }
                val text = NbEgress.describe(result)
                NbEventLog.record(text)
                MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.nobody_egress_test)
                    .setMessage(text + "\n\n" + result.target)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
        })
        dialog.show()
    }
}