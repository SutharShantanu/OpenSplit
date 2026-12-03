package com.opensplit.domain.logic

import com.opensplit.data.importing.ImportedMember
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.ExpenseSplit
import com.opensplit.domain.model.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class FriendMergerTest {

    @Test
    fun `merges csv guest with real user of same name and sums balances`() {
        val guestUid = ImportedMember.id("group-1", "Zeeshan Beg")
        val guest = User(uid = guestUid, displayName = "Zeeshan Beg", email = "")
        val real = User(
            uid = "firebase-zeeshan-uid",
            displayName = "Zeeshan   Beg",
            email = "zeeshanbeg2004@gmail.com",
            photoUrl = "https://example.com/z.jpg"
        )
        val sahil = User(
            uid = ImportedMember.id("group-1", "Sahil Negi"),
            displayName = "Sahil Negi",
            email = ""
        )

        val merged = FriendMerger.merge(
            listOf(
                guest to mapOf("INR" to 6557.31),
                sahil to mapOf("INR" to 1955.03),
                real to emptyMap()
            )
        )

        assertEquals(2, merged.size)
        val zeeshan = merged.first { it.canonicalUser.uid == "firebase-zeeshan-uid" }
        assertEquals("zeeshanbeg2004@gmail.com", zeeshan.canonicalUser.email)
        assertEquals(setOf(guestUid, "firebase-zeeshan-uid"), zeeshan.aliasUids)
        assertEquals(6557.31, zeeshan.balancesByCurrency["INR"] ?: 0.0, 0.001)
    }

    @Test
    fun `never merges two distinct registered accounts even with identical display names`() {
        val userA = User(uid = "uid-a", displayName = "Alex Kim", email = "alex.a@example.com")
        val userB = User(uid = "uid-b", displayName = "Alex Kim", email = "alex.b@example.com")
        val guest = User(
            uid = ImportedMember.id("trip", "Alex Kim"),
            displayName = "Alex Kim",
            email = ""
        )

        val merged = FriendMerger.merge(
            listOf(
                userA to mapOf("INR" to 100.0),
                userB to mapOf("INR" to -50.0),
                guest to mapOf("INR" to 25.0)
            )
        )

        // Two distinct real accounts stay separate; ambiguous guest stays standalone too.
        assertEquals(3, merged.size)
        assertEquals(setOf("uid-a"), merged.first { it.canonicalUser.uid == "uid-a" }.aliasUids)
        assertEquals(setOf("uid-b"), merged.first { it.canonicalUser.uid == "uid-b" }.aliasUids)
    }

    @Test
    fun `merges multiple csv guests sharing the same name when no real account exists`() {
        val g1 = ImportedMember.id("g1", "Sahil Negi")
        val g2 = ImportedMember.id("g2", "Sahil Negi")
        val u1 = User(uid = g1, displayName = "Sahil Negi", email = "")
        val u2 = User(uid = g2, displayName = "sahil neji".replace("neji", "negi"), email = "")

        val merged = FriendMerger.merge(
            listOf(
                u1 to mapOf("INR" to 1000.0),
                u2 to mapOf("INR" to -250.0)
            )
        )

        assertEquals(1, merged.size)
        assertEquals(setOf(g1, g2), merged.single().aliasUids)
        assertEquals(750.0, merged.single().balancesByCurrency["INR"] ?: 0.0, 0.001)
    }

    @Test
    fun `cancelling balances drop near-zero currency entries`() {
        val guestUid = ImportedMember.id("g1", "Zeeshan Beg")
        val guest = User(uid = guestUid, displayName = "Zeeshan Beg", email = "")
        val real = User(uid = "real-1", displayName = "Zeeshan Beg", email = "z@example.com")

        val merged = FriendMerger.merge(
            listOf(
                guest to mapOf("INR" to 500.0),
                real to mapOf("INR" to -500.0)
            )
        )

        assertEquals(1, merged.size)
        assertEquals(emptyMap<String, Double>(), merged.single().balancesByCurrency)
    }

    @Test
    fun `resolveIdentity returns canonical real user when queried by guest uid`() {
        val guestUid = ImportedMember.id("g1", "Zeeshan Beg")
        val guest = User(uid = guestUid, displayName = "Zeeshan Beg", email = "")
        val real = User(uid = "real-1", displayName = "Zeeshan Beg", email = "z@example.com")

        val cluster = FriendMerger.resolveIdentity(guestUid, listOf(guest, real))
        assertNotNull(cluster)
        assertEquals("real-1", cluster?.canonicalUser?.uid)
        assertEquals(setOf(guestUid, "real-1"), cluster?.aliasUids)
    }

    @Test
    fun `calculatePeerBalances isolates each peer share in 3-way group`() {
        val expense = Expense(
            id = "e1",
            groupId = "g1",
            amount = 900.0,
            paidBy = "me",
            splits = listOf(
                ExpenseSplit(uid = "me", amount = 300.0),
                ExpenseSplit(uid = "zeeshan", amount = 300.0),
                ExpenseSplit(uid = "sahil", amount = 300.0)
            )
        )
        val balances = FriendMerger.calculatePeerBalances("me", listOf(expense), emptyList())
        assertEquals(300.0, balances["zeeshan"] ?: 0.0, 0.001)
        assertEquals(300.0, balances["sahil"] ?: 0.0, 0.001)
    }
}
