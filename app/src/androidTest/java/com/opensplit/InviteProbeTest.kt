package com.opensplit

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.opensplit.domain.model.InviteLink
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Debug harness probe: reads and joins an invite link through the real repository,
 * signed in as the second test identity, against the local Firebase emulators.
 */
@RunWith(AndroidJUnit4::class)
class InviteProbeTest {
    @Test
    fun readAndJoinInvite() = runBlocking<Unit> {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val app = ctx.applicationContext as OpenSplitApp
        val token = InstrumentationRegistry.getArguments().getString("token")
            ?: "8aHD8HbtxDNiMmjF4ngq"
        val auth = FirebaseAuth.getInstance()
        auth.signInWithEmailAndPassword("priya@opensplit.test", "Test1234!").await()
        val uid = auth.currentUser?.uid.orEmpty()
        Log.i(TAG, "uid=$uid token=$token")
        Log.i(TAG, "settings=${FirebaseFirestore.getInstance().firestoreSettings.host}")

        val snap = FirebaseFirestore.getInstance().collection("inviteLinks").document(token).get().await()
        Log.i(TAG, "snapshot exists=${snap.exists()} data=${snap.data}")
        try {
            val obj = snap.toObject(InviteLink::class.java)
            Log.i(TAG, "toObject=$obj")
        } catch (e: Exception) {
            Log.e(TAG, "toObject failed", e)
        }

        val link = app.container.inviteLinkRepository.get(token)
        Log.i(TAG, "repo.get=$link")
        assertNotNull("repository get returned null", link)

        val result = app.container.inviteLinkRepository.join(token, uid)
        Log.i(TAG, "repo.join success=${result.isSuccess} value=${result.getOrNull()} error=${result.exceptionOrNull()}")
    }

    companion object {
        private const val TAG = "OpenSplitE2E"
    }
}
