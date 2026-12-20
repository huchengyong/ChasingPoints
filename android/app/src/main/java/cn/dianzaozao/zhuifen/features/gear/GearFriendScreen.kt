package cn.dianzaozao.zhuifen.features.gear

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * TA 的装备（只读），对应小程序 `subPages/gear/friend.vue` 与 iOS `GearFriendView.swift`。
 */
@Composable
fun GearFriendScreen(
    session: SessionStore,
    userId: Long,
    name: String,
    onBack: () -> Unit,
    model: GearFriendModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val identity by session.identity.collectAsState()
    val resolvedModel = remember(model, session, userId, name) {
        model ?: GearFriendModel(
            session = session,
            userId = userId,
            ownerName = name,
        )
    }
    val state by resolvedModel.state.collectAsState()

    LaunchedEffect(resolvedModel, identity) {
        if (identity != null) {
            resolvedModel.onAppear()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        GearTopBar(title = resolvedModel.ownerTitle, onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "请登录后查看装备",
                actionTitle = "返回",
                onAction = onBack,
                modifier = Modifier.weight(1f),
            )
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    state.loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 120.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                color = AppTheme.primary,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(32.dp),
                            )
                            Text(
                                text = "加载装备中...",
                                fontSize = 14.sp,
                                color = palette.textSecondary,
                            )
                        }
                    }
                    state.failure != null -> {
                        val failure = state.failure!!
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp),
                        ) {
                            StateMessageView(
                                icon = Icons.Rounded.Info,
                                title = failure.title,
                                detail = failure.description,
                                actionTitle = if (failure.retryable) "重试" else "返回",
                                onAction = {
                                    if (failure.retryable) {
                                        scope.launch { resolvedModel.load() }
                                    } else {
                                        onBack()
                                    }
                                },
                            )
                        }
                    }
                    else -> {
                        if (state.items.isNotEmpty() || state.mainRows.isNotEmpty()) {
                            Text(
                                text = "只展示在用的装备",
                                fontSize = 11.sp,
                                color = palette.textMuted,
                                modifier = Modifier.padding(horizontal = 2.dp),
                            )
                        }

                        if (state.mainRows.isNotEmpty()) {
                            FriendGearMainCard(rows = state.mainRows)
                        }

                        if (state.items.isEmpty()) {
                            AppCard(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(20.dp),
                            ) {
                                Text(
                                    text = "TA 还没有展示装备",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else {
                            GearGroupSection(
                                title = "球杆",
                                items = state.groups.cues,
                                badgesProvider = { state.mainLabels(it) },
                                onOpenItem = null,
                            )
                            GearGroupSection(
                                title = "冲杆 / 跳杆",
                                items = state.groups.breakJump,
                                badgesProvider = { state.mainLabels(it) },
                                onOpenItem = null,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendGearMainCard(rows: List<GearMainRow>) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        GearCardHead(title = "主力装备")
        rows.forEachIndexed { index, row ->
            if (index > 0) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = palette.border,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = row.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier
                        .width(74.dp)
                        .padding(top = 7.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FriendGearSlotRow(label = "球杆", item = row.cue)
                    if (row.supportsBreak) {
                        FriendGearSlotRow(label = "冲杆", item = row.breakCue)
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendGearSlotRow(
    label: String,
    item: GearItemInfo?,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.subtle)
            .border(1.dp, palette.border, shape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = palette.textMuted,
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = item?.let { GearDisplayRules.itemTitle(it) } ?: "未设置",
            fontSize = 13.sp,
            color = if (item == null) palette.textMuted else palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
