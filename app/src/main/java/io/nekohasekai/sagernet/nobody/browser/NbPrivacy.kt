package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object NbPrivacy {

    private const val ITERATIONS = 200_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16

    @Volatile private var active = false

    @Volatile private var processMarked = false

    @Volatile private var unlocked = false

    fun isActive(): Boolean = active

    fun markActive(value: Boolean) {
        active = value
        BrowserStore.privacyLastActive = value
        if (!value) unlocked = false
    }

    fun isUnlocked(): Boolean = unlocked

    fun markUnlocked() {
        unlocked = true
    }

    fun claimFreshProcess(): Boolean {
        if (processMarked) return false
        processMarked = true
        return true
    }

    fun hasPin(): Boolean = BrowserStore.privacyPin.isNotBlank()

    fun setPin(pin: String) {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val hash = derive(pin, salt)
        BrowserStore.privacyPin = Base64.encodeToString(salt, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(hash, Base64.NO_WRAP)
        unlocked = true
    }

    fun clearPin() {
        BrowserStore.privacyPin = ""
        unlocked = false
    }

    fun verifyPin(pin: String): Boolean {
        val raw = BrowserStore.privacyPin
        if (raw.isBlank()) return false
        val index = raw.indexOf(':')
        if (index <= 0) return false
        return runCatching {
            val salt = Base64.decode(raw.substring(0, index), Base64.NO_WRAP)
            val expect = Base64.decode(raw.substring(index + 1), Base64.NO_WRAP)
            val actual = derive(pin, salt)
            if (actual.size != expect.size) return false
            var diff = 0
            for (i in actual.indices) diff = diff or (actual[i].toInt() xor expect[i].toInt())
            diff == 0
        }.getOrDefault(false)
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
        val bytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return bytes
    }

    fun applyWebPolicy(view: WebView?) {
        val noStore = BrowserStore.privacyNoStore
        runCatching {
            val manager = CookieManager.getInstance()
            if (active && noStore) {
                manager.setAcceptCookie(false)
            } else {
                manager.setAcceptCookie(true)
                if (view != null) manager.setAcceptThirdPartyCookies(view, BrowserStore.thirdPartyCookie)
            }
        }
        if (view != null) {
            runCatching {
                view.settings.cacheMode = if (active && noStore) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            }
        }
    }

    fun clearData(view: WebView?) {
        runCatching {
            val manager = CookieManager.getInstance()
            manager.removeAllCookies(null)
            manager.flush()
        }
        runCatching {
            view?.clearCache(true)
            view?.clearFormData()
            view?.clearHistory()
        }
        runCatching {
            view?.settings?.cacheMode = WebSettings.LOAD_DEFAULT
        }
    }

    fun shouldRecordHistory(): Boolean {
        if (BrowserStore.privacy) return false
        if (!active) return true
        return !BrowserStore.privacyNoStore
    }

    fun exitModeLabel(mode: Int): String = when (mode) {
        0 -> "输入密码后继续隐私浏览"
        1 -> "后台切换保留，重启应用后清除"
        else -> "后台切换与重启应用均清除"
    }

    fun exitModeDetail(mode: Int): String = when (mode) {
        0 -> "退出或重新打开后需验证密码，标签页与隐私数据保留"
        1 -> "切到其他应用再返回时保留标签页；结束进程后重新打开会清除"
        else -> "切到后台或结束进程后均清除标签页与隐私数据"
    }
}