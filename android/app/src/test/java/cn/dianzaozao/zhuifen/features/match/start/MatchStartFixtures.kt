package cn.dianzaozao.zhuifen.features.match.start

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.ScanRematch
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.MatchScanOpponent
import cn.dianzaozao.zhuifen.features.match.rules.RefereeJoin
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONArray
import org.json.JSONObject

/** 扫码开局与选球友单测的虚构夹具。 */
internal object MatchStartFixtures {
    const val INVITE_TOKEN = "signed.token"
    const val REFEREE_JOIN_TOKEN = "referee-secret-token"

    val refereePreview = RefereePreviewInfo(
        player1Id = 10L,
        player1Name = "甲",
        player1Avatar = "",
        player2Id = 20L,
        player2Name = "乙",
        player2Avatar = "",
        player1Score = 2,
        player2Score = 1,
        gameType = 3,
        gameTypeName = "中式八球",
        matchMode = "ranked",
        visibility = "public",
        status = 1,
        statusText = "进行中",
    )

    fun refereePreviewJson(): JSONObject = JSONObject().apply {
        put("player1_id", 10L)
        put("player1_name", "甲")
        put("player1_avatar", "")
        put("player2_id", 20L)
        put("player2_name", "乙")
        put("player2_avatar", "")
        put("player1_score", 2)
        put("player2_score", 1)
        put("game_type", 3)
        put("game_type_name", "中式八球")
        put("match_mode", "ranked")
        put("visibility", "public")
        put("status", 1)
        put("status_text", "进行中")
    }

    fun opponentCandidatesJson(): String = JSONObject().apply {
        put("success", true)
        put(
            "list",
            JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("user_id", 20L)
                        put("name", "好友甲")
                        put("avatar", "")
                        put("rank_name", "黑铁")
                        put("source", "friend")
                        put("last_match_at", "")
                    },
                )
                put(
                    JSONObject().apply {
                        put("user_id", 30L)
                        put("name", "球友乙")
                        put("avatar", "")
                        put("rank_name", "青铜")
                        put("source", "recent")
                        put("last_match_at", "2026-08-20T10:00:00Z")
                    },
                )
                put(
                    JSONObject().apply {
                        put("user_id", 40L)
                        put("name", "老球友")
                        put("avatar", "")
                        put("rank_name", JSONObject.NULL)
                        put("source", "other")
                        put("last_match_at", JSONObject.NULL)
                    },
                )
            },
        )
    }.toString()

    fun startHandoff(
        identity: SessionIdentity,
        inviteToken: String = INVITE_TOKEN,
        opponent: MatchScanOpponent = MatchScanOpponent(id = 9L, nickname = "对手乙", avatar = "a.png"),
        vitalityGateEnabled: Boolean = false,
        preset: ScanRematchPreset? = null,
        rematch: ScanRematch? = null,
    ): ScanHandoff = ScanHandoff(
        identity = identity,
        mode = ScanConfirmMode.START,
        inviteToken = inviteToken,
        opponent = opponent,
        refereeJoin = null,
        vitalityGateEnabled = vitalityGateEnabled,
        preset = preset,
        rematch = rematch,
    )

    fun refereeHandoff(
        identity: SessionIdentity,
        matchId: Long = 77L,
        joinToken: String = REFEREE_JOIN_TOKEN,
    ): ScanHandoff = ScanHandoff(
        identity = identity,
        mode = ScanConfirmMode.REFEREE,
        inviteToken = null,
        opponent = null,
        refereeJoin = RefereeJoin(matchId = matchId, joinToken = joinToken),
        vitalityGateEnabled = false,
        preset = null,
        rematch = null,
    )

    fun networkDisconnect(): MockResponse =
        MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)

    suspend fun makeRestoredSession(
        server: StubHttpServer,
        userId: Long = 1L,
        nickname: String = "测试用户",
    ): SessionStore {
        server.stub(
            "GET",
            "/api/user/info",
            StubHttpServer.json(
                AuthFixtures.userInfoResponseJson(
                    AuthFixtures.userInfoJson(id = userId, nickname = nickname),
                ),
            ),
        )
        val session = server.makeSession(
            credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()),
        )
        session.restore()
        return session
    }
}
