package cn.dianzaozao.zhuifen.features.reputation

import kotlinx.serialization.Serializable

/**
 * 信誉明细的窄解码模型，字段与 `backend/chasing_points.api` 及 iOS `ReputationModels.swift` 对齐。
 * 后端业务失败时 Go 的 nil slice 会编码成 `null`，列表按可空解码后归一为空列表。
 */
@Serializable
data class ReputationLog(
    val id: Long,
    val matchId: Long? = null,
    val changeType: String = "",
    val changeTypeText: String = "",
    val reasonCode: String = "",
    val reasonText: String = "",
    val changeScore: Int = 0,
    val beforeScore: Int = 0,
    val afterScore: Int = 0,
    val createdAt: String = "",
) {
    val displayReason: String
        get() = reasonText.ifEmpty { "信誉变更" }

    val displayType: String
        get() = changeTypeText.ifEmpty { "记录" }

    /** 与小程序 `formatChangeScore` 一致：正数加 `+`，不补千分位。 */
    val changeScoreText: String
        get() = if (changeScore > 0) "+$changeScore" else changeScore.toString()

    val isMatchLog: Boolean
        get() = (matchId ?: 0L) > 0L
}

@Serializable
data class ReputationLogsResponse(
    val success: Boolean = false,
    val total: Int = 0,
    val list: List<ReputationLog>? = null,
)
