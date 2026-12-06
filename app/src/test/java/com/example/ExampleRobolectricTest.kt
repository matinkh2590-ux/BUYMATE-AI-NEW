package com.example

import android.content.Context
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.ShoppingAiAssistant
import com.example.data.local.AppPreferencesRepository
import com.example.data.local.BuyMateDatabase
import com.example.data.local.LocalPersistenceRepository
import com.example.data.model.FollowUpQuestion
import com.example.data.model.ParsedShoppingIntent
import com.example.data.model.ProductAvailability
import com.example.data.model.ProductListing
import com.example.data.model.ShoppingPriority
import com.example.data.search.ProductSearchQuery
import com.example.data.search.ProductSearchRepository
import com.example.data.search.ProductSearchResult
import com.example.data.search.TorobProductSearchRepository
import com.example.domain.ProductRankingEngine
import com.example.ui.BuyMateViewModel
import com.example.ui.theme.BuyMateTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: BuyMateDatabase
    private lateinit var localRepo: LocalPersistenceRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, BuyMateDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        localRepo = LocalPersistenceRepository(
            favoriteDao = db.favoriteProductDao(),
            historyDao = db.searchHistoryDao(),
            priceAlertDao = db.priceAlertDao()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun appNameMatchesBrandIdentity() {
        assertEquals("BuyMate AI", context.getString(R.string.app_name))
    }

    @Test
    fun roomPersistence_favoritesAndHistoryPersistAndDeleteCleanly(): Unit = runBlocking {
        val sampleProduct = ProductListing(
            id = "p-101",
            title = "شلوار جین مردانه راسته",
            brand = "LC Waikiki",
            currentPriceToman = 1_850_000L,
            sellerName = "فروشگاه نمونه",
            availability = ProductAvailability.AVAILABLE,
            productUrl = "https://torob.com/p/101"
        )

        localRepo.toggleFavorite(sampleProduct, currentlyFavorite = false)
        assertEquals(1, localRepo.favorites.first().size)
        assertEquals("p-101", localRepo.favorites.first().first().id)

        localRepo.saveSearchHistory(
            originalQuery = "یک شلوار جین مردانه می‌خواهم.",
            normalizedQuery = "شلوار جین مردانه",
            category = "پوشاک مردانه",
            priority = ShoppingPriority.BALANCED,
            budgetLabelFa = "زیر ۲ میلیون تومان",
            resultCount = 1
        )
        val history = localRepo.searchHistory.first()
        assertEquals(1, history.size)
        assertEquals("یک شلوار جین مردانه می‌خواهم.", history.first().originalQuery)

        localRepo.removeFavorite("p-101")
        assertTrue(localRepo.favorites.first().isEmpty())

        localRepo.clearAllHistory()
        assertTrue(localRepo.searchHistory.first().isEmpty())
    }

    @Test
    fun persianRtlRendering_andUnauthorizedTorobBlockerDisplayedHonestly() {
        val viewModel = BuyMateViewModel(
            aiAssistant = createFakeAiAssistant(),
            searchRepository = TorobProductSearchRepository(),
            rankingEngine = ProductRankingEngine(),
            localRepository = localRepo,
            preferencesRepository = AppPreferencesRepository(context)
        )

        var detectedLayoutDirection: LayoutDirection? = null
        composeTestRule.setContent {
            BuyMateTheme {
                detectedLayoutDirection = LocalLayoutDirection.current
                BuyMateRootApp(viewModel = viewModel)
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(LayoutDirection.Rtl, detectedLayoutDirection)

        composeTestRule.onNodeWithText("سلام! امروز دنبال چه محصولی هستید؟").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_search_input").performScrollTo()
        composeTestRule.onNodeWithTag("home_search_input")
            .performTextInput("یک شلوار جین مردانه می‌خواهم.")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("home_search_button").performScrollTo()
        composeTestRule.onNodeWithTag("home_search_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("assistant_lazy_column")
            .performScrollToNode(hasTestTag("priority_option_LOWEST_PRICE"))
        composeTestRule.onNodeWithTag("priority_option_LOWEST_PRICE").performClick()

        composeTestRule.onNodeWithTag("assistant_lazy_column")
            .performScrollToNode(hasTestTag("confirm_and_search_button"))
        composeTestRule.onNodeWithTag("confirm_and_search_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("assistant_lazy_column")
            .performScrollToNode(hasTestTag("search_unavailable_card"))
        composeTestRule.onNodeWithTag("search_unavailable_card").assertIsDisplayed()
        composeTestRule.onNodeWithText(TorobProductSearchRepository.DEFAULT_UNAVAILABLE_MESSAGE_FA)
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("open_torob_in_app_button").assertIsDisplayed()
    }

    @Test
    fun fullAuthorizedFlow_displaysThreeTiersAllowsFavoriteCompareAndRerank() {
        val fakeSearchRepo = object : ProductSearchRepository {
            override suspend fun searchProducts(
                query: ProductSearchQuery,
                authorizedGatewayBaseUrl: String?
            ): ProductSearchResult {
                return ProductSearchResult.Success(
                    products = listOf(
                        ProductListing(
                            id = "jean_1",
                            title = "شلوار جین مردانه راسته آبی",
                            brand = "Koton",
                            currentPriceToman = 1_450_000L,
                            sellerName = "فروشگاه جین‌سنتر",
                            rating = 4.1,
                            reviewCount = 32,
                            specifications = mapOf("جنس" to "کتان"),
                            availability = ProductAvailability.AVAILABLE,
                            productUrl = "https://torob.com/p/jean_1"
                        ),
                        ProductListing(
                            id = "jean_2",
                            title = "شلوار جین مردانه سرمه‌ای ممتاز",
                            brand = "Levis",
                            currentPriceToman = 3_200_000L,
                            sellerName = "فروشگاه برندپوش",
                            rating = 4.9,
                            reviewCount = 95,
                            specifications = mapOf("جنس" to "دنیم اصل", "فیت" to "اسلیم"),
                            availability = ProductAvailability.AVAILABLE,
                            productUrl = "https://torob.com/p/jean_2"
                        ),
                        ProductListing(
                            id = "jean_3",
                            title = "شلوار جین مردانه روزمره زغالی",
                            brand = "JeansWest",
                            currentPriceToman = 1_950_000L,
                            sellerName = "فروشگاه پوشاک مدرن",
                            rating = 4.5,
                            reviewCount = 64,
                            specifications = mapOf("جنس" to "کتان ضخیم"),
                            availability = ProductAvailability.AVAILABLE,
                            productUrl = null
                        )
                    ),
                    sourceLabelFa = "درگاه مجاز آزمایشی",
                    torobWebUrl = "https://torob.com/search/?query=%D8%B4%D9%84%D9%88%D8%A7%D8%B1"
                )
            }
        }

        val viewModel = BuyMateViewModel(
            aiAssistant = createFakeAiAssistant(),
            searchRepository = fakeSearchRepo,
            rankingEngine = ProductRankingEngine(),
            localRepository = localRepo,
            preferencesRepository = AppPreferencesRepository(context)
        )

        composeTestRule.setContent {
            BuyMateTheme {
                BuyMateRootApp(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("home_search_input").performScrollTo()
        composeTestRule.onNodeWithTag("home_search_input")
            .performTextInput("یک شلوار جین مردانه می‌خواهم.")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("home_search_button").performScrollTo()
        composeTestRule.onNodeWithTag("home_search_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("assistant_lazy_column")
            .performScrollToNode(hasTestTag("confirm_and_search_button"))
        composeTestRule.onNodeWithTag("confirm_and_search_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("assistant_lazy_column")
            .performScrollToNode(hasTestTag("tier_section_MAIN"))
        composeTestRule.onNodeWithTag("tier_section_MAIN").assertIsDisplayed()

        composeTestRule.onNodeWithTag("assistant_lazy_column")
            .performScrollToNode(hasTestTag("tier_section_ALTERNATIVE_1"))
        composeTestRule.onNodeWithTag("tier_section_ALTERNATIVE_1").assertIsDisplayed()

        composeTestRule.onNodeWithTag("assistant_lazy_column")
            .performScrollToNode(hasTestTag("tier_section_ALTERNATIVE_2"))
        composeTestRule.onNodeWithTag("tier_section_ALTERNATIVE_2").assertIsDisplayed()

        // Even jean_3 (without direct productUrl) must keep its functional Torob button enabled
        composeTestRule.onNodeWithTag("assistant_lazy_column")
            .performScrollToNode(hasTestTag("open_torob_button_jean_3"))
        composeTestRule.onNodeWithTag("open_torob_button_jean_3").assertIsEnabled()

        composeTestRule.onNodeWithTag("assistant_lazy_column")
            .performScrollToNode(hasTestTag("product_card_jean_1"))
        composeTestRule.onNodeWithTag("product_card_jean_1").assertIsDisplayed()

        composeTestRule.onNodeWithTag("favorite_button_jean_1").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("compare_chip_jean_1").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("assistant_lazy_column")
            .performScrollToNode(hasTestTag("product_card_jean_2"))
        composeTestRule.onNodeWithTag("compare_chip_jean_2").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        runBlocking {
            assertEquals(1, localRepo.favorites.first().size)
        }
        assertEquals(2, viewModel.compareProducts.value.size)

        composeTestRule.onNodeWithTag("nav_compare").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("compare_lazy_column")
            .performScrollToNode(hasTestTag("generate_comparison_summary_button"))
        composeTestRule.onNodeWithTag("generate_comparison_summary_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("compare_lazy_column")
            .performScrollToNode(hasTestTag("comparison_summary_text"))
        composeTestRule.onNodeWithTag("comparison_summary_text").assertIsDisplayed()
    }

    @Test
    fun aboutUsScreen_navigatesFromSettingsAndDisplaysDeveloperAndVersion() {
        val viewModel = BuyMateViewModel(
            aiAssistant = createFakeAiAssistant(),
            searchRepository = TorobProductSearchRepository(),
            rankingEngine = ProductRankingEngine(),
            localRepository = localRepo,
            preferencesRepository = AppPreferencesRepository(context)
        )

        composeTestRule.setContent {
            BuyMateTheme {
                BuyMateRootApp(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("nav_saved").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("saved_tab_3").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_about_us_item").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("about_us_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_app_name").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_tagline").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_description").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_lazy_column")
            .performScrollToNode(hasTestTag("about_developer_card"))
        composeTestRule.onNodeWithTag("about_developer_name").assertIsDisplayed()
        composeTestRule.onNodeWithText("متین خضری").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_lazy_column")
            .performScrollToNode(hasTestTag("about_version_value"))
        composeTestRule.onNodeWithTag("about_version_value").assertIsDisplayed()

        composeTestRule.onNodeWithTag("about_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_about_us_item").assertIsDisplayed()
    }

    private fun createFakeAiAssistant(): ShoppingAiAssistant = object : ShoppingAiAssistant {
        override suspend fun interpretShoppingRequest(userQuery: String): ParsedShoppingIntent {
            return ParsedShoppingIntent(
                originalQuery = userQuery,
                normalizedSearchQuery = "شلوار جین مردانه",
                category = "پوشاک مردانه",
                productType = "شلوار جین",
                brand = null,
                budgetMinToman = null,
                budgetMaxToman = null,
                color = null,
                size = null,
                material = "جین",
                requiredSpecifications = listOf("دوخت باکیفیت"),
                otherAttributes = emptyList(),
                followUpQuestions = listOf(
                    FollowUpQuestion(
                        id = "fit",
                        questionFa = "چه نوع فیتی را ترجیح می‌دهید؟",
                        suggestedOptions = listOf("راسته", "اسلیم فیت")
                    )
                ),
                assistantSummaryFa = "درخواست شلوار جین مردانه شناسایی شد."
            )
        }

        override fun streamComparisonSummary(
            products: List<ProductListing>,
            priority: ShoppingPriority
        ): Flow<String> = flowOf("خلاصه مقایسه بر اساس داده‌های دریافتی")
    }
}
