package io.nekohasekai.sagernet.nobody

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class NbPerm(private val activity: Activity) {

    private class Waiter(val permission: String, val onResult: (Boolean) -> Unit)

    private val queue = ArrayList<Waiter>()

    private val launcher = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val waiter = if (queue.isEmpty()) null else queue.removeAt(0)
        if (waiter != null) {
            if (!granted && !shouldAskAgain(waiter.permission)) offerSettings(waiter.permission)
            waiter.onResult(granted)
        }
        launchNext()
    }

    fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED

    fun ask(permission: String, onResult: (Boolean) -> Unit = {}) {
        if (granted(permission)) {
            onResult(true)
            return
        }
        queue.add(Waiter(permission, onResult))
        if (queue.size == 1) launchNext()
    }

    fun askOnce(key: String, permission: String, onResult: (Boolean) -> Unit = {}) {
        if (granted(permission)) {
            onResult(true)
            return
        }
        val prefs = activity.getSharedPreferences("nb_perm", android.content.Context.MODE_PRIVATE)
        if (prefs.getBoolean(key, false)) {
            onResult(false)
            return
        }
        prefs.edit().putBoolean(key, true).apply()
        ask(permission, onResult)
    }

    fun askAll(permissions: List<String>, onResult: (Boolean) -> Unit = {}) {
        var grantedAll = true
        var index = 0
        fun step() {
            if (index >= permissions.size) {
                onResult(grantedAll)
                return
            }
            val permission = permissions[index]
            index++
            ask(permission) { ok ->
                if (!ok) grantedAll = false
                step()
            }
        }
        step()
    }

    private fun launchNext() {
        val waiter = queue.firstOrNull() ?: return
        runCatching { launcher.launch(waiter.permission) }.onFailure { queue.removeAt(0) }
    }

    private fun shouldAskAgain(permission: String): Boolean =
        runCatching { activity.shouldShowRequestPermissionRationale(permission) }.getOrDefault(false)

    private fun offerSettings(permission: String) {
        if (!NbUi.alive(activity)) return
        runCatching {
            MaterialAlertDialogBuilder(activity)
                .setTitle(label(permission) + "权限被关闭")
                .setMessage("这个权限现在是「不再询问」。需要你到系统设置里手动打开，功能才能正常用。")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("去设置") { _, _ ->
                    runCatching {
                        activity.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + activity.packageName)),
                        )
                    }
                }
                .show()
        }
    }

    private fun label(permission: String): String = when (permission) {
        android.Manifest.permission.CAMERA -> "相机"
        android.Manifest.permission.RECORD_AUDIO -> "麦克风"
        android.Manifest.permission.POST_NOTIFICATIONS -> "通知"
        android.Manifest.permission.ACCESS_FINE_LOCATION,
        android.Manifest.permission.ACCESS_COARSE_LOCATION,
        -> "定位"
        android.Manifest.permission.READ_EXTERNAL_STORAGE,
        android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
        -> "存储"
        android.Manifest.permission.READ_MEDIA_IMAGES -> "读取图片"
        android.Manifest.permission.READ_MEDIA_VIDEO -> "读取视频"
        android.Manifest.permission.READ_MEDIA_AUDIO -> "读取音频"
        else -> permission.substringAfterLast('.').lowercase()
    }
}