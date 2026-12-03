package com.opensplit.data.repository

import com.opensplit.domain.logic.FriendMerger
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.repository.ExpenseRepository
import com.opensplit.domain.repository.FriendRepository
import com.opensplit.domain.repository.GroupRepository
import com.opensplit.domain.repository.SettlementRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class FriendRepositoryImpl(
    private val groupRepository: GroupRepository,
    private val expenseRepository: ExpenseRepository,
    private val settlementRepository: SettlementRepository
) : FriendRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getFriendsBalances(userId: String): Flow<Map<String, Map<String, Double>>> {
        return groupRepository.getGroupsForUser(userId).flatMapLatest { groups ->
            if (groups.isEmpty()) return@flatMapLatest flowOf(emptyMap())

            // A list of flows, one for each group, tagged with that group's currency.
            val groupBalancesFlows = groups.map { group ->
                combine(
                    expenseRepository.getExpensesForGroup(group.id),
                    settlementRepository.getSettlementsForGroup(group.id)
                ) { expenses, settlements ->
                    group.currency to FriendMerger.calculatePeerBalances(userId, expenses, settlements)
                }
            }

            // Combine all group balances into one global map, keeping currencies separate.
            combine(groupBalancesFlows) { groupBalancesArray ->
                val globalBalances = mutableMapOf<String, MutableMap<String, Double>>()
                for ((currency, groupBals) in groupBalancesArray) {
                    for ((otherUid, amount) in groupBals) {
                        val row = globalBalances.getOrPut(otherUid) { mutableMapOf() }
                        row[currency] = (row[currency] ?: 0.0) + amount
                    }
                }
                globalBalances.mapValues { it.value.toMap() }
            }
        }
    }
}
