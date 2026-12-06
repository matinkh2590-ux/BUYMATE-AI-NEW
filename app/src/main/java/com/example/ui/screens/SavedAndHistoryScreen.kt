package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.PriceAlertEntity
import com.example.data.local.SearchHistoryEntity
import com.example.data.model.ProductListing
import com.example.data.search.TorobUrlValidator
import com.example.ui.components.openValidatedExternalUrl
import com.example.util.PersianFormatters

@Composable
fun SavedAndHistoryScreen(
    favorites: List<ProductListing>,
    compareIds: Set<String>,
    searchHistory: List<SearchHistoryEntity>,
    priceAlerts: List<PriceAlertEntity>,
    authorizedGatewayUrl: String,
    onRemoveFavorite: (String) -> Unit,
    onToggleCompare: (ProductListing) -> Unit,
    onRepeatHistory: (SearchHistoryEntity) -> Unit,
    onDeleteHistoryItem: (Long) -> Unit,
    onClearAllHistory: () -> Unit,
    onDeletePriceAlert: (Long) -> Unit,
    onSaveGatewayUrl: (String) -> Boolean,
    onOpenAboutUs: () -> Unit,
    onOpenTorobUrl: ((String, String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("علاقه‌مندی‌ها", "تاریخچه", "هشدار قیمت", "تنظیمات")

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("saved_tab_$index")
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
        ) {
            when (selectedTab) {
                0 -> FavoritesTab(
                    favorites = favorites,
                    compareIds = compareIds,
                    onRemoveFavorite = onRemoveFavorite,
                    onToggleCompare = onToggleCompare,
                    onOpenTorobUrl = onOpenTorobUrl
                )

                1 -> HistoryTab(
                    searchHistory = searchHistory,
                    onRepeatHistory = onRepeatHistory,
                    onDeleteHistoryItem = onDeleteHistoryItem,
                    onClearAllHistory = onClearAllHistory
                )

                2 -> PriceAlertsTab(
                    priceAlerts = priceAlerts,
                    onDeletePriceAlert = onDeletePriceAlert
                )

                else -> GatewaySettingsTab(
                    currentUrl = authorizedGatewayUrl,
                    onSaveGatewayUrl = onSaveGatewayUrl,
                    onOpenAboutUs = onOpenAboutUs
                )
            }
        }
    }
}

@Composable
private fun FavoritesTab(
    favorites: List<ProductListing>,
    compareIds: Set<String>,
    onRemoveFavorite: (String) -> Unit,
    onToggleCompare: (ProductListing) -> Unit,
    onOpenTorobUrl: ((String, String) -> Unit)? = null
) {
    val context = LocalContext.current
    if (favorites.isEmpty()) {
        EmptyStateCard(
            icon = Icons.Filled.Favorite,
            title = "لیست علاقه‌مندی‌ها خالی است",
            subtitle = "هر محصول واقعی را که ذخیره کنید، پس از بستن و باز کردن برنامه نیز در این بخش باقی می‌ماند."
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(favorites, key = { it.id }) { product ->
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("favorite_item_${product.id}")
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = product.title,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(
                            onClick = { onRemoveFavorite(product.id) },
                            modifier = Modifier.testTag("remove_favorite_${product.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "حذف از علاقه‌مندی‌ها",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    Text(
                        text = "${PersianFormatters.formatToman(product.currentPriceToman)} • ${product.sellerName ?: "فروشنده نامشخص"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onToggleCompare(product) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (compareIds.contains(product.id)) "حذف مقایسه" else "افزودن به مقایسه")
                        }
                        val targetUrl = TorobUrlValidator.resolveProductOrSearchUrl(
                            productUrl = product.productUrl,
                            fallbackSearchUrl = TorobUrlValidator.buildTorobWebSearchUrl(product.title)
                        )
                        Button(
                            onClick = {
                                if (onOpenTorobUrl != null) {
                                    onOpenTorobUrl(targetUrl, product.title)
                                } else {
                                    openValidatedExternalUrl(context, targetUrl)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("مشاهده در ترب")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryTab(
    searchHistory: List<SearchHistoryEntity>,
    onRepeatHistory: (SearchHistoryEntity) -> Unit,
    onDeleteHistoryItem: (Long) -> Unit,
    onClearAllHistory: () -> Unit
) {
    if (searchHistory.isEmpty()) {
        EmptyStateCard(
            icon = Icons.Filled.History,
            title = "تاریخچه جست‌وجو خالی است",
            subtitle = "جست‌وجوهای قبلی شما به‌صورت خودکار و ماندگار روی دستگاه ذخیره می‌شوند."
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onClearAllHistory,
                    modifier = Modifier.testTag("clear_all_history_button")
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("پاک کردن کل تاریخچه")
                }
            }
        }

        items(searchHistory, key = { it.id }) { entry ->
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_item_${entry.id}")
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = entry.originalQuery,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { onDeleteHistoryItem(entry.id) },
                            modifier = Modifier.testTag("delete_history_${entry.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "حذف این جست‌وجو",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = "${entry.budgetLabelFa} • ${PersianFormatters.formatNumber(entry.resultCount)} نتیجه",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onRepeatHistory(entry) },
                        modifier = Modifier.testTag("repeat_history_${entry.id}")
                    ) {
                        Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تکرار جست‌وجو")
                    }
                }
            }
        }
    }
}

@Composable
private fun PriceAlertsTab(
    priceAlerts: List<PriceAlertEntity>,
    onDeletePriceAlert: (Long) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "محدودیت پایش خودکار قیمت: ترب API عمومی برای رصد لحظه‌ای قیمت در پس‌زمینه ندارد؛ بنابراین هشدارهای قیمت شما به‌صورت محلی ذخیره می‌شوند و هیچ اعلان جعلی کاهش قیمت ارسال نخواهد شد.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        if (priceAlerts.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.NotificationsActive,
                    title = "هشدار قیمتی ثبت نشده است",
                    subtitle = "از روی کارت هر محصول می‌توانید قیمت هدف خود را ثبت کنید."
                )
            }
        } else {
            items(priceAlerts, key = { it.id }) { alert ->
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = alert.productTitle,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "قیمت هدف: ${PersianFormatters.formatToman(alert.targetPriceToman)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            alert.lastKnownPriceToman?.let { last ->
                                Text(
                                    text = "آخرین قیمت ثبت‌شده: ${PersianFormatters.formatToman(last)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = { onDeletePriceAlert(alert.id) }) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "حذف هشدار قیمت",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GatewaySettingsTab(
    currentUrl: String,
    onSaveGatewayUrl: (String) -> Boolean,
    onOpenAboutUs: () -> Unit
) {
    var inputUrl by remember(currentUrl) { mutableStateOf(currentUrl) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAboutUs)
                    .testTag("settings_about_us_item")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = "درباره ما",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "درباره ما",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "معرفی BuyMate AI، توسعه‌دهنده و نسخه برنامه",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "پیکربندی درگاه مجاز همکار ترب",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    Text(
                        text = "اپلیکیشن به صورت پیش‌فرض برای رعایت قوانین ترب از اندپوینت‌های خصوصی یا اسکرپینگ استفاده نمی‌کند. در صورتی که قرارداد رسمی یا درگاه مجاز HTTPS (سازگار با قرارداد v1/products/search) دارید، آدرس پایه آن را وارد کنید:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = inputUrl,
                        onValueChange = {
                            inputUrl = it
                            feedbackMessage = null
                        },
                        label = { Text("آدرس درگاه مجاز (HTTPS)") },
                        placeholder = { Text("https://partner-gateway.example.com/") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gateway_url_input")
                    )

                    feedbackMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val ok = onSaveGatewayUrl(inputUrl)
                                feedbackMessage = if (ok) {
                                    "تنظیمات با موفقیت ذخیره شد."
                                } else {
                                    "آدرس نامعتبر است؛ فقط نشانی امن HTTPS عمومی مجاز است."
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("ذخیره تنظیمات")
                        }
                        if (inputUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    inputUrl = ""
                                    onSaveGatewayUrl("")
                                    feedbackMessage = "درگاه سفارشی پاک شد."
                                }
                            ) {
                                Text("حذف")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
