package io.nekohasekai.sagernet.nobody.core

import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale

object NbProbeLog {

    private const val LIMIT = 240

    private val items = Collections.synchronizedList(ArrayList<String>())
    private val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun add(kind: String, channel: String, cost: Long, ok: Boolean, detail: String) {
        val line = StringBuilder()
            .append(synchronized(stamp) { stamp.format(Date()) })
            .append(" [").append(kind).append("] ")
            .append(channel).append(' ')
            .append(if (ok) "成功" else "失败")
            .append(' ').append(cost).append("ms")
            .append(if (detail.isBlank()) "" else " · " + detail.take(120))
            .toString()
        items.add(line)
        while (items.size > LIMIT) items.removeAt(0)
    }

    fun list(): List<String> = synchronized(items) { items.toList() }

    fun text(): String = list().joinToString("\n")

    fun clear() = items.clear()

    fun channels(context: android.content.Context): String {
        val st = NbPriv.status(context)
        return "root=" + st.root +
            " · shizuku 安装=" + st.shizukuInstalled + " 存活=" + st.shizukuAlive + " 授权=" + st.shizukuGranted +
            (if (st.shizukuRoute.isBlank()) "" else " · " + st.shizukuRoute) +
            " · dhizuku 安装=" + st.dhizukuInstalled + " 就绪=" + st.dhizukuReady + " 授权=" + st.dhizukuGranted +
            (if (st.dhizukuRoute.isBlank()) "" else " · " + st.dhizukuRoute) +
            "\n" + NbTask.snapshot()
    }
}
