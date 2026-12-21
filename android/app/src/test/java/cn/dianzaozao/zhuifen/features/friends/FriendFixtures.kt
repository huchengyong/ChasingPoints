package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import org.json.JSONArray
import org.json.JSONObject

/** 好友模块测试夹具，字段与 `backend/chasing_points.api` 及 iOS `FriendFixtures.swift` 1:1 对齐。 */
internal object FriendFixtures {
    suspend fun makeSignedInSession(server: StubHttpServer): SessionStore {
        server.stub(
            "GET",
            "/api/user/info",
            StubHttpServer.json(AuthFixtures.userInfoResponseJson()),
        )
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    fun makeGuestSession(server: StubHttpServer): SessionStore =
        server.makeSession(InMemoryCredentialStore())

    fun friendObj(
        id: Long,
        userId: Long,
        nickname: String = "球友",
        avatar: String = "",
        rankLevel: Int = 0,
        rankName: String = "",
        vipLevel: Int = 0,
        createdAt: String = "2026-10-01 12:00:00",
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("user_id", userId)
        .put("nickname", nickname)
        .put("avatar", avatar)
        .put("rank_level", rankLevel)
        .put("rank_name", rankName)
        .put("vip_level", vipLevel)
        .put("created_at", createdAt)

    fun friendListJson(items: List<JSONObject>, total: Int? = null): String = JSONObject()
        .put("success", true)
        .put("total", total ?: items.size)
        .put("list", JSONArray(items))
        .toString()

    fun requestObj(
        id: Long,
        fromUserId: Long,
        nickname: String = "球友",
        avatar: String = "",
        message: String = "",
        status: Int = 0,
        createdAt: String = "2026-10-08 12:00:00",
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("from_user_id", fromUserId)
        .put("nickname", nickname)
        .put("avatar", avatar)
        .put("message", message)
        .put("status", status)
        .put("created_at", createdAt)

    fun requestListJson(items: List<JSONObject>, total: Int? = null): String = JSONObject()
        .put("success", true)
        .put("total", total ?: items.size)
        .put("list", JSONArray(items))
        .toString()

    fun blacklistObj(
        userId: Long,
        nickname: String = "球友",
        avatar: String = "",
        createdAt: String = "2026-10-08 12:00:00",
    ): JSONObject = JSONObject()
        .put("user_id", userId)
        .put("nickname", nickname)
        .put("avatar", avatar)
        .put("created_at", createdAt)

    fun blacklistListJson(items: List<JSONObject>, total: Int? = null): String = JSONObject()
        .put("success", true)
        .put("total", total ?: items.size)
        .put("list", JSONArray(items))
        .toString()

    fun searchItemObj(
        userId: Long,
        nickname: String = "球友",
        avatar: String = "",
        rankName: String = "",
        isFriend: Boolean = false,
        hasPendingRequest: Boolean = false,
    ): JSONObject = JSONObject()
        .put("user_id", userId)
        .put("nickname", nickname)
        .put("avatar", avatar)
        .put("rank_name", rankName)
        .put("is_friend", isFriend)
        .put("has_pending_request", hasPendingRequest)

    fun searchListJson(items: List<JSONObject>): String = JSONObject()
        .put("success", true)
        .put("list", JSONArray(items))
        .toString()

    fun opponentObj(
        id: Long,
        name: String = "球友",
        avatar: String = "",
        totalMatches: Int = 5,
        wins: Int = 3,
        losses: Int = 2,
        winRate: Double = 60.0,
        lastMatchAt: String = "2026-10-08 18:30:00",
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("avatar", avatar)
        .put("total_matches", totalMatches)
        .put("wins", wins)
        .put("losses", losses)
        .put("win_rate", winRate)
        .put("last_match_at", lastMatchAt)

    fun opponentListJson(
        items: List<JSONObject>,
        totalOpponents: Int = items.size,
        totalMatches: Int = 0,
        totalWins: Int = 0,
        total: Long = items.size.toLong(),
        hidden: Boolean = false,
        message: String? = null,
    ): String = JSONObject()
        .put("success", true)
        .put("hidden", hidden)
        .put("total_opponents", totalOpponents)
        .put("total_matches", totalMatches)
        .put("total_wins", totalWins)
        .put("total", total)
        .put("list", JSONArray(items))
        .apply {
            if (message != null) {
                put("message", message)
            }
        }
        .toString()

    fun bootstrapJson(pendingFriend: Int = 0): String = JSONObject()
        .put("success", true)
        .put("current_match", JSONObject.NULL)
        .put("current_challenge", JSONObject.NULL)
        .put("received_pending_challenge_count", 0)
        .put("server_time", "2026-10-11 12:00:00")
        .put("unread_count", 0)
        .put("pending_friend_request_count", pendingFriend)
        .put("latest_season_rollover", JSONObject.NULL)
        .put(
            "availability",
            JSONObject()
                .put("current_match", true)
                .put("challenge", true)
                .put("unread", true)
                .put("friend_request", true),
        )
        .toString()
}
