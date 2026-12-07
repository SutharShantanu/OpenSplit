package com.opensplit.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opensplit.ui.components.SettingsGroupCard
import com.opensplit.ui.components.SettingsGroupDivider
import com.opensplit.ui.components.SymbolIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import com.opensplit.domain.model.NotificationType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.opensplit.ui.components.LocalSnackbarController
import com.opensplit.ui.components.responsiveContentWidth
import com.opensplit.ui.theme.OpenSplitIcons

/**
 * SCREEN 24 — Notification Settings
 * Faithfully implemented from Stitch design `Notification_Settings.html`.
 * Sections:
 * - TopAppBar with back navigation and title
 * - Header Section ("Notifications", description)
 * - Expense Alerts Card (New Expenses, Expense Updates)
 * - Settlement Reminders Card (Payment Requests, Automatic Reminders)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsScreen(
    onNavigateBack: () -> Unit,
    prefs: com.opensplit.domain.repository.UserPreferencesRepository? = null,
    onOpenPermissions: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val snackbar = LocalSnackbarController.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var osNotificationsEnabled by remember {
        mutableStateOf(runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(true))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        osNotificationsEnabled = runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(true)
    }
    val masterEnabled by (prefs?.notificationsEnabledFlow ?: kotlinx.coroutines.flow.flowOf(true))
        .collectAsStateWithLifecycle(initialValue = true)
    val disabled by (prefs?.disabledNotificationTypesFlow ?: kotlinx.coroutines.flow.flowOf(emptySet<String>()))
        .collectAsStateWithLifecycle(initialValue = emptySet())
    fun on(type: NotificationType) = type.id !in disabled
    fun set(type: NotificationType, enabled: Boolean) {
        scope.launch { prefs?.setNotificationTypeEnabled(type.id, enabled) }
    }

    Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = {
                    Text(
                        text = "Notifications",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    com.opensplit.ui.components.RoundBackButton(onClick = onNavigateBack)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .responsiveContentWidth(maxWidth = 720.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text(
                    text = "Control how and when OpenSplit alerts you about shared expenses, payments, and group activity.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!osNotificationsEnabled) {
                    SettingsGroupCard(title = "System notifications blocked", icon = OpenSplitIcons.Warning) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Notifications for OpenSplit are turned off in Android settings, so push alerts won't appear even when enabled below.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                shapes = com.opensplit.ui.theme.appButtonShapes(),
                                onClick = {
                                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { context.startActivity(intent) }.onFailure {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    }
                                }
                            ) {
                                Text("Open Android notification settings")
                            }
                        }
                    }
                }

                SettingsGroupCard(title = "All notifications", icon = OpenSplitIcons.Notifications) {
                    NotificationToggleRow(
                        title = "Allow OpenSplit notifications",
                        subtitle = if (masterEnabled) "Push alerts are active for enabled categories below." else "All OpenSplit push notifications are paused on this device.",
                        checked = masterEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch { prefs?.setNotificationsEnabled(enabled) }
                            snackbar.showMessage(if (enabled) "Notifications enabled" else "All notifications paused")
                        }
                    )
                }

                SettingsGroupCard(title = "Expense alerts", icon = OpenSplitIcons.ReceiptLong) {
                    NotificationToggleRow(
                        title = NotificationType.EXPENSE_ADDED.label,
                        subtitle = NotificationType.EXPENSE_ADDED.description,
                        checked = masterEnabled && on(NotificationType.EXPENSE_ADDED),
                        enabled = masterEnabled,
                        onCheckedChange = {
                            set(NotificationType.EXPENSE_ADDED, it)
                            snackbar.showMessage(if (it) "New expense alerts enabled" else "New expense alerts disabled")
                        }
                    )

                    SettingsGroupDivider()

                    NotificationToggleRow(
                        title = NotificationType.EXPENSE_EDITED.label,
                        subtitle = NotificationType.EXPENSE_EDITED.description,
                        checked = masterEnabled && on(NotificationType.EXPENSE_EDITED),
                        enabled = masterEnabled,
                        onCheckedChange = {
                            set(NotificationType.EXPENSE_EDITED, it)
                            snackbar.showMessage(if (it) "Expense update alerts enabled" else "Expense update alerts disabled")
                        }
                    )
                }

                SettingsGroupCard(title = "Payments & reminders", icon = OpenSplitIcons.Payments) {
                    NotificationToggleRow(
                        title = NotificationType.PAYMENT.label,
                        subtitle = NotificationType.PAYMENT.description,
                        checked = masterEnabled && on(NotificationType.PAYMENT),
                        enabled = masterEnabled,
                        onCheckedChange = {
                            set(NotificationType.PAYMENT, it)
                            snackbar.showMessage(if (it) "Payment alerts enabled" else "Payment alerts disabled")
                        }
                    )

                    SettingsGroupDivider()

                    NotificationToggleRow(
                        title = NotificationType.REMINDER.label,
                        subtitle = NotificationType.REMINDER.description,
                        checked = masterEnabled && on(NotificationType.REMINDER),
                        enabled = masterEnabled,
                        onCheckedChange = {
                            set(NotificationType.REMINDER, it)
                            snackbar.showMessage(if (it) "Reminder alerts enabled" else "Reminder alerts disabled")
                        }
                    )
                }

                SettingsGroupCard(title = "Groups & friends", icon = OpenSplitIcons.Groups) {
                    NotificationToggleRow(
                        title = NotificationType.FRIEND_REQUEST.label,
                        subtitle = NotificationType.FRIEND_REQUEST.description,
                        checked = masterEnabled && on(NotificationType.FRIEND_REQUEST),
                        enabled = masterEnabled,
                        onCheckedChange = {
                            set(NotificationType.FRIEND_REQUEST, it)
                            snackbar.showMessage(if (it) "Friend request alerts enabled" else "Friend request alerts disabled")
                        }
                    )

                    SettingsGroupDivider()

                    NotificationToggleRow(
                        title = NotificationType.MEMBER_JOINED.label,
                        subtitle = NotificationType.MEMBER_JOINED.description,
                        checked = masterEnabled && on(NotificationType.MEMBER_JOINED),
                        enabled = masterEnabled,
                        onCheckedChange = {
                            set(NotificationType.MEMBER_JOINED, it)
                            snackbar.showMessage(if (it) "Member activity alerts enabled" else "Member activity alerts disabled")
                        }
                    )

                    SettingsGroupDivider()

                    NotificationToggleRow(
                        title = NotificationType.RECURRING.label,
                        subtitle = NotificationType.RECURRING.description,
                        checked = masterEnabled && on(NotificationType.RECURRING),
                        enabled = masterEnabled,
                        onCheckedChange = {
                            set(NotificationType.RECURRING, it)
                            snackbar.showMessage(if (it) "Recurring bill alerts enabled" else "Recurring bill alerts disabled")
                        }
                    )
                }

                SettingsGroupCard(title = "Permissions & tips", icon = OpenSplitIcons.Shield) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "You can also mute notifications per group inside any group's Group settings sheet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (onOpenPermissions != null) {
                            OutlinedButton(
                                shapes = com.opensplit.ui.theme.appButtonShapes(),
                                onClick = onOpenPermissions
                            ) {
                                Text("Review app permissions")
                            }
                        } else {
                            OutlinedButton(
                                shapes = com.opensplit.ui.theme.appButtonShapes(),
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                }
                            ) {
                                Text("Open Android app permissions")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NotificationToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        com.opensplit.ui.components.AppSwitch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null
        )
    }
}
