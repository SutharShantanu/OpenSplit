package com.opensplit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.opensplit.domain.logic.RecurrenceScheduler
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.RecurrenceFrequency
import com.opensplit.domain.model.SplitType
import com.opensplit.ui.components.LocalSnackbarController
import com.opensplit.ui.components.StateLayout
import com.opensplit.ui.components.SymbolIcon
import com.opensplit.ui.theme.MoneyFontFamily
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.theme.financialPositive
import com.opensplit.ui.theme.monoText
import com.opensplit.ui.viewmodel.ExpenseDetailUiState
import com.opensplit.ui.viewmodel.ExpenseDetailViewModel
import com.opensplit.util.CurrencyFormatter
import java.text.SimpleDateFormat

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpenseDetailScreen(
    viewModel: ExpenseDetailViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToEdit: () -> Unit = {},
    onNavigateToRecurringBills: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var commentText by remember { mutableStateOf("") }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    val snackbar = LocalSnackbarController.current
    val busy = com.opensplit.ui.components.LocalBusy.current

    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.semantics { traversalIndex = -1f },
                title = {
                    val exp = (state as? com.opensplit.ui.viewmodel.ScreenState.Success)?.data?.expense
                    Text(
                        text = exp?.description?.ifBlank { "Expense details" } ?: "Expense details",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    com.opensplit.ui.components.RoundBackButton(onClick = onNavigateBack)
                },
                actions = {
                    val loaded = (state as? com.opensplit.ui.viewmodel.ScreenState.Success)?.data
                    val expense = loaded?.expense
                    val editable = expense == null || canEditExpense(expense, viewModel.currentUserId, loaded.groupCreatorId)
                    val deleteBg = MaterialTheme.colorScheme.errorContainer
                    val deleteFg = MaterialTheme.colorScheme.onErrorContainer
                    val actionsList = buildList {
                        if (expense?.recurrence?.frequency?.let { it != RecurrenceFrequency.NONE } == true) {
                            add(
                                com.opensplit.ui.components.MenuAction(
                                    icon = OpenSplitIcons.Autorenew,
                                    label = "Open recurring bills",
                                    onClick = onNavigateToRecurringBills
                                )
                            )
                        }
                        if (editable) {
                            add(
                                com.opensplit.ui.components.MenuAction(
                                    icon = OpenSplitIcons.Edit,
                                    label = "Edit expense",
                                    onClick = onNavigateToEdit
                                )
                            )
                            add(
                                com.opensplit.ui.components.MenuAction(
                                    icon = OpenSplitIcons.Delete,
                                    label = "Delete expense",
                                    containerColor = deleteBg,
                                    contentColor = deleteFg,
                                    onClick = { showDeleteConfirmDialog = true }
                                )
                            )
                        }
                    }
                    val status = expense?.let { splitupStatus(it, viewModel.currentUserId == loaded.groupCreatorId) }
                    if (status != null) {
                        Text(
                            status,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (expense.splitup?.pending != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                        )
                    }
                    if (!editable) {
                        Text(
                            "Edit in Splitup",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (actionsList.isNotEmpty()) com.opensplit.ui.components.HeaderButtonGroup(actionsList)
                    Spacer(Modifier.width(8.dp))
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            StateLayout(state = state) { detailState ->
                val exp = detailState.expense
                if (exp == null) {
                    Text("Expense not found", modifier = Modifier.padding(16.dp))
                } else {
                    ExpenseDetailBody(
                        exp = exp,
                        detailState = detailState,
                        currentUserId = viewModel.currentUserId,
                        commentText = commentText,
                        onCommentTextChange = { commentText = it },
                        onSendComment = {
                            if (commentText.isNotBlank()) {
                                viewModel.addComment(commentText)
                                commentText = ""
                            }
                        }
                    )
                }
            }
        }
    }

    // SCREEN 15 — Delete Expense Confirmation Dialog
    if (showDeleteConfirmDialog) {
        val exp = (state as? com.opensplit.ui.viewmodel.ScreenState.Success)?.data?.expense
        val expTitle = exp?.let { "${CurrencyFormatter.format(it.amount, it.currency)} — ${it.description}" } ?: "this expense"

        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            icon = {
                SymbolIcon(
                    symbol = OpenSplitIcons.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp)
                )
            },
            title = {
                Text(
                    text = "Move to recently deleted?",
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            },
            text = {
                Text(
                    text = "Moving '$expTitle' to Recently deleted will recalculate balances for all members. You can restore it for up to 90 days in Data & Backup.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            confirmButton = {
                Button(
                    onClick = {
                        busy.show("Moving to recently deleted…")
                        viewModel.deleteExpense { deleted ->
                            busy.hide()
                            showDeleteConfirmDialog = false
                            onNavigateBack()
                            if (deleted != null) {
                                snackbar.showUndo("Moved to recently deleted") {
                                    viewModel.restoreExpense(deleted)
                                }
                            } else {
                                snackbar.showMessage("Couldn't move expense to recently deleted")
                            }
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Move to trash", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = { showDeleteConfirmDialog = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.primary)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExpenseDetailBody(
    exp: Expense,
    detailState: ExpenseDetailUiState,
    currentUserId: String?,
    commentText: String = "",
    onCommentTextChange: (String) -> Unit = {},
    onSendComment: () -> Unit = {}
) {
    val locale = LocalConfiguration.current.locales[0]
    val context = androidx.compose.ui.platform.LocalContext.current
    val dateFormatted = remember(exp.date, locale) {
        SimpleDateFormat("MMM d, yyyy", locale).format(exp.date.toDate())
    }
    val nameOf: (String) -> String = { uid ->
        if (uid == currentUserId) "You"
        else detailState.memberNames[uid]?.ifBlank { null } ?: uid.take(6)
    }
    var showReceiptPreview by remember { mutableStateOf(false) }

    val items = exp.items.orEmpty()
    val hasBreakdown = items.isNotEmpty() || (exp.taxAmount ?: 0.0) > 0.005 || (exp.tipAmount ?: 0.0) > 0.005

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Card
            item(key = "hero") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 0.dp
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                SymbolIcon(
                                    symbol = com.opensplit.ui.components.getCategoryIcon(exp.category),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = exp.description,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = CurrencyFormatter.format(exp.amount, exp.currency),
                                    style = MaterialTheme.typography.displaySmall.copy(
                                        fontFamily = MoneyFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DetailPillChip(dateFormatted)
                            DetailPillChip(exp.category.ifEmpty { "General" })
                            DetailPillChip(splitModeLabel(exp.splitType))
                            val rec = exp.recurrence
                            if (rec != null && rec.frequency != RecurrenceFrequency.NONE) {
                                val recLabel = if (rec.paused) {
                                    "${RecurrenceScheduler.label(rec.frequency)} (paused)"
                                } else {
                                    RecurrenceScheduler.label(rec.frequency)
                                }
                                DetailPillChip(recLabel)
                            }
                        }
                    }
                }
            }

            // Itemized Receipt Breakdown: line items, assigned members per item, subtotal, tax, tip, total
            if (hasBreakdown) {
                item(key = "items_breakdown") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = monoText {
                                        append("ITEMS (")
                                        appendMono(items.size.toString())
                                        append(")")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Split per item",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (items.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                items.forEachIndexed { idx, item ->
                                    if (idx > 0) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )
                                    }
                                    val assignedNames = if (item.assignedUids.isEmpty()) {
                                        "All split members"
                                    } else {
                                        item.assignedUids.joinToString(", ") { uid -> nameOf(uid) }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            val subtitle = if (item.assignedUids.size > 1) {
                                                val perPerson = CurrencyFormatter.format(
                                                    item.price / item.assignedUids.size,
                                                    exp.currency
                                                )
                                                monoText {
                                                    append(assignedNames)
                                                    append(" · ")
                                                    appendMono(perPerson)
                                                    append(" each")
                                                }
                                            } else {
                                                androidx.compose.ui.text.AnnotatedString(assignedNames)
                                            }
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = CurrencyFormatter.format(item.price, exp.currency),
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontFamily = MoneyFontFamily,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            val subtotal = items.sumOf { it.price }
                            val explicitTax = exp.taxAmount ?: 0.0
                            val explicitTip = exp.tipAmount ?: 0.0
                            val unaccountedDelta = if (items.isNotEmpty()) {
                                exp.amount - (subtotal + explicitTax + explicitTip + (exp.handlingFee ?: 0.0) + (exp.deliveryCharge ?: 0.0))
                            } else 0.0

                            Spacer(modifier = Modifier.height(14.dp))

                            val summaryRows = buildList {
                                if (items.isNotEmpty()) {
                                    add(
                                        com.opensplit.ui.components.SummaryLineItem(
                                            label = "Items subtotal",
                                            value = CurrencyFormatter.format(subtotal, exp.currency)
                                        )
                                    )
                                }
                                if (explicitTax > 0.005) {
                                    val taxLabel = if (subtotal > 0.0) {
                                        val pct = formatPercent((explicitTax / subtotal) * 100.0)
                                        monoText {
                                            append("Tax (")
                                            appendMono("$pct%")
                                            append(")")
                                        }
                                    } else {
                                        androidx.compose.ui.text.AnnotatedString("Tax")
                                    }
                                    add(
                                        com.opensplit.ui.components.SummaryLineItem(
                                            label = taxLabel,
                                            value = CurrencyFormatter.format(explicitTax, exp.currency)
                                        )
                                    )
                                }
                                for ((label, charge) in listOf("Handling fee" to exp.handlingFee, "Delivery charge" to exp.deliveryCharge)) {
                                    if (charge != null && charge > 0) add(com.opensplit.ui.components.SummaryLineItem(label = label, value = CurrencyFormatter.format(charge, exp.currency)))
                                }
                                if (explicitTip > 0.005) {
                                    val tipLabel = if (subtotal > 0.0) {
                                        val pct = formatPercent((explicitTip / subtotal) * 100.0)
                                        monoText {
                                            append("Tip (")
                                            appendMono("$pct%")
                                            append(")")
                                        }
                                    } else {
                                        androidx.compose.ui.text.AnnotatedString("Tip")
                                    }
                                    add(
                                        com.opensplit.ui.components.SummaryLineItem(
                                            label = tipLabel,
                                            value = CurrencyFormatter.format(explicitTip, exp.currency)
                                        )
                                    )
                                }
                                if (unaccountedDelta > 0.01) {
                                    val labelText = if (explicitTax <= 0.005 && explicitTip <= 0.005) {
                                        "Tax, tip & fees"
                                    } else {
                                        "Other fees & rounding"
                                    }
                                    add(
                                        com.opensplit.ui.components.SummaryLineItem(
                                            label = labelText,
                                            value = CurrencyFormatter.format(unaccountedDelta, exp.currency)
                                        )
                                    )
                                } else if (unaccountedDelta < -0.01) {
                                    add(
                                        com.opensplit.ui.components.SummaryLineItem(
                                            label = "Discount / adjustment",
                                            value = "-${CurrencyFormatter.format(-unaccountedDelta, exp.currency)}",
                                            tone = com.opensplit.ui.components.ExpressiveTone.Positive
                                        )
                                    )
                                }
                                add(
                                    com.opensplit.ui.components.SummaryLineItem(
                                        label = "Total",
                                        value = CurrencyFormatter.format(exp.amount, exp.currency),
                                        isTotal = true
                                    )
                                )
                            }

                            com.opensplit.ui.components.ExpressiveSummaryList(
                                rows = summaryRows,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        }
                    }
                }
            }

            // Paid by & Split Among Card
            item(key = "payers_and_splits") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "PAID BY",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        val payers = exp.multiPayer?.takeIf { it.isNotEmpty() }
                            ?: mapOf(exp.paidBy to exp.amount)
                        payers.forEach { (uid, amt) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = nameOf(uid),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = CurrencyFormatter.format(amt, exp.currency),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = MoneyFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        if (exp.splits.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(modifier = Modifier.height(12.dp))

                            Text(
                                text = "SPLIT AMONG (${splitModeLabel(exp.splitType).uppercase()})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            exp.splits.forEach { split ->
                                val detailNote: androidx.compose.ui.text.AnnotatedString? = when {
                                    split.percentage != null -> monoText {
                                        appendMono("${formatPercent(split.percentage)}%")
                                        append(" of total")
                                    }
                                    split.shares != null -> monoText {
                                        appendMono(split.shares.toString())
                                        append(if (split.shares == 1) " share" else " shares")
                                    }
                                    exp.splitType == SplitType.ITEMIZED && items.isNotEmpty() -> {
                                        val memberItems = items.filter { split.uid in it.assignedUids }
                                        if (memberItems.isNotEmpty()) {
                                            val preview = memberItems.joinToString(", ") { it.name }
                                            monoText {
                                                appendMono(memberItems.size.toString())
                                                append(if (memberItems.size == 1) " item: " else " items: ")
                                                append(preview)
                                            }
                                        } else null
                                    }
                                    else -> null
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = nameOf(split.uid),
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium
                                        )
                                        if (detailNote != null) {
                                            Text(
                                                text = detailNote,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Text(
                                        text = CurrencyFormatter.format(split.amount, exp.currency),
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontFamily = MoneyFontFamily,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Expense notes (if any)
            if (!exp.notes.isNullOrBlank()) {
                item(key = "notes") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Text(
                                text = "NOTES",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = exp.notes,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Receipt/attachment thumbnail or file row (when attached/uploaded)
            if (!exp.receiptImageUrl.isNullOrBlank()) {
                item(key = "receipt_image") {
                    val isDocument = exp.receiptIsDocument()
                    val url = exp.receiptImageUrl!!
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.extraLarge)
                            .clickable {
                                if (isDocument) openRemoteDocument(context, url) else showReceiptPreview = true
                            },
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isDocument) "ATTACHMENT" else "RECEIPT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isDocument) "Tap to open" else "Tap to view",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            if (isDocument) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SymbolIcon(
                                        symbol = OpenSplitIcons.Pdf,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = exp.receiptName ?: "Attached document",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = exp.receiptMimeType ?: "Document",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                AsyncImage(
                                    model = url,
                                    contentDescription = "Uploaded receipt",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 140.dp, max = 240.dp)
                                        .clip(MaterialTheme.shapes.medium)
                                )
                            }
                        }
                    }
                }
            }

            // Edit history (who changed what)
            if (exp.history.isNotEmpty()) {
                item(key = "history") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "History",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (exp.history.size > 5) {
                            Text(
                                text = "Showing latest 5 of ${exp.history.size} edits",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                exp.history.takeLast(5).reversed().forEach { change ->
                                    val who = nameOf(change.uid)
                                    val whenStr = SimpleDateFormat("MMM d, h:mm a", locale).format(change.timestamp.toDate())
                                    Text("$who · $whenStr", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    change.changes.forEach { line ->
                                        Text("• $line", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Comments Header
            item(key = "comments_header") {
                Text(
                    text = if (detailState.comments.isEmpty()) {
                        androidx.compose.ui.text.AnnotatedString("Comments")
                    } else {
                        monoText {
                            append("Comments (")
                            appendMono(detailState.comments.size.toString())
                            append(")")
                        }
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            if (detailState.comments.isEmpty()) {
                item(key = "no_comments") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Text(
                            text = "No comments yet. Pick a quick note or type below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                item(key = "comments_grouped_list") {
                    com.opensplit.ui.components.ExpressiveGroupedList(
                        items = detailState.comments,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) { _, comment ->
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = comment.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val time = SimpleDateFormat("MMM d, h:mm a", locale)
                                .format(comment.timestamp.toDate())
                            Text(
                                text = time,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Pinned comment input with quick-note ButtonGroup + connected [Clear | Send] ButtonGroup
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 720.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp
        ) {
            val quickNotes = remember { listOf("Looks good", "Paid", "Check split") }
            val canSend = commentText.isNotBlank()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                ) {
                    quickNotes.forEachIndexed { idx, note ->
                        val selected = commentText.trim() == note
                        ToggleButton(
                            checked = selected,
                            onCheckedChange = { checked ->
                                onCommentTextChange(if (checked) note else "")
                            },
                            shapes = when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                quickNotes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .heightIn(min = 40.dp)
                        ) {
                            Text(
                                text = note,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = commentText,
                        onValueChange = onCommentTextChange,
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Add a comment or note...") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        shape = CircleShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                            focusedBorderColor = MaterialTheme.colorScheme.primary
                        ),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    ButtonGroup(
                        overflowIndicator = { menuState ->
                            ButtonGroupDefaults.OverflowIndicator(menuState)
                        },
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                    ) {
                        customItem(
                            buttonGroupContent = {
                                FilledTonalIconButton(
                                    onClick = { onCommentTextChange("") },
                                    enabled = canSend,
                                    shapes = IconButtonShapes(
                                        shape = ButtonGroupDefaults.connectedLeadingButtonShape,
                                        pressedShape = ButtonGroupDefaults.connectedLeadingButtonPressShape
                                    ),
                                    modifier = Modifier.size(width = 48.dp, height = 48.dp)
                                ) {
                                    SymbolIcon(OpenSplitIcons.Close, contentDescription = "Clear comment")
                                }
                            },
                            menuContent = { state ->
                                DropdownMenuItem(
                                    text = { Text("Clear comment") },
                                    leadingIcon = { SymbolIcon(OpenSplitIcons.Close, contentDescription = null) },
                                    enabled = canSend,
                                    onClick = {
                                        state.dismiss()
                                        onCommentTextChange("")
                                    }
                                )
                            }
                        )
                        customItem(
                            buttonGroupContent = {
                                FilledIconButton(
                                    onClick = onSendComment,
                                    enabled = canSend,
                                    shapes = IconButtonShapes(
                                        shape = ButtonGroupDefaults.connectedTrailingButtonShape,
                                        pressedShape = ButtonGroupDefaults.connectedTrailingButtonPressShape
                                    ),
                                    modifier = Modifier.size(width = 52.dp, height = 48.dp)
                                ) {
                                    SymbolIcon(OpenSplitIcons.Send, contentDescription = "Send comment")
                                }
                            },
                            menuContent = { state ->
                                DropdownMenuItem(
                                    text = { Text("Send comment") },
                                    leadingIcon = { SymbolIcon(OpenSplitIcons.Send, contentDescription = null) },
                                    enabled = canSend,
                                    onClick = {
                                        state.dismiss()
                                        onSendComment()
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    if (showReceiptPreview && !exp.receiptImageUrl.isNullOrBlank()) {
        Dialog(onDismissRequest = { showReceiptPreview = false }) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    AsyncImage(
                        model = exp.receiptImageUrl,
                        contentDescription = "Full receipt photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 520.dp)
                            .clip(MaterialTheme.shapes.medium)
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = { showReceiptPreview = false },
                        modifier = Modifier.align(Alignment.End)
                    ) { Text("Close") }
                }
            }
        }
    }
}

@Composable
private fun DetailPillChip(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

/** PDFs and text documents can't be drawn by the image loader; open them in a viewer instead. */
internal fun Expense.receiptIsDocument(): Boolean {
    val documentExtensions = setOf("pdf", "txt", "csv", "tsv", "doc", "docx", "xls", "xlsx")
    val mime = receiptMimeType
    val name = receiptName
    val url = receiptImageUrl
    val documentMime = mime == "application/pdf" ||
        (mime != null && mime.startsWith("text/")) ||
        (mime != null && mime.startsWith("application/") &&
            mime != "application/zip" && mime != "application/octet-stream")
    val documentName = name != null && name.substringAfterLast('.', "").lowercase() in documentExtensions
    val documentUrl = url != null &&
        url.substringBefore('?').substringAfterLast('.', "").lowercase() == "pdf"
    return documentMime || documentName || documentUrl
}

private fun openRemoteDocument(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(
            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure {
        android.widget.Toast.makeText(context, "No app can open this document.", android.widget.Toast.LENGTH_SHORT).show()
    }
}

private fun splitModeLabel(splitType: SplitType): String = when (splitType) {
    SplitType.EQUAL -> "Split equally"
    SplitType.EXACT -> "Exact amounts"
    SplitType.PERCENTAGE -> "By percentage"
    SplitType.SHARES -> "By shares"
    SplitType.ITEMIZED -> "By item"
}

private fun formatPercent(pct: Double): String {
    val rounded = kotlin.math.round(pct * 10.0) / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else String.format(java.util.Locale.US, "%.1f", rounded)
}
