package io.nekohasekai.sagernet.nobody

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.core.NbErr

object NbUi {

    private val main = io.nekohasekai.sagernet.nobody.core.NbMain.handler()

    private val tasks = java.util.concurrent.ConcurrentHashMap<Any, Runnable>()

    fun isMainThread(): Boolean = Looper.myLooper() == Looper.getMainLooper()

    fun handler(): Handler = main

    fun post(block: () -> Unit) {
        if (isMainThread()) {
            guard(block)
        } else {
            main.post { guard(block) }
        }
    }

    fun postAlive(activity: Activity?, block: () -> Unit) {
        if (!alive(activity)) return
        post { if (alive(activity)) block() }
    }

    fun postDelayed(delayMs: Long, block: () -> Unit): Runnable {
        val task = Runnable { guard(block) }
        main.postDelayed(task, delayMs.coerceAtLeast(0L))
        return task
    }

    fun postDelayedAlive(activity: Activity?, delayMs: Long, block: () -> Unit): Runnable? {
        if (!alive(activity)) return null
        val task = Runnable { if (alive(activity)) guard(block) }
        main.postDelayed(task, delayMs.coerceAtLeast(0L))
        return task
    }

    fun cancel(task: Runnable?) {
        if (task != null) main.removeCallbacks(task)
    }

    fun debounce(key: Any, delayMs: Long, block: () -> Unit) {
        val task = Runnable {
            tasks.remove(key)
            guard(block)
        }
        val old = tasks.put(key, task)
        if (old != null) main.removeCallbacks(old)
        main.postDelayed(task, delayMs.coerceAtLeast(0L))
    }

    fun dropDebounce(key: Any) {
        val old = tasks.remove(key)
        if (old != null) main.removeCallbacks(old)
    }

    fun guard(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            io.nekohasekai.sagernet.nobody.core.NbLog.add("ui", t.javaClass.simpleName + ": " + NbErr.text(t))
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
