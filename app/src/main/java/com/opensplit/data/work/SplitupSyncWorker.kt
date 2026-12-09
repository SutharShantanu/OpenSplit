package com.opensplit.data.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.opensplit.OpenSplitApp
import com.opensplit.data.splitup.SplitupError
import com.opensplit.domain.model.Group
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/** Sends queued changes to Splitup, then pulls every group this user linked. */
class SplitupSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? OpenSplitApp)?.container ?: return Result.success()
        val uid = container.authRepository.currentUserId ?: return Result.success()
        if (!container.splitupAuth.isConnected()) return Result.success()
        return try {
            container.splitupPusher.drain()
            val groups = container.firestore.collection("groups")
                .whereEqualTo("splitup.linkedBy", uid).get().await()
                .documents.mapNotNull { it.toObject(Group::class.java)?.copy(id = it.id) }
            for (group in groups) {
                val link = group.splitup ?: continue
                container.splitupPuller.pull(group.id, link)
            }
            Result.success()
        } catch (e: SplitupError.Network) {
            Result.retry()
        } catch (e: SplitupError.Unauthorized) {
            Result.success() // the sync screen shows "Reconnect Splitup"
        }
    }

    companion object {
        private const val PERIODIC = "splitup-sync"
        private const val NOW = "splitup-sync-now"
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun periodic(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SplitupSyncWorker>(15, TimeUnit.MINUTES).setConstraints(online).build()
            )
        }

        /** Runs a sync as soon as the device is online; chained after a running one, never cancelling it mid-push. */
        fun now(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<SplitupSyncWorker>().setConstraints(online).build()
            )
        }
    }
}
