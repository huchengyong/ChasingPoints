package cn.dianzaozao.zhuifen.features.match.share

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.MatchSummaryItem
import kotlinx.serialization.Serializable

/**
 * `GET /api/share/match` 的数据，字段与 `backend/chasing_points.api` 的 `MatchShareData` 对齐。
 * `ApiClient` 会自动解包响应的 `data` 层，因此这里直接解码分享数据本身。
 */
@Serializable
data class ShareResultData(
    val matchId: Long = 0L,
    val gameType: Int = 0,
    val gameTypeName: String = "",
    val myName: String = "",
    val myAvatar: String = "",
    val myScore: Int = 0,
    val opponentName: String = "",
    val opponentAvatar: String = "",
    val opponentScore: Int = 0,
    val myVipLevel: Int? = null,
    val opponentVipLevel: Int? = null,
    val myRankLevel: Int? = null,
    val opponentRankLevel: Int? = null,
    val result: String = "",
    val matchTime: String = "",
    val rankChange: Int = 0,
    val visibility: String? = null,
    val matchMode: String? = null,
    val summaryHighlights: List<MatchSummaryItem>? = null,
    val summaryStats: List<MatchSummaryItem>? = null,
)

/** 战绩海报数据接口门面。 */
class ShareResultApi(
    private val session: SessionStore,
) {
    suspend fun matchShareData(matchId: Long): ShareResultData {
        val path = ApiQuery.path("/api/share/match", mapOf("match_id" to matchId))
        return session.authorizedRequest(path)
    }
}
