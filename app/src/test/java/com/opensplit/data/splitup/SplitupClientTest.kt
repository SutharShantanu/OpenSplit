package com.opensplit.data.splitup

import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SplitupClientTest {
    private fun toolResult(text: String, isError: Boolean = false) =
        "event: message\ndata: " + JSONObject()
            .put("jsonrpc", "2.0").put("id", 1)
            .put("result", JSONObject()
                .put("content", org.json.JSONArray().put(JSONObject().put("type", "text").put("text", text)))
                .put("isError", isError))
            .toString() + "\n\n"

    private fun toolResultWithStructured(text: String, structured: JSONObject) =
        "event: message\ndata: " + JSONObject()
            .put("jsonrpc", "2.0").put("id", 1)
            .put("result", JSONObject()
                .put("content", org.json.JSONArray().put(JSONObject().put("type", "text").put("text", text)))
                .put("structuredContent", structured)
                .put("isError", false))
            .toString() + "\n\n"

    /** Serves [responses] in order as (code, body) and records each request's Authorization header. */
    private fun client(
        vararg responses: Pair<Int, String>,
        refresh: suspend () -> Boolean = { false },
        minGapMs: Long = 0,
        sleep: suspend (Long) -> Unit = {}
    ): Pair<SplitupClient, MutableList<String?>> {
        val auth = mutableListOf<String?>()
        var i = 0
        var token = "t1"
        val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            auth += chain.request().header("Authorization")
            val (code, body) = responses[i++]
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("x")
                .body(body.toResponseBody("text/event-stream".toMediaType())).build()
        }).build()
        return SplitupClient(http, { token }, { token = "t2"; refresh() }, minGapMs, sleep) to auth
    }

    @Test
    fun parseSseReadsDataLine() {
        assertEquals(1, SplitupClient.parseSse("event: message\ndata: {\"id\":1}\n\n").getInt("id"))
        assertEquals(2, SplitupClient.parseSse("{\"id\":2}").getInt("id"))
    }

    @Test
    fun callReturnsParsedToolText() = runTest {
        val (c, auth) = client(200 to toolResult("{\"name\":\"Shantanu\"}"))
        assertEquals("Shantanu", c.call("whoami").getString("name"))
        assertEquals("Bearer t1", auth.single())
    }

    @Test
    fun proseWriteResultParsesStructuredContent() = runTest {
        val expense = JSONObject().put("id", 385)
        val (c, _) = client(200 to toolResultWithStructured(
            "Recorded expense #385.\n\n{\"expense\":{\"id\":385}}", JSONObject().put("expense", expense)))
        assertEquals(385, c.call("add_expense").getJSONObject("expense").getInt("id"))
    }

    @Test
    fun proseWriteResultFallsBackToTrailingJson() = runTest {
        val (c, _) = client(200 to toolResult("Recorded expense #385.\n\n{\"expense\":{\"id\":385}}"))
        assertEquals(385, c.call("add_expense").getJSONObject("expense").getInt("id"))
    }

    @Test
    fun unauthorizedRefreshesOnceThenRetries() = runTest {
        var refreshed = 0
        val (c, auth) = client(401 to "", 200 to toolResult("{}"), refresh = { refreshed++; true })
        c.call("whoami")
        assertEquals(1, refreshed)
        assertEquals(listOf("Bearer t1", "Bearer t2"), auth)
    }

    @Test
    fun unauthorizedWithoutRefreshThrows() = runTest {
        val (c, _) = client(401 to "", refresh = { false })
        try { c.call("whoami"); fail() } catch (e: SplitupError.Unauthorized) {}
    }

    @Test
    fun changedSinceErrorIsConflict() = runTest {
        val (c, _) = client(200 to toolResult("Expense changed since 2026-12-09T10:00:00Z", isError = true))
        try { c.call("edit_expense"); fail() } catch (e: SplitupError.Conflict) {}
    }

    @Test
    fun otherToolErrorIsValidation() = runTest {
        val (c, _) = client(200 to toolResult("amount must be positive", isError = true))
        try { c.call("add_expense"); fail() } catch (e: SplitupError.Validation) {
            assertTrue(e.message!!.contains("positive"))
        }
    }

    @Test
    fun rateLimitedWaitsThenRetries() = runTest {
        val waits = mutableListOf<Long>()
        val (c, auth) = client(429 to "", 200 to toolResult("{}"), sleep = { waits += it })
        c.call("whoami")
        assertEquals(2, auth.size)
        assertEquals(1, waits.size)
        assertTrue(waits.single() >= 1_000)
    }

    @Test
    fun serverErrorIsNetwork() = runTest {
        val (c, _) = client(500 to "")
        try { c.call("whoami"); fail() } catch (e: SplitupError.Network) {}
    }
}
