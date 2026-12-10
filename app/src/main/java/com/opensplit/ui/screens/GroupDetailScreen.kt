package com.opensplit.ui.screens

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.opensplit.ui.components.FilterChip
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opensplit.ui.theme.Symbol
import com.opensplit.ui.components.SymbolIcon
import com.opensplit.ui.components.LocalSnackbarController

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opensplit.ui.components.*
import androidx.compose.animation.AnimatedContent
import com.opensplit.ui.theme.financialPositive
import com.opensplit.ui.theme.financialPositiveContainer
import com.opensplit.ui.theme.financialNegative
import com.opensplit.ui.theme.financialNeutral
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitMotion
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.domain.model.status
import com.opensplit.ui.viewmodel.GroupDetailViewModel
import com.opensplit.ui.viewmodel.ScreenState
import com.opensplit.util.monthToDateSpending
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GroupDetailScreen(
    viewModel: GroupDetailViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToAddExpense: () -> Unit,
    onNavigateToExpenseDetail: (String, String) -> Unit,
    onNavigateToSettleUp: (fromUid: String?, toUid: String?, amount: Double?, method: String?) -> Unit = { _, _, _, _ -> },
    onNavigateToEditExpense: (String, String) -> Unit = { _, _ -> },
    onOpenLink: ((kind: String, token: String) -> Unit)? = null,
    onOpenSplitupSync: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isGroupMuted by viewModel.isGroupMuted.collectAsStateWithLifecycle()
    // Keep this flow hot for the whole screen. Starting it only when the invite sheet opens
    // used to look like "no link" on the first frame and silently mint a duplicate link.
    val inviteLinksState by viewModel.inviteLinks.collectAsStateWithLifecycle()
    // Re-subscribe on entry (returning from Settle up / Add expense) and on every resume, so a
    // listener that went quiet in the background cannot leave a stale "owes you" banner up.
    LaunchedEffect(Unit) { viewModel.refresh() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val busy = com.opensplit.ui.components.LocalBusy.current
    var showAddMember by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showFilterSortSheet by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showAvatarPicker by remember { mutableStateOf(false) }
    var sortOrder by rememberSaveable { mutableStateOf(ExpenseSortOrder.DATE_NEWEST) }
    var filterPaidByYou by rememberSaveable { mutableStateOf(false) }
    var filterInvolvedYou by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("All") }
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    val tabTitles = listOf("Expenses", "Balances", "Members")

    val context = LocalContext.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val snackbar = LocalSnackbarController.current
    val hazeState = remember { HazeState() }
    val listState = rememberLazyListState()

    val isExpanded by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 10 }
    }

    val groupName = if (uiState is ScreenState.Success) (uiState as ScreenState.Success).data.group.name else "Group Details"
    val groupSubtitle = (uiState as? ScreenState.Success)?.data?.let { d ->
        "${d.members.size} ${if (d.members.size == 1) "member" else "members"} · ${d.group.currency}" +
            if (d.group.splitup != null) " · Synced with Splitup" else ""
    }
    // Title + subtitle beside the back button and actions on one row; tints once the list scrolls.
    val topBarScroll = TopAppBarDefaults.pinnedScrollBehavior()
    val toolbarScroll = FloatingToolbarDefaults.exitAlwaysScrollBehavior(
        exitDirection = FloatingToolbarExitDirection.Bottom
    )

    Scaffold(
        modifier = Modifier
            .nestedScroll(topBarScroll.nestedScrollConnection)
            .nestedScroll(toolbarScroll),
        topBar = {
            TopAppBar(
                modifier = Modifier.appHazeHeader(hazeState).semantics { traversalIndex = -1f },
                title = { Text(groupName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                subtitle = {
                    groupSubtitle?.let {
                        Text(
                            com.opensplit.ui.theme.monoText { appendNumericTokens(it) },
                            maxLines = 1
                        )
                    }
                },
                scrollBehavior = topBarScroll,
                navigationIcon = {
                    com.opensplit.ui.components.RoundBackButton(onClick = onNavigateBack)
                },
                actions = {
                    val actionsList = buildList {
                        if (selectedTab == 0) {
                            add(com.opensplit.ui.components.MenuAction(OpenSplitIcons.Filter, "Filter and sort") { showFilterSortSheet = true })
                            add(com.opensplit.ui.components.MenuAction(OpenSplitIcons.Export, "Export expenses") { showExportSheet = true })
                        }
                        add(com.opensplit.ui.components.MenuAction(OpenSplitIcons.More, "Group settings") { showSettings = true })
                    }
                    com.opensplit.ui.components.HeaderButtonGroup(actionsList)
                    Spacer(Modifier.width(8.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f)
                )
            )
        },
        floatingActionButtonPosition = FabPosition.End,
        floatingActionButton = {
            when (selectedTab) {
                0 -> {
                    ExtendedFloatingActionButton(
                        expanded = isExpanded,
                        onClick = onNavigateToAddExpense,
                        modifier = Modifier.semantics { contentDescription = "Add expense" },
                        icon = { SymbolIcon(OpenSplitIcons.AddExpense, contentDescription = null) },
                        text = { Text("Add expense") },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                2 -> {
                    ExtendedFloatingActionButton(
                        expanded = true,
                        onClick = { showAddMember = true },
                        modifier = Modifier.semantics { contentDescription = "Add member" },
                        icon = { SymbolIcon(OpenSplitIcons.Invite, contentDescription = null) },
                        text = { Text("Add member") },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                else -> {}
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
        ) {
            StateLayout(state = uiState) { data ->
                val currentUid = viewModel.currentUserId
                val filteredExpenses = data.expenses.filter { exp ->
                    val matchesQuery = exp.description.contains(searchQuery, ignoreCase = true) || exp.category.contains(searchQuery, ignoreCase = true)
                    val matchesCategory = selectedCategory == "All" || exp.category.equals(selectedCategory, ignoreCase = true)
                    val matchesPaidBy = !filterPaidByYou || exp.paidBy == currentUid
                    val matchesInvolved = !filterInvolvedYou || exp.splits.any { it.uid == currentUid } || exp.paidBy == currentUid
                    matchesQuery && matchesCategory && matchesPaidBy && matchesInvolved
                }.let { list ->
                    when (sortOrder) {
                        ExpenseSortOrder.DATE_NEWEST -> list.sortedByDescending { it.date.seconds }
                        ExpenseSortOrder.AMOUNT_HIGHEST -> list.sortedByDescending { it.amount }
                        ExpenseSortOrder.CATEGORY -> list.sortedBy { it.category }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .wrapContentWidth(Alignment.CenterHorizontally)
                        .widthIn(max = 900.dp)
                        .appHazeSource(hazeState)
                ) {
                    com.opensplit.ui.components.PillTabs(
                        selected = selectedTab,
                        labels = tabTitles.mapIndexed { index, title ->
                            if (index == 0 && data.expenses.isNotEmpty()) "$title · ${data.expenses.size}" else title
                        },
                        onSelect = { selectedTab = it },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )

                    // Expenses / Balances / Members are peer views — fade through between them.
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = { OpenSplitMotion.fadeThrough() },
                        label = "groupDetailTab"
                    ) { tab ->
                    when (tab) {
                        0 -> { // Expenses Tab
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = OpenSplitTokens.SpaceLG, vertical = OpenSplitTokens.SpaceMD)
                                ) {
                                    // Scrolls with the list so short landscape windows still show expenses.
                                    val expensesHeader: @Composable () -> Unit = { Column {
                                    // Spending Hero Card (M3 Expressive primaryContainer + ambient glow + DigitRoll).
                                    // Leads with the current month because that is the number people act on;
                                    // all-time stays as a quiet secondary line for context.
                                    val monthSpending = remember(data.expenses) { monthToDateSpending(data.expenses) }
                                    val allTimeSpending = remember(data.expenses) { data.expenses.sumOf { it.amount } }
                                    val monthName = remember(locale) { SimpleDateFormat("MMMM", locale).format(Date()) }
                                    val currencySymbol = remember(data.group.currency) { com.opensplit.util.CurrencyFormatter.getCurrencySymbol(data.group.currency) }

                                    val heroGlowColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f)
                                    // An empty group leads with its "No expenses yet" call to action instead of
                                    // a zeroed hero and an irrelevant Settle up button.
                                    if (data.expenses.isNotEmpty()) Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateContentSize()
                                            .padding(bottom = OpenSplitTokens.SpaceSM),
                                        shape = MaterialTheme.shapes.extraLarge,
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        ),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .drawBehind {
                                                    val r = 100.dp.toPx()
                                                    val c = Offset(size.width - 28.dp.toPx(), 20.dp.toPx())
                                                    drawCircle(
                                                        brush = Brush.radialGradient(
                                                            colors = listOf(heroGlowColor, Color.Transparent),
                                                            center = c,
                                                            radius = r
                                                        ),
                                                        radius = r,
                                                        center = c
                                                    )
                                                }
                                        ) {
                                            val settle: (String?) -> Unit = { method ->
                                                if (data.members.size > 1) {
                                                    val s = data.simplifiedSettlements.firstOrNull()
                                                    onNavigateToSettleUp(s?.fromUid, s?.toUid, s?.amount, method)
                                                } else {
                                                    snackbar.showMessage("Add another member to this group before settling up")
                                                }
                                            }
                                            val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                                            val heroAmountStyle = MaterialTheme.typography.headlineLarge.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = com.opensplit.ui.theme.MoneyFontFamily
                                            )
                                            val totalSummary: @Composable (Modifier) -> Unit = { colMod ->
                                                Column(
                                                    modifier = colMod,
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = "$monthName spending",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                                        maxLines = 1,
                                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                    )
                                                    val formattedMonth = "$currencySymbol${com.opensplit.util.CurrencyFormatter.format(monthSpending.currentTotal, showSymbol = false)}"
                                                    DigitRoll(
                                                        text = formattedMonth,
                                                        style = if (fontScale >= 1.3f) heroAmountStyle.copy(fontSize = (heroAmountStyle.fontSize.value * 0.85f).sp) else heroAmountStyle,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        contentDescription = "$monthName spending $formattedMonth"
                                                    )
                                                    if (data.expenses.isNotEmpty()) {
                                                        Spacer(modifier = Modifier.height(2.dp))
                                                        FlowRow(
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                                            itemVerticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            monthSpending.percentChange?.takeIf { it != 0 }?.let { pct ->
                                                                ExpressiveValuePill(
                                                                    valueText = if (abs(pct) > 999) "999%+" else "${abs(pct)}%",
                                                                    direction = if (pct > 0) ValueDirection.Up else ValueDirection.Down,
                                                                    suffix = "vs last month",
                                                                    accessibilityLabel = "${if (pct > 0) "Up" else "Down"} ${abs(pct)} percent versus the same days last month"
                                                                )
                                                            }
                                                            if (monthSpending.currentCount > 0) {
                                                                StatusBadge(
                                                                    label = "${monthSpending.currentCount} this month · ${data.group.currency}",
                                                                    containerColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f),
                                                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                                                )
                                                            }
                                                        }
                                                        if (allTimeSpending > 0) {
                                                            Spacer(modifier = Modifier.height(2.dp))
                                                            Text(
                                                                text = "All time $currencySymbol${com.opensplit.util.CurrencyFormatter.format(allTimeSpending, showSymbol = false)}",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                                                maxLines = 1,
                                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            val settleButton: @Composable () -> Unit = {
                                                // M3 Expressive split button: settle, or pick how you'll pay from the menu.
                                                ExpressiveSplitButton(
                                                    leadingText = "Settle up",
                                                    leadingIcon = OpenSplitIcons.Settle,
                                                    onPrimaryClick = { settle(null) },
                                                    options = listOf(
                                                        SplitOption("UPI", "Settle via UPI"),
                                                        SplitOption("CASH", "Settle in cash"),
                                                        SplitOption("BANK_TRANSFER", "Settle by bank transfer")
                                                    ),
                                                    onOptionSelected = { settle(it) },
                                                    trailingDescription = "Choose how to pay"
                                                )
                                            }
                                            BoxWithConstraints(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = OpenSplitTokens.SpaceLG, vertical = OpenSplitTokens.SpaceMD)
                                            ) {
                                                if (maxWidth < 310.dp || fontScale >= 1.4f) {
                                                    Column(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD)
                                                    ) {
                                                        totalSummary(Modifier.fillMaxWidth())
                                                        settleButton()
                                                    }
                                                } else {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        totalSummary(Modifier.weight(1f))
                                                        settleButton()
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Settle-up suggestion card: ExpressiveCard with UserAvatar, ValuePill & tonal Settle CTA.
                                    val me = viewModel.currentUserId
                                    val owedToMe = data.simplifiedSettlements.filter { it.toUid == me && it.amount > 0.01 }
                                    if (owedToMe.isNotEmpty()) {
                                        val top = owedToMe.maxBy { it.amount }
                                        val whoUser = data.members.find { it.uid == top.fromUid }
                                        val who = whoUser?.displayName ?: "Someone"
                                        ExpressiveCard(
                                            onClick = { onNavigateToSettleUp(top.fromUid, top.toUid, top.amount, null) },
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier.padding(bottom = OpenSplitTokens.SpaceMD)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                UserAvatar(
                                                    photoUrl = whoUser?.photoUrl,
                                                    displayName = who,
                                                    size = 44.dp
                                                )
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = "$who owes you",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                    )
                                                    @OptIn(ExperimentalLayoutApi::class)
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                        itemVerticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        ExpressiveValuePill(
                                                            valueText = com.opensplit.util.CurrencyFormatter.format(top.amount, data.group.currency),
                                                            direction = ValueDirection.Down,
                                                            containerColor = MaterialTheme.colorScheme.financialPositiveContainer,
                                                            contentColor = MaterialTheme.colorScheme.financialPositive,
                                                            accessibilityLabel = "$who owes you ${com.opensplit.util.CurrencyFormatter.format(top.amount, data.group.currency)}"
                                                        )
                                                        if (owedToMe.size > 1) {
                                                            StatusBadge(
                                                                label = "+${owedToMe.size - 1} more",
                                                                tone = ExpressiveTone.Secondary
                                                            )
                                                        }
                                                    }
                                                }
                                                FilledTonalButton(
                                                    onClick = { onNavigateToSettleUp(top.fromUid, top.toUid, top.amount, null) },
                                                    shapes = com.opensplit.ui.theme.appButtonShapes(),
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Text("Settle", fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    } else {
                                        Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXS))
                                    }

                                    // Receipt photos, newest first; tap opens the expense. PDFs/documents are skipped.
                                    val receipts = remember(data.expenses) {
                                        data.expenses
                                            .filter { !it.receiptImageUrl.isNullOrBlank() && !it.receiptIsDocument() }
                                            .sortedByDescending { it.date }
                                            .take(12)
                                    }
                                    if (receipts.isNotEmpty()) {
                                        Text(
                                            text = "Receipts · ${receipts.size}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(bottom = OpenSplitTokens.SpaceSM)
                                        )
                                        val receiptState = androidx.compose.material3.carousel.rememberCarouselState { receipts.size }
                                        androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel(
                                            state = receiptState,
                                            preferredItemWidth = 180.dp,
                                            itemSpacing = 8.dp,
                                            modifier = Modifier.fillMaxWidth().height(180.dp)
                                        ) { index ->
                                            val exp = receipts[index]
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .maskClip(MaterialTheme.shapes.extraLarge)
                                                    .clickable(onClickLabel = "Open expense") { onNavigateToExpenseDetail(data.group.id, exp.id) }
                                            ) {
                                                coil.compose.AsyncImage(
                                                    model = exp.receiptImageUrl,
                                                    contentDescription = "Receipt for ${exp.description}",
                                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Text(
                                                    text = exp.description,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .fillMaxWidth()
                                                        .background(Color.Black.copy(alpha = 0.45f))
                                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceMD))
                                    }

                                    if (data.expenses.isNotEmpty()) {
                                        AppSearchBar(
                                            query = searchQuery,
                                            onQueryChange = { searchQuery = it },
                                            placeholderText = "Search expenses..."
                                        )

                                        Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceMD))

                                        com.opensplit.ui.components.CategoryChipRow(
                                            categories = remember(data.expenses) {
                                                listOf("All") + data.expenses.map { it.category }.filter { it.isNotBlank() && !it.equals("All", ignoreCase = true) }.distinct()
                                            },
                                            selectedCategory = selectedCategory,
                                            onCategorySelected = { selectedCategory = it }
                                        )

                                        Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceMD))
                                    }

                                    } }
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        val expenseSections = remember(filteredExpenses, sortOrder, locale) {
                                            when (sortOrder) {
                                                ExpenseSortOrder.DATE_NEWEST ->
                                                    filteredExpenses.groupBy { exp ->
                                                        com.opensplit.util.DateBuckets.labelFor(exp.date.toDate(), locale = locale)
                                                    }.entries.map { it.key to it.value }
                                                ExpenseSortOrder.CATEGORY ->
                                                    filteredExpenses.groupBy { it.category.ifBlank { "General" } }
                                                        .entries.map { it.key to it.value }
                                                ExpenseSortOrder.AMOUNT_HIGHEST ->
                                                    listOf(null to filteredExpenses)
                                            }
                                        }
                                        val scrollLabels = remember(expenseSections) {
                                            buildList {
                                                add(expenseSections.firstOrNull()?.first ?: "") // header item
                                                expenseSections.forEach { (headerLabel, sectionItems) ->
                                                    if (headerLabel != null) add(headerLabel)
                                                    sectionItems.forEach { exp ->
                                                        add(headerLabel ?: exp.description.take(1).uppercase())
                                                    }
                                                }
                                            }
                                        }

                                        LazyColumn(
                                            state = listState,
                                            contentPadding = PaddingValues(bottom = 96.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            item(key = "expenses_header") { expensesHeader() }
                                            if (filteredExpenses.isEmpty()) item(key = "expenses_empty") {
                                                ExpressiveEmptyState(
                                                    title = "No expenses yet",
                                                    subtitle = "Add the first expense for this group to start splitting costs.",
                                                    symbol = OpenSplitIcons.ReceiptLong,
                                                    actionLabel = "Add Expense",
                                                    onActionClick = onNavigateToAddExpense
                                                )
                                            }
                                            expenseSections.forEachIndexed { sectionIdx, (headerLabel, bucketExpenses) ->
                                                if (headerLabel != null) {
                                                    item(key = "expense_section_$headerLabel") {
                                                        val bucketSum = remember(bucketExpenses) { bucketExpenses.sumOf { it.amount } }
                                                        val currency = bucketExpenses.firstOrNull()?.currency ?: data.group.currency
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(
                                                                    start = 4.dp,
                                                                    end = 4.dp,
                                                                    top = if (sectionIdx > 0) 12.dp else 2.dp,
                                                                    bottom = 6.dp
                                                                ),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = headerLabel,
                                                                style = MaterialTheme.typography.titleSmall,
                                                                fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.primary
                                                            )
                                                            StatusBadge(
                                                                label = "${bucketExpenses.size} · ${com.opensplit.util.CurrencyFormatter.format(bucketSum, currency)}",
                                                                tone = ExpressiveTone.Neutral
                                                            )
                                                        }
                                                    }
                                                }
                                                itemsIndexed(bucketExpenses, key = { _, e -> e.id }) { idx, exp ->
                                                    val rowShape = segmentShape(idx, bucketExpenses.size)
                                                    val categoryIcon = getCategoryIcon(exp.category)
                                                    val (categoryBg, categoryFg) = com.opensplit.ui.components.rememberCategoryColors(exp.category)
                                                    val dateStr = remember(exp.date, locale) {
                                                        try {
                                                            SimpleDateFormat("MMM d", locale).format(exp.date.toDate())
                                                        } catch (e: Exception) { "" }
                                                    }

                                                    val editable = canEditExpense(exp, viewModel.currentUserId, data.group.createdBy)
                                                    com.opensplit.ui.components.SwipeActionRow(
                                                        modifier = Modifier.animateItem(),
                                                        shape = rowShape,
                                                        startAction = if (!editable) null else com.opensplit.ui.components.SwipeAction(
                                                            icon = OpenSplitIcons.Edit, label = "Edit",
                                                            container = MaterialTheme.colorScheme.primaryContainer,
                                                            onContainer = MaterialTheme.colorScheme.onPrimaryContainer
                                                        ) { onNavigateToEditExpense(data.group.id, exp.id) },
                                                        endAction = if (!editable) null else com.opensplit.ui.components.SwipeAction(
                                                            icon = OpenSplitIcons.Delete, label = "Delete",
                                                            container = MaterialTheme.colorScheme.errorContainer,
                                                            onContainer = MaterialTheme.colorScheme.onErrorContainer,
                                                            primary = false
                                                        ) {
                                                            busy.show("Deleting expense…")
                                                            viewModel.deleteExpense(exp.id) { ok ->
                                                                busy.hide()
                                                                if (ok) snackbar.showUndo("Deleted ${exp.description}") { viewModel.restoreExpense(exp.id) }
                                                                else snackbar.showMessage("Couldn't delete ${exp.description}")
                                                            }
                                                        }
                                                    ) {
                                                        ListItem(
                                                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clip(rowShape)
                                                                .clickable { onNavigateToExpenseDetail(data.group.id, exp.id) },
                                                            headlineContent = {
                                                                Text(
                                                                    text = exp.description,
                                                                    style = MaterialTheme.typography.titleMedium,
                                                                    fontWeight = FontWeight.SemiBold
                                                                )
                                                            },
                                                            supportingContent = {
                                                                val me = viewModel.currentUserId
                                                                val payerName = if (exp.paidBy == me) "You" else data.members.find { it.uid == exp.paidBy }?.displayName ?: "Unknown"
                                                                val mySplit = exp.splits.find { it.uid == me }?.amount ?: 0.0
                                                                val myPaid = if (!exp.multiPayer.isNullOrEmpty()) exp.multiPayer[me] ?: 0.0 else if (exp.paidBy == me) exp.amount else 0.0
                                                                val netMy = myPaid - mySplit
                                                                val myNote = when {
                                                                    netMy > 0.01 -> " · You lent ${com.opensplit.util.CurrencyFormatter.format(netMy, exp.currency)}"
                                                                    netMy < -0.01 -> " · You owe ${com.opensplit.util.CurrencyFormatter.format(-netMy, exp.currency)}"
                                                                    else -> ""
                                                                }
                                                                Text(
                                                                    text = "Paid by $payerName • $dateStr$myNote",
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            },
                                                            leadingContent = {
                                                                Surface(
                                                                    shape = CircleShape,
                                                                    color = categoryBg,
                                                                    modifier = Modifier.size(40.dp)
                                                                ) {
                                                                    Box(contentAlignment = Alignment.Center) {
                                                                        SymbolIcon(
                                                                            symbol = categoryIcon,
                                                                            contentDescription = exp.category,
                                                                            tint = categoryFg,
                                                                            modifier = Modifier.size(20.dp)
                                                                        )
                                                                    }
                                                                }
                                                            },
                                                            trailingContent = {
                                                                Text(
                                                                    text = com.opensplit.ui.theme.monoText {
                                                                        appendMono(com.opensplit.util.CurrencyFormatter.format(exp.amount, exp.currency))
                                                                        if (exp.currency != data.group.currency) append(" ${exp.currency}")
                                                                    },
                                                                    style = MaterialTheme.typography.titleMedium,
                                                                    fontWeight = FontWeight.Bold
                                                                )
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        ExpressiveScrollBar(
                                            listState = listState,
                                            modifier = Modifier
                                                .align(Alignment.CenterEnd)
                                                .fillMaxHeight(),
                                            labelResolver = { index ->
                                                scrollLabels.getOrNull(index)
                                            }
                                        )
                                    }
                            }
                        }

                        1 -> { // Balances Tab
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(androidx.compose.foundation.rememberScrollState())
                                    .padding(OpenSplitTokens.SpaceLG)
                            ) {
                                val nameOf: (String) -> String = { uid ->
                                    data.members.find { it.uid == uid }?.displayName ?: uid.take(6)
                                }
                                if (data.members.isEmpty()) {
                                    ExpressiveEmptyState(
                                        title = "No balances yet",
                                        subtitle = "Balances show up once this group has members and expenses.",
                                        symbol = OpenSplitIcons.SplitEqual
                                    )
                                } else {
                                Button(shapes = com.opensplit.ui.theme.appButtonShapes(), 
                                    onClick = {
                                        if (data.members.size > 1) {
                                            val s = data.simplifiedSettlements.firstOrNull()
                                            onNavigateToSettleUp(s?.fromUid, s?.toUid, s?.amount, null)
                                        } else {
                                            snackbar.showMessage("Add another member to this group before settling up")
                                        }
                                    },
                                    enabled = data.members.size > 1,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    SymbolIcon(OpenSplitIcons.Settle, contentDescription = null)
                                    Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceSM))
                                    Text("Settle up")
                                }
                                Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceLG))
                                if (data.simplifiedSettlements.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Suggested payments",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        StatusBadge(
                                            label = "${data.simplifiedSettlements.size} suggested",
                                            tone = ExpressiveTone.Tertiary
                                        )
                                    }
                                    ExpressiveGroupedList(
                                        items = data.simplifiedSettlements,
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        onItemClick = { _, s ->
                                            onNavigateToSettleUp(s.fromUid, s.toUid, s.amount, null)
                                        }
                                    ) { _, s ->
                                        val fromUser = data.members.find { it.uid == s.fromUid }
                                        val fromName = if (s.fromUid == currentUid) "You" else nameOf(s.fromUid)
                                        val toName = if (s.toUid == currentUid) "You" else nameOf(s.toUid)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 60.dp)
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            UserAvatar(
                                                photoUrl = fromUser?.photoUrl,
                                                displayName = fromName,
                                                size = 40.dp
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "$fromName \u2192 $toName",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = com.opensplit.util.CurrencyFormatter.format(s.amount, data.group.currency),
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontFamily = com.opensplit.ui.theme.MoneyFontFamily
                                                    ),
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            FilledTonalButton(
                                                onClick = { onNavigateToSettleUp(s.fromUid, s.toUid, s.amount, null) },
                                                shapes = com.opensplit.ui.theme.appButtonShapes(),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text("Settle", fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceLG))
                                }
                                Text(
                                    text = "Group Balances Summary",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp)
                                )

                                // Bars scale to the largest balance so members compare at a glance.
                                val sortedMembers = remember(data.members, data.balances) {
                                    data.members.sortedByDescending { data.balances[it.uid] ?: 0.0 }
                                }
                                val maxAbs = data.members.maxOfOrNull { kotlin.math.abs(data.balances[it.uid] ?: 0.0) }
                                    ?.takeIf { it > 0.01 } ?: 1.0
                                ExpressiveGroupedList(
                                    items = sortedMembers,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                ) { _, user ->
                                    MemberBalanceBar(
                                        user = user,
                                        isCurrentUser = user.uid == currentUid,
                                        balance = data.balances[user.uid] ?: 0.0,
                                        maxAbs = maxAbs,
                                        currency = data.group.currency
                                    )
                                }
                                Spacer(modifier = Modifier.height(24.dp))
                                }
                            }
                        }

                        2 -> { // Members Tab
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(OpenSplitTokens.SpaceLG)
                            ) {
                                // Simplify Debts Toggle Card
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = OpenSplitTokens.SpaceMD),
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .toggleable(
                                                value = data.group.simplifyDebts,
                                                role = Role.Switch,
                                                onValueChange = {
                                                    viewModel.setSimplifyDebts(it)
                                                    snackbar.showMessage(if (it) "Debt simplification enabled" else "Debt simplification disabled")
                                                }
                                            )
                                            .padding(16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    SymbolIcon(
                                                        symbol = OpenSplitIcons.AutoAwesome,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column {
                                                Text(
                                                    text = "Simplify debts",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = "Minimize total number of transactions",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        com.opensplit.ui.components.AppSwitch(
                                            checked = data.group.simplifyDebts,
                                            onCheckedChange = null,
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = MaterialTheme.colorScheme.surface,
                                                checkedTrackColor = MaterialTheme.colorScheme.primary
                                            )
                                        )
                                    }
                                }

                                if (data.members.isEmpty()) {
                                    ExpressiveEmptyState(
                                        title = "No members yet",
                                        subtitle = "Use \"Add New Member\" below to bring people into this group.",
                                        symbol = OpenSplitIcons.GroupAdd
                                    )
                                } else {
                                    val nowSeconds = remember(data.pendingInvites) { System.currentTimeMillis() / 1000 }
                                    val pendingGroups = remember(data.pendingInvites, nowSeconds) {
                                        val activePending = data.pendingInvites.filter { it.expiresAt.seconds > nowSeconds }
                                        val expiredPending = data.pendingInvites.filter { it.expiresAt.seconds <= nowSeconds }
                                        listOf(
                                            Triple("Active", activePending, true),
                                            Triple("Expired", expiredPending, false)
                                        ).filter { it.second.isNotEmpty() }
                                    }
                                    LazyColumn(
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(bottom = 88.dp),
                                        verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceXS)
                                    ) {
                                        item {
                                            Text(
                                                text = "${data.members.size} Members",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(vertical = OpenSplitTokens.SpaceXS)
                                            )
                                        }

                                        item(key = "members_grouped_list") {
                                            ExpressiveGroupedList(
                                                items = data.members,
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                            ) { _, user ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 60.dp)
                                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    com.opensplit.ui.components.UserAvatar(user.photoUrl, user.displayName, size = 44.dp)
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = user.displayName,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        if (user.email.isNotBlank()) {
                                                            Text(
                                                                text = user.email,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 1,
                                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                    if (user.uid == data.group.createdBy) {
                                                        StatusBadge(
                                                            label = "Owner",
                                                            tone = ExpressiveTone.Primary
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (data.formerMembers.isNotEmpty()) {
                                            item {
                                                Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceMD))
                                                Text(
                                                    text = "Left the group",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(vertical = OpenSplitTokens.SpaceXS)
                                                )
                                            }
                                            item(key = "former_members_grouped_list") {
                                                ExpressiveGroupedList(
                                                    items = data.formerMembers,
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                                ) { _, user ->
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                    ) {
                                                        com.opensplit.ui.components.UserAvatar(user.photoUrl, user.displayName, size = 40.dp)
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = user.displayName,
                                                                style = MaterialTheme.typography.titleSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                            Text(
                                                                text = "Past expenses still show their share",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        StatusBadge(
                                                            label = "Left",
                                                            tone = ExpressiveTone.Neutral
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (data.pendingInvites.isNotEmpty()) {
                                            item {
                                                Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceMD))
                                                Text(
                                                    text = "Pending invites (${data.pendingInvites.size})",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.padding(vertical = OpenSplitTokens.SpaceXS)
                                                )
                                            }

                                            pendingGroups.forEach { (label, groupInvites, defaultExpanded) ->
                                                val isExpiredGroup = !defaultExpanded
                                                item(key = "pending_group_$label") {
                                                    CollapsibleSection(
                                                        title = label,
                                                        count = groupInvites.size,
                                                        initiallyExpanded = defaultExpanded,
                                                        icon = if (isExpiredGroup) OpenSplitIcons.History else OpenSplitIcons.Pending,
                                                        badgeContainerColor = if (isExpiredGroup) {
                                                            MaterialTheme.colorScheme.errorContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.secondaryContainer
                                                        },
                                                        badgeContentColor = if (isExpiredGroup) {
                                                            MaterialTheme.colorScheme.onErrorContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.onSecondaryContainer
                                                        },
                                                        modifier = Modifier.padding(top = OpenSplitTokens.SpaceXS)
                                                    ) {
                                                        groupInvites.forEachIndexed { index, invite ->
                                                            key(invite.id) {
                                                                PendingInviteRow(
                                                                    invite = invite,
                                                                    isExpired = isExpiredGroup,
                                                                    shape = com.opensplit.ui.components.segmentShape(index, groupInvites.size),
                                                                    onRevoke = {
                                                                        viewModel.revokeInvite(invite.id)
                                                                        snackbar.showUndo("Invite revoked for ${invite.email}") {
                                                                            viewModel.addMemberByEmail(invite.email)
                                                                        }
                                                                    }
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
                        }
                    }
                    }
                }

                if (showFilterSortSheet) {
                    FilterAndSortBottomSheet(
                        currentSort = sortOrder,
                        filterPaidByYou = filterPaidByYou,
                        filterInvolvedYou = filterInvolvedYou,
                        resultCount = filteredExpenses.size,
                        onApply = { sort, paid, involved ->
                            sortOrder = sort
                            filterPaidByYou = paid
                            filterInvolvedYou = involved
                        },
                        onReset = {
                            sortOrder = ExpenseSortOrder.DATE_NEWEST
                            filterPaidByYou = false
                            filterInvolvedYou = false
                        },
                        onDismiss = { showFilterSortSheet = false }
                    )
                }

                if (showExportSheet) {
                    ExportBottomSheet(
                        scopeName = data.group.name,
                        expenses = data.expenses,
                        groups = listOf(data.group),
                        currentUid = viewModel.currentUserId,
                        onDismiss = { showExportSheet = false }
                    )
                }
            }
        }
    }

    if (showAddMember) {
        val success = uiState as? ScreenState.Success
        val gName = success?.data?.group?.name ?: groupName
        val gId = success?.data?.group?.id ?: viewModel.groupId
        val links = inviteLinksState
        GroupInviteSheet(
            groupId = gId,
            groupName = gName,
            // Never show an expired or used-up QR/link; let the sheet mint a fresh one instead.
            inviteLink = links?.firstOrNull { it.status() == com.opensplit.domain.model.InviteLinkStatus.ACTIVE },
            onDismiss = { showAddMember = false },
            onSubmitEmail = { email ->
                viewModel.addMemberByEmail(email)
                snackbar.showMessage("Member / Invite added")
            },
            // Wait for the link list before generating, otherwise the initial empty frame creates
            // a second link even when an active one already exists.
            onGenerateLink = if (links != null) { { expires, maxUses ->
                busy.show("Creating invite link…")
                viewModel.createInviteLink(expires, maxUses) { ok ->
                    busy.hide()
                    snackbar.showMessage(if (ok) "Invite link ready" else "Couldn't create link")
                }
            } } else null,
            onOpenLink = onOpenLink
        )
    }

    if (showSettings) {
        val success = uiState as? ScreenState.Success
        if (success != null) {
            val group = success.data.group
            val members = success.data.members
            val currentUid = viewModel.currentUserId
            val inviteLinks = inviteLinksState.orEmpty()
            var renameText by remember(group.name) { mutableStateOf(group.name) }
            val currencies = listOf("INR", "USD", "EUR", "GBP", "JPY", "AUD", "CAD")

            ModalBottomSheet(
                onDismissRequest = { showSettings = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = BottomSheetDefaults.ContainerColor,
                shape = BottomSheetDefaults.ExpandedShape
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(OpenSplitTokens.SpaceLG),
                    verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD)
                ) {
                    Text("Group settings", style = MaterialTheme.typography.headlineSmall)
                    val section: @Composable (String) -> Unit = {
                        Text(
                            it,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                        )
                    }

                    // Avatar
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.clickable {
                            showSettings = false
                            showAvatarPicker = true
                        }) {
                            GroupAvatar(name = group.name, avatarKey = group.avatarKey, size = 56.dp)
                        }
                        Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceMD))
                        TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = {
                            showSettings = false
                            showAvatarPicker = true
                        }) {
                            Text(if (group.avatarKey == null) "Choose an avatar" else "Change avatar")
                        }
                    }

                    // Rename
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        label = { Text("Group name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(shapes = com.opensplit.ui.theme.appButtonShapes(), 
                        onClick = {
                            viewModel.renameGroup(renameText)
                            snackbar.showMessage("Group renamed")
                        },
                        enabled = renameText.isNotBlank() && renameText.trim() != group.name,
                        modifier = Modifier.fillMaxWidth().heightIn(min = androidx.compose.material3.ButtonDefaults.MediumContainerHeight)
                    ) { Text("Rename") }

                    // Currency: locked once the group has expenses, so balances stay consistent.
                    val currencyLocked = success.data.expenses.isNotEmpty()
                    section("Currency")
                    if (currencyLocked) {
                        Text(
                            "Can't be changed once a group has expenses. Each expense can still use its own currency.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)) {
                        currencies.forEach { c ->
                            val flag = com.opensplit.util.CurrencyFormatter.getCurrencyFlag(c)
                            val symbol = com.opensplit.util.CurrencyFormatter.getCurrencySymbol(c)
                            FilterChip(
                                selected = group.currency == c,
                                enabled = !currencyLocked || group.currency == c,
                                onClick = {
                                    viewModel.setGroupCurrency(c)
                                    snackbar.showMessage("Currency set to $c")
                                },
                                label = { Text("$flag $c ($symbol)") }
                            )
                        }
                    }

                    // Default split for new expenses
                    section("Default split")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)) {
                        com.opensplit.domain.model.SplitType.entries.forEach { st ->
                            FilterChip(
                                selected = group.defaultSplitType == st,
                                onClick = { viewModel.setDefaultSplitType(st) },
                                label = { Text(st.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }

                    // Splitup sync: only the group's creator manages it.
                    if (currentUid == group.createdBy && onOpenSplitupSync != null) {
                        section("Splitup")
                        androidx.compose.material3.ListItem(
                            headlineContent = { Text("Splitup sync") },
                            supportingContent = {
                                Text(if (group.splitup != null) "Linked. Sync, review and unlink" else "Keep this group in sync with a Splitup group")
                            },
                            colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.large)
                                .clickable {
                                    showSettings = false
                                    onOpenSplitupSync()
                                }
                        )
                    }

                    // Simplify debts toggle
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .toggleable(
                                value = group.simplifyDebts,
                                role = Role.Switch,
                                onValueChange = {
                                    viewModel.setSimplifyDebts(it)
                                    snackbar.showMessage(if (it) "Simplify debts on" else "Simplify debts off")
                                }
                            )
                            .padding(16.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Simplify debts", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Minimize the number of payments to settle up",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        com.opensplit.ui.components.AppSwitch(checked = group.simplifyDebts, onCheckedChange = null)
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .toggleable(
                                value = isGroupMuted,
                                role = Role.Switch,
                                onValueChange = { muted ->
                                    viewModel.setGroupMuted(muted)
                                    snackbar.showMessage(
                                        if (muted) "Muted notifications for ${group.name}"
                                        else "Notifications active for ${group.name}"
                                    )
                                }
                            )
                            .padding(16.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mute notifications", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Silence push alerts for expenses and settlements in this group",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        com.opensplit.ui.components.AppSwitch(checked = isGroupMuted, onCheckedChange = null)
                    }

                    // Members (remove; can't remove the creator)
                    section("Members")
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { members.forEachIndexed { i, m ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(com.opensplit.ui.components.segmentShape(i, members.size))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(m.displayName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (m.uid != group.createdBy) {
                                IconButton(
                                    shapes = com.opensplit.ui.theme.appIconButtonShapes(),
                                    onClick = {
                                        viewModel.removeMember(m.uid)
                                        snackbar.showUndo("Removed ${m.displayName}") {
                                            viewModel.restoreMember(m.uid)
                                        }
                                    }
                                ) {
                                    SymbolIcon(
                                        OpenSplitIcons.PersonRemove,
                                        contentDescription = "Remove ${m.displayName}",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            } else {
                                Text(
                                    "Owner",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                            }
                        }
                    } }

                    // Shareable invite links: created/expiry dates, use count, effective status.
                    section("Invite links")
                    if (inviteLinks.isEmpty()) {
                        Text(
                            "No active invite links. Create one from Add member.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val nowSeconds = remember(inviteLinks) { System.currentTimeMillis() / 1000 }
                        val activeLinks = remember(inviteLinks, nowSeconds) {
                            inviteLinks.filter { it.status(nowSeconds) == com.opensplit.domain.model.InviteLinkStatus.ACTIVE }
                        }
                        val expiredLinks = remember(inviteLinks, nowSeconds) {
                            inviteLinks.filter { it.status(nowSeconds) != com.opensplit.domain.model.InviteLinkStatus.ACTIVE }
                        }
                        val linkGroups = listOf(
                            Triple("Active", activeLinks, true),
                            Triple("Expired", expiredLinks, false)
                        ).filter { it.second.isNotEmpty() }

                        Column(verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)) {
                            linkGroups.forEach { (label, groupLinks, defaultExpanded) ->
                                val isExpiredGroup = !defaultExpanded
                                CollapsibleSection(
                                    title = label,
                                    count = groupLinks.size,
                                    initiallyExpanded = defaultExpanded,
                                    icon = if (isExpiredGroup) OpenSplitIcons.History else OpenSplitIcons.Link,
                                    badgeContainerColor = if (isExpiredGroup) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    badgeContentColor = if (isExpiredGroup) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    }
                                ) {
                                    groupLinks.forEachIndexed { i, link ->
                                        key(link.token) {
                                            InviteLinkRow(
                                                link = link,
                                                nowSeconds = nowSeconds,
                                                canRevoke = link.createdBy == currentUid,
                                                shape = com.opensplit.ui.components.segmentShape(i, groupLinks.size),
                                                onRevoke = {
                                                    viewModel.revokeInviteLink(link.token)
                                                    snackbar.showMessage("Invite link revoked")
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val stackActions = maxWidth < 250.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f
                        val leaveAction: @Composable (Modifier) -> Unit = { btnModifier ->
                            FilledTonalButton(
                                shapes = com.opensplit.ui.theme.appButtonShapes(),
                                onClick = {
                                    val myBalance = currentUid?.let { viewModel.balanceOf(it) } ?: 0.0
                                    if (kotlin.math.abs(myBalance) > 0.01) {
                                        snackbar.showMessage("Settle up first: you still have a balance in this group.")
                                    } else {
                                        viewModel.leaveGroup { showSettings = false; onNavigateBack() }
                                        snackbar.showMessage("Left ${group.name}. Your past expenses stay in the history.")
                                    }
                                },
                                modifier = btnModifier.heightIn(min = androidx.compose.material3.ButtonDefaults.MediumContainerHeight)
                            ) { Text("Leave group", style = MaterialTheme.typography.titleSmall) }
                        }
                        val deleteAction: @Composable (Modifier) -> Unit = { btnModifier ->
                            Button(
                                shapes = com.opensplit.ui.theme.appButtonShapes(),
                                onClick = {
                                    showSettings = false
                                    confirmDelete = true
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ),
                                modifier = btnModifier.heightIn(min = androidx.compose.material3.ButtonDefaults.MediumContainerHeight)
                            ) { Text("Delete group", style = MaterialTheme.typography.titleSmall) }
                        }
                        if (stackActions && currentUid == group.createdBy) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                leaveAction(Modifier.fillMaxWidth())
                                deleteAction(Modifier.fillMaxWidth())
                            }
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM),
                                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                            ) {
                                leaveAction(Modifier.weight(1f).fillMaxHeight())
                                if (currentUid == group.createdBy) {
                                    deleteAction(Modifier.weight(1f).fillMaxHeight())
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXXL))
                }
            }
        }
    }

    val activeGroup = (uiState as? ScreenState.Success)?.data?.group
    if (confirmDelete && activeGroup != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete group?") },
            text = { Text("This permanently deletes '${activeGroup.name}' and its expenses for everyone.") },
            confirmButton = {
                Button(shapes = com.opensplit.ui.theme.appButtonShapes(), 
                    onClick = {
                        confirmDelete = false
                        viewModel.deleteGroup { onNavigateBack() }
                        snackbar.showMessage("Deleted ${activeGroup.name}")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }

    if (showAvatarPicker && activeGroup != null) {
        val aiSuggestedKey = remember(activeGroup.name) {
            com.opensplit.data.ai.AiHeuristics.avatarKeyFor(activeGroup.name)
        }
        GroupAvatarPickerSheet(
            currentKey = activeGroup.avatarKey,
            aiSuggestedKey = aiSuggestedKey,
            onDismiss = { showAvatarPicker = false },
            onSelect = {
                viewModel.setGroupAvatar(it)
                snackbar.showMessage("Avatar updated")
            }
        )
    }
}

/**
 * One member in the group balance summary: photo, name, signed amount, and a diverging bar —
 * left (red) for what they owe, right (green) for what they get back — scaled to [maxAbs].
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MemberBalanceBar(user: com.opensplit.domain.model.User, balance: Double, maxAbs: Double, currency: String, isCurrentUser: Boolean = false) {
    val owes = balance < -0.01
    val getsBack = balance > 0.01
    val displayName = if (isCurrentUser) "You" else user.displayName
    val color = if (getsBack) MaterialTheme.colorScheme.financialPositive else if (owes) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.financialNeutral
    val fraction by androidx.compose.animation.core.animateFloatAsState(
        targetValue = (kotlin.math.abs(balance) / maxAbs).toFloat().coerceIn(0f, 1f),
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "balanceBar"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            com.opensplit.ui.components.UserAvatar(user.photoUrl, user.displayName, size = 40.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Text(
                    text = when { getsBack -> "Gets back"; owes -> "Owes"; else -> "Settled up" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            when {
                getsBack -> ExpressiveValuePill(
                    valueText = com.opensplit.util.CurrencyFormatter.format(balance, currency),
                    direction = ValueDirection.Down,
                    containerColor = MaterialTheme.colorScheme.financialPositiveContainer,
                    contentColor = MaterialTheme.colorScheme.financialPositive,
                    accessibilityLabel = "$displayName gets back ${com.opensplit.util.CurrencyFormatter.format(balance, currency)}"
                )
                owes -> ExpressiveValuePill(
                    valueText = com.opensplit.util.CurrencyFormatter.format(-balance, currency),
                    direction = ValueDirection.Up,
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    accessibilityLabel = "$displayName owes ${com.opensplit.util.CurrencyFormatter.format(-balance, currency)}"
                )
                else -> StatusBadge(
                    label = "Settled",
                    tone = ExpressiveTone.Neutral
                )
            }
        }
        if (owes || getsBack) {
            LinearWavyProgressIndicator(
                progress = { fraction },
                amplitude = { 1f },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    },
                color = color,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PendingInviteRow(
    invite: com.opensplit.domain.model.PendingInvite,
    isExpired: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
    onRevoke: () -> Unit
) {
    val datePattern = remember {
        android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMdyyyy")
    }
    val expiryStr = remember(invite.expiresAt, datePattern) {
        runCatching {
            SimpleDateFormat(datePattern, Locale.getDefault()).format(invite.expiresAt.toDate())
        }.getOrDefault("7 days")
    }
    val invitedStr = remember(invite.createdAt, datePattern) {
        runCatching {
            SimpleDateFormat(datePattern, Locale.getDefault()).format(invite.createdAt.toDate())
        }.getOrDefault("today")
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = if (isExpired) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                SymbolIcon(
                    if (isExpired) OpenSplitIcons.History else OpenSplitIcons.Invite,
                    contentDescription = null,
                    tint = if (isExpired) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(invite.email, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(
                text = "Invited $invitedStr · ${if (isExpired) "expired" else "expires"} $expiryStr",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(
            shapes = com.opensplit.ui.theme.appIconButtonShapes(),
            onClick = onRevoke
        ) {
            SymbolIcon(
                OpenSplitIcons.DeleteOutline,
                contentDescription = if (isExpired) "Remove expired invite for ${invite.email}" else "Revoke invite for ${invite.email}",
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InviteLinkRow(
    link: com.opensplit.domain.model.InviteLink,
    nowSeconds: Long,
    canRevoke: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
    onRevoke: () -> Unit
) {
    val status = link.status(nowSeconds)
    val isActive = status == com.opensplit.domain.model.InviteLinkStatus.ACTIVE
    val context = LocalContext.current
    val datePattern = remember(context) {
        android.text.format.DateFormat.getBestDateTimePattern(
            Locale.getDefault(),
            if (android.text.format.DateFormat.is24HourFormat(context)) "MMMdHm" else "MMMdhm"
        )
    }
    val created = remember(link.createdAt, datePattern) {
        SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMdyyyy"), Locale.getDefault()).format(link.createdAt.toDate())
    }
    val expiry = remember(link.expiresAt, status, datePattern) {
        link.expiresAt?.let {
            val prefix = if (status == com.opensplit.domain.model.InviteLinkStatus.EXPIRED) "expired " else "expires "
            prefix + SimpleDateFormat(datePattern, Locale.getDefault()).format(it.toDate())
        } ?: "never expires"
    }
    val uses = when {
        link.maxUses == 0 -> "${link.uses} use${if (link.uses == 1) "" else "s"} · unlimited"
        link.maxUses == 1 -> "${link.uses} of 1 use"
        else -> "${link.uses} of ${link.maxUses} uses"
    }
    val statusLabel = when (status) {
        com.opensplit.domain.model.InviteLinkStatus.ACTIVE -> "Active"
        com.opensplit.domain.model.InviteLinkStatus.EXPIRED -> "Expired"
        com.opensplit.domain.model.InviteLinkStatus.USED_UP -> "Used up"
        com.opensplit.domain.model.InviteLinkStatus.REVOKED -> "Revoked"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Invite link · ${link.token.take(4)}…${link.token.takeLast(4)}",
                    style = MaterialTheme.typography.titleSmall
                )
                Surface(
                    shape = OpenSplitTokens.PillShape,
                    color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                "Created $created · $expiry",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                uses,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (canRevoke) {
            IconButton(
                shapes = com.opensplit.ui.theme.appIconButtonShapes(),
                onClick = onRevoke
            ) {
                SymbolIcon(
                    OpenSplitIcons.DeleteOutline,
                    contentDescription = if (isActive) "Revoke invite link" else "Remove invite link",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
