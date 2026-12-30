package cn.dianzaozao.zhuifen.features.rules

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFormat
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.SectionHeader
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 规则百科首页：球种入口、术语词典与规则搜索。
 */
@Composable
fun RulesIndexScreen(
    session: SessionStore,
    navigator: AppNavigator,
    onBack: () -> Unit,
    searchModel: RulesSearchModel? = null,
    modifier: Modifier = Modifier,
    initialExpandedResultId: Long? = null,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeSearch = remember(session, searchModel) {
        searchModel ?: RulesSearchModel(session = session)
    }
    val uiState by activeSearch.state.collectAsState()
    var expandedResultId by remember(activeSearch, initialExpandedResultId) {
        mutableStateOf(initialExpandedResultId)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        RulesTopBar(title = "规则百科", onBack = onBack)

        RulesSearchBar(
            value = uiState.keyword,
            placeholder = "搜索规则、术语...",
            onValueChange = { activeSearch.updateKeyword(it) },
            onSearch = {
                expandedResultId = null
                scope.launch { activeSearch.search() }
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )

        Box(modifier = Modifier.weight(1f)) {
            if (uiState.phase == RulesSearchModel.Phase.Idle) {
                RulesCatalogContent(
                    onOpenCategory = { key ->
                        navigator.open(AppRoute.RuleDetail(category = key))
                    },
                    onOpenGlossary = {
                        navigator.open(AppRoute.Glossary)
                    },
                )
            } else {
                RulesSearchResultsContent(
                    phase = uiState.phase,
                    expandedResultId = expandedResultId,
                    onToggleExpand = { id ->
                        expandedResultId = if (expandedResultId == id) null else id
                    },
                    onClear = {
                        expandedResultId = null
                        activeSearch.clear()
                    },
                    onRetry = { scope.launch { activeSearch.search() } },
                    onBack = onBack,
                )
            }
        }
    }
}

@Composable
internal fun RulesTopBar(
    title: String,
    onBack: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.card)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = palette.textPrimary,
                )
            }
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider(thickness = 1.dp, color = palette.border)
    }
}

@Composable
internal fun RulesSearchBar(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    onSearch: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp),
            )

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 14.sp,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        color = palette.textPrimary,
                    ),
                    cursorBrush = SolidColor(AppTheme.primary),
                    keyboardOptions = KeyboardOptions(
                        imeAction = if (onSearch != null) ImeAction.Search else ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onSearch = { onSearch?.invoke() },
                        onDone = { onSearch?.invoke() },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun RulesCatalogContent(
    onOpenCategory: (String) -> Unit,
    onOpenGlossary: () -> Unit,
) {
    val palette = LocalAppPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(title = "选择球种")

        for (entry in RuleCategory.ordered) {
            RuleCategoryCard(
                entry = entry,
                onClick = { onOpenCategory(entry.key) },
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        AppCard(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onOpenGlossary),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.TextFormat,
                    contentDescription = null,
                    tint = palette.brandStrong,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = "术语词典",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** 球种用对应颜色的圆点区分。 */
@Composable
private fun ballColor(category: String): Color = when (category) {
    "chinese_eight" -> LocalAppPalette.current.textPrimary
    "snooker" -> Color(0xFFEF4444)
    "american_nine" -> AppTheme.warning
    else -> AppTheme.primary
}

@Composable
private fun RuleCategoryCard(
    entry: RuleCategoryEntry,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Circle,
                contentDescription = null,
                tint = ballColor(entry.key),
                modifier = Modifier.size(28.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = entry.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                )
                Text(
                    text = entry.desc,
                    fontSize = 12.sp,
                    color = palette.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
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
}

@Composable
private fun RulesSearchResultsContent(
    phase: RulesSearchModel.Phase,
    expandedResultId: Long?,
    onToggleExpand: (Long) -> Unit,
    onClear: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalAppPalette.current

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(
            title = "搜索结果",
            moreTitle = "清除",
            onMoreClick = onClear,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Box(modifier = Modifier.weight(1f)) {
            when (phase) {
                RulesSearchModel.Phase.Idle -> Unit

                RulesSearchModel.Phase.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = AppTheme.primary)
                    }
                }

                is RulesSearchModel.Phase.Failed -> {
                    RulesFailureView(
                        failure = phase.failure,
                        resource = "规则搜索",
                        onRetry = onRetry,
                        onBack = onBack,
                    )
                }

                RulesSearchModel.Phase.Empty -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "未找到相关内容",
                            fontSize = 14.sp,
                            color = palette.textMuted,
                        )
                    }
                }

                is RulesSearchModel.Phase.Loaded -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(
                            items = phase.items,
                            key = { item -> "search-${item.id}-${item.sortOrder}" },
                        ) { item ->
                            RuleSearchResultRow(
                                item = item,
                                isExpanded = expandedResultId == item.id,
                                onClick = { onToggleExpand(item.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleSearchResultRow(
    item: RuleContentItem,
    isExpanded: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = item.title,
                    fontSize = 14.sp,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (isExpanded) {
                        Icons.Rounded.KeyboardArrowUp
                    } else {
                        Icons.Rounded.KeyboardArrowDown
                    },
                    contentDescription = if (isExpanded) "收起" else "展开",
                    tint = palette.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            }

            if (isExpanded) {
                Text(
                    text = item.content,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = palette.textSecondary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun RulesFailureView(
    failure: LoadFailure,
    resource: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val feedback = failure.feedback(resource = resource)
    StateMessageView(
        icon = Icons.Rounded.WarningAmber,
        title = feedback.title,
        detail = feedback.description,
        actionTitle = feedback.actionText,
        onAction = {
            if (feedback.retryable) onRetry() else onBack()
        },
    )
}
