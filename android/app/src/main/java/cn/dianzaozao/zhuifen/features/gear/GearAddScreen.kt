package cn.dianzaozao.zhuifen.features.gear

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.GearBrandInfo
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 添加装备 / 选择皮头与巧克，对应小程序 `subPages/gear/add.vue` 与 iOS `GearAddView.swift`。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GearAddScreen(
    session: SessionStore,
    store: GearStore,
    category: String,
    pickToken: String?,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: GearAddModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val identity by session.identity.collectAsState()
    val resolvedModel = remember(model, session, store, category, pickToken) {
        model ?: GearAddModel(
            session = session,
            store = store,
            requestedCategory = category,
            isPick = pickToken != null,
            pickToken = pickToken,
        )
    }
    val state by resolvedModel.state.collectAsState()
    var pendingProduct by remember { mutableStateOf<GearProductInfo?>(null) }
    var searchRevision by remember { mutableStateOf(0) }

    LaunchedEffect(resolvedModel, identity) {
        if (identity != null) {
            resolvedModel.start()
        }
    }

    LaunchedEffect(searchRevision) {
        if (searchRevision > 0) {
            delay(GearAddModel.SEARCH_DEBOUNCE_MS)
            resolvedModel.applyKeyword()
        }
    }

    DisposableEffect(resolvedModel, store) {
        onDispose {
            resolvedModel.pickToken?.let { store.cancelPick(it) }
        }
    }

    fun finishPick(product: GearProductInfo?) {
        val token = resolvedModel.pickToken ?: return
        store.finishPick(token = token, product = product)
        onBack()
    }

    fun handleCreateOutcome(outcome: GearAddModel.CreateOutcome) {
        when (outcome) {
            is GearAddModel.CreateOutcome.Failed -> toast.show(outcome.message)
            is GearAddModel.CreateOutcome.Created -> {
                if (outcome.itemId != null) {
                    navigator.replaceTop(AppRoute.GearItem(id = outcome.itemId))
                } else {
                    navigator.replaceTop(AppRoute.GearIndex)
                }
            }
        }
    }

    val navTitle = if (resolvedModel.isPick) "选择${state.categoryLabel}" else "添加装备"

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        GearTopBar(title = navTitle, onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "请登录后添加装备",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier.weight(1f),
            )
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 32.dp),
            ) {
                if (resolvedModel.isPick) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Text(
                            text = "不使用",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.brandStrong,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { finishPick(null) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(GearCategory.CUE, GearCategory.BREAK_JUMP).forEach { tab ->
                            val active = state.category == tab
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(CircleShape)
                                    .background(if (active) AppTheme.primary else palette.card)
                                    .border(1.dp, if (active) AppTheme.primary else palette.border, CircleShape)
                                    .clickable { scope.launch { resolvedModel.switchCategory(tab) } },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tab.label,
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) AppTheme.onPrimary else palette.textSecondary,
                                )
                            }
                        }
                    }
                }

                GearAddSearchBox(
                    keyword = state.keyword,
                    onKeywordChange = { text ->
                        resolvedModel.updateKeywordText(text)
                        searchRevision += 1
                    },
                    onSubmit = {
                        focusManager.clearFocus()
                        scope.launch { resolvedModel.applyKeyword() }
                    },
                    onClear = {
                        focusManager.clearFocus()
                        scope.launch { resolvedModel.clearKeyword() }
                    },
                )

                if (state.brands.isNotEmpty()) {
                    GearBrandStrip(
                        brands = state.brands,
                        selectedBrandId = state.brandId,
                        onSelectBrand = { id -> scope.launch { resolvedModel.selectBrand(id) } },
                    )
                }

                val house = state.houseProduct
                if (house != null && state.keyword.isEmpty() && state.brandId == 0L) {
                    GearHouseRow(
                        house = house,
                        hint = state.houseHint,
                        onClick = {
                            if (resolvedModel.isPick) finishPick(house) else pendingProduct = house
                        },
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                GearProductListSection(
                    state = state,
                    isPick = resolvedModel.isPick,
                    onSelectProduct = { product ->
                        if (resolvedModel.isPick) finishPick(product) else pendingProduct = product
                    },
                    onRetry = { scope.launch { resolvedModel.applyKeyword() } },
                    onLoadMore = { scope.launch { resolvedModel.loadMore() } },
                )

                if (!resolvedModel.isPick) {
                    GearUnlistedSection(
                        state = state,
                        onToggle = { resolvedModel.toggleUnlisted() },
                        onChooseBrand = { resolvedModel.chooseFormBrand(it) },
                        onBrandNameChange = { resolvedModel.updateFormBrandName(it) },
                        onModelNameChange = { resolvedModel.updateFormModelName(it) },
                        onChooseCueStyle = { resolvedModel.chooseCueStyle(it) },
                        onChooseRole = { resolvedModel.chooseRole(it) },
                        onSubmit = {
                            focusManager.clearFocus()
                            scope.launch {
                                val outcome = resolvedModel.submitUnlisted() ?: return@launch
                                handleCreateOutcome(outcome)
                            }
                        },
                    )
                }
            }
        }
    }

    val confirming = pendingProduct
    if (confirming != null) {
        AlertDialog(
            onDismissRequest = { pendingProduct = null },
            containerColor = palette.card,
            title = {
                Text(
                    text = "添加装备",
                    color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text(
                    text = "添加「${GearDisplayRules.productTitle(confirming)}」到我的装备？",
                    color = palette.textSecondary,
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingProduct = null }) {
                    Text(text = "取消", color = palette.textSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val product = confirming
                        pendingProduct = null
                        scope.launch {
                            val outcome = resolvedModel.create(from = product) ?: return@launch
                            handleCreateOutcome(outcome)
                        }
                    },
                ) {
                    Text(text = "添加", color = palette.brandStrong, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }
}

@Composable
private fun GearAddSearchBox(
    keyword: String,
    onKeywordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(CircleShape)
            .background(palette.card)
            .border(1.dp, palette.border, CircleShape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(18.dp),
        )
        Box(modifier = Modifier.weight(1f)) {
            if (keyword.isEmpty()) {
                Text(
                    text = "搜索品牌或型号",
                    fontSize = 14.sp,
                    color = palette.textMuted,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = keyword,
                onValueChange = onKeywordChange,
                singleLine = true,
                textStyle = TextStyle(fontSize = 14.sp, color = palette.textPrimary),
                cursorBrush = SolidColor(palette.brandStrong),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (keyword.isNotEmpty()) {
            Text(
                text = "清除",
                fontSize = 12.sp,
                color = palette.textMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onClear)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun GearBrandStrip(
    brands: List<GearBrandInfo>,
    selectedBrandId: Long,
    onSelectBrand: (Long) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GearBrandFilterChip(
            title = "全部品牌",
            active = selectedBrandId == 0L,
            onClick = { onSelectBrand(0L) },
        )
        brands.forEach { brand ->
            GearBrandFilterChip(
                title = brand.name,
                active = selectedBrandId == brand.id,
                onClick = { onSelectBrand(brand.id) },
            )
        }
    }
}

@Composable
private fun GearBrandFilterChip(
    title: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Text(
        text = title,
        fontSize = 12.sp,
        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        color = if (active) palette.brandStrong else palette.textSecondary,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (active) palette.brandTint else palette.card)
            .border(1.dp, if (active) AppTheme.primary else palette.border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 5.dp),
    )
}

@Composable
private fun GearHouseRow(
    house: GearProductInfo,
    hint: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.brandTint)
            .border(1.dp, AppTheme.primary, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GearImageView(
            source = GearImageSource.fromProduct(house),
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(8.dp)),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = house.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            Text(
                text = hint,
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun GearProductListSection(
    state: GearAddState,
    isPick: Boolean,
    onSelectProduct: (GearProductInfo) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val palette = LocalAppPalette.current
    when {
        state.listLoading && state.products.isEmpty() -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(
                    color = AppTheme.primary,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(30.dp),
                )
                Text(
                    text = "加载型号中...",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
            }
        }
        state.listError != null && state.products.isEmpty() -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = "型号加载失败",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                Text(
                    text = state.listError,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                )
                AppPillButton(text = "重试", onClick = onRetry)
            }
        }
        state.products.isEmpty() -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "没有找到匹配的型号",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                if (!isPick) {
                    Text(
                        text = "可以换个关键词，或在下方登记未收录型号。",
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                    )
                }
            }
        }
        else -> {
            val shape = RoundedCornerShape(14.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(shape)
                    .background(palette.card)
                    .border(1.dp, palette.border, shape),
            ) {
                state.products.forEachIndexed { index, product ->
                    if (index > 0) {
                        HorizontalDivider(thickness = 1.dp, color = palette.border)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectProduct(product) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GearImageView(
                            source = GearImageSource.fromProduct(product),
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = GearDisplayRules.productTitle(product),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                            )
                            val subtitle = GearDisplayRules.productSubtitle(product)
                            if (subtitle.isNotEmpty()) {
                                Text(
                                    text = subtitle,
                                    fontSize = 11.sp,
                                    color = palette.textMuted,
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = palette.border)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        state.listLoading -> {
                            Text(text = "加载中...", fontSize = 12.sp, color = palette.textMuted)
                        }
                        state.listError != null -> {
                            Text(
                                text = "加载失败，点击重试",
                                fontSize = 12.sp,
                                color = palette.brandStrong,
                                modifier = Modifier
                                    .clickable(onClick = onLoadMore)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        state.hasMore -> {
                            Text(
                                text = "加载更多",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.brandStrong,
                                modifier = Modifier
                                    .clickable(onClick = onLoadMore)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        else -> {
                            Text(text = "已经到底了", fontSize = 12.sp, color = palette.textMuted)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GearUnlistedSection(
    state: GearAddState,
    onToggle: () -> Unit,
    onChooseBrand: (Long) -> Unit,
    onBrandNameChange: (String) -> Unit,
    onModelNameChange: (String) -> Unit,
    onChooseCueStyle: (String) -> Unit,
    onChooseRole: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(palette.card)
                .border(1.dp, palette.border, shape)
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "找不到我的型号？",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                Text(
                    text = "先登记为「未收录型号」，我们收录后会自动更新",
                    fontSize = 11.sp,
                    color = palette.textMuted,
                )
            }
            Icon(
                imageVector = if (state.showUnlisted) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(20.dp),
            )
        }

        if (state.showUnlisted) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clip(shape)
                    .background(palette.card)
                    .border(1.dp, palette.border, shape)
                    .padding(14.dp),
            ) {
                GearFormLabel("品牌", topPadding = false)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.brands.forEach { brand ->
                        GearChip(
                            title = brand.name,
                            isActive = state.form.brandId == brand.id,
                            onClick = { onChooseBrand(brand.id) },
                        )
                    }
                    GearChip(
                        title = "其他品牌",
                        isActive = state.form.brandId == 0L,
                        onClick = { onChooseBrand(0L) },
                    )
                }

                if (state.form.brandId == 0L) {
                    GearFormTextField(
                        value = state.form.brandName,
                        placeholder = "填写品牌名称",
                        onValueChange = onBrandNameChange,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }

                GearFormLabel("型号名称")
                GearFormTextField(
                    value = state.form.modelName,
                    placeholder = "例如：杆身系列 + 型号",
                    onValueChange = onModelNameChange,
                )

                if (state.category == GearCategory.CUE) {
                    GearFormLabel("杆型")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        GearFormRules.cueStyleOptions.forEach { option ->
                            GearChip(
                                title = option.label,
                                isActive = state.form.cueStyle == option.value,
                                onClick = { onChooseCueStyle(option.value) },
                            )
                        }
                    }
                } else {
                    GearFormLabel("身份（可多选）")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        GearFormRules.roleOptions.forEach { option ->
                            GearChip(
                                title = option.label,
                                isActive = state.form.roles.contains(option.value),
                                onClick = { onChooseRole(option.value) },
                            )
                        }
                    }
                }

                Text(
                    text = "你填写的品牌和型号名称只有你自己能看到，其他人会看到「未收录型号」。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = palette.textMuted,
                    modifier = Modifier.padding(top = 12.dp),
                )

                AppPrimaryButton(
                    text = if (state.submitting) "登记中..." else "登记这件装备",
                    enabled = !state.submitting,
                    onClick = onSubmit,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun GearFormLabel(
    text: String,
    topPadding: Boolean = true,
) {
    val palette = LocalAppPalette.current
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.textSecondary,
        modifier = Modifier
            .padding(top = if (topPadding) 14.dp else 0.dp, bottom = 6.dp),
    )
}

@Composable
private fun GearFormTextField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(shape)
            .background(palette.subtle)
            .border(1.dp, palette.border, shape)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                fontSize = 14.sp,
                color = palette.textMuted,
                maxLines = 1,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = 14.sp, color = palette.textPrimary),
            cursorBrush = SolidColor(palette.brandStrong),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
