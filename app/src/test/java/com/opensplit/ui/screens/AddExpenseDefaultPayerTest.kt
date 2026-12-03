package com.opensplit.ui.screens

import com.opensplit.domain.model.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AddExpenseDefaultPayerTest {
    private val shantanu = User(uid = "u_shantanu", displayName = "Shantanu", email = "shantanu@opensplit.test")
    private val priya = User(uid = "u_priya", displayName = "Priya Shah", email = "priya@opensplit.test")
    private val members = listOf(shantanu, priya)

    @Test
    fun defaultsToSignedInMemberInsteadOfGroupCreator() {
        assertEquals("u_priya", defaultPayerUidFor(members, "u_priya"))
        assertEquals("u_shantanu", defaultPayerUidFor(members, "u_shantanu"))
    }

    @Test
    fun fallsBackToFirstMemberWhenCurrentUserMissing() {
        assertEquals("u_shantanu", defaultPayerUidFor(members, ""))
        assertEquals("u_shantanu", defaultPayerUidFor(members, "u_other"))
        assertEquals("", defaultPayerUidFor(emptyList(), "u_priya"))
    }

    @Test
    fun resolvesMeAndMemberNames() {
        assertEquals("u_priya", resolvePayerUid("me", members, "u_priya"))
        assertEquals("u_priya", resolvePayerUid("I", members, "u_priya"))
        assertEquals("u_shantanu", resolvePayerUid("Shantanu", members, "u_priya"))
        assertEquals("u_priya", resolvePayerUid("priya", members, "u_shantanu"))
        assertNull(resolvePayerUid("unknown", members, "u_priya"))
    }
}
