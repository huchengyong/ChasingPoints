package cn.dianzaozao.zhuifen.features.match.gear

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearMatchSide
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.gear.GearAddScreen
import cn.dianzaozao.zhuifen.features.gear.GearCategory
import cn.dianzaozao.zhuifen.features.gear.GearDisplayRules
import cn.dianzaozao.zhuifen.features.gear.GearImageSource
import cn.dianzaozao.zhuifen.features.gear.GearImageView
import cn.dianzaozao.zhuifen.features.gear.GearItemStatus
import cn.dianzaozao.zhuifen.features.gear.GearStore
import cn.dianzaozao.zhuifen.features.match.rules.GearMatchRow
import cn.dianzaozao.zhuifen.features.match.rules.GearMatchRules
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import java.util.UUID
import kotlinx.coroutines.launch

/**
 * 本场用杆：双方在这场对局里用的球杆、皮头、巧克与冲杆，可补记或修改。
 * 1:1 复刻 iOS `MatchGearCardView.swift`。
 */
@Composable
fun MatchGearCardView(
    session: SessionStore,
    matchId: Long,
    enabled: Boolean,
    gearStore: GearStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    model: MatchGearCardModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val identity by session.identity.collectAsState()
    val resolvedModel = remember(model, session, matchId, enabled) {
        model ?: MatchGearCardModel(
            session = session,
            matchId = matchId,
            enabled = enabled,
        )
    }
    val uiState by resolvedModel.state.collectAsState()

    LaunchedEffect(resolvedModel, matchId, enabled, identity) {
        // 已注入且读过数据的模型不再重复请求；未读或失败仍按需读取。
        if (resolvedModel.skipAutoLoad) return@LaunchedEffect
        if (resolvedModel.phase is MatchGearCardModel.Phase.Ready) return@LaunchedEffect
        resolvedModel.load()
    }

    DisposableEffect(resolvedModel) {
        onDispose { resolvedModel.cancel() }
    }

    when (val phase = uiState.phase) {
        MatchGearCardModel.Phase.Hidden -> Unit
        MatchGearCardModel.Phase.Loading -> {
            MatchGearCardContainer(
                canEdit = false,
                onOpenEditor = {},
                modifier = modifier,
            ) {
                MatchGearMutedLine("加载中...")
            }
        }
        is MatchGearCardModel.Phase.Failed -> {
            MatchGearCardContainer(
                canEdit = false,
                onOpenEditor = {},
                modifier = modifier,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = phase.message,
                        fontSize = 13.sp,
                        color = palette.textMuted,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "重试",
                        fontSize = 13.sp,
                        color = palette.brandStrong,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { scope.launch { resolvedModel.load() } }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        }
        is MatchGearCardModel.Phase.Ready -> {
            val data = phase.data
            val canEdit = resolvedModel.canEdit
            val deadlineText = resolvedModel.deadlineText
            MatchGearCardContainer(
                canEdit = canEdit,
                onOpenEditor = { resolvedModel.openEditor() },
                modifier = modifier,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    MatchGearSideColumn(
                        label = "我",
                        side = data.me,
                        mine = true,
                        canEdit = canEdit,
                        onOpenEditor = { resolvedModel.openEditor() },
                        modifier = Modifier.weight(1f),
                    )
                    if (data.hasOpponent == true) {
                        MatchGearSideColumn(
                            label = "对手",
                            side = data.opponent,
                            mine = false,
                            canEdit = canEdit,
                            onOpenEditor = {},
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (canEdit && deadlineText.isNotEmpty()) {
                    Text(
                        text = deadlineText,
                        fontSize = 11.sp,
                        color = palette.textMuted,
                    )
                }
            }
        }
    }

    if (uiState.editor.visible) {
        MatchGearEditorSheet(
            session = session,
            model = resolvedModel,
            gearStore = gearStore,
            navigator = navigator,
            toast = toast,
        )
    }
}

@Composable
private fun MatchGearCardContainer(
    canEdit: Boolean,
    onOpenEditor: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "本场用杆",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
            )
            if (canEdit) {
                Text(
                    text = "修改",
                    fontSize = 13.sp,
                    color = palette.brandStrong,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenEditor)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
        content()
    }
}

@Composable
private fun MatchGearSideColumn(
    label: String,
    side: GearMatchSide?,
    mine: Boolean,
    canEdit: Boolean,
    onOpenEditor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val view = GearMatchRules.describeSide(side)

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(palette.subtle)
            .padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textSecondary,
        )
        if (view.recorded) {
            view.rows.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MatchGearThumb(
                        subject = row.subject,
                        modifier = Modifier.size(42.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = row.label,
                            fontSize = 10.sp,
                            color = palette.textMuted,
                        )
                        Text(
                            text = row.title,
                            fontSize = 12.sp,
                            color = palette.textPrimary,
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "未记录",
                    fontSize = 13.sp,
                    color = palette.textMuted,
                    modifier = Modifier.weight(1f),
                )
                if (mine && canEdit) {
                    Text(
                        text = "补记",
                        fontSize = 13.sp,
                        color = palette.brandStrong,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onOpenEditor)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

/**
 * 修改本场用杆弹层：皮头 / 巧克走 `GearAddScreen` 挑选模式，结果由 `GearStore` 回传。
 */
@Composable
fun MatchGearEditorSheet(
    session: SessionStore,
    model: MatchGearCardModel,
    gearStore: GearStore,
    navigator: AppNavigator,
    toast: ToastCenter,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val uiState by model.state.collectAsState()
    val editor = uiState.editor

    var activePick by remember { mutableStateOf<Pair<GearCategory, String>?>(null) }

    fun cancelPick() {
        val current = activePick
        if (current != null) {
            gearStore.cancelPick(current.second)
            activePick = null
        }
    }

    fun pickPart(category: GearCategory) {
        cancelPick()
        val token = UUID.randomUUID().toString()
        val isTip = category == GearCategory.TIP
        gearStore.beginPick(token = token) { product ->
            model.setPart(product = product, tip = isTip)
        }
        activePick = category to token
    }

    LaunchedEffect(editor.visible) {
        if (editor.visible && editor.items.isEmpty() && !model.skipAutoLoad) {
            model.loadItems()
        }
    }

    DisposableEffect(Unit) {
        onDispose { cancelPick() }
    }

    Dialog(
        onDismissRequest = {
            if (activePick != null) {
                cancelPick()
            } else {
                model.closeEditor()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val picking = activePick
        if (picking != null) {
            GearAddScreen(
                session = session,
                store = gearStore,
                category = picking.first.rawValue,
                pickToken = picking.second,
                navigator = navigator,
                toast = toast,
                onBack = { cancelPick() },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.page)
                    .navigationBarsPadding(),
            ) {
                // 顶部栏
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.card)
                        .statusBarsPadding(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(horizontal = 12.dp),
                    ) {
                        Text(
                            text = "取消",
                            fontSize = 15.sp,
                            color = palette.textMuted,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    cancelPick()
                                    model.closeEditor()
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                        Text(
                            text = "修改本场用杆",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = palette.border)
                }

                // 中间表单滚动区
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when {
                        editor.itemsLoading -> {
                            MatchGearMutedLine("加载我的装备...")
                        }
                        editor.itemsError.isNotEmpty() -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = editor.itemsError,
                                    fontSize = 12.sp,
                                    color = palette.textMuted,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "重试",
                                    fontSize = 12.sp,
                                    color = palette.brandStrong,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { scope.launch { model.loadItems() } }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                            }
                        }
                        else -> {
                            val cueOptions = model.cueOptions
                            EditorSectionLabel("球杆")
                            EditorTextOption(
                                title = "不记录",
                                active = editor.draft.cueItemId == 0L,
                                onClick = { model.chooseCue(null) },
                            )
                            cueOptions.forEach { item ->
                                EditorItemOption(
                                    item = item,
                                    active = editor.draft.cueItemId == item.id,
                                    onClick = { model.chooseCue(item) },
                                )
                            }
                            if (cueOptions.isEmpty()) {
                                MatchGearMutedLine("还没有球杆，先到「我的 → 装备」添加。")
                            }

                            EditorSectionLabel("皮头")
                            EditorPartRow(
                                title = "皮头",
                                product = editor.draft.tipProduct,
                                onPick = { pickPart(GearCategory.TIP) },
                                onClear = { model.clearPart(tip = true) },
                            )

                            EditorSectionLabel("巧克")
                            EditorPartRow(
                                title = "巧克",
                                product = editor.draft.chalkProduct,
                                onPick = { pickPart(GearCategory.CHALK) },
                                onClear = { model.clearPart(tip = false) },
                            )

                            if (model.responseSupportsBreak) {
                                EditorSectionLabel("冲杆")
                                EditorTextOption(
                                    title = "不记录",
                                    active = editor.draft.breakItemId == 0L,
                                    onClick = { model.chooseBreak(null) },
                                )
                                model.breakOptions.forEach { item ->
                                    EditorItemOption(
                                        item = item,
                                        active = editor.draft.breakItemId == item.id,
                                        onClick = { model.chooseBreak(item) },
                                    )
                                }
                            }
                        }
                    }
                }

                // 底部保存栏
                HorizontalDivider(thickness = 1.dp, color = palette.border)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.card)
                        .padding(16.dp),
                ) {
                    AppPrimaryButton(
                        text = if (editor.saving) "保存中..." else "保存",
                        enabled = !editor.saving && !editor.itemsLoading,
                        onClick = {
                            scope.launch {
                                val errorMessage = model.save()
                                if (errorMessage != null) {
                                    toast.show(errorMessage)
                                } else {
                                    toast.show("已保存")
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorSectionLabel(title: String) {
    val palette = LocalAppPalette.current
    Text(
        text = title,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.textSecondary,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun EditorTextOption(
    title: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) palette.brandTint else palette.subtle)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            color = palette.textPrimary,
        )
    }
}

@Composable
private fun EditorItemOption(
    item: GearItemInfo,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) palette.brandTint else palette.subtle)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MatchGearThumb(
            subject = GearMatchRow.Subject.Item(item),
            modifier = Modifier.size(44.dp),
        )
        Text(
            text = GearDisplayRules.itemTitle(item),
            fontSize = 13.sp,
            color = palette.textPrimary,
            modifier = Modifier.weight(1f),
        )
        if (item.status == GearItemStatus.RETIRED.rawValue) {
            Text(
                text = "已退役",
                fontSize = 10.sp,
                color = palette.textMuted,
            )
        }
    }
}

@Composable
private fun EditorPartRow(
    title: String,
    product: GearProductInfo?,
    onPick: () -> Unit,
    onClear: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val valueText = if (product == null) "未设置" else GearDisplayRules.productTitle(product)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(palette.subtle)
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$title$valueText"
            },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = valueText,
            fontSize = 13.sp,
            color = if (product == null) palette.textMuted else palette.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (product == null) "选择" else "更换",
            fontSize = 13.sp,
            color = palette.brandStrong,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onPick)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
        if (product != null) {
            Text(
                text = "清除",
                fontSize = 13.sp,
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
private fun MatchGearMutedLine(text: String) {
    val palette = LocalAppPalette.current
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = palette.textMuted,
        )
        Spacer(modifier = Modifier.weight(1f))
    }
}

/** 装备缩略图：复用 `GearImageView`，目录图缺失或加载失败时回落到按类别选出的默认图。 */
@Composable
private fun MatchGearThumb(
    subject: GearMatchRow.Subject,
    modifier: Modifier = Modifier,
) {
    val source = when (subject) {
        is GearMatchRow.Subject.Item -> GearImageSource.fromItem(subject.item)
        is GearMatchRow.Subject.Product -> GearImageSource.fromProduct(subject.product)
    }
    GearImageView(
        source = source,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .clearAndSetSemantics {},
    )
}
