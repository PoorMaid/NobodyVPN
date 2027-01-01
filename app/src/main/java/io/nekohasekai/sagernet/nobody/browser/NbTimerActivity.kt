package io.nekohasekai.sagernet.nobody.browser

import android.os.SystemClock
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit
import java.util.Locale

class NbTimerActivity : BrowserPageActivity() {

    override val pageTitle: String = "计时工具"

    private var mode = "秒表"
    private var chipRow: LinearLayout? = null
    private var host: LinearLayout? = null

    private var running = false
    private var startedAt = 0L
    private var accumulated = 0L
    private val laps = ArrayList<Long>()

    private var countdownEndAt = 0L
    private var countdownTotal = 0L

    private var phase = "专注"
    private var phaseRound = 1

    override fun onPageCreate() {
        section("计时工具", "秒表、倒计时与番茄钟，离开页面后计时状态会保留在本次会话内")
        val scroll = android.widget.HorizontalScrollView(this)
        scroll.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        scroll.addView(row)
        chipRow = row
        for (item in listOf("秒表", "倒计时", "番茄钟")) {
            val chip = TextView(this)
            chip.text = item
            chip.textSize = 13f
            chip.setPadding(dp(12), dp(7), dp(12), dp(7))
            chip.gravity = Gravity.CENTER
            chip.tag = item
            chip.setOnClickListener {
                mode = item
                paintChips()
                renderMode()
            }
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.rightMargin = dp(8)
            row.addView(chip, params)
        }
        pageBody.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        host = body
        pageBody.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        paintChips()
        renderMode()
    }

    private fun paintChips() {
        val row = chipRow ?: return
        for (index in 0 until row.childCount) {
            val chip = row.getChildAt(index) as? TextView ?: continue
            val label = chip.tag as? String ?: continue
            val active = label == mode
            chip.setTextColor(if (active) NbPalette.onAccent(this) else NbPalette.textPrimary(this))
            chip.background = if (active) {
                NbKit.tintedBackground(this, NbPalette.accent(this), 12)
            } else {
                NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
            }
        }
    }

    private fun renderMode() {
        val body = host ?: return
        body.removeAllViews()
        when (mode) {
            "秒表" -> renderStopwatch(body)
            "倒计时" -> renderCountdown(body)
            else -> renderPomodoro(body)
        }
    }

    private fun readout(parent: LinearLayout, initial: String): TextView {
        val card = NbKit.card(parent)
        val view = TextView(this)
        view.text = initial
        view.textSize = 40f
        view.gravity = Gravity.CENTER
        view.setPadding(0, dp(18), 0, dp(18))
        view.setTextColor(NbPalette.textPrimary(this))
        card.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return view
    }

    private fun renderStopwatch(body: LinearLayout) {
        val view = readout(body, clock(currentElapsed()))
        val actions = NbKit.card(body)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val start = NbKit.solidButton(row, if (running) "暂停" else "开始") {
            if (running) {
                accumulated = currentElapsed()
                running = false
                stopTicking()
            } else {
                startedAt = SystemClock.elapsedRealtime()
                running = true
                startTicking(true)
            }
            renderMode()
        }
        val lap = NbKit.button(row, "计次") {
            if (running || accumulated > 0) {
                laps.add(0, currentElapsed())
                NbUi.toast(this, "已记录第 " + laps.size + " 次")
                renderMode()
            } else {
                NbUi.toast(this, "还没有开始计时")
            }
        }
        val reset = NbKit.button(row, "复位") {
            running = false
            accumulated = 0L
            laps.clear()
            stopTicking()
            renderMode()
        }
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        params.rightMargin = dp(8)
        row.addView(start, params)
        NbKit.attach(row, lap, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        NbKit.attach(row, reset, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (laps.isNotEmpty()) {
            section("计次记录", "共 " + laps.size + " 条，最新的在最上面")
            val card = NbKit.card(body)
            laps.forEachIndexed { index, value ->
                val prev = if (index + 1 < laps.size) laps[index + 1] else 0L
                NbB.row(card, "第 " + (laps.size - index) + " 次", "分段 " + clock(value - prev), clock(value), null)
            }
        }
        refreshReadout = { view.text = clock(currentElapsed()) }
    }

    private fun renderCountdown(body: LinearLayout) {
        val view = readout(body, clock(remaining()))
        val form = NbKit.card(body)
        val input = NbKit.input(this, "分钟数，例如 5 或 0.5", "")
        form.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val start = NbKit.solidButton(row, if (running) "暂停" else "开始") {
            if (running) {
                countdownTotal = remaining()
                running = false
                stopTicking()
            } else {
                val minutes = input.text.toString().trim().toDoubleOrNull()
                val total = if (minutes != null && minutes > 0) {
                    (minutes * 60_000L).toLong()
                } else if (countdownTotal > 0L) {
                    countdownTotal
                } else {
                    NbUi.toast(this, "请先填写分钟数")
                    return@solidButton
                }
                countdownTotal = total
                countdownEndAt = SystemClock.elapsedRealtime() + total
                running = true
                startTicking(false)
            }
            renderMode()
        }
        val reset = NbKit.button(row, "归零") {
            running = false
            countdownTotal = 0L
            countdownEndAt = 0L
            stopTicking()
            renderMode()
        }
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f)
        params.rightMargin = dp(8)
        row.addView(start, params)
        NbKit.attach(row, reset, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        form.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hint("倒计时结束时会有提示音与震动，需要保持页面在前台")
        refreshReadout = { view.text = clock(remaining()) }
    }

    private fun renderPomodoro(body: LinearLayout) {
        section("当前阶段", phase + " · 第 " + phaseRound + " 轮")
        val view = readout(body, clock(remaining()))
        val actions = NbKit.card(body)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val start = NbKit.solidButton(row, if (running) "暂停" else "开始专注") {
            if (running) {
                countdownTotal = remaining()
                running = false
                stopTicking()
            } else {
                val total = if (countdownTotal > 0L) countdownTotal else 25 * 60_000L
                countdownTotal = total
                countdownEndAt = SystemClock.elapsedRealtime() + total
                running = true
                startTicking(false)
            }
            renderMode()
        }
        val skip = NbKit.button(row, "切换阶段") { switchPhase() }
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f)
        params.rightMargin = dp(8)
        row.addView(start, params)
        NbKit.attach(row, skip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hint("专注 25 分钟、休息 5 分钟，每 4 轮后进入 15 分钟长休息")
        refreshReadout = { view.text = clock(remaining()) }
    }

    private var refreshReadout: () -> Unit = { }

    private fun switchPhase() {
        running = false
        countdownTotal = 0L
        countdownEndAt = 0L
        stopTicking()
        if (phase == "专注") {
            phase = if (phaseRound % 4 == 0) "长休息" else "休息"
        } else {
            phase = "专注"
            phaseRound += 1
        }
        NbUi.toast(this, "已切换到 " + phase)
        renderMode()
    }

    private fun currentElapsed(): Long = if (running) accumulated + (SystemClock.elapsedRealtime() - startedAt) else accumulated

    private fun remaining(): Long {
        if (countdownTotal <= 0L) return 0L
        if (!running) return countdownTotal.coerceAtLeast(0L)
        val left = countdownEndAt - SystemClock.elapsedRealtime()
        if (left <= 0L) {
            running = false
            stopTicking()
            NbUi.toast(this, mode + "结束")
            notifyDone()
            return 0L
        }
        return left
    }

    private fun notifyDone() {
        try {
            val vibrator = if (android.os.Build.VERSION.SDK_INT >= 31) {
                (getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator
            } else {
                getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
            }
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(400L, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                vibrator.vibrate(400L)
            }
        } catch (e: Throwable) {
        }
        try {
            val tone = android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 90)
            tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 600)
            NbUi.postDelayed(900L) { runCatching { tone.release() } }
        } catch (e: Throwable) {
        }
    }

    private var tickJob: kotlinx.coroutines.Job? = null

    private fun startTicking(fast: Boolean) {
        stopTicking()
        tickJob = NbTask.launch {
            while (running) {
                NbUi.postAlive(this@NbTimerActivity) { refreshReadout() }
                kotlinx.coroutines.delay(60L)
            }
        }
    }

    private fun stopTicking() {
        tickJob?.cancel()
        tickJob = null
    }

    private fun clock(millis: Long): String {
        val value = if (millis < 0) 0 else millis
        val totalSeconds = value / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val centis = (value % 1000) / 10
        return String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, centis)
    }

    override fun onDestroy() {
        stopTicking()
        super.onDestroy()
    }
}
