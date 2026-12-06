package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.ShoppingAiAssistant
import com.example.data.local.AppPreferencesRepository
import com.example.data.local.LocalPersistenceRepository
import com.example.data.local.PriceAlertEntity
import com.example.data.local.SearchHistoryEntity
import com.example.data.model.BudgetRange
import com.example.data.model.FollowUpQuestion
import com.example.data.model.ParsedShoppingIntent
import com.example.data.model.PopularCategory
import com.example.data.model.ProductListing
import com.example.data.model.RankedProduct
import com.example.data.model.ShoppingPriority
import com.example.data.search.ProductSearchQuery
import com.example.data.search.ProductSearchRepository
import com.example.data.search.ProductSearchResult
import com.example.data.search.SearchUnavailableReason
import com.example.data.search.TorobUrlValidator
import com.example.domain.ProductRankingEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AiAnalysisUiState {
    data object Idle : AiAnalysisUiState
    data object Loading : AiAnalysisUiState
    data class Ready(val intent: ParsedShoppingIntent) : AiAnalysisUiState
    data class Error(val messageFa: String) : AiAnalysisUiState
}

sealed interface LiveSearchUiState {
    data object Idle : LiveSearchUiState
    data object Searching : LiveSearchUiState
    data class Success(
        val rankedProducts: List<RankedProduct>,
        val priorityNoticeFa: String?,
        val fewerThanThreeNoticeFa: String?,
        val sourceLabelFa: String,
        val torobWebUrl: String
    ) : LiveSearchUiState

    data class Unavailable(
        val userMessageFa: String,
        val technicalReasonFa: String,
        val torobWebUrl: String,
        val effectiveQuery: String,
        val isAuthorizationBlocked: Boolean,
        val reason: SearchUnavailableReason
    ) : LiveSearchUiState
}

sealed interface ComparisonAiUiState {
    data object Idle : ComparisonAiUiState
    data object Loading : ComparisonAiUiState
    data class Streaming(val text: String) : ComparisonAiUiState
    data class Success(val text: String) : ComparisonAiUiState
    data class Error(val messageFa: String) : ComparisonAiUiState
}

data class ActiveTorobWebPage(
    val url: String,
    val titleFa: String
)

data class AssistantPreferencesState(
    val editableQuery: String = "",
    val editableCategory: String = "",
    val editableBrand: String = "",
    val editableColor: String = "",
    val editableSize: String = "",
    val editableMaterial: String = "",
    val additionalSpecs: String = "",
    val followUpQuestions: List<FollowUpQuestion> = emptyList(),
    val selectedPriority: ShoppingPriority = ShoppingPriority.BALANCED,
    val selectedBudget: BudgetRange = BudgetRange.UNLIMITED,
    val customMinBudgetToman: String = "",
    val customMaxBudgetToman: String = ""
)

class BuyMateViewModel(
    private val aiAssistant: ShoppingAiAssistant,
    private val searchRepository: ProductSearchRepository,
    private val rankingEngine: ProductRankingEngine,
    private val localRepository: LocalPersistenceRepository,
    private val preferencesRepository: AppPreferencesRepository
) : ViewModel() {

    companion object {
        private const val TAG = "BuyMateViewModel"

        val POPULAR_CATEGORIES = listOf(
            PopularCategory("mens_jeans", "پوشاک مردانه", "یک شلوار جین مردانه با کیفیت خوب می‌خواهم."),
            PopularCategory("mobile", "موبایل و تبلت", "گوشی هوشمند با دوربین خوب تا ۲۰ میلیون تومان می‌خواهم."),
            PopularCategory("laptop", "لپ‌تاپ و کامپیوتر", "لپ‌تاپ سبک برای کارهای روزمره و برنامه‌نویسی می‌خواهم."),
            PopularCategory("shoes", "کفش و کتانی", "کتانی پیاده‌روی راحت و بادوام مردانه می‌خواهم."),
            PopularCategory("home", "لوازم خانگی", "قهوه‌ساز اسپرسوساز خانگی باکیفیت می‌خواهم."),
            PopularCategory("audio", "هدفون و ساعت", "هندزفری بی‌سیم با مکالمه شفاف و باتری قوی می‌خواهم.")
        )

        fun provideFactory(
            aiAssistant: ShoppingAiAssistant,
            searchRepository: ProductSearchRepository,
            rankingEngine: ProductRankingEngine,
            localRepository: LocalPersistenceRepository,
            preferencesRepository: AppPreferencesRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return BuyMateViewModel(
                    aiAssistant = aiAssistant,
                    searchRepository = searchRepository,
                    rankingEngine = rankingEngine,
                    localRepository = localRepository,
                    preferencesRepository = preferencesRepository
                ) as T
            }
        }
    }

    private val _homeQueryInput = MutableStateFlow("")
    val homeQueryInput: StateFlow<String> = _homeQueryInput.asStateFlow()

    private val _aiState = MutableStateFlow<AiAnalysisUiState>(AiAnalysisUiState.Idle)
    val aiState: StateFlow<AiAnalysisUiState> = _aiState.asStateFlow()

    private val _preferencesState = MutableStateFlow(AssistantPreferencesState())
    val preferencesState: StateFlow<AssistantPreferencesState> = _preferencesState.asStateFlow()

    private val _searchState = MutableStateFlow<LiveSearchUiState>(LiveSearchUiState.Idle)
    val searchState: StateFlow<LiveSearchUiState> = _searchState.asStateFlow()

    private val _activeWebPage = MutableStateFlow<ActiveTorobWebPage?>(null)
    val activeWebPage: StateFlow<ActiveTorobWebPage?> = _activeWebPage.asStateFlow()

    private val _rawRetrievedProducts = MutableStateFlow<List<ProductListing>>(emptyList())
    private var lastSourceLabel: String = "ترب (Torob)"
    private var lastTorobWebUrl: String = ""
    private var lastSearchIntent: ParsedShoppingIntent? = null
    private var lastEffectiveQuery: String = ""

    private val _compareProducts = MutableStateFlow<List<ProductListing>>(emptyList())
    val compareProducts: StateFlow<List<ProductListing>> = _compareProducts.asStateFlow()

    private val _comparisonAiState = MutableStateFlow<ComparisonAiUiState>(ComparisonAiUiState.Idle)
    val comparisonAiState: StateFlow<ComparisonAiUiState> = _comparisonAiState.asStateFlow()

    val favorites: StateFlow<List<ProductListing>> = localRepository.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteIds: StateFlow<Set<String>> = localRepository.favoriteIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val searchHistory: StateFlow<List<SearchHistoryEntity>> = localRepository.searchHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val priceAlerts: StateFlow<List<PriceAlertEntity>> = localRepository.priceAlerts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val authorizedGatewayUrl: StateFlow<String> = preferencesRepository.authorizedGatewayUrl
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    private var interpretJob: Job? = null
    private var searchJob: Job? = null
    private var compareJob: Job? = null

    fun onHomeQueryChanged(value: String) {
        _homeQueryInput.value = value
    }

    fun openTorobWebPage(url: String, titleFa: String = "نتایج در ترب") {
        val safeUrl = if (TorobUrlValidator.isSafeTorobOrExternalHttpsUrl(url)) {
            url.trim()
        } else {
            TorobUrlValidator.buildTorobWebSearchUrl(_preferencesState.value.editableQuery.ifBlank { _homeQueryInput.value })
        }
        _activeWebPage.value = ActiveTorobWebPage(url = safeUrl, titleFa = titleFa)
    }

    fun startSmartShopping(rawQuery: String) {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return
        _homeQueryInput.value = trimmed
        searchJob?.cancel()
        _searchState.value = LiveSearchUiState.Idle
        _rawRetrievedProducts.value = emptyList()
        _preferencesState.value = AssistantPreferencesState(editableQuery = trimmed)

        interpretJob?.cancel()
        interpretJob = viewModelScope.launch {
            _aiState.value = AiAnalysisUiState.Loading
            try {
                val parsed = aiAssistant.interpretShoppingRequest(trimmed)
                val inferredBudget = inferBudgetRange(parsed.budgetMinToman, parsed.budgetMaxToman)
                _preferencesState.value = AssistantPreferencesState(
                    editableQuery = parsed.normalizedSearchQuery,
                    editableCategory = parsed.category.orEmpty(),
                    editableBrand = parsed.brand.orEmpty(),
                    editableColor = parsed.color.orEmpty(),
                    editableSize = parsed.size.orEmpty(),
                    editableMaterial = parsed.material.orEmpty(),
                    additionalSpecs = (parsed.requiredSpecifications + parsed.otherAttributes)
                        .distinct()
                        .joinToString("، "),
                    followUpQuestions = parsed.followUpQuestions,
                    selectedPriority = _preferencesState.value.selectedPriority,
                    selectedBudget = inferredBudget,
                    customMinBudgetToman = parsed.budgetMinToman?.toString().orEmpty(),
                    customMaxBudgetToman = parsed.budgetMaxToman?.toString().orEmpty()
                )
                _aiState.value = AiAnalysisUiState.Ready(parsed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini request interpretation failed", e)
                _aiState.value = AiAnalysisUiState.Error(
                    e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "تحلیل درخواست با هوش مصنوعی با خطا مواجه شد. می‌توانید مستقیماً جست‌وجو را ادامه دهید یا دوباره تلاش کنید."
                )
            }
        }
    }

    fun updateEditableQuery(value: String) {
        _preferencesState.update { it.copy(editableQuery = value) }
    }

    fun updateEditableCategory(value: String) {
        _preferencesState.update { it.copy(editableCategory = value) }
    }

    fun updateEditableBrand(value: String) {
        _preferencesState.update { it.copy(editableBrand = value) }
    }

    fun updateEditableColor(value: String) {
        _preferencesState.update { it.copy(editableColor = value) }
    }

    fun updateEditableSize(value: String) {
        _preferencesState.update { it.copy(editableSize = value) }
    }

    fun updateEditableMaterial(value: String) {
        _preferencesState.update { it.copy(editableMaterial = value) }
    }

    fun updateAdditionalSpecs(value: String) {
        _preferencesState.update { it.copy(additionalSpecs = value) }
    }

    fun answerFollowUpQuestion(questionId: String, answer: String) {
        _preferencesState.update { state ->
            state.copy(
                followUpQuestions = state.followUpQuestions.map { q ->
                    if (q.id == questionId) q.copy(answer = answer) else q
                }
            )
        }
    }

    fun selectPriority(priority: ShoppingPriority) {
        _preferencesState.update { it.copy(selectedPriority = priority) }
        reRankExistingProducts()
    }

    fun selectBudgetRange(budgetRange: BudgetRange) {
        _preferencesState.update { it.copy(selectedBudget = budgetRange) }
        reRankExistingProducts()
    }

    fun updateCustomMinBudget(value: String) {
        _preferencesState.update {
            it.copy(customMinBudgetToman = value.filter { ch -> ch.isDigit() })
        }
        reRankExistingProducts()
    }

    fun updateCustomMaxBudget(value: String) {
        _preferencesState.update {
            it.copy(customMaxBudgetToman = value.filter { ch -> ch.isDigit() })
        }
        reRankExistingProducts()
    }

    fun executeLiveSearch() {
        val prefs = _preferencesState.value
        val baseQuery = prefs.editableQuery.trim().ifEmpty { _homeQueryInput.value.trim() }
        if (baseQuery.isEmpty()) return

        val (minBudget, maxBudget) = resolveBudgetBounds(prefs)
        val followUpTerms = prefs.followUpQuestions.mapNotNull { it.answer.trim().takeIf(String::isNotEmpty) }
        val extraSpecs = prefs.additionalSpecs
            .split("،", ",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val effectiveQueryTerms = buildList {
            add(baseQuery)
            if (prefs.editableBrand.isNotBlank() && !baseQuery.contains(prefs.editableBrand.trim())) {
                add(prefs.editableBrand.trim())
            }
            if (prefs.editableColor.isNotBlank() && !baseQuery.contains(prefs.editableColor.trim())) {
                add(prefs.editableColor.trim())
            }
            if (prefs.editableMaterial.isNotBlank() && !baseQuery.contains(prefs.editableMaterial.trim())) {
                add(prefs.editableMaterial.trim())
            }
            addAll(followUpTerms)
        }.distinct().joinToString(" ")

        val currentIntent = (_aiState.value as? AiAnalysisUiState.Ready)?.intent ?: ParsedShoppingIntent(
            originalQuery = _homeQueryInput.value.ifBlank { baseQuery },
            normalizedSearchQuery = baseQuery,
            category = prefs.editableCategory.takeIf { it.isNotBlank() },
            productType = null,
            brand = prefs.editableBrand.takeIf { it.isNotBlank() },
            budgetMinToman = minBudget,
            budgetMaxToman = maxBudget,
            color = prefs.editableColor.takeIf { it.isNotBlank() },
            size = prefs.editableSize.takeIf { it.isNotBlank() },
            material = prefs.editableMaterial.takeIf { it.isNotBlank() },
            requiredSpecifications = extraSpecs,
            otherAttributes = followUpTerms,
            followUpQuestions = prefs.followUpQuestions,
            assistantSummaryFa = ""
        )

        lastSearchIntent = currentIntent
        lastEffectiveQuery = effectiveQueryTerms

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searchState.value = LiveSearchUiState.Searching
            val gatewayUrl = preferencesRepository.authorizedGatewayUrl.first()
            val result = searchRepository.searchProducts(
                query = ProductSearchQuery(
                    intent = currentIntent,
                    effectiveQuery = effectiveQueryTerms,
                    minPriceToman = minBudget,
                    maxPriceToman = maxBudget,
                    extraSpecs = extraSpecs + followUpTerms
                ),
                authorizedGatewayBaseUrl = gatewayUrl
            )

            when (result) {
                is ProductSearchResult.Success -> {
                    _rawRetrievedProducts.value = result.products
                    lastSourceLabel = result.sourceLabelFa
                    lastTorobWebUrl = result.torobWebUrl
                    val ranking = rankingEngine.rank(
                        products = result.products,
                        priority = prefs.selectedPriority,
                        minBudgetToman = minBudget,
                        maxBudgetToman = maxBudget,
                        intent = currentIntent,
                        effectiveQuery = effectiveQueryTerms
                    )
                    _searchState.value = LiveSearchUiState.Success(
                        rankedProducts = ranking.rankedProducts,
                        priorityNoticeFa = ranking.priorityNoticeFa,
                        fewerThanThreeNoticeFa = ranking.fewerThanThreeNoticeFa,
                        sourceLabelFa = result.sourceLabelFa,
                        torobWebUrl = result.torobWebUrl
                    )
                    localRepository.saveSearchHistory(
                        originalQuery = _homeQueryInput.value.ifBlank { baseQuery },
                        normalizedQuery = effectiveQueryTerms,
                        category = prefs.editableCategory.takeIf { it.isNotBlank() },
                        priority = prefs.selectedPriority,
                        budgetLabelFa = prefs.selectedBudget.titleFa,
                        resultCount = result.products.size
                    )
                }

                is ProductSearchResult.Unavailable -> {
                    _rawRetrievedProducts.value = emptyList()
                    _searchState.value = LiveSearchUiState.Unavailable(
                        userMessageFa = result.userMessageFa,
                        technicalReasonFa = result.technicalReasonFa,
                        torobWebUrl = result.torobWebUrl,
                        effectiveQuery = effectiveQueryTerms,
                        isAuthorizationBlocked = result.isAuthorizationBlocked,
                        reason = result.reason
                    )
                    localRepository.saveSearchHistory(
                        originalQuery = _homeQueryInput.value.ifBlank { baseQuery },
                        normalizedQuery = effectiveQueryTerms,
                        category = prefs.editableCategory.takeIf { it.isNotBlank() },
                        priority = prefs.selectedPriority,
                        budgetLabelFa = prefs.selectedBudget.titleFa,
                        resultCount = 0
                    )
                }
            }
        }
    }

    fun repeatHistorySearch(entry: SearchHistoryEntity) {
        val priority = runCatching { ShoppingPriority.valueOf(entry.priorityName) }
            .getOrDefault(ShoppingPriority.BALANCED)
        val budget = BudgetRange.entries.firstOrNull { it.titleFa == entry.budgetLabelFa }
            ?: BudgetRange.UNLIMITED
        _preferencesState.update {
            it.copy(
                selectedPriority = priority,
                selectedBudget = budget
            )
        }
        startSmartShopping(entry.originalQuery)
    }

    fun toggleFavorite(product: ProductListing) {
        viewModelScope.launch {
            val isFav = favoriteIds.value.contains(product.id)
            localRepository.toggleFavorite(product, isFav)
        }
    }

    fun removeFavorite(productId: String) {
        viewModelScope.launch {
            localRepository.removeFavorite(productId)
        }
    }

    fun deleteHistoryItem(entryId: Long) {
        viewModelScope.launch {
            localRepository.deleteHistoryItem(entryId)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            localRepository.clearAllHistory()
        }
    }

    fun toggleCompareSelection(product: ProductListing) {
        _compareProducts.update { list ->
            if (list.any { it.id == product.id }) {
                list.filterNot { it.id == product.id }
            } else {
                (list + product).take(4)
            }
        }
        _comparisonAiState.value = ComparisonAiUiState.Idle
    }

    fun clearCompareSelection() {
        _compareProducts.value = emptyList()
        _comparisonAiState.value = ComparisonAiUiState.Idle
    }

    fun generateComparisonSummary() {
        val selected = _compareProducts.value
        if (selected.size < 2) return

        compareJob?.cancel()
        compareJob = viewModelScope.launch {
            _comparisonAiState.value = ComparisonAiUiState.Loading
            try {
                var lastText = ""
                aiAssistant.streamComparisonSummary(
                    products = selected,
                    priority = _preferencesState.value.selectedPriority
                ).collect { accumulated ->
                    lastText = accumulated
                    _comparisonAiState.value = ComparisonAiUiState.Streaming(accumulated)
                }
                if (lastText.isNotBlank()) {
                    _comparisonAiState.value = ComparisonAiUiState.Success(lastText)
                } else {
                    _comparisonAiState.value = ComparisonAiUiState.Error("پاسخ مقایسه‌ای دریافت نشد.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Comparison summary failed", e)
                _comparisonAiState.value = ComparisonAiUiState.Error(
                    e.localizedMessage ?: "تولید خلاصه مقایسه با خطا مواجه شد."
                )
            }
        }
    }

    fun savePriceAlert(product: ProductListing, targetPriceToman: Long) {
        if (targetPriceToman <= 0L) return
        viewModelScope.launch {
            localRepository.savePriceAlert(product, targetPriceToman)
        }
    }

    fun deletePriceAlert(alertId: Long) {
        viewModelScope.launch {
            localRepository.deletePriceAlert(alertId)
        }
    }

    fun saveAuthorizedGatewayUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isNotEmpty() && !TorobUrlValidator.isValidAuthorizedGatewayUrl(trimmed)) {
            return false
        }
        viewModelScope.launch {
            preferencesRepository.setAuthorizedGatewayUrl(trimmed)
        }
        return true
    }

    private fun reRankExistingProducts() {
        val currentProducts = _rawRetrievedProducts.value
        if (currentProducts.isEmpty()) return
        val prefs = _preferencesState.value
        val (minBudget, maxBudget) = resolveBudgetBounds(prefs)
        val ranking = rankingEngine.rank(
            products = currentProducts,
            priority = prefs.selectedPriority,
            minBudgetToman = minBudget,
            maxBudgetToman = maxBudget,
            intent = lastSearchIntent,
            effectiveQuery = lastEffectiveQuery
        )
        _searchState.value = LiveSearchUiState.Success(
            rankedProducts = ranking.rankedProducts,
            priorityNoticeFa = ranking.priorityNoticeFa,
            fewerThanThreeNoticeFa = ranking.fewerThanThreeNoticeFa,
            sourceLabelFa = lastSourceLabel,
            torobWebUrl = lastTorobWebUrl
        )
    }

    private fun resolveBudgetBounds(prefs: AssistantPreferencesState): Pair<Long?, Long?> {
        return when (prefs.selectedBudget) {
            BudgetRange.CUSTOM -> {
                val min = prefs.customMinBudgetToman.toLongOrNull()?.takeIf { it > 0L }
                val max = prefs.customMaxBudgetToman.toLongOrNull()?.takeIf { it > 0L }
                min to max
            }
            else -> prefs.selectedBudget.minToman to prefs.selectedBudget.maxToman
        }
    }

    private fun inferBudgetRange(minToman: Long?, maxToman: Long?): BudgetRange {
        if (minToman == null && maxToman == null) return BudgetRange.UNLIMITED
        if (minToman == null && maxToman != null && maxToman <= 2_000_000L) return BudgetRange.UNDER_2M
        if (minToman != null && maxToman != null && minToman >= 2_000_000L && maxToman <= 4_000_000L) {
            return BudgetRange.FROM_2M_TO_4M
        }
        if (minToman != null && maxToman != null && minToman >= 4_000_000L && maxToman <= 7_000_000L) {
            return BudgetRange.FROM_4M_TO_7M
        }
        if (minToman != null && minToman >= 7_000_000L && maxToman == null) return BudgetRange.OVER_7M
        return BudgetRange.CUSTOM
    }
}
