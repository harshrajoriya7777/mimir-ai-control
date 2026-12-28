package dev.mimir.control.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dev.mimir.control.R
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.local.PinVerifyResult
import dev.mimir.control.data.model.ServerProfile
import dev.mimir.control.data.model.TunnelState
import dev.mimir.control.security.AppLockManager
import dev.mimir.control.ssh.AllowListedCommand
import dev.mimir.control.ssh.KeyValidationResult
import dev.mimir.control.ssh.SshKeyValidator
import dev.mimir.control.ui.MainDestination
import dev.mimir.control.ui.MimirViewModel
import dev.mimir.control.ui.components.GradientPrimaryButton
import dev.mimir.control.ui.components.MimirCard
import dev.mimir.control.ui.components.StateNoticeCard
import dev.mimir.control.ui.components.StatusDot
import dev.mimir.control.ui.components.TailscaleOffBanner
import dev.mimir.control.ui.theme.LocalMimirColors

@Composable
fun ServerControlScreen(
    viewModel: MimirViewModel,
    onSensitiveDialogChanged: (Boolean) -> Unit = {}
) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val tunnelSnapshot by viewModel.tunnelSnapshot.collectAsState()
    val tailscaleState by viewModel.tailscaleState.collectAsState()
    val bannerDismissed by viewModel.tailscaleBannerDismissed.collectAsState()
    val isRechecking by viewModel.isRecheckingTailscale.collectAsState()
    val serverStatuses by viewModel.serverStatuses.collectAsState()
    val commandOutput by viewModel.commandOutput.collectAsState()
    val isRunningCommand by viewModel.isRunningCommand.collectAsState()
    val isServerUnlocked by viewModel.isServerAreaUnlocked.collectAsState()

    var pendingPassphraseBytes by remember { mutableStateOf<Pair<ByteArray, String>?>(null) }
    var passphraseInput by remember { mutableStateOf("") }
    var passphraseError by remember { mutableStateOf<String?>(null) }
    var confirmAction by remember { mutableStateOf<Pair<ServerProfile, AllowListedCommand>?>(null) }
    var pinFallbackInput by remember { mutableStateOf("") }
    var pinFallbackError by remember { mutableStateOf<String?>(null) }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    var showTunnelNotifRationale by remember { mutableStateOf(false) }

    onSensitiveDialogChanged(pendingPassphraseBytes != null || (settings.serverLockEnabled && !isServerUnlocked))

    DisposableEffect(Unit) {
        onDispose { onSensitiveDialogChanged(false) }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.startSshTunnel()
    }

    fun startTunnelWithNotifCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            showTunnelNotifRationale = true
        } else {
            viewModel.startSshTunnel()
        }
    }

    val keyPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.readBytes()
                    ?: error("Could not read file")
                val label = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && idx >= 0) c.getString(idx) else "ssh_key"
                } ?: "ssh_key"

                when (val check = SshKeyValidator.validate(bytes, null)) {
                    is KeyValidationResult.ValidUnencrypted,
                    is KeyValidationResult.ValidDecrypted -> {
                        viewModel.secureVault.saveSshPrivateKey(bytes, label, null)
                        Toast.makeText(context, "Valid SSH key encrypted in Keystore", Toast.LENGTH_SHORT).show()
                    }
                    is KeyValidationResult.NeedsPassphrase -> {
                        pendingPassphraseBytes = bytes to label
                        passphraseInput = ""
                        passphraseError = null
                    }
                    is KeyValidationResult.WrongPassphrase -> {
                        pendingPassphraseBytes = bytes to label
                        passphraseError = "Wrong passphrase"
                    }
                    is KeyValidationResult.Invalid -> {
                        Toast.makeText(context, "Invalid key file: ${check.reason}", Toast.LENGTH_LONG).show()
                    }
                }
            }.onFailure { err ->
                Toast.makeText(context, "Key read error: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    if (settings.serverLockEnabled && !isServerUnlocked) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
                .padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = "Locked",
                tint = colors.accentText,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text("Server Control Locked", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Authenticate to access SSH keys, server tunnels, and gateway controls.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(16.dp))
            GradientPrimaryButton(
                text = stringResource(R.string.unlock_biometrics),
                onClick = {
                    val activity = context as? FragmentActivity
                    if (activity != null) {
                        AppLockManager.authenticate(
                            activity = activity,
                            title = "Unlock Server Control",
                            subtitle = "Confirm identity to manage SSH tunnels and servers",
                            onSuccess = { viewModel.unlockServerArea() },
                            onFallbackToPin = {},
                            onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            if (viewModel.secureVault.hasAppLockPin()) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = pinFallbackInput,
                    onValueChange = { pinFallbackInput = it; pinFallbackError = null },
                    label = { Text("Or enter App PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                pinFallbackError?.let {
                    Text(it, color = colors.error, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        when (val res = viewModel.secureVault.verifyAppLockPinWithBackoff(pinFallbackInput)) {
                            is PinVerifyResult.Success -> {
                                pinFallbackInput = ""
                                viewModel.unlockServerArea()
                            }
                            is PinVerifyResult.Invalid -> {
                                pinFallbackError = if (res.lockoutSeconds > 0) {
                                    "Incorrect PIN. Locked for ${res.lockoutSeconds}s."
                                } else {
                                    "Incorrect PIN (attempt ${res.failedAttempts})."
                                }
                            }
                            is PinVerifyResult.LockedOut -> {
                                pinFallbackError = "Too many attempts. Wait ${res.remainingSeconds}s."
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Verify PIN")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = { showRecoveryDialog = true },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(stringResource(R.string.forgot_pin_recovery))
            }
            TextButton(
                onClick = { viewModel.navigate(MainDestination.HOME) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Back to Home")
            }
        }

        if (showRecoveryDialog) {
            AlertDialog(
                onDismissRequest = { showRecoveryDialog = false },
                title = { Text("PIN Recovery Options") },
                text = {
                    Text("1. Tap 'Unlock with Biometrics' using your phone's fingerprint, face, or screen lock.\n\n2. If biometrics are unavailable and you forgot your PIN, Android Keystore prevents bypassing it. Open App Info > Storage > Clear storage to reset Mimir (keys and logins will need re-entry).")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showRecoveryDialog = false
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            }
                            context.startActivity(intent)
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) { Text("Open App Info") }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showRecoveryDialog = false },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) { Text("Close") }
                }
            )
        }
        return
    }

    val lifeOsServer = settings.servers.firstOrNull { !it.isHermes } ?: Defaults.defaultServers.first()
    val hermesServer = settings.servers.firstOrNull { it.isHermes } ?: Defaults.defaultServers.last()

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
                    onClick = { viewModel.navigate(MainDestination.HOME) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = colors.textPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.server_control_title), style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                    Text(
                        text = "Built-in SSH2 + pinned ED25519 host keys",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
                IconButton(
                    onClick = { viewModel.refreshAllHealth() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Refresh server status",
                        tint = colors.textPrimary
                    )
                }
            }
        }

        // FIX 2.3: Show Tailscale banner on Server Control too when needed
        if (viewModel.shouldShowTailscaleBanner() && !bannerDismissed) {
            item {
                TailscaleOffBanner(
                    isTailscaleInstalled = tailscaleState.isAppInstalled,
                    isTailscaleVpnActive = tailscaleState.isTailscaleVpnActive,
                    isDirectExposed = tailscaleState.isDirectLifeOsExposedOnTailnet,
                    isRechecking = isRechecking,
                    onConnectTailscale = { viewModel.launchTailscaleForConnect(context, null) },
                    onInstallTailscale = { viewModel.launchInstallTailscale(context) },
                    onUseSshTunnel = { startTunnelWithNotifCheck() },
                    onDismiss = { viewModel.dismissTailscaleBannerForSession() }
                )
            }
        }

        if (isRunningCommand || commandOutput != null) {
            item {
                MimirCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isRunningCommand) "Running SSH Command..." else "SSH Command Output",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (isRunningCommand) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                commandOutput?.let { out ->
                                    IconButton(
                                        onClick = {
                                            viewModel.copyToClipboard("SSH Output", out.stdout.ifBlank { out.error ?: out.stderr })
                                            Toast.makeText(context, "Output copied", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ContentCopy,
                                            contentDescription = "Copy SSH output",
                                            tint = colors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                        commandOutput?.let { out ->
                            Text(
                                text = "$ ${out.command}\nExit code: ${out.exitCode}",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                color = colors.accentText
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = colors.background,
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val text = buildString {
                                    if (out.error != null) appendLine("ERROR: ${out.error}")
                                    if (out.stdout.isNotBlank()) appendLine(out.stdout)
                                    if (out.stderr.isNotBlank()) appendLine("STDERR:\n${out.stderr}")
                                    if (isBlank()) append("(no output)")
                                }
                                Text(
                                    text = text.trim(),
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (out.error != null) colors.error else colors.textPrimary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // SSH Key Management Card
        item {
            val hasKey = viewModel.secureVault.hasSshKey()
            val keyLabel = viewModel.secureVault.getSshKeyLabel()
            MimirCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "SSH Private Key (Android Keystore)",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                    Text(
                        text = if (hasKey) {
                            "Imported: ${keyLabel ?: "private key"} (encrypted at rest, never uploaded or exported)"
                        } else {
                            "No SSH key imported yet. Pick your private key from phone storage to connect directly."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { keyPickerLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (hasKey) "Replace Key" else "Import Key")
                        }
                        if (hasKey) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.stopSshTunnel()
                                    viewModel.secureVault.clearSshKey()
                                    Toast.makeText(context, "SSH key removed", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete key")
                            }
                        }
                    }
                }
            }
        }

        // Tunnel Control Card
        item {
            MimirCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val dotColor = when (tunnelSnapshot.state) {
                            TunnelState.CONNECTED -> colors.success
                            TunnelState.CONNECTING, TunnelState.RECONNECTING -> colors.warning
                            TunnelState.ERROR -> colors.error
                            TunnelState.DISCONNECTED -> colors.textSecondary
                        }
                        StatusDot(color = dotColor, description = "Tunnel state ${tunnelSnapshot.state.name}")
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Life OS Port-Forward Tunnel: ${tunnelSnapshot.state.name}",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                    }
                    if (tunnelSnapshot.forwardedPorts.isNotEmpty()) {
                        Text(
                            text = "Active forwards: " + tunnelSnapshot.forwardedPorts.entries.joinToString(", ") {
                                "127.0.0.1:${it.value}->${it.key}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accentText
                        )
                    }
                    tunnelSnapshot.verifiedHostFingerprint?.let { fp ->
                        Text(
                            text = "Verified host key: $fp",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.success
                        )
                    }
                    tunnelSnapshot.errorMessage?.let { err ->
                        StateNoticeCard(title = "Tunnel Error", message = err, isError = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (tunnelSnapshot.state == TunnelState.CONNECTED) {
                            OutlinedButton(
                                onClick = { viewModel.stopSshTunnel() },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Disconnect")
                            }
                        } else {
                            GradientPrimaryButton(
                                text = "Connect Life OS Tunnel",
                                onClick = { startTunnelWithNotifCheck() },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Server Cards + Allow-Listed Commands
        items(listOf(lifeOsServer, hermesServer), key = { it.id }) { server ->
            val st = serverStatuses[server.id]
            val cmds = if (server.isHermes) {
                listOf(
                    AllowListedCommand.HERMES_GATEWAY_STATUS,
                    AllowListedCommand.SYSTEM_STATUS,
                    AllowListedCommand.HERMES_GATEWAY_START,
                    AllowListedCommand.HERMES_GATEWAY_RESTART,
                    AllowListedCommand.HERMES_GATEWAY_STOP
                )
            } else {
                listOf(
                    AllowListedCommand.SYSTEM_STATUS,
                    AllowListedCommand.DOCKER_AND_PORTS,
                    AllowListedCommand.BACKUP_CHECK
                )
            }

            MimirCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val dotColor = when (st?.isReachable) {
                            true -> colors.success
                            false -> colors.error
                            null -> colors.textSecondary
                        }
                        StatusDot(color = dotColor, description = "${server.name} status")
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(server.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            val endpointLabel = if (server.host.isNotBlank()) {
                                "${server.username}@${server.host}:${server.sshPort}"
                            } else {
                                "Host not set (tap Edit to configure)"
                            }
                            Text(
                                text = "$endpointLabel • ${st?.detail ?: "Connect to check"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                    }
                    if (server.pinnedEd25519Fingerprint.isNotBlank()) {
                        Text(
                            text = "Pinned ED25519: ${server.pinnedEd25519Fingerprint}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                    }
                    if (server.backupScheduleNote.isNotBlank()) {
                        Text(
                            text = server.backupScheduleNote,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                    }
                    if (server.isHermes) {
                        Text(
                            text = st?.hermesTelegramPendingNote ?: "Telegram pairing & provider check pending",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.warning
                        )
                        OutlinedButton(
                            onClick = { viewModel.openTelegramBot(context) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Open Hermes in Telegram")
                        }
                    }

                    cmds.forEach { cmd ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (cmd.requiresConfirmation) {
                                        confirmAction = server to cmd
                                    } else {
                                        viewModel.runAllowListedCommand(server, cmd)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp),
                                border = BorderStroke(1.dp, colors.border)
                            ) {
                                Text(cmd.title, color = colors.textPrimary)
                            }
                            IconButton(
                                onClick = {
                                    viewModel.copyToClipboard(cmd.title, cmd.command)
                                    Toast.makeText(context, "Command copied", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy ${cmd.title} command",
                                    tint = colors.textSecondary
                                )
                            }
                        }
                    }

                    TextButton(
                        onClick = { viewModel.openTermiusFallback(context, server) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Outlined.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open in Termius / External SSH (fallback)")
                    }
                }
            }
        }
    }

    pendingPassphraseBytes?.let { (bytes, label) ->
        AlertDialog(
            onDismissRequest = { pendingPassphraseBytes = null },
            title = { Text("Passphrase Required: $label") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This private key is encrypted. Enter its passphrase to verify and store it in Android Keystore.")
                    OutlinedTextField(
                        value = passphraseInput,
                        onValueChange = { passphraseInput = it; passphraseError = null },
                        label = { Text("Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    passphraseError?.let {
                        Text(it, color = colors.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (val res = SshKeyValidator.validate(bytes, passphraseInput)) {
                            is KeyValidationResult.ValidDecrypted,
                            is KeyValidationResult.ValidUnencrypted -> {
                                viewModel.secureVault.saveSshPrivateKey(bytes, label, passphraseInput)
                                pendingPassphraseBytes = null
                                passphraseInput = ""
                                passphraseError = null
                                Toast.makeText(context, "SSH key encrypted in Keystore", Toast.LENGTH_SHORT).show()
                            }
                            is KeyValidationResult.WrongPassphrase,
                            is KeyValidationResult.NeedsPassphrase -> {
                                passphraseError = "Incorrect passphrase"
                            }
                            is KeyValidationResult.Invalid -> {
                                passphraseError = res.reason
                            }
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Verify & Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingPassphraseBytes = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    confirmAction?.let { (server, cmd) ->
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            title = { Text("Confirm ${cmd.title}") },
            text = {
                Text("Run on ${server.name} (${server.host})?\n\n${cmd.command}")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmAction = null
                        viewModel.runAllowListedCommand(server, cmd)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Run")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmAction = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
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
