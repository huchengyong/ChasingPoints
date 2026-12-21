package cn.dianzaozao.zhuifen.features.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.domain.GameTypeOption
import cn.dianzaozao.zhuifen.core.domain.MemberIdentity
import cn.dianzaozao.zhuifen.core.session.UserInfo
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.components.SectionHeader
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette

// 「我的」页分段视图，1:1 复刻 iOS MyPageSections.swift 与 DESIGN.md。

@Composable
internal fun ProfileTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier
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

// MARK: - 资料头

@Composable
internal fun MyProfileHeaderSection(
    user: UserInfo?,
    memberIdentity: MemberIdentity,
    rankLevel: Int,
    profileLevelText: String,
    reputationChip: ReputationChip,
    navigator: AppNavigator,
    onShowQRCode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val nickname = user?.nickname.orEmpty().trim().ifEmpty { "用户" }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 2.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .clickable(role = Role.Button) { navigator.open(AppRoute.EditProfile) }
                    .semantics { contentDescription = "编辑资料" },
            ) {
                MemberAvatarView(
                    avatar = user?.avatar.orEmpty(),
                    userId = user?.id ?: 0L,
                    vipLevel = memberIdentity.vipLevel,
                    rankLevel = rankLevel,
                    size = 56.dp,
                    reserveFrame = true,
                    showBadge = false,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = nickname,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(role = Role.Button) {
                        navigator.open(AppRoute.EditProfile)
                    },
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProfileChip(
                        text = profileLevelText,
                        vip = memberIdentity.showBadge,
                        restricted = false,
                        onClick = { navigator.open(AppRoute.MemberCenter) },
                    )
                    ProfileChip(
                        text = reputationChip.text,
                        vip = false,
                        restricted = reputationChip.restricted,
                        onClick = { navigator.open(AppRoute.Reputation) },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            HeaderCircularButton(
                icon = Icons.Rounded.QrCode2,
                label = "出示我的二维码",
                onClick = onShowQRCode,
            )
            HeaderCircularButton(
                icon = Icons.Rounded.Settings,
                label = "设置",
                onClick = { navigator.open(AppRoute.Settings) },
            )
        }
    }
}

@Composable
private fun ProfileChip(
    text: String,
    vip: Boolean,
    restricted: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val textColor = when {
        restricted -> palette.danger
        vip -> palette.brandStrong
        else -> palette.textSecondary
    }
    val bgColor = when {
        restricted -> AppTheme.danger.copy(alpha = 0.12f)
        vip -> palette.brandTint
        else -> palette.card
    }
    val border = if (!vip && !restricted) BorderStroke(1.dp, palette.border) else null

    Surface(
        shape = CircleShape,
        color = bgColor,
        border = border,
        modifier = Modifier
            .defaultMinSize(minHeight = 22.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HeaderCircularButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(palette.card, CircleShape)
                .border(1.dp, palette.border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

// MARK: - 段位卡

@Composable
internal fun MyRankCardSection(
    rankGameView: RankGameTypeView,
    hasRanksValue: Boolean,
    currentRankGameType: Int,
    rankCard: RankCardView,
    isRankSkeleton: Boolean,
    showRankGamePicker: Boolean,
    onSelectRankGameType: (Int) -> Unit,
    onPickPreferredGameType: (Int) -> Unit,
    onOpenRankExplain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val activeTabBg = if (palette.isDark) AppTheme.primary else Color.White
    val activeTabText = if (palette.isDark) AppTheme.onPrimary else Color(0xFF4F3707)
    val cardShape = RoundedCornerShape(16.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(
                brush = Brush.linearGradient(
                    colors = palette.heroColors,
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
            )
            .then(
                if (palette.isDark) {
                    Modifier
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(palette.brandTint, Color.Transparent),
                                start = Offset.Zero,
                                end = Offset(0f, 360f),
                            ),
                        )
                        .border(1.dp, palette.border, cardShape)
                } else {
                    Modifier
                },
            )
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 14.dp),
    ) {
        if (rankGameView.tabs.isNotEmpty()) {
            RankGameTabs(
                tabs = rankGameView.tabs,
                currentRankGameType = currentRankGameType,
                activeTabBg = activeTabBg,
                activeTabText = activeTabText,
                onSelect = onSelectRankGameType,
            )
        } else if (hasRanksValue) {
            Text(
                text = rankGameView.primaryLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        if (isRankSkeleton) {
            RankCardSkeleton()
        } else {
            RankCardBody(
                card = rankCard,
                onOpenRankExplain = onOpenRankExplain,
            )
        }

        if (showRankGamePicker) {
            RankGamePicker(onPick = onPickPreferredGameType)
        }
    }
}

@Composable
private fun RankGameTabs(
    tabs: List<GameTypeOption>,
    currentRankGameType: Int,
    activeTabBg: Color,
    activeTabText: Color,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.18f), CircleShape)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        tabs.forEach { item ->
            val active = currentRankGameType == item.value
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .clip(CircleShape)
                    .background(if (active) activeTabBg else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(item.value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = item.label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) activeTabText else Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RankCardSkeleton() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .background(Color.White.copy(alpha = 0.18f), CircleShape),
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .width(140.dp)
                    .height(12.dp)
                    .background(Color.White.copy(alpha = 0.18f), CircleShape),
            )
            Box(
                modifier = Modifier
                    .width(210.dp)
                    .height(12.dp)
                    .background(Color.White.copy(alpha = 0.18f), CircleShape),
            )
        }
    }
}

@Composable
private fun RankCardBody(
    card: RankCardView,
    onOpenRankExplain: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onOpenRankExplain),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RemoteImage(
                url = card.iconUrl,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(48.dp),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = card.name,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (card.ranked) {
                    Text(
                        text = "排位分 ${card.score}",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.8f),
                        maxLines = 1,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = "段位说明",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.72f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        if (card.ranked) {
            val fraction = card.progress.coerceIn(0, 100) / 100f
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 13.dp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f)),
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.9f)),
                    )
                }
            }
        }

        if (card.hint.isNotEmpty()) {
            Text(
                text = card.hint,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun RankGamePicker(
    onPick: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.16f))
        Text(
            text = "你主要打哪种？选好后发起 PK 也会默认选中",
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.8f),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GameTypeCatalog.ordered.forEach { item ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.18f))
                        .clickable(role = Role.Button) { onPick(item.value) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item.label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// MARK: - 排位活力 & 追分值

@Composable
internal fun MyVitalityChaseSection(
    vitalitySummaryText: String,
    vitalitySummarySub: String,
    chaseSummaryText: String,
    chaseSummarySub: String,
    onOpenVitality: () -> Unit,
    onOpenChasePoints: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        VitalityChaseEntryCard(
            label = "排位活力",
            value = vitalitySummaryText,
            sub = vitalitySummarySub,
            accentValue = false,
            onClick = onOpenVitality,
            modifier = Modifier.weight(1f),
        )
        VitalityChaseEntryCard(
            label = "追分值",
            value = chaseSummaryText,
            sub = chaseSummarySub,
            accentValue = true,
            onClick = onOpenChasePoints,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun VitalityChaseEntryCard(
    label: String,
    value: String,
    sub: String,
    accentValue: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                color = palette.textSecondary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(15.dp),
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = if (accentValue) palette.brandStrong else palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = sub.ifEmpty { " " },
            fontSize = 11.sp,
            color = palette.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (sub.isEmpty()) Modifier.clearAndSetSemantics {} else Modifier,
        )
    }
}

// MARK: - 生涯数据

@Composable
internal fun MyCareerSection(
    careerState: MyPageModel.CareerState,
    coreMetrics: List<CoreMetric>,
    onOpenStatsDetail: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionHeader(
            title = "生涯数据",
            caption = "全部球种",
            moreTitle = "竞技分析",
            onMoreClick = onOpenStatsDetail,
        )

        if (careerState == MyPageModel.CareerState.EMPTY) {
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
            ) {
                Text(
                    text = "还没有对局记录",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
            }
        } else {
            AppCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button, onClick = onOpenStatsDetail),
                contentPadding = PaddingValues(4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    coreMetrics.forEachIndexed { index, metric ->
                        if (index > 0) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(28.dp)
                                    .background(palette.border),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = metric.value,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (metric.key == "win-rate") palette.brandStrong else palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = metric.label,
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (careerState == MyPageModel.CareerState.ERROR) {
            Text(
                text = "生涯数据读取失败，点击重试",
                fontSize = 11.sp,
                color = palette.danger,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button, onClick = onRetry)
                    .padding(horizontal = 2.dp, vertical = 2.dp),
            )
        }
    }
}

// MARK: - 常用入口

@Composable
internal fun MyShortcutSection(
    currentRankGameType: Int,
    navigator: AppNavigator,
    modifier: Modifier = Modifier,
) {
    AppCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            ShortcutItem(
                title = "对局记录",
                icon = Icons.AutoMirrored.Rounded.ListAlt,
                onClick = { navigator.open(AppRoute.MatchHistory) },
                modifier = Modifier.weight(1f),
            )
            ShortcutItem(
                title = "过往对手",
                icon = Icons.Rounded.Groups,
                onClick = { navigator.open(AppRoute.OpponentRecord(target = null)) },
                modifier = Modifier.weight(1f),
            )
            ShortcutItem(
                title = "荣誉墙",
                icon = Icons.Rounded.EmojiEvents,
                onClick = { navigator.open(AppRoute.AchievementWall(gameType = currentRankGameType)) },
                modifier = Modifier.weight(1f),
            )
            ShortcutItem(
                title = "好友",
                icon = Icons.Rounded.Person,
                onClick = { navigator.open(AppRoute.FriendList) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ShortcutItem(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(palette.brandTint, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.brandStrong,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = title,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// MARK: - 常去球馆奖励（审核中）

@Composable
internal fun MyRewardEntryCard(
    entry: CompactRewardEntry,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = entry.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = entry.statusText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = entry.description,
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
    }
}

// MARK: - 服务列表

@Composable
internal fun MyServiceListSection(
    memberEntry: MemberEntry,
    onOpenRoute: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        MyListRowItem(
            icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
            title = "约球记录",
            route = AppRoute.Challenges(ChallengeTab.HISTORY),
        ),
        MyListRowItem(
            icon = Icons.Rounded.WorkspacePremium,
            title = "VIP中心",
            value = memberEntry.text,
            route = AppRoute.MemberCenter,
        ),
        MyListRowItem(
            icon = Icons.Rounded.Tune,
            title = "装备",
            route = AppRoute.GearIndex,
        ),
        MyListRowItem(
            icon = Icons.Rounded.CalendarMonth,
            title = "赛季",
            route = AppRoute.SeasonIndex,
        ),
        MyListRowItem(
            icon = Icons.AutoMirrored.Rounded.HelpOutline,
            title = "规则百科",
            route = AppRoute.RulesIndex,
        ),
        MyListRowItem(
            icon = Icons.Rounded.LocationOn,
            title = "附近球馆",
            route = AppRoute.VenueList,
        ),
    )
    MyListCard(items = items, onOpenRoute = onOpenRoute, modifier = modifier)
}

// MARK: - 访客

@Composable
internal fun MyGuestCard(
    onOpenLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val benefits = listOf(
        "记录每一局真实比分",
        "四个球种分别积累排位分",
        "查看胜率、连胜和过往对手",
    )

    AppCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(palette.subtle, CircleShape)
                    .border(1.dp, palette.border, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(
                text = "未登录",
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = palette.textPrimary,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.subtle, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            benefits.forEach { item ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = palette.brandStrong,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = item,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(AppTheme.primary)
                .clickable(role = Role.Button, onClick = onOpenLogin),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "登录 / 注册",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppTheme.onPrimary,
            )
        }
    }
}

@Composable
internal fun MyGuestLinksCard(
    onOpenRoute: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    MyListCard(
        items = listOf(
            MyListRowItem(
                icon = Icons.Rounded.EmojiEvents,
                title = "排行榜",
                route = AppRoute.Ranking,
            ),
            MyListRowItem(
                icon = Icons.AutoMirrored.Rounded.HelpOutline,
                title = "规则百科",
                route = AppRoute.RulesIndex,
            ),
            MyListRowItem(
                icon = Icons.Rounded.Forum,
                title = "帮助、投诉与举报",
                detail = "无需登录即可提交问题与反馈",
                route = AppRoute.Feedback(prefill = null),
            ),
        ),
        onOpenRoute = onOpenRoute,
        modifier = modifier,
    )
}

@Composable
internal fun MyGuestSettingsCard(
    onOpenRoute: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    MyListCard(
        items = listOf(
            MyListRowItem(
                icon = Icons.Rounded.Settings,
                title = "设置",
                route = AppRoute.Settings,
            ),
        ),
        onOpenRoute = onOpenRoute,
        modifier = modifier,
    )
}

// MARK: - 悬浮奖励入口

@Composable
internal fun MyFloatRewardBar(
    entry: CompactRewardEntry,
    onOpen: () -> Unit,
    onSnooze: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(palette.brandTint, palette.brandTint.copy(alpha = 0f)),
                ),
            )
            .border(1.dp, palette.brandStrong.copy(alpha = 0.32f), shape)
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onOpen),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = entry.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.description,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (entry.actionText.isNotEmpty()) {
                Text(
                    text = entry.actionText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                )
            }
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onSnooze)
                .semantics { contentDescription = "稍后提醒" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

// MARK: - 列表卡片

private data class MyListRowItem(
    val icon: ImageVector,
    val title: String,
    val detail: String? = null,
    val value: String? = null,
    val route: AppRoute,
)

@Composable
private fun MyListCard(
    items: List<MyListRowItem>,
    onOpenRoute: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(0.dp),
    ) {
        items.forEachIndexed { index, item ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 50.dp),
                    thickness = 1.dp,
                    color = palette.border,
                )
            }
            MyListRow(item = item, onClick = { onOpenRoute(item.route) })
        }
    }
}

@Composable
private fun MyListRow(
    item: MyListRowItem,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(palette.brandTint, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = palette.brandStrong,
                modifier = Modifier.size(16.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = item.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!item.detail.isNullOrEmpty()) {
                Text(
                    text = item.detail,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                )
            }
        }

        if (!item.value.isNullOrEmpty()) {
            Text(
                text = item.value,
                fontSize = 12.sp,
                color = palette.textMuted,
                maxLines = 1,
            )
        }

        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(16.dp),
        )
    }
}
