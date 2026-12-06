package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.ai.GeminiShoppingAssistant
import com.example.data.ai.configureAppCheck
import com.example.data.local.AppPreferencesRepository
import com.example.data.local.BuyMateDatabase
import com.example.data.local.LocalPersistenceRepository
import com.example.data.search.AndroidNetworkConnectivityChecker
import com.example.data.search.TorobProductSearchRepository
import com.example.data.search.TorobUrlValidator
import com.example.domain.ProductRankingEngine
import com.example.ui.BuyMateViewModel
import com.example.ui.screens.AboutUsScreen
import com.example.ui.screens.AssistantSearchScreen
import com.example.ui.screens.CompareScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SavedAndHistoryScreen
import com.example.ui.screens.TorobWebViewScreen
import com.example.ui.theme.BuyMateTheme
import com.example.util.PersianFormatters

object Routes {
    const val HOME = "home"
    const val ASSISTANT = "assistant"
    const val COMPARE = "compare"
    const val SAVED = "saved"
    const val ABOUT = "about"
    const val TOROB_WEB = "torob_web"
}

private data class NavDestinationItem(
    val route: String,
    val labelFa: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            BuyMateTheme {
                val context = LocalContext.current.applicationContext
                val factory = remember(context) {
                    val db = BuyMateDatabase.getInstance(context)
                    BuyMateViewModel.provideFactory(
                        aiAssistant = GeminiShoppingAssistant(),
                        searchRepository = TorobProductSearchRepository(
                            connectivityChecker = AndroidNetworkConnectivityChecker(context)
                        ),
                        rankingEngine = ProductRankingEngine(),
                        localRepository = LocalPersistenceRepository(
                            favoriteDao = db.favoriteProductDao(),
                            historyDao = db.searchHistoryDao(),
                            priceAlertDao = db.priceAlertDao()
                        ),
                        preferencesRepository = AppPreferencesRepository(context)
                    )
                }
                val viewModel: BuyMateViewModel = viewModel(factory = factory)
                BuyMateRootApp(viewModel = viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuyMateRootApp(viewModel: BuyMateViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME

    val homeQuery by viewModel.homeQueryInput.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val preferencesState by viewModel.preferencesState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val compareProducts by viewModel.compareProducts.collectAsStateWithLifecycle()
    val comparisonAiState by viewModel.comparisonAiState.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val priceAlerts by viewModel.priceAlerts.collectAsStateWithLifecycle()
    val authorizedGatewayUrl by viewModel.authorizedGatewayUrl.collectAsStateWithLifecycle()
    val activeWebPage by viewModel.activeWebPage.collectAsStateWithLifecycle()

    val destinations = remember {
        listOf(
            NavDestinationItem(Routes.HOME, "خانه", Icons.Filled.Home, Icons.Outlined.Home),
            NavDestinationItem(Routes.ASSISTANT, "دستیار خرید", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
            NavDestinationItem(Routes.COMPARE, "مقایسه", Icons.Filled.CompareArrows, Icons.Outlined.CompareArrows),
            NavDestinationItem(Routes.SAVED, "ذخیره‌ها", Icons.Filled.Bookmark, Icons.Outlined.BookmarkBorder)
        )
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 840.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    destinations.forEach { item ->
                        val selected = currentRoute == item.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateToTab(item.route) },
                            icon = {
                                NavItemIcon(
                                    item = item,
                                    selected = selected,
                                    compareCount = compareProducts.size
                                )
                            },
                            label = { Text(item.labelFa) },
                            modifier = Modifier.testTag("nav_${item.route}")
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = androidx.compose.material3.ScaffoldDefaults.contentWindowInsets,
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = when (currentRoute) {
                                    Routes.HOME -> "BuyMate AI"
                                    Routes.ASSISTANT -> "دستیار هوشمند خرید"
                                    Routes.COMPARE -> "مقایسه محصولات"
                                    Routes.SAVED -> "ذخیره‌ها و تنظیمات"
                                    Routes.ABOUT -> "درباره ما"
                                    Routes.TOROB_WEB -> activeWebPage?.titleFa ?: "مشاهده در ترب"
                                    else -> "BuyMate AI"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        },
                        navigationIcon = {
                            if (currentRoute == Routes.ABOUT || currentRoute == Routes.TOROB_WEB) {
                                IconButton(
                                    onClick = { navController.popBackStack() },
                                    modifier = Modifier.testTag("about_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "بازگشت"
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface
                        )
                    )
                },
                bottomBar = {
                    if (!useNavRail && currentRoute != Routes.ABOUT && currentRoute != Routes.TOROB_WEB) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            destinations.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(item.route) },
                                    icon = {
                                        NavItemIcon(
                                            item = item,
                                            selected = selected,
                                            compareCount = compareProducts.size
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = item.labelFa,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_${item.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    composable(Routes.HOME) {
                        HomeScreen(
                            queryInput = homeQuery,
                            onQueryChange = viewModel::onHomeQueryChanged,
                            onStartSearch = { query ->
                                viewModel.startSmartShopping(query)
                                navigateToTab(Routes.ASSISTANT)
                            },
                            recentSearches = searchHistory,
                            favorites = favorites,
                            onRepeatHistory = { entry ->
                                viewModel.repeatHistorySearch(entry)
                                navigateToTab(Routes.ASSISTANT)
                            },
                            onOpenSavedTab = { navigateToTab(Routes.SAVED) }
                        )
                    }

                    composable(Routes.ASSISTANT) {
                        AssistantSearchScreen(
                            aiState = aiState,
                            preferencesState = preferencesState,
                            searchState = searchState,
                            favoriteIds = favoriteIds,
                            compareIds = compareProducts.map { it.id }.toSet(),
                            onRetryAi = { viewModel.startSmartShopping(homeQuery) },
                            onQueryChange = viewModel::updateEditableQuery,
                            onCategoryChange = viewModel::updateEditableCategory,
                            onBrandChange = viewModel::updateEditableBrand,
                            onColorChange = viewModel::updateEditableColor,
                            onSizeChange = viewModel::updateEditableSize,
                            onMaterialChange = viewModel::updateEditableMaterial,
                            onAdditionalSpecsChange = viewModel::updateAdditionalSpecs,
                            onAnswerFollowUp = viewModel::answerFollowUpQuestion,
                            onSelectPriority = viewModel::selectPriority,
                            onSelectBudget = viewModel::selectBudgetRange,
                            onCustomMinBudgetChange = viewModel::updateCustomMinBudget,
                            onCustomMaxBudgetChange = viewModel::updateCustomMaxBudget,
                            onExecuteSearch = viewModel::executeLiveSearch,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onToggleCompare = viewModel::toggleCompareSelection,
                            onSavePriceAlert = viewModel::savePriceAlert,
                            onOpenCompareTab = { navigateToTab(Routes.COMPARE) },
                            onOpenTorobUrl = { url, title ->
                                viewModel.openTorobWebPage(url, title)
                                navController.navigate(Routes.TOROB_WEB)
                            }
                        )
                    }

                    composable(Routes.COMPARE) {
                        CompareScreen(
                            compareProducts = compareProducts,
                            selectedPriority = preferencesState.selectedPriority,
                            comparisonAiState = comparisonAiState,
                            onRemoveFromCompare = viewModel::toggleCompareSelection,
                            onClearCompare = viewModel::clearCompareSelection,
                            onGenerateSummary = viewModel::generateComparisonSummary
                        )
                    }

                    composable(Routes.SAVED) {
                        SavedAndHistoryScreen(
                            favorites = favorites,
                            compareIds = compareProducts.map { it.id }.toSet(),
                            searchHistory = searchHistory,
                            priceAlerts = priceAlerts,
                            authorizedGatewayUrl = authorizedGatewayUrl,
                            onRemoveFavorite = viewModel::removeFavorite,
                            onToggleCompare = viewModel::toggleCompareSelection,
                            onRepeatHistory = { entry ->
                                viewModel.repeatHistorySearch(entry)
                                navigateToTab(Routes.ASSISTANT)
                            },
                            onDeleteHistoryItem = viewModel::deleteHistoryItem,
                            onClearAllHistory = viewModel::clearAllHistory,
                            onDeletePriceAlert = viewModel::deletePriceAlert,
                            onSaveGatewayUrl = viewModel::saveAuthorizedGatewayUrl,
                            onOpenAboutUs = { navController.navigate(Routes.ABOUT) },
                            onOpenTorobUrl = { url, title ->
                                viewModel.openTorobWebPage(url, title)
                                navController.navigate(Routes.TOROB_WEB)
                            }
                        )
                    }

                    composable(Routes.ABOUT) {
                        AboutUsScreen()
                    }

                    composable(Routes.TOROB_WEB) {
                        val page = activeWebPage ?: com.example.ui.ActiveTorobWebPage(
                            url = TorobUrlValidator.buildTorobWebSearchUrl(homeQuery.ifBlank { "محصول" }),
                            titleFa = "جست‌وجو در ترب"
                        )
                        TorobWebViewScreen(
                            webPage = page,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NavItemIcon(
    item: NavDestinationItem,
    selected: Boolean,
    compareCount: Int
) {
    val icon = if (selected) item.selectedIcon else item.unselectedIcon
    if (item.route == Routes.COMPARE && compareCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(PersianFormatters.formatNumber(compareCount))
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = item.labelFa)
        }
    } else {
        Icon(imageVector = icon, contentDescription = item.labelFa)
    }
}
