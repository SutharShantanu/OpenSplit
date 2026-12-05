package com.opensplit.data.repository

import com.opensplit.domain.model.User
import com.opensplit.domain.repository.UserRepository
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.tasks.await

import android.content.Context
import org.json.JSONObject

class UserRepositoryImpl(
    private val firestore: FirebaseFirestore,
    private val context: Context? = null
) : UserRepository {
    private val usersCollection = firestore.collection("users")
    private val prefs by lazy { context?.getSharedPreferences("user_cache", Context.MODE_PRIVATE) }

    private fun loadCachedUsers(): Map<String, User> {
        val base = mutableMapOf<String, User>()
        prefs?.all?.forEach { (key, value) ->
            if (value is String) {
                try {
                    val obj = JSONObject(value)
                    base[key] = User(
                        uid = obj.getString("uid"),
                        displayName = obj.getString("displayName"),
                        email = obj.optString("email", ""),
                        photoUrl = obj.optString("photoUrl").ifBlank { null },
                        defaultCurrency = obj.optString("defaultCurrency", "INR"),
                        upiId = obj.optString("upiId").ifBlank { null },
                        plan = obj.optString("plan", "standard"),
                        dailyLimit = if (obj.has("dailyLimit")) obj.optInt("dailyLimit") else null
                    )
                } catch (e: Exception) {
                    // Ignore malformed cache entry
                }
            }
        }
        return base
    }

    private val localUsers = kotlinx.coroutines.flow.MutableStateFlow<Map<String, User>>(loadCachedUsers())

    private fun persistUser(user: User) {
        if (user.uid.isBlank()) return
        localUsers.update { it + (user.uid to user) }
        try {
            val json = JSONObject().apply {
                put("uid", user.uid)
                put("displayName", user.displayName)
                put("email", user.email)
                put("photoUrl", user.photoUrl ?: "")
                put("defaultCurrency", user.defaultCurrency)
                put("upiId", user.upiId ?: "")
                put("plan", user.plan)
                if (user.dailyLimit != null) put("dailyLimit", user.dailyLimit)
            }.toString()
            prefs?.edit()?.putString(user.uid, json)?.apply()
        } catch (e: Exception) {
            // Ignore write failures
        }
    }


    override suspend fun getUser(uid: String): User? {
        com.opensplit.data.importing.ImportedMember.user(uid)?.let { return it }
        if (uid.isBlank()) return null
        val cached = localUsers.value[uid]
        if (cached != null) return cached

        val current = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
        if (current != null && current.uid == uid) {
            val user = User(
                uid = uid,
                displayName = current.displayName?.ifBlank { "You" } ?: "You",
                email = current.email ?: "",
                photoUrl = current.photoUrl?.toString()
            )
            localUsers.update { it + (uid to user) }
            return user
        }

        return try {
            val snapshot = kotlinx.coroutines.withTimeoutOrNull(2500) {
                usersCollection.document(uid).get().await()
            }
            snapshot?.toObject(User::class.java)?.also { persistUser(it) }
        } catch (e: Exception) {
            null
        }
    }

    override fun getUserFlow(uid: String): Flow<User?> {
        com.opensplit.data.importing.ImportedMember.user(uid)?.let { return flowOf(it) }
        if (uid.isBlank()) {
            return localUsers.map { local ->
                local[uid]
            }
        }
        val firestoreFlow = callbackFlow<User?> {
            if (uid.isBlank()) {
                trySend(null)
                awaitClose {}
                return@callbackFlow
            }
            val listener = try {
                usersCollection.document(uid).addSnapshotListener { snapshot, e ->
                    if (e != null) {
                        val current = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                        if (current != null && current.uid == uid) {
                            trySend(User(uid = uid, displayName = current.displayName ?: "User", email = current.email ?: "", photoUrl = current.photoUrl?.toString()))
                        } else {
                            trySend(null)
                        }
                        return@addSnapshotListener
                    }
                    trySend(snapshot?.toObject(User::class.java))
                }
            } catch (e: Exception) {
                trySend(null)
                awaitClose {}
                return@callbackFlow
            }
            awaitClose { listener.remove() }
        }.onStart { emit(null) }

        return combine(firestoreFlow, localUsers) { remote, local ->
            local[uid] ?: remote
        }
    }

    override suspend fun saveUser(user: User): Result<Unit> {
        if (user.uid.isBlank()) return Result.success(Unit)
        persistUser(user)
        return try {
            kotlinx.coroutines.withTimeoutOrNull(1500) {
                mergeUser(user.uid, buildMap {
                    put("uid", user.uid)
                    put("displayName", user.displayName)
                    put("email", user.email)
                    put("photoUrl", user.photoUrl)
                    put("createdAt", user.createdAt)
                    put("defaultCurrency", user.defaultCurrency)
                    put("lastSeenActivityTimestamp", user.lastSeenActivityTimestamp)
                    put("upiId", user.upiId)
                    put("plan", user.plan)
                    put("dailyLimit", user.dailyLimit)
                }).awaitWrite()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.success(Unit)
        }
    }

    override suspend fun createUserIfNotFound(
        uid: String,
        displayName: String?,
        email: String?,
        photoUrl: String?
    ): Result<Unit> {
        if (uid.isBlank()) return Result.success(Unit)
        val user = User(
            uid = uid,
            displayName = displayName ?: "User",
            email = email ?: "",
            photoUrl = photoUrl
        )
        // Keep cached fields (currency etc.); only fill a missing photo or placeholder name.
        val cached = localUsers.value[uid]
        persistUser(
            cached?.copy(
                photoUrl = cached.photoUrl?.takeIf { it.isNotBlank() } ?: photoUrl,
                displayName = cached.displayName.takeIf { it.isNotBlank() && it != "User" } ?: user.displayName
            ) ?: user
        )
        return try {
            kotlinx.coroutines.withTimeoutOrNull(1500) {
                val snapshot = usersCollection.document(uid).get().await()
                if (!snapshot.exists()) {
                    usersCollection.document(uid).set(user).awaitWrite()
                } else {
                    // Profiles created before photos were saved: fill in the Google photo and name
                    // so other members see them instead of an initial.
                    val fill = buildMap<String, Any> {
                        if (snapshot.getString("photoUrl").isNullOrBlank() && !photoUrl.isNullOrBlank()) put("photoUrl", photoUrl)
                        val name = snapshot.getString("displayName")
                        if ((name.isNullOrBlank() || name == "User") && !displayName.isNullOrBlank()) put("displayName", displayName)
                        // A profile created by a single-field merge has no identity fields yet.
                        if (snapshot.getString("uid").isNullOrBlank()) put("uid", uid)
                        if (snapshot.getString("email").isNullOrBlank() && !email.isNullOrBlank()) put("email", email)
                    }
                    if (fill.isNotEmpty()) mergeUser(uid, fill).awaitWrite()
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.success(Unit)
        }
    }

    override suspend fun updateCurrency(currency: String): Result<Unit> {
        val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: return Result.failure(Exception("No user"))
        if (uid.isBlank()) return Result.failure(Exception("No user"))
        val existing = localUsers.value[uid] ?: getUser(uid) ?: User(uid = uid)
        localUsers.value = localUsers.value + (uid to existing.copy(defaultCurrency = currency))
        return try {
            kotlinx.coroutines.withTimeoutOrNull(1000) {
                mergeUser(uid, mapOf("defaultCurrency" to currency)).awaitWrite()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.success(Unit)
        }
    }

    override suspend fun updateUpiId(upiId: String?): Result<Unit> {
        val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
            ?: return Result.failure(Exception("No user"))
        val existing = localUsers.value[uid] ?: getUser(uid) ?: User(uid = uid)
        localUsers.value = localUsers.value + (uid to existing.copy(upiId = upiId))
        mergeUser(uid, mapOf("upiId" to upiId)).enqueue()
        return Result.success(Unit)
    }

    override suspend fun updateUser(user: User): Result<Unit> {
        if (user.uid.isBlank()) return Result.failure(IllegalArgumentException("User ID cannot be blank"))
        return try {
            kotlinx.coroutines.withTimeoutOrNull(1000) {
                mergeUser(user.uid, mapOf("displayName" to user.displayName)).awaitWrite()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updateLastSeenActivity(
        uid: String,
        timestamp: com.google.firebase.Timestamp
    ): Result<Unit> {
        if (uid.isBlank()) return Result.failure(IllegalArgumentException("UID cannot be blank"))
        return try {
            kotlinx.coroutines.withTimeoutOrNull(1000) {
                mergeUser(uid, mapOf("lastSeenActivityTimestamp" to timestamp)).awaitWrite()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Merge instead of update: update() is rejected when the profile doc doesn't exist yet. */
    private fun mergeUser(uid: String, fields: Map<String, Any?>) =
        usersCollection.document(uid).set(fields, SetOptions.merge())
    override fun searchUsersByEmail(query: String): Flow<List<User>> = callbackFlow {
        if (query.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val localMatches = localUsers.value.values
            .filter { it.email.contains(query, ignoreCase = true) || it.displayName.contains(query, ignoreCase = true) }
        trySend(localMatches)

        val listener = usersCollection
            .orderBy("email")
            .startAt(query)
            .endAt(query + "\uf8ff")
            .limit(10)
            .addSnapshotListener { snapshot, e ->
                if (e != null) {
                    trySend(localMatches)
                    return@addSnapshotListener
                }
                val remoteUsers = snapshot?.documents?.mapNotNull { it.toObject(User::class.java) } ?: emptyList()
                val combined = (localMatches + remoteUsers).distinctBy { it.uid }
                trySend(combined)
            }
        awaitClose { listener.remove() }
    }
}
