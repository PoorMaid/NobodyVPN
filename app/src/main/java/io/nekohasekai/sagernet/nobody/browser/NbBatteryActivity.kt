package io.nekohasekai.sagernet.nobody.browser

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbPriv
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbBatteryActivity : BrowserPageActivity() {

    override val pageTitle: String = "电池与耗电"

    private var statusHost: LinearLayout? = null
    private var rankHost: LinearLayout? = null
    private var rankState: TextView? = null
    private var scanning = false
    private var receiver: BroadcastReceiver? = null

    override fun onBarExtra(bar: LinearLayout) {
        val action = TextView(this)
        action.text = "刷新"
        action.textSize = 13f
        action.setTextColor(NbPalette.textSecondary(this))
        action.setPadding(dp(8), dp(2), dp(4), dp(2))
        action.setOnClickListener {
            renderStatus()
            scan()
        }
        bar.addView(action)
    }

    override fun onPageCreate() {
        section("电池与耗电", "实时电量、温度、电压、健康与各应用耗电排行")
        val card = NbKit.card(pageBody)
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        statusHost = host
        card.addView(host)
        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        val read = NbKit.solidButton(buttons, "读取耗电排行") { scan() }
        val detail = NbKit.solidButton(buttons, "系统电池页") {
            runCatching { startActivity(Intent("android.intent.action.POWER_USAGE_SUMMARY")) }
                .onFailure { NbUi.toast(this, "这台设备没有可打开的系统电池页") }
        }
        NbKit.attachAt(buttons, read, 1f, 8)
        NbKit.attachAt(buttons, detail, 1f, 0)
        card.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val rankCard = NbKit.card(pageBody)
        val rankTitle = TextView(this)
        rankTitle.text = "耗电排行"
        rankTitle.textSize = 13.5f
        rankTitle.setTextColor(NbPalette.textPrimary(this))
        rankCard.addView(rankTitle)
        val state = TextView(this)
        state.text = "点上面的「读取耗电排行」，会按系统电量统计列出各应用耗电"
        state.textSize = 11.5f
        state.setTextColor(NbPalette.textSecondary(this))
        state.setPadding(0, dp(6), 0, 0)
        rankState = state
        rankCard.addView(state)
        val rank = LinearLayout(this)
        rank.orientation = LinearLayout.VERTICAL
        rankHost = rank
        rankCard.addView(rank)
        hint("耗电排行来自系统电量统计，需要 Shell、Shizuku 或 Root 身份；拿不到权限时会直接写明原因，不会留空")
        renderStatus()
        register()
    }

    private fun renderStatus() {
        val host = statusHost ?: return
        host.removeAllViews()
        val manager = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val charging = if (android.os.Build.VERSION.SDK_INT >= 23) manager?.isCharging ?: false else false
        val temperature = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val voltage = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val health = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0) ?: 0
        val plug = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val technology = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty()
        val current = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        lines(host, "电量", if (percent >= 0) percent.toString() + "%" else "读取不到")
        lines(host, "状态", statusText(current) + (if (charging) " · 正在充电" else ""))
        lines(host, "充电方式", plugText(plug))
        lines(host, "温度", if (temperature > 0f) String.format(java.util.Locale.US, "%.1f ℃", temperature) else "读取不到")
        lines(host, "电压", if (voltage > 0) voltage.toString() + " mV" else "读取不到")
        lines(host, "健康", healthText(health))
        lines(host, "电池类型", if (technology.isBlank()) "未知" else technology)
        val capacity = if (android.os.Build.VERSION.SDK_INT >= 21) manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: -1 else -1
        if (capacity > 0) {
            lines(host, "当前电量计量", (capacity / 1000).toString() + " mAh（系统估计）")
        }
    }

    private fun lines(parent: LinearLayout, title: String, value: String) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(5), 0, dp(5))
        val label = TextView(this)
        label.text = title
        label.textSize = 12.5f
        label.setTextColor(NbPalette.textSecondary(this))
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val text = TextView(this)
        text.text = value
        text.textSize = 12.5f
        text.setTextColor(NbPalette.textPrimary(this))
        row.addView(text)
        parent.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun statusText(value: Int): String = when (value) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "充电中"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "放电中"
        BatteryManager.BATTERY_STATUS_FULL -> "已充满"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "未充电"
        else -> "未知"
    }

    private fun plugText(value: Int): String = when (value) {
        BatteryManager.BATTERY_PLUGGED_AC -> "交流电充电器"
        BatteryManager.BATTERY_PLUGGED_USB -> "USB 供电"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "无线充电"
        0 -> "未接电源"
        else -> "其它电源"
    }

    private fun healthText(value: Int): String = when (value) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "良好"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "过热"
        BatteryManager.BATTERY_HEALTH_DEAD -> "已失效"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "电压过高"
        BatteryManager.BATTERY_HEALTH_COLD -> "温度过低"
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "异常"
        else -> "未知"
    }

    private fun scan() {
        if (scanning) return
        scanning = true
        rankState?.text = "正在读取系统电量统计…"
        rankHost?.removeAllViews()
        NbTask.io {
            val result = NbPriv.execAny(this, "dumpsys batterystats --charged", 25)
            NbUi.postAlive(this) {
                scanning = false
                if (!result.ok) {
                    rankState?.text = "读取失败：" + result.output.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                    NbUi.toast(this, "读不到电量统计，需要 Shell、Shizuku 或 Root 身份")
                    return@postAlive
                }
                renderRank(result.output)
            }
        }
    }

    private fun renderRank(raw: String) {
        val entries = LinkedHashMap<String, Double>()
        var capacity = 0.0
        var computed = 0.0
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("Capacity:")) {
                capacity = trimmed.substringAfter("Capacity:").substringBefore(",").trim().toDoubleOrNull() ?: capacity
                computed = trimmed.substringAfter("Computed drain:").substringBefore(",").trim().toDoubleOrNull() ?: computed
                continue
            }
            if (!trimmed.startsWith("Uid ")) continue
            val body = trimmed.removePrefix("Uid ")
            val uid = body.substringBefore(":")
            val value = body.substringAfter(":").trim().toDoubleOrNull() ?: continue
            if (uid.isBlank() || value <= 0.0) continue
            entries[uid] = (entries[uid] ?: 0.0) + value
        }
        val host = rankHost ?: return
        host.removeAllViews()
        if (entries.isEmpty()) {
            rankState?.text = "系统电量统计里没有可用的分应用数据"
            return
        }
        rankState?.text = "共 " + entries.size + " 条 · 电池容量 " + capacity.toInt() + " mAh · 统计总量 " +
            String.format(java.util.Locale.US, "%.1f", computed) + " mAh"
        val sorted = entries.entries.sortedByDescending { it.value }.take(40)
        for (entry in sorted) {
            val name = appLabel(entry.key)
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(0, dp(5), 0, dp(5))
            val label = TextView(this)
            label.text = name
            label.textSize = 12.5f
            label.setTextColor(NbPalette.textPrimary(this))
            label.maxLines = 1
            row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val value = TextView(this)
            value.text = String.format(java.util.Locale.US, "%.1f mAh", entry.value)
            value.textSize = 12f
            value.setTextColor(NbPalette.textSecondary(this))
            row.addView(value)
            host.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        hint("数值来自系统统计的估计耗电，未计入的部分可能与厂商统计不同")
    }

    private fun appLabel(uid: String): String {
        val id = uid.toIntOrNull() ?: return "uid " + uid
        val names = runCatching { packageManager.getPackagesForUid(id) }.getOrNull()
        if (names.isNullOrEmpty()) {
            if (id < 10000) return "系统 UID " + id
            return "uid " + uid
        }
        val first = names.first()
        val label = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(first, 0)).toString()
        }.getOrNull()
        return if (label.isNullOrBlank()) first else label + "（" + first + "）"
    }

    private fun register() {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                renderStatus()
            }
        }
        this.receiver = receiver
        runCatching { registerReceiver(receiver, filter) }
    }

    override fun onDestroy() {
        val current = receiver
        if (current != null) runCatching { unregisterReceiver(current) }
        receiver = null
        super.onDestroy()
    }

    companion object {
        fun open(context: Context) {
            runCatching { context.startActivity(Intent(context, NbBatteryActivity::class.java)) }
                .onFailure { NbUi.toast(context, "无法打开电池页") }
        }
    }
}
