package cn.dianzaozao.zhuifen.features.news

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 赛讯 Tab：状态筛选、年份 / 球种选择、分区赛事卡片与分页，逐条对应 `pages/tournament/index.vue` 与 iOS `NewsHomeView.swift`。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsHomeScreen(
    session: SessionStore,
    navigator: AppNavigator,
    model: SaiXunListModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val resolvedModel = remember(model, session) {
        model ?: SaiXunListModel(session = session)
    }

    val identity by session.identity.collectAsState()
    val uiState by resolvedModel.state.collectAsState()

    var previousIdentity by remember(resolvedModel) { mutableStateOf(identity) }

    LaunchedEffect(resolvedModel) {
        resolvedModel.loadIfNeeded()
    }

    LaunchedEffect(resolvedModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            resolvedModel.reloadForIdentityChange()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .statusBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(
                text = "赛讯",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
        }

        NewsFilterHeader(
            uiState = uiState,
            yearOptions = resolvedModel.yearOptions,
            selectedGameTypeLabel = resolvedModel.selectedGameTypeLabel,
            isCustomYear = resolvedModel.isCustomYear,
            onSelectStatus = { status -> scope.launch { resolvedModel.selectStatus(status) } },
            onSelectYear = { year -> scope.launch { resolvedModel.selectYear(year) } },
            onSelectGameType = { gt -> scope.launch { resolvedModel.selectGameType(gt) } },
        )

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { scope.launch { resolvedModel.refresh() } },
            modifier = Modifier.fillMaxSize(),
        ) {
            when (val phase = uiState.phase) {
                SaiXunListModel.Phase.Idle,
                SaiXunListModel.Phase.Loading,
                -> NewsSkeletonList()

                is SaiXunListModel.Phase.Failed -> NewsFailureState(
                    failure = phase.failure,
                    onRetry = { scope.launch { resolvedModel.retry() } },
                )

                SaiXunListModel.Phase.Empty -> NewsEmptyState(
                    title = resolvedModel.emptyTitle,
                    description = resolvedModel.emptyDescription,
                    hasNarrowFilter = resolvedModel.hasNarrowFilter,
                    onResetFilter = { scope.launch { resolvedModel.resetNarrowFilter() } },
                )

                SaiXunListModel.Phase.Loaded -> {
                    val displaySections = resolvedModel.displaySections
                    val lastItemId = displaySections.lastOrNull()?.items?.lastOrNull()?.id
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 16.dp),
                    ) {
                        val refreshError = uiState.refreshError
                        if (!refreshError.isNullOrEmpty()) {
                            item(key = "refresh-error") {
                                NewsRefreshBanner(
                                    message = refreshError,
                                    onRetry = { scope.launch { resolvedModel.retry() } },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                )
                            }
                        }

                        displaySections.forEachIndexed { sectionIndex, section ->
                            if (section.showHeader) {
                                item(key = "header-${section.key}") {
                                    NewsSectionHeader(section = section)
                                }
                            }
                            section.items.forEachIndexed { itemIndex, item ->
                                item(key = "item-${section.key}-${item.id}") {
                                    val card = resolvedModel.card(item)
                                    val topGap = if (!section.showHeader && sectionIndex == 0 && itemIndex == 0) {
                                        10.dp
                                    } else {
                                        8.dp
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp)
                                            .padding(top = topGap),
                                    ) {
                                        if (card.isFeatured) {
                                            NewsFeaturedCard(
                                                card = card,
                                                showGameType = uiState.filter.gameType == 0,
                                                onClick = {
                                                    navigator.open(AppRoute.TournamentDetail(id = card.id))
                                                },
                                            )
                                        } else {
                                            NewsEventCard(
                                                card = card,
                                                showGameType = uiState.filter.gameType == 0,
                                                showCanceledBadge = section.showCanceledCardBadge,
                                                onClick = {
                                                    navigator.open(AppRoute.TournamentDetail(id = card.id))
                                                },
                                            )
                                        }
                                    }
                                    if (item.id == lastItemId && uiState.hasMore && !uiState.isLoadingMore) {
                                        LaunchedEffect(lastItemId, uiState.items.size) {
                                            resolvedModel.loadMore()
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "footer") {
                            NewsLoadMoreFooter(
                                hasMore = uiState.hasMore,
                                isLoadingMore = uiState.isLoadingMore,
                                itemCount = uiState.items.size,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewsFilterHeader(
    uiState: SaiXunListUiState,
    yearOptions: List<Int>,
    selectedGameTypeLabel: String,
    isCustomYear: Boolean,
    onSelectStatus: (Int) -> Unit,
    onSelectYear: (Int) -> Unit,
    onSelectGameType: (Int) -> Unit,
) {
    val palette = LocalAppPalette.current
    var yearMenuExpanded by remember { mutableStateOf(false) }
    var gameTypeMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 4.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SaiXunListModel.statusTabs.forEach { tab ->
                val isActive = (uiState.filter.status ?: -1) == tab.value
                Surface(
                    modifier = Modifier
                        .height(30.dp)
                        .semantics { selected = isActive }
                        .clip(CircleShape)
                        .clickable(role = Role.Tab) { onSelectStatus(tab.value) },
                    shape = CircleShape,
                    color = if (isActive) AppTheme.primary else palette.card,
                    border = if (isActive) null else BorderStroke(1.dp, palette.border),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            fontSize = 13.sp,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isActive) AppTheme.onPrimary else palette.textSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val yearText = "${uiState.filter.year ?: 0}年"
            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .semantics { contentDescription = "年份筛选，$yearText" }
                        .clickable(role = Role.DropdownList) { yearMenuExpanded = true }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = yearText,
                        fontSize = 12.sp,
                        fontWeight = if (isCustomYear) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isCustomYear) palette.brandStrong else palette.textSecondary,
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
                DropdownMenu(
                    expanded = yearMenuExpanded,
                    onDismissRequest = { yearMenuExpanded = false },
                ) {
                    yearOptions.forEach { year ->
                        DropdownMenuItem(
                            text = { Text(text = "${year}年") },
                            onClick = {
                                yearMenuExpanded = false
                                onSelectYear(year)
                            },
                        )
                    }
                }
            }

            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .semantics { contentDescription = "球种筛选，$selectedGameTypeLabel" }
                        .clickable(role = Role.DropdownList) { gameTypeMenuExpanded = true }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selectedGameTypeLabel,
                        fontSize = 12.sp,
                        fontWeight = if (uiState.filter.gameType == 0) FontWeight.Medium else FontWeight.SemiBold,
                        color = if (uiState.filter.gameType == 0) palette.textSecondary else palette.brandStrong,
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
                DropdownMenu(
                    expanded = gameTypeMenuExpanded,
                    onDismissRequest = { gameTypeMenuExpanded = false },
                ) {
                    SaiXunListModel.gameTypeOptions.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(text = option.label) },
                            onClick = {
                                gameTypeMenuExpanded = false
                                onSelectGameType(option.value)
                            },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            if (uiState.total > 0) {
                Text(
                    text = "共 ${uiState.total} 项赛事",
                    fontSize = 11.sp,
                    color = palette.textMuted,
                )
            }
        }
    }
}

@Composable
private fun NewsSectionHeader(section: SaiXunDisplaySection) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = section.title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
        )
        if (section.displayCaption.isNotEmpty()) {
            Text(
                text = section.displayCaption,
                fontSize = 11.sp,
                color = palette.textMuted,
            )
        }
    }
}

@Composable
private fun NewsFeaturedCard(
    card: SaiXunCard,
    showGameType: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(16.dp)
    val metaText = SaiXunRules.listCardMetaText(
        card = card,
        showGameType = showGameType,
        includeMatchCount = true,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .border(width = 1.dp, color = palette.border, shape = shape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .background(
                    Brush.linearGradient(
                        colors = palette.heroColors,
                        start = Offset.Zero,
                        end = Offset.Infinite,
                    ),
                ),
        ) {
            val coverUrl = (card.coverImage as? SaiXunImageSource.Remote)?.url
            if (card.hasCover && coverUrl != null) {
                RemoteImage(
                    url = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.28f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.8f),
                        ),
                    ),
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .height(22.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (card.statusTone == SaiXunStatusTone.LIVE) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(palette.success),
                    )
                }
                Text(
                    text = card.statusLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 11.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = card.title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (metaText.isNotEmpty()) {
                    Text(
                        text = metaText,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val highlight = card.highlight
        if (highlight != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (highlight.label.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.brandTint)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = highlight.label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandStrong,
                        )
                    }
                }
                Text(
                    text = highlight.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun NewsEventCard(
    card: SaiXunCard,
    showGameType: Boolean,
    showCanceledBadge: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val metaText = SaiXunRules.listCardMetaText(
        card = card,
        showGameType = showGameType,
        includeMatchCount = false,
    )

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = card.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (metaText.isNotEmpty()) {
                        Text(
                            text = metaText,
                            fontSize = 11.sp,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (card.statusTone == SaiXunStatusTone.CANCELED && showCanceledBadge) {
                    SaiXunStatusBadge(tone = card.statusTone, label = card.statusLabel)
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            val highlight = card.highlight
            if (highlight != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.subtle)
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WorkspacePremium,
                            contentDescription = null,
                            tint = palette.brandStrong,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = highlight.label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandStrong,
                        )
                    }
                    Text(
                        text = highlight.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (highlight.secondary.isNotEmpty()) {
                        Text(
                            text = highlight.secondary,
                            fontSize = 11.sp,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NewsLoadMoreFooter(
    hasMore: Boolean,
    isLoadingMore: Boolean,
    itemCount: Int,
) {
    val palette = LocalAppPalette.current
    if (hasMore) {
        if (isLoadingMore) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    color = AppTheme.primary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "正在加载...",
                    fontSize = 11.sp,
                    color = palette.textMuted,
                )
            }
        }
    } else if (itemCount > SaiXunListModel.PAGE_SIZE) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(1.dp)
                    .background(palette.border),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "已展示全部赛事",
                fontSize = 11.sp,
                color = palette.textMuted,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(1.dp)
                    .background(palette.border),
            )
        }
    }
}

@Composable
private fun NewsSkeletonList() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(3) {
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NewsSkeletonBar(widthFraction = 0.56f, height = 16.dp)
                    NewsSkeletonBar(widthFraction = 0.72f, height = 11.dp)
                    NewsSkeletonBar(widthFraction = 0.4f, height = 11.dp)
                }
            }
        }
    }
}

@Composable
private fun NewsSkeletonBar(widthFraction: Float, height: Dp) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(palette.border),
    )
}

@Composable
private fun NewsEmptyState(
    title: String,
    description: String?,
    hasNarrowFilter: Boolean,
    onResetFilter: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .padding(top = 60.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(palette.brandTint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarMonth,
                contentDescription = null,
                tint = palette.brandStrong,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            textAlign = TextAlign.Center,
        )
        if (!description.isNullOrEmpty()) {
            Text(
                text = description,
                fontSize = 12.sp,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        if (hasNarrowFilter) {
            Spacer(modifier = Modifier.height(4.dp))
            AppPillButton(
                text = "查看全部赛事",
                onClick = onResetFilter,
            )
        }
    }
}

@Composable
private fun NewsFailureState(
    failure: LoadFailure,
    onRetry: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val feedback = failure.feedback(resource = "赛讯")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .padding(top = 60.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(palette.brandTint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            text = feedback.title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = feedback.description,
            fontSize = 12.sp,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
        )
        if (feedback.retryable) {
            Spacer(modifier = Modifier.height(4.dp))
            AppPillButton(
                text = feedback.actionText,
                onClick = onRetry,
            )
        }
    }
}

@Composable
internal fun NewsRefreshBanner(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(9.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .border(width = 1.dp, color = palette.border, shape = shape)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            fontSize = 12.sp,
            color = palette.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "重试",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.brandStrong,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(role = Role.Button, onClick = onRetry)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}
