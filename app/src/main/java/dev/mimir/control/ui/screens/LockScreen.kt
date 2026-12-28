package dev.mimir.control.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import dev.mimir.control.R
import dev.mimir.control.data.local.PinVerifyResult
import dev.mimir.control.security.AppLockManager
import dev.mimir.control.ui.MimirViewModel
import dev.mimir.control.ui.components.GradientPrimaryButton
import dev.mimir.control.ui.components.MimirLogoMark
import dev.mimir.control.ui.theme.LocalMimirColors

@Composable
fun LockScreen(viewModel: MimirViewModel) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var showRecoveryDialog by remember { mutableStateOf(false) }

    fun triggerBiometrics() {
        val activity = context as? FragmentActivity ?: return
        AppLockManager.authenticate(
            activity = activity,
            title = "Unlock Mimir AI Control",
            subtitle = "Confirm identity to continue",
            onSuccess = { viewModel.unlockApp() },
            onFallbackToPin = {},
            onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
        )
    }

    LaunchedEffect(Unit) {
        triggerBiometrics()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MimirLogoMark(size = 64.dp)
        Spacer(modifier = Modifier.height(16.dp))
        Text(stringResource(R.string.lock_screen_title), style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.lock_screen_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary
        )
        Spacer(modifier = Modifier.height(20.dp))
        GradientPrimaryButton(
            text = stringResource(R.string.unlock_biometrics),
            onClick = { triggerBiometrics() },
            modifier = Modifier.fillMaxWidth()
        )
        if (viewModel.secureVault.hasAppLockPin()) {
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedTextField(
                value = pinInput,
                onValueChange = { pinInput = it; pinError = null },
                label = { Text("Enter App PIN") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            pinError?.let {
                Spacer(modifier = Modifier.height(4.dp))
                Text(it, color = colors.error, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    when (val res = viewModel.secureVault.verifyAppLockPinWithBackoff(pinInput)) {
                        is PinVerifyResult.Success -> {
                            pinInput = ""
                            viewModel.unlockApp()
                        }
                        is PinVerifyResult.Invalid -> {
                            pinError = if (res.lockoutSeconds > 0) {
                                "Incorrect PIN. Locked for ${res.lockoutSeconds}s."
                            } else {
                                "Incorrect PIN (attempt ${res.failedAttempts})."
                            }
                        }
                        is PinVerifyResult.LockedOut -> {
                            pinError = "Too many attempts. Try again in ${res.remainingSeconds}s."
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Text(stringResource(R.string.unlock_pin))
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        TextButton(
            onClick = { showRecoveryDialog = true },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
        ) {
            Text(stringResource(R.string.forgot_pin_recovery))
        }
    }

    if (showRecoveryDialog) {
        AlertDialog(
            onDismissRequest = { showRecoveryDialog = false },
            title = { Text("PIN Recovery Options") },
            text = {
                Text(
                    "1. Use 'Unlock with Biometrics' above if your device screen lock or fingerprint/face is enrolled.\n\n" +
                        "2. If both biometrics and PIN are unavailable, Mimir's local Keystore lock cannot be bypassed without clearing app data. Tap 'Open App Info' > Storage > Clear storage to reset Mimir (web logins, API keys, and SSH key must be re-entered)."
                )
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
}
