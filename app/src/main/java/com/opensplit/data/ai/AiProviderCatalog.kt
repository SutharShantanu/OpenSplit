package com.opensplit.data.ai

/** A supported AI backend. Keys and chosen model are stored per provider id in preferences. */
data class AiProviderInfo(
    val id: String,
    val name: String,
    val description: String,
    /** Used only until the user picks from the live list; the UI never shows a hardcoded list. */
    val defaultModel: String,
    val defaultBaseUrl: String,
    val helpUrl: String,
    /** Cheapest model used by "Test key"; falls back to [defaultModel]. */
    val testModel: String = defaultModel
)

const val CLOUD_FREE_PROVIDER_ID = "cloud_free"

val CLOUD_FREE_PROVIDER_INFO = AiProviderInfo(
    id = CLOUD_FREE_PROVIDER_ID,
    name = "OpenSplit AI (Open Source)",
    description = "Built-in pre-hosted open-source AI (gpt-oss-20b, Llama 3.3, Mistral, Qwen VL). Works with no API key or Google account.",
    defaultModel = "openai-fast",
    defaultBaseUrl = "https://text.pollinations.ai/openai",
    helpUrl = "https://github.com/SutharShantanu/OpenSplit",
    testModel = "openai-fast"
)

val AI_PROVIDERS_CATALOG = listOf(
    CLOUD_FREE_PROVIDER_INFO,
    AiProviderInfo(
        id = "anthropic",
        name = "Anthropic Claude",
        description = "Strong document understanding for receipts and natural-language expenses.",
        defaultModel = "claude-opus-5-5",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        helpUrl = "https://console.anthropic.com/settings/keys",
        testModel = "claude-haiku-5-5"
    ),
    AiProviderInfo(
        id = "openai",
        name = "OpenAI",
        description = "GPT models for parsing, categorisation and insights.",
        defaultModel = "gpt-4o-mini",
        defaultBaseUrl = "https://api.openai.com/v1",
        helpUrl = "https://platform.openai.com/api-keys"
    ),
    AiProviderInfo(
        id = "gemini",
        name = "Google Gemini",
        description = "Fast multimodal models with generous usage limits.",
        defaultModel = "gemini-2.5-flash",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        helpUrl = "https://aistudio.google.com/app/apikey"
    ),
    AiProviderInfo(
        id = "groq",
        name = "Groq",
        description = "Very fast inference for open-weight models (OpenAI-compatible).",
        defaultModel = "llama-3.3-70b-versatile",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        helpUrl = "https://console.groq.com/keys",
        testModel = "llama-3.1-8b-instant"
    ),
    AiProviderInfo(
        id = "mistral",
        name = "Mistral AI",
        description = "European open-weight and specialised models (OpenAI-compatible).",
        defaultModel = "mistral-small-latest",
        defaultBaseUrl = "https://api.mistral.ai/v1",
        helpUrl = "https://console.mistral.ai/api-keys"
    ),
    AiProviderInfo(
        id = "deepseek",
        name = "DeepSeek",
        description = "Efficient reasoning models (OpenAI-compatible).",
        defaultModel = "deepseek-chat",
        defaultBaseUrl = "https://api.deepseek.com",
        helpUrl = "https://platform.deepseek.com/api_keys"
    ),
    AiProviderInfo(
        id = "custom",
        name = "Custom / Local (Ollama, OpenRouter)",
        description = "Any OpenAI-compatible endpoint, including self-hosted models.",
        defaultModel = "llama3:latest",
        defaultBaseUrl = "http://localhost:11434/v1",
        helpUrl = "https://ollama.com"
    )
)

fun providerInfo(id: String): AiProviderInfo = AI_PROVIDERS_CATALOG.first { it.id == id }
