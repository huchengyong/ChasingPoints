package cn.dianzaozao.zhuifen.features.pkreport

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.core.domain.FriendHomepageTarget
import cn.dianzaozao.zhuifen.core.platform.PosterExporter
import cn.dianzaozao.zhuifen.core.platform.QrCodeGenerator
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * PK 报表页，1:1 复刻小程序 `subPages/social/pkReport.vue` 与 iOS `PKReportView.swift`。
 * 展示真实线下交锋摘要、核心证据、750×1080 可分享/保存海报及快捷操作。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PKReportScreen(
    session: SessionStore,
    target: FriendHomepageTarget,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: PKReportModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, target, model) {
        model ?: PKReportModel(session = session, target = target)
    }

    val identity by session.identity.collectAsState()
    val user by session.user.collectAsState()
    val uiState by activeModel.state.collectAsState()

    var isRefreshing by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }

    LaunchedEffect(activeModel, identity) {
        activeModel.onAppear()
    }

    val posterPayload = remember(uiState.phase, uiState.stats, uiState.history, uiState.opponent, user) {
        if (uiState.phase == PKReportModel.Phase.Ready && activeModel.totalMatches > 0) {
            activeModel.posterPayload
        } else {
            null
        }
    }

    val posterBitmap: Bitmap? = remember(posterPayload) {
        posterPayload?.let { payload ->
            val qr = QrCodeGenerator.generateBitmap(PKReportRules.ENTRY_LINK_BASE, sizePx = 108)
            PKReportPosterRenderer.renderBitmap(payload = payload, qrBitmap = qr)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        // 顶部导航栏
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
                    text = "PK 报表",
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

        when (val phase = uiState.phase) {
            PKReportModel.Phase.Loading -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = AppTheme.primary)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "正在生成 PK 报表...",
                        fontSize = 14.sp,
                        color = palette.textSecondary,
                    )
                }
            }

            is PKReportModel.Phase.Failed -> {
                val feedback = phase.failure.feedback(resource = "PK 报表")
                Box(modifier = Modifier.weight(1f)) {
                    StateMessageView(
                        icon = Icons.Rounded.WarningAmber,
                        title = feedback.title,
                        detail = feedback.description,
                        actionTitle = if (phase.failure.category == LoadFailure.Category.SESSION) {
                            "去登录"
                        } else {
                            feedback.actionText
                        },
                        onAction = {
                            when {
                                phase.failure.category == LoadFailure.Category.SESSION -> navigator.openLogin()
                                feedback.retryable -> scope.launch { activeModel.retry() }
                                else -> onBack()
                            }
                        },
                    )
                }
            }

            PKReportModel.Phase.Ready, PKReportModel.Phase.Empty -> {
                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = {
                        scope.launch {
                            isRefreshing = true
                            try {
                                activeModel.retry()
                            } finally {
                                isRefreshing = false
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
                            .navigationBarsPadding()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val refreshError = uiState.refreshError
                        if (refreshError != null) {
                            PKReportRefreshBanner(
                                failure = refreshError,
                                onRetry = { scope.launch { activeModel.retry() } },
                            )
                        }

                        PKReportHeroCard(
                            hero = activeModel.hero,
                            myAvatar = activeModel.myAvatar,
                            myUserId = user?.id ?: 0L,
                            opponentName = activeModel.opponentName,
                            opponentAvatar = activeModel.opponentAvatar,
                            opponentUserId = uiState.opponent?.id ?: target.userId,
                        )

                        PKReportEvidenceCard(
                            evidenceList = activeModel.evidenceList,
                            latestMatchSummary = activeModel.latestMatchSummary,
                        )

                        PKReportPosterCard(
                            posterBitmap = posterBitmap,
                            emptyText = activeModel.posterEmptyText,
                        )

                        PKReportActionsCard(
                            totalMatches = activeModel.totalMatches,
                            hasPoster = posterBitmap != null,
                            isExporting = isExporting,
                            onSharePoster = {
                                val bmp = posterBitmap
                                if (bmp == null) {
                                    toast.show("至少完成一场交锋后再生成海报")
                                    return@PKReportActionsCard
                                }
                                if (isExporting) return@PKReportActionsCard
                                scope.launch {
                                    isExporting = true
                                    try {
                                        val result = PosterExporter.shareBitmap(
                                            context = context,
                                            bitmap = bmp,
                                            fileName = "pk_report_${target.userId}.png",
                                            title = "分享 PK 报表海报",
                                        )
                                        result.onFailure { err ->
                                            toast.show(err.message.orEmpty().ifEmpty { "分享海报失败" })
                                        }
                                    } finally {
                                        isExporting = false
                                    }
                                }
                            },
                            onSavePoster = {
                                val bmp = posterBitmap
                                if (bmp == null) {
                                    toast.show("至少完成一场交锋后再生成海报")
                                    return@PKReportActionsCard
                                }
                                if (isExporting) return@PKReportActionsCard
                                scope.launch {
                                    isExporting = true
                                    try {
                                        val result = PosterExporter.saveToGallery(
                                            context = context,
                                            bitmap = bmp,
                                            displayName = "pk_report_${target.userId}_${System.currentTimeMillis()}.png",
                                        )
                                        result.onSuccess {
                                            toast.show("海报已保存到相册")
                                        }.onFailure { err ->
                                            toast.show(err.message.orEmpty().ifEmpty { "保存海报失败" })
                                        }
                                    } finally {
                                        isExporting = false
                                    }
                                }
                            },
                            onCopySummary = {
                                val content = activeModel.shareSummary
                                if (content.isEmpty()) {
                                    toast.show("还没有足够的交锋数据")
                                } else {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("PK 报表分享文案", content))
                                    toast.show("已复制分享文案")
                                }
                            },
                            onOpenH2H = {
                                navigator.open(
                                    AppRoute.H2hRecord(
                                        opponentId = uiState.opponent?.id ?: target.userId,
                                        targetUserId = 0L,
                                        targetName = "",
                                        targetAvatar = "",
                                        opponentName = activeModel.opponentName,
                                    ),
                                )
                            },
                            onOpenPkInvite = {
                                navigator.open(AppRoute.Challenges(tab = ChallengeTab.RECEIVED))
                                toast.show("可在约球页继续发起邀约")
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PKReportRefreshBanner(
    failure: LoadFailure,
    onRetry: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(AppTheme.danger.copy(alpha = 0.1f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = failure.feedback(resource = "PK 报表").description,
            fontSize = 12.sp,
            color = palette.danger,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "重试",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.danger,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(role = Role.Button, onClick = onRetry)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun PKReportHeroCard(
    hero: PKReportHero,
    myAvatar: String,
    myUserId: Long,
    opponentName: String,
    opponentAvatar: String,
    opponentUserId: Long,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "真实线下交锋",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
            )
            Text(
                text = hero.title,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            Text(
                text = hero.metaText,
                fontSize = 12.sp,
                color = palette.textSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PKReportPlayerColumn(
                    name = "你",
                    avatar = myAvatar,
                    userId = myUserId,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "VS",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textMuted,
                )
                PKReportPlayerColumn(
                    name = opponentName,
                    avatar = opponentAvatar,
                    userId = opponentUserId,
                    modifier = Modifier.weight(1f),
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = hero.scoreText,
                    style = TextStyle(
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.textPrimary,
                        fontFeatureSettings = "tnum",
                    ),
                )
                Text(
                    text = "历史交锋胜场",
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun PKReportPlayerColumn(
    name: String,
    avatar: String,
    userId: Long,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AvatarView(
            avatar = avatar,
            userId = userId,
            size = 56.dp,
        )
        Text(
            text = name,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PKReportEvidenceCard(
    evidenceList: List<String>,
    latestMatchSummary: String?,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "核心证据",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )

            if (evidenceList.isEmpty()) {
                Text(
                    text = "还没有足够的交锋样本，先约一场见真章。",
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                )
            } else {
                evidenceList.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.subtle)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = "0${index + 1}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandStrong,
                        )
                        Text(
                            text = item,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (latestMatchSummary != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.subtle)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "最近一次交锋",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textSecondary,
                    )
                    Text(
                        text = latestMatchSummary,
                        fontSize = 13.sp,
                        color = palette.textPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PKReportPosterCard(
    posterBitmap: Bitmap?,
    emptyText: String,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "分享海报",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )

            if (posterBitmap != null) {
                PKReportPosterPreview(bitmap = posterBitmap)
            } else {
                Text(
                    text = emptyText,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun PKReportActionsCard(
    totalMatches: Int,
    hasPoster: Boolean,
    isExporting: Boolean,
    onSharePoster: () -> Unit,
    onSavePoster: () -> Unit,
    onCopySummary: () -> Unit,
    onOpenH2H: () -> Unit,
    onOpenPkInvite: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "下一步",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )

            AppPrimaryButton(
                text = if (isExporting) "处理海报中..." else "分享海报",
                onClick = onSharePoster,
                enabled = hasPoster && totalMatches > 0 && !isExporting,
            )

            AppSecondaryButton(
                text = "保存到相册",
                onClick = onSavePoster,
                enabled = hasPoster && totalMatches > 0 && !isExporting,
            )

            AppSecondaryButton(
                text = "复制分享文案",
                onClick = onCopySummary,
                enabled = totalMatches > 0,
            )

            AppSecondaryButton(
                text = "查看完整交锋",
                onClick = onOpenH2H,
            )

            AppSecondaryButton(
                text = "发 PK 邀约",
                onClick = onOpenPkInvite,
            )
        }
    }
}
