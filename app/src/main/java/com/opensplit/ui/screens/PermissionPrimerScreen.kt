package com.opensplit.ui.screens

import com.opensplit.ui.theme.Symbol
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.components.SymbolIcon
import com.opensplit.ui.components.responsiveDialogWidth
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.viewmodel.PermissionPrimerViewModel

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PermissionPrimerScreen(
    viewModel: PermissionPrimerViewModel,
    onComplete: () -> Unit
) {
    val context = LocalContext.current

    val permissionsToRequest = remember {
        val list = mutableListOf(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CAMERA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        list.toTypedArray()
    }

    val multiplePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        viewModel.markPrimerCompleted()
        onComplete()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Permissions", fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = {
                        viewModel.markPrimerCompleted()
                        onComplete()
                    }) {
                        Text("Skip")
                    }
                }
            )
        }
    ) { innerPadding ->
        val detectorIncluded = remember(context) { com.opensplit.service.PaymentDetector.isIncluded(context) }
        val hasListenerAccess = remember(context) {
            detectorIncluded && com.opensplit.service.PaymentDetector.hasAccess(context)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.responsiveDialogWidth(maxWidth = 520.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ),
                shape = MaterialTheme.shapes.extraLarge
            ) {
                Column(
                    modifier = Modifier
                        .padding(20.dp)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            SymbolIcon(
                                symbol = OpenSplitIcons.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(32.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Enable OpenSplit Features",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "To give you the best experience, OpenSplit works best with these permissions enabled:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    PermissionRow(
                        icon = OpenSplitIcons.Contacts,
                        title = "Contacts",
                        description = "Quickly invite and split expenses with friends"
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    PermissionRow(
                        icon = OpenSplitIcons.CameraAlt,
                        title = "Camera",
                        description = "Scan paper receipts with AI OCR for automatic splitting"
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    PermissionRow(
                        icon = OpenSplitIcons.Notifications,
                        title = "Notifications",
                        description = "Get real-time updates when expenses or settlements are added"
                    )

                    if (detectorIncluded) {
                        Spacer(modifier = Modifier.height(12.dp))
                        PermissionRow(
                            icon = OpenSplitIcons.Payments,
                            title = if (hasListenerAccess) "Payment notification access (On)" else "Payment notification access (Optional)",
                            description = "Read bank & UPI notifications locally so OpenSplit can spot completed payments"
                        )
                        if (!hasListenerAccess) {
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                shapes = com.opensplit.ui.theme.appButtonShapes(),
                                onClick = {
                                    runCatching {
                                        context.startActivity(com.opensplit.service.PaymentDetector.accessSettingsIntent(context))
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Open notification access", textAlign = TextAlign.Center)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Button(
                        shapes = androidx.compose.material3.ButtonDefaults.shapesFor(androidx.compose.material3.ButtonDefaults.MediumContainerHeight),
                        onClick = {
                            multiplePermissionLauncher.launch(permissionsToRequest)
                        },
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = androidx.compose.material3.ButtonDefaults.MediumContainerHeight)
                    ) {
                        Text(
                            "Grant All Permissions",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    TextButton(
                        shapes = com.opensplit.ui.theme.appButtonShapes(),
                        modifier = Modifier.heightIn(min = 48.dp),
                        onClick = {
                            viewModel.markPrimerCompleted()
                            onComplete()
                        }
                    ) {
                        Text("Not now", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: Symbol,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                SymbolIcon(
                    symbol = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
