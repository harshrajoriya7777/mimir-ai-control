package dev.mimir.control.ui.components

import android.annotation.SuppressLint
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.mimir.control.data.model.MimirTaskRun
import dev.mimir.control.network.DetectedVideoStream
import dev.mimir.control.network.DownloadStatus
import dev.mimir.control.network.HlsVariantOption
import dev.mimir.control.network.MimirDownloadManager
import dev.mimir.control.network.VideoStreamHelper
import dev.mimir.control.ui.theme.LocalMimirColors
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder

const val MIMIR_BROWSER_HOME_URL = "mimir://home"

enum class BrowserSearchEngine(val label: String, val queryPrefix: String) {
    GOOGLE("Google", "https://www.google.com/search?q="),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=")
}

private data class QuickBookmark(val title: String, val domainHint: String, val url: String)

private val defaultBookmarks = listOf(
    QuickBookmark("Google", "google.com", "https://www.google.com"),
    QuickBookmark("DuckDuckGo", "duckduckgo.com", "https://duckduckgo.com"),
    QuickBookmark("YouTube", "youtube.com", "https://m.youtube.com"),
    QuickBookmark("GitHub", "github.com", "https://github.com"),
    QuickBookmark("Wikipedia", "en.wikipedia.org", "https://en.wikipedia.org"),
    QuickBookmark("Hugging Face", "huggingface.co", "https://huggingface.co"),
    QuickBookmark("Claude", "claude.ai", "https://claude.ai"),
    QuickBookmark("Perplexity", "perplexity.ai", "https://www.perplexity.ai")
)

private class BrowserWebHolder {
    var webView: WebView? = null
    var lastRequestedNonce: Int = -1
}

private class DomVideoBridge(
    private val onFound: (List<DetectedVideoStream>) -> Unit
) {
    @JavascriptInterface
    fun onDomVideosJson(rawJson: String) {
        runCatching {
            val arr = Json.parseToJsonElement(rawJson).jsonArray
            val parsed = arr.mapNotNull { elem ->
                val obj = elem.jsonObject
                val u = VideoStreamHelper.normalizeStreamUrl(obj["url"]?.jsonPrimitive?.content.orEmpty())
                val label = obj["label"]?.jsonPrimitive?.content
                val vw = obj["width"]?.jsonPrimitive?.intOrNull
                val vh = obj["height"]?.jsonPrimitive?.intOrNull
                val dur = obj["duration"]?.jsonPrimitive?.doubleOrNull
                val resHint = VideoStreamHelper.formatResolution(vw, vh)
                if ((u.startsWith("http://") || u.startsWith("https://")) &&
                    VideoStreamHelper.looksLikePlayableVideoUrl(u)
                ) {
                    VideoStreamHelper.classifyStream(
                        rawUrl = u,
                        titleHint = label,
                        sourceLabel = "Page video",
                        resolutionHint = resHint,
                        durationHint = dur
                    )
                } else {
                    null
                }
            }
            if (parsed.isNotEmpty()) {
                Handler(Looper.getMainLooper()).post { onFound(parsed) }
            }
        }
    }
}

private fun normalizeBrowserInput(
    raw: String,
    engine: BrowserSearchEngine = BrowserSearchEngine.GOOGLE
): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.equals(MIMIR_BROWSER_HOME_URL, ignoreCase = true)) {
        return MIMIR_BROWSER_HOME_URL
    }
    if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        return trimmed
    }
    if (!trimmed.contains(" ") && trimmed.contains(".")) {
        return "https://$trimmed"
    }
    val encoded = URLEncoder.encode(trimmed, "UTF-8")
    return "${engine.queryPrefix}$encoded"
}

/**
 * Lightweight hardware-accelerated built-in browser with reliable Google/DuckDuckGo search,
 * live multi-site video stream detection & download (MP4 / WebM / non-DRM HLS), and Mimir Task return bar.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppBrowserOverlay(
    initialUrl: String,
    activeTask: MimirTaskRun? = null,
    readClipboard: (() -> String)? = null,
    onCaptureTaskOutput: ((String) -> Unit)? = null,
    onDismissTask: (() -> Unit)? = null,
    onClose: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onOpenSystemBrowser: (String) -> Unit
) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val bgArgb = colors.background.toArgb()
    val holder = remember(initialUrl) { BrowserWebHolder() }

    var searchEngine by remember { mutableStateOf(BrowserSearchEngine.GOOGLE) }
    var currentUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var navRequest by remember(initialUrl) {
        mutableStateOf(if (initialUrl == MIMIR_BROWSER_HOME_URL) null else initialUrl to 0)
    }
    var navCounter by remember(initialUrl) { mutableIntStateOf(1) }
    var addressInput by remember(initialUrl) {
        mutableStateOf(if (initialUrl == MIMIR_BROWSER_HOME_URL) "" else initialUrl)
    }
    var editingAddress by remember(initialUrl) { mutableStateOf(false) }
    var pageTitle by remember(initialUrl) { mutableStateOf("") }
    var lastTopPageBaseUrl by remember(initialUrl) { mutableStateOf("") }
    var progress by remember(initialUrl) { mutableIntStateOf(0) }
    var errorMsg by remember(initialUrl) { mutableStateOf<String?>(null) }
    var canGoBack by remember(initialUrl) { mutableStateOf(false) }
    var canGoForward by remember(initialUrl) { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var pendingFileChooser by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var longPressedImageUrl by remember { mutableStateOf<String?>(null) }
    var showVideoSheet by remember { mutableStateOf(false) }
    var showDownloadsSheet by remember { mutableStateOf(false) }
    var dismissedBannerId by remember { mutableStateOf<String?>(null) }
    var rescanNonce by remember { mutableIntStateOf(0) }
    var showPreviewsInSheet by remember { mutableStateOf(false) }
    var captureDialogInitialText by remember { mutableStateOf<String?>(null) }
    val detectedVideos = remember(initialUrl) { mutableStateListOf<DetectedVideoStream>() }
    val pairedAudioByAssetId = remember(initialUrl) { mutableStateMapOf<String, String>() }
    val probedVideoMetadata = remember(initialUrl) { mutableStateMapOf<String, DetectedVideoStream>() }
    val selectedVariantByUrl = remember(initialUrl) { mutableStateMapOf<String, HlsVariantOption>() }
    val downloadTasks by MimirDownloadManager.downloadTasks.collectAsState()
    val bannerTask = downloadTasks.firstOrNull {
        it.status == DownloadStatus.DOWNLOADING ||
            it.status == DownloadStatus.SAVING ||
            (it.id != dismissedBannerId &&
                (it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.FAILED))
    }

    val addressFocusRequester = remember { FocusRequester() }
    val isOnStartPage = currentUrl == MIMIR_BROWSER_HOME_URL

    val fileChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        pendingFileChooser?.onReceiveValue(uris.toTypedArray())
        pendingFileChooser = null
    }

    fun recordAudioIfMeta(rawUrl: String) {
        val pair = VideoStreamHelper.extractMetaAudioTrack(rawUrl) ?: return
        val (assetId, cleanAudioUrl) = pair
        pairedAudioByAssetId[assetId] = cleanAudioUrl
        var changed = false
        for (i in detectedVideos.indices) {
            val item = detectedVideos[i]
            if (item.assetGroupId == assetId && item.pairedAudioUrl != cleanAudioUrl) {
                detectedVideos[i] = item.copy(pairedAudioUrl = cleanAudioUrl)
                probedVideoMetadata[item.url]?.let { probed ->
                    probedVideoMetadata[item.url] = probed.copy(pairedAudioUrl = cleanAudioUrl)
                }
                changed = true
            }
        }
        if (changed) {
            val resorted = VideoStreamHelper.sortStreamsByPriority(detectedVideos.toList())
            detectedVideos.clear()
            detectedVideos.addAll(resorted)
        }
    }

    fun addDetectedVideo(stream: DetectedVideoStream) {
        val withAudio = if (stream.pairedAudioUrl == null && stream.assetGroupId != null) {
            val audioUrl = pairedAudioByAssetId[stream.assetGroupId]
            if (audioUrl != null) stream.copy(pairedAudioUrl = audioUrl) else stream
        } else {
            stream
        }
        val existingIdx = detectedVideos.indexOfFirst { it.url == withAudio.url }
        if (existingIdx >= 0) {
            val prev = detectedVideos[existingIdx]
            if ((prev.referer == null && withAudio.referer != null) ||
                (prev.pairedAudioUrl == null && withAudio.pairedAudioUrl != null)
            ) {
                detectedVideos[existingIdx] = withAudio.copy(
                    referer = withAudio.referer ?: prev.referer,
                    pairedAudioUrl = withAudio.pairedAudioUrl ?: prev.pairedAudioUrl
                )
            }
            return
        }
        val combined = VideoStreamHelper.sortStreamsByPriority(
            listOf(withAudio) + detectedVideos
        ).take(40)
        detectedVideos.clear()
        detectedVideos.addAll(combined)
    }

    fun handleInterceptedMediaRequest(request: WebResourceRequest?) {
        val rawReqUrl = request?.url?.toString().orEmpty()
        if (rawReqUrl.isBlank()) return
        val audioPair = VideoStreamHelper.extractMetaAudioTrack(rawReqUrl)
        if (audioPair != null) {
            Handler(Looper.getMainLooper()).post {
                recordAudioIfMeta(rawReqUrl)
            }
            return
        }
        val reqUrl = VideoStreamHelper.normalizeStreamUrl(rawReqUrl)
        val reqHeaders = request?.requestHeaders.orEmpty()
        val acceptHeader = reqHeaders["Accept"] ?: reqHeaders["accept"]
        if (VideoStreamHelper.looksLikePlayableVideoUrl(reqUrl, acceptHint = acceptHeader)) {
            val reqReferer = reqHeaders["Referer"] ?: reqHeaders["referer"]
            val reqOrigin = reqHeaders["Origin"] ?: reqHeaders["origin"]
            val isHlsByAccept = acceptHeader?.contains("mpegurl", ignoreCase = true) == true
            val classified = VideoStreamHelper.classifyStream(
                rawUrl = reqUrl,
                titleHint = pageTitle,
                sourceLabel = "Live network",
                mimeHint = if (isHlsByAccept) "application/vnd.apple.mpegurl" else null,
                referer = reqReferer ?: currentUrl,
                origin = reqOrigin
            )
            Handler(Looper.getMainLooper()).post {
                addDetectedVideo(classified)
            }
        }
    }

    fun scanActivePageForVideos() {
        val wv = holder.webView ?: return
        wv.evaluateJavascript(VideoStreamHelper.DOM_VIDEO_SCAN_JS, null)
    }

    LaunchedEffect(editingAddress) {
        if (editingAddress) {
            runCatching { addressFocusRequester.requestFocus() }
        }
    }

    // Drive explicit loadUrl safely outside AndroidView factory/update lifecycle
    LaunchedEffect(navRequest, isOnStartPage) {
        val req = navRequest ?: return@LaunchedEffect
        val (targetUrl, nonce) = req
        if (!isOnStartPage && targetUrl != MIMIR_BROWSER_HOME_URL && holder.lastRequestedNonce != nonce) {
            val wv = holder.webView
            if (wv != null) {
                holder.lastRequestedNonce = nonce
                wv.loadUrl(targetUrl)
            }
        }
    }

    fun navigateTo(input: String) {
        val resolved = normalizeBrowserInput(input, searchEngine)
        editingAddress = false
        errorMsg = null
        detectedVideos.clear()
        pairedAudioByAssetId.clear()
        currentUrl = resolved
        if (resolved == MIMIR_BROWSER_HOME_URL) {
            navRequest = null
            addressInput = ""
            pageTitle = ""
            progress = 0
            canGoBack = false
            canGoForward = false
        } else {
            addressInput = resolved
            val nextNonce = navCounter + 1
            navCounter = nextNonce
            navRequest = resolved to nextNonce
            holder.webView?.let { wv ->
                holder.lastRequestedNonce = nextNonce
                wv.loadUrl(resolved)
            }
        }
    }

    fun pullSelectionOrClipboard() {
        val clip = readClipboard?.invoke().orEmpty()
        val wv = holder.webView
        if (wv != null && !isOnStartPage) {
            wv.evaluateJavascript("(window.getSelection ? window.getSelection().toString() : '')") { raw ->
                val selected = raw
                    ?.trim()
                    ?.removeSurrounding("\"")
                    ?.replace("\\n", "\n")
                    ?.replace("\\\"", "\"")
                    ?.trim()
                    .orEmpty()
                captureDialogInitialText = selected.ifBlank { clip }
            }
        } else {
            captureDialogInitialText = clip
        }
    }

    BackHandler {
        val wv = holder.webView
        if (editingAddress) {
            editingAddress = false
        } else if (!isOnStartPage && wv != null && wv.canGoBack()) {
            wv.goBack()
        } else if (!isOnStartPage && initialUrl == MIMIR_BROWSER_HOME_URL) {
            navigateTo(MIMIR_BROWSER_HOME_URL)
        } else {
            onClose()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
            // Top Toolbar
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
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close browser",
                            tint = colors.textPrimary
                        )
                    }

                    // Address / Search Pill (clickable ONLY when not editing so typing/pasting never resets)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.background,
                        border = BorderStroke(1.dp, if (editingAddress) colors.accentStart else colors.border),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .padding(vertical = 3.dp)
                            .let { mod ->
                                if (!editingAddress) {
                                    mod.clickable {
                                        addressInput = if (isOnStartPage) "" else currentUrl
                                        editingAddress = true
                                    }
                                } else {
                                    mod
                                }
                            }
                    ) {
                        if (editingAddress) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    if (addressInput.isEmpty()) {
                                        Text(
                                            text = "Search ${searchEngine.label} or type URL...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.textSecondary
                                        )
                                    }
                                    BasicTextField(
                                        value = addressInput,
                                        onValueChange = { next ->
                                            if (next.contains('\n')) {
                                                navigateTo(next.replace("\n", ""))
                                            } else {
                                                addressInput = next
                                            }
                                        },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                                        cursorBrush = SolidColor(colors.accentStart),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(
                                            onSearch = { navigateTo(addressInput) },
                                            onGo = { navigateTo(addressInput) },
                                            onDone = { navigateTo(addressInput) },
                                            onSend = { navigateTo(addressInput) }
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(addressFocusRequester)
                                            .onPreviewKeyEvent { ev ->
                                                if (ev.type == KeyEventType.KeyUp &&
                                                    (ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                                                ) {
                                                    navigateTo(addressInput)
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                    )
                                }
                                if (addressInput.isNotEmpty()) {
                                    Text(
                                        text = "Clear",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.textSecondary,
                                        modifier = Modifier
                                            .clickable { addressInput = "" }
                                            .padding(horizontal = 6.dp)
                                    )
                                }
                                Text(
                                    text = "Go",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.accentText,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { navigateTo(addressInput) }
                                        .padding(start = 6.dp)
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isOnStartPage) {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Search or enter URL",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else {
                                    val isHttps = currentUrl.startsWith("https://", ignoreCase = true)
                                    if (isHttps) {
                                        Icon(
                                            imageVector = Icons.Outlined.Lock,
                                            contentDescription = "HTTPS",
                                            tint = colors.success,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (pageTitle.isNotBlank()) {
                                            Text(
                                                text = pageTitle,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        val displayHost = runCatching { currentUrl.toUri().host }
                                            .getOrNull()?.removePrefix("www.") ?: currentUrl
                                        Text(
                                            text = displayHost,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            if (isOnStartPage) {
                                editingAddress = true
                            } else {
                                errorMsg = null
                                holder.webView?.reload()
                            }
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Reload",
                            tint = colors.textPrimary
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "Browser menu",
                                tint = colors.textPrimary
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Browser Home") },
                                leadingIcon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    navigateTo(MIMIR_BROWSER_HOME_URL)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Fetch Live Videos (${detectedVideos.size})") },
                                leadingIcon = { Icon(Icons.Outlined.Movie, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    scanActivePageForVideos()
                                    showVideoSheet = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Downloads (${downloadTasks.size})") },
                                leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    showDownloadsSheet = true
                                }
                            )
                            if (!isOnStartPage) {
                                DropdownMenuItem(
                                    text = { Text("Copy link") },
                                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onCopyUrl(currentUrl)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Open in system browser") },
                                    onClick = {
                                        menuExpanded = false
                                        onOpenSystemBrowser(currentUrl)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (activeTask != null && onCaptureTaskOutput != null) {
                ActiveTaskCaptureBar(
                    task = activeTask,
                    onPullOutput = { pullSelectionOrClipboard() },
                    onDismiss = { onDismissTask?.invoke() }
                )
            }

            if (!isOnStartPage && progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }

            if (errorMsg != null && !isOnStartPage) {
                Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    StateNoticeCard(
                        title = "Page load notice",
                        message = errorMsg!!,
                        isError = true,
                        actionLabel = "Retry",
                        onAction = {
                            errorMsg = null
                            holder.webView?.reload()
                        }
                    )
                }
            }

            if (isOnStartPage) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.linearGradient(listOf(colors.accentStart, colors.accentEnd))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mimir Fast Browser",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Search web, download files & fetch live site videos",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BrowserSearchEngine.entries.forEach { engine ->
                            FilterChip(
                                selected = searchEngine == engine,
                                onClick = { searchEngine = engine },
                                label = { Text("Search: ${engine.label}") },
                                modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = addressInput,
                            onValueChange = { next ->
                                if (next.contains('\n')) {
                                    navigateTo(next.replace("\n", ""))
                                } else {
                                    addressInput = next
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyUp &&
                                        (ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                                    ) {
                                        navigateTo(addressInput)
                                        true
                                    } else {
                                        false
                                    }
                                },
                            placeholder = { Text("Search web or URL", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = null,
                                    tint = colors.textSecondary
                                )
                            },
                            trailingIcon = {
                                if (addressInput.isNotEmpty()) {
                                    IconButton(onClick = { addressInput = "" }) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Clear",
                                            tint = colors.textSecondary
                                        )
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { navigateTo(addressInput) },
                                onGo = { navigateTo(addressInput) },
                                onDone = { navigateTo(addressInput) },
                                onSend = { navigateTo(addressInput) }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = colors.surface,
                                unfocusedContainerColor = colors.surface,
                                focusedBorderColor = colors.accentStart,
                                unfocusedBorderColor = colors.border,
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary
                            )
                        )
                        Button(
                            onClick = {
                                if (addressInput.isNotBlank()) {
                                    navigateTo(addressInput)
                                } else {
                                    navigateTo(searchEngine.queryPrefix.substringBefore("/search").substringBefore("/?"))
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 52.dp)
                        ) {
                            Text("Go")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Quick Sites",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                        OutlinedButton(
                            onClick = { MimirDownloadManager.openDownloadsFolder(context) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Downloads")
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        defaultBookmarks.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { bm ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = colors.surface,
                                        border = BorderStroke(1.dp, colors.border),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 56.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { navigateTo(bm.url) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(colors.accentStart.copy(alpha = 0.14f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Language,
                                                    contentDescription = null,
                                                    tint = colors.accentText,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = bm.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = colors.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = bm.domainHint,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                                if (rowItems.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            } else {
                AndroidView(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setLayerType(View.LAYER_TYPE_HARDWARE, null)
                            setBackgroundColor(bgArgb)
                            isFocusable = true
                            isFocusableInTouchMode = true

                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                allowFileAccess = false
                                allowContentAccess = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                safeBrowsingEnabled = true
                                cacheMode = WebSettings.LOAD_DEFAULT
                                offscreenPreRaster = true
                                useWideViewPort = true
                                loadWithOverviewMode = false
                                mediaPlaybackRequiresUserGesture = false
                                layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
                                setSupportZoom(true)
                                builtInZoomControls = true
                                displayZoomControls = false
                                setSupportMultipleWindows(true)
                                javaScriptCanOpenWindowsAutomatically = true
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    isAlgorithmicDarkeningAllowed = colors.isDark
                                }
                            }
                            setInitialScale(0)

                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                            runCatching {
                                android.webkit.ServiceWorkerController.getInstance().setServiceWorkerClient(
                                    object : android.webkit.ServiceWorkerClient() {
                                        override fun shouldInterceptRequest(request: WebResourceRequest?): WebResourceResponse? {
                                            handleInterceptedMediaRequest(request)
                                            return super.shouldInterceptRequest(request)
                                        }
                                    }
                                )
                            }

                            MimirDownloadManager.attachWebViewDownloads(
                                webView = this,
                                context = ctx,
                                cookieManager = cm
                            )
                            addJavascriptInterface(
                                DomVideoBridge { streams ->
                                    streams.forEach { addDetectedVideo(it) }
                                },
                                "MimirVideoBridge"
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
                                    progress = newProgress
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (!title.isNullOrBlank()) pageTitle = title
                                }

                                override fun onShowFileChooser(
                                    webView: WebView?,
                                    filePathCallback: ValueCallback<Array<Uri>>,
                                    fileChooserParams: FileChooserParams?
                                ): Boolean {
                                    pendingFileChooser = filePathCallback
                                    fileChooserLauncher.launch(arrayOf("*/*"))
                                    return true
                                }

                                override fun onCreateWindow(
                                    view: WebView?,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: Message?
                                ): Boolean {
                                    // Block background/popunder ad windows triggered when tapping video players
                                    val hitTest = view?.hitTestResult
                                    val isExplicitAnchor = hitTest?.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                                        hitTest?.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                                    val targetUrl = hitTest?.extra
                                    if (!isUserGesture || isDialog || !isExplicitAnchor || targetUrl.isNullOrBlank()) {
                                        Toast.makeText(ctx, "Blocked popup redirect", Toast.LENGTH_SHORT).show()
                                        return false
                                    }
                                    val targetHost = runCatching { targetUrl.toUri().host.orEmpty() }.getOrDefault("")
                                    val currentHost = runCatching { currentUrl.toUri().host.orEmpty() }.getOrDefault("")
                                    if ((targetUrl.startsWith("http://") || targetUrl.startsWith("https://")) &&
                                        targetHost.isNotBlank() &&
                                        (targetHost == currentHost || targetHost.endsWith(".$currentHost"))
                                    ) {
                                        view.loadUrl(targetUrl)
                                    } else {
                                        Toast.makeText(ctx, "Blocked external popup redirect", Toast.LENGTH_SHORT).show()
                                    }
                                    return false
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(
                                    view: WebView?,
                                    url: String?,
                                    favicon: android.graphics.Bitmap?
                                ) {
                                    val cleanBase = url?.substringBefore('#').orEmpty()
                                    if (cleanBase.isNotBlank() &&
                                        cleanBase != lastTopPageBaseUrl &&
                                        (cleanBase.startsWith("http://") || cleanBase.startsWith("https://"))
                                    ) {
                                        lastTopPageBaseUrl = cleanBase
                                        errorMsg = null
                                        detectedVideos.clear()
                                        pairedAudioByAssetId.clear()
                                        probedVideoMetadata.clear()
                                        selectedVariantByUrl.clear()
                                    }
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    handleInterceptedMediaRequest(request)
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val u = request?.url?.toString() ?: return false
                                    if (u.startsWith("blob:", ignoreCase = true) ||
                                        u.startsWith("data:", ignoreCase = true)
                                    ) {
                                        MimirDownloadManager.handleWebDownload(
                                            webView = view,
                                            context = ctx,
                                            cookieManager = cm,
                                            url = u,
                                            userAgent = view?.settings?.userAgentString,
                                            contentDisposition = null,
                                            mimeType = null
                                        )
                                        return true
                                    }
                                    return !(u.startsWith("http://") || u.startsWith("https://"))
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank() && currentUrl != MIMIR_BROWSER_HOME_URL) {
                                        currentUrl = url
                                        addressInput = url
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                    cm.flush()
                                    view?.evaluateJavascript(VideoStreamHelper.DOM_VIDEO_SCAN_JS, null)
                                }

                                override fun doUpdateVisitedHistory(
                                    view: WebView?,
                                    url: String?,
                                    isReload: Boolean
                                ) {
                                    if (!url.isNullOrBlank() && currentUrl != MIMIR_BROWSER_HOME_URL) {
                                        currentUrl = url
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        errorMsg = error?.description?.toString() ?: "Failed to load page"
                                    }
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    errorResponse: WebResourceResponse?
                                ) {
                                    val code = errorResponse?.statusCode ?: 0
                                    if (request?.isForMainFrame == true && code >= 500) {
                                        errorMsg = "HTTP $code: ${errorResponse?.reasonPhrase ?: "Server error"}"
                                    }
                                }

                                override fun onReceivedSslError(
                                    view: WebView?,
                                    handler: SslErrorHandler?,
                                    error: SslError?
                                ) {
                                    handler?.cancel()
                                    val errHost = error?.url?.let { runCatching { it.toUri().host.orEmpty() }.getOrDefault("") }.orEmpty()
                                    val pageHost = runCatching { currentUrl.toUri().host.orEmpty() }.getOrDefault("")
                                    if (errHost.isBlank() || pageHost.isBlank() || errHost == pageHost || errHost.endsWith(".$pageHost")) {
                                        errorMsg = "TLS/SSL certificate error blocked for safety."
                                    }
                                }
                            }

                            holder.webView = this
                            val initialTarget = navRequest?.first ?: currentUrl
                            if (initialTarget != MIMIR_BROWSER_HOME_URL) {
                                holder.lastRequestedNonce = navRequest?.second ?: 0
                                loadUrl(initialTarget)
                            }
                        }
                    },
                    update = { webView ->
                        holder.webView = webView
                        webView.setBackgroundColor(bgArgb)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            webView.settings.isAlgorithmicDarkeningAllowed = colors.isDark
                        }
                        val req = navRequest
                        if (req != null &&
                            req.first != MIMIR_BROWSER_HOME_URL &&
                            holder.lastRequestedNonce != req.second
                        ) {
                            holder.lastRequestedNonce = req.second
                            webView.loadUrl(req.first)
                        }
                    },
                    onRelease = { wv ->
                        runCatching {
                            wv.onPause()
                            wv.destroy()
                        }
                        if (holder.webView === wv) {
                            holder.webView = null
                            holder.lastRequestedNonce = -1
                        }
                    }
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = bannerTask != null,
                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
            ) {
                bannerTask?.let { active ->
                    ActiveDownloadBanner(
                        task = active,
                        onOpenDetails = { showDownloadsSheet = true },
                        onCancel = { MimirDownloadManager.cancelDownload(active.id, context) },
                        onOpenSaved = { MimirDownloadManager.openSavedDownload(context, active) },
                        onDismiss = { dismissedBannerId = active.id }
                    )
                }
            }

            // Bottom Browser Controls (Back, Forward, Home, Fetch Videos, Downloads)
            if (!isOnStartPage) {
                Surface(
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.border)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                val wv = holder.webView
                                if (wv != null && wv.canGoBack()) {
                                    wv.goBack()
                                } else if (initialUrl == MIMIR_BROWSER_HOME_URL) {
                                    navigateTo(MIMIR_BROWSER_HOME_URL)
                                }
                            },
                            enabled = canGoBack || initialUrl == MIMIR_BROWSER_HOME_URL,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                                tint = if (canGoBack || initialUrl == MIMIR_BROWSER_HOME_URL) {
                                    colors.textPrimary
                                } else {
                                    colors.textSecondary.copy(alpha = 0.4f)
                                }
                            )
                        }
                        IconButton(
                            onClick = { holder.webView?.goForward() },
                            enabled = canGoForward,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = "Forward",
                                tint = if (canGoForward) colors.textPrimary else colors.textSecondary.copy(alpha = 0.4f)
                            )
                        }
                        IconButton(
                            onClick = { navigateTo(MIMIR_BROWSER_HOME_URL) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Home,
                                contentDescription = "Browser Home",
                                tint = colors.textPrimary
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (detectedVideos.isNotEmpty()) {
                                colors.accentStart.copy(alpha = if (colors.isDark) 0.22f else 0.14f)
                            } else {
                                colors.background
                            },
                            border = BorderStroke(
                                1.dp,
                                if (detectedVideos.isNotEmpty()) colors.accentStart.copy(alpha = 0.5f) else colors.border
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    scanActivePageForVideos()
                                    showVideoSheet = true
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Movie,
                                    contentDescription = "Fetch Videos",
                                    tint = if (detectedVideos.isNotEmpty()) colors.accentText else colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (detectedVideos.isNotEmpty()) {
                                        "Videos (${detectedVideos.size})"
                                    } else {
                                        "Videos"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (detectedVideos.isNotEmpty()) colors.accentText else colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        IconButton(
                            onClick = { showDownloadsSheet = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = "Downloads",
                                tint = if (downloadTasks.any {
                                        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.SAVING
                                    }) {
                                    colors.accentText
                                } else {
                                    colors.textPrimary
                                }
                            )
                        }
                    }
                }
            }
    }

    if (showVideoSheet) {
        val currentUa = holder.webView?.settings?.userAgentString
        LaunchedEffect(showVideoSheet, detectedVideos.size, rescanNonce) {
            val targets = detectedVideos
                .filter { !probedVideoMetadata.containsKey(it.url) }
                .take(12)
            if (targets.isNotEmpty()) {
                coroutineScope {
                    targets.map { target ->
                        async {
                            val updated = MimirDownloadManager.probeVideoMetadata(
                                stream = target,
                                userAgent = currentUa,
                                fallbackReferer = currentUrl
                            )
                            probedVideoMetadata[target.url] = updated
                            if (updated.variants.isNotEmpty() && !selectedVariantByUrl.containsKey(target.url)) {
                                selectedVariantByUrl[target.url] = updated.variants.first()
                            }
                        }
                    }.awaitAll()
                }
            }
        }

        val enrichedList = VideoStreamHelper.sortStreamsByPriority(
            detectedVideos.map { raw ->
                val base = probedVideoMetadata[raw.url] ?: raw
                val audio = raw.pairedAudioUrl ?: raw.assetGroupId?.let { pairedAudioByAssetId[it] }
                if (audio != null && base.pairedAudioUrl != audio) base.copy(pairedAudioUrl = audio) else base
            }
        )
        val fullStreams = enrichedList.filter { !it.isPreview }
        val previewStreams = enrichedList.filter { it.isPreview }
        val visibleStreams = when {
            fullStreams.isEmpty() -> previewStreams
            showPreviewsInSheet -> enrichedList
            else -> fullStreams
        }
        val activeHost = runCatching { currentUrl.toUri().host }
            .getOrNull()?.removePrefix("www.") ?: currentUrl
        val isProbingAny = visibleStreams.any { !it.isMetadataProbed }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = { showVideoSheet = false },
            sheetState = sheetState,
            containerColor = colors.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Video Downloads",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        val countSummary = buildString {
                            append(activeHost)
                            append(" · ")
                            append(enrichedList.size)
                            append(if (enrichedList.size == 1) " stream" else " streams")
                        }
                        Text(
                            text = countSummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = {
                            probedVideoMetadata.clear()
                            rescanNonce++
                            scanActivePageForVideos()
                            Toast.makeText(context, "Scanning page for video streams...", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Rescan")
                    }
                    IconButton(
                        onClick = {
                            showVideoSheet = false
                            showDownloadsSheet = true
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = "Open Downloads",
                            tint = colors.textPrimary
                        )
                    }
                }

                if (isProbingAny && visibleStreams.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = colors.accentStart,
                            trackColor = colors.border
                        )
                        Text(
                            text = "Checking size & quality",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                    }
                }

                if (fullStreams.isNotEmpty() && previewStreams.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !showPreviewsInSheet,
                            onClick = { showPreviewsInSheet = false },
                            label = { Text("Main videos (${fullStreams.size})") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.accentStart.copy(alpha = 0.14f),
                                selectedLabelColor = colors.accentText
                            ),
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                        )
                        FilterChip(
                            selected = showPreviewsInSheet,
                            onClick = { showPreviewsInSheet = true },
                            label = { Text("Include clips (${enrichedList.size})") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.accentStart.copy(alpha = 0.14f),
                                selectedLabelColor = colors.accentText
                            ),
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                        )
                    }
                }

                if (visibleStreams.isEmpty()) {
                    val siteNote = VideoStreamHelper.siteCompatibilityNotice(currentUrl)
                    StateNoticeCard(
                        title = "No downloadable streams detected",
                        message = siteNote ?: "Start playing the video in the page, then tap Rescan. Supports MP4, WebM, and unencrypted HLS playlists.",
                        actionLabel = "Rescan",
                        onAction = {
                            probedVideoMetadata.clear()
                            rescanNonce++
                            scanActivePageForVideos()
                        }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(visibleStreams, key = { it.url }) { stream ->
                            val selectedVariant = selectedVariantByUrl[stream.url]
                            val effectiveResolution = selectedVariant?.label ?: stream.resolutionLabel
                            val effectiveSizeBytes = selectedVariant?.estimatedSizeBytes ?: stream.sizeBytes
                            val effectiveSizeText = when {
                                stream.drmReason != null -> "Protected"
                                stream.isLive -> "Live stream"
                                effectiveSizeBytes != null -> VideoStreamHelper.formatFileSize(
                                    effectiveSizeBytes,
                                    estimated = stream.isEstimatedSize || selectedVariant != null
                                ) ?: "Size unknown"
                                !stream.isMetadataProbed -> "Checking..."
                                else -> "Size unknown"
                            }
                            val durationText = VideoStreamHelper.formatDuration(stream.durationSeconds)
                            val streamHost = runCatching { stream.url.toUri().host }
                                .getOrNull()?.removePrefix("www.") ?: "CDN"

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.background,
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = stream.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                // Quality / resolution readout
                                                if (!effectiveResolution.isNullOrBlank()) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = colors.accentStart.copy(alpha = if (colors.isDark) 0.22f else 0.14f)
                                                    ) {
                                                        Text(
                                                            text = effectiveResolution,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = colors.accentText,
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                        )
                                                    }
                                                }
                                                // Byte size readout
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = colors.surfaceElevated
                                                ) {
                                                    Text(
                                                        text = effectiveSizeText,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = colors.textPrimary,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                    )
                                                }
                                                // Format + Audio + Duration
                                                val formatText = if (stream.isHls) {
                                                    "HLS"
                                                } else if (!stream.pairedAudioUrl.isNullOrBlank()) {
                                                    "${stream.formatLabel} + Audio"
                                                } else {
                                                    stream.formatLabel
                                                }
                                                val metaTail = buildList {
                                                    add(formatText)
                                                    if (durationText != null) add(durationText)
                                                }.joinToString(" · ")
                                                Text(
                                                    text = metaTail,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.textSecondary,
                                                    modifier = Modifier.padding(vertical = 3.dp)
                                                )
                                            }

                                            Text(
                                                text = "$streamHost · ${stream.sourceLabel}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        if (stream.drmReason != null) {
                                            OutlinedButton(
                                                onClick = {},
                                                enabled = false,
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                            ) {
                                                Text("DRM")
                                            }
                                        } else {
                                            Button(
                                                onClick = {
                                                    val downloadTarget = if (selectedVariant != null) {
                                                        stream.copy(
                                                            url = selectedVariant.url,
                                                            resolutionLabel = selectedVariant.label
                                                        )
                                                    } else {
                                                        stream
                                                    }
                                                    MimirDownloadManager.downloadVideoStream(
                                                        context = context,
                                                        stream = downloadTarget,
                                                        userAgent = currentUa,
                                                        referer = currentUrl
                                                    )
                                                    showVideoSheet = false
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (stream.isPreview) colors.surfaceElevated else colors.accentStart,
                                                    contentColor = if (stream.isPreview) colors.textPrimary else Color.White
                                                ),
                                                shape = RoundedCornerShape(12.dp),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Download,
                                                    contentDescription = "Save video",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Save")
                                            }
                                        }
                                    }

                                    if (stream.variants.size > 1) {
                                        HorizontalDivider(color = colors.border.copy(alpha = 0.6f))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            stream.variants.forEach { variant ->
                                                val isChosen = selectedVariant?.url == variant.url
                                                val vSize = VideoStreamHelper.formatFileSize(
                                                    variant.estimatedSizeBytes,
                                                    estimated = true
                                                )
                                                val chipLabel = if (vSize != null) {
                                                    "${variant.label} ($vSize)"
                                                } else {
                                                    variant.label
                                                }
                                                FilterChip(
                                                    selected = isChosen,
                                                    onClick = { selectedVariantByUrl[stream.url] = variant },
                                                    label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = colors.accentStart.copy(alpha = 0.16f),
                                                        selectedLabelColor = colors.accentText
                                                    ),
                                                    modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val activeCaptureTask = activeTask
    val initialCapture = captureDialogInitialText
    if (activeCaptureTask != null && initialCapture != null && onCaptureTaskOutput != null) {
        CaptureTaskOutputDialog(
            task = activeCaptureTask,
            initialCapturedText = initialCapture,
            onConfirm = { output ->
                captureDialogInitialText = null
                onCaptureTaskOutput(output)
            },
            onDismiss = { captureDialogInitialText = null }
        )
    }

    longPressedImageUrl?.let { imgUrl ->
        AlertDialog(
            onDismissRequest = { longPressedImageUrl = null },
            title = { Text("Image options") },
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
                            context = context,
                            url = imgUrl,
                            userAgent = holder.webView?.settings?.userAgentString,
                            referer = currentUrl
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
                        onCopyUrl(imgUrl)
                        longPressedImageUrl = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Copy URL")
                }
            }
        )
    }

    if (showDownloadsSheet) {
        DownloadsManagerBottomSheet(
            tasks = downloadTasks,
            onDismiss = { showDownloadsSheet = false },
            onCancelTask = { id -> MimirDownloadManager.cancelDownload(id, context) },
            onOpenTask = { item -> MimirDownloadManager.openSavedDownload(context, item) },
            onClearFinished = { MimirDownloadManager.clearFinishedDownloads() },
            onOpenSystemFolder = { MimirDownloadManager.openDownloadsFolder(context) }
        )
    }
}
