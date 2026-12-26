package io.nekohasekai.sagernet.nobody

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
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
        if (activity.isFinishing) return
        if (android.os.Build.VERSION.SDK_INT >= 17 && activity.isDestroyed) return
        val anchor = activity.window?.decorView ?: return
        anchor.postDelayed({
            if (shownThisProcess) return@postDelayed
            if (acknowledged(activity)) return@postDelayed
            if (activity.isFinishing) return@postDelayed
            if (android.os.Build.VERSION.SDK_INT >= 17 && activity.isDestroyed) return@postDelayed
            if (!anchor.isAttachedToWindow) return@postDelayed
            show(activity)
        }, 320L)
    }

    fun show(activity: Activity) {
        if (activity.isFinishing) return
        if (android.os.Build.VERSION.SDK_INT >= 17 && activity.isDestroyed) return
        shownThisProcess = true
        var handled = false
        var prepared = false
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_nobody_notice, null)
        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(view)
            .setCancelable(false)
            .create()
        val handler = Handler(Looper.getMainLooper())
        val nomore = view.findViewById<MaterialButton>(R.id.notice_close)
        val known = view.findViewById<MaterialButton>(R.id.notice_ok)
        var left = 3
        nomore.isEnabled = false
        nomore.alpha = 0.45f
        nomore.text = activity.getString(R.string.nobody_notice_countdown, left)
        val tick = object : Runnable {
            override fun run() {
                try {
                    if (!dialog.isShowing) return
                    left -= 1
                    if (left <= 0) {
                        nomore.isEnabled = true
                        nomore.alpha = 1f
                        nomore.text = activity.getString(R.string.nobody_notice_nomore)
                    } else {
                        nomore.text = activity.getString(R.string.nobody_notice_countdown, left)
                        handler.postDelayed(this, 1_000L)
                    }
                } catch (e: Throwable) {
                }
            }
        }
        dialog.setOnShowListener {
            prepared = true
            try {
                dialog.window?.setBackgroundDrawableResource(R.drawable.bg_nobody_dialog)
                val width = (activity.resources.displayMetrics.widthPixels * 0.9f).toInt()
                dialog.window?.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            } catch (e: Throwable) {
            }
            handler.postDelayed(tick, 1_000L)
        }
        dialog.setOnDismissListener {
            handler.removeCallbacksAndMessages(null)
            if (!handled) shownThisProcess = false
        }
        known.setOnClickListener {
            handled = true
            dialog.dismiss()
        }
        nomore.setOnClickListener {
            if (!nomore.isEnabled) return@setOnClickListener
            handled = true
            prefs(activity).edit().putBoolean(KEY_DONT_SHOW, true).apply()
            dialog.dismiss()
        }
        try {
            dialog.show()
        } catch (e: Throwable) {
            if (!prepared) shownThisProcess = false
        }
    }
}