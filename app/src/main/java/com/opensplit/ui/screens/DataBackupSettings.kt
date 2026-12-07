package com.opensplit.ui.screens

import com.opensplit.ui.theme.Symbol
import com.opensplit.data.ai.AI_PROVIDERS_CATALOG
import com.opensplit.data.ai.AiProviderInfo
import com.opensplit.data.ai.AiFeature
import com.opensplit.ui.components.SettingsGroupCard
import com.opensplit.ui.components.SettingsGroupDivider
import com.opensplit.ui.components.SymbolIcon
import com.opensplit.ui.components.responsiveContentWidth
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.opensplit.di.AppContainer
import com.opensplit.ui.components.ExportBottomSheet
import com.opensplit.ui.components.LocalSnackbarController
import com.opensplit.ui.components.StateLayout
import com.opensplit.ui.components.appHazeHeader
import com.opensplit.ui.components.appHazeSource
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.viewmodel.AccountUiState
import com.opensplit.ui.viewmodel.AccountViewModel
import com.opensplit.util.CurrencyFormatter
import dev.chrisbanes.haze.HazeState

/* =========================================================================================
 * 6. SUB-SCREEN: DATA, EXPORT & BACKUP
 * ========================================================================================= */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataBackupSubScreen(
    appContainer: AppContainer,
    onGroupImported: (String) -> Unit,
    expenseCount: Int,
    onExportClick: () -> Unit,
    onClearCache: suspend () -> Long,
    onBackupSettings: suspend () -> String = { "" },
    onRestoreSettings: suspend (String) -> Int = { 0 },
    onOpenRecurring: () -> Unit,
    onOpenRecentlyDeleted: () -> Unit,
    onBack: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .responsiveContentWidth(maxWidth = 760.dp)
        ) {
            androidx.compose.material3.TopAppBar(
                title = { Text("Data, Export & Backup", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    com.opensplit.ui.components.RoundBackButton(onClick = onBack)
                },
                windowInsets = WindowInsets(0, 0, 0, 0)
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            item {
                SettingsGroupCard(title = "Recurring & Deleted", icon = OpenSplitIcons.History) {
                    listOf(
                        Triple("Recurring bills", "Rent, utilities, subscriptions", OpenSplitIcons.Autorenew) to onOpenRecurring,
                        Triple("Recently deleted", "Restore expenses from the last 90 days", OpenSplitIcons.Delete) to onOpenRecentlyDeleted
                    ).forEachIndexed { index, (row, onClick) ->
                        if (index > 0) SettingsGroupDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onClick)
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SymbolIcon(row.third, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(row.first, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(row.second, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            SymbolIcon(OpenSplitIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item {
                GroupCsvImportCard(appContainer, onGroupImported)
            }
            item {
                SettingsGroupCard(title = "Export Data", icon = OpenSplitIcons.Download) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "$expenseCount ${if (expenseCount == 1) "expense" else "expenses"} recorded",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            onClick = onExportClick,
                            shapes = com.opensplit.ui.theme.appButtonShapes(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SymbolIcon(OpenSplitIcons.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Export Expenses")
                        }
                    }
                }
            }

            item {
                SettingsBackupCard(onBackupSettings, onRestoreSettings)
            }

            item {
                var isClearing by remember { mutableStateOf(false) }
                var clearedResult by remember { mutableStateOf<String?>(null) }
                val coroutineScope = rememberCoroutineScope()

                SettingsGroupCard(title = "Cache", icon = OpenSplitIcons.CleaningServices) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Images and temporary files",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        androidx.compose.animation.AnimatedVisibility(visible = isClearing) {
                            Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                                androidx.compose.material3.LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Clearing cache...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        clearedResult?.let { msg ->
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        OutlinedButton(
                            onClick = {
                                if (!isClearing) {
                                    isClearing = true
                                    clearedResult = null
                                    coroutineScope.launch {
                                        val freed = onClearCache()
                                        clearedResult = "Cleared ${com.opensplit.util.StorageStats.formatMb(freed)}"
                                        isClearing = false
                                    }
                                }
                            },
                            enabled = !isClearing,
                            shapes = com.opensplit.ui.theme.appButtonShapes(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isClearing) {
                                com.opensplit.ui.components.InlineLoadingIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Clearing...")
                            } else {
                                SymbolIcon(OpenSplitIcons.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Clear cache")
                            }
                        }
                    }
                }
            }
        }
    }
}
}


/** Save / restore app settings (theme, currency, notifications, budgets, pins...) as a JSON file. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsBackupCard(
    onBackupSettings: suspend () -> String,
    onRestoreSettings: suspend (String) -> Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = com.opensplit.ui.components.LocalSnackbarController.current
    val io = kotlinx.coroutines.Dispatchers.IO

    var pendingRestore by remember { mutableStateOf<Pair<String, List<String>>?>(null) }

    val saveLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) scope.launch {
            val ok = runCatching {
                val json = onBackupSettings()
                kotlinx.coroutines.withContext(io) {
                    context.contentResolver.openOutputStream(uri)!!.use { it.write(json.toByteArray()) }
                }
            }.isSuccess
            snackbar.showMessage(if (ok) "Settings backed up" else "Couldn't write the backup file")
        }
    }
    val openLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val json = kotlinx.coroutines.withContext(io) {
                    context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                }
                val summary = previewSettingsBackup(json)
                json to summary
            }.onSuccess { pendingRestore = it }
                .onFailure { snackbar.showMessage(it.message ?: "Not a valid settings backup") }
        }
    }

    pendingRestore?.let { (json, summaryLines) ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            icon = { SymbolIcon(OpenSplitIcons.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Restore settings backup?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "The following preferences will overwrite your current settings (API keys stay untouched):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    summaryLines.forEach { line ->
                        Text("• $line", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                Button(
                    shapes = com.opensplit.ui.theme.appButtonShapes(),
                    onClick = {
                        pendingRestore = null
                        scope.launch {
                            runCatching { onRestoreSettings(json) }
                                .onSuccess { snackbar.showMessage("Restored $it settings") }
                                .onFailure { snackbar.showMessage(it.message ?: "Couldn't restore settings") }
                        }
                    }
                ) { Text("Apply settings") }
            },
            dismissButton = {
                TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = { pendingRestore = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    SettingsGroupCard(title = "Settings Backup", icon = OpenSplitIcons.Settings) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "Theme, currency, notifications, budgets and pinned groups. API keys are never included.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { saveLauncher.launch("opensplit-settings.json") },
                    shapes = com.opensplit.ui.theme.appButtonShapes(),
                    modifier = Modifier.weight(1f)
                ) {
                    SymbolIcon(OpenSplitIcons.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Back up")
                }
                OutlinedButton(
                    onClick = { openLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    shapes = com.opensplit.ui.theme.appButtonShapes(),
                    modifier = Modifier.weight(1f)
                ) {
                    SymbolIcon(OpenSplitIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Restore")
                }
            }
        }
    }
}

/** Validates an exported settings JSON backup and returns human-readable lines summarizing its changes. */
internal fun previewSettingsBackup(json: String): List<String> {
    require(json.length < 1_000_000) { "File is too large to be a settings backup" }
    val root = org.json.JSONObject(json)
    require(root.optString("format") == "opensplit-settings") { "Not an OpenSplit settings backup" }
    require(root.optInt("version") in 1..1) { "Backup is from a newer OpenSplit version" }
    val values = root.getJSONObject("values")
    val lines = mutableListOf<String>()
    for (key in values.keys()) {
        if (key.contains("api_key") || key == "has_completed_permission_primer") continue
        val entry = values.optJSONObject(key) ?: continue
        val t = entry.optString("t")
        when (key) {
            "theme" -> lines.add("Theme: ${entry.optString("v")}")
            "dynamic_color" -> lines.add("Dynamic color: ${if (entry.optBoolean("v")) "On" else "Off"}")
            "notifications_enabled" -> lines.add("Notifications: ${if (entry.optBoolean("v")) "Enabled" else "Paused"}")
            "disabled_notification_types" -> {
                val n = entry.optJSONArray("v")?.length() ?: 0
                lines.add("Muted notification categories: $n")
            }
            "category_budgets" -> {
                val n = entry.optJSONArray("v")?.length() ?: 0
                lines.add("Category budgets: $n")
            }
            "pinned_group_order", "pinned_group_ids" -> {
                val arr = entry.optJSONArray("v")?.length() ?: entry.optString("v").split(',').count { it.isNotBlank() }
                lines.add("Pinned groups: $arr")
            }
            "muted_group_ids" -> {
                val n = entry.optJSONArray("v")?.length() ?: 0
                lines.add("Muted groups: $n")
            }
            "archived_group_ids" -> {
                val n = entry.optJSONArray("v")?.length() ?: 0
                lines.add("Archived groups: $n")
            }
            "ai_provider" -> lines.add("AI provider: ${entry.optString("v")}")
            "ai_enabled" -> lines.add("AI features: ${if (entry.optBoolean("v")) "On" else "Off"}")
            "reduce_motion" -> lines.add("Reduce motion: ${if (entry.optBoolean("v")) "On" else "Off"}")
            "haptics" -> lines.add("Haptics: ${if (entry.optBoolean("v")) "On" else "Off"}")
            else -> if (t.isNotBlank()) lines.add("${key.replace('_', ' ').replaceFirstChar { it.uppercase() }} updated")
        }
    }
    return lines.distinct().ifEmpty { listOf("No restorable settings in this file") }
}
