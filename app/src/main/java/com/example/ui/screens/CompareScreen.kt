package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ProductListing
import com.example.data.model.ShoppingPriority
import com.example.ui.ComparisonAiUiState
import com.example.ui.theme.BrandTealDeep
import com.example.util.PersianFormatters

@Composable
fun CompareScreen(
    compareProducts: List<ProductListing>,
    selectedPriority: ShoppingPriority,
    comparisonAiState: ComparisonAiUiState,
    onRemoveFromCompare: (ProductListing) -> Unit,
    onClearCompare: () -> Unit,
    onGenerateSummary: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        if (compareProducts.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Filled.CompareArrows,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "هنوز محصولی برای مقایسه انتخاب نشده است",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "از بخش نتایج جست‌وجو یا علاقه‌مندی‌ها، حداقل دو محصول واقعی را برای مقایسه انتخاب کنید.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return
        }

        val allSpecKeys = compareProducts
            .flatMap { it.specifications.keys }
            .distinct()

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .testTag("compare_lazy_column"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "مقایسه ${PersianFormatters.formatNumber(compareProducts.size)} محصول",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    TextButton(onClick = onClearCompare) {
                        Text("پاک کردن لیست")
                    }
                }
            }

            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(14.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(modifier = Modifier.width(120.dp)) {
                                Text("ویژگی", style = MaterialTheme.typography.titleSmall)
                            }
                            compareProducts.forEach { product ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    modifier = Modifier.width(170.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = product.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { onRemoveFromCompare(product) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "حذف از مقایسه",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        ComparisonRow(
                            label = "قیمت فعلی",
                            values = compareProducts.map { PersianFormatters.formatToman(it.currentPriceToman) },
                            highlightDifferences = true
                        )
                        ComparisonRow(
                            label = "برند",
                            values = compareProducts.map { it.brand ?: "تایید نشده" },
                            highlightDifferences = true
                        )
                        ComparisonRow(
                            label = "فروشنده",
                            values = compareProducts.map { it.sellerName ?: "نامشخص" },
                            highlightDifferences = true
                        )
                        ComparisonRow(
                            label = "امتیاز",
                            values = compareProducts.map { PersianFormatters.formatRating(it.rating) },
                            highlightDifferences = true
                        )
                        ComparisonRow(
                            label = "موجودی",
                            values = compareProducts.map { it.availability.labelFa },
                            highlightDifferences = true
                        )

                        allSpecKeys.forEach { specKey ->
                            ComparisonRow(
                                label = specKey,
                                values = compareProducts.map { it.specifications[specKey] ?: "ثبت نشده" },
                                highlightDifferences = true
                            )
                        }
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
                        Text(
                            text = "جمع‌بندی مقایسه با هوش مصنوعی (${selectedPriority.titleFa})",
                            style = MaterialTheme.typography.titleMedium
                        )

                        Button(
                            onClick = onGenerateSummary,
                            enabled = compareProducts.size >= 2 &&
                                comparisonAiState !is ComparisonAiUiState.Loading,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("generate_comparison_summary_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (compareProducts.size < 2) "حداقل ۲ محصول برای مقایسه انتخاب کنید"
                                else "تحلیل تفاوت‌ها با Gemini"
                            )
                        }

                        when (comparisonAiState) {
                            ComparisonAiUiState.Idle -> Unit
                            ComparisonAiUiState.Loading -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                                    Text("در حال بررسی تفاوت‌های واقعی محصولات...")
                                }
                            }
                            is ComparisonAiUiState.Streaming -> {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = comparisonAiState.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = BrandTealDeep,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                            is ComparisonAiUiState.Success -> {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("comparison_summary_text")
                                ) {
                                    Text(
                                        text = comparisonAiState.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = BrandTealDeep,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                            is ComparisonAiUiState.Error -> {
                                Text(
                                    text = comparisonAiState.messageFa,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonRow(
    label: String,
    values: List<String>,
    highlightDifferences: Boolean
) {
    val hasDifference = highlightDifferences && values.distinct().size > 1
    Row(
        modifier = Modifier.padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.width(120.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        values.forEach { value ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (hasDifference) {
                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                },
                modifier = Modifier.width(170.dp)
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (hasDifference) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
    }
}
