package com.opensplit.data.ai

import com.opensplit.domain.model.ExpenseItem
import com.opensplit.domain.model.SplitType
import com.opensplit.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Every place AI can act. Each can be switched off in Settings; all have offline fallbacks. */
enum class AiFeature(val label: String, val description: String) {
    CATEGORIZE("Smart categories", "Suggest a category while you type an expense"),
    RECEIPT_SCAN("Receipt scanning", "Read merchant, total and line items from a photo"),
    NATURAL_LANGUAGE("Describe an expense", "Turn a sentence into a filled-in expense"),
    INSIGHTS("Spending insights", "Short written takeaways on the Insights tab"),
    SPLIT_SUGGEST("Split suggestions", "Recommend equal, itemized or other splits"),
    ICON_SUGGEST("Group icons", "Pick a group avatar from its name")
}

data class ParsedReceipt(
    val merchant: String?,
    val total: Double?,
    val currency: String?,
    val dateIso: String?,
    val items: List<ExpenseItem>,
    val lowConfidence: Boolean,
    val paidByName: String? = null,
    val tax: Double? = null,
    val tip: Double? = null,
    val handlingFee: Double? = null,
    val deliveryCharge: Double? = null
)

data class ParsedExpense(
    val description: String,
    val amount: Double?,
    val category: String?,
    val paidByName: String?,
    val participantNames: List<String>,
    val splitType: SplitType?,
    val source: Source
) {
    enum class Source { AI, LOCAL }
}

/**
 * Single entry point for every AI feature. Resolves the active provider from preferences,
 * enforces the master and per-feature switches, counts usage, and never throws: a null
 * result means "use the fallback", and callers always have one.
 */
class AiService(
    private val prefs: UserPreferencesRepository,
    private val hasSignedInUser: () -> Boolean = {
        runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null }.getOrDefault(false)
    }
) {

    val dailyQuotaRemaining = kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)
    val dailyQuotaLimit = kotlinx.coroutines.flow.MutableStateFlow<Int>(20)
    val userAiPlan = kotlinx.coroutines.flow.MutableStateFlow<String>("open_source")
    val isDailyQuotaExhausted = kotlinx.coroutines.flow.MutableStateFlow<Boolean>(false)

    private fun currentFirebaseUid(): String? =
        runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()

    suspend fun updateUserPlan(newPlan: String, customLimit: Int? = null): Result<Unit> {
        val uid = currentFirebaseUid() ?: return Result.failure(Exception("Not signed in"))
        return withContext(Dispatchers.IO) {
            runCatching {
                val updates = mutableMapOf<String, Any>("plan" to newPlan.lowercase())
                if (customLimit != null) {
                    updates["dailyLimit"] = customLimit
                }
                com.google.firebase.firestore.FirebaseFirestore.getInstance()
                    .collection("users")
                    .document(uid)
                    .set(updates, com.google.firebase.firestore.SetOptions.merge())
                    .await()
                userAiPlan.value = newPlan.lowercase()
                dailyQuotaLimit.value = customLimit ?: when (newPlan.lowercase()) {
                    "ultra" -> 500
                    "pro" -> 100
                    else -> 20
                }
                refreshDailyQuota()
            }
        }
    }

    suspend fun refreshDailyQuota() {
        // Built-in AI runs on keyless open-source pre-hosted endpoints without a Google quota backend.
        if (userAiPlan.value == "open_source") {
            isDailyQuotaExhausted.value = false
            return
        }
    }

    /** Fully resolved config for the active provider, or null when AI is off or has no key. */
    suspend fun activeConfig(): AiConfig? {
        if (!prefs.aiEnabledFlow.first()) return null
        val id = prefs.aiProviderFlow.first()
        return configFor(id)
    }

    suspend fun configFor(providerId: String, keyOverride: String? = null, modelOverride: String? = null, baseUrlOverride: String? = null): AiConfig? {
        if (providerId == CLOUD_FREE_PROVIDER_ID) {
            return AiConfig(
                CLOUD_FREE_PROVIDER_ID,
                "",
                modelOverride ?: CLOUD_FREE_PROVIDER_INFO.defaultModel,
                baseUrlOverride ?: CLOUD_FREE_PROVIDER_INFO.defaultBaseUrl
            )
        }
        val info = AI_PROVIDERS_CATALOG.firstOrNull { it.id == providerId } ?: return null
        val key = keyOverride ?: prefs.providerApiKeysFlow.first()[providerId].orEmpty()
        if (key.isBlank() && providerId != "custom") return null
        val model = modelOverride ?: prefs.providerModelsFlow.first()[providerId]
            ?: if (providerId == "custom") prefs.customModelFlow.first() else info.defaultModel
        val baseUrl = baseUrlOverride ?: if (providerId == "custom") prefs.customEndpointFlow.first() else info.defaultBaseUrl
        return AiConfig(providerId, key, model, baseUrl)
    }

    /** Emits true while [feature] can run: master on, feature on, at least one provider usable. */
    fun availability(feature: AiFeature): Flow<Boolean> = combine(
        prefs.aiEnabledFlow, prefs.aiDisabledFeaturesFlow, prefs.aiProviderFlow, prefs.providerApiKeysFlow
    ) { enabled, disabled, provider, keys ->
        enabled && feature.name !in disabled && hasAnyKey(provider, keys)
    }

    private fun hasAnyKey(activeProvider: String, keys: Map<String, String>): Boolean {
        // Keyless open-source pre-hosted AI is always available without a personal key or Google account.
        val isCloudFreeAvailable = true
        return isCloudFreeAvailable || activeProvider == "custom" || keys.any { (id, k) -> id != "custom" && k.isNotBlank() }
    }

    /**
     * Providers to try, in order: the active one first, then every other provider that has a key
     * (catalogue order). Custom endpoints only take part when they are the active provider.
     */
    suspend fun fallbackOrder(): List<String> {
        val active = prefs.aiProviderFlow.first()
        val keys = prefs.providerApiKeysFlow.first()
        val hasCloudFree = true

        val list = mutableListOf<String>()
        if (active == CLOUD_FREE_PROVIDER_ID && hasCloudFree) {
            list.add(CLOUD_FREE_PROVIDER_ID)
        } else if (active == "custom" || !keys[active].isNullOrBlank()) {
            list.add(active)
        }

        AI_PROVIDERS_CATALOG.forEach { p ->
            if (p.id != active && p.id != "custom" && p.id != CLOUD_FREE_PROVIDER_ID && !keys[p.id].isNullOrBlank()) {
                list.add(p.id)
            }
        }

        if (hasCloudFree && CLOUD_FREE_PROVIDER_ID !in list) {
            list.add(CLOUD_FREE_PROVIDER_ID)
        }
        return list
    }

    suspend fun isAvailable(feature: AiFeature): Boolean = availability(feature).first()

    /**
     * Where the most recent answer came from, for the badge next to a suggestion: "Local" for a
     * custom endpoint on this device or network (e.g. Ollama), "Cloud" for everything else.
     */
    suspend fun lastSourceLabel(): String =
        if (lastProviderUsed == "custom" && isLocalHost(runCatching { java.net.URI(prefs.customEndpointFlow.first()).host }.getOrNull()))
            "Local" else "Cloud"

    /** Runs one request on the active provider. Null when unavailable or on any failure. */
    /** Message of the most recent provider failure, for inline UI status. */
    @Volatile var lastError: String? = null
        private set

    /** Provider that answered the most recent successful call (for "used fallback" hints). */
    @Volatile var lastProviderUsed: String? = null
        private set

    private suspend fun ask(feature: AiFeature, request: AiRequest): String? {
        lastError = null
        if (!isAvailable(feature)) return null
        // One key running out (quota, outage, retired model) must not take every AI feature down:
        // walk the configured keys until one answers.
        for (id in fallbackOrder()) {
            val config = configFor(id) ?: continue
            val reply = withContext(Dispatchers.IO) {
                runCatching { AiProvider.forProvider(config.providerId).completeAsync(AiProvider.httpClient, config, request) }
            }
            reply.onSuccess {
                prefs.incrementAiUsage(config.providerId, it.tokens ?: 0)
                lastProviderUsed = config.providerId
                return it.text
            }.onFailure { e ->
                lastError = e.message
                if (e.message?.contains("Daily AI limit reached") == true || e.message?.contains("Daily free AI limit reached") == true) {
                    isDailyQuotaExhausted.value = true
                    dailyQuotaRemaining.value = 0
                }
                android.util.Log.w("AiService", "${feature.name} via ${config.providerId}/${config.model} failed: ${e.message}; trying next key")
                // Retired model: adopt the replacement the provider names and retry this key once.
                val next = suggestedModel(e.message)
                if (next != null && next != config.model && config.providerId != CLOUD_FREE_PROVIDER_ID) {
                    val healed = withContext(Dispatchers.IO) {
                        runCatching { AiProvider.forProvider(config.providerId).completeAsync(AiProvider.httpClient, config.copy(model = next), request) }
                    }
                    healed.onSuccess {
                        if (config.providerId == "custom") prefs.setCustomModel(next) else prefs.setProviderModel(config.providerId, next)
                        prefs.incrementAiUsage(config.providerId, it.tokens ?: 0)
                        lastProviderUsed = config.providerId
                        return it.text
                    }
                }
            }
        }
        return null
    }

    /** True while the master switch is on and the active provider has a key: the UI lock gate. */
    val unlocked: Flow<Boolean> = combine(prefs.aiEnabledFlow, prefs.aiProviderFlow, prefs.providerApiKeysFlow) { enabled, provider, keys ->
        enabled && hasAnyKey(provider, keys)
    }

    /** Models the given key can use right now, fetched from the provider. */
    suspend fun listModels(providerId: String, key: String, baseUrl: String?): Result<List<String>> {
        val info = AI_PROVIDERS_CATALOG.firstOrNull { it.id == providerId }
            ?: return Result.failure(AiException("Unknown provider"))
        val config = AiConfig(providerId, key, info.defaultModel, baseUrl ?: info.defaultBaseUrl)
        return withContext(Dispatchers.IO) {
            runCatching { AiProvider.forProvider(providerId).listModels(AiProvider.httpClient, config) }
        }
    }

    /** Outcome of a key test: the model the service settled on and what it replied. */
    data class AiTestResult(val model: String, val reply: String)

    /** Replacement model named in a provider error such as "...use models/gemini-x...". */
    fun suggestedModel(message: String?): String? =
        message?.let { Regex("use (?:models/)?([A-Za-z0-9._-]+)").find(it)?.groupValues?.get(1) }

    /**
     * Proves a key works and picks its model, so the user never chooses one: the provider's live
     * model list is fetched, a sensible candidate is tried, and a "retired, use X" error is followed once.
     */
    suspend fun testKey(providerId: String, key: String, baseUrl: String?, model: String?): Result<AiTestResult> {
        if (providerId == CLOUD_FREE_PROVIDER_ID) {
            val base = baseUrl ?: CLOUD_FREE_PROVIDER_INFO.defaultBaseUrl
            val candidate = model?.takeIf { it.isNotBlank() } ?: CLOUD_FREE_PROVIDER_INFO.defaultModel
            return withContext(Dispatchers.IO) {
                runCatching {
                    val reply = OpenSourcePreHostedProvider.complete(
                        AiProvider.httpClient,
                        AiConfig(CLOUD_FREE_PROVIDER_ID, "", candidate, base),
                        AiRequest("Reply with the single word OK.", maxTokens = 64)
                    )
                    AiTestResult(candidate, reply.text.trim())
                }
            }
        }
        val info = AI_PROVIDERS_CATALOG.firstOrNull { it.id == providerId }
            ?: return Result.failure(AiException("Unknown provider"))
        val base = baseUrl ?: info.defaultBaseUrl
        val provider = AiProvider.forProvider(providerId)
        return withContext(Dispatchers.IO) {
            runCatching {
                val live = runCatching { provider.listModels(AiProvider.httpClient, AiConfig(providerId, key, info.defaultModel, base)) }
                    .getOrElse { if (providerId == "custom") emptyList() else throw it }
                val candidate = model?.takeIf { it.isNotBlank() }
                    ?: live.firstOrNull { it == info.defaultModel } ?: live.firstOrNull { it == info.testModel }
                    ?: live.firstOrNull() ?: info.defaultModel
                val ask = AiRequest("Reply with the single word OK.", maxTokens = 512) // thinking models spend budget before answering
                try {
                    AiTestResult(candidate, provider.complete(AiProvider.httpClient, AiConfig(providerId, key, candidate, base), ask).text.trim())
                } catch (e: AiException) {
                    val next = suggestedModel(e.message)?.takeIf { it != candidate } ?: throw e
                    AiTestResult(next, provider.complete(AiProvider.httpClient, AiConfig(providerId, key, next, base), ask).text.trim())
                }
            }
        }
    }

    suspend fun suggestCategory(description: String): String? {
        val text = ask(
            AiFeature.CATEGORIZE,
            AiRequest(
                "Classify this shared expense into exactly one category from this list: " +
                    "${CATEGORIES.joinToString(", ")}.\nExpense: \"$description\"\n" +
                    "Respond with the category name only.",
                maxTokens = 16
            )
        ) ?: return null
        val cleaned = stripFences(text).trim().trim('"', '.')
        return CATEGORIES.firstOrNull { it.equals(cleaned, ignoreCase = true) }
    }

    suspend fun suggestSplit(description: String, category: String): SplitType? {
        val text = ask(
            AiFeature.SPLIT_SUGGEST,
            AiRequest(
                "For the shared expense \"$description\" (category $category) choose the best split method " +
                    "from EQUAL, EXACT, PERCENTAGE, SHARES, ITEMIZED. Respond with the word only.",
                maxTokens = 8
            )
        ) ?: return null
        return runCatching { SplitType.valueOf(stripFences(text).trim().uppercase()) }.getOrNull()
    }

    suspend fun suggestAvatarKey(groupName: String, validKeys: List<String>): String? {
        val text = ask(
            AiFeature.ICON_SUGGEST,
            AiRequest(
                "Group name: \"$groupName\". Choose the single best avatar key from: ${validKeys.joinToString(", ")}. " +
                    "Respond with the key only.",
                maxTokens = 8
            )
        ) ?: return null
        val key = stripFences(text).trim().lowercase().trim('"', '\'')
        return key.takeIf { it in validKeys }
    }

    suspend fun insights(summary: String): List<String>? {
        val text = ask(
            AiFeature.INSIGHTS,
            AiRequest(
                "You are a personal finance assistant inside an expense-splitting app. Given this spending " +
                    "summary, write 3 to 4 short insights (max 18 words each) that reference the actual numbers: " +
                    "spending concentration, trend over time, one practical suggestion. " +
                    "Respond ONLY with a JSON array of strings.\n\n$summary",
                maxTokens = 400
            )
        ) ?: return null
        return parseStringArray(text)
    }

    private fun receiptSplitContext(splitInstructions: String?, memberNames: List<String>): String =
        if (!splitInstructions.isNullOrBlank()) {
            "User split instructions: \"$splitInstructions\". Group members: ${memberNames.joinToString(", ")}. " +
                "If instructions specify who paid, set \"paidBy\". For each item, set \"assignedTo\" to an array of member names who should pay for it based on the instructions. "
        } else ""

    private fun receiptPrompt(
        splitInstructions: String?,
        memberNames: List<String>,
        documentText: String? = null
    ): String {
        val splitContext = receiptSplitContext(splitInstructions, memberNames)
        val source = if (documentText == null) "Read this receipt." else "Read this receipt or statement text."
        val textBlock = documentText?.let { "\n\nReceipt text:\n\"\"\"\n${it.take(60_000)}\n\"\"\"\n" } ?: ""
        return "$source $splitContext" +
            "Respond ONLY with JSON: {\"merchant\": string|null, \"total\": number|null, " +
            "\"tax\": number|null, \"tip\": number|null, \"handlingFee\": number|null, \"deliveryCharge\": number|null, " +
            "\"currency\": ISO-4217 string|null, \"date\": \"YYYY-MM-DD\"|null, \"paidBy\": member name|null, " +
            "\"items\": [{\"name\": string, \"price\": number, \"assignedTo\": [string]}], \"confidence\": \"high\"|\"low\"}. " +
            "For multiple invoices for one order, sum the distinct invoice grand totals including separate fee invoices. Count duplicate invoice numbers once. " +
            "Prices are per line including quantity. Put tax/GST/VAT in \"tax\" and gratuity/service tip in \"tip\", put handling and delivery amounts in their separate fields, omitting all four charge lines from \"items\"." +
            textBlock
    }

    suspend fun parseReceipt(
        imageBytes: ByteArray,
        mime: String = "image/jpeg",
        splitInstructions: String? = null,
        memberNames: List<String> = emptyList()
    ): ParsedReceipt? {
        val text = ask(
            AiFeature.RECEIPT_SCAN,
            AiRequest(
                receiptPrompt(splitInstructions, memberNames),
                imageBytes = imageBytes, imageMime = mime, maxTokens = 1500
            )
        ) ?: return null
        return parseReceiptJson(text)
    }

    /** Reads a text/CSV/statement attachment; used when the picked file has no page to render. */
    suspend fun parseReceiptText(
        receiptText: String,
        splitInstructions: String? = null,
        memberNames: List<String> = emptyList()
    ): ParsedReceipt? {
        if (receiptText.isBlank()) return null
        val text = ask(
            AiFeature.RECEIPT_SCAN,
            AiRequest(
                receiptPrompt(splitInstructions, memberNames, receiptText),
                maxTokens = 1500
            )
        ) ?: return null
        return parseReceiptJson(text)
    }

    suspend fun parseExpenseText(text: String, memberNames: List<String>, currency: String): ParsedExpense? {
        val raw = ask(
            AiFeature.NATURAL_LANGUAGE,
            AiRequest(
                "Extract an expense from this sentence for an expense-splitting app. Group members: " +
                    "${memberNames.joinToString(", ")}. Default currency: $currency. Categories: ${CATEGORIES.joinToString(", ")}.\n" +
                    "Sentence: \"$text\"\n" +
                    "Respond ONLY with JSON: {\"description\": string, \"amount\": number|null, \"category\": string|null, " +
                    "\"paidBy\": member name|null, \"participants\": [member names]|[], " +
                    "\"splitType\": \"EQUAL\"|\"EXACT\"|\"PERCENTAGE\"|\"SHARES\"|\"ITEMIZED\"|null}. " +
                    "Use null when unsure. Participants empty means everyone.",
                maxTokens = 300
            )
        ) ?: return null
        return parseExpenseJson(raw, memberNames)
    }

    companion object {
        val CATEGORIES = listOf(
            "Food", "Groceries", "Coffee", "Drinks", "Transport", "Bills", "Shopping", "Rent", "Health",
            "Fitness", "Travel", "Entertainment", "Subscriptions", "Education", "Gifts", "Pets", "Other"
        )

        /** Loopback, private-network (RFC 1918) or mDNS host. */
        fun isLocalHost(host: String?): Boolean {
            val h = host?.lowercase() ?: return false
            return h == "localhost" || h.endsWith(".local") || h.startsWith("127.") || h.startsWith("10.") ||
                h.startsWith("192.168.") || Regex("""^172\.(1[6-9]|2\d|3[01])\.""").containsMatchIn(h)
        }

        /** Models often wrap JSON in ``` fences or add prose; keep only the JSON payload. */
        fun stripFences(text: String): String {
            var t = text.trim()
            if (t.startsWith("```")) {
                t = t.removePrefix("```json").removePrefix("```JSON").removePrefix("```")
                t = t.substringBeforeLast("```").trim()
            }
            val objStart = t.indexOf('{'); val arrStart = t.indexOf('[')
            val start = listOf(objStart, arrStart).filter { it >= 0 }.minOrNull() ?: return t
            val end = if (start == objStart) t.lastIndexOf('}') else t.lastIndexOf(']')
            return if (end > start) t.substring(start, end + 1) else t
        }

        fun parseStringArray(text: String): List<String>? = runCatching {
            val arr = JSONArray(stripFences(text))
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.ifEmpty { null }
        }.getOrNull()

        fun parseReceiptJson(text: String): ParsedReceipt? = runCatching {
            val obj = JSONObject(stripFences(text))
            val arr = obj.optJSONArray("items") ?: JSONArray()
            val items = (0 until arr.length()).mapNotNull { i ->
                val it = arr.optJSONObject(i) ?: return@mapNotNull null
                val name = it.optString("name").ifBlank { return@mapNotNull null }
                val assignedArr = it.optJSONArray("assignedTo") ?: JSONArray()
                val assignedNames = (0 until assignedArr.length()).mapNotNull { assignedArr.optString(it).takeIf { s -> s.isNotBlank() } }
                ExpenseItem(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    price = it.optDouble("price", 0.0),
                    assignedUids = assignedNames
                )
            }
            ParsedReceipt(
                merchant = obj.optString("merchant").takeIf { it.isNotBlank() && it != "null" },
                total = obj.optDouble("total").takeIf { !it.isNaN() },
                currency = obj.optString("currency").takeIf { it.length == 3 },
                dateIso = obj.optString("date").takeIf { Regex("""\d{4}-\d{2}-\d{2}""").matches(it) },
                items = items,
                lowConfidence = obj.optString("confidence").equals("low", ignoreCase = true),
                paidByName = obj.optString("paidBy").takeIf { it.isNotBlank() && it != "null" },
                tax = obj.optDouble("tax").takeIf { !it.isNaN() && it > 0.0 },
                tip = obj.optDouble("tip").takeIf { !it.isNaN() && it > 0.0 },
                handlingFee = obj.optDouble("handlingFee").takeIf { it.isFinite() && it > 0 },
                deliveryCharge = obj.optDouble("deliveryCharge").takeIf { it.isFinite() && it > 0 }
            )
        }.getOrNull()

        fun parseExpenseJson(text: String, memberNames: List<String>): ParsedExpense? = runCatching {
            val obj = JSONObject(stripFences(text))
            fun member(name: String?): String? = name?.takeIf { it.isNotBlank() && it != "null" }?.let { n ->
                memberNames.firstOrNull { it.equals(n, ignoreCase = true) }
                    ?: memberNames.firstOrNull { it.substringBefore(' ').equals(n.substringBefore(' '), ignoreCase = true) }
            }
            val parts = obj.optJSONArray("participants") ?: JSONArray()
            ParsedExpense(
                description = obj.optString("description").ifBlank { "Expense" },
                amount = obj.optDouble("amount").takeIf { !it.isNaN() && it > 0 },
                category = obj.optString("category").takeIf { c -> CATEGORIES.any { it.equals(c, true) } }
                    ?.let { c -> CATEGORIES.first { it.equals(c, true) } },
                paidByName = member(obj.optString("paidBy")),
                participantNames = (0 until parts.length()).mapNotNull { member(parts.optString(it)) },
                splitType = runCatching { SplitType.valueOf(obj.optString("splitType").uppercase()) }.getOrNull(),
                source = ParsedExpense.Source.AI
            )
        }.getOrNull()
    }
}
