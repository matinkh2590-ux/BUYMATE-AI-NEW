package com.example.data.ai

import android.util.Log
import com.example.data.model.FollowUpQuestion
import com.example.data.model.ParsedShoppingIntent
import com.example.data.model.ProductListing
import com.example.data.model.ShoppingPriority
import com.example.util.PersianFormatters
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

interface ShoppingAiAssistant {
    suspend fun interpretShoppingRequest(userQuery: String): ParsedShoppingIntent
    fun streamComparisonSummary(
        products: List<ProductListing>,
        priority: ShoppingPriority
    ): Flow<String>
}

class GeminiShoppingAssistant : ShoppingAiAssistant {

    companion object {
        private const val TAG = "GeminiShoppingAssistant"
        private const val PRIMARY_MODEL = "gemini-4-hydrogen"
        private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }

    private val intentSchema = Schema.obj(
        properties = mapOf(
            "normalizedSearchQuery" to Schema.string(
                description = "Concise Persian product search query suitable for an Iranian shopping search engine like Torob"
            ),
            "category" to Schema.string(
                description = "Persian product category, e.g. پوشاک مردانه, موبایل, کفش",
                nullable = true
            ),
            "productType" to Schema.string(
                description = "Specific product type in Persian, e.g. شلوار جین",
                nullable = true
            ),
            "brand" to Schema.string(
                description = "Requested brand if explicitly mentioned, otherwise null",
                nullable = true
            ),
            "budgetMinToman" to Schema.integer(
                description = "Minimum budget in Iranian Toman if mentioned, else null",
                nullable = true
            ),
            "budgetMaxToman" to Schema.integer(
                description = "Maximum budget in Iranian Toman if mentioned, else null",
                nullable = true
            ),
            "color" to Schema.string(
                description = "Color if mentioned, else null",
                nullable = true
            ),
            "size" to Schema.string(
                description = "Size or capacity if mentioned, else null",
                nullable = true
            ),
            "material" to Schema.string(
                description = "Material if mentioned, else null",
                nullable = true
            ),
            "requiredSpecifications" to Schema.array(
                items = Schema.string(),
                description = "Key specifications extracted from the user request in Persian"
            ),
            "otherAttributes" to Schema.array(
                items = Schema.string(),
                description = "Any other style, fit, usage, or quality attributes in Persian"
            ),
            "followUpQuestions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Short ASCII identifier"),
                        "questionFa" to Schema.string(description = "Short, helpful clarifying question in natural Persian"),
                        "suggestedOptions" to Schema.array(
                            items = Schema.string(),
                            description = "2 to 4 concise Persian option chips"
                        )
                    )
                ),
                description = "0 to 3 follow-up questions ONLY when critical attributes (like size, fit, storage, or usage) are missing"
            ),
            "assistantSummaryFa" to Schema.string(
                description = "Friendly 1-2 sentence Persian confirmation of what the assistant understood"
            )
        ),
        optionalProperties = listOf(
            "category",
            "productType",
            "brand",
            "budgetMinToman",
            "budgetMaxToman",
            "color",
            "size",
            "material"
        )
    )

    private fun intentConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = intentSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun summaryConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val intentSystemInstruction = content {
        text(
            """
            You are BuyMate AI, a Persian intelligent shopping assistant.
            Analyze the user's Persian shopping request and extract structured shopping attributes accurately.
            Rules:
            - Never invent attributes the user did not mention or imply; leave unmentioned optional fields null.
            - Keep all Persian copy natural, polite, and concise.
            - If the request is already specific enough, keep followUpQuestions empty or minimal (max 3).
            - Do NOT invent product listings, prices, or store names.
            - Convert budget phrases (e.g. 'زیر ۳ میلیون') to Toman integers (3000000).
            """.trimIndent()
        )
    }

    private val summarySystemInstruction = content {
        text(
            """
            You are BuyMate AI, an honest Persian shopping comparison advisor.
            Compare ONLY the retrieved product data provided in the prompt.
            Rules:
            - Never fabricate prices, ratings, sales numbers, warranty terms, or specifications that are missing or marked unverified.
            - Clearly mention any missing or unverified fields.
            - Explain trade-offs concisely in natural Persian based on the user's selected shopping priority.
            """.trimIndent()
        )
    }

    private val primaryIntentModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = intentConfig(ThinkingLevel.LOW),
            systemInstruction = intentSystemInstruction
        )
    }

    private val fallbackIntentModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = intentConfig(ThinkingLevel.MINIMAL),
            systemInstruction = intentSystemInstruction
        )
    }

    private val primarySummaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = summaryConfig(ThinkingLevel.LOW),
            systemInstruction = summarySystemInstruction
        )
    }

    private val fallbackSummaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = summaryConfig(ThinkingLevel.MINIMAL),
            systemInstruction = summarySystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    override suspend fun interpretShoppingRequest(userQuery: String): ParsedShoppingIntent {
        val trimmedQuery = userQuery.trim()
        val prompt = "درخواست خرید کاربر:\n$trimmedQuery"

        val jsonString = runWithFallback(
            primary = primaryIntentModel,
            fallback = fallbackIntentModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("پاسخ خالی از هوش مصنوعی دریافت شد.")
        }

        val json = JSONObject(jsonString)
        return ParsedShoppingIntent(
            originalQuery = trimmedQuery,
            normalizedSearchQuery = json.optString("normalizedSearchQuery").ifBlank { trimmedQuery },
            category = json.optNullableString("category"),
            productType = json.optNullableString("productType"),
            brand = json.optNullableString("brand"),
            budgetMinToman = json.optNullableLong("budgetMinToman"),
            budgetMaxToman = json.optNullableLong("budgetMaxToman"),
            color = json.optNullableString("color"),
            size = json.optNullableString("size"),
            material = json.optNullableString("material"),
            requiredSpecifications = json.optStringList("requiredSpecifications"),
            otherAttributes = json.optStringList("otherAttributes"),
            followUpQuestions = json.optFollowUpQuestions("followUpQuestions"),
            assistantSummaryFa = json.optString("assistantSummaryFa")
                .ifBlank { "درخواست شما بررسی شد. لطفاً اولویت خرید خود را انتخاب کنید." }
        )
    }

    override fun streamComparisonSummary(
        products: List<ProductListing>,
        priority: ShoppingPriority
    ): Flow<String> = flow {
        val structuredFacts = buildString {
            appendLine("اولویت انتخاب‌شده کاربر: ${priority.titleFa}")
            appendLine("محصولات بازیابی‌شده (فقط بر اساس این داده‌ها مقایسه کن):")
            products.forEachIndexed { index, product ->
                appendLine("--- محصول ${index + 1} ---")
                appendLine("نام: ${product.title}")
                appendLine("برند: ${product.brand ?: "نامشخص (تایید نشده)"}")
                appendLine("قیمت فعلی: ${PersianFormatters.formatToman(product.currentPriceToman)}")
                appendLine("قیمت قبلی: ${PersianFormatters.formatToman(product.previousPriceToman)}")
                appendLine("فروشنده: ${product.sellerName ?: "نامشخص"}")
                appendLine("امتیاز: ${PersianFormatters.formatRating(product.rating)}")
                appendLine("تعداد نظرات: ${product.reviewCount?.let { PersianFormatters.formatNumber(it) } ?: "نامشخص"}")
                appendLine("تعداد فروش واقعی: ${product.salesCount?.let { PersianFormatters.formatNumber(it) } ?: "در دسترس نیست"}")
                appendLine("موجودی: ${product.availability.labelFa}")
                if (product.specifications.isNotEmpty()) {
                    appendLine("مشخصات: ${product.specifications.entries.joinToString(" | ") { "${it.key}: ${it.value}" }}")
                } else {
                    appendLine("مشخصات فنی: توسط منبع ارائه نشده است")
                }
            }
            appendLine("لطفاً یک جمع‌بندی شفاف، کوتاه و دقیق به فارسی بنویس و نقاط قوت، تفاوت‌ها و داده‌های تاییدنشده را بیان کن.")
        }

        val accumulated = StringBuilder()
        var emitted = false
        try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                primarySummaryModel.generateContentStream(structuredFacts).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        emitted = true
                        emit(accumulated.toString())
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (emitted) throw e
            Log.w(TAG, "Primary comparison stream timed out; falling back", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                fallbackSummaryModel.generateContentStream(structuredFacts).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        emit(accumulated.toString())
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (emitted || !isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary comparison stream hit transient error; falling back", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                fallbackSummaryModel.generateContentStream(structuredFacts).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        emit(accumulated.toString())
                    }
                }
            }
        }
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key).trim()
        return if (value.isEmpty() || value.equals("null", ignoreCase = true)) null else value
    }

    private fun JSONObject.optNullableLong(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return optLong(key).takeIf { it > 0L }
    }

    private fun JSONObject.optStringList(key: String): List<String> {
        val array = optJSONArray(key) ?: return emptyList()
        return (0 until array.length())
            .mapNotNull { idx -> array.optString(idx).trim().takeIf { it.isNotEmpty() } }
    }

    private fun JSONObject.optFollowUpQuestions(key: String): List<FollowUpQuestion> {
        val array: JSONArray = optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).mapNotNull { idx ->
            val item = array.optJSONObject(idx) ?: return@mapNotNull null
            val q = item.optString("questionFa").trim()
            if (q.isEmpty()) return@mapNotNull null
            val id = item.optString("id").trim().ifEmpty { "q_$idx" }
            val optsArray = item.optJSONArray("suggestedOptions")
            val opts = if (optsArray != null) {
                (0 until optsArray.length())
                    .mapNotNull { oIdx -> optsArray.optString(oIdx).trim().takeIf { it.isNotEmpty() } }
            } else {
                emptyList()
            }
            FollowUpQuestion(id = id, questionFa = q, suggestedOptions = opts)
        }.take(3)
    }
}
