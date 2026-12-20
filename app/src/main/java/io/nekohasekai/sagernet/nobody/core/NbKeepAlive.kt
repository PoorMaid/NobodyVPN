package io.nekohasekai.sagernet.nobody.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager

object NbKeepAlive {

    fun batteryExempt(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } catch (e: Throwable) {
            true
        }
    }

    fun backgroundRestricted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.isBackgroundRestricted
        } catch (e: Throwable) {
            false
        }
    }

    fun healthy(context: Context): Boolean =
        batteryExempt(context) && !backgroundRestricted(context)
}
