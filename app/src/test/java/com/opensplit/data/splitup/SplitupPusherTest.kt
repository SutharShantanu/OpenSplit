package com.opensplit.data.splitup

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.opensplit.domain.model.Comment
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.ExpenseSplit
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.SplitupLink
import com.opensplit.domain.model.SplitupRef
import com.opensplit.domain.repository.ExpenseRepository
import com.opensplit.domain.repository.SettlementRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SplitupPusherTest {
    private val people = mapOf("3" to "me", "4" to "zeeshan", "16" to "flame")
    private val link = SplitupLink(groupId = 20, linkedBy = "me", people = people)
    private val dir = ApplicationProvider.getApplicationContext<Context>().filesDir
    private val outboxFile = File(dir, "outbox-${System.nanoTime()}.json")
    private val store = FakeStore()
    private val splitup = FakeSplitup()
    private var nextId = 500L

    /** Inner repositories write into [store], like Firestore would. */
    private val innerExpenses = object : ExpenseRepository {
        override fun getExpensesForGroup(groupId: String) = flowOf(store.expenses.values.toList())
        override fun getExpensesForUser(userId: String) = flowOf(emptyList<Expense>())
        override fun getCommentsForExpense(groupId: String, expenseId: String) = flowOf(emptyList<Comment>())
        override suspend fun addComment(groupId: String, expenseId: String, comment: Comment) = Result.success("c")
        override suspend fun addExpense(expense: Expense): Result<String> {
            val id = expense.id.ifBlank { "local-${store.expenses.size + 1}" }
            store.expenses[id] = expense.copy(id = id); return Result.success(id)
        }
        override suspend fun updateExpense(expense: Expense, actorUid: String): Result<Unit> {
            store.expenses[expense.id] = expense; return Result.success(Unit)
        }
        override suspend fun deleteExpense(groupId: String, expenseId: String): Result<Unit> {
            store.expenses[expenseId] = store.expenses.getValue(expenseId).copy(isDeleted = true); return Result.success(Unit)
        }
        override suspend fun restoreExpense(groupId: String, expenseId: String): Result<Unit> {
            store.expenses[expenseId] = store.expenses.getValue(expenseId).copy(isDeleted = false); return Result.success(Unit)
        }
        override suspend fun purgeExpense(groupId: String, expenseId: String) = Result.success(Unit)
        override fun getDeletedExpensesForGroups(groupIds: List<String>) = flowOf(emptyList<Expense>())
        override suspend fun getDueRecurringExpenses(groupId: String, nowSeconds: Long) = emptyList<Expense>()
    }
    private val innerSettlements = object : SettlementRepository {
        override fun getSettlementsForGroup(groupId: String) = flowOf(store.settlements.values.toList())
        override suspend fun addSettlement(groupId: String, settlement: Settlement): Result<String> {
            val id = settlement.id.ifBlank { "ls-${store.settlements.size + 1}" }
            store.settlements[id] = settlement.copy(id = id); return Result.success(id)
        }
        override suspend fun undoSettlement(groupId: String, settlementId: String): Result<Unit> {
            store.settlements[settlementId] = store.settlements.getValue(settlementId).copy(isDeleted = true); return Result.success(Unit)
        }
    }

    private var me: String? = "me"
    private var groupLink: SplitupLink? = link
    private fun outbox() = SplitupOutbox(outboxFile)
    private fun pusher() = SplitupPusher(splitup.call, store, outbox(), { groupLink }, { mapOf("me" to "Me", "zeeshan" to "Zeeshan Beg", "flame" to "flame lame").getValue(it) })
    private fun sync() = SplitupSync(pusher(), { groupLink }, { me }, {})
    private val expenses get() = SyncingExpenseRepository(innerExpenses, sync())
    private val settlements get() = SyncingSettlementRepository(innerSettlements, sync())

    private val dinner = Expense(groupId = "g", description = "Dinner", amount = 10.0, paidBy = "me",
        splits = listOf(ExpenseSplit("me", 5.0), ExpenseSplit("zeeshan", 5.0)))

    /** Splitup accepts adds: stores the expense under a new id and returns it. */
    private fun acceptAdds() {
        splitup.write = { tool, args ->
            when (tool) {
                "add_expense" -> {
                    val id = nextId++
                    splitup.expense(id, "u-$id", minor = Math.round(args.getString("amount").toDouble() * 100))
                    JSONObject().put("id", id)
                }
                "edit_expense" -> {
                    val id = args.getString("expense_id").toLong()
                    if (args.getString("expected_updated_at") != splitup.items.getValue(id).getString("updatedAt")) {
                        throw SplitupError.Conflict("Expense changed since ${args.getString("expected_updated_at")}")
                    }
                    splitup.items.getValue(id).put("updatedAt", "u-edit").put("description", args.optString("description"))
                    JSONObject().put("id", id)
                }
                "delete_expense" -> {
                    splitup.items.getValue(args.getString("expense_id").toLong()).put("deleted", true).put("updatedAt", "u-del")
                    JSONObject()
                }
                "record_payment" -> {
                    val id = nextId++
                    splitup.payment(id, "u-$id", minor = Math.round(args.getString("amount").toDouble() * 100))
                    JSONObject().put("ok", true)
                }
                "undo_payment" -> {
                    splitup.items.getValue(args.getString("expense_id").toLong()).put("deleted", true)
                    JSONObject()
                }
                else -> null
            }
        }
    }

    @Test
    fun addByLinkerIsQueuedAndAckReplacesTempDoc() = runBlocking {
        acceptAdds()
        val localId = expenses.addExpense(dinner).getOrThrow()
        assertEquals(1, outbox().all().size)
        assertEquals(0, pusher().drain())
        assertEquals(setOf(localId), store.expenses.keys) // never re-keyed: comments and open screens keep working
        val synced = store.expenses.getValue(localId)
        assertNull(synced.splitup?.pending)
        assertEquals(500L, synced.splitup?.id)
        assertEquals("u-500", synced.splitup?.updatedAt)
        assertTrue(outbox().all().isEmpty())
    }

    @Test
    fun addsAreNotQueuedForOthersUnlinkedOrLocalOnly() = runBlocking {
        me = "zeeshan"
        expenses.addExpense(dinner)
        me = "me"; groupLink = null
        expenses.addExpense(dinner)
        groupLink = link
        expenses.addExpense(dinner.copy(splitup = SplitupRef(localOnly = true)))
        assertTrue(outbox().all().isEmpty())
    }

    @Test
    fun retryAfterCrashReusesTheSameKey() = runBlocking {
        var attempt = 0
        splitup.write = { tool, args ->
            if (tool == "add_expense" && attempt++ == 0) throw SplitupError.Network(null)
            acceptAdds(); splitup.write!!(tool, args)
        }
        expenses.addExpense(dinner)
        assertEquals(1, pusher().drain())
        assertEquals(1, outbox().all().single().attempts)
        pusher().drain() // new pusher, as after a process restart
        val keys = splitup.args.filter { it.has("idempotency_key") }.map { it.getString("idempotency_key") }
        assertEquals(2, keys.size)
        assertEquals(1, keys.toSet().size)
    }

    @Test
    fun conflictKeepsUsersEditAndParksIt() = runBlocking {
        acceptAdds()
        splitup.expense(42, "u1")
        store.expenses["splitup-42"] = dinner.copy(id = "splitup-42", splitup = SplitupRef(id = 42, updatedAt = "u1"))
        splitup.items.getValue(42).put("updatedAt", "u2") // a friend edited it in Splitup meanwhile
        expenses.updateExpense(store.expenses.getValue("splitup-42").copy(description = "Mine"))
        pusher().drain()
        val doc = store.expenses.getValue("splitup-42")
        assertEquals("Mine", doc.description)
        assertTrue(doc.splitup!!.conflict)
        assertTrue(outbox().all().single().parked)
    }

    @Test
    fun sendMineResolvesConflict() = runBlocking {
        acceptAdds()
        splitup.expense(42, "u2")
        store.expenses["splitup-42"] = dinner.copy(id = "splitup-42", splitup = SplitupRef(id = 42, updatedAt = "u1"))
        expenses.updateExpense(store.expenses.getValue("splitup-42").copy(description = "Mine"))
        pusher().drain()
        pusher().resolveConflict("g", "splitup-42", keepMine = true)
        pusher().drain()
        assertEquals("Mine", splitup.items.getValue(42).getString("description"))
        assertFalse(store.expenses.getValue("splitup-42").splitup!!.conflict)
    }

    @Test
    fun networkErrorKeepsEntry() = runBlocking {
        splitup.write = { _, _ -> throw SplitupError.Network(null) }
        expenses.addExpense(dinner)
        assertEquals(1, pusher().drain())
    }

    @Test
    fun validationErrorMarksNotSynced() = runBlocking {
        splitup.write = { _, _ -> throw SplitupError.Validation("bad split") }
        val id = expenses.addExpense(dinner).getOrThrow()
        assertEquals(0, pusher().drain())
        assertEquals("bad split", store.expenses.getValue(id).splitup?.error)
    }

    @Test
    fun deleteIsPushed() = runBlocking {
        acceptAdds()
        splitup.expense(42, "u1")
        store.expenses["splitup-42"] = dinner.copy(id = "splitup-42", splitup = SplitupRef(id = 42, updatedAt = "u1"))
        expenses.deleteExpense("g", "splitup-42")
        pusher().drain()
        assertTrue(splitup.items.getValue(42).getBoolean("deleted"))
    }

    @Test
    fun paymentWithMeUsesRecordPaymentAndLinksTheRow() = runBlocking {
        acceptAdds()
        val id = settlements.addSettlement("g", Settlement(groupId = "g", fromUid = "zeeshan", toUid = "me", amount = 5.0)).getOrThrow()
        pusher().drain()
        assertTrue("record_payment" in splitup.calls)
        assertEquals(500L, store.settlements.getValue(id).splitup?.id)
        settlements.undoSettlement("g", id)
        pusher().drain()
        assertTrue("undo_payment" in splitup.calls)
    }

    @Test
    fun paymentBetweenOthersIsStandInAndUndoDeletesIt() = runBlocking {
        acceptAdds()
        val id = settlements.addSettlement("g", Settlement(groupId = "g", fromUid = "zeeshan", toUid = "flame", amount = 2.5)).getOrThrow()
        pusher().drain()
        val ref = store.settlements.getValue(id).splitup!!
        assertEquals("standin", ref.kind)
        assertEquals(500L, ref.id)
        settlements.undoSettlement("g", id)
        pusher().drain()
        assertTrue(splitup.items.getValue(500).getBoolean("deleted"))
    }

    @Test
    fun pullDoesNotOverwritePendingLocalEdit() = runBlocking {
        splitup.expense(42, "u2"); splitup.act(100, 42)
        store.expenses["splitup-42"] = dinner.copy(id = "splitup-42", description = "Mine",
            splitup = SplitupRef(id = 42, updatedAt = "u1", pending = "k1"))
        outbox().add(OutboxEntry("k1", "g", "edit", "splitup-42"))
        SplitupPuller(splitup.call, store) { g -> outbox().all().filter { it.groupId == g }.map { it.docId }.toSet() }.pull("g", link)
        assertEquals("Mine", store.expenses.getValue("splitup-42").description)
    }

    @Test
    fun editSendsEveryField() = runBlocking {
        acceptAdds()
        splitup.expense(42, "u1")
        store.expenses["splitup-42"] = dinner.copy(id = "splitup-42", category = "Food", notes = "x", splitup = SplitupRef(id = 42, updatedAt = "u1"))
        expenses.updateExpense(store.expenses.getValue("splitup-42").copy(category = "Other", notes = null))
        pusher().drain()
        val args = splitup.args.last { it.has("expected_updated_at") }
        assertEquals("general", args.getString("category"))
        assertEquals("", args.getString("notes"))
        assertTrue(args.has("date") && args.has("amount") && args.has("split") && args.has("description"))
    }

    @Test
    fun missingLinkKeepsEntries() = runBlocking {
        acceptAdds()
        expenses.addExpense(dinner)
        groupLink = null
        assertEquals(1, pusher().drain())
    }

    @Test
    fun unexpectedErrorDoesNotBlockLaterEntriesAndParksAfterThreeTries() = runBlocking {
        acceptAdds()
        val bad = settlements.addSettlement("g", Settlement(groupId = "g", fromUid = "zeeshan", toUid = "me", amount = 5.0)).getOrThrow()
        val good = expenses.addExpense(dinner).getOrThrow()
        val accept = splitup.write!!
        splitup.write = { tool, args -> if (tool == "record_payment") throw IllegalStateException("odd response") else accept(tool, args) }
        pusher().drain()
        assertEquals(500L, store.expenses.getValue(good).splitup?.id)
        pusher().drain(); pusher().drain()
        assertTrue(outbox().all().none { it.docId == bad && !it.parked })
        assertEquals("odd response", store.settlements.getValue(bad).splitup?.error)
    }

    @Test
    fun unmatchedPaymentIsMarkedRecordedNotResent() = runBlocking {
        splitup.write = { tool, _ -> if (tool == "record_payment") JSONObject() else null } // recorded, but never shows up in search
        val id = settlements.addSettlement("g", Settlement(groupId = "g", fromUid = "zeeshan", toUid = "me", amount = 5.0)).getOrThrow()
        pusher().drain()
        assertEquals(SplitupPuller.RECORDED, store.settlements.getValue(id).splitup?.kind)
        sync().sendToSplitup("g", id, isSettlement = true)
        assertTrue(outbox().all().isEmpty())
        assertEquals(1, splitup.calls.count { it == "record_payment" })
    }

    @Test
    fun sendOnSyncedExpenseQueuesEditNotAdd() = runBlocking {
        splitup.expense(42, "u1")
        store.expenses["splitup-42"] = dinner.copy(id = "splitup-42", splitup = SplitupRef(id = 42, updatedAt = "u1", error = "bad"))
        sync().sendToSplitup("g", "splitup-42", isSettlement = false)
        assertEquals("edit", outbox().all().single().op)
        assertEquals(42L, store.expenses.getValue("splitup-42").splitup?.id)
        sync().keepLocal("g", "splitup-42", isSettlement = false)
        assertEquals(42L, store.expenses.getValue("splitup-42").splitup?.id)
        assertTrue(store.expenses.getValue("splitup-42").splitup!!.localOnly)
    }

    @Test
    fun syncRunsNeverOverlap() = runBlocking {
        val order = mutableListOf<String>()
        splitup.write = { tool, _ ->
            if (tool == "add_expense") { order += "push-start"; kotlinx.coroutines.delay(200); order += "push-end"; JSONObject().put("id", 7L).also { splitup.expense(7, "u7") } } else null
        }
        expenses.addExpense(dinner)
        val runner = SplitupSyncRunner(pusher(), SplitupPuller({ t, a -> if (t == "list_activity") order += "pull"; splitup.call(t, a) }, store)) {
            listOf("g" to link)
        }
        kotlinx.coroutines.coroutineScope {
            launch { runner.run() }
            launch { kotlinx.coroutines.delay(50); runner.run() }
        }
        assertEquals(listOf("push-start", "push-end", "pull", "pull"), order)
    }
}
