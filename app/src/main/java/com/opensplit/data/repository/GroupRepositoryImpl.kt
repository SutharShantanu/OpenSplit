package com.opensplit.data.repository

import com.opensplit.domain.model.Group
import com.opensplit.domain.model.Activity
import com.opensplit.domain.model.ActivityType
import com.opensplit.domain.repository.ActivityRepository
import com.opensplit.domain.repository.GroupRepository
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.tasks.await

class GroupRepositoryImpl(
    private val firestore: FirebaseFirestore,
    private val activityRepository: ActivityRepository
) : GroupRepository {
    
    private val groupsCollection = firestore.collection("groups")

    override fun getGroupsForUser(userId: String): Flow<List<Group>> {
        val firestoreFlow = callbackFlow<List<Group>> {
            val listener = groupsCollection
                .whereArrayContains("memberIds", userId)
                .addSnapshotListener { snapshot, e ->
                    if (e != null) {
                        trySend(emptyList())
                        return@addSnapshotListener
                    }
                    val groups = snapshot?.documents?.mapNotNull { doc ->
                        // A CSV import publishes the group name after its last transaction.
                        if (doc.id.startsWith("csv-") && doc.getString("name") == null) null
                        // Take the id from the document path too: groups created by imports or
                        // scripts don't necessarily store an "id" field inside the document.
                        else doc.toObject(Group::class.java)?.copy(id = doc.id)
                    } ?: emptyList()
                    // Warm the session cache so opening a group from this list is instant (and
                    // survives a cold start where the Firestore disk cache has nothing yet).
                    groups.forEach { com.opensplit.data.local.InMemoryDataStore.updateGroup(it) }
                    trySend(groups)
                }
            awaitClose { listener.remove() }
        }.onStart { emit(emptyList<Group>()) }

        return combine(firestoreFlow, com.opensplit.data.local.InMemoryDataStore.groups) { remote, local ->
            val userLocal = local.filter { it.memberIds.contains(userId) }
            (remote + userLocal).distinctBy { it.id }
        }
    }

    override suspend fun getGroup(groupId: String): Group? {
        val local = com.opensplit.data.local.InMemoryDataStore.groups.value.find { it.id == groupId }
        if (local != null) return local
        return try {
            val cached = runCatching {
                groupsCollection.document(groupId).get(com.google.firebase.firestore.Source.CACHE).await()
                    .toObject(Group::class.java)?.copy(id = groupId)
            }.getOrNull()
            if (cached != null) {
                com.opensplit.data.local.InMemoryDataStore.updateGroup(cached)
                return cached
            }
            kotlinx.coroutines.withTimeoutOrNull(5000) {
                groupsCollection.document(groupId).get().await()
                    .toObject(Group::class.java)?.copy(id = groupId)
            }?.also {
                com.opensplit.data.local.InMemoryDataStore.updateGroup(it)
            } ?: local
        } catch (e: Exception) {
            local
        }
    }

    override fun getGroupFlow(groupId: String): Flow<Group?> = callbackFlow {
        var received = false
        val registration = groupsCollection.document(groupId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    // A terminal error (e.g. the user was removed or the group was deleted) must
                    // reach the screen; after the first value we keep showing what we have.
                    if (!received) close(error)
                    return@addSnapshotListener
                }
                received = true
                val group = snapshot?.toObject(Group::class.java)?.copy(id = groupId)
                if (group != null) com.opensplit.data.local.InMemoryDataStore.updateGroup(group)
                trySend(group)
            }
        awaitClose { registration.remove() }
    }.onStart {
        emit(com.opensplit.data.local.InMemoryDataStore.groups.value.find { it.id == groupId })
    }

    override suspend fun createGroup(group: Group): Result<String> {
        return try {
            val docRef = groupsCollection.document()
            val newGroup = group.copy(id = docRef.id)
            com.opensplit.data.local.InMemoryDataStore.addGroup(newGroup)
            // Local cache is updated synchronously; don't hold the "Creating group…" overlay
            // for the server ack (up to 2.5 s per write, never arrives offline).
            docRef.set(newGroup).enqueue()
            activityRepository.logActivity(
                docRef.id,
                Activity(
                    type = ActivityType.GROUP_CREATED,
                    actorUid = group.createdBy,
                    message = "created group '${group.name}'"
                )
            )
            Result.success(docRef.id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updateGroup(group: Group): Result<Unit> {
        if (group.id.isBlank()) return Result.failure(IllegalArgumentException("Group ID cannot be blank"))
        com.opensplit.data.local.InMemoryDataStore.updateGroup(group)
        return try {
            groupsCollection.document(group.id).set(group).enqueue()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteGroup(groupId: String): Result<Unit> {
        if (groupId.isBlank()) return Result.failure(IllegalArgumentException("Group ID cannot be blank"))
        com.opensplit.data.local.InMemoryDataStore.removeGroup(groupId)
        return try {
            groupsCollection.document(groupId).delete().enqueue()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getOrCreateDirectGroup(me: String, other: String, currency: String): Result<Group> = try {
        val existing = groupsCollection.whereEqualTo("isDirect", true).whereArrayContains("memberIds", me).get().await()
            .documents.mapNotNull { it.toObject(Group::class.java)?.copy(id = it.id) }
            .firstOrNull { other in it.memberIds }
        if (existing != null) Result.success(existing) else {
            val group = Group(name = "Direct", createdBy = me, memberIds = listOf(me, other), currency = currency, isDirect = true)
            createGroup(group).map { id -> group.copy(id = id) }
        }
    } catch (e: Exception) { Result.failure(e) }
}
