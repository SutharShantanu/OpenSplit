package com.opensplit.data.splitup

import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * OAuth 2.1 sign-in to Splitup (public client, PKCE S256). Splitup only accepts https or loopback
 * redirect URIs, so the app listens on [REDIRECT_URI] while the browser is open (RFC 8252 §7.3).
 * Tokens live in [prefs] (EncryptedSharedPreferences in the app), keyed per OpenSplit user.
 */
class SplitupAuth(
    private val prefs: SharedPreferences,
    private val http: OkHttpClient,
    private val uid: () -> String?
) {
    private val _connected = MutableStateFlow(isConnected())
    val connected: StateFlow<Boolean> = _connected

    private fun key(name: String) = "${uid().orEmpty()}:$name"
    private fun get(name: String) = prefs.getString(key(name), null)

    fun isConnected(): Boolean = uid() != null && get("refresh") != null

    /** Registers the app once, then returns the authorize URL to open in the browser. */
    suspend fun startSignIn(): Uri {
        val clientId = prefs.getString("client_id", null) ?: run {
            val body = JSONObject()
                .put("client_name", "OpenSplit")
                .put("redirect_uris", org.json.JSONArray().put(REDIRECT_URI))
                .put("grant_types", org.json.JSONArray().put("authorization_code").put("refresh_token"))
                .put("response_types", org.json.JSONArray().put("code"))
                .put("token_endpoint_auth_method", "none")
                .put("scope", SCOPE)
                .toString().toRequestBody("application/json".toMediaType())
            post("/oauth/register", body).getString("client_id").also { prefs.edit { putString("client_id", it) } }
        }
        val verifier = random(32)
        val state = random(16)
        prefs.edit { putString(key("verifier"), verifier); putString(key("state"), state) }
        return Uri.parse("${SplitupClient.ORIGIN}/oauth/authorize").buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", SCOPE)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge(verifier))
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
    }

    /** Finishes sign-in from the redirect; rejects a callback whose state we did not issue. */
    suspend fun complete(callback: Uri): Result<Unit> = runCatching {
        val expected = get("state")
        val state = callback.getQueryParameter("state")
        require(expected != null && state == expected) { "Sign-in link did not match. Try again." }
        callback.getQueryParameter("error")?.let { error(callback.getQueryParameter("error_description") ?: it) }
        val code = requireNotNull(callback.getQueryParameter("code")) { "Splitup did not return a code." }
        saveTokens(post("/oauth/token", FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("client_id", prefs.getString("client_id", null).orEmpty())
            .add("code_verifier", get("verifier").orEmpty())
            .build()))
        prefs.edit { remove(key("state")); remove(key("verifier")) }
    }

    suspend fun accessToken(): String {
        val expiresAt = prefs.getLong(key("expires_at"), 0)
        if (System.currentTimeMillis() > expiresAt - 60_000) refresh()
        return get("access") ?: throw SplitupError.Unauthorized()
    }

    suspend fun refresh(): Boolean {
        val refresh = get("refresh") ?: return false
        return try {
            saveTokens(post("/oauth/token", FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", refresh)
                .add("client_id", prefs.getString("client_id", null).orEmpty())
                .build()))
            true
        } catch (e: SplitupError.Validation) {
            false
        }
    }

    suspend fun disconnect() {
        get("refresh")?.let { token ->
            runCatching {
                post("/oauth/revoke", FormBody.Builder().add("token", token)
                    .add("client_id", prefs.getString("client_id", null).orEmpty()).build())
            }
        }
        prefs.edit { listOf("access", "refresh", "expires_at", "me").forEach { remove(key(it)) } }
        _connected.value = false
    }

    /** Waits for the browser's redirect to [REDIRECT_URI] and returns it. */
    suspend fun awaitCallback(timeoutMs: Int = 300_000): Uri = withContext(Dispatchers.IO) {
        ServerSocket(PORT, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = timeoutMs
            while (true) {
                val socket = try { server.accept() } catch (e: SocketTimeoutException) { throw IOException("Sign-in timed out") }
                socket.use { s ->
                    val line = s.getInputStream().bufferedReader().readLine().orEmpty()
                    val path = line.split(" ").getOrNull(1).orEmpty()
                    val ok = path.startsWith(CALLBACK_PATH)
                    val html = if (ok) DONE_PAGE else "Not found"
                    s.getOutputStream().write(
                        ("HTTP/1.1 ${if (ok) "200 OK" else "404 Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\n" +
                            "Connection: close\r\nContent-Length: ${html.toByteArray().size}\r\n\r\n$html").toByteArray()
                    )
                    if (ok) return@withContext Uri.parse("http://127.0.0.1:$PORT$path")
                }
            }
            @Suppress("UNREACHABLE_CODE") error("unreachable")
        }
    }

    private fun saveTokens(json: JSONObject) {
        prefs.edit {
            putString(key("access"), json.getString("access_token"))
            json.optString("refresh_token").takeIf { it.isNotBlank() }?.let { putString(key("refresh"), it) }
            putLong(key("expires_at"), System.currentTimeMillis() + json.optLong("expires_in", 3600) * 1000)
        }
        _connected.value = isConnected()
    }

    private suspend fun post(path: String, body: RequestBody): JSONObject = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(SplitupClient.ORIGIN + path).post(body).build()
        val (code, text) = try {
            http.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
        } catch (e: IOException) {
            throw SplitupError.Network(e)
        }
        val json = runCatching { JSONObject(text.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        if (code in 500..599) throw SplitupError.Network(IOException("HTTP $code"))
        if (code !in 200..299) throw SplitupError.Validation(json.optString("error_description", json.optString("error", "HTTP $code")))
        json
    }

    companion object {
        const val PORT = 47613
        const val CALLBACK_PATH = "/splitup/callback"
        const val REDIRECT_URI = "http://127.0.0.1:$PORT$CALLBACK_PATH"
        const val SCOPE = "splitup.read splitup.write"
        private const val DONE_PAGE = "<!doctype html><meta name=viewport content='width=device-width'>" +
            "<body style='font-family:sans-serif;text-align:center;padding:48px'><h2>Splitup connected</h2>" +
            "<p><a href='intent:#Intent;package=open.split_07;action=android.intent.action.MAIN;" +
            "category=android.intent.category.LAUNCHER;end'>Return to OpenSplit</a></p></body>"

        fun challenge(verifier: String): String = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )

        private fun random(bytes: Int): String = Base64.encodeToString(
            ByteArray(bytes).also { SecureRandom().nextBytes(it) },
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
    }
}
