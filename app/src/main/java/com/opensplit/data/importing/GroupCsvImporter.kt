package com.opensplit.data.importing

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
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

internal sealed interface GroupCsvDestination {
    data class NewGroup(val name: String) : GroupCsvDestination
    data class ExistingGroup(val groupId: String) : GroupCsvDestination
}

internal class GroupCsvImporter(private val db: FirebaseFirestore) {
    suspend fun import(
        csv: GroupCsv,
        digest: String,
        owner: String,
        destination: GroupCsvDestination,
        assignments: List<String?>
    ): String {
        require(assignments.size == csv.members.size) { "Choose a member for every CSV column." }
        val memberScope = fingerprint("$owner:$digest")
        val ids: List<String>
        val groupName: String?
        val existingGroupRef: DocumentReference?
        when (destination) {
            is GroupCsvDestination.NewGroup -> {
                require(destination.name.isNotBlank()) { "Enter a group name." }
                require(assignments.count { it == owner } == 1) { "Choose exactly one CSV member as you." }
                ids = csv.members.mapIndexed { index, member ->
                    assignments[index] ?: ImportedMember.id(memberScope, member)
                }
                groupName = destination.name.trim()
                existingGroupRef = null
            }
            is GroupCsvDestination.ExistingGroup -> {
                require(assignments.none { it == null }) { "Choose an existing group member for every CSV column." }
                existingGroupRef = db.collection("groups").document(destination.groupId)
                val group = existingGroupRef.get().await()
                require(group.exists()) { "The selected group no longer exists." }
                require(group.getString("currency").equals(csv.currency, ignoreCase = true)) {
                    "The CSV currency must match the selected group."
                }
                val existingIds = group.get("memberIds") as? List<*> ?: emptyList<Any>()
                require(owner in existingIds) { "You must be a member of the selected group." }
                ids = assignments.filterNotNull()
                require(ids.all { it in existingIds }) { "Map each CSV member to a member of the selected group." }
                groupName = null
            }
        }
        require(ids.distinct().size == ids.size) { "Each member must use a different account." }
        val groupRef = existingGroupRef ?: reserveGroup(owner, memberScope)
        val groupId = groupRef.id
        var complete: Boolean
        do {
            complete = db.runTransaction { tx ->
                val snapshot = tx.get(groupRef)
                val state = if (destination is GroupCsvDestination.ExistingGroup) {
                    (snapshot.get("csvImports") as? Map<*, *>)?.get(digest) as? Map<*, *>
                } else null
                if (destination is GroupCsvDestination.NewGroup && !snapshot.getString("name").isNullOrEmpty()) {
                    return@runTransaction true
                }
                if (state?.get("complete") == true) {
                    require(state["memberIds"] == ids) {
                        "This CSV was already imported with different member assignments."
                    }
                    return@runTransaction true
                }
                val start = if (destination is GroupCsvDestination.NewGroup) {
                    snapshot.getLong("csvProgress")?.toInt() ?: 0
                } else {
                    (state?.get("progress") as? Number)?.toInt() ?: 0
                }
                val previousIds = if (destination is GroupCsvDestination.NewGroup) {
                    snapshot.get("csvMemberIds")
                } else {
                    state?.get("memberIds")
                }
                require(start == 0 || previousIds == ids) { "Resume this import with the same member assignments." }
                val end = minOf(start + 200, csv.rows.size)
                for (i in start until end) {
                    val row = csv.rows[i]
                    val id = if (destination is GroupCsvDestination.NewGroup) {
                        "$groupId-row-${i + 1}"
                    } else {
                        "$groupId-csv-$digest-row-${i + 1}"
                    }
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
                    if (destination is GroupCsvDestination.NewGroup) {
                        tx.set(groupRef, Group(id = groupId, name = requireNotNull(groupName), createdBy = owner, memberIds = ids, currency = csv.currency))
                    } else {
                        tx.update(groupRef, "csvImports.$digest", mapOf("progress" to end, "memberIds" to ids, "complete" to true))
                    }
                } else if (destination is GroupCsvDestination.NewGroup) {
                    tx.update(groupRef, mapOf("csvProgress" to end, "csvMemberIds" to ids))
                } else {
                    tx.update(groupRef, "csvImports.$digest", mapOf("progress" to end, "memberIds" to ids, "complete" to false))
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
            val previous = profile.get().await().getString(key)
            if (previous != null) {
                val ref = groups.document(previous)
                try {
                    if (ref.get().await().exists()) return ref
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
