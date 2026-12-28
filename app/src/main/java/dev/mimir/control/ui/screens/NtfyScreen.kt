package dev.mimir.control.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.mimir.control.R
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.ui.MainDestination
import dev.mimir.control.ui.MimirViewModel
import dev.mimir.control.ui.components.GradientPrimaryButton
import dev.mimir.control.ui.components.MimirCard
import dev.mimir.control.ui.components.StateNoticeCard
import dev.mimir.control.ui.theme.LocalMimirColors

@Composable
fun NtfyScreen(viewModel: MimirViewModel) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val messages by viewModel.ntfyMessages.collectAsState()
    val status by viewModel.ntfyStatus.collectAsState()

    var topicInput by remember(settings.ntfyTopic) { mutableStateOf(settings.ntfyTopic) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setNtfyConfig(topicInput, true)
            Toast.makeText(context, "Background ntfy listener enabled", Toast.LENGTH_SHORT).show()
        } else {
            viewModel.setNtfyConfig(topicInput, false)
            Toast.makeText(context, "Notification permission denied. Manual check remains available.", Toast.LENGTH_LONG).show()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                Column {
                    Text(stringResource(R.string.ntfy_title), style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                    Text("Private server alerts (port 8085)", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                }
            }
        }

        item {
            MimirCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("ntfy Topic Subscription", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Text(
                        text = "Enter the topic name on your private ntfy server. Enabling background subscription runs a foreground stream listener over your SSH tunnel or Tailscale and posts Android notifications for incoming messages.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                    OutlinedTextField(
                        value = topicInput,
                        onValueChange = { topicInput = it },
                        label = { Text("Topic name") },
                        placeholder = { Text("e.g. mimir-alerts") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Background Subscription", style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
                            Text("Starts ntfy listener service & requests notification permission when turned on", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                        }
                        Switch(
                            checked = settings.ntfyNotificationsEnabled,
                            onCheckedChange = { enable ->
                                if (!enable) {
                                    viewModel.setNtfyConfig(topicInput, false)
                                } else if (topicInput.trim().isEmpty()) {
                                    Toast.makeText(context, "Enter a topic name first", Toast.LENGTH_SHORT).show()
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    viewModel.setNtfyConfig(topicInput, true)
                                }
                            }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GradientPrimaryButton(
                            text = "Save & Poll Now",
                            onClick = {
                                viewModel.setNtfyConfig(topicInput, settings.ntfyNotificationsEnabled)
                                viewModel.pollNtfy()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                val ntfySvc = Defaults.defaultLifeOsServices.first { it.id == "ntfy" }
                                viewModel.openLifeOsService(ntfySvc)
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Open Web UI")
                        }
                    }
                    status?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.accentText)
                    }
                }
            }
        }

        item {
            MimirCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Hermes Telegram Shortcut", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Text(
                        text = "Open your configured Telegram bot directly for agent notifications and replies.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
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
            }
        }

        if (messages.isEmpty()) {
            item {
                StateNoticeCard(
                    title = "No ntfy messages loaded",
                    message = "Save your topic name, ensure SSH tunnel or Tailscale is connected, then tap Save & Poll Now."
                )
            }
        } else {
            items(messages) { msg ->
                MimirCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}
