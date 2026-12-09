package com.opensplit.data.splitup

import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.SplitupLink
import com.opensplit.domain.model.SplitupRef
import com.opensplit.domain.repository.ExpenseRepository
import com.opensplit.domain.repository.SettlementRepository
import java.util.UUID

/** Decides which local writes go to Splitup: only the linker's own, only in linked groups. */
class SplitupSync(
    val pusher: SplitupPusher,
    private val linkOf: suspend (groupId: String) -> SplitupLink?,
    private val me: () -> String?,
    private val kick: () -> Unit
) {
    suspend fun linkFor(groupId: String): SplitupLink? = linkOf(groupId)?.takeIf { it.linkedBy == me() }

    fun newKey(): String = UUID.randomUUID().toString().replace("-", "")

    fun queue(groupId: String, op: String, docId: String, key: String = newKey()) {
        pusher.outbox.add(OutboxEntry(key, groupId, op, docId))
        kick()
    }
}

class SyncingExpenseRepository(
    private val inner: ExpenseRepository,
    private val sync: SplitupSync
) : ExpenseRepository by inner {

    override suspend fun addExpense(expense: Expense): Result<String> {
        if (expense.splitup?.localOnly == true || sync.linkFor(expense.groupId) == null) return inner.addExpense(expense)
        val key = sync.newKey()
        return inner.addExpense(expense.copy(splitup = SplitupRef(pending = key)))
            .onSuccess { sync.queue(expense.groupId, "add", it, key) }
    }

    override suspend fun updateExpense(expense: Expense, actorUid: String): Result<Unit> {
        val ref = expense.splitup
        if (ref == null || ref.id <= 0 || ref.localOnly || sync.linkFor(expense.groupId) == null) {
            return inner.updateExpense(expense, actorUid)
        }
        val key = sync.newKey()
        return inner.updateExpense(expense.copy(splitup = ref.copy(pending = key, error = null)), actorUid)
            .onSuccess { sync.queue(expense.groupId, "edit", expense.id, key) }
    }

    override suspend fun deleteExpense(groupId: String, expenseId: String): Result<Unit> =
        inner.deleteExpense(groupId, expenseId).onSuccess {
            if (sync.linkFor(groupId) != null) sync.queue(groupId, "delete", expenseId)
        }

    override suspend fun restoreExpense(groupId: String, expenseId: String): Result<Unit> =
        inner.restoreExpense(groupId, expenseId).onSuccess {
            if (sync.linkFor(groupId) != null) sync.queue(groupId, "restore", expenseId)
        }
}

class SyncingSettlementRepository(
    private val inner: SettlementRepository,
    private val sync: SplitupSync
) : SettlementRepository by inner {

    override suspend fun addSettlement(groupId: String, settlement: Settlement): Result<String> {
        if (settlement.splitup?.localOnly == true || sync.linkFor(groupId) == null) return inner.addSettlement(groupId, settlement)
        val key = sync.newKey()
        return inner.addSettlement(groupId, settlement.copy(splitup = SplitupRef(pending = key)))
            .onSuccess { sync.queue(groupId, "pay", it, key) }
    }

    override suspend fun undoSettlement(groupId: String, settlementId: String): Result<Unit> =
        inner.undoSettlement(groupId, settlementId).onSuccess {
            if (sync.linkFor(groupId) != null) sync.queue(groupId, "undo", settlementId)
        }
}
