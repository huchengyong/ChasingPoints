package cn.dianzaozao.zhuifen.features.achievement

import cn.dianzaozao.zhuifen.app.NotificationInfo
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** 迁移自 `uniapp/utils/honor-wall.js` 与 iOS `HonorWallRules.swift`，荣誉墙的展示与加载判定。 */
enum class HonorWallTab(
    val rawValue: String,
    val label: String,
) {
    CAREER("career", "生涯成就"),
    SEASON("season", "当前赛季"),
    HISTORY("history", "历届荣誉");

    companion object {
        fun fromRawValue(raw: String?): HonorWallTab? =
            entries.firstOrNull { it.rawValue == raw }
    }
}

data class HonorWallOptions(
    val userId: Long,
    val gameType: Int,
    val tab: HonorWallTab,
    val historySeasonId: Long,
)

data class HonorWallSummaryItem(
    val key: String,
    val label: String,
    val value: String,
)

data class HonorWallUpcomingItem(
    val achievement: AchievementDef,
    val progress: Int,
    val threshold: Int,
    val progressPercent: Int,
    val progressText: String,
    val remainingText: String,
) {
    val id: Long
        get() = achievement.id
}

data class HonorWallUpcomingSection(
    val hidden: Boolean,
    val completed: Boolean,
    val items: List<HonorWallUpcomingItem>,
)

data class HonorWallChallengeItem(
    val key: String,
    val name: String,
    val description: String,
    val progress: Int,
    val threshold: Int,
    val completed: Boolean,
    /** 小程序 static 目录里的挑战图标路径；空串表示用兜底图标。 */
    val iconPath: String,
    val progressPercent: Int,
    val progressText: String,
    val remainingText: String,
) {
    val id: String
        get() = key
}

enum class HonorWallSeasonMode {
    UNAVAILABLE,
    NOT_STARTED,
    ACTIVE,
}

data class HonorWallSeasonState(
    val mode: HonorWallSeasonMode,
    val title: String,
    val description: String,
)

data class HonorWallRecentHonor(
    val id: Long,
    val sourceType: String,
    val icon: String,
    val name: String,
    val sourceLabel: String,
    val detailText: String,
    val earnedAt: String,
)

data class HonorWallSeasonOption(
    val id: Long,
    val label: String,
)

enum class HonorWallLoadErrorKind {
    NETWORK,
    PERMISSION,
    SESSION,
    SERVER,
}

data class HonorWallLoadError(
    val kind: HonorWallLoadErrorKind,
    val title: String,
    val description: String,
    val showRetry: Boolean,
)

data class HonorWallSeasonRollover(
    val title: String,
    val content: String,
    val confirmText: String,
    val cancelText: String,
    val showCancel: Boolean,
    /** 可选的赛季回顾路径；空串表示不提供回顾入口。 */
    val reportUrl: String,
)

/** 只认最后一次请求，旧响应晚到时直接丢弃。 */
class LatestRequestGuard {
    private var latestRequestId = 0

    fun next(): Int {
        latestRequestId += 1
        return latestRequestId
    }

    fun isLatest(requestId: Int): Boolean = requestId == latestRequestId
}

object HonorWallRules {
    const val seasonReportPath: String = "/subPages/season/report"

    private val supportedGameTypes: Set<Int> = setOf(1, 2, 3, 4)

    private val sourceLabels: Map<String, String> = mapOf(
        "achievement" to "生涯成就",
        "season" to "赛季荣誉",
        "tournament" to "赛事荣誉",
    )

    private val gameTypeLabels: Map<Int, String> = mapOf(
        1 to "斯诺克",
        2 to "九球追分",
        3 to "中式八球",
        4 to "美式九球",
    )

    private val challengeIconPaths: Map<String, String> = mapOf(
        "season_matches_20" to "/static/images/achievements/season_matches_20.png",
        "season_wins_10" to "/static/images/achievements/season_wins_10.png",
        "season_tournament_finish_1" to "/static/images/achievements/season_tournament_finish_1.png",
    )

    private val rolloverJson = ApiClient.defaultJson()

    fun normalizeGameType(value: Int?): Int =
        if (value != null && value in supportedGameTypes) value else 3

    fun normalizeOptions(
        userId: Long = 0L,
        gameType: Int? = null,
        tab: String? = null,
        historySeasonId: Long = 0L,
    ): HonorWallOptions = HonorWallOptions(
        userId = userId,
        gameType = normalizeGameType(gameType),
        tab = HonorWallTab.fromRawValue(tab) ?: HonorWallTab.CAREER,
        historySeasonId = historySeasonId,
    )

    /** 取代小程序页面路径：只返回跳转该页需要的路由参数，有值才带用户与赛季。 */
    fun routeQuery(
        userId: Long = 0L,
        gameType: Int = 3,
        tab: HonorWallTab = HonorWallTab.CAREER,
        historySeasonId: Long = 0L,
    ): Map<String, String> = buildMap {
        put("game_type", normalizeGameType(gameType).toString())
        put("tab", tab.rawValue)
        if (userId > 0L) put("user_id", userId.toString())
        if (historySeasonId > 0L) put("history_season_id", historySeasonId.toString())
    }

    fun tabs(viewerScope: String): List<HonorWallTab> =
        if (viewerScope == "friend") {
            listOf(HonorWallTab.CAREER, HonorWallTab.HISTORY)
        } else {
            HonorWallTab.entries
        }

    fun careerSummaryItems(
        summary: HonorWallSummary,
        gameType: Int,
        gameTypeLabel: String,
    ): List<HonorWallSummaryItem> {
        val selected = normalizeGameType(gameType)
        val specialtyLabel = gameTypeLabel.ifEmpty { gameTypeLabels[selected].orEmpty() }
        return listOf(
            HonorWallSummaryItem(
                key = "universal",
                label = "通用成就",
                value = "${max(0, summary.universalUnlocked)}/${max(0, summary.universalTotal)}",
            ),
            HonorWallSummaryItem(
                key = "specialty",
                label = "${specialtyLabel}绝技",
                value = "${max(0, summary.specialtyUnlocked)}/${max(0, summary.specialtyTotal)}",
            ),
            HonorWallSummaryItem(
                key = "season",
                label = "赛季荣誉",
                value = max(0, summary.seasonHonors).toString(),
            ),
            HonorWallSummaryItem(
                key = "tournament",
                label = "赛事荣誉",
                value = max(0, summary.tournamentHonors).toString(),
            ),
        )
    }

    fun upcomingSection(
        achievements: List<AchievementDef>,
        gameType: Int,
        viewerScope: String,
    ): HonorWallUpcomingSection {
        if (viewerScope == "friend") {
            return HonorWallUpcomingSection(hidden = true, completed = false, items = emptyList())
        }

        val selected = normalizeGameType(gameType)
        val applicable = achievements.filter { it.gameType == 0 || it.gameType == selected }
        val locked = applicable.mapIndexedNotNull { index, item ->
            if (item.unlocked || item.threshold <= 0) return@mapIndexedNotNull null
            val progress = max(0, item.progress)
            val threshold = max(0, item.threshold)
            IndexedUpcoming(
                order = index,
                item = HonorWallUpcomingItem(
                    achievement = item,
                    progress = progress,
                    threshold = threshold,
                    progressPercent = progressPercent(progress = progress, threshold = threshold),
                    progressText = "$progress/$threshold",
                    remainingText = "还差 ${max(0, threshold - progress)} 达成",
                ),
            )
        }.sortedWith(
            compareByDescending<IndexedUpcoming> { it.item.progressPercent }
                .thenBy { it.order }
                .thenBy { it.item.id },
        )

        return HonorWallUpcomingSection(
            hidden = false,
            completed = applicable.isNotEmpty() && locked.isEmpty(),
            items = locked.take(3).map { it.item },
        )
    }

    fun upcomingEmptyText(section: HonorWallUpcomingSection, gameTypeLabel: String): String =
        if (section.completed) {
            "通用成就与${gameTypeLabel}绝技已全部达成"
        } else {
            "暂无可追踪的成就目标"
        }

    fun loadError(category: LoadFailure.Category): HonorWallLoadError = when (category) {
        LoadFailure.Category.SESSION -> HonorWallLoadError(
            kind = HonorWallLoadErrorKind.SESSION,
            title = "登录状态已失效",
            description = "请重新登录后查看荣誉墙",
            showRetry = false,
        )
        LoadFailure.Category.NETWORK -> HonorWallLoadError(
            kind = HonorWallLoadErrorKind.NETWORK,
            title = "荣誉墙暂时没加载出来",
            description = "请检查网络后重试，已有荣誉不会受到影响",
            showRetry = true,
        )
        LoadFailure.Category.PERMISSION -> HonorWallLoadError(
            kind = HonorWallLoadErrorKind.PERMISSION,
            title = "暂无查看权限",
            description = "仅本人或好友可以查看该荣誉墙",
            showRetry = false,
        )
        else -> HonorWallLoadError(
            kind = HonorWallLoadErrorKind.SERVER,
            title = "荣誉墙暂时无法加载",
            description = "服务开小差了，请稍后重试",
            showRetry = true,
        )
    }

    fun progressPercent(
        progress: Int = 0,
        threshold: Int = 0,
        completed: Boolean = false,
        unlocked: Boolean = false,
    ): Int {
        if (completed || unlocked) return 100
        if (threshold <= 0) return 0
        val percent = ((max(0, progress).toDouble() / threshold.toDouble()) * 100.0).roundToInt()
        return min(100, percent)
    }

    fun challengeItem(challenge: SeasonChallengeInfo): HonorWallChallengeItem {
        val progress = max(0, challenge.progress)
        val threshold = max(0, challenge.threshold)
        val completed = challenge.completed || (threshold > 0 && progress >= threshold)

        return HonorWallChallengeItem(
            key = challenge.key,
            name = challenge.name,
            description = challenge.description,
            progress = progress,
            threshold = threshold,
            completed = completed,
            iconPath = challengeIconPaths[challenge.key].orEmpty(),
            progressPercent = progressPercent(
                progress = progress,
                threshold = threshold,
                completed = completed,
            ),
            progressText = if (completed) "已完成" else "$progress/$threshold",
            remainingText = if (completed) "本赛季已达成" else "还差 ${max(0, threshold - progress)} 完成",
        )
    }

    fun currentSeasonState(
        currentSeason: HonorWallSeasonInfo?,
        seasonState: String,
    ): HonorWallSeasonState {
        val normalizedState = seasonState.trim()
        val hasCurrentSeason = (currentSeason?.seasonId ?: 0L) > 0L

        if (normalizedState == "unavailable") {
            return HonorWallSeasonState(
                mode = HonorWallSeasonMode.UNAVAILABLE,
                title = "赛季数据更新中",
                description = "赛季排期正在校验，生涯成就与历届荣誉不会受到影响。",
            )
        }
        if (normalizedState == "not_started" || !hasCurrentSeason) {
            return HonorWallSeasonState(
                mode = HonorWallSeasonMode.NOT_STARTED,
                title = "赛季尚未开启",
                description = "首个赛季开启后，这里会展示赛季挑战与当前进度。",
            )
        }
        val name = currentSeason?.seasonName?.ifEmpty { "当前赛季" } ?: "当前赛季"
        return HonorWallSeasonState(
            mode = HonorWallSeasonMode.ACTIVE,
            title = name,
            description = "挑战按当前赛季与球种独立累计，新赛季会从零开始。",
        )
    }

    fun recentHonor(item: HonorItem): HonorWallRecentHonor {
        val sourceLabel = sourceLabels[item.sourceType] ?: "荣誉"
        val detailText = when {
            !item.rewardTitleName.isNullOrEmpty() -> "同时获得称号「${item.rewardTitleName}」"
            !item.description.isNullOrEmpty() -> item.description
            !item.sourceRefName.isNullOrEmpty() -> item.sourceRefName
            else -> "已永久记录"
        }

        return HonorWallRecentHonor(
            id = item.id,
            sourceType = item.sourceType,
            icon = item.icon.orEmpty(),
            name = item.name,
            sourceLabel = sourceLabel,
            detailText = detailText,
            earnedAt = item.earnedAt,
        )
    }

    fun historySeasonOptions(honors: List<HonorItem>): List<HonorWallSeasonOption> {
        val seen = HashSet<Long>()
        val result = ArrayList<HonorWallSeasonOption>()
        for (item in honors) {
            val seasonId = item.sourceRefId ?: continue
            if (item.sourceType != "season" || seasonId <= 0L || !seen.add(seasonId)) {
                continue
            }
            val name = item.sourceRefName ?: item.name
            result.add(
                HonorWallSeasonOption(
                    id = seasonId,
                    label = name.ifEmpty { "赛季 $seasonId" },
                ),
            )
        }
        return result
    }

    fun seasonDateText(season: HonorWallSeasonInfo?): String {
        if (season == null) return ""
        return "${formatDate(season.startDate)} - ${formatDate(season.endDate)}"
    }

    fun formatDate(value: String): String =
        AppFormat.dateOnlyLiteral(value, separator = ".")

    fun latestUnreadSeasonRollover(list: List<NotificationInfo>): NotificationInfo? =
        list.asSequence()
            .filter { it.type == "season_rollover" && !it.isRead }
            .sortedWith(
                compareByDescending<NotificationInfo> { it.createdAt }
                    .thenByDescending { it.id },
            )
            .firstOrNull()

    fun seasonRollover(
        notification: NotificationInfo,
        allowReport: Boolean = true,
    ): HonorWallSeasonRollover {
        val data = decodeRolloverData(notification.data)
        val fromName = nonEmpty(data?.fromSeasonName) ?: "上一赛季"
        val toName = nonEmpty(data?.toSeasonName).orEmpty()
        val intermission = (data?.intermission ?: false) || ((data?.toSeasonId ?: 0L) == 0L)

        val lines = mutableListOf(
            "$fromName 已归档，生涯成就保持不变。",
            "赛季挑战已归档 ${data?.challengeArchivedCount ?: 0} 项，其中完成 ${data?.challengeCompletedCount ?: 0} 项。",
            "赛季荣誉已记录 ${data?.seasonTitleCount ?: 0} 枚。",
        )
        if (intermission) {
            lines.add("当前处于赛季间歇期，新赛季开启后会自动更新。")
        } else {
            val targetName = toName.ifEmpty { "新赛季" }
            lines.add("$targetName 已自动开启，赛季挑战从零开始。")
        }

        val url = data?.url.orEmpty()
        val reportUrl = if (allowReport && url.startsWith("$seasonReportPath?")) url else ""

        return HonorWallSeasonRollover(
            title = if (intermission) "$fromName 已结算" else "${toName.ifEmpty { "新赛季" }} 已开启",
            content = lines.joinToString("\n"),
            confirmText = if (reportUrl.isEmpty()) "知道了" else "查看回顾",
            cancelText = "知道了",
            showCancel = reportUrl.isNotEmpty(),
            reportUrl = reportUrl,
        )
    }

    private fun nonEmpty(value: String?): String? =
        value?.takeIf { it.isNotEmpty() }

    private fun decodeRolloverData(raw: String): SeasonRolloverData? =
        runCatching {
            rolloverJson.decodeFromString<SeasonRolloverData>(raw)
        }.getOrNull()

    private data class IndexedUpcoming(
        val order: Int,
        val item: HonorWallUpcomingItem,
    )

    @Serializable
    private data class SeasonRolloverData(
        val fromSeasonName: String? = null,
        val toSeasonId: Long? = null,
        val toSeasonName: String? = null,
        val intermission: Boolean? = null,
        val challengeArchivedCount: Int? = null,
        val challengeCompletedCount: Int? = null,
        val seasonTitleCount: Int? = null,
        val url: String? = null,
    )
}
