package com.opensplit.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opensplit.domain.model.User
import com.opensplit.domain.model.Expense
import com.opensplit.ui.components.AppLoadingIndicator
import com.opensplit.ui.components.RoundBackButton
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.viewmodel.LocalOnlyChoice
import com.opensplit.ui.viewmodel.ReviewItem
import com.opensplit.ui.viewmodel.SplitupGroupOption
import com.opensplit.ui.viewmodel.SplitupSyncStep
import com.opensplit.ui.viewmodel.SplitupSyncUiState
import com.opensplit.ui.viewmodel.SplitupSyncViewModel
import com.opensplit.util.CurrencyFormatter
import java.text.DateFormat

/** Synced expenses can be changed in OpenSplit only by the group creator; everyone else edits them in Splitup. */
fun canEditExpense(expense: Expense, currentUid: String?, groupCreatorId: String): Boolean =
    (expense.splitup?.id ?: 0L) <= 0L || currentUid == groupCreatorId

/** Same rule for settlements: other members undo synced payments in Splitup. */
fun canUndoSettlement(settlement: com.opensplit.domain.model.Settlement, currentUid: String?, groupCreatorId: String): Boolean =
    (settlement.splitup?.id ?: 0L) <= 0L || currentUid == groupCreatorId

/** Sync state the group creator sees on an expense; null when synced and quiet, and always null for others. */
fun splitupStatus(expense: Expense, isCreator: Boolean): String? {
    val ref = expense.splitup ?: return null
    if (!isCreator || ref.localOnly) return null
    return when {
        ref.conflict -> "Changed in Splitup — review"
        ref.error != null -> "Not synced"
        ref.pending != null -> "Syncing…"
        else -> null
    }
}

@Composable
fun SplitupSyncScreen(viewModel: SplitupSyncViewModel, onNavigateBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        viewModel.openUrl.collect { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) }
    }
    SplitupSyncContent(
        state = state,
        onBack = onNavigateBack,
        onConnect = viewModel::connect,
        onChoose = viewModel::choose,
        onSetPerson = viewModel::setPerson,
        onPreview = viewModel::preview,
        onSetChoice = viewModel::setChoice,
        onLink = viewModel::link,
        onCancel = viewModel::cancelPreview,
        onSyncNow = viewModel::syncNow,
        onSend = viewModel::send,
        onKeepLocal = viewModel::keepLocal,
        onDelete = viewModel::delete,
        onResolve = viewModel::resolve,
        onUnlink = viewModel::unlink,
        onDisconnect = viewModel::disconnect,
        onMessageShown = viewModel::messageShown
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitupSyncContent(
    state: SplitupSyncUiState,
    onBack: () -> Unit = {},
    onConnect: () -> Unit = {},
    onChoose: (SplitupGroupOption) -> Unit = {},
    onSetPerson: (String, String?) -> Unit = { _, _ -> },
    onPreview: () -> Unit = {},
    onSetChoice: (String, LocalOnlyChoice) -> Unit = { _, _ -> },
    onLink: () -> Unit = {},
    onCancel: () -> Unit = {},
    onSyncNow: () -> Unit = {},
    onSend: (ReviewItem) -> Unit = {},
    onKeepLocal: (ReviewItem) -> Unit = {},
    onDelete: (ReviewItem) -> Unit = {},
    onResolve: (ReviewItem, Boolean) -> Unit = { _, _ -> },
    onUnlink: () -> Unit = {},
    onDisconnect: () -> Unit = {},
    onMessageShown: () -> Unit = {}
) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); onMessageShown() }
    }
    Scaffold(
        topBar = { TopAppBar(title = { Text("Splitup sync") }, navigationIcon = { RoundBackButton(onClick = onBack) }) },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(OpenSplitTokens.SpaceLG),
                verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD)
            ) {
                when (val step = state.step) {
                    SplitupSyncStep.Loading -> item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { AppLoadingIndicator() }
                    }
                    SplitupSyncStep.NotCreator -> item {
                        Text("Only the person who created this group can manage Splitup sync.", style = MaterialTheme.typography.bodyLarge)
                    }
                    SplitupSyncStep.NotConnected -> {
                        item {
                            Text(
                                "Connect your Splitup account to keep this group in sync. Expenses and payments from " +
                                    "Splitup appear here, and what you add, edit, delete or settle here is sent to Splitup.",
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                        item { Button(onClick = onConnect, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Connect Splitup") } }
                    }
                    is SplitupSyncStep.PickGroup -> {
                        item { Text("Pick the Splitup group to link", style = MaterialTheme.typography.titleMedium) }
                        items(step.groups, key = { it.id }) { g ->
                            val sameCurrency = g.currency.equals(step.currency, ignoreCase = true)
                            Card(
                                onClick = { onChoose(g) },
                                enabled = sameCurrency && !state.busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ListItem(
                                    headlineContent = { Text(g.name) },
                                    supportingContent = { Text(if (sameCurrency) g.currency else "${g.currency} · this group uses ${step.currency}") }
                                )
                            }
                        }
                        item { TextButton(onClick = onDisconnect) { Text("Disconnect Splitup") } }
                    }
                    is SplitupSyncStep.MatchPeople -> {
                        item { Text("Who is who?", style = MaterialTheme.typography.titleMedium) }
                        item {
                            Text("Match each Splitup member to someone in this group. Anyone not matched is added as a guest.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(step.people, key = { it.id }) { p ->
                            if (p.isMe) {
                                ListItem(headlineContent = { Text(p.name) }, supportingContent = { Text("You") })
                            } else {
                                PersonPicker(p.name, step.members, step.choices[p.id]) { onSetPerson(p.id, it) }
                            }
                        }
                        item { Button(onClick = onPreview, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Preview") } }
                    }
                    is SplitupSyncStep.Preview -> {
                        val r = step.reconciliation
                        item {
                            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                                Column(Modifier.padding(OpenSplitTokens.SpaceLG), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Linking to ${step.group.name}", style = MaterialTheme.typography.titleMedium)
                                    Text("${r.matched.size + r.matchedSettlements.size} matched")
                                    Text("${r.splitupOnly.size + r.splitupOnlySettlements.size} only in Splitup")
                                    Text("${r.localOnly.size + r.localOnlySettlements.size} only in OpenSplit")
                                    Spacer(Modifier.padding(2.dp))
                                    Text("Your balance now: ${CurrencyFormatter.format(step.myLocalBalance, step.currency)} here, " +
                                        "${CurrencyFormatter.format(step.mySplitupBalance, step.currency)} in Splitup",
                                        style = MaterialTheme.typography.bodyMedium)
                                    Text("Matched items take Splitup's version. Nothing changes until you tap Link.",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (r.localOnly.isNotEmpty() || r.localOnlySettlements.isNotEmpty()) {
                            item { Text("Only in OpenSplit", style = MaterialTheme.typography.titleMedium) }
                        }
                        items(r.localOnly, key = { it.id }) { e ->
                            LocalOnlyRow(e.description.ifBlank { "Expense" }, "${DateFormat.getDateInstance().format(e.date.toDate())} · ${CurrencyFormatter.format(e.amount, step.currency)}",
                                step.choices[e.id] ?: LocalOnlyChoice.KEEP_LOCAL) { onSetChoice(e.id, it) }
                        }
                        items(r.localOnlySettlements, key = { it.id }) { s ->
                            LocalOnlyRow("Payment", "${DateFormat.getDateInstance().format(s.date.toDate())} · ${CurrencyFormatter.format(s.amount, step.currency)}",
                                step.choices[s.id] ?: LocalOnlyChoice.KEEP_LOCAL) { onSetChoice(s.id, it) }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)) {
                                OutlinedButton(onClick = onCancel, enabled = !state.busy, modifier = Modifier.weight(1f)) { Text("Cancel") }
                                Button(onClick = onLink, enabled = !state.busy, modifier = Modifier.weight(1f)) { Text("Link") }
                            }
                        }
                    }
                    is SplitupSyncStep.Linked -> {
                        item {
                            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                                Column(Modifier.padding(OpenSplitTokens.SpaceLG), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Synced with Splitup", style = MaterialTheme.typography.titleMedium)
                                    Text(step.link.lastSyncAt?.let { "Last synced ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(it.toDate())}" }
                                        ?: "Not synced yet", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        item {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)) {
                                Button(onClick = onSyncNow) { Text("Sync now") }
                                OutlinedButton(onClick = onUnlink, enabled = !state.busy) { Text("Unlink group") }
                                TextButton(onClick = onDisconnect, enabled = !state.busy) { Text("Disconnect Splitup") }
                            }
                        }
                        item {
                            Text(if (step.review.isEmpty()) "Nothing to review" else "To review", style = MaterialTheme.typography.titleMedium)
                        }
                        items(step.review, key = { it.id }) { item ->
                            ReviewRow(item, state.busy, onSend, onKeepLocal, onDelete, onResolve)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PersonPicker(name: String, members: List<User>, selected: String?, onPick: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val label = members.firstOrNull { it.uid == selected }?.displayName ?: "Add as guest"
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = label,
            onValueChange = {},
            readOnly = true,
            label = { Text(name) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            members.forEach { m ->
                DropdownMenuItem(text = { Text(m.displayName.ifBlank { m.email }) }, onClick = { onPick(m.uid); expanded = false })
            }
            DropdownMenuItem(text = { Text("Add as guest") }, onClick = { onPick(null); expanded = false })
        }
    }
}

@Composable
private fun LocalOnlyRow(title: String, subtitle: String, choice: LocalOnlyChoice, onChoice: (LocalOnlyChoice) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val options = listOf(LocalOnlyChoice.KEEP_LOCAL to "Keep local", LocalOnlyChoice.SEND to "Send", LocalOnlyChoice.DELETE to "Delete")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, (value, label) ->
                SegmentedButton(
                    selected = choice == value,
                    onClick = { onChoice(value) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size)
                ) { Text(label) }
            }
        }
    }
}

@Composable
private fun ReviewRow(
    item: ReviewItem,
    busy: Boolean,
    onSend: (ReviewItem) -> Unit,
    onKeepLocal: (ReviewItem) -> Unit,
    onDelete: (ReviewItem) -> Unit,
    onResolve: (ReviewItem, Boolean) -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(OpenSplitTokens.SpaceMD), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge)
            Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                item.conflict -> Text("Changed in Splitup while you edited it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                item.error != null -> Text("Not synced: ${item.error}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM), verticalArrangement = Arrangement.Center) {
                if (item.conflict) {
                    TextButton(onClick = { onResolve(item, false) }, enabled = !busy) { Text("Use Splitup's") }
                    TextButton(onClick = { onResolve(item, true) }, enabled = !busy) { Text("Send mine") }
                } else {
                    TextButton(onClick = { onSend(item) }, enabled = !busy) { Text("Send to Splitup") }
                    TextButton(onClick = { onKeepLocal(item) }, enabled = !busy) { Text("Keep local only") }
                    TextButton(onClick = { onDelete(item) }, enabled = !busy) { Text("Delete") }
                }
            }
        }
    }
}
