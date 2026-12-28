package dev.mimir.control.ui.components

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.MimirTaskRun
import dev.mimir.control.data.model.MimirTaskStatus
import dev.mimir.control.network.MimirDownloadManager
import dev.mimir.control.ui.theme.LocalMimirColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Floating capture bar shown above AI Chat or Built-in Browser when a Mimir Task is waiting for an answer.
 */
@Composable
fun ActiveTaskCaptureBar(
    task: MimirTaskRun,
    onPullOutput: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalMimirColors.current
    Surface(
        color = colors.accentStart.copy(alpha = if (colors.isDark) 0.22f else 0.12f),
        border = BorderStroke(1.dp, colors.accentStart.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = colors.accentText,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Mimir Task -> ${task.targetAiName}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = task.taskPrompt,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = onPullOutput,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.defaultMinSize(minHeight = 40.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Return Output", maxLines = 1)
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Dismiss task bar",
                    tint = colors.textSecondary
                )
            }
        }
    }
}

/**
 * Dialog shown when returning output manually/semi-automatically so user can confirm or edit captured text.
 */
@Composable
fun CaptureTaskOutputDialog(
    task: MimirTaskRun,
    initialCapturedText: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(task.id, initialCapturedText) { mutableStateOf(initialCapturedText) }
    val colors = LocalMimirColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Return Output to Mimir") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "From ${task.targetAiName} for: \"${task.taskPrompt.take(80)}\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("AI response output") },
                    placeholder = { Text("Paste or review captured text here...") },
                    minLines = 4,
                    maxLines = 9,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                enabled = text.isNotBlank(),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Save Output to Task")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun MimirTaskRunnerDialog(
    enabledAis: List<AiEntry>,
    hasApiKeyFor: (String) -> Boolean,
    draftPrompt: String,
    tasks: List<MimirTaskRun>,
    onDraftPromptChange: (String) -> Unit,
    onRunTask: (AiEntry?, String, Boolean) -> Unit,
    onCopyOutput: (String) -> Unit,
    onSpeakOutput: (String, String) -> Unit = { _, _ -> },
    isSpeaking: Boolean = false,
    speakingTitle: String? = null,
    onStopSpeaking: () -> Unit = {},
    onReplaySpeaking: () -> Unit = {},
    onCaptureFromClipboard: (MimirTaskRun) -> Unit,
    onDeleteTask: (String) -> Unit,
    onClearAllTasks: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.ENGLISH) }

    // Default to an API AI if configured, otherwise first enabled AI
    var selectedTargetId by remember(enabledAis) {
        mutableStateOf(
            enabledAis.firstOrNull { it.providerType == AiProviderType.OPENAI_API && hasApiKeyFor(it.id) }?.id
                ?: enabledAis.firstOrNull()?.id
                ?: "mimir_web_search"
        )
    }
    var forwardSourceTask by remember { mutableStateOf<MimirTaskRun?>(null) }

    val selectedAi = enabledAis.firstOrNull { it.id == selectedTargetId }
    val useWebSearch = selectedTargetId == "mimir_web_search" || selectedAi == null

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 18.dp),
            shape = RoundedCornerShape(20.dp),
            color = colors.background,
            border = BorderStroke(1.dp, colors.border)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.border)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.linearGradient(listOf(colors.accentStart, colors.accentEnd))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mimir AI Task Runner",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Assign a task to any connected AI and pull back its output",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Close Task Runner",
                                tint = colors.textPrimary
                            )
                        }
                    }
                }

                if (isSpeaking && speakingTitle != null) {
                    ActiveVoiceSpeakerBar(
                        title = speakingTitle,
                        isSpeaking = true,
                        onStop = onStopSpeaking,
                        onReplay = onReplaySpeaking,
                        onDismiss = onStopSpeaking
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Task Composer Card
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.border)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "1. Give Mimir a Task or Search",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                OutlinedTextField(
                                    value = draftPrompt,
                                    onValueChange = onDraftPromptChange,
                                    modifier = Modifier.fillMaxWidth(),
                                    placeholder = { Text("e.g. Research top self-hosted backup tools and compare features") },
                                    minLines = 3,
                                    maxLines = 6,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = colors.background,
                                        unfocusedContainerColor = colors.background,
                                        focusedBorderColor = colors.accentStart,
                                        unfocusedBorderColor = colors.border,
                                        focusedTextColor = colors.textPrimary,
                                        unfocusedTextColor = colors.textPrimary
                                    )
                                )

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(
                                        listOf(
                                            "Research & summarize",
                                            "Compare pros & cons",
                                            "Draft action steps",
                                            "Explain clearly"
                                        )
                                    ) { chip ->
                                        OutlinedButton(
                                            onClick = {
                                                val prefix = if (draftPrompt.isBlank()) chip else "$chip: $draftPrompt"
                                                onDraftPromptChange(prefix)
                                            },
                                            modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                                        ) {
                                            Text(chip, style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }

                                Text(
                                    text = "2. Choose Connected AI Target",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(enabledAis, key = { "task_ai_${it.id}" }) { ai ->
                                        val isAuto = ai.providerType == AiProviderType.OPENAI_API
                                        val acct = if (ai.accountLabel.isNotBlank()) " · ${ai.accountLabel}" else ""
                                        val tag = if (isAuto) " (Auto)" else ""
                                        FilterChip(
                                            selected = selectedTargetId == ai.id,
                                            onClick = { selectedTargetId = ai.id },
                                            label = { Text("${ai.name}$acct$tag") },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = selectedTargetId == "mimir_web_search",
                                            onClick = { selectedTargetId = "mimir_web_search" },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.Language,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            label = { Text("Browser Web Search") },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = when {
                                        selectedAi != null && selectedAi.providerType == AiProviderType.OPENAI_API ->
                                            "Auto-return mode: Mimir queries ${selectedAi.name} over HTTPS and stores the returned response below."
                                        selectedAi != null ->
                                            "Assisted Web mode: Mimir copies the task and opens ${selectedAi.name}. After it replies, tap 'Return Output' in the top bar to capture the answer."
                                        else ->
                                            "Browser Search mode: Mimir runs your query in the Built-in Browser. Select or copy any result and tap 'Return Output'."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )

                                Button(
                                    onClick = {
                                        onRunTask(selectedAi, draftPrompt, useWebSearch)
                                    },
                                    enabled = draftPrompt.isNotBlank(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        if (selectedAi != null) {
                                            "Run Task with ${selectedAi.name}"
                                        } else {
                                            "Search in Built-in Browser"
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Returned Outputs Header
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Returned Task Outputs (${tasks.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                            if (tasks.isNotEmpty()) {
                                TextButton(
                                    onClick = onClearAllTasks,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Clear All", color = colors.textSecondary)
                                }
                            }
                        }
                    }

                    if (tasks.isEmpty()) {
                        item {
                            StateNoticeCard(
                                title = "No task outputs yet",
                                message = "Run a task above through an API AI (automatic return) or any Web AI (one-tap Return Output) and Mimir will save the output here."
                            )
                        }
                    } else {
                        items(tasks, key = { it.id }) { task ->
                            val (statusText, statusColor) = when (task.status) {
                                MimirTaskStatus.RUNNING_API -> "Running..." to colors.warning
                                MimirTaskStatus.AWAITING_RETURN -> "Waiting for return" to colors.accentText
                                MimirTaskStatus.COMPLETED -> "Returned" to colors.success
                                MimirTaskStatus.FAILED -> "Failed" to colors.error
                            }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.border)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = task.targetAiName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.textPrimary
                                            )
                                            Text(
                                                text = timeFmt.format(Date(task.startedAtMs)),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.textSecondary
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = statusColor.copy(alpha = 0.14f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (task.status == MimirTaskStatus.RUNNING_API) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(12.dp),
                                                        strokeWidth = 2.dp,
                                                        color = statusColor
                                                    )
                                                } else {
                                                    StatusDot(color = statusColor, description = statusText)
                                                }
                                                Text(
                                                    text = statusText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = statusColor,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = "Task: ${task.taskPrompt}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )

                                    if (!task.errorMessage.isNullOrBlank()) {
                                        Text(
                                            text = task.errorMessage,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.error
                                        )
                                    }

                                    if (task.outputText.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = colors.background,
                                            border = BorderStroke(1.dp, colors.border)
                                        ) {
                                            Text(
                                                text = task.outputText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.textPrimary,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(12.dp)
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (task.status == MimirTaskStatus.AWAITING_RETURN) {
                                            OutlinedButton(
                                                onClick = { onCaptureFromClipboard(task) },
                                                modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                                            ) {
                                                Text("Paste / Return")
                                            }
                                        }
                                        if (task.outputText.isNotBlank()) {
                                            IconButton(
                                                onClick = { onCopyOutput(task.outputText) },
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.ContentCopy,
                                                    contentDescription = "Copy output",
                                                    tint = colors.textSecondary
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    onSpeakOutput("${task.targetAiName} says", task.outputText)
                                                },
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                                                    contentDescription = "Speak output aloud",
                                                    tint = colors.accentText
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    MimirDownloadManager.saveTextResponseToDownloads(
                                                        context = context,
                                                        aiName = task.targetAiName,
                                                        content = "# Task\n${task.taskPrompt}\n\n# Output (${task.targetAiName})\n${task.outputText}"
                                                    )
                                                },
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Download,
                                                    contentDescription = "Save to Downloads",
                                                    tint = colors.textSecondary
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = { forwardSourceTask = task },
                                                modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Outlined.Send,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text("Send to AI")
                                            }
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                        IconButton(
                                            onClick = { onDeleteTask(task.id) },
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = "Delete task",
                                                tint = colors.error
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

    forwardSourceTask?.let { src ->
        var nextInstruction by remember(src.id) {
            mutableStateOf("Verify and synthesize this answer for: ${src.taskPrompt}")
        }
        AlertDialog(
            onDismissRequest = { forwardSourceTask = null },
            title = { Text("Send Output to Another AI") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nextInstruction,
                        onValueChange = { nextInstruction = it },
                        label = { Text("Follow-up instruction") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    enabledAis.forEach { target ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.background,
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    val combined = "${nextInstruction.trim()}\n\n[Output from ${src.targetAiName}]\n${src.outputText}"
                                    forwardSourceTask = null
                                    onRunTask(target, combined, false)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(target.name, color = colors.textPrimary, fontWeight = FontWeight.Medium)
                                Text(
                                    if (target.providerType == AiProviderType.OPENAI_API) "Auto" else "Web",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.accentText
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { forwardSourceTask = null }) { Text("Cancel") }
            }
        )
    }
}
