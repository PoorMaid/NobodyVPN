package io.nekohasekai.sagernet.nobody

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object NbUi {

    private val main = Handler(Looper.getMainLooper())

    fun isMainThread(): Boolean = Looper.myLooper() == Looper.getMainLooper()

    fun handler(): Handler = main

    fun post(block: () -> Unit) {
        if (isMainThread()) {
            block()
        } else {
            main.post { runCatching { block() } }
        }
    }

    fun alive(activity: Activity?): Boolean {
        if (activity == null) return false
        if (activity.isFinishing) return false
        if (Build.VERSION.SDK_INT >= 17 && activity.isDestroyed) return false
        return true
    }

    fun toast(context: Context?, text: CharSequence?) {
        if (context == null || text.isNullOrEmpty()) return
        val app = context.applicationContext ?: context
        main.post {
            try {
                Toast.makeText(app, text, Toast.LENGTH_SHORT).show()
            } catch (e: Throwable) {
            }
        }
    }

    fun toastLong(context: Context?, text: CharSequence?) {
        if (context == null || text.isNullOrEmpty()) return
        val app = context.applicationContext ?: context
        main.post {
            try {
                Toast.makeText(app, text, Toast.LENGTH_LONG).show()
            } catch (e: Throwable) {
            }
        }
    }

    fun toast(context: Context?, resId: Int) {
        if (context == null) return
        toast(context, context.getString(resId))
    }

    fun toastLong(context: Context?, resId: Int) {
        if (context == null) return
        toastLong(context, context.getString(resId))
    }

    fun show(activity: Activity?, builder: MaterialAlertDialogBuilder): Dialog? {
        if (!alive(activity)) return null
        return try {
            builder.show()
        } catch (e: Throwable) {
            null
        }
    }

    fun borderless(context: Context): android.graphics.drawable.Drawable? {
        val value = android.util.TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, value, true)) {
            if (value.resourceId != 0) {
                return runCatching { androidx.core.content.ContextCompat.getDrawable(context, value.resourceId) }.getOrNull()
            }
        }
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)) {
            if (value.resourceId != 0) {
                return runCatching { androidx.core.content.ContextCompat.getDrawable(context, value.resourceId) }.getOrNull()
            }
        }
        return runCatching {
            val accent = NbPalette.accent(context) and 0x00FFFFFF
            android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(accent or (0x33 shl 24)),
                null,
                null,
            )
        }.getOrNull()
    }

    fun showWhenAlive(activity: Activity?, build: (Activity) -> Dialog?): Dialog? {
        if (activity == null || !alive(activity)) return null
        return try {
            build(activity)
        } catch (e: Throwable) {
            null
        }
    }
}
