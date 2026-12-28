package dev.mimir.control.ssh

import dev.mimir.control.data.local.SecureVault
import dev.mimir.control.data.model.HostKeyVerificationRequest
import dev.mimir.control.data.model.ServerProfile
import java.security.MessageDigest
import java.util.Base64

class HostKeyMismatchException(
    val host: String,
    val expectedFingerprint: String,
    val actualFingerprint: String
) : SecurityException(
    "HOST KEY MISMATCH for $host! Expected $expectedFingerprint but received $actualFingerprint. Connection blocked."
)

class HostKeyRejectedException(
    val host: String,
    val fingerprint: String
) : SecurityException("Host key $fingerprint for $host was not trusted by user.")

object FingerprintUtil {
    fun sha256Fingerprint(publicKeyBlob: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKeyBlob)
        val encoded = Base64.getEncoder().withoutPadding().encodeToString(digest)
        return "SHA256:$encoded"
    }

    fun normalize(fp: String): String = fp.trim()
}

sealed interface HostKeyCheckOutcome {
    data object Trusted : HostKeyCheckOutcome
    data class NeedsTofuApproval(val request: HostKeyVerificationRequest) : HostKeyCheckOutcome
    data class Mismatch(val expected: String, val actual: String) : HostKeyCheckOutcome
}

class HostKeyVerifier(private val vault: SecureVault) {

    fun verify(
        server: ServerProfile,
        algorithm: String,
        publicKeyBlob: ByteArray
    ): HostKeyCheckOutcome {
        val actual = FingerprintUtil.sha256Fingerprint(publicKeyBlob)
        val hostPortKey = "${server.host}:${server.sshPort}"
        val pinned = server.pinnedEd25519Fingerprint.trim().takeIf { it.isNotEmpty() }
        val vaultTrusted = vault.getTrustedHostFingerprint(hostPortKey)?.trim()

        val expected = pinned ?: vaultTrusted
        if (expected != null) {
            return if (FingerprintUtil.normalize(expected) == FingerprintUtil.normalize(actual)) {
                HostKeyCheckOutcome.Trusted
            } else {
                HostKeyCheckOutcome.Mismatch(expected = expected, actual = actual)
            }
        }

        return HostKeyCheckOutcome.NeedsTofuApproval(
            HostKeyVerificationRequest(
                serverId = server.id,
                serverName = server.name,
                host = server.host,
                port = server.sshPort,
                algorithm = algorithm,
                sha256Fingerprint = actual,
                expectedFingerprint = null,
                isMismatchWarning = false
            )
        )
    }

    fun trustOnFirstUse(server: ServerProfile, fingerprint: String) {
        val hostPortKey = "${server.host}:${server.sshPort}"
        vault.saveTrustedHostFingerprint(hostPortKey, FingerprintUtil.normalize(fingerprint))
    }
}
