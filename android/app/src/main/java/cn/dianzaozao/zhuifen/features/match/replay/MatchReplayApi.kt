package cn.dianzaozao.zhuifen.features.match.replay

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.MatchReplayResponse

/** 单场复盘的读取入口，经由 `SessionStore.authorizedRequest`。 */
class MatchReplayApi(
    private val session: SessionStore,
) {
    suspend fun replay(matchId: Long): MatchReplayResponse =
        session.authorizedRequest(
            path = ApiQuery.path("/api/member/match-replay", mapOf("match_id" to matchId)),
        )
}
