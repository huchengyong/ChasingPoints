package cn.dianzaozao.zhuifen.features.match.start

import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.features.match.rules.RefereeJoin
import cn.dianzaozao.zhuifen.features.match.rules.StartMatch
import cn.dianzaozao.zhuifen.features.match.rules.StartMatchOpponent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 扫码开局 / 执裁 / 选择球友的接口门面：路径、请求体、脱敏与查询参数。
 * 对齐 `iOS/iOSAuthTests/MatchStartAPITests.swift`。
 */
class MatchStartApiTest {
    @Test
    fun previewMatchInviteTrimsTokenAndPostsInviteToken() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "POST",
                "/api/match/invite/preview",
                StubHttpServer.json(
                    """{"success":true,"preview":{"opponent_id":9,"opponent_name":"对手乙","opponent_avatar":"a.png"}}""",
                ),
            )

            val response = MatchStartApi(session).previewMatchInvite("  signed.token\n")

            assertEquals(9L, response.preview?.opponentId)
            val request = server.requests("/api/match/invite/preview").first()
            assertEquals("POST", request.method)
            assertEquals("signed.token", request.bodyJson.getString("invite_token"))
            assertNotNull(request.bearerToken)
            assertFalse(PreviewMatchInviteRequest("secret.token").toString().contains("secret.token"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun resolveMatchInviteCodePostsTrimmedInviteCode() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "POST",
                "/api/match/invite/resolve",
                StubHttpServer.json(
                    """{"success":true,"invite_token":"header.payload","preview":{"opponent_id":9,"opponent_name":"对手乙","opponent_avatar":""}}""",
                ),
            )

            val response = MatchStartApi(session).resolveMatchInviteCode(" Ab3dEf6hIj9k ")

            assertEquals("header.payload", response.inviteToken)
            val request = server.requests("/api/match/invite/resolve").first()
            assertEquals("Ab3dEf6hIj9k", request.bodyJson.getString("invite_code"))
            assertFalse(ResolveMatchInviteCodeRequest("Ab3dEf6hIj9k").toString().contains("Ab3dEf6hIj9k"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun previewAndJoinRefereePostTheOneTimeCredentials() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "POST",
                "/api/match/referee/preview",
                StubHttpServer.json(
                    JSONObject().apply {
                        put("success", true)
                        put("preview", MatchStartFixtures.refereePreviewJson())
                    }.toString(),
                ),
            )
            server.stub(
                "POST",
                "/api/match/referee/join",
                StubHttpServer.json(
                    """{"success":true,"match_id":77,"match":{"game_type":3}}""",
                ),
            )
            val api = MatchStartApi(session)
            val join = RefereeJoin(matchId = 77L, joinToken = MatchStartFixtures.REFEREE_JOIN_TOKEN)

            val preview = api.previewMatchReferee(join)
            assertEquals(MatchStartFixtures.refereePreview, preview.preview)

            val joined = api.joinMatchReferee(join)
            assertEquals(77L, joined.matchId)

            for (path in listOf("/api/match/referee/preview", "/api/match/referee/join")) {
                val request = server.requests(path).first()
                assertEquals(77L, request.bodyJson.getLong("match_id"))
                assertEquals(MatchStartFixtures.REFEREE_JOIN_TOKEN, request.bodyJson.getString("join_token"))
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun startMatchPostsTheBuiltPayloadWithoutOpponentIdWhenTokenPresent() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "POST",
                "/api/match/start",
                StubHttpServer.json("""{"success":true,"action":"created","match_id":55}"""),
            )
            val payload = StartMatch.buildPayload(
                gameType = 3,
                opponent = StartMatchOpponent(id = 9L, nickname = "对手乙", avatar = "a.png"),
                inviteToken = MatchStartFixtures.INVITE_TOKEN,
            )

            val response = MatchStartApi(session).startMatch(payload)

            assertEquals(55L, response.matchId)
            val request = server.requests("/api/match/start").first()
            assertEquals(3, request.bodyJson.getInt("game_type"))
            assertEquals(MatchStartFixtures.INVITE_TOKEN, request.bodyJson.getString("invite_token"))
            assertEquals("ranked", request.bodyJson.getString("match_mode"))
            assertEquals("public", request.bodyJson.getString("visibility"))
            assertFalse("带 token 时不重复提交对手字段", request.bodyJson.has("opponent_id"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun currentMatchReadsTheOngoingMatch() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "GET",
                "/api/match/current",
                StubHttpServer.json(
                    """{"success":true,"match":{"match_id":31,"game_type":3,"opponent_name":"老对手"}}""",
                ),
            )

            val response = MatchStartApi(session).currentMatch()

            assertEquals(31L, response.match?.matchId)
            assertEquals("GET", server.requests("/api/match/current").first().method)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun opponentCandidatesSendsFixedLimitAndHandlesNullList() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "GET",
                "/api/opponent/candidates",
                StubHttpServer.json(MatchStartFixtures.opponentCandidatesJson()),
            )

            val api = MatchStartApi(session)
            val candidates = api.opponentCandidates()

            assertEquals(listOf(20L, 30L, 40L), candidates.map { it.userId })
            assertEquals(listOf("好友", "最近对手", "最近对手"), candidates.map { it.sourceText })
            assertEquals(mapOf("limit" to "30"), server.requests("/api/opponent/candidates").first().query)

            server.stub(
                "GET",
                "/api/opponent/candidates",
                StubHttpServer.json("""{"success":true,"list":null}"""),
            )
            assertTrue(api.opponentCandidates().isEmpty())
        } finally {
            server.shutdown()
        }
    }
}
