package io.nekohasekai.sagernet.nobody.core

import android.os.IBinder
import java.lang.reflect.InvocationTargetException

object NbReflect {

    fun coerce(m: java.lang.reflect.Method, args: Array<out Any?>): Array<Any?> =
        Array(args.size) { i ->
            val raw = args[i]
            val type = m.parameterTypes[i]
            when {
                raw == null -> null
                type == Int::class.javaPrimitiveType -> (raw as Number).toInt()
                type == Long::class.javaPrimitiveType -> (raw as Number).toLong()
                type == Boolean::class.javaPrimitiveType -> raw as Boolean
                type == Double::class.javaPrimitiveType -> (raw as Number).toDouble()
                type == Float::class.javaPrimitiveType -> (raw as Number).toFloat()
                else -> raw
            }
        }

    fun invoke(target: Any, name: String, vararg args: Any?): Any? {
        val methods = target.javaClass.methods
        for (m in methods) {
            if (m.name != name || m.parameterTypes.size != args.size) continue
            val ok = runCatching { m.isAccessible = true }.isSuccess
            if (!ok) continue
            runCatching {
                return m.invoke(target, *coerce(m, args))
            }.onFailure { t ->
                val cause = (t as? InvocationTargetException)?.targetException ?: t
                if (cause is IllegalThreadStateException) throw cause
            }
        }
        return null
    }

    fun invokeExact(target: Any, name: String, vararg args: Any?): Any? {
        val methods = target.javaClass.methods
        for (m in methods) {
            if (m.name != name || m.parameterTypes.size != args.size) continue
            return runCatching { m.invoke(target, *coerce(m, args)) }.getOrNull()
        }
        return null
    }

    fun int(target: Any, name: String): Int =
        (invokeExact(target, name) as? Number)?.toInt() ?: -1

    fun bool(target: Any, name: String): Boolean =
        (invokeExact(target, name) as? Boolean) ?: false

    fun asInterface(stub: String, binder: IBinder): Any? = runCatching {
        Class.forName(stub)
            .getMethod("asInterface", IBinder::class.java)
            .invoke(null, binder)
    }.getOrNull()

    fun binderOf(target: Any?): IBinder? = runCatching {
        target?.javaClass?.getMethod("asBinder")?.invoke(target) as? IBinder
    }.getOrNull()

    fun ping(target: Any?): Boolean {
        val b = binderOf(target) ?: return false
        return runCatching { b.isBinderAlive && b.pingBinder() }.getOrDefault(false)
    }
}