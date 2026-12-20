package cn.dianzaozao.zhuifen.features.gear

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

private data class MainPickerState(
    val row: GearMainRow,
    val slot: GearSlot,
    val title: String,
    val candidates: List<GearItemInfo>,
    val currentId: Long,
    val emptyText: String,
)

/**
 * 我的装备页，对应小程序 `subPages/gear/index.vue` 与 iOS `GearIndexView.swift`。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GearIndexScreen(
    session: SessionStore,
    store: GearStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: GearIndexModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val identity by session.identity.collectAsState()
    val resolvedModel = remember(model, session, store) {
        model ?: GearIndexModel(session = session, store = store)
    }
    val state by resolvedModel.state.collectAsState()
    var picker by remember { mutableStateOf<MainPickerState?>(null) }

    LaunchedEffect(resolvedModel, identity) {
        resolvedModel.onAppear()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        GearTopBar(title = "我的装备", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "请登录后查看装备",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier.weight(1f),
            )
        } else {
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = { scope.launch { resolvedModel.load(force = true, isRefresh = true) } },
                modifier = Modifier.weight(1f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when {
                        state.isInitialLoading -> {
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
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                )
                            }
                        }
                        state.failure != null && state.data == null -> {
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
                                    actionTitle = failure.actionText,
                                    onAction = {
                                        if (failure.retryable) {
                                            scope.launch { resolvedModel.retry() }
                                        } else {
                                            onBack()
                                        }
                                    },
                                )
                            }
                        }
                        else -> {
                            if (state.refreshFailure != null) {
                                GearRefreshBanner(
                                    message = state.refreshFailure!!.description,
                                    onRetry = { scope.launch { resolvedModel.retry() } },
                                )
                            }

                            GearDefaultsCard(
                                rows = state.defaultsView,
                                isSaving = state.isSaving,
                                onSelectSlot = { row, slot ->
                                    val isBreak = slot == GearSlot.BREAK
                                    picker = MainPickerState(
                                        row = row,
                                        slot = slot,
                                        title = "${row.label} · 主力${if (isBreak) "冲杆" else "球杆"}",
                                        candidates = GearDisplayRules.mainCandidates(state.items, slot = slot),
                                        currentId = (if (isBreak) row.breakCue else row.cue)?.id ?: 0L,
                                        emptyText = if (isBreak) {
                                            "还没有可选的冲杆，先添加一根带冲杆身份的装备。"
                                        } else {
                                            "还没有可选的球杆，先添加一根球杆。"
                                        },
                                    )
                                },
                            )

                            GearIndexSectionHeader(
                                countText = state.countText,
                                atLimit = state.atLimit,
                                onAdd = {
                                    navigator.open(AppRoute.GearAdd(category = GearCategory.CUE.rawValue, pickToken = null))
                                },
                            )

                            if (state.isEmpty) {
                                AppCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(20.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = "还没有装备",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.textPrimary,
                                        )
                                        AppPillButton(
                                            text = "添加球杆",
                                            onClick = {
                                                navigator.open(
                                                    AppRoute.GearAdd(category = GearCategory.CUE.rawValue, pickToken = null),
                                                )
                                            },
                                        )
                                    }
                                }
                            } else {
                                GearGroupSection(
                                    title = "球杆",
                                    items = state.groups.cues,
                                    badgesProvider = { state.mainLabels(it) },
                                    onOpenItem = { navigator.open(AppRoute.GearItem(it.id)) },
                                )
                                GearGroupSection(
                                    title = "冲杆 / 跳杆",
                                    items = state.groups.breakJump,
                                    badgesProvider = { state.mainLabels(it) },
                                    onOpenItem = { navigator.open(AppRoute.GearItem(it.id)) },
                                )
                                GearGroupSection(
                                    title = "已退役",
                                    items = state.groups.retired,
                                    badgesProvider = { emptyList() },
                                    onOpenItem = { navigator.open(AppRoute.GearItem(it.id)) },
                                )
                            }

                            Text(
                                text = "好友可以看到你在用的装备；未收录型号的名称只有你自己能看到。",
                                fontSize = 11.sp,
                                color = palette.textMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    val currentPicker = picker
    if (currentPicker != null) {
        ModalBottomSheet(
            onDismissRequest = { picker = null },
            containerColor = palette.card,
        ) {
            GearMainPickerSheetContent(
                picker = currentPicker,
                isSaving = state.isSaving,
                onDismiss = { picker = null },
                onGoAdd = { category ->
                    picker = null
                    navigator.open(AppRoute.GearAdd(category = category.rawValue, pickToken = null))
                },
                onChoose = { itemId ->
                    scope.launch {
                        val error = resolvedModel.setDefault(
                            row = currentPicker.row,
                            slot = currentPicker.slot,
                            itemId = itemId,
                        )
                        if (error != null) {
                            toast.show(error)
                        } else {
                            picker = null
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun GearDefaultsCard(
    rows: List<GearMainRow>,
    isSaving: Boolean,
    onSelectSlot: (GearMainRow, GearSlot) -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        GearCardHead(title = "主力装备", caption = "对局完成时自动记下用杆")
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
                    GearSlotButton(
                        label = "球杆",
                        item = row.cue,
                        enabled = !isSaving,
                        onClick = { onSelectSlot(row, GearSlot.CUE) },
                    )
                    if (row.supportsBreak) {
                        GearSlotButton(
                            label = "冲杆",
                            item = row.breakCue,
                            enabled = !isSaving,
                            onClick = { onSelectSlot(row, GearSlot.BREAK) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GearSlotButton(
    label: String,
    item: GearItemInfo?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.subtle)
            .border(1.dp, palette.border, shape)
            .clickable(enabled = enabled, onClick = onClick)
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

@Composable
private fun GearIndexSectionHeader(
    countText: String,
    atLimit: Boolean,
    onAdd: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "全部装备",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            Text(
                text = countText,
                fontSize = 12.sp,
                color = palette.textMuted,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .alpha(if (atLimit) 0.5f else 1f)
                .clip(CircleShape)
                .background(palette.subtle)
                .border(1.dp, palette.border, CircleShape)
                .clickable(enabled = !atLimit, onClick = onAdd)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "添加装备",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
            )
        }
    }
}

@Composable
internal fun GearGroupSection(
    title: String,
    items: List<GearItemInfo>,
    badgesProvider: (GearItemInfo) -> List<String>,
    onOpenItem: ((GearItemInfo) -> Unit)? = null,
) {
    if (items.isEmpty()) return
    val palette = LocalAppPalette.current
    val rows = remember(items) { items.chunked(2) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textSecondary,
        )
        rows.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                pair.forEach { item ->
                    GearItemCard(
                        item = item,
                        badges = badgesProvider(item),
                        onClick = onOpenItem?.let { callback -> { callback(item) } },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun GearMainPickerSheetContent(
    picker: MainPickerState,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onGoAdd: (GearCategory) -> Unit,
    onChoose: (Long) -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = picker.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "取消",
                fontSize = 13.sp,
                color = palette.textMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }

        if (picker.candidates.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = picker.emptyText,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                )
                AppPillButton(
                    text = "去添加",
                    onClick = {
                        val category = if (picker.slot == GearSlot.BREAK) GearCategory.BREAK_JUMP else GearCategory.CUE
                        onGoAdd(category)
                    },
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                picker.candidates.forEach { item ->
                    val isCurrent = item.id == picker.currentId
                    HorizontalDivider(thickness = 1.dp, color = palette.border)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isSaving) { onChoose(item.id) }
                            .padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GearImageView(
                            source = GearImageSource.fromItem(item),
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = GearDisplayRules.itemTitle(item),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isCurrent) palette.brandStrong else palette.textPrimary,
                            )
                            val sub = GearDisplayRules.itemSubtitle(item)
                            if (sub.isNotEmpty()) {
                                Text(
                                    text = sub,
                                    fontSize = 11.sp,
                                    color = palette.textMuted,
                                )
                            }
                        }
                        if (isCurrent) {
                            Text(
                                text = "当前",
                                fontSize = 11.sp,
                                color = palette.brandStrong,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(palette.brandTint)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                if (picker.currentId != 0L) {
                    HorizontalDivider(thickness = 1.dp, color = palette.border)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isSaving) { onChoose(0L) }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "不设主力",
                            fontSize = 14.sp,
                            color = palette.danger,
                        )
                    }
                }
            }
        }
    }
}
