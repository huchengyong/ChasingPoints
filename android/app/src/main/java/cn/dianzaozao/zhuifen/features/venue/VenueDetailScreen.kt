package cn.dianzaozao.zhuifen.features.venue

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.CdnAsset
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.PermissionPurpose
import cn.dianzaozao.zhuifen.ui.components.rememberPermissionRequester
import cn.dianzaozao.zhuifen.core.state.ResourceLoader
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * 球馆详情页，1:1 复刻 iOS `VenueDetailView.swift`。
 * 零第三方地图 SDK：坐标预览以原生位置信息卡呈现，底部导航通过系统 `geo:` Intent 唤起地图应用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VenueDetailScreen(
    session: SessionStore,
    venueId: Long,
    coordinate: Coordinate? = null,
    toast: ToastCenter,
    navigator: AppNavigator,
    onBack: () -> Unit,
    location: LocationProviding? = null,
    model: VenueDetailModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, venueId, coordinate, location, model) {
        model ?: VenueDetailModel(
            session = session,
            venueId = venueId,
            coordinate = coordinate,
            location = location,
        )
    }
    val checkinPermissionRequester = rememberPermissionRequester(
        purpose = PermissionPurpose.VENUE_CHECKIN,
    ) { granted ->
        if (granted) {
            scope.launch {
                val result = activeModel.checkin()
                if (result == VenueDetailModel.CheckinResult.REQUIRES_LOGIN) {
                    navigator.openLogin()
                }
            }
        } else {
            toast.show("位置信息权限未开启，无法签到")
        }
    }
    val identity by session.identity.collectAsState()
    val loaderState by activeModel.loader.state.collectAsState()
    val uiState by activeModel.state.collectAsState()

    var previewingImageIndex by remember { mutableStateOf<Int?>(null) }
    var isDescriptionExpanded by remember { mutableStateOf(false) }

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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        VenueTopBar(title = "球馆详情", onBack = onBack)

        when (val phase = loaderState.phase) {
            is ResourceLoader.Phase.Idle, is ResourceLoader.Phase.Loading -> {
                VenueDetailSkeleton(
                    palette = palette,
                    modifier = Modifier.weight(1f),
                )
            }

            is ResourceLoader.Phase.Failed -> {
                val feedback = loaderState.failure?.feedback(resource = "球馆详情")
                StateMessageView(
                    icon = Icons.Rounded.WarningAmber,
                    title = feedback?.title ?: "加载失败",
                    detail = feedback?.description ?: phase.message,
                    actionTitle = feedback?.actionText ?: "重试",
                    onAction = {
                        if (feedback != null && !feedback.retryable) {
                            onBack()
                        } else {
                            scope.launch { activeModel.retry() }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            is ResourceLoader.Phase.Loaded -> {
                val payload = phase.value
                val venue = payload.venue
                val imageUrls = remember(venue.images) {
                    venue.images.mapNotNull { CdnAsset.urlFor(it) }
                }
                val hasCheckedIn = uiState.localCheckedIn || payload.hasCheckedIn

                var isPullRefreshing by remember { mutableStateOf(false) }
                PullToRefreshBox(
                    isRefreshing = isPullRefreshing || loaderState.isRefreshing,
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
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        loaderState.refreshError?.let { refreshErr ->
                            VenueDetailRefreshBanner(
                                message = refreshErr,
                                palette = palette,
                                onRetry = { scope.launch { activeModel.retry() } },
                            )
                        }

                        if (imageUrls.isNotEmpty()) {
                            VenueDetailGallery(
                                urls = imageUrls,
                                palette = palette,
                                onPreview = { index -> previewingImageIndex = index },
                            )
                        }

                        VenueDetailProfileCard(
                            venue = venue,
                            hasImages = imageUrls.isNotEmpty(),
                            isDescriptionExpanded = isDescriptionExpanded,
                            onToggleDescription = { isDescriptionExpanded = !isDescriptionExpanded },
                            palette = palette,
                        )

                        VenueDetailContactCard(
                            venue = venue,
                            palette = palette,
                            onFeedback = {
                                navigator.open(
                                    AppRoute.Feedback(prefill = VenueDetailRules.feedbackPrefill(venue)),
                                )
                            },
                            onCopyAddress = { fullAddress ->
                                copyToClipboard(context, "球馆地址", fullAddress)
                                toast.show("地址已复制")
                            },
                            onCopyPhone = { phone ->
                                copyToClipboard(context, "球馆电话", phone)
                                toast.show("电话已复制")
                            },
                            onOpenNavigation = { openSystemNavigation(context, venue, toast) },
                        )

                        VenueDetailCheckinCard(
                            venue = venue,
                            recentCheckins = payload.recentCheckins,
                            palette = palette,
                        )
                    }
                }

                VenueDetailActionBar(
                    venue = venue,
                    hasCheckedIn = hasCheckedIn,
                    isCheckingIn = uiState.isCheckingIn,
                    palette = palette,
                    onNavigate = { openSystemNavigation(context, venue, toast) },
                    onCall = { dialPhone(context, venue.phone) },
                    onShare = { shareVenue(context, venue) },
                    onCheckin = {
                        if (identity == null) {
                            navigator.openLogin()
                        } else if (!hasCheckedIn && VenueDetailRules.hasValidCoordinate(venue)) {
                            checkinPermissionRequester.request()
                        } else {
                            scope.launch {
                                val result = activeModel.checkin()
                                if (result == VenueDetailModel.CheckinResult.REQUIRES_LOGIN) {
                                    navigator.openLogin()
                                }
                            }
                        }
                    },
                )

                val previewIdx = previewingImageIndex
                if (previewIdx != null && imageUrls.isNotEmpty()) {
                    VenueImagePreviewDialog(
                        urls = imageUrls,
                        initialIndex = previewIdx.coerceIn(0, imageUrls.lastIndex),
                        onDismiss = { previewingImageIndex = null },
                    )
                }
            }
        }
    }
}

@Composable
private fun VenueDetailSkeleton(
    palette: AppPalette,
    modifier: Modifier = Modifier,
) {
    val cardBorder = detailCardBorder(palette)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = palette.card,
            border = BorderStroke(1.dp, cardBorder),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.subtle),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 48.dp)
                                .height(18.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.subtle),
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 120.dp, height = 12.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(palette.subtle),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(width = 72.dp, height = 24.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.subtle),
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 108.dp, height = 24.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.subtle),
                    )
                }
            }
        }

        repeat(2) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = palette.card,
                border = BorderStroke(1.dp, cardBorder),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 88.dp, height = 14.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(palette.subtle),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(13.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(palette.subtle),
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 180.dp, height = 12.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(palette.subtle),
                    )
                }
            }
        }
    }
}

@Composable
private fun VenueDetailRefreshBanner(
    message: String,
    palette: AppPalette,
    onRetry: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = AppTheme.danger.copy(alpha = 0.10f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message,
                fontSize = 12.5.sp,
                color = palette.danger,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "重试",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.danger,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button, onClick = onRetry)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun VenueDetailGallery(
    urls: List<String>,
    palette: AppPalette,
    onPreview: (Int) -> Unit,
) {
    val cardBorder = detailCardBorder(palette)
    val pagerState = rememberPagerState(pageCount = { urls.size })

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, cardBorder),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                RemoteImage(
                    url = urls[page],
                    contentDescription = "查看大图，第 ${page + 1} 张",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onPreview(page) },
                    placeholder = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(palette.subtle),
                        )
                    },
                )
            }

            if (urls.size > 1) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF231C0B).copy(alpha = 0.62f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "${(pagerState.currentPage + 1).coerceAtMost(urls.size)}/${urls.size}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun VenueDetailProfileCard(
    venue: VenueInfo,
    hasImages: Boolean,
    isDescriptionExpanded: Boolean,
    onToggleDescription: () -> Unit,
    palette: AppPalette,
) {
    val cardBorder = detailCardBorder(palette)
    val region = VenueDetailRules.regionText(venue)
    val highlights = VenueDetailRules.highlights(venue)
    val desc = venue.description.trim()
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
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = palette.card,
        border = BorderStroke(1.dp, cardBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!hasImages) {
                    Surface(
                        modifier = Modifier.size(56.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, cardBorder),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(thumbGradient),
                            contentAlignment = Alignment.Center,
                        ) {
                            PoolTableGlyph(
                                color = palette.brandStrong,
                                modifier = Modifier.size(width = 36.dp, height = 25.dp),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = venue.name,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        if (VenueDistance.isVisible(venue.distance) && venue.distance != null) {
                            Text(
                                text = VenueDistance.format(venue.distance),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                color = palette.brandStrong,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(palette.brandTint)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (region.isNotEmpty()) {
                        Text(
                            text = region,
                            fontSize = 12.5.sp,
                            color = palette.textMuted,
                        )
                    }
                }
            }

            if (highlights.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (item in highlights) {
                        Surface(
                            shape = CircleShape,
                            color = palette.subtle,
                            border = BorderStroke(1.dp, cardBorder),
                        ) {
                            Text(
                                text = item.label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.textSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            if (desc.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(thickness = 1.dp, color = cardBorder)
                    Text(
                        text = desc,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.textSecondary,
                        maxLines = if (isDescriptionExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (desc.length > 60) {
                        Text(
                            text = if (isDescriptionExpanded) "收起简介" else "展开全部",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandStrong,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(role = Role.Button, onClick = onToggleDescription)
                                .padding(vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VenueDetailContactCard(
    venue: VenueInfo,
    palette: AppPalette,
    onFeedback: () -> Unit,
    onCopyAddress: (String) -> Unit,
    onCopyPhone: (String) -> Unit,
    onOpenNavigation: () -> Unit,
) {
    val cardBorder = detailCardBorder(palette)
    val fullAddress = VenueDetailRules.fullAddress(venue)
    val hasCoord = VenueDetailRules.hasValidCoordinate(venue)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = palette.card,
        border = BorderStroke(1.dp, cardBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "位置与联系",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button, onClick = onFeedback)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "信息纠错",
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.brandTint),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = palette.brandStrong,
                        modifier = Modifier.size(16.dp),
                    )
                }

                Text(
                    text = fullAddress.ifEmpty { "暂无详细地址" },
                    fontSize = 13.5.sp,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )

                if (fullAddress.isNotEmpty()) {
                    Text(
                        text = "复制",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.brandStrong,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.brandTint)
                            .semantics { contentDescription = "复制地址" }
                            .clickable(role = Role.Button) { onCopyAddress(fullAddress) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            if (hasCoord) {
                // 零第三方地图 SDK：以原生位置卡片展示坐标与导航入口
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .semantics { contentDescription = "球馆位置" }
                        .clickable(role = Role.Button, onClick = onOpenNavigation),
                    shape = RoundedCornerShape(10.dp),
                    color = palette.subtle,
                    border = BorderStroke(1.dp, cardBorder),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.brandTint),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Map,
                                contentDescription = null,
                                tint = palette.brandStrong,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = venue.name,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "GCJ-02 %.5f, %.5f",
                                    venue.latitude,
                                    venue.longitude,
                                ),
                                fontSize = 11.5.sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                color = palette.textMuted,
                            )
                        }
                        Text(
                            text = "打开地图 ›",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandStrong,
                        )
                    }
                }
            }

            if (venue.phone.isNotEmpty()) {
                HorizontalDivider(thickness = 1.dp, color = cardBorder)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(28.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = palette.subtle,
                        border = BorderStroke(1.dp, cardBorder),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = null,
                                tint = palette.textSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }

                    Text(
                        text = venue.phone,
                        fontSize = 13.5.sp,
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f),
                    )

                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .semantics { contentDescription = "复制电话" }
                            .clickable(role = Role.Button) { onCopyPhone(venue.phone) },
                        shape = CircleShape,
                        color = palette.subtle,
                        border = BorderStroke(1.dp, cardBorder),
                    ) {
                        Text(
                            text = "复制",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VenueDetailCheckinCard(
    venue: VenueInfo,
    recentCheckins: List<VenueRecentCheckin>,
    palette: AppPalette,
) {
    val cardBorder = detailCardBorder(palette)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = palette.card,
        border = BorderStroke(1.dp, cardBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "最近到访",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (venue.checkinCount > 0) {
                    Text(
                        text = "${venue.checkinCount} 人次签到",
                        fontSize = 12.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = palette.textMuted,
                    )
                }
            }

            when {
                recentCheckins.isNotEmpty() -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (item in recentCheckins) {
                            MemberAvatarView(
                                avatar = item.avatar,
                                userId = item.userId,
                                vipLevel = item.vipLevel ?: 0,
                                size = 36.dp,
                                fitFrame = true,
                                showBadge = false,
                            )
                        }
                    }

                    val latest = recentCheckins.first()
                    val name = latest.nickname.trim().ifEmpty { "球友" }
                    val relative = AppFormat.relativeTime(latest.checkedInAt)
                    Text(
                        text = if (relative.isEmpty()) "$name 最近签到" else "$name ${relative}签到",
                        fontSize = 12.5.sp,
                        color = palette.textSecondary,
                    )
                }

                venue.checkinCount > 0 -> {
                    Text(
                        text = "最近没有球友签到",
                        fontSize = 12.5.sp,
                        color = palette.textSecondary,
                    )
                }

                else -> {
                    Text(
                        text = "还没有球友签到",
                        fontSize = 12.5.sp,
                        color = palette.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun VenueDetailActionBar(
    venue: VenueInfo,
    hasCheckedIn: Boolean,
    isCheckingIn: Boolean,
    palette: AppPalette,
    onNavigate: () -> Unit,
    onCall: () -> Unit,
    onShare: () -> Unit,
    onCheckin: () -> Unit,
) {
    val cardBorder = detailCardBorder(palette)
    val hasCoord = VenueDetailRules.hasValidCoordinate(venue)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.card)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 1.dp, color = cardBorder)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VenueDetailActionItem(
                icon = Icons.Rounded.Navigation,
                title = "导航",
                color = if (hasCoord) palette.brandStrong else palette.textMuted,
                onClick = onNavigate,
            )

            if (venue.phone.isNotEmpty()) {
                VenueDetailActionItem(
                    icon = Icons.Rounded.Call,
                    title = "电话",
                    color = palette.textSecondary,
                    onClick = onCall,
                )
            }

            VenueDetailActionItem(
                icon = Icons.Rounded.Share,
                title = "分享",
                color = palette.textSecondary,
                onClick = onShare,
            )

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isCheckingIn, role = Role.Button, onClick = onCheckin),
                shape = RoundedCornerShape(10.dp),
                color = if (hasCheckedIn) palette.success.copy(alpha = 0.14f) else AppTheme.primary,
                border = if (hasCheckedIn) BorderStroke(1.dp, palette.success.copy(alpha = 0.28f)) else null,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasCheckedIn) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = palette.success,
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .size(16.dp),
                        )
                    }
                    Text(
                        text = when {
                            isCheckingIn -> "签到中..."
                            hasCheckedIn -> "今日已签到"
                            else -> "签到"
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        // 遵循 DESIGN.md：品牌金底色配 AppTheme.onPrimary 深色字（对比度 ≥ 4.5:1）。
                        color = if (hasCheckedIn) palette.success else AppTheme.onPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun VenueDetailActionItem(
    icon: ImageVector,
    title: String,
    color: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .widthIn(min = 46.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = title,
            fontSize = 11.sp,
            color = color,
        )
    }
}

@Composable
private fun VenueImagePreviewDialog(
    urls: List<String>,
    initialIndex: Int,
    onDismiss: () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { urls.size })
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                RemoteImage(
                    url = urls[page],
                    contentDescription = "球馆大图 ${page + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    placeholder = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = AppTheme.primary)
                        }
                    },
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

private fun detailCardBorder(palette: AppPalette): Color =
    if (palette.isDark) Color(0xFFF0C542).copy(alpha = 0.12f) else palette.border

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun openSystemNavigation(context: Context, venue: VenueInfo, toast: ToastCenter) {
    if (!VenueDetailRules.hasValidCoordinate(venue)) {
        toast.show("暂未录入精确坐标，可复制地址导航")
        return
    }
    val encodedName = Uri.encode(venue.name)
    val geoUri = Uri.parse("geo:${venue.latitude},${venue.longitude}?q=${venue.latitude},${venue.longitude}($encodedName)")
    val intent = Intent(Intent.ACTION_VIEW, geoUri)
    runCatching { context.startActivity(intent) }.onFailure {
        toast.show("打开导航失败")
    }
}

private fun dialPhone(context: Context, phone: String) {
    val digits = phone.filter { it.isDigit() || it == '+' }
    if (digits.isEmpty()) return
    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))
    runCatching { context.startActivity(intent) }
}

private fun shareVenue(context: Context, venue: VenueInfo) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, VenueDetailRules.shareText(venue))
    }
    runCatching {
        context.startActivity(Intent.createChooser(sendIntent, "分享球馆"))
    }
}
