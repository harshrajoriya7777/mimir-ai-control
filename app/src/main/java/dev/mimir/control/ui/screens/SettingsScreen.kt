package dev.mimir.control.ui.screens

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import dev.mimir.control.BuildConfig
import dev.mimir.control.R
import dev.mimir.control.data.backup.BackupImportPreview
import dev.mimir.control.data.legal.LegalContent
import dev.mimir.control.data.model.AccentPalette
import dev.mimir.control.data.model.AiCategory
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.ConnectionPathPreference
import dev.mimir.control.data.model.OpenInMode
import dev.mimir.control.data.model.PromptTemplate
import dev.mimir.control.data.model.ThemeMode
import dev.mimir.control.security.AppLockManager
import dev.mimir.control.ui.MainDestination
import dev.mimir.control.ui.MimirViewModel
import dev.mimir.control.ui.components.MimirCard
import dev.mimir.control.ui.components.MimirLogoMark
import dev.mimir.control.ui.theme.LocalMimirColors
import dev.mimir.control.ui.theme.parseHexColor
import kotlinx.coroutines.launch
import java.util.UUID

private val editSwatches = listOf("#C2410C", "#047857", "#1D4ED8", "#6D28D9", "#BE185D", "#0F766E", "#B45309")
private val editIcons = listOf("AI", "🤖", "✨", "💻", "🔎", "🎨", "🎙️", "⚡", "M")

@Composable
fun SettingsScreen(
    viewModel: MimirViewModel,
    initialSection: String = "",
    onSensitiveDialogChanged: (Boolean) -> Unit = {}
) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsState()
    val allAis by viewModel.allAis.collectAsState()
    val templates by viewModel.templates.collectAsState()
    val updateStatus by viewModel.updateCheckStatus.collectAsState()
    val availableUpdate by viewModel.availableUpdate.collectAsState()
    val isServerUnlocked by viewModel.isServerAreaUnlocked.collectAsState()

    var settingsQuery by remember { mutableStateOf("") }

    var showThemeDialog by remember { mutableStateOf(false) }
    var showAccentDialog by remember { mutableStateOf(false) }
    var showPathDialog by remember { mutableStateOf(false) }
    var showTimeoutDialog by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showUpdatesDialog by remember { mutableStateOf(false) }

    var showManageAisDialog by remember(initialSection) { mutableStateOf(initialSection == "manage_ais") }
    var showTemplatesDialog by remember { mutableStateOf(false) }
    var showServersDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showClearDataConfirm by remember { mutableStateOf(false) }
    var showImportWarningDialog by remember { mutableStateOf(false) }
    var pendingImportPreview by remember { mutableStateOf<BackupImportPreview?>(null) }
    var pinInput by remember { mutableStateOf("") }
    var updateUrlInput by remember(settings.updateManifestUrl) { mutableStateOf(settings.updateManifestUrl) }

    onSensitiveDialogChanged(showServersDialog || showManageAisDialog || showPinDialog || pendingImportPreview != null)

    DisposableEffect(Unit) {
        onDispose { onSensitiveDialogChanged(false) }
    }

    fun runWithServerLock(action: () -> Unit) {
        if (!settings.serverLockEnabled || isServerUnlocked) {
            action()
            return
        }
        val activity = context as? FragmentActivity
        if (activity != null) {
            AppLockManager.authenticate(
                activity = activity,
                title = "Unlock Sensitive Settings",
                subtitle = "Confirm identity to edit servers, keys, or backups",
                onSuccess = {
                    viewModel.unlockServerArea()
                    action()
                },
                onFallbackToPin = {
                    viewModel.navigate(MainDestination.SERVER_CONTROL)
                },
                onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
            )
        } else {
            viewModel.navigate(MainDestination.SERVER_CONTROL)
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val raw = viewModel.exportBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(raw.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(
                    context,
                    "Backup exported (API keys, SSH keys & cookies excluded)",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                val res = viewModel.previewBackupImport(raw)
                res.onSuccess { preview ->
                    pendingImportPreview = preview
                }.onFailure { err ->
                    Toast.makeText(context, "Restore rejected: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val q = settingsQuery.trim().lowercase()
    fun matches(vararg terms: String): Boolean =
        q.isEmpty() || terms.any { it.lowercase().contains(q) }

    val timeoutLabel = when (settings.autoLockTimeoutSeconds) {
        0 -> "Immediate"
        60 -> "1 minute"
        300 -> "5 minutes"
        900 -> "15 minutes"
        else -> "${settings.autoLockTimeoutSeconds}s"
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Modern Settings Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Mimir AI Control v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }
                    MimirLogoMark(size = 40.dp)
                }

                // Clean Settings Search Pill
                OutlinedTextField(
                    value = settingsQuery,
                    onValueChange = { settingsQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search settings...", color = colors.textSecondary) },
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.textSecondary)
                    },
                    trailingIcon = {
                        if (settingsQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { settingsQuery = "" },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear", tint = colors.textSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.accentStart,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    )
                )
            }
        }

        // Group 1: Appearance
        if (matches("appearance", "theme", "light", "dark", "color", "accent", "copper")) {
            item {
                SettingsCategoryTitle("Appearance")
                SettingsGroupCard {
                    if (matches("theme", "light", "dark", "system", "appearance")) {
                        SettingsListRow(
                            icon = Icons.Outlined.DarkMode,
                            iconTint = colors.accentStart,
                            title = "Theme",
                            subtitle = settings.themeMode.label,
                            onClick = { showThemeDialog = true }
                        )
                    }
                    if (matches("accent", "color", "palette", "copper", "appearance")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.ColorLens,
                            iconTint = parseHexColor(settings.accentPalette.startHex),
                            title = "Accent Colour",
                            subtitle = settings.accentPalette.label,
                            trailingBadgeColor = parseHexColor(settings.accentPalette.startHex),
                            onClick = { showAccentDialog = true }
                        )
                    }
                }
            }
        }

        // Group 2: AI Workspaces & Browser
        if (matches("ai", "account", "template", "browser", "cookie", "cache", "webview")) {
            item {
                SettingsCategoryTitle("AI & Built-in Browser")
                SettingsGroupCard {
                    if (matches("manage", "ai", "account")) {
                        SettingsListRow(
                            icon = Icons.Outlined.SmartToy,
                            iconTint = Color(0xFF047857),
                            title = "Manage AIs & Multi-Accounts",
                            subtitle = "${allAis.count { it.isEnabled }} enabled • Reorder or add accounts",
                            onClick = { showManageAisDialog = true }
                        )
                    }
                    if (matches("template", "prompt", "ask all")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.AutoAwesome,
                            iconTint = Color(0xFFB45309),
                            title = "Prompt Templates",
                            subtitle = "${templates.size} saved prompts",
                            onClick = { showTemplatesDialog = true }
                        )
                    }
                    if (matches("browser", "web", "open")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.Language,
                            iconTint = Color(0xFF1D4ED8),
                            title = "Built-in Fast Browser",
                            subtitle = "Open in-app browser manually without Chrome",
                            onClick = { viewModel.openManualBrowser() }
                        )
                    }
                    if (matches("cookie", "cache", "clear", "webview")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.DeleteOutline,
                            iconTint = Color(0xFFB91C1C),
                            title = "Clear WebView Data",
                            subtitle = "Log out all WebView accounts & clear cache",
                            onClick = { showClearDataConfirm = true }
                        )
                    }
                }
            }
        }

        // Group 3: Servers, Network & Notifications
        if (matches("server", "ssh", "tailscale", "vaultwarden", "ntfy", "network", "path")) {
            item {
                SettingsCategoryTitle("Servers & Network")
                SettingsGroupCard {
                    if (matches("path", "tailscale", "tunnel", "network")) {
                        SettingsListRow(
                            icon = Icons.Outlined.Route,
                            iconTint = Color(0xFF1D4ED8),
                            title = "Connection Path",
                            subtitle = settings.preferredPath.label,
                            onClick = { showPathDialog = true }
                        )
                    }
                    if (matches("tailscale", "remind")) {
                        InsetSettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Outlined.Tune,
                            iconTint = Color(0xFF0F766E),
                            title = "Tailscale Reminder Banner",
                            subtitle = "Show quick prompt when Tailscale is off",
                            checked = settings.remindTailscale,
                            onCheckedChange = { viewModel.setRemindTailscale(it) }
                        )
                    }
                    if (matches("vaultwarden", "hidden")) {
                        InsetSettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Outlined.VisibilityOff,
                            iconTint = Color(0xFF6D28D9),
                            title = "Show Vaultwarden in Life OS",
                            subtitle = "Disabled by default",
                            checked = settings.showVaultwarden,
                            onCheckedChange = { viewModel.setShowVaultwarden(it) }
                        )
                    }
                    if (matches("server", "profile", "ip", "port", "fingerprint")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.Dns,
                            iconTint = colors.accentStart,
                            title = "Server Profiles",
                            subtitle = "${settings.servers.size} servers • Host, SSH port, Tailscale",
                            onClick = { runWithServerLock { showServersDialog = true } }
                        )
                    }
                    if (matches("ssh", "control", "command", "hermes")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.Tune,
                            iconTint = Color(0xFF047857),
                            title = "Server Control & SSH Commands",
                            subtitle = "Run diagnostics, manage keys & tunnel",
                            onClick = { viewModel.navigate(MainDestination.SERVER_CONTROL) }
                        )
                    }
                    if (matches("ntfy", "notification", "alert")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.Notifications,
                            iconTint = Color(0xFFC2410C),
                            title = "ntfy Topic & Alerts",
                            subtitle = settings.ntfyTopic.ifBlank { "No topic configured" },
                            onClick = { viewModel.navigate(MainDestination.NTFY) }
                        )
                    }
                }
            }
        }

        // Group 4: Security & App Lock
        if (matches("lock", "pin", "biometric", "security", "screenshot", "flag_secure", "timeout")) {
            item {
                SettingsCategoryTitle("Security & Privacy")
                SettingsGroupCard {
                    if (matches("lock", "biometric", "launch")) {
                        SettingsSwitchRow(
                            icon = Icons.Outlined.Lock,
                            iconTint = Color(0xFFC2410C),
                            title = "App Launch Lock",
                            subtitle = "Require biometrics or PIN when opening Mimir",
                            checked = settings.appLockEnabled,
                            onCheckedChange = { viewModel.setAppLockEnabled(it) }
                        )
                    }
                    if (matches("server", "api", "lock", "security")) {
                        InsetSettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Outlined.Security,
                            iconTint = Color(0xFF1D4ED8),
                            title = "Lock Sensitive Areas",
                            subtitle = "Protect Server Control, API keys & backups",
                            checked = settings.serverLockEnabled,
                            onCheckedChange = { viewModel.setServerLockEnabled(it) }
                        )
                    }
                    if (matches("screenshot", "flag_secure", "block")) {
                        InsetSettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Outlined.Security,
                            iconTint = Color(0xFF0F766E),
                            title = "Block Screenshots (FLAG_SECURE)",
                            subtitle = "Hide sensitive screens from recents & capture",
                            checked = settings.flagSecureSensitive,
                            onCheckedChange = { viewModel.setFlagSecure(it) }
                        )
                    }
                    if (matches("timeout", "lock")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.Timer,
                            iconTint = Color(0xFF57534E),
                            title = "Auto-Lock Timeout",
                            subtitle = timeoutLabel,
                            onClick = { showTimeoutDialog = true }
                        )
                    }
                    if (matches("pin", "key", "password")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.Key,
                            iconTint = Color(0xFFB45309),
                            title = if (viewModel.secureVault.hasAppLockPin()) "Change App Lock PIN" else "Set App Lock PIN",
                            subtitle = if (viewModel.secureVault.hasAppLockPin()) "PIN saved in Android Keystore" else "Fallback unlock when biometrics unavailable",
                            onClick = {
                                pinInput = ""
                                showPinDialog = true
                            }
                        )
                    }
                }
            }
        }

        // Group 5: Data, Updates & About
        if (matches("backup", "restore", "export", "import", "update", "privacy", "wizard", "about")) {
            item {
                SettingsCategoryTitle("Data, Updates & About")
                SettingsGroupCard {
                    if (matches("export", "backup")) {
                        SettingsListRow(
                            icon = Icons.Outlined.Backup,
                            iconTint = Color(0xFF047857),
                            title = "Export JSON Backup",
                            subtitle = "Saves AI tabs, templates & servers (no secrets)",
                            onClick = { exportBackupLauncher.launch("mimir-control-backup.json") }
                        )
                    }
                    if (matches("restore", "import", "backup")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.Restore,
                            iconTint = Color(0xFF1D4ED8),
                            title = "Restore JSON Backup",
                            subtitle = "Validates URLs & shows security diff first",
                            onClick = { runWithServerLock { showImportWarningDialog = true } }
                        )
                    }
                    if (matches("update", "version", "manifest")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.SystemUpdate,
                            iconTint = colors.accentStart,
                            title = "App Updates",
                            subtitle = updateStatus ?: "v${BuildConfig.VERSION_NAME} • Tap to check or set manifest URL",
                            onClick = { showUpdatesDialog = true }
                        )
                    }
                    if (matches("privacy", "about", "policy", "safety")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.Policy,
                            iconTint = Color(0xFF57534E),
                            title = "Privacy Policy & Data Safety",
                            subtitle = "Zero analytics, local Keystore encryption",
                            onClick = { showPrivacyDialog = true }
                        )
                    }
                    if (matches("wizard", "setup", "onboarding")) {
                        InsetSettingsDivider()
                        SettingsListRow(
                            icon = Icons.Outlined.Tune,
                            iconTint = Color(0xFF6D28D9),
                            title = "Re-run Setup Wizard",
                            subtitle = "Walk through key import, Tailscale & AI picker",
                            onClick = { viewModel.setWizardCompleted(false) }
                        )
                    }
                }
            }
        }
    }

    // Theme Picker Dialog
    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Theme Mode") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable {
                                    viewModel.setThemeMode(mode)
                                    showThemeDialog = false
                                }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.themeMode == mode,
                                onClick = {
                                    viewModel.setThemeMode(mode)
                                    showThemeDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(mode.label, color = colors.textPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showThemeDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Close") }
            }
        )
    }

    // Accent Palette Picker Dialog
    if (showAccentDialog) {
        AlertDialog(
            onDismissRequest = { showAccentDialog = false },
            title = { Text("Accent Colour") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AccentPalette.entries.forEach { pal ->
                        val selected = settings.accentPalette == pal
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    viewModel.setAccentPalette(pal)
                                    showAccentDialog = false
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(parseHexColor(pal.startHex), parseHexColor(pal.endHex))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = pal.label,
                                color = colors.textPrimary,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showAccentDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Close") }
            }
        )
    }

    // Connection Path Picker Dialog
    if (showPathDialog) {
        AlertDialog(
            onDismissRequest = { showPathDialog = false },
            title = { Text("Preferred Connection Path") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ConnectionPathPreference.entries.forEach { pref ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable {
                                    viewModel.setPreferredPath(pref)
                                    showPathDialog = false
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.preferredPath == pref,
                                onClick = {
                                    viewModel.setPreferredPath(pref)
                                    showPathDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(pref.label, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showPathDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Close") }
            }
        )
    }

    // Auto-Lock Timeout Picker Dialog
    if (showTimeoutDialog) {
        AlertDialog(
            onDismissRequest = { showTimeoutDialog = false },
            title = { Text("Auto-Lock Timeout") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(0 to "Immediate", 60 to "1 minute", 300 to "5 minutes", 900 to "15 minutes").forEach { (sec, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable {
                                    viewModel.setAutoLockTimeoutSeconds(sec)
                                    showTimeoutDialog = false
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.autoLockTimeoutSeconds == sec,
                                onClick = {
                                    viewModel.setAutoLockTimeoutSeconds(sec)
                                    showTimeoutDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label, color = colors.textPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showTimeoutDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Close") }
            }
        )
    }

    // App Lock PIN Setter Dialog
    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text(if (viewModel.secureVault.hasAppLockPin()) "Change App Lock PIN" else "Set App Lock PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Stored salted SHA-256 inside Android Keystore. Used if biometric unlock is unavailable.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it },
                        label = { Text("Enter 4+ digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = pinInput.length >= 4,
                    onClick = {
                        viewModel.secureVault.setAppLockPin(pinInput)
                        pinInput = ""
                        showPinDialog = false
                        Toast.makeText(context, "PIN saved in Android Keystore", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Save PIN") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPinDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    // App Updates Dialog
    if (showUpdatesDialog) {
        AlertDialog(
            onDismissRequest = { showUpdatesDialog = false },
            title = { Text("App Updates") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = updateUrlInput,
                        onValueChange = { updateUrlInput = it },
                        label = { Text("Update manifest HTTPS URL (blank = manual)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    updateStatus?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.accentText)
                    }
                    availableUpdate?.let { manifest ->
                        Button(
                            onClick = { viewModel.downloadAndPromptInstall(context, manifest) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Download & Verify v${manifest.versionName}")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.checkForUpdates(updateUrlInput) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Check Now") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showUpdatesDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Close") }
            }
        )
    }

    // Manage AIs & Multi-Accounts Dialog
    if (showManageAisDialog) {
        var editingAi by remember { mutableStateOf<AiEntry?>(null) }
        val sortedAll = remember(allAis) { allAis.sortedWith(compareBy<AiEntry> { !it.isEnabled }.thenBy { it.sortOrder }) }

        AlertDialog(
            onDismissRequest = { showManageAisDialog = false },
            title = { Text("Manage AIs") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            viewModel.restoreDefaultAis()
                            Toast.makeText(context, "Default AIs restored", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Restore Default AIs")
                    }
                    LazyColumn(
                        modifier = Modifier.height(340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(sortedAll, key = { it.id }) { ai ->
                            MimirCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            val acctSuffix = if (ai.accountLabel.isNotBlank()) " (${ai.accountLabel})" else ""
                                            Text("${ai.name}$acctSuffix", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                            Text(
                                                text = "${ai.category.label} • ${ai.openInMode.label} • ${if (ai.isEnabled) "Shown" else "Hidden"}${if (ai.isolatedProfile) " • Isolated" else ""}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.textSecondary
                                            )
                                        }
                                        Switch(
                                            checked = ai.isEnabled,
                                            onCheckedChange = { viewModel.toggleAiEnabled(ai, it) }
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (ai.isEnabled) {
                                            IconButton(
                                                onClick = { viewModel.moveVisibleAiOrder(ai, -1) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move ${ai.name} up")
                                            }
                                            IconButton(
                                                onClick = { viewModel.moveVisibleAiOrder(ai, 1) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move ${ai.name} down")
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                viewModel.duplicateAiAccount(
                                                    source = ai,
                                                    accountLabel = "Account ${sortedAll.count { it.name == ai.name } + 1}",
                                                    openMode = if (ai.openInMode == OpenInMode.TELEGRAM_APP) OpenInMode.TELEGRAM_APP else OpenInMode.WEBVIEW,
                                                    selectImmediately = false
                                                )
                                                Toast.makeText(context, "Added second ${ai.name} account with isolated session", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Add another account for ${ai.name}")
                                        }
                                        IconButton(
                                            onClick = {
                                                if (ai.providerType == AiProviderType.OPENAI_API) {
                                                    runWithServerLock { editingAi = ai }
                                                } else {
                                                    editingAi = ai
                                                }
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Outlined.Edit, contentDescription = "Edit ${ai.name}")
                                        }
                                        IconButton(
                                            onClick = { viewModel.deleteAi(ai.id) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete ${ai.name}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showManageAisDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Done") }
            }
        )

        editingAi?.let { target ->
            var editName by remember(target.id) { mutableStateOf(target.name) }
            var editUrl by remember(target.id) { mutableStateOf(target.url) }
            var editCategory by remember(target.id) { mutableStateOf(target.category) }
            var editColor by remember(target.id) { mutableStateOf(target.colorHex) }
            var editIcon by remember(target.id) { mutableStateOf(target.iconKey) }
            var editOpenMode by remember(target.id) { mutableStateOf(target.openInMode) }
            var editApiBase by remember(target.id) { mutableStateOf(target.apiBaseUrl) }
            var editApiModel by remember(target.id) { mutableStateOf(target.apiModel) }
            var editApiKey by remember(target.id) { mutableStateOf("") }
            var editAccountLabel by remember(target.id) { mutableStateOf(target.accountLabel) }
            var editIsolatedProfile by remember(target.id) { mutableStateOf(target.isolatedProfile) }

            AlertDialog(
                onDismissRequest = { editingAi = null },
                title = { Text("Edit ${target.name}") },
                text = {
                    LazyColumn(
                        modifier = Modifier.height(380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            OutlinedTextField(value = editName, onValueChange = { editName = it }, label = { Text("Name") })
                        }
                        item {
                            OutlinedTextField(value = editAccountLabel, onValueChange = { editAccountLabel = it }, label = { Text("Account label (e.g. Work, Personal)") })
                        }
                        if (target.providerType == AiProviderType.WEB) {
                            item {
                                OutlinedTextField(value = editUrl, onValueChange = { editUrl = it }, label = { Text("URL") })
                            }
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Isolated Login Session", style = MaterialTheme.typography.bodyMedium)
                                        Text("Separate cookies for multi-account", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                                    }
                                    Switch(checked = editIsolatedProfile, onCheckedChange = { editIsolatedProfile = it })
                                }
                            }
                            item {
                                Text("Open in", style = MaterialTheme.typography.labelMedium)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(OpenInMode.entries) { mode ->
                                        FilterChip(
                                            selected = editOpenMode == mode,
                                            onClick = { editOpenMode = mode },
                                            label = { Text(mode.label) }
                                        )
                                    }
                                }
                            }
                        } else {
                            item {
                                OutlinedTextField(value = editApiBase, onValueChange = { editApiBase = it }, label = { Text("API Base URL") })
                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedTextField(value = editApiModel, onValueChange = { editApiModel = it }, label = { Text("Model Name") })
                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedTextField(
                                    value = editApiKey,
                                    onValueChange = { editApiKey = it },
                                    label = { Text("Replace API Key (blank = keep)") },
                                    visualTransformation = PasswordVisualTransformation()
                                )
                            }
                        }
                        item {
                            Text("Category", style = MaterialTheme.typography.labelMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(AiCategory.entries) { cat ->
                                    FilterChip(
                                        selected = editCategory == cat,
                                        onClick = { editCategory = cat },
                                        label = { Text(cat.label) }
                                    )
                                }
                            }
                        }
                        item {
                            Text("Icon / Emoji", style = MaterialTheme.typography.labelMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(editIcons) { ic ->
                                    FilterChip(
                                        selected = editIcon == ic,
                                        onClick = { editIcon = ic },
                                        label = { Text(ic) }
                                    )
                                }
                            }
                        }
                        item {
                            Text("Colour", style = MaterialTheme.typography.labelMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(editSwatches) { sw ->
                                    FilterChip(
                                        selected = editColor == sw,
                                        onClick = { editColor = sw },
                                        label = {
                                            Box(
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .clip(CircleShape)
                                                    .background(parseHexColor(sw))
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val finalUrl = editUrl.trim().ifEmpty { target.url }
                            val finalApiBase = editApiBase.trim().ifEmpty { target.apiBaseUrl }
                            if (target.providerType == AiProviderType.WEB && !finalUrl.startsWith("https://")) {
                                Toast.makeText(context, "Website URL must start with https://", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            if (target.providerType == AiProviderType.OPENAI_API && !finalApiBase.startsWith("https://")) {
                                Toast.makeText(context, "API Base URL must start with https://", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            viewModel.updateAi(
                                target.copy(
                                    name = editName.trim().ifEmpty { target.name },
                                    url = finalUrl,
                                    category = editCategory,
                                    colorHex = editColor,
                                    iconKey = editIcon,
                                    openInMode = editOpenMode,
                                    apiBaseUrl = finalApiBase,
                                    apiModel = editApiModel.trim(),
                                    accountLabel = editAccountLabel.trim(),
                                    isolatedProfile = editIsolatedProfile
                                ),
                                newApiKey = editApiKey.takeIf { it.isNotBlank() }
                            )
                            editingAi = null
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) { Text("Save") }
                },
                dismissButton = {
                    TextButton(
                        onClick = { editingAi = null },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) { Text("Cancel") }
                }
            )
        }
    }

    // Prompt Templates CRUD Dialog
    if (showTemplatesDialog) {
        var editingTpl by remember { mutableStateOf<PromptTemplate?>(null) }
        AlertDialog(
            onDismissRequest = { showTemplatesDialog = false },
            title = { Text("Prompt Templates") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                editingTpl = PromptTemplate(
                                    id = "tpl_${UUID.randomUUID().toString().take(8)}",
                                    title = "",
                                    content = "",
                                    sortOrder = templates.size
                                )
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) { Text("+ New") }
                        OutlinedButton(
                            onClick = { viewModel.resetDefaultTemplates() },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Reset Defaults")
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.height(300.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(templates, key = { it.id }) { tpl ->
                            MimirCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tpl.title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                        Text(tpl.content.take(70), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                                    }
                                    IconButton(
                                        onClick = { editingTpl = tpl },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Edit template")
                                    }
                                    IconButton(
                                        onClick = { viewModel.deleteTemplate(tpl.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete template")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showTemplatesDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Done") }
            }
        )

        editingTpl?.let { target ->
            var tTitle by remember(target.id) { mutableStateOf(target.title) }
            var tContent by remember(target.id) { mutableStateOf(target.content) }
            AlertDialog(
                onDismissRequest = { editingTpl = null },
                title = { Text(if (target.title.isBlank()) "New Template" else "Edit Template") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = tTitle, onValueChange = { tTitle = it }, label = { Text("Title") })
                        OutlinedTextField(value = tContent, onValueChange = { tContent = it }, label = { Text("Prompt text") }, minLines = 4)
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (tTitle.isNotBlank() && tContent.isNotBlank()) {
                                viewModel.saveTemplate(target.copy(title = tTitle.trim(), content = tContent.trim()))
                            }
                            editingTpl = null
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) { Text("Save") }
                },
                dismissButton = {
                    TextButton(
                        onClick = { editingTpl = null },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) { Text("Cancel") }
                }
            )
        }
    }

    // Editable Server Profiles
    if (showServersDialog) {
        var editableServers by remember(settings.servers) { mutableStateOf(settings.servers) }
        AlertDialog(
            onDismissRequest = { showServersDialog = false },
            title = { Text("Server Profiles (Editable)") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(380.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(editableServers.indices.toList()) { idx ->
                        val srv = editableServers[idx]
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(srv.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            OutlinedTextField(
                                value = srv.host,
                                onValueChange = { v ->
                                    editableServers = editableServers.toMutableList().also { it[idx] = srv.copy(host = v) }
                                },
                                label = { Text("Public IP / Hostname") },
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = srv.username,
                                onValueChange = { v ->
                                    editableServers = editableServers.toMutableList().also { it[idx] = srv.copy(username = v) }
                                },
                                label = { Text("SSH Username") },
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = srv.sshPort.toString(),
                                onValueChange = { v ->
                                    val port = v.filter { it.isDigit() }.toIntOrNull() ?: 22
                                    editableServers = editableServers.toMutableList().also { it[idx] = srv.copy(sshPort = port) }
                                },
                                label = { Text("SSH Port (1-65535)") },
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = srv.tailscaleHost,
                                onValueChange = { v ->
                                    editableServers = editableServers.toMutableList().also { it[idx] = srv.copy(tailscaleHost = v) }
                                },
                                label = { Text("Tailscale Host / IP") },
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = srv.pinnedEd25519Fingerprint,
                                onValueChange = { v ->
                                    editableServers = editableServers.toMutableList().also { it[idx] = srv.copy(pinnedEd25519Fingerprint = v) }
                                },
                                label = { Text("Pinned SHA256 Host Fingerprint") },
                                singleLine = true
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val valid = editableServers.all {
                            it.host.isNotBlank() && it.username.isNotBlank() && it.sshPort in 1..65535
                        }
                        if (!valid) {
                            Toast.makeText(context, "Check server host, username, and port (1-65535)", Toast.LENGTH_LONG).show()
                        } else {
                            viewModel.saveServers(editableServers)
                            showServersDialog = false
                            Toast.makeText(context, "Server profiles updated", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showServersDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    if (showClearDataConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDataConfirm = false },
            title = { Text("Clear WebView Data?") },
            text = { Text("This logs you out of all in-app AI WebViews and clears cookies, cache, form data, and storage. Your saved AI list, templates, and Keystore keys remain untouched.") },
            confirmButton = {
                Button(
                    onClick = {
                        CookieManager.getInstance().removeAllCookies(null)
                        CookieManager.getInstance().removeSessionCookies(null)
                        CookieManager.getInstance().flush()
                        WebStorage.getInstance().deleteAllData()
                        viewModel.clearAllWebViewData()
                        showClearDataConfirm = false
                        Toast.makeText(context, "All WebView cookies, cache & storage cleared", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Clear") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearDataConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    if (showImportWarningDialog) {
        AlertDialog(
            onDismissRequest = { showImportWarningDialog = false },
            title = { Text("Restore Backup") },
            text = {
                Text("Restoring a JSON backup validates all URLs, ports, and fingerprints, then shows a diff before replacing your configuration. Web logins, API keys, and your SSH key are excluded and must be re-entered.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showImportWarningDialog = false
                        importBackupLauncher.launch(arrayOf("application/json"))
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Choose JSON File") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showImportWarningDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    pendingImportPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { pendingImportPreview = null },
            title = { Text("Confirm Backup Restore") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        Text("Ready to restore ${preview.aiCount} AIs and ${preview.templateCount} templates.")
                    }
                    if (preview.hasSecurityChanges) {
                        item {
                            Text(
                                "Security-relevant changes detected:",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.warning
                            )
                        }
                        items(preview.securityDiffs) { diff ->
                            Text("• $diff", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    items(preview.warnings) { w ->
                        Text("• $w", style = MaterialTheme.typography.bodyMedium, color = colors.accentText)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val p = preview
                        pendingImportPreview = null
                        scope.launch {
                            val res = viewModel.applyValidatedBackupImport(p)
                            Toast.makeText(
                                context,
                                res.getOrElse { "Restore failed: ${it.message}" },
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Apply Restore") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingImportPreview = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("Privacy Policy & About") },
            text = {
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    item {
                        Text(
                            text = "${LegalContent.privacyPolicyText}\n\n${LegalContent.playDataSafetySummary}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showPrivacyDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SettingsCategoryTitle(title: String) {
    val colors = LocalMimirColors.current
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = colors.accentText,
        modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
    )
}

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
    val colors = LocalMimirColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun InsetSettingsDivider() {
    val colors = LocalMimirColors.current
    HorizontalDivider(
        modifier = Modifier.padding(start = 60.dp, end = 14.dp),
        color = colors.border.copy(alpha = 0.7f)
    )
}

@Composable
private fun SettingsListRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    trailingBadgeColor: Color? = null,
    onClick: () -> Unit
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailingBadgeColor != null) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(trailingBadgeColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.textSecondary
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
