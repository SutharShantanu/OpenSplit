package com.opensplit.data.splitup

import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.ExpenseSplit
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.SettlementMethod
import com.opensplit.domain.model.SplitType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SplitupMapperTest {
    private val people = mapOf("3" to "me", "4" to "zeeshan", "16" to "flame")
    private val toPerson = { uid: String -> people.entries.first { it.value == uid }.key }
    private val names = mapOf("me" to "Shantanu", "zeeshan" to "Zeeshan Beg", "flame" to "flame lame")

    private fun money(minor: Long, currency: String = "INR") = JSONObject().put("currency", currency).put("minor", minor)
    private fun share(id: Int, paid: Long, owes: Long, currency: String = "INR") = JSONObject()
        .put("person", JSONObject().put("id", id).put("name", "P$id"))
        .put("paid", money(paid, currency)).put("owes", money(owes, currency))

    private fun expenseJson(
        shares: List<JSONObject>,
        total: Long,
        currency: String = "INR",
        method: String = "equal",
        deleted: Boolean = false
    ) = JSONObject()
        .put("id", 373).put("date", "2026-12-08").put("description", "Milk paneer")
        .put("amount", money(total, currency)).put("category", "food").put("type", "expense")
        .put("group", JSONObject().put("id", 6)).put("updatedAt", "2026-12-08T16:39:13.050Z")
        .put("deleted", deleted).put("shares", JSONArray(shares))
        .put("split", JSONObject().put("method", method))

    @Test
    fun thirdsKeepSplitupMinorUnitsExactly() {
        val e = SplitupMapper.toExpense(
            expenseJson(listOf(share(3, 10000, 3334), share(4, 0, 3333), share(16, 0, 3333)), 10000), "g1", people
        )
        assertEquals("splitup-373", e.id)
        assertEquals(100.0, e.amount, 0.0)
        assertEquals(listOf(33.34, 33.33, 33.33), e.splits.map { it.amount })
        assertEquals(10000L, e.splits.sumOf { Math.round(it.amount * 100) })
        assertEquals("me", e.paidBy)
        assertNull(e.multiPayer)
        assertEquals(SplitType.EQUAL, e.splitType)
        assertEquals(373L, e.splitup?.id)
        assertEquals("2026-12-08T16:39:13.050Z", e.splitup?.updatedAt)
        assertEquals("2026-12-08", SplitupMapper.formatDate(e.date))
    }

    @Test
    fun zeroDigitCurrency() {
        val e = SplitupMapper.toExpense(expenseJson(listOf(share(3, 1000, 1000, "JPY")), 1000, "JPY"), "g1", people)
        assertEquals(1000.0, e.amount, 0.0)
        assertEquals("1000", SplitupMapper.decimal(1000.0, "JPY"))
    }

    @Test
    fun pushAmountsAreExactDecimalStrings() {
        assertEquals("33.33", SplitupMapper.decimal(33.33, "INR"))
        assertEquals("0.10", SplitupMapper.decimal(0.1, "INR"))
        assertEquals("1250.50", SplitupMapper.decimal(1250.5, "INR"))
    }

    @Test
    fun severalPayersBecomeMultiPayer() {
        val e = SplitupMapper.toExpense(
            expenseJson(listOf(share(3, 600, 500), share(4, 400, 500)), 1000, method = "exact"), "g1", people
        )
        assertEquals(mapOf("me" to 6.0, "zeeshan" to 4.0), e.multiPayer)
        assertEquals(SplitType.EXACT, e.splitType)
    }

    @Test
    fun deletedFlagMaps() {
        assertTrue(SplitupMapper.toExpense(expenseJson(listOf(share(3, 100, 100)), 100, deleted = true), "g1", people).isDeleted)
    }

    @Test
    fun unknownPersonBecomesGuest() {
        val e = SplitupMapper.toExpense(expenseJson(listOf(share(3, 100, 50), share(99, 0, 50)), 100), "g1", people)
        assertTrue(e.splits[1].uid.startsWith("csv-guest:splitup6:"))
    }

    @Test
    fun paymentBecomesSettlement() {
        val json = JSONObject().put("id", 338).put("date", "2026-12-04").put("type", "payment")
            .put("amount", money(100000)).put("group", JSONObject().put("id", 6))
            .put("updatedAt", "u1").put("deleted", false)
            .put("settlement", JSONObject()
                .put("payer", JSONObject().put("id", 16)).put("payee", JSONObject().put("id", 3))
                .put("method", "upi").put("note", "rent"))
        val s = SplitupMapper.toSettlement(json, "g1", people)
        assertEquals("splitup-338", s.id)
        assertEquals("flame", s.fromUid)
        assertEquals("me", s.toUid)
        assertEquals(1000.0, s.amount, 0.0)
        assertEquals(SettlementMethod.UPI, s.method)
        assertEquals("rent", s.note)
        assertEquals(338L, s.splitup?.id)
    }

    @Test
    fun addExpenseArgsUseExactSplit() {
        val e = Expense(
            description = "Dinner", amount = 100.0, currency = "INR", paidBy = "me", category = "Coffee",
            splits = listOf(ExpenseSplit("me", 33.34), ExpenseSplit("zeeshan", 33.33), ExpenseSplit("flame", 33.33))
        )
        val a = SplitupMapper.addExpenseArgs(e, 20, toPerson, "key-12345678")
        assertEquals("20", a.getString("group"))
        assertEquals("100.00", a.getString("amount"))
        assertEquals("3", a.getString("paid_by"))
        assertEquals("food", a.getString("category"))
        assertEquals("key-12345678", a.getString("idempotency_key"))
        val split = a.getJSONObject("split")
        assertEquals("exact", split.getString("method"))
        assertEquals("33.34", split.getJSONArray("values").getJSONObject(0).getString("value"))
        assertEquals("16", split.getJSONArray("values").getJSONObject(2).getString("person"))
    }

    @Test
    fun multiPayerPushUsesPayers() {
        val e = Expense(amount = 10.0, multiPayer = mapOf("me" to 6.0, "zeeshan" to 4.0),
            splits = listOf(ExpenseSplit("me", 5.0), ExpenseSplit("zeeshan", 5.0)))
        val a = SplitupMapper.addExpenseArgs(e, 20, toPerson, "key-12345678")
        assertFalse(a.has("paid_by"))
        assertEquals(2, a.getJSONArray("payers").length())
    }

    @Test
    fun editArgsCarryOnlyChangedFields() {
        val old = Expense(description = "A", amount = 10.0, paidBy = "me", splits = listOf(ExpenseSplit("me", 10.0)))
        val a = SplitupMapper.editExpenseArgs(old, old.copy(description = "B"), 373, "u1", toPerson)
        assertEquals("373", a.getString("expense_id"))
        assertEquals("u1", a.getString("expected_updated_at"))
        assertEquals("B", a.getString("description"))
        assertFalse(a.has("amount"))
        assertFalse(a.has("split"))
    }

    @Test
    fun paymentInvolvingMeUsesRecordPayment() {
        val s = Settlement(fromUid = "me", toUid = "zeeshan", amount = 500.0, method = SettlementMethod.BANK_TRANSFER)
        val (tool, a) = SplitupMapper.paymentArgs(s, "me", 20, toPerson, names::getValue, "key-12345678")
        assertEquals("record_payment", tool)
        assertEquals("i_paid", a.getString("direction"))
        assertEquals("4", a.getString("person"))
        assertEquals("bank", a.getString("method"))
        assertEquals("500.00", a.getString("amount"))
        val (_, b) = SplitupMapper.paymentArgs(s.copy(fromUid = "zeeshan", toUid = "me"), "me", 20, toPerson, names::getValue, "k2-12345678")
        assertEquals("they_paid", b.getString("direction"))
    }

    @Test
    fun paymentBetweenOthersIsStandInExpense() {
        val s = Settlement(fromUid = "zeeshan", toUid = "flame", amount = 250.0)
        val (tool, a) = SplitupMapper.paymentArgs(s, "me", 20, toPerson, names::getValue, "key-12345678")
        assertEquals("add_expense", tool)
        assertEquals("Payment: Zeeshan Beg → flame lame", a.getString("description"))
        assertEquals("4", a.getString("paid_by"))
        assertEquals("general", a.getString("category"))
        val values = a.getJSONObject("split").getJSONArray("values")
        assertEquals(1, values.length())
        assertEquals("16", values.getJSONObject(0).getString("person"))
        assertEquals("250.00", values.getJSONObject(0).getString("value"))
    }

    @Test
    fun categoriesRoundTrip() {
        assertEquals("food", SplitupMapper.toSplitupCategory("Coffee"))
        assertEquals("Coffee", SplitupMapper.toOpenSplitCategory("food", "Coffee"))
        assertEquals("Food", SplitupMapper.toOpenSplitCategory("food", null))
        assertEquals("Food", SplitupMapper.toOpenSplitCategory("food", "Rent"))
        assertEquals("general", SplitupMapper.toSplitupCategory("Pets"))
        assertEquals("general", SplitupMapper.toSplitupCategory("Something new"))
        assertEquals("Other", SplitupMapper.toOpenSplitCategory("general", null))
    }
}
