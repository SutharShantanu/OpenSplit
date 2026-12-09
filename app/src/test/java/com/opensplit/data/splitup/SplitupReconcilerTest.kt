package com.opensplit.data.splitup

import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SplitupReconcilerTest {
    private fun e(id: String, date: String, amount: Double, payer: String = "me", desc: String = "x", deleted: Boolean = false) =
        Expense(id = id, date = SplitupMapper.parseDate(date), amount = amount, paidBy = payer, description = desc, isDeleted = deleted)

    private fun s(id: String, date: String, amount: Double, from: String, to: String) =
        Settlement(id = id, date = SplitupMapper.parseDate(date), amount = amount, fromUid = from, toUid = to)

    @Test
    fun identicalExpenseMatches() {
        val r = SplitupReconciler.reconcile(listOf(e("l1", "2026-12-08", 366.0)), emptyList(), listOf(e("splitup-1", "2026-12-08", 366.0)), emptyList())
        assertEquals(listOf("l1" to "splitup-1"), r.matched.map { it.first.id to it.second.id })
        assertEquals(0, r.localOnly.size + r.splitupOnly.size)
    }

    @Test
    fun differentDayDoesNotMatch() {
        val r = SplitupReconciler.reconcile(listOf(e("l1", "2026-12-07", 366.0)), emptyList(), listOf(e("splitup-1", "2026-12-08", 366.0)), emptyList())
        assertEquals(0, r.matched.size)
        assertEquals(1, r.localOnly.size)
        assertEquals(1, r.splitupOnly.size)
    }

    @Test
    fun differentPayerDoesNotMatch() {
        val r = SplitupReconciler.reconcile(listOf(e("l1", "2026-12-08", 366.0, "me")), emptyList(), listOf(e("splitup-1", "2026-12-08", 366.0, "zeeshan")), emptyList())
        assertEquals(0, r.matched.size)
    }

    @Test
    fun matchingIsOneToOne() {
        val local = listOf(e("l1", "2026-12-03", 255.0, desc = "Zepto Groceries"), e("l2", "2026-12-03", 255.0, desc = "Zepto Groceries"))
        val r = SplitupReconciler.reconcile(local, emptyList(), listOf(e("splitup-1", "2026-12-03", 255.0, desc = "Zepto Groceries")), emptyList())
        assertEquals(1, r.matched.size)
        assertEquals(1, r.localOnly.size)
    }

    @Test
    fun descriptionBreaksTies() {
        val local = listOf(e("l1", "2026-12-03", 100.0, desc = "Milk"), e("l2", "2026-12-03", 100.0, desc = "Roti"))
        val r = SplitupReconciler.reconcile(local, emptyList(), listOf(e("splitup-1", "2026-12-03", 100.0, desc = "roti")), emptyList())
        assertEquals("l2", r.matched.single().first.id)
        assertEquals("l1", r.localOnly.single().id)
    }

    @Test
    fun deletedLocalIsIgnored() {
        val r = SplitupReconciler.reconcile(listOf(e("l1", "2026-12-08", 366.0, deleted = true)), emptyList(), listOf(e("splitup-1", "2026-12-08", 366.0)), emptyList())
        assertEquals(0, r.matched.size)
        assertEquals(0, r.localOnly.size)
        assertEquals(1, r.splitupOnly.size)
    }

    @Test
    fun settlementsMatchByDateAmountAndPeople() {
        val r = SplitupReconciler.reconcile(
            emptyList(), listOf(s("ls", "2026-12-04", 1000.0, "flame", "me"), s("ls2", "2026-12-04", 50.0, "me", "zeeshan")),
            emptyList(), listOf(s("splitup-338", "2026-12-04", 1000.0, "flame", "me"))
        )
        assertEquals("ls", r.matchedSettlements.single().first.id)
        assertEquals("ls2", r.localOnlySettlements.single().id)
        assertEquals(0, r.splitupOnlySettlements.size)
    }

    @Test
    fun peopleMatchByNormalisedName() {
        val members = listOf(User(uid = "z", displayName = "Zeeshan Beg"), User(uid = "f", displayName = "flame lame"))
        val m = SplitupReconciler.matchPeople(members, listOf("4" to "zeeshan  beg", "16" to "Sahil Negi"))
        assertEquals("z", m["4"])
        assertNull(m["16"])
    }
}
