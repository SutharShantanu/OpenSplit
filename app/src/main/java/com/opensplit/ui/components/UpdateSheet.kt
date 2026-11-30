package com.opensplit.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.opensplit.data.update.AppUpdater
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTokens
import kotlinx.coroutines.launch

/** Provided once in MainActivity so Settings can trigger a manual check. */
val LocalAppUpdater = staticCompositionLocalOf<AppUpdater> {
    error("No AppUpdater provided")
}

/**
 * Modal bottom sheet shown whenever [AppUpdater.state] holds a release: offers to download and
 * install it, shows an expressive wavy progress bar while downloading, then an Install button.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateSheet(updater: AppUpdater) {
    val state by updater.state.collectAsStateWithLifecycle()
    val release = when (val s = state) {
        is AppUpdater.State.Available -> s.release
        is AppUpdater.State.Downloading -> s.release
        is AppUpdater.State.Downloaded -> s.release
        is AppUpdater.State.Installing -> s.release
        else -> null
    } ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val downloading = state is AppUpdater.State.Downloading || state is AppUpdater.State.Installing
    // Back from the "install unknown apps" screen: continue the install if it is now allowed.
    androidx.lifecycle.compose.LifecycleResumeEffect(state) {
        val s = state
        if (s is AppUpdater.State.Downloaded && s.needsPermission) updater.install()
        onPauseOrDispose {}
    }

    ModalBottomSheet(
        onDismissRequest = { if (!downloading) updater.dismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BottomSheetDefaults.ContainerColor,
        shape = BottomSheetDefaults.ExpandedShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .responsiveContentWidth(maxWidth = 560.dp)
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SymbolIcon(
                            symbol = OpenSplitIcons.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        "Update available",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    val size = if (release.apkBytes > 0) " · ${release.apkBytes / 1_048_576} MB" else ""
                    Text(
                        "${release.tag}$size",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (release.notes.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(OpenSplitTokens.ShapeLarge),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        release.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    )
                }
            }

            when (val s = state) {
                is AppUpdater.State.Downloading -> {
                    val progress = s.progress
                    UpdateProgressRow(
                        progress = progress,
                        label = if (progress == null) "Downloading…" else "Downloading… ${(progress * 100).toInt()}%",
                        detail = if (s.totalBytes > 0) "%.1f of %.1f MB".format(s.bytes / 1_048_576f, s.totalBytes / 1_048_576f) else null
                    )
                }
                is AppUpdater.State.Installing -> UpdateProgressRow(
                    progress = s.progress,
                    label = "Installing… ${(s.progress * 100).toInt()}%",
                    detail = "Android may ask you to confirm"
                )
                is AppUpdater.State.Downloaded -> {
                    if (s.needsPermission) {
                        Text(
                            "To install updates, allow OpenSplit to install apps. You'll come straight back here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            shapes = com.opensplit.ui.theme.appButtonShapes(),
                            onClick = { updater.openInstallPermissionSettings() },
                            modifier = Modifier.fillMaxWidth().heightIn(min = androidx.compose.material3.ButtonDefaults.MediumContainerHeight)
                        ) { Text("Allow installs from OpenSplit") }
                    } else {
                        Button(
                            shapes = com.opensplit.ui.theme.appButtonShapes(),
                            onClick = { updater.install() },
                            modifier = Modifier.fillMaxWidth().heightIn(min = androidx.compose.material3.ButtonDefaults.MediumContainerHeight)
                        ) { Text("Install") }
                    }
                }
                else -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = { updater.dismiss() }) { Text("Later") }
                        Button(
                            shapes = com.opensplit.ui.theme.appButtonShapes(),
                            onClick = { scope.launch { updater.downloadAndInstall(release) } },
                            modifier = Modifier.weight(1f)
                        ) { Text("Download & install") }
                    }
                }
            }

            TextButton(
                shapes = com.opensplit.ui.theme.appButtonShapes(),
                onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.pageUrl))) },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) { Text("View release on GitHub") }
        }
    }
}

/** One-time "What's new" sheet after an update, fed by the installed version's release notes. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WhatsNewSheet(updater: AppUpdater) {
    val release by updater.whatsNew.collectAsStateWithLifecycle()
    val notes = release ?: return
    ModalBottomSheet(
        onDismissRequest = { updater.dismissWhatsNew() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BottomSheetDefaults.ContainerColor,
        shape = BottomSheetDefaults.ExpandedShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .responsiveContentWidth(maxWidth = 560.dp)
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SymbolIcon(
                            symbol = OpenSplitIcons.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("What's new", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        notes.tag,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(OpenSplitTokens.ShapeLarge),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    notes.notes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                )
            }
            Button(
                shapes = com.opensplit.ui.theme.appButtonShapes(),
                onClick = { updater.dismissWhatsNew() },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Got it") }
        }
    }
}

/** M3 Expressive loading indicator (determinate when [progress] is known) with a status label. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpdateProgressRow(progress: Float?, label: String, detail: String? = null) {
    // Smooth the jumps between progress reports.
    val shown by androidx.compose.animation.core.animateFloatAsState(progress ?: 0f, label = "updateProgress")
    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (progress == null) {
                androidx.compose.material3.ContainedLoadingIndicator(modifier = Modifier.size(56.dp))
            } else {
                androidx.compose.material3.ContainedLoadingIndicator(progress = { shown }, modifier = Modifier.size(56.dp))
            }
            androidx.compose.foundation.layout.Column {
                Text(label, style = MaterialTheme.typography.titleMedium)
                if (detail != null) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (progress == null) {
            androidx.compose.material3.LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            androidx.compose.material3.LinearWavyProgressIndicator(progress = { shown }, modifier = Modifier.fillMaxWidth())
        }
    }
}
