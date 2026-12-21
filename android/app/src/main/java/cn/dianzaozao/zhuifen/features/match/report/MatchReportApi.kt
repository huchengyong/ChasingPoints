package cn.dianzaozao.zhuifen.features.match.report

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.MatchReport
import cn.dianzaozao.zhuifen.features.match.rules.MatchRewardItem
import cn.dianzaozao.zhuifen.features.match.rules.MatchRewardSummary
import kotlinx.serialization.Serializable

/**
 * 赛果页请求门面，对应 `GET /api/match/detail` 与 `GET /api/match/reward-summary`。
 */
class MatchReportApi(
    private val session: SessionStore,
) {
    suspend fun report(matchId: Long): MatchReport {
        val path = ApiQuery.path("/api/match/detail", mapOf("match_id" to matchId))
        val response: MatchDetailEnvelope = session.authorizedRequest(path)
        return response.match
    }

    suspend fun rewardSummary(matchId: Long): MatchRewardSummary {
        val path = ApiQuery.path("/api/match/reward-summary", mapOf("match_id" to matchId))
        val raw: RawMatchRewardSummaryResponse = session.authorizedRequest(path)
        return MatchRewardSummary(
            status = raw.status,
            list = raw.list.orEmpty(),
            message = raw.message,
        )
    }

    @Serializable
    private data class MatchDetailEnvelope(
        val match: MatchReport,
    )

    @Serializable
    private data class RawMatchRewardSummaryResponse(
        val status: String = "",
        val list: List<MatchRewardItem>? = null,
        val message: String? = null,
    )
}
