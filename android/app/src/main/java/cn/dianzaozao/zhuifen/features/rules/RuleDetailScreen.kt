package cn.dianzaozao.zhuifen.features.rules

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 规则详情：规则 / 犯规 / 术语三个 Tab。
 */
@Composable
fun RuleDetailScreen(
    session: SessionStore,
    category: String,
    onBack: () -> Unit,
    model: RuleDetailModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, category, model) {
        model ?: RuleDetailModel(session = session, category = category)
    }
    val identity by session.identity.collectAsState()
    val uiState by activeModel.state.collectAsState()

    LaunchedEffect(activeModel) {
        activeModel.loadIfNeeded()
    }

    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            activeModel.syncIdentity()
            activeModel.loadIfNeeded()
        }
    }

    val title = remember(activeModel.category) {
        RuleCategory.label(activeModel.category, fallback = "规则")
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        RulesTopBar(title = title, onBack = onBack)

        val notice = activeModel.categoryNotice
        if (!notice.isNullOrBlank()) {
            Text(
                text = notice,
                fontSize = 12.sp,
                color = palette.textSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp),
            )
        }

        RuleDetailTabs(
            selectedType = uiState.type,
            onSelect = { targetType ->
                scope.launch { activeModel.select(targetType) }
            },
        )

        Box(modifier = Modifier.weight(1f)) {
            when (val phase = uiState.currentPhase) {
                RuleDetailModel.TabPhase.Idle,
                RuleDetailModel.TabPhase.Loading,
                -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = AppTheme.primary)
                    }
                }

                is RuleDetailModel.TabPhase.Failed -> {
                    RulesFailureView(
                        failure = phase.failure,
                        resource = "规则内容",
                        onRetry = { scope.launch { activeModel.retry() } },
                        onBack = onBack,
                    )
                }

                is RuleDetailModel.TabPhase.Loaded -> {
                    if (phase.items.isEmpty()) {
                        StateMessageView(
                            icon = Icons.Rounded.Inbox,
                            title = "暂无内容",
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            itemsIndexed(
                                items = phase.items,
                                key = { index, item -> "rule-${uiState.type.rawValue}-${item.id}-$index" },
                            ) { index, item ->
                                RuleDetailContentCard(
                                    item = item,
                                    index = index,
                                    isExpanded = uiState.expandedId == item.id,
                                    onToggle = { activeModel.toggle(item.id) },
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
private fun RuleDetailTabs(
    selectedType: RuleContentType,
    onSelect: (RuleContentType) -> Unit,
) {
    val palette = LocalAppPalette.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (contentType in RuleContentType.entries) {
            val isActive = selectedType == contentType
            val shape = RoundedCornerShape(8.dp)
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .semantics { selected = isActive }
                    .clickable(role = Role.Tab) { onSelect(contentType) },
                shape = shape,
                color = if (isActive) palette.brandTint else palette.card,
                shadowElevation = 0.dp,
                tonalElevation = 0.dp,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = contentType.label,
                        fontSize = 14.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isActive) palette.brandStrong else palette.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun RuleDetailContentCard(
    item: RuleContentItem,
    index: Int,
    isExpanded: Boolean,
    onToggle: () -> Unit,
) {
    val palette = LocalAppPalette.current

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onToggle),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(palette.brandTint),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = (index + 1).toString(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.brandStrong,
                    )
                }

                Text(
                    text = item.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                )
            }
        }
    }
}
