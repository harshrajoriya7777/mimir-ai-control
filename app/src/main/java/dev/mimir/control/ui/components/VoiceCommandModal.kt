package dev.mimir.control.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.MimirTaskRun
import dev.mimir.control.data.model.MimirTaskStatus
import dev.mimir.control.ui.theme.LocalMimirColors

/**
 * Bottom sheet for hands-free Voice Command -> direct single-AI dispatch -> spoken TTS answer.
 * Mimir strictly routes the user's spoken instruction without any extra LLM thinking or rewriting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceCommandBottomSheet(
    enabledAis: List<AiEntry>,
    selectedAi: AiEntry?,
    instructionText: String,
    rawTranscript: String,
    matchedByCommand: Boolean,
    latestVoiceTask: MimirTaskRun?,
    isSpeaking: Boolean,
    speakingTitle: String?,
    hasApiKeyFor: (String) -> Boolean,
    onSelectAi: (AiEntry) -> Unit,
    onInstructionChange: (String) -> Unit,
    onStartListening: () -> Unit,
    onSendInstruction: (AiEntry, String, Boolean) -> Unit,
    onStopSpeaking: () -> Unit,
    onReplayOutput: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalMimirColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var speakAloud by remember { mutableStateOf(true) }
    val activeTarget = selectedAi ?: enabledAis.firstOrNull()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Voice Command",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Direct routing only: sends your exact words to the commanded AI, then speaks its reply.",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close Voice Command",
                        tint = colors.textPrimary
                    )
                }
            }

            // Tap-to-speak Hero Trigger
            val micInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = onStartListening,
                interactionSource = micInteraction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentStart,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .livingTapScale(interactionSource = micInteraction)
                    .defaultMinSize(minHeight = 52.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Mic,
                    contentDescription = "Speak voice instruction",
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (rawTranscript.isBlank()) {
                        "Tap & Speak (e.g. \"Ask Claude ...\")"
                    } else {
                        "Speak Again"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (rawTranscript.isNotBlank()) {
                Text(
                    text = if (matchedByCommand && activeTarget != null) {
                        "Heard: \"$rawTranscript\" (Routed directly to ${activeTarget.name})"
                    } else {
                        "Heard: \"$rawTranscript\""
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accentText
                )
            }

            // Target AI Picker (strictly 1 commanded AI)
            Text(
                text = "Commanded AI",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(enabledAis, key = { it.id }) { ai ->
                    val label = if (ai.accountLabel.isNotBlank()) "${ai.name} (${ai.accountLabel})" else ai.name
                    val modeTag = if (ai.providerType == AiProviderType.OPENAI_API && hasApiKeyFor(ai.id)) {
                        "API"
                    } else if (ai.providerType == AiProviderType.OPENAI_API) {
                        "No Key"
                    } else {
                        "Open"
                    }
                    FilterChip(
                        selected = activeTarget?.id == ai.id,
                        onClick = { onSelectAi(ai) },
                        label = { Text("$label · $modeTag") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.accentStart.copy(alpha = 0.16f),
                            selectedLabelColor = colors.accentText
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                    )
                }
            }

            // Verbatim instruction box
            OutlinedTextField(
                value = instructionText,
                onValueChange = onInstructionChange,
                label = { Text("Exact instruction to send (no extra AI computing)") },
                placeholder = { Text("Speak or type your exact instruction...") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Auto-speak switch
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.background,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription = null,
                            tint = colors.accentText,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "Speak response aloud",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Reads the AI's reply aloud as soon as it responds",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                    Switch(
                        checked = speakAloud,
                        onCheckedChange = { speakAloud = it }
                    )
                }
            }

            // Dispatch action
            val canSend = activeTarget != null && instructionText.trim().isNotEmpty()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (activeTarget != null && instructionText.trim().isNotEmpty()) {
                            onSendInstruction(activeTarget, instructionText.trim(), speakAloud)
                        }
                    },
                    enabled = canSend,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (activeTarget != null) "Send to ${activeTarget.name}" else "Send Instruction",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isSpeaking) {
                    OutlinedButton(
                        onClick = onStopSpeaking,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Stop,
                            contentDescription = "Stop speaking",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Stop")
                    }
                }
            }

            // Live API Output & Playback Card
            AnimatedVisibility(
                visible = latestVoiceTask != null,
                enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
            ) {
                latestVoiceTask?.let { task ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.background,
                        border = BorderStroke(
                            1.dp,
                            when (task.status) {
                                MimirTaskStatus.FAILED -> colors.error.copy(alpha = 0.5f)
                                MimirTaskStatus.COMPLETED -> colors.success.copy(alpha = 0.45f)
                                else -> colors.accentStart.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = when (task.status) {
                                        MimirTaskStatus.RUNNING_API -> "Waiting for ${task.targetAiName}..."
                                        MimirTaskStatus.AWAITING_RETURN -> "Opened ${task.targetAiName} (tap Return Output to hear)"
                                        MimirTaskStatus.COMPLETED -> "${task.targetAiName} response"
                                        MimirTaskStatus.FAILED -> "${task.targetAiName} error"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (task.status == MimirTaskStatus.RUNNING_API) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                }
                            }

                            if (task.outputText.isNotBlank()) {
                                Text(
                                    text = task.outputText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (isSpeaking && speakingTitle?.contains(task.targetAiName) == true) {
                                        OutlinedButton(
                                            onClick = onStopSpeaking,
                                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                                        ) {
                                            Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Stop Voice")
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = {
                                                onReplayOutput("${task.targetAiName} says", task.outputText)
                                            },
                                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Outlined.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Speak")
                                        }
                                    }
                                }
                            } else if (!task.errorMessage.isNullOrBlank()) {
                                Text(
                                    text = task.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact global audio playback strip shown when Mimir is speaking an AI response aloud.
 */
@Composable
fun ActiveVoiceSpeakerBar(
    title: String,
    isSpeaking: Boolean,
    onStop: () -> Unit,
    onReplay: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalMimirColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.accentStart.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { if (isSpeaking) onStop() else onReplay() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(colors.accentStart.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                if (isSpeaking) {
                    VoiceWaveformBars(
                        isActive = true,
                        color = colors.accentText
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription = "Voice output",
                        tint = colors.accentText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isSpeaking) "Speaking: $title" else "Finished speaking: $title",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isSpeaking) "Tap Stop to silence speech output" else "Tap Replay to hear again",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1
                )
            }
            if (isSpeaking) {
                TextButton(
                    onClick = onStop,
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                ) {
                    Icon(Icons.Outlined.Stop, contentDescription = "Stop speaking", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Stop")
                }
            } else {
                TextButton(
                    onClick = onReplay,
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                ) {
                    Icon(Icons.Outlined.Replay, contentDescription = "Replay voice", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Replay")
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Dismiss audio bar", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
