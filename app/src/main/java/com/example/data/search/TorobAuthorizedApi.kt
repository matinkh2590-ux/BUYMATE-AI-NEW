package com.example.data.search

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class AuthorizedSearchResponseDto(
    @Json(name = "products") val products: List<AuthorizedProductDto> = emptyList(),
    @Json(name = "source") val source: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class AuthorizedProductDto(
    @Json(name = "id") val id: String,
    @Json(name = "title") val title: String,
    @Json(name = "brand") val brand: String? = null,
    @Json(name = "current_price_toman") val currentPriceToman: Long? = null,
    @Json(name = "previous_price_toman") val previousPriceToman: Long? = null,
    @Json(name = "discount_percent") val discountPercent: Int? = null,
    @Json(name = "shipping_cost_toman") val shippingCostToman: Long? = null,
    @Json(name = "seller_name") val sellerName: String? = null,
    @Json(name = "rating") val rating: Double? = null,
    @Json(name = "review_count") val reviewCount: Int? = null,
    @Json(name = "sales_count") val salesCount: Int? = null,
    @Json(name = "specifications") val specifications: Map<String, String>? = null,
    @Json(name = "availability") val availability: String? = null,
    @Json(name = "product_url") val productUrl: String? = null,
    @Json(name = "image_url") val imageUrl: String? = null,
    @Json(name = "data_source") val dataSource: String? = null,
    @Json(name = "last_updated") val lastUpdated: String? = null
)

interface AuthorizedTorobSearchApi {
    @GET("v1/products/search")
    suspend fun searchProducts(
        @Query("query") query: String,
        @Query("category") category: String?,
        @Query("brand") brand: String?,
        @Query("min_price") minPriceToman: Long?,
        @Query("max_price") maxPriceToman: Long?,
        @Query("attributes") attributesCsv: String?
    ): AuthorizedSearchResponseDto
}
