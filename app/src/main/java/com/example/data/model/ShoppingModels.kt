package com.example.data.model

enum class ShoppingPriority(
    val titleFa: String,
    val descriptionFa: String
) {
    LOWEST_PRICE(
        titleFa = "ارزان‌ترین قیمت",
        descriptionFa = "مرتب‌سازی بر اساس کمترین قیمت تاییدشده (و هزینه ارسال در صورت وجود)"
    ),
    HIGHEST_QUALITY(
        titleFa = "بالاترین کیفیت",
        descriptionFa = "اولویت با امتیاز واقعی، برند تاییدشده و شفافیت مشخصات فنی"
    ),
    BEST_SELLING(
        titleFa = "پرفروش‌ترین محصول",
        descriptionFa = "رتبه‌بندی فقط در صورت وجود آمار فروش واقعی از منبع معتبر"
    ),
    BEST_VALUE(
        titleFa = "بهترین ارزش خرید",
        descriptionFa = "نسبت بهینه میان قیمت واقعی و مشخصات/امتیاز تاییدشده"
    ),
    BALANCED(
        titleFa = "متعادل‌ترین انتخاب از نظر قیمت و کیفیت",
        descriptionFa = "ترکیب وزن‌دار و شفاف بین قیمت، کیفیت و موجودی"
    )
}

enum class BudgetRange(
    val titleFa: String,
    val minToman: Long?,
    val maxToman: Long?
) {
    UNLIMITED("بدون محدودیت", null, null),
    UNDER_2M("زیر ۲ میلیون تومان", null, 2_000_000L),
    FROM_2M_TO_4M("۲ تا ۴ میلیون تومان", 2_000_000L, 4_000_000L),
    FROM_4M_TO_7M("۴ تا ۷ میلیون تومان", 4_000_000L, 7_000_000L),
    OVER_7M("بالاتر از ۷ میلیون تومان", 7_000_000L, null),
    CUSTOM("بودجه دلخواه", null, null)
}

data class FollowUpQuestion(
    val id: String,
    val questionFa: String,
    val suggestedOptions: List<String>,
    val answer: String = ""
)

data class ParsedShoppingIntent(
    val originalQuery: String,
    val normalizedSearchQuery: String,
    val category: String?,
    val productType: String?,
    val brand: String?,
    val budgetMinToman: Long?,
    val budgetMaxToman: Long?,
    val color: String?,
    val size: String?,
    val material: String?,
    val requiredSpecifications: List<String>,
    val otherAttributes: List<String>,
    val followUpQuestions: List<FollowUpQuestion>,
    val assistantSummaryFa: String
)

enum class ProductAvailability(val labelFa: String) {
    AVAILABLE("موجود"),
    OUT_OF_STOCK("ناموجود"),
    UNKNOWN("وضعیت موجودی تایید نشده")
}

data class ProductListing(
    val id: String,
    val title: String,
    val brand: String? = null,
    val currentPriceToman: Long? = null,
    val previousPriceToman: Long? = null,
    val discountPercent: Int? = null,
    val shippingCostToman: Long? = null,
    val sellerName: String? = null,
    val rating: Double? = null,
    val reviewCount: Int? = null,
    val salesCount: Int? = null,
    val specifications: Map<String, String> = emptyMap(),
    val availability: ProductAvailability = ProductAvailability.UNKNOWN,
    val productUrl: String? = null,
    val imageUrl: String? = null,
    val dataSource: String = "ترب (Torob)",
    val lastUpdatedIso: String? = null
)

enum class RecommendationTier(
    val titleFa: String,
    val subtitleFa: String
) {
    MAIN(
        titleFa = "پیشنهاد اصلی",
        subtitleFa = "بهترین تطابق کلی با نیاز و اولویت شما"
    ),
    ALTERNATIVE_1(
        titleFa = "پیشنهاد جایگزین اول",
        subtitleFa = "گزینه جایگزین قوی از نظر قیمت، کیفیت یا مشخصات"
    ),
    ALTERNATIVE_2(
        titleFa = "پیشنهاد جایگزین دوم",
        subtitleFa = "یک جایگزین متمایز و مرتبط با درخواست شما"
    )
}

data class RankedProduct(
    val product: ProductListing,
    val rank: Int,
    val score: Double,
    val explanationFa: String,
    val unverifiedMetricsNoteFa: String? = null,
    val tier: RecommendationTier? = null
)

data class PopularCategory(
    val id: String,
    val titleFa: String,
    val sampleQueryFa: String
)
