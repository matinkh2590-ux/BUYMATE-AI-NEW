package com.example.data.search

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.ParsedShoppingIntent
import com.example.data.model.ProductAvailability
import com.example.data.model.ProductListing
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

data class ProductSearchQuery(
    val intent: ParsedShoppingIntent,
    val effectiveQuery: String,
    val minPriceToman: Long?,
    val maxPriceToman: Long?,
    val extraSpecs: List<String>
)

enum class SearchUnavailableReason {
    DIRECT_WEB_REQUIRED,
    OFFLINE,
    TEMPORARILY_UNAVAILABLE,
    NO_MATCHING_PRODUCTS,
    PARSE_ERROR,
    AUTHORIZATION_FAILED
}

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
        val isAuthorizationBlocked: Boolean,
        val reason: SearchUnavailableReason = if (isAuthorizationBlocked) {
            SearchUnavailableReason.DIRECT_WEB_REQUIRED
        } else {
            SearchUnavailableReason.TEMPORARILY_UNAVAILABLE
        }
    ) : ProductSearchResult
}

interface NetworkConnectivityChecker {
    fun isNetworkAvailable(): Boolean
}

class AndroidNetworkConnectivityChecker(context: Context) : NetworkConnectivityChecker {
    private val appContext = context.applicationContext

    override fun isNetworkAvailable(): Boolean {
        return runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }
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
    },
    private val connectivityChecker: NetworkConnectivityChecker = object : NetworkConnectivityChecker {
        override fun isNetworkAvailable(): Boolean = true
    },
    private val defaultGatewayBaseUrl: String = BuildConfig.TOROB_AUTHORIZED_API_URL,
    private val retryDelaysMs: List<Long> = listOf(600L, 1_500L)
) : ProductSearchRepository {

    companion object {
        private const val TAG = "TorobSearchRepo"
        private val RETRYABLE_HTTP_CODES = setOf(408, 429, 500, 502, 503, 504)

        private fun logInfo(msg: String) {
            runCatching { Log.i(TAG, msg) }
        }

        private fun logWarn(msg: String, tr: Throwable? = null) {
            runCatching {
                if (tr != null) Log.w(TAG, msg, tr) else Log.w(TAG, msg)
            }
        }

        private fun logError(msg: String, tr: Throwable? = null) {
            runCatching {
                if (tr != null) Log.e(TAG, msg, tr) else Log.e(TAG, msg)
            }
        }

        const val DEFAULT_UNAVAILABLE_MESSAGE_FA =
            "ترب (torob.com) API عمومی جست‌وجو ارائه نمی‌دهد؛ برای دیدن نتایج واقعی می‌توانید مستقیماً صفحه جست‌وجوی ترب را باز کنید."
        const val OFFLINE_MESSAGE_FA =
            "اتصال اینترنت در دسترس نیست. لطفاً اتصال وای‌فای یا اینترنت همراه خود را بررسی کرده و دوباره تلاش کنید."
        const val TEMPORARILY_UNAVAILABLE_MESSAGE_FA =
            "سرویس جست‌وجوی ترب یا درگاه همکار موقتاً در دسترس نیست یا با تاخیر پاسخ می‌دهد. لطفاً چند لحظه دیگر دوباره تلاش کنید."
        const val NO_RESULTS_MESSAGE_FA =
            "محصول معتبری مطابق با جست‌وجوی شما یافت نشد. می‌توانید عبارت جست‌وجو یا محدوده بودجه را تغییر دهید."
        const val PARSE_ERROR_MESSAGE_FA =
            "نتایج دریافتی از سرویس جست‌وجو ساختار معتبری نداشت و قابل پردازش نبود."
        const val AUTHORIZATION_BLOCKER_EXPLANATION_FA =
            "بررسی فنی نشان داد ترب (torob.com) یک API عمومی مجاز برای جست‌وجوی اپلیکیشن‌های شخص ثالث ندارد (مستندات رسمی Torob-Sync فقط برای همگام‌سازی موجودی فروشگاه‌های همکار است)، مسیر /search/ در robots.txt محدود شده و درخواست‌های خودکار HTTP به صفحه جست‌وجو با کد 490 (محافظ ضدربات trb_clearance) مسدود می‌شوند. برای رعایت قوانین ترب و جلوگیری از نمایش داده‌های جعلی، از اسکرپینگ خودداری شده و می‌توانید مستقیماً نتایج واقعی ترب را در مرورگر داخلی برنامه مشاهده کنید یا در تنظیمات، آدرس درگاه مجاز همکار (HTTPS) را وارد نمایید."

        private fun createRetrofitApi(baseUrl: String): AuthorizedTorobSearchApi {
            val logging = HttpLoggingInterceptor { message ->
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, message)
                }
            }.apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BASIC
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
                redactHeader("Authorization")
                redactHeader("Cookie")
                redactHeader("X-Api-Key")
            }

            val okHttp = OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .callTimeout(45, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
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
        val userGateway = authorizedGatewayBaseUrl?.trim().orEmpty()
        val envGateway = defaultGatewayBaseUrl.trim()
        val effectiveGateway = userGateway.ifEmpty { envGateway }

        if (effectiveGateway.isEmpty()) {
            logInfo("No authorized Torob partner gateway configured; directing user to verified Torob web search.")
            return ProductSearchResult.Unavailable(
                userMessageFa = DEFAULT_UNAVAILABLE_MESSAGE_FA,
                technicalReasonFa = AUTHORIZATION_BLOCKER_EXPLANATION_FA,
                torobWebUrl = torobWebUrl,
                isAuthorizationBlocked = true,
                reason = SearchUnavailableReason.DIRECT_WEB_REQUIRED
            )
        }

        if (!TorobUrlValidator.isValidAuthorizedGatewayUrl(effectiveGateway)) {
            logWarn("Rejected invalid gateway URL: ${TorobUrlValidator.redactUrlForLogging(effectiveGateway)}")
            return ProductSearchResult.Unavailable(
                userMessageFa = "آدرس درگاه جست‌وجوی تنظیم‌شده معتبر نیست؛ فقط نشانی امن HTTPS عمومی مجاز است.",
                technicalReasonFa = "نشانی درگاه باید با https:// آغاز شود و به میزبان محلی یا خصوصی اشاره نکند.",
                torobWebUrl = torobWebUrl,
                isAuthorizationBlocked = true,
                reason = SearchUnavailableReason.AUTHORIZATION_FAILED
            )
        }

        if (!connectivityChecker.isNetworkAvailable()) {
            logWarn("Network unavailable before querying ${TorobUrlValidator.redactUrlForLogging(effectiveGateway)}")
            return ProductSearchResult.Unavailable(
                userMessageFa = OFFLINE_MESSAGE_FA,
                technicalReasonFa = "دستگاه به اینترنت متصل نیست (ConnectivityManager).",
                torobWebUrl = torobWebUrl,
                isAuthorizationBlocked = false,
                reason = SearchUnavailableReason.OFFLINE
            )
        }

        val api = apiFactory(effectiveGateway)
        val combinedAttributes = (query.intent.requiredSpecifications +
            query.intent.otherAttributes +
            query.extraSpecs +
            listOfNotNull(query.intent.color, query.intent.size, query.intent.material))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        return executeWithRetry(
            torobWebUrl = torobWebUrl,
            gatewayForLog = TorobUrlValidator.redactUrlForLogging(effectiveGateway)
        ) {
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
                    TorobUrlValidator.canonicalizeForDedup(listing.productUrl)
                        ?: "${listing.title.lowercase()}|${listing.sellerName.orEmpty().lowercase()}|${listing.currentPriceToman ?: -1L}"
                }

            if (normalized.isEmpty()) {
                ProductSearchResult.Unavailable(
                    userMessageFa = NO_RESULTS_MESSAGE_FA,
                    technicalReasonFa = "پاسخ دریافتی از درگاه مجاز فاقد کالای معتبر یا دارای فیلدهای ناقص بود.",
                    torobWebUrl = torobWebUrl,
                    isAuthorizationBlocked = false,
                    reason = SearchUnavailableReason.NO_MATCHING_PRODUCTS
                )
            } else {
                ProductSearchResult.Success(
                    products = normalized,
                    sourceLabelFa = response.source?.trim()?.takeIf { it.isNotEmpty() } ?: "درگاه مجاز ترب (Torob)",
                    torobWebUrl = torobWebUrl
                )
            }
        }
    }

    private suspend fun executeWithRetry(
        torobWebUrl: String,
        gatewayForLog: String,
        block: suspend () -> ProductSearchResult
    ): ProductSearchResult {
        val totalAttempts = retryDelaysMs.size + 1
        var lastFailure: ProductSearchResult.Unavailable? = null

        for (attempt in 0 until totalAttempts) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: JsonDataException) {
                logError("JSON schema mismatch from $gatewayForLog", e)
                return ProductSearchResult.Unavailable(
                    userMessageFa = PARSE_ERROR_MESSAGE_FA,
                    technicalReasonFa = "ساختار JSON پاسخ با قالب مورد انتظار همخوانی ندارد.",
                    torobWebUrl = torobWebUrl,
                    isAuthorizationBlocked = false,
                    reason = SearchUnavailableReason.PARSE_ERROR
                )
            } catch (e: JsonEncodingException) {
                logError("Malformed JSON from $gatewayForLog", e)
                return ProductSearchResult.Unavailable(
                    userMessageFa = PARSE_ERROR_MESSAGE_FA,
                    technicalReasonFa = "پاسخ دریافت‌شده از سرور JSON معتبر نبود.",
                    torobWebUrl = torobWebUrl,
                    isAuthorizationBlocked = false,
                    reason = SearchUnavailableReason.PARSE_ERROR
                )
            } catch (e: HttpException) {
                val code = e.code()
                logWarn("HTTP $code from $gatewayForLog on attempt ${attempt + 1}/$totalAttempts")
                val failure = mapHttpException(code, torobWebUrl)
                if (code !in RETRYABLE_HTTP_CODES || attempt == totalAttempts - 1) {
                    return failure
                }
                lastFailure = failure
            } catch (e: SSLException) {
                logError("SSL handshake/verification error talking to $gatewayForLog", e)
                return ProductSearchResult.Unavailable(
                    userMessageFa = "خطا در برقراری اتصال امن (SSL/HTTPS). لطفاً تنظیمات شبکه و تاریخ دستگاه را بررسی کنید.",
                    technicalReasonFa = "خطای امنیتی TLS/SSL هنگام ارتباط با سرور.",
                    torobWebUrl = torobWebUrl,
                    isAuthorizationBlocked = false,
                    reason = SearchUnavailableReason.TEMPORARILY_UNAVAILABLE
                )
            } catch (e: UnknownHostException) {
                logWarn("DNS resolution failed for $gatewayForLog on attempt ${attempt + 1}/$totalAttempts")
                val failure = ProductSearchResult.Unavailable(
                    userMessageFa = OFFLINE_MESSAGE_FA,
                    technicalReasonFa = "نام دامنه سرور قابل شناسایی نبود (خطای DNS یا نبود اینترنت).",
                    torobWebUrl = torobWebUrl,
                    isAuthorizationBlocked = false,
                    reason = SearchUnavailableReason.OFFLINE
                )
                if (attempt == totalAttempts - 1) return failure
                lastFailure = failure
            } catch (e: ConnectException) {
                logWarn("Connection refused/unreachable for $gatewayForLog on attempt ${attempt + 1}/$totalAttempts")
                val failure = ProductSearchResult.Unavailable(
                    userMessageFa = TEMPORARILY_UNAVAILABLE_MESSAGE_FA,
                    technicalReasonFa = "اتصال به سرور برقرار نشد.",
                    torobWebUrl = torobWebUrl,
                    isAuthorizationBlocked = false,
                    reason = SearchUnavailableReason.TEMPORARILY_UNAVAILABLE
                )
                if (attempt == totalAttempts - 1) return failure
                lastFailure = failure
            } catch (e: SocketTimeoutException) {
                logWarn("Timeout talking to $gatewayForLog on attempt ${attempt + 1}/$totalAttempts")
                val failure = ProductSearchResult.Unavailable(
                    userMessageFa = TEMPORARILY_UNAVAILABLE_MESSAGE_FA,
                    technicalReasonFa = "زمان انتظار پاسخ از سرور به پایان رسید (Timeout).",
                    torobWebUrl = torobWebUrl,
                    isAuthorizationBlocked = false,
                    reason = SearchUnavailableReason.TEMPORARILY_UNAVAILABLE
                )
                if (attempt == totalAttempts - 1) return failure
                lastFailure = failure
            } catch (e: IOException) {
                logWarn("IO error talking to $gatewayForLog on attempt ${attempt + 1}/$totalAttempts", e)
                val failure = ProductSearchResult.Unavailable(
                    userMessageFa = TEMPORARILY_UNAVAILABLE_MESSAGE_FA,
                    technicalReasonFa = "خطای شبکه هنگام دریافت نتایج جست‌وجو.",
                    torobWebUrl = torobWebUrl,
                    isAuthorizationBlocked = false,
                    reason = SearchUnavailableReason.TEMPORARILY_UNAVAILABLE
                )
                if (attempt == totalAttempts - 1) return failure
                lastFailure = failure
            } catch (e: Exception) {
                logError("Unexpected error during product search against $gatewayForLog", e)
                return ProductSearchResult.Unavailable(
                    userMessageFa = PARSE_ERROR_MESSAGE_FA,
                    technicalReasonFa = "خطای غیرمنتظره در پردازش نتایج جست‌وجو.",
                    torobWebUrl = torobWebUrl,
                    isAuthorizationBlocked = false,
                    reason = SearchUnavailableReason.PARSE_ERROR
                )
            }

            if (attempt < retryDelaysMs.size) {
                delay(retryDelaysMs[attempt])
            }
        }

        return lastFailure ?: ProductSearchResult.Unavailable(
            userMessageFa = TEMPORARILY_UNAVAILABLE_MESSAGE_FA,
            technicalReasonFa = "تلاش‌های مجدد برای دریافت اطلاعات ناموفق بود.",
            torobWebUrl = torobWebUrl,
            isAuthorizationBlocked = false,
            reason = SearchUnavailableReason.TEMPORARILY_UNAVAILABLE
        )
    }

    private fun mapHttpException(code: Int, torobWebUrl: String): ProductSearchResult.Unavailable {
        return when (code) {
            401, 403 -> ProductSearchResult.Unavailable(
                userMessageFa = "دسترسی به سرویس جست‌وجو مجاز نیست. لطفاً اعتبار درگاه همکار را بررسی کنید.",
                technicalReasonFa = "سرور کد عدم دسترسی ($code) برگرداند.",
                torobWebUrl = torobWebUrl,
                isAuthorizationBlocked = true,
                reason = SearchUnavailableReason.AUTHORIZATION_FAILED
            )
            404 -> ProductSearchResult.Unavailable(
                userMessageFa = "سرویس جست‌وجو در نشانی تنظیم‌شده یافت نشد (کد ۴۰۴).",
                technicalReasonFa = "مسیر v1/products/search روی درگاه تنظیم‌شده پیدا نشد.",
                torobWebUrl = torobWebUrl,
                isAuthorizationBlocked = false,
                reason = SearchUnavailableReason.TEMPORARILY_UNAVAILABLE
            )
            429, 500, 502, 503, 504 -> ProductSearchResult.Unavailable(
                userMessageFa = TEMPORARILY_UNAVAILABLE_MESSAGE_FA,
                technicalReasonFa = "سرور موقتاً با خطای $code مواجه شد و پس از تلاش مجدد پاسخ نداد.",
                torobWebUrl = torobWebUrl,
                isAuthorizationBlocked = false,
                reason = SearchUnavailableReason.TEMPORARILY_UNAVAILABLE
            )
            else -> ProductSearchResult.Unavailable(
                userMessageFa = "خطا در ارتباط با سرویس جست‌وجو (کد $code).",
                technicalReasonFa = "پاسخ غیرمنتظره HTTP با کد $code دریافت شد.",
                torobWebUrl = torobWebUrl,
                isAuthorizationBlocked = false,
                reason = SearchUnavailableReason.TEMPORARILY_UNAVAILABLE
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
        val validatedImageUrl = dto.imageUrl?.takeIf { TorobUrlValidator.isSafeTorobOrExternalHttpsUrl(it) }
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
            "available", "in_stock", "instock", "true" -> ProductAvailability.AVAILABLE
            "out_of_stock", "unavailable", "outofstock", "false" -> ProductAvailability.OUT_OF_STOCK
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
