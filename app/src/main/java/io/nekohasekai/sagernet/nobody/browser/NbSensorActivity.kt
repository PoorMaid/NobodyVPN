package io.nekohasekai.sagernet.nobody.browser

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.sqrt

class NbSensorActivity : BrowserPageActivity() {

    override val pageTitle: String = "传感器工具"

    private var mode = "指南针"
    private var chipRow: LinearLayout? = null
    private var host: LinearLayout? = null
    private var readout: TextView? = null
    private var detail: TextView? = null
    private var bubble: BubbleView? = null

    private var sensors: SensorManager? = null
    private var rotation: Sensor? = null
    private var accelerometer: Sensor? = null
    private var magnetometer: Sensor? = null

    private var azimuth = 0f
    private var pitch = 0f
    private var roll = 0f
    private val gravityValues = FloatArray(3)
    private val magneticValues = FloatArray(3)
    private var haveGravity = false
    private var haveMagnetic = false

    private var recording: AudioRecord? = null
    private var recordingJob: Boolean = false
    private var dbNow = 0.0
    private var dbPeak = 0.0
    private var dbMin = 999.0

    private var bpm = 90
    private var metronomeRunning = false
    private var beatCount = 0
    private var tone: ToneGenerator? = null

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            startMic()
        } else {
            readout?.text = "未获得麦克风权限"
            detail?.text = "分贝仪需要麦克风才能测量环境声音。可以到系统设置里为本应用开启录音权限后再试"
        }
    }

    override fun onPageCreate() {
        sensors = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        rotation = sensors?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        accelerometer = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        magnetometer = sensors?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        section("传感器工具", "指南针与水平仪读取硬件传感器，分贝仪使用麦克风，节拍器只在本机发声")
        val scroll = HorizontalScrollView(this)
        scroll.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        scroll.addView(row)
        chipRow = row
        for (item in listOf("指南针", "水平仪", "分贝仪", "节拍器")) {
            val chip = TextView(this)
            chip.text = item
            chip.textSize = 13f
            chip.setPadding(dp(12), dp(7), dp(12), dp(7))
            chip.gravity = Gravity.CENTER
            chip.tag = item
            chip.setOnClickListener {
                stopAll()
                mode = item
                paintChips()
                renderMode()
                sensors?.unregisterListener(listener)
                onResume()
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
        readout = null
        detail = null
        bubble = null
        when (mode) {
            "指南针" -> renderCompass(body)
            "水平仪" -> renderLevel(body)
            "分贝仪" -> renderDecibel(body)
            else -> renderMetronome(body)
        }
    }

    private fun bigCard(parent: LinearLayout, initial: String): TextView {
        val card = NbKit.card(parent)
        val view = TextView(this)
        view.text = initial
        view.textSize = 38f
        view.gravity = Gravity.CENTER
        view.setPadding(0, dp(16), 0, dp(16))
        view.setTextColor(NbPalette.textPrimary(this))
        card.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return view
    }

    private fun detailCard(parent: LinearLayout, initial: String): TextView {
        val card = NbKit.card(parent)
        val view = TextView(this)
        view.text = initial
        view.textSize = 14f
        view.setLineSpacing(dp(3).toFloat(), 1f)
        view.setTextColor(NbPalette.textSecondary(this))
        card.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return view
    }

    private fun renderCompass(body: LinearLayout) {
        readout = bigCard(body, "正在读取方位…")
        val bubbleView = BubbleView(this, false)
        bubble = bubbleView
        val holder = NbKit.card(body)
        holder.addView(bubbleView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(180)))
        detail = detailCard(body, "请把手机水平放置，远离磁铁与扬声器")
        val actions = NbKit.card(body)
        NbB.button(actions, "重新校准提示") {
            NbUi.toast(this, "把手机沿三个方向各转两圈，可提高指南针精度")
        }
        val used = if (rotation != null) "旋转矢量" else if (accelerometer != null && magnetometer != null) "加速度计与磁力计" else "不可用"
        NbB.row(actions, "传感器通道", used)
        hint("方位角以磁北为基准，受周围金属与磁场影响，不适合专业测绘")
    }

    private fun renderLevel(body: LinearLayout) {
        readout = bigCard(body, "0.0°")
        val bubbleView = BubbleView(this, true)
        bubble = bubbleView
        val holder = NbKit.card(body)
        holder.addView(bubbleView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(180)))
        detail = detailCard(body, "把手机平放在被测表面，气泡居中表示水平")
        hint("水泡位置由重力方向计算，屏幕朝上平放时最准")
    }

    private fun renderDecibel(body: LinearLayout) {
        readout = bigCard(body, "-- dB")
        detail = detailCard(body, "点击开始后对着声源，数值会持续刷新")
        bubble = null
        val actions = NbKit.card(body)
        val rowView = LinearLayout(this)
        rowView.orientation = LinearLayout.HORIZONTAL
        val startButton = NbKit.solidButton(rowView, "开始测量") { toggleMic() }
        val resetButton = NbKit.button(rowView, "重置峰值") {
            dbPeak = 0.0
            dbMin = 999.0
            NbUi.toast(this, "已重置峰值记录")
        }
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f)
        params.rightMargin = dp(8)
        rowView.addView(startButton, params)
        NbKit.attach(rowView, resetButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(rowView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        section("分贝区间参考", null)
        val reference = NbKit.card(body)
        NbB.row(reference, "0 – 30 dB", "安静卧室、深夜环境")
        NbB.row(reference, "30 – 50 dB", "正常交谈、普通室内")
        NbB.row(reference, "50 – 70 dB", "街道、办公室嘈杂区")
        NbB.row(reference, "70 – 90 dB", "车流、吸尘器，长时间会疲劳")
        NbB.row(reference, "90 dB 以上", "电锯、演唱会，注意听力保护")
        hint("手机麦克风未做专业校准，数值用于相对比较，不能作为法定噪声测量依据")
    }

    private fun renderMetronome(body: LinearLayout) {
        readout = bigCard(body, bpm.toString() + " BPM")
        detail = detailCard(body, "每拍会有提示音与闪烁，适合练琴与节奏训练")
        val form = NbKit.card(body)
        val rowView = LinearLayout(this)
        rowView.orientation = LinearLayout.HORIZONTAL
        val minus = NbKit.button(rowView, "-5") { changeBpm(-5) }
        val plus = NbKit.button(rowView, "+5") { changeBpm(5) }
        val startButton = NbKit.solidButton(rowView, if (metronomeRunning) "停止" else "开始") {
            if (metronomeRunning) {
                stopMetronome()
                renderMode()
            } else {
                startMetronome()
            }
        }
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        params.rightMargin = dp(8)
        NbKit.attach(rowView, minus, params)
        rowView.addView(startButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f))
        val params2 = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        params2.leftMargin = dp(8)
        NbKit.attach(rowView, plus, params2)
        form.addView(rowView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val pick = LinearLayout(this)
        pick.orientation = LinearLayout.HORIZONTAL
        for (value in listOf(40, 60, 80, 100, 120, 140, 160, 180)) {
            val chip = TextView(this)
            chip.text = value.toString()
            chip.textSize = 13f
            chip.gravity = Gravity.CENTER
            chip.setPadding(dp(10), dp(8), dp(10), dp(8))
            chip.setTextColor(NbPalette.textPrimary(this))
            chip.background = NbKit.tintedBackground(this, NbPalette.accentSoft(this), 10)
            chip.setOnClickListener {
                bpm = value
                if (metronomeRunning) {
                    stopMetronome()
                    startMetronome()
                }
                renderMode()
            }
            val chipParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            chipParams.rightMargin = dp(6)
            pick.addView(chip, chipParams)
        }
        form.addView(pick, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hint("节拍范围 30 到 240 BPM，按拍数闪烁的分界每 4 拍强调一次")
    }

    private fun changeBpm(delta: Int) {
        bpm = (bpm + delta).coerceIn(30, 240)
        if (metronomeRunning) {
            stopMetronome()
            startMetronome()
        }
        renderMode()
    }

    private fun startMic() {
        if (recording != null) return
        try {
            val sampleRate = 44100
            val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val record = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuffer * 2)
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                readout?.text = "麦克风初始化失败"
                detail?.text = "设备可能被其他应用占用，请关闭录音类应用后重试"
                return
            }
            record.startRecording()
            recording = record
            recordingJob = true
            if (readout != null) readout?.text = "0.0 dB"
            NbTask.io {
                val buffer = ShortArray(2048)
                while (recordingJob) {
                    val read = try {
                        record.read(buffer, 0, buffer.size)
                    } catch (e: Throwable) {
                        -1
                    }
                    if (read <= 0) {
                        break
                    }
                    var sum = 0.0
                    for (i in 0 until read) {
                        val value = buffer[i].toDouble()
                        sum += value * value
                    }
                    val rms = sqrt(sum / read)
                    if (rms <= 0.0) continue
                    val dbfs = 20 * Math.log10(rms / 32767.0)
                    val spl = dbfs + 94.0
                    dbNow = if (spl < 0) 0.0 else spl
                    if (dbNow > dbPeak) dbPeak = dbNow
                    if (dbNow < dbMin) dbMin = dbNow
                    NbUi.postAlive(this@NbSensorActivity) {
                        readout?.text = String.format(Locale.US, "%.1f dB", dbNow)
                        detail?.text = "实时 " + String.format(Locale.US, "%.1f", dbNow) + " dB · 峰值 " + String.format(Locale.US, "%.1f", dbPeak) + " dB · 最低 " + String.format(Locale.US, "%.1f", dbMin) + " dB\n" + levelOf(dbNow)
                    }
                }
            }
        } catch (e: Throwable) {
            readout?.text = "测量失败"
            detail?.text = "无法启动麦克风：" + (e.message ?: e.javaClass.simpleName)
        }
    }

    private fun levelOf(db: Double): String = when {
        db < 30 -> "比安静卧室还低"
        db < 50 -> "接近正常交谈音量"
        db < 70 -> "街道或办公室的嘈杂程度"
        db < 90 -> "比较吵，长时间会疲劳"
        else -> "很强，注意听力保护"
    }

    private fun stopMic() {
        recordingJob = false
        val record = recording
        recording = null
        if (record != null) {
            runCatching { record.stop() }
            runCatching { record.release() }
        }
    }

    private fun toggleMic() {
        if (recording != null) {
            stopMic()
            readout?.text = "已停止"
            detail?.text = "实时读数停止，峰值保留"
            return
        }
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) startMic() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    private var metronomeJob: kotlinx.coroutines.Job? = null

    private fun startMetronome() {
        if (metronomeRunning) return
        metronomeRunning = true
        tone = try {
            ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 80)
        } catch (e: Throwable) {
            null
        }
        metronomeJob = NbTask.launch {
            while (metronomeRunning) {
                beatCount += 1
                val emphasis = beatCount % 4 == 1
                runCatching { tone?.startTone(if (emphasis) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_ACK, 60) }
                NbUi.postAlive(this@NbSensorActivity) {
                    readout?.setTextColor(if (emphasis) NbPalette.accent(this@NbSensorActivity) else NbPalette.textPrimary(this@NbSensorActivity))
                    readout?.text = bpm.toString() + " BPM · 第 " + beatCount + " 拍"
                    detail?.text = "第 " + ((beatCount - 1) / 4 + 1) + " 小节第 " + ((beatCount - 1) % 4 + 1) + " 拍" + (if (emphasis) " · 小节强拍" else "")
                }
                kotlinx.coroutines.delay((60_000L / bpm))
            }
        }
    }

    private fun stopMetronome() {
        metronomeRunning = false
        metronomeJob?.cancel()
        metronomeJob = null
        runCatching { tone?.stopTone() }
        runCatching { tone?.release() }
        tone = null
    }

    private fun stopAll() {
        stopMic()
        stopMetronome()
        sensors?.unregisterListener(listener)
    }

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR -> {
                    val matrix = FloatArray(9)
                    SensorManager.getRotationMatrixFromVector(matrix, event.values)
                    val orientation = FloatArray(3)
                    SensorManager.getOrientation(matrix, orientation)
                    azimuth = Math.toDegrees(orientation[0].toDouble()).toFloat()
                    pitch = Math.toDegrees(orientation[1].toDouble()).toFloat()
                    roll = Math.toDegrees(orientation[2].toDouble()).toFloat()
                    updateCompass()
                }
                Sensor.TYPE_ACCELEROMETER -> {
                    System.arraycopy(event.values, 0, gravityValues, 0, 3)
                    haveGravity = true
                    if (mode == "水平仪") updateLevel()
                    if (rotation == null && haveMagnetic && mode == "指南针") computeFromRaw()
                }
                Sensor.TYPE_MAGNETIC_FIELD -> {
                    System.arraycopy(event.values, 0, magneticValues, 0, 3)
                    haveMagnetic = true
                    if (rotation == null && haveGravity && mode == "指南针") computeFromRaw()
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun computeFromRaw() {
        val rotationMatrix = FloatArray(9)
        val inclination = FloatArray(9)
        if (SensorManager.getRotationMatrix(rotationMatrix, inclination, gravityValues, magneticValues)) {
            val orientation = FloatArray(3)
            SensorManager.getOrientation(rotationMatrix, orientation)
            azimuth = (Math.toDegrees(orientation[0].toDouble()).toFloat() + 360f) % 360f
            pitch = Math.toDegrees(orientation[1].toDouble()).toFloat()
            roll = Math.toDegrees(orientation[2].toDouble()).toFloat()
            updateCompass()
        }
    }

    private fun updateCompass() {
        val view = readout ?: return
        val value = (azimuth + 360f) % 360f
        val direction = when {
            value < 22.5f || value >= 337.5f -> "北"
            value < 67.5f -> "东北"
            value < 112.5f -> "东"
            value < 157.5f -> "东南"
            value < 202.5f -> "南"
            value < 247.5f -> "西南"
            value < 292.5f -> "西"
            else -> "西北"
        }
        view.text = String.format(Locale.US, "%.0f° %s", value, direction)
        detail?.text = String.format(Locale.US, "方位角 %.1f° · 俯仰 %.1f° · 横滚 %.1f°", value, pitch, roll)
        bubble?.setNeedle(value)
    }

    private fun updateLevel() {
        val x = gravityValues[0]
        val y = gravityValues[1]
        val z = gravityValues[2]
        val leftRight = Math.toDegrees(atan2(x.toDouble(), z.toDouble()))
        val frontBack = Math.toDegrees(atan2(y.toDouble(), z.toDouble()))
        val max = maxOf(Math.abs(leftRight), Math.abs(frontBack))
        val view = readout ?: return
        view.text = String.format(Locale.US, "%.1f°", max)
        val state = when {
            max < 0.5 -> "已经水平"
            max < 2.0 -> "接近水平"
            max < 6.0 -> "轻微倾斜"
            else -> "明显倾斜"
        }
        detail?.text = String.format(Locale.US, "左右倾斜 %.1f° · 前后倾斜 %.1f° · %s", leftRight, frontBack, state)
        bubble?.setBubble(x, y)
    }

    override fun onResume() {
        super.onResume()
        val manager = sensors ?: return
        when (mode) {
            "指南针" -> {
                val r = rotation
                if (r != null) manager.registerListener(listener, r, SensorManager.SENSOR_DELAY_GAME)
                else {
                    accelerometer?.let { manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
                    magnetometer?.let { manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
                }
            }
            "水平仪" -> accelerometer?.let { manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        }
    }

    override fun onPause() {
        super.onPause()
        sensors?.unregisterListener(listener)
        if (mode == "分贝仪") stopMic()
    }

    override fun onDestroy() {
        stopAll()
        super.onDestroy()
    }

    inner class BubbleView(context: Context, private val level: Boolean) : View(context) {

        private val border = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG)

        private var needle = 0f
        private var offsetX = 0f
        private var offsetY = 0f

        init {
            border.style = Paint.Style.STROKE
            border.strokeWidth = dp(2).toFloat()
            ring.style = Paint.Style.STROKE
            ring.strokeWidth = dp(1).toFloat()
        }

        fun setNeedle(value: Float) {
            needle = value
            invalidate()
        }

        fun setBubble(x: Float, y: Float) {
            offsetX = (x / 9.8f).coerceIn(-1f, 1f)
            offsetY = (y / 9.8f).coerceIn(-1f, 1f)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w / 2
            val cy = h / 2
            val radius = minOf(w, h) / 2 - dp(12)
            border.color = NbPalette.accentSoft(context)
            canvas.drawCircle(cx, cy, radius, border)
            ring.color = NbPalette.textSecondary(context)
            ring.alpha = 90
            canvas.drawCircle(cx, cy, radius * 0.34f, ring)
            if (level) {
                dot.color = if (Math.abs(offsetX) < 0.08f && Math.abs(offsetY) < 0.08f) NbPalette.ok(context) else NbPalette.accent(context)
                val bx = cx + offsetX * (radius - dp(16))
                val by = cy + offsetY * (radius - dp(16))
                canvas.drawCircle(bx, by, dp(16).toFloat(), dot)
            } else {
                dot.color = NbPalette.danger(context)
                val angle = Math.toRadians((needle - 90).toDouble())
                val nx = cx + (Math.cos(angle) * radius * 0.82).toFloat()
                val ny = cy + (Math.sin(angle) * radius * 0.82).toFloat()
                ring.color = NbPalette.accent(context)
                ring.alpha = 255
                ring.strokeWidth = dp(3).toFloat()
                canvas.drawLine(cx, cy, nx, ny, ring)
                dot.color = NbPalette.accent(context)
                canvas.drawCircle(cx, cy, dp(6).toFloat(), dot)
                val text = Paint(Paint.ANTI_ALIAS_FLAG)
                text.color = NbPalette.textSecondary(context)
                text.textSize = dp(12).toFloat()
                text.textAlign = Paint.Align.CENTER
                canvas.drawText("北", cx, cy - radius + dp(16), text)
                canvas.drawText("南", cx, cy + radius - dp(4), text)
                val left = Paint(text)
                left.textAlign = Paint.Align.LEFT
                canvas.drawText("西", cx - radius + dp(4), cy + dp(4), left)
                val right = Paint(text)
                right.textAlign = Paint.Align.RIGHT
                canvas.drawText("东", cx + radius - dp(4), cy + dp(4), right)
            }
        }
    }
}
