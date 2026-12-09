package com.opensplit.di

import android.content.Context
import com.opensplit.data.repository.AuthRepositoryImpl
import com.opensplit.data.repository.ExpenseRepositoryImpl
import com.opensplit.data.repository.GroupRepositoryImpl
import com.opensplit.data.repository.UserRepositoryImpl
import com.opensplit.domain.repository.AuthRepository
import com.opensplit.domain.repository.ExpenseRepository
import com.opensplit.domain.repository.GroupRepository
import com.opensplit.domain.repository.UserRepository
import com.opensplit.domain.repository.UserPreferencesRepository
import com.opensplit.data.repository.UserPreferencesRepositoryImpl
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings

/**
 * Manual Dependency Injection Container.
 * (Hilt disabled due to AGP 9.1.1 compatibility in this environment)
 */
class AppContainer(
    val applicationContext: Context,
    authRepositoryOverride: AuthRepository? = null,
    userRepositoryOverride: UserRepository? = null,
    activityRepositoryOverride: com.opensplit.domain.repository.ActivityRepository? = null,
    groupRepositoryOverride: GroupRepository? = null,
    expenseRepositoryOverride: ExpenseRepository? = null,
    settlementRepositoryOverride: com.opensplit.domain.repository.SettlementRepository? = null,
    pendingInviteRepositoryOverride: com.opensplit.domain.repository.PendingInviteRepository? = null,
    friendInviteRepositoryOverride: com.opensplit.domain.repository.FriendInviteRepository? = null,
    inviteLinkRepositoryOverride: com.opensplit.domain.repository.InviteLinkRepository? = null,
    userPreferencesRepositoryOverride: UserPreferencesRepository? = null,
    friendRepositoryOverride: com.opensplit.domain.repository.FriendRepository? = null,
    storageRepositoryOverride: com.opensplit.domain.repository.StorageRepository? = null,
    aiServiceOverride: com.opensplit.data.ai.AiService? = null
) {
    val firebaseAuth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    val appUpdater: com.opensplit.data.update.AppUpdater by lazy {
        com.opensplit.data.update.AppUpdater(applicationContext)
    }

    /**
     * Firestore with offline persistence enabled so the app is usable without a
     * connection and syncs automatically when back online. Settings must be applied
     * before the instance is used for anything else — this lazy block is the single
     * creation point, so it is safe here.
     */
    val firestore: FirebaseFirestore by lazy {
        try {
            FirebaseFirestore.getInstance().apply {
                try {
                    firestoreSettings = firestoreSettings {
                        setLocalCacheSettings(persistentCacheSettings {})
                    }
                } catch (e: Exception) {
                    // Settings might have already been set
                }
            }
        } catch (e: Exception) {
            FirebaseFirestore.getInstance()
        }
    }
    
    val inviteLinkRepository: com.opensplit.domain.repository.InviteLinkRepository by lazy {
        inviteLinkRepositoryOverride ?: com.opensplit.data.repository.InviteLinkRepositoryImpl(firestore, activityRepository)
    }

    val detectedPayments: com.opensplit.data.payment.DetectedPaymentStore by lazy {
        com.opensplit.data.payment.DetectedPaymentStore(java.io.File(applicationContext.noBackupFilesDir, "detected_payments.json"))
    }

    val aiService: com.opensplit.data.ai.AiService by lazy {
        aiServiceOverride ?: com.opensplit.data.ai.AiService(userPreferencesRepository)
    }

    val authRepository: AuthRepository by lazy {
        authRepositoryOverride ?: AuthRepositoryImpl(firebaseAuth)
    }

    val userRepository: UserRepository by lazy {
        userRepositoryOverride ?: UserRepositoryImpl(firestore, applicationContext)
    }

    val activityRepository: com.opensplit.domain.repository.ActivityRepository by lazy {
        activityRepositoryOverride ?: com.opensplit.data.repository.ActivityRepositoryImpl(firestore)
    }
    
    val groupRepository: GroupRepository by lazy {
        groupRepositoryOverride ?: GroupRepositoryImpl(firestore, activityRepository)
    }

    val expenseRepository: ExpenseRepository by lazy {
        expenseRepositoryOverride ?: com.opensplit.data.splitup.SyncingExpenseRepository(
            ExpenseRepositoryImpl(firestore, activityRepository), splitupSync
        )
    }
    val settlementRepository: com.opensplit.domain.repository.SettlementRepository by lazy {
        settlementRepositoryOverride ?: com.opensplit.data.splitup.SyncingSettlementRepository(
            com.opensplit.data.repository.SettlementRepositoryImpl(firestore, activityRepository), splitupSync
        )
    }

    val splitupStore: com.opensplit.data.splitup.SplitupStore by lazy {
        com.opensplit.data.splitup.FirestoreSplitupStore(firestore)
    }
    private suspend fun splitupLinkOf(groupId: String) = groupRepository.getGroup(groupId)?.splitup
    val splitupOutbox: com.opensplit.data.splitup.SplitupOutbox by lazy {
        com.opensplit.data.splitup.SplitupOutbox(java.io.File(applicationContext.filesDir, "splitup_outbox.json"))
    }
    val splitupPuller: com.opensplit.data.splitup.SplitupPuller by lazy {
        com.opensplit.data.splitup.SplitupPuller({ tool, args -> splitupClient.call(tool, args) }, splitupStore) { groupId ->
            splitupOutbox.all().filter { it.groupId == groupId }.map { it.docId }.toSet()
        }
    }
    val splitupPusher: com.opensplit.data.splitup.SplitupPusher by lazy {
        com.opensplit.data.splitup.SplitupPusher(
            { tool, args -> splitupClient.call(tool, args) },
            splitupStore,
            splitupOutbox,
            ::splitupLinkOf
        ) { uid ->
            userRepository.getUser(uid)?.displayName?.takeIf { it.isNotBlank() }
                ?: com.opensplit.data.importing.ImportedMember.user(uid)?.displayName
                ?: "Someone"
        }
    }
    val splitupSync: com.opensplit.data.splitup.SplitupSync by lazy {
        com.opensplit.data.splitup.SplitupSync(splitupPusher, ::splitupLinkOf, { authRepository.currentUserId }) {
            com.opensplit.data.work.SplitupSyncWorker.now(applicationContext)
        }
    }
    val pendingInviteRepository: com.opensplit.domain.repository.PendingInviteRepository by lazy {
        pendingInviteRepositoryOverride ?: com.opensplit.data.repository.PendingInviteRepositoryImpl(firestore)
    }
    val friendInviteRepository: com.opensplit.domain.repository.FriendInviteRepository by lazy {
        friendInviteRepositoryOverride ?: com.opensplit.data.repository.FriendInviteRepositoryImpl(firestore, groupRepository)
    }
    val splitupHttp: okhttp3.OkHttpClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }
    val splitupAuth: com.opensplit.data.splitup.SplitupAuth by lazy {
        com.opensplit.data.splitup.SplitupAuth(
            com.opensplit.data.repository.openEncryptedPrefs(applicationContext, "splitup_tokens"),
            splitupHttp
        ) { authRepository.currentUserId }
    }
    val splitupClient: com.opensplit.data.splitup.SplitupClient by lazy {
        com.opensplit.data.splitup.SplitupClient(splitupHttp, { splitupAuth.accessToken() }, { splitupAuth.refresh() })
    }

    val userPreferencesRepository: UserPreferencesRepository by lazy {
        userPreferencesRepositoryOverride ?: UserPreferencesRepositoryImpl(applicationContext)
    }
    val friendRepository: com.opensplit.domain.repository.FriendRepository by lazy {
        friendRepositoryOverride ?: com.opensplit.data.repository.FriendRepositoryImpl(groupRepository, expenseRepository, settlementRepository)
    }
    val storageRepository: com.opensplit.domain.repository.StorageRepository by lazy {
        if (storageRepositoryOverride != null) return@lazy storageRepositoryOverride
        val storage = try {
            com.google.firebase.storage.FirebaseStorage.getInstance()
        } catch (e: Exception) {
            null
        }
        if (storage != null) {
            com.opensplit.data.repository.StorageRepositoryImpl(storage)
        } else {
            object : com.opensplit.domain.repository.StorageRepository {
                override suspend fun uploadReceipt(groupId: String, localUri: android.net.Uri): Result<String> {
                    return Result.success(localUri.toString())
                }
            }
        }
    }
}

