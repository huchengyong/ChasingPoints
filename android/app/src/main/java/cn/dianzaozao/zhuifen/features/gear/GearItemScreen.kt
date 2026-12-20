package cn.dianzaozao.zhuifen.features.gear

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppDangerButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import java.util.UUID
import kotlinx.coroutines.launch

/**
 * 装备详情页，对应小程序 `subPages/gear/item.vue` 与 iOS `GearItemView.swift`。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GearItemScreen(
    session: SessionStore,
    store: GearStore,
    itemId: Long,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: GearItemModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val identity by session.identity.collectAsState()
    val resolvedModel = remember(model, session, store, itemId) {
        model ?: GearItemModel(session = session, store = store, itemId = itemId)
    }
    val state by resolvedModel.state.collectAsState()
    var confirmingRetire by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }

    LaunchedEffect(resolvedModel, identity) {
        resolvedModel.onAppear()
    }

    fun pickPart(category: GearCategory) {
        val token = UUID.randomUUID().toString()
        store.beginPick(token = token) { product ->
            scope.launch {
                val outcome = resolvedModel.setPart(category = category, product = product)
                outcome.message?.let { toast.show(it) }
            }
        }
        navigator.open(AppRoute.GearAdd(category = category.rawValue, pickToken = token))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        GearTopBar(title = "装备详情", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "请登录后查看装备",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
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
                    state.data != null && state.item == null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp),
                        ) {
                            StateMessageView(
                                icon = Icons.Rounded.Info,
                                title = "装备不存在",
                                detail = "这件装备可能已经被删除。",
                                actionTitle = "返回",
                                onAction = onBack,
                            )
                        }
                    }
                    state.item != null -> {
                        val item = state.item!!

                        if (state.refreshFailure != null) {
                            GearRefreshBanner(
                                message = state.refreshFailure!!.description,
                                onRetry = { scope.launch { resolvedModel.retry() } },
                            )
                        }

                        if (state.justAdded && state.isCue) {
                            val bannerShape = RoundedCornerShape(8.dp)
                            Text(
                                text = "已添加。给这根杆设置现在装的皮头和巧克，对局会按它们记录。",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = palette.textPrimary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(bannerShape)
                                    .background(palette.brandTint)
                                    .border(1.dp, AppTheme.primary, bannerShape)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }

                        // 主图卡
                        AppCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(14.dp),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                GearImageView(
                                    source = GearImageSource.fromItem(item),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp)
                                        .clip(RoundedCornerShape(14.dp)),
                                )
                                Text(
                                    text = state.title,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 14.dp),
                                )
                                if (state.subtitle.isNotEmpty() || state.retired) {
                                    Row(
                                        modifier = Modifier.padding(top = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (state.subtitle.isNotEmpty()) {
                                            Text(
                                                text = state.subtitle,
                                                fontSize = 11.sp,
                                                color = palette.brandStrong,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(palette.brandTint)
                                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                                            )
                                        }
                                        if (state.retired) {
                                            Text(
                                                text = "已退役",
                                                fontSize = 11.sp,
                                                color = palette.textSecondary,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(palette.subtle)
                                                    .border(1.dp, palette.border, CircleShape)
                                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (item.unlisted) {
                            GearNoticeCard(
                                title = "未收录型号",
                                text = "你填写的名称只有你自己能看到，其他人会看到「未收录型号」。型号被收录后，这里会自动换成正式的名称、规格和图片。",
                            )
                        }

                        if (state.specs.isNotEmpty()) {
                            AppCard(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(14.dp),
                            ) {
                                GearCardHead(title = "官方规格", caption = "以品牌公布为准")
                                state.specs.forEach { spec ->
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = palette.border,
                                        modifier = Modifier.padding(top = 9.dp),
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = spec.label,
                                            fontSize = 13.sp,
                                            color = palette.textSecondary,
                                        )
                                        Spacer(modifier = Modifier.weight(1f))
                                        Text(
                                            text = spec.value,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.textPrimary,
                                        )
                                    }
                                }
                            }
                        }

                        if (state.isCue) {
                            AppCard(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(14.dp),
                            ) {
                                GearCardHead(title = "皮头与巧克", caption = "对局会记录当时装的组合")
                                state.parts.forEach { part ->
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = palette.border,
                                        modifier = Modifier.padding(top = 9.dp),
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        GearImageView(
                                            source = part.subject,
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(8.dp)),
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Text(
                                                text = part.label,
                                                fontSize = 11.sp,
                                                color = palette.textMuted,
                                            )
                                            Text(
                                                text = part.text,
                                                fontSize = 14.sp,
                                                fontWeight = if (part.product == null) FontWeight.Normal else FontWeight.SemiBold,
                                                color = if (part.product == null) palette.textMuted else palette.textPrimary,
                                            )
                                        }
                                        Column(
                                            horizontalAlignment = Alignment.End,
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = if (part.product == null) "选择" else "更换",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = palette.brandStrong,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable(enabled = !state.isBusy) { pickPart(part.category) }
                                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                            )
                                            if (part.product != null) {
                                                Text(
                                                    text = "清除",
                                                    fontSize = 13.sp,
                                                    color = palette.textMuted,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .clickable(enabled = !state.isBusy) {
                                                            scope.launch {
                                                                val outcome = resolvedModel.setPart(part.category, null)
                                                                outcome.message?.let { toast.show(it) }
                                                            }
                                                        }
                                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier.padding(top = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "找不到你用的皮头或巧克？",
                                        fontSize = 11.sp,
                                        color = palette.textMuted,
                                    )
                                    Text(
                                        text = "告诉我们，我们会尽快收录。",
                                        fontSize = 11.sp,
                                        color = palette.brandStrong,
                                        modifier = Modifier.clickable {
                                            navigator.open(AppRoute.Feedback(prefill = null))
                                        },
                                    )
                                }
                            }
                        }

                        if (state.mainRows.isNotEmpty()) {
                            AppCard(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(14.dp),
                            ) {
                                GearCardHead(title = "设为主力", caption = "对局完成时自动记录这件装备")
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 10.dp),
                                ) {
                                    state.mainRows.forEach { row ->
                                        GearChip(
                                            title = row.label,
                                            isActive = row.active,
                                            enabled = !state.isBusy,
                                            onClick = {
                                                scope.launch {
                                                    val outcome = resolvedModel.toggleMain(row)
                                                    outcome.message?.let { toast.show(it) }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        } else if (state.retired && (state.isCue || item.category == GearCategory.BREAK_JUMP.rawValue)) {
                            GearNoticeCard(
                                text = "退役的装备不能设为主力。恢复使用后可以重新设置。",
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppSecondaryButton(
                                text = if (state.retired) "恢复使用" else "退役",
                                enabled = !state.isBusy,
                                onClick = {
                                    if (state.retired) {
                                        scope.launch {
                                            val outcome = resolvedModel.toggleRetire()
                                            outcome.message?.let { toast.show(it) }
                                        }
                                    } else {
                                        confirmingRetire = true
                                    }
                                },
                            )
                            AppDangerButton(
                                text = "删除装备",
                                enabled = !state.isBusy,
                                onClick = { confirmingDelete = true },
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmingRetire) {
        AlertDialog(
            onDismissRequest = { confirmingRetire = false },
            containerColor = palette.card,
            title = {
                Text(text = "退役这件装备？", color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Text(
                    text = "退役后它会收进「已退役」，并取消它的主力设置；历史对局的记录不受影响。",
                    color = palette.textSecondary,
                )
            },
            dismissButton = {
                TextButton(onClick = { confirmingRetire = false }) {
                    Text(text = "取消", color = palette.textSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingRetire = false
                        scope.launch {
                            val outcome = resolvedModel.toggleRetire()
                            outcome.message?.let { toast.show(it) }
                        }
                    },
                ) {
                    Text(text = "退役", color = palette.brandStrong, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            containerColor = palette.card,
            title = {
                Text(text = "删除这件装备？", color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Text(
                    text = "删除后不再出现在你的装备列表里；已经记录的历史对局仍会显示它。",
                    color = palette.textSecondary,
                )
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = false }) {
                    Text(text = "取消", color = palette.textSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingDelete = false
                        scope.launch {
                            val outcome = resolvedModel.delete()
                            outcome.message?.let { toast.show(it) }
                            if (outcome.succeeded) {
                                onBack()
                            }
                        }
                    },
                ) {
                    Text(text = "删除", color = palette.danger, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }
}
