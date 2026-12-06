package com.example

import com.example.data.model.ParsedShoppingIntent
import com.example.data.model.ProductAvailability
import com.example.data.model.ProductListing
import com.example.data.model.ShoppingPriority
import com.example.data.search.AuthorizedProductDto
import com.example.data.search.AuthorizedSearchResponseDto
import com.example.data.search.AuthorizedTorobSearchApi
import com.example.data.search.ProductSearchQuery
import com.example.data.search.ProductSearchResult
import com.example.data.search.TorobProductSearchRepository
import com.example.data.search.TorobUrlValidator
import com.example.domain.ProductRankingEngine
import com.example.util.PersianFormatters
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuyMateEngineAndSearchTest {

    private val rankingEngine = ProductRankingEngine()

    private val sampleProducts = listOf(
        ProductListing(
            id = "cheap",
            title = "شلوار جین اقتصادی",
            brand = null,
            currentPriceToman = 980_000L,
            sellerName = "فروشگاه الف",
            rating = 3.2,
            reviewCount = 45,
            salesCount = null,
            specifications = emptyMap(),
            availability = ProductAvailability.AVAILABLE,
            productUrl = "https://torob.com/p/cheap"
        ),
        ProductListing(
            id = "quality",
            title = "شلوار جین ممتاز",
            brand = "Levis",
            currentPriceToman = 3_400_000L,
            sellerName = "فروشگاه ب",
            rating = 4.9,
            reviewCount = 80,
            salesCount = null,
            specifications = mapOf("جنس" to "کتان ضخیم", "فیت" to "راسته", "دوخت" to "صنعتی"),
            availability = ProductAvailability.AVAILABLE,
            productUrl = "https://torob.com/p/quality"
        ),
        ProductListing(
            id = "mid",
            title = "شلوار جین روزمره",
            brand = "JeansWest",
            currentPriceToman = 1_750_000L,
            sellerName = "فروشگاه ج",
            rating = 4.4,
            reviewCount = 120,
            salesCount = null,
            specifications = mapOf("جنس" to "دنیم کشی", "فیت" to "اسلیم"),
            availability = ProductAvailability.AVAILABLE,
            productUrl = "https://torob.com/p/mid"
        )
    )

    @Test
    fun rankingChangesWhenPriorityChanges() {
        val lowestPrice = rankingEngine.rank(sampleProducts, ShoppingPriority.LOWEST_PRICE)
        val highestQuality = rankingEngine.rank(sampleProducts, ShoppingPriority.HIGHEST_QUALITY)

        assertEquals("cheap", lowestPrice.rankedProducts.first().product.id)
        assertEquals("quality", highestQuality.rankedProducts.first().product.id)
    }

    @Test
    fun bestSellingDoesNotSubstituteReviewCountWhenSalesDataIsUnavailable() {
        val bestSelling = rankingEngine.rank(sampleProducts, ShoppingPriority.BEST_SELLING)
        assertNotNull(bestSelling.priorityNoticeFa)
        assertTrue(bestSelling.priorityNoticeFa!!.contains("آمار فروش واقعی"))
        assertTrue(bestSelling.rankedProducts.all { it.score == 0.0 })
    }

    @Test
    fun urlValidatorRejectsUnsafeAndAcceptsHttps() {
        assertTrue(TorobUrlValidator.isSafeExternalProductUrl("https://torob.com/p/123"))
        assertFalse(TorobUrlValidator.isSafeExternalProductUrl("http://torob.com/p/123"))
        assertFalse(TorobUrlValidator.isSafeExternalProductUrl("javascript:alert(1)"))
        assertFalse(TorobUrlValidator.isSafeExternalProductUrl("https://localhost/test"))
        assertFalse(TorobUrlValidator.isSafeExternalProductUrl("https://127.0.0.1/test"))
    }

    @Test
    fun searchRepositoryWithoutAuthorizedGatewayReturnsUnavailableAndNoFakeProducts() = runBlocking {
        val repo = TorobProductSearchRepository()
        val intent = ParsedShoppingIntent(
            originalQuery = "شلوار جین مردانه",
            normalizedSearchQuery = "شلوار جین مردانه",
            category = "پوشاک",
            productType = "شلوار جین",
            brand = null,
            budgetMinToman = null,
            budgetMaxToman = null,
            color = null,
            size = null,
            material = null,
            requiredSpecifications = emptyList(),
            otherAttributes = emptyList(),
            followUpQuestions = emptyList(),
            assistantSummaryFa = ""
        )

        val result = repo.searchProducts(
            query = ProductSearchQuery(intent, "شلوار جین مردانه", null, null, emptyList()),
            authorizedGatewayBaseUrl = null
        )

        assertTrue(result is ProductSearchResult.Unavailable)
        val unavailable = result as ProductSearchResult.Unavailable
        assertTrue(unavailable.isAuthorizationBlocked)
        assertTrue(unavailable.torobWebUrl.startsWith("https://torob.com/search/?query="))
    }

    @Test
    fun searchRepositoryWithAuthorizedApiDeduplicatesAndPreservesMissingFieldsAsNull() = runBlocking {
        val fakeApi = object : AuthorizedTorobSearchApi {
            override suspend fun searchProducts(
                query: String,
                category: String?,
                brand: String?,
                minPriceToman: Long?,
                maxPriceToman: Long?,
                attributesCsv: String?
            ): AuthorizedSearchResponseDto {
                return AuthorizedSearchResponseDto(
                    source = "درگاه مجاز آزمایشی",
                    products = listOf(
                        AuthorizedProductDto(
                            id = "1",
                            title = "شلوار جین سرمه‌ای",
                            brand = null,
                            currentPriceToman = 1_500_000L,
                            productUrl = "https://torob.com/p/1",
                            imageUrl = "http://insecure.example.com/img.jpg"
                        ),
                        AuthorizedProductDto(
                            id = "1-dup",
                            title = "شلوار جین سرمه‌ای",
                            brand = null,
                            currentPriceToman = 1_500_000L,
                            productUrl = "https://torob.com/p/1"
                        )
                    )
                )
            }
        }

        val repo = TorobProductSearchRepository(apiFactory = { fakeApi })
        val intent = ParsedShoppingIntent(
            originalQuery = "شلوار جین",
            normalizedSearchQuery = "شلوار جین",
            category = null,
            productType = null,
            brand = null,
            budgetMinToman = null,
            budgetMaxToman = null,
            color = null,
            size = null,
            material = null,
            requiredSpecifications = emptyList(),
            otherAttributes = emptyList(),
            followUpQuestions = emptyList(),
            assistantSummaryFa = ""
        )

        val result = repo.searchProducts(
            query = ProductSearchQuery(intent, "شلوار جین", null, null, emptyList()),
            authorizedGatewayBaseUrl = "https://partner.example.com/"
        )

        assertTrue(result is ProductSearchResult.Success)
        val success = result as ProductSearchResult.Success
        assertEquals(1, success.products.size)
        assertNull(success.products.first().brand)
        assertNull(success.products.first().imageUrl)
        assertEquals("https://torob.com/p/1", success.products.first().productUrl)
    }

    @Test
    fun persianTomanFormatterWorksWithThousandsSeparators() {
        assertEquals("۱٬۸۵۰٬۰۰۰ تومان", PersianFormatters.formatToman(1_850_000L))
        assertEquals("نامشخص", PersianFormatters.formatToman(null))
    }
}
