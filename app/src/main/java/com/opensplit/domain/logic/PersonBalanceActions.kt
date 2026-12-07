package com.opensplit.domain.logic

import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Group
import com.opensplit.domain.model.Settlement
import kotlin.math.abs
import kotlin.math.round

/**
 * One actionable payment for the current user within a single shared group.
 *
 * When the group simplifies debts, [fromUid]/[toUid] come from that group's
 * suggestions (which may route through a member other than the person being viewed).
 * Otherwise they are the net pairwise debt between the two people.
 */
object PersonBalanceActions {

    private const val EPSILON = 0.01

    data class Ledger(
        val expenses: List<Expense> = emptyList(),
        val settlements: List<Settlement> = emptyList()
    )

    data class Action(
        val group: Group,
        val currency: String,
        val amount: Double,
        val fromUid: String,
        val toUid: String,
        val counterpartyName: String?,
        val isDirectWithFriend: Boolean,
        val isSimplified: Boolean
    )

    fun compute(
        currentUid: String,
        friendUid: String,
        friendAliasIds: Set<String>,
        groups: List<Group>,
        ledgers: Map<String, Ledger>,
        names: Map<String, String> = emptyMap()
    ): List<Action> {
        val aliases = friendAliasIds + friendUid
        return groups.mapNotNull { group ->
            val ledger = ledgers[group.id] ?: return@mapNotNull null
            val currency = group.currency.ifEmpty { "INR" }

            if (group.simplifyDebts) {
                val suggestions = BalanceCalculator.settlementSuggestions(
                    ledger.expenses,
                    ledger.settlements,
                    simplify = true
                )
                val direct = suggestions.firstOrNull { suggestion ->
                    (suggestion.fromUid == currentUid && suggestion.toUid in aliases) ||
                        (suggestion.toUid == currentUid && suggestion.fromUid in aliases)
                }
                val suggestion = direct
                    ?: suggestions.firstOrNull { it.fromUid == currentUid || it.toUid == currentUid }
                    ?: return@mapNotNull null
                val counterpartyUid = if (suggestion.fromUid == currentUid) {
                    suggestion.toUid
                } else {
                    suggestion.fromUid
                }
                Action(
                    group = group,
                    currency = currency,
                    amount = suggestion.amount,
                    fromUid = suggestion.fromUid,
                    toUid = suggestion.toUid,
                    counterpartyName = names[counterpartyUid],
                    isDirectWithFriend = counterpartyUid in aliases,
                    isSimplified = true
                )
            } else {
                val peerBalances = FriendMerger.calculatePeerBalances(
                    currentUid,
                    ledger.expenses,
                    ledger.settlements
                )
                val net = aliases.sumOf { peerBalances[it] ?: 0.0 }
                if (abs(net) < EPSILON) return@mapNotNull null

                val friendInGroup = group.memberIds.firstOrNull { it in aliases }
                    ?: group.memberIds.firstOrNull { it == friendUid }
                    ?: friendUid
                val friendOwes = net > 0
                Action(
                    group = group,
                    currency = currency,
                    amount = roundToTwoDecimals(abs(net)),
                    fromUid = if (friendOwes) friendInGroup else currentUid,
                    toUid = if (friendOwes) currentUid else friendInGroup,
                    counterpartyName = names[friendInGroup] ?: names[friendUid],
                    isDirectWithFriend = true,
                    isSimplified = false
                )
            }
        }
    }

    private fun roundToTwoDecimals(value: Double): Double = round(value * 100) / 100.0
}
