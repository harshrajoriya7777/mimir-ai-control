package dev.mimir.control

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.scale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import android.widget.Toast
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.OpenInMode
import dev.mimir.control.data.model.PendingLaunchAction
import dev.mimir.control.security.AppLockManager
import dev.mimir.control.ui.AppLockGateState
import dev.mimir.control.ui.MainDestination
import dev.mimir.control.ui.MimirViewModel
import dev.mimir.control.ui.components.ActiveVoiceSpeakerBar
import dev.mimir.control.ui.components.HostKeyTofuDialog
import dev.mimir.control.ui.components.InAppBrowserOverlay
import dev.mimir.control.ui.components.MimirTaskRunnerDialog
import dev.mimir.control.ui.components.VoiceCommandBottomSheet
import dev.mimir.control.ui.components.rememberReducedMotionEnabled
import dev.mimir.control.ui.screens.AddAiScreen
import dev.mimir.control.ui.screens.AiChatScreen
import dev.mimir.control.ui.screens.HomeScreen
import dev.mimir.control.ui.screens.LifeOsScreen
import dev.mimir.control.ui.screens.LockScreen
import dev.mimir.control.ui.screens.NtfyScreen
import dev.mimir.control.ui.screens.OnboardingWizardScreen
import dev.mimir.control.ui.screens.ServerControlScreen
import dev.mimir.control.ui.screens.SettingsScreen
import dev.mimir.control.ui.theme.LocalMimirColors
import dev.mimir.control.ui.theme.MimirTheme

class MainActivity : FragmentActivity() {

    private val viewModel: MimirViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        // Hold splash until initial lock gate state resolves so protected content never flashes
        splashScreen.setKeepOnScreenCondition {
            viewModel.lockGateState.value == AppLockGateState.CHECKING
        }

        handleLaunchIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsState()
            val currentTab by viewModel.currentTab.collectAsState()
            val lockGateState by viewModel.lockGateState.collectAsState()
            val pendingHostKeyPrompt by viewModel.pendingHostKeyPrompt.collectAsState()
            var settingsInitialSection by remember { mutableStateOf("") }
            var sensitiveModalOpen by remember { mutableStateOf(false) }

            val sensitiveScreen = lockGateState != AppLockGateState.UNLOCKED ||
                currentTab == MainDestination.SERVER_CONTROL ||
                currentTab == MainDestination.SETTINGS ||
                sensitiveModalOpen
            val enableFlagSecure = settings.flagSecureSensitive && sensitiveScreen
            SideEffect {
                AppLockManager.setFlagSecure(this@MainActivity, enableFlagSecure)
            }

            LaunchedEffect(currentTab) {
                sensitiveModalOpen = false
            }

            MimirTheme(
                themeMode = settings.themeMode,
                accentPalette = settings.accentPalette
            ) {
                val colors = LocalMimirColors.current
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = colors.background
                ) {
                    if (lockGateState != AppLockGateState.UNLOCKED) {
                        LockScreen(viewModel = viewModel)
                    } else if (!settings.wizardCompleted) {
                        OnboardingWizardScreen(viewModel = viewModel)
                    } else {
                        val activeLifeOsSvc by viewModel.activeLifeOsService.collectAsState()
                        val inAppBrowserUrl by viewModel.inAppBrowserUrl.collectAsState()
                        val mimirTasks by viewModel.mimirTasks.collectAsState()
                        val activeMimirTaskId by viewModel.activeMimirTaskId.collectAsState()
                        val showTaskRunner by viewModel.showTaskRunner.collectAsState()
                        val taskDraftPrompt by viewModel.taskRunnerDraftPrompt.collectAsState()
                        val activeMimirTask = mimirTasks.firstOrNull { it.id == activeMimirTaskId }
                        val showVoiceDialog by viewModel.showVoiceCommandDialog.collectAsState()
                        val voiceRawTranscript by viewModel.voiceRawTranscript.collectAsState()
                        val voiceInstructionText by viewModel.voiceInstructionText.collectAsState()
                        val voiceTargetAiId by viewModel.voiceTargetAiId.collectAsState()
                        val voiceMatchedByCommand by viewModel.voiceMatchedByCommand.collectAsState()
                        val latestVoiceTaskId by viewModel.latestVoiceTaskId.collectAsState()
                        val latestVoiceTask = mimirTasks.firstOrNull { it.id == latestVoiceTaskId }
                        val isSpeaking by viewModel.isSpeaking.collectAsState()
                        val speakingTitle by viewModel.speakingTitle.collectAsState()
                        val lastSpokenText by viewModel.lastSpokenText.collectAsState()
                        var dismissedSpeakerTitle by remember { mutableStateOf<String?>(null) }
                        val voiceSpeechLauncher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.StartActivityForResult()
                        ) { res ->
                            if (res.resultCode == Activity.RESULT_OK) {
                                val spoken = res.data
                                    ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                                    ?.firstOrNull()
                                if (!spoken.isNullOrBlank()) {
                                    dismissedSpeakerTitle = null
                                    viewModel.applyVoiceTranscript(spoken)
                                }
                            }
                        }
                        val allAis by viewModel.allAis.collectAsState()
                        val selectedAiId by viewModel.selectedAiId.collectAsState()
                        val askAllMode by viewModel.askAllMode.collectAsState()
                        val activeAi = allAis.firstOrNull { it.id == selectedAiId && it.isEnabled }
                            ?: allAis.firstOrNull { it.isEnabled }
                        val inFullScreenAiWebView = currentTab == MainDestination.AI_CHAT &&
                            !askAllMode &&
                            activeAi?.providerType == AiProviderType.WEB &&
                            activeAi.openInMode == OpenInMode.WEBVIEW
                        // Always keep bottom navigation visible on Home, Life OS, Add AI, Settings, Servers, and ntfy;
                        // hide only during fullscreen AI WebView (with Back to Home guaranteed to restore it).
                        val showBottomBar = !inFullScreenAiWebView && inAppBrowserUrl == null

                        BackHandler(
                            enabled = currentTab != MainDestination.HOME &&
                                inAppBrowserUrl == null &&
                                !showTaskRunner &&
                                activeLifeOsSvc == null
                        ) {
                            viewModel.navigate(MainDestination.HOME)
                        }

                        Scaffold(
                            containerColor = colors.background,
                            bottomBar = {
                                if (showBottomBar) {
                                    Surface(
                                        color = colors.surface,
                                        border = BorderStroke(1.dp, colors.border)
                                    ) {
                                        NavigationBar(containerColor = colors.surface) {
                                            val navItems = listOf(
                                                Triple(MainDestination.HOME, stringResource(R.string.nav_home), Icons.Outlined.Home),
                                                Triple(MainDestination.AI_CHAT, stringResource(R.string.nav_ai_chat), Icons.Outlined.ChatBubbleOutline),
                                                Triple(MainDestination.ADD_AI, stringResource(R.string.nav_add_ai), Icons.Outlined.AddCircleOutline),
                                                Triple(MainDestination.SETTINGS, stringResource(R.string.nav_settings), Icons.Outlined.Settings)
                                            )
                                            navItems.forEach { (dest, label, icon) ->
                                                val selected = currentTab == dest ||
                                                    (dest == MainDestination.HOME && currentTab in setOf(
                                                        MainDestination.LIFE_OS,
                                                        MainDestination.SERVER_CONTROL,
                                                        MainDestination.NTFY
                                                    ))
                                                val reducedMotion = rememberReducedMotionEnabled()
                                                val iconScale by animateFloatAsState(
                                                    targetValue = if (selected && !reducedMotion) 1.1f else 1f,
                                                    animationSpec = spring(
                                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                                        stiffness = Spring.StiffnessMediumLow
                                                    ),
                                                    label = "navIconScale"
                                                )
                                                NavigationBarItem(
                                                    selected = selected,
                                                    onClick = {
                                                        settingsInitialSection = ""
                                                        viewModel.closeActiveLifeOsService()
                                                        viewModel.navigate(dest)
                                                    },
                                                    icon = {
                                                        Icon(
                                                            imageVector = icon,
                                                            contentDescription = label,
                                                            modifier = Modifier.scale(iconScale)
                                                        )
                                                    },
                                                    label = { Text(label) },
                                                    colors = NavigationBarItemDefaults.colors(
                                                        selectedIconColor = colors.accentText,
                                                        selectedTextColor = colors.accentText,
                                                        unselectedIconColor = colors.textSecondary,
                                                        unselectedTextColor = colors.textSecondary,
                                                        indicatorColor = colors.accentStart.copy(alpha = 0.16f)
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                            val reducedMotion = rememberReducedMotionEnabled()
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                val browserUrl = inAppBrowserUrl
                                AnimatedContent(
                                    targetState = currentTab,
                                    transitionSpec = {
                                        if (reducedMotion) {
                                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                        } else {
                                            val forward = targetState.ordinal >= initialState.ordinal
                                            val enter = slideInHorizontally(
                                                animationSpec = tween(220, easing = FastOutSlowInEasing),
                                                initialOffsetX = { fullWidth -> if (forward) fullWidth / 8 else -fullWidth / 8 }
                                            ) + fadeIn(tween(200))
                                            val exit = slideOutHorizontally(
                                                animationSpec = tween(180, easing = FastOutSlowInEasing),
                                                targetOffsetX = { fullWidth -> if (forward) -fullWidth / 10 else fullWidth / 10 }
                                            ) + fadeOut(tween(150))
                                            enter togetherWith exit
                                        }
                                    },
                                    label = "mainTabTransition"
                                ) { activeTab ->
                                    when (activeTab) {
                                        MainDestination.HOME -> HomeScreen(
                                            viewModel = viewModel,
                                            onOpenAiManager = {
                                                settingsInitialSection = "manage_ais"
                                                viewModel.navigate(MainDestination.SETTINGS)
                                            }
                                        )
                                        MainDestination.AI_CHAT -> AiChatScreen(viewModel = viewModel)
                                        MainDestination.ADD_AI -> AddAiScreen(
                                            viewModel = viewModel,
                                            onSensitiveDialogChanged = { sensitiveModalOpen = it }
                                        )
                                        MainDestination.SETTINGS -> SettingsScreen(
                                            viewModel = viewModel,
                                            initialSection = settingsInitialSection,
                                            onSensitiveDialogChanged = { sensitiveModalOpen = it }
                                        )
                                        MainDestination.LIFE_OS -> LifeOsScreen(viewModel = viewModel)
                                        MainDestination.SERVER_CONTROL -> ServerControlScreen(
                                            viewModel = viewModel,
                                            onSensitiveDialogChanged = { sensitiveModalOpen = it }
                                        )
                                        MainDestination.NTFY -> NtfyScreen(viewModel = viewModel)
                                    }
                                }

                                androidx.compose.animation.AnimatedVisibility(
                                    visible = browserUrl != null,
                                    enter = if (reducedMotion) {
                                        fadeIn(tween(0))
                                    } else {
                                        slideInVertically(
                                            animationSpec = tween(250, easing = FastOutSlowInEasing),
                                            initialOffsetY = { it / 4 }
                                        ) + fadeIn(tween(200))
                                    },
                                    exit = if (reducedMotion) {
                                        fadeOut(tween(0))
                                    } else {
                                        slideOutVertically(
                                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                                            targetOffsetY = { it / 4 }
                                        ) + fadeOut(tween(180))
                                    }
                                ) {
                                    browserUrl?.let { activeUrl ->
                                        val browserContext = LocalContext.current
                                        InAppBrowserOverlay(
                                            initialUrl = activeUrl,
                                            activeTask = activeMimirTask,
                                            readClipboard = { viewModel.readClipboardText() },
                                            onCaptureTaskOutput = { output ->
                                                viewModel.completeActiveTaskWithOutput(output)
                                            },
                                            onDismissTask = { viewModel.dismissActiveTaskBanner() },
                                            onClose = { viewModel.closeInAppBrowser() },
                                            onCopyUrl = { copied ->
                                                viewModel.copyToClipboard("URL", copied)
                                                Toast.makeText(browserContext, "URL copied", Toast.LENGTH_SHORT).show()
                                            },
                                            onOpenSystemBrowser = { ext ->
                                                viewModel.openSystemBrowser(browserContext, ext)
                                            }
                                        )
                                    }
                                }

                                if (showTaskRunner) {
                                    val taskContext = LocalContext.current
                                    MimirTaskRunnerDialog(
                                        enabledAis = allAis.filter { it.isEnabled }.sortedBy { it.sortOrder },
                                        hasApiKeyFor = { id -> viewModel.secureVault.hasApiKey(id) },
                                        draftPrompt = taskDraftPrompt,
                                        tasks = mimirTasks,
                                        onDraftPromptChange = { viewModel.updateTaskDraftPrompt(it) },
                                        onRunTask = { ai, prompt, useWebSearch ->
                                            viewModel.startMimirTask(ai, prompt, taskContext, useWebSearch)
                                        },
                                        onCopyOutput = { text ->
                                            viewModel.copyToClipboard("Mimir Task Output", text)
                                            Toast.makeText(taskContext, "Output copied", Toast.LENGTH_SHORT).show()
                                        },
                                        onSpeakOutput = { title, text ->
                                            dismissedSpeakerTitle = null
                                            viewModel.speakText(title, text)
                                        },
                                        isSpeaking = isSpeaking,
                                        speakingTitle = speakingTitle,
                                        onStopSpeaking = { viewModel.stopSpeaking() },
                                        onReplaySpeaking = { viewModel.replayLastSpoken() },
                                        onCaptureFromClipboard = { task ->
                                            val clip = viewModel.readClipboardText()
                                            if (clip.isNotBlank()) {
                                                viewModel.completeActiveTaskWithOutput(clip, customTaskId = task.id)
                                                Toast.makeText(taskContext, "Captured clipboard output for task", Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(taskContext, "Clipboard is empty. Copy the AI response first.", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        onDeleteTask = { id -> viewModel.deleteTaskRun(id) },
                                        onClearAllTasks = { viewModel.clearTaskHistory() },
                                        onDismiss = { viewModel.closeTaskRunner() }
                                    )
                                }
                            }

                            val activeSpeakerTitle = speakingTitle
                            val showSpeakerBar = activeSpeakerTitle != null &&
                                (isSpeaking || (lastSpokenText != null && dismissedSpeakerTitle != activeSpeakerTitle))
                            AnimatedVisibility(
                                visible = showSpeakerBar,
                                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                                exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
                            ) {
                                activeSpeakerTitle?.let { speaker ->
                                    ActiveVoiceSpeakerBar(
                                        title = speaker,
                                        isSpeaking = isSpeaking,
                                        onStop = { viewModel.stopSpeaking() },
                                        onReplay = { viewModel.replayLastSpoken() },
                                        onDismiss = { dismissedSpeakerTitle = speaker }
                                    )
                                }
                            }

                            if (showVoiceDialog) {
                                val voiceContext = LocalContext.current
                                val enabledForVoice = allAis.filter { it.isEnabled }.sortedBy { it.sortOrder }
                                val selectedVoiceAi = enabledForVoice.firstOrNull { it.id == voiceTargetAiId }
                                    ?: enabledForVoice.firstOrNull()
                                VoiceCommandBottomSheet(
                                    enabledAis = enabledForVoice,
                                    selectedAi = selectedVoiceAi,
                                    instructionText = voiceInstructionText,
                                    rawTranscript = voiceRawTranscript,
                                    matchedByCommand = voiceMatchedByCommand,
                                    latestVoiceTask = latestVoiceTask,
                                    isSpeaking = isSpeaking,
                                    speakingTitle = speakingTitle,
                                    hasApiKeyFor = { id -> viewModel.secureVault.hasApiKey(id) },
                                    onSelectAi = { ai -> viewModel.selectVoiceTargetAi(ai) },
                                    onInstructionChange = { txt -> viewModel.updateVoiceInstructionText(txt) },
                                    onStartListening = {
                                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak instruction (e.g. Ask Claude ...)")
                                        }
                                        runCatching { voiceSpeechLauncher.launch(intent) }
                                            .onFailure {
                                                Toast.makeText(
                                                    voiceContext,
                                                    "Speech recognition unavailable on this device. Type your instruction below.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                    },
                                    onSendInstruction = { targetAi, instr, speakAloud ->
                                        dismissedSpeakerTitle = null
                                        viewModel.dispatchVoiceCommand(targetAi, instr, voiceContext, speakAloud)
                                    },
                                    onStopSpeaking = { viewModel.stopSpeaking() },
                                    onReplayOutput = { title, text ->
                                        dismissedSpeakerTitle = null
                                        viewModel.speakText(title, text)
                                    },
                                    onDismiss = { viewModel.closeVoiceCommandDialog() }
                                )
                            }
                            }
                        }
                    }

                    pendingHostKeyPrompt?.let { req ->
                        HostKeyTofuDialog(
                            request = req,
                            onTrust = { viewModel.sshManager.respondToHostKeyPrompt(true) },
                            onReject = { viewModel.sshManager.respondToHostKeyPrompt(false) }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunchIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }

    override fun onPause() {
        super.onPause()
        viewModel.onAppBackgrounded()
    }

    private fun handleLaunchIntent(intent: Intent?) {
        when (intent?.action) {
            "dev.mimir.control.OPEN_AI" -> {
                val aiId = intent.getStringExtra("ai_id") ?: return
                viewModel.queueOrExecuteLaunchAction(PendingLaunchAction.OpenAi(aiId), this)
            }
            "dev.mimir.control.OPEN_LIFE_OS" -> {
                val svcId = intent.getStringExtra("service_id")
                viewModel.queueOrExecuteLaunchAction(PendingLaunchAction.OpenLifeOs(svcId), this)
            }
            "dev.mimir.control.OPEN_ASK_ALL" -> {
                viewModel.queueOrExecuteLaunchAction(PendingLaunchAction.OpenAskAll, this)
            }
        }
    }
}
