package com.opensplit.data.importing

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.opensplit.domain.model.*
import kotlinx.coroutines.tasks.await
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest

internal object ImportedMember {
    private const val PREFIX = "csv-guest:"
    fun isGuest(uid: String) = uid.startsWith(PREFIX)
    fun id(group: String, name: String) = PREFIX + group + ":" + URLEncoder.encode(name, "UTF-8")
    fun user(uid: String): User? {
        if (!isGuest(uid)) return null
        val name = runCatching { URLDecoder.decode(uid.substringAfterLast(':'), "UTF-8") }.getOrNull() ?: return null
        return User(uid = uid, displayName = name)
    }
}

internal class GroupCsvImporter(private val db: FirebaseFirestore) {
    suspend fun import(csv: GroupCsv, digest: String, owner: String, name: String, self: Int, emails: Map<Int, String>): String {
        require(name.isNotBlank() && self in csv.members.indices) { "Enter a group name and select your member column." }
        val memberScope = fingerprint("$owner:$digest")
        val ids = csv.members.mapIndexed { index, member ->
            val email = emails[index]?.trim().orEmpty()
            when {
                index == self -> owner
                email.isEmpty() -> ImportedMember.id(memberScope, member)
                else -> {
                    val matches = db.collection("users").whereEqualTo("email", email).limit(2).get(Source.SERVER).await()
                    require(matches.size() == 1) { "Could not match a unique account for $member. Check the email or leave it blank." }
                    matches.documents.single().id
                }
            }
        }
        require(ids.distinct().size == ids.size) { "Each member must use a different account." }
        val groupRef = reserveGroup(owner, memberScope)
        val groupId = groupRef.id
        var complete: Boolean
        do {
            complete = db.runTransaction { tx ->
                val snapshot = tx.get(groupRef)
                if (!snapshot.getString("name").isNullOrEmpty()) return@runTransaction true
                val start = snapshot.getLong("csvProgress")?.toInt() ?: 0
                require(start == 0 || snapshot.get("csvMemberIds") == ids) {
                    "Resume this import with the same member assignments."
                }
                val end = minOf(start + 200, csv.rows.size)
                for (i in start until end) {
                    val row = csv.rows[i]
                    val id = "$groupId-row-${i + 1}"
                    val date = Timestamp(row.date)
                    if (row.payment) {
                        val settlement = Settlement(id, groupId, ids[row.payer], ids[row.net.indexOfFirst { it.signum() < 0 }],
                            row.amount.toDouble(), csv.currency, date, row.description, SettlementMethod.OTHER)
                        tx.set(groupRef.collection("settlements").document(id), settlement)
                    } else {
                        val splits = ids.mapIndexedNotNull { index, uid ->
                            val share = row.share(index)
                            if (share.signum() > 0) ExpenseSplit(uid, share.toDouble()) else null
                        }
                        val expense = Expense(id = id, groupId = groupId, description = row.description, amount = row.amount.toDouble(),
                            currency = csv.currency, paidBy = ids[row.payer], splitType = SplitType.EXACT, splits = splits,
                            category = row.category, date = date, createdAt = date, createdBy = owner)
                        tx.set(groupRef.collection("expenses").document(id), expense)
                    }
                }
                if (end == csv.rows.size) {
                    tx.set(groupRef, Group(id = groupId, name = name.trim(), createdBy = owner, memberIds = ids, currency = csv.currency))
                } else {
                    tx.update(groupRef, mapOf("csvProgress" to end, "csvMemberIds" to ids))
                }
                end == csv.rows.size
            }.await()
        } while (!complete)
        return groupId
    }

    // Reserve before writing children because rules check the existing parent. A fresh
    // ID after deletion keeps orphaned Firestore subcollections out of the new group.
    private suspend fun reserveGroup(owner: String, digest: String): DocumentReference {
        val profile = db.collection("users").document(owner)
        val key = "csvImport_$digest"
        val groups = db.collection("groups")
        while (true) {
            val previous = profile.get(Source.SERVER).await().getString(key)
            if (previous != null) {
                val ref = groups.document(previous)
                try {
                    if (ref.get(Source.SERVER).await().exists()) return ref
                } catch (e: FirebaseFirestoreException) {
                    // Rules also deny reads of missing groups and groups the owner left.
                    if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
                }
            }
            val ref = groups.document("csv-" + groups.document().id)
            val reserved = db.runTransaction { tx ->
                if (tx.get(profile).getString(key) != previous) return@runTransaction false
                tx.set(profile, mapOf(key to ref.id), SetOptions.merge())
                tx.set(ref, mapOf("id" to ref.id, "memberIds" to listOf(owner)))
                true
            }.await()
            if (reserved) return ref
        }
    }

    companion object {
        fun fingerprint(text: String): String = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
