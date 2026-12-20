package cn.dianzaozao.zhuifen.features.challenge

import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.ChallengeInfo
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject

/** 约球模块虚构测试夹具，字段与 `backend/chasing_points.api` 约球段对齐。 */
internal object ChallengeFixtures {
    private val json = ApiClient.defaultJson()

    val allAvailabilityJson: String =
        """{"current_match":true,"current_challenge":true,"challenge_received_count":true,"unread_count":true,"pending_friend_request_count":true,"latest_season_rollover":true}"""

    fun bootstrapJson(
        serverTime: String = "2026-08-25 12:00:00",
        currentChallenge: JSONObject? = null,
    ): String = JSONObject().apply {
        put("success", true)
        put("current_match", JSONObject.NULL)
        put("current_challenge", currentChallenge ?: JSONObject.NULL)
        put("received_pending_challenge_count", 0)
        put("server_time", serverTime)
        put("unread_count", 0)
        put("pending_friend_request_count", 0)
        put("latest_season_rollover", JSONObject.NULL)
        put("availability", JSONObject(allAvailabilityJson))
    }.toString()

    fun challengeJson(
        id: Long = 1L,
        status: Int = 0,
        matchId: Long = 0L,
        fromUserId: Long = 18L,
        fromNickname: String = "我",
        fromAvatar: String = "",
        fromVipLevel: Int = 0,
        toUserId: Long = 29L,
        toNickname: String = "球友A",
        toAvatar: String = "",
        toVipLevel: Int = 0,
        gameType: Int = 3,
        matchMode: String = "ranked",
        message: String = "",
        closeReason: String = "",
        waitingUserId: Long? = null,
        scheduledStartAt: String? = "2026-08-25T16:00:00+08:00",
        scheduledEndAt: String? = "2026-08-25T17:00:00+08:00",
        expiresAt: String = "2026-08-26T05:00:00+08:00",
        createdAt: String = "2026-08-25T12:00:00+08:00",
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("match_id", matchId)
        put("from_user_id", fromUserId)
        put("from_nickname", fromNickname)
        put("from_avatar", fromAvatar)
        put("from_vip_level", fromVipLevel)
        put("to_user_id", toUserId)
        put("to_nickname", toNickname)
        put("to_avatar", toAvatar)
        put("to_vip_level", toVipLevel)
        put("game_type", gameType)
        put("match_mode", matchMode)
        put("message", message)
        put("status", status)
        put("close_reason", closeReason)
        put("expires_at", expiresAt)
        put("created_at", createdAt)
        if (waitingUserId != null) put("waiting_user_id", waitingUserId)
        if (scheduledStartAt != null) put("scheduled_start_at", scheduledStartAt)
        if (scheduledEndAt != null) put("scheduled_end_at", scheduledEndAt)
    }

    fun decodeChallenge(obj: JSONObject): ChallengeInfo =
        json.decodeFromString(ChallengeInfo.serializer(), obj.toString())

    fun pendingListJson(items: List<JSONObject>): String = JSONObject().apply {
        put("success", true)
        put("list", JSONArray(items))
    }.toString()

    fun historyListJson(items: List<JSONObject>, nextBeforeId: Long = 0L): String = JSONObject().apply {
        put("success", true)
        put("list", JSONArray(items))
        put("next_before_id", nextBeforeId)
    }.toString()

    fun summaryJson(
        serverTime: String = "2026-10-11 12:00:00",
        currentChallenge: JSONObject? = null,
        receivedPendingCount: Int = 0,
        vitalityGateEnabled: Boolean = false,
    ): String = JSONObject().apply {
        put("success", true)
        put("current_challenge", currentChallenge ?: JSONObject.NULL)
        put("received_pending_count", receivedPendingCount)
        put("server_time", serverTime)
        put("vitality_gate_enabled", vitalityGateEnabled)
    }.toString()

    fun detailJson(challenge: JSONObject?): String = JSONObject().apply {
        put("success", true)
        put("challenge", challenge ?: JSONObject.NULL)
    }.toString()

    fun sendResponseJson(challengeId: Long, message: String = ""): String = JSONObject().apply {
        put("success", true)
        put("challenge_id", challengeId)
        put("message", message)
    }.toString()

    fun acceptResponseJson(challengeId: Long, matchId: Long = 0L, message: String = ""): String = JSONObject().apply {
        put("success", true)
        put("challenge_id", challengeId)
        put("match_id", matchId)
        put("message", message)
    }.toString()

    fun actionResponseJson(message: String = "", matchId: Long = 0L): String = JSONObject().apply {
        put("success", true)
        put("message", message)
        put("match_id", matchId)
    }.toString()

    fun enterResponseJson(action: String, matchId: Long = 0L, message: String = ""): String = JSONObject().apply {
        put("success", true)
        put("action", action)
        put("match_id", matchId)
        put("message", message)
    }.toString()

    fun businessFailureJson(
        message: String,
        pendingChallengeId: Long = 0L,
        needConfirmCloseOwn: Boolean = false,
        typeConflict: Boolean = false,
        action: String? = null,
        blockReason: String? = null,
        hasReviveCard: Boolean? = null,
        availableReviveCards: Int? = null,
        isMember: Boolean? = null,
        banUntil: String? = null,
    ): String = JSONObject().apply {
        put("success", false)
        put("message", message)
        if (pendingChallengeId > 0L) put("pending_challenge_id", pendingChallengeId)
        if (needConfirmCloseOwn) put("need_confirm_close_own", true)
        if (typeConflict) put("type_conflict", true)
        if (action != null) put("action", action)
        if (blockReason != null) put("block_reason", blockReason)
        if (hasReviveCard != null) put("has_revive_card", hasReviveCard)
        if (availableReviveCards != null) put("available_revive_cards", availableReviveCards)
        if (isMember != null) put("is_member", isMember)
        if (banUntil != null) put("ban_until", banUntil)
    }.toString()

    suspend fun makeRestoredSession(
        server: StubHttpServer,
        okHttpClient: OkHttpClient = StubHttpServer.testOkHttpClient(),
    ): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(
            credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()),
            okHttpClient = okHttpClient,
        )
        session.restore()
        return session
    }

    suspend fun makeRestoredSessionAndActivity(
        server: StubHttpServer,
        bootstrapJson: String = bootstrapJson(),
        okHttpClient: OkHttpClient = StubHttpServer.testOkHttpClient(),
    ): Pair<SessionStore, ActivityStore> {
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson))
        val session = makeRestoredSession(server, okHttpClient)
        val activity = ActivityStore(session = session)
        activity.syncIdentity()
        return session to activity
    }
}
