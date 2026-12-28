package dev.mimir.control.data.local

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Base64
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom

sealed interface PinVerifyResult {
    data object Success : PinVerifyResult
    data class Invalid(val failedAttempts: Int, val lockoutSeconds: Long) : PinVerifyResult
    data class LockedOut(val remainingSeconds: Long) : PinVerifyResult
}

/**
 * Android Keystore-backed encrypted storage for sensitive user-supplied secrets:
 * SSH private key, optional SSH key passphrase, trusted host-key fingerprints,
 * OpenAI-compatible API keys, and optional local App Lock PIN hash + lockout state.
 *
 * Migration decision note: AndroidX deprecated EncryptedSharedPreferences in 1.1.0,
 * recommending custom Tink + DataStore wrappers. Mimir keeps 1.1.0 because it provides
 * hardware-backed MasterKey AES-256-GCM wrapping across API 26-37 without custom crypto glue.
 */
@Suppress("DEPRECATION")
class SecureVault(context: Context) {

    private val prefs: SharedPreferences = createEncryptedPrefs(context.applicationContext)

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            return context.getSharedPreferences("mimir_robolectric_test_vault", Context.MODE_PRIVATE)
        }
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            "mimir_secure_vault",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun saveSshPrivateKey(keyBytes: ByteArray, label: String, passphrase: String?) {
        val encoded = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
        prefs.edit {
            putString(KEY_SSH_PRIVATE, encoded)
            putString(KEY_SSH_LABEL, label)
            if (passphrase.isNullOrEmpty()) {
                remove(KEY_SSH_PASSPHRASE)
            } else {
                putString(KEY_SSH_PASSPHRASE, passphrase)
            }
        }
    }

    fun getSshPrivateKeyBytes(): ByteArray? {
        val raw = prefs.getString(KEY_SSH_PRIVATE, null) ?: return null
        return runCatching { Base64.decode(raw, Base64.NO_WRAP) }.getOrNull()
    }

    fun getSshKeyLabel(): String? = prefs.getString(KEY_SSH_LABEL, null)

    fun getSshPassphrase(): String? = prefs.getString(KEY_SSH_PASSPHRASE, null)

    fun hasSshKey(): Boolean = !prefs.getString(KEY_SSH_PRIVATE, null).isNullOrBlank()

    fun clearSshKey() {
        prefs.edit {
            remove(KEY_SSH_PRIVATE)
            remove(KEY_SSH_LABEL)
            remove(KEY_SSH_PASSPHRASE)
        }
    }

    fun saveTrustedHostFingerprint(hostPortKey: String, fingerprint: String) {
        prefs.edit { putString("$PREFIX_HOST_FP$hostPortKey", fingerprint) }
    }

    fun getTrustedHostFingerprint(hostPortKey: String): String? =
        prefs.getString("$PREFIX_HOST_FP$hostPortKey", null)

    fun clearTrustedHostFingerprint(hostPortKey: String) {
        prefs.edit { remove("$PREFIX_HOST_FP$hostPortKey") }
    }

    fun saveApiKey(aiId: String, apiKey: String) {
        if (apiKey.isBlank()) {
            prefs.edit { remove("$PREFIX_API_KEY$aiId") }
        } else {
            prefs.edit { putString("$PREFIX_API_KEY$aiId", apiKey.trim()) }
        }
    }

    fun getApiKey(aiId: String): String? = prefs.getString("$PREFIX_API_KEY$aiId", null)

    fun hasApiKey(aiId: String): Boolean = !getApiKey(aiId).isNullOrBlank()

    fun getStoredApiKeyAiIds(): Set<String> {
        return prefs.all.keys
            .filter { it.startsWith(PREFIX_API_KEY) }
            .map { it.removePrefix(PREFIX_API_KEY) }
            .toSet()
    }

    fun setAppLockPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hashPin(pin, salt)
        prefs.edit {
            putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            putString(KEY_PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            putInt(KEY_PIN_FAILED_COUNT, 0)
            putLong(KEY_PIN_LOCK_UNTIL, 0L)
        }
    }

    fun getPinLockoutRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        val until = prefs.getLong(KEY_PIN_LOCK_UNTIL, 0L)
        return if (until > nowMs) ((until - nowMs + 999L) / 1000L) else 0L
    }

    fun verifyAppLockPinWithBackoff(
        pin: String,
        nowMs: Long = System.currentTimeMillis()
    ): PinVerifyResult {
        val rem = getPinLockoutRemainingSeconds(nowMs)
        if (rem > 0L) {
            return PinVerifyResult.LockedOut(rem)
        }
        val saltB64 = prefs.getString(KEY_PIN_SALT, null) ?: return PinVerifyResult.Invalid(0, 0L)
        val hashB64 = prefs.getString(KEY_PIN_HASH, null) ?: return PinVerifyResult.Invalid(0, 0L)
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val expected = Base64.decode(hashB64, Base64.NO_WRAP)
        val actual = hashPin(pin, salt)
        if (MessageDigest.isEqual(expected, actual)) {
            resetPinLockout()
            return PinVerifyResult.Success
        }
        val attempts = prefs.getInt(KEY_PIN_FAILED_COUNT, 0) + 1
        val lockoutSec = when {
            attempts >= 7 -> 600L
            attempts >= 5 -> 120L
            attempts >= 3 -> 30L
            else -> 0L
        }
        val until = if (lockoutSec > 0L) nowMs + lockoutSec * 1000L else 0L
        prefs.edit {
            putInt(KEY_PIN_FAILED_COUNT, attempts)
            putLong(KEY_PIN_LOCK_UNTIL, until)
        }
        return PinVerifyResult.Invalid(attempts, lockoutSec)
    }

    fun verifyAppLockPin(pin: String): Boolean {
        return verifyAppLockPinWithBackoff(pin) == PinVerifyResult.Success
    }

    fun resetPinLockout() {
        prefs.edit {
            putInt(KEY_PIN_FAILED_COUNT, 0)
            putLong(KEY_PIN_LOCK_UNTIL, 0L)
        }
    }

    fun hasAppLockPin(): Boolean =
        !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun clearAppLockPin() {
        prefs.edit {
            remove(KEY_PIN_SALT)
            remove(KEY_PIN_HASH)
            remove(KEY_PIN_FAILED_COUNT)
            remove(KEY_PIN_LOCK_UNTIL)
        }
    }

    private fun hashPin(pin: String, salt: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update(pin.toByteArray(Charsets.UTF_8))
        var digest = md.digest()
        repeat(5000) {
            md.reset()
            md.update(digest)
            md.update(salt)
            digest = md.digest()
        }
        return digest
    }

    companion object {
        private const val KEY_SSH_PRIVATE = "ssh_private_key_b64"
        private const val KEY_SSH_LABEL = "ssh_private_key_label"
        private const val KEY_SSH_PASSPHRASE = "ssh_private_key_passphrase"
        private const val PREFIX_HOST_FP = "host_fp_"
        private const val PREFIX_API_KEY = "api_key_"
        private const val KEY_PIN_SALT = "app_lock_pin_salt"
        private const val KEY_PIN_HASH = "app_lock_pin_hash"
        private const val KEY_PIN_FAILED_COUNT = "app_lock_pin_failed_count"
        private const val KEY_PIN_LOCK_UNTIL = "app_lock_pin_lock_until"
    }
}
