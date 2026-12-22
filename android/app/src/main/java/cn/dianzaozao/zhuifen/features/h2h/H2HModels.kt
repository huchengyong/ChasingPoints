package cn.dianzaozao.zhuifen.features.h2h

import cn.dianzaozao.zhuifen.features.match.history.MatchListItem
import kotlinx.serialization.Serializable

/**
 * 交锋记录窄解码模型，字段与 `backend/chasing_points.api` 的 `H2HOverviewResp` / `H2HHistoryResp` 对齐。
 * `stats` / `opponent` 是 Go 指针，可分区块失败返回 null；`list` 是 nil slice 时编码成 null。
 */
@Serializable
data class H2HOpponent(
    val id: Long = 0L,
    val name: String = "",
    val avatar: String = "",
)

@Serializable
data class H2HStats(
    val totalMatches: Int = 0,
    val myWins: Int = 0,
    val opponentWins: Int = 0,
    val winRate: Double = 0.0,
    val avgScoreDiff: Double = 0.0,
    val maxWinStreak: Int = 0,
)

@Serializable
data class H2HOverviewResponse(
    val success: Boolean = true,
    val message: String? = null,
    val hidden: Boolean = false,
    val opponent: H2HOpponent? = null,
    val stats: H2HStats? = null,
    val total: Long = 0L,
    val list: List<MatchListItem>? = null,
    val hasMore: Boolean = false,
    val availability: Map<String, Boolean>? = null,
)

@Serializable
data class H2HHistoryResponse(
    val success: Boolean = true,
    val message: String? = null,
    val hidden: Boolean = false,
    val total: Long = 0L,
    val list: List<MatchListItem>? = null,
)
