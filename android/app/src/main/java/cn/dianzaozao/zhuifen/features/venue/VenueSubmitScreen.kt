package cn.dianzaozao.zhuifen.features.venue

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.platform.LocationError
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 添加球馆页，1:1 复刻 iOS `VenueSubmitView.swift`。
 * 位置选择采用零第三方地图 SDK 方案：一键系统定位 + 后端 `/api/venue/reverse-region` 自动识别省市区 +
 * 三级 `/api/venue/areas` 联动选择 + 详细地址与 GCJ-02 坐标确认。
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
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, model) {
        model ?: VenueSubmitModel(session = session)
    }
    val identity by session.identity.collectAsState()
    val uiState by activeModel.state.collectAsState()

    var isAreaPickerPresented by remember { mutableStateOf(false) }
    var isLocationPickerPresented by remember { mutableStateOf(false) }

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
                        VenueSubmitLocationField(
                            uiState = uiState,
                            palette = palette,
                            onPickLocation = { isLocationPickerPresented = true },
                            onClearLocation = { activeModel.clearLocation() },
                        )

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
                onSubmit = { scope.launch { activeModel.submit() } },
            )
        }
    }

    if (isAreaPickerPresented) {
        VenueAreaPickerSheet(
            model = activeModel,
            onDismiss = { isAreaPickerPresented = false },
        )
    }

    if (isLocationPickerPresented) {
        VenueLocationPickerSheet(
            initial = uiState.form.location,
            location = location,
            toast = toast,
            onDismiss = { isLocationPickerPresented = false },
            onConfirm = { picked ->
                isLocationPickerPresented = false
                scope.launch { activeModel.applyPickedLocation(picked) }
            },
        )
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
private fun VenueSubmitLocationField(
    uiState: VenueSubmitModel.UiState,
    palette: AppPalette,
    onPickLocation: () -> Unit,
    onClearLocation: () -> Unit,
) {
    val picked = uiState.form.location
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "定位选点",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.textPrimary,
            )
            if (picked == null) {
                Text(
                    text = "推荐",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textSecondary,
                )
            }
        }

        if (picked != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.subtle)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = picked.name.ifEmpty { "已选位置" },
                        fontSize = 13.sp,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = picked.address.ifEmpty {
                        String.format(Locale.US, "GCJ-02 %.5f, %.5f", picked.latitude, picked.longitude)
                    }
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = "重新选择",
                    fontSize = 12.sp,
                    color = palette.brandStrong,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = !uiState.isSubmitting, role = Role.Button, onClick = onPickLocation)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
                Text(
                    text = "清除",
                    fontSize = 12.sp,
                    color = palette.textMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = !uiState.isSubmitting, role = Role.Button, onClick = onClearLocation)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.subtle)
                    .clickable(enabled = !uiState.isSubmitting, role = Role.Button, onClick = onPickLocation)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "获取定位后自动识别地区并记录坐标",
                    fontSize = 14.sp,
                    color = palette.textMuted,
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

        if (uiState.locationFieldHint.isNotEmpty()) {
            Text(
                text = uiState.locationFieldHint,
                fontSize = 11.sp,
                color = if (uiState.isResolvingLocationRegion) palette.brandStrong else palette.textMuted,
            )
        }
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

/**
 * 零第三方地图 SDK 的球馆位置选择弹层：
 * 支持一键获取当前系统定位（自动转换 GCJ-02），并可补充地点名称、详细地址或手动调整经纬度；
 * 确认后交由 [VenueSubmitModel.applyPickedLocation] 自动经 `/api/venue/reverse-region` 与 `/api/venue/areas` 识别省市区。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VenueLocationPickerSheet(
    initial: PickedLocation?,
    location: LocationProviding,
    toast: ToastCenter,
    onDismiss: () -> Unit,
    onConfirm: (PickedLocation) -> Unit,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var nameText by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var addressText by remember(initial) { mutableStateOf(initial?.address.orEmpty()) }
    var latText by remember(initial) {
        mutableStateOf(initial?.let { String.format(Locale.US, "%.6f", it.latitude) }.orEmpty())
    }
    var lonText by remember(initial) {
        mutableStateOf(initial?.let { String.format(Locale.US, "%.6f", it.longitude) }.orEmpty())
    }
    var isLocating by remember { mutableStateOf(false) }
    var locationHint by remember { mutableStateOf("") }

    val doLocate: () -> Unit = {
        scope.launch {
            isLocating = true
            locationHint = "正在获取当前定位..."
            try {
                val coord = location.currentLocation()
                latText = String.format(Locale.US, "%.6f", coord.latitude)
                lonText = String.format(Locale.US, "%.6f", coord.longitude)
                locationHint = "已获取当前 GCJ-02 坐标，确认后将自动识别省市区"
            } catch (error: LocationError) {
                locationHint = when (error) {
                    LocationError.Denied -> "未授予系统定位权限，请开启权限或手动填写坐标"
                    LocationError.Unavailable -> "暂时无法获取当前位置，请稍后重试"
                }
            } catch (_: Throwable) {
                locationHint = "暂时无法获取当前位置，请稍后重试"
            } finally {
                isLocating = false
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        doLocate()
    }

    val requestLocationWithPermission: () -> Unit = {
        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (fineGranted || coarseGranted) {
            doLocate()
        } else {
            runCatching {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ),
                )
            }.onFailure { doLocate() }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.card,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "确认球馆位置（GCJ-02）",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )

            AppSecondaryButton(
                onClick = requestLocationWithPermission,
                enabled = !isLocating,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isLocating) {
                        CircularProgressIndicator(
                            color = palette.brandStrong,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = null,
                            tint = palette.brandStrong,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = if (isLocating) "定位中..." else "一键获取当前定位",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.brandStrong,
                    )
                }
            }

            if (locationHint.isNotEmpty()) {
                Text(
                    text = locationHint,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VenuePickerInput(
                    label = "纬度（GCJ-02）",
                    value = latText,
                    placeholder = "如 22.540796",
                    keyboardType = KeyboardType.Decimal,
                    palette = palette,
                    onValueChange = { latText = it },
                    modifier = Modifier.weight(1f),
                )
                VenuePickerInput(
                    label = "经度（GCJ-02）",
                    value = lonText,
                    placeholder = "如 113.917176",
                    keyboardType = KeyboardType.Decimal,
                    palette = palette,
                    onValueChange = { lonText = it },
                    modifier = Modifier.weight(1f),
                )
            }

            VenuePickerInput(
                label = "地点名称（可选）",
                value = nameText,
                placeholder = "如 星轨台球俱乐部",
                keyboardType = KeyboardType.Text,
                palette = palette,
                onValueChange = { nameText = it },
                modifier = Modifier.fillMaxWidth(),
            )

            VenuePickerInput(
                label = "详细地址（可选）",
                value = addressText,
                placeholder = "可含省市区，确认后自动识别地区",
                keyboardType = KeyboardType.Text,
                palette = palette,
                onValueChange = { addressText = it },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(4.dp))

            AppPrimaryButton(
                text = "确认位置",
                onClick = {
                    val lat = latText.trim().toDoubleOrNull()
                    val lon = lonText.trim().toDoubleOrNull()
                    val picked = VenueSubmitRules.normalizePickedLocation(
                        latitude = lat,
                        longitude = lon,
                        name = nameText,
                        address = addressText,
                    )
                    if (picked == null) {
                        toast.show("请先获取定位或输入有效的经纬度")
                    } else {
                        onConfirm(picked)
                    }
                },
            )

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun VenuePickerInput(
    label: String,
    value: String,
    placeholder: String,
    keyboardType: KeyboardType,
    palette: AppPalette,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
            shape = RoundedCornerShape(8.dp),
            color = palette.subtle,
            border = BorderStroke(1.dp, palette.border),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 13.sp,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    textStyle = TextStyle(
                        fontSize = 13.sp,
                        color = palette.textPrimary,
                    ),
                    cursorBrush = SolidColor(palette.brandStrong),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
