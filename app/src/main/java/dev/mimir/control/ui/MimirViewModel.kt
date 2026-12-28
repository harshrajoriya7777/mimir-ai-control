package dev.mimir.control.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.mimir.control.BuildConfig
import dev.mimir.control.MimirApplication
import dev.mimir.control.data.backup.BackupCodec
import dev.mimir.control.data.backup.BackupImportPreview
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.local.AppSettings
import dev.mimir.control.data.model.AccentPalette
import dev.mimir.control.data.model.ActivePath
import dev.mimir.control.data.model.AiCategory
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.BackupBundle
import dev.mimir.control.data.model.BackupSettingsSnapshot
import dev.mimir.control.data.model.ChatMessage
import dev.mimir.control.data.model.ConnectionPathPreference
import dev.mimir.control.data.model.LifeOsService
import dev.mimir.control.data.model.MimirTaskRun
import dev.mimir.control.data.model.MimirTaskStatus
import dev.mimir.control.data.model.OpenInMode
import dev.mimir.control.data.model.PendingLaunchAction
import dev.mimir.control.data.model.PromptTemplate
import dev.mimir.control.data.model.ServerProfile
import dev.mimir.control.data.model.ServerStatusState
import dev.mimir.control.data.model.ServiceHealthStatus
import dev.mimir.control.data.model.ThemeMode
import dev.mimir.control.data.model.TunnelState
import dev.mimir.control.data.model.UpdateManifest
import dev.mimir.control.network.HermesStatusParser
import dev.mimir.control.network.NtfySubscriptionService
import dev.mimir.control.ssh.AllowListedCommand
import dev.mimir.control.ssh.SshCommandResult
import dev.mimir.control.ssh.SshTunnelService
import dev.mimir.control.ssh.TailscaleDetector
import dev.mimir.control.ssh.TailscaleState
import dev.mimir.control.voice.MimirVoiceSpeaker
import dev.mimir.control.voice.VoiceCommandRouter
import dev.mimir.control.widget.MimirWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URLEncoder
import java.util.UUID

enum class MainDestination {
    HOME,
    AI_CHAT,
    ADD_AI,
    SETTINGS,
    LIFE_OS,
    SERVER_CONTROL,
    NTFY
}

enum class AppLockGateState {
    CHECKING,
    LOCKED,
    UNLOCKED
}

class MimirViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MimirApplication
    private val db = app.database
    private val settingsStore = app.settingsStore
    val secureVault = app.secureVault
    val sshManager = app.sshManager
    private val networkClients = app.networkClients

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    val settings: StateFlow<AppSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val allAis: StateFlow<List<AiEntry>> = db.aiDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, Defaults.defaultAis + Defaults.catalogueAis)

    val templates: StateFlow<List<PromptTemplate>> = db.templateDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, Defaults.defaultTemplates)

    val tunnelSnapshot = sshManager.tunnelSnapshot
    val pendingHostKeyPrompt = sshManager.pendingHostKeyPrompt

    private val _isOnline = MutableStateFlow(checkNetworkOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _currentTab = MutableStateFlow(MainDestination.HOME)
    val currentTab: StateFlow<MainDestination> = _currentTab.asStateFlow()

    private val _selectedAiId = MutableStateFlow("muse")
    val selectedAiId: StateFlow<String> = _selectedAiId.asStateFlow()

    private val _askAllMode = MutableStateFlow(false)
    val askAllMode: StateFlow<Boolean> = _askAllMode.asStateFlow()

    private val _loadedWebAiIds = MutableStateFlow<Set<String>>(emptySet())
    val loadedWebAiIds: StateFlow<Set<String>> = _loadedWebAiIds.asStateFlow()

    private val _webViewClearNonce = MutableStateFlow(0)
    val webViewClearNonce: StateFlow<Int> = _webViewClearNonce.asStateFlow()

    private val _clearedAiSessionNonce = MutableStateFlow<Pair<String, Int>?>(null)
    val clearedAiSessionNonce: StateFlow<Pair<String, Int>?> = _clearedAiSessionNonce.asStateFlow()

    private val _askAllSelectedAiIds = MutableStateFlow(setOf("muse", "gemini", "chatgpt", "claude"))
    val askAllSelectedAiIds: StateFlow<Set<String>> = _askAllSelectedAiIds.asStateFlow()

    private val _askAllPromptText = MutableStateFlow("")
    val askAllPromptText: StateFlow<String> = _askAllPromptText.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _tailscaleState = MutableStateFlow(
        TailscaleState(
            isAppInstalled = TailscaleDetector.isTailscaleInstalled(app),
            isTailscaleVpnActive = TailscaleDetector.isTailscaleVpnActive(app),
            isTailnetSshReachable = false,
            isDirectLifeOsExposedOnTailnet = false
        )
    )
    val tailscaleState: StateFlow<TailscaleState> = _tailscaleState.asStateFlow()

    private val _tailscaleBannerDismissedThisSession = MutableStateFlow(false)
    val tailscaleBannerDismissed: StateFlow<Boolean> = _tailscaleBannerDismissedThisSession.asStateFlow()

    private val _isRecheckingTailscale = MutableStateFlow(false)
    val isRecheckingTailscale: StateFlow<Boolean> = _isRecheckingTailscale.asStateFlow()

    private var pendingLifeOsServiceToOpen: LifeOsService? = null
    private var tailscaleRecheckJob: Job? = null
    private var periodicHealthJob: Job? = null
    private var launchedTailscaleApp = false

    private val _activeLifeOsService = MutableStateFlow<LifeOsService?>(null)
    val activeLifeOsService: StateFlow<LifeOsService?> = _activeLifeOsService.asStateFlow()

    private val _inAppBrowserUrl = MutableStateFlow<String?>(null)
    val inAppBrowserUrl: StateFlow<String?> = _inAppBrowserUrl.asStateFlow()

    private val tasksFile: File by lazy { File(app.filesDir, "mimir_tasks.json") }
    private val _mimirTasks = MutableStateFlow<List<MimirTaskRun>>(emptyList())
    val mimirTasks: StateFlow<List<MimirTaskRun>> = _mimirTasks.asStateFlow()

    private val _activeMimirTaskId = MutableStateFlow<String?>(null)
    val activeMimirTaskId: StateFlow<String?> = _activeMimirTaskId.asStateFlow()

    private val _showTaskRunner = MutableStateFlow(false)
    val showTaskRunner: StateFlow<Boolean> = _showTaskRunner.asStateFlow()

    private val _taskRunnerDraftPrompt = MutableStateFlow("")
    val taskRunnerDraftPrompt: StateFlow<String> = _taskRunnerDraftPrompt.asStateFlow()

    val voiceSpeaker = MimirVoiceSpeaker(app)
    val isSpeaking: StateFlow<Boolean> = voiceSpeaker.isSpeaking
    val speakingTitle: StateFlow<String?> = voiceSpeaker.speakingTitle
    val lastSpokenText: StateFlow<String?> = voiceSpeaker.lastSpokenText

    private val _showVoiceCommandDialog = MutableStateFlow(false)
    val showVoiceCommandDialog: StateFlow<Boolean> = _showVoiceCommandDialog.asStateFlow()

    private val _voiceRawTranscript = MutableStateFlow("")
    val voiceRawTranscript: StateFlow<String> = _voiceRawTranscript.asStateFlow()

    private val _voiceInstructionText = MutableStateFlow("")
    val voiceInstructionText: StateFlow<String> = _voiceInstructionText.asStateFlow()

    private val _voiceTargetAiId = MutableStateFlow<String?>(null)
    val voiceTargetAiId: StateFlow<String?> = _voiceTargetAiId.asStateFlow()

    private val _voiceMatchedByCommand = MutableStateFlow(false)
    val voiceMatchedByCommand: StateFlow<Boolean> = _voiceMatchedByCommand.asStateFlow()

    private val _latestVoiceTaskId = MutableStateFlow<String?>(null)
    val latestVoiceTaskId: StateFlow<String?> = _latestVoiceTaskId.asStateFlow()

    private val _serverStatuses = MutableStateFlow<Map<String, ServerStatusState>>(
        mapOf(
            "deeptutor_micro" to ServerStatusState("deeptutor_micro"),
            "hermes_server" to ServerStatusState("hermes_server")
        )
    )
    val serverStatuses: StateFlow<Map<String, ServerStatusState>> = _serverStatuses.asStateFlow()

    private val _serviceHealth = MutableStateFlow<Map<String, ServiceHealthStatus>>(emptyMap())
    val serviceHealth: StateFlow<Map<String, ServiceHealthStatus>> = _serviceHealth.asStateFlow()

    private val _lastHealthCheckedEpochMs = MutableStateFlow(0L)
    val lastHealthCheckedEpochMs: StateFlow<Long> = _lastHealthCheckedEpochMs.asStateFlow()

    private val _commandOutput = MutableStateFlow<SshCommandResult?>(null)
    val commandOutput: StateFlow<SshCommandResult?> = _commandOutput.asStateFlow()

    private val _isRunningCommand = MutableStateFlow(false)
    val isRunningCommand: StateFlow<Boolean> = _isRunningCommand.asStateFlow()

    private val _apiTestStatus = MutableStateFlow<String?>(null)
    val apiTestStatus: StateFlow<String?> = _apiTestStatus.asStateFlow()

    private val _isSendingApiChat = MutableStateFlow(false)
    val isSendingApiChat: StateFlow<Boolean> = _isSendingApiChat.asStateFlow()

    private val _ntfyMessages = MutableStateFlow<List<String>>(emptyList())
    val ntfyMessages: StateFlow<List<String>> = _ntfyMessages.asStateFlow()

    private val _ntfyStatus = MutableStateFlow<String?>(null)
    val ntfyStatus: StateFlow<String?> = _ntfyStatus.asStateFlow()

    private val _updateCheckStatus = MutableStateFlow<String?>(null)
    val updateCheckStatus: StateFlow<String?> = _updateCheckStatus.asStateFlow()

    private val _availableUpdate = MutableStateFlow<UpdateManifest?>(null)
    val availableUpdate: StateFlow<UpdateManifest?> = _availableUpdate.asStateFlow()

    // SECURITY FIX 1.3: Start in CHECKING state until DataStore initializes so protected UI never flashes
    private val _lockGateState = MutableStateFlow(AppLockGateState.CHECKING)
    val lockGateState: StateFlow<AppLockGateState> = _lockGateState.asStateFlow()

    private val _isServerAreaUnlocked = MutableStateFlow(false)
    val isServerAreaUnlocked: StateFlow<Boolean> = _isServerAreaUnlocked.asStateFlow()

    private val _pendingLaunchAction = MutableStateFlow<PendingLaunchAction?>(null)
    private var lastBackgroundTimestampMs: Long = 0L

    init {
        registerConnectivityListener()
        viewModelScope.launch(Dispatchers.IO) {
            val s = settingsStore.settingsFlow.first()
            _lockGateState.value = if (s.appLockEnabled) {
                AppLockGateState.LOCKED
            } else {
                AppLockGateState.UNLOCKED
            }
            if (!s.appLockEnabled) {
                drainPendingLaunchAction()
            }
            refreshTailscaleState()
            if (_isOnline.value && (_tailscaleState.value.isTailscaleVpnActive || secureVault.hasSshKey())) {
                refreshAllHealth()
            }
            if (s.ntfyNotificationsEnabled && s.ntfyTopic.isNotBlank()) {
                NtfySubscriptionService.start(app)
            }
            loadPersistedTasks()
            startPeriodicHealthRefresh()
        }

        // Auto-open pending Life OS service as soon as SSH tunnel transitions to CONNECTED
        viewModelScope.launch {
            tunnelSnapshot.collect { snap ->
                if (snap.state == TunnelState.CONNECTED) {
                    val pending = pendingLifeOsServiceToOpen
                    if (pending != null) {
                        pendingLifeOsServiceToOpen = null
                        _activeLifeOsService.value = pending
                    }
                    refreshAllHealth()
                }
            }
        }
    }

    private fun startPeriodicHealthRefresh() {
        periodicHealthJob?.cancel()
        periodicHealthJob = viewModelScope.launch {
            while (isActive) {
                delay(5 * 60 * 1000L)
                if (_lockGateState.value == AppLockGateState.UNLOCKED &&
                    _isOnline.value &&
                    (tunnelSnapshot.value.state == TunnelState.CONNECTED || _tailscaleState.value.isTailscaleVpnActive)
                ) {
                    refreshAllHealth()
                }
            }
        }
    }

    private fun checkNetworkOnline(): Boolean {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val isCaptivePortal = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
        return hasInternet && isValidated && !isCaptivePortal
    }

    private fun registerConnectivityListener() {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _isOnline.value = checkNetworkOnline()
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    _isOnline.value = checkNetworkOnline()
                }

                override fun onLost(network: Network) {
                    _isOnline.value = checkNetworkOnline()
                }
            })
        }
    }

    fun recheckConnectivity() {
        _isOnline.value = checkNetworkOnline()
    }

    fun onAppBackgrounded() {
        lastBackgroundTimestampMs = System.currentTimeMillis()
    }

    fun onAppResumed() {
        recheckConnectivity()
        val s = settings.value
        if (s.appLockEnabled && lastBackgroundTimestampMs > 0L) {
            val elapsedSec = (System.currentTimeMillis() - lastBackgroundTimestampMs) / 1000L
            if (elapsedSec >= s.autoLockTimeoutSeconds) {
                _lockGateState.value = AppLockGateState.LOCKED
                _isServerAreaUnlocked.value = false
            }
        }
        viewModelScope.launch {
            refreshTailscaleState()
            if (launchedTailscaleApp) {
                launchedTailscaleApp = false
                startTailscaleResumePolling()
            }
        }
    }

    fun unlockApp() {
        secureVault.resetPinLockout()
        _lockGateState.value = AppLockGateState.UNLOCKED
        drainPendingLaunchAction()
    }

    fun unlockServerArea() {
        secureVault.resetPinLockout()
        _isServerAreaUnlocked.value = true
        val pending = pendingLifeOsServiceToOpen
        if (pending != null) {
            openLifeOsService(pending)
        }
    }

    fun queueOrExecuteLaunchAction(action: PendingLaunchAction, context: Context) {
        if (_lockGateState.value != AppLockGateState.UNLOCKED) {
            _pendingLaunchAction.value = action
            return
        }
        executeLaunchAction(action, context)
    }

    private fun drainPendingLaunchAction() {
        val action = _pendingLaunchAction.value ?: return
        _pendingLaunchAction.value = null
        executeLaunchAction(action, app)
    }

    private fun executeLaunchAction(action: PendingLaunchAction, context: Context) {
        when (action) {
            is PendingLaunchAction.OpenAi -> {
                val ai = allAis.value.firstOrNull { it.id == action.aiId }
                if (ai != null) {
                    _askAllMode.value = false
                    _selectedAiId.value = ai.id
                    _currentTab.value = MainDestination.AI_CHAT
                    // FIX 4.7: Shortcuts for Gemini / Hermes open the actual Custom Tab or Telegram app directly
                    if (ai.openInMode != OpenInMode.WEBVIEW && context !== app) {
                        openExternalOrCustomTab(context, ai)
                    } else if (ai.openInMode == OpenInMode.TELEGRAM_APP || ai.openInMode == OpenInMode.CUSTOM_TAB) {
                        openExternalOrCustomTab(app, ai)
                    }
                }
            }
            is PendingLaunchAction.OpenLifeOs -> {
                val s = settings.value
                // FIX 1.2: Never open hidden Vaultwarden via external intent
                val svc = Defaults.defaultLifeOsServices.firstOrNull {
                    it.id == action.serviceId && (it.isVisible || s.showVaultwarden)
                }
                if (svc != null) {
                    openLifeOsService(svc)
                } else {
                    _currentTab.value = MainDestination.LIFE_OS
                }
            }
            is PendingLaunchAction.OpenAskAll -> {
                _askAllMode.value = true
                _currentTab.value = MainDestination.AI_CHAT
            }
        }
    }

    fun navigate(dest: MainDestination) {
        if (dest != MainDestination.LIFE_OS) {
            _activeLifeOsService.value = null
        }
        _inAppBrowserUrl.value = null
        _currentTab.value = dest
    }

    fun openInAppBrowser(url: String) {
        val clean = url.trim()
        if (clean == "mimir://home" || clean.startsWith("http://") || clean.startsWith("https://")) {
            _inAppBrowserUrl.value = clean
        }
    }

    fun openManualBrowser() {
        openInAppBrowser("mimir://home")
    }

    fun closeInAppBrowser() {
        _inAppBrowserUrl.value = null
    }

    fun setAskAllMode(enabled: Boolean) {
        _askAllMode.value = enabled
    }

    fun selectAiAndOpen(aiId: String) {
        _askAllMode.value = false
        _selectedAiId.value = aiId
        _currentTab.value = MainDestination.AI_CHAT
    }

    fun markWebAiLoaded(aiId: String) {
        _loadedWebAiIds.value = _loadedWebAiIds.value + aiId
    }

    fun clearAllWebViewData() {
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().removeSessionCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                val store = ProfileStore.getInstance()
                store.allProfileNames.forEach { name ->
                    runCatching {
                        val profile = store.getProfile(name)
                        profile?.cookieManager?.removeAllCookies(null)
                        profile?.cookieManager?.flush()
                        profile?.webStorage?.deleteAllData()
                        if (name != "Default") {
                            store.deleteProfile(name)
                        }
                    }
                }
            }
        }
        _loadedWebAiIds.value = emptySet()
        _webViewClearNonce.value += 1
    }

    fun clearSingleAiSession(ai: AiEntry) {
        runCatching {
            if (ai.isolatedProfile && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                val profileName = webViewProfileName(ai)
                val store = ProfileStore.getInstance()
                store.getProfile(profileName)?.let { profile ->
                    profile.cookieManager.removeAllCookies(null)
                    profile.cookieManager.removeSessionCookies(null)
                    profile.cookieManager.flush()
                    profile.webStorage.deleteAllData()
                }
            } else {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().removeSessionCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            }
        }
        _loadedWebAiIds.value = _loadedWebAiIds.value - ai.id
        val nextCount = (_clearedAiSessionNonce.value?.second ?: 0) + 1
        _clearedAiSessionNonce.value = ai.id to nextCount
    }

    companion object {
        fun webViewProfileName(ai: AiEntry): String =
            if (ai.isolatedProfile) "mimir_profile_${ai.id}" else "Default"
    }

    fun updateSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun updateAskAllPrompt(text: String) {
        _askAllPromptText.value = text
    }

    fun toggleAskAllAi(aiId: String) {
        val current = _askAllSelectedAiIds.value
        _askAllSelectedAiIds.value = if (aiId in current) current - aiId else current + aiId
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun openExternalOrCustomTab(context: Context, ai: AiEntry, promptToCopy: String? = null) {
        if (!promptToCopy.isNullOrBlank()) {
            copyToClipboard("Mimir Prompt", promptToCopy)
        }
        when (ai.openInMode) {
            OpenInMode.TELEGRAM_APP -> openTelegramBot(context, ai.url)
            OpenInMode.CUSTOM_TAB -> openCustomTab(context, ai.url)
            OpenInMode.EXTERNAL_BROWSER -> openExternalBrowser(context, ai.url)
            OpenInMode.WEBVIEW -> {
                _askAllMode.value = false
                _selectedAiId.value = ai.id
                _currentTab.value = MainDestination.AI_CHAT
            }
        }
    }

    fun openCustomTab(context: Context, url: String) {
        // Keep all page/citation/AI web opens fast inside Mimir's built-in browser instead of redirecting to Chrome
        openInAppBrowser(url)
    }

    fun openExternalBrowser(context: Context, url: String) {
        openInAppBrowser(url)
    }

    fun openSystemBrowser(context: Context, url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, url.toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "No browser found for $url", Toast.LENGTH_SHORT).show()
        }
    }

    fun openTelegramBot(context: Context, fallbackUrl: String = Defaults.HERMES_BOT_URL) {
        val configuredUrl = allAis.value.firstOrNull { it.id == "hermes" }?.url?.takeIf { it.isNotBlank() }
            ?: fallbackUrl
        val tMeHandle = Regex("""https?://t\.me/([A-Za-z0-9_]+)""", RegexOption.IGNORE_CASE)
            .find(configuredUrl)
            ?.groupValues
            ?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
        if (tMeHandle != null) {
            val tgUri = "tg://resolve?domain=$tMeHandle".toUri()
            val tgIntent = Intent(Intent.ACTION_VIEW, tgUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tgIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(tgIntent)
                return
            }
        } else {
            val launchIntent = context.packageManager.getLaunchIntentForPackage("org.telegram.messenger")
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (launchIntent != null) {
                context.startActivity(launchIntent)
                return
            }
        }
        openCustomTab(context, configuredUrl)
    }

    fun openTermiusFallback(context: Context, server: ServerProfile) {
        val sshUri = "ssh://${server.username}@${server.host}:${server.sshPort}".toUri()
        val intent = Intent(Intent.ACTION_VIEW, sshUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
        } else {
            copyToClipboard(
                "SSH Command",
                "ssh -p ${server.sshPort} ${server.username}@${server.host}"
            )
            Toast.makeText(
                context,
                "No external SSH app found. SSH command copied to clipboard.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun observeChatMessages(aiId: String): Flow<List<ChatMessage>> = db.chatDao().observeMessages(aiId)

    fun sendApiChatMessage(ai: AiEntry, prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _isSendingApiChat.value = true
            val now = System.currentTimeMillis()
            val userMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                aiId = ai.id,
                role = "user",
                content = trimmed,
                timestampMillis = now
            )
            db.chatDao().insert(userMsg)
            val apiKey = secureVault.getApiKey(ai.id).orEmpty()
            if (apiKey.isBlank()) {
                db.chatDao().insert(
                    ChatMessage(
                        id = UUID.randomUUID().toString(),
                        aiId = ai.id,
                        role = "error",
                        content = "API key missing for ${ai.name}. Add it in Settings > Manage AIs.",
                        timestampMillis = System.currentTimeMillis()
                    )
                )
                _isSendingApiChat.value = false
                return@launch
            }
            val history = db.chatDao().observeMessages(ai.id).first()
            val result = networkClients.sendOpenAiChat(
                baseUrl = ai.apiBaseUrl,
                model = ai.apiModel,
                apiKey = apiKey,
                history = history.dropLast(1),
                userPrompt = trimmed
            )
            result.onSuccess { reply ->
                db.chatDao().insert(
                    ChatMessage(
                        id = UUID.randomUUID().toString(),
                        aiId = ai.id,
                        role = "assistant",
                        content = reply,
                        timestampMillis = System.currentTimeMillis()
                    )
                )
            }.onFailure { err ->
                db.chatDao().insert(
                    ChatMessage(
                        id = UUID.randomUUID().toString(),
                        aiId = ai.id,
                        role = "error",
                        content = err.message ?: "Request failed",
                        timestampMillis = System.currentTimeMillis()
                    )
                )
            }
            _isSendingApiChat.value = false
        }
    }

    /**
     * FIX 4.1: Sends prompt to all selected API AIs directly in parallel,
     * and returns the list of Web/CustomTab/Telegram AIs for clipboard + one-tap queue launch.
     */
    fun sendAskAll(
        targets: List<AiEntry>,
        prompt: String
    ): Pair<Int, List<AiEntry>> {
        val clean = prompt.trim()
        val apiTargets = targets.filter { it.providerType == AiProviderType.OPENAI_API }
        val webTargets = targets.filter { it.providerType == AiProviderType.WEB }

        if (apiTargets.isNotEmpty()) {
            viewModelScope.launch {
                apiTargets.map { ai ->
                    async { sendApiChatMessage(ai, clean) }
                }.awaitAll()
            }
        }
        if (webTargets.isNotEmpty()) {
            copyToClipboard("Mimir Prompt", clean)
        }
        return apiTargets.size to webTargets
    }

    private fun loadPersistedTasks() {
        runCatching {
            if (tasksFile.exists()) {
                val parsed = json.decodeFromString<List<MimirTaskRun>>(tasksFile.readText())
                _mimirTasks.value = parsed.take(30)
            }
        }
    }

    private fun persistTasks(list: List<MimirTaskRun>) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                tasksFile.writeText(json.encodeToString(list.take(30)))
            }
        }
    }

    private fun upsertTaskRun(task: MimirTaskRun) {
        val next = (listOf(task) + _mimirTasks.value.filter { it.id != task.id })
            .sortedByDescending { it.startedAtMs }
            .take(30)
        _mimirTasks.value = next
        persistTasks(next)
    }

    fun openTaskRunner(prefillPrompt: String? = null) {
        if (prefillPrompt != null) {
            _taskRunnerDraftPrompt.value = prefillPrompt
        }
        _showTaskRunner.value = true
    }

    fun closeTaskRunner() {
        _showTaskRunner.value = false
    }

    fun updateTaskDraftPrompt(text: String) {
        _taskRunnerDraftPrompt.value = text
    }

    fun readClipboardText(): String {
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.getItemAt(0)?.coerceToText(app)?.toString()?.trim().orEmpty()
    }

    /**
     * Dispatches a Mimir task through any connected AI (API auto-capture or Web AI assisted capture)
     * and brings the AI response back into Mimir's Task Runner output history.
     */
    fun openVoiceCommandDialog() {
        val enabled = allAis.value.filter { it.isEnabled }.sortedBy { it.sortOrder }
        if (_voiceTargetAiId.value == null || enabled.none { it.id == _voiceTargetAiId.value }) {
            val preferred = enabled.firstOrNull { it.id == _selectedAiId.value }
                ?: enabled.firstOrNull { it.providerType == AiProviderType.OPENAI_API && secureVault.hasApiKey(it.id) }
                ?: enabled.firstOrNull()
            _voiceTargetAiId.value = preferred?.id
        }
        _showVoiceCommandDialog.value = true
    }

    fun closeVoiceCommandDialog() {
        _showVoiceCommandDialog.value = false
    }

    fun applyVoiceTranscript(transcript: String) {
        val enabled = allAis.value.filter { it.isEnabled }.sortedBy { it.sortOrder }
        val fallback = enabled.firstOrNull { it.id == _voiceTargetAiId.value }
            ?: enabled.firstOrNull { it.id == _selectedAiId.value }
            ?: enabled.firstOrNull()
        val parsed = VoiceCommandRouter.route(transcript, enabled, fallback)
        _voiceRawTranscript.value = parsed.rawTranscript
        _voiceInstructionText.value = parsed.instruction
        _voiceMatchedByCommand.value = parsed.matchedByCommand
        _voiceTargetAiId.value = parsed.targetAi?.id ?: fallback?.id
    }

    fun selectVoiceTargetAi(ai: AiEntry) {
        _voiceTargetAiId.value = ai.id
    }

    fun updateVoiceInstructionText(text: String) {
        _voiceInstructionText.value = text
    }

    fun speakText(title: String, rawText: String) {
        voiceSpeaker.speak(title, rawText)
    }

    fun stopSpeaking() {
        voiceSpeaker.stop()
    }

    fun replayLastSpoken() {
        voiceSpeaker.replay()
    }

    /**
     * Dispatches spoken instruction strictly to the single commanded AI (no extra local thinking or modification)
     * and speaks the AI's reply aloud via Android TextToSpeech once received.
     */
    fun dispatchVoiceCommand(
        ai: AiEntry,
        instruction: String,
        context: Context,
        speakResponse: Boolean = true
    ): String? {
        val clean = instruction.trim()
        if (clean.isEmpty()) return null
        _voiceTargetAiId.value = ai.id
        _voiceInstructionText.value = clean
        val keepDialogOpen = ai.providerType == AiProviderType.OPENAI_API
        if (!keepDialogOpen) {
            _showVoiceCommandDialog.value = false
        }
        val taskId = startMimirTask(
            ai = ai,
            prompt = clean,
            context = context,
            useWebSearchFallback = false,
            speakOutput = speakResponse,
            openRunnerOnApi = !keepDialogOpen
        )
        _latestVoiceTaskId.value = taskId
        return taskId
    }

    fun startMimirTask(
        ai: AiEntry?,
        prompt: String,
        context: Context,
        useWebSearchFallback: Boolean = false,
        speakOutput: Boolean = false,
        openRunnerOnApi: Boolean = true
    ): String? {
        val clean = prompt.trim()
        if (clean.isEmpty()) return null

        val taskId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        _taskRunnerDraftPrompt.value = clean

        if (useWebSearchFallback || ai == null) {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val task = MimirTaskRun(
                id = taskId,
                taskPrompt = clean,
                targetAiId = "mimir_web_search",
                targetAiName = "Web Search (Browser)",
                isApiAuto = false,
                startedAtMs = now,
                status = MimirTaskStatus.AWAITING_RETURN,
                speakOutput = speakOutput
            )
            upsertTaskRun(task)
            _activeMimirTaskId.value = taskId
            _showTaskRunner.value = false
            openInAppBrowser("https://www.google.com/search?q=$encoded")
            Toast.makeText(
                context,
                "Search opened. Copy or select any result and tap Return Output to Mimir.",
                Toast.LENGTH_LONG
            ).show()
            return taskId
        }

        val displayAiName = if (ai.accountLabel.isNotBlank()) "${ai.name} (${ai.accountLabel})" else ai.name
        if (ai.providerType == AiProviderType.OPENAI_API) {
            val initialTask = MimirTaskRun(
                id = taskId,
                taskPrompt = clean,
                targetAiId = ai.id,
                targetAiName = displayAiName,
                isApiAuto = true,
                startedAtMs = now,
                status = MimirTaskStatus.RUNNING_API,
                speakOutput = speakOutput
            )
            upsertTaskRun(initialTask)
            _activeMimirTaskId.value = null
            if (openRunnerOnApi) {
                _showTaskRunner.value = true
            }

            viewModelScope.launch {
                val apiKey = secureVault.getApiKey(ai.id).orEmpty()
                if (apiKey.isBlank()) {
                    val errText = "API key missing for $displayAiName. Add it in Settings > Manage AIs."
                    upsertTaskRun(
                        initialTask.copy(
                            status = MimirTaskStatus.FAILED,
                            completedAtMs = System.currentTimeMillis(),
                            errorMessage = errText
                        )
                    )
                    if (speakOutput) {
                        voiceSpeaker.speak("$displayAiName error", errText)
                    }
                    return@launch
                }
                val result = networkClients.sendOpenAiChat(
                    baseUrl = ai.apiBaseUrl,
                    model = ai.apiModel,
                    apiKey = apiKey,
                    history = emptyList(),
                    userPrompt = clean
                )
                result.onSuccess { reply ->
                    upsertTaskRun(
                        initialTask.copy(
                            status = MimirTaskStatus.COMPLETED,
                            completedAtMs = System.currentTimeMillis(),
                            outputText = reply
                        )
                    )
                    val assistantMsg = ChatMessage(
                        id = UUID.randomUUID().toString(),
                        aiId = ai.id,
                        role = "assistant",
                        content = reply,
                        timestampMillis = System.currentTimeMillis()
                    )
                    val userMsg = ChatMessage(
                        id = UUID.randomUUID().toString(),
                        aiId = ai.id,
                        role = "user",
                        content = clean,
                        timestampMillis = now
                    )
                    db.chatDao().insert(userMsg)
                    db.chatDao().insert(assistantMsg)
                    if (speakOutput) {
                        voiceSpeaker.speak("$displayAiName says", reply)
                    }
                }.onFailure { err ->
                    val errMsg = err.message ?: "AI request failed"
                    upsertTaskRun(
                        initialTask.copy(
                            status = MimirTaskStatus.FAILED,
                            completedAtMs = System.currentTimeMillis(),
                            errorMessage = errMsg
                        )
                    )
                    if (speakOutput) {
                        voiceSpeaker.speak("$displayAiName error", errMsg)
                    }
                }
            }
            return taskId
        }

        // Connected Web AI / Telegram flow: open AI with prompt ready and show one-tap Return Output bar
        val task = MimirTaskRun(
            id = taskId,
            taskPrompt = clean,
            targetAiId = ai.id,
            targetAiName = displayAiName,
            isApiAuto = false,
            startedAtMs = now,
            status = MimirTaskStatus.AWAITING_RETURN,
            speakOutput = speakOutput
        )
        upsertTaskRun(task)
        _activeMimirTaskId.value = taskId
        _showTaskRunner.value = false
        copyToClipboard("Mimir Task", clean)

        if (ai.url.contains("perplexity.ai", ignoreCase = true)) {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            openInAppBrowser("https://www.perplexity.ai/search?q=$encoded")
        } else if (ai.openInMode == OpenInMode.WEBVIEW) {
            selectAiAndOpen(ai.id)
        } else {
            openExternalOrCustomTab(context, ai)
        }
        Toast.makeText(
            context,
            "Prompt copied for $displayAiName. Tap 'Return Output' after the AI responds.",
            Toast.LENGTH_LONG
        ).show()
        return taskId
    }

    fun completeActiveTaskWithOutput(rawOutput: String, customTaskId: String? = null) {
        val clean = rawOutput.trim()
        if (clean.isEmpty()) return
        val targetId = customTaskId ?: _activeMimirTaskId.value ?: return
        val existing = _mimirTasks.value.firstOrNull { it.id == targetId } ?: return
        upsertTaskRun(
            existing.copy(
                status = MimirTaskStatus.COMPLETED,
                completedAtMs = System.currentTimeMillis(),
                outputText = clean,
                errorMessage = null
            )
        )
        if (_activeMimirTaskId.value == targetId) {
            _activeMimirTaskId.value = null
        }
        _inAppBrowserUrl.value = null
        _showTaskRunner.value = true
        if (existing.speakOutput) {
            voiceSpeaker.speak("${existing.targetAiName} says", clean)
        }
    }

    fun dismissActiveTaskBanner() {
        _activeMimirTaskId.value = null
    }

    fun deleteTaskRun(taskId: String) {
        val next = _mimirTasks.value.filterNot { it.id == taskId }
        _mimirTasks.value = next
        if (_activeMimirTaskId.value == taskId) {
            _activeMimirTaskId.value = null
        }
        persistTasks(next)
    }

    fun clearTaskHistory() {
        _mimirTasks.value = emptyList()
        _activeMimirTaskId.value = null
        persistTasks(emptyList())
    }

    fun clearApiChat(aiId: String) {
        viewModelScope.launch { db.chatDao().clearForAi(aiId) }
    }

    fun testApiConnection(baseUrl: String, model: String, apiKey: String) {
        viewModelScope.launch {
            _apiTestStatus.value = "Testing HTTPS connection..."
            val res = networkClients.testOpenAiCompatibleConnection(baseUrl, model, apiKey)
            _apiTestStatus.value = res.fold(
                onSuccess = { it },
                onFailure = { "Error: ${it.message}" }
            )
        }
    }

    fun clearApiTestStatus() {
        _apiTestStatus.value = null
    }

    fun addCustomAi(
        name: String,
        url: String,
        category: AiCategory,
        colorHex: String,
        iconKey: String,
        openInMode: OpenInMode,
        providerType: AiProviderType,
        apiBaseUrl: String,
        apiModel: String,
        apiKey: String,
        accountLabel: String = "",
        isolatedProfile: Boolean = true
    ) {
        viewModelScope.launch {
            val id = "custom_${UUID.randomUUID().toString().take(8)}"
            val existingMax = allAis.value.maxOfOrNull { it.sortOrder } ?: 0
            val cleanIcon = iconKey.trim().ifEmpty { name.trim().take(2).uppercase().ifEmpty { "AI" } }
            val cleanLabel = accountLabel.trim()
            val entry = AiEntry(
                id = id,
                name = name.trim(),
                url = url.trim(),
                category = category,
                colorHex = colorHex,
                iconKey = cleanIcon,
                openInMode = openInMode,
                providerType = providerType,
                apiBaseUrl = apiBaseUrl.trim(),
                apiModel = apiModel.trim(),
                isEnabled = true,
                isCatalogueItem = false,
                sortOrder = existingMax + 1,
                subtitle = when {
                    providerType == AiProviderType.OPENAI_API -> "$apiModel (API)"
                    cleanLabel.isNotBlank() -> "$cleanLabel account"
                    else -> category.label
                },
                accountLabel = cleanLabel,
                isolatedProfile = isolatedProfile && providerType == AiProviderType.WEB
            )
            db.aiDao().upsert(entry)
            if (providerType == AiProviderType.OPENAI_API && apiKey.isNotBlank()) {
                secureVault.saveApiKey(id, apiKey)
            }
        }
    }

    fun duplicateAiAccount(
        source: AiEntry,
        accountLabel: String,
        customUrl: String? = null,
        openMode: OpenInMode = OpenInMode.WEBVIEW,
        selectImmediately: Boolean = true
    ) {
        viewModelScope.launch {
            val cleanLabel = accountLabel.trim().ifEmpty { "Account 2" }
            val newId = "acct_${UUID.randomUUID().toString().take(8)}"
            val existingMax = allAis.value.maxOfOrNull { it.sortOrder } ?: 0
            val resolvedUrl = customUrl?.trim()?.takeIf { it.startsWith("https://") } ?: source.url
            val cloned = source.copy(
                id = newId,
                url = resolvedUrl,
                openInMode = openMode,
                isEnabled = true,
                isCatalogueItem = false,
                sortOrder = existingMax + 1,
                subtitle = "$cleanLabel account",
                accountLabel = cleanLabel,
                isolatedProfile = source.providerType == AiProviderType.WEB && openMode == OpenInMode.WEBVIEW
            )
            db.aiDao().upsert(cloned)
            if (selectImmediately) {
                _askAllMode.value = false
                _selectedAiId.value = newId
                _currentTab.value = MainDestination.AI_CHAT
            }
        }
    }

    fun updateAi(entry: AiEntry, newApiKey: String? = null) {
        viewModelScope.launch {
            db.aiDao().upsert(entry)
            if (newApiKey != null && entry.providerType == AiProviderType.OPENAI_API) {
                secureVault.saveApiKey(entry.id, newApiKey)
            }
        }
    }

    fun toggleAiEnabled(ai: AiEntry, enabled: Boolean) {
        viewModelScope.launch {
            db.aiDao().upsert(ai.copy(isEnabled = enabled))
        }
    }

    /**
     * FIX 4.4: Reorder strictly within the visible/enabled list so hidden catalogue items
     * never swap silently with visible AIs.
     */
    fun moveVisibleAiOrder(ai: AiEntry, direction: Int) {
        viewModelScope.launch {
            val allSorted = allAis.value.sortedBy { it.sortOrder }
            val visible = allSorted.filter { it.isEnabled }.toMutableList()
            val hidden = allSorted.filter { !it.isEnabled }
            val idx = visible.indexOfFirst { it.id == ai.id }
            val targetIdx = idx + direction
            if (idx in visible.indices && targetIdx in visible.indices) {
                val moved = visible.removeAt(idx)
                visible.add(targetIdx, moved)
                val reindexedVisible = visible.mapIndexed { i, item -> item.copy(sortOrder = i) }
                val reindexedHidden = hidden.mapIndexed { i, item -> item.copy(sortOrder = reindexedVisible.size + i) }
                db.aiDao().upsertAll(reindexedVisible + reindexedHidden)
            }
        }
    }

    fun deleteAi(aiId: String) {
        viewModelScope.launch {
            db.aiDao().deleteById(aiId)
            secureVault.saveApiKey(aiId, "")
        }
    }

    fun restoreDefaultAis() {
        viewModelScope.launch {
            val existingIds = db.aiDao().getAll().map { it.id }.toSet()
            val missingDefaults = (Defaults.defaultAis + Defaults.catalogueAis)
                .filter { it.id !in existingIds }
            val updatedCore = Defaults.defaultAis.map { it.copy(isEnabled = true) }
            db.aiDao().upsertAll(updatedCore + missingDefaults)
        }
    }

    fun saveTemplate(template: PromptTemplate) {
        viewModelScope.launch { db.templateDao().upsert(template) }
    }

    fun deleteTemplate(id: String) {
        viewModelScope.launch { db.templateDao().deleteById(id) }
    }

    fun resetDefaultTemplates() {
        viewModelScope.launch { db.templateDao().upsertAll(Defaults.defaultTemplates) }
    }

    // Tailscale + SSH Tunnel lifecycle
    suspend fun refreshTailscaleState() {
        val lifeOsServer = settings.value.servers.firstOrNull { !it.isHermes } ?: Defaults.defaultServers.first()
        _tailscaleState.value = TailscaleDetector.inspectState(app, lifeOsServer.tailscaleHost)
    }

    fun launchTailscaleForConnect(context: Context, pendingService: LifeOsService? = null) {
        pendingLifeOsServiceToOpen = pendingService
        launchedTailscaleApp = true
        val intent = TailscaleDetector.openTailscaleAppIntent(context)
        if (intent != null) {
            context.startActivity(intent)
        } else {
            context.startActivity(TailscaleDetector.installTailscaleIntent())
        }
    }

    fun launchInstallTailscale(context: Context) {
        context.startActivity(TailscaleDetector.installTailscaleIntent())
    }

    fun dismissTailscaleBannerForSession() {
        _tailscaleBannerDismissedThisSession.value = true
    }

    private fun startTailscaleResumePolling() {
        tailscaleRecheckJob?.cancel()
        tailscaleRecheckJob = viewModelScope.launch {
            _isRecheckingTailscale.value = true
            repeat(15) {
                refreshTailscaleState()
                val st = _tailscaleState.value
                if (st.isTailscaleVpnActive && (st.isDirectLifeOsExposedOnTailnet || st.isTailnetSshReachable)) {
                    _isRecheckingTailscale.value = false
                    if (!st.isDirectLifeOsExposedOnTailnet && st.isTailnetSshReachable && secureVault.hasSshKey()) {
                        // Ports on server are localhost-bound, so route SSH tunnel over Tailscale automatically
                        startSshTunnel(forceReconnect = false)
                    } else {
                        refreshAllHealth()
                        pendingLifeOsServiceToOpen?.let { svc ->
                            pendingLifeOsServiceToOpen = null
                            _activeLifeOsService.value = svc
                        }
                    }
                    return@launch
                }
                delay(2_000L)
            }
            _isRecheckingTailscale.value = false
        }
    }

    fun startSshTunnel(forceReconnect: Boolean = false) {
        // FIX 1.2: Respect server lock when starting tunnel if locked
        if (settings.value.serverLockEnabled && !_isServerAreaUnlocked.value) {
            _currentTab.value = MainDestination.SERVER_CONTROL
            return
        }
        SshTunnelService.startTunnel(app, forceReconnect)
    }

    fun stopSshTunnel() {
        SshTunnelService.stopTunnel(app)
    }

    fun resolveServiceUrl(service: LifeOsService): String? {
        val pref = settings.value.preferredPath
        val tunnelUrl = sshManager.getLocalUrlForService(service)
        val ts = _tailscaleState.value
        val lifeOsServer = settings.value.servers.firstOrNull { !it.isHermes } ?: Defaults.defaultServers.first()
        val tsUrl = if (ts.isTailscaleVpnActive &&
            ts.isDirectLifeOsExposedOnTailnet &&
            lifeOsServer.tailscaleHost.isNotBlank()
        ) {
            val path = if (service.path.startsWith("/")) service.path else "/${service.path}"
            "http://${lifeOsServer.tailscaleHost}:${service.remotePort}$path"
        } else {
            null
        }
        return when (pref) {
            ConnectionPathPreference.SSH_TUNNEL -> tunnelUrl
            ConnectionPathPreference.TAILSCALE -> tsUrl ?: tunnelUrl
            ConnectionPathPreference.AUTO -> tsUrl ?: tunnelUrl
        }
    }

    fun activePathForLifeOs(): ActivePath {
        val pref = settings.value.preferredPath
        val ts = _tailscaleState.value
        val tsDirectReady = ts.isTailscaleVpnActive && ts.isDirectLifeOsExposedOnTailnet
        val sshReady = tunnelSnapshot.value.state == TunnelState.CONNECTED
        return when (pref) {
            ConnectionPathPreference.TAILSCALE -> when {
                tsDirectReady -> ActivePath.TAILSCALE
                sshReady -> ActivePath.SSH_TUNNEL
                else -> ActivePath.NONE
            }
            ConnectionPathPreference.SSH_TUNNEL -> if (sshReady) ActivePath.SSH_TUNNEL else ActivePath.NONE
            ConnectionPathPreference.AUTO -> when {
                tsDirectReady -> ActivePath.TAILSCALE
                sshReady -> ActivePath.SSH_TUNNEL
                else -> ActivePath.NONE
            }
        }
    }

    fun shouldShowTailscaleBanner(): Boolean {
        val s = settings.value
        if (!s.remindTailscale || _tailscaleBannerDismissedThisSession.value) return false
        if (s.preferredPath == ConnectionPathPreference.SSH_TUNNEL) return false
        if (tunnelSnapshot.value.state == TunnelState.CONNECTED) return false
        val ts = _tailscaleState.value
        return !(ts.isTailscaleVpnActive && ts.isDirectLifeOsExposedOnTailnet)
    }

    /**
     * FIX 2.1: Tapping a Life OS service while disconnected triggers connection flow
     * and auto-opens the service once ready.
     */
    fun openLifeOsService(service: LifeOsService) {
        val url = resolveServiceUrl(service)
        if (url != null) {
            _activeLifeOsService.value = service
            _currentTab.value = MainDestination.LIFE_OS
            return
        }
        _activeLifeOsService.value = null
        pendingLifeOsServiceToOpen = service
        if (settings.value.serverLockEnabled && !_isServerAreaUnlocked.value) {
            _currentTab.value = MainDestination.SERVER_CONTROL
            return
        }
        if (secureVault.hasSshKey() && settings.value.preferredPath != ConnectionPathPreference.TAILSCALE) {
            _currentTab.value = MainDestination.LIFE_OS
            startSshTunnel()
        } else if (_tailscaleState.value.isTailscaleVpnActive &&
            _tailscaleState.value.isTailnetSshReachable &&
            secureVault.hasSshKey()
        ) {
            _currentTab.value = MainDestination.LIFE_OS
            startSshTunnel()
        } else {
            _currentTab.value = MainDestination.LIFE_OS
        }
    }

    fun closeActiveLifeOsService() {
        _activeLifeOsService.value = null
    }

    fun refreshAllHealth() {
        viewModelScope.launch {
            refreshTailscaleState()
            val s = settings.value
            val lifeOsServer = s.servers.firstOrNull { !it.isHermes } ?: Defaults.defaultServers.first()
            val hermesServer = s.servers.firstOrNull { it.isHermes } ?: Defaults.defaultServers.last()
            val now = System.currentTimeMillis()

            val activePath = activePathForLifeOs()
            if (activePath != ActivePath.NONE) {
                val results = mutableMapOf<String, ServiceHealthStatus>()
                for (svc in Defaults.defaultLifeOsServices) {
                    if (!svc.isVisible && !s.showVaultwarden) continue
                    val url = resolveServiceUrl(svc)
                    if (url != null) {
                        results[svc.id] = networkClients.probeLifeOsService(svc, url)
                    }
                }
                _serviceHealth.value = results

                // FIX 3.2: DeepTutor Server is online ONLY if DeepTutor or Dashboard itself passed strict probe
                val dtProbe = results["deeptutor"]
                val dashProbe = results["dashboard"]
                val dtOnline = (dtProbe?.isReachable == true) || (dashProbe?.isReachable == true)
                val dtLatency = dtProbe?.latencyMs ?: dashProbe?.latencyMs
                val dtStatus = ServerStatusState(
                    serverId = lifeOsServer.id,
                    isReachable = dtOnline,
                    latencyMs = dtLatency,
                    pathUsed = activePath,
                    detail = if (dtOnline) {
                        val pathLabel = if (activePath == ActivePath.TAILSCALE) "Tailscale" else "SSH Tunnel"
                        "$pathLabel${dtLatency?.let { " • ${it} ms" } ?: ""}"
                    } else {
                        "Tunnel open, DeepTutor/Dashboard probe failed"
                    },
                    checkedAtEpochMs = now
                )
                _serverStatuses.value = _serverStatuses.value + (lifeOsServer.id to dtStatus)
            } else if (lifeOsServer.host.isBlank() && lifeOsServer.tailscaleHost.isBlank()) {
                _serverStatuses.value = _serverStatuses.value + (
                    lifeOsServer.id to ServerStatusState(
                        serverId = lifeOsServer.id,
                        isReachable = null,
                        detail = "Set server host in Server Control",
                        checkedAtEpochMs = now
                    )
                )
            } else if (secureVault.hasSshKey() && _isOnline.value) {
                val hostOverride = if (_tailscaleState.value.isTailscaleVpnActive &&
                    _tailscaleState.value.isTailnetSshReachable
                ) {
                    lifeOsServer.tailscaleHost
                } else {
                    null
                }
                val probe = sshManager.probeServerReachable(lifeOsServer, hostOverride)
                val dtStatus = probe.fold(
                    onSuccess = { (lat, _) ->
                        ServerStatusState(
                            serverId = lifeOsServer.id,
                            isReachable = true,
                            latencyMs = lat,
                            pathUsed = ActivePath.SSH_TUNNEL,
                            detail = "SSH reachable (${lat} ms) • Start tunnel for Life OS",
                            checkedAtEpochMs = now
                        )
                    },
                    onFailure = { err ->
                        ServerStatusState(
                            serverId = lifeOsServer.id,
                            isReachable = false,
                            detail = err.message ?: "Unreachable",
                            checkedAtEpochMs = now
                        )
                    }
                )
                _serverStatuses.value = _serverStatuses.value + (lifeOsServer.id to dtStatus)
            }

            // Hermes server probe using strict HermesStatusParser (FIX 3.1)
            if (hermesServer.host.isBlank() && hermesServer.tailscaleHost.isBlank()) {
                _serverStatuses.value = _serverStatuses.value + (
                    hermesServer.id to ServerStatusState(
                        serverId = hermesServer.id,
                        isReachable = null,
                        detail = "Set server host in Server Control",
                        checkedAtEpochMs = now
                    )
                )
            } else if (secureVault.hasSshKey() && _isOnline.value) {
                val hmHostOverride = if (_tailscaleState.value.isTailscaleVpnActive && hermesServer.tailscaleHost.isNotBlank()) {
                    null // keep public IP unless tailnet confirmed
                } else null
                val hermesProbe = sshManager.probeServerReachable(hermesServer, hmHostOverride)
                val hermesStatus = hermesProbe.fold(
                    onSuccess = { (lat, _) ->
                        val gw = sshManager.executeAllowListedCommand(
                            hermesServer,
                            AllowListedCommand.HERMES_GATEWAY_STATUS
                        )
                        val gwActive = HermesStatusParser.parseGatewayActive(gw.stdout, gw.exitCode)
                        ServerStatusState(
                            serverId = hermesServer.id,
                            isReachable = true,
                            latencyMs = lat,
                            pathUsed = ActivePath.SSH_TUNNEL,
                            detail = if (gwActive) {
                                "Gateway active • ${lat} ms"
                            } else {
                                "Server OK (${lat} ms) • Gateway inactive"
                            },
                            hermesGatewayActive = gwActive,
                            hermesTelegramPendingNote = "Open Hermes in Telegram to test pairing & provider",
                            checkedAtEpochMs = now
                        )
                    },
                    onFailure = { err ->
                        ServerStatusState(
                            serverId = hermesServer.id,
                            isReachable = false,
                            detail = err.message ?: "Unreachable",
                            checkedAtEpochMs = now
                        )
                    }
                )
                _serverStatuses.value = _serverStatuses.value + (hermesServer.id to hermesStatus)
            }

            _lastHealthCheckedEpochMs.value = now

            val dtText = _serverStatuses.value[lifeOsServer.id]?.let {
                val stateWord = when (it.isReachable) {
                    true -> "Online"
                    false -> "Offline"
                    null -> "Connect to check"
                }
                "DeepTutor: $stateWord${it.latencyMs?.let { l -> " (${l}ms)" } ?: ""}"
            } ?: "DeepTutor: Connect to check"
            val hmText = _serverStatuses.value[hermesServer.id]?.let {
                val stateWord = when (it.isReachable) {
                    true -> if (it.hermesGatewayActive == true) "Gateway OK" else "Reachable"
                    false -> "Offline"
                    null -> "Connect to check"
                }
                "Hermes: $stateWord${it.latencyMs?.let { l -> " (${l}ms)" } ?: ""}"
            } ?: "Hermes: Connect to check"

            settingsStore.saveWidgetSnapshot(dtText, hmText)
            MimirWidgetProvider.updateAll(app)
        }
    }

    fun runAllowListedCommand(server: ServerProfile, cmd: AllowListedCommand) {
        viewModelScope.launch {
            _isRunningCommand.value = true
            _commandOutput.value = null
            // Build candidate reachable hosts: connected tunnel host, Tailscale host (if active), then public host
            val candidates = linkedSetOf<String>()
            val snap = tunnelSnapshot.value
            if (!server.isHermes &&
                snap.state == TunnelState.CONNECTED &&
                !snap.connectedViaHost.isNullOrBlank()
            ) {
                candidates += snap.connectedViaHost!!
            }
            if (_tailscaleState.value.isTailscaleVpnActive && server.tailscaleHost.isNotBlank()) {
                candidates += server.tailscaleHost
            }
            if (server.host.isNotBlank()) {
                candidates += server.host
            }

            var finalResult: SshCommandResult? = null
            for (candidateHost in candidates.ifEmpty { setOf(server.host) }) {
                val res = sshManager.executeAllowListedCommand(server, cmd, hostOverride = candidateHost)
                finalResult = res
                if (res.error == null) {
                    break
                }
            }
            val res = finalResult ?: SshCommandResult(
                command = cmd.command,
                exitCode = -1,
                stdout = "",
                stderr = "",
                error = "No reachable host configured for ${server.name}"
            )
            _commandOutput.value = res
            _isRunningCommand.value = false
            if (cmd == AllowListedCommand.HERMES_GATEWAY_STATUS ||
                cmd == AllowListedCommand.HERMES_GATEWAY_START ||
                cmd == AllowListedCommand.HERMES_GATEWAY_RESTART ||
                cmd == AllowListedCommand.HERMES_GATEWAY_STOP
            ) {
                val active = HermesStatusParser.parseGatewayActive(res.stdout, res.exitCode)
                val prev = _serverStatuses.value[server.id] ?: ServerStatusState(server.id)
                _serverStatuses.value = _serverStatuses.value + (
                    server.id to prev.copy(
                        isReachable = res.error == null,
                        hermesGatewayActive = active,
                        detail = if (res.error != null) {
                            res.error
                        } else if (active) {
                            "Gateway active"
                        } else {
                            "Gateway inactive"
                        },
                        checkedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    // Settings mutations
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsStore.setThemeMode(mode) }
    fun setAccentPalette(palette: AccentPalette) = viewModelScope.launch { settingsStore.setAccentPalette(palette) }
    fun setPreferredPath(path: ConnectionPathPreference) = viewModelScope.launch { settingsStore.setPreferredPath(path) }
    fun setRemindTailscale(enabled: Boolean) = viewModelScope.launch { settingsStore.setRemindTailscale(enabled) }
    fun setWizardCompleted(done: Boolean) = viewModelScope.launch { settingsStore.setWizardCompleted(done) }
    fun setAppLockEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setAppLockEnabled(enabled) }
    fun setServerLockEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setServerLockEnabled(enabled) }
    fun setAutoLockTimeoutSeconds(sec: Int) = viewModelScope.launch { settingsStore.setAutoLockTimeoutSeconds(sec) }
    fun setFlagSecure(enabled: Boolean) = viewModelScope.launch { settingsStore.setFlagSecureSensitive(enabled) }

    fun setShowVaultwarden(show: Boolean) {
        viewModelScope.launch {
            settingsStore.setShowVaultwarden(show)
            // FIX 2.4: If tunnel is active, reconnect so forwards match updated Vaultwarden state
            if (tunnelSnapshot.value.state == TunnelState.CONNECTED) {
                startSshTunnel(forceReconnect = true)
            }
        }
    }

    fun saveServers(servers: List<ServerProfile>) {
        viewModelScope.launch {
            settingsStore.saveServers(servers)
            // FIX 2.4: Reconnect tunnel if active so updated host/user/port/fingerprint take effect
            if (tunnelSnapshot.value.state == TunnelState.CONNECTED) {
                startSshTunnel(forceReconnect = true)
            }
        }
    }

    fun setNtfyConfig(topic: String, enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setNtfyConfig(topic, enabled)
            if (enabled && topic.trim().isNotEmpty()) {
                NtfySubscriptionService.start(app)
            } else {
                NtfySubscriptionService.stop(app)
            }
        }
    }

    fun setUpdateManifestUrl(url: String) = viewModelScope.launch { settingsStore.setUpdateManifestUrl(url) }

    fun pollNtfy() {
        viewModelScope.launch {
            val s = settings.value
            val ntfyService = Defaults.defaultLifeOsServices.first { it.id == "ntfy" }
            val url = resolveServiceUrl(ntfyService)
            if (url == null) {
                _ntfyStatus.value = "Connect SSH tunnel or Tailscale first to read ntfy over private network."
                return@launch
            }
            _ntfyStatus.value = "Checking topic ${s.ntfyTopic}..."
            val res = networkClients.fetchNtfyRecentMessages(url, s.ntfyTopic)
            res.onSuccess { list ->
                _ntfyMessages.value = list
                _ntfyStatus.value = if (list.isEmpty()) "Connected. No messages in last 24h." else "${list.size} message(s) loaded."
            }.onFailure { err ->
                _ntfyStatus.value = "Failed: ${err.message}"
            }
        }
    }

    // Backup & Restore (FIX 1.1: validated + diffed + zero API key inheritance)
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val s = settingsStore.settingsFlow.first()
        val bundle = BackupBundle(
            schemaVersion = 1,
            exportedAtEpochMs = System.currentTimeMillis(),
            ais = db.aiDao().getAll(),
            templates = db.templateDao().getAll(),
            servers = s.servers,
            settings = BackupSettingsSnapshot(
                themeMode = s.themeMode.name,
                accentPalette = s.accentPalette.name,
                preferredPath = s.preferredPath.name,
                remindTailscale = s.remindTailscale,
                showVaultwarden = s.showVaultwarden,
                ntfyTopic = s.ntfyTopic,
                updateManifestUrl = s.updateManifestUrl
            )
        )
        json.encodeToString(bundle)
    }

    suspend fun previewBackupImport(rawJson: String): Result<BackupImportPreview> = withContext(Dispatchers.IO) {
        val s = settingsStore.settingsFlow.first()
        BackupCodec.validateAndPrepareImport(
            rawJson = rawJson,
            currentSettings = s,
            existingApiKeyIds = secureVault.getStoredApiKeyAiIds()
        )
    }

    suspend fun applyValidatedBackupImport(preview: BackupImportPreview): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bundle = preview.sanitizedBundle
            db.aiDao().deleteAll()
            db.aiDao().upsertAll(bundle.ais)
            db.templateDao().deleteAll()
            db.templateDao().upsertAll(bundle.templates)
            if (bundle.servers.isNotEmpty()) {
                settingsStore.saveServers(bundle.servers)
            }
            runCatching { ThemeMode.valueOf(bundle.settings.themeMode) }.getOrNull()?.let {
                settingsStore.setThemeMode(it)
            }
            runCatching { AccentPalette.valueOf(bundle.settings.accentPalette) }.getOrNull()?.let {
                settingsStore.setAccentPalette(it)
            }
            runCatching { ConnectionPathPreference.valueOf(bundle.settings.preferredPath) }.getOrNull()?.let {
                settingsStore.setPreferredPath(it)
            }
            settingsStore.setRemindTailscale(bundle.settings.remindTailscale)
            settingsStore.setShowVaultwarden(bundle.settings.showVaultwarden)
            settingsStore.setNtfyConfig(bundle.settings.ntfyTopic, false)
            settingsStore.setUpdateManifestUrl(bundle.settings.updateManifestUrl)
            if (tunnelSnapshot.value.state == TunnelState.CONNECTED) {
                startSshTunnel(forceReconnect = true)
            }
            "Restored ${bundle.ais.size} AIs and ${bundle.templates.size} templates. Re-enter logins, API keys, and SSH key."
        }
    }

    // FIX 1.5: Accept explicit typed URL so check never races with DataStore save
    fun checkForUpdates(explicitUrl: String? = null) {
        viewModelScope.launch {
            val url = (explicitUrl ?: settings.value.updateManifestUrl).trim()
            if (explicitUrl != null) {
                settingsStore.setUpdateManifestUrl(url)
            }
            if (url.isBlank()) {
                _availableUpdate.value = null
                _updateCheckStatus.value = "Manual APK install mode (no update manifest URL set)."
                return@launch
            }
            _updateCheckStatus.value = "Checking manifest..."
            val res = networkClients.fetchUpdateManifest(url)
            res.onSuccess { manifest ->
                if (manifest.versionCode > BuildConfig.VERSION_CODE) {
                    _availableUpdate.value = manifest
                    _updateCheckStatus.value = "Update v${manifest.versionName} (${manifest.versionCode}) available."
                } else {
                    _availableUpdate.value = null
                    _updateCheckStatus.value = "Up to date (v${BuildConfig.VERSION_NAME})."
                }
            }.onFailure { err ->
                _availableUpdate.value = null
                _updateCheckStatus.value = "Update check failed: ${err.message}"
            }
        }
    }

    override fun onCleared() {
        voiceSpeaker.shutdown()
        super.onCleared()
    }

    fun downloadAndPromptInstall(context: Context, manifest: UpdateManifest) {
        viewModelScope.launch {
            _updateCheckStatus.value = "Downloading and verifying APK signature, package, and version..."
            val res = networkClients.downloadAndVerifyUpdateApk(context, manifest)
            res.onSuccess { file ->
                _updateCheckStatus.value = "Verified signature, package, version & SHA-256. Opening installer..."
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }.onFailure { err ->
                _updateCheckStatus.value = "Verification failed: ${err.message}"
            }
        }
    }
}
