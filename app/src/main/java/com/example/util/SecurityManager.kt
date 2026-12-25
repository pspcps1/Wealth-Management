package com.example.util

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

class SecurityManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("app_security_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_APP_LOCK_ENABLED = "key_app_lock_enabled"
        private const val KEY_APP_LOCK_PIN = "key_app_lock_pin" // Legacy plaintext key (auto-migrated)
        private const val KEY_APP_LOCK_PIN_HASH = "key_app_lock_pin_hash"
        private const val KEY_APP_LOCK_PIN_SALT = "key_app_lock_pin_salt"
        private const val KEY_BIOMETRIC_ENABLED = "key_biometric_enabled"
        private const val KEY_AUTO_SYNC_ENABLED = "key_auto_sync_enabled"
        private const val KEY_LAST_AUTO_SYNC = "key_last_auto_sync"
        private const val KEY_HIDE_SALARY_DEFAULT = "key_hide_salary_default"

        @Volatile
        private var instance: SecurityManager? = null

        fun getInstance(context: Context): SecurityManager {
            return instance ?: synchronized(this) {
                instance ?: SecurityManager(context.applicationContext).also { instance = it }
            }
        }

        internal fun hashPin(pin: String, saltBytes: ByteArray): ByteArray {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(saltBytes)
            return digest.digest(pin.toByteArray(Charsets.UTF_8))
        }
    }

    init {
        migrateLegacyPlaintextPinIfNeeded()
    }

    private fun migrateLegacyPlaintextPinIfNeeded() {
        val legacyPin = prefs.getString(KEY_APP_LOCK_PIN, null)
        val existingHash = prefs.getString(KEY_APP_LOCK_PIN_HASH, null)
        if (!legacyPin.isNullOrEmpty() && existingHash.isNullOrEmpty()) {
            setPinInternal(legacyPin)
            prefs.edit().remove(KEY_APP_LOCK_PIN).apply()
        } else if (legacyPin != null) {
            prefs.edit().remove(KEY_APP_LOCK_PIN).apply()
        }
    }

    var isAppLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_APP_LOCK_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_APP_LOCK_ENABLED, value).apply()

    val isPinConfigured: Boolean
        get() = !prefs.getString(KEY_APP_LOCK_PIN_HASH, null).isNullOrEmpty() ||
            !prefs.getString(KEY_APP_LOCK_PIN, null).isNullOrEmpty()

    var isBiometricEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, value).apply()

    var isAutoSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SYNC_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_SYNC_ENABLED, value).apply()

    var lastAutoSyncTime: Long
        get() = prefs.getLong(KEY_LAST_AUTO_SYNC, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_AUTO_SYNC, value).apply()

    var isSalaryHiddenDefault: Boolean
        get() = prefs.getBoolean(KEY_HIDE_SALARY_DEFAULT, true)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_SALARY_DEFAULT, value).apply()

    fun verifyPin(inputPin: String): Boolean {
        migrateLegacyPlaintextPinIfNeeded()
        val savedHashB64 = prefs.getString(KEY_APP_LOCK_PIN_HASH, null)
        val savedSaltB64 = prefs.getString(KEY_APP_LOCK_PIN_SALT, null)
        if (savedHashB64.isNullOrEmpty() || savedSaltB64.isNullOrEmpty()) {
            return true // No PIN set
        }
        return try {
            val saltBytes = Base64.decode(savedSaltB64, Base64.NO_WRAP)
            val savedHash = Base64.decode(savedHashB64, Base64.NO_WRAP)
            val candidateHash = hashPin(inputPin, saltBytes)
            MessageDigest.isEqual(savedHash, candidateHash)
        } catch (_: Exception) {
            false
        }
    }

    private fun setPinInternal(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hashPin(pin, salt)
        prefs.edit()
            .putString(KEY_APP_LOCK_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_APP_LOCK_PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .remove(KEY_APP_LOCK_PIN)
            .apply()
    }

    fun setPin(pin: String) {
        setPinInternal(pin)
        isAppLockEnabled = true
    }

    fun disableAppLock() {
        isAppLockEnabled = false
        prefs.edit()
            .remove(KEY_APP_LOCK_PIN)
            .remove(KEY_APP_LOCK_PIN_HASH)
            .remove(KEY_APP_LOCK_PIN_SALT)
            .apply()
    }
}
