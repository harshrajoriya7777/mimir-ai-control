package dev.mimir.control.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Message
import android.speech.RecognizerIntent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import dev.mimir.control.R
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.ChatMessage
import dev.mimir.control.data.model.OpenInMode
import dev.mimir.control.network.HostMatcher
import dev.mimir.control.network.MimirDownloadManager
import dev.mimir.control.ui.MainDestination
import dev.mimir.control.ui.MimirViewModel
import dev.mimir.control.ui.components.ActiveTaskCaptureBar
import dev.mimir.control.ui.components.AiMonogramBadge
import dev.mimir.control.ui.components.CaptureTaskOutputDialog
import dev.mimir.control.ui.components.GradientPrimaryButton
import dev.mimir.control.ui.components.MimirCard
import dev.mimir.control.ui.components.StateNoticeCard
import dev.mimir.control.ui.components.StatusDot
import dev.mimir.control.ui.theme.LocalMimirColors
import dev.mimir.control.ui.theme.parseHexColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_CACHED_WEBVIEWS = 6
private const val MAX_API_CONTEXT_TURNS = 12

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatScreen(viewModel: MimirViewModel) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val allAis by viewModel.allAis.collectAsState()
    val selectedAiId by viewModel.selectedAiId.collectAsState()
    val loadedWebAiIds by viewModel.loadedWebAiIds.collectAsState()
    val webViewClearNonce by viewModel.webViewClearNonce.collectAsState()
    val clearedAiSessionNonce by viewModel.clearedAiSessionNonce.collectAsState()
    val askAllSelectedIds by viewModel.askAllSelectedAiIds.collectAsState()
    val askAllPrompt by viewModel.askAllPromptText.collectAsState()
    val templates by viewModel.templates.collectAsState()
    val isOnline by viewModel.isOnline.collectAsState()
    val isSendingApi by viewModel.isSendingApiChat.collectAsState()
    val isAskAllMode by viewModel.askAllMode.collectAsState()
    val mimirTasks by viewModel.mimirTasks.collectAsState()
    val activeMimirTaskId by viewModel.activeMimirTaskId.collectAsState()
    val activeMimirTask = remember(mimirTasks, activeMimirTaskId) {
        mimirTasks.firstOrNull { it.id == activeMimirTaskId }
    }
    var pendingTaskCaptureText by remember { mutableStateOf<String?>(null) }

    val enabledAis = remember(allAis) {
        allAis.filter { it.isEnabled }.sortedBy { it.sortOrder }
    }
    val selectedAi = remember(enabledAis, selectedAiId) {
        enabledAis.firstOrNull { it.id == selectedAiId } ?: enabledAis.firstOrNull()
    }

    val activeApiMessages by if (selectedAi?.providerType == AiProviderType.OPENAI_API) {
        viewModel.observeChatMessages(selectedAi.id).collectAsState(initial = emptyList())
    } else {
        remember { mutableStateOf(emptyList()) }
    }
    val activeContextTurns = remember(activeApiMessages) {
        activeApiMessages
            .filter { it.role == "user" || it.role == "assistant" }
            .takeLast(MAX_API_CONTEXT_TURNS)
    }

    var overflowExpanded by remember { mutableStateOf(false) }
    var showAiSwitcherSheet by remember { mutableStateOf(false) }
    var showAddAccountDialog by remember { mutableStateOf(false) }
    var showTemplatesSheet by remember { mutableStateOf(false) }
    var showContextSheet by remember { mutableStateOf(false) }
    var pendingAskAllQueue by remember { mutableStateOf<List<AiEntry>>(emptyList()) }
    var sentApiBatchIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingWebPermissionRequest by remember { mutableStateOf<PermissionRequest?>(null) }

    val webViewPool = remember { mutableStateMapOf<String, WebView>() }
    val webViewLruOrder = remember { mutableListOf<String>() }
    val webViewProgress = remember { mutableStateMapOf<String, Int>() }
    val webViewError = remember { mutableStateMapOf<String, String?>() }
    val webViewCurrentUrl = remember { mutableStateMapOf<String, String>() }
    val webViewCanGoBack = remember { mutableStateMapOf<String, Boolean>() }
    var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        filePathCallback?.onReceiveValue(uris.toTypedArray())
        filePathCallback = null
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                val combined = if (askAllPrompt.isBlank()) spoken else "$askAllPrompt $spoken"
                viewModel.updateAskAllPrompt(combined)
            }
        }
    }

    val runtimeCamMicLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val req = pendingWebPermissionRequest
        pendingWebPermissionRequest = null
        if (req != null) {
            val grantedResources = mutableListOf<String>()
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in req.resources &&
                grants[Manifest.permission.RECORD_AUDIO] == true
            ) {
                grantedResources += PermissionRequest.RESOURCE_AUDIO_CAPTURE
            }
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in req.resources &&
                grants[Manifest.permission.CAMERA] == true
            ) {
                grantedResources += PermissionRequest.RESOURCE_VIDEO_CAPTURE
            }
            if (grantedResources.isNotEmpty()) {
                req.grant(grantedResources.toTypedArray())
            } else {
                req.deny()
            }
        }
    }

    LaunchedEffect(webViewClearNonce) {
        if (webViewClearNonce > 0) {
            webViewPool.values.forEach { wv ->
                runCatching {
                    wv.clearCache(true)
                    wv.clearHistory()
                    wv.clearFormData()
                    wv.destroy()
                }
            }
            webViewPool.clear()
            webViewLruOrder.clear()
            webViewProgress.clear()
            webViewError.clear()
            webViewCurrentUrl.clear()
            webViewCanGoBack.clear()
        }
    }

    LaunchedEffect(clearedAiSessionNonce) {
        val clearedId = clearedAiSessionNonce?.first ?: return@LaunchedEffect
        webViewPool.remove(clearedId)?.let { wv ->
            runCatching {
                wv.clearCache(true)
                wv.clearHistory()
                wv.clearFormData()
                wv.destroy()
            }
        }
        webViewLruOrder.remove(clearedId)
        webViewProgress.remove(clearedId)
        webViewError.remove(clearedId)
        webViewCurrentUrl.remove(clearedId)
        webViewCanGoBack.remove(clearedId)
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewPool.values.forEach { wv ->
                runCatching {
                    wv.onPause()
                    wv.destroy()
                }
            }
            webViewPool.clear()
        }
    }

    LaunchedEffect(selectedAi?.id) {
        val activeId = selectedAi?.id
        webViewPool.forEach { (id, wv) ->
            if (id == activeId) wv.onResume() else wv.onPause()
        }
        if (activeId != null && activeId in webViewLruOrder) {
            webViewLruOrder.remove(activeId)
            webViewLruOrder.add(activeId)
        }
        while (webViewLruOrder.size > MAX_CACHED_WEBVIEWS) {
            val evictId = webViewLruOrder.removeAt(0)
            if (evictId != activeId) {
                webViewPool.remove(evictId)?.let { old ->
                    runCatching {
                        old.onPause()
                        old.destroy()
                    }
                }
            }
        }
    }

    BackHandler(enabled = selectedAi != null || isAskAllMode) {
        if (isAskAllMode) {
            viewModel.setAskAllMode(false)
        } else {
            val wv = selectedAi?.let { webViewPool[it.id] }
            if (wv != null && wv.canGoBack()) {
                wv.goBack()
            } else {
                viewModel.navigate(MainDestination.HOME)
            }
        }
    }

    val startVoiceInput = {
        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your prompt")
        }
        if (speechIntent.resolveActivity(context.packageManager) != null) {
            speechLauncher.launch(speechIntent)
        } else {
            Toast.makeText(context, "No voice input service available on this device", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        // Slim 52dp top chrome bar — maximizes usable screen space for WebViews and threads
        SlimChatTopBar(
            selectedAi = selectedAi,
            enabledCount = enabledAis.size,
            isAskAllMode = isAskAllMode,
            askAllCount = enabledAis.count { it.id in askAllSelectedIds },
            currentWebUrl = selectedAi?.let { webViewCurrentUrl[it.id] ?: it.url }.orEmpty(),
            canWebGoBack = selectedAi?.let { webViewCanGoBack[it.id] == true } == true,
            activeContextCount = activeContextTurns.size,
            overflowExpanded = overflowExpanded,
            onBack = {
                if (isAskAllMode) {
                    viewModel.setAskAllMode(false)
                } else {
                    viewModel.navigate(MainDestination.HOME)
                }
            },
            onOpenSwitcher = { showAiSwitcherSheet = true },
            onToggleAskAll = { viewModel.setAskAllMode(!isAskAllMode) },
            onWebReload = {
                selectedAi?.let { ai ->
                    webViewError[ai.id] = null
                    webViewPool[ai.id]?.reload()
                }
            },
            onOverflowExpandedChange = { overflowExpanded = it },
            onWebBack = { selectedAi?.let { webViewPool[it.id]?.goBack() } },
            onOpenCustomTab = { url -> viewModel.openInAppBrowser(url) },
            onOpenExternalBrowser = { url -> viewModel.openSystemBrowser(context, url) },
            onToggleDefaultMode = { ai ->
                val nextMode = if (ai.openInMode == OpenInMode.WEBVIEW) {
                    OpenInMode.CUSTOM_TAB
                } else {
                    OpenInMode.WEBVIEW
                }
                viewModel.updateAi(ai.copy(openInMode = nextMode))
            },
            onClearThisAccountSession = { ai ->
                webViewPool.remove(ai.id)?.let { old ->
                    runCatching {
                        old.clearCache(true)
                        old.clearHistory()
                        old.destroy()
                    }
                }
                webViewLruOrder.remove(ai.id)
                webViewProgress.remove(ai.id)
                webViewError.remove(ai.id)
                viewModel.clearSingleAiSession(ai)
                Toast.makeText(context, "Signed out of ${ai.name}${if (ai.accountLabel.isNotBlank()) " (${ai.accountLabel})" else ""}", Toast.LENGTH_SHORT).show()
            },
            onClearApiChat = { aiId -> viewModel.clearApiChat(aiId) },
            onOpenTemplates = { showTemplatesSheet = true },
            onOpenManualBrowser = { viewModel.openManualBrowser() },
            onOpenTaskRunner = { viewModel.openTaskRunner() }
        )

        if (activeMimirTask != null) {
            ActiveTaskCaptureBar(
                task = activeMimirTask,
                onPullOutput = {
                    val clip = viewModel.readClipboardText()
                    val activeWeb = selectedAi?.let { webViewPool[it.id] }
                    if (activeWeb != null && selectedAi.providerType == AiProviderType.WEB) {
                        activeWeb.evaluateJavascript("(window.getSelection ? window.getSelection().toString() : '')") { raw ->
                            val selected = raw
                                ?.trim()
                                ?.removeSurrounding("\"")
                                ?.replace("\\n", "\n")
                                ?.replace("\\\"", "\"")
                                ?.trim()
                                .orEmpty()
                            pendingTaskCaptureText = selected.ifBlank { clip }
                        }
                    } else {
                        pendingTaskCaptureText = clip
                    }
                },
                onDismiss = { viewModel.dismissActiveTaskBanner() }
            )
        }

        if (!isAskAllMode && selectedAi?.providerType == AiProviderType.OPENAI_API) {
            ApiContextStrip(
                ai = selectedAi,
                activeContextCount = activeContextTurns.size,
                totalMessageCount = activeApiMessages.size,
                onInspectContext = { showContextSheet = true },
                onClearContext = { viewModel.clearApiChat(selectedAi.id) }
            )
        }

        // Main Workspace (takes max available height)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (isAskAllMode) {
                AskAllWorkspace(
                    enabledAis = enabledAis,
                    selectedTargetIds = askAllSelectedIds,
                    pendingQueue = pendingAskAllQueue,
                    sentApiBatchIds = sentApiBatchIds,
                    onToggleTarget = { viewModel.toggleAskAllAi(it) },
                    onOpenQueued = { queuedAi ->
                        pendingAskAllQueue = pendingAskAllQueue.filterNot { it.id == queuedAi.id }
                        viewModel.openExternalOrCustomTab(context, queuedAi, askAllPrompt)
                    },
                    onClearQueue = {
                        pendingAskAllQueue = emptyList()
                        sentApiBatchIds = emptySet()
                    }
                )
            } else if (selectedAi == null) {
                Box(modifier = Modifier.padding(16.dp)) {
                    StateNoticeCard(
                        title = "No AI selected",
                        message = "Enable an AI tool or account in Add AI to start chatting.",
                        actionLabel = "Go to Add AI",
                        onAction = { viewModel.navigate(MainDestination.ADD_AI) }
                    )
                }
            } else if (selectedAi.providerType == AiProviderType.OPENAI_API) {
                ApiChatArea(
                    ai = selectedAi,
                    messages = activeApiMessages,
                    contextCount = activeContextTurns.size,
                    isSending = isSendingApi,
                    onQuickPrompt = { prompt -> viewModel.sendApiChatMessage(selectedAi, prompt) },
                    onCopyMessage = { content ->
                        viewModel.copyToClipboard(selectedAi.name, content)
                        Toast.makeText(context, "Reply copied", Toast.LENGTH_SHORT).show()
                    },
                    onSendToAskAll = { content ->
                        viewModel.updateAskAllPrompt(content)
                        viewModel.setAskAllMode(true)
                    },
                    onSpeakMessage = { content ->
                        viewModel.speakText("${selectedAi.name} says", content)
                    },
                    onRetryLastPrompt = { prompt -> viewModel.sendApiChatMessage(selectedAi, prompt) }
                )
            } else if (selectedAi.openInMode != OpenInMode.WEBVIEW) {
                ExternalModeLauncherCard(
                    ai = selectedAi,
                    lastPrompt = askAllPrompt,
                    onOpenNow = {
                        viewModel.openExternalOrCustomTab(
                            context,
                            selectedAi,
                            askAllPrompt.takeIf { it.isNotBlank() }
                        )
                    },
                    onSwitchToWebView = {
                        if (selectedAi.id != "hermes") {
                            viewModel.updateAi(selectedAi.copy(openInMode = OpenInMode.WEBVIEW))
                        } else {
                            viewModel.openCustomTab(context, selectedAi.url)
                        }
                    }
                )
            } else if (!isOnline) {
                Box(modifier = Modifier.padding(16.dp)) {
                    StateNoticeCard(
                        title = "Offline",
                        message = "${selectedAi.name} needs an internet connection.",
                        isOffline = true,
                        actionLabel = "Retry",
                        onAction = {
                            viewModel.recheckConnectivity()
                            webViewPool[selectedAi.id]?.reload()
                        }
                    )
                }
            } else {
                // Full-bleed edge-to-edge WebView with zero pull-to-refresh interference
                WebAiViewport(
                    ai = selectedAi,
                    webViewPool = webViewPool,
                    webViewLruOrder = webViewLruOrder,
                    progress = webViewProgress[selectedAi.id] ?: 0,
                    errorMessage = webViewError[selectedAi.id],
                    onProgressChanged = { pct ->
                        webViewProgress[selectedAi.id] = pct
                        if (pct >= 90) viewModel.markWebAiLoaded(selectedAi.id)
                    },
                    onUrlChanged = { url, canGoBack ->
                        if (!url.isNullOrBlank()) webViewCurrentUrl[selectedAi.id] = url
                        webViewCanGoBack[selectedAi.id] = canGoBack
                    },
                    onErrorChanged = { err -> webViewError[selectedAi.id] = err },
                    onOpenExternal = { url -> viewModel.openCustomTab(context, url) },
                    onSwitchToCustomTab = {
                        viewModel.updateAi(selectedAi.copy(openInMode = OpenInMode.CUSTOM_TAB))
                        viewModel.openCustomTab(context, selectedAi.url)
                    },
                    onRequestFileChooser = { cb ->
                        filePathCallback?.onReceiveValue(null)
                        filePathCallback = cb
                        fileChooserLauncher.launch(arrayOf("*/*"))
                    },
                    onRequestWebPermission = { req ->
                        pendingWebPermissionRequest = req
                    }
                )
            }
        }

        // Composer appears ONLY when using native API Chat or Ask All mode.
        // In WebView mode, ZERO bottom bars are stacked so the site input & thread get ~93% height.
        val showFullComposer = isAskAllMode || selectedAi?.providerType == AiProviderType.OPENAI_API
        if (showFullComposer) {
            val targetCount = enabledAis.count { it.id in askAllSelectedIds }
            val placeholder = when {
                isAskAllMode -> "Prompt $targetCount selected AI(s)..."
                selectedAi != null -> "Message ${selectedAi.name} (${activeContextTurns.size}/$MAX_API_CONTEXT_TURNS context)..."
                else -> stringResource(R.string.ask_all_hint)
            }
            val targetBadgeText = if (isAskAllMode) "$targetCount AIs" else "Direct"

            TwoTierComposerCard(
                prompt = askAllPrompt,
                placeholder = placeholder,
                targetBadge = targetBadgeText,
                isBusy = isSendingApi,
                onPromptChange = { viewModel.updateAskAllPrompt(it) },
                onOpenTemplates = { showTemplatesSheet = true },
                onVoiceClick = startVoiceInput,
                onCopyClick = {
                    if (askAllPrompt.isNotBlank()) {
                        viewModel.copyToClipboard("Mimir Prompt", askAllPrompt)
                        Toast.makeText(context, "Prompt copied", Toast.LENGTH_SHORT).show()
                    } else {
                        showTemplatesSheet = true
                    }
                },
                onTargetBadgeClick = { viewModel.setAskAllMode(!isAskAllMode) },
                onSendClick = {
                    val text = askAllPrompt.trim()
                    if (text.isEmpty()) {
                        showTemplatesSheet = true
                        return@TwoTierComposerCard
                    }
                    if (!isAskAllMode && selectedAi?.providerType == AiProviderType.OPENAI_API) {
                        viewModel.sendApiChatMessage(selectedAi, text)
                        viewModel.updateAskAllPrompt("")
                    } else {
                        val targets = enabledAis.filter { it.id in askAllSelectedIds }
                        if (targets.isEmpty()) {
                            viewModel.copyToClipboard("Mimir Prompt", text)
                            Toast.makeText(
                                context,
                                "Prompt copied. Select at least one target AI above.",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@TwoTierComposerCard
                        }
                        val (apiSentCount, webTargets) = viewModel.sendAskAll(targets, text)
                        sentApiBatchIds = targets
                            .filter { it.providerType == AiProviderType.OPENAI_API }
                            .map { it.id }
                            .toSet()
                        pendingAskAllQueue = webTargets
                        if (webTargets.isEmpty() && apiSentCount > 0) {
                            viewModel.updateAskAllPrompt("")
                            Toast.makeText(context, "Sent to $apiSentCount API AI(s).", Toast.LENGTH_SHORT).show()
                        } else if (webTargets.isNotEmpty()) {
                            val first = webTargets.first()
                            Toast.makeText(
                                context,
                                "Prompt copied for ${webTargets.size} web AI(s). Tap Open on ${first.name} to paste.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            )
        }
    }

    // Multi-Account & AI Switcher Bottom Sheet
    if (showAiSwitcherSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAiSwitcherSheet = false },
            containerColor = colors.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.switch_ai_account_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${enabledAis.size} active",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.accentText
                    )
                }

                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(enabledAis, key = { "sw_${it.id}" }) { ai ->
                        val isCurrent = !isAskAllMode && ai.id == selectedAi?.id
                        val isLoaded = ai.id in loadedWebAiIds
                        val host = runCatching { ai.url.toUri().host }.getOrNull()?.removePrefix("www.") ?: ai.url
                        val brand = parseHexColor(ai.colorHex)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isCurrent) colors.accentStart.copy(alpha = 0.16f) else colors.background,
                            border = BorderStroke(1.dp, if (isCurrent) colors.accentStart else colors.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 60.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    showAiSwitcherSheet = false
                                    viewModel.selectAiAndOpen(ai.id)
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AiMonogramBadge(label = ai.iconKey, colorHex = ai.colorHex, size = 36.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    val acctSuffix = if (ai.accountLabel.isNotBlank()) " (${ai.accountLabel})" else ""
                                    Text(
                                        text = "${ai.name}$acctSuffix",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val profileNote = when {
                                        ai.providerType == AiProviderType.OPENAI_API -> "${ai.apiModel.ifBlank { "API" }} • Keystore"
                                        ai.openInMode != OpenInMode.WEBVIEW -> "$host • ${ai.openInMode.label}"
                                        ai.isolatedProfile -> "$host • ${stringResource(R.string.isolated_session_label)}"
                                        else -> "$host • ${stringResource(R.string.default_session_label)}"
                                    }
                                    Text(
                                        text = profileNote,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                when {
                                    isCurrent -> {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = colors.success.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = "Active",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.success,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    ai.isolatedProfile -> {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = brand.copy(alpha = 0.18f)
                                        ) {
                                            Text(
                                                text = "Isolated",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.textPrimary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    isLoaded -> {
                                        StatusDot(color = colors.success, description = "Opened")
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        showAiSwitcherSheet = false
                        showAddAccountDialog = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Add Another AI or Account")
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    // Clone / Add Another Account Dialog right inside AI Chat
    if (showAddAccountDialog) {
        val webProviders = remember(allAis) {
            allAis.filter { it.providerType == AiProviderType.WEB }.distinctBy { it.name.lowercase() }
        }
        var selectedBase by remember(webProviders, selectedAi) {
            mutableStateOf(
                selectedAi?.takeIf { it.providerType == AiProviderType.WEB } ?: webProviders.firstOrNull()
            )
        }
        var acctLabel by remember { mutableStateOf("Account ${enabledAis.count { it.name == selectedBase?.name } + 1}") }

        AlertDialog(
            onDismissRequest = { showAddAccountDialog = false },
            title = { Text(stringResource(R.string.add_account_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Creates a separate isolated cookie/storage profile so this account stays signed in independently.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(webProviders, key = { "clone_chat_${it.id}" }) { ai ->
                            FilterChip(
                                selected = selectedBase?.id == ai.id,
                                onClick = { selectedBase = ai },
                                label = { Text(ai.name) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = acctLabel,
                        onValueChange = { acctLabel = it },
                        label = { Text("Account label (e.g. Work, Personal)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        selectedBase?.let { src ->
                            val openMode = if (src.openInMode == OpenInMode.TELEGRAM_APP) {
                                OpenInMode.TELEGRAM_APP
                            } else {
                                OpenInMode.WEBVIEW
                            }
                            viewModel.duplicateAiAccount(
                                source = src,
                                accountLabel = acctLabel,
                                openMode = openMode,
                                selectImmediately = true
                            )
                        }
                        showAddAccountDialog = false
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Create & Open") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAddAccountDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    // WebView Camera / Microphone permission confirmation dialog
    pendingWebPermissionRequest?.let { req ->
        val origin = req.origin?.toString() ?: "this site"
        val wantsAudio = PermissionRequest.RESOURCE_AUDIO_CAPTURE in req.resources
        val wantsVideo = PermissionRequest.RESOURCE_VIDEO_CAPTURE in req.resources
        val what = listOfNotNull(
            if (wantsAudio) "Microphone" else null,
            if (wantsVideo) "Camera" else null
        ).joinToString(" and ").ifEmpty { "Media" }

        AlertDialog(
            onDismissRequest = {
                req.deny()
                pendingWebPermissionRequest = null
            },
            title = { Text("Allow $what?") },
            text = {
                Text("$origin is requesting $what access for voice/media chat. Grant only for this AI origin?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val needed = mutableListOf<String>()
                        if (wantsAudio && ContextCompat.checkSelfPermission(
                                context, Manifest.permission.RECORD_AUDIO
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            needed += Manifest.permission.RECORD_AUDIO
                        }
                        if (wantsVideo && ContextCompat.checkSelfPermission(
                                context, Manifest.permission.CAMERA
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            needed += Manifest.permission.CAMERA
                        }
                        if (needed.isEmpty()) {
                            req.grant(req.resources)
                            pendingWebPermissionRequest = null
                        } else {
                            runtimeCamMicLauncher.launch(needed.toTypedArray())
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Allow")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        req.deny()
                        pendingWebPermissionRequest = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Deny")
                }
            }
        )
    }

    if (showTemplatesSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTemplatesSheet = false },
            containerColor = colors.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.saved_templates_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
                Text(
                    text = stringResource(R.string.saved_templates_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(templates, key = { it.id }) { tpl ->
                        MimirCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                viewModel.updateAskAllPrompt(tpl.content)
                                viewModel.copyToClipboard("Mimir Template", tpl.content)
                                showTemplatesSheet = false
                                Toast.makeText(context, "Template copied to clipboard", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = tpl.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = tpl.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showContextSheet && selectedAi?.providerType == AiProviderType.OPENAI_API) {
        ModalBottomSheet(
            onDismissRequest = { showContextSheet = false },
            containerColor = colors.surface
        ) {
            val host = runCatching { selectedAi.apiBaseUrl.toUri().host }.getOrNull() ?: selectedAi.apiBaseUrl
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.context_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
                Text(
                    text = stringResource(R.string.context_sheet_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
                MimirCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${selectedAi.name} (${selectedAi.apiModel.ifBlank { "default" }})",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Endpoint: $host (HTTPS) • ${activeContextTurns.size}/$MAX_API_CONTEXT_TURNS turns in memory",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }
                }
                if (activeContextTurns.isEmpty()) {
                    Text(
                        text = "No messages in memory yet. Your first prompt will start a fresh context window.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(activeContextTurns, key = { "ctx_${it.id}" }) { turn ->
                            val isUser = turn.role == "user"
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.background,
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isUser) {
                                            colors.accentStart.copy(alpha = 0.20f)
                                        } else {
                                            colors.success.copy(alpha = 0.16f)
                                        }
                                    ) {
                                        Text(
                                            text = if (isUser) "USER" else "AI",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isUser) colors.accentText else colors.success,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = turn.content,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            viewModel.copyToClipboard("Context turn", turn.content)
                                            Toast.makeText(context, "Turn copied", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ContentCopy,
                                            contentDescription = "Copy turn",
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (activeApiMessages.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            viewModel.clearApiChat(selectedAi.id)
                            showContextSheet = false
                            Toast.makeText(context, "Cleared ${selectedAi.name} context", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.clear_thread_history))
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    val captureTask = activeMimirTask
    val captureInitial = pendingTaskCaptureText
    if (captureTask != null && captureInitial != null) {
        CaptureTaskOutputDialog(
            task = captureTask,
            initialCapturedText = captureInitial,
            onConfirm = { output ->
                pendingTaskCaptureText = null
                viewModel.completeActiveTaskWithOutput(output)
            },
            onDismiss = { pendingTaskCaptureText = null }
        )
    }
}

@Composable
private fun SlimChatTopBar(
    selectedAi: AiEntry?,
    enabledCount: Int,
    isAskAllMode: Boolean,
    askAllCount: Int,
    currentWebUrl: String,
    canWebGoBack: Boolean,
    activeContextCount: Int,
    overflowExpanded: Boolean,
    onBack: () -> Unit,
    onOpenSwitcher: () -> Unit,
    onToggleAskAll: () -> Unit,
    onWebReload: () -> Unit,
    onOverflowExpandedChange: (Boolean) -> Unit,
    onWebBack: () -> Unit,
    onOpenCustomTab: (String) -> Unit,
    onOpenExternalBrowser: (String) -> Unit,
    onToggleDefaultMode: (AiEntry) -> Unit,
    onClearThisAccountSession: (AiEntry) -> Unit,
    onClearApiChat: (String) -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenManualBrowser: () -> Unit,
    onOpenTaskRunner: () -> Unit
) {
    val colors = LocalMimirColors.current
    val topBarContext = LocalContext.current
    val isWebViewActive = !isAskAllMode &&
        selectedAi?.providerType == AiProviderType.WEB &&
        selectedAi.openInMode == OpenInMode.WEBVIEW

    Surface(
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = if (isAskAllMode) "Exit Ask All" else "Back to Home",
                    tint = colors.textPrimary
                )
            }

            if (isAskAllMode) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.ask_all_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = "$askAllCount of $enabledCount targeted",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                        maxLines = 1
                    )
                }
            } else {
                // Interactive AI & Account Switcher Dropdown Pill
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.background,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.DropdownList, onClick = onOpenSwitcher)
                        .semantics { contentDescription = "Switch AI or Account" }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selectedAi != null) {
                            AiMonogramBadge(
                                label = selectedAi.iconKey,
                                colorHex = selectedAi.colorHex,
                                size = 28.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = selectedAi.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val host = remember(currentWebUrl) {
                                    runCatching { currentWebUrl.toUri().host }
                                        .getOrNull()?.removePrefix("www.") ?: currentWebUrl
                                }
                                val sub = when {
                                    selectedAi.accountLabel.isNotBlank() && selectedAi.isolatedProfile ->
                                        "${selectedAi.accountLabel} • Isolated"
                                    selectedAi.accountLabel.isNotBlank() -> selectedAi.accountLabel
                                    selectedAi.providerType == AiProviderType.OPENAI_API ->
                                        "${selectedAi.apiModel.ifBlank { "API" }} • $activeContextCount ctx"
                                    selectedAi.isolatedProfile -> "$host • Isolated"
                                    else -> host
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.accentText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Text(
                                text = "Select AI ($enabledCount)",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            tint = colors.textSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            val askAllMod = if (isAskAllMode) {
                Modifier.background(
                    Brush.horizontalGradient(listOf(colors.accentStart, colors.accentEnd)),
                    RoundedCornerShape(999.dp)
                )
            } else {
                Modifier.background(colors.surfaceElevated, RoundedCornerShape(999.dp))
            }
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(role = Role.Button, onClick = onToggleAskAll)
                    .semantics { contentDescription = "Toggle Ask All mode" },
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Transparent,
                    border = if (isAskAllMode) null else BorderStroke(1.dp, colors.border),
                    modifier = askAllMod
                ) {
                    Text(
                        text = stringResource(R.string.ask_all_label),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isAskAllMode) Color.White else colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                    )
                }
            }

            if (isWebViewActive) {
                IconButton(
                    onClick = onWebReload,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Reload page",
                        tint = colors.textPrimary
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { onOverflowExpandedChange(true) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "AI actions menu",
                        tint = colors.textPrimary
                    )
                }
                DropdownMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = { onOverflowExpandedChange(false) }
                ) {
                    selectedAi?.let { ai ->
                        if (ai.providerType == AiProviderType.WEB && ai.openInMode == OpenInMode.WEBVIEW) {
                            DropdownMenuItem(
                                text = { Text("WebView Back") },
                                enabled = canWebGoBack,
                                onClick = {
                                    onOverflowExpandedChange(false)
                                    onWebBack()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Reload ${ai.name}") },
                                onClick = {
                                    onOverflowExpandedChange(false)
                                    onWebReload()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Open in Fast In-App Browser") },
                            onClick = {
                                onOverflowExpandedChange(false)
                                onOpenCustomTab(ai.url)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Open in System Browser") },
                            onClick = {
                                onOverflowExpandedChange(false)
                                onOpenExternalBrowser(ai.url)
                            }
                        )
                        if (ai.providerType == AiProviderType.WEB && ai.id != "hermes") {
                            val nextMode = if (ai.openInMode == OpenInMode.WEBVIEW) {
                                OpenInMode.CUSTOM_TAB
                            } else {
                                OpenInMode.WEBVIEW
                            }
                            DropdownMenuItem(
                                text = { Text("Default to ${nextMode.label}") },
                                onClick = {
                                    onOverflowExpandedChange(false)
                                    onToggleDefaultMode(ai)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Clear this account cookies & session") },
                                onClick = {
                                    onOverflowExpandedChange(false)
                                    onClearThisAccountSession(ai)
                                }
                            )
                        } else if (ai.providerType == AiProviderType.OPENAI_API) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.clear_thread_history)) },
                                onClick = {
                                    onOverflowExpandedChange(false)
                                    onClearApiChat(ai.id)
                                }
                            )
                        }
                    }
                    DropdownMenuItem(
                        text = { Text("Mimir AI Task Runner...") },
                        onClick = {
                            onOverflowExpandedChange(false)
                            onOpenTaskRunner()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Open Built-in Browser") },
                        onClick = {
                            onOverflowExpandedChange(false)
                            onOpenManualBrowser()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Open Downloads") },
                        onClick = {
                            onOverflowExpandedChange(false)
                            MimirDownloadManager.openDownloadsFolder(topBarContext)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.saved_templates_title)) },
                        onClick = {
                            onOverflowExpandedChange(false)
                            onOpenTemplates()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ApiContextStrip(
    ai: AiEntry,
    activeContextCount: Int,
    totalMessageCount: Int,
    onInspectContext: () -> Unit,
    onClearContext: () -> Unit
) {
    val colors = LocalMimirColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = colors.accentStart.copy(alpha = 0.16f)
            ) {
                Text(
                    text = stringResource(R.string.context_tag),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.accentText,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${ai.apiModel.ifBlank { "default" }} • $activeContextCount/$MAX_API_CONTEXT_TURNS msgs",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onInspectContext,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(stringResource(R.string.inspect_context), color = colors.accentText)
            }
            if (totalMessageCount > 0) {
                TextButton(
                    onClick = onClearContext,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.clear_context), color = colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun ApiChatArea(
    ai: AiEntry,
    messages: List<ChatMessage>,
    contextCount: Int,
    isSending: Boolean,
    onQuickPrompt: (String) -> Unit,
    onCopyMessage: (String) -> Unit,
    onSendToAskAll: (String) -> Unit,
    onSpeakMessage: (String) -> Unit,
    onRetryLastPrompt: (String) -> Unit
) {
    val colors = LocalMimirColors.current
    val listState = rememberLazyListState()
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.ENGLISH) }
    val lastUserPrompt = remember(messages) {
        messages.lastOrNull { it.role == "user" }?.content
    }
    val lastAssistantId = remember(messages) {
        messages.lastOrNull { it.role == "assistant" }?.id
    }

    LaunchedEffect(messages.size, isSending) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (messages.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AiMonogramBadge(label = ai.iconKey, colorHex = ai.colorHex, size = 56.dp)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "${ai.name} (${ai.apiModel.ifBlank { "default" }})",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "OpenAI-compatible HTTPS API chat. Up to $MAX_API_CONTEXT_TURNS recent turns stay in context; your key remains in Android Keystore.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(16.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("Summarize options", "Compare pros & cons", "Draft checklist")) { chip ->
                        OutlinedButton(
                            onClick = { onQuickPrompt(chip) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(chip)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    val isError = msg.role == "error"
                    if (isUser) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                            horizontalAlignment = Alignment.End
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.84f)
                                    .clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(colors.accentStart, colors.accentEnd)
                                        )
                                    )
                                    .padding(horizontal = 14.dp, vertical = 11.dp)
                            ) {
                                Text(
                                    text = msg.content,
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "${timeFmt.format(Date(msg.timestampMillis))} • $contextCount/$MAX_API_CONTEXT_TURNS ctx",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                            verticalAlignment = Alignment.Top
                        ) {
                            AiMonogramBadge(label = ai.iconKey, colorHex = ai.colorHex, size = 28.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${ai.name} • ${ai.apiModel.ifBlank { "default" }} • ${timeFmt.format(Date(msg.timestampMillis))}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp, 16.dp, 16.dp, 16.dp),
                                    color = if (isError) colors.error.copy(alpha = 0.14f) else colors.surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isError) colors.error.copy(alpha = 0.45f) else colors.border
                                    )
                                ) {
                                    Text(
                                        text = msg.content,
                                        color = colors.textPrimary,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp)
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = { onCopyMessage(msg.content) },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text("Copy", color = colors.textSecondary)
                                    }
                                    if (!isError) {
                                        val downloadCtx = LocalContext.current
                                        TextButton(
                                            onClick = {
                                                MimirDownloadManager.saveTextResponseToDownloads(
                                                    context = downloadCtx,
                                                    aiName = ai.name,
                                                    content = msg.content
                                                )
                                            },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        ) {
                                            Text("Save", color = colors.textSecondary)
                                        }
                                        TextButton(
                                            onClick = { onSendToAskAll(msg.content) },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        ) {
                                            Text("Ask All", color = colors.textSecondary)
                                        }
                                        TextButton(
                                            onClick = { onSpeakMessage(msg.content) },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        ) {
                                            Text("Speak", color = colors.accentText)
                                        }
                                    }
                                    if (lastUserPrompt != null && (msg.id == lastAssistantId || isError)) {
                                        TextButton(
                                            onClick = { onRetryLastPrompt(lastUserPrompt) },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        ) {
                                            Text("Retry", color = colors.accentText)
                                        }
                                    }
                                }
                                if (msg.id == lastAssistantId && !isSending) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(listOf("Show table", "Pros & cons", "Give examples")) { followUp ->
                                            OutlinedButton(
                                                onClick = { onQuickPrompt(followUp) },
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                            ) {
                                                Text(followUp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (isSending) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(start = 38.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Waiting for ${ai.name}...", color = colors.textSecondary)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskAllWorkspace(
    enabledAis: List<AiEntry>,
    selectedTargetIds: Set<String>,
    pendingQueue: List<AiEntry>,
    sentApiBatchIds: Set<String>,
    onToggleTarget: (String) -> Unit,
    onOpenQueued: (AiEntry) -> Unit,
    onClearQueue: () -> Unit
) {
    val colors = LocalMimirColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MimirCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Select targets to receive prompt",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${enabledAis.count { it.id in selectedTargetIds }} selected",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.accentText
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    enabledAis.forEach { ai ->
                        val picked = ai.id in selectedTargetIds
                        val label = if (ai.accountLabel.isNotBlank()) "${ai.name} (${ai.accountLabel})" else ai.name
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (picked) colors.accentStart.copy(alpha = 0.18f) else colors.background,
                            border = BorderStroke(1.dp, if (picked) colors.accentStart else colors.border),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 104.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Checkbox) { onToggleTarget(ai.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                AiMonogramBadge(label = ai.iconKey, colorHex = ai.colorHex, size = 22.dp)
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (picked) colors.textPrimary else colors.textSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        val apiSentAis = enabledAis.filter { it.id in sentApiBatchIds }
        if (pendingQueue.isNotEmpty() || apiSentAis.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "DISPATCH QUEUE",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textSecondary
                )
                TextButton(
                    onClick = onClearQueue,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Clear queue", color = colors.textSecondary)
                }
            }

            apiSentAis.forEach { ai ->
                MimirCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AiMonogramBadge(label = ai.iconKey, colorHex = ai.colorHex, size = 34.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ai.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            Text(
                                text = "Sent via HTTPS API • Reply saved in chat",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.success.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, colors.success.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = colors.success,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text("Sent", style = MaterialTheme.typography.labelMedium, color = colors.success)
                            }
                        }
                    }
                }
            }

            pendingQueue.forEach { queuedAi ->
                val label = if (queuedAi.accountLabel.isNotBlank()) "${queuedAi.name} (${queuedAi.accountLabel})" else queuedAi.name
                MimirCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AiMonogramBadge(label = queuedAi.iconKey, colorHex = queuedAi.colorHex, size = 34.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            Text(
                                text = "Prompt copied • Open in ${queuedAi.openInMode.label}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                        Button(
                            onClick = { onOpenQueued(queuedAi) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Open")
                        }
                    }
                }
            }
        } else {
            MimirCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "How Ask All works",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "API AIs receive your prompt directly in parallel. Web and Telegram AIs copy your prompt safely to clipboard and give you a 1-tap Open queue below (no auto-typing).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun TwoTierComposerCard(
    prompt: String,
    placeholder: String,
    targetBadge: String,
    isBusy: Boolean,
    onPromptChange: (String) -> Unit,
    onOpenTemplates: () -> Unit,
    onVoiceClick: () -> Unit,
    onCopyClick: () -> Unit,
    onTargetBadgeClick: () -> Unit,
    onSendClick: () -> Unit
) {
    val colors = LocalMimirColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.accentStart.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 28.dp)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (prompt.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = prompt,
                    onValueChange = onPromptChange,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accentStart),
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenTemplates,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.templates_label))
                    }
                    IconButton(
                        onClick = onVoiceClick,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = "Voice prompt input",
                            tint = colors.textSecondary
                        )
                    }
                    IconButton(
                        onClick = onCopyClick,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copy prompt or pick template",
                            tint = colors.textSecondary
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.accentStart.copy(alpha = 0.16f),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onTargetBadgeClick)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = targetBadge,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.accentText,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(colors.accentStart, colors.accentEnd)
                                )
                            )
                            .clickable(enabled = !isBusy, role = Role.Button, onClick = onSendClick)
                            .semantics { contentDescription = "Send prompt" },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Send,
                                contentDescription = null,
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExternalModeLauncherCard(
    ai: AiEntry,
    lastPrompt: String,
    onOpenNow: () -> Unit,
    onSwitchToWebView: () -> Unit
) {
    val colors = LocalMimirColors.current
    val title = if (ai.accountLabel.isNotBlank()) "${ai.name} (${ai.accountLabel})" else ai.name
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.Center
    ) {
        MimirCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AiMonogramBadge(label = ai.iconKey, colorHex = ai.colorHex, size = 44.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary
                        )
                        Text(
                            text = ai.openInMode.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accentText
                        )
                    }
                }
                Text(
                    text = ai.loginNote.ifBlank {
                        "$title is configured to open via ${ai.openInMode.label} so provider login rules work cleanly."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
                if (lastPrompt.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.background,
                        border = BorderStroke(1.dp, colors.border)
                    ) {
                        Text(
                            text = "Ready to copy: ${lastPrompt.take(120)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                GradientPrimaryButton(
                    text = if (lastPrompt.isNotBlank()) {
                        "Copy Prompt & Open ${ai.name}"
                    } else {
                        "Open ${ai.name}"
                    },
                    onClick = onOpenNow,
                    modifier = Modifier.fillMaxWidth()
                )
                if (ai.id != "hermes") {
                    OutlinedButton(
                        onClick = onSwitchToWebView,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Try In-app WebView instead")
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebAiViewport(
    ai: AiEntry,
    webViewPool: MutableMap<String, WebView>,
    webViewLruOrder: MutableList<String>,
    progress: Int,
    errorMessage: String?,
    onProgressChanged: (Int) -> Unit,
    onUrlChanged: (String?, Boolean) -> Unit,
    onErrorChanged: (String?) -> Unit,
    onOpenExternal: (String) -> Unit,
    onSwitchToCustomTab: () -> Unit,
    onRequestFileChooser: (ValueCallback<Array<Uri>>) -> Unit,
    onRequestWebPermission: (PermissionRequest) -> Unit
) {
    val colors = LocalMimirColors.current
    val localContext = LocalContext.current
    val bgArgb = colors.background.toArgb()
    var longPressedImageUrl by remember(ai.id) { mutableStateOf<String?>(null) }

    // Full-bleed edge-to-edge WebView container without SwipeRefreshLayout so SPA chat scrolling never triggers reloads
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }
        if (errorMessage != null) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StateNoticeCard(
                    title = "${ai.name} could not load",
                    message = errorMessage,
                    isError = true,
                    actionLabel = "Retry in WebView",
                    onAction = {
                        onErrorChanged(null)
                        webViewPool[ai.id]?.reload()
                    }
                )
                OutlinedButton(
                    onClick = onSwitchToCustomTab,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open in Chrome Custom Tab")
                }
            }
        }

        // Keyed by AI ID + isolation flag so switching accounts swaps immediately to that account's isolated WebView
        key(ai.id, ai.isolatedProfile) {
            AndroidView(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                factory = { ctx ->
                    val existing = webViewPool[ai.id]
                    val webView = existing ?: WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        setBackgroundColor(bgArgb)
                        isFocusable = true
                        isFocusableInTouchMode = true
                        scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY

                        // Isolate cookie + storage profile per account when enabled and supported
                        val activeCookieManager: CookieManager = runCatching {
                            if (ai.isolatedProfile &&
                                WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
                            ) {
                                val profileName = MimirViewModel.webViewProfileName(ai)
                                ProfileStore.getInstance().getOrCreateProfile(profileName)
                                WebViewCompat.setProfile(this, profileName)
                                ProfileStore.getInstance().getProfile(profileName)?.cookieManager
                                    ?: CookieManager.getInstance()
                            } else {
                                CookieManager.getInstance()
                            }
                        }.getOrDefault(CookieManager.getInstance())

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            allowFileAccess = false
                            allowContentAccess = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            safeBrowsingEnabled = true
                            cacheMode = WebSettings.LOAD_DEFAULT
                            offscreenPreRaster = true
                            setSupportMultipleWindows(true)
                            javaScriptCanOpenWindowsAutomatically = true
                            useWideViewPort = true
                            loadWithOverviewMode = false
                            layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
                            setSupportZoom(true)
                            builtInZoomControls = true
                            displayZoomControls = false
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                isAlgorithmicDarkeningAllowed = colors.isDark
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && colors.isDark) {
                                @Suppress("DEPRECATION")
                                forceDark = WebSettings.FORCE_DARK_ON
                            }
                        }
                        setInitialScale(0)

                        activeCookieManager.setAcceptCookie(true)
                        // Enabled for web AI providers using cross-subdomain auth / Cloudflare session cookies
                        activeCookieManager.setAcceptThirdPartyCookies(this, true)
                        MimirDownloadManager.attachWebViewDownloads(
                            webView = this,
                            context = ctx,
                            cookieManager = activeCookieManager
                        )

                        setOnLongClickListener { view ->
                            val wv = view as? WebView ?: return@setOnLongClickListener false
                            val hit = wv.hitTestResult
                            val extra = hit.extra
                            if ((hit.type == WebView.HitTestResult.IMAGE_TYPE ||
                                    hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) &&
                                !extra.isNullOrBlank()
                            ) {
                                longPressedImageUrl = extra
                                true
                            } else {
                                false
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                onProgressChanged(newProgress)
                                if (newProgress >= 100) {
                                    activeCookieManager.flush()
                                }
                            }

                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>,
                                fileChooserParams: FileChooserParams?
                            ): Boolean {
                                onRequestFileChooser(filePathCallback)
                                return true
                            }

                            override fun onPermissionRequest(request: PermissionRequest?) {
                                if (request == null) return
                                onRequestWebPermission(request)
                            }

                            // Keep target="_blank" citations and popups inside Mimir's fast in-app browser
                            override fun onCreateWindow(
                                view: WebView?,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: Message?
                            ): Boolean {
                                val extraUrl = view?.hitTestResult?.extra
                                if (!extraUrl.isNullOrBlank() &&
                                    (extraUrl.startsWith("http://") || extraUrl.startsWith("https://"))
                                ) {
                                    onOpenExternal(extraUrl)
                                    return false
                                }
                                val transport = resultMsg?.obj as? WebView.WebViewTransport
                                val temp = WebView(ctx).apply {
                                    MimirDownloadManager.attachWebViewDownloads(this, ctx, activeCookieManager)
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            v: WebView?,
                                            req: WebResourceRequest?
                                        ): Boolean {
                                            val next = req?.url?.toString()
                                            if (!next.isNullOrBlank() &&
                                                (next.startsWith("blob:", ignoreCase = true) ||
                                                    next.startsWith("data:", ignoreCase = true))
                                            ) {
                                                MimirDownloadManager.handleWebDownload(
                                                    webView = view,
                                                    context = ctx,
                                                    cookieManager = activeCookieManager,
                                                    url = next,
                                                    userAgent = view?.settings?.userAgentString,
                                                    contentDisposition = null,
                                                    mimeType = null
                                                )
                                            } else if (!next.isNullOrBlank() &&
                                                (next.startsWith("http://") || next.startsWith("https://"))
                                            ) {
                                                onOpenExternal(next)
                                            }
                                            v?.destroy()
                                            return true
                                        }
                                    }
                                }
                                transport?.webView = temp
                                resultMsg?.sendToTarget()
                                return true
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val uri = request?.url ?: return false
                                val scheme = uri.scheme?.lowercase() ?: return false
                                if (scheme == "blob" || scheme == "data") {
                                    MimirDownloadManager.handleWebDownload(
                                        webView = view,
                                        context = ctx,
                                        cookieManager = activeCookieManager,
                                        url = uri.toString(),
                                        userAgent = view?.settings?.userAgentString,
                                        contentDisposition = null,
                                        mimeType = null
                                    )
                                    return true
                                }
                                if (scheme != "http" && scheme != "https") {
                                    onOpenExternal(uri.toString())
                                    return true
                                }
                                val targetHost = uri.host?.lowercase().orEmpty()
                                if (HostMatcher.isGoogleSignInHost(targetHost)) {
                                    onErrorChanged(
                                        "Google Sign-In blocks embedded WebViews (disallowed_useragent). Open ${ai.name} in Chrome Custom Tab to log in."
                                    )
                                    return true
                                }
                                val allowed = HostMatcher.isAllowedWebViewNavigation(targetHost, ai.url)
                                if (!allowed && request.isForMainFrame) {
                                    onOpenExternal(uri.toString())
                                    return true
                                }
                                return false
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    onErrorChanged(error?.description?.toString() ?: "Page failed to load")
                                }
                            }

                            override fun onReceivedHttpError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                errorResponse: WebResourceResponse?
                            ) {
                                if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
                                    onErrorChanged(
                                        "HTTP ${errorResponse?.statusCode}: ${errorResponse?.reasonPhrase ?: "Server error"}"
                                    )
                                }
                            }

                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: SslErrorHandler?,
                                error: SslError?
                            ) {
                                handler?.cancel()
                                onErrorChanged(
                                    "TLS/SSL certificate error (${error?.primaryError}). Connection cancelled for safety."
                                )
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                activeCookieManager.flush()
                                onUrlChanged(url, view?.canGoBack() == true)
                            }

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                onUrlChanged(url, view?.canGoBack() == true)
                            }
                        }

                        loadUrl(ai.url)
                        webViewPool[ai.id] = this
                        webViewLruOrder.add(ai.id)
                    }

                    (webView.parent as? ViewGroup)?.removeView(webView)
                    webView
                },
                update = { webView ->
                    webView.setBackgroundColor(bgArgb)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        webView.settings.isAlgorithmicDarkeningAllowed = colors.isDark
                    }
                }
            )
        }
    }

    longPressedImageUrl?.let { imgUrl ->
        AlertDialog(
            onDismissRequest = { longPressedImageUrl = null },
            title = { Text("Image from ${ai.name}") },
            text = {
                Text(
                    text = imgUrl.take(120),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        MimirDownloadManager.downloadDirectUrl(
                            context = localContext,
                            url = imgUrl,
                            userAgent = webViewPool[ai.id]?.settings?.userAgentString
                        )
                        longPressedImageUrl = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Save to Downloads")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val cm = localContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Image URL", imgUrl))
                        Toast.makeText(localContext, "Image URL copied", Toast.LENGTH_SHORT).show()
                        longPressedImageUrl = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Copy URL")
                }
            }
        )
    }
}
