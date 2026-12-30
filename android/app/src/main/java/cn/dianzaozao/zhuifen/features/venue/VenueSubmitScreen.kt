package cn.dianzaozao.zhuifen.features.venue

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.PermissionPurpose
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.components.openAppSettings
import cn.dianzaozao.zhuifen.ui.components.rememberPermissionRequester
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 添加球馆页，1:1 复刻 iOS `VenueSubmitView.swift`：
 * 表单只填名称、三级 `/api/venue/areas` 地区与详细地址，提交时确认在店内后取当前精确位置作为球馆坐标。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VenueSubmitScreen(
    session: SessionStore,
    location: LocationProviding,
    toast: ToastCenter,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: VenueSubmitModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, location, model) {
        model ?: VenueSubmitModel(session = session, location = location)
    }
    val identity by session.identity.collectAsState()
    val uiState by activeModel.state.collectAsState()

    var isAreaPickerPresented by remember { mutableStateOf(false) }

    val positionPermissionRequester = rememberPermissionRequester(
        purpose = PermissionPurpose.VENUE_POSITION,
    ) { granted ->
        if (granted) {
            scope.launch { activeModel.confirmInVenueAndSubmit() }
        } else {
            toast.show("位置信息权限未开启，无法添加球馆")
        }
    }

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

    LaunchedEffect(uiState.notice) {
        val message = uiState.notice ?: return@LaunchedEffect
        toast.show(message)
        activeModel.clearNotice()
    }

    LaunchedEffect(uiState.didSubmit) {
        if (!uiState.didSubmit) return@LaunchedEffect
        delay(1_500L)
        onBack()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        VenueTopBar(title = "添加球馆", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后添加球馆",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier.weight(1f),
            )
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VenueSubmitIntroCard(
                    intro = uiState.intro,
                    palette = palette,
                )

                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        VenueSubmitTextField(
                            title = "球馆名称",
                            value = uiState.form.name,
                            placeholder = "例如：星轨台球俱乐部",
                            maxLength = VenueSubmitModel.MAX_NAME_LENGTH,
                            isComplete = uiState.isNameValid,
                            showValidation = uiState.showValidation,
                            enabled = !uiState.isSubmitting,
                            palette = palette,
                            onValueChange = { activeModel.updateName(it) },
                        )

                        VenueSubmitRegionField(
                            uiState = uiState,
                            palette = palette,
                            onOpenPicker = { isAreaPickerPresented = true },
                        )

                        VenueSubmitTextField(
                            title = "详细地址",
                            value = uiState.form.address,
                            placeholder = "请输入门牌号、楼层等详细地址",
                            maxLength = VenueSubmitModel.MAX_ADDRESS_LENGTH,
                            isComplete = uiState.isAddressValid,
                            showValidation = uiState.showValidation,
                            enabled = !uiState.isSubmitting,
                            palette = palette,
                            onValueChange = { activeModel.updateAddress(it) },
                        )
                    }
                }
            }

            VenueSubmitBottomBar(
                uiState = uiState,
                palette = palette,
                onSubmit = { activeModel.requestSubmit() },
            )
        }
    }

    if (isAreaPickerPresented) {
        VenueAreaPickerSheet(
            model = activeModel,
            onDismiss = { isAreaPickerPresented = false },
        )
    }

    when (val dialog = uiState.activeDialog) {
        VenueSubmitModel.SubmitDialog.ConfirmInVenue -> {
            AlertDialog(
                onDismissRequest = { activeModel.dismissDialog() },
                containerColor = palette.card,
                title = {
                    Text(
                        text = "你在球馆里吗？",
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                },
                text = {
                    Text(
                        text = "提交后会把你现在的位置保存为球馆坐标。",
                        color = palette.textSecondary,
                    )
                },
                dismissButton = {
                    TextButton(onClick = { activeModel.dismissDialog() }) {
                        Text("还没到店", color = palette.textSecondary)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            activeModel.dismissDialog()
                            positionPermissionRequester.request()
                        },
                    ) {
                        Text("我在店里", fontWeight = FontWeight.SemiBold, color = palette.brandStrong)
                    }
                },
            )
        }

        is VenueSubmitModel.SubmitDialog.InaccurateLocation -> {
            AlertDialog(
                onDismissRequest = { activeModel.dismissDialog() },
                containerColor = palette.card,
                title = {
                    Text(
                        text = "定位不够准",
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                },
                text = {
                    Text(
                        text = "误差约 ${dialog.errorMeters} 米。请到门口或窗边再试，并确认系统设置里的「精确位置」已打开。",
                        color = palette.textSecondary,
                    )
                },
                dismissButton = {
                    TextButton(onClick = { activeModel.dismissDialog() }) {
                        Text("知道了", color = palette.textSecondary)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            activeModel.dismissDialog()
                            openAppSettings(context)
                        },
                    ) {
                        Text("去设置", fontWeight = FontWeight.SemiBold, color = palette.brandStrong)
                    }
                },
            )
        }

        null -> Unit
    }
}

@Composable
private fun VenueSubmitIntroCard(
    intro: VenueSubmitIntro,
    palette: AppPalette,
) {
    val gradient = Brush.linearGradient(
        colors = palette.heroColors,
        start = Offset.Zero,
        end = Offset.Infinite,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(gradient)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (intro.title.isNotEmpty()) {
            Text(
                text = intro.title,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
        Text(
            text = intro.desc,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = Color.White.copy(alpha = 0.82f),
        )
    }
}

@Composable
private fun VenueSubmitRegionField(
    uiState: VenueSubmitModel.UiState,
    palette: AppPalette,
    onOpenPicker: () -> Unit,
) {
    val isMissing = uiState.showValidation && !uiState.isRegionValid
    val enabled = !uiState.isSubmitting && !(uiState.isLoadingAreas && !uiState.isAreaReady)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        VenueSubmitFieldLabel(
            title = "地区",
            isComplete = uiState.isRegionValid,
            palette = palette,
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = enabled, role = Role.Button, onClick = onOpenPicker),
            shape = RoundedCornerShape(8.dp),
            color = palette.subtle,
            border = BorderStroke(1.dp, if (isMissing) AppTheme.danger else palette.border),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = uiState.form.regionText.ifEmpty { uiState.regionPlaceholder },
                    fontSize = 14.sp,
                    color = if (uiState.form.regionText.isEmpty()) palette.textMuted else palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "›",
                    fontSize = 16.sp,
                    color = palette.textMuted,
                )
            }
        }
    }
}

@Composable
private fun VenueSubmitTextField(
    title: String,
    value: String,
    placeholder: String,
    maxLength: Int,
    isComplete: Boolean,
    showValidation: Boolean,
    enabled: Boolean,
    palette: AppPalette,
    onValueChange: (String) -> Unit,
) {
    val isMissing = showValidation && !isComplete
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        VenueSubmitFieldLabel(
            title = title,
            isComplete = isComplete,
            palette = palette,
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
            shape = RoundedCornerShape(8.dp),
            color = palette.subtle,
            border = BorderStroke(1.dp, if (isMissing) AppTheme.danger else palette.border),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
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
                    enabled = enabled,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        color = palette.textPrimary,
                    ),
                    cursorBrush = SolidColor(palette.brandStrong),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = title },
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "${value.length}/$maxLength",
                fontSize = 11.sp,
                color = palette.textMuted,
            )
        }
    }
}

@Composable
private fun VenueSubmitFieldLabel(
    title: String,
    isComplete: Boolean,
    palette: AppPalette,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.textPrimary,
        )
        if (!isComplete) {
            Text(
                text = "必填",
                fontSize = 11.sp,
                color = palette.brandStrong,
            )
        }
    }
}

@Composable
private fun VenueSubmitBottomBar(
    uiState: VenueSubmitModel.UiState,
    palette: AppPalette,
    onSubmit: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.card)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 1.dp, color = palette.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.barCopy.title.isNotEmpty() || uiState.barCopy.tip.isNotEmpty()) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (uiState.barCopy.title.isNotEmpty()) {
                        Text(
                            text = uiState.barCopy.title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (uiState.barCopy.tip.isNotEmpty()) {
                        Text(
                            text = uiState.barCopy.tip,
                            fontSize = 11.sp,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            Surface(
                modifier = Modifier
                    .height(40.dp)
                    .alpha(if (uiState.isSubmitting) 0.5f else 1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !uiState.isSubmitting, role = Role.Button, onClick = onSubmit),
                shape = RoundedCornerShape(10.dp),
                color = AppTheme.primary,
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (uiState.isSubmitting) "提交中..." else "添加球馆",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppTheme.onPrimary,
                    )
                }
            }
        }
    }
}

/** 省 / 市 / 区三列联动选择弹层，切换上级后经 `/api/venue/areas` 懒加载下级。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VenueAreaPickerSheet(
    model: VenueSubmitModel,
    onDismiss: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val uiState by model.state.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val columnLabels = listOf("省份", "城市", "区县")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.card,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "取消",
                    fontSize = 14.sp,
                    color = palette.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "选择地区",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "确定",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button) {
                            scope.launch {
                                model.confirmAreaSelection()
                                onDismiss()
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }

            HorizontalDivider(thickness = 1.dp, color = palette.border)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp),
            ) {
                for (column in 0 until 3) {
                    val options = uiState.columns.getOrNull(column).orEmpty()
                    val selectedIdx = uiState.columnIndexes.getOrElse(column) { 0 }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Text(
                            text = columnLabels[column],
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.textMuted,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.subtle)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            itemsIndexed(options) { index, option ->
                                val isSelected = index == selectedIdx
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (isSelected) palette.brandTint else Color.Transparent)
                                        .clickable {
                                            scope.launch {
                                                model.selectAreaColumn(column, index)
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = option.name,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) palette.brandStrong else palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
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
