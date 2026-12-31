package io.nekohasekai.sagernet.nobody.core

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import java.lang.reflect.Method

object NbDpm {

    private const val CLS_DHIZUKU = "com.rosan.dhizuku.api.Dhizuku"

    data class Outcome(val ok: Boolean, val message: String)

    fun admin(context: Context): ComponentName = ComponentName(context, NbDeviceAdmin::class.java)

    private var cache: DevicePolicyManager? = null
    private var cacheAt = 0L
    private var cacheContext: Context? = null

    @Synchronized
    fun proxy(context: Context? = null): DevicePolicyManager? {
        val now = System.currentTimeMillis()
        if (cache != null && now - cacheAt < 20_000L) return cache
        val app = context?.applicationContext ?: cacheContext
        val cls = runCatching { Class.forName(CLS_DHIZUKU) }.getOrNull() ?: return null
        if (app != null) {
            cacheContext = app
            runCatching {
                val init = cls.getMethod("init", Context::class.java)
                init.invoke(null, app)
            }
        }
        var found: DevicePolicyManager? = null
        runCatching {
            val value = cls.getMethod("getDpm").invoke(null)
            if (value is DevicePolicyManager) found = value
        }
        if (found == null && app != null) {
            runCatching {
                val value = cls.getMethod("getDpm", Context::class.java).invoke(null, app)
                if (value is DevicePolicyManager) found = value
            }
        }
        if (found == null) {
            runCatching {
                val instance = cls.getMethod("getInstance").invoke(null)
                if (instance != null) {
                    val value = instance.javaClass.getMethod("getDpm").invoke(instance)
                    if (value is DevicePolicyManager) found = value
                }
            }
        }
        cacheAt = now
        cache = found
        return found
    }

    fun forget() {
        cache = null
        cacheAt = 0L
    }

    fun granted(context: Context): Boolean {
        val cls = runCatching { Class.forName(CLS_DHIZUKU) }.getOrNull() ?: return false
        runCatching {
            cls.getMethod("init", Context::class.java).invoke(null, context.applicationContext)
        }
        return runCatching {
            cls.getMethod("isPermissionGranted").invoke(null) as? Boolean ?: false
        }.getOrDefault(false)
    }

    fun manager(context: Context): DevicePolicyManager? {
        proxy(context)?.let { return it }
        return runCatching {
            context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        }.getOrNull()
    }

    fun available(context: Context): Boolean {
        if (proxy(context) != null) return true
        return runCatching {
            val dpm = manager(context) ?: return@runCatching false
            dpm.isDeviceOwnerApp(context.packageName) || dpm.isAdminActive(admin(context))
        }.getOrDefault(false)
    }

    fun ownerName(context: Context): String = runCatching {
        val dpm = manager(context) ?: return@runCatching ""
        val admins = dpm.activeAdmins.orEmpty()
        if (admins.isEmpty()) {
            ""
        } else {
            admins.joinToString(", ") { it.packageName }
        }
    }.getOrDefault("")

    fun setBoolean(context: Context, method: String, value: Boolean): Outcome =
        invoke(context, method, listOf(true, value))

    fun setBooleanWithTarget(context: Context, method: String, target: String, value: Boolean): Outcome =
        invoke(context, method, listOf(true, target, value))

    fun restrict(context: Context, key: String, enabled: Boolean): Outcome =
        invoke(context, if (enabled) "addUserRestriction" else "clearUserRestriction", listOf(true, key))

    fun setting(context: Context, kind: String, key: String, value: String): Outcome {
        val method = when (kind) {
            "secure" -> "setSecureSetting"
            "system" -> "setSystemSetting"
            else -> "setGlobalSetting"
        }
        return invoke(context, method, listOf(true, key, value))
    }

    fun action(context: Context, method: String): Outcome = when (method) {
        "lockNow" -> invoke(context, method, emptyList(), adminFirst = false)
        "reboot" -> invoke(context, method, listOf(true))
        else -> invoke(context, method, emptyList(), adminFirst = false)
    }

    fun invoke(context: Context, method: String, args: List<Any?>, adminFirst: Boolean = true): Outcome {
        val dpm = manager(context) ?: return Outcome(false, "没有可用的设备策略通道")
        val admin = admin(context)
        val values = ArrayList<Any?>(args.size)
        if (adminFirst) values.add(admin)
        values.addAll(args)
        val candidates = dpm.javaClass.methods.filter { it.name == method && it.parameterCount == values.size }
        if (candidates.isEmpty()) return Outcome(false, "该通道不支持 " + method)
        var lastError = ""
        for (candidate in candidates) {
            val converted = convert(candidate, values, admin) ?: continue
            runCatching { candidate.invoke(dpm, *converted.toTypedArray()) }
                .onSuccess { return Outcome(true, "") }
                .onFailure { lastError = it.cause?.message ?: it.message ?: it.javaClass.simpleName }
        }
        return Outcome(false, lastError.ifBlank { "调用未生效，请确认设备所有者已由 Dhizuku 接管" })
    }

    private fun convert(method: Method, values: List<Any?>, admin: ComponentName): List<Any?>? {
        val types = method.parameterTypes
        val out = ArrayList<Any?>(types.size)
        for (index in types.indices) {
            val type = types[index]
            val value = values[index]
            when {
                value == null -> out.add(null)
                type == java.lang.Boolean.TYPE || type == java.lang.Boolean::class.java -> {
                    val flag = value as? Boolean ?: return null
                    out.add(flag)
                }
                type == java.lang.Integer.TYPE || type == java.lang.Integer::class.java -> {
                    val number = value as? Int ?: return null
                    out.add(number)
                }
                type == java.lang.Long.TYPE || type == java.lang.Long::class.java -> {
                    val number = value as? Long ?: (value as? Int)?.toLong() ?: return null
                    out.add(number)
                }
                type == ComponentName::class.java -> {
                    if (value == true) out.add(admin) else return null
                }
                type == String::class.java -> {
                    val text = value as? String ?: return null
                    out.add(text)
                }
                type.isArray && type.componentType == String::class.java -> {
                    val array = value as? Array<*> ?: return null
                    out.add(array.map { it?.toString().orEmpty() }.toTypedArray())
                }
                else -> return null
            }
        }
        return out
    }

    fun requestOwner(context: Context): Boolean = runCatching {
        val cls = Class.forName(CLS_DHIZUKU)
        runCatching { cls.getMethod("init", Context::class.java).invoke(null, context.applicationContext) }
        runCatching { cls.getMethod("requestPermission").invoke(null) }
        granted(context)
    }.getOrDefault(false)
}
