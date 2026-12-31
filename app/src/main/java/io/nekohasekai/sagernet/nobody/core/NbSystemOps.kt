package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import android.content.pm.PackageManager

object NbSystemOps {

    const val NET = "网络与连接"
    const val SHOW = "显示与输入"
    const val POWER = "电源与电池"
    const val INSTALL = "安装与调试"

    const val ACTION = "设备操作"
    const val DHIZUKU = "Dhizuku 设备所有者策略"
    const val POLICY = "设备策略"
    const val SETTING = "系统设置"
    const val SECURITY = "安全与密码"
    const val APPGOV = "应用治理"
    const val RESTRICT = "用户限制"
    const val PASSWD = "密码与锁定"

    const val CAP_SHELL = 1
    const val CAP_DPM = 2
    const val DPM_ONLY = CAP_DPM

    data class Item(
        val key: String,
        val label: String,
        val desc: String,
        val group: String,
        val on: String,
        val off: String,
        val read: String,
        val minSdk: Int = 0,
        val caps: Int = CAP_SHELL,
        val dpm: String = "",
        val restrict: String = "",
    ) {
        val hasState: Boolean
            get() = read.isNotBlank()
    }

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
        Item(
            "bluetooth", "蓝牙",
            "开关蓝牙连接，关闭后已配对的外设会断开",
            NET,
            "svc bluetooth enable", "svc bluetooth disable", "settings get global bluetooth_on",
        ),
        Item(
            "nfc", "NFC",
            "开关近场通信，刷卡与碰一碰依赖此项",
            NET,
            "svc nfc enable", "svc nfc disable", "settings get global nfc_on",
        ),
        Item(
            "wifiScan", "允许随时扫描热点",
            "关闭后应用在后台不再扫描周边无线网络，更省电也更少暴露位置",
            NET,
            "settings put global wifi_scan_always_enabled 1", "settings put global wifi_scan_always_enabled 0",
            "settings get global wifi_scan_always_enabled",
        ),
        Item(
            "lowPower", "省电模式",
            "限制后台活动并降低性能，电量紧张时更耐用",
            POWER,
            "settings put global low_power 1", "settings put global low_power 0",
            "settings get global low_power",
        ),
        Item(
            "adbWifi", "无线调试",
            "打开后同一局域网内可用 adb 连接本机，公共网络下建议关闭",
            INSTALL,
            "settings put global adb_wifi_enabled 1", "settings put global adb_wifi_enabled 0",
            "settings get global adb_wifi_enabled", minSdk = 30,
        ),
        Item(
            "statusBar", "禁用状态栏",
            "隐藏状态栏与下拉快捷开关，只有设备所有者通道可以下发",
            POLICY, "", "", "", caps = DPM_ONLY, dpm = "setStatusBarDisabled",
        ),
        Item(
            "keyguard", "禁用锁屏",
            "跳过锁屏直接进入桌面，适合固定安装的看板设备",
            POLICY, "", "", "", caps = DPM_ONLY, dpm = "setKeyguardDisabled",
        ),
        Item(
            "screenCapture", "禁用截屏",
            "系统级关闭截屏与录屏通道，应用无法再抓取屏幕内容",
            POLICY, "", "", "", caps = DPM_ONLY, dpm = "setScreenCaptureDisabled",
        ),
        Item(
            "camera", "禁用摄像头",
            "整机范围内关闭相机，任何应用都无法调用",
            POLICY, "", "", "", caps = DPM_ONLY, dpm = "setCameraDisabled",
        ),
        Item(
            "policyFactory", "禁止恢复出厂",
            "阻止在设置里恢复出厂，防止设备被远程重置后丢失管控",
            POLICY, "", "", "", caps = DPM_ONLY, restrict = "no_factory_reset",
        ),
        Item(
            "policyInstall", "禁止安装应用",
            "连同未知来源一并拦截，避免被装入不受控的应用",
            POLICY, "", "", "", caps = DPM_ONLY, restrict = "no_install_apps",
        ),
        Item(
            "policyUninstall", "禁止卸载应用",
            "保护管控端自身不被移除，卸载入口整体禁用",
            POLICY, "", "", "", caps = DPM_ONLY, restrict = "no_uninstall_apps",
        ),
        Item(
            "policyUser", "禁止添加用户",
            "关闭多用户与访客入口，防止通过新用户绕过策略",
            POLICY, "", "", "", caps = DPM_ONLY, restrict = "no_add_user",
        ),
        Item(
            "policyDebug", "禁止调试功能",
            "关闭开发者调试相关能力，减少被调试注入的风险",
            POLICY, "", "", "", caps = DPM_ONLY, restrict = "no_debugging_features",
        ),
        Item(
            "policyVpn", "禁止配置 VPN",
            "禁止新增或修改 VPN 配置，防止流量被转走",
            POLICY, "", "", "", caps = DPM_ONLY, restrict = "no_config_vpn",
        ),
        Item(
            "policyBluetooth", "禁止配置蓝牙",
            "禁止配对与蓝牙文件传输，仅保留系统既有连接",
            POLICY, "", "", "", caps = DPM_ONLY, restrict = "no_bluetooth",
        ),
        Item(
            "policyBeam", "禁止近场传输",
            "关闭 Android Beam 一类的碰传通道",
            POLICY, "", "", "", caps = DPM_ONLY, restrict = "no_outgoing_beam",
        ),
        Item(
            "policySms", "禁止收发短信",
            "整机范围内关闭短信能力，适合专用终端",
            POLICY, "", "", "", caps = DPM_ONLY, restrict = "no_sms",
        ),
        Item(
            "policyUsb", "禁止 USB 数据传输",
            "只保留充电，文件无法通过数据线拷出",
            POLICY, "", "", "", caps = DPM_ONLY, restrict = "no_usb_file_transfer",
        ),
        Item(
            "privateDns", "私有 DNS",
            "打开后使用加密 DNS 解析域名，关闭则回落到运营商默认解析",
            NET,
            "settings put global private_dns_mode opportunistic",
            "settings put global private_dns_mode off",
            "settings get global private_dns_mode",
        ),
        Item(
            "autoTimeRequired", "强制自动时间",
            "要求设备必须开启自动时间，防止改系统时间绕过证书校验",
            POLICY, "", "", "", caps = DPM_ONLY, dpm = "setAutoTimeRequired",
        ),
        Item(
            "btContactSharing", "禁止蓝牙共享联系人",
            "关闭通过蓝牙把联系人共享给车机等外设的通道",
            POLICY, "", "", "", caps = DPM_ONLY, dpm = "setBluetoothContactSharingDisabled",
        ),
        Item(
            "printingDisabled", "禁止打印",
            "关闭系统打印服务，避免文档经由打印通道外流",
            POLICY, "", "", "", caps = DPM_ONLY, dpm = "setPrintingDisabled",
        ),
        Item(
            "usbDataSignal", "USB 数据信令",
            "关闭后仅保留供电，连充电器也不会进入数据传输协商",
            POLICY, "", "", "", caps = DPM_ONLY, dpm = "setUsbDataSignalingEnabled", minSdk = 31,
        ),
        Item(
            "commonCriteria", "通用准则模式",
            "按 CC 认证要求收紧设备行为，企业采购设备常用",
            POLICY, "", "", "", caps = DPM_ONLY, dpm = "setCommonCriteriaModeEnabled", minSdk = 30,
        ),
        Item(
            "noAdjustVolume", "禁止调整音量",
            "锁定音量后按键与设置里的音量调节都会失效",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_adjust_volume",
        ),
        Item(
            "noConfigLocation", "禁止配置位置",
            "不允许用户修改定位开关与定位模式",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_config_location",
        ),
        Item(
            "noModifyAccounts", "禁止修改账户",
            "关闭账户增删改入口，防止登录个人账户同步数据",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_modify_accounts",
        ),
        Item(
            "noSafeBoot", "禁止安全模式",
            "阻止进入安全模式，避免通过安全模式绕过管控应用",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_safe_boot",
        ),
        Item(
            "noAmbientDisplay", "禁止息屏显示",
            "关闭抬腕亮屏与息屏通知，减少锁屏界面泄露的信息",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_ambient_display",
        ),
        Item(
            "noNetworkReset", "禁止重置网络",
            "关闭设置里的重置网络选项，防止清空管控下的网络配置",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_network_reset",
        ),
        Item(
            "noAirplaneMode", "禁止切换飞行模式",
            "锁定飞行模式开关，避免用飞行模式切断管控链路",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_airplane_mode",
        ),
        Item(
            "noConfigDateTime", "禁止修改日期时间",
            "禁止手动改时间与时区，与强制自动时间配合使用",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_config_date_time",
        ),
        Item(
            "noOemUnlock", "禁止 OEM 解锁",
            "关闭开发者选项里的 OEM 解锁开关，阻断刷机路径",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_oem_unlock",
        ),
        Item(
            "noBluetoothSharing", "禁止蓝牙共享",
            "禁止通过蓝牙分享文件与联系人，仅保留音频外设",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_bluetooth_sharing",
        ),
        Item(
            "noConfigMobileNetworks", "禁止配置移动网络",
            "不允许修改 APN 与移动数据设置，防止流量被改道",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_config_mobile_networks",
        ),
        Item(
            "noRemoveUser", "禁止删除用户",
            "只允许保留现有用户，不能删除或切换多用户",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_remove_user",
        ),
        Item(
            "noCreateWindows", "禁止创建窗口",
            "除应用自身界面外不允许弹出系统级悬浮窗口",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_create_windows", minSdk = 31,
        ),
        Item(
            "noSystemUpdate", "禁止系统更新",
            "关闭系统升级入口，保持当前已验证的系统版本",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_system_update", minSdk = 33,
        ),
        Item(
            "noConfigBrightness", "禁止调整亮度",
            "锁定屏幕亮度设置，防止通过亮度界面跳出管控",
            RESTRICT, "", "", "", caps = DPM_ONLY, restrict = "no_config_brightness", minSdk = 33,
        ),
        Item(
            "location", "位置服务",
            "整机定位总开关，关闭后所有应用都拿不到定位结果",
            SETTING,
            "settings put secure location_mode 3", "settings put secure location_mode 0",
            "settings get secure location_mode",
        ),
        Item(
            "adb", "USB 调试",
            "开关开发者调试通道，连接电脑做调试时用得到",
            SETTING,
            "settings put global adb_enabled 1", "settings put global adb_enabled 0",
            "settings get global adb_enabled",
        ),
        Item(
            "devel", "开发者选项",
            "开关开发者选项入口本身，不影响已经开启的单项设置",
            SETTING,
            "settings put global development_settings_enabled 1", "settings put global development_settings_enabled 0",
            "settings get global development_settings_enabled",
        ),
        Item(
            "autorotate", "自动旋转",
            "开关屏幕方向自动跟随重力感应",
            SETTING,
            "settings put system accelerometer_rotation 1", "settings put system accelerometer_rotation 0",
            "settings get system accelerometer_rotation",
        ),
        Item(
            "autotime", "自动时间",
            "开关按网络校时，关闭后需要手动设置时间",
            SETTING,
            "settings put global auto_time 1", "settings put global auto_time 0",
            "settings get global auto_time",
        ),
        Item(
            "autotz", "自动时区",
            "开关按时区自动切换，跨时区出行时会用到",
            SETTING,
            "settings put global auto_time_zone 1", "settings put global auto_time_zone 0",
            "settings get global auto_time_zone",
        ),
        Item(
            "zen", "勿扰模式",
            "开启后通知静音，电话与闹钟是否放行取决于系统内的例外设置",
            SETTING,
            "settings put global zen_mode 1", "settings put global zen_mode 0",
            "settings get global zen_mode",
        ),
        Item(
            "dt2w", "双击亮屏",
            "只在支持该硬件特性的机型上生效，其余机型下发后没有变化",
            SETTING,
            "settings put secure double_tap_to_wake 1", "settings put secure double_tap_to_wake 0",
            "settings get secure double_tap_to_wake",
        ),
        Item(
            "anim", "过渡动画",
            "关闭动画可让界面切换更干脆，同时降低渲染负载",
            SETTING,
            "settings put global transition_animation_scale 1", "settings put global transition_animation_scale 0",
            "settings get global transition_animation_scale",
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
        val proxyReady = NbDpm.proxy(context) != null && NbDpm.granted(context)
        val priv = NbPriv.status(context)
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
        val selfOwner = runCatching {
            NbDpm.manager(context)?.isDeviceOwnerApp(context.packageName) == true
        }.getOrDefault(false)
        if (selfOwner && ownerPackage.isEmpty()) {
            owner = "已设置"
            ownerPackage = context.packageName
        }
        if (proxyReady) {
            owner = "已由 Dhizuku 接管"
            ownerPackage = "com.rosan.dhizuku"
        }
        val packages = runCatching {
            NbPriv.execAny(context, "pm list packages com.rosan.dhizuku", 10).output
        }.getOrDefault("")
        val installed = runCatching {
            context.packageManager.getPackageInfo("com.rosan.dhizuku", 0) != null
        }.getOrDefault(false)
        val dhizuku = installed || priv.dhizukuInstalled || packages.contains("com.rosan.dhizuku")
        val channel = NbPriv.label(NbPriv.best(context))
        val dhizukuOwner = ownerPackage.contains("dhizuku", true) ||
            priv.dhizukuRoute.contains("Dhizuku", true) ||
            (priv.dhizukuReady && priv.dhizukuGranted)
        if (dhizukuOwner && priv.dhizukuGranted) {
            owner = "已由 Dhizuku 接管"
            ownerPackage = "com.rosan.dhizuku"
        }
        val note = when {
            proxyReady -> "Dhizuku 已接管设备所有者并授权本应用，下方策略项可直接下发"
            dhizukuOwner && priv.dhizukuGranted -> "设备所有者已由 Dhizuku 接管，本应用已获授权，策略项可直接下发"
            dhizukuOwner -> "设备所有者已由 Dhizuku 接管，请在 Dhizuku 内授权本应用后刷新"
            priv.dhizukuGranted && !dhizukuOwner -> "本应用已获 Dhizuku 授权，但设备所有者还不是 Dhizuku，请先在 Dhizuku 内完成接管"
            selfOwner -> "本应用就是设备所有者，策略项可直接下发"
            ownerPackage.isNotEmpty() -> "设备所有者是 " + ownerPackage + "，Dhizuku 策略需先转移所有权"
            dhizuku -> "Dhizuku 已安装但还没接管设备所有者，请按 Dhizuku 内的引导开启"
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
        val stateful = list.filter { it.hasState }
        for (item in stateful) {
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
        last.toFloatOrNull()?.let { number -> return number >= 0.5f }
        return when {
            lower == "1" || lower == "true" || lower == "yes" || lower == "on" -> true
            lower == "0" || lower == "false" || lower == "no" || lower == "off" -> false
            lower == "opportunistic" || lower == "hostname" -> true
            lower.contains("night mode: yes") -> true
            lower.contains("night mode: no") -> false
            lower.contains("enabled") && !lower.contains("disabled") -> true
            lower.contains("disabled") -> false
            else -> null
        }
    }

    fun set(context: Context, item: Item, enable: Boolean): NbPriv.Result {
        if (item.caps and CAP_SHELL != 0 && item.on.isNotBlank()) {
            val channel = NbPriv.firstProcessChannel(context)
            if (channel != NbPriv.APP) {
                return NbPriv.exec(context, if (enable) item.on else item.off, channel, 15)
            }
            val routed = routeSetting(context, if (enable) item.on else item.off)
            if (routed != null) return routed
        }
        if (item.caps and CAP_DPM != 0) {
            if (!NbDpm.available(context)) {
                return NbPriv.Result(false, -1, "需要 Dhizuku 成为设备所有者并授权本应用", NbPriv.DHIZUKU)
            }
            val outcome = when {
                item.restrict.isNotBlank() -> NbDpm.restrict(context, item.restrict, enable)
                item.dpm.isNotBlank() -> NbDpm.setBoolean(context, item.dpm, enable)
                else -> NbDpm.Outcome(false, "该策略没有配置下发方式")
            }
            return NbPriv.Result(outcome.ok, if (outcome.ok) 0 else -1, outcome.message, NbPriv.DHIZUKU)
        }
        return NbPriv.Result(false, -1, "需要 Root、Shizuku 或 Dhizuku 设备所有者", NbPriv.APP)
    }

    private fun routeSetting(context: Context, command: String): NbPriv.Result? {
        val match = Regex("^settings put (global|system|secure) ([A-Za-z0-9_.]+) (.+)$").find(command.trim()) ?: return null
        if (!NbDpm.available(context)) return null
        val kind = match.groupValues[1]
        val key = match.groupValues[2]
        val value = match.groupValues[3].trim()
        val outcome = NbDpm.setting(context, kind, key, value)
        if (!outcome.ok) return null
        val label = when (kind) {
            "secure" -> "安全设置"
            "system" -> "系统设置"
            else -> "全局设置"
        }
        return NbPriv.Result(true, 0, "已通过设备所有者改写" + label, NbPriv.DHIZUKU)
    }

    fun action(context: Context, key: String): NbPriv.Result {
        val command = when (key) {
            "reboot" -> "reboot"
            "poweroff" -> "reboot -p"
            "lock" -> "input keyevent 223"
            "home" -> "input keyevent 3"
            "silence" -> "cmd media_session volume --stream 3 --set 0"
            "screenshot" -> "screencap -p /sdcard/nobody-shot.png"
            else -> ""
        }
        if (command.isNotEmpty()) {
            val channel = NbPriv.firstProcessChannel(context)
            if (channel != NbPriv.APP) return NbPriv.exec(context, command, channel, 15)
        }
        val method = when (key) {
            "reboot" -> "reboot"
            "lock" -> "lockNow"
            else -> ""
        }
        if (method.isNotEmpty() && NbDpm.available(context)) {
            val outcome = NbDpm.action(context, method)
            return NbPriv.Result(outcome.ok, if (outcome.ok) 0 else -1, outcome.message, NbPriv.DHIZUKU)
        }
        return NbPriv.Result(false, -1, "需要 Root、Shizuku 或 Dhizuku 设备所有者", NbPriv.APP)
    }

    fun numericActions(): List<Triple<String, String, String>> = listOf(
        Triple("screenTimeout", "屏幕超时", "输入秒数后立即生效，例如 30 表示 30 秒"),
        Triple("brightness", "屏幕亮度", "输入 0 到 255 之间的数值"),
        Triple("fontScale", "字体缩放", "输入百分比，例如 100 表示标准大小"),
        Triple("animatorScale", "动画速度", "输入缩放倍数，例如 1 表示标准速度"),
        Triple("dpPwdLength", "密码最小长度", "设备所有者策略：输入 4 到 16 之间的位数，0 表示不限制"),
        Triple("dpPwdFail", "密码错误上限", "设备所有者策略：连续输错多少次后触发清除数据，0 表示不限制"),
        Triple("dpLockTime", "自动锁定时间", "设备所有者策略：输入分钟数，到期后强制锁屏，0 表示不限制"),
        Triple("dpPwdExpire", "密码有效期", "设备所有者策略：输入天数，到期后要求改密码，0 表示不限制"),
    )

    fun passwdNumeric(): List<Triple<String, String, String>> =
        numericActions().filter { it.first.startsWith("dp") }

    fun numeric(context: Context, key: String, raw: String): NbPriv.Result {
        val text = raw.trim()
        if (text.isEmpty()) return NbPriv.Result(false, -1, "请输入数值", NbPriv.APP)
        val number = text.toIntOrNull() ?: return NbPriv.Result(false, -1, "请输入整数", NbPriv.APP)
        if (key.startsWith("dp")) return devicePolicyNumber(context, key, number)
        val command = when (key) {
            "screenTimeout" -> "settings put system screen_off_timeout " + (number.coerceIn(5, 1800) * 1000)
            "brightness" -> "settings put system screen_brightness " + number.coerceIn(0, 255)
            "fontScale" -> "settings put system font_scale " + (number.coerceIn(70, 200) / 100f)
            "animatorScale" -> "settings put global animator_duration_scale " + (number.coerceIn(0, 10) / 10f)
            else -> return NbPriv.Result(false, -1, "未知数值项", NbPriv.APP)
        }
        val channel = NbPriv.firstProcessChannel(context)
        if (channel == NbPriv.APP) return NbPriv.Result(false, -1, "需要 Root 或 Shizuku", NbPriv.APP)
        return NbPriv.exec(context, command, channel, 10)
    }

    private fun devicePolicyNumber(context: Context, key: String, number: Int): NbPriv.Result {
        if (!NbDpm.available(context)) {
            return NbPriv.Result(false, -1, "需要 Dhizuku 成为设备所有者并授权本应用", NbPriv.DHIZUKU)
        }
        val value = number.coerceAtLeast(0)
        val outcome = when (key) {
            "dpPwdLength" -> NbDpm.invoke(context, "setPasswordMinimumLength", listOf(value.coerceAtMost(16)))
            "dpPwdFail" -> NbDpm.invoke(context, "setMaximumFailedPasswordsForWipe", listOf(value.coerceAtMost(20)))
            "dpLockTime" -> NbDpm.invoke(context, "setMaximumTimeToLock", listOf(value.coerceAtMost(1440) * 60_000L))
            "dpPwdExpire" -> NbDpm.invoke(context, "setPasswordExpirationTimeout", listOf(value.coerceAtMost(365) * 86_400_000L))
            else -> return NbPriv.Result(false, -1, "未知设备策略", NbPriv.APP)
        }
        val note = if (outcome.ok) "" else outcome.message
        return NbPriv.Result(outcome.ok, if (outcome.ok) 0 else -1, note, NbPriv.DHIZUKU)
    }

    fun users(context: Context): String {
        val result = NbPriv.execAny(context, "pm list users", 12)
        val text = result.output.trim()
        if (text.isEmpty()) return "读不到用户列表，需要 Root 或 Shizuku"
        val lines = ArrayList<String>()
        for (line in text.lineSequence()) {
            val value = line.trim()
            if (value.startsWith("UserInfo{")) {
                val id = value.substringAfter("UserInfo{").substringBefore(':').trim()
                val name = value.substringAfter(':').substringBefore(':').trim()
                lines.add("用户 " + id + " · " + name)
            }
        }
        return if (lines.isEmpty()) text else lines.joinToString("\n")
    }

    fun userAction(context: Context, key: String, raw: String): NbPriv.Result {
        val channel = NbPriv.firstProcessChannel(context)
        if (channel == NbPriv.APP) return NbPriv.Result(false, -1, "需要 Root 或 Shizuku", NbPriv.APP)
        val argument = raw.trim()
        val command = when (key) {
            "createUser" -> {
                if (argument.isEmpty()) return NbPriv.Result(false, -1, "请输入新用户名", NbPriv.APP)
                "pm create-user " + NbPriv.quote(argument)
            }
            "removeUser" -> {
                val id = argument.toIntOrNull() ?: return NbPriv.Result(false, -1, "请输入用户编号", NbPriv.APP)
                "pm remove-user " + id
            }
            "switchUser" -> {
                val id = argument.toIntOrNull() ?: return NbPriv.Result(false, -1, "请输入用户编号", NbPriv.APP)
                "am switch-user " + id
            }
            else -> return NbPriv.Result(false, -1, "未知用户操作", NbPriv.APP)
        }
        return NbPriv.exec(context, command, channel, 15)
    }

    fun policyChannel(context: Context): String {
        return if (NbDpm.available(context)) {
            "设备所有者通道可用"
        } else {
            "需要 Dhizuku 成为设备所有者并授权本应用"
        }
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
    data class Gov(val key: String, val label: String, val desc: String, val danger: Boolean = false)

    fun governance(): List<Gov> = listOf(
        Gov("hidden", "隐藏应用", "从桌面与启动器移除入口，应用仍可能被其他应用唤起"),
        Gov("hiddenOff", "取消隐藏", "把隐藏过的应用重新放回桌面与启动器"),
        Gov("suspend", "挂起应用", "冻结应用，图标变灰且无法运行，恢复后数据仍在"),
        Gov("suspendOff", "恢复挂起", "解除冻结并让应用重新可用"),
        Gov("blockUninstall", "禁止卸载", "锁定应用，无法卸载或覆盖安装，适合管控端自身"),
        Gov("blockUninstallOff", "允许卸载", "解除卸载锁定"),
        Gov("clearData", "清除应用数据", "删除该应用的全部数据与登录状态", true),
        Gov("uninstall", "静默卸载", "不弹系统确认框，直接卸载目标应用", true),
        Gov("installExisting", "装回已卸载", "系统仍保留安装包时，把应用恢复为已安装状态"),
        Gov("grantAll", "授予全部运行时权限", "批量授予该应用声明的运行时权限"),
        Gov("revokeAll", "撤销全部运行时权限", "批量撤销该应用已获得的运行时权限", true),
    )

    fun govern(context: Context, pkg: String, key: String): NbPriv.Result {
        val target = pkg.trim()
        if (target.isEmpty()) return NbPriv.Result(false, -1, "请先选择应用", NbPriv.APP)
        val enable = !key.endsWith("Off")
        val base = if (enable) key else key.removeSuffix("Off")
        val shell = NbPriv.firstProcessChannel(context)
        fun shellRun(command: String, timeout: Int = 30): NbPriv.Result {
            if (shell == NbPriv.APP) return NbPriv.Result(false, -1, "需要 Root 或 Shizuku，当前只有应用自身权限", NbPriv.APP)
            return NbPriv.exec(context, command, shell, timeout)
        }
        fun dpmRun(method: String, args: List<Any?>): NbPriv.Result? {
            if (!NbDpm.available(context)) return null
            val outcome = NbDpm.invoke(context, method, args)
            if (outcome.ok) return NbPriv.Result(true, 0, "已通过设备所有者通道执行", NbPriv.DHIZUKU)
            return null
        }
        return when (base) {
            "hidden" -> dpmRun("setApplicationHidden", listOf(target, enable))
                ?: shellRun("pm " + (if (enable) "hide " else "unhide ") + target)
            "suspend" -> dpmRun("setPackagesSuspended", listOf(arrayOf(target), enable))
                ?: shellRun("pm " + (if (enable) "suspend --user 0 " else "unsuspend --user 0 ") + target)
            "blockUninstall" -> dpmRun("setUninstallBlocked", listOf(target, enable))
                ?: NbPriv.Result(false, -1, "卸载锁定只能由设备所有者 Dhizuku 下发", NbPriv.APP)
            "clearData" -> shellRun("pm clear " + target)
            "uninstall" -> shellRun("pm uninstall --user 0 " + target, 40)
            "installExisting" -> shellRun("pm install-existing --user 0 " + target, 40)
            "grantAll", "revokeAll" -> permissions(context, target, base == "grantAll")
            else -> NbPriv.Result(false, -1, "未知治理项", NbPriv.APP)
        }
    }

    private fun permissions(context: Context, pkg: String, grant: Boolean): NbPriv.Result {
        val channel = NbPriv.firstProcessChannel(context)
        if (channel == NbPriv.APP) return NbPriv.Result(false, -1, "需要 Root 或 Shizuku", NbPriv.APP)
        val info = runCatching {
            context.packageManager.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
        }.getOrNull() ?: return NbPriv.Result(false, -1, "读不到该应用的权限清单", NbPriv.APP)
        val declared = info.requestedPermissions.orEmpty()
            .filter { it.startsWith("android.permission.") }
            .distinct()
        if (declared.isEmpty()) return NbPriv.Result(false, -1, "该应用没有声明可批量处理的权限", NbPriv.APP)
        val command = declared.joinToString("; ") {
            "pm " + (if (grant) "grant " else "revoke ") + pkg + " " + it
        }
        return NbPriv.exec(context, command, channel, 60)
    }

    fun guards(): List<Pair<String, String>> = listOf(
        "pwLow" to "密码强度：低 · 只要求数字密码，至少 4 位",
        "pwMid" to "密码强度：中 · 数字密码且不得为简单重复序列，至少 6 位",
        "pwHigh" to "密码强度：高 · 字母与数字混合，至少 8 位",
        "pwNone" to "解除密码要求 · 撤销设备所有者下发的强度限制",
        "maxFailed" to "限制解锁失败次数 · 连续输错 10 次后设备锁定",
    )

    fun guard(context: Context, key: String): NbPriv.Result {
        if (!NbDpm.available(context)) {
            return NbPriv.Result(false, -1, "需要 Dhizuku 成为设备所有者并授权本应用", NbPriv.APP)
        }
        fun run(method: String, value: Int): NbPriv.Result {
            val outcome = NbDpm.invoke(context, method, listOf(value))
            return NbPriv.Result(outcome.ok, if (outcome.ok) 0 else -1, outcome.message, NbPriv.DHIZUKU)
        }
        return when (key) {
            "pwLow" -> run("setPasswordQuality", 0x00010000).ifOk { run("setPasswordMinimumLength", 4) }
            "pwMid" -> run("setPasswordQuality", 0x00020000).ifOk { run("setPasswordMinimumLength", 6) }
            "pwHigh" -> run("setPasswordQuality", 0x00030000).ifOk { run("setPasswordMinimumLength", 8) }
            "pwNone" -> run("setPasswordQuality", 0).ifOk { run("setPasswordMinimumLength", 0) }
            "maxFailed" -> run("setMaximumFailedPasswordsForWipe", 10)
            "wipe" -> run("wipeData", 0)
            else -> NbPriv.Result(false, -1, "未知安全项", NbPriv.APP)
        }
    }

    private fun NbPriv.Result.ifOk(next: () -> NbPriv.Result): NbPriv.Result {
        if (!ok) return this
        return next()
    }

    fun wipe(context: Context): NbPriv.Result = guard(context, "wipe")

    fun channelOf(item: Item): String = when {
        item.caps and CAP_SHELL != 0 && item.caps and CAP_DPM != 0 -> "Root、Shizuku 或 Dhizuku 均可"
        item.caps and CAP_DPM != 0 -> "仅 Dhizuku 设备所有者"
        else -> "Root 或 Shizuku"
    }
}
