package io.nekohasekai.sagernet.nobody.core

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

object NbPerm {

    const val REQ_STORAGE = 4101
    const val REQ_NOTIFY = 4102
    private const val NOTIFY_COOLDOWN = 3L * 24 * 60 * 60 * 1000

    fun storageGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        }
        val read = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE)
        val write = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        return read == PackageManager.PERMISSION_GRANTED && write == PackageManager.PERMISSION_GRANTED
    }

    fun requestStorage(activity: Activity): Boolean {
        if (storageGranted(activity)) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val direct = runCatching {
                activity.startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                        .setData(Uri.parse("package:" + activity.packageName)),
                )
                true
            }.getOrDefault(false)
            if (direct) return true
            val all = runCatching {
                activity.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                true
            }.getOrDefault(false)
            if (all) return true
            return runCatching {
                activity.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.parse("package:" + activity.packageName)),
                )
                true
            }.getOrDefault(false)
        }
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
            REQ_STORAGE,
        )
        return true
    }

    private fun prefs(context: android.content.Context): android.content.SharedPreferences =
        context.getSharedPreferences("nb_perm", android.content.Context.MODE_PRIVATE)

    fun notifyPrompted(context: android.content.Context): Boolean {
        val at = prefs(context).getLong("notify_prompt_at", 0L)
        if (at <= 0L) return false
        return System.currentTimeMillis() - at < NOTIFY_COOLDOWN
    }

    fun markNotifyPrompted(context: android.content.Context) {
        prefs(context).edit().putLong("notify_prompt_at", System.currentTimeMillis()).apply()
    }

    fun resetNotifyPrompt(context: android.content.Context) {
        prefs(context).edit().putLong("notify_prompt_at", 0L).apply()
    }

    fun openNotifySettings(activity: Activity) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val done = runCatching { activity.startActivity(intent) }.isSuccess
        if (!done) {
            runCatching {
                activity.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.fromParts("package", activity.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    fun notifyGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun requestNotify(activity: Activity): Boolean {
        if (notifyGranted(activity)) return false
        ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY)
        return true
    }

    fun usageGranted(context: Context): Boolean {
        return runCatching {
            val manager = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                manager.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            } else {
                @Suppress("DEPRECATION")
                manager.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    fun requestUsage(activity: Activity): Boolean {
        if (usageGranted(activity)) return false
        return runCatching {
            activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            true
        }.getOrDefault(false)
    }

    fun cameraGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    fun requestCamera(activity: Activity, code: Int): Boolean {
        if (cameraGranted(activity)) return false
        ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.CAMERA), code)
        return true
    }

    fun micGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun requestMic(activity: Activity, code: Int): Boolean {
        if (micGranted(activity)) return false
        ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.RECORD_AUDIO), code)
        return true
    }

    fun grantedResult(requestCode: Int, permissions: Array<out String>?, results: IntArray?): Boolean {
        if (permissions.isNullOrEmpty() || results == null) return false
        if (requestCode != REQ_STORAGE && requestCode != REQ_NOTIFY) return false
        return results.isNotEmpty() && results.all { it == PackageManager.PERMISSION_GRANTED }
    }

    fun storageLabel(context: Context): String = if (storageGranted(context)) "已授权" else "未授权"
}