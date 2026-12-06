package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.ProductAvailability
import com.example.data.model.ProductListing
import org.json.JSONObject

@Entity(tableName = "favorite_products")
data class FavoriteProductEntity(
    @PrimaryKey val id: String,
    val title: String,
    val brand: String?,
    val currentPriceToman: Long?,
    val previousPriceToman: Long?,
    val discountPercent: Int?,
    val shippingCostToman: Long?,
    val sellerName: String?,
    val rating: Double?,
    val reviewCount: Int?,
    val salesCount: Int?,
    val specificationsJson: String,
    val availabilityName: String,
    val productUrl: String?,
    val imageUrl: String?,
    val dataSource: String,
    val lastUpdatedIso: String?,
    val savedAtMillis: Long = System.currentTimeMillis()
) {
    fun toProductListing(): ProductListing {
        val specs = mutableMapOf<String, String>()
        if (specificationsJson.isNotBlank()) {
            runCatching {
                val obj = JSONObject(specificationsJson)
                obj.keys().forEach { key ->
                    specs[key] = obj.optString(key)
                }
            }
        }
        val availability = runCatching { ProductAvailability.valueOf(availabilityName) }
            .getOrDefault(ProductAvailability.UNKNOWN)
        return ProductListing(
            id = id,
            title = title,
            brand = brand,
            currentPriceToman = currentPriceToman,
            previousPriceToman = previousPriceToman,
            discountPercent = discountPercent,
            shippingCostToman = shippingCostToman,
            sellerName = sellerName,
            rating = rating,
            reviewCount = reviewCount,
            salesCount = salesCount,
            specifications = specs,
            availability = availability,
            productUrl = productUrl,
            imageUrl = imageUrl,
            dataSource = dataSource,
            lastUpdatedIso = lastUpdatedIso
        )
    }

    companion object {
        fun fromProductListing(product: ProductListing): FavoriteProductEntity {
            val specsJson = JSONObject().apply {
                product.specifications.forEach { (k, v) -> put(k, v) }
            }.toString()
            return FavoriteProductEntity(
                id = product.id,
                title = product.title,
                brand = product.brand,
                currentPriceToman = product.currentPriceToman,
                previousPriceToman = product.previousPriceToman,
                discountPercent = product.discountPercent,
                shippingCostToman = product.shippingCostToman,
                sellerName = product.sellerName,
                rating = product.rating,
                reviewCount = product.reviewCount,
                salesCount = product.salesCount,
                specificationsJson = specsJson,
                availabilityName = product.availability.name,
                productUrl = product.productUrl,
                imageUrl = product.imageUrl,
                dataSource = product.dataSource,
                lastUpdatedIso = product.lastUpdatedIso
            )
        }
    }
}

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalQuery: String,
    val normalizedQuery: String,
    val category: String?,
    val priorityName: String,
    val budgetLabelFa: String,
    val resultCount: Int,
    val searchedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "price_alerts")
data class PriceAlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: String,
    val productTitle: String,
    val targetPriceToman: Long,
    val lastKnownPriceToman: Long?,
    val productUrl: String?,
    val createdAtMillis: Long = System.currentTimeMillis()
)
