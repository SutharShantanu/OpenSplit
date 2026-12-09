package com.opensplit.data.splitup

import com.google.firebase.Timestamp
import com.opensplit.data.importing.ImportedMember
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.ExpenseSplit
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.SettlementMethod
import com.opensplit.domain.model.SplitType
import com.opensplit.domain.model.SplitupRef
import com.opensplit.util.CurrencyFormatter
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/**
 * Converts between Splitup's JSON and OpenSplit models.
 * Splitup's integer minor units are the truth: pulled amounts come from them, and pushed amounts
 * are rounded to minor units before being written as decimal strings.
 */
object SplitupMapper {
    fun docId(splitupId: Long) = "splitup-$splitupId"

    /** Splitup person id -> OpenSplit uid; an unmapped person becomes a named guest of that Splitup group. */
    private fun uidOf(person: JSONObject, splitupGroup: Long, people: Map<String, String>): String =
        people[person.get("id").toString()]
            ?: ImportedMember.id("splitup$splitupGroup", person.optString("name").ifBlank { "Splitup ${person.get("id")}" })

    private fun major(money: JSONObject?, currency: String): Double =
        BigDecimal.valueOf(money?.optLong("minor") ?: 0L, CurrencyFormatter.fractionDigits(currency)).toDouble()

    /** [amount] rounded to the currency's minor units, as Splitup's decimal string ("1250.50"). */
    fun decimal(amount: Double, currency: String): String =
        BigDecimal.valueOf(amount).setScale(CurrencyFormatter.fractionDigits(currency), java.math.RoundingMode.HALF_UP).toPlainString()

    fun parseDate(date: String): Timestamp =
        Timestamp(Date.from(LocalDate.parse(date).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()))

    fun formatDate(ts: Timestamp): String =
        Instant.ofEpochMilli(ts.toDate().time).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    fun toExpense(json: JSONObject, groupId: String, people: Map<String, String>): Expense {
        val currency = json.getJSONObject("amount").getString("currency")
        val splitupGroup = json.getJSONObject("group").getLong("id")
        val shares = json.optJSONArray("shares") ?: JSONArray()
        val paid = mutableMapOf<String, Double>()
        val splits = mutableListOf<ExpenseSplit>()
        for (i in 0 until shares.length()) {
            val s = shares.getJSONObject(i)
            val uid = uidOf(s.getJSONObject("person"), splitupGroup, people)
            val p = major(s.optJSONObject("paid"), currency)
            if (p != 0.0) paid[uid] = p
            val o = major(s.optJSONObject("owes"), currency)
            if (o != 0.0) splits += ExpenseSplit(uid, o)
        }
        val splitupCategory = json.optString("category", "general")
        return Expense(
            id = docId(json.getLong("id")),
            groupId = groupId,
            description = json.optString("description"),
            amount = major(json.getJSONObject("amount"), currency),
            currency = currency,
            paidBy = if (paid.size == 1) paid.keys.first() else paid.keys.firstOrNull().orEmpty(),
            multiPayer = paid.takeIf { it.size > 1 },
            splitType = when (json.optJSONObject("split")?.optString("method")) {
                "equal" -> SplitType.EQUAL
                "percent" -> SplitType.PERCENTAGE
                "shares" -> SplitType.SHARES
                "items" -> SplitType.ITEMIZED
                else -> SplitType.EXACT
            },
            splits = splits,
            category = toOpenSplitCategory(splitupCategory, null),
            date = parseDate(json.getString("date")),
            notes = json.optString("notes").ifBlank { null },
            isDeleted = json.optBoolean("deleted"),
            splitup = SplitupRef(id = json.getLong("id"), updatedAt = json.optString("updatedAt"), category = splitupCategory)
        )
    }

    fun toSettlement(json: JSONObject, groupId: String, people: Map<String, String>): Settlement {
        val currency = json.getJSONObject("amount").getString("currency")
        val splitupGroup = json.getJSONObject("group").getLong("id")
        val settlement = json.getJSONObject("settlement")
        return Settlement(
            id = docId(json.getLong("id")),
            groupId = groupId,
            fromUid = uidOf(settlement.getJSONObject("payer"), splitupGroup, people),
            toUid = uidOf(settlement.getJSONObject("payee"), splitupGroup, people),
            amount = major(json.getJSONObject("amount"), currency),
            currency = currency,
            date = parseDate(json.getString("date")),
            note = settlement.optString("note").takeUnless { settlement.isNull("note") || it.isBlank() },
            method = when (settlement.optString("method")) {
                "cash" -> SettlementMethod.CASH
                "upi" -> SettlementMethod.UPI
                "bank" -> SettlementMethod.BANK_TRANSFER
                else -> SettlementMethod.OTHER
            },
            isDeleted = json.optBoolean("deleted"),
            splitup = SplitupRef(id = json.getLong("id"), updatedAt = json.optString("updatedAt"))
        )
    }

    private fun payerArgs(e: Expense, toPerson: (String) -> String, into: JSONObject) {
        val payers = e.multiPayer
        if (payers != null && payers.size > 1) {
            into.put("payers", JSONArray(payers.map { (uid, amount) ->
                JSONObject().put("person", toPerson(uid)).put("amount", decimal(amount, e.currency))
            }))
        } else {
            into.put("paid_by", toPerson(payers?.keys?.firstOrNull() ?: e.paidBy))
        }
    }

    private fun splitArgs(e: Expense, toPerson: (String) -> String) = JSONObject()
        .put("method", "exact")
        .put("values", JSONArray(e.splits.filter { it.amount != 0.0 }.map {
            JSONObject().put("person", toPerson(it.uid)).put("value", decimal(it.amount, e.currency))
        }))

    fun addExpenseArgs(e: Expense, group: Long, toPerson: (String) -> String, key: String): JSONObject {
        val a = JSONObject()
            .put("group", group.toString())
            .put("description", e.description)
            .put("amount", decimal(e.amount, e.currency))
            .put("currency", e.currency)
            .put("date", formatDate(e.date))
            .put("category", toSplitupCategory(e.category))
            .put("split", splitArgs(e, toPerson))
            .put("idempotency_key", key)
        e.notes?.takeIf { it.isNotBlank() }?.let { a.put("notes", it) }
        payerArgs(e, toPerson, a)
        return a
    }

    fun editExpenseArgs(old: Expense, new: Expense, splitupId: Long, expectedUpdatedAt: String, toPerson: (String) -> String): JSONObject {
        val a = JSONObject().put("expense_id", splitupId.toString()).put("expected_updated_at", expectedUpdatedAt)
        if (new.description != old.description) a.put("description", new.description)
        if (formatDate(new.date) != formatDate(old.date)) a.put("date", formatDate(new.date))
        if (toSplitupCategory(new.category) != toSplitupCategory(old.category)) a.put("category", toSplitupCategory(new.category))
        if (new.notes != old.notes) a.put("notes", new.notes.orEmpty())
        if (new.amount != old.amount || new.splits != old.splits || new.paidBy != old.paidBy || new.multiPayer != old.multiPayer) {
            a.put("amount", decimal(new.amount, new.currency)).put("split", splitArgs(new, toPerson))
            payerArgs(new, toPerson, a)
        }
        return a
    }

    /**
     * Splitup's `record_payment` only takes payments to or from the signed-in user, so a payment
     * between two other members is sent as a stand-in expense that moves balances the same way.
     */
    fun paymentArgs(
        s: Settlement,
        me: String,
        group: Long,
        toPerson: (String) -> String,
        nameOf: (String) -> String,
        key: String
    ): Pair<String, JSONObject> {
        val amount = decimal(s.amount, s.currency)
        val date = formatDate(s.date)
        if (s.fromUid == me || s.toUid == me) {
            val a = JSONObject()
                .put("person", toPerson(if (s.fromUid == me) s.toUid else s.fromUid))
                .put("group", group.toString())
                .put("direction", if (s.fromUid == me) "i_paid" else "they_paid")
                .put("amount", amount)
                .put("currency", s.currency)
                .put("date", date)
                .put("method", when (s.method) {
                    SettlementMethod.CASH -> "cash"
                    SettlementMethod.UPI -> "upi"
                    SettlementMethod.BANK_TRANSFER -> "bank"
                    SettlementMethod.OTHER -> "other"
                })
                .put("idempotency_key", key)
            s.note?.takeIf { it.isNotBlank() }?.let { a.put("note", it) }
            return "record_payment" to a
        }
        val a = JSONObject()
            .put("group", group.toString())
            .put("description", "Payment: ${nameOf(s.fromUid)} → ${nameOf(s.toUid)}")
            .put("amount", amount)
            .put("currency", s.currency)
            .put("date", date)
            .put("category", "general")
            .put("paid_by", toPerson(s.fromUid))
            .put("split", JSONObject().put("method", "exact").put("values", JSONArray().put(
                JSONObject().put("person", toPerson(s.toUid)).put("value", amount)
            )))
            .put("idempotency_key", key)
        s.note?.takeIf { it.isNotBlank() }?.let { a.put("notes", it) }
        return "add_expense" to a
    }

    private val toSplitup = mapOf(
        "Food" to "food", "Coffee" to "food", "Drinks" to "food",
        "Groceries" to "groceries", "Transport" to "transport", "Rent" to "home",
        "Bills" to "utilities", "Subscriptions" to "utilities", "Travel" to "travel",
        "Shopping" to "shopping", "Gifts" to "shopping", "Entertainment" to "entertainment",
        "Health" to "health", "Fitness" to "health"
    )
    private val toOpenSplit = mapOf(
        "general" to "Other", "food" to "Food", "groceries" to "Groceries", "transport" to "Transport",
        "home" to "Rent", "utilities" to "Bills", "travel" to "Travel", "shopping" to "Shopping",
        "entertainment" to "Entertainment", "health" to "Health"
    )

    fun toSplitupCategory(openSplit: String): String = toSplitup[openSplit] ?: "general"

    /** Keeps [original] (the OpenSplit category before the round-trip) when it still maps to [splitup]. */
    fun toOpenSplitCategory(splitup: String, original: String?): String =
        original?.takeIf { toSplitupCategory(it) == splitup } ?: toOpenSplit[splitup] ?: "Other"
}
