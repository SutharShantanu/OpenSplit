package com.opensplit.domain.model

import com.google.firebase.firestore.util.CustomClassMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Boolean "is" properties must round-trip under the field names the repositories query. */
class FirestoreFieldNamesTest {
    @Suppress("UNCHECKED_CAST")
    private fun serialize(value: Any) = CustomClassMapper.convertToPlainJavaTypes(value) as Map<String, Any?>

    @Test
    fun expenseDeletedFlagUsesIsDeletedField() {
        assertEquals(true, serialize(Expense(isDeleted = true))["isDeleted"])
        val read = CustomClassMapper.convertToCustomClass(mapOf("isDeleted" to true), Expense::class.java, null)
        assertTrue(read.isDeleted)
    }

    @Test
    fun groupDirectFlagUsesIsDirectField() {
        assertEquals(true, serialize(Group(isDirect = true))["isDirect"])
        val read = CustomClassMapper.convertToCustomClass(mapOf("isDirect" to true), Group::class.java, null)
        assertTrue(read.isDirect)
    }

    @Test
    fun settlementDeletedFlagUsesIsDeletedField() {
        assertEquals(true, serialize(Settlement(isDeleted = true))["isDeleted"])
        val read = CustomClassMapper.convertToCustomClass(mapOf("isDeleted" to true), Settlement::class.java, null)
        assertTrue(read.isDeleted)
    }

    @Test
    fun splitupFieldsRoundTrip() {
        val expense = Expense(splitup = SplitupRef(id = 42, updatedAt = "2026-12-09T10:00:00Z", localOnly = true))
        val readExpense = CustomClassMapper.convertToCustomClass(serialize(expense), Expense::class.java, null)
        assertEquals(expense.splitup, readExpense.splitup)

        val group = Group(splitup = SplitupLink(groupId = 6, linkedBy = "me", people = mapOf("7" to "uid7")))
        val readGroup = CustomClassMapper.convertToCustomClass(serialize(group), Group::class.java, null)
        assertEquals(group.splitup, readGroup.splitup)

        val settlement = Settlement(splitup = SplitupRef(id = 9, kind = "standin"))
        val readSettlement = CustomClassMapper.convertToCustomClass(serialize(settlement), Settlement::class.java, null)
        assertEquals(settlement.splitup, readSettlement.splitup)
    }
}
