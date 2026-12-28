package dev.mimir.control.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
enum class AiCategory(val label: String) {
    CHAT("Chat"),
    CODING("Coding"),
    RESEARCH("Research"),
    IMAGE("Image"),
    VOICE("Voice"),
    AGENT("Agent"),
    CUSTOM("Custom")
}

@Serializable
enum class OpenInMode(val label: String) {
    WEBVIEW("In-app WebView"),
    CUSTOM_TAB("Chrome Custom Tab"),
    EXTERNAL_BROWSER("External Browser"),
    TELEGRAM_APP("Telegram App")
}

@Serializable
enum class AiProviderType {
    WEB,
    OPENAI_API
}

@Entity(tableName = "ai_entries")
@Serializable
data class AiEntry(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val category: AiCategory = AiCategory.CHAT,
    val colorHex: String = "#3358E6",
    val iconKey: String = "M",
    val openInMode: OpenInMode = OpenInMode.WEBVIEW,
    val providerType: AiProviderType = AiProviderType.WEB,
    val apiBaseUrl: String = "",
    val apiModel: String = "",
    val isEnabled: Boolean = true,
    val isCatalogueItem: Boolean = false,
    val sortOrder: Int = 0,
    val subtitle: String = "",
    val loginNote: String = "",
    val accountLabel: String = "",
    val isolatedProfile: Boolean = false
)

@Entity(tableName = "prompt_templates")
@Serializable
data class PromptTemplate(
    @PrimaryKey val id: String,
    val title: String,
    val content: String,
    val category: String = "General",
    val isDefault: Boolean = false,
    val sortOrder: Int = 0
)

@Entity(tableName = "chat_messages")
@Serializable
data class ChatMessage(
    @PrimaryKey val id: String,
    val aiId: String,
    val role: String, // "user" | "assistant" | "error"
    val content: String,
    val timestampMillis: Long
)

@Serializable
data class ServerProfile(
    val id: String,
    val name: String,
    val host: String,
    val sshPort: Int = 22,
    val username: String = "ubuntu",
    val pinnedEd25519Fingerprint: String = "",
    val tailscaleHost: String = "",
    val description: String = "",
    val isHermes: Boolean = false,
    val backupScheduleNote: String = ""
)

@Serializable
data class LifeOsService(
    val id: String,
    val name: String,
    val subtitle: String,
    val remotePort: Int,
    val path: String = "/",
    val loginUsernameHint: String = "",
    val isVisible: Boolean = true,
    val sortOrder: Int = 0
)

enum class ConnectionPathPreference(val label: String) {
    AUTO("Auto (Tailscale if active, else SSH tunnel)"),
    TAILSCALE("Tailscale"),
    SSH_TUNNEL("Built-in SSH Tunnel")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light (Default)"),
    DARK("Dark")
}

enum class AccentPalette(val label: String, val startHex: String, val endHex: String, val highlightHex: String) {
    AMBER("Warm Copper & Amber", "#C2410C", "#B45309", "#EA580C"),
    ELECTRIC_VIOLET("Electric Blue & Violet", "#3358E6", "#5E3AD9", "#4D7CFE"),
    EMERALD("Emerald Pine", "#047857", "#0F766E", "#10B981"),
    ROSE("Crimson Rose", "#BE123C", "#9F1239", "#FB7185"),
    CYAN("Ocean Cyan", "#0369A1", "#0E7490", "#38BDF8")
}

@Serializable
data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val signingCertSha256: String = "",
    val notes: String = ""
)

@Serializable
data class BackupSettingsSnapshot(
    val themeMode: String = ThemeMode.LIGHT.name,
    val accentPalette: String = AccentPalette.AMBER.name,
    val preferredPath: String = ConnectionPathPreference.AUTO.name,
    val remindTailscale: Boolean = true,
    val showVaultwarden: Boolean = false,
    val ntfyTopic: String = "",
    val updateManifestUrl: String = ""
)

@Serializable
data class BackupBundle(
    val schemaVersion: Int = 1,
    val exportedAtEpochMs: Long,
    val ais: List<AiEntry>,
    val templates: List<PromptTemplate>,
    val servers: List<ServerProfile>,
    val settings: BackupSettingsSnapshot
)

enum class TunnelState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ERROR
}

enum class ActivePath {
    NONE,
    TAILSCALE,
    SSH_TUNNEL
}

data class ServiceHealthStatus(
    val serviceId: String,
    val isReachable: Boolean? = null,
    val latencyMs: Long? = null,
    val metricText: String = "—",
    val detail: String = "Connect to check",
    val checkedAtEpochMs: Long = 0L
)

data class ServerStatusState(
    val serverId: String,
    val isReachable: Boolean? = null,
    val latencyMs: Long? = null,
    val pathUsed: ActivePath = ActivePath.NONE,
    val detail: String = "Connect to check",
    val hermesGatewayActive: Boolean? = null,
    val hermesTelegramPendingNote: String = "Telegram pairing & provider check pending",
    val checkedAtEpochMs: Long = 0L
)

@Serializable
enum class MimirTaskStatus {
    RUNNING_API,
    AWAITING_RETURN,
    COMPLETED,
    FAILED
}

@Serializable
data class MimirTaskRun(
    val id: String,
    val taskPrompt: String,
    val targetAiId: String,
    val targetAiName: String,
    val isApiAuto: Boolean,
    val startedAtMs: Long,
    val completedAtMs: Long? = null,
    val status: MimirTaskStatus,
    val outputText: String = "",
    val errorMessage: String? = null,
    val speakOutput: Boolean = false
)

data class HostKeyVerificationRequest(
    val serverId: String,
    val serverName: String,
    val host: String,
    val port: Int,
    val algorithm: String,
    val sha256Fingerprint: String,
    val expectedFingerprint: String?,
    val isMismatchWarning: Boolean
)

sealed interface PendingLaunchAction {
    data class OpenAi(val aiId: String) : PendingLaunchAction
    data class OpenLifeOs(val serviceId: String?) : PendingLaunchAction
    data object OpenAskAll : PendingLaunchAction
}
