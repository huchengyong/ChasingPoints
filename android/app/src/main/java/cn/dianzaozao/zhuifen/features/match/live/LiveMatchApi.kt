package cn.dianzaozao.zhuifen.features.match.live

import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.MatchAction
import cn.dianzaozao.zhuifen.features.match.rules.MatchActionValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** 实时计分页与详情页共用的读写入口；写请求统一由模型附加 `client_action_id` 与 `base_revision`。 */
class LiveMatchApi(
    private val session: SessionStore,
    private val json: Json = ApiClient.defaultJson(),
) {
    suspend fun detail(matchId: Long): LiveMatchDetailResponse =
        session.authorizedRequest(ApiQuery.path("/api/match/detail", mapOf("match_id" to matchId)))

    suspend fun current(): LiveCurrentMatchResponse =
        session.authorizedRequest("/api/match/current")

    suspend fun publicDetail(matchId: Long): LiveMatchDetailResponse =
        session.optionalAuthRequest(ApiQuery.path("/api/public/match/detail", mapOf("match_id" to matchId)))

    suspend fun refereeQRCode(matchId: Long): LiveRefereeQRCodeResponse =
        session.authorizedRequest(ApiQuery.path("/api/match/referee/qrcode", mapOf("match_id" to matchId)))

    /** 所有带幂等键的写操作共用；路径与负载由页面模型给出。 */
    suspend fun perform(
        path: String,
        payload: Map<String, MatchActionValue>,
    ): LiveMatchWriteResponse {
        val raw = session.authorizedPost<JsonObject, JsonObject>(
            path = path,
            body = MatchAction.toJsonObject(payload),
        )
        return decodeWriteResponse(raw)
    }

    suspend fun endRound(payload: Map<String, MatchActionValue>): LiveMatchWriteResponse =
        perform(path = "/api/match/round/end", payload = payload)

    suspend fun cancelMatch(matchId: Long): LiveCancelMatchResponse =
        session.authorizedPost(
            path = "/api/match/cancel",
            body = CancelMatchRequest(matchId = matchId),
            serializer = CancelMatchRequest.serializer(),
            deserializer = LiveCancelMatchResponse.serializer(),
        )

    /** 赛制接口没有幂等键，只带修订号；与其他写操作区分开。 */
    suspend fun updateMatchFormat(
        matchId: Long,
        format: String,
        targetWins: Int,
        baseRevision: Long,
    ): LiveMatchWriteResponse {
        val raw = session.authorizedPost<UpdateMatchFormatRequest, JsonObject>(
            path = "/api/match/format",
            body = UpdateMatchFormatRequest(
                matchId = matchId,
                matchFormat = format,
                targetWins = targetWins,
                baseRevision = baseRevision,
            ),
        )
        return decodeWriteResponse(raw)
    }

    suspend fun updateSnookerFormat(
        matchId: Long,
        format: String,
        targetWins: Int,
        baseRevision: Long,
    ): LiveMatchWriteResponse {
        val raw = session.authorizedPost<UpdateSnookerFormatRequest, JsonObject>(
            path = "/api/match/snooker/format",
            body = UpdateSnookerFormatRequest(
                matchId = matchId,
                snookerFormat = format,
                snookerTargetWins = targetWins,
                baseRevision = baseRevision,
            ),
        )
        return decodeWriteResponse(raw)
    }

    private fun decodeWriteResponse(raw: JsonObject): LiveMatchWriteResponse {
        val decoded = try {
            json.decodeFromJsonElement(LiveMatchWriteResponse.serializer(), raw)
        } catch (_: Throwable) {
            throw ApiError(
                message = "服务器响应格式错误",
                statusCode = 200,
                kind = ApiError.Kind.INVALID_RESPONSE,
            )
        }
        val hasLastAction = (raw["snapshot"] as? JsonObject)?.containsKey("last_action") == true
        return decoded.copy(snapshotHasLastActionKey = hasLastAction)
    }

    @Serializable
    private data class CancelMatchRequest(
        val matchId: Long,
    )

    @Serializable
    private data class UpdateMatchFormatRequest(
        val matchId: Long,
        val matchFormat: String,
        val targetWins: Int,
        val baseRevision: Long,
    )

    @Serializable
    private data class UpdateSnookerFormatRequest(
        val matchId: Long,
        val snookerFormat: String,
        val snookerTargetWins: Int,
        val baseRevision: Long,
    )
}
