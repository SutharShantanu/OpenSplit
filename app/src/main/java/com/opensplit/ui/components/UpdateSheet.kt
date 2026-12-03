package com.opensplit.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.material3.OutlinedButton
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
import com.opensplit.BuildConfig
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
        is AppUpdater.State.Failed -> s.release
        else -> null
    } ?: return
    val isFailed = state is AppUpdater.State.Failed
    val isDowngrade = updater.wouldDowngrade(release)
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
                    color = when {
                        isFailed -> MaterialTheme.colorScheme.errorContainer
                        isDowngrade -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.primaryContainer
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SymbolIcon(
                            symbol = when {
                                isFailed -> OpenSplitIcons.ErrorIcon
                                isDowngrade -> OpenSplitIcons.Info
                                else -> OpenSplitIcons.Download
                            },
                            contentDescription = null,
                            tint = when {
                                isFailed -> MaterialTheme.colorScheme.onErrorContainer
                                isDowngrade -> MaterialTheme.colorScheme.onSecondaryContainer
                                else -> MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        when {
                            isFailed -> "Install didn't finish"
                            isDowngrade -> "Newer version installed"
                            else -> "Update available"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    val size = if (release.apkBytes > 0) " · ${release.apkBytes / 1_048_576} MB" else ""
                    Text(
                        com.opensplit.ui.theme.monoText {
                            appendNumericTokens("${release.tag}$size")
                        },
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
                is AppUpdater.State.Failed -> {
                    Surface(
                        shape = RoundedCornerShape(OpenSplitTokens.ShapeLarge),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            s.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    Button(
                        shapes = com.opensplit.ui.theme.appButtonShapes(),
                        onClick = { openExternalUrl(context, release.apkUrl ?: release.pageUrl) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight)
                    ) { Text(if (release.apkUrl != null) "Download APK in browser" else "Open release on GitHub") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            shapes = com.opensplit.ui.theme.appButtonShapes(),
                            onClick = { updater.dismiss() },
                            modifier = Modifier.weight(1f)
                        ) { Text("Close") }
                        if (!isDowngrade) {
                            OutlinedButton(
                                shapes = com.opensplit.ui.theme.appButtonShapes(),
                                onClick = { scope.launch { updater.downloadAndInstall(release) } },
                                modifier = Modifier.weight(1f)
                            ) { Text("Try again") }
                        }
                    }
                }
                else -> {
                    if (isDowngrade) {
                        Surface(
                            shape = RoundedCornerShape(OpenSplitTokens.ShapeLarge),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                AppUpdater.friendlyInstallMessage("INSTALL_FAILED_VERSION_DOWNGRADE", release, BuildConfig.VERSION_NAME),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                shapes = com.opensplit.ui.theme.appButtonShapes(),
                                onClick = { updater.dismiss() }
                            ) { Text("Close") }
                            Button(
                                shapes = com.opensplit.ui.theme.appButtonShapes(),
                                onClick = { openExternalUrl(context, release.apkUrl ?: release.pageUrl) },
                                modifier = Modifier.weight(1f).heightIn(min = ButtonDefaults.MediumContainerHeight)
                            ) { Text("Download in browser") }
                        }
                    } else {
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
            }

            TextButton(
                shapes = com.opensplit.ui.theme.appButtonShapes(),
                onClick = { openExternalUrl(context, release.pageUrl) },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) { Text("View release on GitHub") }
        }
    }
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        Toast.makeText(context, "Couldn't open browser", Toast.LENGTH_SHORT).show()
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
                        com.opensplit.ui.theme.monoText {
                            appendNumericTokens(notes.tag)
                        },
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
                Text(
                    com.opensplit.ui.theme.monoText {
                        appendNumericTokens(label)
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                if (detail != null) {
                    Text(
                        com.opensplit.ui.theme.monoText {
                            appendNumericTokens(detail)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
