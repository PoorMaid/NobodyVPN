package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import java.io.File

object BrowserStartup {

    private var player: MediaPlayer? = null

    fun enabled(): Boolean = BrowserStore.startupEnabled

    fun saveImage(context: Context, uri: Uri): Boolean = runCatching {
        val dir = File(context.filesDir, "startup")
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, "start.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return false
        BrowserStore.startupImage = target.absolutePath
        true
    }.getOrElse { false }

    fun saveMusic(context: Context, uri: Uri): Boolean = runCatching {
        val dir = File(context.filesDir, "startup")
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, "start.mp3")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return false
        BrowserStore.startupMusic = target.absolutePath
        true
    }.getOrElse { false }

    fun clearImage() {
        BrowserStore.startupImage = ""
    }

    fun clearMusic() {
        BrowserStore.startupMusic = ""
    }

    fun fetchHitokoto(context: Context, onText: (String) -> Unit) {
        NbTask.io {
            val text = runCatching {
                BrowserMedia.fetchText("https://v1.hitokoto.cn/?c=" + BrowserStore.startupHitokotoType, 8000)
            }.getOrNull()
            val parsed = text?.let {
                runCatching { org.json.JSONObject(it).optString("hitokoto") }.getOrNull()
            }
            NbUi.post { if (!parsed.isNullOrBlank()) onText(parsed) }
        }
    }

    fun show(activity: Activity, onDone: () -> Unit = {}) {
        if (!enabled()) {
            onDone()
            return
        }
        val imagePath = BrowserStore.startupImage
        val hasImage = imagePath.isNotBlank() && File(imagePath).exists()
        if (BrowserStore.startupMusic.isNotBlank()) playMusic(activity)
        if (!hasImage) {
            onDone()
            return
        }
        val decor = activity.window.decorView as? FrameLayout
        if (decor == null) {
            onDone()
            return
        }
        val overlay = FrameLayout(activity)
        overlay.setBackgroundColor(BrowserStore.startupBorder)
        overlay.isClickable = true
        val image = ImageView(activity)
        image.scaleType = if (BrowserStore.startupStretch) ImageView.ScaleType.FIT_XY else ImageView.ScaleType.FIT_CENTER
        val bitmap = runCatching { BitmapFactory.decodeFile(imagePath) }.getOrNull()
        if (bitmap == null) {
            onDone()
            return
        }
        image.setImageBitmap(bitmap)
        overlay.addView(
            image,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )
        val hintBox = LinearLayout(activity)
        hintBox.orientation = LinearLayout.VERTICAL
        hintBox.gravity = Gravity.CENTER
        hintBox.setPadding(48, 0, 48, 96)
        val hint = TextView(activity)
        hint.textSize = 13f
        hint.gravity = Gravity.CENTER
        hint.setTextColor(Color.WHITE)
        hint.setShadowLayer(6f, 0f, 2f, Color.BLACK)
        hintBox.addView(hint)
        overlay.addView(
            hintBox,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                gravity = Gravity.BOTTOM
            },
        )
        when (BrowserStore.startupHintType) {
            1 -> hint.text = BrowserStore.startupHintText
            2 -> {
                hint.text = "……"
                fetchHitokoto(activity) { text ->
                    hint.text = text
                }
            }

            else -> hint.visibility = View.GONE
        }
        decor.addView(
            overlay,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )
        overlay.startAnimation(AlphaAnimation(0f, 1f).apply { duration = 260L })
        overlay.setOnClickListener {
            decor.removeView(overlay)
            onDone()
        }
        overlay.postDelayed({
            runCatching {
                if (overlay.parent != null) decor.removeView(overlay)
            }
            onDone()
        }, BrowserStore.startupDuration * 1000L)
    }

    fun playMusic(context: Context) {
        val path = BrowserStore.startupMusic
        if (path.isBlank() || !File(path).exists()) return
        runCatching {
            stopMusic()
            player = MediaPlayer().apply {
                setDataSource(path)
                setOnCompletionListener { stopMusic() }
                prepare()
                start()
            }
        }
    }

    fun stopMusic() {
        runCatching {
            player?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        }
        player = null
    }
}

object BrowserEye {

    fun attach(activity: Activity) {
        if (!BrowserStore.eyeEnabled) return
        val decor = activity.window.decorView as? FrameLayout ?: return
        val strength = BrowserStore.eyeStrength
        if (strength <= 0) return
        val overlay = View(activity)
        overlay.isClickable = false
        overlay.isFocusable = false
        val color = (0xFFFFA500.toInt() and 0x00FFFFFF) or ((strength * 255 / 100 / 3) shl 24)
        overlay.setBackgroundColor(color)
        decor.addView(
            overlay,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )
    }

}

object BrowserLock {

    private var unlockedThisSession = false

    fun enabled(): Boolean = BrowserStore.lockEnabled && BrowserStore.lockHash.isNotBlank()

    fun isUnlocked(): Boolean = unlockedThisSession

    fun markUnlocked() {
        unlockedThisSession = true
    }

    fun setPin(pin: String) {
        val salt = java.util.UUID.randomUUID().toString()
        BrowserStore.lockSalt = salt
        BrowserStore.lockHash = hash(pin, salt)
        BrowserStore.lockEnabled = true
        unlockedThisSession = true
    }

    fun clear() {
        BrowserStore.lockEnabled = false
        BrowserStore.lockHash = ""
        BrowserStore.lockSalt = ""
    }

    fun check(pin: String): Boolean {
        if (BrowserStore.lockHash.isBlank()) return true
        return hash(pin, BrowserStore.lockSalt) == BrowserStore.lockHash
    }

    private fun hash(pin: String, salt: String): String = runCatching {
        val spec = javax.crypto.spec.PBEKeySpec(pin.toCharArray(), salt.toByteArray(), 12000, 256)
        val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
        val bytes = factory.generateSecret(spec).encoded
        bytes.joinToString("") { String.format("%02x", it.toInt() and 0xFF) }
    }.getOrElse { "" }

    fun show(activity: Activity, onUnlocked: () -> Unit) {
        if (!enabled() || isUnlocked()) {
            onUnlocked()
            return
        }
        val decor = activity.window.decorView as? FrameLayout ?: run {
            onUnlocked()
            return
        }
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER
        root.setBackgroundColor(if (NbPalette.isNight(activity)) 0xFF0E0F12.toInt() else 0xFFF3F4F7.toInt())
        root.setPadding(56, 0, 56, 0)
        val title = TextView(activity)
        title.text = "浏览器已锁定"
        title.textSize = 18f
        title.gravity = Gravity.CENTER
        title.setTextColor(NbPalette.textPrimary(activity))
        root.addView(title)
        val sub = TextView(activity)
        sub.text = "输入访问密码继续"
        sub.textSize = 12f
        sub.gravity = Gravity.CENTER
        sub.setTextColor(NbPalette.textSecondary(activity))
        sub.setPadding(0, 10, 0, 24)
        root.addView(sub)
        val input = android.widget.EditText(activity)
        input.hint = "访问密码"
        input.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        input.gravity = Gravity.CENTER
        root.addView(
            input,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        val action = TextView(activity)
        action.text = "解锁"
        action.textSize = 15f
        action.gravity = Gravity.CENTER
        action.setTextColor(NbPalette.accent(activity))
        action.setPadding(0, 26, 0, 26)
        root.addView(action)
        val tip = TextView(activity)
        tip.textSize = 11f
        tip.gravity = Gravity.CENTER
        tip.setTextColor(NbPalette.danger(activity))
        root.addView(tip)
        decor.addView(
            root,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )
        action.setOnClickListener {
            if (check(input.text.toString())) {
                markUnlocked()
                decor.removeView(root)
                onUnlocked()
            } else {
                tip.text = "密码不正确"
                input.setText("")
            }
        }
    }
}