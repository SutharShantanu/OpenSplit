package com.opensplit.debug

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.google.firebase.auth.FirebaseAuth
import com.opensplit.MainActivity
import com.opensplit.OpenSplitApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Debug-only helper that signs a test identity into the Auth emulator, writes its profile
 * document, and opens the normal app. Invoked over adb so UI automation does not have to
 * drive a login form:
 *
 *   adb shell am start -n open.split_07/com.opensplit.debug.DebugSignInActivity \
 *     --es email alex@opensplit.test --es name "Alex Kumar"
 */
class DebugSignInActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val status = TextView(this).apply {
            text = "Signing in to test backend…"
            textSize = 18f
            setPadding(48, 96, 48, 48)
        }
        setContentView(status)

        val email = intent.getStringExtra("email") ?: "alex@opensplit.test"
        val name = intent.getStringExtra("name") ?: email.substringBefore('@')
        val password = intent.getStringExtra("password") ?: "Test1234!"

        lifecycleScope.launch {
            val auth = FirebaseAuth.getInstance()
            var error: Throwable? = null
            try {
                auth.createUserWithEmailAndPassword(email, password).await()
            } catch (signUpError: Exception) {
                try {
                    auth.signInWithEmailAndPassword(email, password).await()
                } catch (signInError: Exception) {
                    error = signInError
                }
            }

            val user = auth.currentUser
            if (error != null || user == null) {
                status.text = "Sign-in failed: ${error?.message}"
                Log.e(TAG, "Test sign-in failed for $email", error)
                return@launch
            }

            val app = application as OpenSplitApp
            app.container.userRepository.createUserIfNotFound(user.uid, name, email, null)
            Log.i(TAG, "Signed in ${user.uid} ($email); opening app")
            startActivity(
                Intent(this@DebugSignInActivity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            finish()
        }
    }

    companion object {
        private const val TAG = "OpenSplitE2E"
    }
}
