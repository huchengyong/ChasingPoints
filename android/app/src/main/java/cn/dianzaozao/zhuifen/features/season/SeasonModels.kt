package cn.dianzaozao.zhuifen.features.season

import cn.dianzaozao.zhuifen.features.achievement.AchievementDef
import kotlinx.serialization.Serializable

// 字段与 `backend/chasing_points.api` 的赛季模块及 iOS `SeasonModels.swift` 1:1 对齐。

@Serializable
data class SeasonInfo(
    val id: Long = 0L,
    val name: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val startAt: String = "",
    val endAtExclusive: String = "",
    val status: Int = 0,
    val rankResetRatio: Double = 0.0,
    val qualifyMinMatches: Int = 0,
    val qualifyMinOpponents: Int = 0,
)

@Serializable
data class SeasonRecordInfo(
    val seasonId: Long = 0L,
    val seasonName: String = "",
    val startRankScore: Int = 0,
    val endRankScore: Int = 0,
    val peakRankScore: Int = 0,
    val matchesPlayed: Int = 0,
    val wins: Int = 0,
    val finalRank: Int = 0,
    val distinctOpponents: Int = 0,
    val qualified: Boolean = false,
)

@Serializable
data class SeasonLeaderboardItem(
    val rank: Int = 0,
    val userId: Long = 0L,
    val nickname: String = "",
    val avatar: String = "",
    val rankScore: Int = 0,
    val peakScore: Int = 0,
    val matchesPlayed: Int = 0,
    val wins: Int = 0,
    /** 旧服务端不返回达标标记。 */
    val qualified: Boolean? = null,
) {
    val id: Long
        get() = userId
}

@Serializable
data class SeasonCurrentResponse(
    val seasonState: String = "",
    val season: SeasonInfo? = null,
)

@Serializable
data class SeasonLeaderboardResponse(
    val total: Long = 0L,
    val list: List<SeasonLeaderboardItem> = emptyList(),
)

@Serializable
data class SeasonOverviewResponse(
    val seasonState: String = "",
    val season: SeasonInfo? = null,
    val record: SeasonRecordInfo? = null,
    val myRank: Int = 0,
    val leaderboard: List<SeasonLeaderboardItem> = emptyList(),
    val availability: Map<String, Boolean>? = null,
)

@Serializable
data class SeasonReportData(
    val record: SeasonRecordInfo? = null,
    val rankTrend: List<Int>? = null,
    val winRateByType: Map<String, Int>? = null,
    val topAchievements: List<AchievementDef>? = null,
)

@Serializable
data class SeasonReportResponse(
    val report: SeasonReportData? = null,
)

@Serializable
data class SeasonHistoryItem(
    val season: SeasonInfo? = null,
    val record: SeasonRecordInfo? = null,
)

@Serializable
data class SeasonHistoryResponse(
    val total: Long = 0L,
    val list: List<SeasonHistoryItem> = emptyList(),
)
