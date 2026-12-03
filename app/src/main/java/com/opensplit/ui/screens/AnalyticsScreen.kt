package com.opensplit.ui.screens

import kotlin.math.roundToInt
import com.opensplit.ui.components.FilterChip
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opensplit.ui.theme.Symbol
import com.opensplit.ui.components.SymbolIcon
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opensplit.ui.components.AppLoadingIndicator
import com.opensplit.ui.components.ChartBarsIllustration
import com.opensplit.ui.components.StateLayout
import com.opensplit.ui.components.getCategoryColor
import com.opensplit.ui.components.getCategoryIcon
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.viewmodel.AnalyticsViewModel
import com.opensplit.ui.viewmodel.AnalyticsUiState
import com.opensplit.ui.viewmodel.CategorySpend
import com.opensplit.ui.viewmodel.InsightsState
import com.opensplit.ui.viewmodel.MonthlyBucket
import com.opensplit.util.CurrencyFormatter
import com.opensplit.ui.viewmodel.AnalyticsPeriodType
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AnalyticsScreen(
    viewModel: AnalyticsViewModel,
    onNavigateBack: (() -> Unit)? = null,
    onNavigateToExpenseDetail: (String, String) -> Unit = { _, _ -> }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val insights by viewModel.insightsState.collectAsStateWithLifecycle()
    val aiAvailable by viewModel.aiAvailable.collectAsStateWithLifecycle()
    val currentMonthName = remember {
        SimpleDateFormat("MMMM", Locale.getDefault()).format(Date())
    }
    var chartMode by remember { mutableStateOf("Weekly") } // "Weekly" or "Monthly"
    var selectedChartIndex by remember { mutableIntStateOf(0) }
    var showPeriodPickerDialog by remember { mutableStateOf(false) }
    var showGroupPickerSheet by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = if (onNavigateBack != null) androidx.compose.material3.ScaffoldDefaults.contentWindowInsets else androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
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
                    val scrollState = rememberScrollState()

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .wrapContentWidth(Alignment.CenterHorizontally)
                            .widthIn(max = 860.dp)
                            .verticalScroll(scrollState)
                            .padding(horizontal = OpenSplitTokens.SpaceLG)
                            .padding(top = OpenSplitTokens.SpaceMD, bottom = com.opensplit.ui.components.FloatingNavBarClearance),
                        verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD)
                    ) {

                // Group scope selector: defaults to "All groups", opens a searchable M3E sheet for many groups.
                val selectedGroup = remember(analyticsState.groups, analyticsState.selectedGroupId) {
                    analyticsState.selectedGroupId?.let { id -> analyticsState.groups.find { it.id == id } }
                }
                Surface(
                    onClick = { showGroupPickerSheet = true },
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (selectedGroup != null) {
                            com.opensplit.ui.components.GroupAvatar(
                                name = selectedGroup.name,
                                avatarKey = selectedGroup.avatarKey,
                                size = 40.dp
                            )
                        } else {
                            com.opensplit.ui.components.ShapeAvatar(
                                size = 40.dp,
                                shape = com.opensplit.ui.theme.ShapeCache.expressiveClover,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ) {
                                SymbolIcon(
                                    symbol = OpenSplitIcons.Groups,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedGroup?.name ?: "All groups",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (selectedGroup == null) {
                                    com.opensplit.ui.theme.monoText {
                                        append("Combined across ")
                                        appendMono(analyticsState.groups.size.toString())
                                        append(if (analyticsState.groups.size == 1) " group" else " groups")
                                    }
                                } else {
                                    com.opensplit.ui.theme.monoText {
                                        appendMono(selectedGroup.memberIds.size.toString())
                                        append(if (selectedGroup.memberIds.size == 1) " member · " else " members · ")
                                        append(selectedGroup.currency)
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                        if (selectedGroup != null) {
                            IconButton(
                                onClick = { viewModel.selectGroupScope(null) },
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
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                if (showGroupPickerSheet) {
                    AnalyticsGroupPickerSheet(
                        groups = analyticsState.groups,
                        selectedGroupId = analyticsState.selectedGroupId,
                        onSelectGroup = { gid ->
                            viewModel.selectGroupScope(gid)
                            showGroupPickerSheet = false
                        },
                        onDismiss = { showGroupPickerSheet = false }
                    )
                }

                // Period selection & historical navigation
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Period type: connected button group (single choice)
                    com.opensplit.ui.components.ConnectedChoiceGroup(
                        options = AnalyticsPeriodType.entries.map { it.label },
                        selectedIndex = analyticsState.periodType.ordinal,
                        onSelect = { viewModel.setPeriodType(AnalyticsPeriodType.entries[it]) }
                    )

                    // Historical Navigator (Only when not "All Time")
                    if (analyticsState.periodType != AnalyticsPeriodType.ALL_TIME) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                                    onClick = { viewModel.previousPeriod() },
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
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    onClick = { showPeriodPickerDialog = true },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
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
                                            text = analyticsState.periodLabel,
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

                                IconButton(
                                    onClick = { viewModel.nextPeriod() },
                                    enabled = analyticsState.canGoForward,
                                    shapes = com.opensplit.ui.theme.appIconButtonShapes(),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    SymbolIcon(
                                        symbol = OpenSplitIcons.ArrowForward,
                                        contentDescription = "Next Period",
                                        tint = if (analyticsState.canGoForward) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                    )
                                }
                            }
                        }
                    }
                }

                if (showPeriodPickerDialog) {
                    PeriodPickerDialog(
                        periodType = analyticsState.periodType,
                        selectedMonth = analyticsState.selectedMonth,
                        selectedYear = analyticsState.selectedYear,
                        availableYears = analyticsState.availableYears,
                        onSelectMonthAndYear = { m, y -> viewModel.setMonthAndYear(m, y) },
                        onSelectYear = { y -> viewModel.setYear(y) },
                        onDismiss = { showPeriodPickerDialog = false }
                    )
                }

                // 1. Hero Summary Card (Total Spent)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        // Soft radial ambient light glow without bounded blur edge clipping
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 40.dp, y = (-40).dp)
                                .size(200.dp)
                                .background(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f),
                                            Color.Transparent
                                        )
                                    ),
                                    shape = CircleShape
                                )
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp)
                        ) {
                            Text(
                                text = "Total Spent · ${analyticsState.periodLabel}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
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
                                    fontFamily = com.opensplit.ui.theme.MoneyFontFamily
                                )
                                com.opensplit.ui.components.DigitRoll(
                                    text = spentFormatted,
                                    style = if (heroFontScale >= 1.3f) heroStyle.copy(fontSize = (heroStyle.fontSize.value * 0.85f).sp) else heroStyle,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    contentDescription = "Total spent ${analyticsState.periodLabel} $spentFormatted"
                                )

                                val mom = analyticsState.monthOverMonth
                                // An empty period isn't a "100% drop", so no comparison until there's spending.
                                if (analyticsState.periodType != AnalyticsPeriodType.ALL_TIME && mom != null && analyticsState.monthlySpendTotal > 0.009) {
                                    com.opensplit.ui.components.ExpressiveValuePill(
                                        valueText = "${kotlin.math.abs(mom * 100).toInt()}%",
                                        direction = if (mom >= 0) com.opensplit.ui.components.ValueDirection.Up else com.opensplit.ui.components.ValueDirection.Down,
                                        suffix = analyticsState.comparisonLabel,
                                        containerColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f),
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                }

                // 1b. This month vs last month, and how much of the budgets is used
                if (analyticsState.periodType == AnalyticsPeriodType.MONTH) {
                    val monthBudgets by viewModel.budgets.collectAsStateWithLifecycle()
                    MonthSummaryCard(analyticsState, monthBudgets)
                }

                // 2. Cash Flow Line Chart Card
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
                            .padding(20.dp)
                    ) {
                        val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                        val cashFlowTitle: @Composable () -> Unit = {
                            Text(
                                text = "Cash flow",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        val cashFlowControl: @Composable (Modifier) -> Unit = { mod ->
                            if (analyticsState.periodType == AnalyticsPeriodType.MONTH) {
                                com.opensplit.ui.components.ConnectedChoiceGroup(
                                    options = listOf("Weekly", "Monthly"),
                                    selectedIndex = if (chartMode == "Weekly") 0 else 1,
                                    onSelect = { chartMode = if (it == 0) "Weekly" else "Monthly" },
                                    modifier = mod
                                )
                            } else if (analyticsState.periodType == AnalyticsPeriodType.YEAR) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = "12 Months",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            if (maxWidth < 310.dp || fontScale >= 1.5f) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)
                                ) {
                                    cashFlowTitle()
                                    cashFlowControl(Modifier.fillMaxWidth())
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    cashFlowTitle()
                                    cashFlowControl(Modifier.width(220.dp))
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        val (chartData, chartLabels) = remember(analyticsState, chartMode) {
                            if (analyticsState.periodType == AnalyticsPeriodType.YEAR) {
                                val buckets = analyticsState.monthlyBuckets
                                if (buckets.isNotEmpty()) {
                                    buckets.map { it.amount } to buckets.map { it.monthLabel }
                                } else {
                                    listOf(0.0) to listOf("No data")
                                }
                            } else if (chartMode == "Weekly" && analyticsState.weeklyBuckets.isNotEmpty()) {
                                val weeks = analyticsState.weeklyBuckets
                                weeks.map { it.amount } to weeks.map { it.monthLabel }
                            } else {
                                val buckets = analyticsState.monthlyBuckets
                                if (buckets.isNotEmpty()) {
                                    buckets.map { it.amount } to buckets.map { it.monthLabel }
                                } else {
                                    listOf(0.0) to listOf("No data")
                                }
                            }
                        }

                        CashFlowBarChart(
                            values = chartData,
                            labels = chartLabels,
                            currency = analyticsState.currency,
                            selectedIndex = selectedChartIndex.coerceIn(chartData.indices),
                            onSelect = { selectedChartIndex = it }
                        )
                    }
                }

                // 3. Top Categories Donut Chart Card
                if (analyticsState.categoryBreakdown.isNotEmpty()) {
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
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Top Categories",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.align(Alignment.Start)
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                DonutChart(categories = analyticsState.categoryBreakdown)
                            }

                            Spacer(modifier = Modifier.height(20.dp))

                            // Category Legend List
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                analyticsState.categoryBreakdown.forEach { cat ->
                                    val (_, catColor) = com.opensplit.ui.components.rememberCategoryColors(cat.category)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = catColor,
                                                modifier = Modifier.size(10.dp)
                                            ) {}
                                            Text(
                                                text = cat.category,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        Text(
                                            text = "${(cat.percentage * 100).toInt()}%",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = com.opensplit.ui.theme.MoneyFontFamily,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3b. Local insights (always available) and category budgets
                if (analyticsState.localInsights.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(modifier = Modifier.padding(OpenSplitTokens.SpaceLG), verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)) {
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

                val budgets by viewModel.budgets.collectAsStateWithLifecycle()
                var budgetEditCategory by remember { mutableStateOf<String?>(null) }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(OpenSplitTokens.SpaceLG), verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Monthly budgets", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = { budgetEditCategory = "" }) { Text("Add") }
                        }
                        if (budgets.isEmpty()) {
                            Text("Set a limit per category and watch this month's share fill it up.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        budgets.entries.sortedBy { it.key }.forEach { (cat, limit) ->
                            val spent = analyticsState.categoryBreakdown.firstOrNull { it.category == cat }?.amount ?: 0.0
                            val frac = (spent / limit).coerceIn(0.0, 1.0).toFloat()
                            Column(modifier = Modifier.fillMaxWidth().clickable { budgetEditCategory = cat }) {
                                Row {
                                    Text(cat, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    Text(
                                        com.opensplit.ui.theme.monoText {
                                            appendMono("${analyticsState.currency}${"%,.0f".format(spent)}")
                                            append(" / ")
                                            appendMono("${analyticsState.currency}${"%,.0f".format(limit)}")
                                            if (spent > limit) append(" · over")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (spent > limit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                val (_, catColor) = com.opensplit.ui.components.rememberCategoryColors(cat)
                                androidx.compose.material3.LinearWavyProgressIndicator(
                                    progress = { frac },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics {
                                            progressBarRangeInfo = ProgressBarRangeInfo(frac, 0f..1f)
                                            contentDescription = "$cat budget ${(frac * 100).roundToInt()}% used"
                                        },
                                    color = if (spent > limit) MaterialTheme.colorScheme.error else catColor,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                            }
                        }
                    }
                }
                budgetEditCategory?.let { editing ->
                    var cat by remember(editing) { mutableStateOf(editing.ifBlank { com.opensplit.data.ai.AiService.CATEGORIES.first() }) }
                    var amount by remember(editing) { mutableStateOf(budgets[editing]?.let { "%.0f".format(it) } ?: "5000") }
                    val parsedLimit = amount.toFloatOrNull()?.coerceAtLeast(0f) ?: 0f
                    val sliderMax = kotlin.math.max(50000f, ((parsedLimit / 5000f).toInt() + 1) * 5000f)
                    AlertDialog(
                        onDismissRequest = { budgetEditCategory = null },
                        title = { Text(if (editing.isBlank()) "New budget" else "Edit budget") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)) {
                                if (editing.isBlank()) {
                                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                    formatValue = { v -> "${analyticsState.currency}${CurrencyFormatter.format(v.toDouble(), showSymbol = false)}" }
                                )
                                OutlinedTextField(
                                    value = amount, onValueChange = { v -> amount = v.filter { it.isDigit() || it == '.' } },
                                    label = { Text("Exact limit (${analyticsState.currency})") }, singleLine = true,
                                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {
                            Button(shapes = com.opensplit.ui.theme.appButtonShapes(), enabled = amount.toDoubleOrNull()?.let { it > 0 } == true, onClick = {
                                viewModel.setBudget(cat, amount.toDoubleOrNull()); budgetEditCategory = null
                            }) { Text("Save") }
                        },
                        dismissButton = {
                            Row {
                                if (editing.isNotBlank()) TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = { viewModel.setBudget(editing, null); budgetEditCategory = null }) { Text("Remove") }
                                TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = { budgetEditCategory = null }) { Text("Cancel") }
                            }
                        }
                    )
                }

                // 4. Headline Metrics 2x2 Grid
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

                // 5. AI Insights Card
                if (analyticsState.totalExpenseCount > 0) {
                    com.opensplit.ui.components.AiLocked(unlocked = aiAvailable) {
                        AiInsightsCard(
                            state = insights,
                            onGenerate = { viewModel.generateInsights() }
                        )
                    }
                }

                // 6. Top Expenses List
                if (analyticsState.topExpenses.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Top expenses",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )

                        analyticsState.topExpenses.forEachIndexed { idx, exp ->
                            val (catBg, catFg) = com.opensplit.ui.components.rememberCategoryColors(exp.category)
                            val catIcon = getCategoryIcon(exp.category)

                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(com.opensplit.ui.components.segmentShape(idx, analyticsState.topExpenses.size))
                                    .clickable { onNavigateToExpenseDetail(exp.groupId, exp.id) },
                                headlineContent = {
                                    Text(
                                        text = exp.description,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        text = exp.category.ifEmpty { "General" },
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
                                        text = CurrencyFormatter.format(exp.amount, exp.currency),
                                        fontFamily = com.opensplit.ui.theme.MoneyFontFamily,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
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

/**
 * Spending per week (or month) as labelled bars. Bars, not a smoothed line: each value is a
 * separate bucket, and a curve would suggest spending between them.
 */
@Composable
fun CashFlowBarChart(
    values: List<Double>,
    labels: List<String>,
    currency: String,
    selectedIndex: Int = 0,
    onSelect: (Int) -> Unit = {}
) {
    if (values.all { it <= 0.0 }) {
        Box(modifier = Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
            Text(
                "No spending in this period",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }
    val maxVal = values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
    val c = MaterialTheme.colorScheme
    val currentIndex = selectedIndex.coerceIn(values.indices)
    val selectedLabel = labels.getOrElse(currentIndex) { "" }
    val selectedValue = values.getOrElse(currentIndex) { 0.0 }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val barWidth = (maxWidth / values.size).coerceAtLeast(48.dp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "$selectedLabel · $currency${compactAmount(selectedValue)}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = c.onSurface,
            modifier = Modifier
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).height(190.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            values.forEachIndexed { i, v ->
                val label = labels.getOrElse(i) { "Period ${i + 1}" }
                val isSelected = i == currentIndex
                Column(
                    modifier = Modifier
                        .width(barWidth)
                        .fillMaxHeight()
                        .clip(MaterialTheme.shapes.small)
                        .clickable(
                            role = androidx.compose.ui.semantics.Role.Button,
                            onClickLabel = "Show spending for $label"
                        ) { onSelect(i) }
                        .semantics(mergeDescendants = true) {
                            contentDescription = "$label, $currency${compactAmount(v)}"
                            stateDescription = if (isSelected) "Selected" else "Not selected"
                        }
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    if (v > 0.0) {
                        Text(
                            currency + compactAmount(v),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = com.opensplit.ui.theme.MoneyFontFamily),
                            color = c.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.clearAndSetSemantics {}
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight((0.7f * (v / maxVal)).toFloat())
                            .heightIn(min = 4.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(
                                when {
                                    isSelected -> c.primary
                                    v > 0.0 -> c.primary.copy(alpha = 0.5f)
                                    else -> c.surfaceContainerHighest
                                }
                            )
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) c.primary else c.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
                        modifier = Modifier.clearAndSetSemantics {}
                    )
                }
            }
        }
    }
    }
}

/** Short amount for chart labels: 950, 4.2k, 51k, 1.3M. */
internal fun compactAmount(v: Double): String {
    fun trim(x: Double) = if (x >= 10) "%.0f".format(x) else "%.1f".format(x).removeSuffix(".0")
    return when {
        v >= 1_000_000 -> trim(v / 1_000_000) + "M"
        v >= 1_000 -> trim(v / 1_000) + "k"
        else -> "%.0f".format(v)
    }
}

@Composable
fun DonutChart(categories: List<CategorySpend>, modifier: Modifier = Modifier) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val description = categories.joinToString(", ") { "${it.category} ${(it.percentage * 100).toInt()}%" }
    Canvas(modifier = modifier.size(130.dp).semantics { contentDescription = "Spending by category: $description" }) {
        val strokeWidth = 20.dp.toPx()
        val arcSize = size.width - strokeWidth
        val topLeft = Offset(strokeWidth / 2, strokeWidth / 2)
        val arcRectSize = Size(arcSize, arcSize)

        // Draw track background circle
        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcRectSize,
            style = Stroke(width = strokeWidth)
        )

        var startAngle = -90f
        categories.forEach { cat ->
            val sweepAngle = (cat.percentage * 360f).coerceAtLeast(0f)
            val (_, color) = com.opensplit.ui.components.categoryColors(cat.category, isDark)
            if (sweepAngle > 0f) {
                drawArc(
                    color = color,
                    startAngle = startAngle,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcRectSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                )
                startAngle += sweepAngle
            }
        }
    }
}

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

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AiInsightsCard(
    state: InsightsState,
    onGenerate: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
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

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AnalyticsGroupPickerSheet(
    groups: List<com.opensplit.domain.model.Group>,
    selectedGroupId: String?,
    onSelectGroup: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filteredGroups = remember(groups, query) {
        if (query.isBlank()) groups
        else groups.filter { it.name.contains(query.trim(), ignoreCase = true) }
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
                        val shape = com.opensplit.ui.components.segmentShape(index, pickerEntries.size)
                        Surface(
                            onClick = { onSelectGroup(group?.id) },
                            shape = shape,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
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
                                            text = com.opensplit.ui.theme.monoText {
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
                                        name = group.name,
                                        avatarKey = group.avatarKey,
                                        size = 40.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = group.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = com.opensplit.ui.theme.monoText {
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

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PeriodPickerDialog(
    periodType: AnalyticsPeriodType,
    selectedMonth: Int,
    selectedYear: Int,
    availableYears: List<Int>,
    onSelectMonthAndYear: (Int, Int) -> Unit,
    onSelectYear: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var tempYear by remember { mutableIntStateOf(selectedYear) }
    val monthNames = remember {
        listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    }

    val yearsToDisplay = remember(availableYears, selectedYear) {
        val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val set = (availableYears + listOf(currentYear, currentYear - 1, currentYear - 2, selectedYear)).distinct().sortedDescending()
        set.toList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (periodType == AnalyticsPeriodType.MONTH) "Select Month & Year" else "Select Year",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Year selector
                Text(
                    text = "Year",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                                Text(
                                    y.toString(),
                                    fontFamily = com.opensplit.ui.theme.MoneyFontFamily
                                )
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

                    // 4 rows x 3 columns month grid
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
 * Month summary: your share this month next to last month, the change, and how much of the
 * category budgets this month's spending has used.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MonthSummaryCard(state: AnalyticsUiState, budgets: Map<String, Double>) {
    val symbol = state.currency
    fun money(v: Double) = symbol + CurrencyFormatter.format(v, showSymbol = false)
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Month summary", style = MaterialTheme.typography.titleMedium)
            val summaryTile: @Composable (Int, String, Double, Modifier) -> Unit = { i, label, value, tileMod ->
                com.opensplit.ui.components.ExpressiveStatTile(
                    label = label,
                    value = money(value),
                    highlighted = i == 0,
                    tone = if (i == 0) com.opensplit.ui.components.ExpressiveTone.Primary else com.opensplit.ui.components.ExpressiveTone.Neutral,
                    containerColor = if (i == 0) null else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = tileMod
                )
            }
            val summaryPairs = listOf(state.periodLabel to state.monthlySpendTotal, "Last month" to state.previousPeriodTotal)
            val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth < 280.dp || fontScale >= 1.5f) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        summaryPairs.forEachIndexed { i, (label, value) ->
                            summaryTile(i, label, value, Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        summaryPairs.forEachIndexed { i, (label, value) ->
                            summaryTile(i, label, value, Modifier.weight(1f))
                        }
                    }
                }
            }
            val diff = state.monthlySpendTotal - state.previousPeriodTotal
            if (state.monthlySpendTotal <= 0.009) {
                Text("No spending recorded this month", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (state.previousPeriodTotal > 0.009) {
                Text(
                    when {
                        kotlin.math.abs(diff) < 0.01 -> androidx.compose.ui.text.AnnotatedString("Same as last month")
                        diff > 0 -> com.opensplit.ui.theme.monoText {
                            appendMono(money(diff))
                            append(" more than last month")
                        }
                        else -> com.opensplit.ui.theme.monoText {
                            appendMono(money(-diff))
                            append(" less than last month")
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (diff > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            } else {
                Text("No spending recorded last month", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (budgets.isNotEmpty()) {
                val totalBudget = budgets.values.sum()
                val budgetedSpend = budgets.keys.sumOf { cat -> state.categoryBreakdown.firstOrNull { it.category == cat }?.amount ?: 0.0 }
                val used = (budgetedSpend / totalBudget).coerceAtLeast(0.0)
                val over = budgetedSpend > totalBudget
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row {
                        Text("Budget used", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        Text(
                            "${(used * 100).toInt()}%",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = com.opensplit.ui.theme.MoneyFontFamily),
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
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                    Text(
                        if (over) com.opensplit.ui.theme.monoText {
                            appendMono(money(budgetedSpend - totalBudget))
                            append(" over your ")
                            appendMono(money(totalBudget))
                            append(" budget")
                        } else com.opensplit.ui.theme.monoText {
                            appendMono(money(totalBudget - budgetedSpend))
                            append(" left of ")
                            appendMono(money(totalBudget))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text("Set category budgets below to track how much of them you've used.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
