package com.opensplit.data.splitup

import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.User
import com.opensplit.util.CurrencyFormatter
import kotlin.math.pow
import kotlin.math.roundToLong

data class Reconciliation(
    /** (local, splitup) pairs that are the same expense. */
    val matched: List<Pair<Expense, Expense>> = emptyList(),
    val matchedSettlements: List<Pair<Settlement, Settlement>> = emptyList(),
    val splitupOnly: List<Expense> = emptyList(),
    val splitupOnlySettlements: List<Settlement> = emptyList(),
    val localOnly: List<Expense> = emptyList(),
    val localOnlySettlements: List<Settlement> = emptyList()
)

/** One-time matching of an existing OpenSplit group against its Splitup group, before linking. */
object SplitupReconciler {
    private fun minor(amount: Double, currency: String) =
        (amount * 10.0.pow(CurrencyFormatter.fractionDigits(currency))).roundToLong()

    private fun payers(e: Expense): Map<String, Long> =
        e.multiPayer?.takeIf { it.size > 1 }?.mapValues { minor(it.value, e.currency) } ?: mapOf(e.paidBy to 0L)

    private fun key(e: Expense) = Triple(SplitupMapper.formatDate(e.date), minor(e.amount, e.currency), payers(e))
    private fun key(s: Settlement) = listOf(SplitupMapper.formatDate(s.date), minor(s.amount, s.currency), s.fromUid, s.toUid)

    fun reconcile(
        local: List<Expense>,
        localSettlements: List<Settlement>,
        remote: List<Expense>,
        remoteSettlements: List<Settlement>
    ): Reconciliation {
        val pool = local.filterNot { it.isDeleted }.groupBy(::key).mapValues { it.value.toMutableList() }
        val matched = mutableListOf<Pair<Expense, Expense>>()
        val splitupOnly = mutableListOf<Expense>()
        for (r in remote.filterNot { it.isDeleted }) {
            val candidates = pool[key(r)]
            if (candidates.isNullOrEmpty()) { splitupOnly += r; continue }
            val pick = candidates.firstOrNull { it.description.trim().equals(r.description.trim(), ignoreCase = true) }
                ?: candidates.first()
            candidates.remove(pick)
            matched += pick to r
        }
        val settlementPool = localSettlements.filterNot { it.isDeleted }.groupBy(::key).mapValues { it.value.toMutableList() }
        val matchedSettlements = mutableListOf<Pair<Settlement, Settlement>>()
        val splitupOnlySettlements = mutableListOf<Settlement>()
        for (r in remoteSettlements.filterNot { it.isDeleted }) {
            val pick = settlementPool[key(r)]?.removeFirstOrNull()
            if (pick == null) splitupOnlySettlements += r else matchedSettlements += pick to r
        }
        return Reconciliation(
            matched = matched,
            matchedSettlements = matchedSettlements,
            splitupOnly = splitupOnly,
            splitupOnlySettlements = splitupOnlySettlements,
            localOnly = pool.values.flatten().sortedBy { it.date },
            localOnlySettlements = settlementPool.values.flatten().sortedBy { it.date }
        )
    }

    private fun normalise(name: String) = name.trim().lowercase().replace(Regex("\\s+"), " ")

    /** Splitup person id -> member uid with the same name, or null when nobody matches. */
    fun matchPeople(members: List<User>, splitupPeople: List<Pair<String, String>>): Map<String, String?> {
        val byName = members.groupBy { normalise(it.displayName) }
        return splitupPeople.associate { (id, name) -> id to byName[normalise(name)]?.singleOrNull()?.uid }
    }
}
