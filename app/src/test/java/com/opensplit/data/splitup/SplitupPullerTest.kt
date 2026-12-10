package com.opensplit.data.splitup

import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.SplitupLink
import com.opensplit.domain.model.SplitupRef
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SplitupPullerTest {
    private val people = mapOf("3" to "me", "4" to "zeeshan")
    private val link = SplitupLink(groupId = 20, linkedBy = "me", people = people)

    @Test
    fun firstPullWritesEverythingAndSetsCursor() = runBlocking {
        val s = FakeSplitup().apply { expense(1, "u1"); payment(2, "u1"); act(100, 1) }
        val store = FakeStore()
        val newLink = SplitupPuller(s.call, store).pull("g", link)
        assertEquals(setOf("splitup-1"), store.expenses.keys)
        assertEquals(setOf("splitup-2"), store.settlements.keys)
        assertEquals("zeeshan", store.settlements.getValue("splitup-2").fromUid)
        assertEquals("100", newLink.activityCursor)
    }

    @Test
    fun unchangedItemsAreNotRewritten() = runBlocking {
        val s = FakeSplitup().apply { expense(1, "u1"); act(100, 1) }
        val store = FakeStore()
        val puller = SplitupPuller(s.call, store)
        val l1 = puller.pull("g", link)
        s.calls.clear()
        val writes = store.writes
        puller.pull("g", l1)
        assertEquals(writes, store.writes)
        assertTrue("get_expense" !in s.calls)
    }

    @Test
    fun incrementalPullFetchesOnlyTouchedExpenses() = runBlocking {
        val s = FakeSplitup().apply { expense(1, "u1"); expense(2, "u1"); act(100, 2) }
        val store = FakeStore()
        val puller = SplitupPuller(s.call, store)
        val l1 = puller.pull("g", link)
        s.expense(1, "u2", minor = 4000); s.act(101, 1)
        s.calls.clear()
        val l2 = puller.pull("g", l1)
        assertEquals(listOf("list_activity", "get_expense"), s.calls)
        assertEquals(40.0, store.expenses.getValue("splitup-1").amount, 0.0)
        assertEquals("101", l2.activityCursor)
    }

    @Test
    fun deletedInSplitupIsMarkedDeleted() = runBlocking {
        val s = FakeSplitup().apply { expense(1, "u1"); act(100, 1) }
        val store = FakeStore()
        val puller = SplitupPuller(s.call, store)
        val l1 = puller.pull("g", link)
        s.expense(1, "u2", deleted = true); s.act(101, 1)
        puller.pull("g", l1)
        assertTrue(store.expenses.getValue("splitup-1").isDeleted)
    }

    @Test
    fun missingCursorFallsBackToFullSyncAndCatchesDeletions() = runBlocking {
        val s = FakeSplitup().apply { expense(1, "u1"); expense(2, "u1"); act(100, 2) }
        val store = FakeStore()
        val puller = SplitupPuller(s.call, store)
        val l1 = puller.pull("g", link)
        s.items.remove(2L)
        s.activity.clear(); repeat(250) { s.act(1000L + it, 1) }
        s.expense(1, "u9", minor = 2000)
        puller.pull("g", l1)
        assertEquals(20.0, store.expenses.getValue("splitup-1").amount, 0.0)
        assertTrue(store.expenses.getValue("splitup-2").isDeleted)
    }

    @Test
    fun standInExpenseUpdatesItsSettlementNotAnExpense() = runBlocking {
        val s = FakeSplitup().apply { expense(7, "u1", minor = 25000); act(100, 7) }
        val store = FakeStore()
        store.settlements["local-s"] = Settlement(id = "local-s", fromUid = "zeeshan", toUid = "flame", amount = 250.0,
            splitup = SplitupRef(id = 7, updatedAt = "u0", kind = "standin"))
        SplitupPuller(s.call, store).pull("g", link)
        assertTrue(store.expenses.isEmpty())
        val st = store.settlements.getValue("local-s")
        assertEquals("u1", st.splitup?.updatedAt)
        assertEquals("zeeshan", st.fromUid)
    }

    @Test
    fun localCategoryIsKeptWhenItMapsToTheSameSplitupCategory() = runBlocking {
        val s = FakeSplitup().apply { expense(1, "u2"); act(100, 1) }
        val store = FakeStore()
        store.expenses["splitup-1"] = Expense(id = "splitup-1", category = "Coffee", splitup = SplitupRef(id = 1, updatedAt = "u1"))
        SplitupPuller(s.call, store).pull("g", link)
        assertEquals("Coffee", store.expenses.getValue("splitup-1").category)
    }

    @Test
    fun unknownPeopleAreAddedAsGuestMembers() = runBlocking {
        val s = FakeSplitup().apply { expense(1, "u1"); act(100, 1) }
        val store = FakeStore()
        SplitupPuller(s.call, store).pull("g", link.copy(people = mapOf("3" to "me")))
        assertTrue(store.members.any { it.startsWith("csv-guest:splitup20:") })
    }

    @Test
    fun outboxEntryBlocksOverwriteButStaleFlagDoesNot() = runBlocking {
        val s = FakeSplitup().apply { expense(1, "u2"); expense(2, "u2"); act(100, 1); act(101, 2) }
        val store = FakeStore()
        store.expenses["a"] = Expense(id = "a", description = "Mine", splitup = SplitupRef(id = 1, updatedAt = "u1", pending = "k1"))
        store.expenses["b"] = Expense(id = "b", description = "Stale", splitup = SplitupRef(id = 2, updatedAt = "u1", pending = "old"))
        SplitupPuller(s.call, store) { setOf("a") }.pull("g", link)
        assertEquals("Mine", store.expenses.getValue("a").description)
        assertEquals("E2", store.expenses.getValue("b").description)
    }

    @Test
    fun existingDocKeepsItsIdAndLocalOnlyFields() = runBlocking {
        val s = FakeSplitup().apply { expense(1, "u2"); act(100, 1) }
        val store = FakeStore()
        val recurrence = com.opensplit.domain.model.RecurrenceRule(com.opensplit.domain.model.RecurrenceFrequency.MONTHLY)
        store.expenses["local-1"] = Expense(id = "local-1", recurrence = recurrence, tipAmount = 2.0,
            items = listOf(com.opensplit.domain.model.ExpenseItem("i", "Veg", 5.0)), splitup = SplitupRef(id = 1, updatedAt = "u1"))
        SplitupPuller(s.call, store).pull("g", link)
        assertEquals(setOf("local-1"), store.expenses.keys)
        val e = store.expenses.getValue("local-1")
        assertEquals(recurrence, e.recurrence)
        assertEquals(2.0, e.tipAmount!!, 0.0)
        assertEquals(1, e.items!!.size)
    }

    @Test
    fun incompleteIndexDoesNotDeleteUnseenItems() = runBlocking {
        val s = FakeSplitup().apply { repeat(105) { expense(1L + it, "u1") } }
        val store = FakeStore()
        store.expenses["splitup-105"] = Expense(id = "splitup-105", splitup = SplitupRef(id = 105, updatedAt = "u1"))
        SplitupPuller(s.call, store).pull("g", link)
        assertTrue(!store.expenses.getValue("splitup-105").isDeleted)
    }

    @Test
    fun undonePaymentWithoutSettlementDeletesLocalCopy() = runBlocking {
        val s = FakeSplitup().apply {
            expense(1, "u1")
            payment(2, "u2", deleted = true)
            items.getValue(2).put("settlement", JSONObject.NULL)
            act(100, 1); act(101, 2)
        }
        val store = FakeStore()
        store.settlements["local-2"] = Settlement(id = "local-2", fromUid = "zeeshan", toUid = "me", amount = 5.0,
            splitup = SplitupRef(id = 2, updatedAt = "u1"))
        SplitupPuller(s.call, store).pull("g", link.copy(activityCursor = "100"))
        assertTrue(store.settlements.getValue("local-2").isDeleted)
    }

    @Test
    fun unmatchedRecordedPaymentIsAdoptedNotDuplicated() = runBlocking {
        val s = FakeSplitup().apply { payment(9, "u1", minor = 50000); act(100, 9) }
        val store = FakeStore()
        store.settlements["ls"] = Settlement(id = "ls", fromUid = "zeeshan", toUid = "me", amount = 500.0,
            splitup = SplitupRef(kind = SplitupPuller.RECORDED))
        SplitupPuller(s.call, store).pull("g", link)
        assertEquals(setOf("ls"), store.settlements.keys)
        assertEquals(9L, store.settlements.getValue("ls").splitup?.id)
    }
}
