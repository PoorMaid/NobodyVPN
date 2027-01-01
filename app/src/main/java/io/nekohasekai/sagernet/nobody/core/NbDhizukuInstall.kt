package io.nekohasekai.sagernet.nobody.core

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.IBinder
import android.os.IInterface
import android.os.Process
import android.os.ServiceManager
import com.rosan.dhizuku.api.Dhizuku
import com.rosan.dhizuku.api.DhizukuRequestPermissionListener
import io.nekohasekai.sagernet.nobody.NbUi
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.File

object NbDhizukuInstall {

    const val PKG = "com.rosan.dhizuku"

    private val wrappers = HashMap<String, Class<*>>()

    fun installed(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(PKG, 0)
        true
    }.getOrDefault(false)

    fun serviceReady(context: Context): Boolean = runCatching {
        Dhizuku.init(context)
    }.getOrDefault(false)

    fun granted(context: Context): Boolean = runCatching {
        Dhizuku.init(context) && Dhizuku.isPermissionGranted()
    }.getOrDefault(false)

    fun ready(context: Context): Boolean = installed(context) && granted(context)

    fun status(context: Context): String {
        if (!installed(context)) return "未安装 Dhizuku"
        if (!serviceReady(context)) return "Dhizuku 服务未就绪"
        return if (granted(context)) "Dhizuku 已授权" else "Dhizuku 未授权"
    }

    fun owner(context: Context): String = runCatching {
        if (!serviceReady(context)) "" else Dhizuku.getOwnerPackageName()
    }.getOrDefault("")

    fun stage(context: Context): String = runCatching {
        if (!serviceReady(context)) "服务未就绪" else "服务版本 " + Dhizuku.getVersionCode()
    }.getOrDefault("服务未就绪")

    fun request(context: Context, onResult: (Boolean) -> Unit) {
        if (!installed(context)) {
            onResult(false)
            return
        }
        val inited = runCatching { Dhizuku.init(context) }.getOrDefault(false)
        if (!inited) {
            onResult(false)
            return
        }
        runCatching {
            Dhizuku.requestPermission(object : DhizukuRequestPermissionListener() {
                override fun onRequestPermission(granted: Boolean) {
                    NbUi.post { onResult(granted) }
                }
            })
        }.onFailure {
            NbUi.post { onResult(false) }
        }
    }

    fun install(context: Context, file: File): NbApkInstall.Outcome {
        if (!file.isFile || file.length() < 1024L) {
            return NbApkInstall.Outcome(false, "Dhizuku", "安装包不存在或内容异常")
        }
        if (!installed(context)) {
            return NbApkInstall.Outcome(false, "Dhizuku", "未安装 Dhizuku")
        }
        if (!granted(context)) {
            return NbApkInstall.Outcome(false, "Dhizuku", status(context))
        }
        return runCatching { perform(context, file) }.getOrElse { error ->
            NbApkInstall.Outcome(false, "Dhizuku", explain(error))
        }
    }

    private fun perform(context: Context, file: File): NbApkInstall.Outcome {
        exempt()
        val installerPackage = owner(context).ifBlank { PKG }
        val installer = newInstaller(installerPackage)
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setSize(file.length())
        runCatching { params.setInstallLocation(android.content.pm.PackageInfo.INSTALL_LOCATION_AUTO) }
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        val wrapped = wrapSession(session)
        session.openWrite("base.apk", 0L, file.length()).use { output ->
            file.inputStream().use { input -> input.copyTo(output, 128 * 1024) }
            session.fsync(output)
        }
        val callback = Intent(context, NbInstallReceiver::class.java)
            .putExtra(NbInstallReceiver.EXTRA_ID, sessionId)
            .putExtra(NbInstallReceiver.EXTRA_NAME, file.name)
        val pending = PendingIntent.getBroadcast(
            context,
            sessionId,
            callback,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session.commit(pending.intentSender)
        val note = if (wrapped) "已提交安装会话，结果稍后通知" else "已提交安装会话（会话通道未包装，若失败请授权后重试）"
        return NbApkInstall.Outcome(true, "Dhizuku", note)
    }

    private fun exempt() {
        runCatching { HiddenApiBypass.addHiddenApiExemptions("Landroid/content/pm/") }
        runCatching { HiddenApiBypass.addHiddenApiExemptions("Landroid/os/") }
        runCatching { HiddenApiBypass.addHiddenApiExemptions("Landroid/app/") }
    }

    private fun stub(name: String): Class<*> = wrappers.getOrPut(name) {
        Class.forName(name).also { it.declaredMethods.forEach { method -> method.isAccessible = true } }
    }

    private fun newInstaller(installerPackage: String): PackageInstaller {
        val packageBinder = ServiceManager.getService("package")
            ?: throw IllegalStateException("取不到 package 服务")
        val wrappedPackage = Dhizuku.binderWrapper(packageBinder)
        val managerStub = stub("android.content.pm.IPackageManager\$Stub")
        val manager = managerStub.getMethod("asInterface", IBinder::class.java)
            .invoke(null, wrappedPackage) as IInterface
        val getInstaller = Class.forName("android.content.pm.IPackageManager")
            .getMethod("getPackageInstaller")
        getInstaller.isAccessible = true
        val rawInstaller = getInstaller.invoke(manager) as IInterface
        val wrappedInstaller = Dhizuku.binderWrapper(rawInstaller.asBinder())
        val installerStub = stub("android.content.pm.IPackageInstaller\$Stub")
        val installerProxy = installerStub.getMethod("asInterface", IBinder::class.java)
            .invoke(null, wrappedInstaller)
        val installerClass = Class.forName("android.content.pm.IPackageInstaller")
        val userId = Process.myUid() / 100000
        val constructor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PackageInstaller::class.java.getDeclaredConstructor(
                installerClass,
                String::class.java,
                String::class.java,
                Int::class.java,
            )
        } else {
            PackageInstaller::class.java.getDeclaredConstructor(
                installerClass,
                String::class.java,
                Int::class.java,
            )
        }
        constructor.isAccessible = true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            constructor.newInstance(installerProxy, installerPackage, null, userId) as PackageInstaller
        } else {
            constructor.newInstance(installerProxy, installerPackage, userId) as PackageInstaller
        }
    }

    private fun wrapSession(session: PackageInstaller.Session): Boolean = runCatching {
        val field = PackageInstaller.Session::class.java.getDeclaredField("mSession")
        field.isAccessible = true
        val raw = field.get(session) as? IInterface ?: return false
        val sessionStub = stub("android.content.pm.IPackageInstallerSession\$Stub")
        val wrapped = sessionStub.getMethod("asInterface", IBinder::class.java)
            .invoke(null, Dhizuku.binderWrapper(raw.asBinder()))
        field.set(session, wrapped)
        true
    }.getOrDefault(false)

    private fun explain(error: Throwable): String {
        val text = error.message.orEmpty().ifBlank { error.javaClass.simpleName }
        val permission = text.contains("SecurityException") || text.contains("permission", true)
        val owner = text.contains("device owner", true) || text.contains("profile owner", true)
        return when {
            owner -> "Dhizuku 所有者不是设备所有者，静默安装需要设备所有者身份"
            permission -> "Dhizuku 未授予所需权限：" + text.take(120)
            else -> "Dhizuku 安装失败：" + text.take(160)
        }
    }
}
