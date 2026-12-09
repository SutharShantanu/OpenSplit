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

class FakeStore : SplitupStore {
    val expenses = mutableMapOf<String, Expense>()
    val settlements = mutableMapOf<String, Settlement>()
    val members = mutableSetOf("me", "zeeshan")
    var writes = 0
    var link: SplitupLink? = null
    override suspend fun expenses(groupId: String) = expenses.values.toList()
    override suspend fun settlements(groupId: String) = settlements.values.toList()
    override suspend fun write(groupId: String, expenses: List<Expense>, settlements: List<Settlement>) {
        if (expenses.isEmpty() && settlements.isEmpty()) return
        writes++
        expenses.forEach { this.expenses[it.id] = it }
        settlements.forEach { this.settlements[it.id] = it }
    }
    override suspend fun removeExpenses(groupId: String, ids: List<String>) { ids.forEach { expenses.remove(it) } }
    override suspend fun ensureMembers(groupId: String, uids: Set<String>) { members += uids }
    override suspend fun saveLink(groupId: String, link: SplitupLink) { this.link = link }
}

/** In-memory Splitup group: expense JSON by id plus an activity feed, newest first. */
class FakeSplitup {
    val items = linkedMapOf<Long, JSONObject>()
    val activity = mutableListOf<JSONObject>()
    val calls = mutableListOf<String>()

    private fun money(minor: Long) = JSONObject().put("currency", "INR").put("minor", minor)
    private fun share(id: Int, name: String, paid: Long, owes: Long) = JSONObject()
        .put("person", JSONObject().put("id", id).put("name", name)).put("paid", money(paid)).put("owes", money(owes))

    fun expense(id: Long, updatedAt: String, minor: Long = 1000, deleted: Boolean = false, date: String = "2026-12-08") {
        items[id] = JSONObject().put("id", id).put("date", date).put("description", "E$id")
            .put("amount", money(minor)).put("category", "food").put("type", "expense")
            .put("group", JSONObject().put("id", 20)).put("updatedAt", updatedAt).put("deleted", deleted)
            .put("shares", JSONArray().put(share(3, "Me", minor, minor / 2)).put(share(4, "Zeeshan", 0, minor - minor / 2)))
            .put("split", JSONObject().put("method", "equal"))
    }

    fun payment(id: Long, updatedAt: String, minor: Long = 500, deleted: Boolean = false) {
        items[id] = JSONObject().put("id", id).put("date", "2026-12-08").put("description", "Payment")
            .put("amount", money(minor)).put("type", "payment").put("group", JSONObject().put("id", 20))
            .put("updatedAt", updatedAt).put("deleted", deleted)
            .put("settlement", JSONObject().put("payer", JSONObject().put("id", 4)).put("payee", JSONObject().put("id", 3)).put("method", "upi"))
    }

    fun act(id: Long, expenseId: Long) { activity.add(0, JSONObject().put("id", id).put("type", "expense_updated").put("expenseId", expenseId)) }

    val call: SplitupCall = { tool, args ->
        calls += tool
        when (tool) {
            "list_activity" -> JSONObject().put("activity", JSONArray(activity.take(args.optInt("limit", 20))))
            "search_expenses" -> {
                val to = args.optString("to").ifBlank { null }
                val list = items.values.filter { !it.optBoolean("deleted") && (to == null || it.getString("date") <= to) }
                    .sortedByDescending { it.getString("date") }.take(args.getInt("limit"))
                JSONObject().put("total", list.size).put("expenses", JSONArray(list))
            }
            "get_expense" -> items.getValue(args.getString("expense_id").toLong())
            else -> error("unexpected $tool")
        }
    }
}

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
}
