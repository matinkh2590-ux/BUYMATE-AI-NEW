package com.example.domain

import com.example.data.model.ParsedShoppingIntent
import com.example.data.model.ProductAvailability
import com.example.data.model.ProductListing
import com.example.data.model.RankedProduct
import com.example.data.model.RecommendationTier
import com.example.data.model.ShoppingPriority
import com.example.util.PersianFormatters
import kotlin.math.abs
import kotlin.math.ln

data class RankingOutput(
    val rankedProducts: List<RankedProduct>,
    val priorityNoticeFa: String? = null,
    val fewerThanThreeNoticeFa: String? = null
)

class ProductRankingEngine {

    companion object {
        private val PERSIAN_STOP_WORDS = setOf(
            "یک", "یه", "برای", "با", "و", "یا", "از", "در", "به", "تا",
            "می‌خواهم", "میخواهم", "میخوام", "خوب", "عالی", "مناسب", "خرید"
        )
    }

    fun rank(
        products: List<ProductListing>,
        priority: ShoppingPriority,
        minBudgetToman: Long? = null,
        maxBudgetToman: Long? = null,
        intent: ParsedShoppingIntent? = null,
        effectiveQuery: String? = null
    ): RankingOutput {
        if (products.isEmpty()) {
            return RankingOutput(emptyList(), null, null)
        }

        val filtered = filterByBudget(products, minBudgetToman, maxBudgetToman)
        val candidates = if (filtered.isNotEmpty()) filtered else products
        val budgetNotice = if (filtered.isEmpty() && (minBudgetToman != null || maxBudgetToman != null)) {
            "محصولی دقیقاً در بازه بودجه انتخابی یافت نشد؛ تمامی نتایج موجود بر اساس اولویت و تطابق با نیاز شما مرتب شدند."
        } else {
            null
        }

        val queryTokens = extractQueryTokens(intent, effectiveQuery)

        val baseOutput = when (priority) {
            ShoppingPriority.LOWEST_PRICE -> rankLowestPrice(candidates, budgetNotice, intent, queryTokens)
            ShoppingPriority.HIGHEST_QUALITY -> rankHighestQuality(candidates, budgetNotice, intent, queryTokens)
            ShoppingPriority.BEST_SELLING -> rankBestSelling(candidates, budgetNotice, intent, queryTokens)
            ShoppingPriority.BEST_VALUE -> rankBestValue(candidates, budgetNotice, intent, queryTokens)
            ShoppingPriority.BALANCED -> rankBalanced(candidates, budgetNotice, intent, queryTokens)
        }

        val selected = selectThreeRecommendations(baseOutput.rankedProducts, priority)
        val fewerNotice = if (selected.size < 3) {
            "تنها ${PersianFormatters.formatNumber(selected.size)} محصول معتبر مطابق با درخواست شما یافت شد (کمتر از ۳ مورد)."
        } else {
            null
        }

        return baseOutput.copy(
            rankedProducts = selected,
            fewerThanThreeNoticeFa = fewerNotice
        )
    }

    private fun selectThreeRecommendations(
        sortedCandidates: List<RankedProduct>,
        priority: ShoppingPriority
    ): List<RankedProduct> {
        if (sortedCandidates.isEmpty()) return emptyList()
        if (sortedCandidates.size <= 3) {
            val tiers = listOf(
                RecommendationTier.MAIN,
                RecommendationTier.ALTERNATIVE_1,
                RecommendationTier.ALTERNATIVE_2
            )
            return sortedCandidates.mapIndexed { idx, item ->
                val tier = tiers[idx]
                item.copy(
                    rank = idx + 1,
                    tier = tier,
                    explanationFa = enrichTierExplanation(item, tier, sortedCandidates.first().product, priority)
                )
            }
        }

        val main = sortedCandidates.first()
        val remaining = sortedCandidates.drop(1)

        // Alternative 1: Strongest distinct alternative (different price tier, brand, or seller than Main)
        val alt1 = remaining.maxByOrNull { candidate ->
            candidate.score + diversityBonus(candidate.product, listOf(main.product), priority, preferAffordable = true)
        } ?: remaining.first()

        val remainingAfterAlt1 = remaining.filterNot { it.product.id == alt1.product.id }

        // Alternative 2: Another genuinely relevant and distinct alternative complementing Main & Alt 1
        val alt2 = remainingAfterAlt1.maxByOrNull { candidate ->
            candidate.score + diversityBonus(
                candidate.product,
                listOf(main.product, alt1.product),
                priority,
                preferAffordable = false
            )
        } ?: remainingAfterAlt1.first()

        return listOf(
            main.copy(
                rank = 1,
                tier = RecommendationTier.MAIN,
                explanationFa = enrichTierExplanation(main, RecommendationTier.MAIN, main.product, priority)
            ),
            alt1.copy(
                rank = 2,
                tier = RecommendationTier.ALTERNATIVE_1,
                explanationFa = enrichTierExplanation(alt1, RecommendationTier.ALTERNATIVE_1, main.product, priority)
            ),
            alt2.copy(
                rank = 3,
                tier = RecommendationTier.ALTERNATIVE_2,
                explanationFa = enrichTierExplanation(alt2, RecommendationTier.ALTERNATIVE_2, main.product, priority)
            )
        )
    }

    private fun diversityBonus(
        candidate: ProductListing,
        chosen: List<ProductListing>,
        priority: ShoppingPriority,
        preferAffordable: Boolean
    ): Double {
        var bonus = 0.0
        val chosenBrands = chosen.mapNotNull { it.brand?.lowercase() }.toSet()
        val chosenSellers = chosen.mapNotNull { it.sellerName?.lowercase() }.toSet()

        if (candidate.brand != null && candidate.brand.lowercase() !in chosenBrands) {
            bonus += 12.0
        }
        if (candidate.sellerName != null && candidate.sellerName.lowercase() !in chosenSellers) {
            bonus += 6.0
        }

        val mainPrice = chosen.firstOrNull()?.let { effectivePrice(it) }
        val candPrice = effectivePrice(candidate)
        if (mainPrice != null && candPrice != null && mainPrice > 0L) {
            val relDiff = (candPrice - mainPrice).toDouble() / mainPrice.toDouble()
            bonus += if (preferAffordable && candPrice < mainPrice && priority != ShoppingPriority.LOWEST_PRICE) {
                (abs(relDiff).coerceAtMost(0.6)) * 18.0
            } else if (!preferAffordable && abs(relDiff) > 0.10) {
                (abs(relDiff).coerceAtMost(0.6)) * 14.0
            } else {
                0.0
            }
        }
        return bonus
    }

    private fun enrichTierExplanation(
        item: RankedProduct,
        tier: RecommendationTier,
        mainProduct: ProductListing,
        priority: ShoppingPriority
    ): String {
        val prefix = when (tier) {
            RecommendationTier.MAIN -> "بهترین انتخاب کلی (${priority.titleFa}): "
            RecommendationTier.ALTERNATIVE_1 -> {
                val mainPrice = effectivePrice(mainProduct)
                val itemPrice = effectivePrice(item.product)
                when {
                    mainPrice != null && itemPrice != null && itemPrice < mainPrice ->
                        "گزینه جایگزین اقتصادی‌تر: "
                    item.product.brand != null && item.product.brand != mainProduct.brand ->
                        "جایگزین معتبر از برند ${item.product.brand}: "
                    else -> "جایگزین قوی از نظر مشخصات و قیمت: "
                }
            }
            RecommendationTier.ALTERNATIVE_2 -> "جایگزین دوم برای مقایسه بیشتر: "
        }
        return prefix + item.explanationFa
    }

    private fun filterByBudget(
        products: List<ProductListing>,
        minToman: Long?,
        maxToman: Long?
    ): List<ProductListing> {
        if (minToman == null && maxToman == null) return products
        return products.filter { product ->
            val price = product.currentPriceToman ?: return@filter false
            val meetsMin = minToman == null || price >= minToman
            val meetsMax = maxToman == null || price <= maxToman
            meetsMin && meetsMax
        }
    }

    private fun rankLowestPrice(
        products: List<ProductListing>,
        budgetNotice: String?,
        intent: ParsedShoppingIntent?,
        queryTokens: List<String>
    ): RankingOutput {
        val priced = products.filter { it.currentPriceToman != null }
        val maxEffective = priced.maxOfOrNull { effectivePrice(it) ?: 0L }?.toDouble()?.coerceAtLeast(1.0) ?: 1.0
        val minEffective = priced.minOfOrNull { effectivePrice(it) ?: Long.MAX_VALUE }?.toDouble() ?: 0.0

        val sorted = products.sortedWith(
            compareBy<ProductListing>(
                { it.currentPriceToman == null },
                { it.availability == ProductAvailability.OUT_OF_STOCK },
                { effectivePrice(it) ?: Long.MAX_VALUE },
                { -computeRelevanceScore(it, intent, queryTokens) }
            )
        )

        val ranked = sorted.mapIndexed { idx, p ->
            val eff = effectivePrice(p)
            val priceScore = if (eff == null) {
                0.0
            } else if (maxEffective == minEffective) {
                100.0
            } else {
                100.0 * (1.0 - ((eff - minEffective) / (maxEffective - minEffective)))
            }
            val relevance = computeRelevanceScore(p, intent, queryTokens)
            val combinedScore = (0.80 * priceScore) + (0.20 * relevance * 100.0)
            val shippingNote = when {
                p.currentPriceToman == null -> "قیمت معتبر از منبع دریافت نشد."
                p.shippingCostToman != null ->
                    "کمترین هزینه کل با احتساب ارسال (${PersianFormatters.formatToman(eff)})."
                else ->
                    "قیمت محصول: ${PersianFormatters.formatToman(p.currentPriceToman)} (هزینه ارسال توسط منبع اعلام نشده است)."
            }
            RankedProduct(
                product = p,
                rank = idx + 1,
                score = combinedScore,
                explanationFa = shippingNote,
                unverifiedMetricsNoteFa = buildMissingFieldsNote(p)
            )
        }
        return RankingOutput(ranked, budgetNotice)
    }

    private fun rankHighestQuality(
        products: List<ProductListing>,
        budgetNotice: String?,
        intent: ParsedShoppingIntent?,
        queryTokens: List<String>
    ): RankingOutput {
        val scored = products.map { p ->
            val qualityScore = computeObjectiveQualityScore(p)
            val relevance = computeRelevanceScore(p, intent, queryTokens)
            val combined = if (queryTokens.isNotEmpty()) {
                (0.75 * qualityScore) + (0.25 * relevance)
            } else {
                qualityScore
            }
            p to combined
        }.sortedWith(
            compareByDescending<Pair<ProductListing, Double>> { it.second }
                .thenBy { it.first.availability != ProductAvailability.AVAILABLE }
        )

        val hasAnyRating = products.any { it.rating != null }
        val notice = listOfNotNull(
            budgetNotice,
            if (!hasAnyRating) {
                "امتیاز کیفی کاربران برای این نتایج توسط منبع ارائه نشده است؛ رتبه‌بندی بر اساس شفافیت مشخصات فنی، برند، تطابق و موجودی انجام شد."
            } else null
        ).joinToString("\n").takeIf { it.isNotEmpty() }

        val ranked = scored.mapIndexed { idx, (p, score) ->
            val reasons = mutableListOf<String>()
            p.rating?.let { reasons += "امتیاز تاییدشده ${PersianFormatters.formatRating(it)}" }
            if (p.specifications.isNotEmpty()) {
                reasons += "${PersianFormatters.formatNumber(p.specifications.size)} مشخصه فنی ثبت‌شده"
            }
            p.brand?.let { reasons += "برند مشخص ($it)" }
            if (reasons.isEmpty()) {
                reasons += "شاخص کیفی تاییدشده از منبع دریافت نشد"
            }
            RankedProduct(
                product = p,
                rank = idx + 1,
                score = score * 100.0,
                explanationFa = reasons.joinToString(" • "),
                unverifiedMetricsNoteFa = buildMissingFieldsNote(p)
            )
        }
        return RankingOutput(ranked, notice)
    }

    private fun rankBestSelling(
        products: List<ProductListing>,
        budgetNotice: String?,
        intent: ParsedShoppingIntent?,
        queryTokens: List<String>
    ): RankingOutput {
        val hasVerifiedSales = products.any { it.salesCount != null }
        if (!hasVerifiedSales) {
            val ranked = products.mapIndexed { idx, p ->
                RankedProduct(
                    product = p,
                    rank = idx + 1,
                    score = 0.0,
                    explanationFa = "آمار فروش واقعی از منبع دریافت نشد؛ تعداد نظرات جایگزین آمار فروش نمی‌شود.",
                    unverifiedMetricsNoteFa = buildMissingFieldsNote(p)
                )
            }
            val combinedNotice = listOfNotNull(
                budgetNotice,
                "آمار فروش واقعی از منبع دریافت نشد؛ بنابراین رتبه‌بندی «پرفروش‌ترین محصول» قابل تایید نیست (تعداد نظرات جایگزین فروش واقعی نمی‌شود)."
            ).joinToString("\n")
            return RankingOutput(ranked, combinedNotice)
        }

        val maxSales = products.maxOf { it.salesCount ?: 0 }.coerceAtLeast(1).toDouble()
        val sorted = products.sortedWith(
            compareByDescending<ProductListing> {
                val salesNorm = (it.salesCount ?: 0) / maxSales
                val relevance = computeRelevanceScore(it, intent, queryTokens)
                if (queryTokens.isNotEmpty()) (0.80 * salesNorm) + (0.20 * relevance) else salesNorm
            }.thenBy { it.availability != ProductAvailability.AVAILABLE }
        )

        val ranked = sorted.mapIndexed { idx, p ->
            val sales = p.salesCount
            val score = if (sales != null) (sales / maxSales) * 100.0 else 0.0
            val explanation = if (sales != null) {
                "تعداد فروش تاییدشده: ${PersianFormatters.formatNumber(sales)} عدد"
            } else {
                "آمار فروش برای این کالا توسط منبع ثبت نشده است."
            }
            RankedProduct(
                product = p,
                rank = idx + 1,
                score = score,
                explanationFa = explanation,
                unverifiedMetricsNoteFa = buildMissingFieldsNote(p)
            )
        }
        return RankingOutput(ranked, budgetNotice)
    }

    private fun rankBestValue(
        products: List<ProductListing>,
        budgetNotice: String?,
        intent: ParsedShoppingIntent?,
        queryTokens: List<String>
    ): RankingOutput {
        val affordability = computeAffordabilityMap(products)
        val scored = products.map { p ->
            val priceNorm = affordability[p.id] ?: 0.0
            val qualityNorm = computeObjectiveQualityScore(p)
            val relevance = computeRelevanceScore(p, intent, queryTokens)
            val hasPrice = p.currentPriceToman != null
            val hasQualitySignals = p.rating != null || p.specifications.isNotEmpty()
            val baseValue = when {
                hasPrice && hasQualitySignals -> (0.50 * priceNorm) + (0.50 * qualityNorm)
                hasPrice -> 0.45 * priceNorm
                else -> 0.25 * qualityNorm
            }
            val valueScore = if (queryTokens.isNotEmpty()) {
                (0.75 * baseValue) + (0.25 * relevance)
            } else {
                baseValue
            }
            p to valueScore
        }.sortedByDescending { it.second }

        val ranked = scored.mapIndexed { idx, (p, score) ->
            val parts = mutableListOf<String>()
            p.currentPriceToman?.let { parts += "قیمت ${PersianFormatters.formatToman(it)}" }
            p.rating?.let { parts += "امتیاز ${PersianFormatters.formatRating(it)}" }
            if (p.specifications.isNotEmpty()) {
                parts += "${PersianFormatters.formatNumber(p.specifications.size)} مشخصه فنی"
            }
            if (parts.isEmpty()) parts += "اطلاعات قیمت و کیفیت کامل نیست"
            RankedProduct(
                product = p,
                rank = idx + 1,
                score = score * 100.0,
                explanationFa = "ارزش خرید بر اساس: ${parts.joinToString(" • ")}",
                unverifiedMetricsNoteFa = buildMissingFieldsNote(p)
            )
        }
        return RankingOutput(ranked, budgetNotice)
    }

    private fun rankBalanced(
        products: List<ProductListing>,
        budgetNotice: String?,
        intent: ParsedShoppingIntent?,
        queryTokens: List<String>
    ): RankingOutput {
        val affordability = computeAffordabilityMap(products)
        val scored = products.map { p ->
            val priceNorm = affordability[p.id] ?: 0.0
            val qualityNorm = computeObjectiveQualityScore(p)
            val relevance = computeRelevanceScore(p, intent, queryTokens)
            val availabilityNorm = when (p.availability) {
                ProductAvailability.AVAILABLE -> 1.0
                ProductAvailability.UNKNOWN -> 0.4
                ProductAvailability.OUT_OF_STOCK -> 0.0
            }
            val balancedScore = if (queryTokens.isNotEmpty()) {
                (0.30 * priceNorm) + (0.30 * qualityNorm) + (0.25 * relevance) + (0.15 * availabilityNorm)
            } else {
                (0.45 * priceNorm) + (0.35 * qualityNorm) + (0.20 * availabilityNorm)
            }
            p to balancedScore
        }.sortedByDescending { it.second }

        val ranked = scored.mapIndexed { idx, (p, score) ->
            val breakdown = if (queryTokens.isNotEmpty()) {
                "امتیاز کلی (۳۰٪ قیمت + ۳۰٪ کیفیت + ۲۵٪ تطابق با نیاز + ۱۵٪ موجودی)"
            } else {
                "امتیاز متعادل (۴۵٪ قیمت + ۳۵٪ شاخص کیفی + ۲۰٪ وضعیت موجودی)"
            }
            RankedProduct(
                product = p,
                rank = idx + 1,
                score = score * 100.0,
                explanationFa = "$breakdown: ${PersianFormatters.formatNumber((score * 100).toInt())} از ۱۰۰",
                unverifiedMetricsNoteFa = buildMissingFieldsNote(p)
            )
        }
        return RankingOutput(ranked, budgetNotice)
    }

    private fun extractQueryTokens(intent: ParsedShoppingIntent?, effectiveQuery: String?): List<String> {
        val rawParts = buildList {
            effectiveQuery?.let { add(it) }
            intent?.normalizedSearchQuery?.let { add(it) }
            intent?.brand?.let { add(it) }
            intent?.color?.let { add(it) }
            intent?.material?.let { add(it) }
            intent?.requiredSpecifications?.let { addAll(it) }
        }
        return rawParts
            .flatMap { it.split(" ", "،", ",", "-", "/") }
            .map { it.trim().lowercase() }
            .filter { it.length >= 2 && it !in PERSIAN_STOP_WORDS }
            .distinct()
    }

    private fun computeRelevanceScore(
        product: ProductListing,
        intent: ParsedShoppingIntent?,
        queryTokens: List<String>
    ): Double {
        if (queryTokens.isEmpty()) return 0.5
        val haystack = buildString {
            append(product.title).append(' ')
            append(product.brand.orEmpty()).append(' ')
            append(product.sellerName.orEmpty()).append(' ')
            product.specifications.forEach { (k, v) ->
                append(k).append(' ').append(v).append(' ')
            }
        }.lowercase()

        val matchedCount = queryTokens.count { token -> haystack.contains(token) }
        var score = matchedCount.toDouble() / queryTokens.size.toDouble()

        val requestedBrand = intent?.brand?.trim()?.lowercase()
        if (!requestedBrand.isNullOrEmpty()) {
            val productBrand = product.brand?.trim()?.lowercase().orEmpty()
            if (productBrand.contains(requestedBrand) || product.title.lowercase().contains(requestedBrand)) {
                score = (score + 0.25).coerceAtMost(1.0)
            }
        }
        return score.coerceIn(0.0, 1.0)
    }

    private fun effectivePrice(p: ProductListing): Long? {
        val base = p.currentPriceToman ?: return null
        return base + (p.shippingCostToman ?: 0L)
    }

    private fun computeAffordabilityMap(products: List<ProductListing>): Map<String, Double> {
        val priced = products.mapNotNull { p -> effectivePrice(p)?.let { p.id to it } }
        if (priced.isEmpty()) return emptyMap()
        val minPrice = priced.minOf { it.second }.toDouble()
        val maxPrice = priced.maxOf { it.second }.toDouble()
        return priced.associate { (id, price) ->
            val norm = if (maxPrice == minPrice) 1.0 else 1.0 - ((price - minPrice) / (maxPrice - minPrice))
            id to norm.coerceIn(0.0, 1.0)
        }
    }

    private fun computeObjectiveQualityScore(p: ProductListing): Double {
        var score = 0.0
        var totalWeight = 0.0

        p.rating?.let { rating ->
            val reviewConfidence = p.reviewCount?.let { count ->
                (ln((count + 1).toDouble()) / ln(101.0)).coerceIn(0.3, 1.0)
            } ?: 0.5
            score += ((rating / 5.0).coerceIn(0.0, 1.0) * reviewConfidence) * 0.55
            totalWeight += 0.55
        }

        val specCompleteness = (p.specifications.size / 6.0).coerceIn(0.0, 1.0)
        if (p.specifications.isNotEmpty()) {
            score += specCompleteness * 0.25
            totalWeight += 0.25
        }

        if (p.brand != null) {
            score += 0.10
            totalWeight += 0.10
        }

        if (p.availability == ProductAvailability.AVAILABLE) {
            score += 0.10
            totalWeight += 0.10
        }

        return if (totalWeight == 0.0) 0.0 else score.coerceIn(0.0, 1.0)
    }

    private fun buildMissingFieldsNote(p: ProductListing): String? {
        val missing = mutableListOf<String>()
        if (p.brand == null) missing += "برند"
        if (p.currentPriceToman == null) missing += "قیمت"
        if (p.sellerName == null) missing += "نام فروشنده"
        if (p.rating == null) missing += "امتیاز"
        if (p.salesCount == null) missing += "آمار فروش"
        if (p.specifications.isEmpty()) missing += "مشخصات فنی"
        if (missing.isEmpty()) return null
        return "تاییدنشده در منبع: ${missing.joinToString("، ")}"
    }
}
