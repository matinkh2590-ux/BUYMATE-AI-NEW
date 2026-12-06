package com.example

import com.example.data.model.ParsedShoppingIntent
import com.example.data.model.ProductAvailability
import com.example.data.model.ProductListing
import com.example.data.model.RecommendationTier
import com.example.data.model.ShoppingPriority
import com.example.data.search.AuthorizedProductDto
import com.example.data.search.AuthorizedSearchResponseDto
import com.example.data.search.AuthorizedTorobSearchApi
import com.example.data.search.NetworkConnectivityChecker
import com.example.data.search.ProductSearchQuery
import com.example.data.search.ProductSearchResult
import com.example.data.search.SearchUnavailableReason
import com.example.data.search.TorobProductSearchRepository
import com.example.data.search.TorobUrlValidator
import com.example.domain.ProductRankingEngine
import com.example.util.PersianFormatters
import com.squareup.moshi.JsonDataException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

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

    private fun testIntent(query: String = "شلوار جین مردانه") = ParsedShoppingIntent(
        originalQuery = query,
        normalizedSearchQuery = query,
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

    @Test
    fun rankingChangesWhenPriorityChanges() {
        val lowestPrice = rankingEngine.rank(sampleProducts, ShoppingPriority.LOWEST_PRICE)
        val highestQuality = rankingEngine.rank(sampleProducts, ShoppingPriority.HIGHEST_QUALITY)

        assertEquals("cheap", lowestPrice.rankedProducts.first().product.id)
        assertEquals("quality", highestQuality.rankedProducts.first().product.id)
        assertNull(lowestPrice.fewerThanThreeNoticeFa)
    }

    @Test
    fun rankingSelectsExactlyThreeDiverseRecommendationsWhenFourOrMoreAvailable() {
        val fourProducts = sampleProducts + ProductListing(
            id = "extra",
            title = "شلوار جین مردانه کلاسیک سرمه‌ای",
            brand = "Koton",
            currentPriceToman = 2_100_000L,
            sellerName = "فروشگاه د",
            rating = 4.6,
            reviewCount = 60,
            specifications = mapOf("جنس" to "کتان", "رنگ" to "سرمه‌ای"),
            availability = ProductAvailability.AVAILABLE,
            productUrl = "https://torob.com/p/extra"
        )

        val balanced = rankingEngine.rank(
            products = fourProducts,
            priority = ShoppingPriority.BALANCED,
            intent = testIntent("شلوار جین مردانه سرمه‌ای"),
            effectiveQuery = "شلوار جین مردانه سرمه‌ای"
        )

        assertEquals(3, balanced.rankedProducts.size)
        assertEquals(RecommendationTier.MAIN, balanced.rankedProducts[0].tier)
        assertEquals(RecommendationTier.ALTERNATIVE_1, balanced.rankedProducts[1].tier)
        assertEquals(RecommendationTier.ALTERNATIVE_2, balanced.rankedProducts[2].tier)
        assertEquals(3, balanced.rankedProducts.map { it.product.id }.distinct().size)
        // Must not blindly select cheapest item as main balanced match
        assertTrue(balanced.rankedProducts.first().product.id != "cheap")
    }

    @Test
    fun rankingWithFewerThanThreeProductsExplainsLimitHonestly() {
        val output = rankingEngine.rank(sampleProducts.take(2), ShoppingPriority.BALANCED)
        assertEquals(2, output.rankedProducts.size)
        assertNotNull(output.fewerThanThreeNoticeFa)
        assertTrue(output.fewerThanThreeNoticeFa!!.contains("کمتر از ۳ مورد"))
    }

    @Test
    fun bestSellingDoesNotSubstituteReviewCountWhenSalesDataIsUnavailable() {
        val bestSelling = rankingEngine.rank(sampleProducts, ShoppingPriority.BEST_SELLING)
        assertNotNull(bestSelling.priorityNoticeFa)
        assertTrue(bestSelling.priorityNoticeFa!!.contains("آمار فروش واقعی"))
        assertTrue(bestSelling.rankedProducts.all { it.score == 0.0 })
    }

    @Test
    fun urlValidatorRejectsUnsafeAndHomepageAndResolvesFallbackSearchUrl() {
        assertTrue(TorobUrlValidator.isSafeExternalProductUrl("https://torob.com/p/123"))
        assertFalse(TorobUrlValidator.isSafeExternalProductUrl("https://torob.com/"))
        assertFalse(TorobUrlValidator.isSafeExternalProductUrl("http://torob.com/p/123"))
        assertFalse(TorobUrlValidator.isSafeExternalProductUrl("javascript:alert(1)"))
        assertFalse(TorobUrlValidator.isSafeExternalProductUrl("https://localhost/test"))
        assertFalse(TorobUrlValidator.isSafeExternalProductUrl("https://127.0.0.1/test"))

        val searchUrl = TorobUrlValidator.buildTorobWebSearchUrl("هدفون بلوتوث")
        assertEquals(searchUrl, TorobUrlValidator.resolveProductOrSearchUrl(null, searchUrl))
        assertEquals(
            "https://torob.com/p/123",
            TorobUrlValidator.resolveProductOrSearchUrl("https://torob.com/p/123", searchUrl)
        )
    }

    @Test
    fun searchRepositoryWithoutAuthorizedGatewayReturnsDirectWebTransitionAndNoFakeProducts() = runBlocking {
        val repo = TorobProductSearchRepository(defaultGatewayBaseUrl = "")
        val result = repo.searchProducts(
            query = ProductSearchQuery(testIntent(), "شلوار جین مردانه", null, null, emptyList()),
            authorizedGatewayBaseUrl = null
        )

        assertTrue(result is ProductSearchResult.Unavailable)
        val unavailable = result as ProductSearchResult.Unavailable
        assertTrue(unavailable.isAuthorizationBlocked)
        assertEquals(SearchUnavailableReason.DIRECT_WEB_REQUIRED, unavailable.reason)
        assertTrue(unavailable.torobWebUrl.startsWith("https://torob.com/search/?query="))
    }

    @Test
    fun searchRepositoryOfflineReturnsMeaningfulPersianOfflineMessage() = runBlocking {
        val offlineChecker = object : NetworkConnectivityChecker {
            override fun isNetworkAvailable(): Boolean = false
        }
        val repo = TorobProductSearchRepository(connectivityChecker = offlineChecker)
        val result = repo.searchProducts(
            query = ProductSearchQuery(testIntent(), "گوشی سامسونگ", null, null, emptyList()),
            authorizedGatewayBaseUrl = "https://partner.example.com/"
        )

        assertTrue(result is ProductSearchResult.Unavailable)
        val unavailable = result as ProductSearchResult.Unavailable
        assertEquals(SearchUnavailableReason.OFFLINE, unavailable.reason)
        assertEquals(TorobProductSearchRepository.OFFLINE_MESSAGE_FA, unavailable.userMessageFa)
    }

    @Test
    fun searchRepositoryRetriesOnTransient503AndSucceeds() = runBlocking {
        var attempts = 0
        val flakyApi = object : AuthorizedTorobSearchApi {
            override suspend fun searchProducts(
                query: String,
                category: String?,
                brand: String?,
                minPriceToman: Long?,
                maxPriceToman: Long?,
                attributesCsv: String?
            ): AuthorizedSearchResponseDto {
                attempts++
                if (attempts < 2) {
                    val body = "unavailable".toResponseBody("text/plain".toMediaType())
                    throw HttpException(Response.error<AuthorizedSearchResponseDto>(503, body))
                }
                return AuthorizedSearchResponseDto(
                    source = "درگاه مجاز آزمایشی",
                    products = listOf(
                        AuthorizedProductDto(
                            id = "p1",
                            title = "گوشی سامسونگ A55",
                            currentPriceToman = 19_500_000L,
                            productUrl = "https://torob.com/p/a55"
                        )
                    )
                )
            }
        }

        val repo = TorobProductSearchRepository(
            apiFactory = { flakyApi },
            retryDelaysMs = listOf(10L, 10L)
        )
        val result = repo.searchProducts(
            query = ProductSearchQuery(testIntent("گوشی سامسونگ"), "گوشی سامسونگ", null, null, emptyList()),
            authorizedGatewayBaseUrl = "https://partner.example.com/"
        )

        assertEquals(2, attempts)
        assertTrue(result is ProductSearchResult.Success)
        assertEquals(1, (result as ProductSearchResult.Success).products.size)
    }

    @Test
    fun searchRepositoryParseErrorReturnsMeaningfulPersianMessage() = runBlocking {
        val brokenJsonApi = object : AuthorizedTorobSearchApi {
            override suspend fun searchProducts(
                query: String,
                category: String?,
                brand: String?,
                minPriceToman: Long?,
                maxPriceToman: Long?,
                attributesCsv: String?
            ): AuthorizedSearchResponseDto {
                throw JsonDataException("Expected BEGIN_OBJECT")
            }
        }

        val repo = TorobProductSearchRepository(apiFactory = { brokenJsonApi })
        val result = repo.searchProducts(
            query = ProductSearchQuery(testIntent(), "شلوار جین", null, null, emptyList()),
            authorizedGatewayBaseUrl = "https://partner.example.com/"
        )

        assertTrue(result is ProductSearchResult.Unavailable)
        val unavailable = result as ProductSearchResult.Unavailable
        assertEquals(SearchUnavailableReason.PARSE_ERROR, unavailable.reason)
        assertEquals(TorobProductSearchRepository.PARSE_ERROR_MESSAGE_FA, unavailable.userMessageFa)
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
                            productUrl = "https://torob.com/p/1?utm_source=test",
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
        val result = repo.searchProducts(
            query = ProductSearchQuery(testIntent(), "شلوار جین", null, null, emptyList()),
            authorizedGatewayBaseUrl = "https://partner.example.com/"
        )

        assertTrue(result is ProductSearchResult.Success)
        val success = result as ProductSearchResult.Success
        assertEquals(1, success.products.size)
        assertNull(success.products.first().brand)
        assertNull(success.products.first().imageUrl)
        assertEquals("https://torob.com/p/1?utm_source=test", success.products.first().productUrl)
    }

    @Test
    fun persianTomanFormatterWorksWithThousandsSeparators() {
        assertEquals("۱٬۸۵۰٬۰۰۰ تومان", PersianFormatters.formatToman(1_850_000L))
        assertEquals("نامشخص", PersianFormatters.formatToman(null))
    }
}
