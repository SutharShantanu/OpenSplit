package com.opensplit.data.ai

import com.opensplit.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class AiServiceOpenSourceDefaultTest {

    private fun fakePrefs(
        activeProvider: String = CLOUD_FREE_PROVIDER_ID,
        keys: Map<String, String> = emptyMap(),
        aiEnabled: Boolean = true
    ): UserPreferencesRepository = Proxy.newProxyInstance(
        UserPreferencesRepository::class.java.classLoader,
        arrayOf(UserPreferencesRepository::class.java)
    ) { _, method, _ ->
        when (method.name) {
            "getAiEnabledFlow" -> flowOf(aiEnabled)
            "getAiDisabledFeaturesFlow" -> flowOf(emptySet<String>())
            "getAiProviderFlow" -> flowOf(activeProvider)
            "getProviderApiKeysFlow" -> flowOf(keys)
            "getProviderModelsFlow" -> flowOf(emptyMap<String, String>())
            else -> flowOf(Unit)
        }
    } as UserPreferencesRepository

    @Test
    fun `built-in open-source AI works with no api key and no Google sign-in`() = runTest {
        val service = AiService(prefs = fakePrefs(), hasSignedInUser = { false })
        val cfg = service.configFor(CLOUD_FREE_PROVIDER_ID)
        assertNotNull(cfg)
        assertEquals("", cfg!!.apiKey)
        assertEquals("https://text.pollinations.ai/openai", cfg.baseUrl)
        assertEquals(listOf(CLOUD_FREE_PROVIDER_ID), service.fallbackOrder())
        assertTrue(service.availability(AiFeature.NATURAL_LANGUAGE).first())
        assertTrue(service.unlocked.first())
    }

    @Test
    fun `custom BYOK key runs first and falls back to open-source default`() = runTest {
        val service = AiService(
            prefs = fakePrefs(activeProvider = "groq", keys = mapOf("groq" to "gsk_123")),
            hasSignedInUser = { false }
        )
        assertEquals(listOf("groq", CLOUD_FREE_PROVIDER_ID), service.fallbackOrder())
    }
}
