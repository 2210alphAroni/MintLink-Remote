package com.roni.mintlink.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class AppLanguage { ENGLISH, BANGLA }
enum class TouchMode { DIRECT, TRACKPAD }

data class PairedLaptop(
    val name: String,
    val ip: String,
    val fingerprint: String,
)

/**
 * All persistent app state. The device token is encrypted with an
 * Android Keystore key (AES-GCM); it never sits in plain text on disk.
 */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("mintlink", Context.MODE_PRIVATE)

    var language: AppLanguage
        get() = runCatching {
            AppLanguage.valueOf(prefs.getString(KEY_LANGUAGE, AppLanguage.ENGLISH.name)!!)
        }.getOrDefault(AppLanguage.ENGLISH)
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value.name).apply()

    var themeMode: ThemeMode
        get() = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)!!)
        }.getOrDefault(ThemeMode.SYSTEM)
        set(value) = prefs.edit().putString(KEY_THEME, value.name).apply()

    var touchMode: TouchMode
        get() = runCatching {
            TouchMode.valueOf(prefs.getString(KEY_TOUCH_MODE, TouchMode.DIRECT.name)!!)
        }.getOrDefault(TouchMode.DIRECT)
        set(value) = prefs.edit().putString(KEY_TOUCH_MODE, value.name).apply()

    /** Stream quality preset: 0 = smooth, 1 = balanced, 2 = sharp. */
    var qualityPreset: Int
        get() = prefs.getInt(KEY_QUALITY, 1).coerceIn(0, 2)
        set(value) = prefs.edit().putInt(KEY_QUALITY, value.coerceIn(0, 2)).apply()

    val streamQuality: Int get() = intArrayOf(45, 70, 88)[qualityPreset]
    val streamFps: Int get() = intArrayOf(20, 15, 10)[qualityPreset]
    val streamScale: Double get() = doubleArrayOf(0.5, 0.75, 1.0)[qualityPreset]

    var clipboardAutoSync: Boolean
        get() = prefs.getBoolean(KEY_CLIPBOARD_AUTO, false)
        set(value) = prefs.edit().putBoolean(KEY_CLIPBOARD_AUTO, value).apply()

    val pairedLaptop: PairedLaptop?
        get() {
            val name = prefs.getString(KEY_LAPTOP_NAME, null) ?: return null
            val ip = prefs.getString(KEY_LAPTOP_IP, null) ?: return null
            val fingerprint = prefs.getString(KEY_LAPTOP_FINGERPRINT, null) ?: return null
            return PairedLaptop(name, ip, fingerprint)
        }

    fun savePairing(laptop: PairedLaptop, token: String) {
        prefs.edit()
            .putString(KEY_LAPTOP_NAME, laptop.name)
            .putString(KEY_LAPTOP_IP, laptop.ip)
            .putString(KEY_LAPTOP_FINGERPRINT, laptop.fingerprint)
            .putString(KEY_TOKEN, encryptToken(token))
            .apply()
    }

    fun updateLaptopIp(ip: String) {
        prefs.edit().putString(KEY_LAPTOP_IP, ip).apply()
    }

    fun deviceToken(): String? {
        val stored = prefs.getString(KEY_TOKEN, null) ?: return null
        return runCatching { decryptToken(stored) }.getOrNull()
    }

    fun forgetPairing() {
        prefs.edit()
            .remove(KEY_LAPTOP_NAME)
            .remove(KEY_LAPTOP_IP)
            .remove(KEY_LAPTOP_FINGERPRINT)
            .remove(KEY_TOKEN)
            .apply()
    }

    val phoneName: String
        get() = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { !it.isNullOrBlank() }
            .joinToString(" ")
            .ifBlank { "Android phone" }

    // ---- Token encryption (Android Keystore, AES-GCM) ---------------------

    private fun tokenKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encryptToken(token: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, tokenKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(cipherText, Base64.NO_WRAP)
    }

    private fun decryptToken(stored: String): String {
        val parts = stored.split(":", limit = 2)
        require(parts.size == 2) { "Bad stored token" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val cipherText = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, tokenKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(cipherText), Charsets.UTF_8)
    }

    private companion object {
        const val KEY_LANGUAGE = "language"
        const val KEY_THEME = "theme"
        const val KEY_TOUCH_MODE = "touch_mode"
        const val KEY_QUALITY = "quality_preset"
        const val KEY_CLIPBOARD_AUTO = "clipboard_auto"
        const val KEY_LAPTOP_NAME = "laptop_name"
        const val KEY_LAPTOP_IP = "laptop_ip"
        const val KEY_LAPTOP_FINGERPRINT = "laptop_fingerprint"
        const val KEY_TOKEN = "device_token_enc"
        const val KEYSTORE_ALIAS = "mintlink_device_token"
    }
}
