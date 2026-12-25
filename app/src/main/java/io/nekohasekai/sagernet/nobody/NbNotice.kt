package io.nekohasekai.sagernet.nobody

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.view.LayoutInflater
import android.view.View
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R

object NbNotice {

    private const val PREF = "nobody_notice"
    private const val KEY_DONT_SHOW = "dont_show"

    private var shownThisProcess = false

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun acknowledged(context: Context): Boolean = prefs(context).getBoolean(KEY_DONT_SHOW, false)

    fun reset(context: Context) {
        prefs(context).edit().putBoolean(KEY_DONT_SHOW, false).apply()
        shownThisProcess = false
    }

    fun showIfNeeded(activity: Activity) {
        if (shownThisProcess) return
        if (acknowledged(activity)) return
        show(activity)
    }

    fun show(activity: Activity) {
        if (activity.isFinishing) return
        shownThisProcess = true
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_nobody_notice, null)
        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(view)
            .setCancelable(false)
            .create()
        dialog.setOnShowListener {
            try {
                dialog.window?.setBackgroundDrawableResource(R.drawable.bg_nobody_dialog)
                val metrics = activity.resources.displayMetrics
                val width = (metrics.widthPixels * 0.9f).toInt()
                dialog.window?.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            } catch (e: Throwable) {
            }
        }
        view.findViewById<MaterialButton>(R.id.notice_ok).setOnClickListener {
            prefs(activity).edit().putBoolean(KEY_DONT_SHOW, true).apply()
            dialog.dismiss()
        }
        view.findViewById<MaterialButton>(R.id.notice_close).setOnClickListener {
            dialog.dismiss()
        }
        dialog.show()
    }
}
