package dev.mimir.control.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Upload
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.mimir.control.R
import dev.mimir.control.data.backup.BackupImportPreview
import dev.mimir.control.data.model.AiCategory
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.OpenInMode
import dev.mimir.control.ui.MainDestination
import dev.mimir.control.ui.MimirViewModel
import dev.mimir.control.ui.components.AiMonogramBadge
import dev.mimir.control.ui.components.GradientPrimaryButton
import dev.mimir.control.ui.components.MimirCard
import dev.mimir.control.ui.theme.LocalMimirColors
import dev.mimir.control.ui.theme.parseHexColor
import kotlinx.coroutines.launch

private val colourSwatches = listOf(
    "#C2410C",
    "#047857",
    "#1D4ED8",
    "#6D28D9",
    "#BE185D",
    "#0F766E",
    "#B45309"
)

private val iconChoices = listOf("AI", "🤖", "✨", "💻", "🔎", "🎨", "🎙️", "⚡", "M")

@Composable
fun AddAiScreen(
    viewModel: MimirViewModel,
    onSensitiveDialogChanged: (Boolean) -> Unit = {}
) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allAis by viewModel.allAis.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val isServerUnlocked by viewModel.isServerAreaUnlocked.collectAsState()
    val apiTestStatus by viewModel.apiTestStatus.collectAsState()

    var providerType by remember { mutableStateOf(AiProviderType.WEB) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var apiBaseUrl by remember { mutableStateOf("https://api.openai.com/v1") }
    var apiModel by remember { mutableStateOf("gpt-4o-mini") }
    var apiKey by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(AiCategory.CHAT) }
    var selectedColorHex by remember { mutableStateOf(colourSwatches.first()) }
    var selectedIconKey by remember { mutableStateOf(iconChoices.first()) }
    var openInMode by remember { mutableStateOf(OpenInMode.WEBVIEW) }
    var accountLabel by remember { mutableStateOf("") }
    var isolatedProfile by remember { mutableStateOf(true) }
    var showAllCatalogue by remember { mutableStateOf(false) }
    var pendingImportPreview by remember { mutableStateOf<BackupImportPreview?>(null) }

    onSensitiveDialogChanged(providerType == AiProviderType.OPENAI_API || pendingImportPreview != null)

    DisposableEffect(Unit) {
        onDispose { onSensitiveDialogChanged(false) }
    }

    val catalogueItems = remember(allAis, showAllCatalogue) {
        val cats = allAis.filter { it.isCatalogueItem }.sortedBy { it.sortOrder }
        if (showAllCatalogue) cats else cats.take(4)
    }

    val exportAiJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val jsonText = viewModel.exportBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(jsonText.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(context, "Exported AI list (secrets excluded)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val importAiJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                val res = viewModel.previewBackupImport(raw)
                res.onSuccess { preview ->
                    pendingImportPreview = preview
                }.onFailure { err ->
                    Toast.makeText(context, "Invalid JSON: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = colors.background,
        unfocusedContainerColor = colors.background,
        focusedBorderColor = colors.accentStart,
        unfocusedBorderColor = colors.border,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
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
                    Text(
                        text = stringResource(R.string.add_ai_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.textPrimary
                    )
                    Text(
                        text = stringResource(R.string.add_ai_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            }
        }

        // Live Home Card Preview
        item {
            val previewColor = parseHexColor(selectedColorHex)
            val previewName = name.trim().ifEmpty { "New AI Workspace" }
            val previewMode = if (providerType == AiProviderType.OPENAI_API) {
                apiModel.ifBlank { "OpenAI API" }
            } else {
                openInMode.label
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, previewColor.copy(alpha = 0.42f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(previewColor.copy(alpha = 0.08f), colors.surface)
                        )
                    )
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AiMonogramBadge(label = selectedIconKey, colorHex = selectedColorHex, size = 44.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = previewName,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (accountLabel.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = previewColor.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = accountLabel.trim(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${category.label} • $previewMode",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = colors.surfaceElevated
                    ) {
                        Text(
                            text = "Preview",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accentText,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Segmented Provider Type Switcher
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        AiProviderType.WEB to "Website / Account",
                        AiProviderType.OPENAI_API to "OpenAI API Key"
                    ).forEach { (type, label) ->
                        val active = providerType == type
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .then(
                                    if (active) {
                                        Modifier.background(
                                            Brush.horizontalGradient(
                                                listOf(colors.accentStart, colors.accentEnd)
                                            )
                                        )
                                    } else {
                                        Modifier.background(Color.Transparent)
                                    }
                                )
                                .clickable(role = Role.Tab) {
                                    providerType = type
                                    viewModel.clearApiTestStatus()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) Color.White else colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Grouped Configuration Form Card
        item {
            MimirCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Name") },
                        placeholder = { Text("e.g. Claude, ChatGPT, My AI") },
                        leadingIcon = {
                            Icon(Icons.Outlined.SmartToy, contentDescription = null, tint = colors.textSecondary)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors
                    )

                    OutlinedTextField(
                        value = accountLabel,
                        onValueChange = { accountLabel = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Account Label (optional, for multiple logins)") },
                        placeholder = { Text("e.g. Work, Personal, Account 2") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors
                    )

                    if (providerType == AiProviderType.WEB) {
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Website URL (HTTPS)") },
                            placeholder = { Text("https://your-ai-domain") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Language, contentDescription = null, tint = colors.textSecondary)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors
                        )

                        Text("Open mode", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                listOf(
                                    OpenInMode.WEBVIEW to "In-app WebView",
                                    OpenInMode.CUSTOM_TAB to "Fast In-App Browser",
                                    OpenInMode.EXTERNAL_BROWSER to "In-App Browser"
                                )
                            ) { (mode, label) ->
                                FilterChip(
                                    selected = openInMode == mode,
                                    onClick = { openInMode = mode },
                                    label = { Text(label) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }

                        if (openInMode == OpenInMode.WEBVIEW) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Separate Login Session", style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
                                    Text(
                                        "Isolates cookies & storage from your other accounts",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textSecondary
                                    )
                                }
                                Switch(
                                    checked = isolatedProfile,
                                    onCheckedChange = { isolatedProfile = it }
                                )
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = apiBaseUrl,
                            onValueChange = { apiBaseUrl = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("API Base URL (HTTPS)") },
                            placeholder = { Text("https://api.openai.com/v1") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors
                        )
                        OutlinedTextField(
                            value = apiModel,
                            onValueChange = { apiModel = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Model Name") },
                            placeholder = { Text("gpt-4o-mini") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors
                        )
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("API Key (Keystore-encrypted)") },
                            placeholder = { Text("sk-...") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors
                        )
                        OutlinedButton(
                            onClick = { viewModel.testApiConnection(apiBaseUrl, apiModel, apiKey) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Test connection")
                        }
                        if (apiTestStatus != null) {
                            Text(
                                text = apiTestStatus!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (apiTestStatus!!.startsWith("Connected")) colors.success else colors.warning
                            )
                        }
                    }

                    HorizontalDivider(color = colors.border)

                    Text("Category", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AiCategory.entries) { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.label) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }

                    Text("Badge Icon", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(iconChoices) { glyph ->
                            val selected = selectedIconKey == glyph
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) colors.accentStart.copy(alpha = 0.14f) else colors.background,
                                border = BorderStroke(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) colors.accentStart else colors.border
                                ),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .clickable { selectedIconKey = glyph }
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = glyph, color = colors.textPrimary)
                                }
                            }
                        }
                    }

                    Text("Colour", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(colourSwatches) { swatch ->
                            val isSelected = selectedColorHex == swatch
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .semantics {
                                        role = Role.RadioButton
                                        contentDescription = "Color $swatch"
                                    }
                                    .clickable { selectedColorHex = swatch },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(parseHexColor(swatch))
                                        .border(
                                            width = if (isSelected) 2.5.dp else 0.dp,
                                            color = if (isSelected) colors.textPrimary else Color.Transparent,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "Selected",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    GradientPrimaryButton(
                        text = stringResource(R.string.add_ai_button),
                        onClick = {
                            val cleanName = name.trim()
                            if (cleanName.isEmpty()) {
                                Toast.makeText(context, "Enter an AI name", Toast.LENGTH_SHORT).show()
                                return@GradientPrimaryButton
                            }
                            if (providerType == AiProviderType.WEB) {
                                val cleanUrl = url.trim()
                                if (!cleanUrl.startsWith("https://")) {
                                    Toast.makeText(context, "Website URL must start with https://", Toast.LENGTH_SHORT).show()
                                    return@GradientPrimaryButton
                                }
                                viewModel.addCustomAi(
                                    name = cleanName,
                                    url = cleanUrl,
                                    category = category,
                                    colorHex = selectedColorHex,
                                    iconKey = selectedIconKey,
                                    openInMode = openInMode,
                                    providerType = AiProviderType.WEB,
                                    apiBaseUrl = "",
                                    apiModel = "",
                                    apiKey = "",
                                    accountLabel = accountLabel,
                                    isolatedProfile = isolatedProfile
                                )
                            } else {
                                if (!apiBaseUrl.trim().startsWith("https://") || apiModel.isBlank()) {
                                    Toast.makeText(context, "Enter an HTTPS API Base URL and model name", Toast.LENGTH_SHORT).show()
                                    return@GradientPrimaryButton
                                }
                                viewModel.addCustomAi(
                                    name = cleanName,
                                    url = apiBaseUrl.trim(),
                                    category = category,
                                    colorHex = selectedColorHex,
                                    iconKey = selectedIconKey,
                                    openInMode = OpenInMode.WEBVIEW,
                                    providerType = AiProviderType.OPENAI_API,
                                    apiBaseUrl = apiBaseUrl,
                                    apiModel = apiModel,
                                    apiKey = apiKey,
                                    accountLabel = accountLabel,
                                    isolatedProfile = false
                                )
                            }
                            name = ""
                            url = ""
                            apiKey = ""
                            accountLabel = ""
                            Toast.makeText(context, "$cleanName added", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Curated Catalogue
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.catalogue_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { showAllCatalogue = !showAllCatalogue },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = if (showAllCatalogue) stringResource(R.string.show_less) else stringResource(R.string.see_all),
                        color = colors.accentText
                    )
                }
            }
        }

        items(catalogueItems, key = { it.id }) { item ->
            MimirCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AiMonogramBadge(label = item.iconKey, colorHex = item.colorHex, size = 38.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                        Text(
                            text = item.subtitle.ifBlank { item.category.label },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }
                    Switch(
                        checked = item.isEnabled,
                        onCheckedChange = { checked ->
                            viewModel.toggleAiEnabled(item, checked)
                        }
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { exportAiJsonLauncher.launch("mimir-ai-backup.json") },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export JSON")
                }
                OutlinedButton(
                    onClick = {
                        if (settings.serverLockEnabled && !isServerUnlocked) {
                            Toast.makeText(context, "Unlock Server Control before importing backup JSON", Toast.LENGTH_LONG).show()
                            viewModel.navigate(MainDestination.SERVER_CONTROL)
                        } else {
                            importAiJsonLauncher.launch(arrayOf("application/json"))
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import JSON")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    pendingImportPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { pendingImportPreview = null },
            title = { Text("Confirm Backup Import") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Ready to import ${preview.aiCount} AIs and ${preview.templateCount} templates.")
                    if (preview.hasSecurityChanges) {
                        Text(
                            "Security-relevant changes detected:",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.warning
                        )
                        preview.securityDiffs.forEach { d ->
                            Text("• $d", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    preview.warnings.forEach { w ->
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
                                res.getOrElse { "Import failed: ${it.message}" },
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Apply Import") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingImportPreview = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }
}
