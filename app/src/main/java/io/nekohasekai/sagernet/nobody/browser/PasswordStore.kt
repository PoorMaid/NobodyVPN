package io.nekohasekai.sagernet.nobody.browser

import android.util.Base64
import io.nekohasekai.sagernet.ktx.app
import com.google.gson.Gson
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class Credential(
    val id: String,
    val host: String,
    val username: String,
    val password: String,
    val at: Long = System.currentTimeMillis(),
)

object PasswordStore {

    private val gson = Gson()

    private fun prefs() = app.getSharedPreferences("nobody_browser_vault", android.content.Context.MODE_PRIVATE)

    private fun key(): SecretKeySpec {
        val raw = prefs().getString("key", null) ?: run {
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            prefs().edit().putString("key", encoded).apply()
            encoded
        }
        return SecretKeySpec(Base64.decode(raw, Base64.NO_WRAP), "AES")
    }

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = ByteArray(12)
        SecureRandom().nextBytes(iv)
        cipher.init(Cipher.ENCRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val data = cipher.doFinal(text.toByteArray())
        return Base64.encodeToString(iv + data, Base64.NO_WRAP)
    }

    private fun decrypt(raw: String): String = runCatching {
        val bytes = Base64.decode(raw, Base64.NO_WRAP)
        val iv = bytes.copyOfRange(0, 12)
        val data = bytes.copyOfRange(12, bytes.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(data))
    }.getOrElse { "" }

    fun list(): List<Credential> {
        val raw = prefs().getString("items", null) ?: return emptyList()
        return runCatching {
            gson.fromJson(decrypt(raw), Array<Credential>::class.java)?.toList() ?: emptyList()
        }.getOrElse { emptyList() }
    }

    fun save(items: List<Credential>) {
        prefs().edit().putString("items", encrypt(gson.toJson(items))).apply()
    }

    fun upsert(item: Credential) {
        val items = list().toMutableList()
        val index = items.indexOfFirst { it.id == item.id }
        if (index >= 0) items[index] = item else items.add(0, item)
        save(items)
    }

    fun remove(id: String) {
        save(list().filterNot { it.id == id })
    }

    fun find(host: String): Credential? {
        if (host.isBlank()) return null
        val items = list()
        return items.firstOrNull { it.host == host }
            ?: items.firstOrNull { host.endsWith(it.host) || it.host.endsWith(host) }
    }

    fun matches(host: String): List<Credential> {
        if (host.isBlank()) return emptyList()
        return list().filter { it.host == host || host.endsWith(it.host) || it.host.endsWith(host) }
    }
}
