package com.opensplit.ui.screens

import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opensplit.ui.theme.Symbol
import com.opensplit.ui.components.SymbolIcon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.opensplit.ui.components.StateLayout
import com.opensplit.ui.components.UserAvatar
import com.opensplit.ui.components.ExportBottomSheet
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.theme.financialPositive
import com.opensplit.ui.theme.financialNegative
import com.opensplit.ui.viewmodel.PersonBalanceViewModel
import com.opensplit.util.CurrencyFormatter
import java.text.SimpleDateFormat
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonBalanceScreen(
    viewModel: PersonBalanceViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToSettleUp: ((groupId: String, fromUid: String?, toUid: String?, amount: Double?) -> Unit)? = null,
    onNavigateToGroup: ((groupId: String) -> Unit)? = null,
    onNavigateToAddExpense: ((groupId: String) -> Unit)? = null,
    onOpenExpense: (String, String) -> Unit = { _, _ -> }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = com.opensplit.ui.components.LocalSnackbarController.current
    var showStatement by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Friend balance", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    com.opensplit.ui.components.RoundBackButton(onClick = onNavigateBack)
                },
                actions = {
                    val available = (state as? com.opensplit.ui.viewmodel.ScreenState.Success)?.data?.let {
                        it.sharedExpenses.isNotEmpty() || it.sharedSettlements.isNotEmpty()
                    } == true
                    IconButton(
                        onClick = { showStatement = true },
                        enabled = available,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        SymbolIcon(OpenSplitIcons.Description, contentDescription = "Export balance statement")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            StateLayout(state = state) { uiState ->
                val friend = uiState.friend
                val nonZeroBalances = uiState.balancesByCurrency.entries
                    .filter { abs(it.value) > 0.01 }
                    .sortedByDescending { abs(it.value) }
                val anyOwed = nonZeroBalances.any { it.value > 0.01 }
                val anyOwe = nonZeroBalances.any { it.value < -0.01 }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .wrapContentWidth(Alignment.CenterHorizontally)
                        .widthIn(max = 720.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    // Header card with Friend profile & balance status
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            UserAvatar(
                                photoUrl = friend?.photoUrl?.toString(),
                                displayName = friend?.displayName ?: "Friend",
                                size = 80.dp
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Text(
                                text = friend?.displayName ?: "Friend",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )

                            friend?.email?.let { email ->
                                Text(
                                    text = email,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            val statusText = if (nonZeroBalances.isEmpty()) {
                                com.opensplit.ui.theme.monoText { append("Settled up") }
                            } else {
                                com.opensplit.ui.theme.monoText {
                                    nonZeroBalances.forEachIndexed { idx, (c, b) ->
                                        if (idx > 0) append("\n")
                                        val amt = CurrencyFormatter.format(abs(b), c)
                                        append(if (b > 0.01) "Owes you " else "You owe ")
                                        appendMono(amt)
                                    }
                                }
                            }
                            val statusFg = when {
                                anyOwed && !anyOwe -> MaterialTheme.colorScheme.financialPositive
                                anyOwe && !anyOwed -> MaterialTheme.colorScheme.financialNegative
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val statusBg = statusFg.copy(alpha = 0.15f)

                            Surface(
                                color = statusBg,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = statusFg,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            // Action buttons row (Add expense & Settle up)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.openDirectGroup { gId ->
                                            if (gId != null) onNavigateToAddExpense?.invoke(gId) else snackbar.showMessage("Couldn't start a direct expense")
                                        }
                                    },
                                    shapes = com.opensplit.ui.theme.appButtonShapes(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .heightIn(min = 48.dp)
                                ) {
                                    SymbolIcon(OpenSplitIcons.AddExpense, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add expense", fontWeight = FontWeight.SemiBold)
                                }

                                Button(
                                    onClick = {
                                        val balance = nonZeroBalances.firstOrNull()
                                        val matchingGroup = balance?.let { (currency, _) ->
                                            uiState.sharedGroups.firstOrNull { group ->
                                                group.currency.ifEmpty { "INR" }.equals(currency, ignoreCase = true) &&
                                                    group.memberIds.any { it in uiState.friendAliasIds }
                                            }
                                        }
                                        val target = matchingGroup
                                            ?: uiState.sharedGroups.firstOrNull { it.isDirect }
                                            ?: uiState.sharedGroups.firstOrNull { group ->
                                                group.memberIds.any { it in uiState.friendAliasIds }
                                            }
                                            ?: uiState.sharedGroups.firstOrNull()
                                        if (target != null) {
                                            val matchingBalance = balance?.takeIf {
                                                it.key.equals(target.currency.ifEmpty { "INR" }, ignoreCase = true)
                                            }
                                            val friendUid = target.memberIds.firstOrNull {
                                                it in uiState.friendAliasIds
                                            } ?: friend?.uid.orEmpty()
                                            val friendPays = (matchingBalance?.value ?: 0.0) > 0.0
                                            onNavigateToSettleUp?.invoke(
                                                target.id,
                                                matchingBalance?.let {
                                                    if (friendPays) friendUid else uiState.currentUserId
                                                },
                                                matchingBalance?.let {
                                                    if (friendPays) uiState.currentUserId else friendUid
                                                },
                                                matchingBalance?.value?.let(::abs)
                                            )
                                        } else {
                                            viewModel.openDirectGroup { gId ->
                                                if (gId != null) {
                                                    onNavigateToSettleUp?.invoke(gId, null, null, null)
                                                }
                                            }
                                        }
                                    },
                                    shapes = com.opensplit.ui.theme.appButtonShapes(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .heightIn(min = 48.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                ) {
                                    SymbolIcon(OpenSplitIcons.Settle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Settle up", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    val visibleSharedGroups = uiState.sharedGroups.filterNot { it.isDirect }
                    if (visibleSharedGroups.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Shared groups",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(visibleSharedGroups, key = { it.id }) { group ->
                                Card(
                                    modifier = Modifier
                                        .width(180.dp)
                                        .clickable { onNavigateToGroup?.invoke(group.id) },
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                SymbolIcon(
                                                    OpenSplitIcons.Groups,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        Column {
                                            Text(
                                                text = group.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = com.opensplit.ui.theme.monoText {
                                                    appendMono(group.memberIds.size.toString())
                                                    append(" members")
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = com.opensplit.ui.theme.monoText {
                            append("Shared Expenses (")
                            appendMono(uiState.sharedExpenses.size.toString())
                            append(")")
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    if (uiState.sharedExpenses.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                SymbolIcon(
                                    symbol = com.opensplit.ui.theme.OpenSplitIcons.ReceiptLong,
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "No shared expenses yet",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(uiState.sharedExpenses, key = { "${it.groupId}/${it.id}" }) { expense ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenExpense(expense.groupId, expense.id) }
                                            .padding(16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = expense.description,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            val df = SimpleDateFormat("MMM d, yyyy", LocalConfiguration.current.locales[0])
                                            Text(
                                                text = df.format(expense.date.toDate()),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        Text(
                                            text = CurrencyFormatter.format(expense.amount, expense.currency),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = com.opensplit.ui.theme.MoneyFontFamily,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                val success = state as? com.opensplit.ui.viewmodel.ScreenState.Success
                                if (showStatement && success != null) {
                                    ExportBottomSheet(
                                        scopeName = "${success.data.friend?.displayName ?: "Friend"} balance statement",
                                        expenses = success.data.sharedExpenses,
                                        settlements = success.data.sharedSettlements,
                                        groups = success.data.sharedGroups,
                                        currentUid = success.data.currentUserId,
                                        onDismiss = { showStatement = false }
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
