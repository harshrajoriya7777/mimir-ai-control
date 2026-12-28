package dev.mimir.control.data.backup

import dev.mimir.control.data.local.AppSettings
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.BackupBundle
import dev.mimir.control.data.model.BackupSettingsSnapshot
import dev.mimir.control.data.model.PromptTemplate
import dev.mimir.control.data.model.ServerProfile
import kotlinx.serialization.json.Json
import java.util.UUID

data class BackupImportPreview(
    val sanitizedBundle: BackupBundle,
    val securityDiffs: List<String>,
    val warnings: List<String>,
    val aiCount: Int,
    val templateCount: Int
) {
    val hasSecurityChanges: Boolean get() = securityDiffs.isNotEmpty()
}

object BackupCodec {
    const val MAX_BACKUP_BYTES = 1_048_576 // 1 MB safety limit
    private val hostRegex = Regex("^[A-Za-z0-9][A-Za-z0-9.-]{0,252}$")
    private val fpRegex = Regex("^SHA256:[A-Za-z0-9+/=]{40,52}$")
    private val topicRegex = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val usernameRegex = Regex("^[a-z_][a-z0-9_-]{0,31}$")

    private val json = Json { ignoreUnknownKeys = true }

    fun validateAndPrepareImport(
        rawJson: String,
        currentSettings: AppSettings,
        existingApiKeyIds: Set<String>
    ): Result<BackupImportPreview> {
        if (rawJson.isBlank()) {
            return Result.failure(IllegalArgumentException("Backup file is empty."))
        }
        if (rawJson.toByteArray(Charsets.UTF_8).size > MAX_BACKUP_BYTES) {
            return Result.failure(IllegalArgumentException("Backup file exceeds 1 MB limit."))
        }

        val bundle = runCatching { json.decodeFromString<BackupBundle>(rawJson) }
            .getOrElse { return Result.failure(IllegalArgumentException("Invalid JSON backup format: ${it.message}")) }

        if (bundle.schemaVersion != 1) {
            return Result.failure(IllegalArgumentException("Unsupported backup schemaVersion: ${bundle.schemaVersion}"))
        }

        val warnings = mutableListOf<String>()
        val sanitizedAis = mutableListOf<AiEntry>()
        val seenIds = mutableSetOf<String>()

        for (ai in bundle.ais) {
            if (ai.name.isBlank() || ai.name.length > 64) {
                return Result.failure(IllegalArgumentException("Invalid AI name in backup."))
            }
            if (ai.providerType == AiProviderType.WEB) {
                val u = ai.url.trim()
                if (!u.startsWith("https://")) {
                    return Result.failure(IllegalArgumentException("Web AI '${ai.name}' must use an https:// URL."))
                }
            } else {
                val base = ai.apiBaseUrl.trim()
                if (!base.startsWith("https://") || ai.apiModel.isBlank()) {
                    return Result.failure(IllegalArgumentException("API AI '${ai.name}' must have an https:// base URL and model."))
                }
            }

            // SECURITY FIX 1.1: Never allow an imported API AI to reuse an ID that already holds an API key
            // in SecureVault (prevents endpoint-swap key exfiltration). Assign a fresh ID when needed.
            var safeId = ai.id.trim().ifEmpty { "imp_${UUID.randomUUID().toString().take(8)}" }
            if (ai.providerType == AiProviderType.OPENAI_API && (safeId in existingApiKeyIds || safeId in seenIds)) {
                safeId = "imp_${UUID.randomUUID().toString().take(8)}"
                warnings += "API AI '${ai.name}' was assigned a new ID; re-enter its API key manually."
            } else if (ai.providerType == AiProviderType.OPENAI_API) {
                warnings += "API AI '${ai.name}' does not include an API key; enter it in Settings."
            }
            if (safeId in seenIds) {
                safeId = "imp_${UUID.randomUUID().toString().take(8)}"
            }
            seenIds += safeId

            sanitizedAis += ai.copy(
                id = safeId,
                name = ai.name.trim(),
                url = ai.url.trim(),
                apiBaseUrl = ai.apiBaseUrl.trim(),
                apiModel = ai.apiModel.trim()
            )
        }

        val sanitizedTemplates = bundle.templates.filter {
            it.title.isNotBlank() && it.content.isNotBlank()
        }

        val sanitizedServers = mutableListOf<ServerProfile>()
        for (srv in bundle.servers) {
            val h = srv.host.trim()
            val u = srv.username.trim()
            val ts = srv.tailscaleHost.trim()
            val fp = srv.pinnedEd25519Fingerprint.trim()
            if (!hostRegex.matches(h)) {
                return Result.failure(IllegalArgumentException("Invalid server host '$h' in backup."))
            }
            if (srv.sshPort !in 1..65535) {
                return Result.failure(IllegalArgumentException("Invalid SSH port ${srv.sshPort} for '${srv.name}'."))
            }
            if (!usernameRegex.matches(u)) {
                return Result.failure(IllegalArgumentException("Invalid SSH username '$u' for '${srv.name}'."))
            }
            if (ts.isNotEmpty() && !hostRegex.matches(ts)) {
                return Result.failure(IllegalArgumentException("Invalid Tailscale host '$ts' for '${srv.name}'."))
            }
            if (fp.isNotEmpty() && !fpRegex.matches(fp)) {
                return Result.failure(IllegalArgumentException("Invalid SHA256 fingerprint '$fp' for '${srv.name}'."))
            }
            sanitizedServers += srv.copy(
                host = h,
                username = u,
                tailscaleHost = ts,
                pinnedEd25519Fingerprint = fp
            )
        }

        val updUrl = bundle.settings.updateManifestUrl.trim()
        if (updUrl.isNotEmpty() && !updUrl.startsWith("https://")) {
            return Result.failure(IllegalArgumentException("Backup updateManifestUrl must be blank or https://."))
        }
        val ntfyTopic = bundle.settings.ntfyTopic.trim()
        if (ntfyTopic.isNotEmpty() && !topicRegex.matches(ntfyTopic)) {
            return Result.failure(IllegalArgumentException("Invalid ntfy topic '$ntfyTopic' in backup."))
        }

        // Compute explicit security diff against current settings
        val diffs = mutableListOf<String>()
        val existingById = currentSettings.servers.associateBy { it.id }
        for (srv in sanitizedServers) {
            val old = existingById[srv.id]
            if (old == null) {
                diffs += "Add server '${srv.name}': ${srv.username}@${srv.host}:${srv.sshPort} (FP: ${srv.pinnedEd25519Fingerprint.ifEmpty { "TOFU" }})"
            } else {
                if (old.host != srv.host || old.sshPort != srv.sshPort || old.username != srv.username) {
                    diffs += "Change server '${srv.name}' endpoint: ${old.username}@${old.host}:${old.sshPort} -> ${srv.username}@${srv.host}:${srv.sshPort}"
                }
                if (old.pinnedEd25519Fingerprint != srv.pinnedEd25519Fingerprint) {
                    diffs += "Change '${srv.name}' pinned host key: '${old.pinnedEd25519Fingerprint}' -> '${srv.pinnedEd25519Fingerprint}'"
                }
                if (old.tailscaleHost != srv.tailscaleHost) {
                    diffs += "Change '${srv.name}' Tailscale host: '${old.tailscaleHost}' -> '${srv.tailscaleHost}'"
                }
            }
        }
        if (updUrl != currentSettings.updateManifestUrl) {
            diffs += "Change update manifest URL: '${currentSettings.updateManifestUrl.ifEmpty { "(none)" }}' -> '${updUrl.ifEmpty { "(none)" }}'"
        }
        if (ntfyTopic != currentSettings.ntfyTopic) {
            diffs += "Change ntfy topic: '${currentSettings.ntfyTopic.ifEmpty { "(none)" }}' -> '${ntfyTopic.ifEmpty { "(none)" }}'"
        }

        val cleanBundle = BackupBundle(
            schemaVersion = 1,
            exportedAtEpochMs = bundle.exportedAtEpochMs,
            ais = sanitizedAis,
            templates = sanitizedTemplates,
            servers = sanitizedServers,
            settings = BackupSettingsSnapshot(
                themeMode = bundle.settings.themeMode,
                accentPalette = bundle.settings.accentPalette,
                preferredPath = bundle.settings.preferredPath,
                remindTailscale = bundle.settings.remindTailscale,
                showVaultwarden = bundle.settings.showVaultwarden,
                ntfyTopic = ntfyTopic,
                updateManifestUrl = updUrl
            )
        )

        return Result.success(
            BackupImportPreview(
                sanitizedBundle = cleanBundle,
                securityDiffs = diffs,
                warnings = warnings,
                aiCount = sanitizedAis.size,
                templateCount = sanitizedTemplates.size
            )
        )
    }
}
