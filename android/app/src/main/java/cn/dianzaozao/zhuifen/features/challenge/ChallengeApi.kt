package cn.dianzaozao.zhuifen.features.challenge

import cn.dianzaozao.zhuifen.app.ChallengeInfo
import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.serialization.Serializable

/**
 * 约球接口门面，全部经由 `SessionStore.authorizedRequest` / `authorizedPost`。
 */
class ChallengeApi(
    private val session: SessionStore,
) {
    suspend fun summary(): ChallengeSummaryResponse =
        session.authorizedRequest("/api/challenge/summary")

    suspend fun pending(): ChallengePendingResponse {
        val raw: RawPendingResponse = session.authorizedRequest("/api/challenge/pending")
        return ChallengePendingResponse(
            success = raw.success,
            list = raw.list.orEmpty(),
        )
    }

    suspend fun detail(id: Long): ChallengeDetailResponse =
        session.authorizedRequest(ApiQuery.path("/api/challenge/detail", mapOf("id" to id)))

    suspend fun history(beforeId: Long = 0L): ChallengeHistoryResponse {
        val query = linkedMapOf<String, Any?>("page_size" to HISTORY_PAGE_SIZE)
        if (beforeId > 0L) {
            query["before_id"] = beforeId
        }
        val raw: RawHistoryResponse = session.authorizedRequest(ApiQuery.path("/api/challenge/history", query))
        return ChallengeHistoryResponse(
            success = raw.success,
            list = raw.list.orEmpty(),
            nextBeforeId = raw.nextBeforeId,
        )
    }

    suspend fun send(body: SendChallengeBody): SendChallengeResponse =
        session.authorizedPost("/api/challenge/send", body)

    suspend fun accept(
        challengeId: Long,
        confirmCloseOwnPending: Boolean = false,
    ): AcceptChallengeResponse = session.authorizedPost(
        path = "/api/challenge/accept",
        body = AcceptChallengeBody(
            challengeId = challengeId,
            confirmCloseOwnPending = if (confirmCloseOwnPending) true else null,
        ),
    )

    suspend fun reject(challengeId: Long): ChallengeActionResponse =
        session.authorizedPost("/api/challenge/reject", ChallengeIdBody(challengeId = challengeId))

    suspend fun cancel(challengeId: Long): ChallengeActionResponse =
        session.authorizedPost("/api/challenge/cancel", ChallengeIdBody(challengeId = challengeId))

    suspend fun abandon(challengeId: Long): ChallengeActionResponse =
        session.authorizedPost("/api/challenge/abandon", ChallengeIdBody(challengeId = challengeId))

    suspend fun leave(challengeId: Long): ChallengeActionResponse =
        session.authorizedPost("/api/challenge/leave", ChallengeIdBody(challengeId = challengeId))

    suspend fun enter(
        challengeId: Long,
        confirmEarly: Boolean = false,
    ): EnterChallengeResponse = session.authorizedPost(
        path = "/api/challenge/enter",
        body = EnterChallengeBody(
            challengeId = challengeId,
            confirmEarly = if (confirmEarly) true else null,
        ),
    )

    suspend fun opponentCandidates(limit: Int = OPPONENT_CANDIDATE_LIMIT): List<ChallengeOpponentCandidate> {
        val path = ApiQuery.path("/api/opponent/candidates", mapOf("limit" to limit))
        val raw: RawOpponentCandidatesResponse = session.authorizedRequest(path)
        return raw.list.orEmpty()
    }

    @Serializable
    private data class RawPendingResponse(
        val success: Boolean = true,
        val list: List<ChallengeInfo>? = null,
    )

    @Serializable
    private data class RawHistoryResponse(
        val success: Boolean = true,
        val list: List<ChallengeInfo>? = null,
        val nextBeforeId: Long? = null,
    )

    @Serializable
    private data class RawOpponentCandidatesResponse(
        val success: Boolean = true,
        val list: List<ChallengeOpponentCandidate>? = null,
    )

    companion object {
        const val HISTORY_PAGE_SIZE: Int = 20
        const val OPPONENT_CANDIDATE_LIMIT: Int = 30
    }
}
