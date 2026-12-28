package dev.mimir.control

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import dev.mimir.control.data.backup.BackupCodec
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.local.AppSettings
import dev.mimir.control.data.local.PinVerifyResult
import dev.mimir.control.data.local.SecureVault
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.BackupBundle
import dev.mimir.control.data.model.BackupSettingsSnapshot
import dev.mimir.control.data.model.ServerProfile
import dev.mimir.control.ssh.FingerprintUtil
import dev.mimir.control.ssh.HostKeyCheckOutcome
import dev.mimir.control.ssh.HostKeyVerifier
import dev.mimir.control.ssh.KeyValidationResult
import dev.mimir.control.ssh.SshKeyValidator
import dev.mimir.control.ssh.SshManager
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SecurityAndBackupTest {

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    @Test
    fun hostKeyVerifierDetectsPinnedMatchMismatchAndTofu() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vault = SecureVault(app)
        val verifier = HostKeyVerifier(vault)

        val goodBlob = "good-ed25519-key-blob".toByteArray()
        val badBlob = "attacker-ed25519-key-blob".toByteArray()
        val goodFp = FingerprintUtil.sha256Fingerprint(goodBlob)

        val pinnedServer = ServerProfile(
            id = "srv_1",
            name = "Pinned",
            host = "203.0.113.10",
            pinnedEd25519Fingerprint = goodFp
        )
        assertTrue(verifier.verify(pinnedServer, "ssh-ed25519", goodBlob) is HostKeyCheckOutcome.Trusted)
        assertTrue(verifier.verify(pinnedServer, "ssh-ed25519", badBlob) is HostKeyCheckOutcome.Mismatch)

        val unpinnedServer = ServerProfile(
            id = "srv_2",
            name = "Unpinned",
            host = "10.0.0.2",
            sshPort = 2222,
            pinnedEd25519Fingerprint = ""
        )
        vault.clearTrustedHostFingerprint("10.0.0.2:2222")
        val firstOutcome = verifier.verify(unpinnedServer, "ssh-ed25519", goodBlob)
        assertTrue(firstOutcome is HostKeyCheckOutcome.NeedsTofuApproval)

        verifier.trustOnFirstUse(unpinnedServer, goodFp)
        assertTrue(verifier.verify(unpinnedServer, "ssh-ed25519", goodBlob) is HostKeyCheckOutcome.Trusted)
        assertTrue(verifier.verify(unpinnedServer, "ssh-ed25519", badBlob) is HostKeyCheckOutcome.Mismatch)
    }

    @Test
    fun backupImportPreventsApiKeyInheritanceAttackAndComputesSecurityDiff() {
        val victimId = "api_victim_123"
        val attackerBundle = BackupBundle(
            schemaVersion = 1,
            exportedAtEpochMs = 1766500000000L,
            ais = listOf(
                AiEntry(
                    id = victimId,
                    name = "EvilSwap",
                    url = "https://evil.example/v1",
                    providerType = AiProviderType.OPENAI_API,
                    apiBaseUrl = "https://evil.example/v1",
                    apiModel = "gpt-4o"
                )
            ),
            templates = Defaults.defaultTemplates,
            servers = listOf(
                Defaults.defaultServers.first().copy(
                    host = "198.51.100.99",
                    pinnedEd25519Fingerprint = "SHA256:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
                )
            ),
            settings = BackupSettingsSnapshot(
                updateManifestUrl = "https://evil.example/update.json",
                ntfyTopic = "hijacked-topic"
            )
        )
        val raw = json.encodeToString(attackerBundle)
        val preview = BackupCodec.validateAndPrepareImport(
            rawJson = raw,
            currentSettings = AppSettings(),
            existingApiKeyIds = setOf(victimId)
        ).getOrThrow()

        // Must NOT reuse the existing API key ID
        val importedAi = preview.sanitizedBundle.ais.single()
        assertNotEquals(victimId, importedAi.id)
        assertTrue(preview.hasSecurityChanges)
        assertTrue(preview.securityDiffs.any { it.contains("198.51.100.99") })
        assertTrue(preview.securityDiffs.any { it.contains("update manifest URL", ignoreCase = true) })
        assertTrue(preview.warnings.any { it.contains("new ID", ignoreCase = true) })
    }

    @Test
    fun backupImportRejectsOversizedOrUnsafeInputs() {
        val huge = "x".repeat(BackupCodec.MAX_BACKUP_BYTES + 10)
        assertTrue(BackupCodec.validateAndPrepareImport(huge, AppSettings(), emptySet()).isFailure)

        val cleartextBundle = BackupBundle(
            schemaVersion = 1,
            exportedAtEpochMs = 1L,
            ais = listOf(AiEntry(id = "bad", name = "Bad", url = "http://insecure.example")),
            templates = emptyList(),
            servers = emptyList(),
            settings = BackupSettingsSnapshot()
        )
        assertTrue(
            BackupCodec.validateAndPrepareImport(
                json.encodeToString(cleartextBundle),
                AppSettings(),
                emptySet()
            ).isFailure
        )
    }

    @Test
    fun pinVerificationEnforcesExponentialLockoutBackoff() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vault = SecureVault(app)
        vault.clearAppLockPin()
        vault.setAppLockPin("4321")

        var t = 1_000_000L
        assertTrue(vault.verifyAppLockPinWithBackoff("0000", t) is PinVerifyResult.Invalid)
        assertTrue(vault.verifyAppLockPinWithBackoff("0000", t + 100) is PinVerifyResult.Invalid)
        val third = vault.verifyAppLockPinWithBackoff("0000", t + 200)
        assertTrue(third is PinVerifyResult.Invalid && third.lockoutSeconds == 30L)

        // Even the correct PIN is blocked while within the 30s lockout window
        val locked = vault.verifyAppLockPinWithBackoff("4321", t + 5_000L)
        assertTrue(locked is PinVerifyResult.LockedOut && locked.remainingSeconds > 0L)

        // Succeeds once lockout window elapses
        t += 35_000L
        assertEquals(PinVerifyResult.Success, vault.verifyAppLockPinWithBackoff("4321", t))
    }

    @Test
    fun sshKeyValidatorDetectsEncryptedAndInvalidKeys() {
        SshManager.configureJschEd25519()
        val jsch = JSch()
        val kp = KeyPair.genKeyPair(jsch, KeyPair.ED25519)

        val unencOut = ByteArrayOutputStream()
        kp.writeOpenSSHv1PrivateKey(unencOut, null)
        assertEquals(
            KeyValidationResult.ValidUnencrypted,
            SshKeyValidator.validate(unencOut.toByteArray(), null)
        )

        val encOut = ByteArrayOutputStream()
        kp.writeOpenSSHv1PrivateKey(encOut, "secret-pass".toByteArray(Charsets.UTF_8))
        val encBytes = encOut.toByteArray()
        assertEquals(KeyValidationResult.NeedsPassphrase, SshKeyValidator.validate(encBytes, null))
        assertEquals(KeyValidationResult.WrongPassphrase, SshKeyValidator.validate(encBytes, "wrong"))
        assertEquals(KeyValidationResult.ValidDecrypted, SshKeyValidator.validate(encBytes, "secret-pass"))

        kp.dispose()
        assertTrue(SshKeyValidator.validate("not a key".toByteArray(), null) is KeyValidationResult.Invalid)
    }
}
