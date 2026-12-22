package cn.dianzaozao.zhuifen.features.venue

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.CdnAsset
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 球馆列表页，1:1 复刻 iOS `VenueListView.swift`。
 * 含无拼接顶部定位条、附近/全部两段切换、卡片骨架屏、分页加载与贡献引导空态。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VenueListScreen(
    session: SessionStore,
    location: LocationProviding,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: VenueListModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, location, model) {
        model ?: VenueListModel(session = session, location = location)
    }
    val identity by session.identity.collectAsState()
    val uiState by activeModel.state.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        scope.launch { activeModel.requestCurrentLocation() }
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
            scope.launch { activeModel.requestCurrentLocation() }
        } else {
            runCatching {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ),
                )
            }.onFailure {
                scope.launch { activeModel.requestCurrentLocation() }
            }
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

    // 从系统设置返回前台后静默复查定位权限，恢复后自动切回附近球馆。
    var hasPausedOnce by remember(activeModel) { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner, activeModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> hasPausedOnce = true
                Lifecycle.Event.ON_RESUME -> {
                    if (hasPausedOnce) {
                        hasPausedOnce = false
                        scope.launch { activeModel.handleForegroundReturn() }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        VenueTopBar(title = "球馆", onBack = onBack)

        VenueListTopArea(
            uiState = uiState,
            palette = palette,
            onRequestLocation = requestLocationWithPermission,
            onOpenSubmit = { navigator.open(AppRoute.VenueSubmit) },
            onSwitchMode = { mode -> scope.launch { activeModel.switchMode(mode) } },
        )

        uiState.locationBanner?.let { banner ->
            VenueLocationBanner(
                banner = banner,
                palette = palette,
                onAction = {
                    if (uiState.locationStatus == VenueListModel.LocationStatus.DENIED) {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null),
                        )
                        runCatching { context.startActivity(intent) }
                            .onFailure { requestLocationWithPermission() }
                    } else {
                        requestLocationWithPermission()
                    }
                },
            )
        }

        val phase = uiState.phase
        when {
            phase is VenueListModel.Phase.Idle ||
                (phase is VenueListModel.Phase.Loading && uiState.items.isEmpty()) -> {
                VenueListSkeleton(
                    palette = palette,
                    modifier = Modifier.weight(1f),
                )
            }

            phase is VenueListModel.Phase.Failed -> {
                val feedback = phase.failure.feedback(resource = "球馆列表")
                StateMessageView(
                    icon = Icons.Rounded.WarningAmber,
                    title = feedback.title,
                    detail = feedback.description,
                    actionTitle = feedback.actionText,
                    onAction = {
                        if (feedback.retryable) {
                            scope.launch { activeModel.retry() }
                        } else {
                            onBack()
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            phase is VenueListModel.Phase.Empty -> {
                VenueListEmptyState(
                    uiState = uiState,
                    palette = palette,
                    onOpenSubmit = { navigator.open(AppRoute.VenueSubmit) },
                    onSwitchToList = { scope.launch { activeModel.switchMode(VenueListModel.Mode.LIST) } },
                    modifier = Modifier.weight(1f),
                )
            }

            else -> {
                var isPullRefreshing by remember { mutableStateOf(false) }
                PullToRefreshBox(
                    isRefreshing = isPullRefreshing || uiState.isRefreshing,
                    onRefresh = {
                        scope.launch {
                            isPullRefreshing = true
                            try {
                                activeModel.refresh()
                            } finally {
                                isPullRefreshing = false
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        uiState.refreshError?.let { errorMsg ->
                            item(key = "refresh-error") {
                                VenueRefreshBanner(
                                    message = errorMsg,
                                    palette = palette,
                                    onRetry = { scope.launch { activeModel.retry() } },
                                )
                            }
                        }

                        itemsIndexed(
                            items = uiState.items,
                            key = { _, item -> item.id },
                        ) { index, item ->
                            VenueListCard(
                                item = item,
                                palette = palette,
                                onClick = {
                                    navigator.open(
                                        AppRoute.VenueDetail(
                                            id = item.id,
                                            coordinate = uiState.coordinate,
                                        ),
                                    )
                                },
                            )
                            if (index == uiState.items.lastIndex &&
                                uiState.mode == VenueListModel.Mode.LIST &&
                                uiState.hasMore &&
                                !uiState.isLoadingMore
                            ) {
                                LaunchedEffect(item.id, uiState.items.size) {
                                    activeModel.loadMore()
                                }
                            }
                        }

                        if (uiState.mode == VenueListModel.Mode.NEARBY && uiState.items.isNotEmpty()) {
                            item(key = "nearby-guide") {
                                VenueNearbyGuideCard(
                                    palette = palette,
                                    onClick = { navigator.open(AppRoute.VenueSubmit) },
                                )
                            }
                        }

                        if (uiState.isLoadingMore) {
                            item(key = "loading-more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(
                                        color = AppTheme.primary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        uiState.loadMoreError?.let { loadErr ->
                            item(key = "load-more-error") {
                                Text(
                                    text = loadErr,
                                    fontSize = 12.sp,
                                    color = palette.textMuted,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        if (uiState.mode == VenueListModel.Mode.LIST &&
                            uiState.items.isNotEmpty() &&
                            !uiState.hasMore
                        ) {
                            item(key = "no-more") {
                                Text(
                                    text = "没有更多了",
                                    fontSize = 12.sp,
                                    color = palette.textMuted,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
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
private fun VenueListTopArea(
    uiState: VenueListModel.UiState,
    palette: AppPalette,
    onRequestLocation: () -> Unit,
    onOpenSubmit: () -> Unit,
    onSwitchMode: (VenueListModel.Mode) -> Unit,
) {
    val isLocationFailure = uiState.locationStatus == VenueListModel.LocationStatus.DENIED ||
        uiState.locationStatus == VenueListModel.LocationStatus.UNAVAILABLE
    val brandBorder = AppTheme.primary.copy(alpha = 0.24f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (isLocationFailure) palette.subtle else palette.brandTint),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.MyLocation,
                    contentDescription = null,
                    tint = if (isLocationFailure) palette.textMuted else palette.brandStrong,
                    modifier = Modifier.size(13.dp),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = uiState.locationTitle,
                    fontSize = 14.sp,
                    fontWeight = if (isLocationFailure) FontWeight.Medium else FontWeight.SemiBold,
                    color = if (isLocationFailure) palette.textMuted else palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (uiState.locationDetail.isNotEmpty()) {
                    Text(
                        text = uiState.locationDetail,
                        fontSize = 11.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = "重新定位" }
                    .clickable(role = Role.Button, onClick = onRequestLocation),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.size(32.dp),
                    shape = CircleShape,
                    color = palette.brandTint,
                    border = BorderStroke(1.dp, brandBorder),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = palette.brandStrong,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Surface(
                modifier = Modifier
                    .height(32.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenSubmit),
                shape = CircleShape,
                color = palette.brandTint,
                border = BorderStroke(1.dp, brandBorder),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = palette.brandStrong,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "添加球馆",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.brandStrong,
                    )
                }
            }
        }

        // 附近 / 全部 两段切换
        val trackBg = if (palette.isDark) Color(0xFF1A150B) else Color(0xFFEFEAE0)
        val trackBorder = if (palette.isDark) {
            Color(0xFFFFF7E1).copy(alpha = 0.06f)
        } else {
            Color(0xFFE9E2CF).copy(alpha = 0.72f)
        }
        val activeBg = if (palette.isDark) Color(0xFF2B2314) else Color.White
        val activeBorder = if (palette.isDark) {
            Color(0xFFF0C542).copy(alpha = 0.22f)
        } else {
            Color(0xFFE9E2CF).copy(alpha = 0.85f)
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = trackBg,
            border = BorderStroke(1.dp, trackBorder),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (tab in VenueListModel.Mode.entries) {
                    val isActive = uiState.mode == tab
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .semantics { selected = isActive }
                            .clickable(role = Role.Tab) { onSwitchMode(tab) },
                        shape = RoundedCornerShape(9.dp),
                        color = if (isActive) activeBg else Color.Transparent,
                        border = if (isActive) BorderStroke(1.dp, activeBorder) else null,
                        shadowElevation = if (isActive) 1.dp else 0.dp,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = tab.title,
                                fontSize = 13.sp,
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isActive) palette.brandStrong else palette.textSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VenueLocationBanner(
    banner: VenueListModel.LocationBanner,
    palette: AppPalette,
    onAction: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = palette.brandTint,
        border = BorderStroke(1.dp, AppTheme.primary.copy(alpha = 0.24f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = palette.brandStrong,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = banner.text,
                fontSize = 12.sp,
                color = palette.textSecondary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = banner.actionTitle,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun VenueListCard(
    item: VenueInfo,
    palette: AppPalette,
    onClick: () -> Unit,
) {
    val cardBorder = venueCardBorder(palette)
    val thumbGradient = Brush.linearGradient(
        colors = if (palette.isDark) {
            listOf(Color(0xFF2C2414), Color(0xFF221B0E))
        } else {
            listOf(Color(0xFFEFE5C8), Color(0xFFE4D6B0))
        },
        start = Offset.Zero,
        end = Offset.Infinite,
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = palette.card,
        border = BorderStroke(1.dp, cardBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Surface(
                modifier = Modifier.size(76.dp),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, cardBorder),
            ) {
                RemoteImage(
                    url = item.images.firstOrNull()?.let { CdnAsset.urlFor(it) },
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(thumbGradient),
                            contentAlignment = Alignment.Center,
                        ) {
                            PoolTableGlyph(
                                color = palette.brandStrong,
                                modifier = Modifier.size(width = 40.dp, height = 28.dp),
                            )
                        }
                    },
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = item.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (VenueDistance.isVisible(item.distance) && item.distance != null) {
                        Text(
                            text = VenueDistance.format(item.distance),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            color = palette.brandStrong,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = item.address,
                        fontSize = 12.sp,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (item.tableCount > 0 || item.priceRange.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (item.tableCount > 0) {
                            VenueMetaTag(text = "${item.tableCount} 台", palette = palette, borderColor = cardBorder)
                        }
                        if (item.priceRange.isNotEmpty()) {
                            VenueMetaTag(text = item.priceRange, palette = palette, borderColor = cardBorder)
                        }
                    }
                }

                if (item.checkinCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Group,
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = "${item.checkinCount} 人次签到",
                            fontSize = 11.5.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            color = palette.textMuted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VenueMetaTag(
    text: String,
    palette: AppPalette,
    borderColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = palette.subtle,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = palette.textSecondary,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun VenueNearbyGuideCard(
    palette: AppPalette,
    onClick: () -> Unit,
) {
    val strokeColor = AppTheme.primary.copy(alpha = 0.30f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .drawBehind {
                val strokeWidth = 1.dp.toPx()
                val radius = 14.dp.toPx()
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
                    size = Size(size.width - strokeWidth, size.height - strokeWidth),
                    cornerRadius = CornerRadius(radius, radius),
                    style = Stroke(
                        width = strokeWidth,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(4.dp.toPx(), 3.dp.toPx()),
                        ),
                    ),
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "没找到常玩的球馆？",
            fontSize = 13.sp,
            color = palette.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "添加球馆 ›",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.brandStrong,
        )
    }
}

@Composable
private fun VenueListSkeleton(
    palette: AppPalette,
    modifier: Modifier = Modifier,
) {
    val cardBorder = venueCardBorder(palette)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(3) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = palette.card,
                border = BorderStroke(1.dp, cardBorder),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.subtle),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 76.dp)
                                .height(14.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.subtle),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 28.dp)
                                .height(11.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(palette.subtle),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(width = 42.dp, height = 18.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.subtle),
                            )
                            Box(
                                modifier = Modifier
                                    .size(width = 68.dp, height = 18.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.subtle),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VenueListEmptyState(
    uiState: VenueListModel.UiState,
    palette: AppPalette,
    onOpenSubmit: () -> Unit,
    onSwitchToList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardBorder = venueCardBorder(palette)
    val brandBorder = AppTheme.primary.copy(alpha = 0.24f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 32.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 雷达同心圆空态徽章
        Box(
            modifier = Modifier.size(88.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = CircleShape,
                color = AppTheme.primary.copy(alpha = if (palette.isDark) 0.05f else 0.065f),
                border = BorderStroke(1.dp, brandBorder),
            ) {}
            Surface(
                modifier = Modifier.size(62.dp),
                shape = CircleShape,
                color = AppTheme.primary.copy(alpha = if (palette.isDark) 0.095f else 0.115f),
                border = BorderStroke(1.dp, brandBorder),
            ) {}
            Surface(
                modifier = Modifier.size(38.dp),
                shape = CircleShape,
                color = AppTheme.primary.copy(alpha = if (palette.isDark) 0.15f else 0.18f),
                border = BorderStroke(1.dp, brandBorder),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = null,
                        tint = palette.brandStrong,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Text(
            text = uiState.emptyTitle,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            modifier = Modifier.padding(top = 16.dp),
        )

        if (uiState.emptyDetail.isNotEmpty()) {
            Text(
                text = uiState.emptyDetail,
                fontSize = 12.5.sp,
                color = palette.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(max = 240.dp)
                    .padding(top = 6.dp),
            )
        }

        if (uiState.mode == VenueListModel.Mode.NEARBY) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp),
                shape = RoundedCornerShape(16.dp),
                color = palette.card,
                border = BorderStroke(1.dp, cardBorder),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    AppPrimaryButton(
                        text = "添加球馆",
                        onClick = onOpenSubmit,
                    )
                }
            }
            Text(
                text = "查看全部球馆",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onSwitchToList)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        } else {
            Spacer(modifier = Modifier.height(20.dp))
            AppPillButton(
                text = "添加球馆",
                onClick = onOpenSubmit,
            )
        }
    }
}

@Composable
private fun VenueRefreshBanner(
    message: String,
    palette: AppPalette,
    onRetry: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = palette.subtle,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

/** 球馆无图卡片占位用的线性球桌图形（6 袋口 + 2 颗球），1:1 复刻 iOS `PoolTableGlyph`。 */
@Composable
internal fun PoolTableGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val outerStroke = 1.5.dp.toPx()
        val innerStroke = 1.dp.toPx()
        val ballStroke = 1.2.dp.toPx()
        val inset = 4.dp.toPx()

        drawRoundRect(
            color = color,
            topLeft = Offset(outerStroke / 2f, outerStroke / 2f),
            size = Size(w - outerStroke, h - outerStroke),
            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
            style = Stroke(width = outerStroke),
        )

        drawRoundRect(
            color = color.copy(alpha = 0.65f),
            topLeft = Offset(inset, inset),
            size = Size((w - inset * 2f).coerceAtLeast(0f), (h - inset * 2f).coerceAtLeast(0f)),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            style = Stroke(width = innerStroke),
        )

        val pocketRadius = 1.8.dp.toPx()
        val p45 = 4.5.dp.toPx()
        val p36 = 3.6.dp.toPx()
        val pockets = listOf(
            Offset(p45, p45),
            Offset(w / 2f, p36),
            Offset(w - p45, p45),
            Offset(p45, h - p45),
            Offset(w / 2f, h - p36),
            Offset(w - p45, h - p45),
        )
        for (center in pockets) {
            drawCircle(color = color, radius = pocketRadius, center = center)
        }

        val ballRadius = 2.5.dp.toPx()
        drawCircle(
            color = color,
            radius = ballRadius,
            center = Offset(w * 0.34f, h * 0.50f),
            style = Stroke(width = ballStroke),
        )
        val secondBall = Offset(w * 0.66f, h * 0.43f)
        drawCircle(
            color = color.copy(alpha = 0.32f),
            radius = ballRadius,
            center = secondBall,
        )
        drawCircle(
            color = color,
            radius = ballRadius,
            center = secondBall,
            style = Stroke(width = ballStroke),
        )
    }
}

internal fun venueCardBorder(palette: AppPalette): Color =
    if (palette.isDark) Color(0xFFF0C542).copy(alpha = 0.10f) else Color(0xFFECE5D5)

@Composable
internal fun VenueTopBar(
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
