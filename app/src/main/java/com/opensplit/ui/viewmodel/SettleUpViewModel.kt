package com.opensplit.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opensplit.domain.logic.BalanceCalculator
import com.opensplit.domain.model.Activity
import com.opensplit.domain.model.ActivityType
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.SettlementMethod
import com.opensplit.domain.model.User
import com.opensplit.domain.repository.ActivityRepository
import com.opensplit.domain.repository.AuthRepository
import com.opensplit.domain.repository.ExpenseRepository
import com.opensplit.domain.repository.GroupRepository
import com.opensplit.domain.repository.SettlementRepository
import com.opensplit.domain.repository.UserRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SettleUpViewModel(
    private val groupId: String,
    private val suggestedToUid: String?,
    private val suggestedAmount: Double?,
    private val authRepository: AuthRepository,
    private val groupRepository: GroupRepository,
    private val userRepository: UserRepository,
    private val settlementRepository: SettlementRepository,
    private val expenseRepository: ExpenseRepository,
    private val activityRepository: ActivityRepository
) : ViewModel() {

    companion object {
        /** Most-used method among [uid]'s past payments; ties go to the most recent. Null with no history. */
        fun usualMethod(history: List<Settlement>, uid: String): SettlementMethod? =
            history.filter { it.fromUid == uid }
                .sortedByDescending { it.date }
                .groupingBy { it.method }.eachCount()
                .maxByOrNull { it.value }?.key
    }

    private val _members = MutableStateFlow<List<User>>(emptyList())
    val members: StateFlow<List<User>> = _members.asStateFlow()

    private val _currentUserId = MutableStateFlow<String?>(null)
    val currentUserId: StateFlow<String?> = _currentUserId.asStateFlow()

    private val _currency = MutableStateFlow<String>("INR")
    val currency: StateFlow<String> = _currency.asStateFlow()

    private val _groupName = MutableStateFlow<String>("")
    val groupName: StateFlow<String> = _groupName.asStateFlow()

    /** The method this user paid with most often in this group, once there is any history. */
    private val _usualMethod = MutableStateFlow<SettlementMethod?>(null)
    val usualMethod: StateFlow<SettlementMethod?> = _usualMethod.asStateFlow()

    private val _expenses = MutableStateFlow<List<Expense>>(emptyList())
    val expenses: StateFlow<List<Expense>> = _expenses.asStateFlow()

    private val _settlements = MutableStateFlow<List<Settlement>>(emptyList())
    val settlements: StateFlow<List<Settlement>> = _settlements.asStateFlow()

    init {
        viewModelScope.launch {
            val uid = authRepository.getCurrentUserId()
            _currentUserId.value = uid

            val group = groupRepository.getGroup(groupId)
            if (group != null) {
                _groupName.value = group.name
                _currency.value = group.currency
                val loadedMembers = coroutineScope {
                    group.memberIds.map { memberId ->
                        async { userRepository.getUser(memberId) }
                    }.awaitAll().filterNotNull()
                }
                _members.value = loadedMembers
            }

            _expenses.value = expenseRepository.getExpensesForGroup(groupId).first()
            val loadedSettlements = settlementRepository.getSettlementsForGroup(groupId).first()
            _settlements.value = loadedSettlements
            if (uid != null) {
                _usualMethod.value = usualMethod(loadedSettlements, uid)
            }
        }
    }

    fun addSettlement(
        fromUid: String,
        toUid: String,
        amount: Double,
        method: SettlementMethod,
        note: String?,
        onSuccess: (settlementId: String?) -> Unit,
        onFailure: (String) -> Unit = {},
        onWarning: () -> Unit = {}
    ) {
        // Guard against invalid settlements (self-payment or non-positive amount).
        if (fromUid == toUid || amount <= 0) {
            onFailure("Select distinct people and a positive amount")
            return
        }

        viewModelScope.launch {
            try {
                val balanceBefore = BalanceCalculator.pairwiseNet(
                    expenses = expenseRepository.getExpensesForGroup(groupId).first(),
                    settlements = settlementRepository.getSettlementsForGroup(groupId).first(),
                    fromUid = fromUid,
                    toUid = toUid
                )
                val settlement = Settlement(
                    id = java.util.UUID.randomUUID().toString(),
                    groupId = groupId,
                    fromUid = fromUid,
                    toUid = toUid,
                    amount = amount,
                    currency = _currency.value,
                    method = method,
                    note = note,
                    createdBy = _currentUserId.value.orEmpty(),
                    balanceBefore = balanceBefore
                )
                val fromName = _members.value.find { it.uid == fromUid }?.displayName ?: "A member"
                val toName = _members.value.find { it.uid == toUid }?.displayName ?: "B member"
                val groupNameStr = _groupName.value.ifBlank { groupRepository.getGroup(groupId)?.name ?: "Group" }

                val result = settlementRepository.addSettlement(groupId, settlement)
                if (result.isSuccess) {
                    val savedId = result.getOrNull() ?: settlement.id
                    val formatted = com.opensplit.util.CurrencyFormatter.format(amount, _currency.value)
                    try {
                        val activityResult = activityRepository.logActivity(
                            groupId,
                            Activity(
                                type = ActivityType.SETTLEMENT_ADDED,
                                actorUid = fromUid,
                                message = "$fromName paid $formatted to $toName in '$groupNameStr'",
                                relatedExpenseId = savedId
                            )
                        )
                        if (activityResult.isFailure) onWarning()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        onWarning()
                    }
                    onSuccess(savedId)
                } else {
                    onFailure(result.exceptionOrNull()?.message ?: "Couldn't record settlement. Please try again.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onFailure(e.message ?: "Couldn't record settlement. Please try again.")
            }
        }
    }
}
