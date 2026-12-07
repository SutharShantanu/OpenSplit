package com.opensplit.ui.screens

import androidx.compose.ui.platform.LocalConfiguration
import com.opensplit.ui.components.FilterChip
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opensplit.ui.theme.Symbol
import com.opensplit.ui.components.SymbolIcon
import com.opensplit.ui.components.LocalSnackbarController

import com.opensplit.ui.components.AppLoadingIndicator

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import com.opensplit.data.ai.AiHeuristics
import com.opensplit.data.ai.AiFeature
import com.opensplit.ui.components.AiBadge
import com.opensplit.ui.components.LocalAiService
import androidx.compose.foundation.horizontalScroll
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.opensplit.domain.logic.SplitCalculator
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.ExpenseItem
import com.opensplit.domain.model.ExpenseSplit
import com.opensplit.domain.model.InviteLinkStatus
import com.opensplit.domain.model.status
import com.opensplit.domain.model.RecurrenceFrequency
import com.opensplit.domain.model.RecurrenceRule
import com.opensplit.domain.model.SplitType
import com.opensplit.ui.components.CategoryChipRow
import com.opensplit.ui.components.StateLayout
import com.opensplit.ui.components.responsiveDialogWidth
import com.opensplit.ui.components.responsiveFormWidth
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.viewmodel.ScreenState
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.viewmodel.GroupDetailViewModel
import com.google.firebase.Timestamp

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun AddExpenseScreen(
    viewModel: GroupDetailViewModel,
    onNavigateBack: () -> Unit,
    editingExpense: Expense? = null,
    prefillAmount: Double? = null,
    prefillDescription: String? = null,
    startInManualMode: Boolean = false,
    prefillSourceCurrency: String? = null,
    prefillDirection: String? = null,
    onSaved: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = LocalSnackbarController.current
    val busy = com.opensplit.ui.components.LocalBusy.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    var pendingDocumentUri by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf<android.net.Uri?>(null)
    }
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        android.util.Log.i("ReceiptScan", "document picked uri=$uri")
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: Exception) {
                android.util.Log.w("ReceiptScan", "persistable grant failed for $uri", e)
            }
            pendingDocumentUri = uri
        }
    }
    // Add Expense is the one full-height sheet in the app; a half-open form reads as cut off.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val screenToken = remember { Any() }
    DisposableEffect(Unit) {
        android.util.Log.i("ReceiptScan", "SCREEN enter ${System.identityHashCode(screenToken)}")
        onDispose { android.util.Log.i("ReceiptScan", "SCREEN exit ${System.identityHashCode(screenToken)}") }
    }

    var showDiscardConfirm by remember { mutableStateOf(false) }
    var requestDismiss by remember { mutableStateOf<(() -> Unit)?>(null) }

    val draftHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    ModalBottomSheet(
        onDismissRequest = {
            val confirm = requestDismiss
            if (confirm != null) confirm() else onNavigateBack()
        },
        sheetState = sheetState,
        containerColor = BottomSheetDefaults.ContainerColor,
        shape = BottomSheetDefaults.ExpandedShape
    ) {
        // Inline state handling (StateLayout fills the whole sheet, which forced it full-height).
        when (val st = uiState) {
            is ScreenState.Loading -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.ContainedLoadingIndicator() }
            is ScreenState.Empty -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { Text(st.message.ifBlank { "Nothing here yet" }) }
            is ScreenState.Error -> Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(st.message, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = st.retry) { Text("Retry") }
            }
            is ScreenState.Success -> draftHolder.SaveableStateProvider("expenseForm") { val data = st.data
            val formToken = remember { Any() }
            DisposableEffect(Unit) {
                android.util.Log.i("ReceiptScan", "FORM enter ${System.identityHashCode(formToken)}")
                onDispose { android.util.Log.i("ReceiptScan", "FORM exit ${System.identityHashCode(formToken)}") }
            }
            val group = data.group
            val members = data.members

            val isEditing = editingExpense != null
            val detectedCurrencyMismatch = !prefillSourceCurrency.isNullOrBlank() &&
                !prefillSourceCurrency.equals(group.currency, ignoreCase = true)

            var description by rememberSaveable { mutableStateOf(editingExpense?.description ?: prefillDescription ?: "") }
            var isDescriptionEditing by rememberSaveable { mutableStateOf(false) }
            val descriptionFocusRequester = remember { FocusRequester() }
            var amountText by rememberSaveable {
                mutableStateOf(
                    if (detectedCurrencyMismatch) ""
                    else (editingExpense?.amount ?: prefillAmount)?.takeIf { it > 0 }?.let {
                        com.opensplit.util.AmountParser.formatForInput(it, group.currency)
                    } ?: ""
                )
            }
            var category by rememberSaveable {
                mutableStateOf(
                    editingExpense?.category?.takeIf { !it.equals("All", ignoreCase = true) } ?: "Food"
                )
            }
            // True once the user picks a category by hand; suggestions then stop overriding it.
            var categoryTouched by rememberSaveable { mutableStateOf(isEditing) }
            var categoryFromAi by rememberSaveable { mutableStateOf(false) }
            var aiSource by rememberSaveable { mutableStateOf("Cloud") }
            val aiService = LocalAiService.current
            val categorizeAvailable by aiService.availability(AiFeature.CATEGORIZE).collectAsStateWithLifecycle(initialValue = false)
            val aiUnlocked by aiService.unlocked.collectAsStateWithLifecycle(initialValue = true)
            LaunchedEffect(description, categorizeAvailable) {
                if (categoryTouched || description.isBlank()) return@LaunchedEffect
                kotlinx.coroutines.delay(500)
                val local = AiHeuristics.categoryFor(description)
                if (local != "Other") {
                    category = local
                    categoryFromAi = false
                } else if (categorizeAvailable && description.length >= 3) {
                    // Only hit remote AI when local keywords didn't classify it, conserving free rate limits.
                    kotlinx.coroutines.delay(400)
                    aiService.suggestCategory(description)?.let { category = it; categoryFromAi = true; aiSource = aiService.lastSourceLabel() }
                }
            }
            val currentUid = viewModel.currentUserId
            val defaultPayerUid = remember(members, currentUid) {
                defaultPayerUidFor(members, currentUid)
            }
            var paidBy by rememberSaveable { mutableStateOf(editingExpense?.paidBy ?: defaultPayerUid) }
            LaunchedEffect(defaultPayerUid) {
                if (!isEditing && paidBy.isBlank() && defaultPayerUid.isNotBlank()) {
                    paidBy = defaultPayerUid
                }
            }
            var isSaving by remember { mutableStateOf(false) }
            var saveError by rememberSaveable { mutableStateOf<String?>(null) }

            // 0: Equal, 1: Exact, 2: Percentage, 3: Shares, 4: Itemized
            var selectedSplitIndex by rememberSaveable {
                mutableStateOf(
                    when (editingExpense?.splitType ?: group.defaultSplitType) {
                        SplitType.EXACT -> 1
                        SplitType.PERCENTAGE -> 2
                        SplitType.SHARES -> 3
                        SplitType.ITEMIZED -> 4
                        else -> 0
                    }
                )
            }
            val splitTypes = listOf("Equally", "Exact", "Percent", "Shares", "Itemized")

            // Maps for custom split inputs (prefilled when editing).
            val exactAmounts = rememberSaveable(saver = draftMapSaver<String>()) {
                mutableStateMapOf<String, String>().apply {
                    if (editingExpense?.splitType == SplitType.EXACT) {
                        editingExpense.splits.forEach { put(it.uid, it.amount.toString()) }
                    }
                }
            }
            val percentages = rememberSaveable(saver = draftMapSaver<String>()) {
                mutableStateMapOf<String, String>().apply {
                    if (editingExpense?.splitType == SplitType.PERCENTAGE) {
                        editingExpense.splits.forEach { s -> s.percentage?.let { put(s.uid, it.toString()) } }
                    }
                }
            }
            val shares = rememberSaveable(saver = draftMapSaver<Int>()) {
                mutableStateMapOf<String, Int>().apply {
                    if (editingExpense?.splitType == SplitType.SHARES) {
                        editingExpense.splits.forEach { s -> s.shares?.let { put(s.uid, it) } }
                    }
                }
            }

            // Itemized list state
            var itemizedName by rememberSaveable { mutableStateOf("") }
            var itemizedPrice by rememberSaveable { mutableStateOf("") }
            var taxRateInput by rememberSaveable { mutableStateOf("") }
            val itemizedTaxPercent = taxRateInput.toDoubleOrNull() ?: 0.0
            var tipRateInput by rememberSaveable { mutableStateOf("") }
            val itemizedTipPercent = tipRateInput.toDoubleOrNull() ?: 0.0
            var handlingFee by rememberSaveable { mutableStateOf(editingExpense?.handlingFee?.toString().orEmpty()) }
            var deliveryCharge by rememberSaveable { mutableStateOf(editingExpense?.deliveryCharge?.toString().orEmpty()) }
            val fees = (handlingFee.toDoubleOrNull() ?: 0.0) + (deliveryCharge.toDoubleOrNull() ?: 0.0)
            var scannedTaxAmount by rememberSaveable { mutableStateOf(editingExpense?.taxAmount) }
            var scannedTipAmount by rememberSaveable { mutableStateOf(editingExpense?.tipAmount) }
            val itemizedList = rememberSaveable(saver = draftListSaver<ExpenseItem>()) { mutableStateListOf<ExpenseItem>().apply { editingExpense?.items?.let { addAll(it) } } }
            val selectedUidsForItem = rememberSaveable(saver = draftListSaver<String>()) { mutableStateListOf<String>() }
            var expandedItemId by rememberSaveable { mutableStateOf<String?>(null) }

            // Which members this expense is split among (default: everyone; editing: the split's members).
            val selectedParticipants = rememberSaveable(saver = draftListSaver<String>()) {
                mutableStateListOf<String>().apply {
                    addAll(editingExpense?.splits?.map { it.uid } ?: members.map { it.uid })
                }
            }
            val participantMembers = members.filter { selectedParticipants.contains(it.uid) }

            // Metadata: notes, date, and optional multiple payers.
            var notes by rememberSaveable { mutableStateOf(editingExpense?.notes ?: "") }
            var isNotesEditing by rememberSaveable { mutableStateOf(false) }
            val notesFocusRequester = remember { FocusRequester() }
            var selectedDateMillis by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(editingExpense?.date?.toDate()?.time ?: System.currentTimeMillis()) }
            var showTimePicker by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            var showDatePicker by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            var showInvitePersonDialog by rememberSaveable { mutableStateOf(false) }
            var multiplePayers by rememberSaveable { mutableStateOf(editingExpense?.multiPayer != null) }
            val payerAmounts = rememberSaveable(saver = draftMapSaver<String>()) {
                mutableStateMapOf<String, String>().apply {
                    editingExpense?.multiPayer?.forEach { (uid, amt) -> put(uid, amt.toString()) }
                }
            }
            var recurrenceFreq by rememberSaveable { mutableStateOf(editingExpense?.recurrence?.frequency ?: RecurrenceFrequency.NONE) }

            // Receipt attachment: a picked local file pending upload, and/or an already-uploaded URL
            // (kept separate so "remove" can clear an existing receipt without re-uploading anything).
            var pickedReceiptUri by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
            var pickedReceiptName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
            var existingReceiptUrl by rememberSaveable { mutableStateOf(editingExpense?.receiptImageUrl) }

            // Entry Tab State: 0 = AI Entry, 1 = Manual Entry (detected or prefilled entries land directly on Manual)
            var selectedEntryTab by rememberSaveable {
                mutableStateOf(if (isEditing || startInManualMode || (prefillAmount != null && prefillAmount > 0)) 1 else 0)
            }
            var showMoreOptions by rememberSaveable {
                mutableStateOf(
                    isEditing ||
                        pickedReceiptUri != null ||
                        existingReceiptUrl != null ||
                        recurrenceFreq != RecurrenceFrequency.NONE ||
                        notes.isNotBlank()
                )
            }
            // No AI key: open on Manual Entry rather than a locked tab. Re-runs only if the lock changes.
            androidx.compose.runtime.LaunchedEffect(aiUnlocked) { if (!aiUnlocked) selectedEntryTab = 1 }

            val hasMeaningfulUnsavedEdits = !isSaving && (
                if (isEditing) {
                    description != editingExpense?.description ||
                        notes != (editingExpense?.notes ?: "") ||
                        pickedReceiptUri != null
                } else {
                    description.isNotBlank() ||
                        amountText.isNotBlank() ||
                        notes.isNotBlank() ||
                        pickedReceiptUri != null
                }
            )
            SideEffect {
                requestDismiss = {
                    if (hasMeaningfulUnsavedEdits) showDiscardConfirm = true else onNavigateBack()
                }
            }
            if (showDiscardConfirm) {
                AlertDialog(
                    onDismissRequest = { showDiscardConfirm = false },
                    title = { Text("Discard unsaved expense?") },
                    text = { Text("Your entered amount and details haven't been saved yet.") },
                    confirmButton = {
                        Button(
                            onClick = { showDiscardConfirm = false; onNavigateBack() },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) { Text("Discard") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDiscardConfirm = false }) { Text("Keep editing") }
                    }
                )
            }

            var aiNaturalInput by rememberSaveable { mutableStateOf("") }
            var isParsingText by rememberSaveable { mutableStateOf(false) }

            LaunchedEffect(isParsingText) {
                if (!isParsingText) return@LaunchedEffect
                val names = members.map { it.displayName.ifBlank { it.email } }
                val parsed = aiService.parseExpenseText(aiNaturalInput, names, group.currency)
                    ?: AiHeuristics.parseExpenseText(aiNaturalInput, names)
                isParsingText = false
                if (parsed == null) {
                    snackbar.showMessage("Couldn't understand that. Try speaking or typing who paid and amounts.")
                    return@LaunchedEffect
                }
                description = parsed.description
                parsed.amount?.let { amountText = it.toString().removeSuffix(".0") }
                parsed.category?.let { category = it; categoryTouched = true; categoryFromAi = parsed.source == com.opensplit.data.ai.ParsedExpense.Source.AI }
                parsed.paidByName?.let { n -> resolvePayerUid(n, members, defaultPayerUid)?.let { paidBy = it } }
                if (parsed.participantNames.isNotEmpty()) {
                    val uids = members.filter { it.displayName.ifBlank { it.email } in parsed.participantNames }.map { it.uid }
                    if (uids.isNotEmpty()) { selectedParticipants.clear(); selectedParticipants.addAll((uids + paidBy).distinct()) }
                }
                parsed.splitType?.let { st ->
                    selectedSplitIndex = when (st) { SplitType.EXACT -> 1; SplitType.PERCENTAGE -> 2; SplitType.SHARES -> 3; SplitType.ITEMIZED -> 4; else -> 0 }
                }
                selectedEntryTab = 1
                snackbar.showMessage(
                    if (parsed.source == com.opensplit.data.ai.ParsedExpense.Source.AI) "AI filled in the expense. Review and save."
                    else if (aiService.lastError?.contains("limit", ignoreCase = true) == true || aiService.lastError?.contains("402") == true || aiService.lastError?.contains("429") == true)
                        "Open-source AI rate limit reached. Filled in offline — retry in ~45s or add your key in AI settings."
                    else "Filled in what could be read offline. Try again or add an AI key in Settings."
                )
            }

            // Receipt scanning via the user's AI provider; prefills merchant, total and items.
            var scanInstructions by rememberSaveable { mutableStateOf<String?>(null) }
            var isScanning by rememberSaveable { mutableStateOf(false) }
            var scanStatus by rememberSaveable { mutableStateOf<String?>(null) }
            // One scan path for every source: camera shot, gallery photo, PDF invoice or text
            // statement. The original file is always attached to the expense, and image/PDF pages
            // or text are sent to the AI so the form can be prefilled.
            val scanReceipt: (android.net.Uri?, String?, String?) -> Unit = { uri, suppliedName, splitInstructions ->
                if (uri != null) {
                    val name = suppliedName?.takeIf { it.isNotBlank() }
                        ?: ReceiptDocuments.displayName(context, uri)
                        ?: "Receipt"
                    pickedReceiptUri = uri
                    pickedReceiptName = name
                    existingReceiptUrl = null
                    isScanning = true; scanStatus = null
                    scanInstructions = splitInstructions
                }
            }
            LaunchedEffect(isScanning, pickedReceiptUri, scanInstructions) {
                val uri = pickedReceiptUri
                if (isScanning && uri != null) {
                    val name = pickedReceiptName ?: "Receipt"
                    val splitInstructions = scanInstructions
                    try {
                        val mime = withContext(Dispatchers.IO) { ReceiptDocuments.mimeType(context, uri, name) }
                        val readable = ReceiptDocuments.isImage(mime, name) ||
                            ReceiptDocuments.isPdf(mime, name) || ReceiptDocuments.isText(mime, name)
                        val aiReady = aiService.isAvailable(AiFeature.RECEIPT_SCAN)
                        val memberNames = members.map { it.displayName.ifBlank { it.email } }
                        var usedInvoiceTotals = false
                        val receipt = if (readable) withContext(Dispatchers.IO) {
                            when {
                                ReceiptDocuments.isPdf(mime, name) -> {
                                    val pages = PdfInvoiceReader.pages(context, uri)
                                    val summary = pages?.let(PdfInvoiceReader::orderSummary)
                                    val parsed = when {
                                        !aiReady -> null
                                        pages != null && pages.sumOf { it.length } < 59_000 ->
                                            aiService.parseReceiptText(pages.joinToString("\n--- Page ---\n"), splitInstructions, memberNames)
                                        summary != null -> null
                                        else -> ReceiptDocuments.renderPdfForAi(context, uri)
                                            ?.let { aiService.parseReceipt(it, "image/jpeg", splitInstructions, memberNames) }
                                    }
                                    if (summary != null && (parsed?.total == null || kotlin.math.abs(parsed.total - summary.total!!) >= 0.01)) {
                                        usedInvoiceTotals = true
                                        summary
                                    } else parsed
                                }
                                !aiReady -> null
                                ReceiptDocuments.isText(mime, name) ->
                                    ReceiptDocuments.readText(context, uri)
                                        ?.let { aiService.parseReceiptText(it, splitInstructions, memberNames) }
                                else -> context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                    ?.let { aiService.parseReceipt(it, mime, splitInstructions, memberNames) }
                            }
                        } else null
                        android.util.Log.i("ReceiptScan", "name=$name mime=$mime readable=$readable parsed=${receipt != null} aiAvailable=$aiReady")
                        isScanning = false
                        val kind = when {
                            ReceiptDocuments.isImage(mime, name) -> "receipt"
                            else -> ReceiptDocuments.describe(mime, name)
                        }
                        if (receipt != null) {
                            if (description.isBlank()) receipt.merchant?.let { description = it }
                            val fallbackParticipants = selectedParticipants.toList().ifEmpty { members.map { it.uid } }
                            if (receipt.items.isNotEmpty()) {
                                val mappedItems = receipt.items.map { item ->
                                    val matchedUids = if (item.assignedUids.isEmpty()) {
                                        fallbackParticipants
                                    } else {
                                        members.filter { m ->
                                            val mName = m.displayName.ifBlank { m.email }
                                            item.assignedUids.any { assigned ->
                                                mName.contains(assigned, ignoreCase = true) ||
                                                    assigned.contains(mName, ignoreCase = true)
                                            }
                                        }.map { it.uid }.ifEmpty { fallbackParticipants }
                                    }
                                    item.copy(assignedUids = matchedUids)
                                }
                                itemizedList.clear()
                                itemizedList.addAll(mappedItems)
                                selectedSplitIndex = 4
                            }
                            if (handlingFee.isBlank()) receipt.handlingFee?.let { handlingFee = it.toString() }
                            if (deliveryCharge.isBlank()) receipt.deliveryCharge?.let { deliveryCharge = it.toString() }
                            scannedTaxAmount = receipt.tax
                            scannedTipAmount = receipt.tip
                            if (receipt.tax != null || receipt.tip != null) {
                                taxRateInput = ""
                                tipRateInput = ""
                            }
                            val computedTotal = receipt.total
                                ?: (receipt.items.sumOf { it.price } + (receipt.tax ?: 0.0) + (receipt.tip ?: 0.0) + (receipt.handlingFee ?: 0.0) + (receipt.deliveryCharge ?: 0.0)).takeIf { it > 0.0 }
                            if (amountText.isBlank()) computedTotal?.let { amountText = "%.2f".format(java.util.Locale.US, it).removeSuffix(".00") }
                            receipt.paidByName?.let { n ->
                                resolvePayerUid(n, members, defaultPayerUid)?.let { paidBy = it }
                            }
                            selectedEntryTab = 1
                            scanStatus = if (usedInvoiceTotals) "Filled from printed invoice totals. Review the split before saving."
                                else if (receipt.lowConfidence) "Low confidence: the $kind was hard to read. Review items."
                                else "AI read the $kind & mapped your split instructions!"
                            snackbar.showMessage(scanStatus!!)
                        } else when {
                            !readable -> {
                                scanStatus = "Attachment saved. AI can read photos, PDFs and text files."
                                snackbar.showMessage(scanStatus!!)
                            }
                            !aiReady -> scanStatus = "$kind attached. Add an AI key in Settings to read it automatically."
                            aiService.lastError != null -> scanStatus = "$kind attached. AI scan failed: ${aiService.lastError}"
                            ReceiptDocuments.isPdf(mime, name) ->
                                scanStatus = "PDF attached, but its pages couldn't be read. Enter the expense manually."
                            else -> scanStatus = "Couldn't read the $kind" +
                                (aiService.lastError?.let { ": $it" } ?: ". Try a clearer file.")
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        scanStatus = "Could not process attachment: ${error.localizedMessage}"
                    } finally {
                        if (kotlinx.coroutines.currentCoroutineContext().isActive) isScanning = false
                    }
                }
            }
            val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                if (uri != null) {
                    scanReceipt(uri, "Photo", aiNaturalInput.ifBlank { null })
                }
            }
            LaunchedEffect(pendingDocumentUri) {
                pendingDocumentUri?.let { uri ->
                    pendingDocumentUri = null
                    scanReceipt(uri, null, aiNaturalInput.ifBlank { null })
                }
            }
            // Saveable: the camera app can push this activity out of memory; the URI must survive.
            var cameraReceiptUri by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
            val cameraCapture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
                android.util.Log.i("ReceiptScan", "camera result ok=$ok uri=$cameraReceiptUri")
                if (ok && cameraReceiptUri != null) {
                    scanReceipt(cameraReceiptUri, "Receipt", aiNaturalInput.ifBlank { null })
                } else if (!ok) {
                    snackbar.showMessage("No photo taken.")
                }
            }
            val openCamera = {
                val file = java.io.File(context.cacheDir, "receipt_${System.currentTimeMillis()}.jpg")
                val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
                cameraReceiptUri = uri
                cameraCapture.launch(uri)
            }
            val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) openCamera() else snackbar.showMessage("Camera permission is needed to scan a receipt.")
            }

            var isListening by remember { mutableStateOf(false) }
            var rmsLevel by remember { mutableFloatStateOf(0f) }
            var partialSpokenText by remember { mutableStateOf("") }

            val speechRecognizer = remember(context) {
                if (SpeechRecognizer.isRecognitionAvailable(context)) {
                    SpeechRecognizer.createSpeechRecognizer(context)
                } else null
            }

            DisposableEffect(speechRecognizer) {
                onDispose {
                    try {
                        speechRecognizer?.destroy()
                    } catch (_: Exception) {}
                }
            }

            val recognitionListener = remember {
                object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListening = true
                    }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {
                        rmsLevel = rmsdB
                    }
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) {
                        isListening = false
                        rmsLevel = 0f
                        partialSpokenText = ""
                        if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                            android.util.Log.w("SpeechRecognizer", "Error code: $error")
                        }
                    }
                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val spoken = matches?.firstOrNull()
                        if (!spoken.isNullOrBlank()) {
                            aiNaturalInput = if (aiNaturalInput.isBlank()) spoken else "$aiNaturalInput $spoken"
                        }
                        isListening = false
                        rmsLevel = 0f
                        partialSpokenText = ""
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val partial = matches?.firstOrNull()
                        if (!partial.isNullOrBlank()) {
                            partialSpokenText = partial
                        }
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                }
            }

            val startListening: () -> Unit = {
                if (speechRecognizer != null) {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    }
                    try {
                        speechRecognizer.setRecognitionListener(recognitionListener)
                        speechRecognizer.startListening(intent)
                        isListening = true
                        partialSpokenText = ""
                        rmsLevel = 0f
                    } catch (e: Exception) {
                        isListening = false
                        snackbar.showMessage("Speech recognition error: ${e.message}")
                    }
                } else {
                    snackbar.showMessage("Speech recognition is not available on this device.")
                }
            }

            val stopListening: () -> Unit = {
                try {
                    speechRecognizer?.stopListening()
                } catch (_: Exception) {}
                isListening = false
                rmsLevel = 0f
                partialSpokenText = ""
            }

            val micPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    startListening()
                } else {
                    snackbar.showMessage("Microphone permission is needed to speak split instructions.")
                }
            }

            val toggleVoiceInput: () -> Unit = {
                if (isListening) {
                    stopListening()
                } else {
                    val hasMicPermission = ContextCompat.checkSelfPermission(
                        context,
                        android.Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED

                    if (hasMicPermission) {
                        startListening()
                    } else {
                        micPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                    }
                }
            }
            var showReceiptSource by rememberSaveable { mutableStateOf(false) }
            if (showReceiptSource) {
                androidx.compose.material3.ModalBottomSheet(
                    onDismissRequest = { showReceiptSource = false },
                    containerColor = BottomSheetDefaults.ContainerColor,
                    shape = BottomSheetDefaults.ExpandedShape
                ) {
                    Column(modifier = Modifier.responsiveDialogWidth(maxWidth = 520.dp).navigationBarsPadding()) {
                        Text("Add receipt", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                        listOf(
                            Triple(OpenSplitIcons.CameraAlt, "Take a photo", {
                                showReceiptSource = false
                                if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) openCamera()
                                else cameraPermission.launch(android.Manifest.permission.CAMERA)
                            }),
                            Triple(OpenSplitIcons.PhotoLibrary, "Choose from gallery", {
                                showReceiptSource = false
                                galleryPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }),
                            Triple(OpenSplitIcons.AttachFile, "Browse files", { showReceiptSource = false; android.util.Log.i("ReceiptScan", "launch document picker"); documentPicker.launch(ReceiptDocuments.PICKER_MIME_TYPES) })
                        ).forEach { (icon, label, action) ->
                            androidx.compose.material3.ListItem(
                                headlineContent = { Text(label) },
                                leadingContent = { SymbolIcon(icon, contentDescription = null) },
                                modifier = Modifier.clickable(onClick = action)
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }

            val totalAmount = (com.opensplit.util.AmountParser.parse(amountText, group.currency) as? com.opensplit.util.AmountParser.ParseResult.Valid)?.amount ?: 0.0

            // Multi-payer map (uid -> amount), only when the toggle is on; must sum to total.
            val payerMap: Map<String, Double>? = if (multiplePayers) {
                members.associate { it.uid to (payerAmounts[it.uid]?.toDoubleOrNull() ?: 0.0) }
                    .filterValues { it > 0.0 }
            } else null
            val payersValid = if (multiplePayers) {
                payerMap != null && payerMap.isNotEmpty() &&
                    kotlin.math.abs(payerMap.values.sum() - totalAmount) < 0.01
            } else true

            fun validateAndBuildSplits(): Pair<SplitType, List<ExpenseSplit>>? {
                if (totalAmount <= 0) return null
                val participantUids = members.map { it.uid }.filter { selectedParticipants.contains(it) }
                if (participantUids.isEmpty()) return null

                return try {
                    when (selectedSplitIndex) {
                        0 -> {
                            val splits = SplitCalculator.calculateSplits(
                                totalAmount = totalAmount,
                                splitType = SplitType.EQUAL,
                                participants = participantUids
                            )
                            SplitType.EQUAL to splits
                        }
                        1 -> {
                            val exactMap = participantUids.associateWith { uid -> exactAmounts[uid]?.toDoubleOrNull() ?: 0.0 }
                            val splits = SplitCalculator.calculateSplits(
                                totalAmount = totalAmount,
                                splitType = SplitType.EXACT,
                                participants = participantUids,
                                exactAmounts = exactMap
                            )
                            SplitType.EXACT to splits
                        }
                        2 -> {
                            val pctMap = participantUids.associateWith { uid -> percentages[uid]?.toDoubleOrNull() ?: 0.0 }
                            val splits = SplitCalculator.calculateSplits(
                                totalAmount = totalAmount,
                                splitType = SplitType.PERCENTAGE,
                                participants = participantUids,
                                percentages = pctMap
                            )
                            SplitType.PERCENTAGE to splits
                        }
                        3 -> {
                            val shareMap = participantUids.associateWith { uid -> shares[uid] ?: 1 }
                            val splits = SplitCalculator.calculateSplits(
                                totalAmount = totalAmount,
                                splitType = SplitType.SHARES,
                                participants = participantUids,
                                shares = shareMap
                            )
                            SplitType.SHARES to splits
                        }
                        4 -> {
                            val splits = SplitCalculator.calculateSplits(
                                totalAmount = totalAmount,
                                splitType = SplitType.ITEMIZED,
                                participants = participantUids,
                                items = itemizedList.toList()
                            )
                            SplitType.ITEMIZED to splits
                        }
                        else -> null
                    }
                } catch (e: Exception) {
                    null
                }
            }

            val splitResult = remember(selectedSplitIndex, totalAmount, exactAmounts.toMap(), percentages.toMap(), shares.toMap(), itemizedList.toList(), selectedParticipants.toList()) {
                validateAndBuildSplits()
            }

            val isFormValid = description.isNotBlank() && totalAmount > 0 && splitResult != null && selectedParticipants.isNotEmpty() && payersValid && !isSaving

            com.opensplit.ui.components.FormLock(locked = isSaving) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    .widthIn(max = 680.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = OpenSplitTokens.SpaceLG, vertical = OpenSplitTokens.SpaceMD)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD)
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isEditing) "Edit expense" else "Add expense",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(shapes = com.opensplit.ui.theme.appIconButtonShapes(), onClick = onNavigateBack, enabled = !isSaving) {
                        SymbolIcon(OpenSplitIcons.Close, contentDescription = "Close")
                    }
                }

                // AI Entry vs Manual Entry Segmented Tab Row
                com.opensplit.ui.components.PillTabs(
                    selected = selectedEntryTab,
                    labels = listOf("AI entry", "Manual entry"),
                    icons = listOf(OpenSplitIcons.AutoAwesome, OpenSplitIcons.EditExpense),
                    onSelect = { selectedEntryTab = it }
                )

                // Group Context Chip
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Adding to ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.width(4.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = OpenSplitTokens.SpaceSM, vertical = OpenSplitTokens.SpaceXS),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SymbolIcon(OpenSplitIcons.Groups, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceXS))
                            Text(
                                text = group.name,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                scanStatus?.let { message ->
                    val isError = message.contains("couldn't", ignoreCase = true)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = if (isError) MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = if (isError) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(OpenSplitTokens.SpaceSM)
                        )
                    }
                }

                if (selectedEntryTab == 0) { com.opensplit.ui.components.AiLocked(unlocked = aiUnlocked) { Column {
                    // ---- AI ENTRY & SMART SPLIT COMPOSER ----
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SymbolIcon(
                                        symbol = OpenSplitIcons.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Explain split (type or speak)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                VoiceVisualizerIconButton(
                                    isListening = isListening,
                                    rmsLevel = rmsLevel,
                                    onClick = { toggleVoiceInput() }
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Explain who paid and how to split between users or items, or tap the mic to speak.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            OutlinedTextField(
                                value = aiNaturalInput,
                                onValueChange = { aiNaturalInput = it },
                                placeholder = {
                                    Text(
                                        text = if (isListening && partialSpokenText.isNotBlank()) "\"$partialSpokenText\""
                                        else if (isListening) "Listening… Speak split details"
                                        else "e.g. \"Rahul paid 1400. Sarah and I split the wine, Raja doesn't drink, split food equally.\"",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isListening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                    )
                                },
                                supportingText = if (isListening) {
                                    {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(top = 2.dp)
                                        ) {
                                            val reduceMotion = com.opensplit.ui.theme.LocalReduceMotion.current
                                            val dotAlpha = if (reduceMotion) 1f else {
                                                val dotTransition = rememberInfiniteTransition(label = "live_dot")
                                                val dotAlphaRaw by dotTransition.animateFloat(
                                                    initialValue = 0.35f,
                                                    targetValue = 1f,
                                                    animationSpec = infiniteRepeatable(
                                                        animation = tween(1000, easing = com.opensplit.ui.theme.OpenSplitMotion.EmphasizedEasing),
                                                        repeatMode = RepeatMode.Reverse
                                                    ),
                                                    label = "dot_alpha"
                                                )
                                                dotAlphaRaw
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = dotAlpha))
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (partialSpokenText.isNotBlank()) "\"$partialSpokenText\"" else "Listening… Speak now · Tap voice icon to stop",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                } else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 96.dp),
                                shape = MaterialTheme.shapes.small,
                                trailingIcon = if (aiNaturalInput.isNotBlank()) {
                                    {
                                        IconButton(shapes = com.opensplit.ui.theme.appIconButtonShapes(), onClick = { aiNaturalInput = "" }) {
                                            SymbolIcon(OpenSplitIcons.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                } else null
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            // Quick member mention chips
                            Text(
                                text = "Quick mentions:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                members.forEach { member ->
                                    val name = member.displayName.ifBlank { member.email.substringBefore('@') }
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                        modifier = Modifier.clickable {
                                            aiNaturalInput = if (aiNaturalInput.isBlank()) name else "$aiNaturalInput $name"
                                        }
                                    ) {
                                        Text(
                                            text = "+ $name",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                    modifier = Modifier.clickable {
                                        aiNaturalInput = if (aiNaturalInput.isBlank()) "split equally" else "$aiNaturalInput split equally"
                                    }
                                ) {
                                    Text(
                                        text = "+ Split equally",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Receipt Upload Card (Optional attachment)
                    Surface(
                        onClick = { showReceiptSource = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = if (pickedReceiptUri != null) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceContainerLow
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
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    SymbolIcon(
                                        symbol = OpenSplitIcons.ReceiptLong,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (pickedReceiptUri != null) "Receipt Attached" else "Attach or Scan Receipt (Optional)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (pickedReceiptUri != null) "Tap to change file or remove" else "AI will read the receipt or document",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (isScanning) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    com.opensplit.ui.components.InlineBusy("Reading receipt & applying instructions…")
                                }
                            }
                            if (pickedReceiptUri != null) {
                                TextButton(
                                    shapes = com.opensplit.ui.theme.appButtonShapes(),
                                    onClick = { isScanning = false; pickedReceiptUri = null }
                                ) {
                                    Text("Remove", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        shapes = androidx.compose.material3.ButtonDefaults.shapesFor(androidx.compose.material3.ButtonDefaults.MediumContainerHeight),
                        onClick = {
                            if (pickedReceiptUri != null && !isScanning) {
                                scanReceipt(pickedReceiptUri, pickedReceiptName, aiNaturalInput.ifBlank { null })
                            } else if (aiNaturalInput.isNotBlank() && !isParsingText) {
                                isParsingText = true

                            } else {
                                snackbar.showMessage("Type or speak split instructions, or scan a receipt first.")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = androidx.compose.material3.ButtonDefaults.MediumContainerHeight),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        if (isParsingText || isScanning) {
                            AppLoadingIndicator(size = 24.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            SymbolIcon(OpenSplitIcons.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isParsingText || isScanning) "Processing with AI…" else "Process with AI",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } } } else {
                    // ---- MANUAL ENTRY VIEW ----


                if (detectedCurrencyMismatch && prefillAmount != null && prefillAmount > 0 && prefillSourceCurrency != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Detected payment was in $prefillSourceCurrency (${com.opensplit.util.CurrencyFormatter.format(prefillAmount, prefillSourceCurrency)}), but this group uses ${group.currency}. Enter the ${group.currency} amount manually.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else if (prefillDirection == "CREDIT") {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Detected incoming payment${prefillDescription?.let { " from $it" }.orEmpty()}. Confirm who paid below before saving.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Amount: symbol + big number, auto-focused, respects currency fraction digits.
                val amountFocus = remember { FocusRequester() }
                val maxDecimals = remember(group.currency) { com.opensplit.util.CurrencyFormatter.fractionDigits(group.currency) }
                LaunchedEffect(selectedEntryTab) { if (selectedEntryTab == 1 && amountText.isBlank()) runCatching { amountFocus.requestFocus() } }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = OpenSplitTokens.SpaceMD, vertical = OpenSplitTokens.SpaceLG),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Amount · ${group.name} (${group.currency})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceSM))
                        val moneyStyle = MaterialTheme.typography.displayMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = com.opensplit.ui.theme.MoneyFontFamily,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = com.opensplit.util.CurrencyFormatter.getCurrencySymbol(group.currency),
                                style = MaterialTheme.typography.displaySmall.copy(fontFamily = com.opensplit.ui.theme.MoneyFontFamily),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            androidx.compose.foundation.text.BasicTextField(
                                value = amountText,
                                onValueChange = { new ->
                                    val cleaned = buildString {
                                        var dot = false
                                        for (c in new) {
                                            if (c.isDigit()) {
                                                if (dot && length - indexOf('.') > maxDecimals) continue
                                                append(c)
                                            } else if (c == '.' && maxDecimals > 0 && !dot && length > 0) {
                                                dot = true; append(c)
                                            }
                                        }
                                    }
                                    val limited = cleaned.take(12)
                                    if (limited != amountText) {
                                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                        amountText = limited
                                    }
                                },
                                textStyle = moneyStyle,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = if (maxDecimals == 0) KeyboardType.Number else KeyboardType.Decimal),
                                visualTransformation = remember(group.currency) { CurrencyAmountVisualTransformation(group.currency) },
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .focusRequester(amountFocus)
                                    .width(IntrinsicSize.Min)
                                    .widthIn(min = 72.dp)
                                    .semantics { contentDescription = "Amount in ${group.currency}" },
                                decorationBox = { inner ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (amountText.isEmpty()) Text("0", style = moneyStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)))
                                        inner()
                                    }
                                }
                            )
                        }
                        Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXS))
                        Text(
                            text = if (totalAmount > 0) com.opensplit.util.CurrencyFormatter.format(totalAmount, group.currency) else "Enter total amount",
                            fontFamily = if (totalAmount > 0) com.opensplit.ui.theme.MoneyFontFamily else null,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Description field (always accessible)
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    placeholder = { Text("e.g. Dinner, Groceries, Flight") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(descriptionFocusRequester)
                )

                Column(verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD)) {
                // Category Selection (filter sentinel "All" excluded by default)
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)) {
                        Text(
                            text = "Category",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (categoryFromAi && !categoryTouched) AiBadge(label = "AI suggested · $aiSource")
                    }
                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXS))
                    CategoryChipRow(
                        selectedCategory = category,
                        onCategorySelected = { category = it; categoryTouched = true; categoryFromAi = false }
                    )
                }

                // Paid By Selection (single payer, or split across multiple payers)
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = multiplePayers,
                                role = Role.Switch,
                                onValueChange = { multiplePayers = it }
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Paid by",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text("Multiple", style = MaterialTheme.typography.bodySmall)
                        Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceXS))
                        com.opensplit.ui.components.AppSwitch(checked = multiplePayers, onCheckedChange = null)
                    }
                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXS))
                    if (!multiplePayers) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM),
                            verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceXS),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            members.forEach { user ->
                                val isSelected = paidBy == user.uid
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { paidBy = user.uid },
                                    label = { Text(user.displayName) },
                                    leadingIcon = {
                                        if (isSelected) {
                                            SymbolIcon(OpenSplitIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceXS)) {
                            members.forEach { user ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(user.displayName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    OutlinedTextField(
                                        value = payerAmounts[user.uid] ?: "",
                                        onValueChange = { payerAmounts[user.uid] = it },
                                        placeholder = { Text("0.00") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.width(120.dp)
                                    )
                                }
                            }
                            val paidSum = payerMap?.values?.sum() ?: 0.0
                            Text(
                                text = com.opensplit.ui.theme.monoText {
                                    append("Payers total: ")
                                    appendMono(com.opensplit.util.CurrencyFormatter.format(paidSum, group.currency))
                                    append(" of ")
                                    appendMono(com.opensplit.util.CurrencyFormatter.format(totalAmount, group.currency))
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (payersValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                // Split Between (participant selection)
                Column {
                    Text(
                        text = "Split between",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXS))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM),
                        verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceXS),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        members.forEach { user ->
                            val isSelected = selectedParticipants.contains(user.uid)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    if (isSelected) selectedParticipants.remove(user.uid)
                                    else selectedParticipants.add(user.uid)
                                },
                                label = { Text(user.displayName) },
                                leadingIcon = {
                                    if (isSelected) {
                                        SymbolIcon(OpenSplitIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                }
                            )
                        }
                        // Invited but not yet in the group — shown so it's clear who's been invited,
                        // but not selectable since they have no uid to attach a split to until they accept.
                        data.pendingInvites.forEach { invite ->
                            FilterChip(
                                selected = false,
                                onClick = { },
                                enabled = false,
                                label = { Text(invite.email.substringBefore('@')) },
                                leadingIcon = {
                                    SymbolIcon(OpenSplitIcons.Pending, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                        AssistChip(
                            onClick = { showInvitePersonDialog = true },
                            label = { Text("Invite") },
                            leadingIcon = {
                                SymbolIcon(OpenSplitIcons.AddMember, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                    if (data.pendingInvites.isNotEmpty()) {
                        Text(
                            text = "Pending: joins the split automatically once they accept the invite.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (selectedParticipants.isEmpty()) {
                        Text(
                            text = "Select at least one person",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                // Split Mode Tabs / Chips (Always visible)
                Column {
                    Text(
                        text = "Split Mode",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXS))
                    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                    androidx.compose.foundation.layout.FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM),
                        verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceXS)
                    ) {
                        splitTypes.forEachIndexed { index, title ->
                            FilterChip(
                                selected = selectedSplitIndex == index,
                                onClick = {
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    selectedSplitIndex = index
                                },
                                label = { Text(title) },
                                leadingIcon = {
                                    val icon = when (index) {
                                        0 -> OpenSplitIcons.SplitEqual
                                        1 -> OpenSplitIcons.SplitExact
                                        2 -> OpenSplitIcons.SplitPercent
                                        3 -> OpenSplitIcons.SplitShares
                                        4 -> OpenSplitIcons.SplitItemized
                                        else -> null
                                    }
                                    icon?.let { SymbolIcon(it, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                }
                            )
                        }
                    }
                }

                // Split Input Breakdown depending on selected type
                when (selectedSplitIndex) {
                    0 -> { // Equally
                        if (totalAmount > 0) {
                            val perPerson = totalAmount / maxOf(1, participantMembers.size)
                            Text(
                                text = com.opensplit.ui.theme.monoText {
                                    append("Split equally: ")
                                    appendMono(com.opensplit.util.CurrencyFormatter.format(perPerson, group.currency))
                                    append(" / person")
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        } else {
                            Text(
                                text = "Will be split equally among ${participantMembers.size} member${if (participantMembers.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    1 -> { // Exact
                        Column(verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceXS)) {
                            participantMembers.forEach { m ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(m.displayName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    OutlinedTextField(
                                        value = exactAmounts[m.uid] ?: "",
                                        onValueChange = { exactAmounts[m.uid] = it },
                                        placeholder = { Text("0.00") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.width(120.dp)
                                    )
                                }
                            }
                        }
                    }
                    2 -> { // Percentage
                        Column(verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceXS)) {
                            participantMembers.forEach { m ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(m.displayName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    OutlinedTextField(
                                        value = percentages[m.uid] ?: "",
                                        onValueChange = { percentages[m.uid] = it },
                                        placeholder = { Text("0") },
                                        trailingIcon = { Text("%") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.width(120.dp)
                                    )
                                }
                            }
                        }
                    }
                    3 -> { // Shares
                        Column(verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceXS)) {
                            participantMembers.forEach { m ->
                                val currentShares = shares[m.uid] ?: 1
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(m.displayName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedButton(shapes = com.opensplit.ui.theme.appButtonShapes(), 
                                            onClick = {
                                                if (currentShares > 1) {
                                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                    shares[m.uid] = currentShares - 1
                                                }
                                            },
                                            contentPadding = PaddingValues(0.dp),
                                            modifier = Modifier.size(48.dp)
                                        ) { Text("-", style = MaterialTheme.typography.titleMedium) }
                                        Text(
                                            text = "$currentShares share(s)",
                                            modifier = Modifier.padding(horizontal = OpenSplitTokens.SpaceSM),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        OutlinedButton(shapes = com.opensplit.ui.theme.appButtonShapes(), 
                                            onClick = {
                                                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                shares[m.uid] = currentShares + 1
                                            },
                                            contentPadding = PaddingValues(0.dp),
                                            modifier = Modifier.size(48.dp)
                                        ) { Text("+", style = MaterialTheme.typography.titleMedium) }
                                    }
                                }
                            }
                        }
                    }
                    4 -> { // Itemized
                        Column(verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)) {
                            OutlinedButton(shapes = com.opensplit.ui.theme.appButtonShapes(), 
                                onClick = { showReceiptSource = true },
                                enabled = !isScanning && aiUnlocked,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isScanning) {
                                    AppLoadingIndicator(size = 24.dp)
                                    Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceSM))
                                    Text("Scanning receipt...")
                                } else {
                                    SymbolIcon(OpenSplitIcons.Camera, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceSM))
                                    Text("Scan receipt (AI)")
                                }
                            }
                            Text("Add Items", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)
                            ) {
                                OutlinedTextField(
                                    value = itemizedName,
                                    onValueChange = { itemizedName = it },
                                    label = { Text("Item Name") },
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = itemizedPrice,
                                    onValueChange = { itemizedPrice = it },
                                    label = { Text("Price") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.width(100.dp)
                                )
                            }
                            Text("Assign to:", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceXS)) {
                                participantMembers.forEach { m ->
                                    val isSelected = selectedUidsForItem.contains(m.uid)
                                    FilterChip(
                                        selected = isSelected,
                                        modifier = Modifier.semantics { contentDescription = "Assign item to ${m.displayName}" },
                                        onClick = {
                                            if (isSelected) selectedUidsForItem.remove(m.uid) else selectedUidsForItem.add(m.uid)
                                        },
                                        label = { Text(m.displayName) }
                                    )
                                }
                            }
                            Button(shapes = com.opensplit.ui.theme.appButtonShapes(), 
                                onClick = {
                                    val p = itemizedPrice.toDoubleOrNull()
                                    if (itemizedName.isNotBlank() && p != null && p > 0 && selectedUidsForItem.isNotEmpty()) {
                                        itemizedList.add(
                                            ExpenseItem(
                                                id = java.util.UUID.randomUUID().toString(),
                                                name = itemizedName.trim(),
                                                price = p,
                                                assignedUids = selectedUidsForItem.toList()
                                            )
                                        )
                                        itemizedName = ""
                                        itemizedPrice = ""
                                        selectedUidsForItem.clear()
                                    }
                                },
                                enabled = itemizedName.isNotBlank() && (itemizedPrice.toDoubleOrNull() ?: 0.0) > 0 && selectedUidsForItem.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Add Item to List")
                            }

                            if (itemizedList.isNotEmpty()) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = OpenSplitTokens.SpaceXS))
                                itemizedList.forEachIndexed { idx, item ->
                                    val isEditingItem = expandedItemId == item.id
                                    val assignedNames = if (item.assignedUids.isEmpty()) {
                                        "Unassigned"
                                    } else {
                                        item.assignedUids.joinToString(", ") { uid ->
                                            members.firstOrNull { it.uid == uid }?.displayName?.ifBlank { null } ?: "Member"
                                        }
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(MaterialTheme.shapes.small)
                                            .clickable { expandedItemId = if (isEditingItem) null else item.id }
                                            .padding(vertical = 4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    assignedNames,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (item.assignedUids.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = com.opensplit.util.CurrencyFormatter.format(item.price, group.currency),
                                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = com.opensplit.ui.theme.MoneyFontFamily),
                                                fontWeight = FontWeight.Bold
                                            )
                                            IconButton(
                                                shapes = com.opensplit.ui.theme.appIconButtonShapes(),
                                                onClick = { itemizedList.removeAt(idx) }
                                            ) {
                                                SymbolIcon(OpenSplitIcons.Close, contentDescription = "Remove item", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        if (isEditingItem) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceXS),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(top = 4.dp)
                                            ) {
                                                participantMembers.forEach { m ->
                                                    val selected = item.assignedUids.contains(m.uid)
                                                    FilterChip(
                                                        selected = selected,
                                                        onClick = {
                                                            val updated = if (selected) item.assignedUids - m.uid else item.assignedUids + m.uid
                                                            itemizedList[idx] = item.copy(assignedUids = updated)
                                                        },
                                                        label = { Text(m.displayName) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                val itemsSubtotal = remember(itemizedList.toList()) { itemizedList.sumOf { it.price } }
                                val effectiveTaxAmount = scannedTaxAmount ?: (itemsSubtotal * itemizedTaxPercent / 100.0)
                                val effectiveTipAmount = scannedTipAmount ?: (itemsSubtotal * itemizedTipPercent / 100.0)
                                val calculatedTotalWithTaxTip = itemsSubtotal + effectiveTaxAmount + effectiveTipAmount + fees

                                fun updateTotal(tax: Double = effectiveTaxAmount, tip: Double = effectiveTipAmount) {
                                    val handling = handlingFee.toDoubleOrNull() ?: 0.0
                                    val delivery = deliveryCharge.toDoubleOrNull() ?: 0.0
                                    amountText = "%.2f".format(java.util.Locale.US, itemsSubtotal + tax + tip + handling + delivery)
                                }

                                val summaryRows = buildList {
                                    add(
                                        com.opensplit.ui.components.SummaryLineItem(
                                            label = "Items Subtotal",
                                            value = com.opensplit.util.CurrencyFormatter.format(itemsSubtotal, group.currency)
                                        )
                                    )
                                    if (effectiveTaxAmount > 0.005) {
                                        add(
                                            com.opensplit.ui.components.SummaryLineItem(
                                                label = "Tax",
                                                value = com.opensplit.util.CurrencyFormatter.format(effectiveTaxAmount, group.currency)
                                            )
                                        )
                                    }
                                    if (effectiveTipAmount > 0.005) {
                                        add(
                                            com.opensplit.ui.components.SummaryLineItem(
                                                label = "Tip",
                                                value = com.opensplit.util.CurrencyFormatter.format(effectiveTipAmount, group.currency)
                                            )
                                        )
                                    }
                                }

                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(OpenSplitTokens.SpaceMD),
                                        verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)
                                    ) {
                                        com.opensplit.ui.components.ExpressiveSummaryList(
                                            rows = summaryRows,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                        )

                                        ExpenseChargeField("Handling fee", handlingFee) { value ->
                                            handlingFee = value
                                            updateTotal()
                                        }
                                        ExpenseChargeField("Delivery charge", deliveryCharge) { value ->
                                            deliveryCharge = value
                                            updateTotal()
                                        }

                                        // Proportional Tax Selection
                                        Column {
                                            Text("Proportional Tax", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(Modifier.height(4.dp))
                                            ExpenseChargeField("Tax rate (%)", taxRateInput) { value ->
                                                taxRateInput = value
                                                scannedTaxAmount = null
                                                val charge = itemsSubtotal * (value.toDoubleOrNull() ?: 0.0) / 100.0
                                                updateTotal(tax = charge)
                                            }
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceXS),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                listOf(0.0, 5.0, 8.25, 12.0, 18.0).forEach { pct ->
                                                    FilterChip(
                                                        selected = scannedTaxAmount == null && itemizedTaxPercent == pct,
                                                        onClick = {
                                                            scannedTaxAmount = null
                                                            taxRateInput = pct.toString()
                                                            val nextTax = itemsSubtotal * pct / 100.0
                                                            val nextTip = scannedTipAmount ?: (itemsSubtotal * itemizedTipPercent / 100.0)
                                                            updateTotal(nextTax, nextTip)
                                                        },
                                                        label = {
                                                            Text(
                                                                if (pct == 0.0) "None" else "${pct}%",
                                                                fontFamily = if (pct == 0.0) null else com.opensplit.ui.theme.MoneyFontFamily
                                                            )
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        // Proportional Tip Selection + Expressive Rotary Dial
                                        Column {
                                            Text("Proportional Tip", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(Modifier.height(4.dp))
                                            ExpenseChargeField("Tip rate (%)", tipRateInput) { value ->
                                                tipRateInput = value
                                                scannedTipAmount = null
                                                val charge = itemsSubtotal * (value.toDoubleOrNull() ?: 0.0) / 100.0
                                                updateTotal(tip = charge)
                                            }
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceXS),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                listOf(0.0, 10.0, 15.0, 18.0, 20.0).forEach { pct ->
                                                    FilterChip(
                                                        selected = scannedTipAmount == null && itemizedTipPercent == pct,
                                                        onClick = {
                                                            scannedTipAmount = null
                                                            tipRateInput = pct.toString()
                                                            val nextTax = scannedTaxAmount ?: (itemsSubtotal * itemizedTaxPercent / 100.0)
                                                            val nextTip = itemsSubtotal * pct / 100.0
                                                            updateTotal(nextTax, nextTip)
                                                        },
                                                        label = {
                                                            Text(
                                                                if (pct == 0.0) "None" else "${pct.toInt()}%",
                                                                fontFamily = if (pct == 0.0) null else com.opensplit.ui.theme.MoneyFontFamily
                                                            )
                                                        }
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(OpenSplitTokens.SpaceSM))
                                            com.opensplit.ui.components.ExpressiveRotaryDial(
                                                label = "Fine-tune tip",
                                                value = kotlin.math.round(itemizedTipPercent).toInt().coerceIn(0, 30),
                                                onValueChange = { pctInt ->
                                                    scannedTipAmount = null
                                                    tipRateInput = pctInt.toString()
                                                    val nextTax = scannedTaxAmount ?: (itemsSubtotal * itemizedTaxPercent / 100.0)
                                                    val nextTip = itemsSubtotal * pctInt / 100.0
                                                    updateTotal(nextTax, nextTip)
                                                },
                                                range = 0..30,
                                                step = 1,
                                                majorEvery = 5,
                                                formatValue = { "$it%" },
                                                supportingText = if (scannedTipAmount != null) {
                                                    "Using scanned tip ${com.opensplit.util.CurrencyFormatter.format(scannedTipAmount ?: 0.0, group.currency)}"
                                                } else null
                                            )
                                        }

                                        HorizontalDivider()

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text("Total including charges", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(
                                                    text = com.opensplit.util.CurrencyFormatter.format(calculatedTotalWithTaxTip, group.currency),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontFamily = com.opensplit.ui.theme.MoneyFontFamily,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            if (kotlin.math.abs(totalAmount - calculatedTotalWithTaxTip) > 0.01) {
                                                OutlinedButton(
                                                    shapes = com.opensplit.ui.theme.appButtonShapes(),
                                                    onClick = {
                                                        amountText = "%.2f".format(java.util.Locale.US, calculatedTotalWithTaxTip)
                                                    }
                                                ) {
                                                    Text("Apply to Total")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // More options (Date, Time, Notes, Receipt, Repeat) collapsed by default for progressive disclosure
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showMoreOptions = !showMoreOptions }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Date, notes, receipt & repeat",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val summary = buildList {
                                    add(
                                        java.text.SimpleDateFormat("MMM d", LocalConfiguration.current.locales[0])
                                            .format(java.util.Date(selectedDateMillis))
                                    )
                                    if (notes.isNotBlank()) add("Notes added")
                                    if (pickedReceiptName != null || existingReceiptUrl != null) add("Receipt attached")
                                    if (recurrenceFreq != RecurrenceFrequency.NONE) add(com.opensplit.domain.logic.RecurrenceScheduler.label(recurrenceFreq))
                                }.joinToString(" · ")
                                Text(
                                    text = summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            SymbolIcon(
                                symbol = if (showMoreOptions) OpenSplitIcons.ArrowUpward else OpenSplitIcons.ArrowDownward,
                                contentDescription = if (showMoreOptions) "Hide extra options" else "Show extra options"
                            )
                        }
                        if (showMoreOptions) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)
                                ) {
                                    Text("Date", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.weight(1f))
                                    OutlinedButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = { showDatePicker = true }) {
                                        Text(
                                            java.text.SimpleDateFormat("MMM d, yyyy", LocalConfiguration.current.locales[0])
                                                .format(java.util.Date(selectedDateMillis))
                                        )
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(androidx.compose.ui.res.stringResource(com.opensplit.R.string.expense_time),
                                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    val timeLabel = androidx.compose.ui.res.stringResource(com.opensplit.R.string.change_expense_time)
                                    OutlinedButton(shapes = com.opensplit.ui.theme.appButtonShapes(),
                                        modifier = Modifier.semantics { contentDescription = timeLabel },
                                        onClick = { showTimePicker = true }) {
                                        Text(android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(selectedDateMillis)))
                                    }
                                }
                                if (isNotesEditing) {
                                    OutlinedTextField(
                                        value = notes,
                                        onValueChange = { notes = it },
                                        label = { Text("Notes") },
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.Sentences,
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(onDone = { isNotesEditing = false }),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(notesFocusRequester)
                                    )
                                    LaunchedEffect(Unit) { notesFocusRequester.requestFocus() }
                                } else {
                                    OutlinedButton(shapes = com.opensplit.ui.theme.appButtonShapes(),
                                        onClick = { isNotesEditing = true },
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = OpenSplitTokens.SpaceMD, vertical = OpenSplitTokens.SpaceMD)
                                    ) {
                                        SymbolIcon(OpenSplitIcons.Notes, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceSM))
                                        Text(
                                            text = notes.ifBlank { "Add notes (optional)" },
                                            modifier = Modifier.weight(1f),
                                            textAlign = TextAlign.Start,
                                            color = if (notes.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current
                                        )
                                    }
                                }

                                Column {
                                    Text("Receipt", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXS))
                                    val attachedName = pickedReceiptName ?: existingReceiptUrl?.substringAfterLast('/')
                                    if (attachedName != null) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            SymbolIcon(
                                                if (attachedName.endsWith(".pdf", ignoreCase = true)) OpenSplitIcons.Pdf else OpenSplitIcons.AttachFile,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceSM))
                                            Text(
                                                text = attachedName,
                                                modifier = Modifier.weight(1f),
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1
                                            )
                                            IconButton(shapes = com.opensplit.ui.theme.appIconButtonShapes(), onClick = {
                                                isScanning = false
                                                pickedReceiptUri = null
                                                pickedReceiptName = null
                                                existingReceiptUrl = null
                                            }) {
                                                SymbolIcon(OpenSplitIcons.Close, contentDescription = "Remove receipt")
                                            }
                                        }
                                    } else {
                                        OutlinedButton(shapes = com.opensplit.ui.theme.appButtonShapes(),
                                            onClick = { android.util.Log.i("ReceiptScan", "launch document picker (inline)"); documentPicker.launch(ReceiptDocuments.PICKER_MIME_TYPES) },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            SymbolIcon(OpenSplitIcons.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceSM))
                                            Text("Attach receipt (photo, PDF or document)")
                                        }
                                    }
                                }

                                Column {
                                    Text("Repeat", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXS))
                                    com.opensplit.ui.components.ChoiceToggleRow(
                                        options = RecurrenceFrequency.entries.map { com.opensplit.domain.logic.RecurrenceScheduler.label(it) },
                                        selectedIndex = recurrenceFreq.ordinal,
                                        onSelect = { recurrenceFreq = RecurrenceFrequency.entries[it] }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceSM))

                // Save Expense Button with Duplicate Prevention
                Button(shapes = com.opensplit.ui.theme.appButtonShapes(), 
                    onClick = {
                        if (isSaving) return@Button
                        val evaluated = splitResult
                        if (description.isNotBlank() && totalAmount > 0 && evaluated != null && payersValid) {
                            isSaving = true
                            busy.show(if (isEditing) "Updating expense…" else "Saving expense…")
                            val (sType, splitsList) = evaluated
                            val effectivePaidBy = if (multiplePayers) (payerMap?.keys?.firstOrNull() ?: paidBy) else paidBy
                            val subtotalForSave = itemizedList.sumOf { it.price }
                            val taxToSave = if (sType == SplitType.ITEMIZED) {
                                (scannedTaxAmount ?: (subtotalForSave * itemizedTaxPercent / 100.0)).takeIf { it > 0.005 }
                            } else null
                            val tipToSave = if (sType == SplitType.ITEMIZED) {
                                (scannedTipAmount ?: (subtotalForSave * itemizedTipPercent / 100.0)).takeIf { it > 0.005 }
                            } else null
                            val builtExpense = (editingExpense ?: Expense(groupId = group.id, createdBy = currentUid.ifBlank { effectivePaidBy })).copy(
                                groupId = group.id,
                                description = description.trim(),
                                amount = totalAmount,
                                paidBy = effectivePaidBy,
                                multiPayer = if (multiplePayers) payerMap else null,
                                category = if (category.equals("All", ignoreCase = true)) "Other" else category,
                                currency = group.currency,
                                splitType = sType,
                                splits = splitsList,
                                items = if (sType == SplitType.ITEMIZED) itemizedList.toList() else null,
                                handlingFee = handlingFee.toDoubleOrNull()?.takeIf { sType == SplitType.ITEMIZED && it > 0 },
                                deliveryCharge = deliveryCharge.toDoubleOrNull()?.takeIf { sType == SplitType.ITEMIZED && it > 0 },
                                taxAmount = taxToSave,
                                tipAmount = tipToSave,
                                notes = notes.trim().ifBlank { null },
                                receiptImageUrl = existingReceiptUrl,
                                receiptName = pickedReceiptName
                                    ?: if (existingReceiptUrl != null) editingExpense?.receiptName else null,
                                receiptMimeType = pickedReceiptUri
                                    ?.let { ReceiptDocuments.mimeType(context, it, pickedReceiptName) }
                                    ?: if (existingReceiptUrl != null) editingExpense?.receiptMimeType else null,
                                date = Timestamp(java.util.Date(selectedDateMillis)),
                                recurrence = if (recurrenceFreq != RecurrenceFrequency.NONE) {
                                    val existing = editingExpense?.recurrence
                                    if (existing != null && existing.frequency == recurrenceFreq) existing
                                    else RecurrenceRule(recurrenceFreq, nextRecurrence(selectedDateMillis, recurrenceFreq))
                                } else null
                            )

                            val onDone: () -> Unit = {
                                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
                                isSaving = false
                                busy.hide()
                                onSaved()
                                onNavigateBack()
                                // After the sheet is gone, so the host underneath is visible.
                                snackbar.showMessage(if (isEditing) "Expense updated" else "Expense saved")
                            }
                            val onError: (String) -> Unit = { msg ->
                                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Reject)
                                isSaving = false
                                busy.hide()
                                saveError = msg
                            }
                            if (isEditing) viewModel.updateExpense(builtExpense, pickedReceiptUri, onDone, onError)
                            else viewModel.addExpense(builtExpense, pickedReceiptUri, onDone, onError)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = androidx.compose.material3.ButtonDefaults.MediumContainerHeight),
                    // Stays in the primary colour while saving so the spinner reads clearly; the click guard above prevents double saves.
                    enabled = isFormValid || isSaving
                ) {
                    if (isSaving) {
                        AppLoadingIndicator(size = 24.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceSM))
                        Text(if (isEditing) "Updating…" else "Saving…", fontWeight = FontWeight.Bold)
                    } else {
                        Text(if (isEditing) "Update Expense" else "Save Expense", fontWeight = FontWeight.Bold)
                    }
                }
                saveError?.let { err ->
                    val offlineQueued = err.contains("UNAVAILABLE", ignoreCase = true)
                    val friendly = when {
                        err.contains("PERMISSION_DENIED", ignoreCase = true) -> "You don't have permission to save to this group."
                        offlineQueued -> "Queued offline — this expense will sync when connected."
                        err.contains("NOT_FOUND", ignoreCase = true) -> "Group or expense was not found."
                        else -> "Couldn't save: ${err.substringAfter(": ").take(100).ifEmpty { err.take(100) }}"
                    }
                    Text(
                        text = friendly,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (offlineQueued) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = OpenSplitTokens.SpaceSM)
                    )
                }
                } // end Category..Split-mode/Save Column
                } // end else (Manual Entry tab)

                if (showTimePicker) {
                    val local = java.util.Calendar.getInstance().apply { timeInMillis = selectedDateMillis }
                    val time = rememberTimePickerState(local.get(java.util.Calendar.HOUR_OF_DAY),
                        local.get(java.util.Calendar.MINUTE), android.text.format.DateFormat.is24HourFormat(context))
                    var dial by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
                    AlertDialog(
                        onDismissRequest = { showTimePicker = false },
                        title = { Text(androidx.compose.ui.res.stringResource(com.opensplit.R.string.expense_time)) },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (dial) TimePicker(time, layoutType = TimePickerLayoutType.Vertical) else TimeInput(time)
                                TextButton(onClick = { dial = !dial }) {
                                    Text(androidx.compose.ui.res.stringResource(if (dial) com.opensplit.R.string.type_time else com.opensplit.R.string.use_clock))
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = {
                            local.set(java.util.Calendar.HOUR_OF_DAY, time.hour)
                            local.set(java.util.Calendar.MINUTE, time.minute)
                            selectedDateMillis = local.timeInMillis
                            showTimePicker = false
                        }) { Text(androidx.compose.ui.res.stringResource(android.R.string.ok)) } },
                        dismissButton = { TextButton(onClick = { showTimePicker = false }) {
                            Text(androidx.compose.ui.res.stringResource(android.R.string.cancel))
                        } }
                    )
                }
                if (showDatePicker) {
                    val local = java.util.Calendar.getInstance().apply { timeInMillis = selectedDateMillis }
                    val utcDate = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                        clear()
                        set(local.get(java.util.Calendar.YEAR), local.get(java.util.Calendar.MONTH), local.get(java.util.Calendar.DAY_OF_MONTH))
                    }
                    val dateState = rememberDatePickerState(initialSelectedDateMillis = utcDate.timeInMillis)
                    DatePickerDialog(
                        onDismissRequest = { showDatePicker = false },
                        confirmButton = {
                            TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = {
                                dateState.selectedDateMillis?.let {
                                    utcDate.timeInMillis = it
                                    local.set(utcDate.get(java.util.Calendar.YEAR), utcDate.get(java.util.Calendar.MONTH), utcDate.get(java.util.Calendar.DAY_OF_MONTH))
                                    selectedDateMillis = local.timeInMillis
                                }
                                showDatePicker = false
                            }) { Text("OK") }
                        },
                        dismissButton = {
                            TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = { showDatePicker = false }) { Text("Cancel") }
                        }
                    ) {
                        DatePicker(state = dateState)
                    }
                }

                if (showInvitePersonDialog) {
                    val links by viewModel.inviteLinks.collectAsStateWithLifecycle()
                    com.opensplit.ui.components.GroupInviteSheet(
                        groupId = group.id,
                        groupName = group.name,
                        inviteLink = links?.firstOrNull { it.status() == InviteLinkStatus.ACTIVE },
                        onDismiss = { showInvitePersonDialog = false },
                        onSubmitEmail = { email ->
                            viewModel.addMemberByEmail(email)
                            snackbar.showMessage("Invite sent — they'll appear as pending")
                        },
                        onGenerateLink = if (links != null) { { expires, maxUses ->
                            viewModel.createInviteLink(expires, maxUses) { ok ->
                                snackbar.showMessage(if (ok) "Invite link ready" else "Couldn't create link")
                            }
                        } } else null
                    )
                }
            }
        } } }
    }
}

private val chargePattern = Regex("""[0-9]{0,12}(?:\.[0-9]{0,2})?""")

@Composable
private fun ExpenseChargeField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (chargePattern.matches(it)) onChange(it) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth()
    )
}

private fun <T> draftListSaver() = Saver<SnapshotStateList<T>, ArrayList<T>>(
    save = { ArrayList(it) },
    restore = { it.toMutableStateList() }
)

private fun <T> draftMapSaver() = Saver<SnapshotStateMap<String, T>, HashMap<String, T>>(
    save = { HashMap(it) },
    restore = { mutableStateMapOf<String, T>().apply { putAll(it) } }
)

/** Next occurrence timestamp for a recurring expense, one period after [fromMillis]. */
private fun nextRecurrence(fromMillis: Long, frequency: RecurrenceFrequency): com.google.firebase.Timestamp =
    com.opensplit.domain.logic.RecurrenceScheduler.next(com.google.firebase.Timestamp(fromMillis / 1000, 0), frequency)

/** Groups the integer digits of a raw amount string using the currency's thousands grouping (e.g. lakh/crore for INR). */
private fun groupIntegerDigits(digits: String, currencyCode: String): String {
    if (digits.isEmpty()) return ""
    val value = digits.toLongOrNull() ?: return digits
    val grouping = if (currencyCode.equals("INR", ignoreCase = true)) "#,##,##0" else "#,##0"
    val formatter = java.text.DecimalFormat(grouping, java.text.DecimalFormatSymbols(java.util.Locale.US))
    return formatter.format(value)
}

/**
 * Live-formats a raw amount string (digits + optional single dot) with thousands separators
 * on the integer part while leaving the decimal part untouched, mapping cursor offsets correctly.
 */
private class CurrencyAmountVisualTransformation(private val currencyCode: String) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) return TransformedText(text, OffsetMapping.Identity)

        val dotIndex = raw.indexOf('.')
        val intPart = if (dotIndex >= 0) raw.substring(0, dotIndex) else raw
        val fracPart = if (dotIndex >= 0) raw.substring(dotIndex) else ""

        val grouped = groupIntegerDigits(intPart, currencyCode)
        val transformed = grouped + fracPart

        // digitEndPositions[k] = index in `grouped` right after the k-th digit of intPart.
        val digitEndPositions = IntArray(intPart.length + 1)
        var digitsSeen = 0
        for (i in grouped.indices) {
            if (grouped[i].isDigit()) {
                digitsSeen++
                digitEndPositions[digitsSeen] = i + 1
            }
        }

        val offsetMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                return if (offset <= intPart.length) {
                    digitEndPositions[offset]
                } else {
                    grouped.length + (offset - intPart.length)
                }
            }

            override fun transformedToOriginal(offset: Int): Int {
                return if (offset <= grouped.length) {
                    var count = 0
                    for (i in 0 until offset) if (i < grouped.length && grouped[i].isDigit()) count++
                    count
                } else {
                    intPart.length + (offset - grouped.length)
                }
            }
        }

        return TransformedText(AnnotatedString(transformed), offsetMapping)
    }
}

@Composable
private fun VoiceVisualizerIconButton(
    isListening: Boolean,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val containerIdle = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
    val containerActive = MaterialTheme.colorScheme.primaryContainer

    val reduceMotion = com.opensplit.ui.theme.LocalReduceMotion.current
    val phase: Float
    val pulseScale: Float
    if (isListening && !reduceMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "voice_visualizer")
        val phaseRaw by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase"
        )
        val pulseScaleRaw by infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 1.07f,
            animationSpec = infiniteRepeatable(
                animation = tween(500, easing = com.opensplit.ui.theme.OpenSplitMotion.EmphasizedEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_scale"
        )
        phase = phaseRaw
        pulseScale = pulseScaleRaw
    } else {
        phase = 0f
        pulseScale = 1f
    }

    val animatedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 10f),
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap()
        else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "rms"
    )

    val normalizedRms = (animatedRms / 10f).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .size(52.dp)
            .semantics {
                this.role = Role.Button
                this.contentDescription = if (isListening) "Stop voice input" else "Voice input"
            }
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = {
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = size.center
            val baseRadius = 21.dp.toPx()
            val coreRadius = if (isListening) baseRadius * pulseScale else baseRadius

            if (isListening) {
                // Outer acoustic wave ripple 1
                val r1 = coreRadius + (3.dp.toPx() + 6.dp.toPx() * normalizedRms) *
                    (0.7f + 0.3f * kotlin.math.sin(phase))
                drawCircle(
                    color = primaryColor.copy(alpha = (0.28f + 0.32f * normalizedRms) * 0.75f),
                    radius = r1,
                    center = center,
                    style = Stroke(width = 1.8.dp.toPx())
                )

                // Outer acoustic wave ripple 2
                val r2 = coreRadius + (6.dp.toPx() + 11.dp.toPx() * normalizedRms) *
                    (0.6f + 0.4f * kotlin.math.sin(phase + 1.6f))
                drawCircle(
                    color = tertiaryColor.copy(alpha = (0.16f + 0.24f * normalizedRms) * 0.65f),
                    radius = r2,
                    center = center,
                    style = Stroke(width = 1.4.dp.toPx())
                )
            }

            // Core Button Background
            drawCircle(
                color = if (isListening) containerActive else containerIdle,
                radius = coreRadius,
                center = center
            )

            // Core Border
            drawCircle(
                color = if (isListening) primaryColor else primaryColor.copy(alpha = 0.35f),
                radius = coreRadius,
                center = center,
                style = Stroke(width = if (isListening) 1.8.dp.toPx() else 1.2.dp.toPx())
            )

            if (isListening) {
                // Audio Equalizer in the center
                val barCount = 4
                val barWidth = 3.2.dp.toPx()
                val barSpacing = 2.6.dp.toPx()
                val totalEqualizerWidth = barCount * barWidth + (barCount - 1) * barSpacing
                val startX = center.x - totalEqualizerWidth / 2f
                val minHeight = 4.dp.toPx()
                val maxHeight = 20.dp.toPx()

                for (i in 0 until barCount) {
                    val wave = kotlin.math.sin(phase * 1.6f + i * 1.1f) * 0.5f + 0.5f
                    val barActivity = (0.22f * wave + 0.78f * normalizedRms * (0.6f + 0.4f * wave)).coerceIn(0.08f, 1f)
                    val currentHeight = minHeight + (maxHeight - minHeight) * barActivity
                    val barX = startX + i * (barWidth + barSpacing)
                    val barY = center.y - currentHeight / 2f
                    val color = if (i % 2 == 0) primaryColor else tertiaryColor

                    drawRoundRect(
                        color = color,
                        topLeft = Offset(barX, barY),
                        size = Size(barWidth, currentHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }
            }
        }

        if (!isListening) {
            SymbolIcon(
                symbol = OpenSplitIcons.Mic,
                contentDescription = null,
                tint = primaryColor,
                filled = true,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/** Picks the signed-in user adding the expense when present in [members], falling back to the first member. */
internal fun defaultPayerUidFor(
    members: List<com.opensplit.domain.model.User>,
    currentUid: String
): String = currentUid.takeIf { uid -> uid.isNotBlank() && members.any { it.uid == uid } }
    ?: members.firstOrNull()?.uid
    ?: ""

/** Resolves an AI/receipt payer name (including "I"/"me") to a member uid, or null if unmatched. */
internal fun resolvePayerUid(
    payerName: String,
    members: List<com.opensplit.domain.model.User>,
    defaultPayerUid: String
): String? {
    val trimmed = payerName.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.equals("me", ignoreCase = true) || trimmed.equals("i", ignoreCase = true)) {
        return defaultPayerUid.takeIf { it.isNotBlank() }
    }
    return members.firstOrNull {
        val mName = it.displayName.ifBlank { it.email }
        mName.equals(trimmed, ignoreCase = true) ||
            mName.contains(trimmed, ignoreCase = true) ||
            trimmed.contains(mName, ignoreCase = true)
    }?.uid
}
