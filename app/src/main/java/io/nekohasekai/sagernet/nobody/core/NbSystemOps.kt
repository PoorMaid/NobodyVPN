package io.nekohasekai.sagernet.nobody.core

import android.content.Context

object NbSystemOps {

    const val NET = "网络与连接"
    const val SHOW = "显示与输入"
    const val POWER = "电源与电池"
    const val INSTALL = "安装与调试"

    const val ACTION = "设备操作"
    const val DHIZUKU = "Dhizuku 设备所有者策略"

    data class Item(
        val key: String,
        val label: String,
        val desc: String,
        val group: String,
        val on: String,
        val off: String,
        val read: String,
        val minSdk: Int = 0,
    )

    data class State(
        val owner: String,
        val ownerPackage: String,
        val dhizukuInstalled: Boolean,
        val channel: String,
        val note: String,
    )

    fun items(): List<Item> = listOf(
        Item(
            "wifi", "无线网络",
            "开关无线局域网，关掉后已保存的网络不会再自动连接",
            NET,
            "svc wifi enable", "svc wifi disable", "settings get global wifi_on",
        ),
        Item(
            "mobile", "移动数据",
            "开关蜂窝数据，双卡设备会同时切换两张卡的数据开关",
            NET,
            "svc data enable", "svc data disable", "settings get global mobile_data",
        ),
        Item(
            "airplane", "飞行模式",
            "切断全部无线连接，随后可单独打开无线网络或蓝牙",
            NET,
            "settings put global airplane_mode_on 1; am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true",
            "settings put global airplane_mode_on 0; am broadcast -a android.intent.action.AIRPLANE_MODE --ez state false",
            "settings get global airplane_mode_on",
        ),
        Item(
            "adb", "无线调试端口",
            "打开后局域网内的电脑可以连接本机的调试端口，公共网络下建议关闭",
            NET,
            "settings put global adb_enabled 1", "settings put global adb_enabled 0", "settings get global adb_enabled",
        ),
        Item(
            "rotation", "自动旋转",
            "关闭后屏幕方向固定，适合躺着看视频或阅读",
            SHOW,
            "settings put system accelerometer_rotation 1", "settings put system accelerometer_rotation 0",
            "settings get system accelerometer_rotation",
        ),
        Item(
            "autoBrightness", "自动亮度",
            "关闭后亮度固定，可用下方的亮度条手动调整",
            SHOW,
            "settings put system screen_brightness_mode 1", "settings put system screen_brightness_mode 0",
            "settings get system screen_brightness_mode",
        ),
        Item(
            "nightMode", "深色模式",
            "切换系统深色主题，部分定制系统需要 Android 10 及以上",
            SHOW,
            "cmd uimode night yes", "cmd uimode night no", "cmd uimode night", minSdk = 29,
        ),
        Item(
            "stayAwake", "充电时保持唤醒",
            "插着电源时屏幕不熄灭，适合看板与监控场景",
            POWER,
            "svc power stayon true", "svc power stayon false", "settings get global stay_on_while_plugged_in",
        ),
        Item(
            "unknown", "未知来源安装",
            "允许安装非应用商店来源的安装包，关闭后更安全",
            INSTALL,
            "settings put global install_non_market_apps 1", "settings put global install_non_market_apps 0",
            "settings get global install_non_market_apps",
        ),
        Item(
            "devOptions", "开发者选项",
            "开发者选项总开关，关闭后调试类开关一并失效",
            INSTALL,
            "settings put global development_settings_enabled 1", "settings put global development_settings_enabled 0",
            "settings get global development_settings_enabled",
        ),
    )

    fun dhizukuPolicies(): List<Pair<String, String>> = listOf(
        "camera" to "禁用摄像头：设备所有者可在整机范围内关闭相机，适合涉密场所",
        "screenCapture" to "禁用截屏与录屏：系统级关闭屏幕捕获通道",
        "factoryReset" to "禁止恢复出厂：防止设备被远程重置后丢失管控",
        "install" to "禁止安装应用：连同未知来源一并拦截",
        "uninstall" to "禁止卸载应用：保护管控端自身不被移除",
        "usb" to "禁止 USB 数据传输：仅保留充电",
        "bluetooth" to "禁止蓝牙：含连接与文件传输",
        "microphone" to "禁用麦克风：整机静音采集通道",
    )

    fun state(context: Context): State {
        val ownerText = runCatching {
            NbPriv.execAny(context, "dumpsys device_policy", 12).output
        }.getOrDefault("")
        var ownerPackage = ""
        var owner = "未设置"
        for (line in ownerText.lineSequence()) {
            val text = line.trim()
            if (text.contains("Device Owner", true) || text.contains("Device owner", true)) {
                owner = "已设置"
                val index = text.indexOf("ComponentInfo{")
                if (index >= 0) {
                    val rest = text.substring(index + 14)
                    val end = rest.indexOf('}')
                    if (end > 0) {
                        val component = rest.substring(0, end)
                        ownerPackage = component.substringBefore('/')
                    }
                } else {
                    val name = text.substringAfter(':', "").trim()
                    if (name.contains('/')) ownerPackage = name.substringBefore('/').trim()
                }
                if (ownerPackage.isNotEmpty()) break
            }
        }
        val packages = runCatching {
            NbPriv.execAny(context, "pm list packages com.rosan.dhizuku", 10).output
        }.getOrDefault("")
        val dhizuku = packages.contains("com.rosan.dhizuku")
        val channel = NbPriv.label(NbPriv.best(context))
        val note = when {
            ownerPackage == "com.rosan.dhizuku" -> "设备所有者已由 Dhizuku 接管，策略项可下发"
            ownerPackage.isNotEmpty() -> "设备所有者是 " + ownerPackage + "，Dhizuku 策略需先转移所有权"
            dhizuku -> "已安装 Dhizuku，尚未成为设备所有者"
            else -> "未安装 Dhizuku，可用 Root 或 Shizuku 执行下方普通开关"
        }
        return State(owner, ownerPackage, dhizuku, channel, note)
    }

    fun read(context: Context, item: Item): Boolean? {
        val result = NbPriv.execAny(context, item.read, 10)
        if (!result.ok) return null
        return parse(result.output)
    }

    fun readAll(context: Context): Map<String, Boolean?> {
        val list = items()
        val command = StringBuilder()
        for (item in list) {
            if (command.isNotEmpty()) command.append("; ")
            command.append("echo '@@").append(item.key).append("'")
            command.append("; ").append(item.read).append(" 2>&1")
        }
        val result = NbPriv.execAny(context, command.toString(), 20)
        val map = LinkedHashMap<String, Boolean?>()
        if (!result.ok) {
            for (item in list) map[item.key] = null
            return map
        }
        var current = ""
        val buffer = StringBuilder()
        fun flush() {
            if (current.isEmpty()) return
            map[current] = parse(buffer.toString())
            buffer.setLength(0)
        }
        for (line in result.output.lineSequence()) {
            val text = line.trim()
            if (text.startsWith("@@")) {
                flush()
                current = text.removePrefix("@@").trim()
                continue
            }
            if (current.isEmpty()) continue
            if (text.isNotEmpty()) {
                if (buffer.isNotEmpty()) buffer.append('\n')
                buffer.append(text)
            }
        }
        flush()
        for (item in list) if (!map.containsKey(item.key)) map[item.key] = null
        return map
    }

    private fun parse(text: String): Boolean? {
        val value = text.trim()
        if (value.isEmpty()) return null
        val last = value.lineSequence().lastOrNull { it.isNotBlank() }?.trim().orEmpty()
        val lower = last.lowercase()
        return when {
            lower == "1" || lower == "true" || lower == "yes" || lower == "on" -> true
            lower == "0" || lower == "false" || lower == "no" || lower == "off" -> false
            lower.contains("night mode: yes") -> true
            lower.contains("night mode: no") -> false
            lower.contains("enabled") && !lower.contains("disabled") -> true
            lower.contains("disabled") -> false
            else -> null
        }
    }

    fun set(context: Context, item: Item, enable: Boolean): NbPriv.Result =
        NbPriv.execAny(context, if (enable) item.on else item.off, 15)

    fun action(context: Context, key: String): NbPriv.Result = when (key) {
        "reboot" -> NbPriv.execAny(context, "reboot", 10)
        "poweroff" -> NbPriv.execAny(context, "reboot -p", 10)
        "lock" -> NbPriv.execAny(context, "input keyevent 223", 10)
        "home" -> NbPriv.execAny(context, "input keyevent 3", 10)
        "silence" -> NbPriv.execAny(context, "cmd media_session volume --stream 3 --set 0", 10)
        "screenshot" -> NbPriv.execAny(context, "screencap -p /sdcard/nobody-shot.png", 15)
        else -> NbPriv.Result(false, -1, "未知操作", NbPriv.APP)
    }

    fun actions(): List<Triple<String, String, String>> = listOf(
        Triple("reboot", "重启设备", "立即重启，需要 Root、Shizuku 或 Dhizuku 通道"),
        Triple("poweroff", "关机", "立即关机，同样需要提权通道"),
        Triple("lock", "锁定屏幕", "等同于按一次电源键熄屏并锁屏"),
        Triple("silence", "音量归零", "把媒体音量降到 0，适合会议前快速静音"),
        Triple("screenshot", "保存截图", "截取当前屏幕到内部存储根目录，文件名 nobody-shot.png"),
    )

    fun dhizukuEntry(context: Context): Boolean = runCatching {
        context.packageManager.getLaunchIntentForPackage("com.rosan.dhizuku") != null
    }.getOrDefault(false)
}
