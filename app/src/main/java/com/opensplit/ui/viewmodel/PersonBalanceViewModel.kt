package com.opensplit.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.opensplit.di.AppContainer
import com.opensplit.domain.logic.FriendMerger
import com.opensplit.domain.logic.PersonBalanceActions
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Group
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.User
import com.opensplit.util.CurrencyFormatter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.*

data class PersonBalanceUiState(
    val friend: User? = null,
    val currentUserId: String = "",
    val friendAliasIds: Set<String> = emptySet(),
    /** Net balance with this friend per currency; positive = friend owes the user. */
    val balancesByCurrency: Map<String, Double> = emptyMap(),
    val sharedExpenses: List<Expense> = emptyList(),
    val sharedSettlements: List<Settlement> = emptyList(),
    val sharedGroups: List<Group> = emptyList(),
    /** One row per shared group whose own balance requires a payment involving the user. */
    val groupActions: List<PersonBalanceActions.Action> = emptyList(),
    val primaryCurrency: String = "INR"
)

class PersonBalanceViewModel(
    val friendId: String,
    private val appContainer: AppContainer
) : ViewModel() {

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ScreenState<PersonBalanceUiState>> = flow {
        emit(ScreenState.Loading)
        val currentUid = appContainer.authRepository.getCurrentUserId()
        if (currentUid == null) {
            emit(ScreenState.Error("User not logged in"))
            return@flow
        }

        // Combine user's groups to find all aliases for this person, shared groups, and shared expenses
        appContainer.groupRepository.getGroupsForUser(currentUid).flatMapLatest { groups ->
            flow {
                val candidateUids = (groups.flatMap { it.memberIds } + friendId)
                    .distinct()
                    .filter { it != currentUid }
                val candidateUsers = coroutineScope {
                    candidateUids.map { uid -> async { appContainer.userRepository.getUser(uid) } }
                        .awaitAll()
                        .filterNotNull()
                }
                val identity = FriendMerger.resolveIdentity(friendId, candidateUsers)
                val resolvedFriend = identity?.canonicalUser ?: appContainer.userRepository.getUser(friendId)
                val aliasIds = identity?.aliasUids ?: setOf(friendId)
                val names = candidateUsers.associate { user ->
                    user.uid to user.displayName.ifBlank { user.email.ifBlank { user.uid } }
                }
                emit(Triple(resolvedFriend, aliasIds, names))
            }.flatMapLatest { (friendUser, aliasIds, names) ->
                val sharedGroups = groups.filter { g -> g.memberIds.any { it in aliasIds } }
                val sharedGroupIds = sharedGroups.map { it.id }

                if (sharedGroupIds.isEmpty()) {
                    flowOf(
                        ScreenState.Success(
                            PersonBalanceUiState(
                                friend = friendUser,
                                currentUserId = currentUid,
                                friendAliasIds = aliasIds,
                                balancesByCurrency = emptyMap(),
                                sharedExpenses = emptyList(),
                                sharedSettlements = emptyList(),
                                sharedGroups = emptyList(),
                                primaryCurrency = friendUser?.defaultCurrency ?: "INR"
                            )
                        )
                    )
                } else {
                    // Per shared group: (group, expenses, settlements).
                    val groupFlows = sharedGroups.map { group ->
                        combine(
                            appContainer.expenseRepository.getExpensesForGroup(group.id),
                            appContainer.settlementRepository.getSettlementsForGroup(group.id)
                        ) { expenses, settlements -> Triple(group, expenses, settlements) }
                    }
                    combine(groupFlows) { groupData ->
                        val sharedExp = groupData.flatMap { it.second }
                            .filter { !it.isDeleted }
                            .filter { exp ->
                                val relatesToFriend = exp.paidBy in aliasIds ||
                                    exp.splits.any { it.uid in aliasIds } ||
                                    exp.multiPayer?.keys?.any { it in aliasIds } == true
                                val relatesToMe = exp.paidBy == currentUid ||
                                    exp.splits.any { it.uid == currentUid } ||
                                    exp.multiPayer?.containsKey(currentUid) == true
                                relatesToFriend && relatesToMe
                            }
                        val sharedSettlements = groupData.flatMap { it.third }
                            .filter { it.fromUid == currentUid && it.toUid in aliasIds ||
                                it.toUid == currentUid && it.fromUid in aliasIds }
                            .sortedByDescending { it.date }

                        // Pairwise net balance with this friend across all merged aliases, per currency.
                        val balancesByCurrency = mutableMapOf<String, Double>()
                        groupData.forEach { (group, expenses, settlements) ->
                            val currency = group.currency.ifEmpty { "INR" }
                            val peerBalances = FriendMerger.calculatePeerBalances(currentUid, expenses, settlements)
                            val delta = aliasIds.sumOf { peerBalances[it] ?: 0.0 }
                            if (delta != 0.0) balancesByCurrency[currency] = (balancesByCurrency[currency] ?: 0.0) + delta
                        }

                        val groupActions = PersonBalanceActions.compute(
                            currentUid = currentUid,
                            friendUid = friendUser?.uid ?: friendId,
                            friendAliasIds = aliasIds,
                            groups = sharedGroups,
                            ledgers = groupData.associate { (group, expenses, settlements) ->
                                group.id to PersonBalanceActions.Ledger(expenses, settlements)
                            },
                            names = names
                        )

                        ScreenState.Success(
                            PersonBalanceUiState(
                                friend = friendUser,
                                currentUserId = currentUid,
                                friendAliasIds = aliasIds,
                                balancesByCurrency = balancesByCurrency.filterValues { kotlin.math.abs(it) > 0.001 },
                                sharedExpenses = sharedExp.sortedByDescending { it.date },
                                sharedSettlements = sharedSettlements,
                                sharedGroups = sharedGroups,
                                groupActions = groupActions,
                                primaryCurrency = sharedGroups.firstOrNull()?.currency ?: "INR"
                            )
                        )
                    }
                }
            }
        }.collect { emit(it) }
    }.catch { emit(ScreenState.Error(it.message ?: "Failed to load balance")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ScreenState.Loading)

    /** Resolves (creating if needed) the hidden direct group with this friend, then hands back its id. */
    fun openDirectGroup(onReady: (groupId: String?) -> Unit) {
        viewModelScope.launch {
            val me = appContainer.authRepository.getCurrentUserId() ?: return@launch onReady(null)
            val targetUid = (uiState.value as? ScreenState.Success)?.data?.friend?.uid ?: friendId
            val currency = appContainer.userRepository.getUser(me)?.defaultCurrency ?: "INR"
            onReady(appContainer.groupRepository.getOrCreateDirectGroup(me, targetUid, currency).getOrNull()?.id)
        }
    }
}

class PersonBalanceViewModelFactory(
    private val friendId: String,
    private val appContainer: AppContainer
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(PersonBalanceViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return PersonBalanceViewModel(friendId, appContainer) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
