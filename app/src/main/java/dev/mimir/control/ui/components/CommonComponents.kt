package dev.mimir.control.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import dev.mimir.control.network.DownloadStatus
import dev.mimir.control.network.DownloadTaskProgress
import dev.mimir.control.network.MimirDownloadManager
import dev.mimir.control.network.VideoStreamHelper
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mimir.control.R
import dev.mimir.control.data.model.HostKeyVerificationRequest
import dev.mimir.control.ui.theme.LocalMimirColors
import dev.mimir.control.ui.theme.parseHexColor

@Composable
fun MimirLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape((size.value * 0.32f).dp))
            .background(Color(0xFF0A0A0D))
            .semantics { contentDescription = "Mimir logo" },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_launcher_raven_fg),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size * 1.15f)
        )
    }
}

@Composable
fun AiMonogramBadge(
    label: String,
    colorHex: String,
    size: Dp = 36.dp
) {
    val colors = LocalMimirColors.current
    val accent = parseHexColor(colorHex)
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(if (colors.isDark) accent.copy(alpha = 0.26f) else accent),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label.take(2),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.38f).sp,
            maxLines = 1
        )
    }
}

@Composable
fun rememberReducedMotionEnabled(): Boolean {
    return remember {
        runCatching { !ValueAnimator.areAnimatorsEnabled() }.getOrDefault(false)
    }
}

/**
 * Tactile spring press micro-interaction so interactive cards and CTAs feel responsive under the finger
 * while cleanly disabling motion when system reduced-motion is active.
 */
fun Modifier.livingTapScale(
    enabled: Boolean = true,
    pressedScale: Float = 0.97f,
    interactionSource: MutableInteractionSource? = null
): Modifier = composed {
    val reducedMotion = rememberReducedMotionEnabled()
    val src = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val targetScale = if (enabled && !reducedMotion && pressed) pressedScale else 1f
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "livingTapScale"
    )
    this.scale(scale)
}

/**
 * Live 5-bar waveform indicator that gently animates ONLY while speech/audio playback is actively running.
 */
@Composable
fun VoiceWaveformBars(
    isActive: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotionEnabled()
    val phase = if (isActive && !reducedMotion) {
        val inf = rememberInfiniteTransition(label = "voiceWave")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = (2f * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavePhase"
        ).value
    } else {
        0f
    }

    Row(
        modifier = modifier.height(18.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val weights = listOf(0.45f, 0.85f, 1.0f, 0.72f, 0.50f)
        weights.forEachIndexed { idx, base ->
            val factor = if (isActive && !reducedMotion) {
                val wave = kotlin.math.sin(phase + idx * 1.15f)
                (0.35f + base * 0.45f + wave * 0.25f).coerceIn(0.22f, 1f)
            } else if (isActive) {
                base
            } else {
                0.28f
            }
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((16f * factor).dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
fun GradientPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = LocalMimirColors.current
    val shape = RoundedCornerShape(14.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val brush = if (enabled) {
        Brush.horizontalGradient(listOf(colors.accentStart, colors.accentEnd))
    } else {
        Brush.horizontalGradient(listOf(colors.border, colors.border))
    }
    Box(
        modifier = modifier
            .livingTapScale(enabled = enabled, interactionSource = interactionSource)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .background(brush)
            .semantics { role = Role.Button }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) Color.White else colors.textSecondary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun StatusDot(
    color: Color,
    description: String,
    isActive: Boolean = false
) {
    val reducedMotion = rememberReducedMotionEnabled()
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = tween(280),
        label = "statusDotColor"
    )
    val haloAlpha = if (isActive && !reducedMotion) {
        val inf = rememberInfiniteTransition(label = "liveDotHalo")
        inf.animateFloat(
            initialValue = 0.16f,
            targetValue = 0.48f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "haloAlpha"
        ).value
    } else {
        0f
    }

    Box(
        modifier = Modifier
            .size(if (isActive) 13.dp else 8.dp)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        if (isActive && haloAlpha > 0f) {
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(animatedColor.copy(alpha = haloAlpha))
            )
        }
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(animatedColor)
        )
    }
}

@Composable
fun MimirCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val colors = LocalMimirColors.current
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = if (onClick != null) {
            modifier
                .livingTapScale(interactionSource = interactionSource)
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(16.dp))
                .semantics { role = Role.Button }
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    onClick = onClick
                )
        } else {
            modifier
        },
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border)
    ) {
        content()
    }
}

@Composable
fun TailscaleOffBanner(
    isTailscaleInstalled: Boolean,
    isTailscaleVpnActive: Boolean,
    isDirectExposed: Boolean,
    isRechecking: Boolean,
    onConnectTailscale: () -> Unit,
    onInstallTailscale: () -> Unit,
    onUseSshTunnel: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalMimirColors.current
    val titleText = when {
        isTailscaleVpnActive && !isDirectExposed ->
            "Tailscale VPN is ON (loopback ports require SSH tunnel)"
        else -> "Tailscale is OFF"
    }
    val bodyText = when {
        isTailscaleVpnActive && !isDirectExposed ->
            "Life OS ports on the server are bound to 127.0.0.1. Connect the built-in SSH tunnel (routed over Tailscale or public IP) to open Life OS."
        else ->
            "Life OS needs Tailscale or the built-in SSH tunnel. AI tabs keep working either way."
    }

    MimirCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = "Tailscale status",
                    tint = colors.warning,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Dismiss", color = colors.textSecondary)
                }
            }
            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary
            )
            if (isRechecking) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Checking for Tailscale connection...",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accentText
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isTailscaleVpnActive) {
                    if (isTailscaleInstalled) {
                        Button(
                            onClick = onConnectTailscale,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accentStart)
                        ) {
                            Text("Connect Tailscale", maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Button(
                            onClick = onInstallTailscale,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accentStart)
                        ) {
                            Text("Install Tailscale", maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                OutlinedButton(
                    onClick = onUseSshTunnel,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                    border = BorderStroke(1.dp, colors.border)
                ) {
                    Text("Use SSH tunnel", color = colors.textPrimary, maxLines = 2)
                }
            }
        }
    }
}

@Composable
fun StateNoticeCard(
    title: String,
    message: String,
    isError: Boolean = false,
    isOffline: Boolean = false,
    isLoading: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = LocalMimirColors.current
    MimirCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    isLoading -> CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                    isOffline -> Icon(
                        imageVector = Icons.Outlined.CloudOff,
                        contentDescription = "Offline",
                        tint = colors.warning
                    )
                    isError -> Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = "Error",
                        tint = colors.error
                    )
                }
                if (isLoading || isOffline || isError) {
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onAction,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun HostKeyTofuDialog(
    request: HostKeyVerificationRequest,
    onTrust: () -> Unit,
    onReject: () -> Unit
) {
    val colors = LocalMimirColors.current
    AlertDialog(
        onDismissRequest = onReject,
        icon = {
            Icon(
                imageVector = Icons.Outlined.VpnKey,
                contentDescription = "Host key verification",
                tint = colors.warning
            )
        },
        title = { Text("Verify SSH Host Key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "First connection to ${request.serverName} (${request.host}:${request.port}). Confirm the server fingerprint before trusting:",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "${request.algorithm}\n${request.sha256Fingerprint}",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accentText
                )
                Text(
                    text = "Once trusted, Mimir stores this fingerprint in Keystore-encrypted storage and blocks any future mismatch.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onTrust,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) { Text("Trust & Connect") }
        },
        dismissButton = {
            TextButton(
                onClick = onReject,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) { Text("Cancel") }
        }
    )
}

/**
 * Compact live download progress & speed strip shown cleanly above toolbars while saving files/videos.
 */
@Composable
fun ActiveDownloadBanner(
    task: DownloadTaskProgress,
    onOpenDetails: () -> Unit,
    onCancel: () -> Unit,
    onOpenSaved: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalMimirColors.current
    val isInProgress = task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.SAVING
    val speedLabel = MimirDownloadManager.formatSpeed(task.speedBytesPerSec)
    val pctText = task.progressFraction?.let { "${(it * 100f).toInt().coerceIn(0, 100)}%" }
    val borderColor = when (task.status) {
        DownloadStatus.COMPLETED -> colors.success.copy(alpha = 0.45f)
        DownloadStatus.FAILED -> colors.error.copy(alpha = 0.45f)
        else -> colors.accentStart.copy(alpha = 0.45f)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onOpenDetails() }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = when (task.status) {
                        DownloadStatus.COMPLETED -> Icons.Outlined.CheckCircle
                        DownloadStatus.FAILED -> Icons.Outlined.ErrorOutline
                        else -> Icons.Outlined.Download
                    },
                    contentDescription = null,
                    tint = when (task.status) {
                        DownloadStatus.COMPLETED -> colors.success
                        DownloadStatus.FAILED -> colors.error
                        else -> colors.accentText
                    },
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.fileName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = task.statusDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (task.status == DownloadStatus.FAILED) colors.error else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isInProgress && (pctText != null || speedLabel.isNotEmpty())) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = colors.accentStart.copy(alpha = if (colors.isDark) 0.22f else 0.14f)
                    ) {
                        Text(
                            text = listOfNotNull(pctText, speedLabel.takeIf { it.isNotEmpty() }).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.accentText,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
                if (isInProgress) {
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Cancel download",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    if (task.status == DownloadStatus.COMPLETED) {
                        TextButton(
                            onClick = onOpenSaved,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                        ) {
                            Text("Open")
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Dismiss status",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            if (isInProgress) {
                val frac = task.progressFraction
                if (frac != null && task.status != DownloadStatus.SAVING) {
                    val smoothFrac by animateFloatAsState(
                        targetValue = frac.coerceIn(0f, 1f),
                        animationSpec = tween(220),
                        label = "bannerDownloadProgress"
                    )
                    LinearProgressIndicator(
                        progress = { smoothFrac },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = colors.accentStart,
                        trackColor = colors.border
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = colors.accentStart,
                        trackColor = colors.border
                    )
                }
            }
        }
    }
}

/**
 * Shared in-app Downloads Manager sheet showing live progress bars, speed, completed files, and system folder link.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsManagerBottomSheet(
    tasks: List<DownloadTaskProgress>,
    onDismiss: () -> Unit,
    onCancelTask: (String) -> Unit,
    onOpenTask: (DownloadTaskProgress) -> Unit,
    onClearFinished: () -> Unit,
    onOpenSystemFolder: () -> Unit
) {
    val colors = LocalMimirColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hasFinished = tasks.any {
        it.status == DownloadStatus.COMPLETED ||
            it.status == DownloadStatus.FAILED ||
            it.status == DownloadStatus.CANCELLED
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
                        text = "Downloads",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    val activeCount = tasks.count {
                        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.SAVING
                    }
                    Text(
                        text = if (activeCount > 0) "$activeCount downloading right now" else "Saved to your Downloads folder",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                }
                if (hasFinished) {
                    TextButton(
                        onClick = onClearFinished,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Clear")
                    }
                }
                TextButton(
                    onClick = onOpenSystemFolder,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.OpenInBrowser,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Files")
                }
            }

            if (tasks.isEmpty()) {
                StateNoticeCard(
                    title = "No recent in-app downloads",
                    message = "Downloads started from AI chats or the Built-in Browser appear here with live progress and speed.",
                    actionLabel = "Open System Downloads",
                    onAction = onOpenSystemFolder
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(tasks, key = { it.id }) { task ->
                        val isInProgress = task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.SAVING
                        val speedStr = MimirDownloadManager.formatSpeed(task.speedBytesPerSec)
                        val pctStr = task.progressFraction?.let { "${(it * 100f).toInt().coerceIn(0, 100)}%" }
                        val byteProgress = buildString {
                            if (task.bytesDownloaded > 0L) {
                                append(VideoStreamHelper.formatFileSize(task.bytesDownloaded) ?: "${task.bytesDownloaded} B")
                                if (task.totalBytes != null && task.totalBytes > 0L) {
                                    append(" / ")
                                    append(VideoStreamHelper.formatFileSize(task.totalBytes) ?: "")
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.background,
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = task.fileName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val line = when {
                                            isInProgress && task.segmentsTotal > 0 ->
                                                listOfNotNull(
                                                    "Segments ${task.segmentsDone}/${task.segmentsTotal}",
                                                    byteProgress.takeIf { it.isNotEmpty() },
                                                    speedStr.takeIf { it.isNotEmpty() }
                                                ).joinToString(" · ")
                                            isInProgress ->
                                                listOfNotNull(
                                                    byteProgress.takeIf { it.isNotEmpty() } ?: task.statusDetail,
                                                    speedStr.takeIf { it.isNotEmpty() }
                                                ).joinToString(" · ")
                                            else -> task.statusDetail
                                        }
                                        Text(
                                            text = line,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = when (task.status) {
                                                DownloadStatus.COMPLETED -> colors.success
                                                DownloadStatus.FAILED -> colors.error
                                                else -> colors.textSecondary
                                            },
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isInProgress) {
                                        if (pctStr != null) {
                                            Text(
                                                text = pctStr,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.accentText
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { onCancelTask(task.id) },
                                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                                        ) {
                                            Text("Cancel")
                                        }
                                    } else if (task.status == DownloadStatus.COMPLETED) {
                                        Button(
                                            onClick = { onOpenTask(task) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = colors.accentStart,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                                        ) {
                                            Text("Open")
                                        }
                                    }
                                }
                                if (isInProgress) {
                                    val frac = task.progressFraction
                                    if (frac != null && task.status != DownloadStatus.SAVING) {
                                        val smoothFrac by animateFloatAsState(
                                            targetValue = frac.coerceIn(0f, 1f),
                                            animationSpec = tween(220),
                                            label = "sheetDownloadProgress"
                                        )
                                        LinearProgressIndicator(
                                            progress = { smoothFrac },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(5.dp)
                                                .clip(RoundedCornerShape(3.dp)),
                                            color = colors.accentStart,
                                            trackColor = colors.border
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(5.dp)
                                                .clip(RoundedCornerShape(3.dp)),
                                            color = colors.accentStart,
                                            trackColor = colors.border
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
