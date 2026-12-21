package cn.dianzaozao.zhuifen.features.opponents

import kotlinx.serialization.Serializable

/**
 * 过往对手窄解码模型，字段与 `backend/chasing_points.api` 的 `OpponentRecordItem` / `GetOpponentListResp` 对齐。
 */
@Serializable
data class OpponentRecord(
    val id: Long,
    val name: String = "",
    val avatar: String = "",
    val totalMatches: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val winRate: Double = 0.0,
    val lastMatchAt: String = "",
)

@Serializable
data class OpponentListResponse(
    val success: Boolean = true,
    val message: String? = null,
    val hidden: Boolean = false,
    val totalOpponents: Int = 0,
    val totalMatches: Int = 0,
    val totalWins: Int = 0,
    val total: Long = 0L,
    val list: List<OpponentRecord>? = null,
)
