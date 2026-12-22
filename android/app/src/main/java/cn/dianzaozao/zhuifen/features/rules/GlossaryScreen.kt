package cn.dianzaozao.zhuifen.features.rules

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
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
 * 术语词典：本地过滤术语名称与解释。
 */
@Composable
fun GlossaryScreen(
    session: SessionStore,
    onBack: () -> Unit,
    model: GlossaryModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, model) {
        model ?: GlossaryModel(session = session)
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        RulesTopBar(title = "术语词典", onBack = onBack)

        RulesSearchBar(
            value = uiState.filterText,
            placeholder = "搜索术语...",
            onValueChange = { activeModel.updateFilter(it) },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )

        Box(modifier = Modifier.weight(1f)) {
            when (val phase = uiState.phase) {
                GlossaryModel.Phase.Idle,
                GlossaryModel.Phase.Loading,
                -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = AppTheme.primary)
                    }
                }

                is GlossaryModel.Phase.Failed -> {
                    RulesFailureView(
                        failure = phase.failure,
                        resource = "术语词典",
                        onRetry = { scope.launch { activeModel.retry() } },
                        onBack = onBack,
                    )
                }

                is GlossaryModel.Phase.Loaded -> {
                    val filtered = uiState.filteredItems
                    if (filtered.isEmpty()) {
                        StateMessageView(
                            icon = if (uiState.isFiltering) Icons.Rounded.Search else Icons.Rounded.Inbox,
                            title = if (uiState.isFiltering) "未找到匹配术语" else "暂无术语数据",
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(
                                items = filtered,
                                key = { item -> "glossary-${item.id}" },
                            ) { item ->
                                GlossaryTermCard(item = item)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlossaryTermCard(item: GlossaryItem) {
    val palette = LocalAppPalette.current

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = item.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Text(
                text = item.content,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = palette.textSecondary,
            )
            val categoryLabel = RuleCategory.label(item.category)
            if (categoryLabel.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.brandTint)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = categoryLabel,
                        fontSize = 11.sp,
                        color = palette.brandStrong,
                    )
                }
            }
        }
    }
}
