package com.opensplit.domain.logic

import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.ExpenseSplit
import com.opensplit.domain.model.Group
import com.opensplit.domain.model.Settlement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonBalanceActionsTest {

    private val me = "me"
    private val friend = "friend"
    private val carol = "carol"

    private fun group(
        id: String,
        name: String,
        simplifyDebts: Boolean,
        members: List<String> = listOf(me, friend)
    ) = Group(
        id = id,
        name = name,
        memberIds = members,
        currency = "INR",
        simplifyDebts = simplifyDebts
    )

    private fun expense(
        groupId: String,
        paidBy: String,
        amount: Double,
        splits: List<Pair<String, Double>>
    ) = Expense(
        id = "$groupId-${paidBy}-${splits.hashCode()}",
        groupId = groupId,
        amount = amount,
        paidBy = paidBy,
        splits = splits.map { ExpenseSplit(uid = it.first, amount = it.second) }
    )

    @Test
    fun compute_keepsEachGroupAmountSeparate() {
        val trip = group("trip", "Trip", simplifyDebts = false)
        val flat = group("flat", "Flat", simplifyDebts = false)
        val ledgers = mapOf(
            trip.id to PersonBalanceActions.Ledger(
                expenses = listOf(
                    expense(trip.id, me, 300.0, listOf(me to 0.0, friend to 300.0))
                )
            ),
            flat.id to PersonBalanceActions.Ledger(
                expenses = listOf(
                    expense(flat.id, me, 200.0, listOf(me to 0.0, friend to 200.0))
                )
            )
        )

        val actions = PersonBalanceActions.compute(
            currentUid = me,
            friendUid = friend,
            friendAliasIds = setOf(friend),
            groups = listOf(trip, flat),
            ledgers = ledgers
        )

        assertEquals(2, actions.size)
        val tripAction = actions.single { it.group.id == trip.id }
        assertEquals(300.0, tripAction.amount, 0.001)
        assertEquals(friend, tripAction.fromUid)
        assertEquals(me, tripAction.toUid)
        assertFalse(tripAction.isSimplified)

        val flatAction = actions.single { it.group.id == flat.id }
        assertEquals(200.0, flatAction.amount, 0.001)
        assertEquals(friend, flatAction.fromUid)
        assertEquals(me, flatAction.toUid)
    }

    @Test
    fun compute_settledPairsHaveNoAction() {
        val group = group("flat", "Flat", simplifyDebts = false)
        val ledgers = mapOf(
            group.id to PersonBalanceActions.Ledger(
                expenses = listOf(
                    expense(group.id, me, 100.0, listOf(me to 50.0, friend to 50.0))
                ),
                settlements = listOf(
                    Settlement(
                        id = "s1",
                        groupId = group.id,
                        fromUid = friend,
                        toUid = me,
                        amount = 50.0
                    )
                )
            )
        )

        val actions = PersonBalanceActions.compute(
            currentUid = me,
            friendUid = friend,
            friendAliasIds = setOf(friend),
            groups = listOf(group),
            ledgers = ledgers
        )

        assertTrue(actions.isEmpty())
    }

    @Test
    fun compute_simplifiedGroupUsesDirectSuggestion() {
        val group = group("flat", "Flat", simplifyDebts = true)
        val ledgers = mapOf(
            group.id to PersonBalanceActions.Ledger(
                expenses = listOf(
                    expense(group.id, me, 100.0, listOf(me to 0.0, friend to 100.0))
                )
            )
        )

        val action = PersonBalanceActions.compute(
            currentUid = me,
            friendUid = friend,
            friendAliasIds = setOf(friend),
            groups = listOf(group),
            ledgers = ledgers
        ).single()

        assertTrue(action.isSimplified)
        assertTrue(action.isDirectWithFriend)
        assertEquals(friend, action.fromUid)
        assertEquals(me, action.toUid)
        assertEquals(100.0, action.amount, 0.001)
    }

    @Test
    fun compute_simplifiedGroupReportsRoutedSuggestion() {
        val group = group("trip", "Trip", simplifyDebts = true, members = listOf(me, friend, carol))
        val ledgers = mapOf(
            group.id to PersonBalanceActions.Ledger(
                expenses = listOf(
                    expense(
                        group.id,
                        me,
                        200.0,
                        listOf(me to 100.0, friend to 50.0, carol to 50.0)
                    ),
                    expense(group.id, friend, 100.0, listOf(carol to 100.0))
                )
            )
        )

        val action = PersonBalanceActions.compute(
            currentUid = me,
            friendUid = friend,
            friendAliasIds = setOf(friend),
            groups = listOf(group),
            ledgers = ledgers,
            names = mapOf(carol to "Carol")
        ).single()

        assertTrue(action.isSimplified)
        assertFalse(action.isDirectWithFriend)
        assertEquals(carol, action.fromUid)
        assertEquals(me, action.toUid)
        assertEquals(100.0, action.amount, 0.001)
        assertEquals("Carol", action.counterpartyName)
    }

    @Test
    fun compute_resolvesAliasMembersInsideGroup() {
        val aliasId = "friend-guest"
        val group = group("trip", "Trip", simplifyDebts = false, members = listOf(me, aliasId))
        val ledgers = mapOf(
            group.id to PersonBalanceActions.Ledger(
                expenses = listOf(
                    expense(group.id, me, 60.0, listOf(me to 0.0, aliasId to 60.0))
                )
            )
        )

        val action = PersonBalanceActions.compute(
            currentUid = me,
            friendUid = friend,
            friendAliasIds = setOf(friend, aliasId),
            groups = listOf(group),
            ledgers = ledgers,
            names = mapOf(aliasId to "Zeeshan")
        ).single()

        assertEquals(60.0, action.amount, 0.001)
        assertEquals(aliasId, action.fromUid)
        assertEquals(me, action.toUid)
        assertEquals("Zeeshan", action.counterpartyName)
    }
}
