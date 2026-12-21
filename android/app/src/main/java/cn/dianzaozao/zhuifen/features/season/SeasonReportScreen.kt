package cn.dianzaozao.zhuifen.features.season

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.CdnAsset
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.achievement.AchievementDef
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 赛季报告页，1:1 复刻 iOS `SeasonReportView.swift` 与小程序 `subPages/season/report.vue`。
 */
@Composable
fun SeasonReportScreen(
    session: SessionStore,
    seasonId: Long,
    gameType: Int,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: SeasonReportModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, seasonId, gameType, model) {
        model ?: SeasonReportModel(
            session = session,
            seasonId = seasonId,
            gameType = gameType,
        )
    }
    val identity by session.identity.collectAsState()
    val uiState by activeModel.state.collectAsState()

    LaunchedEffect(activeModel) {
        activeModel.loadIfNeeded()
    }

    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            activeModel.loadIfNeeded()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        SeasonTopBar(title = "赛季报告", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后查看赛季报告",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier.weight(1f),
            )
        } else {
            when (val phase = uiState.phase) {
                SeasonReportModel.Phase.Idle, SeasonReportModel.Phase.Loading -> {
                    SeasonLoadingPane(
                        message = null,
                        modifier = Modifier.weight(1f),
                    )
                }

                is SeasonReportModel.Phase.Failed -> {
                    val feedback = phase.failure.feedback(resource = "赛季报告")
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

                SeasonReportModel.Phase.Empty -> {
                    StateMessageView(
                        icon = Icons.Rounded.Description,
                        title = "暂无赛季报告",
                        modifier = Modifier.weight(1f),
                    )
                }

                SeasonReportModel.Phase.Ready -> {
                    SeasonReportContent(
                        uiState = uiState,
                        onSelectGameType = { selected ->
                            scope.launch { activeModel.selectGameType(selected) }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SeasonReportContent(
    uiState: SeasonReportModel.UiState,
    onSelectGameType: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val record = uiState.report?.record
    val typeWinRows = uiState.typeWinRows
    val topAchievements = uiState.report?.topAchievements.orEmpty()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SeasonReportGameTypeTabs(
            currentGameType = uiState.currentGameType,
            onSelect = onSelectGameType,
        )

        if (record != null) {
            SeasonReportSummaryCard(
                record = record,
                winRate = uiState.winRate,
            )
            SeasonReportRankCard(
                record = record,
                trendText = uiState.trendText,
            )
        }

        if (typeWinRows.isNotEmpty()) {
            SeasonReportTypeCard(
                rows = typeWinRows,
                ratioForWins = { wins -> uiState.typeWinBarRatio(wins) },
            )
        }

        if (topAchievements.isNotEmpty()) {
            SeasonReportAchievementCard(achievements = topAchievements)
        }
    }
}

@Composable
private fun SeasonReportGameTypeTabs(
    currentGameType: Int,
    onSelect: (Int) -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (option in GameTypeCatalog.ordered) {
            val isActive = currentGameType == option.value
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(CircleShape)
                    .semantics { selected = isActive }
                    .clickable(role = Role.Tab) { onSelect(option.value) },
                shape = CircleShape,
                color = if (isActive) AppTheme.primary else palette.card,
                border = if (isActive) null else BorderStroke(1.dp, palette.border),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = option.label,
                        fontSize = 12.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        // 遵循 DESIGN.md：品牌金 #E0AE12 上统一使用深色文字 AppTheme.onPrimary（对比度 ≥ 4.5:1）。
                        color = if (isActive) AppTheme.onPrimary else palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeasonReportSummaryCard(
    record: SeasonRecordInfo,
    winRate: Int,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SeasonCardTitle("赛季总结")
            Row(modifier = Modifier.fillMaxWidth()) {
                SeasonReportStatItem(
                    value = record.matchesPlayed.toString(),
                    label = "总场次",
                    modifier = Modifier.weight(1f),
                )
                SeasonReportStatItem(
                    value = record.wins.toString(),
                    label = "胜场",
                    modifier = Modifier.weight(1f),
                )
                SeasonReportStatItem(
                    value = "${winRate}%",
                    label = "胜率",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SeasonReportStatItem(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            color = palette.textPrimary,
        )
        Text(
            text = label,
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
    }
}

@Composable
private fun SeasonReportRankCard(
    record: SeasonRecordInfo,
    trendText: String?,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SeasonCardTitle("段位变化")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SeasonReportRankValue(
                    value = record.startRankScore.toString(),
                    label = "赛季初始",
                    highlighted = false,
                )
                Text(
                    text = "→",
                    fontSize = 18.sp,
                    color = palette.textMuted,
                )
                SeasonReportRankValue(
                    value = record.endRankScore.toString(),
                    label = "赛季结束",
                    highlighted = record.endRankScore > record.startRankScore,
                )
            }
            Text(
                text = "赛季峰值：${record.peakRankScore} 分",
                fontSize = 13.sp,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            if (record.finalRank > 0) {
                Text(
                    text = "最终排名：第 ${record.finalRank} 名",
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (!record.qualified) {
                Text(
                    text = "本季未达标，未参与赛季排名",
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (!trendText.isNullOrEmpty()) {
                Text(
                    text = trendText,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun SeasonReportRankValue(
    value: String,
    label: String,
    highlighted: Boolean,
) {
    val palette = LocalAppPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            color = if (highlighted) palette.success else palette.textPrimary,
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = palette.textSecondary,
        )
    }
}

@Composable
private fun SeasonReportTypeCard(
    rows: List<SeasonTypeWinRow>,
    ratioForWins: (Int) -> Double,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SeasonCardTitle("各球种胜场")
            for (row in rows) {
                val ratio = ratioForWins(row.wins).toFloat().coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = row.label,
                        fontSize = 12.sp,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(68.dp),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(palette.border),
                    ) {
                        if (ratio > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(ratio)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(AppTheme.primary),
                            )
                        }
                    }
                    Text(
                        text = "${row.wins}胜",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(40.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SeasonReportAchievementCard(
    achievements: List<AchievementDef>,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SeasonCardTitle("本赛季解锁成就")
            for (achievement in achievements) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(palette.brandTint),
                        contentAlignment = Alignment.Center,
                    ) {
                        RemoteImage(
                            url = CdnAsset.urlFor(achievement.icon),
                            contentDescription = achievement.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                            placeholder = {
                                Text(
                                    text = "奖",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.brandStrong,
                                )
                            },
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = achievement.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (achievement.description.isNotEmpty()) {
                            Text(
                                text = achievement.description,
                                fontSize = 11.sp,
                                color = palette.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = formatUnlockTime(achievement.unlockedAt),
                        fontSize = 11.sp,
                        color = palette.textMuted,
                    )
                }
            }
        }
    }
}

private fun formatUnlockTime(value: String?): String {
    if (value.isNullOrEmpty()) return "已解锁"
    val formatted = AppFormat.dateOnly(value)
    return formatted.ifEmpty { value.take(10) }
}
