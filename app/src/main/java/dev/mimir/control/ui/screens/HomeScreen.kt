package dev.mimir.control.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.mimir.control.network.DownloadStatus
import dev.mimir.control.network.MimirDownloadManager
import dev.mimir.control.R
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.model.ActivePath
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.OpenInMode
import dev.mimir.control.data.model.TunnelState
import dev.mimir.control.ui.MainDestination
import dev.mimir.control.ui.MimirViewModel
import dev.mimir.control.ui.components.AiMonogramBadge
import dev.mimir.control.ui.components.DownloadsManagerBottomSheet
import dev.mimir.control.ui.components.MimirCard
import dev.mimir.control.ui.components.MimirLogoMark
import dev.mimir.control.ui.components.StateNoticeCard
import dev.mimir.control.ui.components.StatusDot
import dev.mimir.control.ui.components.livingTapScale
import dev.mimir.control.ui.theme.LocalMimirColors
import dev.mimir.control.ui.theme.parseHexColor
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class SearchScope(val label: String) {
    ALL("All"),
    AIS("AIs"),
    TEMPLATES("Templates"),
    LIFE_OS("Life OS"),
    SETTINGS("Settings")
}

@Composable
fun HomeScreen(
    viewModel: MimirViewModel,
    onOpenAiManager: () -> Unit
) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val allAis by viewModel.allAis.collectAsState()
    val templates by viewModel.templates.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val serverStatuses by viewModel.serverStatuses.collectAsState()
    val serviceHealth by viewModel.serviceHealth.collectAsState()
    val tunnelSnapshot by viewModel.tunnelSnapshot.collectAsState()
    val tailscaleState by viewModel.tailscaleState.collectAsState()
    val lastCheckedMs by viewModel.lastHealthCheckedEpochMs.collectAsState()
    val isOnline by viewModel.isOnline.collectAsState()
    val loadedWebAiIds by viewModel.loadedWebAiIds.collectAsState()
    val askAllSelectedIds by viewModel.askAllSelectedAiIds.collectAsState()
    val mimirTasks by viewModel.mimirTasks.collectAsState()
    val downloadTasks by MimirDownloadManager.downloadTasks.collectAsState()
    var showDownloadsSheet by remember { mutableStateOf(false) }
    val searchQuery by viewModel.searchQuery.collectAsState()

    var showScopeFilter by remember { mutableStateOf(false) }
    var activeScope by remember { mutableStateOf(SearchScope.ALL) }
    var showAddAccountDialog by remember { mutableStateOf(false) }

    val enabledAis = remember(allAis) {
        allAis.filter { it.isEnabled }.sortedBy { it.sortOrder }
    }
    val visibleLifeOs = remember(settings.showVaultwarden) {
        Defaults.defaultLifeOsServices.filter { it.isVisible || settings.showVaultwarden }
    }

    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greeting = when {
        hour < 12 -> stringResource(R.string.greeting_morning)
        hour < 17 -> stringResource(R.string.greeting_afternoon)
        else -> stringResource(R.string.greeting_evening)
    }
    val dateLabel = remember {
        SimpleDateFormat("EEE, d MMM", Locale.ENGLISH).format(Date())
    }
    val lastCheckedText = if (lastCheckedMs <= 0L) {
        stringResource(R.string.last_checked_never)
    } else {
        val formatted = remember(lastCheckedMs) {
            SimpleDateFormat("HH:mm:ss", Locale.ENGLISH).format(Date(lastCheckedMs))
        }
        stringResource(R.string.last_checked_fmt, formatted)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        val aiGridColumns = when {
            maxWidth >= 840.dp -> 4
            maxWidth >= 600.dp -> 3
            else -> 2
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Redesigned top masthead: crisp greeting, live status, and direct Browser / Alerts access
            item {
                val quickNetSummary = when {
                    !isOnline -> "Offline"
                    tunnelSnapshot.state == TunnelState.CONNECTED -> "Tunnel Active"
                    tailscaleState.isTailscaleVpnActive -> "Tailscale Ready"
                    else -> "Online"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MimirLogoMark(size = 38.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$dateLabel · $quickNetSummary",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val browserInteraction = remember { MutableInteractionSource() }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.accentStart.copy(alpha = if (colors.isDark) 0.18f else 0.11f),
                        modifier = Modifier
                            .livingTapScale(interactionSource = browserInteraction)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                role = Role.Button,
                                interactionSource = browserInteraction,
                                indication = androidx.compose.material3.ripple()
                            ) { viewModel.openManualBrowser() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = "Open Built-in Browser",
                                tint = colors.accentText,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Browser",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accentText,
                                maxLines = 1
                            )
                        }
                    }
                    IconButton(
                        onClick = { viewModel.navigate(MainDestination.NTFY) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Notifications,
                            contentDescription = stringResource(R.string.ntfy_title),
                            tint = colors.textPrimary
                        )
                    }
                }
            }

            item {
                AnimatedVisibility(
                    visible = !isOnline,
                    enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
                ) {
                    StateNoticeCard(
                        title = stringResource(R.string.offline_title),
                        message = stringResource(R.string.offline_message),
                        isOffline = true,
                        actionLabel = stringResource(R.string.retry_check),
                        onAction = { viewModel.recheckConnectivity() }
                    )
                }
            }

            // Streamlined Search Bar with inline scope filter
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { viewModel.updateSearchQuery(it) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_hint),
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Search",
                            tint = colors.textSecondary
                        )
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { viewModel.updateSearchQuery("") },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.clear_search),
                                        tint = colors.textSecondary
                                    )
                                }
                            }
                            IconButton(
                                onClick = { viewModel.openVoiceCommandDialog() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Mic,
                                    contentDescription = "Voice command",
                                    tint = colors.accentText
                                )
                            }
                            IconButton(
                                onClick = { showScopeFilter = !showScopeFilter },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Tune,
                                    contentDescription = "Filter search scope",
                                    tint = if (showScopeFilter) colors.accentText else colors.textSecondary
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.accentStart,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    )
                )
                AnimatedVisibility(
                    visible = showScopeFilter,
                    enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(SearchScope.entries) { scope ->
                                FilterChip(
                                    selected = activeScope == scope,
                                    onClick = { activeScope = scope },
                                    label = { Text(scope.label) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (searchQuery.isNotBlank()) {
                val q = searchQuery.trim().lowercase()
                val matchedAis = if (activeScope == SearchScope.ALL || activeScope == SearchScope.AIS) {
                    allAis.filter {
                        it.name.lowercase().contains(q) ||
                            it.accountLabel.lowercase().contains(q) ||
                            it.category.label.lowercase().contains(q) ||
                            it.subtitle.lowercase().contains(q)
                    }
                } else emptyList()

                val matchedTemplates = if (activeScope == SearchScope.ALL || activeScope == SearchScope.TEMPLATES) {
                    templates.filter {
                        it.title.lowercase().contains(q) || it.content.lowercase().contains(q)
                    }
                } else emptyList()

                val matchedServices = if (activeScope == SearchScope.ALL || activeScope == SearchScope.LIFE_OS) {
                    visibleLifeOs.filter {
                        it.name.lowercase().contains(q) || it.subtitle.lowercase().contains(q)
                    }
                } else emptyList()

                val settingsEntries = listOf(
                    "Theme & Accent",
                    "SSH Key & Server Profiles",
                    "Tailscale Auto-Connect",
                    "App Lock & FLAG_SECURE",
                    "Backup & Restore JSON",
                    "ntfy Notifications",
                    "Privacy Policy & Updates"
                )
                val matchedSettings = if (activeScope == SearchScope.ALL || activeScope == SearchScope.SETTINGS) {
                    settingsEntries.filter { it.lowercase().contains(q) }
                } else emptyList()

                if (matchedAis.isEmpty() && matchedTemplates.isEmpty() && matchedServices.isEmpty() && matchedSettings.isEmpty()) {
                    item {
                        StateNoticeCard(
                            title = "No matching items",
                            message = "Nothing matched \"$searchQuery\" in ${activeScope.label}.",
                            actionLabel = stringResource(R.string.clear_search),
                            onAction = { viewModel.updateSearchQuery("") }
                        )
                    }
                } else {
                    if (matchedAis.isNotEmpty()) {
                        item {
                            Text(
                                text = "AI Tools (${matchedAis.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                        }
                        items(matchedAis, key = { "search_ai_${it.id}" }) { ai ->
                            val acctSuffix = if (ai.accountLabel.isNotBlank()) " • ${ai.accountLabel}" else ""
                            SearchResultRow(
                                title = "${ai.name}$acctSuffix",
                                subtitle = "${ai.category.label} • ${ai.openInMode.label}",
                                onClick = {
                                    if (!ai.isEnabled) viewModel.toggleAiEnabled(ai, true)
                                    viewModel.openExternalOrCustomTab(context, ai)
                                }
                            )
                        }
                    }
                    if (matchedTemplates.isNotEmpty()) {
                        item {
                            Text(
                                text = "Prompt Templates (${matchedTemplates.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                        }
                        items(matchedTemplates, key = { "search_tpl_${it.id}" }) { tpl ->
                            SearchResultRow(
                                title = tpl.title,
                                subtitle = tpl.content.take(80),
                                onClick = {
                                    viewModel.updateAskAllPrompt(tpl.content)
                                    viewModel.setAskAllMode(true)
                                    viewModel.navigate(MainDestination.AI_CHAT)
                                }
                            )
                        }
                    }
                    if (matchedServices.isNotEmpty()) {
                        item {
                            Text(
                                text = "Life OS Services (${matchedServices.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                        }
                        items(matchedServices, key = { "search_svc_${it.id}" }) { svc ->
                            SearchResultRow(
                                title = "${svc.name} (${svc.subtitle})",
                                subtitle = "Port ${svc.remotePort}",
                                onClick = { viewModel.openLifeOsService(svc) }
                            )
                        }
                    }
                    if (matchedSettings.isNotEmpty()) {
                        item {
                            Text(
                                text = "Settings",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                        }
                        items(matchedSettings) { entry ->
                            SearchResultRow(
                                title = entry,
                                subtitle = "Open Settings",
                                onClick = { viewModel.navigate(MainDestination.SETTINGS) }
                            )
                        }
                    }
                }
            } else {
                // Unified Command Deck: Mimir Task + Ask All + Tunnel + Downloads
                item {
                    val askAllCount = enabledAis.count { it.id in askAllSelectedIds }
                    val returnedTaskCount = mimirTasks.count { it.outputText.isNotBlank() }
                    val (tunnelLabel, tunnelColor) = when {
                        tunnelSnapshot.state == TunnelState.CONNECTED -> "Tunnel On" to colors.success
                        tunnelSnapshot.state == TunnelState.CONNECTING ||
                            tunnelSnapshot.state == TunnelState.RECONNECTING -> "Connecting" to colors.warning
                        tailscaleState.isTailscaleVpnActive -> "Tailscale" to colors.accentText
                        else -> "Tunnel Off" to colors.textSecondary
                    }
                    Column(
                        modifier = Modifier.animateContentSize(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val taskBtnInteraction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .weight(1.1f)
                                    .livingTapScale(interactionSource = taskBtnInteraction)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(colors.accentStart, colors.accentHighlight)
                                        )
                                    )
                                    .clickable(
                                        role = Role.Button,
                                        interactionSource = taskBtnInteraction,
                                        indication = androidx.compose.material3.ripple()
                                    ) {
                                        viewModel.openTaskRunner()
                                    }
                                    .padding(horizontal = 13.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = if (returnedTaskCount > 0) "Mimir Task ($returnedTaskCount)" else "Mimir Task",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                        contentDescription = "Open Mimir Task Runner",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            val askAllInteraction = remember { MutableInteractionSource() }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier
                                    .weight(1f)
                                    .livingTapScale(interactionSource = askAllInteraction)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(
                                        role = Role.Button,
                                        interactionSource = askAllInteraction,
                                        indication = androidx.compose.material3.ripple()
                                    ) {
                                        viewModel.setAskAllMode(true)
                                        viewModel.navigate(MainDestination.AI_CHAT)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AutoAwesome,
                                            contentDescription = null,
                                            tint = colors.accentText,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Text(
                                            text = "Ask All ($askAllCount)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val voiceInteraction = remember { MutableInteractionSource() }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.accentStart.copy(alpha = if (colors.isDark) 0.18f else 0.11f),
                                border = BorderStroke(1.dp, colors.accentStart.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .weight(0.74f)
                                    .livingTapScale(interactionSource = voiceInteraction)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(
                                        role = Role.Button,
                                        interactionSource = voiceInteraction,
                                        indication = androidx.compose.material3.ripple()
                                    ) {
                                        viewModel.openVoiceCommandDialog()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Mic,
                                        contentDescription = "Voice Command",
                                        tint = colors.accentText,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = "Voice",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.accentText,
                                        maxLines = 1
                                    )
                                }
                            }

                            val tunnelInteraction = remember { MutableInteractionSource() }
                            val animatedTunnelTint by animateColorAsState(
                                targetValue = tunnelColor,
                                animationSpec = tween(280),
                                label = "tunnelChipTint"
                            )
                            val tunnelBorderColor by animateColorAsState(
                                targetValue = if (tunnelSnapshot.state == TunnelState.CONNECTED ||
                                    tunnelSnapshot.state == TunnelState.CONNECTING ||
                                    tunnelSnapshot.state == TunnelState.RECONNECTING
                                ) {
                                    tunnelColor.copy(alpha = 0.55f)
                                } else {
                                    colors.border
                                },
                                animationSpec = tween(280),
                                label = "tunnelChipBorder"
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, tunnelBorderColor),
                                modifier = Modifier
                                    .weight(1.12f)
                                    .livingTapScale(interactionSource = tunnelInteraction)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(
                                        role = Role.Button,
                                        interactionSource = tunnelInteraction,
                                        indication = androidx.compose.material3.ripple()
                                    ) {
                                        viewModel.navigate(MainDestination.SERVER_CONTROL)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Shield,
                                        contentDescription = tunnelLabel,
                                        tint = animatedTunnelTint,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = when (tunnelLabel) {
                                            "Tunnel On" -> "Tunnel: On"
                                            "Tunnel Off" -> "Tunnel: Off"
                                            else -> tunnelLabel
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            val activeDl = downloadTasks.firstOrNull {
                                it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.SAVING
                            }
                            val dlInteraction = remember { MutableInteractionSource() }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, if (activeDl != null) colors.accentStart else colors.border),
                                modifier = Modifier
                                    .weight(1.14f)
                                    .livingTapScale(interactionSource = dlInteraction)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(
                                        role = Role.Button,
                                        interactionSource = dlInteraction,
                                        indication = androidx.compose.material3.ripple()
                                    ) {
                                        showDownloadsSheet = true
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Download,
                                        contentDescription = "Open Downloads",
                                        tint = if (activeDl != null) colors.accentText else colors.textPrimary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    val speedStr = activeDl?.let { MimirDownloadManager.formatSpeed(it.speedBytesPerSec) }.orEmpty()
                                    Text(
                                        text = when {
                                            activeDl != null && speedStr.isNotEmpty() -> speedStr
                                            activeDl != null -> "Downloading"
                                            else -> "Downloads"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (activeDl != null) colors.accentText else colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Your AI & Accounts Section
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.section_your_ai),
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(
                            onClick = { showAddAccountDialog = true },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(stringResource(R.string.action_add_account), color = colors.accentText)
                        }
                        TextButton(
                            onClick = onOpenAiManager,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(stringResource(R.string.action_manage), color = colors.textSecondary)
                        }
                    }
                }

                if (enabledAis.isEmpty()) {
                    item {
                        StateNoticeCard(
                            title = "No AIs enabled",
                            message = "Enable tools from the catalogue or add your own in Add AI.",
                            actionLabel = "Open Add AI",
                            onAction = { viewModel.navigate(MainDestination.ADD_AI) }
                        )
                    }
                } else {
                    val rows = enabledAis.chunked(aiGridColumns)
                    items(rows) { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (ai in rowItems) {
                                AiDashboardCard(
                                    ai = ai,
                                    isLoaded = ai.id in loadedWebAiIds,
                                    hasApiKey = viewModel.secureVault.hasApiKey(ai.id),
                                    modifier = Modifier.weight(1f),
                                    onClick = { viewModel.selectAiAndOpen(ai.id) }
                                )
                            }
                            repeat(aiGridColumns - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Server Status Section
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.section_server_status),
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.textPrimary
                            )
                            Text(
                                text = lastCheckedText,
                                style = MaterialTheme.typography.labelMedium,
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
                                tint = colors.textSecondary
                            )
                        }
                        TextButton(
                            onClick = { viewModel.navigate(MainDestination.SERVER_CONTROL) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(stringResource(R.string.action_view_all), color = colors.accentText)
                        }
                    }
                }

                items(settings.servers, key = { it.id }) { server ->
                    val status = serverStatuses[server.id]
                    val dotColor = when (status?.isReachable) {
                        true -> colors.success
                        false -> colors.error
                        null -> colors.textSecondary
                    }
                    val statusLabel = when (status?.isReachable) {
                        true -> if (server.isHermes && status.hermesGatewayActive != true) {
                            "Reachable"
                        } else {
                            "Online"
                        }
                        false -> "Offline"
                        null -> "Unknown"
                    }
                    MimirCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { viewModel.navigate(MainDestination.SERVER_CONTROL) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .background(
                                        colors.accentStart.copy(alpha = 0.16f),
                                        RoundedCornerShape(10.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Dns,
                                    contentDescription = server.name,
                                    tint = colors.accentText
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = server.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val hostSummary = if (server.host.isNotBlank()) {
                                    "${server.host}:${server.sshPort}"
                                } else {
                                    "Host not configured"
                                }
                                Text(
                                    text = "$hostSummary • ${status?.detail ?: "Connect to check"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = dotColor.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusDot(
                                        color = dotColor,
                                        description = "${server.name} status: $statusLabel",
                                        isActive = status?.isReachable == true
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = statusLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = dotColor,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                // Life OS Section
                item {
                    SectionHeader(
                        title = stringResource(R.string.section_life_os),
                        actionLabel = stringResource(R.string.action_open_hub),
                        onAction = { viewModel.navigate(MainDestination.LIFE_OS) }
                    )
                }

                item {
                    val memos = visibleLifeOs.first { it.id == "memos" }
                    val vikunja = visibleLifeOs.first { it.id == "vikunja" }
                    val radicale = visibleLifeOs.first { it.id == "radicale" }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LifeOsMiniCard(
                            title = "Notes",
                            metric = serviceHealth[memos.id]?.metricText ?: "—",
                            icon = Icons.Outlined.EditNote,
                            tint = if (colors.isDark) Color(0xFFF59E0B) else Color(0xFFB45309),
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.openLifeOsService(memos) }
                        )
                        LifeOsMiniCard(
                            title = "Tasks",
                            metric = serviceHealth[vikunja.id]?.metricText ?: "—",
                            icon = Icons.Outlined.Checklist,
                            tint = if (colors.isDark) Color(0xFF4D7CFE) else Color(0xFF1D4ED8),
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.openLifeOsService(vikunja) }
                        )
                        LifeOsMiniCard(
                            title = "Calendar",
                            metric = serviceHealth[radicale.id]?.metricText ?: "—",
                            icon = Icons.Outlined.CalendarMonth,
                            tint = if (colors.isDark) Color(0xFFEC4899) else Color(0xFFBE185D),
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.openLifeOsService(radicale) }
                        )
                    }
                }

                item {
                    val quickServices = visibleLifeOs.filter {
                        it.id in setOf("deeptutor", "dashboard", "ntfy", "gatus")
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(quickServices, key = { it.id }) { svc ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { viewModel.openLifeOsService(svc) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = svc.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textPrimary,
                                        fontWeight = FontWeight.Medium
                                    )
                                    val metric = serviceHealth[svc.id]?.metricText
                                    if (!metric.isNullOrBlank() && metric != "—") {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = metric,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.success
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

    if (showAddAccountDialog) {
        val webProviders = remember(allAis) {
            allAis.filter { it.providerType == AiProviderType.WEB }.distinctBy { it.name.lowercase() }
        }
        var selectedBase by remember(webProviders) { mutableStateOf(webProviders.firstOrNull()) }
        var acctLabel by remember { mutableStateOf("Work") }

        AlertDialog(
            onDismissRequest = { showAddAccountDialog = false },
            title = { Text(stringResource(R.string.add_account_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Pick an AI provider to add a separate login session for another account:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(webProviders, key = { "clone_${it.id}" }) { ai ->
                            FilterChip(
                                selected = selectedBase?.id == ai.id,
                                onClick = { selectedBase = ai },
                                label = { Text(ai.name) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = acctLabel,
                        onValueChange = { acctLabel = it },
                        label = { Text("Account label (e.g. Work, Personal, Account 2)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = if (selectedBase?.id == "gemini") {
                            "Creates an isolated WebView or Google multi-user tab so your second account stays separate."
                        } else {
                            "Uses an isolated WebView cookie and storage profile so both accounts stay logged in."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        selectedBase?.let { src ->
                            val openMode = if (src.openInMode == OpenInMode.TELEGRAM_APP) {
                                OpenInMode.TELEGRAM_APP
                            } else {
                                OpenInMode.WEBVIEW
                            }
                            viewModel.duplicateAiAccount(
                                source = src,
                                accountLabel = acctLabel,
                                openMode = openMode,
                                selectImmediately = true
                            )
                        }
                        showAddAccountDialog = false
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Create & Open") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAddAccountDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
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

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        TextButton(
            onClick = onAction,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
        ) {
            Text(actionLabel, color = colors.accentText)
        }
    }
}

@Composable
private fun AiDashboardCard(
    ai: AiEntry,
    isLoaded: Boolean,
    hasApiKey: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = LocalMimirColors.current
    val brandColor = parseHexColor(ai.colorHex)
    val (dotColor, statusText) = when {
        ai.providerType == AiProviderType.OPENAI_API && hasApiKey -> colors.success to "Ready"
        ai.providerType == AiProviderType.OPENAI_API -> colors.warning to "Add key"
        ai.openInMode == OpenInMode.TELEGRAM_APP -> colors.accentText to "Telegram"
        ai.openInMode == OpenInMode.CUSTOM_TAB -> colors.accentText to "In-App"
        ai.openInMode == OpenInMode.EXTERNAL_BROWSER -> colors.accentText to "Browser"
        isLoaded -> colors.success to "Opened"
        else -> colors.textSecondary to "Open"
    }

    val cardInteraction = remember { MutableInteractionSource() }
    val cardPressed by cardInteraction.collectIsPressedAsState()
    val borderTint by animateColorAsState(
        targetValue = when {
            cardPressed -> brandColor.copy(alpha = 0.72f)
            ai.accountLabel.isNotBlank() || ai.isolatedProfile -> brandColor.copy(alpha = 0.45f)
            else -> colors.border
        },
        animationSpec = tween(180),
        label = "aiCardBorder"
    )
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, borderTint),
        modifier = modifier
            .livingTapScale(interactionSource = cardInteraction)
            .defaultMinSize(minHeight = 72.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        brandColor.copy(alpha = if (colors.isDark) 0.11f else 0.07f),
                        colors.surface
                    )
                )
            )
            .clickable(
                role = Role.Button,
                interactionSource = cardInteraction,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AiMonogramBadge(label = ai.iconKey, colorHex = ai.colorHex, size = 34.dp)
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ai.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                if (ai.accountLabel.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = brandColor.copy(alpha = 0.20f)
                    ) {
                        Text(
                            text = ai.accountLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(
                            color = dotColor,
                            description = "${ai.name} $statusText",
                            isActive = isLoaded
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun LifeOsMiniCard(
    title: String,
    metric: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = LocalMimirColors.current
    MimirCard(
        modifier = modifier.defaultMinSize(minHeight = 90.dp),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(tint.copy(alpha = 0.16f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = metric,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SearchResultRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val colors = LocalMimirColors.current
    MimirCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.textSecondary
            )
        }
    }
}
