package com.example.data.local

import com.example.data.model.ProductListing
import com.example.data.model.ShoppingPriority
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class LocalPersistenceRepository(
    private val favoriteDao: FavoriteProductDao,
    private val historyDao: SearchHistoryDao,
    private val priceAlertDao: PriceAlertDao
) {
    val favorites: Flow<List<ProductListing>> = favoriteDao.observeFavorites()
        .map { entities -> entities.map { it.toProductListing() } }

    val favoriteIds: Flow<Set<String>> = favoriteDao.observeFavorites()
        .map { entities -> entities.map { it.id }.toSet() }

    val searchHistory: Flow<List<SearchHistoryEntity>> = historyDao.observeHistory()

    val priceAlerts: Flow<List<PriceAlertEntity>> = priceAlertDao.observeAlerts()

    suspend fun toggleFavorite(product: ProductListing, currentlyFavorite: Boolean) {
        if (currentlyFavorite) {
            favoriteDao.deleteFavorite(product.id)
        } else {
            favoriteDao.upsertFavorite(FavoriteProductEntity.fromProductListing(product))
        }
    }

    suspend fun removeFavorite(productId: String) {
        favoriteDao.deleteFavorite(productId)
    }

    suspend fun saveSearchHistory(
        originalQuery: String,
        normalizedQuery: String,
        category: String?,
        priority: ShoppingPriority,
        budgetLabelFa: String,
        resultCount: Int
    ) {
        historyDao.insertHistory(
            SearchHistoryEntity(
                originalQuery = originalQuery,
                normalizedQuery = normalizedQuery,
                category = category,
                priorityName = priority.name,
                budgetLabelFa = budgetLabelFa,
                resultCount = resultCount
            )
        )
    }

    suspend fun deleteHistoryItem(id: Long) {
        historyDao.deleteHistoryItem(id)
    }

    suspend fun clearAllHistory() {
        historyDao.clearAllHistory()
    }

    suspend fun savePriceAlert(
        product: ProductListing,
        targetPriceToman: Long
    ) {
        priceAlertDao.insertAlert(
            PriceAlertEntity(
                productId = product.id,
                productTitle = product.title,
                targetPriceToman = targetPriceToman,
                lastKnownPriceToman = product.currentPriceToman,
                productUrl = product.productUrl
            )
        )
    }

    suspend fun deletePriceAlert(alertId: Long) {
        priceAlertDao.deleteAlert(alertId)
    }
}
