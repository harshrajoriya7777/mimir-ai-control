package dev.mimir.control.ssh

import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair

sealed interface KeyValidationResult {
    data object ValidUnencrypted : KeyValidationResult
    data object NeedsPassphrase : KeyValidationResult
    data object ValidDecrypted : KeyValidationResult
    data object WrongPassphrase : KeyValidationResult
    data class Invalid(val reason: String) : KeyValidationResult
}

object SshKeyValidator {

    fun validate(keyBytes: ByteArray, passphrase: String? = null): KeyValidationResult {
        if (keyBytes.isEmpty()) {
            return KeyValidationResult.Invalid("Selected file is empty.")
        }
        if (keyBytes.size > 65_536) {
            return KeyValidationResult.Invalid("File is larger than 64 KB and does not look like an SSH private key.")
        }
        val textPreview = keyBytes.decodeToString()
        if (!textPreview.contains("PRIVATE KEY")) {
            return KeyValidationResult.Invalid("Not a valid PEM or OpenSSH private key file.")
        }

        SshManager.configureJschEd25519()
        val jsch = JSch()
        val kp = runCatching { KeyPair.load(jsch, keyBytes, null) }
            .getOrElse { err ->
                return KeyValidationResult.Invalid(err.message ?: "Could not parse private key.")
            }

        return try {
            if (!kp.isEncrypted) {
                KeyValidationResult.ValidUnencrypted
            } else if (passphrase == null) {
                KeyValidationResult.NeedsPassphrase
            } else {
                val ok = runCatching {
                    kp.decrypt(passphrase.toByteArray(Charsets.UTF_8))
                }.getOrDefault(false)
                if (ok) KeyValidationResult.ValidDecrypted else KeyValidationResult.WrongPassphrase
            }
        } finally {
            kp.dispose()
        }
    }
}
