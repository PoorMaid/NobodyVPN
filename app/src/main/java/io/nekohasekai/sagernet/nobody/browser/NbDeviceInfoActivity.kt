package io.nekohasekai.sagernet.nobody.browser

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.util.DisplayMetrics
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbToolNet
import java.io.File
import java.util.Locale

class NbDeviceInfoActivity : BrowserPageActivity() {

    override val pageTitle: String = "设备与电池信息"

    override fun onPageCreate() {
        val b = NbB.section(pageBody, "设备与系统", "读取本机公开信息，不上传任何数据")
        b.textSize = 14f
        val host = NbB.card(pageBody)
        NbB.loading(host, "正在读取设备信息…")
        NbTask.io {
            val lines = collect()
            NbUi.postAlive(this@NbDeviceInfoActivity) {
                host.removeAllViews()
                for (item in lines) {
                    NbB.row(host, item.first, item.second)
                }
                renderExtra()
            }
        }
    }

    private fun renderExtra() {
        NbB.section(pageBody, "传感器", "本机可用的传感器清单")
        val sensorCard = NbB.card(pageBody)
        Report.sensors().forEach { item -> NbB.row(sensorCard, item.first, item.second) }
        NbB.section(pageBody, "说明", "电池与内存数值来自系统接口，不同厂商的统计口径可能略有差异")
        NbB.row(pageBody, "复制全部信息", "把上面的内容整理成文本", null) {
            val text = StringBuilder()
            for (item in Report.cache) text.append(item.first).append("：").append(item.second).append('\n')
            val manager = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            manager.setPrimaryClip(android.content.ClipData.newPlainText("设备信息", text.toString()))
            NbUi.toast(this, "已复制设备信息")
        }
    }

    private fun collect(): List<Pair<String, String>> {
        val result = ArrayList<Pair<String, String>>()
        Report.cache.clear()
        fun add(title: String, value: String) {
            result.add(title to value)
            Report.cache.add(title to value)
        }
        add("设备名称", (Build.MANUFACTURER ?: "") + " " + (Build.MODEL ?: ""))
        add("品牌", Build.BRAND + " · " + Build.DEVICE)
        add("产品与硬件", Build.PRODUCT + " / " + Build.HARDWARE)
        add("系统版本", "Android " + Build.VERSION.RELEASE + "（API " + Build.VERSION.SDK_INT + "）")
        if (Build.VERSION.SDK_INT >= 23) {
            add("安全补丁", Build.VERSION.SECURITY_PATCH ?: "未知")
        }
        add("系统指纹", Build.FINGERPRINT ?: "")
        add("内核版本", System.getProperty("os.version") ?: "未知")
        add("指令集", Build.SUPPORTED_ABIS.joinToString("、"))
        add("64 位支持", if (Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) "支持，主 ABI " + Build.SUPPORTED_64_BIT_ABIS[0] else "不支持")
        add("CPU 核心", Runtime.getRuntime().availableProcessors().toString() + " 核")
        add("CPU 最高频率", cpuMax())
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memory)
        add("物理内存", NbToolNet.formatBytes(memory.availMem) + " 可用 / " + NbToolNet.formatBytes(memory.totalMem) + " 总共")
        add("低内存状态", if (memory.lowMemory) "系统处于低内存" else "正常")
        add("内存阈值", NbToolNet.formatBytes(memory.threshold))
        val dataStat = StatFs(Environment.getDataDirectory().absolutePath)
        val totalData = dataStat.blockCountLong * dataStat.blockSizeLong
        val freeData = dataStat.availableBlocksLong * dataStat.blockSizeLong
        add("内部存储", NbToolNet.formatBytes(freeData) + " 可用 / " + NbToolNet.formatBytes(totalData) + " 总共")
        val root = Environment.getExternalStorageDirectory()
        val rootStat = StatFs(root.absolutePath)
        add("共享存储", NbToolNet.formatBytes(rootStat.availableBlocksLong * rootStat.blockSizeLong) + " 可用 / " + NbToolNet.formatBytes(rootStat.blockCountLong * rootStat.blockSizeLong) + " 总共")
        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getMetrics(metrics)
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val inch = Math.sqrt(Math.pow((width / metrics.xdpi).toDouble(), 2.0) + Math.pow((height / metrics.ydpi).toDouble(), 2.0))
        add("屏幕分辨率", width.toString() + " × " + height + " 像素")
        add("屏幕密度", metrics.densityDpi.toString() + " dpi · " + String.format(Locale.US, "%.1f", inch) + " 英寸")
        add("系统语言", Locale.getDefault().toString())
        add("开机时长", uptime())
        add("网络状态", networkState())
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (intent != null) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val percent = if (scale > 0) level * 100 / scale else level
            val status = when (intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
                BatteryManager.BATTERY_STATUS_CHARGING -> "正在充电"
                BatteryManager.BATTERY_STATUS_DISCHARGING -> "正在放电"
                BatteryManager.BATTERY_STATUS_FULL -> "已充满"
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "未充电"
                else -> "未知"
            }
            val plugged = when (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)) {
                BatteryManager.BATTERY_PLUGGED_AC -> "电源适配器"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "无线充电"
                else -> "未接入"
            }
            val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0
            val voltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
            val health = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "良好"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "过热"
                BatteryManager.BATTERY_HEALTH_DEAD -> "失效"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "电压过高"
                BatteryManager.BATTERY_HEALTH_COLD -> "温度过低"
                else -> "未知"
            }
            add("电量", percent.toString() + "% · " + status)
            add("供电方式", plugged)
            add("电池温度", String.format(Locale.US, "%.1f", temp) + " ℃")
            add("电池电压", voltage.toString() + " mV")
            add("电池健康", health)
            add("电池技术", intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "未知")
            val manager = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val current = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            if (current != Int.MIN_VALUE && current != 0) {
                add("瞬时电流", String.format(Locale.US, "%.0f", current / 1000.0) + " mA")
            }
            val charge = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
            if (charge != Int.MIN_VALUE && charge > 0) {
                add("剩余电荷", (charge / 1000).toString() + " mAh")
            }
        }
        add("应用版本", io.nekohasekai.sagernet.BuildConfig.VERSION_NAME + "（" + io.nekohasekai.sagernet.BuildConfig.VERSION_CODE + "）")
        return result
    }

    private fun cpuMax(): String {
        return try {
            var best = 0L
            val dirs = File("/sys/devices/system/cpu").listFiles()
            dirs?.forEach { dir ->
                val index = dir.name.removePrefix("cpu").toIntOrNull()
                if (!dir.name.startsWith("cpu") || index == null) return@forEach
                val file = File(dir, "cpufreq/cpuinfo_max_freq")
                if (file.exists()) {
                    val value = file.readText().trim().toLongOrNull() ?: 0L
                    if (value > best) best = value
                }
            }
            if (best <= 0L) "读取受限" else String.format(Locale.US, "%.2f GHz", best / 1000000.0)
        } catch (e: Throwable) {
            "读取受限"
        }
    }

    private fun uptime(): String {
        val millis = SystemClock.elapsedRealtime()
        val hours = millis / 3_600_000L
        val minutes = (millis % 3_600_000L) / 60_000L
        return hours.toString() + " 小时 " + minutes + " 分钟"
    }

    private fun networkState(): String {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (Build.VERSION.SDK_INT >= 23) {
            val caps = manager.getNetworkCapabilities(manager.activeNetwork)
            if (caps == null) return "未连接网络"
            return when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "移动数据"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "以太网"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "其他网络"
            }
        }
        return if (manager.activeNetworkInfo?.isConnected == true) "已连接" else "未连接"
    }
}

object Report {

    val cache = ArrayList<Pair<String, String>>()

    fun sensors(): List<Pair<String, String>> {
        val context = io.nekohasekai.sagernet.ktx.app
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return listOf("传感器" to "本机没有传感器服务")
        val list = try {
            manager.getSensorList(Sensor.TYPE_ALL)
        } catch (e: Throwable) {
            return listOf("传感器" to "读取失败：" + (e.message ?: ""))
        }
        val result = ArrayList<Pair<String, String>>()
        result.add("传感器总数" to list.size.toString() + " 个")
        val names = list.map { it.name }.distinct()
        for (name in names.take(30)) {
            val item = list.first { it.name == name }
            result.add(name to item.vendor + " · 功耗 " + String.format(Locale.US, "%.2f", item.power) + " mA")
        }
        if (names.size > 30) result.add("其余传感器" to (names.size - 30).toString() + " 个未展开")
        return result
    }
}
