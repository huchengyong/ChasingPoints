package cn.dianzaozao.zhuifen.features.achievement

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.domain.CdnAsset
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 成就详情页面，对应小程序 `subPages/achievement/detail.vue` 与 iOS `AchievementDetailView.swift`。
 */
@Composable
fun AchievementDetailScreen(
    session: SessionStore,
    achievementId: Long,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: AchievementDetailModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val resolvedModel = remember(model, session, achievementId) {
        model ?: AchievementDetailModel(session = session, achievementId = achievementId)
    }
    val identity by session.identity.collectAsState()
    val uiState by resolvedModel.state.collectAsState()

    // 保留 navigator 参数以满足路由导出契约。
    @Suppress("UNUSED_EXPRESSION")
    navigator

    LaunchedEffect(resolvedModel, identity) {
        resolvedModel.loadIfNeeded()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        AchievementDetailTopBar(onBack = onBack)

        val isInitialError = uiState.achievement == null &&
            uiState.failure != null &&
            !uiState.isLoading &&
            identity != null

        when {
            identity == null -> {
                StateMessageView(
                    icon = Icons.Rounded.Lock,
                    title = "登录后查看成就详情",
                    actionTitle = "返回",
                    onAction = onBack,
                )
            }

            uiState.isInitialLoading -> {
                AchievementDetailLoadingState()
            }

            isInitialError -> {
                val feedback = uiState.failureFeedback
                    ?: LoadFailure(category = LoadFailure.Category.BUSINESS, message = "")
                        .feedback(resource = "成就详情")
                StateMessageView(
                    icon = Icons.Rounded.Info,
                    title = feedback.title,
                    detail = feedback.description,
                    actionTitle = feedback.actionText,
                    onAction = {
                        if (uiState.dismissesOnError || !feedback.retryable) {
                            onBack()
                        } else {
                            scope.launch { resolvedModel.retry() }
                        }
                    },
                )
            }

            uiState.achievement != null -> {
                val achievement = uiState.achievement!!
                AchievementDetailContent(
                    achievement = achievement,
                    uiState = uiState,
                )
            }

            else -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "成就不存在",
                        fontSize = 14.sp,
                        color = palette.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun AchievementDetailTopBar(onBack: () -> Unit) {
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
                text = "成就详情",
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

@Composable
private fun AchievementDetailLoadingState() {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = AppTheme.primary)
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "加载中...",
            fontSize = 14.sp,
            color = palette.textMuted,
        )
    }
}

@Composable
private fun AchievementDetailContent(
    achievement: AchievementDef,
    uiState: AchievementDetailUiState,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AchievementDetailHero(
            achievement = achievement,
            categoryIcon = uiState.categoryIcon,
        )
        AchievementDetailInfoCard(
            achievement = achievement,
            categoryLabel = uiState.categoryLabel,
            gameTypeLabel = uiState.gameTypeLabel,
        )
        AchievementDetailProgressCard(
            achievement = achievement,
            progressPercent = uiState.progressPercent,
            progressText = uiState.progressText,
        )
        val unlockedAt = achievement.unlockedAt
        if (achievement.unlocked && !unlockedAt.isNullOrEmpty()) {
            AchievementDetailUnlockCard(unlockedAt = unlockedAt)
        }
    }
}

@Composable
private fun AchievementDetailHero(
    achievement: AchievementDef,
    categoryIcon: ImageVector,
) {
    val palette = LocalAppPalette.current
    val gradientColors = listOf(
        if (achievement.unlocked) AppTheme.primary.copy(alpha = 0.18f) else palette.border,
        palette.subtle,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(colors = gradientColors))
            .padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(CircleShape)
                .background(palette.card)
                .border(width = 1.dp, color = palette.border, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            RemoteImage(
                url = CdnAsset.urlFor(achievement.icon),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                placeholder = {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = categoryIcon,
                            contentDescription = null,
                            tint = if (achievement.unlocked) palette.brandStrong else palette.textMuted,
                            modifier = Modifier.size(52.dp),
                        )
                    }
                },
            )
        }

        Text(
            text = achievement.name,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
            textAlign = TextAlign.Center,
        )

        if (achievement.unlocked) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(AppTheme.primary)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = AppTheme.onPrimary,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = "已解锁",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppTheme.onPrimary,
                )
            }
        }
    }
}

@Composable
private fun AchievementDetailInfoCard(
    achievement: AchievementDef,
    categoryLabel: String,
    gameTypeLabel: String,
) {
    val hasReward = !achievement.rewardTitleName.isNullOrEmpty()
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        contentPadding = PaddingValues(0.dp),
    ) {
        if (achievement.description.isNotEmpty()) {
            AchievementInfoRow(
                label = "解锁条件",
                value = achievement.description,
                isLast = false,
            )
        }
        AchievementInfoRow(
            label = "分类",
            value = categoryLabel,
            isLast = false,
        )
        AchievementInfoRow(
            label = "球种",
            value = gameTypeLabel,
            isLast = !hasReward,
        )
        val reward = achievement.rewardTitleName
        if (!reward.isNullOrEmpty()) {
            AchievementInfoRow(
                label = "奖励称号",
                value = reward,
                isLast = true,
                highlighted = true,
            )
        }
    }
}

@Composable
private fun AchievementInfoRow(
    label: String,
    value: String,
    isLast: Boolean,
    highlighted: Boolean = false,
) {
    val palette = LocalAppPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = label,
                fontSize = 14.sp,
                color = palette.textSecondary,
            )
            Text(
                text = value,
                fontSize = 14.sp,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Normal,
                color = if (highlighted) palette.brandStrong else palette.textPrimary,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        if (!isLast) {
            HorizontalDivider(
                thickness = 1.dp,
                color = palette.border,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun AchievementDetailProgressCard(
    achievement: AchievementDef,
    progressPercent: Int,
    progressText: String,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "当前进度",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            val fraction = progressPercent.coerceIn(0, 100) / 100f
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(palette.border)
                    .semantics { contentDescription = "进度 ${progressPercent}%" },
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(if (achievement.unlocked) AppTheme.primary else palette.textMuted),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = progressText,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
                Text(
                    text = "${progressPercent}%",
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun AchievementDetailUnlockCard(unlockedAt: String) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.brandTint)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.CalendarMonth,
            contentDescription = null,
            tint = palette.brandStrong,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = "解锁于 $unlockedAt",
            fontSize = 13.sp,
            color = palette.brandStrong,
        )
    }
}
