package com.opensplit.debug

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.google.firebase.auth.FirebaseAuth
import com.opensplit.domain.model.InviteLink
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Debug-only probe: logs the active Firestore host + a document read, for harness debugging. */
class DebugCheckActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val token = intent.getStringExtra("token").orEmpty()
        lifecycleScope.launch {
            val auth = FirebaseAuth.getInstance()
            // Force the same lazy container path the app uses, then inspect the live settings.
            val container = (application as com.opensplit.OpenSplitApp).container
            val firestore = container.firestore
            val settings = firestore.firestoreSettings
            Log.i(
                TAG,
                "uid=${auth.currentUser?.uid} host=${settings.host} ssl=${settings.isSslEnabled} " +
                    "cache=${settings.isPersistenceEnabled}"
            )
            if (token.isNotBlank()) {
                try {
                    val snap = firestore.collection("inviteLinks").document(token).get().await()
                    Log.i(TAG, "inviteLink exists=${snap.exists()} data=${snap.data}")
                    val obj = snap.toObject(InviteLink::class.java)
                    Log.i(TAG, "toObject=$obj")
                } catch (e: Exception) {
                    Log.e(TAG, "inviteLink read failed", e)
                }
                val viaRepo = container.inviteLinkRepository.get(token)
                Log.i(TAG, "repo.get=${viaRepo?.copy(createdAt = com.google.firebase.Timestamp(0, 0))}")
            }
            finish()
        }
    }

    companion object {
        private const val TAG = "OpenSplitE2E"
    }
}
