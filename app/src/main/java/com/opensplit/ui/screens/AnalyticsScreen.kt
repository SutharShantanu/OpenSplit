@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.opensplit.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opensplit.ui.components.AnalyticsBarChart
import com.opensplit.ui.components.AppLoadingIndicator
import com.opensplit.ui.components.ChartBarsIllustration
import com.opensplit.ui.components.DailySpendPulseChart
import com.opensplit.ui.components.FilterChip
import com.opensplit.ui.components.InteractiveCategoryDonutChart
import com.opensplit.ui.components.SlidingTabHost
import com.opensplit.ui.components.SpendTrendLineChart
import com.opensplit.ui.components.StateLayout
import com.opensplit.ui.components.StatusBadge
import com.opensplit.ui.components.SymbolIcon
import com.opensplit.ui.components.ExpressiveTone
import com.opensplit.ui.components.formatCompactChartAmount
import com.opensplit.ui.components.getCategoryIcon
import com.opensplit.ui.components.rememberCategoryColors
import com.opensplit.ui.components.segmentShape
import com.opensplit.ui.theme.LocalReduceMotion
import com.opensplit.ui.theme.MoneyFontFamily
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.theme.Symbol
import com.opensplit.ui.theme.monoText
import com.opensplit.ui.viewmodel.AnalyticsPeriodType
import com.opensplit.ui.viewmodel.AnalyticsSpendBasis
import com.opensplit.ui.viewmodel.AnalyticsUiState
import com.opensplit.ui.viewmodel.AnalyticsViewModel
import com.opensplit.ui.viewmodel.CategorySpend
import com.opensplit.ui.viewmodel.InsightsState
import com.opensplit.ui.viewmodel.formatWeekRangeLabel
import com.opensplit.ui.viewmodel.weekBoundsMillis
import com.opensplit.util.CurrencyFormatter
import java.text.SimpleDateFormat
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class InsightsSubTab(val label: String) {
    OVERVIEW("Overview"),
    CATEGORIES("Categories"),
    BUDGETS_AI("Budgets & AI")
}

private enum class ChartStyle { BARS, TREND }

@Composable
fun AnalyticsScreen(
    viewModel: AnalyticsViewModel,
    onNavigateBack: (() -> Unit)? = null,
    onNavigateToExpenseDetail: (String, String) -> Unit = { _, _ -> }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val insights by viewModel.insightsState.collectAsStateWithLifecycle()
    val aiAvailable by viewModel.aiAvailable.collectAsStateWithLifecycle()
    val budgets by viewModel.budgets.collectAsStateWithLifecycle()

    var selectedSubTab by rememberSaveable { mutableStateOf(InsightsSubTab.OVERVIEW) }
    var chartMode by rememberSaveable { mutableStateOf("Weekly") } // "Weekly" or "Monthly" in Month mode
    var chartStyle by rememberSaveable { mutableStateOf(ChartStyle.BARS) }
    // -1 = auto: latest period that has spending (Google Health-style "current" default).
    var selectedChartIndex by remember { mutableIntStateOf(-1) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showPeriodPickerDialog by rememberSaveable { mutableStateOf(false) }
    var showGroupPickerSheet by rememberSaveable { mutableStateOf(false) }
    var budgetEditCategory by remember { mutableStateOf<String?>(null) }

    Scaffold(
        contentWindowInsets = if (onNavigateBack != null) ScaffoldDefaults.contentWindowInsets else WindowInsets(0, 0, 0, 0),
        topBar = {
            if (onNavigateBack != null) {
                TopAppBar(
                    title = { Text("Spending Analytics", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        com.opensplit.ui.components.RoundBackButton(onClick = onNavigateBack)
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    ) { paddingValues ->
        val twoPane = useTwoPaneDetail(with(androidx.compose.ui.platform.LocalDensity.current) {
            androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toDp().value.toInt()
        })
        Box(modifier = Modifier.padding(paddingValues)) {
            StateLayout(state = state) { analyticsState ->
                if (analyticsState.groupCount == 0 && analyticsState.totalExpenseCount == 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(OpenSplitTokens.SpaceXL),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            ChartBarsIllustration(size = 140.dp)
                            Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXL))
                            Text(
                                text = "No analytics yet",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceSM))
                            Text(
                                text = "Analytics will show up once you've added expenses to your groups.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                } else {
                        val scopeSummary = listOfNotNull(
                            analyticsState.spendBasis.label,
                            analyticsState.selectedGroupId?.let { id ->
                                analyticsState.groupDisplayNames[id] ?: analyticsState.groups.find { it.id == id }?.name
                            } ?: "All groups",
                            analyticsState.selectedCategory
                        ).joinToString(" · ")
                        // Google Health-style period switcher, always visible above each tab's content.
                        val filterSummary: @Composable () -> Unit = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                com.opensplit.ui.components.ConnectedChoiceGroup(
                                    options = AnalyticsPeriodType.entries.map { it.label },
                                    selectedIndex = analyticsState.periodType.ordinal,
                                    onSelect = {
                                        viewModel.setPeriodType(AnalyticsPeriodType.entries[it])
                                        selectedChartIndex = -1
                                    }
                                )
                                if (analyticsState.periodType != AnalyticsPeriodType.ALL_TIME) {
                                    PeriodSelectorBar(
                                        label = analyticsState.periodLabel,
                                        canGoForward = analyticsState.canGoForward,
                                        onPrevious = {
                                            viewModel.previousPeriod()
                                            selectedChartIndex = -1
                                        },
                                        onNext = {
                                            viewModel.nextPeriod()
                                            selectedChartIndex = -1
                                        },
                                        onOpenPicker = { showPeriodPickerDialog = true }
                                    )
                                }
                                Text(scopeSummary, style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        val tabContent: @Composable (InsightsSubTab) -> Unit = { tab ->
                            when (tab) {
                                InsightsSubTab.OVERVIEW -> InsightsOverviewTab(
                                    filterSummary = filterSummary,
                                    analyticsState = analyticsState,
                                    budgets = budgets,
                                    chartMode = chartMode,
                                    onChartModeChange = { chartMode = it },
                                    chartStyle = chartStyle,
                                    onChartStyleChange = { chartStyle = it },
                                    selectedChartIndex = selectedChartIndex,
                                    onSelectChartIndex = { selectedChartIndex = it },
                                    onClearCategory = { viewModel.selectCategory(null) },
                                    onOpenCategories = { selectedSubTab = InsightsSubTab.CATEGORIES },
                                    onNavigateToExpenseDetail = onNavigateToExpenseDetail
                                )

                                InsightsSubTab.CATEGORIES -> InsightsCategoriesTab(
                                    filterSummary = filterSummary,
                                    analyticsState = analyticsState,
                                    budgets = budgets,
                                    onSelectCategory = { cat -> viewModel.selectCategory(cat) },
                                    onEditBudget = { cat -> budgetEditCategory = cat },
                                    onNavigateToExpenseDetail = onNavigateToExpenseDetail
                                )

                                InsightsSubTab.BUDGETS_AI -> InsightsBudgetsAndAiTab(
                                    filterSummary = filterSummary,
                                    analyticsState = analyticsState,
                                    budgets = budgets,
                                    insightsState = insights,
                                    aiAvailable = aiAvailable,
                                    onEditBudget = { cat -> budgetEditCategory = cat },
                                    onGenerateInsights = { viewModel.generateInsights() }
                                )
                            }
                        }
                        val tabRow: @Composable (List<InsightsSubTab>, InsightsSubTab) -> Unit = { tabs, selected ->
                        Row(
                            Modifier.fillMaxWidth()
                                .padding(horizontal = OpenSplitTokens.SpaceLG)
                                .padding(top = OpenSplitTokens.SpaceMD),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.weight(1f)) {
                                com.opensplit.ui.components.ConnectedChoiceGroup(
                                    options = tabs.map { it.label },
                                    selectedIndex = tabs.indexOf(selected).coerceAtLeast(0),
                                    onSelect = { selectedSubTab = tabs[it] }
                                )
                            }
                            IconButton(onClick = { showFilters = true }) {
                                SymbolIcon(OpenSplitIcons.Tune, androidx.compose.ui.res.stringResource(com.opensplit.R.string.insights_filters))
                            }
                        }

                        }
                    if (twoPane) {
                        // Expanded windows: overview stays on the left, categories or budgets on the right.
                        val rightTab = if (selectedSubTab == InsightsSubTab.OVERVIEW) InsightsSubTab.CATEGORIES else selectedSubTab
                        val rightTabs = InsightsSubTab.entries.drop(1)
                        Row(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f).fillMaxHeight().padding(top = OpenSplitTokens.SpaceMD)) { tabContent(InsightsSubTab.OVERVIEW) }
                            VerticalDivider()
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                tabRow(rightTabs, rightTab)
                                SlidingTabHost(selected = rightTab, tabs = rightTabs, modifier = Modifier.fillMaxWidth().weight(1f)) { tabContent(it) }
                            }
                        }
                    } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .wrapContentWidth(Alignment.CenterHorizontally)
                            .widthIn(max = 860.dp)
                    ) {
                        tabRow(InsightsSubTab.entries, selectedSubTab)
                        SlidingTabHost(
                            selected = selectedSubTab,
                            tabs = InsightsSubTab.entries,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) { tab -> tabContent(tab) }
                    }
                    }

                    if (showFilters && !showGroupPickerSheet && !showPeriodPickerDialog) {
                        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
                            Column(
                                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                                    .padding(horizontal = OpenSplitTokens.SpaceLG).navigationBarsPadding().padding(bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(androidx.compose.ui.res.stringResource(com.opensplit.R.string.insights_filters),
                                    style = MaterialTheme.typography.headlineSmall)
                                GroupScopeBar(
                                    state = analyticsState,
                                    onOpenPicker = { showGroupPickerSheet = true },
                                    onClearGroup = { viewModel.selectGroupScope(null) }
                                )

                                Text(androidx.compose.ui.res.stringResource(com.opensplit.R.string.insights_spend_basis), style = MaterialTheme.typography.titleSmall)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AnalyticsSpendBasis.entries.forEach { basis ->
                                        FilterChip(
                                            selected = analyticsState.spendBasis == basis,
                                            onClick = { viewModel.setSpendBasis(basis) },
                                            label = { Text(basis.label) }
                                        )
                                    }
                                    analyticsState.selectedCategory?.let { activeCat ->
                                        FilterChip(
                                            selected = true,
                                            onClick = { viewModel.selectCategory(null) },
                                            label = { Text(activeCat) },
                                            trailingIcon = {
                                                SymbolIcon(
                                                    symbol = OpenSplitIcons.Close,
                                                    contentDescription = "Clear $activeCat filter",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        )
                                    }
                                }
                                Button(onClick = { showFilters = false }, modifier = Modifier.align(Alignment.End)) {
                                    Text(androidx.compose.ui.res.stringResource(com.opensplit.R.string.insights_done))
                                }
                            }
                        }
                    }
                    if (showGroupPickerSheet) {
                        AnalyticsGroupPickerSheet(
                            groups = analyticsState.groups,
                            groupDisplayNames = analyticsState.groupDisplayNames,
                            selectedGroupId = analyticsState.selectedGroupId,
                            onSelectGroup = { gid ->
                                viewModel.selectGroupScope(gid)
                                showGroupPickerSheet = false
                            },
                            onDismiss = { showGroupPickerSheet = false }
                        )
                    }

                    if (showPeriodPickerDialog) {
                        PeriodPickerDialog(
                            periodType = analyticsState.periodType,
                            selectedMonth = analyticsState.selectedMonth,
                            selectedYear = analyticsState.selectedYear,
                            selectedWeekOffset = analyticsState.selectedWeekOffset,
                            availableYears = analyticsState.availableYears,
                            onSelectWeekOffset = { viewModel.setWeekOffset(it) },
                            onSelectMonthAndYear = { m, y -> viewModel.setMonthAndYear(m, y) },
                            onSelectYear = { y -> viewModel.setYear(y) },
                            onDismiss = { showPeriodPickerDialog = false }
                        )
                    }

                    budgetEditCategory?.let { editing ->
                        BudgetEditorDialog(
                            editingCategory = editing,
                            currency = analyticsState.currency,
                            budgets = budgets,
                            onSave = { cat, amt ->
                                viewModel.setBudget(cat, amt)
                                budgetEditCategory = null
                            },
                            onDismiss = { budgetEditCategory = null }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupScopeBar(
    state: AnalyticsUiState,
    onOpenPicker: () -> Unit,
    onClearGroup: () -> Unit
) {
    val selectedGroup = remember(state.groups, state.selectedGroupId) {
        state.selectedGroupId?.let { id -> state.groups.find { it.id == id } }
    }
    val displayTitle = selectedGroup?.let { state.groupDisplayNames[it.id] ?: it.name } ?: "All groups"

    Surface(
        onClick = onOpenPicker,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (selectedGroup != null) {
                com.opensplit.ui.components.GroupAvatar(
                    name = displayTitle,
                    avatarKey = selectedGroup.avatarKey,
                    size = 36.dp
                )
            } else {
                com.opensplit.ui.components.ShapeAvatar(
                    size = 36.dp,
                    shape = com.opensplit.ui.theme.ShapeCache.expressiveClover,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    SymbolIcon(
                        symbol = OpenSplitIcons.Groups,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (selectedGroup == null) {
                        monoText {
                            append("Combined across ")
                            appendMono(state.groups.size.toString())
                            append(if (state.groups.size == 1) " group" else " groups")
                        }
                    } else {
                        monoText {
                            appendMono(selectedGroup.memberIds.size.toString())
                            append(if (selectedGroup.memberIds.size == 1) " member · " else " members · ")
                            append(selectedGroup.currency)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selectedGroup != null) {
                IconButton(
                    onClick = onClearGroup,
                    shapes = com.opensplit.ui.theme.appIconButtonShapes(),
                    modifier = Modifier.size(48.dp)
                ) {
                    SymbolIcon(
                        symbol = OpenSplitIcons.Close,
                        contentDescription = "Show all groups",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            SymbolIcon(
                symbol = OpenSplitIcons.Dropdown,
                contentDescription = "Choose group",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun PeriodSelectorBar(
    label: String,
    canGoForward: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenPicker: () -> Unit
) {
    val reduce = LocalReduceMotion.current
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onPrevious,
                shapes = com.opensplit.ui.theme.appIconButtonShapes(),
                modifier = Modifier.size(48.dp)
            ) {
                SymbolIcon(
                    symbol = OpenSplitIcons.ArrowBack,
                    contentDescription = "Previous Period",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                onClick = onOpenPicker,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                AnimatedContent(
                    targetState = label,
                    transitionSpec = {
                        if (reduce) fadeIn() togetherWith fadeOut()
                        else (fadeIn() + slideInHorizontally { it / 6 }) togetherWith (fadeOut() + slideOutHorizontally { -it / 6 })
                    },
                    label = "period_label_slide"
                ) { currentLabel ->
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SymbolIcon(
                            symbol = OpenSplitIcons.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = currentLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        SymbolIcon(
                            symbol = OpenSplitIcons.Dropdown,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            IconButton(
                onClick = onNext,
                enabled = canGoForward,
                shapes = com.opensplit.ui.theme.appIconButtonShapes(),
                modifier = Modifier.size(48.dp)
            ) {
                SymbolIcon(
                    symbol = OpenSplitIcons.ArrowForward,
                    contentDescription = "Next Period",
                    tint = if (canGoForward) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                )
            }
        }
    }
}

@Composable
private fun InsightsOverviewTab(
    filterSummary: @Composable () -> Unit,
    analyticsState: AnalyticsUiState,
    budgets: Map<String, Double>,
    chartMode: String,
    onChartModeChange: (String) -> Unit,
    chartStyle: ChartStyle,
    onChartStyleChange: (ChartStyle) -> Unit,
    selectedChartIndex: Int,
    onSelectChartIndex: (Int) -> Unit,
    onClearCategory: () -> Unit,
    onOpenCategories: () -> Unit,
    onNavigateToExpenseDetail: (String, String) -> Unit
) {
    val glowColor = MaterialTheme.colorScheme.onPrimaryContainer
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OpenSplitTokens.SpaceLG)
            .padding(top = OpenSplitTokens.SpaceSM, bottom = com.opensplit.ui.components.AppNavigationBarClearance),
        verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD)
    ) {
        filterSummary()
        // 1. Compact Hero Spend Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(glowColor.copy(alpha = 0.14f), Color.Transparent),
                                center = Offset(size.width - 32.dp.toPx(), 16.dp.toPx()),
                                radius = 140.dp.toPx()
                            ),
                            radius = 140.dp.toPx(),
                            center = Offset(size.width - 32.dp.toPx(), 16.dp.toPx())
                        )
                    }
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (analyticsState.spendBasis) {
                            com.opensplit.ui.viewmodel.AnalyticsSpendBasis.YOUR_SHARE -> "Your share · ${analyticsState.periodLabel}"
                            com.opensplit.ui.viewmodel.AnalyticsSpendBasis.PAID_BY_YOU -> "Paid by you · ${analyticsState.periodLabel}"
                            com.opensplit.ui.viewmodel.AnalyticsSpendBasis.GROUP_TOTAL -> "Group total · ${analyticsState.periodLabel}"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    StatusBadge(
                        label = "${analyticsState.totalExpenseCount} · ${analyticsState.spendBasis.label}",
                        containerColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    val currencySymbol = analyticsState.currency
                    val spentFormatted = "$currencySymbol${CurrencyFormatter.format(analyticsState.monthlySpendTotal, showSymbol = false)}"
                    val heroFontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                    val heroStyle = MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = MoneyFontFamily
                    )
                    com.opensplit.ui.components.DigitRoll(
                        text = spentFormatted,
                        style = if (heroFontScale >= 1.3f) heroStyle.copy(fontSize = (heroStyle.fontSize.value * 0.85f).sp) else heroStyle,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        contentDescription = "Total spent ${analyticsState.periodLabel} $spentFormatted"
                    )

                    val mom = analyticsState.monthOverMonth
                    if (analyticsState.periodType != AnalyticsPeriodType.ALL_TIME && mom != null && analyticsState.monthlySpendTotal > 0.009) {
                        com.opensplit.ui.components.ExpressiveValuePill(
                            valueText = "${abs(mom * 100).toInt()}%",
                            direction = if (mom >= 0) com.opensplit.ui.components.ValueDirection.Up else com.opensplit.ui.components.ValueDirection.Down,
                            suffix = analyticsState.comparisonLabel,
                            accessibilityLabel = "${analyticsState.spendBasis.label} ${if (mom >= 0) "up" else "down"} ${abs(mom * 100).toInt()}% ${analyticsState.comparisonLabel}",
                            containerColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f),
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                if (analyticsState.hasMixedCurrencies) {
                    Text(
                        text = "≈ Estimated across currencies using fixed conversion rates",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                    )
                }
            }
        }

        // 2. Period Comparison Summary Card ("Month summary" in Month view)
        if (analyticsState.periodType != AnalyticsPeriodType.ALL_TIME) {
            PeriodSummaryCard(analyticsState, budgets)
        }

        // 3. Cash Flow Chart Card (OpenFinance Canvas Bars / Smooth Trend Curve)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (analyticsState.periodType) {
                            AnalyticsPeriodType.WEEK -> "6-Week Cash Flow"
                            AnalyticsPeriodType.MONTH -> if (chartMode == "Weekly") "Weekly Cash Flow" else "6-Month Cash Flow"
                            AnalyticsPeriodType.YEAR -> "${analyticsState.selectedYear} Cash Flow"
                            AnalyticsPeriodType.ALL_TIME -> "Yearly Cash Flow"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    com.opensplit.ui.components.ConnectedChoiceGroup(
                        options = listOf("Bars", "Trend"),
                        selectedIndex = chartStyle.ordinal,
                        onSelect = { onChartStyleChange(ChartStyle.entries[it]) },
                        modifier = Modifier.width(156.dp)
                    )
                }

                if (analyticsState.periodType == AnalyticsPeriodType.MONTH) {
                    com.opensplit.ui.components.ConnectedChoiceGroup(
                        options = listOf("Weekly", "6 Months"),
                        selectedIndex = if (chartMode == "Weekly") 0 else 1,
                        onSelect = {
                            onChartModeChange(if (it == 0) "Weekly" else "Monthly")
                            onSelectChartIndex(-1)
                        }
                    )
                }

                val (chartData, chartLabels) = remember(analyticsState, chartMode) {
                    if (analyticsState.periodType == AnalyticsPeriodType.MONTH && chartMode == "Weekly" && analyticsState.weeklyBuckets.isNotEmpty()) {
                        analyticsState.weeklyBuckets.map { it.amount } to analyticsState.weeklyBuckets.map { it.monthLabel }
                    } else if (analyticsState.monthlyBuckets.isNotEmpty()) {
                        analyticsState.monthlyBuckets.map { it.amount } to analyticsState.monthlyBuckets.map { it.monthLabel }
                    } else {
                        listOf(0.0) to listOf("No data")
                    }
                }

                val chartIndex = if (selectedChartIndex < 0) {
                    chartData.indexOfLast { it > 0.0 }.coerceAtLeast(0)
                } else {
                    selectedChartIndex.coerceIn(chartData.indices)
                }
                if (chartStyle == ChartStyle.BARS) {
                    AnalyticsBarChart(
                        values = chartData,
                        labels = chartLabels,
                        currency = analyticsState.currency,
                        selectedIndex = chartIndex,
                        onSelect = onSelectChartIndex
                    )
                } else {
                    SpendTrendLineChart(
                        values = chartData,
                        labels = chartLabels,
                        currency = analyticsState.currency,
                        selectedIndex = chartIndex,
                        onSelect = onSelectChartIndex
                    )
                }
            }
        }

        // 4. Daily Spend Pulse Card (OpenFinance DailySpendingChart pattern)
        if (analyticsState.dailySeries.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    DailySpendPulseChart(
                        series = analyticsState.dailySeries,
                        currency = analyticsState.currency
                    )
                }
            }
        }

        // 5. Category Preview Card with tap-through to Categories tab
        if (analyticsState.categoryBreakdown.isNotEmpty()) {
            val topCat = analyticsState.categoryBreakdown.first()
            Surface(
                onClick = onOpenCategories,
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val (bg, fg) = rememberCategoryColors(topCat.category)
                    com.opensplit.ui.components.ShapeAvatar(
                        size = 42.dp,
                        shape = com.opensplit.ui.theme.ShapeCache.expressiveAvatar,
                        containerColor = bg,
                        contentColor = fg
                    ) {
                        Text(
                            text = "${(topCat.percentage * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = MoneyFontFamily,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Top category: ${topCat.category}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${analyticsState.categoryBreakdown.size} categories · Tap to open Categories",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SymbolIcon(
                        symbol = OpenSplitIcons.ArrowForwardIos,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // 6. Headline Metrics 2x2 Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)
        ) {
            AnalyticsStatCard(
                modifier = Modifier.weight(1f),
                icon = OpenSplitIcons.CategoryBills,
                label = "Total tracked",
                value = analyticsState.totalMoneyTracked,
                format = { "${analyticsState.currency}${CurrencyFormatter.format(it, showSymbol = false)}" }
            )
            AnalyticsStatCard(
                modifier = Modifier.weight(1f),
                icon = OpenSplitIcons.SplitEqual,
                label = "Your share",
                value = analyticsState.yourShareTotal,
                format = { "${analyticsState.currency}${CurrencyFormatter.format(it, showSymbol = false)}" }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)
        ) {
            AnalyticsStatCard(
                modifier = Modifier.weight(1f),
                icon = OpenSplitIcons.Groups,
                label = "Groups",
                value = analyticsState.groupCount.toDouble(),
                format = { it.roundToInt().toString() }
            )
            AnalyticsStatCard(
                modifier = Modifier.weight(1f),
                icon = OpenSplitIcons.Friends,
                label = "People",
                value = analyticsState.peopleCount.toDouble(),
                format = { it.roundToInt().toString() }
            )
        }

        // 7. Top Expenses Segmented List
        if (analyticsState.topExpenses.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = analyticsState.selectedCategory?.let { "Top $it expenses" } ?: "Top expenses",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (analyticsState.selectedCategory != null) {
                        TextButton(
                            onClick = onClearCategory,
                            shapes = com.opensplit.ui.theme.appButtonShapes()
                        ) { Text("Clear filter") }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    analyticsState.topExpenses.forEachIndexed { idx, exp ->
                        ExpenseInsightRow(
                            expense = exp,
                            shape = segmentShape(idx, analyticsState.topExpenses.size),
                            onClick = { onNavigateToExpenseDetail(exp.groupId, exp.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightsCategoriesTab(
    filterSummary: @Composable () -> Unit,
    analyticsState: AnalyticsUiState,
    budgets: Map<String, Double>,
    onSelectCategory: (String?) -> Unit,
    onEditBudget: (String) -> Unit,
    onNavigateToExpenseDetail: (String, String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = OpenSplitTokens.SpaceLG),
        contentPadding = PaddingValues(top = OpenSplitTokens.SpaceSM, bottom = com.opensplit.ui.components.AppNavigationBarClearance),
        verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD)
    ) {
        item { filterSummary() }
        if (analyticsState.categoryBreakdown.isEmpty()) {
            item {
                com.opensplit.ui.components.ExpressiveEmptyState(
                    title = "No category expenses",
                    subtitle = "No categorized expenses were recorded in ${analyticsState.periodLabel}.",
                    symbol = OpenSplitIcons.SplitShares
                )
            }
            return@LazyColumn
        }
        item {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Category breakdown",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (analyticsState.selectedCategory == null) "Tap a slice" else "Tap again to reset",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    InteractiveCategoryDonutChart(
                        categories = analyticsState.categoryBreakdown,
                        currency = analyticsState.currency,
                        selectedCategory = analyticsState.selectedCategory,
                        onSelectCategory = onSelectCategory
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                analyticsState.categoryBreakdown.forEachIndexed { idx, cat ->
                    val isSelected = analyticsState.selectedCategory == cat.category
                    val (_, catColor) = rememberCategoryColors(cat.category)
                    val pctInt = (cat.percentage * 100).roundToInt()
                    val budgetMult = when (analyticsState.periodType) {
                        AnalyticsPeriodType.MONTH -> 1.0
                        AnalyticsPeriodType.YEAR -> 12.0
                        else -> null
                    }
                    val budgetLimit = budgetMult?.let { mult -> budgets[cat.category]?.let { it * mult } }

                    Surface(
                        onClick = { onSelectCategory(cat.category) },
                        shape = segmentShape(idx, analyticsState.categoryBreakdown.size),
                        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                com.opensplit.ui.components.ShapeAvatar(
                                    size = 40.dp,
                                    shape = com.opensplit.ui.theme.ShapeCache.expressiveAvatar,
                                    containerColor = catColor.copy(alpha = 0.16f),
                                    contentColor = catColor
                                ) {
                                    Text(
                                        text = "$pctInt%",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = MoneyFontFamily,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cat.category,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = buildString {
                                            append("${cat.count} ${if (cat.count == 1) "expense" else "expenses"}")
                                            if (budgetLimit != null) {
                                                append(" · Limit ${CurrencyFormatter.format(budgetLimit, analyticsState.currency)}")
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Text(
                                    text = CurrencyFormatter.format(cat.amount, analyticsState.currency),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = MoneyFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary
                                )

                                IconButton(
                                    onClick = { onEditBudget(cat.category) },
                                    shapes = com.opensplit.ui.theme.appIconButtonShapes(),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    SymbolIcon(
                                        symbol = OpenSplitIcons.Wallet,
                                        contentDescription = "Set budget for ${cat.category}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            if (budgetLimit != null && budgetLimit > 0.0) {
                                val frac = (cat.amount / budgetLimit).coerceIn(0.0, 1.0).toFloat()
                                val over = cat.amount > budgetLimit
                                androidx.compose.material3.LinearWavyProgressIndicator(
                                    progress = { frac },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics {
                                            progressBarRangeInfo = ProgressBarRangeInfo(frac, 0f..1f)
                                            stateDescription = "${cat.category} budget ${(frac * 100).roundToInt()}% used"
                                        },
                                    color = if (over) MaterialTheme.colorScheme.error else catColor,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                            }
                        }
                    }
                }
            }
        }

        if (analyticsState.selectedCategory != null && analyticsState.categoryFilteredExpenses.isNotEmpty()) {
            item {
                Text(
                    text = "${analyticsState.selectedCategory} expenses (${analyticsState.categoryFilteredExpenses.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val itemsToShow = analyticsState.categoryFilteredExpenses.take(12)
                    itemsToShow.forEachIndexed { idx, exp ->
                        ExpenseInsightRow(
                            expense = exp,
                            shape = segmentShape(idx, itemsToShow.size),
                            onClick = { onNavigateToExpenseDetail(exp.groupId, exp.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightsBudgetsAndAiTab(
    filterSummary: @Composable () -> Unit,
    analyticsState: AnalyticsUiState,
    budgets: Map<String, Double>,
    insightsState: InsightsState,
    aiAvailable: Boolean,
    onEditBudget: (String) -> Unit,
    onGenerateInsights: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OpenSplitTokens.SpaceLG)
            .padding(top = OpenSplitTokens.SpaceSM, bottom = com.opensplit.ui.components.AppNavigationBarClearance),
        verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD)
    ) {
        filterSummary()
        if (analyticsState.localInsights.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(
                    modifier = Modifier.padding(OpenSplitTokens.SpaceLG),
                    verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)
                ) {
                    Text("What stands out", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    analyticsState.localInsights.forEach { line ->
                        Row(verticalAlignment = Alignment.Top) {
                            SymbolIcon(OpenSplitIcons.Lightbulb, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(OpenSplitTokens.SpaceSM))
                            Text(line, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(
                modifier = Modifier.padding(OpenSplitTokens.SpaceLG),
                verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)
            ) {
                val periodBudgetMultiplier = when (analyticsState.periodType) {
                    AnalyticsPeriodType.MONTH -> 1.0
                    AnalyticsPeriodType.YEAR -> 12.0
                    else -> null
                }
                val budgetHeading = when (analyticsState.periodType) {
                    AnalyticsPeriodType.YEAR -> "Annual budgets (12× monthly)"
                    else -> "Monthly budgets"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(budgetHeading, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = { onEditBudget("") }) { Text("Add") }
                }
                if (budgets.isEmpty()) {
                    Text(
                        "Set a limit per category and watch your spending fill it up.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (periodBudgetMultiplier == null) {
                    Text(
                        "Budgets use monthly allowances (switch to Month or Year to track progress).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                budgets.entries.sortedBy { it.key }.forEach { (cat, monthlyLimit) ->
                    val limit = monthlyLimit * (periodBudgetMultiplier ?: 1.0)
                    val spent = analyticsState.categoryBreakdown.firstOrNull { it.category == cat }?.amount ?: 0.0
                    val frac = if (periodBudgetMultiplier != null) (spent / limit).coerceIn(0.0, 1.0).toFloat() else 0f
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .clickable { onEditBudget(cat) }
                            .padding(vertical = 4.dp)
                    ) {
                        Row {
                            Text(cat, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(
                                monoText {
                                    if (periodBudgetMultiplier != null) {
                                        appendMono("${analyticsState.currency}${"%,.0f".format(spent)}")
                                        append(" / ")
                                        appendMono("${analyticsState.currency}${"%,.0f".format(limit)}")
                                        if (spent > limit) append(" · over")
                                    } else {
                                        appendMono("${analyticsState.currency}${"%,.0f".format(monthlyLimit)}")
                                        append(" / month")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (periodBudgetMultiplier != null && spent > limit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (periodBudgetMultiplier != null) {
                            Spacer(Modifier.height(4.dp))
                            val (_, catColor) = rememberCategoryColors(cat)
                            androidx.compose.material3.LinearWavyProgressIndicator(
                                progress = { frac },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics {
                                        progressBarRangeInfo = ProgressBarRangeInfo(frac, 0f..1f)
                                        contentDescription = "$cat budget ${(frac * 100).roundToInt()}% used"
                                    },
                                color = if (spent > limit) MaterialTheme.colorScheme.error else catColor,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                stopSize = 0.dp
                            )
                        }
                    }
                }
            }
        }

        if (analyticsState.totalExpenseCount > 0) {
            com.opensplit.ui.components.AiLocked(unlocked = aiAvailable) {
                AiInsightsCard(
                    state = insightsState,
                    onGenerate = onGenerateInsights
                )
            }
        }
    }
}

@Composable
private fun ExpenseInsightRow(
    expense: com.opensplit.domain.model.Expense,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit
) {
    val (catBg, catFg) = rememberCategoryColors(expense.category)
    val catIcon = getCategoryIcon(expense.category)
    ListItem(
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick),
        headlineContent = {
            Text(
                text = expense.description,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Text(
                text = expense.category.ifEmpty { "General" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = catBg,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    SymbolIcon(
                        symbol = catIcon,
                        contentDescription = null,
                        tint = catFg,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        },
        trailingContent = {
            Text(
                text = CurrencyFormatter.format(expense.amount, expense.currency),
                fontFamily = MoneyFontFamily,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    )
}

@Composable
private fun BudgetEditorDialog(
    editingCategory: String,
    currency: String,
    budgets: Map<String, Double>,
    onSave: (String, Double?) -> Unit,
    onDismiss: () -> Unit
) {
    var cat by remember(editingCategory) {
        mutableStateOf(editingCategory.ifBlank { com.opensplit.data.ai.AiService.CATEGORIES.first() })
    }
    var amount by remember(editingCategory) {
        mutableStateOf(budgets[editingCategory]?.let { "%.0f".format(it) } ?: "5000")
    }
    val parsedLimit = amount.toFloatOrNull()?.coerceAtLeast(0f) ?: 0f
    val sliderMax = kotlin.math.max(50000f, ((parsedLimit / 5000f).toInt() + 1) * 5000f)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editingCategory.isBlank()) "New budget" else "Edit budget") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)) {
                if (editingCategory.isBlank()) {
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.opensplit.data.ai.AiService.CATEGORIES.filter { it !in budgets }.forEach { c ->
                            FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) })
                        }
                    }
                }
                com.opensplit.ui.components.ExpressiveSlider(
                    label = "Monthly limit",
                    value = parsedLimit.coerceIn(0f, sliderMax),
                    onValueChange = { v ->
                        val stepped = ((v / 500f).roundToInt() * 500).coerceAtLeast(500)
                        amount = stepped.toString()
                    },
                    valueRange = 500f..sliderMax,
                    stepAmount = 500f,
                    formatValue = { v -> "$currency${CurrencyFormatter.format(v.toDouble(), showSymbol = false)}" }
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { v -> amount = v.filter { it.isDigit() || it == '.' } },
                    label = { Text("Exact limit ($currency)") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                shapes = com.opensplit.ui.theme.appButtonShapes(),
                enabled = amount.toDoubleOrNull()?.let { it > 0 } == true,
                onClick = { onSave(cat, amount.toDoubleOrNull()) }
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (editingCategory.isNotBlank()) {
                    TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = { onSave(editingCategory, null) }) {
                        Text("Remove")
                    }
                }
                TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

/** Public wrapper preserving [CashFlowBarChart] API for UI tests and callers. */
@Composable
fun CashFlowBarChart(
    values: List<Double>,
    labels: List<String>,
    currency: String,
    selectedIndex: Int = 0,
    onSelect: (Int) -> Unit = {}
) {
    AnalyticsBarChart(
        values = values,
        labels = labels,
        currency = currency,
        selectedIndex = selectedIndex,
        onSelect = onSelect
    )
}

/** Short amount for chart labels: 950, 4.2k, 51k, 1.3M. */
internal fun compactAmount(v: Double): String = formatCompactChartAmount(v)

@Composable
private fun AnalyticsStatCard(
    icon: Symbol,
    label: String,
    value: Double,
    format: (Double) -> String,
    modifier: Modifier = Modifier
) {
    com.opensplit.ui.components.ExpressiveStatTile(
        label = label,
        value = format(value),
        icon = icon,
        modifier = modifier
    )
}

@Composable
private fun AiInsightsCard(
    state: InsightsState,
    onGenerate: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
        )
    ) {
        Column(modifier = Modifier.padding(OpenSplitTokens.SpaceLG)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SymbolIcon(
                    symbol = OpenSplitIcons.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceSM))
                Text(
                    text = "AI Spending Insights",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceSM))

            when (state) {
                is InsightsState.Idle -> {
                    Text(
                        text = "Get a plain-language read on where your money is going.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceMD))
                    Button(
                        onClick = onGenerate,
                        shapes = com.opensplit.ui.theme.appButtonShapes()
                    ) {
                        Text("Generate insights")
                    }
                }

                is InsightsState.Loading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppLoadingIndicator(size = 24.dp)
                        Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceSM))
                        Text(
                            text = "Analyzing your spending...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                is InsightsState.Ready -> {
                    state.insights.forEach { insight ->
                        Row(
                            modifier = Modifier.padding(vertical = OpenSplitTokens.SpaceXS),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(OpenSplitTokens.SpaceSM))
                            Text(
                                text = insight,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceSM))
                    TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = onGenerate) {
                        Text("Regenerate")
                    }
                }

                is InsightsState.Failed -> {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceSM))
                    Button(
                        onClick = onGenerate,
                        shapes = com.opensplit.ui.theme.appButtonShapes()
                    ) {
                        Text("Try again")
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyticsGroupPickerSheet(
    groups: List<com.opensplit.domain.model.Group>,
    groupDisplayNames: Map<String, String>,
    selectedGroupId: String?,
    onSelectGroup: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filteredGroups = remember(groups, groupDisplayNames, query) {
        if (query.isBlank()) groups
        else groups.filter {
            val label = groupDisplayNames[it.id] ?: it.name
            label.contains(query.trim(), ignoreCase = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BottomSheetDefaults.ContainerColor,
        shape = BottomSheetDefaults.ExpandedShape,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            com.opensplit.ui.components.ExpressiveBottomSheetHeader(
                title = "Filter by group",
                subtitle = "${groups.size} ${if (groups.size == 1) "group" else "groups"} available",
                icon = OpenSplitIcons.Groups,
                onDismiss = onDismiss
            )

            com.opensplit.ui.components.AppSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholderText = "Search groups..."
            )

            val showAllOption = query.isBlank() || "all groups".contains(query.trim(), ignoreCase = true)
            val pickerEntries: List<com.opensplit.domain.model.Group?> = buildList {
                if (showAllOption) add(null)
                addAll(filteredGroups)
            }

            if (pickerEntries.isEmpty()) {
                com.opensplit.ui.components.ExpressiveEmptyState(
                    title = "No matching groups",
                    subtitle = "Try a different group name or clear your search.",
                    symbol = OpenSplitIcons.Search
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(pickerEntries.size) { index ->
                        val group = pickerEntries[index]
                        val isSelected = selectedGroupId == group?.id
                        val shape = segmentShape(index, pickerEntries.size)
                        val title = group?.let { groupDisplayNames[it.id] ?: it.name } ?: "All groups"
                        Surface(
                            onClick = { onSelectGroup(group?.id) },
                            shape = shape,
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (group == null) {
                                    com.opensplit.ui.components.ShapeAvatar(
                                        size = 40.dp,
                                        shape = com.opensplit.ui.theme.ShapeCache.expressiveClover,
                                        containerColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer
                                    ) {
                                        SymbolIcon(OpenSplitIcons.Groups, contentDescription = null, modifier = Modifier.size(20.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "All groups",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = monoText {
                                                append("Combined spending across ")
                                                appendMono(groups.size.toString())
                                                append(if (groups.size == 1) " group" else " groups")
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    com.opensplit.ui.components.GroupAvatar(
                                        name = title,
                                        avatarKey = group.avatarKey,
                                        size = 40.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = monoText {
                                                appendMono(group.memberIds.size.toString())
                                                append(if (group.memberIds.size == 1) " member · " else " members · ")
                                                append(group.currency)
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (isSelected) {
                                    SymbolIcon(
                                        symbol = OpenSplitIcons.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(20.dp)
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

@Composable
private fun PeriodPickerDialog(
    periodType: AnalyticsPeriodType,
    selectedMonth: Int,
    selectedYear: Int,
    selectedWeekOffset: Int,
    availableYears: List<Int>,
    onSelectWeekOffset: (Int) -> Unit,
    onSelectMonthAndYear: (Int, Int) -> Unit,
    onSelectYear: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var tempYear by remember { mutableIntStateOf(selectedYear) }
    val monthNames = remember {
        listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    }
    val yearsToDisplay = remember(availableYears, selectedYear) {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        (availableYears + listOf(currentYear, currentYear - 1, currentYear - 2, selectedYear)).distinct().sortedDescending()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when (periodType) {
                    AnalyticsPeriodType.WEEK -> "Select Week"
                    AnalyticsPeriodType.MONTH -> "Select Month & Year"
                    else -> "Select Year"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (periodType == AnalyticsPeriodType.WEEK) {
                val now = remember { Calendar.getInstance() }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (offset in 0 downTo -7) {
                        val (wStart, wEnd) = weekBoundsMillis(now, offset)
                        val title = when (offset) {
                            0 -> "This week"
                            -1 -> "Last week"
                            else -> "${-offset} weeks ago"
                        }
                        val rangeLabel = formatWeekRangeLabel(wStart, wEnd)
                        val isSel = selectedWeekOffset == offset
                        Surface(
                            onClick = {
                                onSelectWeekOffset(offset)
                                onDismiss()
                            },
                            shape = segmentShape(-offset, 8),
                            color = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(rangeLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (isSel) {
                                    SymbolIcon(OpenSplitIcons.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "Year",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(yearsToDisplay) { y ->
                            FilterChip(
                                selected = (tempYear == y),
                                onClick = {
                                    tempYear = y
                                    if (periodType == AnalyticsPeriodType.YEAR) {
                                        onSelectYear(y)
                                        onDismiss()
                                    }
                                },
                                label = {
                                    Text(y.toString(), fontFamily = MoneyFontFamily)
                                }
                            )
                        }
                    }

                    if (periodType == AnalyticsPeriodType.MONTH) {
                        Text(
                            text = "Month",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (row in 0 until 4) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    for (col in 0 until 3) {
                                        val mIdx = row * 3 + col
                                        val isSelected = (mIdx == selectedMonth && tempYear == selectedYear)
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    onSelectMonthAndYear(mIdx, tempYear)
                                                    onDismiss()
                                                }
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(vertical = 12.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = monthNames[mIdx],
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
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
        },
        confirmButton = {},
        dismissButton = {
            TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Period summary: selected period total next to prior period, delta callout, and budget usage.
 */
@Composable
private fun PeriodSummaryCard(state: AnalyticsUiState, budgets: Map<String, Double>) {
    val symbol = state.currency
    fun money(v: Double) = symbol + CurrencyFormatter.format(v, showSymbol = false)

    val heading = when (state.periodType) {
        AnalyticsPeriodType.WEEK -> "Week summary"
        AnalyticsPeriodType.MONTH -> "Month summary"
        AnalyticsPeriodType.YEAR -> "Year summary"
        AnalyticsPeriodType.ALL_TIME -> "Summary"
    }
    val prevLabel = when (state.periodType) {
        AnalyticsPeriodType.WEEK -> "Last week"
        AnalyticsPeriodType.MONTH -> "Last month"
        AnalyticsPeriodType.YEAR -> "Last year"
        AnalyticsPeriodType.ALL_TIME -> "Prior"
    }
    val prevNameLower = prevLabel.lowercase()

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val diff = state.monthlySpendTotal - state.previousPeriodTotal
            Text(heading, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val summaryPairs = if (state.periodType == AnalyticsPeriodType.ALL_TIME) {
                listOf(
                    Triple("Group total tracked", money(state.totalMoneyTracked), ExpressiveTone.Neutral),
                    Triple("Your share overall", money(state.yourShareTotal), ExpressiveTone.Primary)
                )
            } else {
                val changeVal = when {
                    abs(diff) < 0.01 -> "${symbol}0"
                    diff > 0 -> "+${money(diff)}"
                    else -> "-${money(-diff)}"
                }
                val changeTone = when {
                    abs(diff) < 0.01 -> ExpressiveTone.Neutral
                    diff > 0 -> ExpressiveTone.Error
                    else -> ExpressiveTone.Primary
                }
                listOf(
                    Triple("Change vs $prevNameLower", changeVal, changeTone),
                    Triple(prevLabel, money(state.previousPeriodTotal), ExpressiveTone.Neutral)
                )
            }
            val summaryTile: @Composable (Triple<String, String, ExpressiveTone>, Boolean, Modifier) -> Unit = { (label, valueStr, tone), highlighted, tileMod ->
                com.opensplit.ui.components.ExpressiveStatTile(
                    label = label,
                    value = valueStr,
                    highlighted = highlighted,
                    tone = tone,
                    containerColor = if (highlighted) null else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = tileMod
                )
            }
            val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth < 280.dp || fontScale >= 1.5f) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        summaryPairs.forEachIndexed { i, pair ->
                            summaryTile(pair, i == 0, Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        summaryPairs.forEachIndexed { i, pair ->
                            summaryTile(pair, i == 0, Modifier.weight(1f))
                        }
                    }
                }
            }

            if (state.monthlySpendTotal <= 0.009) {
                Text(
                    "No spending recorded in this period",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (state.previousPeriodTotal > 0.009) {
                Text(
                    when {
                        abs(diff) < 0.01 -> AnnotatedString("Same as $prevNameLower")
                        diff > 0 -> monoText {
                            appendMono(money(diff))
                            append(" more than $prevNameLower")
                        }
                        else -> monoText {
                            appendMono(money(-diff))
                            append(" less than $prevNameLower")
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (diff > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            } else {
                Text(
                    "No spending recorded $prevNameLower",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.hasMixedCurrencies) {
                Text(
                    "≈ Multi-currency totals use fixed conversion rates.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val summaryBudgetMultiplier = when (state.periodType) {
                AnalyticsPeriodType.MONTH -> 1.0
                AnalyticsPeriodType.YEAR -> 12.0
                else -> null
            }
            if (summaryBudgetMultiplier != null) {
                if (budgets.isNotEmpty()) {
                    val totalBudget = budgets.values.sum() * summaryBudgetMultiplier
                    val budgetedSpend = budgets.keys.sumOf { cat -> state.categoryBreakdown.firstOrNull { it.category == cat }?.amount ?: 0.0 }
                    val used = (budgetedSpend / totalBudget).coerceAtLeast(0.0)
                    val over = budgetedSpend > totalBudget
                    val budgetCatsLabel = budgets.keys.sorted().joinToString(", ")
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Budget used ($budgetCatsLabel)",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(
                                "${(used * 100).toInt()}%",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MoneyFontFamily),
                                color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                        val clampedUsed = used.coerceAtMost(1.0).toFloat()
                        androidx.compose.material3.LinearWavyProgressIndicator(
                            progress = { clampedUsed },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    progressBarRangeInfo = ProgressBarRangeInfo(clampedUsed, 0f..1f)
                                    stateDescription = "${(used * 100).toInt()}% of budget used"
                                },
                            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            stopSize = 0.dp
                        )
                        Text(
                            if (over) monoText {
                                appendMono(money(budgetedSpend - totalBudget))
                                append(" over your ")
                                appendMono(money(totalBudget))
                                append(" budget")
                            } else monoText {
                                appendMono(money(totalBudget - budgetedSpend))
                                append(" left of ")
                                appendMono(money(totalBudget))
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        "Set category budgets in Budgets & AI or Categories to track monthly limits.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
