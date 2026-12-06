package com.example.domain

import com.example.data.model.ProductAvailability
import com.example.data.model.ProductListing
import com.example.data.model.RankedProduct
import com.example.data.model.ShoppingPriority
import com.example.util.PersianFormatters
import kotlin.math.ln

data class RankingOutput(
    val rankedProducts: List<RankedProduct>,
    val priorityNoticeFa: String? = null
)

class ProductRankingEngine {

    fun rank(
        products: List<ProductListing>,
        priority: ShoppingPriority,
        minBudgetToman: Long? = null,
        maxBudgetToman: Long? = null
    ): RankingOutput {
        if (products.isEmpty()) {
            return RankingOutput(emptyList(), null)
        }

        val filtered = filterByBudget(products, minBudgetToman, maxBudgetToman)
        val candidates = if (filtered.isNotEmpty()) filtered else products
        val budgetNotice = if (filtered.isEmpty() && (minBudgetToman != null || maxBudgetToman != null)) {
            "محصولی دقیقاً در بازه بودجه انتخابی یافت نشد؛ تمامی نتایج موجود بر اساس اولویت شما مرتب شدند."
        } else {
            null
        }

        return when (priority) {
            ShoppingPriority.LOWEST_PRICE -> rankLowestPrice(candidates, budgetNotice)
            ShoppingPriority.HIGHEST_QUALITY -> rankHighestQuality(candidates, budgetNotice)
            ShoppingPriority.BEST_SELLING -> rankBestSelling(candidates, budgetNotice)
            ShoppingPriority.BEST_VALUE -> rankBestValue(candidates, budgetNotice)
            ShoppingPriority.BALANCED -> rankBalanced(candidates, budgetNotice)
        }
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
        budgetNotice: String?
    ): RankingOutput {
        val priced = products.filter { it.currentPriceToman != null }
        val maxEffective = priced.maxOfOrNull { effectivePrice(it) ?: 0L }?.toDouble()?.coerceAtLeast(1.0) ?: 1.0
        val minEffective = priced.minOfOrNull { effectivePrice(it) ?: Long.MAX_VALUE }?.toDouble() ?: 0.0

        val sorted = products.sortedWith(
            compareBy<ProductListing>(
                { it.currentPriceToman == null },
                { effectivePrice(it) ?: Long.MAX_VALUE },
                { it.availability != ProductAvailability.AVAILABLE }
            )
        )

        val ranked = sorted.mapIndexed { idx, p ->
            val eff = effectivePrice(p)
            val score = if (eff == null) {
                0.0
            } else if (maxEffective == minEffective) {
                100.0
            } else {
                100.0 * (1.0 - ((eff - minEffective) / (maxEffective - minEffective)))
            }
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
                score = score,
                explanationFa = shippingNote,
                unverifiedMetricsNoteFa = buildMissingFieldsNote(p)
            )
        }
        return RankingOutput(ranked, budgetNotice)
    }

    private fun rankHighestQuality(
        products: List<ProductListing>,
        budgetNotice: String?
    ): RankingOutput {
        val scored = products.map { p ->
            val qualityScore = computeObjectiveQualityScore(p)
            p to qualityScore
        }.sortedWith(
            compareByDescending<Pair<ProductListing, Double>> { it.second }
                .thenBy { it.first.availability != ProductAvailability.AVAILABLE }
        )

        val hasAnyRating = products.any { it.rating != null }
        val notice = listOfNotNull(
            budgetNotice,
            if (!hasAnyRating) {
                "امتیاز کیفی کاربران برای این نتایج توسط منبع ارائه نشده است؛ رتبه‌بندی بر اساس شفافیت مشخصات فنی، برند و موجودی انجام شد."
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
        budgetNotice: String?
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
            compareByDescending<ProductListing> { it.salesCount ?: -1 }
                .thenBy { it.availability != ProductAvailability.AVAILABLE }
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
        budgetNotice: String?
    ): RankingOutput {
        val affordability = computeAffordabilityMap(products)
        val scored = products.map { p ->
            val priceNorm = affordability[p.id] ?: 0.0
            val qualityNorm = computeObjectiveQualityScore(p)
            val hasPrice = p.currentPriceToman != null
            val hasQualitySignals = p.rating != null || p.specifications.isNotEmpty()
            val valueScore = when {
                hasPrice && hasQualitySignals -> (0.55 * priceNorm) + (0.45 * qualityNorm)
                hasPrice -> 0.45 * priceNorm
                else -> 0.25 * qualityNorm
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
        budgetNotice: String?
    ): RankingOutput {
        val affordability = computeAffordabilityMap(products)
        val scored = products.map { p ->
            val priceNorm = affordability[p.id] ?: 0.0
            val qualityNorm = computeObjectiveQualityScore(p)
            val availabilityNorm = when (p.availability) {
                ProductAvailability.AVAILABLE -> 1.0
                ProductAvailability.UNKNOWN -> 0.4
                ProductAvailability.OUT_OF_STOCK -> 0.0
            }
            val balancedScore = (0.45 * priceNorm) + (0.35 * qualityNorm) + (0.20 * availabilityNorm)
            p to balancedScore
        }.sortedByDescending { it.second }

        val ranked = scored.mapIndexed { idx, (p, score) ->
            RankedProduct(
                product = p,
                rank = idx + 1,
                score = score * 100.0,
                explanationFa = "امتیاز متعادل (۴۵٪ قیمت + ۳۵٪ شاخص کیفی تاییدشده + ۲۰٪ وضعیت موجودی): ${
                    PersianFormatters.formatNumber((score * 100).toInt())
                } از ۱۰۰",
                unverifiedMetricsNoteFa = buildMissingFieldsNote(p)
            )
        }
        return RankingOutput(ranked, budgetNotice)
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

        return if (totalWeight == 0.0) 0.0 else (score / 1.0).coerceIn(0.0, 1.0)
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
