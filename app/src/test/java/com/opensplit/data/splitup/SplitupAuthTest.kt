package com.opensplit.data.splitup

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SplitupAuthTest {
    private val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("t", 0)
    private val requests = mutableListOf<Pair<String, String>>()

    private fun auth(vararg bodies: String): SplitupAuth {
        var i = 0
        val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val buf = Buffer(); chain.request().body?.writeTo(buf)
            requests += chain.request().url.encodedPath to buf.readUtf8()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("ok")
                .body(bodies[i++].toResponseBody("application/json".toMediaType())).build()
        }).build()
        return SplitupAuth(prefs, http) { "uid1" }
    }

    @Test
    fun pkceChallengeMatchesRfc7636Example() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            SplitupAuth.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk")
        )
    }

    @Test
    fun signInRegistersOnceAndBuildsAuthorizeUrl() = runBlocking {
        val a = auth("""{"client_id":"c1"}""")
        val url = a.startSignIn()
        assertEquals("/oauth/authorize", url.path)
        assertEquals("c1", url.getQueryParameter("client_id"))
        assertEquals("S256", url.getQueryParameter("code_challenge_method"))
        assertEquals(SplitupAuth.REDIRECT_URI, url.getQueryParameter("redirect_uri"))
        a.startSignIn()
        assertEquals(1, requests.count { it.first == "/oauth/register" })
    }

    @Test
    fun wrongStateIsRejectedWithoutTokenRequest() = runBlocking {
        val a = auth("""{"client_id":"c1"}""")
        a.startSignIn()
        val r = a.complete(Uri.parse("${SplitupAuth.REDIRECT_URI}?code=x&state=forged"))
        assertTrue(r.isFailure)
        assertFalse(requests.any { it.first == "/oauth/token" })
        assertFalse(a.isConnected())
    }

    @Test
    fun codeExchangeSavesTokensAndDisconnectClears() = runBlocking {
        val a = auth(
            """{"client_id":"c1"}""",
            """{"access_token":"at","refresh_token":"rt","expires_in":3600}""",
            "{}"
        )
        val state = a.startSignIn().getQueryParameter("state")
        assertTrue(a.complete(Uri.parse("${SplitupAuth.REDIRECT_URI}?code=abc&state=$state")).isSuccess)
        assertTrue(requests.last().second.contains("code_verifier="))
        assertTrue(a.isConnected())
        assertEquals("at", a.accessToken())
        a.disconnect()
        assertFalse(a.isConnected())
    }

    @Test
    fun refreshReplacesAccessToken() = runBlocking {
        val a = auth(
            """{"client_id":"c1"}""",
            """{"access_token":"at","refresh_token":"rt","expires_in":3600}""",
            """{"access_token":"at2","refresh_token":"rt2","expires_in":3600}"""
        )
        val state = a.startSignIn().getQueryParameter("state")
        a.complete(Uri.parse("${SplitupAuth.REDIRECT_URI}?code=abc&state=$state"))
        assertTrue(a.refresh())
        assertTrue(requests.last().second.contains("grant_type=refresh_token"))
        assertEquals("at2", a.accessToken())
    }

    @Test
    fun loopbackReceivesBrowserRedirect() = runBlocking {
        val a = auth()
        val waiting = async(Dispatchers.IO) { a.awaitCallback(5_000) }
        delay(300)
        withContext(Dispatchers.IO) {
            OkHttpClient().newCall(Request.Builder().url("${SplitupAuth.REDIRECT_URI}?code=c&state=s").build()).execute().close()
        }
        val uri = waiting.await()
        assertEquals("c", uri.getQueryParameter("code"))
    }
}
