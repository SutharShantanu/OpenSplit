package com.opensplit.ui.screens

import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opensplit.ui.components.SymbolIcon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.opensplit.domain.logic.PersonBalanceActions
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Group
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.toDisplayName
import com.opensplit.ui.components.AppNavigationBarClearance
import com.opensplit.ui.components.ChoiceToggleRow
import com.opensplit.ui.components.StateLayout
import com.opensplit.ui.components.UserAvatar
import com.opensplit.ui.components.ExportBottomSheet
import com.opensplit.ui.theme.MoneyFontFamily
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
    var selectedActivityFilter by rememberSaveable { mutableStateOf(PersonActivityFilter.ALL) }
    var selectedActivitySort by rememberSaveable { mutableStateOf(PersonActivitySort.NEWEST) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showSettleGroups by remember { mutableStateOf(false) }
    var simplifiedConfirmAction by remember { mutableStateOf<Pair<Group, PersonBalanceActions.Action>?>(null) }
    var inspectingSettlement by remember { mutableStateOf<Settlement?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.semantics { traversalIndex = -1f },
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
                val friendName = friend?.displayName ?: "Friend"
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
                                        if (uiState.sharedGroups.size > 1) {
                                            showSettleGroups = true
                                        } else {
                                            val group = uiState.sharedGroups.firstOrNull()
                                            if (group != null) {
                                                val action = uiState.groupActions.firstOrNull {
                                                    it.group.id == group.id
                                                }
                                                if (action != null && action.isSimplified && !action.isDirectWithFriend) {
                                                    simplifiedConfirmAction = group to action
                                                } else {
                                                    onNavigateToSettleUp?.invoke(
                                                        group.id,
                                                        action?.fromUid,
                                                        action?.toUid,
                                                        action?.amount
                                                    )
                                                }
                                            } else {
                                                viewModel.openDirectGroup { gId ->
                                                    if (gId != null) {
                                                        onNavigateToSettleUp?.invoke(gId, null, null, null)
                                                    }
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

                    val groupNames = remember(uiState.sharedGroups) {
                        uiState.sharedGroups.associate { it.id to it.name }
                    }
                    val allActivity = remember(uiState.sharedExpenses, uiState.sharedSettlements) {
                        buildList {
                            uiState.sharedExpenses.forEach { expense ->
                                add(
                                    PersonActivityRow(
                                        key = "expense/${expense.groupId}/${expense.id}",
                                        date = expense.date,
                                        amount = expense.amount,
                                        currency = expense.currency,
                                        expense = expense
                                    )
                                )
                            }
                            uiState.sharedSettlements.forEach { settlement ->
                                add(
                                    PersonActivityRow(
                                        key = "settlement/${settlement.groupId}/${settlement.id}",
                                        date = settlement.date,
                                        amount = settlement.amount,
                                        currency = settlement.currency,
                                        settlement = settlement
                                    )
                                )
                            }
                        }
                    }
                    val filteredActivity = remember(allActivity, selectedActivityFilter, selectedActivitySort) {
                        allActivity
                            .filter { row ->
                                when (selectedActivityFilter) {
                                    PersonActivityFilter.ALL -> true
                                    PersonActivityFilter.EXPENSES -> row.expense != null
                                    PersonActivityFilter.SETTLEMENTS -> row.settlement != null
                                }
                            }
                            .sortedWith(
                                when (selectedActivitySort) {
                                    PersonActivitySort.NEWEST ->
                                        compareByDescending<PersonActivityRow> { it.date.seconds }
                                            .thenByDescending { it.date.nanoseconds }
                                    PersonActivitySort.OLDEST ->
                                        compareBy<PersonActivityRow> { it.date.seconds }
                                            .thenBy { it.date.nanoseconds }
                                    PersonActivitySort.AMOUNT_HIGH ->
                                        compareByDescending<PersonActivityRow> { it.amount }
                                    PersonActivitySort.AMOUNT_LOW ->
                                        compareBy<PersonActivityRow> { it.amount }
                                }
                            )
                    }
                    val locale = LocalConfiguration.current.locales[0]
                    val dateFormat = remember(locale) { SimpleDateFormat("MMM d, yyyy", locale) }
                    val expenseCount = allActivity.count { it.expense != null }
                    val settlementCount = allActivity.count { it.settlement != null }
                    val activityListState = rememberLazyListState()
                    LaunchedEffect(selectedActivityFilter, selectedActivitySort) {
                        activityListState.scrollToItem(0)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Shared activity",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = com.opensplit.ui.theme.monoText {
                                    appendMono(expenseCount.toString())
                                    append(" expenses · ")
                                    appendMono(settlementCount.toString())
                                    append(" settlements")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Box {
                            FilterChip(
                                selected = selectedActivitySort != PersonActivitySort.NEWEST,
                                onClick = { sortMenuExpanded = true },
                                label = { Text("Sort: ${selectedActivitySort.chipLabel}", maxLines = 1) },
                                leadingIcon = {
                                    SymbolIcon(
                                        OpenSplitIcons.Sort,
                                        contentDescription = "Sort activity",
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                trailingIcon = {
                                    SymbolIcon(
                                        OpenSplitIcons.Dropdown,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                                shape = MaterialTheme.shapes.large
                            ) {
                                PersonActivitySort.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option.label) },
                                        onClick = {
                                            selectedActivitySort = option
                                            sortMenuExpanded = false
                                        },
                                        leadingIcon = {
                                            if (option == selectedActivitySort) {
                                                SymbolIcon(OpenSplitIcons.Check, contentDescription = "Selected")
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    ChoiceToggleRow(
                        options = PersonActivityFilter.entries.map { it.label },
                        selectedIndex = selectedActivityFilter.ordinal,
                        onSelect = { selectedActivityFilter = PersonActivityFilter.entries[it] },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    if (filteredActivity.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                SymbolIcon(
                                    symbol = if (selectedActivityFilter == PersonActivityFilter.SETTLEMENTS) {
                                        OpenSplitIcons.Settle
                                    } else {
                                        OpenSplitIcons.ReceiptLong
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = when (selectedActivityFilter) {
                                        PersonActivityFilter.ALL -> "No shared activity yet"
                                        PersonActivityFilter.EXPENSES -> "No shared expenses"
                                        PersonActivityFilter.SETTLEMENTS -> "No settlements yet"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (selectedActivityFilter != PersonActivityFilter.ALL) {
                                    TextButton(onClick = { selectedActivityFilter = PersonActivityFilter.ALL }) {
                                        Text("Show all activity")
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = activityListState,
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = AppNavigationBarClearance)
                        ) {
                            items(filteredActivity, key = { it.key }) { row ->
                                val expense = row.expense
                                val settlement = row.settlement
                                when {
                                    expense != null -> ExpenseActivityCard(
                                        expense = expense,
                                        groupName = groupNames[expense.groupId],
                                        friendName = friendName,
                                        currentUserId = uiState.currentUserId,
                                        friendAliasIds = uiState.friendAliasIds,
                                        dateFormat = dateFormat,
                                        onClick = { onOpenExpense(expense.groupId, expense.id) }
                                    )
                                    settlement != null -> SettlementActivityCard(
                                        settlement = settlement,
                                        groupName = groupNames[settlement.groupId],
                                        friendName = friendName,
                                        currentUserId = uiState.currentUserId,
                                        dateFormat = dateFormat,
                                        onClick = { inspectingSettlement = settlement }
                                    )
                                }
                            }
                        }
                    }
                }

                if (showStatement) {
                    ExportBottomSheet(
                        scopeName = "${friend?.displayName ?: "Friend"} balance statement",
                        expenses = uiState.sharedExpenses,
                        settlements = uiState.sharedSettlements,
                        groups = uiState.sharedGroups,
                        currentUid = uiState.currentUserId,
                        onDismiss = { showStatement = false }
                    )
                }
            }
        }
    }

    val success = state as? com.opensplit.ui.viewmodel.ScreenState.Success
    if (showSettleGroups && success != null) {
        val data = success.data
        val actionsByGroup = data.groupActions.associateBy { it.group.id }
        SettleUpGroupSheet(
            friendName = data.friend?.displayName ?: "Friend",
            groups = data.sharedGroups.sortedWith(
                compareByDescending<Group> { actionsByGroup[it.id] != null }
                    .thenBy { it.name.lowercase() }
            ),
            actions = actionsByGroup,
            currentUserId = data.currentUserId,
            onDismiss = { showSettleGroups = false },
            onSelect = { group, action ->
                showSettleGroups = false
                if (action != null && action.isSimplified && !action.isDirectWithFriend) {
                    simplifiedConfirmAction = group to action
                } else {
                    onNavigateToSettleUp?.invoke(
                        group.id,
                        action?.fromUid,
                        action?.toUid,
                        action?.amount
                    )
                }
            }
        )
    }

    simplifiedConfirmAction?.let { (group, action) ->
        val friendName = success?.data?.friend?.displayName ?: "this person"
        val party = action.counterpartyName ?: "another group member"
        val formattedAmt = CurrencyFormatter.format(action.amount, action.currency)
        val isPaying = action.fromUid == success?.data?.currentUserId
        AlertDialog(
            onDismissRequest = { simplifiedConfirmAction = null },
            title = { Text("Routed by Simplify debts") },
            text = {
                Text(
                    "${group.name} uses Simplify debts. Instead of a direct transfer with $friendName, " +
                        (if (isPaying) "paying $party $formattedAmt" else "$party paying you $formattedAmt") +
                        " settles the group balance that includes $friendName."
                )
            },
            confirmButton = {
                Button(onClick = {
                    simplifiedConfirmAction = null
                    onNavigateToSettleUp?.invoke(group.id, action.fromUid, action.toUid, action.amount)
                }) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { simplifiedConfirmAction = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    inspectingSettlement?.let { item ->
        val d = success?.data
        val fName = d?.friend?.displayName ?: "Friend"
        val uid = d?.currentUserId.orEmpty()
        val isPaidByMe = item.fromUid == uid
        val fromLabel = if (isPaidByMe) "You" else fName
        val toLabel = if (item.toUid == uid) "You" else fName
        val effect = com.opensplit.util.SettlementEffectFormatter.describe(
            settlement = item,
            viewerUid = uid,
            fromName = fromLabel,
            toName = toLabel
        )
        AlertDialog(
            onDismissRequest = { inspectingSettlement = null },
            title = {
                Text(
                    when {
                        isPaidByMe -> "You paid $toLabel"
                        item.toUid == uid -> "$fromLabel paid you"
                        else -> "$fromLabel paid $toLabel"
                    },
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        CurrencyFormatter.format(item.amount, item.currency),
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = MoneyFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${item.method.toDisplayName()} · ${SimpleDateFormat("MMM d, yyyy", LocalConfiguration.current.locales[0]).format(item.date.toDate())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    item.note?.takeIf { it.isNotBlank() && !it.equals(item.method.toDisplayName(), ignoreCase = true) }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium)
                    }
                    effect?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectingSettlement = null }) { Text("Close") }
            }
        )
    }
}

private enum class PersonActivityFilter(val label: String) {
    ALL("All"),
    EXPENSES("Expenses"),
    SETTLEMENTS("Settlements")
}

private enum class PersonActivitySort(val label: String, val chipLabel: String) {
    NEWEST("Newest first", "Newest"),
    OLDEST("Oldest first", "Oldest"),
    AMOUNT_HIGH("Amount: high to low", "High amount"),
    AMOUNT_LOW("Amount: low to high", "Low amount")
}

private data class PersonActivityRow(
    val key: String,
    val date: Timestamp,
    val amount: Double,
    val currency: String,
    val expense: Expense? = null,
    val settlement: Settlement? = null
)

@Composable
private fun ExpenseActivityCard(
    expense: Expense,
    groupName: String?,
    friendName: String,
    currentUserId: String,
    friendAliasIds: Set<String>,
    dateFormat: SimpleDateFormat,
    onClick: () -> Unit
) {
    val payerLabel = when {
        expense.paidBy == currentUserId -> "You paid"
        expense.paidBy in friendAliasIds -> "$friendName paid"
        else -> "Group expense"
    }
    val meta = buildString {
        append(payerLabel)
        groupName?.let { append(" · ").append(it) }
        append(" · ").append(dateFormat.format(expense.date.toDate()))
    }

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
                .clickable(onClick = onClick)
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = expense.description,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Text(
                text = CurrencyFormatter.format(expense.amount, expense.currency),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                fontFamily = MoneyFontFamily,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun SettlementActivityCard(
    settlement: Settlement,
    groupName: String?,
    friendName: String,
    currentUserId: String,
    dateFormat: SimpleDateFormat,
    onClick: () -> Unit = {}
) {
    val paidByMe = settlement.fromUid == currentUserId
    val receivedByMe = settlement.toUid == currentUserId
    val fromLabel = if (paidByMe) "You" else friendName
    val toLabel = if (receivedByMe) "You" else friendName
    val title = when {
        paidByMe -> "You paid $friendName"
        receivedByMe -> "$friendName paid you"
        else -> "$fromLabel paid $toLabel"
    }
    val methodLabel = settlement.method.toDisplayName()
    val meta = buildString {
        append(methodLabel)
        groupName?.let { append(" · ").append(it) }
        append(" · ").append(dateFormat.format(settlement.date.toDate()))
    }
    val amountColor = when {
        paidByMe -> MaterialTheme.colorScheme.error
        receivedByMe -> MaterialTheme.colorScheme.financialPositive
        else -> MaterialTheme.colorScheme.onSurface
    }

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    SymbolIcon(
                        OpenSplitIcons.Settle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                settlement.note?.takeIf {
                    it.isNotBlank() && !it.trim().equals(methodLabel, ignoreCase = true)
                }?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                com.opensplit.util.SettlementEffectFormatter.describe(
                    settlement = settlement,
                    viewerUid = currentUserId,
                    fromName = fromLabel,
                    toName = toLabel
                )?.let { effect ->
                    Text(
                        text = effect,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = (if (paidByMe) "- " else "+ ") +
                    CurrencyFormatter.format(settlement.amount, settlement.currency),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                fontFamily = MoneyFontFamily,
                color = amountColor
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettleUpGroupSheet(
    friendName: String,
    groups: List<Group>,
    actions: Map<String, PersonBalanceActions.Action>,
    currentUserId: String,
    onDismiss: () -> Unit,
    onSelect: (Group, PersonBalanceActions.Action?) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Settle up with $friendName",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Choose the group this payment belongs to. The amount comes from that group's balance, not the combined total.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val owedGroups = groups.filter { actions[it.id] != null }
            val settledGroups = groups.filter { actions[it.id] == null }
            Spacer(modifier = Modifier.height(4.dp))
            owedGroups.forEach { group ->
                SettleUpGroupRow(
                    group = group,
                    action = actions[group.id],
                    currentUserId = currentUserId,
                    onClick = { onSelect(group, actions[group.id]) }
                )
            }
            if (settledGroups.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (owedGroups.isEmpty()) "All settled — record anyway" else "Settled groups (record anyway)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                settledGroups.forEach { group ->
                    SettleUpGroupRow(
                        group = group,
                        action = null,
                        currentUserId = currentUserId,
                        onClick = { onSelect(group, null) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettleUpGroupRow(
    group: Group,
    action: PersonBalanceActions.Action?,
    currentUserId: String,
    onClick: () -> Unit
) {
    val detail = when {
        action == null -> "Nothing outstanding here"
        action.fromUid == currentUserId -> "You pay ${action.counterpartyName ?: "a group member"}"
        else -> "${action.counterpartyName ?: "A group member"} pays you"
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (group.isDirect) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Direct",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (action?.isSimplified == true && !action.isDirectWithFriend) {
                        "$detail · routed by Simplify debts"
                    } else {
                        detail
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            if (action != null) {
                Text(
                    text = CurrencyFormatter.format(action.amount, action.currency),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MoneyFontFamily
                )
            } else {
                Text(
                    text = "Record",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
