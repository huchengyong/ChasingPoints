package cn.dianzaozao.zhuifen.features.match.start

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.MatchInvitePreviewResponse
import cn.dianzaozao.zhuifen.features.match.rules.MatchInviteResolveResponse
import cn.dianzaozao.zhuifen.features.match.rules.OngoingMatchRef
import cn.dianzaozao.zhuifen.features.match.rules.RefereeJoin
import cn.dianzaozao.zhuifen.features.match.rules.StartMatchRequest
import cn.dianzaozao.zhuifen.features.match.rules.StartMatchResponse
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// 扫码开局与执裁共用的一组接口模型；字段与 backend/chasing_points.api 对齐，
// 共享输入/响应模型直接复用 `features.match.rules` 中的定义。

@Serializable
data class PreviewMatchInviteRequest(
    val inviteToken: String,
) {
    /** 邀请 token 为敏感凭据，打印时脱敏。 */
    override fun toString(): String = "PreviewMatchInviteRequest(inviteToken=<redacted>)"
}

@Serializable
data class ReleaseMatchInviteResponse(
    val success: Boolean = false,
)

@Serializable
data class ResolveMatchInviteCodeRequest(
    val inviteCode: String,
) {
    /** 匹配短码为凭据，打印时脱敏。 */
    override fun toString(): String = "ResolveMatchInviteCodeRequest(inviteCode=<redacted>)"
}

/** `GetCurrentMatchResp`。 */
@Serializable
data class GetCurrentMatchResponse(
    val success: Boolean = false,
    val match: OngoingMatchRef? = null,
)

/** `RefereePreviewInfo`：数字边界字段显式标注 `@SerialName` 确保与契约 100% 一致。 */
@Serializable
data class RefereePreviewInfo(
    @SerialName("player1_id") val player1Id: Long = 0L,
    @SerialName("player1_name") val player1Name: String = "",
    @SerialName("player1_avatar") val player1Avatar: String = "",
    @SerialName("player2_id") val player2Id: Long = 0L,
    @SerialName("player2_name") val player2Name: String = "",
    @SerialName("player2_avatar") val player2Avatar: String = "",
    @SerialName("player1_score") val player1Score: Int = 0,
    @SerialName("player2_score") val player2Score: Int = 0,
    val gameType: Int = 0,
    val gameTypeName: String = "",
    val matchMode: String? = null,
    val visibility: String? = null,
    val status: Int = 0,
    val statusText: String = "",
)

@Serializable
data class RefereePreviewResponse(
    val success: Boolean = false,
    val message: String? = null,
    val preview: RefereePreviewInfo? = null,
)

@Serializable
data class JoinMatchRefereeResponse(
    val success: Boolean = false,
    val message: String? = null,
    val matchId: Long? = null,
    val match: OngoingMatchRef? = null,
)

/**
 * 扫码开局、执裁与选择球友的请求门面；需要登录的接口统一经由 `SessionStore.authorizedPost` / `authorizedRequest`。
 */
class MatchStartApi(
    val session: SessionStore,
) {
    suspend fun previewMatchInvite(inviteToken: String): MatchInvitePreviewResponse =
        session.authorizedPost(
            path = "/api/match/invite/preview",
            body = PreviewMatchInviteRequest(inviteToken = inviteToken.trim()),
        )

    suspend fun resolveMatchInviteCode(inviteCode: String): MatchInviteResolveResponse =
        session.authorizedPost(
            path = "/api/match/invite/resolve",
            body = ResolveMatchInviteCodeRequest(inviteCode = inviteCode.trim()),
        )

    /** 交还匹配码的占用，只会释放自己的占用。 */
    suspend fun releaseMatchInvite(inviteToken: String): ReleaseMatchInviteResponse =
        session.authorizedPost(
            path = "/api/match/invite/release",
            body = PreviewMatchInviteRequest(inviteToken = inviteToken),
        )

    suspend fun previewMatchReferee(join: RefereeJoin): RefereePreviewResponse =
        session.authorizedPost(
            path = "/api/match/referee/preview",
            body = join,
        )

    suspend fun joinMatchReferee(join: RefereeJoin): JoinMatchRefereeResponse =
        session.authorizedPost(
            path = "/api/match/referee/join",
            body = join,
        )

    suspend fun startMatch(payload: StartMatchRequest): StartMatchResponse =
        session.authorizedPost(
            path = "/api/match/start",
            body = payload,
        )

    suspend fun currentMatch(): GetCurrentMatchResponse =
        session.authorizedRequest(path = "/api/match/current")

    suspend fun opponentCandidates(limit: Int = OPPONENT_CANDIDATE_LIMIT): List<OpponentCandidate> {
        val path = ApiQuery.path("/api/opponent/candidates", mapOf("limit" to limit))
        val response: OpponentCandidatesResponse = session.authorizedRequest(path)
        return response.list.orEmpty()
    }

    companion object {
        const val OPPONENT_CANDIDATE_LIMIT: Int = 30
    }
}
