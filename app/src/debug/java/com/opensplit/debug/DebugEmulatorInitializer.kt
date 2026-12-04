package com.opensplit.debug

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Debug-only startup hook for the multi-emulator E2E harness.
 *
 * A ContentProvider is created before Application.onCreate(), so pointing Auth and
 * Firestore at the emulator here covers every Firebase client the app creates later.
 * This file lives in `src/debug`; release builds are untouched.
 */
class DebugEmulatorInitializer : ContentProvider() {
    override fun onCreate(): Boolean {
        val ctx = context ?: return true
        return try {
            if (FirebaseApp.getApps(ctx).isEmpty()) {
                FirebaseApp.initializeApp(ctx)
            }
            FirebaseAuth.getInstance().useEmulator(EMULATOR_HOST, AUTH_PORT)
            FirebaseFirestore.getInstance().useEmulator(EMULATOR_HOST, FIRESTORE_PORT)
            Log.i(TAG, "Firebase Auth/Firestore pointed at $EMULATOR_HOST emulators")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to point Firebase at the emulator", e)
            false
        }
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0

    companion object {
        private const val TAG = "OpenSplitE2E"
        const val EMULATOR_HOST = "10.0.2.2"
        const val AUTH_PORT = 9099
        const val FIRESTORE_PORT = 8080
    }
}
