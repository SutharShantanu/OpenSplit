package com.opensplit.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.opensplit.domain.model.Activity
import com.opensplit.domain.model.ActivityType
import com.opensplit.domain.model.Group
import com.opensplit.domain.model.InviteLink
import com.opensplit.domain.model.JoinError
import com.opensplit.domain.model.validate
import com.opensplit.domain.repository.ActivityRepository
import com.opensplit.domain.repository.InviteLinkRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

class JoinException(val error: JoinError) : Exception(error.message)

class InviteLinkRepositoryImpl(
    private val firestore: FirebaseFirestore,
    private val activityRepository: ActivityRepository
) : InviteLinkRepository {
    private val links = firestore.collection("inviteLinks")

    override suspend fun create(group: Group, createdBy: String, expiresInSeconds: Long?, maxUses: Int): Result<InviteLink> = try {
        val token = newToken()
        val link = InviteLink(
            token = token, groupId = group.id, groupName = group.name, createdBy = createdBy,
            expiresAt = expiresInSeconds?.let { Timestamp(Timestamp.now().seconds + it, 0) },
            maxUses = maxUses
        )
        links.document(token).set(link).awaitWrite()
        Result.success(link)
    } catch (e: Exception) { Result.failure(e) }

    override suspend fun get(token: String): InviteLink? =
        runCatching {
            val doc = links.document(token)
            // Prefer the server so a revoked/used-up link is not served from a stale cache.
            val snap = runCatching { doc.get(com.google.firebase.firestore.Source.SERVER).await() }
                .getOrElse { doc.get().await() }
            snap.toObject(InviteLink::class.java)?.copy(token = token)
        }.getOrNull()

    /**
     * Group documents are only readable by members, so a successful server read means [uid] is
     * already in the group. A permission denial (non-member) or any other failure is treated as
     * "not a member" — [join] will still let Firestore rules reject an invalid write.
     */
    override suspend fun isMember(groupId: String, uid: String): Boolean = runCatching {
        val snap = firestore.collection("groups").document(groupId)
            .get(com.google.firebase.firestore.Source.SERVER).await()
        snap.exists() && snap.toObject(Group::class.java)?.memberIds?.contains(uid) == true
    }.getOrDefault(false)

    override fun linksForGroup(groupId: String): Flow<List<InviteLink>> = callbackFlow {
        val reg = links.whereEqualTo("groupId", groupId).whereEqualTo("revoked", false)
            .addSnapshotListener { snap, e ->
                if (e != null) { trySend(emptyList()); return@addSnapshotListener }
                trySend(snap?.documents?.mapNotNull { it.toObject(InviteLink::class.java)?.copy(token = it.id) }
                    ?.sortedByDescending { it.createdAt } ?: emptyList())
            }
        awaitClose { reg.remove() }
    }

    override suspend fun revoke(token: String): Result<Unit> =
        runCatching { links.document(token).update("revoked", true).awaitWrite(); Unit }

    override suspend fun join(token: String, uid: String): Result<String> = try {
        // Right after sign-in the first server read can fail transiently; retrying once avoids
        // reporting a perfectly valid invite as "not found".
        val link = (get(token) ?: run {
            kotlinx.coroutines.delay(500)
            get(token)
        }) ?: throw JoinException(JoinError.NOT_FOUND)
        val groupRef = firestore.collection("groups").document(link.groupId)
        // Validate the link first so revoked/expired/used-up links keep their specific error,
        // then check membership explicitly. The group is only readable by members, so this also
        // prevents an existing member from re-joining, bumping `uses`, and logging duplicate
        // MEMBER_ADDED activity.
        link.validate(Timestamp.now().seconds, uid, emptyList())?.let { throw JoinException(it) }
        if (isMember(link.groupId, uid)) throw JoinException(JoinError.ALREADY_MEMBER)
        groupRef.update(mapOf("memberIds" to FieldValue.arrayUnion(uid), "lastJoinToken" to token)).awaitWrite()
        // Membership is already committed at this point. A failed usage bump must not turn a
        // successful join into an error the UI reports as an invalid link; retry once, then move on.
        val bumped = runCatching {
            links.document(token).update("uses", FieldValue.increment(1)).awaitWrite()
        }.isSuccess || runCatching {
            links.document(token).update("uses", FieldValue.increment(1)).awaitWrite()
        }.isSuccess
        if (!bumped) android.util.Log.w("InviteLink", "Joined ${link.groupId} but could not bump uses for $token")
        // Best effort: the member is already in the group, so a failed activity write must not
        // surface as a failed join.
        runCatching {
            activityRepository.logActivity(link.groupId, Activity(type = ActivityType.MEMBER_ADDED, actorUid = uid, message = "joined via invite link"))
        }
        Result.success(link.groupId)
    } catch (e: Exception) { Result.failure(e) }

    private fun newToken(): String {
        val alphabet = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rnd = SecureRandom()
        return (1..20).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
    }
}
