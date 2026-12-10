package com.opensplit.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opensplit.data.ai.AiFeature
import com.opensplit.di.AppContainer
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Group
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class CategorySpend(
    val category: String,
    val amount: Double,
    val percentage: Float,
    val count: Int = 0
)

data class MonthlyBucket(
    val monthLabel: String,
    val amount: Double
)

data class DailySpendPoint(
    val dayNumber: Int,
    val label: String,
    val amount: Double
)

enum class AnalyticsPeriodType(val label: String) {
    WEEK("Week"),
    MONTH("Month"),
    YEAR("Year"),
    ALL_TIME("All Time")
}

enum class AnalyticsSpendBasis(val label: String) {
    YOUR_SHARE("Your share"),
    PAID_BY_YOU("Paid by you"),
    GROUP_TOTAL("Group total")
}

private data class AnalyticsFilterState(
    val groupId: String? = null,
    val periodType: AnalyticsPeriodType = AnalyticsPeriodType.MONTH,
    val year: Int = Calendar.getInstance().get(Calendar.YEAR),
    val month: Int = Calendar.getInstance().get(Calendar.MONTH),
    val weekOffset: Int = 0,
    val spendBasis: AnalyticsSpendBasis = AnalyticsSpendBasis.YOUR_SHARE,
    val category: String? = null
)

data class AnalyticsUiState(
    val groups: List<Group> = emptyList(),
    val groupDisplayNames: Map<String, String> = emptyMap(),
    val selectedGroupId: String? = null,
    val monthlySpendTotal: Double = 0.0,
    val currency: String = "₹",
    val categoryBreakdown: List<CategorySpend> = emptyList(),
    val monthlyBuckets: List<MonthlyBucket> = emptyList(),
    /** Your share per week of the selected month (days 1–7, 8–14, …); empty outside Month view. */
    val weeklyBuckets: List<MonthlyBucket> = emptyList(),
    /** Daily spending across the selected Month or 7-day Week; empty in Year/All Time. */
    val dailySeries: List<DailySpendPoint> = emptyList(),
    val topExpenses: List<Expense> = emptyList(),
    val categoryFilteredExpenses: List<Expense> = emptyList(),
    val totalExpenseCount: Int = 0,
    /** Number of groups in the current scope. */
    val groupCount: Int = 0,
    /** Distinct people you share groups with, excluding yourself. */
    val peopleCount: Int = 0,
    /** Total value of all expenses in scope (full amounts, not just your share). */
    val totalMoneyTracked: Double = 0.0,
    /** Your share across all expenses in scope. */
    val yourShareTotal: Double = 0.0,
    /** Percentage change vs prior period (+0.15 = +15%); null when prior period had no expenses. */
    val monthOverMonth: Double? = null,
    /** Comparison period total (last week / last month / last year); 0 when none. */
    val previousPeriodTotal: Double = 0.0,
    /** Rule-based takeaways that never need an API key. */
    val localInsights: List<String> = emptyList(),
    /** Active time period type (Week, Month, Year, All Time). */
    val periodType: AnalyticsPeriodType = AnalyticsPeriodType.MONTH,
    /** Selected month (0 = January .. 11 = December). */
    val selectedMonth: Int = Calendar.getInstance().get(Calendar.MONTH),
    /** Selected year (e.g. 2026). */
    val selectedYear: Int = Calendar.getInstance().get(Calendar.YEAR),
    /** Offset in weeks from current week (0 = this week, -1 = last week). */
    val selectedWeekOffset: Int = 0,
    /** Formatted human-readable label for the period (e.g. "December 2026", "Nov 30 – Dec 6"). */
    val periodLabel: String = "This Month",
    /** Context label for comparison pill (e.g. "vs last week", "vs last month", "vs last year"). */
    val comparisonLabel: String = "vs last month",
    /** Selected calculation basis for hero cards, charts, and categories. */
    val spendBasis: AnalyticsSpendBasis = AnalyticsSpendBasis.YOUR_SHARE,
    /** Optional category filter narrowing Top Expenses & Categories drill-down. */
    val selectedCategory: String? = null,
    /** List of all years for which user has expenses or the current year. */
    val availableYears: List<Int> = listOf(Calendar.getInstance().get(Calendar.YEAR)),
    /** Whether the user can navigate to the next period (future guard). */
    val canGoForward: Boolean = false,
    /** True when expenses in scope include a non-default currency converted with fixed rates. */
    val hasMixedCurrencies: Boolean = false
)

/** State of the on-demand AI insights card. */
sealed interface InsightsState {
    data object Idle : InsightsState
    data object Loading : InsightsState
    data class Ready(val insights: List<String>) : InsightsState
    data class Failed(val message: String) : InsightsState
}

class AnalyticsViewModel(private val appContainer: AppContainer) : ViewModel() {

    private val _filters = MutableStateFlow(AnalyticsFilterState())
    val selectedPeriodType: StateFlow<AnalyticsPeriodType> = _filters
        .map { it.periodType }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AnalyticsPeriodType.MONTH)

    val selectedYear: StateFlow<Int> = _filters
        .map { it.year }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Calendar.getInstance().get(Calendar.YEAR))

    val selectedMonth: StateFlow<Int> = _filters
        .map { it.month }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Calendar.getInstance().get(Calendar.MONTH))

    private val retryTrigger = MutableStateFlow(0)

    /** Re-subscribes every upstream flow (pull-to-refresh / error retry). */
    fun retry() { retryTrigger.value++ }

    fun setPeriodType(type: AnalyticsPeriodType) {
        _filters.update { it.copy(periodType = type) }
        resetInsights()
    }

    fun setMonth(month: Int) {
        _filters.update { it.copy(month = month.coerceIn(0, 11)) }
        resetInsights()
    }

    fun setYear(year: Int) {
        _filters.update { it.copy(year = year) }
        resetInsights()
    }

    fun setMonthAndYear(month: Int, year: Int) {
        _filters.update { it.copy(month = month.coerceIn(0, 11), year = year) }
        resetInsights()
    }

    fun setWeekOffset(offset: Int) {
        _filters.update { it.copy(weekOffset = offset.coerceAtMost(0)) }
        resetInsights()
    }

    fun setSpendBasis(basis: AnalyticsSpendBasis) {
        _filters.update { it.copy(spendBasis = basis) }
        resetInsights()
    }

    fun selectCategory(category: String?) {
        _filters.update { cur ->
            cur.copy(category = if (cur.category == category) null else category)
        }
    }

    fun previousPeriod() {
        _filters.update { cur ->
            when (cur.periodType) {
                AnalyticsPeriodType.WEEK -> cur.copy(weekOffset = cur.weekOffset - 1)
                AnalyticsPeriodType.MONTH -> if (cur.month == 0) {
                    cur.copy(month = 11, year = cur.year - 1)
                } else {
                    cur.copy(month = cur.month - 1)
                }
                AnalyticsPeriodType.YEAR -> cur.copy(year = cur.year - 1)
                AnalyticsPeriodType.ALL_TIME -> cur
            }
        }
        resetInsights()
    }

    fun nextPeriod() {
        val now = Calendar.getInstance()
        val curYear = now.get(Calendar.YEAR)
        val curMonth = now.get(Calendar.MONTH)

        _filters.update { cur ->
            when (cur.periodType) {
                AnalyticsPeriodType.WEEK -> if (cur.weekOffset < 0) {
                    cur.copy(weekOffset = cur.weekOffset + 1)
                } else cur
                AnalyticsPeriodType.MONTH -> {
                    if (cur.year < curYear || (cur.year == curYear && cur.month < curMonth)) {
                        if (cur.month == 11) {
                            cur.copy(month = 0, year = cur.year + 1)
                        } else {
                            cur.copy(month = cur.month + 1)
                        }
                    } else cur
                }
                AnalyticsPeriodType.YEAR -> if (cur.year < curYear) cur.copy(year = cur.year + 1) else cur
                AnalyticsPeriodType.ALL_TIME -> cur
            }
        }
        resetInsights()
    }

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val uiState: StateFlow<ScreenState<AnalyticsUiState>> = retryTrigger.flatMapLatest { flow {
        emit(ScreenState.Loading)
        val uid = appContainer.authRepository.getCurrentUserId()
        if (uid == null) {
            emit(ScreenState.Error("User not logged in"))
            return@flow
        }

        // Live: changing the default currency in Settings re-renders the charts.
        val currencyFlow = appContainer.userRepository.getUserFlow(uid)
            .map { it?.defaultCurrency?.ifEmpty { "INR" } ?: "INR" }
            .distinctUntilChanged()
        val groupsFlow = appContainer.groupRepository.getGroupsForUser(uid)

        // Resolve friend names for 1:1 direct groups so the group picker shows unique names.
        val directPeerNamesFlow: Flow<Map<String, String>> = groupsFlow.flatMapLatest { groups ->
            val peerIds = groups.filter { it.isDirect }
                .flatMap { it.memberIds }
                .filter { it != uid }
                .distinct()
            if (peerIds.isEmpty()) {
                flowOf(emptyMap())
            } else {
                combine(
                    peerIds.map { peerId ->
                        appContainer.userRepository.getUserFlow(peerId)
                            .map { user -> peerId to user?.displayName?.takeIf { it.isNotBlank() } }
                    }
                ) { pairs ->
                    pairs.mapNotNull { (id, name) -> name?.let { id to it } }.toMap()
                }
            }
        }

        // Subscribe to expenses only when the group scope changes. Re-subscribing on every filter
        // change (category, period, basis) replays the repositories' initial empty emission, which
        // flashed the "No category expenses" empty state on each tap.
        // drop(1) skips each repository flow's onStart placeholder; its snapshot listener always
        // sends a real list (or empty on error) right after, so the UI never shows a fake empty state.
        val scopedExpensesFlow: Flow<Pair<String?, List<Expense>>> = _filters
            .map { it.groupId }
            .distinctUntilChanged()
            .flatMapLatest { selectedGroup ->
                val expensesFlow: Flow<List<Expense>> = if (selectedGroup != null) {
                    appContainer.expenseRepository.getExpensesForGroup(selectedGroup).drop(1)
                } else {
                    // Only a change in the set of group ids needs new listeners, not renames/edits.
                    groupsFlow.map { groups -> groups.map { it.id } }
                        .distinctUntilChanged()
                        .flatMapLatest { groupIds ->
                            val flows = groupIds.map { appContainer.expenseRepository.getExpensesForGroup(it).drop(1) } +
                                appContainer.expenseRepository.getExpensesForUser(uid).drop(1)
                            combine(flows) { arrays -> arrays.flatMap { it }.distinctBy { it.groupId to it.id } }
                        }
                }
                expensesFlow.map { selectedGroup to it }
            }

        combine(
            combine(groupsFlow, directPeerNamesFlow, currencyFlow, ::Triple),
            _filters,
            scopedExpensesFlow
        ) { (groups, peerNames, currencyCode), filters, (expensesGroupId, expenses) ->
            // Group scope just changed; wait for that group's expenses instead of showing stale ones.
            if (expensesGroupId != filters.groupId) return@combine null
            val selectedGroup = filters.groupId
            val periodType = filters.periodType
            val selYear = filters.year
            val selMonth = filters.month
            val selWeekOffset = filters.weekOffset
            val spendBasis = filters.spendBasis
            val selectedCategory = filters.category
            val currencySymbol = com.opensplit.util.CurrencyFormatter.getCurrencySymbol(currencyCode)

            val groupDisplayNames = groups.associate { group ->
                val display = if (group.isDirect) {
                    val peerId = group.memberIds.firstOrNull { it != uid }
                    val peerName = peerId?.let { peerNames[it] }
                    if (!peerName.isNullOrBlank()) "$peerName (1:1)" else group.name
                } else {
                    group.name
                }
                group.id to display
            }

            fun share(exp: Expense): Double {
                val raw = if (exp.splits.isEmpty()) exp.amount else exp.splits.find { it.uid == uid }?.amount ?: 0.0
                return com.opensplit.util.CurrencyFormatter.convert(raw, exp.currency.ifEmpty { currencyCode }, currencyCode)
            }
            fun inDefault(exp: Expense) = com.opensplit.util.CurrencyFormatter.convert(exp.amount, exp.currency.ifEmpty { currencyCode }, currencyCode)
            fun paidByYou(exp: Expense): Double {
                val rawPaid = if (!exp.multiPayer.isNullOrEmpty()) {
                    exp.multiPayer[uid] ?: 0.0
                } else if (exp.paidBy == uid) {
                    exp.amount
                } else 0.0
                return com.opensplit.util.CurrencyFormatter.convert(rawPaid, exp.currency.ifEmpty { currencyCode }, currencyCode)
            }
            fun metricValue(exp: Expense): Double = when (spendBasis) {
                AnalyticsSpendBasis.YOUR_SHARE -> share(exp)
                AnalyticsSpendBasis.PAID_BY_YOU -> paidByYou(exp)
                AnalyticsSpendBasis.GROUP_TOTAL -> inDefault(exp)
            }

            run {
                val now = Calendar.getInstance()
                val curYear = now.get(Calendar.YEAR)
                val curMonth = now.get(Calendar.MONTH)

                val cal = Calendar.getInstance()
                val expenseYears = expenses.map { exp ->
                    cal.time = exp.date.toDate()
                    cal.get(Calendar.YEAR)
                }
                val minYear = (expenseYears.minOrNull() ?: curYear).coerceAtMost(curYear)
                val availableYears = (minYear..curYear).toList()

                val canGoForward = when (periodType) {
                    AnalyticsPeriodType.WEEK -> selWeekOffset < 0
                    AnalyticsPeriodType.MONTH -> selYear < curYear || (selYear == curYear && selMonth < curMonth)
                    AnalyticsPeriodType.YEAR -> selYear < curYear
                    AnalyticsPeriodType.ALL_TIME -> false
                }

                val (periodExpenses, prevPeriodExpenses, periodLabel, comparisonLabel) = when (periodType) {
                    AnalyticsPeriodType.WEEK -> {
                        val (startMs, endMs) = weekBoundsMillis(now, selWeekOffset)
                        val (prevStartMs, prevEndMs) = weekBoundsMillis(now, selWeekOffset - 1)
                        val current = expenses.filter { exp ->
                            val t = exp.date.toDate().time
                            t in startMs..endMs
                        }
                        val previous = expenses.filter { exp ->
                            val t = exp.date.toDate().time
                            t in prevStartMs..prevEndMs
                        }
                        Quadruple(
                            current,
                            previous,
                            formatWeekRangeLabel(startMs, endMs),
                            "vs last week"
                        )
                    }
                    AnalyticsPeriodType.MONTH -> {
                        val current = expenses.filter { exp ->
                            cal.time = exp.date.toDate()
                            cal.get(Calendar.MONTH) == selMonth && cal.get(Calendar.YEAR) == selYear
                        }
                        val prevMonth = if (selMonth == 0) 11 else selMonth - 1
                        val prevYear = if (selMonth == 0) selYear - 1 else selYear
                        val previous = expenses.filter { exp ->
                            cal.time = exp.date.toDate()
                            cal.get(Calendar.MONTH) == prevMonth && cal.get(Calendar.YEAR) == prevYear
                        }
                        val labelCal = Calendar.getInstance().apply {
                            set(Calendar.YEAR, selYear)
                            set(Calendar.MONTH, selMonth)
                            set(Calendar.DAY_OF_MONTH, 1)
                        }
                        val label = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(labelCal.time)
                        Quadruple(current, previous, label, "vs last month")
                    }
                    AnalyticsPeriodType.YEAR -> {
                        val current = expenses.filter { exp ->
                            cal.time = exp.date.toDate()
                            cal.get(Calendar.YEAR) == selYear
                        }
                        val previous = expenses.filter { exp ->
                            cal.time = exp.date.toDate()
                            cal.get(Calendar.YEAR) == selYear - 1
                        }
                        Quadruple(current, previous, "$selYear", "vs last year")
                    }
                    AnalyticsPeriodType.ALL_TIME -> {
                        Quadruple(expenses, emptyList(), "All Time", "overall")
                    }
                }

                val periodTotal = periodExpenses.sumOf(::metricValue)
                val prevTotal = prevPeriodExpenses.sumOf(::metricValue)
                val changePct = if (prevTotal > 0.009) (periodTotal - prevTotal) / prevTotal else null

                val categoryAmountMap = mutableMapOf<String, Double>()
                val categoryCountMap = mutableMapOf<String, Int>()
                for (exp in periodExpenses) {
                    val value = metricValue(exp)
                    val cat = exp.category.ifEmpty { "General" }
                    if (value > 0.0 || spendBasis == AnalyticsSpendBasis.GROUP_TOTAL) {
                        categoryAmountMap[cat] = (categoryAmountMap[cat] ?: 0.0) + value
                        categoryCountMap[cat] = (categoryCountMap[cat] ?: 0) + 1
                    }
                }

                val categoryList = categoryAmountMap
                    .filter { it.value > 0.001 }
                    .map { (cat, amt) ->
                        val pct = if (periodTotal > 0) (amt / periodTotal).toFloat() else 0f
                        CategorySpend(cat, amt, pct, count = categoryCountMap[cat] ?: 0)
                    }
                    .sortedByDescending { it.amount }

                val effectiveCategory = selectedCategory?.takeIf { cat -> categoryList.any { it.category == cat } }

                val buckets = mutableListOf<MonthlyBucket>()
                when (periodType) {
                    AnalyticsPeriodType.WEEK -> {
                        // 6 trailing weeks ending with the selected week.
                        val shortDate = SimpleDateFormat("MMM d", Locale.getDefault())
                        for (i in 5 downTo 0) {
                            val (wStart, wEnd) = weekBoundsMillis(now, selWeekOffset - i)
                            val total = expenses.filter { it.date.toDate().time in wStart..wEnd }.sumOf(::metricValue)
                            buckets.add(MonthlyBucket(shortDate.format(wStart), total))
                        }
                    }
                    AnalyticsPeriodType.MONTH -> {
                        val monthFormat = SimpleDateFormat("MMM", Locale.getDefault())
                        val c = Calendar.getInstance().apply {
                            set(Calendar.YEAR, selYear)
                            set(Calendar.MONTH, selMonth)
                            set(Calendar.DAY_OF_MONTH, 1)
                        }
                        for (i in 5 downTo 0) {
                            val bucketCal = (c.clone() as Calendar).apply { add(Calendar.MONTH, -i) }
                            val m = bucketCal.get(Calendar.MONTH)
                            val y = bucketCal.get(Calendar.YEAR)
                            val label = monthFormat.format(bucketCal.time)
                            val total = expenses.filter { exp ->
                                cal.time = exp.date.toDate()
                                cal.get(Calendar.MONTH) == m && cal.get(Calendar.YEAR) == y
                            }.sumOf(::metricValue)
                            buckets.add(MonthlyBucket(label, total))
                        }
                    }
                    AnalyticsPeriodType.YEAR -> {
                        val monthFormat = SimpleDateFormat("MMM", Locale.getDefault())
                        val monthCal = Calendar.getInstance().apply { set(Calendar.YEAR, selYear) }
                        for (m in 0..11) {
                            monthCal.set(Calendar.MONTH, m)
                            monthCal.set(Calendar.DAY_OF_MONTH, 1)
                            val label = monthFormat.format(monthCal.time)
                            val total = expenses.filter { exp ->
                                cal.time = exp.date.toDate()
                                cal.get(Calendar.MONTH) == m && cal.get(Calendar.YEAR) == selYear
                            }.sumOf(::metricValue)
                            buckets.add(MonthlyBucket(label, total))
                        }
                    }
                    AnalyticsPeriodType.ALL_TIME -> {
                        for (y in availableYears) {
                            val total = expenses.filter { exp ->
                                cal.time = exp.date.toDate()
                                cal.get(Calendar.YEAR) == y
                            }.sumOf(::metricValue)
                            buckets.add(MonthlyBucket(y.toString(), total))
                        }
                    }
                }

                val weeklyBuckets = if (periodType != AnalyticsPeriodType.MONTH) emptyList() else {
                    val daysInMonth = Calendar.getInstance().apply {
                        set(Calendar.YEAR, selYear); set(Calendar.MONTH, selMonth); set(Calendar.DAY_OF_MONTH, 1)
                    }.getActualMaximum(Calendar.DAY_OF_MONTH)
                    weeklyBuckets(daysInMonth, periodExpenses.map { exp ->
                        cal.time = exp.date.toDate()
                        cal.get(Calendar.DAY_OF_MONTH) to metricValue(exp)
                    })
                }

                val dailySeries = when (periodType) {
                    AnalyticsPeriodType.MONTH -> {
                        val daysInMonth = Calendar.getInstance().apply {
                            set(Calendar.YEAR, selYear); set(Calendar.MONTH, selMonth); set(Calendar.DAY_OF_MONTH, 1)
                        }.getActualMaximum(Calendar.DAY_OF_MONTH)
                        val shortMonth = SimpleDateFormat("MMM", Locale.getDefault()).format(
                            Calendar.getInstance().apply { set(Calendar.MONTH, selMonth); set(Calendar.DAY_OF_MONTH, 1) }.time
                        )
                        dailyMonthSeries(
                            daysInMonth = daysInMonth,
                            shortMonth = shortMonth,
                            dayAmounts = periodExpenses.map { exp ->
                                cal.time = exp.date.toDate()
                                cal.get(Calendar.DAY_OF_MONTH) to metricValue(exp)
                            }
                        )
                    }
                    AnalyticsPeriodType.WEEK -> {
                        val (startMs, _) = weekBoundsMillis(now, selWeekOffset)
                        dailyWeekSeries(
                            weekStartMs = startMs,
                            datedAmounts = periodExpenses.map { exp -> exp.date.toDate().time to metricValue(exp) }
                        )
                    }
                    else -> emptyList()
                }

                val categoryScoped = if (effectiveCategory != null) {
                    periodExpenses.filter { it.category.ifEmpty { "General" } == effectiveCategory }
                } else {
                    periodExpenses
                }
                val topExps = categoryScoped.sortedByDescending { metricValue(it) }.take(6)

                val scopedGroups = if (selectedGroup != null) groups.filter { it.id == selectedGroup } else groups
                val peopleCount = scopedGroups
                    .flatMap { it.memberIds }
                    .filter { it != uid }
                    .distinct()
                    .size

                ScreenState.Success(
                    AnalyticsUiState(
                        groups = groups,
                        groupDisplayNames = groupDisplayNames,
                        selectedGroupId = selectedGroup,
                        monthlySpendTotal = periodTotal,
                        currency = currencySymbol,
                        categoryBreakdown = categoryList,
                        monthlyBuckets = buckets,
                        weeklyBuckets = weeklyBuckets,
                        dailySeries = dailySeries,
                        topExpenses = topExps,
                        categoryFilteredExpenses = categoryScoped.sortedByDescending { it.date.seconds },
                        totalExpenseCount = periodExpenses.size,
                        groupCount = scopedGroups.size,
                        peopleCount = peopleCount,
                        totalMoneyTracked = periodExpenses.sumOf(::inDefault),
                        yourShareTotal = periodExpenses.sumOf(::share),
                        monthOverMonth = changePct,
                        previousPeriodTotal = prevTotal,
                        localInsights = com.opensplit.domain.logic.SpendingInsights.describe(
                            currencySymbol,
                            buckets.map { it.amount },
                            categoryList.map { it.category to it.amount },
                            periodExpenses.sumOf(::inDefault),
                            periodTotal
                        ),
                        periodType = periodType,
                        selectedMonth = selMonth,
                        selectedYear = selYear,
                        selectedWeekOffset = selWeekOffset,
                        periodLabel = periodLabel,
                        comparisonLabel = comparisonLabel,
                        spendBasis = spendBasis,
                        selectedCategory = effectiveCategory,
                        availableYears = availableYears,
                        canGoForward = canGoForward,
                        hasMixedCurrencies = periodExpenses.any { !it.currency.ifBlank { currencyCode }.equals(currencyCode, ignoreCase = true) }
                    )
                )
            }
        }.filterNotNull()
            .collect { emit(it) }
    }
        .catch { e ->
            emit(ScreenState.Error(e.message ?: "Failed to load analytics"))
        } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ScreenState.Loading)

    val budgets: StateFlow<Map<String, Double>> = appContainer.userPreferencesRepository.categoryBudgetsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    fun setBudget(category: String, amount: Double?) {
        viewModelScope.launch { appContainer.userPreferencesRepository.setCategoryBudget(category, amount) }
    }

    fun selectGroupScope(groupId: String?) {
        _filters.update { it.copy(groupId = groupId) }
        resetInsights()
    }

    /** Last AI insights per group and period, kept on disk so they still show offline. */
    private val insightsCache = appContainer.applicationContext.getSharedPreferences("ai_insights", android.content.Context.MODE_PRIVATE)
    private fun insightsKey(): String {
        val f = _filters.value
        return "${f.groupId ?: "all"}|${f.periodType}|${f.year}|${f.month}|${f.weekOffset}|${f.spendBasis}"
    }

    /** Shows the saved insights for the selected group and period, or the "generate" prompt. */
    private fun resetInsights() {
        _insightsState.value = insightsCache.getString(insightsKey(), null)
            ?.split('\n')?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }
            ?.let { InsightsState.Ready(it) } ?: InsightsState.Idle
    }

    private val _insightsState = MutableStateFlow<InsightsState>(InsightsState.Idle)
    val insightsState: StateFlow<InsightsState> = _insightsState.asStateFlow()

    init { resetInsights() }

    val aiAvailable: StateFlow<Boolean> = appContainer.aiService.availability(AiFeature.INSIGHTS)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun generateInsights() {
        val data = (uiState.value as? ScreenState.Success)?.data ?: return
        if (_insightsState.value is InsightsState.Loading) return

        _insightsState.value = InsightsState.Loading
        viewModelScope.launch {
            val summary = buildSummary(data)
            val result = appContainer.aiService.insights(summary)
            if (result != null) insightsCache.edit().putString(insightsKey(), result.joinToString("\n")).apply()
            _insightsState.value = if (result != null) {
                InsightsState.Ready(result)
            } else {
                InsightsState.Failed("Couldn't generate insights right now. Try again.")
            }
        }
    }

    private fun buildSummary(data: AnalyticsUiState): String = buildString {
        val cur = data.currency
        appendLine("Currency: $cur")
        appendLine("Period: ${data.periodLabel} (${data.periodType.label})")
        appendLine("Spend basis: ${data.spendBasis.label}")
        appendLine("Scope: ${if (data.selectedGroupId == null) "all groups" else "a single group"}")
        appendLine("Groups: ${data.groupCount}, people shared with: ${data.peopleCount}")
        appendLine("Expenses in period: ${data.totalExpenseCount}")
        appendLine("Total value tracked: $cur${"%.2f".format(data.totalMoneyTracked)}")
        appendLine("Your total share in period: $cur${"%.2f".format(data.yourShareTotal)}")
        appendLine("Spend by category (${data.spendBasis.label}):")
        data.categoryBreakdown.take(8).forEach {
            appendLine("- ${it.category}: $cur${"%.2f".format(it.amount)} (${(it.percentage * 100).toInt()}%)")
        }
        appendLine("Trend buckets:")
        data.monthlyBuckets.forEach {
            appendLine("- ${it.monthLabel}: $cur${"%.2f".format(it.amount)}")
        }
    }
}

/** Sums (dayOfMonth, amount) pairs into 7-day buckets labelled by day range ("1–7" … "29–31"). */
internal fun weeklyBuckets(daysInMonth: Int, dayAmounts: List<Pair<Int, Double>>): List<MonthlyBucket> {
    val totals = DoubleArray((daysInMonth + 6) / 7)
    dayAmounts.forEach { (day, amount) -> totals[(day - 1).coerceIn(0, daysInMonth - 1) / 7] += amount }
    return totals.mapIndexed { i, t -> MonthlyBucket("${i * 7 + 1}–${minOf((i + 1) * 7, daysInMonth)}", t) }
}

/** Builds a dense 1..[daysInMonth] daily spending series with month-day labels (e.g. "Dec 2"). */
internal fun dailyMonthSeries(
    daysInMonth: Int,
    shortMonth: String,
    dayAmounts: List<Pair<Int, Double>>
): List<DailySpendPoint> {
    val totals = DoubleArray(daysInMonth + 1)
    dayAmounts.forEach { (day, amount) ->
        if (day in 1..daysInMonth) totals[day] += amount
    }
    return (1..daysInMonth).map { d -> DailySpendPoint(dayNumber = d, label = "$shortMonth $d", amount = totals[d]) }
}

/** Builds a 7-day Monday..Sunday series for a week starting at [weekStartMs]. */
internal fun dailyWeekSeries(
    weekStartMs: Long,
    datedAmounts: List<Pair<Long, Double>>,
    locale: Locale = Locale.getDefault()
): List<DailySpendPoint> {
    val dayFmt = SimpleDateFormat("EEE", locale)
    val c = Calendar.getInstance().apply { timeInMillis = weekStartMs }
    return (0 until 7).map { offset ->
        val dayStart = (c.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
        val dayEnd = (dayStart.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        val sum = datedAmounts.filter { it.first in dayStart.timeInMillis..dayEnd.timeInMillis }.sumOf { it.second }
        DailySpendPoint(
            dayNumber = offset + 1,
            label = dayFmt.format(dayStart.time),
            amount = sum
        )
    }
}

/** Returns Monday 00:00:00.000 through Sunday 23:59:59.999 for the week offset from [now]. */
internal fun weekBoundsMillis(now: Calendar, weekOffset: Int): Pair<Long, Long> {
    val start = (now.clone() as Calendar).apply {
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        val dayOfWeek = get(Calendar.DAY_OF_WEEK)
        val daysFromMonday = (dayOfWeek - Calendar.MONDAY + 7) % 7
        add(Calendar.DAY_OF_YEAR, -daysFromMonday + weekOffset * 7)
    }
    val end = (start.clone() as Calendar).apply {
        add(Calendar.DAY_OF_YEAR, 6)
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }
    return start.timeInMillis to end.timeInMillis
}

internal fun formatWeekRangeLabel(startMs: Long, endMs: Long, locale: Locale = Locale.getDefault()): String {
    val startCal = Calendar.getInstance().apply { timeInMillis = startMs }
    val endCal = Calendar.getInstance().apply { timeInMillis = endMs }
    val sameMonth = startCal.get(Calendar.YEAR) == endCal.get(Calendar.YEAR) &&
        startCal.get(Calendar.MONTH) == endCal.get(Calendar.MONTH)
    val sameYear = startCal.get(Calendar.YEAR) == endCal.get(Calendar.YEAR)
    val monthDay = SimpleDateFormat("MMM d", locale)
    val dayOnly = SimpleDateFormat("d", locale)
    val monthDayYear = SimpleDateFormat("MMM d, yyyy", locale)
    return when {
        sameMonth -> "${monthDay.format(startCal.time)}–${dayOnly.format(endCal.time)}, ${endCal.get(Calendar.YEAR)}"
        sameYear -> "${monthDay.format(startCal.time)} – ${monthDay.format(endCal.time)}, ${endCal.get(Calendar.YEAR)}"
        else -> "${monthDayYear.format(startCal.time)} – ${monthDayYear.format(endCal.time)}"
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
