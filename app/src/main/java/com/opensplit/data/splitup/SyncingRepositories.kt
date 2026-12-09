package com.opensplit.data.splitup

import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.SplitupLink
import com.opensplit.domain.model.SplitupRef
import com.opensplit.domain.repository.ExpenseRepository
import com.opensplit.domain.repository.SettlementRepository
import kotlinx.coroutines.sync.withLock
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

    /** Review list "Send to Splitup": an edit for an already-synced expense, a new add or payment otherwise. */
    suspend fun sendToSplitup(groupId: String, docId: String, isSettlement: Boolean) {
        val store = pusher.store
        val key = newKey()
        if (isSettlement) {
            val s = store.settlements(groupId).firstOrNull { it.id == docId } ?: return
            // Already in Splitup (linked, or recorded and waiting for the next pull to link it).
            if ((s.splitup?.id ?: 0) > 0 || s.splitup?.kind == SplitupPuller.RECORDED) return
            store.write(groupId, emptyList(), listOf(s.copy(splitup = SplitupRef(pending = key))))
            queue(groupId, "pay", docId, key)
        } else {
            val e = store.expenses(groupId).firstOrNull { it.id == docId } ?: return
            val ref = e.splitup
            if (ref != null && ref.id > 0) {
                store.write(groupId, listOf(e.copy(splitup = ref.copy(pending = key, error = null, localOnly = false))), emptyList())
                queue(groupId, "edit", docId, key)
            } else {
                store.write(groupId, listOf(e.copy(splitup = SplitupRef(pending = key))), emptyList())
                queue(groupId, "add", docId, key)
            }
        }
    }

    /** Review list "Keep local only": never pushed again; a Splitup id, if any, is kept so nothing is duplicated. */
    suspend fun keepLocal(groupId: String, docId: String, isSettlement: Boolean) {
        val store = pusher.store
        pusher.outbox.all().filter { it.groupId == groupId && it.docId == docId }.forEach { pusher.outbox.remove(it.key) }
        fun local(ref: SplitupRef?) = (ref ?: SplitupRef()).copy(localOnly = true, pending = null, error = null, conflict = false)
        if (isSettlement) {
            store.settlements(groupId).firstOrNull { it.id == docId }?.let {
                store.write(groupId, emptyList(), listOf(it.copy(splitup = local(it.splitup))))
            }
        } else {
            store.expenses(groupId).firstOrNull { it.id == docId }?.let {
                store.write(groupId, listOf(it.copy(splitup = local(it.splitup))), emptyList())
            }
        }
    }
}

/**
 * One sync pass: push the queue, then pull every linked group. Passes never overlap in this process,
 * so a pull can't import a payment or stand-in that a push is still linking.
 * ponytail: process-wide lock only; two devices of the same creator syncing at once are not coordinated.
 */
class SplitupSyncRunner(
    private val pusher: SplitupPusher,
    private val puller: SplitupPuller,
    private val linkedGroups: suspend () -> List<Pair<String, SplitupLink>>
) {
    suspend fun run() = locked {
        pusher.drain()
        for ((groupId, link) in linkedGroups()) puller.pull(groupId, link)
    }

    companion object {
        private val lock = kotlinx.coroutines.sync.Mutex()
        suspend fun <T> locked(block: suspend () -> T): T = lock.withLock { block() }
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
