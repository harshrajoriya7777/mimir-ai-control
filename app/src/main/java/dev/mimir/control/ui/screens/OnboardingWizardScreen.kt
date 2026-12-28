package dev.mimir.control.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.mimir.control.data.model.ConnectionPathPreference
import dev.mimir.control.ssh.KeyValidationResult
import dev.mimir.control.ssh.SshKeyValidator
import dev.mimir.control.ui.MimirViewModel
import dev.mimir.control.ui.components.GradientPrimaryButton
import dev.mimir.control.ui.components.MimirCard
import dev.mimir.control.ui.components.MimirLogoMark
import dev.mimir.control.ui.theme.LocalMimirColors

@Composable
fun OnboardingWizardScreen(viewModel: MimirViewModel) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val allAis by viewModel.allAis.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val tailscaleState by viewModel.tailscaleState.collectAsState()

    var step by remember { mutableIntStateOf(0) }
    var pinInput by remember { mutableStateOf("") }
    var pendingPassphraseKey by remember { mutableStateOf<Pair<ByteArray, String>?>(null) }
    var passphraseInput by remember { mutableStateOf("") }
    var passphraseError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(step) {
        if (step == 3) {
            viewModel.refreshTailscaleState()
        }
    }

    val sshPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.readBytes() ?: error("Empty file")
                val label = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && idx >= 0) c.getString(idx) else "imported_key"
                } ?: "imported_key"

                when (val res = SshKeyValidator.validate(bytes, null)) {
                    is KeyValidationResult.ValidUnencrypted,
                    is KeyValidationResult.ValidDecrypted -> {
                        viewModel.secureVault.saveSshPrivateKey(bytes, label, null)
                        Toast.makeText(context, "Valid SSH key saved in Keystore", Toast.LENGTH_SHORT).show()
                    }
                    is KeyValidationResult.NeedsPassphrase -> {
                        pendingPassphraseKey = bytes to label
                        passphraseInput = ""
                        passphraseError = null
                    }
                    is KeyValidationResult.WrongPassphrase -> {
                        pendingPassphraseKey = bytes to label
                        passphraseError = "Wrong passphrase"
                    }
                    is KeyValidationResult.Invalid -> {
                        Toast.makeText(context, "Invalid key file: ${res.reason}", Toast.LENGTH_LONG).show()
                    }
                }
            }.onFailure {
                Toast.makeText(context, "Could not read key: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MimirLogoMark(size = 40.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Quick Setup (${step + 1}/4)", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                Text("Personal AI & SSH Control", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            }
            TextButton(
                onClick = { viewModel.setWizardCompleted(true) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Skip")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (step) {
                0 -> {
                    item {
                        MimirCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Welcome to Mimir", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                                Text(
                                    text = "Ready with Muse, Gemini, ChatGPT, Claude, Perplexity, and Telegram bot support. Add your own SSH servers, API keys, and custom models anytime.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.textSecondary
                                )
                                Text(
                                    text = "You only sign in to each AI once inside the app and optionally import your SSH key or approve Tailscale.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                }
                1 -> {
                    item {
                        Text("Pick which AIs to show on Home", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    }
                    items(allAis.sortedBy { it.sortOrder }.take(10), key = { it.id }) { ai ->
                        MimirCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ai.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                    Text(ai.openInMode.label, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                                }
                                Switch(
                                    checked = ai.isEnabled,
                                    onCheckedChange = { viewModel.toggleAiEnabled(ai, it) }
                                )
                            }
                        }
                    }
                }
                2 -> {
                    item {
                        MimirCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Optional App Lock", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Require unlock on launch", modifier = Modifier.weight(1f), color = colors.textPrimary)
                                    Switch(
                                        checked = settings.appLockEnabled,
                                        onCheckedChange = { viewModel.setAppLockEnabled(it) }
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Lock Server Control & API keys", modifier = Modifier.weight(1f), color = colors.textPrimary)
                                    Switch(
                                        checked = settings.serverLockEnabled,
                                        onCheckedChange = { viewModel.setServerLockEnabled(it) }
                                    )
                                }
                                OutlinedTextField(
                                    value = pinInput,
                                    onValueChange = { pinInput = it },
                                    label = { Text("Optional fallback PIN (4+ digits)") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (pinInput.length >= 4) {
                                    Button(
                                        onClick = {
                                            viewModel.secureVault.setAppLockPin(pinInput)
                                            pinInput = ""
                                            Toast.makeText(context, "PIN saved in Keystore", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text("Save PIN")
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    item {
                        MimirCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Server & Life OS Connection", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                val tsStatus = when {
                                    !tailscaleState.isAppInstalled -> "Tailscale app: Not installed on phone"
                                    tailscaleState.isTailscaleVpnActive -> "Tailscale app: Installed • VPN ON"
                                    else -> "Tailscale app: Installed • VPN OFF"
                                }
                                Text(tsStatus, style = MaterialTheme.typography.labelMedium, color = colors.accentText)
                                Text(
                                    text = "Self-hosted Life OS services typically bind only to your server's local loopback interface. Choose how Mimir connects:",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary
                                )
                                ConnectionPathPreference.entries.forEach { pref ->
                                    OutlinedButton(
                                        onClick = { viewModel.setPreferredPath(pref) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        val marker = if (settings.preferredPath == pref) "✓ " else ""
                                        Text("$marker${pref.label}")
                                    }
                                }
                                OutlinedButton(
                                    onClick = { sshPicker.launch(arrayOf("*/*")) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text(
                                        if (viewModel.secureVault.hasSshKey()) {
                                            "SSH Key Imported (Tap to replace)"
                                        } else {
                                            "Import SSH Private Key (optional now)"
                                        }
                                    )
                                }
                                Text(
                                    text = "Optional setup checklist:\n" +
                                        "1. Enter your server host IP/hostname in Server Control.\n" +
                                        "2. Import your SSH private key (stored encrypted in Android Keystore).\n" +
                                        "3. Optionally enable Tailscale or configure your custom AI endpoints anytime.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (step > 0) {
                OutlinedButton(
                    onClick = { step -= 1 },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Back")
                }
            }
            GradientPrimaryButton(
                text = if (step < 3) "Next" else "Finish Setup",
                onClick = {
                    if (step < 3) {
                        step += 1
                    } else {
                        viewModel.setWizardCompleted(true)
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    pendingPassphraseKey?.let { (bytes, label) ->
        AlertDialog(
            onDismissRequest = { pendingPassphraseKey = null },
            title = { Text("Enter Key Passphrase ($label)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This private key is encrypted. Enter its passphrase to verify and store it in Keystore.")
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
                                pendingPassphraseKey = null
                                passphraseInput = ""
                                passphraseError = null
                                Toast.makeText(context, "SSH key saved in Keystore", Toast.LENGTH_SHORT).show()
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
                ) { Text("Verify & Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingPassphraseKey = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }
}
