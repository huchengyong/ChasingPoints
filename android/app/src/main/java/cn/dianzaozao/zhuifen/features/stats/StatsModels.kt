package cn.dianzaozao.zhuifen.features.stats

import kotlinx.serialization.Serializable

// 竞技分析的窄解码模型，字段与 `backend/chasing_points.api` 的 GetStatsOverviewResp 及 iOS `StatsModels.swift` 1:1 对齐。
// 概览接口按区块返回 availability：某区块读取失败时对应列表可能为 null，由页面模型决定沿用旧数据还是归一为空列表。

@Serializable
data class StatsGameTypeStats(
    val gameType: Int = 0,
    val gameTypeName: String = "",
    val totalMatches: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val winRate: Double = 0.0,
    val highestScore: Int = 0,
)

@Serializable
data class StatsTrendPoint(
    val matchId: Long = 0L,
    val matchTime: String = "",
    val winRate: Double = 0.0,
    /** 段位分趋势才有；omitempty 时缺省。 */
    val rankScore: Int? = null,
    val result: Int = 0,
)

@Serializable
data class StatsHighScoreRecord(
    val matchId: Long = 0L,
    val score: Int = 0,
    val gameType: Int = 0,
    val gameTypeName: String = "",
    val opponentName: String = "",
    val matchTime: String = "",
)

@Serializable
data class StatsDurationStats(
    val averageSeconds: Int = 0,
    val fastestSeconds: Int = 0,
    val longestSeconds: Int = 0,
    val totalMatches: Int = 0,
)

@Serializable
data class StatsOpponentStrengthItem(
    val rankRange: String = "",
    val matches: Int = 0,
    val wins: Int = 0,
    val winRate: Double = 0.0,
)

@Serializable
data class StatsOverviewResponse(
    val success: Boolean = true,
    val byGameType: List<StatsGameTypeStats>? = null,
    val recentTrend: List<StatsTrendPoint>? = null,
    val rankScoreTrend: List<StatsTrendPoint>? = null,
    val singleHighScores: List<StatsHighScoreRecord>? = null,
    val duration: StatsDurationStats? = null,
    val opponentStrength: List<StatsOpponentStrengthItem>? = null,
    val availability: Map<String, Boolean>? = null,
) {
    /** 与小程序/iOS 一致：`availability[scope] == false` 的分区不覆盖已有数据。 */
    fun merged(previous: StatsOverviewResponse?): StatsOverviewResponse {
        fun isAvailable(scope: String): Boolean = availability?.get(scope) != false
        return StatsOverviewResponse(
            success = success,
            byGameType = if (isAvailable("by_game_type")) byGameType else previous?.byGameType,
            recentTrend = if (isAvailable("recent_trend")) recentTrend else previous?.recentTrend,
            rankScoreTrend = if (isAvailable("rank_score_trend")) rankScoreTrend else previous?.rankScoreTrend,
            singleHighScores = if (isAvailable("single_high_scores")) singleHighScores else previous?.singleHighScores,
            duration = if (isAvailable("duration")) duration else previous?.duration,
            opponentStrength = if (isAvailable("opponent_strength")) opponentStrength else previous?.opponentStrength,
            availability = availability,
        )
    }
}
