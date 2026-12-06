package com.example.data.search

import android.util.Log
import com.example.BuildConfig
import com.example.data.model.ParsedShoppingIntent
import com.example.data.model.ProductAvailability
import com.example.data.model.ProductListing
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ProductSearchQuery(
    val intent: ParsedShoppingIntent,
    val effectiveQuery: String,
    val minPriceToman: Long?,
    val maxPriceToman: Long?,
    val extraSpecs: List<String>
)

sealed interface ProductSearchResult {
    data class Success(
        val products: List<ProductListing>,
        val sourceLabelFa: String,
        val torobWebUrl: String
    ) : ProductSearchResult

    data class Unavailable(
        val userMessageFa: String,
        val technicalReasonFa: String,
        val torobWebUrl: String,
        val isAuthorizationBlocked: Boolean
    ) : ProductSearchResult
}

interface ProductSearchRepository {
    suspend fun searchProducts(
        query: ProductSearchQuery,
        authorizedGatewayBaseUrl: String?
    ): ProductSearchResult
}

class TorobProductSearchRepository(
    private val apiFactory: (String) -> AuthorizedTorobSearchApi = { baseUrl ->
        createRetrofitApi(baseUrl)
    }
) : ProductSearchRepository {

    companion object {
        private const val TAG = "TorobSearchRepo"
        const val DEFAULT_UNAVAILABLE_MESSAGE_FA =
            "در حال حاضر امکان دریافت اطلاعات از ترب وجود ندارد. لطفاً بعداً دوباره تلاش کنید."
        const val AUTHORIZATION_BLOCKER_EXPLANATION_FA =
            "ترب (torob.com) یک API عمومی و مجاز برای جست‌وجوی محصولات توسط اپلیکیشن‌های شخص ثالث ارائه نمی‌دهد و مستندات رسمی آن (Torob-Sync) صرفاً برای همگام‌سازی موجودی فروشگاه‌های همکار است. مطابق قوانین ارائه‌دهنده و اصول امنیتی، از فراخوانی اندپوینت‌های خصوصی یا اسکرپینگ خودداری شده و هیچ محصول جعلی نمایش داده نمی‌شود. می‌توانید با دکمه زیر جست‌وجو را مستقیماً در وب‌سایت ترب باز کنید یا در تنظیمات، آدرس درگاه مجاز همکار (HTTPS) را وارد نمایید."

        private fun createRetrofitApi(baseUrl: String): AuthorizedTorobSearchApi {
            val logging = HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BASIC
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            }
            val okHttp = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .addInterceptor(logging)
                .build()

            val moshi = Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()

            return Retrofit.Builder()
                .baseUrl(TorobUrlValidator.ensureTrailingSlash(baseUrl))
                .client(okHttp)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(AuthorizedTorobSearchApi::class.java)
        }
    }

    override suspend fun searchProducts(
        query: ProductSearchQuery,
        authorizedGatewayBaseUrl: String?
    ): ProductSearchResult {
        val torobWebUrl = TorobUrlValidator.buildTorobWebSearchUrl(query.effectiveQuery)
        val gateway = authorizedGatewayBaseUrl?.trim().orEmpty()

        if (gateway.isEmpty() || !TorobUrlValidator.isValidAuthorizedGatewayUrl(gateway)) {
            return ProductSearchResult.Unavailable(
                userMessageFa = DEFAULT_UNAVAILABLE_MESSAGE_FA,
                technicalReasonFa = AUTHORIZATION_BLOCKER_EXPLANATION_FA,
                torobWebUrl = torobWebUrl,
                isAuthorizationBlocked = true
            )
        }

        return try {
            val api = apiFactory(gateway)
            val combinedAttributes = (query.intent.requiredSpecifications +
                query.intent.otherAttributes +
                query.extraSpecs +
                listOfNotNull(query.intent.color, query.intent.size, query.intent.material))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

            val response = api.searchProducts(
                query = query.effectiveQuery,
                category = query.intent.category,
                brand = query.intent.brand,
                minPriceToman = query.minPriceToman,
                maxPriceToman = query.maxPriceToman,
                attributesCsv = combinedAttributes.takeIf { it.isNotEmpty() }?.joinToString(",")
            )

            val normalized = response.products
                .mapNotNull { dto -> mapAndValidateDto(dto, response.source, response.updatedAt) }
                .distinctBy { listing ->
                    listing.productUrl ?: "${listing.title.lowercase()}|${listing.sellerName.orEmpty().lowercase()}"
                }

            if (normalized.isEmpty()) {
                ProductSearchResult.Unavailable(
                    userMessageFa = "محصول معتبری مطابق با درخواست شما از درگاه مجاز یافت نشد.",
                    technicalReasonFa = "پاسخ دریافتی از درگاه مجاز خالی بود یا لینک‌های معتبری نداشت.",
                    torobWebUrl = torobWebUrl,
                    isAuthorizationBlocked = false
                )
            } else {
                ProductSearchResult.Success(
                    products = normalized,
                    sourceLabelFa = response.source ?: "درگاه مجاز ترب (Torob)",
                    torobWebUrl = torobWebUrl
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            Log.e(TAG, "HTTP error from authorized search gateway: ${e.code()}", e)
            ProductSearchResult.Unavailable(
                userMessageFa = DEFAULT_UNAVAILABLE_MESSAGE_FA,
                technicalReasonFa = "خطای سرور درگاه مجاز (کد ${e.code()}). لطفاً دسترسی و اعتبار اتصال را بررسی کنید.",
                torobWebUrl = torobWebUrl,
                isAuthorizationBlocked = e.code() == 401 || e.code() == 403
            )
        } catch (e: IOException) {
            Log.e(TAG, "Network error while querying authorized search gateway", e)
            ProductSearchResult.Unavailable(
                userMessageFa = DEFAULT_UNAVAILABLE_MESSAGE_FA,
                technicalReasonFa = "خطای شبکه یا عدم پاسخ‌گویی درگاه مجاز در زمان مقرر.",
                torobWebUrl = torobWebUrl,
                isAuthorizationBlocked = false
            )
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error during product search", e)
            ProductSearchResult.Unavailable(
                userMessageFa = DEFAULT_UNAVAILABLE_MESSAGE_FA,
                technicalReasonFa = e.localizedMessage ?: "خطای غیرمنتظره در پردازش نتایج جست‌وجو.",
                torobWebUrl = torobWebUrl,
                isAuthorizationBlocked = false
            )
        }
    }

    private fun mapAndValidateDto(
        dto: AuthorizedProductDto,
        defaultSource: String?,
        defaultUpdatedAt: String?
    ): ProductListing? {
        val cleanTitle = dto.title.trim()
        if (cleanTitle.isEmpty()) return null

        val validatedProductUrl = dto.productUrl?.takeIf { TorobUrlValidator.isSafeExternalProductUrl(it) }
        val validatedImageUrl = dto.imageUrl?.takeIf { TorobUrlValidator.isSafeExternalProductUrl(it) }
        val validCurrentPrice = dto.currentPriceToman?.takeIf { it > 0L }
        val validPreviousPrice = dto.previousPriceToman?.takeIf { it > 0L }
        val computedDiscount = dto.discountPercent?.takeIf { it in 1..99 } ?: run {
            if (validCurrentPrice != null && validPreviousPrice != null && validPreviousPrice > validCurrentPrice) {
                (((validPreviousPrice - validCurrentPrice) * 100.0) / validPreviousPrice).toInt()
                    .takeIf { it in 1..99 }
            } else {
                null
            }
        }
        val availability = when (dto.availability?.trim()?.lowercase()) {
            "available", "in_stock", "true" -> ProductAvailability.AVAILABLE
            "out_of_stock", "unavailable", "false" -> ProductAvailability.OUT_OF_STOCK
            else -> ProductAvailability.UNKNOWN
        }

        return ProductListing(
            id = dto.id.trim().ifEmpty { cleanTitle.hashCode().toString() },
            title = cleanTitle,
            brand = dto.brand?.trim()?.takeIf { it.isNotEmpty() },
            currentPriceToman = validCurrentPrice,
            previousPriceToman = validPreviousPrice,
            discountPercent = computedDiscount,
            shippingCostToman = dto.shippingCostToman?.takeIf { it >= 0L },
            sellerName = dto.sellerName?.trim()?.takeIf { it.isNotEmpty() },
            rating = dto.rating?.takeIf { it in 0.0..5.0 },
            reviewCount = dto.reviewCount?.takeIf { it >= 0 },
            salesCount = dto.salesCount?.takeIf { it >= 0 },
            specifications = dto.specifications
                ?.filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }
                ?: emptyMap(),
            availability = availability,
            productUrl = validatedProductUrl,
            imageUrl = validatedImageUrl,
            dataSource = dto.dataSource?.trim()?.takeIf { it.isNotEmpty() } ?: defaultSource ?: "ترب (Torob)",
            lastUpdatedIso = dto.lastUpdated?.trim()?.takeIf { it.isNotEmpty() } ?: defaultUpdatedAt
        )
    }
}
