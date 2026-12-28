package dev.mimir.control.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.view.ViewGroup
import android.webkit.CookieManager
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import dev.mimir.control.R
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.model.ActivePath
import dev.mimir.control.data.model.LifeOsService
import dev.mimir.control.data.model.TunnelState
import dev.mimir.control.network.HostMatcher
import dev.mimir.control.network.MimirDownloadManager
import dev.mimir.control.ui.MainDestination
import dev.mimir.control.ui.MimirViewModel
import dev.mimir.control.ui.components.GradientPrimaryButton
import dev.mimir.control.ui.components.MimirCard
import dev.mimir.control.ui.components.StateNoticeCard
import dev.mimir.control.ui.components.StatusDot
import dev.mimir.control.ui.components.TailscaleOffBanner
import dev.mimir.control.ui.theme.LocalMimirColors

@Composable
fun LifeOsScreen(viewModel: MimirViewModel) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val tunnelSnapshot by viewModel.tunnelSnapshot.collectAsState()
    val tailscaleState by viewModel.tailscaleState.collectAsState()
    val bannerDismissed by viewModel.tailscaleBannerDismissed.collectAsState()
    val isRechecking by viewModel.isRecheckingTailscale.collectAsState()
    val serviceHealth by viewModel.serviceHealth.collectAsState()
    val activeService by viewModel.activeLifeOsService.collectAsState()
    var showTunnelNotifRationale by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.startSshTunnel()
    }

    fun startTunnelWithNotifPermissionCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            showTunnelNotifRationale = true
        } else {
            viewModel.startSshTunnel()
        }
    }

    val visibleServices = remember(settings.showVaultwarden) {
        Defaults.defaultLifeOsServices.filter { it.isVisible || settings.showVaultwarden }
    }

    if (activeService != null) {
        val svc = activeService!!
        val url = viewModel.resolveServiceUrl(svc)
        if (url != null) {
            LifeOsWebViewport(
                service = svc,
                url = url,
                onBack = { viewModel.closeActiveLifeOsService() },
                onCopyUsername = { uname ->
                    viewModel.copyToClipboard("${svc.name} username", uname)
                    Toast.makeText(context, "Copied username \"$uname\"", Toast.LENGTH_SHORT).show()
                },
                onOpenCustomTab = { viewModel.openCustomTab(context, url) },
                onOpenExternal = { extUrl -> viewModel.openCustomTab(context, extUrl) }
            )
            return
        }
    }

    val activePath = viewModel.activePathForLifeOs()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        viewModel.closeActiveLifeOsService()
                        viewModel.navigate(MainDestination.HOME)
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = colors.textPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.life_os_title), style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                    Text(
                        text = when (activePath) {
                            ActivePath.TAILSCALE -> "Connected via Tailscale"
                            ActivePath.SSH_TUNNEL -> "Connected via built-in SSH tunnel"
                            ActivePath.NONE -> "Private services require Tailscale or SSH tunnel"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (activePath == ActivePath.NONE) colors.warning else colors.success
                    )
                }
                IconButton(
                    onClick = { viewModel.refreshAllHealth() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Refresh Life OS status",
                        tint = colors.textPrimary
                    )
                }
            }
        }

        if (viewModel.shouldShowTailscaleBanner() && !bannerDismissed) {
            item {
                TailscaleOffBanner(
                    isTailscaleInstalled = tailscaleState.isAppInstalled,
                    isTailscaleVpnActive = tailscaleState.isTailscaleVpnActive,
                    isDirectExposed = tailscaleState.isDirectLifeOsExposedOnTailnet,
                    isRechecking = isRechecking,
                    onConnectTailscale = { viewModel.launchTailscaleForConnect(context, activeService) },
                    onInstallTailscale = { viewModel.launchInstallTailscale(context) },
                    onUseSshTunnel = {
                        if (viewModel.secureVault.hasSshKey()) {
                            startTunnelWithNotifPermissionCheck()
                        } else {
                            viewModel.navigate(MainDestination.SERVER_CONTROL)
                        }
                    },
                    onDismiss = { viewModel.dismissTailscaleBannerForSession() }
                )
            }
        }

        item {
            MimirCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.VpnKey,
                            contentDescription = null,
                            tint = colors.accentText
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Built-in SSH Tunnel (${tunnelSnapshot.state.name})",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    tunnelSnapshot.errorMessage?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodyMedium, color = colors.error)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (tunnelSnapshot.state == TunnelState.CONNECTED) {
                            OutlinedButton(
                                onClick = { viewModel.stopSshTunnel() },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Disconnect Tunnel")
                            }
                        } else {
                            GradientPrimaryButton(
                                text = if (viewModel.secureVault.hasSshKey()) {
                                    "Connect SSH Tunnel"
                                } else {
                                    "Import SSH Key"
                                },
                                onClick = {
                                    if (viewModel.secureVault.hasSshKey()) {
                                        startTunnelWithNotifPermissionCheck()
                                    } else {
                                        viewModel.navigate(MainDestination.SERVER_CONTROL)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedButton(
                            onClick = { viewModel.navigate(MainDestination.SERVER_CONTROL) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Server Control")
                        }
                    }
                }
            }
        }

        items(visibleServices, key = { it.id }) { svc ->
            val health = serviceHealth[svc.id]
            val dotColor = when (health?.isReachable) {
                true -> colors.success
                false -> colors.error
                null -> colors.textSecondary
            }
            val resolvedUrl = viewModel.resolveServiceUrl(svc)
            MimirCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { viewModel.openLifeOsService(svc) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusDot(color = dotColor, description = "${svc.name} status")
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${svc.name} (${svc.subtitle})",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                        val hint = if (svc.loginUsernameHint.isNotBlank()) {
                            " • User: ${svc.loginUsernameHint}"
                        } else {
                            ""
                        }
                        Text(
                            text = "Port ${svc.remotePort}$hint • ${health?.detail ?: "Tap to connect & open"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }
                    Text(
                        text = if (resolvedUrl != null) health?.metricText ?: "Open" else "Connect",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accentText
                    )
                }
            }
        }

        item {
            MimirCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Life OS Setup Notes",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Configure your server IP/hostname and SSH key in Server Control, or connect via Tailscale.\n" +
                            "• Memos (5230), Vikunja (3456), DeepTutor (3782), and Dashboard (8080) are proxied safely over the encrypted tunnel.\n" +
                            "• Radicale (5232) uses your server htpasswd/CalDAV credentials if configured.\n" +
                            "• Vaultwarden (8222) is hidden by default and can be toggled in Settings.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            }
        }
    }

    if (showTunnelNotifRationale) {
        AlertDialog(
            onDismissRequest = { showTunnelNotifRationale = false },
            title = { Text("Show Tunnel Status Notification?") },
            text = {
                Text("Android displays a persistent notification while your SSH tunnel foreground service is running so you can see connection state and disconnect anytime.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTunnelNotifRationale = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.startSshTunnel()
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Allow & Connect") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showTunnelNotifRationale = false
                        viewModel.startSshTunnel()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Skip") }
            }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LifeOsWebViewport(
    service: LifeOsService,
    url: String,
    onBack: () -> Unit,
    onCopyUsername: (String) -> Unit,
    onOpenCustomTab: () -> Unit,
    onOpenExternal: (String) -> Unit
) {
    val colors = LocalMimirColors.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var pendingFileChooser by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        pendingFileChooser?.onReceiveValue(uris.toTypedArray())
        pendingFileChooser = null
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onBack()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back to Life OS Hub",
                    tint = colors.textPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(service.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                Text(url, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            }
            if (service.loginUsernameHint.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.accentStart),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    onClick = { onCopyUsername(service.loginUsernameHint) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copy username",
                            tint = colors.accentText,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = service.loginUsernameHint,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textPrimary
                        )
                    }
                }
            }
            IconButton(onClick = onOpenCustomTab, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Outlined.OpenInBrowser,
                    contentDescription = "Open in browser tab",
                    tint = colors.textPrimary
                )
            }
        }

        if (loadError != null) {
            Box(modifier = Modifier.padding(16.dp)) {
                StateNoticeCard(
                    title = "${service.name} unreachable",
                    message = loadError!!,
                    isError = true,
                    actionLabel = "Retry",
                    onAction = {
                        loadError = null
                        webViewRef?.reload()
                    }
                )
            }
        }

        androidx.compose.runtime.key(service.id, url) {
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
                        setBackgroundColor(colors.background.toArgb())
                        isFocusable = true
                        isFocusableInTouchMode = true
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            allowFileAccess = false
                            allowContentAccess = false
                            safeBrowsingEnabled = true
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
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
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(this, false)
                    MimirDownloadManager.attachWebViewDownloads(this, ctx, cm)

                    webChromeClient = object : WebChromeClient() {
                        override fun onShowFileChooser(
                            webView: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>,
                            fileChooserParams: FileChooserParams?
                        ): Boolean {
                            pendingFileChooser?.onReceiveValue(null)
                            pendingFileChooser = filePathCallback
                            fileChooserLauncher.launch(arrayOf("*/*"))
                            return true
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val reqUri = request?.url ?: return false
                            // Restrict Life OS WebView navigation strictly to the service origin
                            if (!HostMatcher.isSameOrigin(reqUri.toString(), url)) {
                                if (request.isForMainFrame) {
                                    onOpenExternal(reqUri.toString())
                                }
                                return true
                            }
                            return false
                        }

                        override fun onPageFinished(view: WebView?, pageUrl: String?) {
                            CookieManager.getInstance().flush()
                            if (service.loginUsernameHint.isNotBlank()) {
                                val safeUser = service.loginUsernameHint.replace("'", "")
                                val js = """
                                    (function() {
                                      var inputs = document.querySelectorAll('input[name="username"], input[autocomplete="username"], input[type="text"]');
                                      if (inputs.length > 0 && !inputs[0].value) {
                                        var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                                        setter.call(inputs[0], '$safeUser');
                                        inputs[0].dispatchEvent(new Event('input', { bubbles: true }));
                                      }
                                    })();
                                """.trimIndent()
                                view?.evaluateJavascript(js, null)
                            }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true) {
                                loadError = error?.description?.toString() ?: "Connection failed"
                            }
                        }

                        override fun onReceivedHttpError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            errorResponse: WebResourceResponse?
                        ) {
                            if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 500) {
                                loadError = "HTTP ${errorResponse?.statusCode}"
                            }
                        }

                        override fun onReceivedSslError(
                            view: WebView?,
                            handler: SslErrorHandler?,
                            error: SslError?
                        ) {
                            handler?.cancel()
                            loadError = "TLS certificate error. Blocked."
                        }
                    }
                    loadUrl(url)
                    webViewRef = this
                }
            }
            )
        }
    }
}
