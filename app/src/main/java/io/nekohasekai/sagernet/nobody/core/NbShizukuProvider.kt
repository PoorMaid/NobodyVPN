package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.content.pm.ProviderInfo
import android.os.Build
import android.util.Log
import rikka.shizuku.ShizukuProvider
import java.io.File

class NbShizukuProvider : ShizukuProvider() {

    override fun attachInfo(context: Context, info: ProviderInfo) {
        try {
            super.attachInfo(context, info)
        } catch (t: Throwable) {
            report(context, "attachInfo", t)
        }
    }

    override fun onCreate(): Boolean {
        if (Build.VERSION.SDK_INT < MIN_SDK) {
            Log.w(TAG, "sdk=" + Build.VERSION.SDK_INT + " 低于 " + MIN_SDK + "，Shizuku 通道自动关闭")
            return true
        }
        return try {
            super.onCreate()
        } catch (t: Throwable) {
            report(context, "onCreate", t)
            true
        }
    }

    private fun report(context: Context?, stage: String, t: Throwable) {
        Log.e(TAG, "ShizukuProvider " + stage + " 失败，已拦下不拖死进程", t)
        try {
            val dir = context?.filesDir ?: return
            File(dir, "shizuku_provider_failure.txt").writeText(
                stage + "\n" + Log.getStackTraceString(t)
            )
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val TAG = "NbShizukuProvider"
        private const val MIN_SDK = 23
    }
}