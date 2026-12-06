package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.BudgetRange
import com.example.data.model.ProductListing
import com.example.data.model.RecommendationTier
import com.example.data.model.ShoppingPriority
import com.example.data.search.SearchUnavailableReason
import com.example.ui.AiAnalysisUiState
import com.example.ui.AssistantPreferencesState
import com.example.ui.LiveSearchUiState
import com.example.ui.components.RankedProductCard
import com.example.ui.components.openValidatedExternalUrl
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandBlueContainer
import com.example.ui.theme.BrandTealDeep
import com.example.util.PersianFormatters

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssistantSearchScreen(
    aiState: AiAnalysisUiState,
    preferencesState: AssistantPreferencesState,
    searchState: LiveSearchUiState,
    favoriteIds: Set<String>,
    compareIds: Set<String>,
    onRetryAi: () -> Unit,
    onQueryChange: (String) -> Unit,
    onCategoryChange: (String) -> Unit,
    onBrandChange: (String) -> Unit,
    onColorChange: (String) -> Unit,
    onSizeChange: (String) -> Unit,
    onMaterialChange: (String) -> Unit,
    onAdditionalSpecsChange: (String) -> Unit,
    onAnswerFollowUp: (String, String) -> Unit,
    onSelectPriority: (ShoppingPriority) -> Unit,
    onSelectBudget: (BudgetRange) -> Unit,
    onCustomMinBudgetChange: (String) -> Unit,
    onCustomMaxBudgetChange: (String) -> Unit,
    onExecuteSearch: () -> Unit,
    onToggleFavorite: (ProductListing) -> Unit,
    onToggleCompare: (ProductListing) -> Unit,
    onSavePriceAlert: (ProductListing, Long) -> Unit,
    onOpenCompareTab: () -> Unit,
    onOpenTorobUrl: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var alertTargetProduct by remember { mutableStateOf<ProductListing?>(null) }
    var alertPriceInput by remember { mutableStateOf("") }
    var showTechnicalBlockerDetails by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .testTag("assistant_lazy_column"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                AiInterpretationSection(
                    aiState = aiState,
                    preferencesState = preferencesState,
                    onRetryAi = onRetryAi,
                    onQueryChange = onQueryChange,
                    onCategoryChange = onCategoryChange,
                    onBrandChange = onBrandChange,
                    onColorChange = onColorChange,
                    onSizeChange = onSizeChange,
                    onMaterialChange = onMaterialChange,
                    onAdditionalSpecsChange = onAdditionalSpecsChange,
                    onAnswerFollowUp = onAnswerFollowUp
                )
            }

            item {
                PriorityAndBudgetSection(
                    preferencesState = preferencesState,
                    onSelectPriority = onSelectPriority,
                    onSelectBudget = onSelectBudget,
                    onCustomMinBudgetChange = onCustomMinBudgetChange,
                    onCustomMaxBudgetChange = onCustomMaxBudgetChange
                )
            }

            item {
                Button(
                    onClick = onExecuteSearch,
                    enabled = preferencesState.editableQuery.isNotBlank() &&
                        searchState !is LiveSearchUiState.Searching,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("confirm_and_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "تایید و جست‌وجوی واقعی در ترب",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            when (searchState) {
                LiveSearchUiState.Idle -> Unit

                LiveSearchUiState.Searching -> {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_loading_card")
                        ) {
                            Row(
                                modifier = Modifier.padding(20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Column {
                                    Text(
                                        text = "در حال جست‌وجوی محصولات واقعی در ترب...",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "بررسی اتصال، دریافت نتایج معتبر، اعتبارسنجی لینک و انتخاب ۳ پیشنهاد برتر",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                is LiveSearchUiState.Unavailable -> {
                    item {
                        val isDirectWebMode = searchState.reason == SearchUnavailableReason.DIRECT_WEB_REQUIRED
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(
                                width = 1.2.dp,
                                color = if (isDirectWebMode) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_unavailable_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isDirectWebMode) Icons.Filled.Language else Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (isDirectWebMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        text = if (isDirectWebMode) {
                                            "مشاهده مستقیم نتایج واقعی در ترب"
                                        } else {
                                            "خطا در دریافت نتایج جست‌وجو"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isDirectWebMode) BrandTealDeep else MaterialTheme.colorScheme.error
                                    )
                                }

                                Text(
                                    text = searchState.userMessageFa,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                if (searchState.effectiveQuery.isNotBlank()) {
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "عبارت جست‌وجوی آماده‌شده: «${searchState.effectiveQuery}»",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = BrandTealDeep,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }

                                if (isDirectWebMode) {
                                    Button(
                                        onClick = {
                                            onOpenTorobUrl(
                                                searchState.torobWebUrl,
                                                "نتایج ترب: ${searchState.effectiveQuery}"
                                            )
                                        },
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("open_torob_in_app_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Search,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("باز کردن نتایج واقعی ترب در برنامه")
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onExecuteSearch,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("retry_search_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("تلاش مجدد")
                                    }

                                    OutlinedButton(
                                        onClick = { openValidatedExternalUrl(context, searchState.torobWebUrl) },
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("open_torob_web_search_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("باز کردن در مرورگر")
                                    }
                                }

                                TextButton(
                                    onClick = { showTechnicalBlockerDetails = !showTechnicalBlockerDetails },
                                    modifier = Modifier.testTag("toggle_blocker_details_button")
                                ) {
                                    Text(
                                        if (showTechnicalBlockerDetails) "بستن جزئیات فنی اتصال به ترب"
                                        else "جزئیات فنی محدودیت استخراج خودکار از ترب"
                                    )
                                }

                                AnimatedVisibility(visible = showTechnicalBlockerDetails) {
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = searchState.technicalReasonFa,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                is LiveSearchUiState.Success -> {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${PersianFormatters.formatNumber(searchState.rankedProducts.size)} پیشنهاد منتخب از ${searchState.sourceLabelFa}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = BrandTealDeep
                                    )
                                    if (compareIds.size >= 2) {
                                        TextButton(onClick = onOpenCompareTab) {
                                            Text("مقایسه (${PersianFormatters.formatNumber(compareIds.size)})")
                                        }
                                    }
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ShoppingPriority.entries.forEach { priority ->
                                        FilterChip(
                                            selected = preferencesState.selectedPriority == priority,
                                            onClick = { onSelectPriority(priority) },
                                            label = {
                                                Text(
                                                    text = priority.titleFa,
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            },
                                            modifier = Modifier.testTag("rerank_chip_${priority.name}")
                                        )
                                    }
                                }

                                searchState.priorityNoticeFa?.let { notice ->
                                    Text(
                                        text = notice,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }

                                searchState.fewerThanThreeNoticeFa?.let { fewerNotice ->
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = BrandBlueContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("fewer_than_three_notice")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Info,
                                                contentDescription = null,
                                                tint = BrandBlue,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = fewerNotice,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = BrandBlue
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    items(
                        items = searchState.rankedProducts,
                        key = { it.product.id }
                    ) { ranked ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val tier = ranked.tier ?: when (ranked.rank) {
                                1 -> RecommendationTier.MAIN
                                2 -> RecommendationTier.ALTERNATIVE_1
                                else -> RecommendationTier.ALTERNATIVE_2
                            }
                            RecommendationSectionHeader(tier = tier)
                            RankedProductCard(
                                rankedProduct = ranked.copy(tier = tier),
                                isFavorite = favoriteIds.contains(ranked.product.id),
                                isSelectedForCompare = compareIds.contains(ranked.product.id),
                                onToggleFavorite = { onToggleFavorite(ranked.product) },
                                onToggleCompare = { onToggleCompare(ranked.product) },
                                onSetPriceAlert = {
                                    alertTargetProduct = ranked.product
                                    alertPriceInput = ranked.product.currentPriceToman?.toString().orEmpty()
                                },
                                fallbackSearchUrl = searchState.torobWebUrl,
                                onOpenTorobUrl = onOpenTorobUrl
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    alertTargetProduct?.let { product ->
        AlertDialog(
            onDismissRequest = { alertTargetProduct = null },
            title = { Text("تنظیم هشدار قیمت") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = product.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    OutlinedTextField(
                        value = alertPriceInput,
                        onValueChange = { alertPriceInput = it.filter(Char::isDigit) },
                        label = { Text("قیمت هدف (تومان)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "توجه: بدون سرویس اعلان لحظه‌ای مجاز از سمت فروشگاه، هشدار قیمت به‌صورت محلی ذخیره می‌شود و اعلان جعلی کاهش قیمت ارسال نخواهد شد.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = alertPriceInput.toLongOrNull()
                        if (target != null && target > 0L) {
                            onSavePriceAlert(product, target)
                        }
                        alertTargetProduct = null
                    }
                ) {
                    Text("ذخیره هشدار")
                }
            },
            dismissButton = {
                TextButton(onClick = { alertTargetProduct = null }) {
                    Text("انصراف")
                }
            }
        )
    }
}

@Composable
private fun RecommendationSectionHeader(tier: RecommendationTier) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .testTag("tier_section_${tier.name}"),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = tier.titleFa,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (tier == RecommendationTier.MAIN) {
                BrandTealDeep
            } else {
                MaterialTheme.colorScheme.onBackground
            }
        )
        Text(
            text = tier.subtitleFa,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiInterpretationSection(
    aiState: AiAnalysisUiState,
    preferencesState: AssistantPreferencesState,
    onRetryAi: () -> Unit,
    onQueryChange: (String) -> Unit,
    onCategoryChange: (String) -> Unit,
    onBrandChange: (String) -> Unit,
    onColorChange: (String) -> Unit,
    onSizeChange: (String) -> Unit,
    onMaterialChange: (String) -> Unit,
    onAdditionalSpecsChange: (String) -> Unit,
    onAnswerFollowUp: (String, String) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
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
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "درک هوشمند درخواست با Gemini",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            when (aiState) {
                AiAnalysisUiState.Idle -> {
                    Text(
                        text = "عبارت خرید خود را وارد یا ویرایش کنید تا جست‌وجو آماده شود.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AiAnalysisUiState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.testTag("ai_loading_indicator")
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp))
                        Text(
                            text = "در حال تحلیل درخواست و استخراج ویژگی‌های محصول...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                is AiAnalysisUiState.Error -> {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = aiState.messageFa,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            TextButton(onClick = onRetryAi) {
                                Text("تلاش مجدد تحلیل هوش مصنوعی")
                            }
                        }
                    }
                }

                is AiAnalysisUiState.Ready -> {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = BrandTealDeep,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = aiState.intent.assistantSummaryFa,
                                style = MaterialTheme.typography.bodySmall,
                                color = BrandTealDeep
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = preferencesState.editableQuery,
                onValueChange = onQueryChange,
                label = { Text("عبارت جست‌وجو") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editable_query_input"),
                singleLine = true
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = preferencesState.editableCategory,
                    onValueChange = onCategoryChange,
                    label = { Text("دسته‌بندی") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = preferencesState.editableBrand,
                    onValueChange = onBrandChange,
                    label = { Text("برند") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = preferencesState.editableColor,
                    onValueChange = onColorChange,
                    label = { Text("رنگ") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = preferencesState.editableSize,
                    onValueChange = onSizeChange,
                    label = { Text("سایز / ظرفیت") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = preferencesState.editableMaterial,
                    onValueChange = onMaterialChange,
                    label = { Text("جنس") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }

            OutlinedTextField(
                value = preferencesState.additionalSpecs,
                onValueChange = onAdditionalSpecsChange,
                label = { Text("مشخصات تکمیلی مورد نیاز") },
                placeholder = { Text("مثلاً: فیت آزاد، رنگ تیره، کتان ضخیم") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 2
            )

            if (preferencesState.followUpQuestions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "سوالات تکمیلی برای دقت بیشتر:",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                preferencesState.followUpQuestions.forEach { q ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = q.questionFa,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        if (q.suggestedOptions.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                q.suggestedOptions.forEach { opt ->
                                    FilterChip(
                                        selected = q.answer == opt,
                                        onClick = { onAnswerFollowUp(q.id, opt) },
                                        label = { Text(opt, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PriorityAndBudgetSection(
    preferencesState: AssistantPreferencesState,
    onSelectPriority: (ShoppingPriority) -> Unit,
    onSelectBudget: (BudgetRange) -> Unit,
    onCustomMinBudgetChange: (String) -> Unit,
    onCustomMaxBudgetChange: (String) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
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
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "اولویت شما در خرید چیست؟",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ShoppingPriority.entries.forEach { priority ->
                    val selected = preferencesState.selectedPriority == priority
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        },
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPriority(priority) }
                            .testTag("priority_option_${priority.name}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onSelectPriority(priority) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = priority.titleFa,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = priority.descriptionFa,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "محدوده بودجه",
                style = MaterialTheme.typography.titleSmall
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BudgetRange.entries.forEach { range ->
                    FilterChip(
                        selected = preferencesState.selectedBudget == range,
                        onClick = { onSelectBudget(range) },
                        label = { Text(range.titleFa, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.testTag("budget_chip_${range.name}")
                    )
                }
            }

            AnimatedVisibility(visible = preferencesState.selectedBudget == BudgetRange.CUSTOM) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = preferencesState.customMinBudgetToman,
                        onValueChange = onCustomMinBudgetChange,
                        label = { Text("حداقل بودجه (تومان)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = preferencesState.customMaxBudgetToman,
                        onValueChange = onCustomMaxBudgetChange,
                        label = { Text("حداکثر بودجه (تومان)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
