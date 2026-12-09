package com.opensplit.data.splitup

import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.SplitupLink
import org.json.JSONArray
import org.json.JSONObject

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
    val args = mutableListOf<JSONObject>()
    /** Handles write tools in pusher tests. */
    var write: (suspend (String, JSONObject) -> JSONObject?)? = null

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
        this.args += args
        when (tool) {
            "list_activity" -> JSONObject().put("activity", JSONArray(activity.take(args.optInt("limit", 20))))
            "search_expenses" -> {
                val to = args.optString("to").ifBlank { null }
                val list = items.values.filter { !it.optBoolean("deleted") && (to == null || it.getString("date") <= to) }
                    .sortedByDescending { it.getString("date") }.take(args.getInt("limit"))
                JSONObject().put("total", list.size).put("expenses", JSONArray(list))
            }
            "get_expense" -> items.getValue(args.getString("expense_id").toLong())
            else -> write?.invoke(tool, args) ?: error("unexpected $tool")
        }
    }
}

