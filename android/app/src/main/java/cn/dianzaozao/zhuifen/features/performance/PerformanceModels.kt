package cn.dianzaozao.zhuifen.features.performance

import kotlinx.serialization.Serializable

// 表现分析的窄解码模型，字段与 `backend/chasing_points.api` 的 GetMemberPerformanceResp 及 iOS `PerformanceModels.swift` 1:1 对齐。

@Serializable
data class PerformanceRating(
    val rating: Int = 0,
    /** at_least=至少 at_most=至多，缺省为精确值。 */
    val bound: String? = null,
)

@Serializable
data class PerformanceMonthPreview(
    val month: String = "",
    val sampleCount: Int = 0,
    /** 本月少于 3 场时为 null。 */
    val rating: PerformanceRating? = null,
)

@Serializable
data class PerformanceSummary(
    val wins: Int = 0,
    val expectedWins: Double = 0.0,
    val winsDiff: Double = 0.0,
    /** 样本少于 5 场时为 null。 */
    val rating: PerformanceRating? = null,
)

@Serializable
data class PerformanceMatchItem(
    val matchId: Long = 0L,
    val opponentName: String = "",
    val opponentAvatar: String = "",
    val opponentBeforeScore: Int = 0,
    val expectedWinRate: Double = 0.0,
    val playedAt: String = "",
)

@Serializable
data class PerformanceMonthItem(
    val month: String = "",
    val sampleCount: Int = 0,
    /** 该月少于 3 场时为 null。 */
    val rating: PerformanceRating? = null,
    val endRankScore: Int = 0,
    /** 读取上限截断了该月数据。 */
    val incomplete: Boolean? = null,
)

@Serializable
data class PerformanceResponse(
    val success: Boolean = true,
    val gameType: Int = 0,
    /** true=非有效会员，只返回样本数与本月预览。 */
    val locked: Boolean = false,
    val sampleCount: Int = 0,
    /** 仅 locked 时返回。 */
    val monthPreview: PerformanceMonthPreview? = null,
    /** 以下四项仅有效会员返回。 */
    val summary: PerformanceSummary? = null,
    val bestWin: PerformanceMatchItem? = null,
    val worstLoss: PerformanceMatchItem? = null,
    /** 最近 6 个自然月。 */
    val months: List<PerformanceMonthItem>? = null,
)
