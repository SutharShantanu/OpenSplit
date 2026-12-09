package com.opensplit.data.splitup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

sealed class SplitupError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Unauthorized : SplitupError("Splitup sign-in expired. Reconnect Splitup.")
    /** Splitup refused an edit because the expense changed since the version we hold. */
    class Conflict(message: String) : SplitupError(message)
    /** Splitup rejected the request itself; retrying the same request will not help. */
    class Validation(message: String) : SplitupError(message)
    /** Offline, timeout or server error; safe to retry later. */
    class Network(cause: Throwable?) : SplitupError(cause?.message ?: "Network error", cause)
}

/**
 * Calls Splitup's MCP server (JSON-RPC over streamable HTTP, stateless).
 * Splitup has no REST API; MCP tools are its only programmatic surface.
 */
class SplitupClient(
    private val http: OkHttpClient,
    private val token: suspend () -> String,
    private val refresh: suspend () -> Boolean
) {
    private val ids = AtomicInteger()

    /** Runs [tool] and returns its result, which Splitup sends as JSON text in `content[0].text`. */
    suspend fun call(tool: String, args: JSONObject = JSONObject()): JSONObject {
        val body = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", ids.incrementAndGet())
            .put("method", "tools/call")
            .put("params", JSONObject().put("name", tool).put("arguments", args))
            .toString()
        var response = post(body, token())
        if (response.first == 401) {
            if (!refresh()) throw SplitupError.Unauthorized()
            response = post(body, token())
            if (response.first == 401) throw SplitupError.Unauthorized()
        }
        val (code, text) = response
        if (code !in 200..299) throw SplitupError.Network(IOException("HTTP $code"))
        val envelope = parseSse(text)
        envelope.optJSONObject("error")?.let { throw SplitupError.Validation(it.optString("message")) }
        val result = envelope.getJSONObject("result")
        val content = result.optJSONArray("content")?.optJSONObject(0)?.optString("text").orEmpty()
        if (result.optBoolean("isError")) {
            if (content.contains("changed since", ignoreCase = true)) throw SplitupError.Conflict(content)
            throw SplitupError.Validation(content)
        }
        return if (content.isBlank()) JSONObject() else JSONObject(content)
    }

    private suspend fun post(body: String, bearer: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(ENDPOINT)
            .header("Authorization", "Bearer $bearer")
            .header("Accept", "application/json, text/event-stream")
            .header("MCP-Protocol-Version", PROTOCOL_VERSION)
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        try {
            http.newCall(request).execute().use { it.code to (it.body?.string().orEmpty()) }
        } catch (e: IOException) {
            throw SplitupError.Network(e)
        }
    }

    companion object {
        const val ORIGIN = "https://splitup.sunnydx.dev"
        const val ENDPOINT = "$ORIGIN/mcp"
        const val PROTOCOL_VERSION = "2025-06-18"

        /** The JSON-RPC message from an SSE body (last `data:` line), or a plain JSON body. */
        fun parseSse(body: String): JSONObject {
            val data = body.lineSequence().filter { it.startsWith("data:") }.lastOrNull()
            return JSONObject(data?.removePrefix("data:")?.trim() ?: body.trim())
        }
    }
}
