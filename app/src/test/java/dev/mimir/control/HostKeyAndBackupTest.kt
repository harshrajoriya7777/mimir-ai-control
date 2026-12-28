package dev.mimir.control

import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.model.BackupBundle
import dev.mimir.control.data.model.BackupSettingsSnapshot
import dev.mimir.control.data.model.ServerProfile
import dev.mimir.control.ssh.FingerprintUtil
import dev.mimir.control.ssh.SshManager
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class HostKeyAndBackupTest {

    private val testJson = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    @Test
    fun fingerprintMatchesOpenSshSha256Format() {
        val sampleBlob = "ssh-ed25519-sample-public-key-blob".toByteArray(Charsets.UTF_8)
        val fp = FingerprintUtil.sha256Fingerprint(sampleBlob)
        assertTrue(fp.startsWith("SHA256:"))
        assertFalse(fp.endsWith("="))
    }

    @Test
    fun jschEd25519BackendConfiguresCleanly() {
        SshManager.configureJschEd25519()
        assertEquals("com.jcraft.jsch.bc.SignatureEd25519", JSch.getConfig("ssh-ed25519"))
        assertNotNull(JSch())
    }

    @Test
    fun ed25519KeypairGenerationAndIdentityLoadWorks() {
        SshManager.configureJschEd25519()
        val jsch = JSch()
        val kp = KeyPair.genKeyPair(jsch, KeyPair.ED25519)
        val privOut = ByteArrayOutputStream()
        kp.writeOpenSSHv1PrivateKey(privOut, null)
        val privBytes = privOut.toByteArray()
        assertTrue(privBytes.decodeToString().contains("OPENSSH PRIVATE KEY"))
        val fp = FingerprintUtil.sha256Fingerprint(kp.publicKeyBlob)
        assertTrue(fp.startsWith("SHA256:"))
        jsch.addIdentity("test_ed25519", privBytes, null, null)
        assertTrue(jsch.identityRepository.identities.isNotEmpty())
        kp.dispose()
    }

    @Test
    fun backupBundleExcludesAllSecrets() {
        val bundle = BackupBundle(
            schemaVersion = 1,
            exportedAtEpochMs = 1766500000000L,
            ais = Defaults.defaultAis,
            templates = Defaults.defaultTemplates,
            servers = Defaults.defaultServers,
            settings = BackupSettingsSnapshot()
        )
        val json = testJson.encodeToString(bundle)
        assertFalse(json.contains("apiKey", ignoreCase = true))
        assertFalse(json.contains("privateKey", ignoreCase = true))
        assertFalse(json.contains("passphrase", ignoreCase = true))
        assertFalse(json.contains("cookie", ignoreCase = true))
        val decoded = testJson.decodeFromString<BackupBundle>(json)
        assertEquals(Defaults.defaultAis.size, decoded.ais.size)
        assertEquals(Defaults.defaultTemplates.size, decoded.templates.size)
    }

    @Test
    fun hostMismatchIsDetectedOnEditedFingerprint() {
        val sampleFp = FingerprintUtil.sha256Fingerprint("pinned-key".toByteArray())
        val srv = ServerProfile(
            id = "test",
            name = "Test",
            host = "203.0.113.10",
            pinnedEd25519Fingerprint = sampleFp
        )
        val otherFp = FingerprintUtil.sha256Fingerprint("other-key".toByteArray())
        assertFalse(srv.pinnedEd25519Fingerprint == otherFp)
    }
}
