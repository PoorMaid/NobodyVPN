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
    private const val KEY_SEEN_AT = "seen_at"

    private const val RETRY_DELAY = 600L

    private val handler = io.nekohasekai.sagernet.nobody.NbUi.handler()

    private var showing = false
    private var retryOnNextResume = true

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun acknowledged(context: Context): Boolean = prefs(context).getBoolean(KEY_DONT_SHOW, false)

    fun reset(context: Context) {
        prefs(context).edit().putBoolean(KEY_DONT_SHOW, false).putLong(KEY_SEEN_AT, 0L).apply()
        retryOnNextResume = true
        showing = false
    }

    fun showIfNeeded(activity: Activity) {
        if (!alive(activity)) return
        if (acknowledged(activity)) return
        if (showing) return
        if (!retryOnNextResume) return
        val anchor = activity.window?.decorView ?: return
        handler.postDelayed({
            if (!alive(activity)) {
                retryOnNextResume = true
                return@postDelayed
            }
            if (acknowledged(activity)) return@postDelayed
            if (showing) return@postDelayed
            if (!anchor.isAttachedToWindow) {
                retryOnNextResume = true
                return@postDelayed
            }
            show(activity)
        }, RETRY_DELAY)
    }

    private fun alive(activity: Activity): Boolean {
        if (activity.isFinishing) return false
        if (activity.isChangingConfigurations) return false
        if (android.os.Build.VERSION.SDK_INT >= 17 && activity.isDestroyed) return false
        return true
    }

    fun show(activity: Activity) {
        if (!alive(activity)) return
        showing = true
        var interacted = false
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_nobody_notice, null)
        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(view)
            .setCancelable(false)
            .create()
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
            showing = false
            if (interacted) {
                retryOnNextResume = false
                prefs(activity).edit().putLong(KEY_SEEN_AT, System.currentTimeMillis()).apply()
            } else {
                retryOnNextResume = alive(activity)
            }
        }
        known.setOnClickListener {
            interacted = true
            runCatching { dialog.dismiss() }
        }
        nomore.setOnClickListener {
            if (!nomore.isEnabled) return@setOnClickListener
            interacted = true
            prefs(activity).edit().putBoolean(KEY_DONT_SHOW, true).apply()
            runCatching { dialog.dismiss() }
        }
        try {
            dialog.show()
        } catch (e: Throwable) {
            showing = false
            retryOnNextResume = alive(activity)
        }
    }
}