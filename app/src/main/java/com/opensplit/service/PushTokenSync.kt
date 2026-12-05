package com.opensplit.service

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging

object PushTokenSync {
    @Volatile
    private var started = false

    fun start() {
        if (started) return
        started = true
        try {
            val auth = FirebaseAuth.getInstance()
            auth.addAuthStateListener { firebaseAuth ->
                if (firebaseAuth.currentUser != null) sync()
            }
            if (auth.currentUser != null) sync()
        } catch (_: Exception) {
        }
    }

    fun sync() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        try {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                if (token.isBlank()) return@addOnSuccessListener
                if (FirebaseAuth.getInstance().currentUser?.uid != uid) return@addOnSuccessListener
                FirebaseFirestore.getInstance()
                    .collection("users")
                    .document(uid)
                    .set(mapOf("fcmToken" to token), SetOptions.merge())
            }
        } catch (_: Exception) {
        }
    }
}
