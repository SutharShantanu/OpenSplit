package com.opensplit.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opensplit.di.AppContainer
import com.opensplit.domain.logic.DebtSimplifier
import com.opensplit.domain.logic.FriendMerger
import com.opensplit.domain.model.Activity
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Group
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.User
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class GroupWithBalance(
    val group: Group,
    val balance: Double,
    /** Live (non-deleted) expenses in the group; 0 means "nothing happened here yet". */
    val expenseCount: Int = 0,
    /** Recorded settlements; "Settled" is only claimed when someone actually paid. */
    val settlementCount: Int = 0,
    val totalSpent: Double = 0.0,
    val hasTransactions: Boolean = false,
    val lastActivity: com.google.firebase.Timestamp? = null
)

data class HomeUiState(
    val user: User,
    /** Net balance per currency (currencyCode -> amount); never summed across currencies. */
    val netByCurrency: Map<String, Double>,
    val youAreOwedByCurrency: Map<String, Double> = emptyMap(),
    val youOweByCurrency: Map<String, Double> = emptyMap(),
    val recentGroups: List<GroupWithBalance>,
    val recentActivities: List<Activity>,
    val smartNudge: DebtSimplifier.SettlementSuggestion? = null,
    val nudgeCurrency: String = "INR",
    val nudgeOtherUser: User? = null,
    val allGroups: List<Group> = emptyList()
)

class HomeViewModel(private val appContainer: AppContainer) : ViewModel() {

    private val _dismissedNudgeKeys = MutableStateFlow<Set<String>>(emptySet())

    /** Bumped by [refresh] to tear down and re-create the balance/expense listeners. */
    private val refreshTrigger = MutableStateFlow(0)

    /** True once a state has been shown; a resume refresh must not flash the loading skeleton. */
    @Volatile
    private var hasContent = false

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ScreenState<HomeUiState>> = refreshTrigger
        .flatMapLatest { loadHome() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ScreenState.Loading)

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun loadHome(): Flow<ScreenState<HomeUiState>> = flow {
        if (!hasContent) emit(ScreenState.Loading)
        val currentUserId = appContainer.authRepository.getCurrentUserId()
        if (currentUserId == null) {
            emit(ScreenState.Error("User not authenticated"))
            return@flow
        }

        val userFlow = appContainer.userRepository.getUserFlow(currentUserId)
        val groupsFlow = appContainer.groupRepository.getGroupsForUser(currentUserId)
        val friendBalancesFlow = appContainer.friendRepository.getFriendsBalances(currentUserId)

        combine(userFlow, groupsFlow, friendBalancesFlow, _dismissedNudgeKeys) { user, groups, friendBalances, dismissedKeys ->
            val currentUser = user ?: User(uid = currentUserId, displayName = "User")
            val groupIds = groups.map { it.id }

            // Fetch expenses and settlements for all groups to calculate per-group balances
            val groupBalancesList = groups.map { group ->
                val expensesFlow = appContainer.expenseRepository.getExpensesForGroup(group.id)
                val settlementsFlow = appContainer.settlementRepository.getSettlementsForGroup(group.id)
                combine(expensesFlow, settlementsFlow) { expenses, settlements ->
                    val live = expenses.filter { !it.isDeleted }
                    val groupBal = calculateUserGroupBalance(currentUserId, live, settlements)
                    val hasTransactions = live.isNotEmpty() || settlements.isNotEmpty()
                    val latestExpenseTs = live.maxOfOrNull { it.date }
                    val latestSettlementTs = settlements.maxOfOrNull { it.date }
                    val latestTs = listOfNotNull(latestExpenseTs, latestSettlementTs).maxByOrNull { it.seconds }
                    GroupWithBalance(
                        group = group,
                        balance = groupBal,
                        expenseCount = live.size,
                        settlementCount = settlements.size,
                        totalSpent = live.sumOf { it.amount },
                        hasTransactions = hasTransactions,
                        lastActivity = latestTs
                    )
                }
            }

            val groupBalancesCombined: Flow<List<GroupWithBalance>> = if (groupBalancesList.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(groupBalancesList) { it.toList() }
            }

            val activitiesFlow = appContainer.activityRepository.getActivityForUser(currentUserId, groupIds)

            combine(groupBalancesCombined, activitiesFlow) { groupWithBalances, activities ->
                // Net balance per currency — each group carries its own currency; never sum across them.
                val netByCurrency = groupWithBalances
                    .groupBy { it.group.currency.ifEmpty { "INR" } }
                    .mapValues { entry -> entry.value.sumOf { it.balance } }

                val youAreOwedByCurrency = groupWithBalances
                    .groupBy { it.group.currency.ifEmpty { "INR" } }
                    .mapValues { entry -> entry.value.filter { g -> g.balance > 0.01 }.sumOf { g -> g.balance } }

                val youOweByCurrency = groupWithBalances
                    .groupBy { it.group.currency.ifEmpty { "INR" } }
                    .mapValues { entry -> entry.value.filter { g -> g.balance < -0.01 }.sumOf { g -> kotlin.math.abs(g.balance) } }

                val defaultCurrency = currentUser.defaultCurrency.ifEmpty { "INR" }

                // Every group with the user's balance in it; the Groups tab reads chips from this.
                val sortedGroups = groupWithBalances
                val recentActivities = activities.take(3)

                // Smart nudge: largest outstanding balance with a single friend, in the
                // user's default currency. Merge CSV-guest aliases so canonical friend & net are used.
                val mergedFriends = FriendMerger.mergeBalances(friendBalances) { uid ->
                    appContainer.userRepository.getUser(uid)
                }
                val nudgeCandidates = mergedFriends.mapNotNull { entry ->
                    val friendUid = entry.canonicalUser.uid
                    val amt = entry.balancesByCurrency[defaultCurrency] ?: 0.0
                    when {
                        amt >= 1.0 -> DebtSimplifier.SettlementSuggestion(friendUid, currentUserId, amt)
                        amt <= -1.0 -> DebtSimplifier.SettlementSuggestion(currentUserId, friendUid, -amt)
                        else -> null
                    }
                }.sortedByDescending { it.amount }

                val relevantSuggestion = nudgeCandidates.firstOrNull { !dismissedKeys.contains(nudgeKey(it)) }

                var nudgeOtherUser: User? = null
                if (relevantSuggestion != null) {
                    val otherUid = if (relevantSuggestion.fromUid == currentUserId) relevantSuggestion.toUid else relevantSuggestion.fromUid
                    nudgeOtherUser = mergedFriends.firstOrNull { it.canonicalUser.uid == otherUid }?.canonicalUser
                        ?: appContainer.userRepository.getUser(otherUid)
                }

                val net = netByCurrency[defaultCurrency] ?: 0.0
                val owed = youAreOwedByCurrency[defaultCurrency] ?: 0.0
                val owe = youOweByCurrency[defaultCurrency] ?: 0.0
                val extraCurrencies = (youAreOwedByCurrency.keys + youOweByCurrency.keys + netByCurrency.keys)
                    .distinct()
                    .count { cur ->
                        !cur.equals(defaultCurrency, ignoreCase = true) &&
                            ((youAreOwedByCurrency[cur] ?: 0.0) > 0.01 ||
                                (youOweByCurrency[cur] ?: 0.0) > 0.01 ||
                                kotlin.math.abs(netByCurrency[cur] ?: 0.0) > 0.01)
                    }
                try {
                    com.opensplit.widget.WidgetDataHelper.updateFromDashboard(
                        context = appContainer.applicationContext,
                        isLoggedIn = true,
                        displayName = currentUser.displayName,
                        currencyCode = defaultCurrency,
                        netBalance = net,
                        totalOwed = owed,
                        totalOwe = owe,
                        extraCurrencies = extraCurrencies
                    )
                } catch (e: Exception) {
                    // Non-fatal widget update
                }

                ScreenState.Success(
                    HomeUiState(
                        user = currentUser,
                        netByCurrency = netByCurrency,
                        youAreOwedByCurrency = youAreOwedByCurrency,
                        youOweByCurrency = youOweByCurrency,
                        recentGroups = sortedGroups,
                        recentActivities = recentActivities,
                        smartNudge = relevantSuggestion,
                        nudgeCurrency = defaultCurrency,
                        nudgeOtherUser = nudgeOtherUser,
                        allGroups = groups
                    )
                )
            }
        }.flatMapLatest { it }
            .collect { hasContent = true; emit(it) }
    }.catch { emit(ScreenState.Error(it.message ?: "Failed to load home")) }

    /**
     * Re-subscribes the home flows, e.g. when the app returns to the foreground. Snapshot
     * listeners can be left holding a stale cache while backgrounded; restarting them forces
     * a fresh server read so balances do not keep showing a debt that has already been paid.
     */
    fun refresh() {
        if (uiState.value is ScreenState.Loading) return
        refreshTrigger.value++
    }

    fun dismissNudge(suggestion: DebtSimplifier.SettlementSuggestion) {
        _dismissedNudgeKeys.value = _dismissedNudgeKeys.value + nudgeKey(suggestion)
    }

    // Stable key based on integer minor units so tiny float differences don't re-show a
    // dismissed nudge.
    private fun nudgeKey(s: DebtSimplifier.SettlementSuggestion): String {
        val minor = kotlin.math.round(s.amount * 100).toLong()
        return "${s.fromUid}_${s.toUid}_$minor"
    }

    fun createGroup(name: String, currency: String, avatarKey: String? = null) {
        viewModelScope.launch {
            val uid = appContainer.authRepository.getCurrentUserId() ?: return@launch
            val newGroup = Group(
                name = name,
                currency = currency,
                createdBy = uid,
                memberIds = listOf(uid),
                avatarKey = avatarKey
            )
            // GroupRepositoryImpl.createGroup already logs GROUP_CREATED; logging here too
            // produced the duplicate "created group" rows in the Activity feed.
            appContainer.groupRepository.createGroup(newGroup)
        }
    }

    private fun calculateUserGroupBalance(
        userId: String,
        expenses: List<Expense>,
        settlements: List<Settlement>
    ): Double {
        var net = 0.0
        for (expense in expenses) {
            if (expense.isDeleted) continue
            val payers = mutableMapOf<String, Double>()
            if (expense.multiPayer != null) {
                payers.putAll(expense.multiPayer)
            } else {
                payers[expense.paidBy] = expense.amount
            }

            val userPaid = payers[userId] ?: 0.0
            val userSplit = expense.splits.find { it.uid == userId }?.amount ?: 0.0
            net += (userPaid - userSplit)
        }

        for (settlement in settlements) {
            if (settlement.fromUid == userId) {
                net += settlement.amount
            } else if (settlement.toUid == userId) {
                net -= settlement.amount
            }
        }
        return net
    }
}
